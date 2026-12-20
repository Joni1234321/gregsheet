package com.gtceu.calcboard;
import com.gtceu.calcboard.CoreModelTypes.Toggle;
import com.gtceu.calcboard.CoreModelBox.BoxKind;
import com.gtceu.calcboard.CoreModelNode.Naming;
import com.gtceu.calcboard.CoreModelNode.Anchoring;
import com.gtceu.calcboard.CoreModelNode.Facing;
import java.util.*;
import java.util.function.Function;
import net.minecraft.nbt.*;
public final class CoreStorageNodes {
    private CoreStorageNodes() {}
    public static CompoundTag serialize(CoreModelNode node) { return serialize(node, Collections.newSetFromMap(new IdentityHashMap<>()), 0); }

    public static CompoundTag serialize(CoreModelNode node, Set<CoreModelGraph> visitedGraphs, int depth) {
        CompoundTag tag = new CompoundTag();
        if (node == null) return tag;
        tag.putString("id", node.id);
        if (node.name != null && !node.name.isEmpty()) tag.putString("name", node.name);
        if (node.naming == Naming.CUSTOM) tag.putBoolean("hasCustomName", true);
        tag.putDouble("posX", node.posX);
        tag.putDouble("posY", node.posY);
        if (node.getCardWidth() != CoreModelNode.DEFAULT_CARD_WIDTH) tag.putInt("cardWidth", node.getCardWidth());
        if (node.getCardHeight() > 0) tag.putInt("cardHeight", node.getCardHeight());
        if (node.facing == Facing.FLIPPED) tag.putBoolean("isFlipped", true);
        if (node.anchoring == Anchoring.ANCHOR) tag.putBoolean("isBaseNode", true);
        CompoundTag propTag = node.properties.serializeNBT();
        if (!propTag.isEmpty()) tag.put("properties", propTag);
        if (!node.isJunction() && node.getBaseSpec() != null) tag.put("baseSpec", node.getBaseSpec().serializeNBT());
        if (!node.inputs.isEmpty()) tag.put("inputs", listOf(node.inputs, CoreModelRecipe.Stack::serializeNBT));
        if (!node.outputs.isEmpty()) tag.put("outputs", listOf(node.outputs, CoreModelRecipe.Stack::serializeNBT));
        putIndices(tag, "hiddenInputs", node.portVisibility.getHiddenInputIndices());
        putIndices(tag, "hiddenOutputs", node.portVisibility.getHiddenOutputIndices());
        putIndices(tag, "voidedOutputs", node.portVisibility.getVoidedOutputIndices());
        CoreModelRoles.Role role = node.role;
        if (role != null) {
            tag.putString("roleType", role.getRoleType().name());
            // Written flat on the node tag. Older saves also have a "roleData" copy, still read on load.
            role.serializeRoleNBT(tag, visitedGraphs, depth);
        }
        if (node.getSteamMode() != null && node.getSteamMode() != CoreModelTypes.SteamMode.NONE) { tag.putString("steamMode", node.getSteamMode().name()); }
        return tag;
    }

    private static void putIndices(CompoundTag tag, String key, Set<Integer> indices) { if (!indices.isEmpty()) tag.putIntArray(key, indices.stream().mapToInt(Integer::intValue).toArray()); }

    static <T> ListTag listOf(Collection<T> items, Function<T, Tag> toTag) {
        ListTag list = new ListTag();
        for (T item : items) list.add(toTag.apply(item));
        return list;
    }

