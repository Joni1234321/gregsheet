package com.gtceu.calcboard.client;
import com.gtceu.calcboard.compat.*;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreSolverBalance.Counts;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreModelNode.Naming;
import com.gtceu.calcboard.core.CoreModelNode.Facing;
import com.gtceu.calcboard.core.CoreModelTypes.Side;
import java.util.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.*;
import static com.gtceu.calcboard.core.CoreUtil.Numbers.EPS;
import static com.gtceu.calcboard.core.CoreUtil.*;
import static com.gtceu.calcboard.client.ClientGui.Safety.*;
/** Board edits: adding and removing elements, Boxes, modules, tiers, undo/redo and the view. */
public class ClientGuiActions {
    private final ClientGuiScreen screen;
    public ClientGuiActions(ClientGuiScreen screen) { this.screen = screen; }
    private static void notice(String key, Object... args) { ClientGuiWidgets.Notice.show(Component.translatable(key, args)); }
    private static void problem(String key, Object... args) { ClientGuiWidgets.Notice.problem(Component.translatable(key, args)); }

    public void batchApplyPageTargetVoltage() {
        CoreStoragePages.Page activePage = CoreStorage.getInstance().pageManager.getActivePage();
        if (activePage == null || activePage.defaultVoltageTier == null) return;
        CoreModelTypes.Voltage targetTier = activePage.defaultVoltageTier;
        var before = new LinkedHashMap<String, CompoundTag>();
        int changed = 0;
        for (CoreModelNode node : screen.getGraph().getNodes()) {
            if (!isTierCandidate(node)) continue;
            CoreModelTypes.Voltage effectiveTier = resolveEffectiveTier(node, targetTier);
            if (!needsTierChange(node, effectiveTier)) continue;
            CoreHistory.SetNodes.save(before, node);
            if (node.isMultiblock()) { CompatGregtechHatches.EnergyHatches.installDefaultEnergyHatch(node, effectiveTier); }
            else { Provisioning.provisionSingleblock(node, effectiveTier); }
            if (node.isCompoundNode() && node.parentGraph != null) { node.parentGraph.syncCompoundParameters(node); }
            changed++;
        }
        if (changed == 0) return;
        screen.recordCommand(CoreHistory.SetNodes.since(screen.getGraph(), before, null, "Apply " + targetTier.name() + " to " + changed + " machines"));
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F);
        ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.page_settings.apply_success_toast", targetTier.name(), changed));
    }

    private static boolean isTierCandidate(CoreModelNode node) { return node.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_EU && !node.isModule(); }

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
        var hatches = new ArrayList<CompatGregtechAddons.EnergyHatch>();
        for (CoreCatalogAddon a : node.getAddons()) { if (a instanceof CompatGregtechAddons.EnergyHatch h) hatches.add(h); }
        if (hatches.stream().anyMatch(h -> h.kind != CompatGregtechAddons.EnergyHatch.Kind.NORMAL || h.amperage > 2)) return false;
        return hatches.size() != 1 || hatches.get(0).tier != effectiveTier;
    }

    public static int countBatchApplicableNodes(CoreModelGraph graph, CoreModelTypes.Voltage targetTier) {
        if (graph == null || targetTier == null) return 0;
        return (int) graph.getNodes().stream().filter(node -> isTierCandidate(node) && needsTierChange(node, resolveEffectiveTier(node, targetTier))).count();
    }

    public void removeNode(ClientGuiCard widget) {
        if (widget == null) return;
        CoreModelNode targetNode = widget.node;
        CoreModelGraph graph = screen.getGraph();
        var removedNodes = new ArrayList<CoreModelNode>();
        var removedBoxes = new ArrayList<CoreModelBox>();
        if (targetNode.isCompoundNode()) {
            removedNodes.addAll(graph.findCompoundSiblingNodes(targetNode.getCompoundGroupId()));
            CoreModelBox cBox = graph.findCompoundBox(targetNode.getCompoundGroupId());
            if (cBox != null) removedBoxes.add(cBox);
        }
        else { removedNodes.add(targetNode); }
        Set<String> targetNodeIds = new HashSet<>();
        removedNodes.forEach(n -> targetNodeIds.add(n.id));
        var removedEdges = new ArrayList<CoreModelGraph.ConnectionEdge>();
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) { if (targetNodeIds.contains(edge.fromNodeId()) || targetNodeIds.contains(edge.toNodeId())) removedEdges.add(edge); }
        graph.removeNode(targetNode);
        for (CoreModelNode rn : removedNodes) { if (rn.isModule() && rn.getSubPageId() != null) CoreSolverModules.removeModuleSubPageSafely(rn.getSubPageId()); }
        CoreHistory.Command removeCmd = new CoreHistory.RemoveNodes(removedNodes, removedEdges, "Delete " + targetNode.name);
        if (removedBoxes.isEmpty()) { screen.recordCommand(removeCmd); }
        else { screen.recordCommand(new CoreHistory.Compound(List.of(removeCmd, new CoreHistory.RemoveBoxes(removedBoxes, "Delete compound frame")), "Delete compound " + targetNode.name)); }
        screen.selectionModel.selectedNodeIds.removeAll(targetNodeIds);
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        removedNodes.forEach(ClientTutorial.INSTANCE::onNodeRemoved);
    }

    public void flipSelectedNodes(double lastMouseX, double lastMouseY) {
        double canvasX = screen.toCanvasX(lastMouseX);
        double canvasY = screen.toCanvasY(lastMouseY);
        var nodeIds = new ArrayList<String>(screen.selectionModel.selectedNodeIds);
        if (nodeIds.isEmpty()) {
            // Nothing selected: flip the hovered machine
            var widgets = screen.nodeWidgets;
            for (int i = widgets.size() - 1; i >= 0 && nodeIds.isEmpty(); i--) { if (widgets.get(i).isPointInside(canvasX, canvasY)) nodeIds.add(widgets.get(i).node.id); }
        }
        if (nodeIds.isEmpty()) return;
        var prevStates = new HashMap<String, Facing>();
        var newStates = new HashMap<String, Facing>();
        for (String id : nodeIds) {
            CoreModelNode node = screen.getGraph().findNodeById(id);
            if (node != null) {
                prevStates.put(id, node.facing);
                newStates.put(id, node.facing.other());
                node.facing = node.facing.other();
            }
        }
        if (newStates.isEmpty()) return;
        screen.recordCommand(new CoreHistory.FlipNodes(prevStates, newStates));
        screen.markSummaryDirty();
        for (ClientGuiCard widget : screen.nodeWidgets) { if (newStates.containsKey(widget.node.id)) widget.invalidateCache(); }
        playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.1F);
        notice("message.gtcalcboard.flipped_nodes", newStates.size());
    }

    public void switchMachineWorkstation(CoreModelNode node, ResourceLocation newWs) { switchMachineWorkstation(node, newWs, null); }

    public void switchMachineWorkstation(CoreModelNode node, ResourceLocation newWs, String newMachineDisplayName) {
        if (node == null || newWs == null || Objects.equals(node.getMachineIcon(), newWs)) return;
        var before = CoreHistory.SetNodes.save(List.of(node));
        CoreModelNodeLogic.HardwareSync.reconcileForMachine(node, newWs);
        ClientTutorial.INSTANCE.onMachineSwitched(node, newWs);
        String machineDisplayName = newMachineDisplayName != null && !newMachineDisplayName.isBlank() ? newMachineDisplayName : CoreModelNodeLogic.Workstations.getWorkstationDisplayName(newWs);
        CoreModelGraph graph = screen.getGraph();
        if (node.naming == Naming.AUTO) {
            node.setName(computeSwitchedNodeName(node.name, machineDisplayName));
            if (node.isCompoundNode() && graph != null) {
                graph.syncCompoundParameters(node);
                for (CoreModelNode sibling : graph.findCompoundSiblingNodes(node.getCompoundGroupId())) {
                    if (!sibling.id.equals(node.id) && sibling.naming == Naming.AUTO) { sibling.setName(computeSwitchedNodeName(sibling.name, machineDisplayName)); }
                }
            }
        }
        screen.recordCommand(CoreHistory.SetNodes.since(graph, before, null, "Switch machine to " + machineDisplayName));
        screen.markSummaryDirty();
        screen.rebuildWidgets();
        rebindMachineConfig(node);
        notice("message.gtcalcboard.machine_switched", machineDisplayName);
    }

    private void rebindMachineConfig(CoreModelNode node) {
        if (screen.dialogManager.machineConfigDialog != null && screen.dialogManager.machineConfigDialog.isVisible()) { screen.dialogManager.machineConfigDialog.rebind(node); }
    }

    /** The new machine name, keeping a " (...)" suffix of the old name. */
    private static String computeSwitchedNodeName(String oldName, String newMachineName) {
        if (newMachineName == null || newMachineName.isBlank()) return or(oldName, "");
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
        for (ClientGuiCard widget : screen.nodeWidgets) { if (widget.node.id.equals(targetNode.id)) widget.invalidateCache(); }
        rebindMachineConfig(targetNode);
        notice("message.gtcalcboard.recipe_switched", targetNode.name);
    }

    public void swapOre(CoreSolverOres.OreSlot slot, CoreSolverOres.OreChoice ore, String oreName) {
        CoreSolverOres.Result result = new CoreSolverOres(screen.getGraph(), new ClientSearch.Source()).swap(slot, ore.material());
        if (result == null) {
            problem("message.gtcalcboard.ore_swap_failed", oreName);
            return;
        }
        screen.recordCommand(result.command());
        if (isModuleSubPage()) { CoreSolverModules.syncParentModule(CoreStorage.PageRegistry.findPageForGraph(screen.getGraph())); }
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        if (result.leftBehind().isEmpty()) {
            notice("message.gtcalcboard.ore_swapped", oreName, result.changedMachines());
            return;
        }
        screen.clearSelection();
        result.leftBehind().forEach(id -> screen.selectNode(id, Toggle.ON));
        notice("message.gtcalcboard.ore_swapped_partly", oreName, result.changedMachines(), result.leftBehind().size());
    }

    /** Swap Ore on a module card: every machine on its page follows, or nothing changes. */
    public void swapModuleOre(CoreModelNode module, CoreSolverOres.OreSlot slot, CoreSolverOres.OreChoice ore, String oreName) {
        CoreModelGraph page = CoreSolverModules.pageGraph(module);
        if (page == null) return;
        CoreSolverOres.ModuleResult result = new CoreSolverOres(page, new ClientSearch.Source()).swapModule(screen.getGraph(), module, slot, ore.material());
        if (result.blockedBy() != null) {
            problem("message.gtcalcboard.module_ore_blocked", result.blockedBy(), oreName);
            return;
        }
        screen.recordCommand(result.command());
        if (isModuleSubPage()) { CoreSolverModules.syncParentModule(CoreStorage.PageRegistry.findPageForGraph(screen.getGraph())); }
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        if (result.cutOutside().isEmpty()) {
            notice("message.gtcalcboard.ore_swapped", oreName, result.changedMachines());
            return;
        }
        screen.clearSelection();
        result.cutOutside().forEach(id -> screen.selectNode(id, Toggle.ON));
        notice("message.gtcalcboard.module_ore_wires_cut", oreName, result.changedMachines(), result.cutOutside().size());
    }

    /** A 200x120 Box in the middle of the screen. */
    private CoreModelBox boxAtScreenCenter(String title, int color) {
        double cx = screen.toCanvasX(screen.width / 2.0) - 100;
        double cy = screen.toCanvasY(screen.height / 2.0) - 60;
        return new CoreModelBox(UUID.randomUUID().toString(), title, color, cx, cy, 200, 120);
    }

    public void createBoxFromSelection() {
        var selectedNodes = getSelectedNodesList();
        var selectedNotes = getSelectedNotesList();
        String defaultTitle = text("gui.gtcalcboard.default_frame_name");
        addGroupBox(selectedNodes.isEmpty() && selectedNotes.isEmpty() ? boxAtScreenCenter(defaultTitle, CoreModelBox.COLOR_BLUE) : CoreModelBox.createFromElements(defaultTitle, selectedNodes, selectedNotes, CoreModelBox.COLOR_BLUE), Toggle.ON);
    }

    public void createBoxAt(double canvasX, double canvasY) {
        if (!screen.selectionModel.selectedNodeIds.isEmpty() || !screen.selectionModel.selectedNoteIds.isEmpty()) {
            createBoxFromSelection();
            return;
        }
        String defaultTitle = text("gui.gtcalcboard.default_frame_name");
        addGroupBox(new CoreModelBox(UUID.randomUUID().toString(), defaultTitle, CoreModelBox.COLOR_BLUE, canvasX - 100, canvasY - 60, 200, 120), Toggle.OFF);
    }

    private void addGroupBox(CoreModelBox box, Toggle showNotice) {
        screen.getGraph().addBox(box);
        screen.recordCommand(new CoreHistory.AddBoxes(box, "Create Group Frame"));
        screen.clearSelection();
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        screen.dialogManager.openBoxEditDialog(box);
        ClientTutorial.INSTANCE.onBoxCreated();
        if (showNotice == Toggle.ON) notice("message.gtcalcboard.frame_created");
        playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.1F);
    }

    /**
     * The selected recipes take turns in one machine. They must run in the same machine; they get the tier and
     * settings of the first one, and a selected card that is already shared brings its whole group along.
     */
    public void shareSelection() {
        CoreModelGraph graph = screen.getGraph();
        var picked = getSelectedNodesList().stream().filter(n -> !n.isJunction() && !n.isModule()).toList();
        if (graph == null) return;
        var members = new LinkedHashSet<CoreModelNode>();
        for (CoreModelNode n : picked) members.addAll(graph.sharedGroup(n));
        if (members.size() < 2) {
            ClientGuiWidgets.Notice.problem(Component.translatable("message.gtcalcboard.share_pick_two"));
            return;
        }
        String group = picked.stream().filter(graph::isShared).findFirst().map(n -> n.properties.get(CoreModelProps.SHARED_GROUP)).orElse(UUID.randomUUID().toString());
        CoreModelNode first = members.iterator().next();
        ResourceLocation machine = machineOf(first);
        if (members.stream().anyMatch(n -> !Objects.equals(machineOf(n), machine))) {
            ClientGuiWidgets.Notice.problem(Component.translatable("message.gtcalcboard.share_same_machine"));
            return;
        }
        var before = CoreHistory.SetNodes.save(members);
        for (CoreModelNode n : members) n.properties.set(CoreModelProps.SHARED_GROUP, group);
        graph.syncSharedHardware(first);
        screen.recordCommand(CoreHistory.SetNodes.since(graph, before, null, "Share one machine"));
        graph.invalidatePortStatsCache();
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        ClientTutorial.INSTANCE.onShared();
        notice("message.gtcalcboard.shared", members.size());
        playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.2F);
    }

    /** The machine a recipe runs in, for telling whether two recipes can share one. */
    private static ResourceLocation machineOf(CoreModelNode n) {
        if (n.getMachineIcon() != null) return n.getMachineIcon();
        return n.getAvailableWorkstations().isEmpty() ? null : n.getAvailableWorkstations().get(0);
    }

    /** The recipes get a machine of their own again. */
    public void unshare(Collection<CoreModelNode> nodes) {
        CoreModelGraph graph = screen.getGraph();
        var shared = nodes.stream().filter(n -> !n.properties.get(CoreModelProps.SHARED_GROUP).isEmpty()).toList();
        if (graph == null || shared.isEmpty()) return;
        var before = CoreHistory.SetNodes.save(shared);
        for (CoreModelNode n : shared) n.properties.set(CoreModelProps.SHARED_GROUP, "");
        screen.recordCommand(CoreHistory.SetNodes.since(graph, before, null, "Unshare"));
        graph.invalidatePortStatsCache();
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F);
    }

    public void createNoteAt(double canvasX, double canvasY) {
        String defaultTitle = text("gui.gtcalcboard.default_note_name");
        CoreModelBox.Note note = CoreModelBox.Note.create(defaultTitle, "", CoreModelBox.Note.COLOR_AMBER, canvasX - 80, canvasY - 50);
        screen.getGraph().addStickyNote(note);
        screen.recordCommand(new CoreHistory.AddNotes(note, "Create Sticky Note"));
        screen.clearSelection();
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        screen.dialogManager.openNoteEditDialog(note);
        playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.1F);
    }

    public void addJunctionAt(double canvasX, double canvasY) {
        CoreModelNode junction = CoreModelNode.createJunction(canvasX - 16, canvasY - 16);
        screen.getGraph().addNode(junction);
        screen.recordCommand(new CoreHistory.AddNodes(List.of(junction), Collections.emptyList(), "Add Junction Node"));
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F);
    }

    /** What a slot still lacks (an input) or has left over (an output) past its wires, per second. */
    public static double missingRate(CoreModelGraph graph, CoreModelNode node, Side side, int port) {
        CoreSolver.PortFlowStats stats = side == Side.INPUT ? graph.getInputPortStats(node, port) : graph.getOutputPortStats(node, port);
        return Math.max(0.0, stats.requiredOrProducedRate() - stats.connectedRate());
    }

    /** Take from Outside (an input) or Send Out (an output): a source or drain tile wired to the slot at what it lacks or has left over, endless or a void when nothing. */
    public void addOutsideTile(CoreModelNode node, Side side, int port, CoreModelRecipe.Stack stack, double x, double y) {
        double rate = missingRate(screen.getGraph(), node, side, port);
        addWiredJunction(node, side, port, stack, x, y, side == Side.INPUT ? (rate > EPS ? CoreModelTypes.Supply.FIXED_RATE : CoreModelTypes.Supply.INFINITE) : (rate > EPS ? CoreModelTypes.Supply.FIXED_DRAIN : CoreModelTypes.Supply.VOID_SINK), rate);
    }

    /** A junction wired to a slot, the end of its wire at (x, y), as one undo step. Mode null keeps it a plain junction; rate is a fixed supply's or drain's. */
    public void addWiredJunction(CoreModelNode node, Side side, int port, CoreModelRecipe.Stack stack, double x, double y, CoreModelTypes.Supply mode, double rate) {
        CoreModelGraph graph = screen.getGraph();
        CoreModelNode junction = CoreModelNode.createJunction(x, y);
        junction.bindJunctionIngredient(stack);
        junction.setTargetBatchAmount(0.0);
        if (mode != null) junction.setSupplyMode(mode);
        if (mode == CoreModelTypes.Supply.FIXED_RATE) { junction.setExternalSupplyRate(rate); }
        else if (mode == CoreModelTypes.Supply.FIXED_DRAIN) { junction.setExternalDrainRate(rate); }
        // The junction's slot meets the wire: its output on the right edge for an input, its input on the left for an output.
        junction.setPos(side == Side.INPUT ? x - junction.getCardWidth() : x, y - junction.getDisplayHeight() / 2.0);
        graph.addNode(junction);
        CoreModelGraph.ConnectionEdge edge = side == Side.INPUT ? new CoreModelGraph.ConnectionEdge(junction.id, 0, node.id, port) : new CoreModelGraph.ConnectionEdge(node.id, port, junction.id, 0);
        graph.addConnection(edge);
        screen.recordCommand(new CoreHistory.AddNodes(List.of(junction), List.of(edge), mode == null ? "Add Junction Node" : "Add " + mode.name() + " Junction Node"));
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new CoreModelTypes.Events.Graph.JunctionInserted(graph, null, junction));
        playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F);
    }

    public void groupNodesIntoModule(Set<String> targetNodeIds, String moduleName, CoreModelBox primaryBox) {
        if (blank(targetNodeIds)) return;
        CoreModelGraph graph = screen.getGraph();
        var origNodes = new ArrayList<CoreModelNode>(graph.getNodes());
        var origEdges = new ArrayList<CoreModelGraph.ConnectionEdge>(graph.getConnections());
        String name = moduleName != null && !moduleName.trim().isEmpty() ? moduleName.trim() : text("gui.gtcalcboard.default_compound_name");
        CoreModelNode moduleNode = graph.groupIntoModule(targetNodeIds, name, primaryBox);
        if (moduleNode != null) recordModuleGrouping(screen, graph, origNodes, origEdges, moduleNode, screen::rebuildWidgets);
    }

    /** Records the grouping for undo and tells the player; shared by the right-click menu and the toolbar. */
    private static void recordModuleGrouping(ClientGuiScreen screen, CoreModelGraph graph, List<CoreModelNode> origNodes, List<CoreModelGraph.ConnectionEdge> origEdges, CoreModelNode moduleNode, Runnable rebuild) {
        var groupedNodes = new ArrayList<CoreModelNode>(origNodes);
        groupedNodes.removeIf(graph.getNodes()::contains);
        screen.recordCommand(new CoreHistory.GroupModule(groupedNodes, moduleNode, origEdges, new ArrayList<>(graph.getConnections())));
        screen.clearSelection();
        rebuild.run();
        screen.markSummaryDirty();
        ClientTutorial.INSTANCE.onModuleGrouped();
        notice("message.gtcalcboard.group_success", String.valueOf(moduleNode.getContainedMachineCount()));
        playSound(SoundEvents.UI_STONECUTTER_TAKE_RESULT, 1.2F);
    }

    public void collapseBoxIntoModule(CoreModelBox box) {
        if (box == null) return;
        Set<String> nodeIds = new HashSet<>();
        box.getEnclosedNodes(screen.getGraph()).forEach(n -> nodeIds.add(n.id));
        if (nodeIds.isEmpty()) nodeIds.addAll(box.containedNodeIds);
        if (nodeIds.isEmpty()) return;
        groupNodesIntoModule(nodeIds, box.title, box);
    }

    public boolean isModuleSubPage() {
        CoreStoragePages.Page page = CoreStorage.PageRegistry.findPageForGraph(screen.getGraph());
        return page != null && page.isModuleSubPage();
    }

    public void bringNodeToFront(CoreModelNode node) {
        if (node == null) return;
        screen.getGraph().bringNodeToFront(node);
        var widgets = screen.nodeWidgets;
        for (int i = 0; i < widgets.size(); i++) {
            if (widgets.get(i).node == node) {
                widgets.add(widgets.remove(i));
                break;
            }
        }
    }

    public void undo() { undoOrRedo(Toggle.ON); }
    public void redo() { undoOrRedo(Toggle.OFF); }

    private void undoOrRedo(Toggle undo) {
        CoreStoragePages.Page page = CoreStorage.getInstance().pageManager.getActivePage();
        if (page == null) return;
        CoreHistory.Command cmd = undo == Toggle.ON ? page.historyManager.undo(screen.getGraph()) : page.historyManager.redo(screen.getGraph());
        if (cmd == null) return;
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        if (undo == Toggle.ON) {
            ClientTutorial.INSTANCE.onUndo();
            notice("message.gtcalcboard.undo", cmd.getDescription());
        } else {
            ClientTutorial.INSTANCE.onRedo();
            notice("message.gtcalcboard.redo", cmd.getDescription());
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
        var nodes = graph.getNodes();
        var boxes = graph.getBoxes();
        var notes = graph.getStickyNotes();
        if (nodes.isEmpty() && boxes.isEmpty() && notes.isEmpty()) {
            setView(40.0, 40.0, 1.0);
            notice("gui.gtcalcboard.toast.fit_view_empty");
            playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F);
            return;
        }
        Set<String> selNodes = screen.selectionModel.selectedNodeIds;
        Set<String> selBoxes = screen.selectionModel.selectedBoxIds;
        Set<String> selNotes = screen.selectionModel.selectedNoteIds;
        boolean hasSelection = !selNodes.isEmpty() || !selBoxes.isEmpty() || !selNotes.isEmpty();
        double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        for (CoreModelNode n : nodes) { if (!hasSelection || selNodes.contains(n.id)) CoreModelBox.grow(b, n.posX, n.posY, n.getCardWidth(), n.getDisplayHeight()); }
        for (CoreModelBox f : boxes) { if (!hasSelection || selBoxes.contains(f.id)) CoreModelBox.grow(b, f.posX, f.posY, f.width, f.height); }
        for (CoreModelBox.Note note : notes) { if (!hasSelection || selNotes.contains(note.id)) CoreModelBox.grow(b, note.posX, note.posY, note.width, note.height); }
        if (b[0] == Double.MAX_VALUE) { for (CoreModelNode n : nodes) CoreModelBox.grow(b, n.posX, n.posY, n.getCardWidth(), n.getDisplayHeight()); }
        if (b[0] == Double.MAX_VALUE) return;
        fitBounds(b, 1.5);
        notice("gui.gtcalcboard.toast.fit_view");
        playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.2F);
    }

    /** Moves the view so these machines are on screen. Used by the Overview rows. */
    public void showNodes(java.util.Collection<String> nodeIds) {
        double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        for (CoreModelNode n : screen.getGraph().getNodes()) { if (nodeIds.contains(n.id)) CoreModelBox.grow(b, n.posX, n.posY, n.getCardWidth(), n.getDisplayHeight()); }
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
        double zoom = screen.crispZoom(clamp(Math.min(availableW / contentW, availableH / contentH), 0.25, maxZoom));
        setView((left + right) / 2.0 - (b[0] + contentW / 2.0) * zoom, (top + bottom) / 2.0 - (b[1] + contentH / 2.0) * zoom, zoom);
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
        if (blank(ids)) return Collections.emptyList();
        return screen.getGraph().getNodes().stream().filter(n -> ids.contains(n.id)).toList();
    }

    private List<CoreModelBox.Note> getSelectedNotesList() {
        Set<String> ids = screen.selectionModel.selectedNoteIds;
        if (blank(ids)) return Collections.emptyList();
        return screen.getGraph().getStickyNotes().stream().filter(n -> ids.contains(n.id)).toList();
    }

    public boolean scaleLoopToSteadyState(String targetNodeId) {
        CoreModelGraph graph = screen.getGraph();
        if (graph == null || targetNodeId == null) return false;
        CoreModelNode targetNode = graph.findNodeById(targetNodeId);
        if (targetNode == null) return false;
        var subCmds = new ArrayList<CoreHistory.Command>();
        CoreSolver.fitLoop(graph, targetNode).forEach((id, c) -> subCmds.add(CoreHistory.ModifyProperty.machineCount(id, c[0], c[1])));
        if (subCmds.isEmpty()) return false;
        screen.recordCommand(new CoreHistory.Compound(subCmds, "Scale loop to steady state"));
        screen.rebuildWidgets();
        screen.markSummaryDirty();
        ClientTutorial.INSTANCE.onLoopScaled();
        double sampleCount = Math.max(0.001, Math.round(targetNode.getMachineCount() * 1000.0) / 1000.0);
        notice("message.gtcalcboard.steady_state_scaled", String.valueOf(subCmds.size()), CoreUtil.Numbers.formatCompactNumber(sampleCount));
        playSound(SoundEvents.PLAYER_LEVELUP, 1.2F);
        return true;
    }

    /** Sets the voltage tier, or the energy hatch of a multiblock, when a machine is added to a page. */
    public static final class Provisioning {
        private Provisioning() {}
        static CoreModelTypes.Voltage atLeast(CoreModelTypes.Voltage tier, CoreModelTypes.Voltage minimum) { return minimum != null && minimum.ordinal() > tier.ordinal() ? minimum : tier; }

        public static void provision(CoreModelNode node, CoreStoragePages.Page page) {
            if (node == null) return;
            CoreModelTypes.Voltage targetTier = page != null ? page.defaultVoltageTier : CoreModelTypes.Voltage.LV;
            if (targetTier == null || node.getEnergyType() != CoreModelTypes.Energy.ELECTRIC_EU) return;
            CoreModelTypes.Voltage recipeTier = node.getRecipeTier();
            if (node.isGenerator() && node.isMultiblock() && node.getBaseEUt() > 0) { recipeTier = CoreModelTypes.Voltage.getTierForVoltage((long) Math.ceil(node.getBaseEUt() / 2.0)); }
            CoreModelTypes.Voltage effectiveTier = atLeast(targetTier, recipeTier);
            if (node.isMultiblock()) { provisionMultiblock(node, page, effectiveTier); }
            else {
                CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
                if (adapter != null) effectiveTier = adapter.sanitizeTargetTier(node, effectiveTier);
                provisionSingleblock(node, effectiveTier);
            }
        }

        private static void provisionMultiblock(CoreModelNode node, CoreStoragePages.Page page, CoreModelTypes.Voltage effectiveTier) {
            if (page != null && page.autoEquipEnergyHatches == Toggle.OFF) return;
            if (node.getAddons().stream().anyMatch(a -> a.category == CoreCatalogAddon.Category.ENERGY_HATCH)) return;
            ResourceLocation catId = node.getRecipeCategoryId();
            if (catId != null && CoreModelTypes.Presets.INSTANCE.hasPreset(catId)) {
                CoreModelTypes.Presets.Preset preset = CoreModelTypes.Presets.INSTANCE.getPreset(catId);
                if (preset != null && preset.addons.stream().anyMatch(a -> a.category == CoreCatalogAddon.Category.ENERGY_HATCH)) return;
            }
            CompatGregtechHatches.EnergyHatches.installDefaultEnergyHatch(node, effectiveTier);
        }

        static void provisionSingleblock(CoreModelNode node, CoreModelTypes.Voltage effectiveTier) {
            node.setTargetTier(effectiveTier);
            CoreModelTypes.Voltage actualTier = or(node.getTargetTier(), effectiveTier);
            ResourceLocation ws = CoreModelNodeLogic.Workstations.getWorkstationForTier(node, actualTier);
            if (ws != null) node.setMachineIcon(ws);
            node.markOverclockDirty();
        }
    }

    /** Board actions run from the toolbar, hotkeys and menus. */
    public static class Toolbar {
        private final ClientGuiScreen screen;
        public Toolbar(ClientGuiScreen screen) { this.screen = screen; }

        public void performAutoConnect() {
            if (Screen.hasShiftDown()) { performAutoConnectWithFilter(screen, null); }
            else { screen.dialogManager.openAutoConnectDialog(); }
        }

        public static void performAutoConnectWithFilter(ClientGuiScreen screen, Set<ResourceLocation> allowedItemIds) {
            if (screen == null) return;
            runAutoConnect(screen, allowedItemIds, null, "Auto Connect ", "gui.gtcalcboard.toast.auto_connected", "gui.gtcalcboard.dialog.auto_connect.no_connections");
        }

        public void performAutoConnectForSelection(Set<String> targetNodeIds) { performAutoConnectForSelection(this.screen, targetNodeIds); }

        public static void performAutoConnectForSelection(ClientGuiScreen screen, Set<String> targetNodeIds) {
            if (screen == null || targetNodeIds == null || targetNodeIds.size() < 2 || screen.getGraph() == null) return;
            runAutoConnect(screen, null, targetNodeIds, "Auto Connect Selection ", "gui.gtcalcboard.toast.auto_connected_selection", "gui.gtcalcboard.toast.no_connections_selection");
        }

        private static void runAutoConnect(ClientGuiScreen screen, Set<ResourceLocation> allowedItemIds, Set<String> targetNodeIds, String label, String doneKey, String noneKey) {
            var subCommands = new ArrayList<CoreHistory.Command>();
            var addedEdges = autoConnect(screen.getGraph(), subCommands, allowedItemIds, targetNodeIds);
            int edgeCount = addedEdges.size();
            if (!addedEdges.isEmpty()) { subCommands.add(new CoreHistory.AddNodes(Collections.emptyList(), addedEdges, label + edgeCount + " wires")); }
            if (subCommands.isEmpty()) { problem(noneKey); }
            else {
                screen.recordCommand(subCommands.size() == 1 ? subCommands.get(0) : new CoreHistory.Compound(subCommands, label + edgeCount + " wires"));
                notice(doneKey, String.valueOf(edgeCount));
                playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F);
            }
            screen.markSummaryDirty();
        }

        public static List<CoreModelGraph.ConnectionEdge> autoConnect(CoreModelGraph graph, List<CoreHistory.Command> subCommands, Set<ResourceLocation> allowedItemIds, Set<String> targetNodeIds) {
            var addedEdges = new ArrayList<CoreModelGraph.ConnectionEdge>();
            if (graph == null) return addedEdges;
            AutoConnectGraphIndex index = AutoConnectGraphIndex.build(graph);
            for (CoreModelNode from : graph.getNodes()) {
                if (targetNodeIds != null && !targetNodeIds.contains(from.id)) continue;
                for (int outIdx = 0; outIdx < from.outputs.size(); outIdx++) {
                    CoreModelRecipe.Stack out = from.outputs.get(outIdx);
                    for (CoreModelNode to : graph.getNodes()) {
                        if (from == to || (targetNodeIds != null && !targetNodeIds.contains(to.id))) continue;
                        for (int inIdx = 0; inIdx < to.inputs.size(); inIdx++) { tryConnectPortPair(graph, index, from, outIdx, out, to, inIdx, to.inputs.get(inIdx), allowedItemIds, targetNodeIds, addedEdges, subCommands); }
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
            boolean fromFeedsJunction = !from.isJunction() && index.isOutputFeedingJunction(graph, from.id, outIdx, targetNodeIds);
            if (fromFeedsJunction && !to.isJunction()) return;
            // When a junction already feeds this input, wire into the junction instead
            CoreModelNode targetNode = to;
            int targetInIdx = inIdx;
            if (!from.isJunction() && !to.isJunction()) {
                CoreModelNode feedingJunction = index.findFeedingJunction(graph, to.id, inIdx);
                if (feedingJunction != null) {
                    if (targetNodeIds != null && !targetNodeIds.contains(feedingJunction.id)) return;
                    targetNode = feedingJunction;
                    targetInIdx = 0;
                    if (index.isPortConnected(graph, from.id, outIdx, targetNode.id, targetInIdx)) return;
                }
            }
            // Pick the matching alternative on a still unfed input
            if (!index.isInputPortFed(to.id, inIdx) && !out.equals(in) && in.hasAlternatives() && subCommands != null) {
                ResourceLocation oldAlt = in.id;
                in.selectAlternative(out.id);
                ResourceLocation newAlt = in.id;
                if (!Objects.equals(oldAlt, newAlt)) { subCommands.add(new CoreHistory.SelectAlternative(to.id, inIdx, Side.INPUT, oldAlt, newAlt)); }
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

            boolean containsEdge(CoreModelGraph.ConnectionEdge edge) { return edgeSet.contains(edge); }
            List<CoreModelGraph.ConnectionEdge> getOutEdges(String fromNodeId, int outIdx) { return outEdges.getOrDefault(fromNodeId + ":" + outIdx, Collections.emptyList()); }
            boolean isInputPortFed(String toNodeId, int inIdx) { return inEdges.containsKey(toNodeId + ":" + inIdx); }

            boolean isOutputFeedingJunction(CoreModelGraph graph, String fromNodeId, int outIdx, Set<String> targetNodeIds) {
                for (CoreModelGraph.ConnectionEdge edge : getOutEdges(fromNodeId, outIdx)) {
                    if (targetNodeIds != null && !targetNodeIds.contains(edge.toNodeId())) continue;
                    CoreModelNode target = graph.findNodeById(edge.toNodeId());
                    if (target != null && target.isJunction()) return true;
                }
                return false;
            }

            CoreModelNode findFeedingJunction(CoreModelGraph graph, String toNodeId, int inIdx) {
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
                var queue = new ArrayDeque<String>();
                var edges = getOutEdges(fromNodeId, outIdx);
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
            var queue = new ArrayDeque<String>(List.of(startNodeId));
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
        public void performBalance() {
            if (Screen.hasAltDown()) { performBalance(CoreSolverBalance.Mode.FRACTIONAL); }
            else if (Screen.hasShiftDown()) { performBalance(CoreSolverBalance.Mode.HARMONIZED); }
            else { performBalance(CoreStorage.getInstance().isBalanceFractionalDefault() ? CoreSolverBalance.Mode.FRACTIONAL : CoreSolverBalance.Mode.INTEGER_CEIL); }
        }

        /** Balances using the "Default Ratio Mode" setting, ignoring held keys so that Alt+R can use it. */
        public void performDefaultBalance() {
            // Tutorial steps wait for the whole-number version.
            performBalance(CoreStorage.getInstance().isBalanceFractionalDefault() && ClientTutorial.INSTANCE.active == Toggle.OFF ? CoreSolverBalance.Mode.FRACTIONAL : CoreSolverBalance.Mode.INTEGER_CEIL);
        }

        public void performBalance(CoreSolverBalance.Mode mode) {
            CoreModelGraph graph = screen.getGraph();
            CoreModelNode baseNode = graph != null ? anchorNode(graph) : null;
            CoreSolverBalance.Result result = null;
            if (graph != null) {
                var oldCounts = new HashMap<String, Double>();
                graph.getNodes().forEach(n -> oldCounts.put(n.id, n.getMachineCount()));
                if (baseNode != null) {
                    result = switch (mode) {
                        case HARMONIZED -> CoreSolverBalance.balanceHarmonized(graph, baseNode);
                        case FRACTIONAL -> CoreSolverBalance.balanceFromAnchor(graph, baseNode, Counts.FRACTIONAL);
                        case INTEGER_CEIL -> graph.balanceFromAnchor(baseNode);
                    };
                }
                var subCmds = new ArrayList<CoreHistory.Command>();
                for (CoreModelNode n : graph.getNodes()) {
                    double oldC = oldCounts.getOrDefault(n.id, 1.0);
                    if (Math.abs(oldC - n.getMachineCount()) > EPS) { subCmds.add(CoreHistory.ModifyProperty.machineCount(n.id, oldC, n.getMachineCount())); }
                }
                if (!subCmds.isEmpty()) {
                    String baseName = baseNode != null ? baseNode.name : "Graph";
                    String actionName = switch (mode) {
                        case HARMONIZED -> "Balance, no waste (" + baseName + ")";
                        case FRACTIONAL -> "Balance, exact (" + baseName + ")";
                        case INTEGER_CEIL -> "Balance (" + baseName + ")";
                    };
                    screen.recordCommand(new CoreHistory.Compound(subCmds, actionName));
                }
            }
            refreshCounts();
            switch (mode) {
                case HARMONIZED -> ClientTutorial.INSTANCE.onIntegerRatioTriggered();
                case FRACTIONAL -> ClientTutorial.INSTANCE.onFractionalRatioTriggered();
                case INTEGER_CEIL -> ClientTutorial.INSTANCE.onBalanceTriggered();
            }
            String baseName = baseNode != null ? baseNode.name : "Graph";
            if (result != null && result.hasDivergence()) {
                problem("message.gtcalcboard.auto_ratio_divergence_toast", result.divergentNodeIds().size());
                playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.8F);
            } else if (mode == CoreSolverBalance.Mode.HARMONIZED && baseNode != null) {
                notice("message.gtcalcboard.auto_ratio_harmonized", baseName, (int) baseNode.getMachineCount());
                playSound(SoundEvents.PLAYER_LEVELUP, 1.2F);
            } else if (mode == CoreSolverBalance.Mode.FRACTIONAL && baseNode != null) {
                notice("message.gtcalcboard.auto_ratio_fractional", baseName);
                playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F);
            } else {
                notice("message.gtcalcboard.auto_ratio_matched", baseName);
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
            var oldProps = new HashMap<String, Object[]>();
            for (CoreModelNode n : graph.getNodes()) {
                oldProps.put(n.id, new Object[]{n.getTargetTier(), n.getOverclockMode(), n.getParallel(), n.getMachineCount()});
            }
            for (CoreModelNode n : graph.getNodes()) { n.setTargetTier(Provisioning.atLeast(CoreModelTypes.Voltage.MAX, n.getRecipeTier())); }
            if (baseNode != null) graph.balanceFromAnchor(baseNode);
            var subCmds = new ArrayList<CoreHistory.Command>();
            for (CoreModelNode n : graph.getNodes()) {
                Object[] oldP = oldProps.get(n.id);
                if (oldP == null) continue;
                if (oldP[0] != n.getTargetTier()) { subCmds.add(CoreHistory.ModifyProperty.targetTier(n.id, (CoreModelTypes.Voltage) oldP[0], n.getTargetTier())); }
                if (oldP[1] != n.getOverclockMode()) { subCmds.add(CoreHistory.ModifyProperty.overclockMode(n.id, (CoreModelTypes.Overclock) oldP[1], n.getOverclockMode())); }
                if (!oldP[2].equals(n.getParallel())) { subCmds.add(CoreHistory.ModifyProperty.parallel(n.id, (Integer) oldP[2], n.getParallel())); }
                if (Math.abs((Double) oldP[3] - n.getMachineCount()) > EPS) { subCmds.add(CoreHistory.ModifyProperty.machineCount(n.id, (Double) oldP[3], n.getMachineCount())); }
            }
            if (!subCmds.isEmpty()) { screen.recordCommand(new CoreHistory.Compound(subCmds, "Max Flow Optimization")); }
            refreshCounts();
            notice("message.gtcalcboard.max_flow_optimized", "MAX");
            playSound(SoundEvents.PLAYER_LEVELUP, 1.2F);
        }

        public void performGroupIntoModule() {
            CoreModelGraph graph = screen.getGraph();
            var selectedIds = screen.selectionModel.selectedNodeIds;
            boolean hasSpecificSelection = selectedIds != null && selectedIds.size() >= 2;
            if (!hasSpecificSelection && graph.getNodes().size() < 2) {
                problem("message.gtcalcboard.group_min_nodes");
                return;
            }
            var origNodes = new ArrayList<CoreModelNode>(graph.getNodes());
            var origEdges = new ArrayList<CoreModelGraph.ConnectionEdge>(graph.getConnections());
            String defaultModuleName = text("gui.gtcalcboard.default_compound_name");
            CoreModelNode moduleNode = hasSpecificSelection ? graph.groupIntoModule(selectedIds, defaultModuleName) : graph.groupIntoModule(defaultModuleName);
            if (moduleNode != null) recordModuleGrouping(screen, graph, origNodes, origEdges, moduleNode, screen::rebuildWidgets);
        }
    }
}
