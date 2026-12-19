package com.gtceu.calcboard;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/**
 * Handles board graph mutations, user editing commands, and element creation workflows.
 */
public class ClientGuiActions {
    private final ClientGuiScreen screen;

    public ClientGuiActions(ClientGuiScreen screen) {
        this.screen = screen;
    }

    public void addNode(ApiModelNode node) {
        ApiStoragePages.Page activePage = ApiStorage.getInstance().getActivePage();
        Provisioning.provision(node, activePage);
        screen.getGraph().addNode(node);
        screen.rebuildWidgets();
        ClientTutorial.getInstance().onNodeAdded(node);
        ClientWebIcons.Prewarmer.getInstance().enqueue(node);
    }

    public void batchApplyPageTargetVoltage() {
        ApiStoragePages.Page activePage = ApiStorage.getInstance().getActivePage();
        if (activePage == null || activePage.getDefaultVoltageTier() == null) return;
        ApiModelTypes.Voltage targetTier = activePage.getDefaultVoltageTier();

        List<ApiHistoryCommands.ChangeTiers.NodeTierSnapshot> prevSnapshots = new ArrayList<>();
        List<ApiHistoryCommands.ChangeTiers.NodeTierSnapshot> newSnapshots = new ArrayList<>();

        for (ApiModelNode node : screen.getGraph().getNodes()) {
            if (node.getEnergyType() != com.gtceu.calcboard.ApiModelTypes.Energy.ELECTRIC_EU || node.isModule()) {
                continue;
            }
            ApiModelTypes.Voltage effectiveTier = resolveEffectiveTier(node, targetTier);
            if (node.isMultiblock()) {
                applyBatchMultiblock(node, effectiveTier, prevSnapshots, newSnapshots);
            } else {
                applyBatchSingleblock(node, effectiveTier, prevSnapshots, newSnapshots);
            }
        }

        if (newSnapshots.isEmpty()) return;

        screen.recordCommand(new ApiHistoryCommands.ChangeTiers(prevSnapshots, newSnapshots, targetTier));
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.page_settings.apply_success_toast", targetTier.getName(), newSnapshots.size()));
    }

    private static ApiModelTypes.Voltage resolveEffectiveTier(ApiModelNode node, ApiModelTypes.Voltage targetTier) {
        ApiModelTypes.Voltage recipeTier = node.getRecipeTier();
        ApiModelTypes.Voltage effectiveTier = targetTier;
        if (recipeTier != null && recipeTier.ordinal() > targetTier.ordinal()) {
            effectiveTier = recipeTier;
        }
        if (!node.isMultiblock()) {
            ApiMods.Adapter adapter = ApiMods.getAdapterForNode(node);
            if (adapter != null) {
                effectiveTier = adapter.sanitizeTargetTier(node, effectiveTier);
            }
        }
        return effectiveTier;
    }

    private static void applyBatchMultiblock(
            ApiModelNode node,
            ApiModelTypes.Voltage effectiveTier,
            List<ApiHistoryCommands.ChangeTiers.NodeTierSnapshot> prevSnapshots,
            List<ApiHistoryCommands.ChangeTiers.NodeTierSnapshot> newSnapshots
    ) {
        if (!isBatchApplicableMultiblock(node, effectiveTier)) return;

        var prev = ApiHistoryCommands.ChangeTiers.NodeTierSnapshot.of(node);
        CompatGregtechHatches.EnergyHatches.installDefaultEnergyHatch(node, effectiveTier);
        var next = ApiHistoryCommands.ChangeTiers.NodeTierSnapshot.of(node);
        if (node.isCompoundNode() && node.getParentGraph() != null) {
            node.getParentGraph().syncCompoundParameters(node);
        }
        prevSnapshots.add(prev);
        newSnapshots.add(next);
    }

    private static void applyBatchSingleblock(
            ApiModelNode node,
            ApiModelTypes.Voltage effectiveTier,
            List<ApiHistoryCommands.ChangeTiers.NodeTierSnapshot> prevSnapshots,
            List<ApiHistoryCommands.ChangeTiers.NodeTierSnapshot> newSnapshots
    ) {
        if (node.getTargetTier() == effectiveTier) return;

        var prev = ApiHistoryCommands.ChangeTiers.NodeTierSnapshot.of(node);
        node.setTargetTier(effectiveTier);
        ApiModelTypes.Voltage actualTier = node.getTargetTier() != null ? node.getTargetTier() : effectiveTier;
        ResourceLocation ws = com.gtceu.calcboard.ApiModelNodeLogic.Workstations.getWorkstationForTier(node, actualTier);
        if (ws != null) {
            node.setMachineIcon(ws);
        }
        node.markOverclockDirty();
        var next = ApiHistoryCommands.ChangeTiers.NodeTierSnapshot.of(node);
        if (node.isCompoundNode() && node.getParentGraph() != null) {
            node.getParentGraph().syncCompoundParameters(node);
        }
        prevSnapshots.add(prev);
        newSnapshots.add(next);
    }

    public static int countBatchApplicableNodes(ApiModelGraph graph, ApiModelTypes.Voltage targetTier) {
        if (graph == null || targetTier == null) return 0;
        int count = 0;
        for (ApiModelNode node : graph.getNodes()) {
            if (node.getEnergyType() != com.gtceu.calcboard.ApiModelTypes.Energy.ELECTRIC_EU || node.isModule()) {
                continue;
            }
            ApiModelTypes.Voltage effectiveTier = resolveEffectiveTier(node, targetTier);
            if (node.isMultiblock()) {
                if (isBatchApplicableMultiblock(node, effectiveTier)) count++;
            } else if (node.getTargetTier() != effectiveTier) {
                count++;
            }
        }
        return count;
    }

    private static boolean isBatchApplicableMultiblock(ApiModelNode node, ApiModelTypes.Voltage effectiveTier) {
        if (!com.gtceu.calcboard.CompatGregtechHatches.EnergyCalculator.requiresEnergyHatch(node)) {
            return false;
        }
        List<com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch> hatches = collectEnergyHatches(node);
        boolean hasSpecialHatch = hatches.stream().anyMatch(h -> h.isLaser() || h.isSubstation() || h.getAmperage() > 2);
        if (hasSpecialHatch) return false;
        return hatches.size() != 1 || hatches.get(0).getTier() != effectiveTier;
    }

    private static List<com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch> collectEnergyHatches(ApiModelNode node) {
        List<com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch> hatches = new ArrayList<>();
        for (com.gtceu.calcboard.ApiCatalogAddon a : node.getAddons()) {
            if (a instanceof com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch h) {
                hatches.add(h);
            }
        }
        return hatches;
    }

    public void removeNode(ClientGuiNode widget) {
        if (widget == null || widget.getNode() == null) return;
        ApiModelNode targetNode = widget.getNode();
        List<ApiModelNode> removedNodes = new ArrayList<>();
        List<ApiModelBox> removedFrames = new ArrayList<>();
        Set<String> targetNodeIds = new HashSet<>();

        collectRemovalTargets(targetNode, removedNodes, removedFrames, targetNodeIds);
        List<ApiModelGraph.ConnectionEdge> removedEdges = collectRemovedEdges(targetNodeIds);

        screen.getGraph().removeNode(targetNode);
        for (ApiModelNode rn : removedNodes) {
            if (rn.isModule() && rn.getSubPageId() != null) {
                com.gtceu.calcboard.ApiSolverModules.removeModuleSubPageSafely(rn.getSubPageId());
            }
        }
        recordRemovalCommands(targetNode, removedNodes, removedFrames, removedEdges);

        screen.getSelectedNodeIds().removeAll(targetNodeIds);
        screen.rebuildWidgets();
        screen.markSummaryDirty();

        for (ApiModelNode removed : removedNodes) {
            ClientTutorial.getInstance().onNodeRemoved(removed);
        }
    }

    private void collectRemovalTargets(
            ApiModelNode target,
            List<ApiModelNode> removedNodes,
            List<ApiModelBox> removedFrames,
            Set<String> targetNodeIds
    ) {
        if (target.isCompoundNode()) {
            List<ApiModelNode> siblings = screen.getGraph().findCompoundSiblingNodes(target.getCompoundGroupId());
            removedNodes.addAll(siblings);
            for (ApiModelNode sibling : siblings) {
                targetNodeIds.add(sibling.getId());
            }
            ApiModelBox cFrame = screen.getGraph().findCompoundFrame(target.getCompoundGroupId());
            if (cFrame != null) {
                removedFrames.add(cFrame);
            }
            return;
        }

        removedNodes.add(target);
        targetNodeIds.add(target.getId());
    }