    public static CoreModelNode deserialize(CompoundTag tag) {
        if (tag == null) return null;
        String id = tag.getString("id");
        String name = tag.getString("name");
        double baseDuration = tag.getDouble("baseDuration");
        double baseEUt = tag.getDouble("baseEUt");
        CoreModelTypes.Voltage recipeTier = null;
        if (tag.contains("recipeTier")) {
            try { recipeTier = CoreModelTypes.Voltage.valueOf(tag.getString("recipeTier")); } catch (Throwable ignored) {}
        }
        if (recipeTier == null) recipeTier = CoreModelTypes.Voltage.getTierForVoltage((long) baseEUt);
        CoreModelNode node = createNode(id, name, baseDuration, baseEUt, recipeTier, tag);
        if (node == null) return null;
        node.naming = tag.getBoolean("hasCustomName") ? Naming.CUSTOM : Naming.AUTO;
        if (tag.contains("properties", Tag.TAG_COMPOUND)) { node.properties.deserializeNBT(tag.getCompound("properties")); }
        else if (tag.contains("threadingJson")) {
            CompoundTag legacyProps = new CompoundTag();
            legacyProps.putString("threadingJson", tag.getString("threadingJson"));
            node.properties.deserializeNBT(legacyProps);
        }
        restoreLegacyHardwareProperties(node, tag);
        node.anchoring = tag.getBoolean("isBaseNode") ? Anchoring.ANCHOR : Anchoring.FREE;
        if (tag.contains("cardWidth")) node.setCardWidth(tag.getInt("cardWidth"));
        if (tag.contains("cardHeight")) node.setCardHeight(tag.getInt("cardHeight"));
        node.facing = tag.getBoolean("isFlipped") ? Facing.FLIPPED : Facing.NORMAL;
        node.posX = tag.getDouble("posX");
        node.posY = tag.getDouble("posY");
        readStacks(tag, "inputs", node.inputs);
        readStacks(tag, "outputs", node.outputs);
        if (tag.contains("steamMode")) {
            try { node.setSteamMode(CoreModelTypes.SteamMode.valueOf(tag.getString("steamMode"))); } catch (Throwable ignored) {}
        }
        if (node.isJunction()) {
            CoreModelRecipe.Stack bound = node.asJunction() != null ? node.asJunction().boundIngredient : null;
            if (bound != null) { CoreModelNodeLogic.Junction.bindJunctionIngredient(node, bound); }
            else if (!node.inputs.isEmpty()) { node.bindJunctionIngredient(node.inputs.get(0)); }
            else if (!node.outputs.isEmpty()) { node.bindJunctionIngredient(node.outputs.get(0)); }
        } else {
            if (tag.contains("baseSpec", Tag.TAG_COMPOUND)) { node.setBaseSpecOnly(CoreModelRecipe.Spec.deserializeNBT(tag.getCompound("baseSpec"))); }
            else { reconstructLegacyBaseSpec(node); }
            node.syncProjectedPorts();
        }
        for (int idx : tag.getIntArray("hiddenInputs")) node.hideInputPort(idx);
        for (int idx : tag.getIntArray("hiddenOutputs")) node.hideOutputPort(idx);
        for (int idx : tag.getIntArray("voidedOutputs")) node.setOutputPortVoided(idx, Toggle.ON);
        return node;
    }

    private static CoreModelNode createNode(String id, String name, double baseDuration, double baseEUt, CoreModelTypes.Voltage recipeTier, CompoundTag tag) {
        CoreModelRoles.Type type = null;
        // Modules used to have pin cards on their page; their slots are worked out now, so old pins are dropped.
        if (tag.contains("pinType") || "BOUNDARY_PIN".equals(tag.getString("roleType"))) return null;
        if (tag.contains("roleType")) {
            try { type = CoreModelRoles.Type.valueOf(tag.getString("roleType")); } catch (Throwable ignored) {}
        }
        CompoundTag roleData = type != null && tag.contains("roleData", Tag.TAG_COMPOUND) ? tag.getCompound("roleData") : null;
        if (type == null) {
            // Saves from before roles mark the node kind with flags.
            if (tag.getBoolean("isReroute")) { type = CoreModelRoles.Type.JUNCTION; }
            else if (tag.getBoolean("isModule")) { type = CoreModelRoles.Type.MODULE; }
            else {
                CoreModelNode node = new CoreModelNode(id, name, baseDuration, baseEUt, recipeTier);
                if (node.isMachine()) node.asMachine().deserializeRoleNBT(tag);
                return node;
            }
        }
        return switch (type) {
            case JUNCTION -> {
                CoreModelNode node = withRole(new CoreModelNode(id, name, 0.0, 0.0, CoreModelTypes.Voltage.ULV), new CoreModelRoles.Junction(), tag, roleData);
                node.setCardWidth(32);
                node.setCardHeight(32);
                yield node;
            }
            case MODULE -> withRole(new CoreModelNode(id, name, baseDuration, baseEUt, recipeTier), new CoreModelRoles.SubPage(), tag, roleData);
            case MACHINE -> withRole(new CoreModelNode(id, name, baseDuration, baseEUt, recipeTier),
                    new CoreModelRoles.Machine(baseDuration, baseEUt, recipeTier), tag, roleData);
        };
    }

