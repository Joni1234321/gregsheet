package com.gtceu.calcboard;

import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

public final class CoreStorageNodes {

    private CoreStorageNodes() {}

    public static CompoundTag serialize(CoreModelNode node) {
        return serialize(node, Collections.newSetFromMap(new IdentityHashMap<>()), 0);
    }

    public static CompoundTag serialize(CoreModelNode node, Set<CoreModelGraph> visitedGraphs, int depth) {
        if (node == null) return new CompoundTag();

        CompoundTag tag = new CompoundTag();
        tag.putString("id", node.getId());
        if (node.getName() != null && !node.getName().isEmpty()) {
            tag.putString("name", node.getName());
        }
        if (node.hasCustomName()) {
            tag.putBoolean("hasCustomName", true);
        }
        tag.putDouble("posX", node.getPosX());
        tag.putDouble("posY", node.getPosY());
        if (node.getCardWidth() != CoreModelNode.DEFAULT_CARD_WIDTH) {
            tag.putInt("cardWidth", node.getCardWidth());
        }
        if (node.getCardHeight() > 0) {
            tag.putInt("cardHeight", node.getCardHeight());
        }
        if (node.isFlipped()) {
            tag.putBoolean("isFlipped", true);
        }
        if (node.isBaseNode()) {
            tag.putBoolean("isBaseNode", true);
        }

        CompoundTag propTag = node.getProperties().serializeNBT();
        if (!propTag.isEmpty()) {
            tag.put("properties", propTag);
        }

        if (!node.isReroute() && node.getBaseSpec() != null) {
            tag.put("baseSpec", node.getBaseSpec().serializeNBT());
        }

        serializePorts(node, tag);

        CoreModelRoles.Role role = node.getRole();
        if (role != null) {
            tag.putString("roleType", role.getRoleType().name());
            CompoundTag roleData = new CompoundTag();
            role.serializeRoleNBT(roleData, copyVisitedGraphs(visitedGraphs), depth);
            if (!roleData.isEmpty()) {
                tag.put("roleData", roleData);
            }
            role.serializeRoleNBT(tag, visitedGraphs, depth);
        }

        if (node.getSteamMode() != null && node.getSteamMode() != CoreModelTypes.SteamMode.NONE) {
            tag.putString("steamMode", node.getSteamMode().name());
        }

        return tag;
    }

    private static void serializePorts(CoreModelNode node, CompoundTag tag) {
        if (!node.getInputs().isEmpty()) {
            ListTag inList = new ListTag();
            for (CoreModelRecipe.Stack in : node.getInputs()) {
                inList.add(in.serializeNBT());
            }
            tag.put("inputs", inList);
        }

        if (!node.getOutputs().isEmpty()) {
            ListTag outList = new ListTag();
            for (CoreModelRecipe.Stack out : node.getOutputs()) {
                outList.add(out.serializeNBT());
            }
            tag.put("outputs", outList);
        }

        if (!node.getHiddenInputIndices().isEmpty()) {
            tag.putIntArray("hiddenInputs", node.getHiddenInputIndices().stream().mapToInt(Integer::intValue).toArray());
        }
        if (!node.getHiddenOutputIndices().isEmpty()) {
            tag.putIntArray("hiddenOutputs", node.getHiddenOutputIndices().stream().mapToInt(Integer::intValue).toArray());
        }
        if (!node.getVoidedOutputIndices().isEmpty()) {
            tag.putIntArray("voidedOutputs", node.getVoidedOutputIndices().stream().mapToInt(Integer::intValue).toArray());
        }
    }

