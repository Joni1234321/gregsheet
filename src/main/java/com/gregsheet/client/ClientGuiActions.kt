package com.gregsheet.client
import com.gregsheet.client.ClientGui.Safety.playSound
import com.gregsheet.compat.*
import com.gregsheet.core.*
import com.gregsheet.core.CoreModelNode.Anchoring
import com.gregsheet.core.CoreModelGraph.ConnectionEdge
import com.gregsheet.core.CoreModelNode.Facing
import com.gregsheet.core.CoreSolverBalance.Mode
import java.util.UUID
import net.minecraft.client.gui.screens.Screen
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.sounds.SoundEvents
import net.minecraftforge.common.MinecraftForge
/** Board edits: adding and removing elements, modules, tiers, undo/redo and the view. */
class ClientGuiActions(val screen: ClientGuiScreen) {
    fun batchApplyPageTargetVoltage() {
        val targetTier = CoreStorage.pageManager.activePage.defaultVoltageTier ?: return
        finishTier(applyTier(screen.graph, targetTier) ?: return, targetTier)
    }

    /** Every machine inside a module goes to the tier, from the module's card. One undo step. */
    fun setModuleTier(module: CoreModelNode, tier: Voltage) {
        finishTier(applyTierInside(module, tier) ?: return notice("gui.gregsheet.page_settings.apply_none_toast", tier.name), tier)
    }

    /** The machines on the module's page and in the modules there. Null when nothing changed. */
    fun applyTierInside(module: CoreModelNode, tier: Voltage): CoreHistory.Command? {
        val page = module.dedicatedSubPage ?: return null
        val steps = listOfNotNull(applyTier(page.graph, tier)) + page.graph.nodes.filter { it.isModule }.mapNotNull { applyTierInside(it, tier) }
        if (steps.isEmpty()) return null
        val kept = CoreSolverModules.keepPerSecond(page)
        page.graph.markSummaryDirty()
        CoreSolverModules.syncParentModule(page)
        return CoreHistory.InModule(module.id, CoreHistory.Compound(steps + kept, "Apply ${tier.name} inside ${module.name}"))
    }

    fun changedNodes(step: CoreHistory.Command): Int = when (step) {
        is CoreHistory.SetNodes -> step.before.size
        is CoreHistory.InModule -> changedNodes(step.onPage)
        is CoreHistory.Compound -> step.commands.sumOf { changedNodes(it) }
        else -> 0
    }