    private List<ApiModelGraph.ConnectionEdge> collectRemovedEdges(Set<String> targetNodeIds) {
        List<ApiModelGraph.ConnectionEdge> removedEdges = new ArrayList<>();
        for (ApiModelGraph.ConnectionEdge edge : screen.getGraph().getConnections()) {
            if (targetNodeIds.contains(edge.fromNodeId()) || targetNodeIds.contains(edge.toNodeId())) {
                removedEdges.add(edge);
            }
        }
        return removedEdges;
    }

    private void recordRemovalCommands(
            ApiModelNode target,
            List<ApiModelNode> removedNodes,
            List<ApiModelBox> removedFrames,
            List<ApiModelGraph.ConnectionEdge> removedEdges
    ) {
        List<ApiHistory.Command> commands = new ArrayList<>();
        commands.add(new ApiHistoryCommands.RemoveNodes(removedNodes, removedEdges, "Delete " + target.getName()));
        if (!removedFrames.isEmpty()) {
            commands.add(new ApiHistoryCommands.RemoveFrames(removedFrames, "Delete compound frame"));
        }

        if (commands.size() == 1) {
            screen.recordCommand(commands.get(0));
        } else {
            screen.recordCommand(new ApiHistoryCommands.Compound(commands, "Delete compound " + target.getName()));
        }
    }