    public static CoreModelNode deserialize(CompoundTag tag) {
        if (tag == null) return null;

        String id = tag.getString("id");
        String name = tag.getString("name");
        double baseDuration = tag.getDouble("baseDuration");
        double baseEUt = tag.getDouble("baseEUt");

        CoreModelTypes.Voltage recipeTier = resolveRecipeTier(tag, baseEUt);
        CoreModelRoles.Type detectedRoleType = resolveRoleType(tag);

        CoreModelNode node = createNodeInstance(id, name, baseDuration, baseEUt, recipeTier, detectedRoleType, tag);

        if (tag.contains("hasCustomName")) {
            node.setHasCustomName(tag.getBoolean("hasCustomName"));
        }
        if (tag.contains("properties", Tag.TAG_COMPOUND)) {
            node.getProperties().deserializeNBT(tag.getCompound("properties"));
        } else if (tag.contains("threadingJson")) {
            CompoundTag legacyProps = new CompoundTag();
            legacyProps.putString("threadingJson", tag.getString("threadingJson"));
            node.getProperties().deserializeNBT(legacyProps);
        }

        restoreLegacyHardwareProperties(node, tag);

        if (tag.contains("isBaseNode")) {
            node.setBaseNode(tag.getBoolean("isBaseNode"));
        }
        if (tag.contains("cardWidth")) {
            node.setCardWidth(tag.getInt("cardWidth"));
        }
        if (tag.contains("cardHeight")) {
            node.setCardHeight(tag.getInt("cardHeight"));
        }
        if (tag.contains("isFlipped")) {
            node.setFlipped(tag.getBoolean("isFlipped"));
        }
        node.setPosX(tag.getDouble("posX"));
        node.setPosY(tag.getDouble("posY"));

        restorePortLists(node, tag);
        if (tag.contains("steamMode")) {
            try {
                node.setSteamMode(CoreModelTypes.SteamMode.valueOf(tag.getString("steamMode")));
            } catch (Throwable ignored) {}
        }

        if (node.isReroute()) {
            restoreJunctionPorts(node);
        } else {
            if (tag.contains("baseSpec", Tag.TAG_COMPOUND)) {
                CoreModelRecipe.Spec spec = CoreModelRecipe.Spec.deserializeNBT(tag.getCompound("baseSpec"));
                node.setBaseSpecOnly(spec);
            } else {
                reconstructLegacyBaseSpec(node, tag);
            }
            node.syncProjectedPorts();
        }
        restorePortVisibility(node, tag);

        return node;
    }

    private static CoreModelTypes.Voltage resolveRecipeTier(CompoundTag tag, double baseEUt) {
        CoreModelTypes.Voltage recipeTier = null;
        if (tag.contains("recipeTier")) {
            try {
                recipeTier = CoreModelTypes.Voltage.valueOf(tag.getString("recipeTier"));
            } catch (Throwable ignored) {}
        }
        return recipeTier != null ? recipeTier : CoreModelTypes.Voltage.getTierForVoltage((long) baseEUt);
    }