    private static CoreModelNode withRole(CoreModelNode node, CoreModelRoles.Role role, CompoundTag tag, CompoundTag roleData) {
        role.deserializeRoleNBT(tag);
        if (roleData != null) role.deserializeRoleNBT(roleData);
        node.setRole(role);
        return node;
    }

    private static void readStacks(CompoundTag tag, String key, List<CoreModelRecipe.Stack> into) {
        if (!tag.contains(key, Tag.TAG_LIST)) return;
        into.clear();
        ListTag list = tag.getList(key, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) into.add(CoreModelRecipe.Stack.deserializeNBT(list.getCompound(i)));
    }

    /** Old saves kept these machine settings as loose tags; properties saved since then win. */
    private static void restoreLegacyHardwareProperties(CoreModelNode node, CompoundTag tag) {
        var props = node.properties;
        if (tag.contains("recipeTemperature") && !props.hasById("ebf_temperature")) node.setRecipeTemperature(tag.getInt("recipeTemperature"));
        if (tag.contains("rpm") && !props.hasById("kinetic_rpm")) node.setRpm(tag.getInt("rpm"));
        if (tag.contains("rotorEfficiency") && !props.hasById("rotor_efficiency")) node.setRotorEfficiency(tag.getInt("rotorEfficiency"));
        if (tag.contains("rotorPower") && !props.hasById("rotor_power")) node.setRotorPower(tag.getInt("rotorPower"));
        if (tag.contains("rotorName") && !props.hasById("rotor_name")) node.setRotorName(tag.getString("rotorName"));
        if (!props.hasById("fusion_start_eu")) {
            if (tag.contains("fusionStartEU")) node.setEuToStart(tag.getLong("fusionStartEU"));
            else if (tag.contains("euToStart")) node.setEuToStart(tag.getLong("euToStart"));
        }
    }

    private static void reconstructLegacyBaseSpec(CoreModelNode node) {
        CoreMods.PortProjection provider = CoreMods.findExtension(node, CoreMods.PortProjection.class).orElse(null);
        if (provider == null) provider = CoreMods.getAdapterForNode(node);
        List<CoreModelRecipe.Stack> coreInputs = provider != null ? provider.sanitizeLegacyCoreInputs(node, node.inputs) : new ArrayList<>(node.inputs);
        var coreOutputs = new ArrayList<CoreModelRecipe.Stack>();
        for (CoreModelRecipe.Stack out : node.outputs) coreOutputs.add(out.copy());
        node.setBaseSpecOnly(new CoreModelRecipe.Spec(node.id, node.getRecipeCategoryId(), node.getBaseDurationTicks(), node.getBaseEUt(), coreInputs, coreOutputs));
    }

    public static class Clipboard {
        public static final Clipboard INSTANCE = new Clipboard();

        public record PasteResult(List<CoreModelNode> nodes, List<CoreModelBox.Note> notes, List<CoreModelBox> boxes, List<CoreModelGraph.ConnectionEdge> edges) {
            public boolean isEmpty() { return size() == 0; }
            public int size() { return nodes.size() + notes.size() + boxes.size(); }
        }

        private CompoundTag clipboardData = null;
        private Clipboard() {}