    public void flipSelectedNodes(double lastMouseX, double lastMouseY) {
        List<String> nodeIds = new ArrayList<>(screen.getSelectedNodeIds());
        if (nodeIds.isEmpty()) {
            nodeIds = findHoveredNodeIdList(lastMouseX, lastMouseY);
        }
        if (nodeIds.isEmpty()) {
            ApiModelBox hoveredFrame = findHoveredSharedFrame(lastMouseX, lastMouseY);
            if (hoveredFrame != null && screen.getFrameInteractionHandler() != null) {
                screen.getFrameInteractionHandler().flipFrame(hoveredFrame, screen);
                return;
            }
            return;
        }

        Map<String, Boolean> prevStates = new HashMap<>();
        Map<String, Boolean> newStates = new HashMap<>();
        for (String id : nodeIds) {
            ApiModelNode node = screen.getGraph().findNodeById(id);
            if (node != null) {
                prevStates.put(id, node.isFlipped());
                newStates.put(id, !node.isFlipped());
                node.setFlipped(!node.isFlipped());
            }
        }

        if (newStates.isEmpty()) return;

        screen.recordCommand(new ApiHistoryCommands.FlipNodes(prevStates, newStates));
        screen.markSummaryDirty();
        invalidateFlippedWidgets(newStates.keySet());

        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.1F));
        ClientGuiWidgets.Notice.show(Component.literal("§b⇄ ").append(Component.translatable("message.gtcalcboard.flipped_nodes", newStates.size())));
    }

    private List<String> findHoveredNodeIdList(double mouseX, double mouseY) {
        double canvasX = screen.toCanvasX(mouseX);
        double canvasY = screen.toCanvasY(mouseY);
        List<ClientGuiNode> widgets = screen.getNodeWidgets();
        for (int i = widgets.size() - 1; i >= 0; i--) {
            ClientGuiNode widget = widgets.get(i);
            if (widget.isPointInside(canvasX, canvasY)) {
                return List.of(widget.getNode().getId());
            }
        }
        return Collections.emptyList();
    }

    private ApiModelBox findHoveredSharedFrame(double mouseX, double mouseY) {
        if (screen.getGraph() == null) return null;
        double canvasX = screen.toCanvasX(mouseX);
        double canvasY = screen.toCanvasY(mouseY);
        List<ApiModelBox> frames = screen.getGraph().getFrames();
        for (int i = frames.size() - 1; i >= 0; i--) {
            ApiModelBox frame = frames.get(i);
            if (frame != null && frame.isSharedMachineFrame() && frame.isPointInside(canvasX, canvasY)) {
                return frame;
            }
        }
        return null;
    }

    private void invalidateFlippedWidgets(Set<String> affectedIds) {
        for (ClientGuiNode widget : screen.getNodeWidgets()) {
            if (affectedIds.contains(widget.getNode().getId())) {
                widget.invalidateCache();
            }
        }
    }

    public void switchMachineWorkstation(ApiModelNode node, ResourceLocation newWs) {
        switchMachineWorkstation(node, newWs, null);
    }

    public void switchMachineWorkstation(ApiModelNode node, ResourceLocation newWs, String newMachineDisplayName) {
        if (node == null || newWs == null) return;
        if (Objects.equals(node.getMachineIcon(), newWs)) return;

        ResourceLocation oldIcon = node.getMachineIcon();
        boolean oldMb = node.isMultiblock();
        int oldPar = node.getParallel();
        ApiModelTypes.SteamMode oldSteam = node.getSteamMode();
        ApiModelTypes.Voltage oldTier = node.getTargetTier();
        String oldName = node.getName();
        List<com.gtceu.calcboard.ApiCatalogAddon> oldAddons = new ArrayList<>(node.getAddons());

        com.gtceu.calcboard.ApiModelNodeLogic.HardwareSync.reconcileForMachine(node, newWs);
        ClientTutorial.getInstance().onMachineSwitched(node, newWs);

        String machineDisplayName = (newMachineDisplayName != null && !newMachineDisplayName.isBlank())
                ? newMachineDisplayName
                : com.gtceu.calcboard.ApiModelNodeLogic.Workstations.getWorkstationDisplayName(newWs);

        String newName = oldName;
        if (!node.hasCustomName()) {
            newName = computeSwitchedNodeName(oldName, machineDisplayName);
            node.setName(newName);
            syncCompoundWorkstationSwitch(node, machineDisplayName);
        }

        screen.recordCommand(new ApiHistoryCommands.SetMachineIcon(
                node, oldIcon, newWs, oldMb, oldPar, oldSteam, oldTier, oldName, newName, oldAddons
        ));
        screen.markSummaryDirty();
        screen.rebuildWidgets();

        if (screen.getMachineConfigDialog() != null && screen.getMachineConfigDialog().isVisible()) {
            screen.getMachineConfigDialog().rebind(node);
        }

        ClientGuiWidgets.Notice.show(Component.literal("§b▦ ").append(Component.translatable("message.gtcalcboard.machine_switched", machineDisplayName)));
    }

    private void syncCompoundWorkstationSwitch(ApiModelNode node, String machineDisplayName) {
        if (!node.isCompoundNode() || screen.getGraph() == null) return;
        screen.getGraph().syncCompoundParameters(node);
        for (ApiModelNode sibling : screen.getGraph().findCompoundSiblingNodes(node.getCompoundGroupId())) {
            if (!sibling.getId().equals(node.getId()) && !sibling.hasCustomName()) {
                sibling.setName(computeSwitchedNodeName(sibling.getName(), machineDisplayName));
            }
        }
    }

    public static String computeSwitchedNodeName(String oldName, String newMachineName) {
        if (newMachineName == null || newMachineName.isBlank()) {
            return oldName != null ? oldName : "";
        }
        if (oldName == null || oldName.isBlank()) {
            return newMachineName;
        }
        int parenIdx = oldName.indexOf(" (");
        if (parenIdx >= 0 && oldName.endsWith(")")) {
            String suffix = oldName.substring(parenIdx);
            return newMachineName + suffix;
        }
        return newMachineName;
    }

    public void switchNodeRecipe(ApiModelNode targetNode, ApiModelNode newRecipeTemplate) {
        if (targetNode == null || newRecipeTemplate == null) return;

        ApiHistory.Command cmd = screen.getGraph().switchNodeRecipe(targetNode, newRecipeTemplate);
        if (cmd == null) return;

        screen.recordCommand(cmd);
        screen.markSummaryDirty();
        for (ClientGuiNode widget : screen.getNodeWidgets()) {
            if (widget.getNode().getId().equals(targetNode.getId())) {
                widget.invalidateCache();
            }
        }
        if (screen.getMachineConfigDialog() != null && screen.getMachineConfigDialog().isVisible()) {
            screen.getMachineConfigDialog().rebind(targetNode);
        }
        ClientGuiWidgets.Notice.show(Component.literal("§e⟲ ").append(Component.translatable("message.gtcalcboard.recipe_switched", targetNode.getName())));
    }

    public void swapOre(ApiSolverOres.OreSlot slot, ApiSolverOres.OreChoice ore, String oreName) {
        ApiSolverOres.Result result = new ApiSolverOres(screen.getGraph(), new ClientSearch.Source()).swap(slot, ore.material());
        if (result == null) {
            ClientGuiWidgets.Notice.show(Component.literal("§c").append(Component.translatable("message.gtcalcboard.ore_swap_failed", oreName)));
            return;
        }
        screen.recordCommand(result.command());
        if (isModuleSubPage()) {
            ApiSolverModules.syncParentModule(ApiStorage.PageRegistry.findPageForGraph(screen.getGraph()));
        }
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        if (result.leftBehind().isEmpty()) {
            ClientGuiWidgets.Notice.show(Component.literal("§a⟲ ").append(Component.translatable("message.gtcalcboard.ore_swapped", oreName, result.changedMachines())));
            return;
        }
        screen.clearSelection();
        result.leftBehind().forEach(id -> screen.selectNode(id, true));
        ClientGuiWidgets.Notice.show(Component.literal("§e⟲ ").append(Component.translatable("message.gtcalcboard.ore_swapped_partly", oreName, result.changedMachines(), result.leftBehind().size())));
    }

    public void createFrameFromSelection() {
        ApiModelGraph graph = screen.getGraph();
        List<ApiModelNode> selectedNodes = getSelectedNodesList();
        List<ApiModelBox.Note> selectedNotes = getSelectedNotesList();

        String defaultTitle = Component.translatable("gui.gtcalcboard.default_frame_name").getString();
        ApiModelBox frame;
        if (!selectedNodes.isEmpty() || !selectedNotes.isEmpty()) {
            frame = ApiModelBox.createFromElements(defaultTitle, selectedNodes, selectedNotes, ApiModelBox.COLOR_BLUE);
        } else {
            double cx = screen.toCanvasX(screen.width / 2.0) - 100;
            double cy = screen.toCanvasY(screen.height / 2.0) - 60;
            frame = new ApiModelBox(UUID.randomUUID().toString(), defaultTitle, ApiModelBox.COLOR_BLUE, cx, cy, 200, 120);
        }

        graph.addFrame(frame);
        screen.recordCommand(new ApiHistoryCommands.AddFrames(frame, "Create Group Frame"));
        screen.clearSelection();
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        screen.openFrameEditDialog(frame);
        ClientTutorial.getInstance().onGroupFramed();
        ClientGuiWidgets.Notice.show(Component.literal("§b").append(Component.translatable("message.gtcalcboard.frame_created")));
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.1F));
    }

    public void createSharedMachineFrameFromSelection() {
        ApiModelGraph graph = screen.getGraph();
        List<ApiModelNode> selectedNodes = getSelectedNodesList();

        String defaultTitle = Component.translatable("gui.gtcalcboard.default_shared_frame_name").getString();
        ApiModelBox frame;
        if (!selectedNodes.isEmpty()) {
            frame = ApiModelBox.createFromNodes(defaultTitle, selectedNodes, ApiModelBox.COLOR_EMERALD);
        } else {
            double cx = screen.toCanvasX(screen.width / 2.0) - 100;
            double cy = screen.toCanvasY(screen.height / 2.0) - 60;
            frame = new ApiModelBox(UUID.randomUUID().toString(), defaultTitle, ApiModelBox.COLOR_EMERALD, cx, cy, 200, 120);
        }
        ApiHistoryCommands.LayoutSnapshot layoutBefore = ApiHistoryCommands.LayoutSnapshot.capture(graph, frame);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);
        screen.recordCommand(new ApiHistoryCommands.RestoreLayoutOnUndo(
                new ApiHistoryCommands.AddFrames(frame, "Create Shared Machine Frame"), layoutBefore));
        screen.clearSelection();
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        ClientTutorial.getInstance().onSharedMachineFramed();
        ClientGuiWidgets.Notice.show(Component.literal("§a↔ ").append(Component.translatable("message.gtcalcboard.shared_frame_created")));
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.2F));
    }

    public void createFrameAt(double canvasX, double canvasY) {
        if (!screen.getSelectedNodeIds().isEmpty() || !screen.getSelectedNoteIds().isEmpty()) {
            createFrameFromSelection();
            return;
        }

        String defaultTitle = Component.translatable("gui.gtcalcboard.default_frame_name").getString();
        ApiModelBox frame = new ApiModelBox(UUID.randomUUID().toString(), defaultTitle, ApiModelBox.COLOR_BLUE, canvasX - 100, canvasY - 60, 200, 120);
        screen.getGraph().addFrame(frame);
        screen.recordCommand(new ApiHistoryCommands.AddFrames(frame, "Create Group Frame"));
        screen.clearSelection();
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        screen.openFrameEditDialog(frame);
        ClientTutorial.getInstance().onGroupFramed();
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.1F));
    }

    public void createNoteAt(double canvasX, double canvasY) {
        String defaultTitle = Component.translatable("gui.gtcalcboard.default_note_name").getString();
        ApiModelBox.Note note = ApiModelBox.Note.create(
                defaultTitle,
                "",
                ApiModelBox.Note.COLOR_AMBER,
                canvasX - 80, canvasY - 50
        );
        screen.getGraph().addStickyNote(note);
        screen.recordCommand(new ApiHistoryCommands.AddNotes(note, "Create Sticky Note"));
        screen.clearSelection();
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        screen.openNoteEditDialog(note);
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.1F));
    }

    public void addRerouteNodeAt(double canvasX, double canvasY) {
        ApiModelNode reroute = ApiModelNode.createReroute(canvasX - 16, canvasY - 16);
        screen.getGraph().addNode(reroute);
        screen.recordCommand(new ApiHistoryCommands.AddNodes(List.of(reroute), Collections.emptyList(), "Add Junction Node"));
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F));
    }

    public void groupNodesIntoModule(Set<String> targetNodeIds, String moduleName, ApiModelBox primaryFrame) {
        if (targetNodeIds == null || targetNodeIds.isEmpty()) return;
        ApiModelGraph graph = screen.getGraph();

        List<ApiModelNode> origNodes = new ArrayList<>(graph.getNodes());
        List<ApiModelGraph.ConnectionEdge> origEdges = new ArrayList<>(graph.getConnections());

        String name = (moduleName != null && !moduleName.trim().isEmpty()) ? moduleName.trim() : Component.translatable("gui.gtcalcboard.default_compound_name").getString();
        ApiModelNode moduleNode = graph.groupIntoModule(targetNodeIds, name, primaryFrame);

        if (moduleNode != null) {
            List<ApiModelNode> groupedNodes = new ArrayList<>();
            for (ApiModelNode n : origNodes) {
                if (!graph.getNodes().contains(n)) {
                    groupedNodes.add(n);
                }
            }
            List<ApiModelGraph.ConnectionEdge> rewires = new ArrayList<>(graph.getConnections());
            screen.recordCommand(new ApiHistoryCommands.GroupModule(groupedNodes, moduleNode, origEdges, rewires));

            screen.clearSelection();
            screen.rebuildWidgets();
            screen.markSummaryDirty();
            ClientTutorial.getInstance().onModuleGrouped();

            ClientGuiWidgets.Notice.show(Component.literal("§d▦ ").append(Component.translatable("message.gtcalcboard.group_success", String.valueOf(moduleNode.getContainedMachineCount()))));
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_STONECUTTER_TAKE_RESULT, 1.2F));
        }
    }

    public void collapseFrameIntoModule(ApiModelBox frame) {
        if (frame == null) return;
        ApiModelGraph graph = screen.getGraph();

        Set<String> nodeIds = new HashSet<>();
        for (ApiModelNode n : frame.getEnclosedNodes(graph)) {
            nodeIds.add(n.getId());
        }
        if (nodeIds.isEmpty()) {
            nodeIds.addAll(frame.getContainedNodeIds());
        }
        if (nodeIds.isEmpty()) return;

        groupNodesIntoModule(nodeIds, frame.getTitle(), frame);
    }

    public boolean isModuleSubPage() {
        ApiStoragePages.Page page = ApiStorage.PageRegistry.findPageForGraph(screen.getGraph());
        return page != null && page.isModuleSubPage();
    }

    public void addMissingModulePins() {
        if (!isModuleSubPage()) return;
        recordAddedPins(ApiSolverModules.BoundaryPins.addMissing(screen.getGraph()));
    }

    public void addModulePin(ApiModelNode node, boolean isInput, int portIndex) {
        if (!isModuleSubPage()) return;
        recordAddedPins(ApiSolverModules.BoundaryPins.addForPort(screen.getGraph(), node, isInput, portIndex));
    }

    private void recordAddedPins(ApiSolverModules.BoundaryPins.Added added) {
        if (added.isEmpty()) {
            ClientGuiWidgets.Notice.show(Component.literal("§7").append(Component.translatable("message.gtcalcboard.module_pins_none")));
            return;
        }
        screen.recordCommand(new ApiHistoryCommands.AddNodes(added.pins(), added.edges(), "Add module inputs and outputs"));
        ApiSolverModules.syncParentModule(ApiStorage.PageRegistry.findPageForGraph(screen.getGraph()));
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        ClientGuiWidgets.Notice.show(Component.literal("§a⇄ ").append(Component.translatable("message.gtcalcboard.module_pins_added", added.edges().size())));
    }

    public void bringNodeToFront(ApiModelNode node) {
        if (node == null) return;
        screen.getGraph().bringNodeToFront(node);
        List<ClientGuiNode> widgets = screen.getNodeWidgets();
        for (int i = 0; i < widgets.size(); i++) {
            if (widgets.get(i).getNode() == node) {
                ClientGuiNode widget = widgets.remove(i);
                widgets.add(widget);
                break;
            }
        }
    }

    public void undo() {
        ApiStoragePages.Page page = ApiStorage.getInstance().getActivePage();
        if (page == null) return;
        ApiHistory.Command cmd = page.getHistoryManager().undo(screen.getGraph());
        if (cmd != null) {
            screen.rebuildWidgets();
            screen.markSummaryDirty();
            ClientTutorial.getInstance().onUndo();
            ClientGuiWidgets.Notice.show(Component.literal("§e↶ ").append(Component.translatable("message.gtcalcboard.undo", cmd.getDescription())));
        }
    }

    public void redo() {
        ApiStoragePages.Page page = ApiStorage.getInstance().getActivePage();
        if (page == null) return;
        ApiHistory.Command cmd = page.getHistoryManager().redo(screen.getGraph());
        if (cmd != null) {
            screen.rebuildWidgets();
            screen.markSummaryDirty();
            ClientTutorial.getInstance().onRedo();
            ClientGuiWidgets.Notice.show(Component.literal("§a↷ ").append(Component.translatable("message.gtcalcboard.redo", cmd.getDescription())));
        }
    }

    /** Lays the page out along its wires, then fits it on screen. One undo puts it back. */
    public void arrangeBoard() {
        ApiModelGraph graph = screen.getGraph();
        if (graph == null || graph.getNodes().isEmpty()) return;
        ApiStorage storage = ApiStorage.getInstance();
        int grid = storage.isGridSnapEnabled() ? Math.max(16, storage.getGridSnapSize()) : 0;
        screen.recordCommand(ApiLayout.arrange(graph, node -> {
            ClientGuiNode widget = screen.findWidgetForNode(node);
            return widget != null && widget.getHeight() > 0 ? new double[]{widget.getWidth(), widget.getHeight()} : ApiLayout.savedSize(node);
        }, grid));
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        fitToView();
    }

    public void fitToView() {
        ApiModelGraph graph = screen.getGraph();
        if (graph == null) return;

        List<ApiModelNode> nodes = graph.getNodes();
        List<ApiModelBox> frames = graph.getFrames();
        List<ApiModelBox.Note> notes = graph.getStickyNotes();

        if (nodes.isEmpty() && frames.isEmpty() && notes.isEmpty()) {
            resetViewToDefault();
            return;
        }

        double[] bounds = calculateElementsBounds(nodes, frames, notes);
        if (bounds == null) return;

        applyViewBounds(bounds[0], bounds[1], bounds[2], bounds[3]);
    }

    private void resetViewToDefault() {
        screen.setPanX(40.0);
        screen.setPanY(40.0);
        screen.setZoom(1.0);
        ClientGuiScreen.lastPanX = 40.0;
        ClientGuiScreen.lastPanY = 40.0;
        ClientGuiScreen.lastZoom = 1.0;
        ApiStoragePages.Page active = ApiStorage.getInstance().getActivePage();
        if (active != null) {
            active.setPanX(40.0);
            active.setPanY(40.0);
            active.setZoom(1.0);
        }
        ClientGuiWidgets.Notice.show(Component.literal("§e⌖ ").append(Component.translatable("gui.gtcalcboard.toast.fit_view_empty")));
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F));
    }

    private double[] calculateElementsBounds(List<ApiModelNode> nodes, List<ApiModelBox> frames, List<ApiModelBox.Note> notes) {
        Set<String> selNodes = screen.getSelectedNodeIds();
        Set<String> selFrames = screen.getSelectedFrameIds();
        Set<String> selNotes = screen.getSelectedNoteIds();
        boolean hasSelection = !selNodes.isEmpty() || !selFrames.isEmpty() || !selNotes.isEmpty();

        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;

        for (ApiModelNode n : nodes) {
            if (hasSelection && !selNodes.contains(n.getId())) continue;
            minX = Math.min(minX, n.getPosX());
            minY = Math.min(minY, n.getPosY());
            maxX = Math.max(maxX, n.getPosX() + n.getCardWidth());
            maxY = Math.max(maxY, n.getPosY() + n.getCardHeight());
        }
        for (ApiModelBox f : frames) {
            if (hasSelection && !selFrames.contains(f.getId())) continue;
            minX = Math.min(minX, f.getPosX());
            minY = Math.min(minY, f.getPosY());
            maxX = Math.max(maxX, f.getPosX() + f.getWidth());
            maxY = Math.max(maxY, f.getPosY() + f.getHeight());
        }
        for (ApiModelBox.Note note : notes) {
            if (hasSelection && !selNotes.contains(note.getId())) continue;
            minX = Math.min(minX, note.getPosX());
            minY = Math.min(minY, note.getPosY());
            maxX = Math.max(maxX, note.getPosX() + note.getWidth());
            maxY = Math.max(maxY, note.getPosY() + note.getHeight());
        }

        if (minX == Double.MAX_VALUE) {
            for (ApiModelNode n : nodes) {
                minX = Math.min(minX, n.getPosX());
                minY = Math.min(minY, n.getPosY());
                maxX = Math.max(maxX, n.getPosX() + n.getCardWidth());
                maxY = Math.max(maxY, n.getPosY() + n.getCardHeight());
            }
        }

        if (minX == Double.MAX_VALUE) return null;
        return new double[]{minX, minY, maxX, maxY};
    }

    private void applyViewBounds(double minX, double minY, double maxX, double maxY) {
        double contentW = Math.max(60.0, maxX - minX);
        double contentH = Math.max(60.0, maxY - minY);
        double centerCanvasX = minX + contentW / 2.0;
        double centerCanvasY = minY + contentH / 2.0;

        double padding = 80.0;
        double availableW = Math.max(150.0, screen.width - padding * 2);
        double availableH = Math.max(150.0, screen.height - padding * 2);

        double targetZoom = Math.min(1.0, Math.min(availableW / contentW, availableH / contentH));
        targetZoom = Math.max(0.25, Math.min(1.5, targetZoom));

        double targetPanX = (screen.width / 2.0) - (centerCanvasX * targetZoom);
        double targetPanY = (screen.height / 2.0) - (centerCanvasY * targetZoom);

        screen.setPanX(targetPanX);
        screen.setPanY(targetPanY);
        screen.setZoom(targetZoom);
        ClientGuiScreen.lastPanX = targetPanX;
        ClientGuiScreen.lastPanY = targetPanY;
        ClientGuiScreen.lastZoom = targetZoom;

        ApiStoragePages.Page active = ApiStorage.getInstance().getActivePage();
        if (active != null) {
            active.setPanX(targetPanX);
            active.setPanY(targetPanY);
            active.setZoom(targetZoom);
        }

        ClientGuiWidgets.Notice.show(Component.literal("§b⌖ ").append(Component.translatable("gui.gtcalcboard.toast.fit_view")));
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.2F));
    }

    private List<ApiModelNode> getSelectedNodesList() {
        Set<String> ids = screen.getSelectedNodeIds();
        if (ids == null || ids.isEmpty()) return Collections.emptyList();
        List<ApiModelNode> result = new ArrayList<>();
        for (ApiModelNode n : screen.getGraph().getNodes()) {
            if (ids.contains(n.getId())) result.add(n);
        }
        return result;
    }

    private List<ApiModelBox.Note> getSelectedNotesList() {
        Set<String> ids = screen.getSelectedNoteIds();
        if (ids == null || ids.isEmpty()) return Collections.emptyList();
        List<ApiModelBox.Note> result = new ArrayList<>();
        for (ApiModelBox.Note note : screen.getGraph().getStickyNotes()) {
            if (ids.contains(note.getId())) result.add(note);
        }
        return result;
    }

    public boolean scaleLoopToSteadyState(String targetNodeId) {
        if (screen.getGraph() == null || targetNodeId == null) return false;
        ApiModelNode targetNode = screen.getGraph().findNodeById(targetNodeId);
        if (targetNode == null) return false;

        ApiSolverEfficiency.PrecomputedDampedLoopMeta meta = ApiSolverEfficiency.findDampedLoopMetaForNode(screen.getGraph(), targetNode);
        if (meta == null) return false;

        double targetEfficiency = meta.computeSteadyStateEfficiency(screen.getGraph(), null, null);
        if (targetEfficiency <= 0.0001 || targetEfficiency >= 0.9999) return false;

        List<ApiHistory.Command> subCmds = new ArrayList<>();
        int changedCount = 0;

        for (String nodeId : meta.scc()) {
            ApiModelNode n = screen.getGraph().findNodeById(nodeId);
            if (n == null || n.isReroute()) continue;
            double oldCount = n.getMachineCount();
            double newCount = Math.max(0.001, oldCount * targetEfficiency);
            if (Math.abs(oldCount - newCount) > 0.0001) {
                n.setMachineCount(newCount);
                subCmds.add(ApiHistoryCommands.ModifyProperty.machineCount(nodeId, oldCount, newCount));
                changedCount++;
            }
        }

        if (changedCount > 0) {
            screen.recordCommand(new ApiHistoryCommands.Compound(subCmds, "Scale loop to steady state"));
            screen.rebuildWidgets();
            screen.markSummaryDirty();
            ClientTutorial.getInstance().onLoopScaled();
            double sampleCount = Math.max(0.001, Math.round(targetNode.getMachineCount() * 1000.0) / 1000.0);
            String countStr = ClientGuiFormat.formatCompactNumber(sampleCount);
            ClientGuiWidgets.Notice.show(Component.literal("§b🔄 ").append(Component.translatable("message.gtcalcboard.steady_state_scaled", String.valueOf(changedCount), countStr)));
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.2F));
            return true;
        }
        return false;
    }

    /**
     * Orchestrates automatic voltage tier and energy hatch provisioning when nodes are added to a board page.
     */
    public static final class Provisioning {

        private Provisioning() {}

        public static void provision(ApiModelNode node, ApiStoragePages.Page page) {
            if (node == null) return;
            ApiModelTypes.Voltage targetTier = page != null ? page.getDefaultVoltageTier() : ApiModelTypes.Voltage.LV;
            if (targetTier == null) return;
            if (node.getEnergyType() != ApiModelTypes.Energy.ELECTRIC_EU) return;

            ApiModelTypes.Voltage recipeTier = node.getRecipeTier();
            if (node.isGenerator() && node.isMultiblock() && node.getBaseEUt() > 0) {
                recipeTier = ApiModelTypes.Voltage.getTierForVoltage((long) Math.ceil(node.getBaseEUt() / 2.0));
            }
            ApiModelTypes.Voltage effectiveTier = targetTier;
            if (recipeTier != null && recipeTier.ordinal() > targetTier.ordinal()) {
                effectiveTier = recipeTier;
            }

            if (node.isMultiblock()) {
                provisionMultiblock(node, page, effectiveTier);
            } else {
                ApiMods.Adapter adapter = ApiMods.getAdapterForNode(node);
                if (adapter != null) {
                    effectiveTier = adapter.sanitizeTargetTier(node, effectiveTier);
                }
                provisionSingleblock(node, effectiveTier);
            }
        }

        private static void provisionMultiblock(ApiModelNode node, ApiStoragePages.Page page, ApiModelTypes.Voltage effectiveTier) {
            if (page != null && !page.isAutoEquipEnergyHatches()) return;

            boolean hasCustomHatch = node.getAddons().stream().anyMatch(a -> a.getCategory() == ApiCatalogAddon.Category.ENERGY_HATCH);
            if (hasCustomHatch) return;

            ResourceLocation catId = node.getRecipeCategoryId();
            if (catId != null && ApiModelPresets.getInstance().hasPreset(catId)) {
                ApiModelPresets.Preset preset = ApiModelPresets.getInstance().getPreset(catId);
                if (preset != null && preset.getAddons().stream().anyMatch(a -> a.getCategory() == ApiCatalogAddon.Category.ENERGY_HATCH)) {
                    return;
                }
            }

            CompatGregtechHatches.EnergyHatches.installDefaultEnergyHatch(node, effectiveTier);
        }

        private static void provisionSingleblock(ApiModelNode node, ApiModelTypes.Voltage effectiveTier) {
            node.setTargetTier(effectiveTier);
            ApiModelTypes.Voltage actualTier = node.getTargetTier() != null ? node.getTargetTier() : effectiveTier;
            ResourceLocation ws = ApiModelNodeLogic.Workstations.getWorkstationForTier(node, actualTier);
            if (ws != null) {
                node.setMachineIcon(ws);
            }
            node.markOverclockDirty();
        }
    }

    /**
     * Controller executing complex board actions triggered by the toolbar, hotkeys, or context menus.
     */
    public static class Toolbar {
        private final ClientGui.ScreenContext screen;

        public Toolbar(ClientGui.ScreenContext screen) {
            this.screen = screen;
        }

        private static boolean isShiftDownSafe() {
            Minecraft mc = Minecraft.getInstance();
            return mc != null && mc.getWindow() != null && Screen.hasShiftDown();
        }

        private static boolean isAltDownSafe() {
            Minecraft mc = Minecraft.getInstance();
            return mc != null && mc.getWindow() != null && Screen.hasAltDown();
        }

        private static void playUiSound(SoundEvent sound, float pitch) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getSoundManager() != null && sound != null) {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch));
            }
        }

        private static void playUiSound(Holder<SoundEvent> sound, float pitch) {
            if (sound != null && sound.isBound()) {
                playUiSound(sound.value(), pitch);
            }
        }

        public void performAutoConnect() {
            if (isShiftDownSafe()) {
                performAutoConnectWithFilter(screen, null);
            } else {
                screen.openAutoConnectDialog();
            }
        }

        public static void performAutoConnectWithFilter(ClientGui.ScreenContext screen, Set<ResourceLocation> allowedItemIds) {
            if (screen == null) return;
            ApiModelGraph graph = screen.getGraph();
            List<ApiHistory.Command> subCommands = new ArrayList<>();
            List<ApiModelGraph.ConnectionEdge> addedEdges = autoConnect(graph, subCommands, allowedItemIds);

            if (!addedEdges.isEmpty()) {
                subCommands.add(new ApiHistoryCommands.AddNodes(
                    Collections.emptyList(), addedEdges, "Auto Connect " + addedEdges.size() + " wires"
                ));
            }
            if (!subCommands.isEmpty()) {
                dispatchAutoConnectCommands(screen, subCommands, addedEdges.size());
            } else {
                ClientGuiWidgets.Notice.show(Component.literal("§c✖ ").append(Component.translatable("gui.gtcalcboard.dialog.auto_connect.no_connections")));
            }
            screen.markSummaryDirty();
        }

        private static void dispatchAutoConnectCommands(ClientGui.ScreenContext screen, List<ApiHistory.Command> subCommands, int edgeCount) {
            if (subCommands.size() == 1) {
                screen.recordCommand(subCommands.get(0));
            } else {
                screen.recordCommand(new ApiHistoryCommands.Compound(
                    subCommands, "Auto Connect " + edgeCount + " wires"
                ));
            }
            ClientGuiWidgets.Notice.show(Component.literal("§a⚡ ").append(Component.translatable("gui.gtcalcboard.toast.auto_connected", String.valueOf(edgeCount))));
            playUiSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F);
        }

        public void performAutoConnectForSelection(Set<String> targetNodeIds) {
            performAutoConnectForSelection(this.screen, targetNodeIds);
        }

        public static void performAutoConnectForSelection(ClientGui.ScreenContext screen, Set<String> targetNodeIds) {
            if (screen == null) return;
            if (targetNodeIds == null || targetNodeIds.size() < 2) return;
            ApiModelGraph graph = screen.getGraph();
            if (graph == null) return;
            List<ApiHistory.Command> subCommands = new ArrayList<>();
            List<ApiModelGraph.ConnectionEdge> addedEdges = autoConnect(graph, subCommands, null, targetNodeIds);

            if (!addedEdges.isEmpty()) {
                subCommands.add(new ApiHistoryCommands.AddNodes(
                    Collections.emptyList(), addedEdges, "Auto Connect Selection " + addedEdges.size() + " wires"
                ));
            }
            if (!subCommands.isEmpty()) {
                dispatchAutoConnectSelectionCommands(screen, subCommands, addedEdges.size());
            } else {
                ClientGuiWidgets.Notice.show(Component.literal("§c✖ ").append(Component.translatable("gui.gtcalcboard.toast.no_connections_selection")));
            }
            screen.markSummaryDirty();
        }

        private static void dispatchAutoConnectSelectionCommands(ClientGui.ScreenContext screen, List<ApiHistory.Command> subCommands, int edgeCount) {
            if (subCommands.size() == 1) {
                screen.recordCommand(subCommands.get(0));
            } else {
                screen.recordCommand(new ApiHistoryCommands.Compound(
                    subCommands, "Auto Connect Selection " + edgeCount + " wires"
                ));
            }
            ClientGuiWidgets.Notice.show(Component.literal("§a⚡ ").append(Component.translatable("gui.gtcalcboard.toast.auto_connected_selection", String.valueOf(edgeCount))));
            playUiSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F);
        }

        public static List<ApiModelGraph.ConnectionEdge> autoConnect(ApiModelGraph graph, List<ApiHistory.Command> subCommands) {
            return autoConnect(graph, subCommands, null, null);
        }

        public static List<ApiModelGraph.ConnectionEdge> autoConnect(ApiModelGraph graph, List<ApiHistory.Command> subCommands, Set<ResourceLocation> allowedItemIds) {
            return autoConnect(graph, subCommands, allowedItemIds, null);
        }

        public static List<ApiModelGraph.ConnectionEdge> autoConnect(ApiModelGraph graph, List<ApiHistory.Command> subCommands, Set<ResourceLocation> allowedItemIds, Set<String> targetNodeIds) {
            List<ApiModelGraph.ConnectionEdge> addedEdges = new ArrayList<>();
            if (graph == null) return addedEdges;

            AutoConnectGraphIndex index = AutoConnectGraphIndex.build(graph);

            for (ApiModelNode from : graph.getNodes()) {
                if (targetNodeIds != null && !targetNodeIds.contains(from.getId())) {
                    continue;
                }
                for (int outIdx = 0; outIdx < from.getOutputs().size(); outIdx++) {
                    connectOutputToGraph(graph, index, from, outIdx, allowedItemIds, targetNodeIds, addedEdges, subCommands);
                }
            }
            return addedEdges;
        }

        private static void connectOutputToGraph(ApiModelGraph graph, AutoConnectGraphIndex index, ApiModelNode from, int outIdx, Set<ResourceLocation> allowedItemIds, Set<String> targetNodeIds, List<ApiModelGraph.ConnectionEdge> addedEdges, List<ApiHistory.Command> subCommands) {
            var out = from.getOutputs().get(outIdx);

            for (ApiModelNode to : graph.getNodes()) {
                if (from == to) continue;
                if (targetNodeIds != null && !targetNodeIds.contains(to.getId())) {
                    continue;
                }
                connectOutputToNode(graph, index, from, outIdx, out, to, allowedItemIds, targetNodeIds, addedEdges, subCommands);
            }
        }

        private static void connectOutputToNode(ApiModelGraph graph, AutoConnectGraphIndex index, ApiModelNode from, int outIdx, ApiModelRecipe.Stack out, ApiModelNode to, Set<ResourceLocation> allowedItemIds, Set<String> targetNodeIds, List<ApiModelGraph.ConnectionEdge> addedEdges, List<ApiHistory.Command> subCommands) {
            for (int inIdx = 0; inIdx < to.getInputs().size(); inIdx++) {
                var in = to.getInputs().get(inIdx);
                tryConnectPortPair(graph, index, from, outIdx, out, to, inIdx, in, allowedItemIds, targetNodeIds, addedEdges, subCommands);
            }
        }

        private static void tryConnectPortPair(ApiModelGraph graph, AutoConnectGraphIndex index, ApiModelNode from, int outIdx, ApiModelRecipe.Stack out, ApiModelNode to, int inIdx, ApiModelRecipe.Stack in, Set<ResourceLocation> allowedItemIds, Set<String> targetNodeIds, List<ApiModelGraph.ConnectionEdge> addedEdges, List<ApiHistory.Command> subCommands) {
            if (!canConnectPort(graph, index, from, out, to, inIdx, in)) return;

            ResourceLocation itemKey = out.getId() != null ? out.getId() : in.getId();
            if (allowedItemIds != null && (itemKey == null || !allowedItemIds.contains(itemKey))) return;
            if (index.isPortConnected(graph, from.getId(), outIdx, to.getId(), inIdx)) return;

            boolean fromFeedsReroute = !from.isReroute() && index.isOutputFeedingReroute(graph, from.getId(), outIdx, targetNodeIds);
            if (fromFeedsReroute && !to.isReroute()) return;

            ApiModelNode targetNode = to;
            int targetInIdx = inIdx;
            if (!from.isReroute() && !to.isReroute()) {
                ApiModelNode feedingReroute = index.findFeedingRerouteNode(graph, to.getId(), inIdx);
                if (feedingReroute != null) {
                    if (targetNodeIds != null && !targetNodeIds.contains(feedingReroute.getId())) {
                        return;
                    }
                    targetNode = feedingReroute;
                    targetInIdx = 0;
                    if (index.isPortConnected(graph, from.getId(), outIdx, targetNode.getId(), targetInIdx)) {
                        return;
                    }
                }
            }

            applyPortAlternativeSelection(graph, index, to, inIdx, out, in, subCommands);

            ApiModelGraph.ConnectionEdge edge = new ApiModelGraph.ConnectionEdge(from.getId(), outIdx, targetNode.getId(), targetInIdx);
            if (!index.containsEdge(edge)) {
                graph.addConnection(from.getId(), outIdx, targetNode.getId(), targetInIdx);
                addedEdges.add(edge);
                index.addEdge(edge);
            }
        }

        private static void applyPortAlternativeSelection(ApiModelGraph graph, AutoConnectGraphIndex index, ApiModelNode to, int inIdx, ApiModelRecipe.Stack out, ApiModelRecipe.Stack in, List<ApiHistory.Command> subCommands) {
            boolean inputAlreadyFed = index.isInputPortFed(to.getId(), inIdx);
            if (inputAlreadyFed || out.equals(in) || !in.hasAlternatives() || subCommands == null) return;

            ResourceLocation oldAlt = in.getId();
            in.selectAlternative(out.getId());
            ResourceLocation newAlt = in.getId();
            if (!Objects.equals(oldAlt, newAlt)) {
                subCommands.add(new ApiHistoryCommands.SelectAlternative(
                    to.getId(), inIdx, true, oldAlt, newAlt
                ));
            }
        }

        private static final class AutoConnectGraphIndex {
            private final Map<String, List<ApiModelGraph.ConnectionEdge>> outEdges = new HashMap<>();
            private final Map<String, List<ApiModelGraph.ConnectionEdge>> inEdges = new HashMap<>();
            private final Set<ApiModelGraph.ConnectionEdge> edgeSet = new HashSet<>();

            public static AutoConnectGraphIndex build(ApiModelGraph graph) {
                AutoConnectGraphIndex index = new AutoConnectGraphIndex();
                for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
                    index.addEdge(edge);
                }
                return index;
            }

            public void addEdge(ApiModelGraph.ConnectionEdge edge) {
                edgeSet.add(edge);
                outEdges.computeIfAbsent(edge.fromNodeId() + ":" + edge.outputIndex(), k -> new ArrayList<>()).add(edge);
                inEdges.computeIfAbsent(edge.toNodeId() + ":" + edge.inputIndex(), k -> new ArrayList<>()).add(edge);
            }

            public boolean containsEdge(ApiModelGraph.ConnectionEdge edge) {
                return edgeSet.contains(edge);
            }

            public List<ApiModelGraph.ConnectionEdge> getOutEdges(String fromNodeId, int outIdx) {
                return outEdges.getOrDefault(fromNodeId + ":" + outIdx, Collections.emptyList());
            }

            public List<ApiModelGraph.ConnectionEdge> getInEdges(String toNodeId, int inIdx) {
                return inEdges.getOrDefault(toNodeId + ":" + inIdx, Collections.emptyList());
            }

            public boolean isInputPortFed(String toNodeId, int inIdx) {
                return inEdges.containsKey(toNodeId + ":" + inIdx);
            }

            public boolean isOutputFeedingReroute(ApiModelGraph graph, String fromNodeId, int outIdx) {
                return isOutputFeedingReroute(graph, fromNodeId, outIdx, null);
            }

            public boolean isOutputFeedingReroute(ApiModelGraph graph, String fromNodeId, int outIdx, Set<String> targetNodeIds) {
                for (ApiModelGraph.ConnectionEdge edge : getOutEdges(fromNodeId, outIdx)) {
                    if (targetNodeIds != null && !targetNodeIds.contains(edge.toNodeId())) {
                        continue;
                    }
                    ApiModelNode target = graph.getNode(edge.toNodeId());
                    if (target != null && target.isReroute()) return true;
                }
                return false;
            }

            public ApiModelNode findFeedingRerouteNode(ApiModelGraph graph, String toNodeId, int inIdx) {
                for (ApiModelGraph.ConnectionEdge edge : getInEdges(toNodeId, inIdx)) {
                    ApiModelNode src = graph.getNode(edge.fromNodeId());
                    if (src != null && src.isReroute()) return src;
                }
                return null;
            }

            public boolean isPortConnected(ApiModelGraph graph, String fromNodeId, int outIdx, String toNodeId, int inIdx) {
                if (fromNodeId.equals(toNodeId)) return true;
                Set<String> visited = new HashSet<>();
                Queue<String> queue = new ArrayDeque<>();

                for (ApiModelGraph.ConnectionEdge edge : getOutEdges(fromNodeId, outIdx)) {
                    if (edge.toNodeId().equals(toNodeId) && edge.inputIndex() == inIdx) return true;
                    ApiModelNode target = graph.getNode(edge.toNodeId());
                    if (target != null && target.isReroute() && visited.add(target.getId())) {
                        queue.add(target.getId());
                    }
                }

                while (!queue.isEmpty()) {
                    String currRerouteId = queue.poll();
                    for (ApiModelGraph.ConnectionEdge edge : getOutEdges(currRerouteId, 0)) {
                        if (edge.toNodeId().equals(toNodeId) && edge.inputIndex() == inIdx) return true;
                        ApiModelNode target = graph.getNode(edge.toNodeId());
                        if (target != null && target.isReroute() && visited.add(target.getId())) {
                            queue.add(target.getId());
                        }
                    }
                }
                return false;
            }
        }

        private static boolean isReachable(ApiModelGraph graph, String startNodeId, String targetNodeId) {
            if (startNodeId.equals(targetNodeId)) return true;
            Set<String> visited = new HashSet<>();
            Queue<String> queue = new ArrayDeque<>();
            queue.add(startNodeId);
            visited.add(startNodeId);

            while (!queue.isEmpty()) {
                String curr = queue.poll();
                for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
                    if (!edge.fromNodeId().equals(curr)) continue;
                    if (edge.toNodeId().equals(targetNodeId)) return true;
                    if (visited.add(edge.toNodeId())) {
                        queue.add(edge.toNodeId());
                    }
                }
            }
            return false;
        }

        private static boolean canConnectPort(ApiModelGraph graph, AutoConnectGraphIndex index, ApiModelNode from, ApiModelRecipe.Stack out, ApiModelNode to, int inIdx, ApiModelRecipe.Stack in) {
            boolean isExactMatch = out.equals(in) || Objects.equals(out.getId(), in.getId());
            if (index.isInputPortFed(to.getId(), inIdx)) {
                return isExactMatch;
            }
            if (isExactMatch) return true;
            return in.matchesOrAlternative(out) && !isReachable(graph, to.getId(), from.getId());
        }

        public void performAutoRatio() {
            boolean isShift = isShiftDownSafe();
            boolean isAlt = isAltDownSafe();
            boolean isFractionalDefault = ApiStorage.getInstance().isAutoRatioFractionalDefault();
            if (isAlt) {
                performAutoRatio(false, true);
            } else if (isShift) {
                performAutoRatio(true, false);
            } else {
                performAutoRatio(false, isFractionalDefault);
            }
        }

        /** Balances using the "Default Ratio Mode" setting, ignoring held keys so that Alt+R can use it. */
        public void performDefaultAutoRatio() {
            // Tutorial steps wait for the whole-number version.
            boolean fractional = ApiStorage.getInstance().isAutoRatioFractionalDefault() && !ClientTutorial.getInstance().isActive();
            performAutoRatio(false, fractional);
        }

        public void performAutoRatio(boolean harmonized) {
            performAutoRatio(harmonized, false);
        }

        public void performAutoRatio(boolean harmonized, boolean fractional) {
            ApiModelGraph graph = screen.getGraph();
            ApiModelNode baseNode = findAnchorNode(graph);

            Map<String, Double> oldCounts = captureMachineCounts(graph);
            ApiSolverBalance.Result result = executeAutoRatioAlgorithm(graph, baseNode, harmonized, fractional);
            recordAutoRatioHistory(graph, baseNode, oldCounts, harmonized, fractional);

            refreshWidgetsAfterAutoRatio();
            if (harmonized) {
                ClientTutorial.getInstance().onIntegerRatioTriggered();
            } else if (fractional) {
                ClientTutorial.getInstance().onFractionalRatioTriggered();
            } else {
                ClientTutorial.getInstance().onAutoRatioTriggered();
            }
            notifyAutoRatioResult(baseNode, harmonized, fractional, result);
        }

        private ApiModelNode findAnchorNode(ApiModelGraph graph) {
            if (graph == null) return null;
            ApiModelNode base = graph.findBaseNode();
            if (base == null && !graph.getNodes().isEmpty()) {
                return graph.getNodes().get(0);
            }
            return base;
        }

        private Map<String, Double> captureMachineCounts(ApiModelGraph graph) {
            Map<String, Double> counts = new HashMap<>();
            if (graph == null) return counts;
            for (ApiModelNode n : graph.getNodes()) {
                counts.put(n.getId(), n.getMachineCount());
            }
            return counts;
        }

        private ApiSolverBalance.Result executeAutoRatioAlgorithm(ApiModelGraph graph, ApiModelNode baseNode, boolean harmonized, boolean fractional) {
            if (graph == null || baseNode == null) return null;
            if (harmonized) {
                return graph.autoRatioHarmonized(baseNode);
            }
            if (fractional) {
                return graph.autoRatioFractional(baseNode);
            }
            return graph.autoRatioFromAnchor(baseNode);
        }

        private void recordAutoRatioHistory(ApiModelGraph graph, ApiModelNode baseNode, Map<String, Double> oldCounts, boolean harmonized, boolean fractional) {
            if (graph == null) return;
            List<ApiHistory.Command> subCmds = new ArrayList<>();
            for (ApiModelNode n : graph.getNodes()) {
                double oldC = oldCounts.getOrDefault(n.getId(), 1.0);
                double newC = n.getMachineCount();
                if (Math.abs(oldC - newC) > 0.0001) {
                    subCmds.add(ApiHistoryCommands.ModifyProperty.machineCount(n.getId(), oldC, newC));
                }
            }
            if (subCmds.isEmpty()) return;

            String baseName = baseNode != null ? baseNode.getName() : "Graph";
            String actionName = harmonized ? "Balance, no waste (" + baseName + ")"
                    : (fractional ? "Balance, exact (" + baseName + ")" : "Balance (" + baseName + ")");
            screen.recordCommand(new ApiHistoryCommands.Compound(subCmds, actionName));
        }

        private void refreshWidgetsAfterAutoRatio() {
            for (ClientGuiNode w : screen.getNodeWidgets()) {
                w.updateCountBuffer();
                w.invalidateCache();
            }
            screen.markSummaryDirty();
        }

        private void notifyAutoRatioResult(ApiModelNode baseNode, boolean harmonized, boolean fractional, ApiSolverBalance.Result result) {
            if (result != null && result.hasDivergence()) {
                ClientGuiWidgets.Notice.show(Component.literal("§6⚠ ").append(Component.translatable("message.gtcalcboard.auto_ratio_divergence_toast", result.divergentNodeIds().size())));
                playUiSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.8F);
                return;
            }
            String baseName = baseNode != null ? baseNode.getName() : "Graph";
            if (harmonized && baseNode != null) {
                ClientGuiWidgets.Notice.show(Component.literal("§6✨ ").append(Component.translatable("message.gtcalcboard.auto_ratio_harmonized", baseName, (int) baseNode.getMachineCount())));
                playUiSound(SoundEvents.PLAYER_LEVELUP, 1.2F);
                return;
            }
            if (fractional && baseNode != null) {
                ClientGuiWidgets.Notice.show(Component.literal("§b⚡ ").append(Component.translatable("message.gtcalcboard.auto_ratio_fractional", baseName)));
                playUiSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F);
                return;
            }
            ClientGuiWidgets.Notice.show(Component.literal("§a✔ ").append(Component.translatable("message.gtcalcboard.auto_ratio_matched", baseName)));
            playUiSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F);
        }

        public void performMaxThroughputOptimization() {
            runMaxFlow();
            ClientGuiWidgets.Notice.show(Component.literal("§6▲ ").append(Component.translatable("message.gtcalcboard.max_flow_optimized", "MAX")));
            playUiSound(SoundEvents.PLAYER_LEVELUP, 1.2F);
        }

        private void runMaxFlow() {
            ApiModelGraph graph = screen.getGraph();
            ApiModelNode baseNode = graph.findBaseNode();
            if (baseNode == null && !graph.getNodes().isEmpty()) {
                baseNode = graph.getNodes().get(0);
            }

            Map<String, Object[]> oldProps = new HashMap<>();
            for (ApiModelNode n : graph.getNodes()) {
                oldProps.put(n.getId(), new Object[]{n.getTargetTier(), n.getOverclockMode(), n.getParallel(), n.getMachineCount()});
            }

            for (ApiModelNode n : graph.getNodes()) {
                ApiModelTypes.Voltage baseTier = n.getRecipeTier();
                ApiModelTypes.Voltage targetTier = ApiModelTypes.Voltage.MAX;
                if (targetTier.ordinal() < baseTier.ordinal()) {
                    targetTier = baseTier;
                }
                n.setTargetTier(targetTier);
            }

            if (baseNode != null) {
                graph.autoRatioFromAnchor(baseNode);
            }

            List<ApiHistory.Command> subCmds = new ArrayList<>();
            for (ApiModelNode n : graph.getNodes()) {
                Object[] oldP = oldProps.get(n.getId());
                if (oldP != null) {
                    recordMaxFlowPropertyChanges(subCmds, n, oldP);
                }
            }
            if (!subCmds.isEmpty()) {
                screen.recordCommand(new ApiHistoryCommands.Compound(subCmds, "Max Flow Optimization"));
            }

            for (ClientGuiNode w : screen.getNodeWidgets()) {
                w.updateCountBuffer();
                w.invalidateCache();
            }
            screen.markSummaryDirty();

            ClientGuiWidgets.Notice.show(Component.literal("§6▲ ").append(Component.translatable("message.gtcalcboard.max_flow_optimized", "MAX")));
            playUiSound(SoundEvents.PLAYER_LEVELUP, 1.2F);
        }

        private void recordMaxFlowPropertyChanges(List<ApiHistory.Command> subCmds, ApiModelNode n, Object[] oldP) {
            if (oldP[0] != n.getTargetTier()) {
                subCmds.add(ApiHistoryCommands.ModifyProperty.targetTier(n.getId(), (ApiModelTypes.Voltage) oldP[0], n.getTargetTier()));
            }
            if (oldP[1] != n.getOverclockMode()) {
                subCmds.add(ApiHistoryCommands.ModifyProperty.overclockMode(n.getId(), (ApiModelTypes.Overclock) oldP[1], n.getOverclockMode()));
            }
            if (!oldP[2].equals(n.getParallel())) {
                subCmds.add(ApiHistoryCommands.ModifyProperty.parallel(n.getId(), (Integer) oldP[2], n.getParallel()));
            }
            if (Math.abs(((Double) oldP[3]) - n.getMachineCount()) > 0.0001) {
                subCmds.add(ApiHistoryCommands.ModifyProperty.machineCount(n.getId(), (Double) oldP[3], n.getMachineCount()));
            }
        }

        public void performGroupIntoModule() {
            ApiModelGraph graph = screen.getGraph();
            var selectedIds = screen.getSelectedNodeIds();
            boolean hasSpecificSelection = selectedIds != null && selectedIds.size() >= 2;

            if (!hasSpecificSelection && graph.getNodes().size() < 2) {
                ClientGuiWidgets.Notice.show(Component.literal("§c✖ ").append(Component.translatable("message.gtcalcboard.group_min_nodes")));
                return;
            }

            List<ApiModelNode> origNodes = new ArrayList<>(graph.getNodes());
            List<ApiModelGraph.ConnectionEdge> origEdges = new ArrayList<>(graph.getConnections());

            String defaultModuleName = Component.translatable("gui.gtcalcboard.default_compound_name").getString();
            ApiModelNode moduleNode = hasSpecificSelection 
                ? graph.groupIntoModule(selectedIds, defaultModuleName)
                : graph.groupIntoModule(defaultModuleName);

            if (moduleNode != null) {
                applyModuleGroupingResult(graph, origNodes, origEdges, moduleNode);
            }
        }

        private void applyModuleGroupingResult(ApiModelGraph graph, List<ApiModelNode> origNodes, List<ApiModelGraph.ConnectionEdge> origEdges, ApiModelNode moduleNode) {
            List<ApiModelNode> groupedNodes = new ArrayList<>();
            for (ApiModelNode n : origNodes) {
                if (!graph.getNodes().contains(n)) {
                    groupedNodes.add(n);
                }
            }
            List<ApiModelGraph.ConnectionEdge> rewires = new ArrayList<>(graph.getConnections());
            screen.recordCommand(new ApiHistoryCommands.GroupModule(groupedNodes, moduleNode, origEdges, rewires));

            screen.clearSelection();
            screen.rebuildBoardWidgets();
            screen.markSummaryDirty();
            ClientTutorial.getInstance().onModuleGrouped();

            ClientGuiWidgets.Notice.show(Component.literal("§d▦ ").append(Component.translatable("message.gtcalcboard.group_success", String.valueOf(moduleNode.getContainedMachineCount()))));
            playUiSound(SoundEvents.UI_STONECUTTER_TAKE_RESULT, 1.2F);
        }

        public void copyBlueprintToClipboard() {
            if (screen.getExportBlueprintDialog() != null) {
                screen.getExportBlueprintDialog().open();
            }
        }

        public void importBlueprintFromClipboard() {
            Minecraft mc = Minecraft.getInstance();
            String clip = mc.keyboardHandler.getClipboard();
            if (clip != null && !clip.trim().isEmpty()) {
                var pkg = ApiStorageBlueprints.Codec.importPackageFromString(clip);
                if (pkg != null && screen.getImportBlueprintDialog() != null) {
                    screen.getImportBlueprintDialog().open(pkg);
                    return;
                }
            }

            if (screen.getDiskBlueprintsDialog() != null) {
                screen.getDiskBlueprintsDialog().open();
            } else {
                ClientGuiWidgets.Notice.show(Component.literal("§c✖ ").append(Component.translatable("message.gtcalcboard.clipboard_empty")));
            }
        }

        public void openWebDashboard() {
            screen.openWebDashboard();
        }
    }
}