    private static CoreModelRoles.Type resolveRoleType(CompoundTag tag) {
        if (!tag.contains("roleType")) return null;
        try {
            return CoreModelRoles.Type.valueOf(tag.getString("roleType"));
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static CoreModelNode createNodeInstance(String id, String name, double baseDuration, double baseEUt, CoreModelTypes.Voltage recipeTier, CoreModelRoles.Type roleType, CompoundTag tag) {
        if (roleType != null) {
            return createNodeFromRoleType(id, name, baseDuration, baseEUt, recipeTier, roleType, tag);
        }
        return createNodeFromLegacyTags(id, name, baseDuration, baseEUt, recipeTier, tag);
    }

    private static CoreModelNode createNodeFromRoleType(String id, String name, double baseDuration, double baseEUt, CoreModelTypes.Voltage recipeTier, CoreModelRoles.Type roleType, CompoundTag tag) {
        CompoundTag roleData = tag.contains("roleData", Tag.TAG_COMPOUND) ? tag.getCompound("roleData") : null;
        switch (roleType) {
            case BOUNDARY_PIN -> {
                CompoundTag pinTag = roleData != null && roleData.contains("pinType") ? roleData : tag;
                return createLegacyBoundaryPin(id, name, pinTag);
            }
            case JUNCTION -> {
                CoreModelNode node = new CoreModelNode(id, name != null ? name : "Reroute", 0.0, 0.0, CoreModelTypes.Voltage.ULV);
                CoreModelRoles.Junction junctionRole = new CoreModelRoles.Junction();
                junctionRole.deserializeRoleNBT(tag);
                if (roleData != null) junctionRole.deserializeRoleNBT(roleData);
                node.setRole(junctionRole);
                node.setCardWidth(32);
                node.setCardHeight(32);
                return node;
            }
            case MODULE -> {
                CoreModelNode node = new CoreModelNode(id, name, baseDuration, baseEUt, recipeTier);
                CoreModelRoles.SubPage moduleRole = new CoreModelRoles.SubPage();
                moduleRole.deserializeRoleNBT(tag);
                if (roleData != null) moduleRole.deserializeRoleNBT(roleData);
                node.setRole(moduleRole);
                return node;
            }
            case MACHINE -> {
                CoreModelNode node = new CoreModelNode(id, name, baseDuration, baseEUt, recipeTier);
                CoreModelRoles.Machine machineRole = new CoreModelRoles.Machine(baseDuration, baseEUt, recipeTier);
                machineRole.deserializeRoleNBT(tag);
                if (roleData != null) machineRole.deserializeRoleNBT(roleData);
                node.setRole(machineRole);
                return node;
            }
        }
        return new CoreModelNode(id, name, baseDuration, baseEUt, recipeTier);
    }

    private static CoreModelNode createNodeFromLegacyTags(String id, String name, double baseDuration, double baseEUt, CoreModelTypes.Voltage recipeTier, CompoundTag tag) {
        if (tag.contains("pinType")) {
            return createLegacyBoundaryPin(id, name, tag);
        }
        if (tag.getBoolean("isReroute")) {
            CoreModelNode node = new CoreModelNode(id, name != null ? name : "Reroute", 0.0, 0.0, CoreModelTypes.Voltage.ULV);
            CoreModelRoles.Junction junctionRole = new CoreModelRoles.Junction();
            junctionRole.deserializeRoleNBT(tag);
            node.setRole(junctionRole);
            node.setCardWidth(32);
            node.setCardHeight(32);
            return node;
        }
        if (tag.getBoolean("isModule")) {
            CoreModelNode node = new CoreModelNode(id, name, baseDuration, baseEUt, recipeTier);
            CoreModelRoles.SubPage moduleRole = new CoreModelRoles.SubPage();
            moduleRole.deserializeRoleNBT(tag);
            node.setRole(moduleRole);
            return node;
        }
        CoreModelNode node = new CoreModelNode(id, name, baseDuration, baseEUt, recipeTier);
        if (node.isMachine()) {
            node.asMachine().deserializeRoleNBT(tag);
        }
        return node;
    }

    private static CoreModelNode createLegacyBoundaryPin(String id, String name, CompoundTag tag) {
        String pType = tag.getString("pinType");
        String pLabel = tag.contains("pinLabel") && !tag.getString("pinLabel").isEmpty()
                ? tag.getString("pinLabel")
                : (name != null && !name.isEmpty() ? name : ("OUTPUT".equalsIgnoreCase(pType) ? "Output Pin" : "Input Pin"));
        CoreModelRecipe.Stack bound = tag.contains("boundIngredient")
                ? CoreModelRecipe.Stack.deserializeNBT(tag.getCompound("boundIngredient"))
                : null;
        CoreModelPorts.BoundaryPin pinNode;
        if ("OUTPUT".equalsIgnoreCase(pType)) {
            pinNode = new CoreModelPorts.ModuleOutput(id, pLabel, bound);
        } else {
            pinNode = new CoreModelPorts.ModuleInput(id, pLabel, bound);
        }
        pinNode.setTargetPortIndex(tag.getInt("targetPortIndex"));
        return pinNode;
    }

    private static void restorePortLists(CoreModelNode node, CompoundTag tag) {
        if (tag.contains("inputs", Tag.TAG_LIST)) {
            node.getInputs().clear();
            ListTag inList = tag.getList("inputs", Tag.TAG_COMPOUND);
            for (int i = 0; i < inList.size(); i++) {
                node.getInputs().add(CoreModelRecipe.Stack.deserializeNBT(inList.getCompound(i)));
            }
        }
        if (tag.contains("outputs", Tag.TAG_LIST)) {
            node.getOutputs().clear();
            ListTag outList = tag.getList("outputs", Tag.TAG_COMPOUND);
            for (int i = 0; i < outList.size(); i++) {
                node.getOutputs().add(CoreModelRecipe.Stack.deserializeNBT(outList.getCompound(i)));
            }
        }
    }

    private static void restoreJunctionPorts(CoreModelNode node) {
        CoreModelRecipe.Stack bound = node.asJunction() != null ? node.asJunction().getBoundIngredient() : null;
        if (bound != null) {
            CoreModelNodeLogic.Junction.bindRerouteIngredient(node, bound);
        } else if (!node.getInputs().isEmpty()) {
            node.bindRerouteIngredient(node.getInputs().get(0));
        } else if (!node.getOutputs().isEmpty()) {
            node.bindRerouteIngredient(node.getOutputs().get(0));
        }
    }

    private static void restorePortVisibility(CoreModelNode node, CompoundTag tag) {
        if (tag.contains("hiddenInputs")) {
            for (int idx : tag.getIntArray("hiddenInputs")) {
                node.hideInputPort(idx);
            }
        }
        if (tag.contains("hiddenOutputs")) {
            for (int idx : tag.getIntArray("hiddenOutputs")) {
                node.hideOutputPort(idx);
            }
        }
        if (tag.contains("voidedOutputs")) {
            for (int idx : tag.getIntArray("voidedOutputs")) {
                node.setOutputPortVoided(idx, true);
            }
        }
    }

    private static void restoreLegacyHardwareProperties(CoreModelNode node, CompoundTag tag) {
        if (tag.contains("recipeTemperature") && !node.getProperties().hasById("ebf_temperature")) {
            node.setRecipeTemperature(tag.getInt("recipeTemperature"));
        }
        if (tag.contains("rpm") && !node.getProperties().hasById("kinetic_rpm")) {
            node.setRpm(tag.getInt("rpm"));
        }
        if (tag.contains("rotorEfficiency") && !node.getProperties().hasById("rotor_efficiency")) {
            node.setRotorEfficiency(tag.getInt("rotorEfficiency"));
        }
        if (tag.contains("rotorPower") && !node.getProperties().hasById("rotor_power")) {
            node.setRotorPower(tag.getInt("rotorPower"));
        }
        if (tag.contains("rotorName") && !node.getProperties().hasById("rotor_name")) {
            node.setRotorName(tag.getString("rotorName"));
        }
        if (tag.contains("fusionStartEU") && !node.getProperties().hasById("fusion_start_eu")) {
            node.setEuToStart(tag.getLong("fusionStartEU"));
        } else if (tag.contains("euToStart") && !node.getProperties().hasById("fusion_start_eu")) {
            node.setEuToStart(tag.getLong("euToStart"));
        }
    }

    private static void reconstructLegacyBaseSpec(CoreModelNode node, CompoundTag tag) {
        CoreMods.PortProjection provider = CoreMods.findExtension(node, CoreMods.PortProjection.class).orElse(null);
        if (provider == null) {
            provider = CoreMods.getAdapterForNode(node);
        }
        List<CoreModelRecipe.Stack> coreInputs = provider != null
                ? provider.sanitizeLegacyCoreInputs(node, node.getInputs())
                : new ArrayList<>(node.getInputs());

        List<CoreModelRecipe.Stack> coreOutputs = new ArrayList<>();
        for (CoreModelRecipe.Stack out : node.getOutputs()) {
            coreOutputs.add(out.copy());
        }

        CoreModelRecipe.Spec legacySpec = new CoreModelRecipe.Spec(
                node.getId(),
                node.getRecipeCategoryId(),
                node.getBaseDurationTicks(),
                node.getBaseEUt(),
                coreInputs,
                coreOutputs
        );
        node.setBaseSpecOnly(legacySpec);
    }

    private static Set<CoreModelGraph> copyVisitedGraphs(Set<CoreModelGraph> visitedGraphs) {
        if (visitedGraphs == null) return null;
        Set<CoreModelGraph> copy = Collections.newSetFromMap(new IdentityHashMap<>());
        copy.addAll(visitedGraphs);
        return copy;
    }

    public static class Clipboard {
        private static final Clipboard INSTANCE = new Clipboard();

        public static Clipboard getInstance() {
            return INSTANCE;
        }

        public record PasteResult(
                List<CoreModelNode> nodes,
                List<CoreModelBox.Note> notes,
                List<CoreModelBox> frames,
                List<CoreModelGraph.ConnectionEdge> edges
        ) {
            public boolean isEmpty() {
                return nodes.isEmpty() && notes.isEmpty() && frames.isEmpty();
            }

            public int size() {
                return nodes.size() + notes.size() + frames.size();
            }
        }

        private CompoundTag clipboardData = null;

        private Clipboard() {}

        public boolean hasContent() {
            if (clipboardData == null) return false;
            return (clipboardData.contains("nodes", Tag.TAG_LIST) && !clipboardData.getList("nodes", Tag.TAG_COMPOUND).isEmpty())
                || (clipboardData.contains("notes", Tag.TAG_LIST) && !clipboardData.getList("notes", Tag.TAG_COMPOUND).isEmpty())
                || (clipboardData.contains("frames", Tag.TAG_LIST) && !clipboardData.getList("frames", Tag.TAG_COMPOUND).isEmpty());
        }

        public void copy(CoreModelGraph graph, Set<String> selectedNodeIds) {
            copy(graph, selectedNodeIds, Collections.emptySet(), Collections.emptySet());
        }

        public void copy(CoreModelGraph graph, Set<String> selectedNodeIds, Set<String> selectedNoteIds, Set<String> selectedFrameIds) {
            if (graph == null) {
                clipboardData = null;
                return;
            }

            List<CoreModelNode> selectedNodes = new ArrayList<>();
            Set<String> effectiveNodeIds = collectEffectiveNodeIds(graph, selectedNodeIds);

            for (CoreModelNode n : graph.getNodes()) {
                if (effectiveNodeIds.contains(n.getId())) {
                    selectedNodes.add(n);
                }
            }

            List<CoreModelBox.Note> selectedNotes = new ArrayList<>();
            if (selectedNoteIds != null) {
                for (CoreModelBox.Note note : graph.getStickyNotes()) {
                    if (selectedNoteIds.contains(note.getId())) {
                        selectedNotes.add(note);
                    }
                }
            }

            List<CoreModelBox> selectedFrames = new ArrayList<>();
            Set<String> effectiveFrameIds = new HashSet<>();
            if (selectedFrameIds != null) {
                effectiveFrameIds.addAll(selectedFrameIds);
            }
            for (CoreModelNode n : selectedNodes) {
                if (n.isCompoundNode()) {
                    CoreModelBox cFrame = graph.findCompoundFrame(n.getCompoundGroupId());
                    if (cFrame != null) {
                        effectiveFrameIds.add(cFrame.getId());
                    }
                }
            }
            for (CoreModelBox frame : graph.getFrames()) {
                if (effectiveFrameIds.contains(frame.getId())) {
                    selectedFrames.add(frame);
                }
            }

            if (selectedNodes.isEmpty() && selectedNotes.isEmpty() && selectedFrames.isEmpty()) {
                clipboardData = null;
                return;
            }

            double sumX = 0, sumY = 0;
            int count = 0;
            for (CoreModelNode n : selectedNodes) {
                sumX += n.getPosX();
                sumY += n.getPosY();
                count++;
            }
            for (CoreModelBox.Note note : selectedNotes) {
                sumX += note.getPosX();
                sumY += note.getPosY();
                count++;
            }
            for (CoreModelBox frame : selectedFrames) {
                sumX += frame.getPosX();
                sumY += frame.getPosY();
                count++;
            }

            double centerX = count > 0 ? sumX / count : 0.0;
            double centerY = count > 0 ? sumY / count : 0.0;

            CompoundTag tag = new CompoundTag();
            tag.putDouble("centerX", centerX);
            tag.putDouble("centerY", centerY);

            ListTag nodeList = new ListTag();
            for (CoreModelNode n : selectedNodes) {
                nodeList.add(n.serializeNBT());
            }
            tag.put("nodes", nodeList);

            ListTag noteList = new ListTag();
            for (CoreModelBox.Note note : selectedNotes) {
                noteList.add(note.serializeNBT());
            }
            tag.put("notes", noteList);

            ListTag frameList = new ListTag();
            for (CoreModelBox frame : selectedFrames) {
                frameList.add(frame.serializeNBT());
            }
            tag.put("frames", frameList);

            ListTag edgeList = new ListTag();
            if (!effectiveNodeIds.isEmpty()) {
                for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                    if (effectiveNodeIds.contains(edge.fromNodeId()) && effectiveNodeIds.contains(edge.toNodeId())) {
                        edgeList.add(edge.serializeNBT());
                    }
                }
            }
            tag.put("connections", edgeList);

            this.clipboardData = tag;
        }

        private Set<String> collectEffectiveNodeIds(CoreModelGraph graph, Set<String> selectedNodeIds) {
            if (selectedNodeIds == null || selectedNodeIds.isEmpty()) {
                return Collections.emptySet();
            }
            Set<String> effective = new HashSet<>(selectedNodeIds);
            for (CoreModelNode n : graph.getNodes()) {
                if (selectedNodeIds.contains(n.getId()) && n.isCompoundNode()) {
                    addCompoundSiblings(graph, n.getCompoundGroupId(), effective);
                }
            }
            return effective;
        }

        private void addCompoundSiblings(CoreModelGraph graph, String groupId, Set<String> target) {
            List<CoreModelNode> siblings = graph.findCompoundSiblingNodes(groupId);
            for (CoreModelNode sib : siblings) {
                target.add(sib.getId());
            }
        }

        public PasteResult paste(CoreModelGraph graph, double targetCanvasX, double targetCanvasY) {
            if (graph == null || !hasContent()) {
                return new PasteResult(Collections.emptyList(), Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
            }

            double origCenterX = clipboardData.getDouble("centerX");
            double origCenterY = clipboardData.getDouble("centerY");
            double offsetX = targetCanvasX - origCenterX;
            double offsetY = targetCanvasY - origCenterY;

            ListTag nodeList = clipboardData.getList("nodes", Tag.TAG_COMPOUND);
            ListTag noteList = clipboardData.getList("notes", Tag.TAG_COMPOUND);
            ListTag frameList = clipboardData.getList("frames", Tag.TAG_COMPOUND);
            ListTag edgeList = clipboardData.getList("connections", Tag.TAG_COMPOUND);

            Map<String, CoreModelNode> idMap = new HashMap<>();
            List<CoreModelNode> newNodes = new ArrayList<>();
            List<CoreModelBox.Note> newNotes = new ArrayList<>();
            List<CoreModelBox> newFrames = new ArrayList<>();

            Map<String, String> compoundGroupRemap = new HashMap<>();
            Map<String, String> compoundMasterRemap = new HashMap<>();

            for (int i = 0; i < nodeList.size(); i++) {
                CoreModelNode origNode = CoreModelNode.deserializeNBT(nodeList.getCompound(i));
                String oldId = origNode.getId();

                String newId = UUID.randomUUID().toString();
                CoreModelNode newNode = origNode.copy(newId);
                newNode.setPos(origNode.getPosX() + offsetX, origNode.getPosY() + offsetY);

                if (origNode.isCompoundNode()) {
                    String oldGroupId = origNode.getCompoundGroupId();
                    String newGroupId = compoundGroupRemap.computeIfAbsent(oldGroupId, k -> UUID.randomUUID().toString());
                    if (origNode.isCompoundMaster()) {
                        compoundMasterRemap.put(newGroupId, newId);
                    }
                }

                idMap.put(oldId, newNode);
                newNodes.add(newNode);
            }

            for (CoreModelNode newNode : newNodes) {
                if (newNode.isCompoundNode()) {
                    String oldGroupId = newNode.getCompoundGroupId();
                    String newGroupId = compoundGroupRemap.get(oldGroupId);
                    String newMasterId = compoundMasterRemap.getOrDefault(newGroupId, newNode.getId());
                    newNode.setCompoundMetadata(newGroupId, newNode.getCompoundLayerIndex(), newNode.getCompoundTotalLayers(), newMasterId);
                }
                graph.addNode(newNode);
            }

            for (int i = 0; i < noteList.size(); i++) {
                CoreModelBox.Note origNote = CoreModelBox.Note.deserializeNBT(noteList.getCompound(i));
                CoreModelBox.Note newNote = new CoreModelBox.Note(
                    UUID.randomUUID().toString(),
                    origNote.getTitle(),
                    origNote.getContent(),
                    origNote.getColor(),
                    origNote.getPosX() + offsetX,
                    origNote.getPosY() + offsetY,
                    origNote.getWidth(),
                    origNote.getHeight()
                );
                newNotes.add(newNote);
                graph.addStickyNote(newNote);
            }

            for (int i = 0; i < frameList.size(); i++) {
                CoreModelBox origFrame = CoreModelBox.deserializeNBT(frameList.getCompound(i));
                CoreModelBox newFrame = new CoreModelBox(
                    UUID.randomUUID().toString(),
                    origFrame.getTitle(),
                    origFrame.getColor(),
                    origFrame.getPosX() + offsetX,
                    origFrame.getPosY() + offsetY,
                    origFrame.getWidth(),
                    origFrame.getHeight()
                );
                newFrame.setNote(origFrame.getNote());
                if (origFrame.isCompoundFrame()) {
                    newFrame.setCompoundFrame(true);
                    String newGroupId = compoundGroupRemap.getOrDefault(origFrame.getCompoundGroupId(), origFrame.getCompoundGroupId());
                    newFrame.setCompoundGroupId(newGroupId);
                }
                if (origFrame.isSharedMachineFrame()) {
                    newFrame.setSharedMachineFrame(true);
                    newFrame.setTargetPoolCapacity(origFrame.getTargetPoolCapacity());
                }
                for (String oldNid : origFrame.getContainedNodeIds()) {
                    CoreModelNode mapped = idMap.get(oldNid);
                    if (mapped != null) {
                        newFrame.addNode(mapped.getId());
                    }
                }
                newFrames.add(newFrame);
                graph.addFrame(newFrame);
            }

            List<CoreModelGraph.ConnectionEdge> newEdges = new ArrayList<>();
            for (int i = 0; i < edgeList.size(); i++) {
                CoreModelGraph.ConnectionEdge origEdge = CoreModelGraph.ConnectionEdge.deserializeNBT(edgeList.getCompound(i));
                CoreModelNode newFrom = idMap.get(origEdge.fromNodeId());
                CoreModelNode newTo = idMap.get(origEdge.toNodeId());
                if (newFrom != null && newTo != null) {
                    graph.addConnection(newFrom.getId(), origEdge.outputIndex(), newTo.getId(), origEdge.inputIndex(), origEdge.fixedFlowLimit(), origEdge.priority());
                    newEdges.add(new CoreModelGraph.ConnectionEdge(newFrom.getId(), origEdge.outputIndex(), newTo.getId(), origEdge.inputIndex(), origEdge.fixedFlowLimit(), origEdge.priority()));
                }
            }

            return new PasteResult(newNodes, newNotes, newFrames, newEdges);
        }
    }
}