        public boolean hasContent() {
            if (clipboardData == null) return false;
            for (String key : List.of("nodes", "notes", "frames")) { if (!clipboardData.getList(key, Tag.TAG_COMPOUND).isEmpty()) return true; }
            return false;
        }

        public void copy(CoreModelGraph graph, Set<String> selectedNodeIds) { copy(graph, selectedNodeIds, Collections.emptySet(), Collections.emptySet()); }

        /** Selecting one layer of a compound machine copies all its layers and their Box. */
        public void copy(CoreModelGraph graph, Set<String> selectedNodeIds, Set<String> selectedNoteIds, Set<String> selectedBoxIds) {
            Set<String> nodeIds = new HashSet<>(selectedNodeIds);
            for (CoreModelNode n : graph.getNodes()) {
                if (selectedNodeIds.contains(n.id) && n.isCompoundNode()) { for (CoreModelNode sib : graph.findCompoundSiblingNodes(n.getCompoundGroupId())) nodeIds.add(sib.id); }
            }
            var nodes = graph.getNodes().stream().filter(n -> nodeIds.contains(n.id)).toList();
            var notes = graph.getStickyNotes().stream().filter(n -> selectedNoteIds.contains(n.id)).toList();
            Set<String> boxIds = new HashSet<>(selectedBoxIds);
            for (CoreModelNode n : nodes) {
                if (!n.isCompoundNode()) continue;
                CoreModelBox compoundBox = graph.findCompoundBox(n.getCompoundGroupId());
                if (compoundBox != null) boxIds.add(compoundBox.id);
            }
            var boxes = graph.getBoxes().stream().filter(f -> boxIds.contains(f.id)).toList();
            int count = nodes.size() + notes.size() + boxes.size();
            if (count == 0) {
                clipboardData = null;
                return;
            }
            double sumX = 0, sumY = 0;
            for (CoreModelNode n : nodes) { sumX += n.posX; sumY += n.posY; }
            for (CoreModelBox.Note n : notes) { sumX += n.posX; sumY += n.posY; }
            for (CoreModelBox f : boxes) { sumX += f.posX; sumY += f.posY; }
            CompoundTag tag = new CompoundTag();
            tag.putDouble("centerX", sumX / count);
            tag.putDouble("centerY", sumY / count);
            tag.put("nodes", listOf(nodes, CoreModelNode::serializeNBT));
            tag.put("notes", listOf(notes, CoreModelBox.Note::serializeNBT));
            tag.put("frames", listOf(boxes, CoreModelBox::serializeNBT));
            tag.put("connections", listOf(graph.getConnections().stream().filter(e -> nodeIds.contains(e.fromNodeId()) && nodeIds.contains(e.toNodeId())).toList(), CoreModelGraph.ConnectionEdge::serializeNBT));
            clipboardData = tag;
        }

