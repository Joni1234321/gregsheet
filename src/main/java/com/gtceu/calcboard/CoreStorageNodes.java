package com.gtceu.calcboard;

import java.util.*;
import java.util.function.Function;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

public final class CoreStorageNodes {

    private CoreStorageNodes() {}

    public static CompoundTag serialize(CoreModelNode node) {
        return serialize(node, Collections.newSetFromMap(new IdentityHashMap<>()), 0);
    }

    public static CompoundTag serialize(CoreModelNode node, Set<CoreModelGraph> visitedGraphs, int depth) {
        CompoundTag tag = new CompoundTag();
        if (node == null) return tag;
        tag.putString("id", node.id);
        if (node.name != null && !node.name.isEmpty()) tag.putString("name", node.name);
        if (node.hasCustomName) tag.putBoolean("hasCustomName", true);
        tag.putDouble("posX", node.posX);
        tag.putDouble("posY", node.posY);
        if (node.getCardWidth() != CoreModelNode.DEFAULT_CARD_WIDTH) tag.putInt("cardWidth", node.getCardWidth());
        if (node.getCardHeight() > 0) tag.putInt("cardHeight", node.getCardHeight());
        if (node.isFlipped) tag.putBoolean("isFlipped", true);
        if (node.isBaseNode) tag.putBoolean("isBaseNode", true);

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
            CompoundTag roleData = new CompoundTag();
            role.serializeRoleNBT(roleData, copyVisitedGraphs(visitedGraphs), depth);
            if (!roleData.isEmpty()) tag.put("roleData", roleData);
            // Also written flat on the node tag, which older versions read.
            role.serializeRoleNBT(tag, visitedGraphs, depth);
        }
        if (node.getSteamMode() != null && node.getSteamMode() != CoreModelTypes.SteamMode.NONE) {
            tag.putString("steamMode", node.getSteamMode().name());
        }
        return tag;
    }

    private static void putIndices(CompoundTag tag, String key, Set<Integer> indices) {
        if (!indices.isEmpty()) tag.putIntArray(key, indices.stream().mapToInt(Integer::intValue).toArray());
    }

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
            try {
                recipeTier = CoreModelTypes.Voltage.valueOf(tag.getString("recipeTier"));
            } catch (Throwable ignored) {}
        }
        if (recipeTier == null) recipeTier = CoreModelTypes.Voltage.getTierForVoltage((long) baseEUt);

        CoreModelNode node = createNode(id, name, baseDuration, baseEUt, recipeTier, tag);

        if (tag.contains("hasCustomName")) node.hasCustomName = tag.getBoolean("hasCustomName");
        if (tag.contains("properties", Tag.TAG_COMPOUND)) {
            node.properties.deserializeNBT(tag.getCompound("properties"));
        } else if (tag.contains("threadingJson")) {
            CompoundTag legacyProps = new CompoundTag();
            legacyProps.putString("threadingJson", tag.getString("threadingJson"));
            node.properties.deserializeNBT(legacyProps);
        }
        restoreLegacyHardwareProperties(node, tag);

        if (tag.contains("isBaseNode")) node.isBaseNode = tag.getBoolean("isBaseNode");
        if (tag.contains("cardWidth")) node.setCardWidth(tag.getInt("cardWidth"));
        if (tag.contains("cardHeight")) node.setCardHeight(tag.getInt("cardHeight"));
        if (tag.contains("isFlipped")) node.isFlipped = tag.getBoolean("isFlipped");
        node.posX = tag.getDouble("posX");
        node.posY = tag.getDouble("posY");

        readStacks(tag, "inputs", node.inputs);
        readStacks(tag, "outputs", node.outputs);
        if (tag.contains("steamMode")) {
            try {
                node.setSteamMode(CoreModelTypes.SteamMode.valueOf(tag.getString("steamMode")));
            } catch (Throwable ignored) {}
        }

        if (node.isJunction()) {
            CoreModelRecipe.Stack bound = node.asJunction() != null ? node.asJunction().boundIngredient : null;
            if (bound != null) {
                CoreModelNodeLogic.Junction.bindRerouteIngredient(node, bound);
            } else if (!node.inputs.isEmpty()) {
                node.bindRerouteIngredient(node.inputs.get(0));
            } else if (!node.outputs.isEmpty()) {
                node.bindRerouteIngredient(node.outputs.get(0));
            }
        } else {
            if (tag.contains("baseSpec", Tag.TAG_COMPOUND)) {
                node.setBaseSpecOnly(CoreModelRecipe.Spec.deserializeNBT(tag.getCompound("baseSpec")));
            } else {
                reconstructLegacyBaseSpec(node);
            }
            node.syncProjectedPorts();
        }
        for (int idx : tag.getIntArray("hiddenInputs")) node.hideInputPort(idx);
        for (int idx : tag.getIntArray("hiddenOutputs")) node.hideOutputPort(idx);
        for (int idx : tag.getIntArray("voidedOutputs")) node.setOutputPortVoided(idx, true);
        return node;
    }

    private static CoreModelNode createNode(String id, String name, double baseDuration, double baseEUt, CoreModelTypes.Voltage recipeTier, CompoundTag tag) {
        CoreModelRoles.Type type = null;
        if (tag.contains("roleType")) {
            try {
                type = CoreModelRoles.Type.valueOf(tag.getString("roleType"));
            } catch (Throwable ignored) {}
        }
        CompoundTag roleData = type != null && tag.contains("roleData", Tag.TAG_COMPOUND) ? tag.getCompound("roleData") : null;
        if (type == null) {
            // Saves from before roles mark the node kind with flags.
            if (tag.contains("pinType")) {
                type = CoreModelRoles.Type.BOUNDARY_PIN;
            } else if (tag.getBoolean("isReroute")) {
                type = CoreModelRoles.Type.JUNCTION;
            } else if (tag.getBoolean("isModule")) {
                type = CoreModelRoles.Type.MODULE;
            } else {
                CoreModelNode node = new CoreModelNode(id, name, baseDuration, baseEUt, recipeTier);
                if (node.isMachine()) node.asMachine().deserializeRoleNBT(tag);
                return node;
            }
        }
        return switch (type) {
            case BOUNDARY_PIN -> createBoundaryPin(id, name, roleData != null && roleData.contains("pinType") ? roleData : tag);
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

    private static CoreModelNode createBoundaryPin(String id, String name, CompoundTag tag) {
        boolean output = "OUTPUT".equalsIgnoreCase(tag.getString("pinType"));
        String label = tag.getString("pinLabel");
        if (label.isEmpty()) label = !name.isEmpty() ? name : output ? "Output Pin" : "Input Pin";
        CoreModelRecipe.Stack bound = tag.contains("boundIngredient") ? CoreModelRecipe.Stack.deserializeNBT(tag.getCompound("boundIngredient")) : null;
        CoreModelPorts.BoundaryPin pin = output ? new CoreModelPorts.ModuleOutput(id, label, bound) : new CoreModelPorts.ModuleInput(id, label, bound);
        pin.setTargetPortIndex(tag.getInt("targetPortIndex"));
        return pin;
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
        List<CoreModelRecipe.Stack> coreInputs = provider != null
                ? provider.sanitizeLegacyCoreInputs(node, node.inputs)
                : new ArrayList<>(node.inputs);
        List<CoreModelRecipe.Stack> coreOutputs = new ArrayList<>();
        for (CoreModelRecipe.Stack out : node.outputs) coreOutputs.add(out.copy());
        node.setBaseSpecOnly(new CoreModelRecipe.Spec(node.id, node.getRecipeCategoryId(),
                node.getBaseDurationTicks(), node.getBaseEUt(), coreInputs, coreOutputs));
    }

    private static Set<CoreModelGraph> copyVisitedGraphs(Set<CoreModelGraph> visitedGraphs) {
        if (visitedGraphs == null) return null;
        Set<CoreModelGraph> copy = Collections.newSetFromMap(new IdentityHashMap<>());
        copy.addAll(visitedGraphs);
        return copy;
    }

    public static class Clipboard {
        public static final Clipboard INSTANCE = new Clipboard();

        public record PasteResult(
                List<CoreModelNode> nodes,
                List<CoreModelBox.Note> notes,
                List<CoreModelBox> frames,
                List<CoreModelGraph.ConnectionEdge> edges
        ) {
            public boolean isEmpty() {
                return size() == 0;
            }

            public int size() {
                return nodes.size() + notes.size() + frames.size();
            }
        }

        private CompoundTag clipboardData = null;

        private Clipboard() {}

        public boolean hasContent() {
            if (clipboardData == null) return false;
            for (String key : List.of("nodes", "notes", "frames")) {
                if (!clipboardData.getList(key, Tag.TAG_COMPOUND).isEmpty()) return true;
            }
            return false;
        }

        public void copy(CoreModelGraph graph, Set<String> selectedNodeIds) {
            copy(graph, selectedNodeIds, Collections.emptySet(), Collections.emptySet());
        }

        /** Selecting one layer of a compound machine copies all its layers and their frame. */
        public void copy(CoreModelGraph graph, Set<String> selectedNodeIds, Set<String> selectedNoteIds, Set<String> selectedFrameIds) {
            Set<String> nodeIds = new HashSet<>(selectedNodeIds);
            for (CoreModelNode n : graph.getNodes()) {
                if (selectedNodeIds.contains(n.id) && n.isCompoundNode()) {
                    for (CoreModelNode sib : graph.findCompoundSiblingNodes(n.getCompoundGroupId())) nodeIds.add(sib.id);
                }
            }
            List<CoreModelNode> nodes = graph.getNodes().stream().filter(n -> nodeIds.contains(n.id)).toList();
            List<CoreModelBox.Note> notes = graph.getStickyNotes().stream().filter(n -> selectedNoteIds.contains(n.id)).toList();
            Set<String> frameIds = new HashSet<>(selectedFrameIds);
            for (CoreModelNode n : nodes) {
                if (!n.isCompoundNode()) continue;
                CoreModelBox compoundFrame = graph.findCompoundFrame(n.getCompoundGroupId());
                if (compoundFrame != null) frameIds.add(compoundFrame.id);
            }
            List<CoreModelBox> frames = graph.getFrames().stream().filter(f -> frameIds.contains(f.id)).toList();

            int count = nodes.size() + notes.size() + frames.size();
            if (count == 0) {
                clipboardData = null;
                return;
            }
            double sumX = 0, sumY = 0;
            for (CoreModelNode n : nodes) { sumX += n.posX; sumY += n.posY; }
            for (CoreModelBox.Note n : notes) { sumX += n.posX; sumY += n.posY; }
            for (CoreModelBox f : frames) { sumX += f.posX; sumY += f.posY; }

            CompoundTag tag = new CompoundTag();
            tag.putDouble("centerX", sumX / count);
            tag.putDouble("centerY", sumY / count);
            tag.put("nodes", listOf(nodes, CoreModelNode::serializeNBT));
            tag.put("notes", listOf(notes, CoreModelBox.Note::serializeNBT));
            tag.put("frames", listOf(frames, CoreModelBox::serializeNBT));
            tag.put("connections", listOf(graph.getConnections().stream()
                    .filter(e -> nodeIds.contains(e.fromNodeId()) && nodeIds.contains(e.toNodeId())).toList(),
                    CoreModelGraph.ConnectionEdge::serializeNBT));
            clipboardData = tag;
        }

        public PasteResult paste(CoreModelGraph graph, double targetCanvasX, double targetCanvasY) {
            if (graph == null || !hasContent()) return new PasteResult(List.of(), List.of(), List.of(), List.of());

            double offsetX = targetCanvasX - clipboardData.getDouble("centerX");
            double offsetY = targetCanvasY - clipboardData.getDouble("centerY");
            ListTag nodeList = clipboardData.getList("nodes", Tag.TAG_COMPOUND);
            ListTag noteList = clipboardData.getList("notes", Tag.TAG_COMPOUND);
            ListTag frameList = clipboardData.getList("frames", Tag.TAG_COMPOUND);
            ListTag edgeList = clipboardData.getList("connections", Tag.TAG_COMPOUND);

            Map<String, CoreModelNode> idMap = new HashMap<>();
            List<CoreModelNode> newNodes = new ArrayList<>();
            List<CoreModelBox.Note> newNotes = new ArrayList<>();
            List<CoreModelBox> newFrames = new ArrayList<>();
            // Pasted compound machines get a new group, keeping their master layer.
            Map<String, String> compoundGroupRemap = new HashMap<>();
            Map<String, String> compoundMasterRemap = new HashMap<>();

            for (int i = 0; i < nodeList.size(); i++) {
                CoreModelNode origNode = CoreModelNode.deserializeNBT(nodeList.getCompound(i));
                String newId = UUID.randomUUID().toString();
                CoreModelNode newNode = origNode.copy(newId);
                newNode.setPos(origNode.posX + offsetX, origNode.posY + offsetY);
                if (origNode.isCompoundNode()) {
                    String newGroupId = compoundGroupRemap.computeIfAbsent(origNode.getCompoundGroupId(), k -> UUID.randomUUID().toString());
                    if (origNode.isCompoundMaster()) compoundMasterRemap.put(newGroupId, newId);
                }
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
                CoreModelBox.Note newNote = new CoreModelBox.Note(UUID.randomUUID().toString(), orig.title, orig.content, orig.color,
                        orig.posX + offsetX, orig.posY + offsetY, orig.width, orig.height);
                newNotes.add(newNote);
                graph.addStickyNote(newNote);
            }

            for (int i = 0; i < frameList.size(); i++) {
                CoreModelBox orig = CoreModelBox.deserializeNBT(frameList.getCompound(i));
                CoreModelBox newFrame = new CoreModelBox(UUID.randomUUID().toString(), orig.title, orig.color,
                        orig.posX + offsetX, orig.posY + offsetY, orig.width, orig.height);
                newFrame.setNote(orig.note);
                if (orig.isCompoundFrame) {
                    newFrame.isCompoundFrame = true;
                    newFrame.setCompoundGroupId(compoundGroupRemap.getOrDefault(orig.compoundGroupId, orig.compoundGroupId));
                }
                if (orig.isSharedMachineFrame) {
                    newFrame.setSharedMachineFrame(true);
                    newFrame.setTargetPoolCapacity(orig.targetPoolCapacity);
                }
                for (String oldNid : orig.containedNodeIds) {
                    CoreModelNode mapped = idMap.get(oldNid);
                    if (mapped != null) newFrame.addNode(mapped.id);
                }
                newFrames.add(newFrame);
                graph.addFrame(newFrame);
            }

            List<CoreModelGraph.ConnectionEdge> newEdges = new ArrayList<>();
            for (int i = 0; i < edgeList.size(); i++) {
                CoreModelGraph.ConnectionEdge orig = CoreModelGraph.ConnectionEdge.deserializeNBT(edgeList.getCompound(i));
                CoreModelNode newFrom = idMap.get(orig.fromNodeId());
                CoreModelNode newTo = idMap.get(orig.toNodeId());
                if (newFrom == null || newTo == null) continue;
                CoreModelGraph.ConnectionEdge edge = new CoreModelGraph.ConnectionEdge(newFrom.id, orig.outputIndex(), newTo.id, orig.inputIndex(), orig.fixedFlowLimit(), orig.priority());
                graph.addConnection(edge);
                newEdges.add(edge);
            }
            return new PasteResult(newNodes, newNotes, newFrames, newEdges);
        }
    }
}