    fun finishTier(step: CoreHistory.Command, tier: Voltage) {
        screen.recordCommand(step)
        screen.rebuildWidgets()
        screen.markSummaryDirty()
        playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.0f)
        notice("gui.gregsheet.page_settings.apply_success_toast", tier.name, changedNodes(step))
    }

    /** Turns "×1 makes 1 a second" on or off for a module. Its cards' counts change with it, so each keeps making what it makes. */
    fun togglePerSecond(page: CoreStoragePages.Page) {
        val on = toggle(page.perSecond != Toggle.ON)
        val factor = if (on == Toggle.ON) CoreSolverModules.toOnePerSecond(page) ?: return problem("message.gregsheet.per_second_nothing", page.name) else 1.0
        val inside = page.graph.nodes.filter { !it.isJunction }.map { CoreHistory.ModifyProperty.machineCount(it.id, it.machineCount, it.machineCount * factor) }
        val step = CoreHistory.PerSecond(page.id, on, inside, CoreSolverModules.users(page.id).associate { (_, card) -> card.id to (card.machineCount to card.machineCount / factor) })
        step.redo(screen.graph)
        screen.recordCommand(step)
        screen.rebuildWidgets()
        screen.markSummaryDirty()
        playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.0f)
        notice(if (on == Toggle.ON) "message.gregsheet.per_second_on" else "message.gregsheet.per_second_off", page.name)
    }

    /** Picks the item or fluid a module is named after and shown by; null lets it pick by itself again. All its cards follow. */
    fun setModuleMain(page: CoreStoragePages.Page, side: Side, id: ResourceLocation?) {
        if (side == Side.INPUT) { page.mainInput = id }
        else { page.mainOutput = id }
        CoreSolverModules.syncParentModule(page)
        screen.rebuildWidgets()
        screen.markSummaryDirty()
        playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.0f)
    }

    /** Starts an empty module and opens its page. It is named after what it makes once it has machines, and waits in the Modules tab for a card. */
    fun newModule() {
        val id = UUID.randomUUID().toString()
        CoreStorage.PageRegistry.addModuleSubPage(id, tr("modules.new"), CoreModelGraph(), null, null)
        val page = CoreStorage.PageRegistry.resolvePage(id)!!
        page.naming = CoreModelNode.Naming.AUTO
        screen.openModule(page)
    }

    /** A card for the module, its top middle at a point on the board, or in the middle of the view. Every card of a module shows the same page. */
    fun placeModule(page: CoreStoragePages.Page, count: Double = 1.0, at: DoubleArray? = null): CoreModelNode? {
        if (CoreSolverModules.holds(page, CoreStorage.pageManager.activePage)) {
            problem("message.gregsheet.module_inside_itself", page.name)
            return null
        }
        val module = CoreSolverModules.card(page)
        module.machineCount = count
        val x = at?.get(0) ?: screen.toCanvasX((screen.canvasLeft + screen.width) / 2.0)
        val y = at?.get(1) ?: (screen.toCanvasY(screen.height / 2.0) - 40)
        val grid = if (ClientGuiCanvas.snapping) ClientGuiCanvas.gridSize() else 1
        module.setPos(ClientGuiCanvas.snap(x - module.cardWidth / 2, grid), ClientGuiCanvas.snap(y, grid))
        // Below whatever card is already there.
        while (screen.graph.nodes.any {
            Math.abs(it.posX - module.posX) < it.cardWidth && module.posY + module.displayHeight > it.posY - 20 && module.posY < it.posY + it.displayHeight + 20
        }) {
            module.setPos(module.posX, module.posY + 20)
        }
        screen.graph.addNode(module)
        screen.recordCommand(CoreHistory.AddNodes(listOf(module), listOf(), "Add module " + page.name))
        screen.selectNode(module.id, Toggle.OFF)
        screen.rebuildWidgets()
        screen.markSummaryDirty()
        playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f)
        return module
    }

    /** Lists a module made from a template and puts a card of it on the page, for that many a second of what it makes. */
    fun placeTemplate(page: CoreStoragePages.Page, count: Double, at: DoubleArray? = null): CoreModelNode? {
        CoreStorage.pageManager.addPage(page)
        return placeModule(page, count, at)
    }

    /** Puts a finished line of machines, on a graph of its own until now, under what is on the page, selected and in view. One undo step. */
    fun placeRoute(line: CoreModelGraph, oreName: String) {
        val cards = line.nodes.size
        placeLine(line, listOf())
        notice("message.gregsheet.ore_route_placed", oreName, cards)
    }

    /** Puts a line that makes power on the page, fed by whatever makes [from] there and has no wire yet. */
    fun placePower(line: CoreModelGraph, from: CoreModelRecipe.Stack) {
        val takers = line.nodes.filter { !it.isJunction }.flatMap { taker ->
            taker.inputs.indices.filter { i -> taker.inputs[i].matchesOrAlternative(from) && !taker.isPowerInput(i) && line.connections.none { it.toNodeId == taker.id && it.inputIndex == i } }
                .map { taker.id to it }
        }
        val feeds = screen.graph.nodes.flatMap { maker ->
            maker.outputs.indices.filter { i -> maker.outputs[i].matches(from) && !maker.isPowerOutput(i) && i !in maker.voidedOutputs && screen.graph.connections.none { it.fromNodeId == maker.id && it.outputIndex == i } }
                .flatMap { i -> takers.map { (id, slot) -> ConnectionEdge(maker.id, i, id, slot) } }
        }
        val cards = line.nodes.size
        placeLine(line, feeds)
        notice(if (feeds.isEmpty()) "message.gregsheet.power_placed" else "message.gregsheet.power_wired", from.displayName, cards)
    }

    /** The line's cards and wires, with wires from the page into it, under what is there. */
    fun placeLine(line: CoreModelGraph, feeds: List<ConnectionEdge>) {
        val nodes = line.nodes.toList()
        val top = screen.graph.nodes.maxOfOrNull { it.posY + it.displayHeight + 80 } ?: 0.0
        nodes.forEach { it.setPos(screen.graph.nodes.minOfOrNull { n -> n.posX } ?: 0.0, top) }
        CoreLayout.arrange(line, CoreLayout::savedSize, if (CoreStorage.isGridSnapEnabled) Math.max(16, CoreStorage.settings.gridSnapSize) else 0)
        val step = CoreHistory.AddNodes(nodes, line.connections.toList() + feeds, "Add machines")
        step.redo(screen.graph)
        screen.recordCommand(step)
        screen.rebuildWidgets()
        screen.markSummaryDirty()
        selectAndShow(nodes.map { it.id })
        playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f)
    }

    /** Gives this card a module of its own, a copy of the one it shared, so changing it leaves the other cards alone. */
    fun makeOwnCopy(module: CoreModelNode) {
        val shared = module.dedicatedSubPage ?: return
        val graph = CoreModelGraph()
        CoreStorageNodes.Clipboard.copyInto(shared.graph, graph)
        val id = UUID.randomUUID().toString()
        CoreStorage.PageRegistry.addModuleSubPage(id, shared.name, graph, CoreStorage.pageManager.activePage.id, module.id)
        module.subPageId = id
        module.dedicatedSubPage!!.perSecond = toggle(shared.perSecond == Toggle.ON)
        module.dedicatedSubPage!!.note = shared.note
        module.dedicatedSubPage!!.mainInput = shared.mainInput
        module.dedicatedSubPage!!.mainOutput = shared.mainOutput
        CoreSolverModules.syncModule(screen.graph, module, graph)
        screen.recordCommand(CoreHistory.ModifyProperty.moduleLink(module.id, shared.id, id))
        screen.rebuildWidgets()
        notice("message.gregsheet.module_own_copy", shared.name)
    }

    /** Deletes a module from the Modules list for good, after asking. One that a card still uses stays. */
    fun deleteModule(page: CoreStoragePages.Page) {
        val users = CoreSolverModules.users(page.id)
        if (users.isNotEmpty()) return problem("message.gregsheet.module_in_use", page.name, users.map { it.first.name }.distinct().joinToString(", "))
        screen.dialogManager.openConfirm(tr("modules.delete_title"), tr("modules.delete_message", page.name), tr("modules.delete")) {
            CoreStorage.pageManager.removePage(page.id)
            screen.rebuildWidgets()
            screen.markSummaryDirty()
        }
    }

    /** Every machine count on the page times [factor], so the page makes that much more of everything. One undo step. */
    fun scalePage(factor: Double) {
        if (CoreStorage.pageManager.activePage.perSecond == Toggle.ON) return problem("message.gregsheet.per_second_locked")
        val graph = screen.graph
        screen.recordCommand(CoreHistory.Compound(CoreSolverModules.scale(graph, factor), "Set page rate"))
        if (isModuleSubPage) CoreSolverModules.syncParentModule(CoreStorage.PageRegistry.findPageForGraph(graph))
        screen.rebuildWidgets()
        screen.markSummaryDirty()
    }

    /**
     * Sets a module card's own count so that it holds [count] of one of the machines inside; the module and its other cards stay as they are. With
     * [balance] the page is then balanced around the card. One undo step.
     */
    fun setInsideCount(module: CoreModelNode, type: CoreSolverModules.Inside, count: Double, balance: Toggle) {
        setCount(module, count / type.count, balance, "Set ${type.name} count")
    }

    /** Sets a card's count, exact. With [balance] the page is then balanced around the card. One undo step. */
    fun setCount(node: CoreModelNode, count: Double, balance: Toggle, step: String) {
        val graph = screen.graph
        val steps = ArrayList<CoreHistory.Command>()
        steps.add(CoreHistory.ModifyProperty.machineCount(node.id, node.machineCount, count))
        if (balance == Toggle.ON && node.anchoring == Anchoring.FREE) {
            steps.add(ClientGuiCard.Interaction.createBaseToggleCommand(graph.findBaseNode(), node, Anchoring.ANCHOR))
        }
        steps.forEach { it.redo(graph) }
        if (balance == Toggle.ON) { screen.toolbarWidget.actionHandler.performDefaultBalance(steps) }
        else { screen.recordCommand(CoreHistory.Compound(steps, step)) }
        screen.rebuildWidgets()
        screen.markSummaryDirty()
    }

    fun removeNode(widget: ClientGuiCard?) {
        val targetNode = widget?.node ?: return
        val graph = screen.graph
        val removedNodes = if (targetNode.isCompoundNode) graph.findCompoundSiblingNodes(targetNode.compoundGroupId) else listOf(targetNode)
        val targetNodeIds = removedNodes.mapTo(HashSet()) { it.id }
        val removedEdges = graph.connections.filter { it.fromNodeId in targetNodeIds || it.toNodeId in targetNodeIds }
        graph.removeNode(targetNode)
        screen.recordCommand(CoreHistory.RemoveNodes(removedNodes, removedEdges, "Delete " + targetNode.name))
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
        notice("message.gregsheet.flipped_nodes", newStates.size)
    }

    fun switchMachineWorkstation(node: CoreModelNode, newWs: ResourceLocation?, newMachineDisplayName: String? = null) {
        if (newWs == null || node.machineIcon == newWs) return
        val before = CoreHistory.SetNodes.save(listOf(node))
        CoreModelNodeLogic.HardwareSync.reconcileForMachine(node, newWs)
        ClientTutorial.onMachineSwitched(node, newWs)
        val machineDisplayName =
            if (!newMachineDisplayName.isNullOrBlank()) newMachineDisplayName
            else CoreModelNodeLogic.Workstations.getWorkstationDisplayName(newWs)
        val graph = screen.graph
        node.name = computeSwitchedNodeName(node.name, machineDisplayName)
        if (node.isCompoundNode) {
            graph.syncCompoundParameters(node)
            for (sibling in graph.findCompoundSiblingNodes(node.compoundGroupId)) {
                if (sibling.id != node.id) sibling.name = computeSwitchedNodeName(sibling.name, machineDisplayName)
            }
        }
        screen.recordCommand(CoreHistory.SetNodes.since(graph, before, null, "Switch machine to $machineDisplayName"))
        screen.markSummaryDirty()
        screen.rebuildWidgets()
        rebindMachineConfig(node)
        notice("message.gregsheet.machine_switched", machineDisplayName)
    }

    fun rebindMachineConfig(node: CoreModelNode) {
        val dialog = screen.dialogManager.machineConfigDialog
        if (dialog == null || !dialog.isVisible) return
        dialog.rebind(node)
        dialog.rememberState()
    }

    fun switchNodeRecipe(targetNode: CoreModelNode, newRecipeTemplate: CoreModelNode) {
        screen.recordCommand(screen.graph.switchNodeRecipe(targetNode, newRecipeTemplate))
        screen.markSummaryDirty()
        for (widget in screen.nodeWidgets) { if (widget.node.id == targetNode.id) widget.invalidateCache() }
        rebindMachineConfig(targetNode)
        notice("message.gregsheet.recipe_switched", targetNode.name)
    }

    fun swapOre(slot: CoreSolverOres.OreSlot, ore: CoreSolverOres.OreChoice, oreName: String) {
        val result = CoreSolverOres(screen.graph, ClientSearch.Source()).swap(slot, ore.material) ?: return problem("message.gregsheet.ore_swap_failed",
            oreName)
        finishSwap(result.command, oreName, result.changedMachines, result.leftBehind, "message.gregsheet.ore_swapped_partly")
    }

    /** A wire into a card for any material: the card, and the line after it, move to the item's material and the wire is made; one undo step. */
    fun wireIntoGeneric(from: CoreModelNode, outputIndex: Int, to: CoreModelNode, inputIndex: Int, itemName: String) {
        val result = CoreSolverOres(screen.graph, ClientSearch.Source()).adopt(from, outputIndex, to, inputIndex) ?: return problem("message.gregsheet.generic_no_recipe",
            to.machineDisplayName, itemName)
        finishSwap(result.command, itemName, result.changedMachines, result.leftBehind, "message.gregsheet.ore_swapped_partly")
    }

    /** Swap Ore on a module card: every machine on its page follows, or nothing changes. */
    fun swapModuleOre(module: CoreModelNode, slot: CoreSolverOres.OreSlot, ore: CoreSolverOres.OreChoice, oreName: String) {
        val page = CoreSolverModules.pageGraph(module) ?: return
        val result = CoreSolverOres(page, ClientSearch.Source()).swapModule(screen.graph, module, slot, ore.material)
        if (result.blockedBy != null) return problem("message.gregsheet.module_ore_blocked", result.blockedBy, oreName)
        CoreSolverModules.syncParentModule(module.dedicatedSubPage)
        finishSwap(result.command!!, oreName, result.changedMachines, result.cutOutside, "message.gregsheet.module_ore_wires_cut")
    }

    /** Records an ore swap. The machines it left behind, or whose outer wires it cut, end up selected. */
    fun finishSwap(command: CoreHistory.Command, oreName: String, changed: Int, picked: Set<String>, partlyKey: String) {
        screen.recordCommand(command)
        if (isModuleSubPage) CoreSolverModules.syncParentModule(CoreStorage.PageRegistry.findPageForGraph(screen.graph))
        screen.rebuildWidgets()
        screen.markSummaryDirty()
        if (picked.isEmpty()) return notice("message.gregsheet.ore_swapped", oreName, changed)
        screen.clearSelection()
        picked.forEach { screen.selectNode(it, Toggle.ON) }
        notice(partlyKey, oreName, changed, picked.size)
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
        if (members.size < 2) return problem("message.gregsheet.share_pick_two")
        val group = picked.firstOrNull { graph.isShared(it) }?.properties?.get(CoreModelProps.SHARED_GROUP) ?: UUID.randomUUID().toString()
        val first = members.first()
        if (members.any { machineOf(it) != machineOf(first) }) return problem("message.gregsheet.share_same_machine")
        val before = CoreHistory.SetNodes.save(members)
        for (n in members) n.properties.set(CoreModelProps.SHARED_GROUP, group)
        graph.syncSharedHardware(first)
        screen.recordCommand(CoreHistory.SetNodes.since(graph, before, null, "Share one machine"))
        graph.invalidatePortStatsCache()
        screen.rebuildWidgets()
        screen.markSummaryDirty()
        ClientTutorial.onShared()
        notice("message.gregsheet.shared", members.size)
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

    fun addJunctionAt(canvasX: Double, canvasY: Double) {
        val junction = CoreModelNode.createJunction(canvasX - 16, canvasY - 16)
        screen.graph.addNode(junction)
        screen.recordCommand(CoreHistory.AddNodes(listOf(junction), listOf(), "Add Junction Node"))
        screen.rebuildWidgets()
        screen.markSummaryDirty()
        playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f)
    }

    /**
     * Take from Outside (an input) or Send Out (an output): a source or drain tile wired to the slot at what it lacks or has left over, endless or a void when
     * nothing.
     */
    fun addOutsideTile(port: Port, x: Double, y: Double) {
        val rate = screen.graph.missingRate(port)
        addWiredJunction(port, x, y, if (port.side == Side.INPUT) (if (rate > EPS) Supply.FIXED_RATE else Supply.INFINITE)
            else if (rate > EPS) Supply.FIXED_DRAIN else Supply.VOID_SINK, rate)
    }

    /**
     * A junction wired to a slot, the end of its wire at (x, y), as one undo step. Mode null keeps it a plain junction; rate is a fixed supply's or drain's.
     */
    fun addWiredJunction(port: Port, x: Double, y: Double, mode: Supply?, rate: Double) {
        val graph = screen.graph
        val junction = CoreModelNode.createJunction(x, y)
        junction.bindJunctionIngredient(port.stack)
        junction.targetBatchAmount = 0.0
        if (mode != null) junction.supplyMode = mode
        if (mode == Supply.FIXED_RATE) { junction.externalSupplyRate = rate }
        else if (mode == Supply.FIXED_DRAIN) { junction.externalDrainRate = rate }
        // The junction's slot meets the wire: its output on the right edge for an input, its input on the left for an output.
        junction.setPos(if (port.side == Side.INPUT) x - junction.cardWidth else x, y - junction.displayHeight / 2.0)
        graph.addNode(junction)
        val edge = ConnectionEdge.at(port.side, port.node.id, port.index, junction.id)
        graph.addConnection(edge)
        screen.recordCommand(CoreHistory.AddNodes(listOf(junction), listOf(edge), if (mode == null) "Add Junction Node"
            else "Add " + mode.name + " Junction Node"))
        screen.rebuildWidgets()
        screen.markSummaryDirty()
        MinecraftForge.EVENT_BUS.post(Events.Graph.JunctionInserted(graph, null, junction))
        playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f)
    }

    val isModuleSubPage get() = CoreStorage.PageRegistry.findPageForGraph(screen.graph)?.isModuleSubPage == true

    fun bringNodeToFront(node: CoreModelNode) {
        screen.graph.bringNodeToFront(node)
        val i = screen.nodeWidgets.indexOfFirst { it.node === node }
        if (i >= 0) screen.nodeWidgets.add(screen.nodeWidgets.removeAt(i))
    }

    fun undo() { undoOrRedo(Toggle.ON) }
    fun redo() { undoOrRedo(Toggle.OFF) }

    fun undoOrRedo(undo: Toggle) {
        val history = CoreStorage.pageManager.activePage.historyManager
        val cmd = (if (undo == Toggle.ON) history.undo(screen.graph) else history.redo(screen.graph)) ?: return
        screen.rebuildWidgets()
        screen.markSummaryDirty()
        if (undo == Toggle.ON) {
            ClientTutorial.onUndo()
            notice("message.gregsheet.undo", cmd.description)
        }
        else {
            ClientTutorial.onRedo()
            notice("message.gregsheet.redo", cmd.description)
        }
    }

    /** Lays the page out along its wires, then fits it on screen. One undo puts it back. */
    fun arrangeBoard() {
        val graph = screen.graph
        if (graph.nodes.isEmpty()) return
        screen.recordCommand(CoreLayout.arrange(graph,
            { node -> screen.findWidgetForNode(node)?.takeIf { it.height > 0 }?.let { doubleArrayOf(it.node.cardWidth.toDouble(),
                it.height.toDouble()) } ?: CoreLayout.savedSize(node) },
            if (CoreStorage.isGridSnapEnabled) Math.max(16, CoreStorage.settings.gridSnapSize) else 0))
        screen.rebuildWidgets()
        screen.markSummaryDirty()
        fitToView()
    }

    /** Fits the selection, or else the whole page, on screen. */
    fun fitToView() {
        val graph = screen.graph
        val nodes = graph.nodes
        if (nodes.isEmpty()) {
            screen.setView(40.0, 40.0, 1.0)
            notice("gui.gregsheet.toast.fit_view_empty")
            playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.0f)
            return
        }
        val sel = screen.selectionModel
        val hasSelection = sel.selectedNodeIds.isNotEmpty()
        val b = doubleArrayOf(Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE)
        for (n in nodes) { if (!hasSelection || n.id in sel.selectedNodeIds) grow(b, n) }
        if (b[0] == Double.MAX_VALUE) { for (n in nodes) grow(b, n) }
        if (b[0] == Double.MAX_VALUE) return
        fitBounds(b, 1.5)
        notice("gui.gregsheet.toast.fit_view")
        playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.2f)
    }

    /** Moves the view so these machines are on screen. Used by the Overview rows. */
    fun showNodes(nodeIds: Collection<String>) {
        val b = doubleArrayOf(Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE)
        for (n in screen.graph.nodes) { if (n.id in nodeIds) grow(b, n) }
        if (b[0] != Double.MAX_VALUE) fitBounds(b, 1.0)
    }

    /** Selects those of these machines that are on the open page and moves the view to them. */
    fun selectAndShow(nodeIds: Collection<String>) {
        val ids = nodeIds.filter { screen.graph.findNodeById(it) != null }
        screen.selectionModel.clear()
        screen.selectionModel.selectedNodeIds.addAll(ids)
        showNodes(ids)
    }

    fun fitBounds(b: DoubleArray, maxZoom: Double) {
        val contentW = Math.max(60.0, b[2] - b[0])
        val contentH = Math.max(60.0, b[3] - b[1])
        // Fit into the board area: right of the Overview, left of the Details panel, under the top bar.
        val left = screen.canvasLeft.toDouble()
        val right = (screen.width - screen.summaryRightOffset).toDouble()
        val top = screen.headerBottomY.toDouble()
        val bottom = screen.height.toDouble()
        // Small on purpose: crispZoom rounds down to a whole step, so a wide border costs a line of cards half its size.
        val padding = 24.0
        val zoom = screen.crispZoom(clamp(Math.min(Math.max(150.0, right - left - padding * 2) / contentW, Math.max(150.0, bottom - top - padding * 2) / contentH),
            0.25, maxZoom))
        screen.setView((left + right) / 2.0 - (b[0] + contentW / 2.0) * zoom, (top + bottom) / 2.0 - (b[1] + contentH / 2.0) * zoom, zoom)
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
        notice("message.gregsheet.steady_state_scaled", subCmds.size.toString(),
            Numbers.formatCompactNumber(Math.max(0.001, Math.round(targetNode.machineCount * 1000.0) / 1000.0)))
        playSound(SoundEvents.PLAYER_LEVELUP, 1.2f)
        return true
    }

    companion object {
        fun notice(key: String, vararg args: Any?) { ClientGuiWidgets.Notice.show(Component.translatable(key, *args)) }
        fun problem(key: String, vararg args: Any?) { ClientGuiWidgets.Notice.problem(Component.translatable(key, *args)) }
        fun isTierCandidate(node: CoreModelNode) = node.energyType == Energy.ELECTRIC_EU && !node.isModule

        /** Grows the bounds {minX, minY, maxX, maxY} round the card. */
        fun grow(b: DoubleArray, n: CoreModelNode, height: Int = n.displayHeight) {
            b[0] = Math.min(b[0], n.posX)
            b[1] = Math.min(b[1], n.posY)
            b[2] = Math.max(b[2], n.posX + n.cardWidth)
            b[3] = Math.max(b[3], n.posY + height)
        }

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

        /** Puts every electric machine of the graph on the tier, or on its recipe's own when that is higher. The undo step, or null when nothing changed. */
        fun applyTier(graph: CoreModelGraph, tier: Voltage): CoreHistory.SetNodes? {
            val before = LinkedHashMap<String, CompoundTag>()
            for (node in graph.nodes) {
                if (!isTierCandidate(node)) continue
                val effectiveTier = resolveEffectiveTier(node, tier)
                if (!needsTierChange(node, effectiveTier)) continue
                CoreHistory.SetNodes.save(before, node)
                if (node.isMultiblock) { CompatGregtechHatches.EnergyHatches.installDefaultEnergyHatch(node, effectiveTier) }
                else { Provisioning.provisionSingleblock(node, effectiveTier) }
                if (node.isCompoundNode) node.parentGraph?.syncCompoundParameters(node)
            }
            return if (before.isEmpty()) null else CoreHistory.SetNodes.since(graph, before, null, "Apply ${tier.name} to ${before.size} machines")
        }

        /** What a page would make and use with every machine on it, and in the modules there, on the tier. Worked out on a copy. */
        fun summaryAtTier(page: CoreModelGraph, tier: Voltage) = CoreSolverSummary.computeSummary(copyAtTier(page, tier))

        /** The copy's modules get copies of their pages too: a card looks its page up by id, and must not touch the real one. */
        fun copyAtTier(page: CoreModelGraph, tier: Voltage): CoreModelGraph {
            val copy = page.copy()!!
            applyTier(copy, tier)
            for (module in copy.nodes.filter { it.isModule }) {
                val inside = copyAtTier(module.subGraph ?: continue, tier)
                module.subPageId = ""
                module.subGraph = inside
                CoreSolverModules.syncModule(copy, module, inside)
            }
            return copy
        }

        fun countBatchApplicableNodes(graph: CoreModelGraph, targetTier: Voltage?): Int {
            if (targetTier == null) return 0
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

        /** Records the grouping for undo and tells the player; shared by the right-click menu and the toolbar. */
        fun recordModuleGrouping(screen: ClientGuiScreen, graph: CoreModelGraph, origNodes: List<CoreModelNode>, origEdges: List<ConnectionEdge>,
            moduleNode: CoreModelNode) {
            screen.recordCommand(CoreHistory.GroupModule(origNodes.filterNot(graph.nodes::contains), moduleNode, origEdges, ArrayList(graph.connections)))
            screen.clearSelection()
            screen.rebuildWidgets()
            screen.markSummaryDirty()
            ClientTutorial.onModuleGrouped()
            notice("message.gregsheet.group_success", moduleNode.containedMachineCount.toString())
            playSound(SoundEvents.UI_STONECUTTER_TAKE_RESULT, 1.2f)
        }
    }

    /** Sets the voltage tier, or the energy hatch of a multiblock, when a machine is added to a page. */
    object Provisioning {
        fun atLeast(tier: Voltage, minimum: Voltage?) = if (minimum != null && minimum.ordinal > tier.ordinal) minimum else tier

        fun provision(node: CoreModelNode, page: CoreStoragePages.Page) {
            val targetTier = page.defaultVoltageTier ?: return
            if (node.energyType != Energy.ELECTRIC_EU) return
            val effectiveTier = atLeast(targetTier,
                if (node.isGenerator && node.isMultiblock && node.baseEUt > 0) Voltage.getTierForVoltage(Math.ceil(node.baseEUt / 2.0).toLong()) else node.recipeTier)
            if (node.isMultiblock) { provisionMultiblock(node, page, effectiveTier) }
            else { provisionSingleblock(node, CoreMods.getAdapterForNode(node).sanitizeTargetTier(node, effectiveTier)) }
        }

        fun provisionMultiblock(node: CoreModelNode, page: CoreStoragePages.Page, effectiveTier: Voltage) {
            if (page.autoEquipEnergyHatches == Toggle.OFF) return
            if (node.addons.any { it.category == CoreCatalogAddon.Category.ENERGY_HATCH }) return
            if (Presets.getPreset(node.recipeCategoryId)?.addons?.any { it.category == CoreCatalogAddon.Category.ENERGY_HATCH } == true) return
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

        fun performAutoConnectForSelection(targetNodeIds: Set<String>) {
            if (targetNodeIds.size >= 2) {
                runAutoConnect(screen, null, targetNodeIds, "Auto Connect Selection ", "gui.gregsheet.toast.no_connections_selection")
            }
        }

        /** Alt: exact, Shift: no waste, otherwise the Default Ratio Mode setting. */
        fun performBalance() {
            if (Screen.hasAltDown()) { performBalance(Mode.FRACTIONAL) }
            else if (Screen.hasShiftDown()) { performBalance(Mode.HARMONIZED) }
            else { performBalance(if (CoreStorage.isBalanceFractionalDefault) Mode.FRACTIONAL else Mode.INTEGER_CEIL) }
        }

        /** Balances using the "Default Ratio Mode" setting, ignoring held keys so that Alt+R can use it. */
        fun performDefaultBalance() { performDefaultBalance(listOf()) }

        fun performDefaultBalance(first: List<CoreHistory.Command>) {
            // Tutorial steps wait for the whole-number version.
            performBalance(if (CoreStorage.isBalanceFractionalDefault && ClientTutorial.active == Toggle.OFF) Mode.FRACTIONAL else Mode.INTEGER_CEIL, first)
        }

        /**
         * What was changed just before, in [first], is undone together with it. A module kept at 1 a second is balanced exactly and then brought to that rate,
         * whatever the anchor's count: it is worked out at 100 so that four decimals are plenty.
         */
        fun performBalance(asked: Mode, first: List<CoreHistory.Command> = listOf()) {
            val graph = screen.graph
            val page = CoreStorage.pageManager.activePage
            val perSecond = page.isModuleSubPage && page.perSecond == Toggle.ON
            val mode = if (perSecond) Mode.FRACTIONAL else asked
            val baseNode = anchorNode(graph)
            val baseName = if (baseNode != null) baseNode.name else "Graph"
            val oldCounts = graph.nodes.associateTo(HashMap()) { it.id to it.machineCount }
            if (perSecond && baseNode != null && !baseNode.isJunction) { CoreSolverModules.scale(graph, 100 / baseNode.machineCount) }
            val result = if (baseNode == null) null else when (mode) {
                Mode.HARMONIZED -> CoreSolverBalance.balanceHarmonized(graph, baseNode)
                Mode.FRACTIONAL -> CoreSolverBalance.balanceFromAnchor(graph, baseNode, CoreSolverBalance.Counts.FRACTIONAL)
                Mode.INTEGER_CEIL -> graph.balanceFromAnchor(baseNode)
            }
            CoreSolverModules.keepPerSecond(page)
            val subCmds = ArrayList(first)
            for (n in graph.nodes) {
                val oldC = oldCounts.getOrDefault(n.id, 1.0)
                if (Math.abs(oldC - n.machineCount) > 1e-6) subCmds.add(CoreHistory.ModifyProperty.machineCount(n.id, oldC, n.machineCount))
            }
            if (subCmds.isNotEmpty()) {
                screen.recordCommand(CoreHistory.Compound(subCmds,
                    when (mode) { Mode.HARMONIZED -> "Balance, no waste ($baseName)"; Mode.FRACTIONAL -> "Balance, exact ($baseName)"; Mode.INTEGER_CEIL -> "Balance ($baseName)" }))
            }
            refreshCounts()
            when (mode) {
                Mode.HARMONIZED -> ClientTutorial.onIntegerRatioTriggered()
                Mode.FRACTIONAL -> ClientTutorial.onFractionalRatioTriggered()
                Mode.INTEGER_CEIL -> ClientTutorial.onBalanceTriggered()
            }
            if (result != null && result.hasDivergence()) {
                problem("message.gregsheet.auto_ratio_divergence_toast", result.divergentNodeIds.size)
                playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.8f)
            }
            else if (mode == Mode.HARMONIZED && baseNode != null) {
                notice("message.gregsheet.auto_ratio_harmonized", baseName, baseNode.machineCount.toInt())
                playSound(SoundEvents.PLAYER_LEVELUP, 1.2f)
            }
            else {
                notice(if (mode == Mode.FRACTIONAL && baseNode != null) "message.gregsheet.auto_ratio_fractional"
                    else "message.gregsheet.auto_ratio_matched", baseName)
                playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f)
            }
        }

        fun refreshCounts() {
            for (w in screen.nodeWidgets) w.invalidateCache()
            screen.markSummaryDirty()
        }

        /** Max Flow: every machine to MAX tier (or its recipe tier if higher), then Balance. */
        fun performMaxThroughputOptimization() {
            class Old(val tier: Voltage?, val overclock: Overclock, val parallel: Int, val count: Double)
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
            notice("message.gregsheet.max_flow_optimized", "MAX")
            playSound(SoundEvents.PLAYER_LEVELUP, 1.2f)
        }

        fun performGroupIntoModule() {
            val graph = screen.graph
            val selectedIds = screen.selectionModel.selectedNodeIds
            if (selectedIds.size < 2 && graph.nodes.size < 2) return problem("message.gregsheet.group_min_nodes")
            val origNodes = ArrayList(graph.nodes)
            val origEdges = ArrayList(graph.connections)
            val name = tr("default_compound_name")
            (if (selectedIds.size >= 2) graph.groupIntoModule(selectedIds, name) else graph.groupIntoModule(name))?.let {
                recordModuleGrouping(screen, graph, origNodes, origEdges, it)
            }
        }

        companion object {
            fun performAutoConnectWithFilter(screen: ClientGuiScreen?, allowedItemIds: Set<ResourceLocation>?) {
                if (screen != null) {
                    runAutoConnect(screen, allowedItemIds, null, "Auto Connect ", "gui.gregsheet.dialog.auto_connect.no_connections")
                }
            }

            fun runAutoConnect(screen: ClientGuiScreen, allowedItemIds: Set<ResourceLocation>?, targetNodeIds: Set<String>?, label: String,
                noneKey: String) {
                val subCommands = ArrayList<CoreHistory.Command>()
                val addedEdges = autoConnect(screen.graph, subCommands, allowedItemIds, targetNodeIds)
                if (addedEdges.isNotEmpty()) subCommands.add(CoreHistory.AddNodes(listOf(), addedEdges, label + addedEdges.size + " wires"))
                if (subCommands.isEmpty()) { problem(noneKey) }
                else {
                    screen.recordCommand(if (subCommands.size == 1) subCommands[0] else CoreHistory.Compound(subCommands, label + addedEdges.size + " wires"))
                    playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f)
                }
                screen.markSummaryDirty()
            }

            fun autoConnect(graph: CoreModelGraph, subCommands: MutableList<CoreHistory.Command>, allowedItemIds: Set<ResourceLocation>?,
                targetNodeIds: Set<String>?): List<ConnectionEdge> {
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

            fun canConnectPort(graph: CoreModelGraph, index: AutoConnectGraphIndex, from: CoreModelNode, out: CoreModelRecipe.Stack, to: CoreModelNode,
                inIdx: Int, input: CoreModelRecipe.Stack): Boolean {
                val isExactMatch = out == input || out.id == input.id
                if (isExactMatch || index.isInputPortFed(to.id, inIdx)) return isExactMatch
                return input.matchesOrAlternative(out) && !graph.reaches(to.id, from.id)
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
            fun isOutputFeedingJunction(graph: CoreModelGraph, fromNodeId: String, outIdx: Int,
                targetNodeIds: Set<String>?) = getOutEdges(fromNodeId, outIdx).any {
                (targetNodeIds == null || it.toNodeId in targetNodeIds) && graph.findNodeById(it.toNodeId)?.isJunction == true
            }
            fun findFeedingJunction(graph: CoreModelGraph, toNodeId: String, inIdx: Int) =
                inEdges[toNodeId + ":" + inIdx].orEmpty().firstNotNullOfOrNull { e -> graph.findNodeById(e.fromNodeId)?.takeIf { it.isJunction } }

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