        public PasteResult paste(CoreModelGraph graph, double targetCanvasX, double targetCanvasY) {
            if (graph == null || !hasContent()) return new PasteResult(List.of(), List.of(), List.of(), List.of());
            double offsetX = targetCanvasX - clipboardData.getDouble("centerX");
            double offsetY = targetCanvasY - clipboardData.getDouble("centerY");
            ListTag nodeList = clipboardData.getList("nodes", Tag.TAG_COMPOUND);
            ListTag noteList = clipboardData.getList("notes", Tag.TAG_COMPOUND);
            ListTag boxList = clipboardData.getList("frames", Tag.TAG_COMPOUND);
            ListTag edgeList = clipboardData.getList("connections", Tag.TAG_COMPOUND);
            var idMap = new HashMap<String, CoreModelNode>();
            var newNodes = new ArrayList<CoreModelNode>();
            var newNotes = new ArrayList<CoreModelBox.Note>();
            var newBoxes = new ArrayList<CoreModelBox>();
            // Pasted compound machines get a new group, keeping their master layer.
            var compoundGroupRemap = new HashMap<String, String>();
            var compoundMasterRemap = new HashMap<String, String>();
            // Pasted shared machines share a new machine of their own.
            var sharedGroupRemap = new HashMap<String, String>();
            for (int i = 0; i < nodeList.size(); i++) {
                CoreModelNode origNode = CoreModelNode.deserializeNBT(nodeList.getCompound(i));
                if (origNode == null) continue;
                String newId = UUID.randomUUID().toString();
                CoreModelNode newNode = origNode.copy(newId);
                newNode.setPos(origNode.posX + offsetX, origNode.posY + offsetY);
                if (origNode.isCompoundNode()) {
                    String newGroupId = compoundGroupRemap.computeIfAbsent(origNode.getCompoundGroupId(), k -> UUID.randomUUID().toString());
                    if (origNode.isCompoundMaster()) compoundMasterRemap.put(newGroupId, newId);
                }
                String shared = origNode.properties.get(CoreModelProps.SHARED_GROUP);
                if (!shared.isEmpty()) { newNode.properties.set(CoreModelProps.SHARED_GROUP, sharedGroupRemap.computeIfAbsent(shared, k -> UUID.randomUUID().toString())); }
                idMap.put(origNode.id, newNode);
                newNodes.add(newNode);
            }
            for (CoreModelNode newNode : newNodes) {
                if (newNode.isCompoundNode()) {
                    String newGroupId = compoundGroupRemap.get(newNode.getCompoundGroupId());
                    String newMasterId = compoundMasterRemap.getOrDefault(newGroupId, newNode.id);
                    newNode.setCompoundMetadata(newGroupId, newNode.getCompoundLayerIndex(), newNode.getCompoundTotalLayers(), newMasterId);
                }
                graph.addNode(newNode);
            }
            for (int i = 0; i < noteList.size(); i++) {
                CoreModelBox.Note orig = CoreModelBox.Note.deserializeNBT(noteList.getCompound(i));
                CoreModelBox.Note newNote = new CoreModelBox.Note(UUID.randomUUID().toString(), orig.title, orig.content, orig.color, orig.posX + offsetX, orig.posY + offsetY, orig.width, orig.height);
                newNotes.add(newNote);
                graph.addStickyNote(newNote);
            }
            for (int i = 0; i < boxList.size(); i++) {
                CoreModelBox orig = CoreModelBox.deserializeNBT(boxList.getCompound(i));
                CoreModelBox newBox = new CoreModelBox(UUID.randomUUID().toString(), orig.title, orig.color, orig.posX + offsetX, orig.posY + offsetY, orig.width, orig.height);
                newBox.setNote(orig.note);
                if (orig.boxKind == BoxKind.COMPOUND) {
                    newBox.boxKind = BoxKind.COMPOUND;
                    newBox.setCompoundGroupId(compoundGroupRemap.getOrDefault(orig.compoundGroupId, orig.compoundGroupId));
                }
                for (String oldNid : orig.containedNodeIds) {
                    CoreModelNode mapped = idMap.get(oldNid);
                    if (mapped != null) newBox.addNode(mapped.id);
                }
                newBoxes.add(newBox);
                graph.addBox(newBox);
            }
            var newEdges = new ArrayList<CoreModelGraph.ConnectionEdge>();
            for (int i = 0; i < edgeList.size(); i++) {
                CoreModelGraph.ConnectionEdge orig = CoreModelGraph.ConnectionEdge.deserializeNBT(edgeList.getCompound(i));
                CoreModelNode newFrom = idMap.get(orig.fromNodeId());
                CoreModelNode newTo = idMap.get(orig.toNodeId());
                if (newFrom == null || newTo == null) continue;
                CoreModelGraph.ConnectionEdge edge = new CoreModelGraph.ConnectionEdge(newFrom.id, orig.outputIndex(), newTo.id, orig.inputIndex(), orig.fixedFlowLimit(), orig.priority(), orig.weight());
                graph.addConnection(edge);
                newEdges.add(edge);
            }
            return new PasteResult(newNodes, newNotes, newBoxes, newEdges);
        }
    }
}
