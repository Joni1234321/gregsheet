package com.gtceu.calcboard;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/**
 * Board edits: adding and removing elements, frames, modules, tiers, undo/redo and the view.
 */
public class ClientGuiActions {
    private final ClientGuiScreen screen;

    public ClientGuiActions(ClientGuiScreen screen) {
        this.screen = screen;
    }

    private static void playSound(SoundEvent sound, float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch));
    }

    private static void notice(String prefix, String key, Object... args) {
        ClientGuiWidgets.Notice.show(Component.literal(prefix).append(Component.translatable(key, args)));
    }

    public void addNode(CoreModelNode node) {
        Provisioning.provision(node, CoreStorage.getInstance().pageManager.getActivePage());
        screen.getGraph().addNode(node);
        screen.rebuildWidgets();
        ClientTutorial.INSTANCE.onNodeAdded(node);
        ClientWebIcons.Prewarmer.INSTANCE.enqueue(node);
    }

    public void batchApplyPageTargetVoltage() {
        CoreStoragePages.Page activePage = CoreStorage.getInstance().pageManager.getActivePage();
        if (activePage == null || activePage.defaultVoltageTier == null) return;
        CoreModelTypes.Voltage targetTier = activePage.defaultVoltageTier;

        List<CoreHistoryCommands.ChangeTiers.NodeTierSnapshot> prevSnapshots = new ArrayList<>();
        List<CoreHistoryCommands.ChangeTiers.NodeTierSnapshot> newSnapshots = new ArrayList<>();
        for (CoreModelNode node : screen.getGraph().getNodes()) {
            if (!isTierCandidate(node)) continue;
            CoreModelTypes.Voltage effectiveTier = resolveEffectiveTier(node, targetTier);
            if (!needsTierChange(node, effectiveTier)) continue;

            var prev = CoreHistoryCommands.ChangeTiers.NodeTierSnapshot.of(node);
            if (node.isMultiblock()) {
                CompatGregtechHatches.EnergyHatches.installDefaultEnergyHatch(node, effectiveTier);
            } else {
                Provisioning.provisionSingleblock(node, effectiveTier);
            }
            var next = CoreHistoryCommands.ChangeTiers.NodeTierSnapshot.of(node);
            if (node.isCompoundNode() && node.parentGraph != null) {
                node.parentGraph.syncCompoundParameters(node);
            }
            prevSnapshots.add(prev);
            newSnapshots.add(next);
        }
        if (newSnapshots.isEmpty()) return;

        screen.recordCommand(new CoreHistoryCommands.ChangeTiers(prevSnapshots, newSnapshots, targetTier));
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F);
        ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.page_settings.apply_success_toast", targetTier.name, newSnapshots.size()));
    }

    private static boolean isTierCandidate(CoreModelNode node) {
        return node.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_EU && !node.isModule();
    }

    /** The page tier, raised to the recipe's own tier, then checked by the machine's mod for single blocks. */
    private static CoreModelTypes.Voltage resolveEffectiveTier(CoreModelNode node, CoreModelTypes.Voltage targetTier) {
        CoreModelTypes.Voltage effectiveTier = Provisioning.atLeast(targetTier, node.getRecipeTier());
        if (!node.isMultiblock()) {
            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
            if (adapter != null) effectiveTier = adapter.sanitizeTargetTier(node, effectiveTier);
        }
        return effectiveTier;
    }

    private static boolean needsTierChange(CoreModelNode node, CoreModelTypes.Voltage effectiveTier) {
        if (!node.isMultiblock()) return node.getTargetTier() != effectiveTier;
        if (!CompatGregtechHatches.EnergyCalculator.requiresEnergyHatch(node)) return false;
        List<CompatGregtechAddons.EnergyHatch> hatches = new ArrayList<>();
        for (CoreCatalogAddon a : node.getAddons()) {
            if (a instanceof CompatGregtechAddons.EnergyHatch h) hatches.add(h);
        }
        if (hatches.stream().anyMatch(h -> h.isLaser || h.isSubstation || h.amperage > 2)) return false;
        return hatches.size() != 1 || hatches.get(0).tier != effectiveTier;
    }

    public static int countBatchApplicableNodes(CoreModelGraph graph, CoreModelTypes.Voltage targetTier) {
        if (graph == null || targetTier == null) return 0;
        return (int) graph.getNodes().stream()
                .filter(node -> isTierCandidate(node) && needsTierChange(node, resolveEffectiveTier(node, targetTier)))
                .count();
    }

    public void removeNode(ClientGuiCard widget) {
        if (widget == null) return;
        CoreModelNode targetNode = widget.node;
        CoreModelGraph graph = screen.getGraph();
        List<CoreModelNode> removedNodes = new ArrayList<>();
        List<CoreModelBox> removedFrames = new ArrayList<>();
        if (targetNode.isCompoundNode()) {
            removedNodes.addAll(graph.findCompoundSiblingNodes(targetNode.getCompoundGroupId()));
            CoreModelBox cFrame = graph.findCompoundFrame(targetNode.getCompoundGroupId());
            if (cFrame != null) removedFrames.add(cFrame);
        } else {
            removedNodes.add(targetNode);
        }
        Set<String> targetNodeIds = new HashSet<>();
        removedNodes.forEach(n -> targetNodeIds.add(n.id));

        List<CoreModelGraph.ConnectionEdge> removedEdges = new ArrayList<>();
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (targetNodeIds.contains(edge.fromNodeId()) || targetNodeIds.contains(edge.toNodeId())) removedEdges.add(edge);
        }

        graph.removeNode(targetNode);
        for (CoreModelNode rn : removedNodes) {
            if (rn.isModule() && rn.getSubPageId() != null) CoreSolverModules.removeModuleSubPageSafely(rn.getSubPageId());
        }

        CoreHistory.Command removeCmd = new CoreHistoryCommands.RemoveNodes(removedNodes, removedEdges, "Delete " + targetNode.name);
        if (removedFrames.isEmpty()) {
            screen.recordCommand(removeCmd);
        } else {
            screen.recordCommand(new CoreHistoryCommands.Compound(
                    List.of(removeCmd, new CoreHistoryCommands.RemoveFrames(removedFrames, "Delete compound frame")),
                    "Delete compound " + targetNode.name));
        }

        screen.selectionModel.selectedNodeIds.removeAll(targetNodeIds);
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        removedNodes.forEach(ClientTutorial.INSTANCE::onNodeRemoved);
    }

    public void flipSelectedNodes(double lastMouseX, double lastMouseY) {
        double canvasX = screen.toCanvasX(lastMouseX);
        double canvasY = screen.toCanvasY(lastMouseY);
        List<String> nodeIds = new ArrayList<>(screen.selectionModel.selectedNodeIds);
        if (nodeIds.isEmpty()) {
            // Nothing selected: flip the hovered machine, or else the hovered shared machine frame
            List<ClientGuiCard> widgets = screen.nodeWidgets;
            for (int i = widgets.size() - 1; i >= 0 && nodeIds.isEmpty(); i--) {
                if (widgets.get(i).isPointInside(canvasX, canvasY)) nodeIds.add(widgets.get(i).node.id);
            }
        }
        if (nodeIds.isEmpty()) {
            CoreModelBox hoveredFrame = findHoveredSharedFrame(canvasX, canvasY);
            if (hoveredFrame != null && screen.canvasHandler.ctx.frames != null) {
                screen.canvasHandler.ctx.frames.flipFrame(hoveredFrame, screen);
            }
            return;
        }

        Map<String, Boolean> prevStates = new HashMap<>();
        Map<String, Boolean> newStates = new HashMap<>();
        for (String id : nodeIds) {
            CoreModelNode node = screen.getGraph().findNodeById(id);
            if (node != null) {
                prevStates.put(id, node.isFlipped);
                newStates.put(id, !node.isFlipped);
                node.isFlipped = !node.isFlipped;
            }
        }
        if (newStates.isEmpty()) return;

        screen.recordCommand(new CoreHistoryCommands.FlipNodes(prevStates, newStates));
        screen.markSummaryDirty();
        for (ClientGuiCard widget : screen.nodeWidgets) {
            if (newStates.containsKey(widget.node.id)) widget.invalidateCache();
        }
        playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.1F);
        notice("§b⇄ ", "message.gtcalcboard.flipped_nodes", newStates.size());
    }

    private CoreModelBox findHoveredSharedFrame(double canvasX, double canvasY) {
        if (screen.getGraph() == null) return null;
        List<CoreModelBox> frames = screen.getGraph().getFrames();
        for (int i = frames.size() - 1; i >= 0; i--) {
            CoreModelBox frame = frames.get(i);
            if (frame != null && frame.isSharedMachineFrame && frame.isPointInside(canvasX, canvasY)) return frame;
        }
        return null;
    }

    public void switchMachineWorkstation(CoreModelNode node, ResourceLocation newWs) {
        switchMachineWorkstation(node, newWs, null);
    }

    public void switchMachineWorkstation(CoreModelNode node, ResourceLocation newWs, String newMachineDisplayName) {
        if (node == null || newWs == null || Objects.equals(node.getMachineIcon(), newWs)) return;

        ResourceLocation oldIcon = node.getMachineIcon();
        boolean oldMb = node.isMultiblock();
        int oldPar = node.getParallel();
        CoreModelTypes.SteamMode oldSteam = node.getSteamMode();
        CoreModelTypes.Voltage oldTier = node.getTargetTier();
        String oldName = node.name;
        List<CoreCatalogAddon> oldAddons = new ArrayList<>(node.getAddons());

        CoreModelNodeLogic.HardwareSync.reconcileForMachine(node, newWs);
        ClientTutorial.INSTANCE.onMachineSwitched(node, newWs);

        String machineDisplayName = newMachineDisplayName != null && !newMachineDisplayName.isBlank()
                ? newMachineDisplayName
                : CoreModelNodeLogic.Workstations.getWorkstationDisplayName(newWs);

        String newName = oldName;
        if (!node.hasCustomName) {
            newName = computeSwitchedNodeName(oldName, machineDisplayName);
            node.setName(newName);
            CoreModelGraph graph = screen.getGraph();
            if (node.isCompoundNode() && graph != null) {
                graph.syncCompoundParameters(node);
                for (CoreModelNode sibling : graph.findCompoundSiblingNodes(node.getCompoundGroupId())) {
                    if (!sibling.id.equals(node.id) && !sibling.hasCustomName) {
                        sibling.setName(computeSwitchedNodeName(sibling.name, machineDisplayName));
                    }
                }
            }
        }

        screen.recordCommand(new CoreHistoryCommands.SetMachineIcon(node, oldIcon, newWs, oldMb, oldPar, oldSteam, oldTier, oldName, newName, oldAddons));
        screen.markSummaryDirty();
        screen.rebuildWidgets();
        rebindMachineConfig(node);
        notice("§b▦ ", "message.gtcalcboard.machine_switched", machineDisplayName);
    }

    private void rebindMachineConfig(CoreModelNode node) {
        if (screen.dialogManager.machineConfigDialog != null && screen.dialogManager.machineConfigDialog.isVisible()) {
            screen.dialogManager.machineConfigDialog.rebind(node);
        }
    }

    /** The new machine name, keeping a " (...)" suffix of the old name. */
    private static String computeSwitchedNodeName(String oldName, String newMachineName) {
        if (newMachineName == null || newMachineName.isBlank()) return oldName != null ? oldName : "";
        if (oldName == null || oldName.isBlank()) return newMachineName;
        int parenIdx = oldName.indexOf(" (");
        return parenIdx >= 0 && oldName.endsWith(")") ? newMachineName + oldName.substring(parenIdx) : newMachineName;
    }

    public void switchNodeRecipe(CoreModelNode targetNode, CoreModelNode newRecipeTemplate) {
        if (targetNode == null || newRecipeTemplate == null) return;
        CoreHistory.Command cmd = screen.getGraph().switchNodeRecipe(targetNode, newRecipeTemplate);
        if (cmd == null) return;

        screen.recordCommand(cmd);
        screen.markSummaryDirty();
        for (ClientGuiCard widget : screen.nodeWidgets) {
            if (widget.node.id.equals(targetNode.id)) widget.invalidateCache();
        }
        rebindMachineConfig(targetNode);
        notice("§e⟲ ", "message.gtcalcboard.recipe_switched", targetNode.name);
    }

    public void swapOre(CoreSolverOres.OreSlot slot, CoreSolverOres.OreChoice ore, String oreName) {
        CoreSolverOres.Result result = new CoreSolverOres(screen.getGraph(), new ClientSearch.Source()).swap(slot, ore.material());
        if (result == null) {
            notice("§c", "message.gtcalcboard.ore_swap_failed", oreName);
            return;
        }
        screen.recordCommand(result.command());
        if (isModuleSubPage()) {
            CoreSolverModules.syncParentModule(CoreStorage.PageRegistry.findPageForGraph(screen.getGraph()));
        }
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        if (result.leftBehind().isEmpty()) {
            notice("§a⟲ ", "message.gtcalcboard.ore_swapped", oreName, result.changedMachines());
            return;
        }
        screen.clearSelection();
        result.leftBehind().forEach(id -> screen.selectNode(id, true));
        notice("§e⟲ ", "message.gtcalcboard.ore_swapped_partly", oreName, result.changedMachines(), result.leftBehind().size());
    }

    /** A 200x120 frame in the middle of the screen. */
    private CoreModelBox frameAtScreenCenter(String title, int color) {
        double cx = screen.toCanvasX(screen.width / 2.0) - 100;
        double cy = screen.toCanvasY(screen.height / 2.0) - 60;
        return new CoreModelBox(UUID.randomUUID().toString(), title, color, cx, cy, 200, 120);
    }

    public void createFrameFromSelection() {
        List<CoreModelNode> selectedNodes = getSelectedNodesList();
        List<CoreModelBox.Note> selectedNotes = getSelectedNotesList();
        String defaultTitle = Component.translatable("gui.gtcalcboard.default_frame_name").getString();
        addGroupFrame(selectedNodes.isEmpty() && selectedNotes.isEmpty()
                ? frameAtScreenCenter(defaultTitle, CoreModelBox.COLOR_BLUE)
                : CoreModelBox.createFromElements(defaultTitle, selectedNodes, selectedNotes, CoreModelBox.COLOR_BLUE), true);
    }

    public void createFrameAt(double canvasX, double canvasY) {
        if (!screen.selectionModel.selectedNodeIds.isEmpty() || !screen.selectionModel.selectedNoteIds.isEmpty()) {
            createFrameFromSelection();
            return;
        }
        String defaultTitle = Component.translatable("gui.gtcalcboard.default_frame_name").getString();
        addGroupFrame(new CoreModelBox(UUID.randomUUID().toString(), defaultTitle, CoreModelBox.COLOR_BLUE, canvasX - 100, canvasY - 60, 200, 120), false);
    }

    private void addGroupFrame(CoreModelBox frame, boolean showNotice) {
        screen.getGraph().addFrame(frame);
        screen.recordCommand(new CoreHistoryCommands.AddFrames(frame, "Create Group Frame"));
        screen.clearSelection();
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        screen.dialogManager.openFrameEditDialog(frame);
        ClientTutorial.INSTANCE.onGroupFramed();
        if (showNotice) notice("§b", "message.gtcalcboard.frame_created");
        playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.1F);
    }

    public void createSharedMachineFrameFromSelection() {
        CoreModelGraph graph = screen.getGraph();
        List<CoreModelNode> selectedNodes = getSelectedNodesList();
        String defaultTitle = Component.translatable("gui.gtcalcboard.default_shared_frame_name").getString();
        CoreModelBox frame = selectedNodes.isEmpty()
                ? frameAtScreenCenter(defaultTitle, CoreModelBox.COLOR_EMERALD)
                : CoreModelBox.createFromNodes(defaultTitle, selectedNodes, CoreModelBox.COLOR_EMERALD);
        // The panel restacks machines while drawing, so the old layout is captured before the frame exists.
        CoreHistoryCommands.LayoutSnapshot layoutBefore = CoreHistoryCommands.LayoutSnapshot.capture(graph, frame);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);
        screen.recordCommand(new CoreHistoryCommands.RestoreLayoutOnUndo(
                new CoreHistoryCommands.AddFrames(frame, "Create Shared Machine Frame"), layoutBefore));
        screen.clearSelection();
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        ClientTutorial.INSTANCE.onSharedMachineFramed();
        notice("§a↔ ", "message.gtcalcboard.shared_frame_created");
        playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.2F);
    }

    public void createNoteAt(double canvasX, double canvasY) {
        String defaultTitle = Component.translatable("gui.gtcalcboard.default_note_name").getString();
        CoreModelBox.Note note = CoreModelBox.Note.create(defaultTitle, "", CoreModelBox.Note.COLOR_AMBER, canvasX - 80, canvasY - 50);
        screen.getGraph().addStickyNote(note);
        screen.recordCommand(new CoreHistoryCommands.AddNotes(note, "Create Sticky Note"));
        screen.clearSelection();
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        screen.dialogManager.openNoteEditDialog(note);
        playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.1F);
    }

    public void addRerouteNodeAt(double canvasX, double canvasY) {
        CoreModelNode reroute = CoreModelNode.createReroute(canvasX - 16, canvasY - 16);
        screen.getGraph().addNode(reroute);
        screen.recordCommand(new CoreHistoryCommands.AddNodes(List.of(reroute), Collections.emptyList(), "Add Junction Node"));
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F);
    }

    public void groupNodesIntoModule(Set<String> targetNodeIds, String moduleName, CoreModelBox primaryFrame) {
        if (targetNodeIds == null || targetNodeIds.isEmpty()) return;
        CoreModelGraph graph = screen.getGraph();
        List<CoreModelNode> origNodes = new ArrayList<>(graph.getNodes());
        List<CoreModelGraph.ConnectionEdge> origEdges = new ArrayList<>(graph.getConnections());
        String name = moduleName != null && !moduleName.trim().isEmpty() ? moduleName.trim() : Component.translatable("gui.gtcalcboard.default_compound_name").getString();
        CoreModelNode moduleNode = graph.groupIntoModule(targetNodeIds, name, primaryFrame);
        if (moduleNode != null) recordModuleGrouping(screen, graph, origNodes, origEdges, moduleNode, screen::rebuildWidgets);
    }

    /** Records the grouping for undo and tells the player; shared by the right-click menu and the toolbar. */
    private static void recordModuleGrouping(ClientGuiScreen screen, CoreModelGraph graph, List<CoreModelNode> origNodes,
                                             List<CoreModelGraph.ConnectionEdge> origEdges, CoreModelNode moduleNode, Runnable rebuild) {
        List<CoreModelNode> groupedNodes = new ArrayList<>(origNodes);
        groupedNodes.removeIf(graph.getNodes()::contains);
        screen.recordCommand(new CoreHistoryCommands.GroupModule(groupedNodes, moduleNode, origEdges, new ArrayList<>(graph.getConnections())));
        screen.clearSelection();
        rebuild.run();
        screen.markSummaryDirty();
        ClientTutorial.INSTANCE.onModuleGrouped();
        notice("§d▦ ", "message.gtcalcboard.group_success", String.valueOf(moduleNode.getContainedMachineCount()));
        playSound(SoundEvents.UI_STONECUTTER_TAKE_RESULT, 1.2F);
    }

    public void collapseFrameIntoModule(CoreModelBox frame) {
        if (frame == null) return;
        Set<String> nodeIds = new HashSet<>();
        frame.getEnclosedNodes(screen.getGraph()).forEach(n -> nodeIds.add(n.id));
        if (nodeIds.isEmpty()) nodeIds.addAll(frame.containedNodeIds);
        if (nodeIds.isEmpty()) return;
        groupNodesIntoModule(nodeIds, frame.title, frame);
    }

    public boolean isModuleSubPage() {
        CoreStoragePages.Page page = CoreStorage.PageRegistry.findPageForGraph(screen.getGraph());
        return page != null && page.isModuleSubPage();
    }

    public void addMissingModulePins() {
        if (isModuleSubPage()) recordAddedPins(CoreSolverModules.BoundaryPins.addMissing(screen.getGraph()));
    }

    public void addModulePin(CoreModelNode node, boolean isInput, int portIndex) {
        if (isModuleSubPage()) recordAddedPins(CoreSolverModules.BoundaryPins.addForPort(screen.getGraph(), node, isInput, portIndex));
    }

    private void recordAddedPins(CoreSolverModules.BoundaryPins.Added added) {
        if (added.isEmpty()) {
            notice("§7", "message.gtcalcboard.module_pins_none");
            return;
        }
        screen.recordCommand(new CoreHistoryCommands.AddNodes(added.pins(), added.edges(), "Add module inputs and outputs"));
        CoreSolverModules.syncParentModule(CoreStorage.PageRegistry.findPageForGraph(screen.getGraph()));
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        notice("§a⇄ ", "message.gtcalcboard.module_pins_added", added.edges().size());
    }

    public void bringNodeToFront(CoreModelNode node) {
        if (node == null) return;
        screen.getGraph().bringNodeToFront(node);
        List<ClientGuiCard> widgets = screen.nodeWidgets;
        for (int i = 0; i < widgets.size(); i++) {
            if (widgets.get(i).node == node) {
                widgets.add(widgets.remove(i));
                break;
            }
        }
    }

    public void undo() {
        undoOrRedo(true);
    }

    public void redo() {
        undoOrRedo(false);
    }

    private void undoOrRedo(boolean undo) {
        CoreStoragePages.Page page = CoreStorage.getInstance().pageManager.getActivePage();
        if (page == null) return;
        CoreHistory.Command cmd = undo ? page.historyManager.undo(screen.getGraph()) : page.historyManager.redo(screen.getGraph());
        if (cmd == null) return;
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        if (undo) {
            ClientTutorial.INSTANCE.onUndo();
            notice("§e↶ ", "message.gtcalcboard.undo", cmd.getDescription());
        } else {
            ClientTutorial.INSTANCE.onRedo();
            notice("§a↷ ", "message.gtcalcboard.redo", cmd.getDescription());
        }
    }

    /** Lays the page out along its wires, then fits it on screen. One undo puts it back. */
    public void arrangeBoard() {
        CoreModelGraph graph = screen.getGraph();
        if (graph == null || graph.getNodes().isEmpty()) return;
        CoreStorage storage = CoreStorage.getInstance();
        int grid = storage.isGridSnapEnabled() ? Math.max(16, storage.getGridSnapSize()) : 0;
        screen.recordCommand(CoreLayout.arrange(graph, node -> {
            ClientGuiCard widget = screen.findWidgetForNode(node);
            return widget != null && widget.getHeight() > 0 ? new double[]{widget.node.getCardWidth(), widget.getHeight()} : CoreLayout.savedSize(node);
        }, grid));
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        fitToView();
    }

    /** Fits the selection, or else the whole page, on screen. */
    public void fitToView() {
        CoreModelGraph graph = screen.getGraph();
        if (graph == null) return;
        List<CoreModelNode> nodes = graph.getNodes();
        List<CoreModelBox> frames = graph.getFrames();
        List<CoreModelBox.Note> notes = graph.getStickyNotes();

        if (nodes.isEmpty() && frames.isEmpty() && notes.isEmpty()) {
            setView(40.0, 40.0, 1.0);
            notice("§e⌖ ", "gui.gtcalcboard.toast.fit_view_empty");
            playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F);
            return;
        }

        Set<String> selNodes = screen.selectionModel.selectedNodeIds;
        Set<String> selFrames = screen.selectionModel.selectedFrameIds;
        Set<String> selNotes = screen.selectionModel.selectedNoteIds;
        boolean hasSelection = !selNodes.isEmpty() || !selFrames.isEmpty() || !selNotes.isEmpty();

        double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        for (CoreModelNode n : nodes) {
            if (!hasSelection || selNodes.contains(n.id)) grow(b, n.posX, n.posY, n.getCardWidth(), n.getDisplayHeight());
        }
        for (CoreModelBox f : frames) {
            if (!hasSelection || selFrames.contains(f.id)) grow(b, f.posX, f.posY, f.width, f.height);
        }
        for (CoreModelBox.Note note : notes) {
            if (!hasSelection || selNotes.contains(note.id)) grow(b, note.posX, note.posY, note.width, note.height);
        }
        if (b[0] == Double.MAX_VALUE) {
            for (CoreModelNode n : nodes) grow(b, n.posX, n.posY, n.getCardWidth(), n.getDisplayHeight());
        }
        if (b[0] == Double.MAX_VALUE) return;
        fitBounds(b, 1.5);
        notice("§b⌖ ", "gui.gtcalcboard.toast.fit_view");
        playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.2F);
    }

    /** Moves the view so these machines are on screen. Used by the Overview rows. */
    public void showNodes(java.util.Collection<String> nodeIds) {
        double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        for (CoreModelNode n : screen.getGraph().getNodes()) {
            if (nodeIds.contains(n.id)) grow(b, n.posX, n.posY, n.getCardWidth(), n.getDisplayHeight());
        }
        if (b[0] != Double.MAX_VALUE) fitBounds(b, 1.0);
    }

    private void fitBounds(double[] b, double maxZoom) {
        double contentW = Math.max(60.0, b[2] - b[0]);
        double contentH = Math.max(60.0, b[3] - b[1]);
        // Fit into the board area: right of the Overview, left of the Details panel, between the top and bottom bars.
        double left = screen.getCanvasLeft();
        double right = screen.width - screen.getSummaryRightOffset();
        double top = screen.getHeaderBottomY();
        double bottom = screen.height - ClientGuiWidgets.StatusBar.BAR_HEIGHT;
        double padding = 60.0;
        double availableW = Math.max(150.0, right - left - padding * 2);
        double availableH = Math.max(150.0, bottom - top - padding * 2);
        double zoom = Math.max(0.25, Math.min(maxZoom, Math.min(availableW / contentW, availableH / contentH)));
        setView((left + right) / 2.0 - (b[0] + contentW / 2.0) * zoom, (top + bottom) / 2.0 - (b[1] + contentH / 2.0) * zoom, zoom);
    }

    private static void grow(double[] b, double x, double y, double w, double h) {
        b[0] = Math.min(b[0], x);
        b[1] = Math.min(b[1], y);
        b[2] = Math.max(b[2], x + w);
        b[3] = Math.max(b[3], y + h);
    }

    private void setView(double panX, double panY, double zoom) {
        screen.setPanX(panX);
        screen.setPanY(panY);
        screen.setZoom(zoom);
        ClientGuiScreen.lastPanX = panX;
        ClientGuiScreen.lastPanY = panY;
        ClientGuiScreen.lastZoom = zoom;
        CoreStoragePages.Page active = CoreStorage.getInstance().pageManager.getActivePage();
        if (active != null) {
            active.panX = panX;
            active.panY = panY;
            active.setZoom(zoom);
        }
    }

    private List<CoreModelNode> getSelectedNodesList() {
        Set<String> ids = screen.selectionModel.selectedNodeIds;
        if (ids == null || ids.isEmpty()) return Collections.emptyList();
        return screen.getGraph().getNodes().stream().filter(n -> ids.contains(n.id)).toList();
    }

    private List<CoreModelBox.Note> getSelectedNotesList() {
        Set<String> ids = screen.selectionModel.selectedNoteIds;
        if (ids == null || ids.isEmpty()) return Collections.emptyList();
        return screen.getGraph().getStickyNotes().stream().filter(n -> ids.contains(n.id)).toList();
    }

    public boolean scaleLoopToSteadyState(String targetNodeId) {
        CoreModelGraph graph = screen.getGraph();
        if (graph == null || targetNodeId == null) return false;
        CoreModelNode targetNode = graph.findNodeById(targetNodeId);
        if (targetNode == null) return false;
        CoreSolverEfficiency.PrecomputedDampedLoopMeta meta = CoreSolverEfficiency.findDampedLoopMetaForNode(graph, targetNode);
        if (meta == null) return false;
        double targetEfficiency = meta.computeSteadyStateEfficiency(graph, null, null);
        if (targetEfficiency <= 0.0001 || targetEfficiency >= 0.9999) return false;

        List<CoreHistory.Command> subCmds = new ArrayList<>();
        for (String nodeId : meta.scc()) {
            CoreModelNode n = graph.findNodeById(nodeId);
            if (n == null || n.isJunction()) continue;
            double oldCount = n.getMachineCount();
            double newCount = Math.max(0.001, oldCount * targetEfficiency);
            if (Math.abs(oldCount - newCount) > 0.0001) {
                n.setMachineCount(newCount);
                subCmds.add(CoreHistoryCommands.ModifyProperty.machineCount(nodeId, oldCount, newCount));
            }
        }
        if (subCmds.isEmpty()) return false;

        screen.recordCommand(new CoreHistoryCommands.Compound(subCmds, "Scale loop to steady state"));
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        ClientTutorial.INSTANCE.onLoopScaled();
        double sampleCount = Math.max(0.001, Math.round(targetNode.getMachineCount() * 1000.0) / 1000.0);
        notice("§b🔄 ", "message.gtcalcboard.steady_state_scaled", String.valueOf(subCmds.size()), CoreUtil.Numbers.formatCompactNumber(sampleCount));
        playSound(SoundEvents.PLAYER_LEVELUP, 1.2F);
        return true;
    }

    /** Sets the voltage tier, or the energy hatch of a multiblock, when a machine is added to a page. */
    public static final class Provisioning {

        private Provisioning() {}

        static CoreModelTypes.Voltage atLeast(CoreModelTypes.Voltage tier, CoreModelTypes.Voltage minimum) {
            return minimum != null && minimum.ordinal() > tier.ordinal() ? minimum : tier;
        }

        public static void provision(CoreModelNode node, CoreStoragePages.Page page) {
            if (node == null) return;
            CoreModelTypes.Voltage targetTier = page != null ? page.defaultVoltageTier : CoreModelTypes.Voltage.LV;
            if (targetTier == null || node.getEnergyType() != CoreModelTypes.Energy.ELECTRIC_EU) return;

            CoreModelTypes.Voltage recipeTier = node.getRecipeTier();
            if (node.isGenerator() && node.isMultiblock() && node.getBaseEUt() > 0) {
                recipeTier = CoreModelTypes.Voltage.getTierForVoltage((long) Math.ceil(node.getBaseEUt() / 2.0));
            }
            CoreModelTypes.Voltage effectiveTier = atLeast(targetTier, recipeTier);

            if (node.isMultiblock()) {
                provisionMultiblock(node, page, effectiveTier);
            } else {
                CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
                if (adapter != null) effectiveTier = adapter.sanitizeTargetTier(node, effectiveTier);
                provisionSingleblock(node, effectiveTier);
            }
        }

        private static void provisionMultiblock(CoreModelNode node, CoreStoragePages.Page page, CoreModelTypes.Voltage effectiveTier) {
            if (page != null && !page.autoEquipEnergyHatches) return;
            if (node.getAddons().stream().anyMatch(a -> a.category == CoreCatalogAddon.Category.ENERGY_HATCH)) return;
            ResourceLocation catId = node.getRecipeCategoryId();
            if (catId != null && CoreModelPresets.INSTANCE.hasPreset(catId)) {
                CoreModelPresets.Preset preset = CoreModelPresets.INSTANCE.getPreset(catId);
                if (preset != null && preset.addons.stream().anyMatch(a -> a.category == CoreCatalogAddon.Category.ENERGY_HATCH)) return;
            }
            CompatGregtechHatches.EnergyHatches.installDefaultEnergyHatch(node, effectiveTier);
        }

        static void provisionSingleblock(CoreModelNode node, CoreModelTypes.Voltage effectiveTier) {
            node.setTargetTier(effectiveTier);
            CoreModelTypes.Voltage actualTier = node.getTargetTier() != null ? node.getTargetTier() : effectiveTier;
            ResourceLocation ws = CoreModelNodeLogic.Workstations.getWorkstationForTier(node, actualTier);
            if (ws != null) node.setMachineIcon(ws);
            node.markOverclockDirty();
        }
    }

    /** Board actions run from the toolbar, hotkeys and menus. */
    public static class Toolbar {
        private final ClientGuiScreen screen;

        public Toolbar(ClientGuiScreen screen) {
            this.screen = screen;
        }

        public void performAutoConnect() {
            if (Screen.hasShiftDown()) {
                performAutoConnectWithFilter(screen, null);
            } else {
                screen.dialogManager.openAutoConnectDialog();
            }
        }

        public static void performAutoConnectWithFilter(ClientGuiScreen screen, Set<ResourceLocation> allowedItemIds) {
            if (screen == null) return;
            runAutoConnect(screen, allowedItemIds, null, "Auto Connect ",
                    "gui.gtcalcboard.toast.auto_connected", "gui.gtcalcboard.dialog.auto_connect.no_connections");
        }

        public void performAutoConnectForSelection(Set<String> targetNodeIds) {
            performAutoConnectForSelection(this.screen, targetNodeIds);
        }

        public static void performAutoConnectForSelection(ClientGuiScreen screen, Set<String> targetNodeIds) {
            if (screen == null || targetNodeIds == null || targetNodeIds.size() < 2 || screen.getGraph() == null) return;
            runAutoConnect(screen, null, targetNodeIds, "Auto Connect Selection ",
                    "gui.gtcalcboard.toast.auto_connected_selection", "gui.gtcalcboard.toast.no_connections_selection");
        }

        private static void runAutoConnect(ClientGuiScreen screen, Set<ResourceLocation> allowedItemIds, Set<String> targetNodeIds,
                                           String label, String doneKey, String noneKey) {
            List<CoreHistory.Command> subCommands = new ArrayList<>();
            List<CoreModelGraph.ConnectionEdge> addedEdges = autoConnect(screen.getGraph(), subCommands, allowedItemIds, targetNodeIds);
            int edgeCount = addedEdges.size();
            if (!addedEdges.isEmpty()) {
                subCommands.add(new CoreHistoryCommands.AddNodes(Collections.emptyList(), addedEdges, label + edgeCount + " wires"));
            }
            if (subCommands.isEmpty()) {
                notice("§c✖ ", noneKey);
            } else {
                screen.recordCommand(subCommands.size() == 1 ? subCommands.get(0) : new CoreHistoryCommands.Compound(subCommands, label + edgeCount + " wires"));
                notice("§a⚡ ", doneKey, String.valueOf(edgeCount));
                playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F);
            }
            screen.markSummaryDirty();
        }

        public static List<CoreModelGraph.ConnectionEdge> autoConnect(CoreModelGraph graph, List<CoreHistory.Command> subCommands, Set<ResourceLocation> allowedItemIds, Set<String> targetNodeIds) {
            List<CoreModelGraph.ConnectionEdge> addedEdges = new ArrayList<>();
            if (graph == null) return addedEdges;
            AutoConnectGraphIndex index = AutoConnectGraphIndex.build(graph);

            for (CoreModelNode from : graph.getNodes()) {
                if (targetNodeIds != null && !targetNodeIds.contains(from.id)) continue;
                for (int outIdx = 0; outIdx < from.outputs.size(); outIdx++) {
                    CoreModelRecipe.Stack out = from.outputs.get(outIdx);
                    for (CoreModelNode to : graph.getNodes()) {
                        if (from == to || (targetNodeIds != null && !targetNodeIds.contains(to.id))) continue;
                        for (int inIdx = 0; inIdx < to.inputs.size(); inIdx++) {
                            tryConnectPortPair(graph, index, from, outIdx, out, to, inIdx, to.inputs.get(inIdx), allowedItemIds, targetNodeIds, addedEdges, subCommands);
                        }
                    }
                }
            }
            return addedEdges;
        }

        private static void tryConnectPortPair(CoreModelGraph graph, AutoConnectGraphIndex index, CoreModelNode from, int outIdx, CoreModelRecipe.Stack out, CoreModelNode to, int inIdx, CoreModelRecipe.Stack in, Set<ResourceLocation> allowedItemIds, Set<String> targetNodeIds, List<CoreModelGraph.ConnectionEdge> addedEdges, List<CoreHistory.Command> subCommands) {
            if (!canConnectPort(graph, index, from, out, to, inIdx, in)) return;

            ResourceLocation itemKey = out.id != null ? out.id : in.id;
            if (allowedItemIds != null && (itemKey == null || !allowedItemIds.contains(itemKey))) return;
            if (index.isPortConnected(graph, from.id, outIdx, to.id, inIdx)) return;

            boolean fromFeedsReroute = !from.isJunction() && index.isOutputFeedingReroute(graph, from.id, outIdx, targetNodeIds);
            if (fromFeedsReroute && !to.isJunction()) return;

            // When a junction already feeds this input, wire into the junction instead
            CoreModelNode targetNode = to;
            int targetInIdx = inIdx;
            if (!from.isJunction() && !to.isJunction()) {
                CoreModelNode feedingReroute = index.findFeedingRerouteNode(graph, to.id, inIdx);
                if (feedingReroute != null) {
                    if (targetNodeIds != null && !targetNodeIds.contains(feedingReroute.id)) return;
                    targetNode = feedingReroute;
                    targetInIdx = 0;
                    if (index.isPortConnected(graph, from.id, outIdx, targetNode.id, targetInIdx)) return;
                }
            }

            // Pick the matching alternative on a still unfed input
            if (!index.isInputPortFed(to.id, inIdx) && !out.equals(in) && in.hasAlternatives() && subCommands != null) {
                ResourceLocation oldAlt = in.id;
                in.selectAlternative(out.id);
                ResourceLocation newAlt = in.id;
                if (!Objects.equals(oldAlt, newAlt)) {
                    subCommands.add(new CoreHistoryCommands.SelectAlternative(to.id, inIdx, true, oldAlt, newAlt));
                }
            }

            CoreModelGraph.ConnectionEdge edge = new CoreModelGraph.ConnectionEdge(from.id, outIdx, targetNode.id, targetInIdx);
            if (!index.containsEdge(edge)) {
                graph.addConnection(from.id, outIdx, targetNode.id, targetInIdx);
                addedEdges.add(edge);
                index.addEdge(edge);
            }
        }

        private static final class AutoConnectGraphIndex {
            private final Map<String, List<CoreModelGraph.ConnectionEdge>> outEdges = new HashMap<>();
            private final Map<String, List<CoreModelGraph.ConnectionEdge>> inEdges = new HashMap<>();
            private final Set<CoreModelGraph.ConnectionEdge> edgeSet = new HashSet<>();

            static AutoConnectGraphIndex build(CoreModelGraph graph) {
                AutoConnectGraphIndex index = new AutoConnectGraphIndex();
                graph.getConnections().forEach(index::addEdge);
                return index;
            }

            void addEdge(CoreModelGraph.ConnectionEdge edge) {
                edgeSet.add(edge);
                outEdges.computeIfAbsent(edge.fromNodeId() + ":" + edge.outputIndex(), k -> new ArrayList<>()).add(edge);
                inEdges.computeIfAbsent(edge.toNodeId() + ":" + edge.inputIndex(), k -> new ArrayList<>()).add(edge);
            }

            boolean containsEdge(CoreModelGraph.ConnectionEdge edge) {
                return edgeSet.contains(edge);
            }

            List<CoreModelGraph.ConnectionEdge> getOutEdges(String fromNodeId, int outIdx) {
                return outEdges.getOrDefault(fromNodeId + ":" + outIdx, Collections.emptyList());
            }

            boolean isInputPortFed(String toNodeId, int inIdx) {
                return inEdges.containsKey(toNodeId + ":" + inIdx);
            }

            boolean isOutputFeedingReroute(CoreModelGraph graph, String fromNodeId, int outIdx, Set<String> targetNodeIds) {
                for (CoreModelGraph.ConnectionEdge edge : getOutEdges(fromNodeId, outIdx)) {
                    if (targetNodeIds != null && !targetNodeIds.contains(edge.toNodeId())) continue;
                    CoreModelNode target = graph.findNodeById(edge.toNodeId());
                    if (target != null && target.isJunction()) return true;
                }
                return false;
            }

            CoreModelNode findFeedingRerouteNode(CoreModelGraph graph, String toNodeId, int inIdx) {
                for (CoreModelGraph.ConnectionEdge edge : inEdges.getOrDefault(toNodeId + ":" + inIdx, Collections.emptyList())) {
                    CoreModelNode src = graph.findNodeById(edge.fromNodeId());
                    if (src != null && src.isJunction()) return src;
                }
                return null;
            }

            /** True if the output already reaches that input, directly or through junctions. */
            boolean isPortConnected(CoreModelGraph graph, String fromNodeId, int outIdx, String toNodeId, int inIdx) {
                if (fromNodeId.equals(toNodeId)) return true;
                Set<String> visited = new HashSet<>();
                Queue<String> queue = new ArrayDeque<>();
                List<CoreModelGraph.ConnectionEdge> edges = getOutEdges(fromNodeId, outIdx);
                while (true) {
                    for (CoreModelGraph.ConnectionEdge edge : edges) {
                        if (edge.toNodeId().equals(toNodeId) && edge.inputIndex() == inIdx) return true;
                        CoreModelNode target = graph.findNodeById(edge.toNodeId());
                        if (target != null && target.isJunction() && visited.add(target.id)) queue.add(target.id);
                    }
                    if (queue.isEmpty()) return false;
                    edges = getOutEdges(queue.poll(), 0);
                }
            }
        }

        private static boolean isReachable(CoreModelGraph graph, String startNodeId, String targetNodeId) {
            if (startNodeId.equals(targetNodeId)) return true;
            Set<String> visited = new HashSet<>(Set.of(startNodeId));
            Queue<String> queue = new ArrayDeque<>(List.of(startNodeId));
            while (!queue.isEmpty()) {
                String curr = queue.poll();
                for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                    if (!edge.fromNodeId().equals(curr)) continue;
                    if (edge.toNodeId().equals(targetNodeId)) return true;
                    if (visited.add(edge.toNodeId())) queue.add(edge.toNodeId());
                }
            }
            return false;
        }

        private static boolean canConnectPort(CoreModelGraph graph, AutoConnectGraphIndex index, CoreModelNode from, CoreModelRecipe.Stack out, CoreModelNode to, int inIdx, CoreModelRecipe.Stack in) {
            boolean isExactMatch = out.equals(in) || Objects.equals(out.id, in.id);
            if (isExactMatch || index.isInputPortFed(to.id, inIdx)) return isExactMatch;
            return in.matchesOrAlternative(out) && !isReachable(graph, to.id, from.id);
        }

        /** Alt: exact, Shift: no waste, otherwise the Default Ratio Mode setting. */
        public void performAutoRatio() {
            if (Screen.hasAltDown()) {
                performAutoRatio(false, true);
            } else if (Screen.hasShiftDown()) {
                performAutoRatio(true, false);
            } else {
                performAutoRatio(false, CoreStorage.getInstance().isAutoRatioFractionalDefault());
            }
        }

        /** Balances using the "Default Ratio Mode" setting, ignoring held keys so that Alt+R can use it. */
        public void performDefaultAutoRatio() {
            // Tutorial steps wait for the whole-number version.
            boolean fractional = CoreStorage.getInstance().isAutoRatioFractionalDefault() && !ClientTutorial.INSTANCE.active;
            performAutoRatio(false, fractional);
        }

        public void performAutoRatio(boolean harmonized, boolean fractional) {
            CoreModelGraph graph = screen.getGraph();
            CoreModelNode baseNode = graph != null ? anchorNode(graph) : null;
            CoreSolverBalance.Result result = null;

            if (graph != null) {
                Map<String, Double> oldCounts = new HashMap<>();
                graph.getNodes().forEach(n -> oldCounts.put(n.id, n.getMachineCount()));
                if (baseNode != null) {
                    result = harmonized ? CoreSolverHarmonize.autoRatioHarmonized(graph, baseNode)
                            : fractional ? CoreSolverBalance.autoRatioFromAnchor(graph, baseNode, false) : graph.autoRatioFromAnchor(baseNode);
                }
                List<CoreHistory.Command> subCmds = new ArrayList<>();
                for (CoreModelNode n : graph.getNodes()) {
                    double oldC = oldCounts.getOrDefault(n.id, 1.0);
                    if (Math.abs(oldC - n.getMachineCount()) > 0.0001) {
                        subCmds.add(CoreHistoryCommands.ModifyProperty.machineCount(n.id, oldC, n.getMachineCount()));
                    }
                }
                if (!subCmds.isEmpty()) {
                    String baseName = baseNode != null ? baseNode.name : "Graph";
                    String actionName = harmonized ? "Balance, no waste (" + baseName + ")"
                            : fractional ? "Balance, exact (" + baseName + ")" : "Balance (" + baseName + ")";
                    screen.recordCommand(new CoreHistoryCommands.Compound(subCmds, actionName));
                }
            }

            refreshCounts();
            if (harmonized) {
                ClientTutorial.INSTANCE.onIntegerRatioTriggered();
            } else if (fractional) {
                ClientTutorial.INSTANCE.onFractionalRatioTriggered();
            } else {
                ClientTutorial.INSTANCE.onAutoRatioTriggered();
            }

            String baseName = baseNode != null ? baseNode.name : "Graph";
            if (result != null && result.hasDivergence()) {
                notice("§6⚠ ", "message.gtcalcboard.auto_ratio_divergence_toast", result.divergentNodeIds().size());
                playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.8F);
            } else if (harmonized && baseNode != null) {
                notice("§6✨ ", "message.gtcalcboard.auto_ratio_harmonized", baseName, (int) baseNode.getMachineCount());
                playSound(SoundEvents.PLAYER_LEVELUP, 1.2F);
            } else if (fractional && baseNode != null) {
                notice("§b⚡ ", "message.gtcalcboard.auto_ratio_fractional", baseName);
                playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F);
            } else {
                notice("§a✔ ", "message.gtcalcboard.auto_ratio_matched", baseName);
                playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F);
            }
        }

        /** The page's base machine, or else its first machine. */
        private static CoreModelNode anchorNode(CoreModelGraph graph) {
            CoreModelNode base = graph.findBaseNode();
            return base == null && !graph.getNodes().isEmpty() ? graph.getNodes().get(0) : base;
        }

        private void refreshCounts() {
            for (ClientGuiCard w : screen.nodeWidgets) {
                w.invalidateCache();
                w.invalidateCache();
            }
            screen.markSummaryDirty();
        }

        /** Max Flow: every machine to MAX tier (or its recipe tier if higher), then Balance. */
        public void performMaxThroughputOptimization() {
            CoreModelGraph graph = screen.getGraph();
            CoreModelNode baseNode = anchorNode(graph);

            Map<String, Object[]> oldProps = new HashMap<>();
            for (CoreModelNode n : graph.getNodes()) {
                oldProps.put(n.id, new Object[]{n.getTargetTier(), n.getOverclockMode(), n.getParallel(), n.getMachineCount()});
            }
            for (CoreModelNode n : graph.getNodes()) {
                n.setTargetTier(Provisioning.atLeast(CoreModelTypes.Voltage.MAX, n.getRecipeTier()));
            }
            if (baseNode != null) graph.autoRatioFromAnchor(baseNode);

            List<CoreHistory.Command> subCmds = new ArrayList<>();
            for (CoreModelNode n : graph.getNodes()) {
                Object[] oldP = oldProps.get(n.id);
                if (oldP == null) continue;
                if (oldP[0] != n.getTargetTier()) {
                    subCmds.add(CoreHistoryCommands.ModifyProperty.targetTier(n.id, (CoreModelTypes.Voltage) oldP[0], n.getTargetTier()));
                }
                if (oldP[1] != n.getOverclockMode()) {
                    subCmds.add(CoreHistoryCommands.ModifyProperty.overclockMode(n.id, (CoreModelTypes.Overclock) oldP[1], n.getOverclockMode()));
                }
                if (!oldP[2].equals(n.getParallel())) {
                    subCmds.add(CoreHistoryCommands.ModifyProperty.parallel(n.id, (Integer) oldP[2], n.getParallel()));
                }
                if (Math.abs((Double) oldP[3] - n.getMachineCount()) > 0.0001) {
                    subCmds.add(CoreHistoryCommands.ModifyProperty.machineCount(n.id, (Double) oldP[3], n.getMachineCount()));
                }
            }
            if (!subCmds.isEmpty()) {
                screen.recordCommand(new CoreHistoryCommands.Compound(subCmds, "Max Flow Optimization"));
            }
            refreshCounts();
            notice("§6▲ ", "message.gtcalcboard.max_flow_optimized", "MAX");
            playSound(SoundEvents.PLAYER_LEVELUP, 1.2F);
        }

        public void performGroupIntoModule() {
            CoreModelGraph graph = screen.getGraph();
            var selectedIds = screen.selectionModel.selectedNodeIds;
            boolean hasSpecificSelection = selectedIds != null && selectedIds.size() >= 2;
            if (!hasSpecificSelection && graph.getNodes().size() < 2) {
                notice("§c✖ ", "message.gtcalcboard.group_min_nodes");
                return;
            }

            List<CoreModelNode> origNodes = new ArrayList<>(graph.getNodes());
            List<CoreModelGraph.ConnectionEdge> origEdges = new ArrayList<>(graph.getConnections());
            String defaultModuleName = Component.translatable("gui.gtcalcboard.default_compound_name").getString();
            CoreModelNode moduleNode = hasSpecificSelection
                    ? graph.groupIntoModule(selectedIds, defaultModuleName)
                    : graph.groupIntoModule(defaultModuleName);
            if (moduleNode != null) recordModuleGrouping(screen, graph, origNodes, origEdges, moduleNode, screen::rebuildWidgets);
        }

        public void copyBlueprintToClipboard() {
            if (screen.dialogManager.exportBlueprintDialog != null) screen.dialogManager.exportBlueprintDialog.open();
        }

        public void importBlueprintFromClipboard() {
            String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
            if (clip != null && !clip.trim().isEmpty()) {
                var pkg = CoreStorageBlueprints.Codec.importPackageFromString(clip);
                if (pkg != null && screen.dialogManager.importBlueprintDialog != null) {
                    screen.dialogManager.importBlueprintDialog.open(pkg);
                    return;
                }
            }
            if (screen.dialogManager.diskBlueprintsDialog != null) {
                screen.dialogManager.diskBlueprintsDialog.open();
            } else {
                notice("§c✖ ", "message.gtcalcboard.clipboard_empty");
            }
        }
    }
}
