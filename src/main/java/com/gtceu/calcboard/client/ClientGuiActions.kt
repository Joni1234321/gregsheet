package com.gtceu.calcboard.client
import com.gtceu.calcboard.client.ClientGui.Safety.playSound
import com.gtceu.calcboard.compat.*
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelGraph.ConnectionEdge
import com.gtceu.calcboard.core.CoreModelNode.Facing
import com.gtceu.calcboard.core.CoreModelNode.Naming
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreSolverBalance.Mode
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.clamp
import com.gtceu.calcboard.core.CoreUtil.text
import java.util.UUID
import net.minecraft.client.gui.screens.Screen
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.sounds.SoundEvents
import net.minecraftforge.common.MinecraftForge
/** Board edits: adding and removing elements, Boxes, modules, tiers, undo/redo and the view. */
class ClientGuiActions(val screen: ClientGuiScreen) {
    fun batchApplyPageTargetVoltage() {
        val targetTier = CoreStorage.getInstance().pageManager.activePage.defaultVoltageTier ?: return
        val before = LinkedHashMap<String, CompoundTag>()
        var changed = 0
        for (node in screen.graph.nodes) {
            if (!isTierCandidate(node)) continue
            val effectiveTier = resolveEffectiveTier(node, targetTier)
            if (!needsTierChange(node, effectiveTier)) continue
            CoreHistory.SetNodes.save(before, node)
            if (node.isMultiblock) { CompatGregtechHatches.EnergyHatches.installDefaultEnergyHatch(node, effectiveTier) }
            else { Provisioning.provisionSingleblock(node, effectiveTier) }
            if (node.isCompoundNode) node.parentGraph?.syncCompoundParameters(node)
            changed++
        }
        if (changed == 0) return
        screen.recordCommand(CoreHistory.SetNodes.since(screen.graph, before, null, "Apply " + targetTier.name + " to " + changed + " machines"))
        screen.rebuildWidgets()
        screen.markSummaryDirty()
        playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.0f)
        notice("gui.gtcalcboard.page_settings.apply_success_toast", targetTier.name, changed)
    }

    fun removeNode(widget: ClientGuiCard?) {
        val targetNode = widget?.node ?: return
        val graph = screen.graph
        val removedNodes = if (targetNode.isCompoundNode) graph.findCompoundSiblingNodes(targetNode.compoundGroupId) else listOf(targetNode)
        val box = if (targetNode.isCompoundNode) graph.findCompoundBox(targetNode.compoundGroupId) else null
        val targetNodeIds = removedNodes.mapTo(HashSet()) { it.id }
        val removedEdges = graph.connections.filter { it.fromNodeId in targetNodeIds || it.toNodeId in targetNodeIds }
        graph.removeNode(targetNode)
        for (rn in removedNodes) { if (rn.isModule) CoreSolverModules.removeModuleSubPageSafely(rn.subPageId) }
        val removeCmd = CoreHistory.RemoveNodes(removedNodes, removedEdges, "Delete " + targetNode.name)
        if (box == null) { screen.recordCommand(removeCmd) }
        else { screen.recordCommand(CoreHistory.Compound(listOf(removeCmd, CoreHistory.RemoveBoxes(listOf(box), "Delete compound frame")), "Delete compound " + targetNode.name)) }
        screen.selectionModel.selectedNodeIds.removeAll(targetNodeIds)
        screen.rebuildWidgets()
        screen.markSummaryDirty()
        removedNodes.forEach { ClientTutorial.onNodeRemoved(it) }
    }

    fun flipSelectedNodes(lastMouseX: Double, lastMouseY: Double) {
        val canvasX = screen.toCanvasX(lastMouseX)
        val canvasY = screen.toCanvasY(lastMouseY)
        val nodeIds = ArrayList(screen.selectionModel.selectedNodeIds)
        // Nothing selected: flip the hovered machine
        if (nodeIds.isEmpty()) screen.nodeWidgets.lastOrNull { it.isPointInside(canvasX, canvasY) }?.let { nodeIds.add(it.node.id) }
        val prevStates = HashMap<String, Facing>()
        val newStates = HashMap<String, Facing>()
        for (id in nodeIds) {
            val node = screen.graph.findNodeById(id) ?: continue
            prevStates[id] = node.facing
            newStates[id] = node.facing.other()
            node.facing = node.facing.other()
        }
        if (newStates.isEmpty()) return
        screen.recordCommand(CoreHistory.FlipNodes(prevStates, newStates))
        screen.markSummaryDirty()
        for (widget in screen.nodeWidgets) { if (newStates.containsKey(widget.node.id)) widget.invalidateCache() }
        playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.1f)
        notice("message.gtcalcboard.flipped_nodes", newStates.size)
    }

    fun switchMachineWorkstation(node: CoreModelNode?, newWs: ResourceLocation?, newMachineDisplayName: String? = null) {
        if (node == null || newWs == null || node.machineIcon == newWs) return
        val before = CoreHistory.SetNodes.save(listOf(node))
        CoreModelNodeLogic.HardwareSync.reconcileForMachine(node, newWs)
        ClientTutorial.onMachineSwitched(node, newWs)
        val machineDisplayName = if (!newMachineDisplayName.isNullOrBlank()) newMachineDisplayName else CoreModelNodeLogic.Workstations.getWorkstationDisplayName(newWs)
        val graph = screen.graph
        if (node.naming == Naming.AUTO) {
            node.setName(computeSwitchedNodeName(node.name, machineDisplayName))
            if (node.isCompoundNode) {
                graph.syncCompoundParameters(node)
                for (sibling in graph.findCompoundSiblingNodes(node.compoundGroupId)) {
                    if (sibling.id != node.id && sibling.naming == Naming.AUTO) sibling.setName(computeSwitchedNodeName(sibling.name, machineDisplayName))
                }
            }
        }
        screen.recordCommand(CoreHistory.SetNodes.since(graph, before, null, "Switch machine to $machineDisplayName"))
        screen.markSummaryDirty()
        screen.rebuildWidgets()
        rebindMachineConfig(node)
        notice("message.gtcalcboard.machine_switched", machineDisplayName)
    }

    fun rebindMachineConfig(node: CoreModelNode) {
        val dialog = screen.dialogManager.machineConfigDialog
        if (dialog != null && dialog.isVisible) dialog.rebind(node)
    }

    fun switchNodeRecipe(targetNode: CoreModelNode?, newRecipeTemplate: CoreModelNode?) {
        if (targetNode == null || newRecipeTemplate == null) return
        screen.recordCommand(screen.graph.switchNodeRecipe(targetNode, newRecipeTemplate))
        screen.markSummaryDirty()
        for (widget in screen.nodeWidgets) { if (widget.node.id == targetNode.id) widget.invalidateCache() }
        rebindMachineConfig(targetNode)
        notice("message.gtcalcboard.recipe_switched", targetNode.name)
    }

    fun swapOre(slot: CoreSolverOres.OreSlot, ore: CoreSolverOres.OreChoice, oreName: String) {
        val result = CoreSolverOres(screen.graph, ClientSearch.Source()).swap(slot, ore.material) ?: return problem("message.gtcalcboard.ore_swap_failed", oreName)
        finishSwap(result.command, oreName, result.changedMachines, result.leftBehind, "message.gtcalcboard.ore_swapped_partly")
    }

    /** Swap Ore on a module card: every machine on its page follows, or nothing changes. */
    fun swapModuleOre(module: CoreModelNode, slot: CoreSolverOres.OreSlot, ore: CoreSolverOres.OreChoice, oreName: String) {
        val page = CoreSolverModules.pageGraph(module) ?: return
        val result = CoreSolverOres(page, ClientSearch.Source()).swapModule(screen.graph, module, slot, ore.material)
        if (result.blockedBy != null) return problem("message.gtcalcboard.module_ore_blocked", result.blockedBy, oreName)
        finishSwap(result.command!!, oreName, result.changedMachines, result.cutOutside, "message.gtcalcboard.module_ore_wires_cut")
    }

    /** Records an ore swap. The machines it left behind, or whose outer wires it cut, end up selected. */
    fun finishSwap(command: CoreHistory.Command, oreName: String, changed: Int, picked: Set<String>, partlyKey: String) {
        screen.recordCommand(command)
        if (isModuleSubPage) CoreSolverModules.syncParentModule(CoreStorage.PageRegistry.findPageForGraph(screen.graph))
        screen.rebuildWidgets()
        screen.markSummaryDirty()
        if (picked.isEmpty()) return notice("message.gtcalcboard.ore_swapped", oreName, changed)
        screen.clearSelection()
        picked.forEach { screen.selectNode(it, Toggle.ON) }
        notice(partlyKey, oreName, changed, picked.size)
    }

    fun createBoxFromSelection() {
        val selectedNodes = selectedNodes()
        val selectedNotes = screen.selectionModel.selectedNoteIds.let { ids -> screen.graph.stickyNotes.filter { it.id in ids } }
        val title = text("gui.gtcalcboard.default_frame_name")
        addGroupBox(if (selectedNodes.isEmpty() && selectedNotes.isEmpty()) CoreModelBox(UUID.randomUUID().toString(), title, CoreModelBox.COLOR_BLUE, screen.toCanvasX(screen.width / 2.0) - 100, screen.toCanvasY(screen.height / 2.0) - 60, 200.0, 120.0) else CoreModelBox.createFromElements(title, selectedNodes, selectedNotes, CoreModelBox.COLOR_BLUE), Toggle.ON)
    }

    fun createBoxAt(canvasX: Double, canvasY: Double) {
        if (screen.selectionModel.selectedNodeIds.isNotEmpty() || screen.selectionModel.selectedNoteIds.isNotEmpty()) return createBoxFromSelection()
        addGroupBox(CoreModelBox(UUID.randomUUID().toString(), text("gui.gtcalcboard.default_frame_name"), CoreModelBox.COLOR_BLUE, canvasX - 100, canvasY - 60, 200.0, 120.0), Toggle.OFF)
    }

    fun addGroupBox(box: CoreModelBox, showNotice: Toggle) {
        screen.graph.addBox(box)
        screen.recordCommand(CoreHistory.AddBoxes(box, "Create Group Frame"))
        screen.clearSelection()
        screen.rebuildWidgets()
        screen.markSummaryDirty()
        screen.dialogManager.openBoxEditDialog(box)
        ClientTutorial.onBoxCreated()
        if (showNotice == Toggle.ON) notice("message.gtcalcboard.frame_created")
        playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.1f)
    }

    /**
     * The selected recipes take turns in one machine. They must run in the same machine; they get the tier and
     * settings of the first one, and a selected card that is already shared brings its whole group along.
     */
    fun shareSelection() {
        val graph = screen.graph
        val picked = selectedNodes().filter { !it.isJunction && !it.isModule }
        val members = LinkedHashSet<CoreModelNode>()
        for (n in picked) members.addAll(graph.sharedGroup(n))
        if (members.size < 2) return problem("message.gtcalcboard.share_pick_two")
        val group = picked.firstOrNull { graph.isShared(it) }?.properties?.get(CoreModelProps.SHARED_GROUP) ?: UUID.randomUUID().toString()
        val first = members.first()
        if (members.any { machineOf(it) != machineOf(first) }) return problem("message.gtcalcboard.share_same_machine")
        val before = CoreHistory.SetNodes.save(members)
        for (n in members) n.properties.set(CoreModelProps.SHARED_GROUP, group)
        graph.syncSharedHardware(first)
        screen.recordCommand(CoreHistory.SetNodes.since(graph, before, null, "Share one machine"))
        graph.invalidatePortStatsCache()
        screen.rebuildWidgets()
        screen.markSummaryDirty()
        ClientTutorial.onShared()
        notice("message.gtcalcboard.shared", members.size)
        playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.2f)
    }

    /** The recipes get a machine of their own again. */
    fun unshare(nodes: Collection<CoreModelNode>) {
        val graph = screen.graph
        val shared = nodes.filter { it.properties.get(CoreModelProps.SHARED_GROUP).isNotEmpty() }
        if (shared.isEmpty()) return
        val before = CoreHistory.SetNodes.save(shared)
        for (n in shared) n.properties.set(CoreModelProps.SHARED_GROUP, "")
        screen.recordCommand(CoreHistory.SetNodes.since(graph, before, null, "Unshare"))
        graph.invalidatePortStatsCache()
        screen.rebuildWidgets()
        screen.markSummaryDirty()
        playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.0f)
    }

    fun createNoteAt(canvasX: Double, canvasY: Double) {
        val note = CoreModelBox.Note.create(text("gui.gtcalcboard.default_note_name"), "", CoreModelBox.Note.COLOR_AMBER, canvasX - 80, canvasY - 50)
        screen.graph.addStickyNote(note)
        screen.recordCommand(CoreHistory.AddNotes(note, "Create Sticky Note"))
        screen.clearSelection()
        screen.rebuildWidgets()
        screen.markSummaryDirty()
        screen.dialogManager.openNoteEditDialog(note)
        playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.1f)
    }

    fun addJunctionAt(canvasX: Double, canvasY: Double) {
        val junction = CoreModelNode.createJunction(canvasX - 16, canvasY - 16)
        screen.graph.addNode(junction)
        screen.recordCommand(CoreHistory.AddNodes(listOf(junction), listOf(), "Add Junction Node"))
        screen.rebuildWidgets()
        screen.markSummaryDirty()
        playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f)
    }

    /** Take from Outside (an input) or Send Out (an output): a source or drain tile wired to the slot at what it lacks or has left over, endless or a void when nothing. */
    fun addOutsideTile(node: CoreModelNode, side: Side, port: Int, stack: CoreModelRecipe.Stack, x: Double, y: Double) {
        val rate = missingRate(screen.graph, node, side, port)
        addWiredJunction(node, side, port, stack, x, y, if (side == Side.INPUT) (if (rate > EPS) CoreModelTypes.Supply.FIXED_RATE else CoreModelTypes.Supply.INFINITE) else if (rate > EPS) CoreModelTypes.Supply.FIXED_DRAIN else CoreModelTypes.Supply.VOID_SINK, rate)
    }

    /** A junction wired to a slot, the end of its wire at (x, y), as one undo step. Mode null keeps it a plain junction; rate is a fixed supply's or drain's. */
    fun addWiredJunction(node: CoreModelNode, side: Side, port: Int, stack: CoreModelRecipe.Stack?, x: Double, y: Double, mode: CoreModelTypes.Supply?, rate: Double) {
        val graph = screen.graph
        val junction = CoreModelNode.createJunction(x, y)
        junction.bindJunctionIngredient(stack)
        junction.targetBatchAmount = 0.0
        if (mode != null) junction.supplyMode = mode
        if (mode == CoreModelTypes.Supply.FIXED_RATE) { junction.externalSupplyRate = rate }
        else if (mode == CoreModelTypes.Supply.FIXED_DRAIN) { junction.externalDrainRate = rate }
        // The junction's slot meets the wire: its output on the right edge for an input, its input on the left for an output.
        junction.setPos(if (side == Side.INPUT) x - junction.getCardWidth() else x, y - junction.displayHeight / 2.0)
        graph.addNode(junction)
        val edge = if (side == Side.INPUT) ConnectionEdge(junction.id, 0, node.id, port) else ConnectionEdge(node.id, port, junction.id, 0)
        graph.addConnection(edge)
        screen.recordCommand(CoreHistory.AddNodes(listOf(junction), listOf(edge), if (mode == null) "Add Junction Node" else "Add " + mode.name + " Junction Node"))
        screen.rebuildWidgets()
        screen.markSummaryDirty()
        MinecraftForge.EVENT_BUS.post(CoreModelTypes.Events.Graph.JunctionInserted(graph, null, junction))
        playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f)
    }

    fun groupNodesIntoModule(targetNodeIds: Set<String>?, moduleName: String?, primaryBox: CoreModelBox?) {
        if (blank(targetNodeIds)) return
        val graph = screen.graph
        val origNodes = ArrayList(graph.nodes)
        val origEdges = ArrayList(graph.connections)
        graph.groupIntoModule(targetNodeIds, moduleName?.trim()?.takeIf { it.isNotEmpty() } ?: text("gui.gtcalcboard.default_compound_name"), primaryBox)?.let { recordModuleGrouping(screen, graph, origNodes, origEdges, it) }
    }

    fun collapseBoxIntoModule(box: CoreModelBox?) {
        if (box == null) return
        val nodeIds = box.getEnclosedNodes(screen.graph).mapTo(HashSet()) { it.id }
        if (nodeIds.isEmpty()) nodeIds.addAll(box.containedNodeIds)
        if (nodeIds.isNotEmpty()) groupNodesIntoModule(nodeIds, box.title, box)
    }

    val isModuleSubPage get() = CoreStorage.PageRegistry.findPageForGraph(screen.graph)?.isModuleSubPage == true

    fun bringNodeToFront(node: CoreModelNode?) {
        if (node == null) return
        screen.graph.bringNodeToFront(node)
        val i = screen.nodeWidgets.indexOfFirst { it.node === node }
        if (i >= 0) screen.nodeWidgets.add(screen.nodeWidgets.removeAt(i))
    }

    fun undo() { undoOrRedo(Toggle.ON) }
    fun redo() { undoOrRedo(Toggle.OFF) }

    fun undoOrRedo(undo: Toggle) {
        val history = CoreStorage.getInstance().pageManager.activePage.historyManager
        val cmd = (if (undo == Toggle.ON) history.undo(screen.graph) else history.redo(screen.graph)) ?: return
        screen.rebuildWidgets()
        screen.markSummaryDirty()
        if (undo == Toggle.ON) {
            ClientTutorial.onUndo()
            notice("message.gtcalcboard.undo", cmd.description)
        }
        else {
            ClientTutorial.onRedo()
            notice("message.gtcalcboard.redo", cmd.description)
        }
    }

    /** Lays the page out along its wires, then fits it on screen. One undo puts it back. */
    fun arrangeBoard() {
        val graph = screen.graph
        if (graph.nodes.isEmpty()) return
        val storage = CoreStorage.getInstance()
        screen.recordCommand(CoreLayout.arrange(graph, { node -> screen.findWidgetForNode(node)?.takeIf { it.height > 0 }?.let { doubleArrayOf(it.node.getCardWidth().toDouble(), it.height.toDouble()) } ?: CoreLayout.savedSize(node) }, if (storage.isGridSnapEnabled) Math.max(16, storage.gridSnapSize) else 0))
        screen.rebuildWidgets()
        screen.markSummaryDirty()
        fitToView()
    }

    /** Fits the selection, or else the whole page, on screen. */
    fun fitToView() {
        val graph = screen.graph
        val nodes = graph.nodes
        if (nodes.isEmpty() && graph.boxes.isEmpty() && graph.stickyNotes.isEmpty()) {
            setView(40.0, 40.0, 1.0)
            notice("gui.gtcalcboard.toast.fit_view_empty")
            playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.0f)
            return
        }
        val sel = screen.selectionModel
        val hasSelection = sel.selectedNodeIds.isNotEmpty() || sel.selectedBoxIds.isNotEmpty() || sel.selectedNoteIds.isNotEmpty()
        val b = doubleArrayOf(Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE)
        for (n in nodes) { if (!hasSelection || n.id in sel.selectedNodeIds) grow(b, n) }
        for (f in graph.boxes) { if (!hasSelection || f.id in sel.selectedBoxIds) CoreModelBox.grow(b, f.posX, f.posY, f.width, f.height) }
        for (note in graph.stickyNotes) { if (!hasSelection || note.id in sel.selectedNoteIds) CoreModelBox.grow(b, note.posX, note.posY, note.width, note.height) }
        if (b[0] == Double.MAX_VALUE) { for (n in nodes) grow(b, n) }
        if (b[0] == Double.MAX_VALUE) return
        fitBounds(b, 1.5)
        notice("gui.gtcalcboard.toast.fit_view")
        playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.2f)
    }

    /** Moves the view so these machines are on screen. Used by the Overview rows. */
    fun showNodes(nodeIds: Collection<String>) {
        val b = doubleArrayOf(Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE)
        for (n in screen.graph.nodes) { if (n.id in nodeIds) grow(b, n) }
        if (b[0] != Double.MAX_VALUE) fitBounds(b, 1.0)
    }

    fun fitBounds(b: DoubleArray, maxZoom: Double) {
        val contentW = Math.max(60.0, b[2] - b[0])
        val contentH = Math.max(60.0, b[3] - b[1])
        // Fit into the board area: right of the Overview, left of the Details panel, between the top and bottom bars.
        val left = screen.canvasLeft.toDouble()
        val right = (screen.width - screen.summaryRightOffset).toDouble()
        val top = screen.headerBottomY.toDouble()
        val bottom = (screen.height - ClientGuiWidgets.StatusBar.BAR_HEIGHT).toDouble()
        val padding = 60.0
        val zoom = screen.crispZoom(clamp(Math.min(Math.max(150.0, right - left - padding * 2) / contentW, Math.max(150.0, bottom - top - padding * 2) / contentH), 0.25, maxZoom))
        setView((left + right) / 2.0 - (b[0] + contentW / 2.0) * zoom, (top + bottom) / 2.0 - (b[1] + contentH / 2.0) * zoom, zoom)
    }

    fun setView(panX: Double, panY: Double, zoom: Double) {
        screen.setPanX(panX)
        screen.setPanY(panY)
        screen.setZoom(zoom)
        ClientGuiScreen.lastPanX = panX
        ClientGuiScreen.lastPanY = panY
        ClientGuiScreen.lastZoom = zoom
        val active = CoreStorage.getInstance().pageManager.activePage
        active.panX = panX
        active.panY = panY
        active.setZoom(zoom)
    }

    fun selectedNodes() = screen.selectionModel.selectedNodeIds.let { ids -> screen.graph.nodes.filter { it.id in ids } }

    fun scaleLoopToSteadyState(targetNodeId: String?): Boolean {
        val graph = screen.graph
        val targetNode = graph.findNodeById(targetNodeId) ?: return false
        val subCmds = CoreSolver.fitLoop(graph, targetNode).map { (id, c) -> CoreHistory.ModifyProperty.machineCount(id, c[0], c[1]) }
        if (subCmds.isEmpty()) return false
        screen.recordCommand(CoreHistory.Compound(subCmds, "Scale loop to steady state"))
        screen.rebuildWidgets()
        screen.markSummaryDirty()
        ClientTutorial.onLoopScaled()
        notice("message.gtcalcboard.steady_state_scaled", subCmds.size.toString(), CoreUtil.Numbers.formatCompactNumber(Math.max(0.001, Math.round(targetNode.machineCount * 1000.0) / 1000.0)))
        playSound(SoundEvents.PLAYER_LEVELUP, 1.2f)
        return true
    }

    companion object {
        fun notice(key: String, vararg args: Any?) { ClientGuiWidgets.Notice.show(Component.translatable(key, *args)) }
        fun problem(key: String, vararg args: Any?) { ClientGuiWidgets.Notice.problem(Component.translatable(key, *args)) }
        fun isTierCandidate(node: CoreModelNode) = node.energyType == CoreModelTypes.Energy.ELECTRIC_EU && !node.isModule
        fun grow(b: DoubleArray, n: CoreModelNode) { CoreModelBox.grow(b, n.posX, n.posY, n.getCardWidth().toDouble(), n.displayHeight.toDouble()) }

        /** The page tier, raised to the recipe's own tier, then checked by the machine's mod for single blocks. */
        fun resolveEffectiveTier(node: CoreModelNode, targetTier: Voltage): Voltage? {
            val tier = Provisioning.atLeast(targetTier, node.recipeTier)
            return if (node.isMultiblock) tier else CoreMods.getAdapterForNode(node).sanitizeTargetTier(node, tier)
        }

        fun needsTierChange(node: CoreModelNode, effectiveTier: Voltage?): Boolean {
            if (!node.isMultiblock) return node.targetTier != effectiveTier
            if (!CompatGregtechHatches.EnergyCalculator.requiresEnergyHatch(node)) return false
            val hatches = node.addons.filterIsInstance<CompatGregtechAddons.EnergyHatch>()
            if (hatches.any { it.kind != CompatGregtechAddons.EnergyHatch.Kind.NORMAL || it.amperage > 2 }) return false
            return hatches.size != 1 || hatches[0].tier != effectiveTier
        }

        fun countBatchApplicableNodes(graph: CoreModelGraph?, targetTier: Voltage?): Int {
            if (graph == null || targetTier == null) return 0
            return graph.nodes.count { isTierCandidate(it) && needsTierChange(it, resolveEffectiveTier(it, targetTier)) }
        }

        /** The new machine name, keeping a " (...)" suffix of the old name. */
        fun computeSwitchedNodeName(oldName: String?, newMachineName: String): String {
            if (newMachineName.isBlank()) return oldName ?: ""
            if (oldName.isNullOrBlank()) return newMachineName
            val parenIdx = oldName.indexOf(" (")
            return if (parenIdx >= 0 && oldName.endsWith(")")) newMachineName + oldName.substring(parenIdx) else newMachineName
        }

        /** The machine a recipe runs in, for telling whether two recipes can share one. */
        fun machineOf(n: CoreModelNode) = n.machineIcon ?: n.availableWorkstations.firstOrNull()

        /** What a slot still lacks (an input) or has left over (an output) past its wires, per second. */
        fun missingRate(graph: CoreModelGraph, node: CoreModelNode, side: Side, port: Int): Double {
            val stats = if (side == Side.INPUT) graph.getInputPortStats(node, port) else graph.getOutputPortStats(node, port)
            return Math.max(0.0, stats.requiredOrProducedRate - stats.connectedRate)
        }

        /** Records the grouping for undo and tells the player; shared by the right-click menu and the toolbar. */
        fun recordModuleGrouping(screen: ClientGuiScreen, graph: CoreModelGraph, origNodes: List<CoreModelNode>, origEdges: List<ConnectionEdge>, moduleNode: CoreModelNode) {
            screen.recordCommand(CoreHistory.GroupModule(origNodes.filterNot(graph.nodes::contains), moduleNode, origEdges, ArrayList(graph.connections)))
            screen.clearSelection()
            screen.rebuildWidgets()
            screen.markSummaryDirty()
            ClientTutorial.onModuleGrouped()
            notice("message.gtcalcboard.group_success", moduleNode.containedMachineCount.toString())
            playSound(SoundEvents.UI_STONECUTTER_TAKE_RESULT, 1.2f)
        }
    }

    /** Sets the voltage tier, or the energy hatch of a multiblock, when a machine is added to a page. */
    object Provisioning {
        fun atLeast(tier: Voltage, minimum: Voltage?) = if (minimum != null && minimum.ordinal > tier.ordinal) minimum else tier

        fun provision(node: CoreModelNode?, page: CoreStoragePages.Page?) {
            if (node == null) return
            val targetTier = (if (page != null) page.defaultVoltageTier else Voltage.LV) ?: return
            if (node.energyType != CoreModelTypes.Energy.ELECTRIC_EU) return
            val effectiveTier = atLeast(targetTier, if (node.isGenerator && node.isMultiblock && node.baseEUt > 0) Voltage.getTierForVoltage(Math.ceil(node.baseEUt / 2.0).toLong()) else node.recipeTier)
            if (node.isMultiblock) { provisionMultiblock(node, page, effectiveTier) }
            else { provisionSingleblock(node, CoreMods.getAdapterForNode(node).sanitizeTargetTier(node, effectiveTier)) }
        }

        fun provisionMultiblock(node: CoreModelNode, page: CoreStoragePages.Page?, effectiveTier: Voltage) {
            if (page != null && page.autoEquipEnergyHatches == Toggle.OFF) return
            if (node.addons.any { it.category == CoreCatalogAddon.Category.ENERGY_HATCH }) return
            if (CoreModelTypes.Presets.INSTANCE.getPreset(node.recipeCategoryId)?.addons?.any { it.category == CoreCatalogAddon.Category.ENERGY_HATCH } == true) return
            CompatGregtechHatches.EnergyHatches.installDefaultEnergyHatch(node, effectiveTier)
        }

        fun provisionSingleblock(node: CoreModelNode, effectiveTier: Voltage?) {
            node.targetTier = effectiveTier
            CoreModelNodeLogic.Workstations.getWorkstationForTier(node, node.targetTier ?: effectiveTier)?.let { node.machineIcon = it }
            node.markOverclockDirty()
        }
    }

    /** Board actions run from the toolbar, hotkeys and menus. */
    class Toolbar(val screen: ClientGuiScreen) {
        fun performAutoConnect() {
            if (Screen.hasShiftDown()) { performAutoConnectWithFilter(screen, null) }
            else { screen.dialogManager.openAutoConnectDialog() }
        }

        fun performAutoConnectForSelection(targetNodeIds: Set<String>) { if (targetNodeIds.size >= 2) runAutoConnect(screen, null, targetNodeIds, "Auto Connect Selection ", "gui.gtcalcboard.toast.auto_connected_selection", "gui.gtcalcboard.toast.no_connections_selection") }

        /** Alt: exact, Shift: no waste, otherwise the Default Ratio Mode setting. */
        fun performBalance() {
            if (Screen.hasAltDown()) { performBalance(Mode.FRACTIONAL) }
            else if (Screen.hasShiftDown()) { performBalance(Mode.HARMONIZED) }
            else { performBalance(if (CoreStorage.getInstance().isBalanceFractionalDefault) Mode.FRACTIONAL else Mode.INTEGER_CEIL) }
        }

        /** Balances using the "Default Ratio Mode" setting, ignoring held keys so that Alt+R can use it. */
        fun performDefaultBalance() {
            // Tutorial steps wait for the whole-number version.
            performBalance(if (CoreStorage.getInstance().isBalanceFractionalDefault && ClientTutorial.active == Toggle.OFF) Mode.FRACTIONAL else Mode.INTEGER_CEIL)
        }

        fun performBalance(mode: Mode) {
            val graph = screen.graph
            val baseNode = anchorNode(graph)
            val baseName = if (baseNode != null) baseNode.name else "Graph"
            val oldCounts = graph.nodes.associateTo(HashMap()) { it.id to it.machineCount }
            val result = if (baseNode == null) null else when (mode) {
                Mode.HARMONIZED -> CoreSolverBalance.balanceHarmonized(graph, baseNode)
                Mode.FRACTIONAL -> CoreSolverBalance.balanceFromAnchor(graph, baseNode, CoreSolverBalance.Counts.FRACTIONAL)
                Mode.INTEGER_CEIL -> graph.balanceFromAnchor(baseNode)
            }
            val subCmds = ArrayList<CoreHistory.Command>()
            for (n in graph.nodes) {
                val oldC = oldCounts.getOrDefault(n.id, 1.0)
                if (Math.abs(oldC - n.machineCount) > EPS) subCmds.add(CoreHistory.ModifyProperty.machineCount(n.id, oldC, n.machineCount))
            }
            if (subCmds.isNotEmpty()) screen.recordCommand(CoreHistory.Compound(subCmds, when (mode) { Mode.HARMONIZED -> "Balance, no waste ($baseName)"; Mode.FRACTIONAL -> "Balance, exact ($baseName)"; Mode.INTEGER_CEIL -> "Balance ($baseName)" }))
            refreshCounts()
            when (mode) {
                Mode.HARMONIZED -> ClientTutorial.onIntegerRatioTriggered()
                Mode.FRACTIONAL -> ClientTutorial.onFractionalRatioTriggered()
                Mode.INTEGER_CEIL -> ClientTutorial.onBalanceTriggered()
            }
            if (result != null && result.hasDivergence()) {
                problem("message.gtcalcboard.auto_ratio_divergence_toast", result.divergentNodeIds.size)
                playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.8f)
            }
            else if (mode == Mode.HARMONIZED && baseNode != null) {
                notice("message.gtcalcboard.auto_ratio_harmonized", baseName, baseNode.machineCount.toInt())
                playSound(SoundEvents.PLAYER_LEVELUP, 1.2f)
            }
            else {
                notice(if (mode == Mode.FRACTIONAL && baseNode != null) "message.gtcalcboard.auto_ratio_fractional" else "message.gtcalcboard.auto_ratio_matched", baseName)
                playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f)
            }
        }

        fun refreshCounts() {
            for (w in screen.nodeWidgets) w.invalidateCache()
            screen.markSummaryDirty()
        }

        /** Max Flow: every machine to MAX tier (or its recipe tier if higher), then Balance. */
        fun performMaxThroughputOptimization() {
            class Old(val tier: Voltage?, val overclock: CoreModelTypes.Overclock, val parallel: Int, val count: Double)
            val graph = screen.graph
            val baseNode = anchorNode(graph)
            val old = graph.nodes.associateTo(HashMap()) { it.id to Old(it.targetTier, it.overclockMode, it.parallel, it.machineCount) }
            for (n in graph.nodes) n.targetTier = Provisioning.atLeast(Voltage.MAX, n.recipeTier)
            if (baseNode != null) graph.balanceFromAnchor(baseNode)
            val subCmds = ArrayList<CoreHistory.Command>()
            for (n in graph.nodes) {
                val o = old[n.id] ?: continue
                if (o.tier != n.targetTier) subCmds.add(CoreHistory.ModifyProperty.targetTier(n.id, o.tier, n.targetTier))
                if (o.overclock != n.overclockMode) subCmds.add(CoreHistory.ModifyProperty.overclockMode(n.id, o.overclock, n.overclockMode))
                if (o.parallel != n.parallel) subCmds.add(CoreHistory.ModifyProperty.parallel(n.id, o.parallel, n.parallel))
                if (Math.abs(o.count - n.machineCount) > EPS) subCmds.add(CoreHistory.ModifyProperty.machineCount(n.id, o.count, n.machineCount))
            }
            if (subCmds.isNotEmpty()) screen.recordCommand(CoreHistory.Compound(subCmds, "Max Flow Optimization"))
            refreshCounts()
            notice("message.gtcalcboard.max_flow_optimized", "MAX")
            playSound(SoundEvents.PLAYER_LEVELUP, 1.2f)
        }

        fun performGroupIntoModule() {
            val graph = screen.graph
            val selectedIds = screen.selectionModel.selectedNodeIds
            if (selectedIds.size < 2 && graph.nodes.size < 2) return problem("message.gtcalcboard.group_min_nodes")
            val origNodes = ArrayList(graph.nodes)
            val origEdges = ArrayList(graph.connections)
            val name = text("gui.gtcalcboard.default_compound_name")
            (if (selectedIds.size >= 2) graph.groupIntoModule(selectedIds, name) else graph.groupIntoModule(name))?.let { recordModuleGrouping(screen, graph, origNodes, origEdges, it) }
        }

        companion object {
            fun performAutoConnectWithFilter(screen: ClientGuiScreen?, allowedItemIds: Set<ResourceLocation>?) { if (screen != null) runAutoConnect(screen, allowedItemIds, null, "Auto Connect ", "gui.gtcalcboard.toast.auto_connected", "gui.gtcalcboard.dialog.auto_connect.no_connections") }

            fun runAutoConnect(screen: ClientGuiScreen, allowedItemIds: Set<ResourceLocation>?, targetNodeIds: Set<String>?, label: String, doneKey: String, noneKey: String) {
                val subCommands = ArrayList<CoreHistory.Command>()
                val addedEdges = autoConnect(screen.graph, subCommands, allowedItemIds, targetNodeIds)
                if (addedEdges.isNotEmpty()) subCommands.add(CoreHistory.AddNodes(listOf(), addedEdges, label + addedEdges.size + " wires"))
                if (subCommands.isEmpty()) { problem(noneKey) }
                else {
                    screen.recordCommand(if (subCommands.size == 1) subCommands[0] else CoreHistory.Compound(subCommands, label + addedEdges.size + " wires"))
                    notice(doneKey, addedEdges.size.toString())
                    playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f)
                }
                screen.markSummaryDirty()
            }

            fun autoConnect(graph: CoreModelGraph, subCommands: MutableList<CoreHistory.Command>, allowedItemIds: Set<ResourceLocation>?, targetNodeIds: Set<String>?): List<ConnectionEdge> {
                val addedEdges = ArrayList<ConnectionEdge>()
                val index = AutoConnectGraphIndex(graph)
                for (from in graph.nodes) {
                    if (targetNodeIds != null && from.id !in targetNodeIds) continue
                    for ((outIdx, out) in from.outputs.withIndex()) {
                        for (to in graph.nodes) {
                            if (from === to || (targetNodeIds != null && to.id !in targetNodeIds)) continue
                            for ((inIdx, input) in to.inputs.withIndex()) {
                                if (!canConnectPort(graph, index, from, out, to, inIdx, input)) continue
                                val itemKey = out.id ?: input.id
                                if (allowedItemIds != null && (itemKey == null || itemKey !in allowedItemIds)) continue
                                if (index.isPortConnected(graph, from.id, outIdx, to.id, inIdx)) continue
                                if (!from.isJunction && index.isOutputFeedingJunction(graph, from.id, outIdx, targetNodeIds) && !to.isJunction) continue
                                // When a junction already feeds this input, wire into the junction instead
                                var targetNode = to
                                var targetInIdx = inIdx
                                val feedingJunction = if (!from.isJunction && !to.isJunction) index.findFeedingJunction(graph, to.id, inIdx) else null
                                if (feedingJunction != null) {
                                    if (targetNodeIds != null && feedingJunction.id !in targetNodeIds) continue
                                    targetNode = feedingJunction
                                    targetInIdx = 0
                                    if (index.isPortConnected(graph, from.id, outIdx, targetNode.id, targetInIdx)) continue
                                }
                                // Pick the matching alternative on a still unfed input
                                if (!index.isInputPortFed(to.id, inIdx) && out != input && input.hasAlternatives()) {
                                    val oldAlt = input.id
                                    input.selectAlternative(out.id)
                                    if (oldAlt != input.id) subCommands.add(CoreHistory.SelectAlternative(to.id, inIdx, Side.INPUT, oldAlt, input.id))
                                }
                                val edge = ConnectionEdge(from.id, outIdx, targetNode.id, targetInIdx)
                                if (!index.containsEdge(edge)) {
                                    graph.addConnection(from.id, outIdx, targetNode.id, targetInIdx)
                                    addedEdges.add(edge)
                                    index.addEdge(edge)
                                }
                            }
                        }
                    }
                }
                return addedEdges
            }

            fun isReachable(graph: CoreModelGraph, startNodeId: String, targetNodeId: String): Boolean {
                if (startNodeId == targetNodeId) return true
                val visited = HashSet(setOf(startNodeId))
                val queue = ArrayDeque(listOf(startNodeId))
                while (queue.isNotEmpty()) {
                    val curr = queue.removeFirst()
                    for (edge in graph.connections) {
                        if (edge.fromNodeId != curr) continue
                        if (edge.toNodeId == targetNodeId) return true
                        if (visited.add(edge.toNodeId)) queue.add(edge.toNodeId)
                    }
                }
                return false
            }

            fun canConnectPort(graph: CoreModelGraph, index: AutoConnectGraphIndex, from: CoreModelNode, out: CoreModelRecipe.Stack, to: CoreModelNode, inIdx: Int, input: CoreModelRecipe.Stack): Boolean {
                val isExactMatch = out == input || out.id == input.id
                if (isExactMatch || index.isInputPortFed(to.id, inIdx)) return isExactMatch
                return input.matchesOrAlternative(out) && !isReachable(graph, to.id, from.id)
            }

            /** The page's base machine, or else its first machine. */
            fun anchorNode(graph: CoreModelGraph) = graph.findBaseNode() ?: graph.nodes.firstOrNull()
        }

        class AutoConnectGraphIndex(graph: CoreModelGraph) {
            val outEdges = HashMap<String, MutableList<ConnectionEdge>>()
            val inEdges = HashMap<String, MutableList<ConnectionEdge>>()
            val edgeSet = HashSet<ConnectionEdge>()

            init { graph.connections.forEach { addEdge(it) } }

            fun addEdge(edge: ConnectionEdge) {
                edgeSet.add(edge)
                outEdges.computeIfAbsent(edge.fromNodeId + ":" + edge.outputIndex) { ArrayList() }.add(edge)
                inEdges.computeIfAbsent(edge.toNodeId + ":" + edge.inputIndex) { ArrayList() }.add(edge)
            }

            fun containsEdge(edge: ConnectionEdge) = edge in edgeSet
            fun getOutEdges(fromNodeId: String, outIdx: Int): List<ConnectionEdge> = outEdges[fromNodeId + ":" + outIdx] ?: listOf()
            fun isInputPortFed(toNodeId: String, inIdx: Int) = inEdges.containsKey(toNodeId + ":" + inIdx)
            fun isOutputFeedingJunction(graph: CoreModelGraph, fromNodeId: String, outIdx: Int, targetNodeIds: Set<String>?) = getOutEdges(fromNodeId, outIdx).any { (targetNodeIds == null || it.toNodeId in targetNodeIds) && graph.findNodeById(it.toNodeId)?.isJunction == true }
            fun findFeedingJunction(graph: CoreModelGraph, toNodeId: String, inIdx: Int) = inEdges[toNodeId + ":" + inIdx].orEmpty().firstNotNullOfOrNull { e -> graph.findNodeById(e.fromNodeId)?.takeIf { it.isJunction } }

            /** True if the output already reaches that input, directly or through junctions. */
            fun isPortConnected(graph: CoreModelGraph, fromNodeId: String, outIdx: Int, toNodeId: String, inIdx: Int): Boolean {
                if (fromNodeId == toNodeId) return true
                val visited = HashSet<String>()
                val queue = ArrayDeque<String>()
                var edges = getOutEdges(fromNodeId, outIdx)
                while (true) {
                    for (edge in edges) {
                        if (edge.toNodeId == toNodeId && edge.inputIndex == inIdx) return true
                        val target = graph.findNodeById(edge.toNodeId)
                        if (target != null && target.isJunction && visited.add(target.id)) queue.add(target.id)
                    }
                    if (queue.isEmpty()) return false
                    edges = getOutEdges(queue.removeFirst(), 0)
                }
            }
        }
    }
}
