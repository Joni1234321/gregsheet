package com.gtceu.calcboard.client
import com.gtceu.calcboard.client.ClientGui.Safety.playSound
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.client.ClientRenderBox.BoxAction
import com.gtceu.calcboard.client.ClientRenderBox.ResizeDirection
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelBox.BoxKind
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreSolverBalance.Mode
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.clamp
import com.gtceu.calcboard.core.CoreUtil.text
import kotlin.math.*
import net.minecraft.client.gui.*
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
object ClientGuiCanvas {
    /** Grid snap applies: held Ctrl or the grid setting. */
    val snapping get() = Screen.hasControlDown() || CoreStorage.isGridSnapEnabled
    fun gridSize() = CoreStorage.settings.gridSnapSize.let { if (it <= 0) 16 else it }
    fun snap(value: Double, gridSize: Int) = Math.round(value / gridSize.toDouble()) * gridSize.toDouble()
    /** The node, box or note with this id, or null. */
    fun findMovable(graph: CoreModelGraph, id: String): Any? = graph.findNodeById(id) ?: graph.findBoxById(id) ?: graph.findStickyNoteById(id)
    fun posOf(item: Any) = when (item) { is CoreModelNode -> doubleArrayOf(item.posX, item.posY); is CoreModelBox -> doubleArrayOf(item.posX, item.posY); else -> (item as CoreModelBox.Note).let { doubleArrayOf(it.posX, it.posY) } }
    fun setPosOf(item: Any, x: Double, y: Double) { when (item) { is CoreModelNode -> item.setPos(x, y); is CoreModelBox -> item.setPos(x, y); is CoreModelBox.Note -> item.setPos(x, y) } }

    /** The node, plus its compound siblings and their box, which move with it. */
    fun captureNodePositions(graph: CoreModelGraph, node: CoreModelNode, positions: MutableMap<String, DoubleArray>) {
        positions[node.id] = posOf(node)
        if (!node.isCompoundNode) return
        for (sib in graph.findCompoundSiblingNodes(node.compoundGroupId)) positions[sib.id] = posOf(sib)
        graph.findCompoundBox(node.compoundGroupId)?.let { positions[it.id] = posOf(it) }
    }

    /**
     * Moves every box, machine and note in starts with the mouse. With grid snap, the item under the mouse
     * (primaryId) snaps to the grid and the rest move by the same amount; otherwise each moves by the last mouse step.
     */
    fun dragAll(graph: CoreModelGraph, starts: Map<String, DoubleArray>, primaryId: String, totalDx: Double, totalDy: Double, stepDx: Double, stepDy: Double) {
        if (snapping) {
            val primaryStart = starts[primaryId]!!
            val dx = snap(primaryStart[0] + totalDx, gridSize()) - primaryStart[0]
            val dy = snap(primaryStart[1] + totalDy, gridSize()) - primaryStart[1]
            for ((id, start) in starts) findMovable(graph, id)?.let { setPosOf(it, start[0] + dx, start[1] + dy) }
        }
        else { for (id in starts.keys) findMovable(graph, id)?.let { item -> posOf(item).let { setPosOf(item, it[0] + stepDx, it[1] + stepDy) } } }
    }

    /** Records one undo step for everything that moved since starts was captured, then clears it. Gives the machines' moves when a step was recorded. */
    fun recordMove(screen: ClientGuiScreen, starts: MutableMap<String, DoubleArray>): Map<String, DoubleArray>? {
        val nodeDeltas = HashMap<String, DoubleArray>()
        val noteDeltas = HashMap<String, DoubleArray>()
        val boxDeltas = HashMap<String, DoubleArray>()
        for ((id, start) in starts) {
            val item = findMovable(screen.graph, id) ?: continue
            val now = posOf(item)
            if (abs(now[0] - start[0]) > 0.001 || abs(now[1] - start[1]) > 0.001) { (if (item is CoreModelNode) nodeDeltas else if (item is CoreModelBox) boxDeltas else noteDeltas)[id] = doubleArrayOf(now[0] - start[0], now[1] - start[1]) }
        }
        starts.clear()
        if (nodeDeltas.isEmpty() && noteDeltas.isEmpty() && boxDeltas.isEmpty()) return null
        screen.recordCommand(CoreHistory.MoveComponents(nodeDeltas, noteDeltas, boxDeltas))
        return nodeDeltas
    }

    class ContextMenu(val screen: ClientGuiScreen) {
        var open = Toggle.OFF
        var menuX = 0
        var menuY = 0
        var menuW = 160
        val items = ArrayList<Item>()
        val kit = ClientDialog.Kit()

        /** A menu row. A null label draws a dividing line. */
        class Item(val label: String?, val shortcut: String?, val action: (() -> Unit)?, val danger: Toggle, val tier: CoreModelTypes.Voltage? = null) {
            /** Where the label starts: after the tier label, if any. */
            fun textX() = if (tier == null) 8 else 40
            fun height() = if (label == null) 5 else 18
        }

        fun add(labelKey: String, shortcut: String?, danger: Toggle = Toggle.OFF, action: () -> Unit) { items.add(Item(text(labelKey), shortcut, action, danger)) }
        /** A row whose text is not a lang key, such as a task's name. */
        fun addText(label: String, action: () -> Unit) { items.add(Item(label, null, action, Toggle.OFF)) }
        fun addSeparator() { items.add(Item(null, null, null, Toggle.OFF)) }

        fun show(screenX: Double, screenY: Double) {
            menuX = screenX.toInt()
            menuY = screenY.toInt()
            open = Toggle.ON
        }

        fun close() {
            open = Toggle.OFF
            items.clear()
        }

        fun openForCanvas(screenX: Double, screenY: Double, canvasX: Double, canvasY: Double) {
            items.clear()
            add("gui.gtcalcboard.menu.add_recipe", "Space") { screen.dialogManager.searchDialog?.openAt(canvasX, canvasY) }
            add("gui.gtcalcboard.menu.paste", "Ctrl+V") { screen.pasteSelection(canvasX, canvasY) }
            add("gui.gtcalcboard.menu.add_sticky_note", "N") { screen.actionHandler.createNoteAt(canvasX, canvasY) }
            add("gui.gtcalcboard.menu.add_junction", "J") { screen.actionHandler.addJunctionAt(canvasX, canvasY) }
            addSeparator()
            add("gui.gtcalcboard.menu.auto_connect", "Shift+C") { screen.toolbarWidget.actionHandler.performAutoConnect() }
            add("gui.gtcalcboard.menu.auto_ratio", "Alt+R") { screen.toolbarWidget.actionHandler.performDefaultBalance() }
            addSeparator()
            add("gui.gtcalcboard.arrange", null) { screen.actionHandler.arrangeBoard() }
            add("gui.gtcalcboard.menu.fit_view", "Home") { screen.actionHandler.fitToView() }
            add("gui.gtcalcboard.menu.page_settings", "Alt+P") { screen.openPageSettingsDialog() }
            show(screenX, screenY)
        }

        fun openForNode(screenX: Double, screenY: Double, widget: ClientGuiCard) {
            val node = widget.node
            items.clear()
            if (node.isJunction) {
                add("gui.gtcalcboard.menu.configure_junction", null) { screen.dialogManager.openJunctionSupplyDialog(node) }
                addInspect(widget)
                if (node.hasTargetBatch()) {
                    add("gui.gtcalcboard.menu.reset_target_batch", null) {
                        node.targetBatchAmount = 0.0
                        widget.invalidateCache()
                        screen.markSummaryDirty()
                    }
                }
                if (node.isExternalSupply || node.isFixedDrain) addBaseAnchorToggle(node)
                addSeparator()
                addDuplicate(node)
                addFlip(widget)
            } else {
                if (node.isModule) {
                    add("gui.gtcalcboard.subpage.open_canvas", "Enter") { screen.openModuleSubPage(node) }
                    add("gui.gtcalcboard.menu.expand_module", null) { ClientGuiCard.Interaction.handleExpandModule(screen, node) }
                }
                else {
                    add("gui.gtcalcboard.menu.machine_settings", null) { screen.dialogManager.openMachineConfigDialog(node) }
                    add("gui.gtcalcboard.menu.switch_recipe", null) { screen.dialogManager.openRecipeSwitchDialog(node) }
                }
                add("gui.gtcalcboard.menu.rename", null) { widget.nameEditor.startEditing() }
                addBaseAnchorToggle(node)
                if (node.isModule) addInspect(widget)
                if (!node.isModule) add("gui.gtcalcboard.menu.add_to_tasks", null) { openForTasks(menuX.toDouble(), menuY.toDouble(), node.machineDisplayName, listOf(node.id)) }
                addSeparator()
                if (CoreSolver.loopOf(screen.graph, node) != null) { addSteadyState(node.id) }
                addDuplicate(node)
                addFlip(widget)
                if (screen.graph.isShared(node)) { add("gui.gtcalcboard.menu.unshare", null) { screen.actionHandler.unshare(listOf(node)) } }
            }
            add("gui.gtcalcboard.menu.delete_node", "Del", Toggle.ON) { screen.actionHandler.removeNode(widget) }
            show(screenX, screenY)
        }

        fun addInspect(widget: ClientGuiCard) {
            add("gui.gtcalcboard.menu.inspect_node", null) {
                screen.selectNode(widget.node.id, Toggle.OFF)
                screen.detailsPanel.setTargetWidget(widget)
            }
        }

        fun addBaseAnchorToggle(node: CoreModelNode) { add("gui.gtcalcboard.menu.toggle_base_anchor", null) { ClientGuiCard.Interaction.handleTargetBaseToggle(screen, node) } }

        fun addDuplicate(node: CoreModelNode) {
            add("gui.gtcalcboard.menu.duplicate_node", "Ctrl+D") {
                screen.selectNode(node.id, Toggle.OFF)
                screen.duplicateSelection()
            }
        }

        fun addFlip(widget: ClientGuiCard) {
            add("gui.gtcalcboard.menu.flip_node", "F") {
                val node = widget.node
                val oldFacing = node.facing
                node.facing = oldFacing.other()
                screen.recordCommand(CoreHistory.FlipNodes(node, oldFacing, oldFacing.other()))
                screen.graph.cleanupInvalidConnections()
                screen.markSummaryDirty()
                widget.invalidateCache()
            }
        }

        /** The steady-state item, followed by a dividing line. */
        fun addSteadyState(nodeId: String) {
            add("gui.gtcalcboard.menu.scale_steady_state", "Shift+R-Click") { screen.actionHandler.scaleLoopToSteadyState(nodeId) }
            addSeparator()
        }

        /** Add to Tasks, for a card or an Overview Machines row: a new task, or one of the six last moved unfinished ones. */
        fun openForTasks(screenX: Double, screenY: Double, machine: String, nodeIds: List<String>) {
            CoreTasks.reloadIfOld()
            items.clear()
            add("gui.gtcalcboard.tasks.new_task", null) { ClientDialogTasks.addToTasks(null, machine, nodeIds) }
            val recent = CoreTasks.recent(6)
            if (recent.isNotEmpty()) addSeparator()
            for (t in recent) addText(t.title) { ClientDialogTasks.addToTasks(t, machine, nodeIds) }
            show(screenX, screenY)
        }

        /** A tier with one machine's EU/t and time at it, worked out on a copy. */
        fun addTier(node: CoreModelNode, tier: CoreModelTypes.Voltage, now: CoreModelTypes.Voltage?, change: (CoreModelNode) -> Unit, action: () -> Unit) {
            val role = node.copy().also(change).role
            items.add(Item(CoreUtil.Numbers.formatCompactNumber(role.singleMachinePower) + " EU/t · " + CoreUtil.Numbers.formatCompactNumber(role.effectiveDurationSeconds) + " s", if (tier == now) text("gui.gtcalcboard.menu.power_tier_now") else null, action, Toggle.OFF, tier))
        }

        /** The tiers a single block's machine comes in. A multiblock's tier hangs on its parts, so that opens Machine Settings. */
        fun openForMachineTier(screenX: Double, screenY: Double, widget: ClientGuiCard) {
            val node = widget.node
            val machines = if (node.isMultiblock) mapOf() else ClientDialogMachine.findTierMachines(node)
            if (machines.size < 2) {
                screen.dialogManager.openMachineConfigDialog(node)
                return
            }
            items.clear()
            for ((tier, machine) in machines) {
                addTier(node, tier, if (node.steamMode.isSteam) null else node.targetTier, { ClientGuiCard.TierChange.setTier(it, tier, machine) }) {
                    val before = CoreHistory.SetNodes.save(screen.graph.sharedGroup(node) + node)
                    ClientGuiCard.TierChange.setTier(node, tier, machine)
                    ClientGuiCard.TierChange.applied(widget, node, screen)
                    screen.recordCommand(CoreHistory.SetNodes.since(screen.graph, before, null, "Machine tier"))
                }
            }
            show(screenX, screenY)
        }

        /** The tiers a machine's power can have. */
        fun openForPowerTier(screenX: Double, screenY: Double, widget: ClientGuiCard) {
            val node = widget.node
            items.clear()
            for (tier in node.powerTiers()) {
                addTier(node, tier, node.powerTier, { it.powerTier = tier }) {
                    val old = node.powerTier
                    node.powerTier = tier
                    screen.recordCommand(CoreHistory.ModifyProperty.powerTier(node.id, old, tier))
                    ClientGuiCard.TierChange.applied(widget, node, screen)
                }
            }
            show(screenX, screenY)
        }

        fun openForSelection(screenX: Double, screenY: Double) {
            items.clear()
            if (screen.effectiveSelectedNodeIds.size >= 2) { add("gui.gtcalcboard.menu.auto_connect", "Shift+C") { screen.performAutoConnectForSelection() } }
            add("gui.gtcalcboard.menu.create_frame", "Ctrl+G") { screen.actionHandler.createBoxFromSelection() }
            add("gui.gtcalcboard.menu.group_module", "Ctrl+Shift+G") { screen.toolbarWidget.actionHandler.performGroupIntoModule() }
            add("gui.gtcalcboard.menu.shared_frame", "Ctrl+Shift+S") { screen.actionHandler.shareSelection() }
            addSeparator()
            add("gui.gtcalcboard.auto_ratio", "Alt+R") { screen.toolbarWidget.actionHandler.performBalance() }
            addSeparator()
            add("gui.gtcalcboard.menu.copy_selection", "Ctrl+C") { screen.copySelection() }
            add("gui.gtcalcboard.menu.duplicate_selection", "Ctrl+D") { screen.duplicateSelection() }
            add("gui.gtcalcboard.menu.delete_selection", "Del", Toggle.ON) { screen.deleteSelection() }
            show(screenX, screenY)
        }

        fun openForPort(screenX: Double, screenY: Double, widget: ClientGuiCard, side: Side, portIndex: Int) {
            val node = widget.node
            val graph = screen.graph
            val stacks = if (side == Side.INPUT) node.inputs else node.outputs
            items.clear()
            add(if (side == Side.INPUT) "gui.gtcalcboard.menu.find_maker" else "gui.gtcalcboard.menu.find_user", null) { openSearchFromSlot(widget, side, portIndex) }
            if (portIndex in stacks.indices && !node.isPowerPort(side, portIndex)) { add(if (side == Side.INPUT) "gui.gtcalcboard.menu.take_from_outside" else "gui.gtcalcboard.menu.send_out", null) { screen.actionHandler.addOutsideTile(node, side, portIndex, stacks[portIndex], besideX(node, side), widget.portY(side, portIndex).toDouble()) } }
            addSeparator()
            if (side == Side.INPUT && graph.getInputPortStats(node, portIndex)?.recirculating == Toggle.ON) { addSteadyState(node.id) }
            if (side == Side.OUTPUT) {
                add(if (node.portVisibility.isOutputPortVoided(portIndex)) "gui.gtcalcboard.menu.unvoid_port" else "gui.gtcalcboard.menu.void_port", "Shift+R-Click") { widget.toggleOutputPortVoid(portIndex) }
                add("gui.gtcalcboard.menu.target_rate", "Ctrl+L-Click") { screen.dialogManager.openTargetOutputRateDialog(node, portIndex) }
            }
            if (side == Side.INPUT && portIndex in node.inputs.indices && node.inputs[portIndex].hasAlternatives()) { add("gui.gtcalcboard.menu.cycle_alternative", "Wheel") { ClientGuiCard.Interaction.handleInputPortScroll(widget, portIndex, -1.0) } }
            val module = if (node.isModule) node else null
            val oreSlot = if (module != null) CoreSolverOres.findModuleOreSlot(node, side, portIndex) else CoreSolverOres.findOreSlot(graph, node, side, portIndex)
            if (oreSlot != null) { add("gui.gtcalcboard.menu.swap_ore", null) { screen.dialogManager.openSwapOreDialog(oreSlot, module) } }
            if (widget.isPortWired(side, portIndex)) { add("gui.gtcalcboard.menu.cut_port_wires", null) { widget.cutPortWires(side, portIndex) } }
            add("gui.gtcalcboard.menu.hide_port", null, Toggle.ON) { widget.hidePortAndDisconnectWires(side, portIndex) }
            show(screenX, screenY)
        }

        /** Searches recipes for one slot. The pick lands beside the card, already wired. */
        fun openSearchFromSlot(widget: ClientGuiCard, side: Side, portIndex: Int) {
            val search = screen.dialogManager.searchDialog ?: return
            val stacks = if (side == Side.INPUT) widget.node.inputs else widget.node.outputs
            if (portIndex in stacks.indices) { search.openForContextualWire(widget.node, portIndex, side, stacks[portIndex], besideX(widget.node, side), widget.portY(side, portIndex).toDouble(), Toggle.OFF) }
        }

        /** Where something wired to a slot goes: a column gap left of the card for an input, right of it for an output. */
        fun besideX(node: CoreModelNode, side: Side) = if (side == Side.INPUT) node.posX - CoreLayout.COLUMN_GAP else node.posX + node.cardWidth + CoreLayout.COLUMN_GAP

        fun openForBox(screenX: Double, screenY: Double, box: CoreModelBox) {
            items.clear()
            val graph = screen.graph
            box.getEnclosedNodes(graph).firstOrNull { !it.isJunction && CoreSolver.loopOf(graph, it) != null }?.let { addSteadyState(it.id) }
            add("gui.gtcalcboard.menu.configure_frame", null) { screen.dialogManager.openBoxEditDialog(box) }
            add("gui.gtcalcboard.menu.delete_frame", "Del", Toggle.ON) {
                screen.graph.removeBox(box)
                screen.recordCommand(CoreHistory.RemoveBoxes(listOf(box), "Delete frame " + box.title))
                screen.markSummaryDirty()
            }
            show(screenX, screenY)
        }

        fun left() = min(menuX, screen.width - menuW - 8)
        fun top(menuH: Int) = min(menuY, screen.height - menuH - 8)
        fun menuHeight() = 6 + items.sumOf { it.height() }

        fun render(graphics: GuiGraphics, font: Font, mouseX: Int, mouseY: Int) {
            if (open == Toggle.OFF || items.isEmpty()) return
            menuW = 160
            for (item in items) { if (item.label != null) menuW = max(menuW, 8 + item.textX() + font.width(item.label) + (if (item.shortcut != null) 16 + font.width(item.shortcut) else 0)) }
            val menuH = menuHeight()
            val mx = left()
            val my = top(menuH)
            graphics.pose().pushPose()
            graphics.pose().translate(0f, 0f, 450.0f)
            val k = kit.begin(graphics, mouseX, mouseY)
            k.panel(mx, my, menuW, menuH)
            var curY = my + 3
            for (item in items) {
                if (item.label == null) { graphics.fill(mx + 4, curY + 2, mx + menuW - 4, curY + 3, Theme.LINE) }
                else {
                    val hovered = k.hit(mx + 2, curY, menuW - 4, 17) {
                        close()
                        item.action?.invoke()
                    }
                    if (hovered) Theme.hoverBox(graphics, mx + 2, curY, menuW - 4, 17)
                    if (item.tier != null) ClientGui.TierLabel.draw(graphics, item.tier, mx + 8, curY + 4)
                    k.text(item.label, mx + item.textX(), curY + 5, if (item.danger == Toggle.ON) Theme.PROBLEM else Theme.TEXT)
                    if (item.shortcut != null) k.textRight(item.shortcut, mx + menuW - 8, curY + 5, Theme.FAINT)
                }
                curY += item.height()
            }
            graphics.pose().popPose()
        }

        fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
            if (open == Toggle.OFF) return false
            val menuH = menuHeight()
            val mx = left()
            val my = top(menuH)
            if (mouseX < mx || mouseX > mx + menuW || mouseY < my || mouseY > my + menuH) {
                close()
                return false
            }
            if (button == 0) kit.click(mouseX, mouseY)
            return true
        }
    }

    /** A Box or note carried by the mouse, with everything listed in the start positions moving along. */
    abstract class Carrying {
        /** The id of the item under the mouse, or null when nothing is carried. */
        var carriedId: String? = null
        var carryStartX = 0.0
        var carryStartY = 0.0
        abstract fun handleMouseDragged(canvasMouseX: Double, canvasMouseY: Double, screen: ClientGuiScreen, lastDragCanvasX: Double, lastDragCanvasY: Double, dragStartPositions: MutableMap<String, DoubleArray>): Boolean
        /** Ends a resize or a carry with the left button. */
        abstract fun handleMouseReleased(screen: ClientGuiScreen, dragStartPositions: MutableMap<String, DoubleArray>): Boolean

        fun carry(id: String, canvasMouseX: Double, canvasMouseY: Double, dragStartPositions: MutableMap<String, DoubleArray>) {
            carriedId = id
            carryStartX = canvasMouseX
            carryStartY = canvasMouseY
            dragStartPositions.clear()
        }

        fun dragCarried(screen: ClientGuiScreen, canvasMouseX: Double, canvasMouseY: Double, lastDragCanvasX: Double, lastDragCanvasY: Double, dragStartPositions: Map<String, DoubleArray>): Boolean {
            dragAll(screen.graph, dragStartPositions, carriedId ?: return false, canvasMouseX - carryStartX, canvasMouseY - carryStartY, canvasMouseX - lastDragCanvasX, canvasMouseY - lastDragCanvasY)
            return true
        }

        /** One undo step for the move. */
        fun dropCarried(screen: ClientGuiScreen, dragStartPositions: MutableMap<String, DoubleArray>): Boolean {
            if (carriedId == null) return false
            recordMove(screen, dragStartPositions)?.let { if (it.isNotEmpty()) screen.markSummaryDirty() else screen.wireRenderer.markDirty() }
            carriedId = null
            return true
        }
    }

    class Boxes : Carrying() {
        var resizingBox: CoreModelBox? = null
        var resizeBoxDir = ResizeDirection.NONE
        var resizeBoxStartX = 0.0
        var resizeBoxStartY = 0.0
        var origBoxX = 0.0
        var origBoxY = 0.0
        var origBoxWidth = 0.0
        var origBoxHeight = 0.0
        var lastBoxHeaderClickTime = 0L
        var lastClickedBox: CoreModelBox? = null

        fun handleMouseClicked(canvasMouseX: Double, canvasMouseY: Double, button: Int, screen: ClientGuiScreen, dragStartPositions: MutableMap<String, DoubleArray>): Boolean {
            val boxes = screen.graph.boxes
            for (i in boxes.indices.reversed()) {
                val box = boxes[i]
                val action = ClientRenderBox.getClickedAction(box, canvasMouseX, canvasMouseY)
                if (action != BoxAction.NONE) { return button == 0 && executeBoxAction(action, box, canvasMouseX, canvasMouseY, screen) }
                if (box.isPointInHeader(canvasMouseX, canvasMouseY)) {
                    if (button == 0) { return handleBoxHeaderClick(box, canvasMouseX, canvasMouseY, screen, dragStartPositions) }
                    if (button == 1) {
                        screen.canvasHandler.ctx.contextMenu.openForBox(screen.toScreenX(canvasMouseX), screen.toScreenY(canvasMouseY), box)
                        return true
                    }
                }
            }
            return false
        }

        fun executeBoxAction(action: BoxAction, box: CoreModelBox, canvasMouseX: Double, canvasMouseY: Double, screen: ClientGuiScreen) = when (action) {
            BoxAction.RESIZE -> startBoxResize(box, canvasMouseX, canvasMouseY)
            BoxAction.DELETE -> deleteBox(box, screen)
            BoxAction.COLOR -> {
                val oldColor = box.color
                box.cycleColor()
                screen.recordCommand(CoreHistory.ModifyBox(box.id, box.title, box.title, oldColor, box.color))
                screen.wireRenderer.markDirty()
                true
            }
            BoxAction.COLLAPSE -> {
                screen.actionHandler.collapseBoxIntoModule(box)
                true
            }
            BoxAction.AUTOFIT -> autoFitBox(box, screen)
            BoxAction.BALANCE -> balanceBox(box, screen)
            else -> false
        }

        /** Balance button on a box header: balances the machines in the box on their own. */
        fun balanceBox(box: CoreModelBox, screen: ClientGuiScreen): Boolean {
            val graph = screen.graph
            val mode = if (Screen.hasAltDown()) Mode.FRACTIONAL else if (Screen.hasShiftDown()) Mode.HARMONIZED else if (CoreStorage.isBalanceFractionalDefault) Mode.FRACTIONAL else Mode.INTEGER_CEIL
            val oldCounts = graph.nodes.associate { it.id to it.machineCount }
            val changed = CoreSolverBalance.Group.balanceGroup(graph, box, mode)
            if (changed <= 0) {
                ClientGuiWidgets.Notice.problem(Component.translatable("message.gtcalcboard.group_auto_ratio_empty"))
                playSound(SoundEvents.UI_BUTTON_CLICK.get(), 0.8f)
                return true
            }
            // One undo step per machine whose count moved.
            val subCmds = graph.nodes.mapNotNull { n -> (oldCounts[n.id] ?: 1.0).let { oldC -> if (abs(oldC - n.machineCount) > EPS) CoreHistory.ModifyProperty.machineCount(n.id, oldC, n.machineCount) else null } }
            if (subCmds.isNotEmpty()) { screen.recordCommand(CoreHistory.Compound(subCmds, "Balance box: " + box.title + when (mode) { Mode.FRACTIONAL -> " (exact)"; Mode.HARMONIZED -> " (no waste)"; Mode.INTEGER_CEIL -> "" })) }
            ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.group_auto_ratio_success", changed, box.title))
            playSound(if (mode == Mode.HARMONIZED) SoundEvents.PLAYER_LEVELUP else SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f)
            screen.markSummaryDirty()
            screen.rebuildWidgets()
            return true
        }

        fun startBoxResize(box: CoreModelBox, canvasMouseX: Double, canvasMouseY: Double): Boolean {
            val dir = ClientRenderBox.getResizeDirection(box, canvasMouseX, canvasMouseY)
            if (dir == ResizeDirection.NONE) return false
            resizingBox = box
            resizeBoxDir = dir
            resizeBoxStartX = canvasMouseX
            resizeBoxStartY = canvasMouseY
            origBoxX = box.posX
            origBoxY = box.posY
            origBoxWidth = box.width
            origBoxHeight = box.height
            return true
        }

        fun deleteBox(box: CoreModelBox, screen: ClientGuiScreen): Boolean {
            val graph = screen.graph
            if (box.boxKind == BoxKind.COMPOUND) {
                val siblings = graph.findCompoundSiblingNodes(box.compoundGroupId)
                val siblingIds = siblings.mapTo(HashSet()) { it.id }
                val removedEdges = graph.connections.filter { it.fromNodeId in siblingIds || it.toNodeId in siblingIds }
                graph.deleteCompoundGroup(box.compoundGroupId)
                val cmds = ArrayList<CoreHistory.Command>()
                if (siblings.isNotEmpty() || removedEdges.isNotEmpty()) { cmds.add(CoreHistory.RemoveNodes(siblings, removedEdges, "Delete compound " + box.title)) }
                cmds.add(CoreHistory.RemoveBoxes(listOf(box), "Delete compound frame"))
                screen.recordCommand(CoreHistory.Compound(cmds, "Delete " + box.title))
            } else {
                graph.removeBox(box)
                screen.recordCommand(CoreHistory.RemoveBoxes(listOf(box), "Delete frame " + box.title))
            }
            screen.rebuildWidgets()
            screen.markSummaryDirty()
            playSound(SoundEvents.UI_BUTTON_CLICK.get(), 0.9f)
            return true
        }

        fun autoFitBox(box: CoreModelBox, screen: ClientGuiScreen): Boolean {
            val oldX = box.posX
            val oldY = box.posY
            val oldW = box.width
            val oldH = box.height
            if (box.autoFit(screen.graph, CoreModelBox.DEFAULT_PADDING)) {
                screen.recordCommand(CoreHistory.ResizeBox(box.id, oldX, oldY, oldW, oldH, box.posX, box.posY, box.width, box.height, "Auto-fit frame " + box.title))
                screen.wireRenderer.markDirty()
                playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.2f)
            }
            return true
        }

        fun handleBoxHeaderClick(box: CoreModelBox, canvasMouseX: Double, canvasMouseY: Double, screen: ClientGuiScreen, dragStartPositions: MutableMap<String, DoubleArray>): Boolean {
            val now = System.currentTimeMillis()
            if (now - lastBoxHeaderClickTime < 350 && box == lastClickedBox) {
                screen.dialogManager.openBoxEditDialog(box)
                lastBoxHeaderClickTime = 0
                lastClickedBox = null
                return true
            }
            lastBoxHeaderClickTime = now
            lastClickedBox = box
            val selection = screen.selectionModel
            if (Screen.hasShiftDown() || Screen.hasControlDown()) { selection.toggleBox(box.id) }
            else if (!selection.isBoxSelected(box.id)) { selection.selectBox(box.id, Toggle.OFF) }
            carry(box.id, canvasMouseX, canvasMouseY, dragStartPositions)
            val graph = screen.graph
            if (box.id !in selection.selectedBoxIds) {
                captureBoxPositions(box, graph, dragStartPositions)
                return true
            }
            for (fid in selection.selectedBoxIds) { graph.findBoxById(fid)?.let { captureBoxPositions(it, graph, dragStartPositions) } }
            for (nid in selection.selectedNodeIds) { graph.findNodeById(nid)?.let { captureNodePositions(graph, it, dragStartPositions) } }
            for (noteId in selection.selectedNoteIds) { graph.findStickyNoteById(noteId)?.let { dragStartPositions[it.id] = posOf(it) } }
            return true
        }

        fun captureBoxPositions(box: CoreModelBox, graph: CoreModelGraph, positions: MutableMap<String, DoubleArray>) {
            positions[box.id] = posOf(box)
            if (box.boxKind == BoxKind.COMPOUND) { for (sn in graph.findCompoundSiblingNodes(box.compoundGroupId)) positions[sn.id] = posOf(sn) }
            else {
                for (sn in box.getEnclosedNodes(graph)) { if (!sn.isCompoundNode) positions[sn.id] = posOf(sn) }
                for (sn in box.getEnclosedNotes(graph)) positions[sn.id] = posOf(sn)
            }
        }

        override fun handleMouseDragged(canvasMouseX: Double, canvasMouseY: Double, screen: ClientGuiScreen, lastDragCanvasX: Double, lastDragCanvasY: Double, dragStartPositions: MutableMap<String, DoubleArray>): Boolean {
            if (resizingBox == null) return dragCarried(screen, canvasMouseX, canvasMouseY, lastDragCanvasX, lastDragCanvasY, dragStartPositions)
            applyBoxResize(canvasMouseX, canvasMouseY)
            return true
        }

        fun applyBoxResize(canvasMouseX: Double, canvasMouseY: Double) {
            val box = resizingBox ?: return
            val minWidth = CoreModelBox.MIN_WIDTH
            val minHeight = CoreModelBox.MIN_HEIGHT
            val rawDeltaX = canvasMouseX - resizeBoxStartX
            val rawDeltaY = canvasMouseY - resizeBoxStartY
            var targetRightX = origBoxX + origBoxWidth + rawDeltaX
            var targetLeftX = origBoxX + rawDeltaX
            var targetBottomY = origBoxY + origBoxHeight + rawDeltaY
            var targetTopY = origBoxY + rawDeltaY
            if (snapping) {
                targetRightX = snap(targetRightX, gridSize())
                targetLeftX = snap(targetLeftX, gridSize())
                targetBottomY = snap(targetBottomY, gridSize())
                targetTopY = snap(targetTopY, gridSize())
            }
            when (resizeBoxDir) {
                ResizeDirection.EAST, ResizeDirection.NORTH_EAST, ResizeDirection.SOUTH_EAST -> box.width = max(minWidth, targetRightX - origBoxX)
                ResizeDirection.WEST, ResizeDirection.NORTH_WEST, ResizeDirection.SOUTH_WEST -> {
                    box.posX = min(targetLeftX, origBoxX + origBoxWidth - minWidth)
                    box.width = origBoxX + origBoxWidth - box.posX
                }
                else -> {}
            }
            when (resizeBoxDir) {
                ResizeDirection.SOUTH, ResizeDirection.SOUTH_WEST, ResizeDirection.SOUTH_EAST -> box.height = max(minHeight, targetBottomY - origBoxY)
                ResizeDirection.NORTH, ResizeDirection.NORTH_WEST, ResizeDirection.NORTH_EAST -> {
                    box.posY = min(targetTopY, origBoxY + origBoxHeight - minHeight)
                    box.height = origBoxY + origBoxHeight - box.posY
                }
                else -> {}
            }
        }

        override fun handleMouseReleased(screen: ClientGuiScreen, dragStartPositions: MutableMap<String, DoubleArray>): Boolean {
            val box = resizingBox ?: return dropCarried(screen, dragStartPositions)
            if (origBoxX != box.posX || origBoxY != box.posY || origBoxWidth != box.width || origBoxHeight != box.height) {
                screen.recordCommand(CoreHistory.ResizeBox(box.id, origBoxX, origBoxY, origBoxWidth, origBoxHeight, box.posX, box.posY, box.width, box.height, "Resize frame " + box.title))
                screen.wireRenderer.markDirty()
            }
            resizingBox = null
            resizeBoxDir = ResizeDirection.NONE
            return true
        }
    }

    class Notes : Carrying() {
        var resizingNote: CoreModelBox.Note? = null
        var resizeNoteStartX = 0.0
        var resizeNoteStartY = 0.0
        var origNoteWidth = 0.0
        var origNoteHeight = 0.0
        var lastNoteHeaderClickTime = 0L
        var lastClickedNote: CoreModelBox.Note? = null

        fun handleMouseClicked(canvasMouseX: Double, canvasMouseY: Double, button: Int, screen: ClientGuiScreen, dragStartPositions: MutableMap<String, DoubleArray>): Boolean {
            val notes = screen.graph.stickyNotes
            for (i in notes.indices.reversed()) {
                val note = notes[i]
                val action = ClientRender.Notes.getClickedAction(note, canvasMouseX, canvasMouseY)
                if (action != ClientRender.Notes.NoteAction.NONE) { return button == 0 && executeNoteAction(action, note, canvasMouseX, canvasMouseY, screen) }
                if (note.isPointInside(canvasMouseX, canvasMouseY) && button == 0) { return handleNoteBodyClick(note, canvasMouseX, canvasMouseY, screen, dragStartPositions) }
            }
            return false
        }

        fun executeNoteAction(action: ClientRender.Notes.NoteAction, note: CoreModelBox.Note, canvasMouseX: Double, canvasMouseY: Double, screen: ClientGuiScreen): Boolean {
            when (action) {
                ClientRender.Notes.NoteAction.RESIZE -> {
                    resizingNote = note
                    resizeNoteStartX = canvasMouseX
                    resizeNoteStartY = canvasMouseY
                    origNoteWidth = note.width
                    origNoteHeight = note.height
                }
                ClientRender.Notes.NoteAction.DELETE -> {
                    screen.graph.removeStickyNote(note)
                    screen.recordCommand(CoreHistory.RemoveNotes(listOf(note), "Delete sticky note"))
                    screen.markSummaryDirty()
                    playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.0f)
                }
                ClientRender.Notes.NoteAction.COLOR -> {
                    val oldColor = note.color
                    note.cycleColor()
                    screen.recordCommand(CoreHistory.ModifyNote(note.id, note.title, note.title, note.content, note.content, oldColor, note.color))
                    screen.wireRenderer.markDirty()
                    playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.2f)
                }
                else -> return false
            }
            return true
        }

        fun handleNoteBodyClick(note: CoreModelBox.Note, canvasMouseX: Double, canvasMouseY: Double, screen: ClientGuiScreen, dragStartPositions: MutableMap<String, DoubleArray>): Boolean {
            val now = System.currentTimeMillis()
            if (now - lastNoteHeaderClickTime < 350 && note == lastClickedNote) {
                screen.dialogManager.openNoteEditDialog(note)
                lastNoteHeaderClickTime = 0
                lastClickedNote = null
                return true
            }
            lastNoteHeaderClickTime = now
            lastClickedNote = note
            val selection = screen.selectionModel
            if (Screen.hasShiftDown()) { selection.toggleNote(note.id) }
            else if (!selection.isNoteSelected(note.id)) { selection.selectNote(note.id, Toggle.OFF) }
            if (!note.isPointInHeader(canvasMouseX, canvasMouseY)) return true
            carry(note.id, canvasMouseX, canvasMouseY, dragStartPositions)
            if (selection.isNoteSelected(note.id)) { for (id in selection.selectedNodeIds + selection.selectedNoteIds + selection.selectedBoxIds) findMovable(screen.graph, id)?.let { dragStartPositions[id] = posOf(it) } }
            else { dragStartPositions[note.id] = posOf(note) }
            return true
        }

        override fun handleMouseDragged(canvasMouseX: Double, canvasMouseY: Double, screen: ClientGuiScreen, lastDragCanvasX: Double, lastDragCanvasY: Double, dragStartPositions: MutableMap<String, DoubleArray>): Boolean {
            val note = resizingNote ?: return dragCarried(screen, canvasMouseX, canvasMouseY, lastDragCanvasX, lastDragCanvasY, dragStartPositions)
            var targetRightX = note.posX + origNoteWidth + (canvasMouseX - resizeNoteStartX)
            var targetBottomY = note.posY + origNoteHeight + (canvasMouseY - resizeNoteStartY)
            if (snapping) {
                targetRightX = snap(targetRightX, gridSize())
                targetBottomY = snap(targetBottomY, gridSize())
            }
            note.width = max(100.0, targetRightX - note.posX)
            note.height = max(60.0, targetBottomY - note.posY)
            return true
        }

        override fun handleMouseReleased(screen: ClientGuiScreen, dragStartPositions: MutableMap<String, DoubleArray>): Boolean {
            val note = resizingNote ?: return dropCarried(screen, dragStartPositions)
            if (abs(origNoteWidth - note.width) > 0.1 || abs(origNoteHeight - note.height) > 0.1) { screen.recordCommand(CoreHistory.ResizeNote(note.id, origNoteWidth, origNoteHeight, note.width, note.height, "Resize sticky note")) }
            resizingNote = null
            screen.wireRenderer.markDirty()
            return true
        }
    }

    /** Handles canvas panning (middle/right-click dragging) and smooth cursor-anchored zooming. */
    class PanZoom {
        var panStartX = 0.0
        var panStartY = 0.0

        fun startPan(mouseX: Double, mouseY: Double) {
            panStartX = mouseX
            panStartY = mouseY
        }

        /** Moves the board with the mouse while the input is [ClientGuiInput.Panning]. */
        fun panTo(mouseX: Double, mouseY: Double, screen: ClientGuiScreen) {
            screen.setPanX(screen.panX + (mouseX - panStartX))
            screen.setPanY(screen.panY + (mouseY - panStartY))
            startPan(mouseX, mouseY)
        }

        /** Zooms around the mouse pointer, one whole screen pixel per board pixel at a time so text stays sharp, and in free steps when zoomed out further. */
        fun handleMouseScrolled(mouseX: Double, mouseY: Double, delta: Double, screen: ClientGuiScreen): Boolean {
            val oldZoom = screen.zoom
            val px = screen.viewportTransform.pixels()
            val p = oldZoom * px
            val newZoom = screen.crispZoom(clamp((if (p < 1 || (p < 2 - EPS && delta < 0)) p * (if (delta > 0) 1.25 else 0.8) else Math.round(p) + Math.signum(delta)) / px, 0.25, 3.0))
            if (abs(newZoom - oldZoom) < EPS) return false
            val pivotCanvasX = screen.toCanvasX(mouseX)
            val pivotCanvasY = screen.toCanvasY(mouseY)
            screen.setZoom(newZoom)
            screen.setPanX(mouseX - pivotCanvasX * newZoom)
            screen.setPanY(mouseY - pivotCanvasY * newZoom)
            return true
        }
    }

    /** The + marker for adding a recipe, from a double-click or a wire dropped on empty board. */
    class QuickAdd {
        var markerShown = Toggle.OFF
        var quickAddMarkerCanvasX = 0.0
        var quickAddMarkerCanvasY = 0.0
        var quickAddMarkerTime = 0L
        var lastMarkerHoverTime = 0L
        /** The slot the marker came from, when a wire was dropped on empty board. */
        var quickAddWireSourceNode: CoreModelNode? = null
        var quickAddWirePortIdx = -1
        var quickAddWireSide = Side.OUTPUT
        var quickAddWireStack: CoreModelRecipe.Stack? = null
        var quickAddWireShiftBalance = Toggle.OFF

        /** The marker disappears on its own after four seconds. */
        fun hasQuickAddMarker(): Boolean {
            if (markerShown == Toggle.ON && System.currentTimeMillis() - quickAddMarkerTime > 4000) clearQuickAddMarker()
            return markerShown == Toggle.ON
        }

        fun checkMarkerCursorDistance(canvasMouseX: Double, canvasMouseY: Double) {
            if (markerShown == Toggle.OFF) return
            // Distance from the mouse to the marker's 96x28 box.
            val dist = hypot(max(0.0, max(quickAddMarkerCanvasX - 48 - canvasMouseX, canvasMouseX - (quickAddMarkerCanvasX + 48))), max(0.0, max(quickAddMarkerCanvasY - 14 - canvasMouseY, canvasMouseY - (quickAddMarkerCanvasY + 14))))
            val now = System.currentTimeMillis()
            if (dist <= 15.0) { lastMarkerHoverTime = now }
            else if (dist > 60.0 || (dist > 35.0 && now - lastMarkerHoverTime > 350)) { clearQuickAddMarker() }
        }

        fun hasQuickAddWireContext() = quickAddWireSourceNode != null

        fun clearQuickAddMarker() {
            markerShown = Toggle.OFF
            setWire(null, -1, Side.OUTPUT, null, Toggle.OFF)
        }

        fun triggerContextualMarker(canvasX: Double, canvasY: Double, srcNode: CoreModelNode, portIdx: Int, side: Side, stack: CoreModelRecipe.Stack?, shiftBalance: Toggle) {
            markerShown = Toggle.ON
            quickAddMarkerCanvasX = canvasX
            quickAddMarkerCanvasY = canvasY
            quickAddMarkerTime = System.currentTimeMillis()
            setWire(srcNode, portIdx, side, stack, shiftBalance)
        }

        fun setWire(srcNode: CoreModelNode?, portIdx: Int, side: Side, stack: CoreModelRecipe.Stack?, shiftBalance: Toggle) {
            quickAddWireSourceNode = srcNode
            quickAddWirePortIdx = portIdx
            quickAddWireSide = side
            quickAddWireStack = stack
            quickAddWireShiftBalance = shiftBalance
        }
    }

    /** Marquee selection of machines, Boxes and notes, while the input is [ClientGuiInput.BoxSelecting]. */
    class Selection {
        var boxSelectStartX = 0.0
        var boxSelectStartY = 0.0
        var boxSelectCurX = 0.0
        var boxSelectCurY = 0.0

        fun startBoxSelection(canvasX: Double, canvasY: Double) {
            boxSelectStartX = canvasX
            boxSelectStartY = canvasY
            updateBoxSelection(canvasX, canvasY)
        }

        fun updateBoxSelection(canvasX: Double, canvasY: Double) {
            boxSelectCurX = canvasX
            boxSelectCurY = canvasY
        }

        fun finishBoxSelection(screen: ClientGuiScreen, shiftOrCtrlDown: Toggle) {
            val minX = min(boxSelectStartX, boxSelectCurX)
            val maxX = max(boxSelectStartX, boxSelectCurX)
            val minY = min(boxSelectStartY, boxSelectCurY)
            val maxY = max(boxSelectStartY, boxSelectCurY)
            if (shiftOrCtrlDown == Toggle.OFF) screen.clearSelection()
            // A machine is selected when the box covers enough of it; otherwise only the slots inside the box are.
            for (w in screen.nodeWidgets) {
                val n = w.node
                val nw = n.cardWidth.toDouble()
                val nh = w.height.toDouble()
                val interW = min(maxX, n.posX + nw) - max(minX, n.posX)
                val interH = min(maxY, n.posY + nh) - max(minY, n.posY)
                if (interW <= 0 || interH <= 0) continue
                val ratio = if (nw * nh > 0) interW * interH / (nw * nh) else 1.0
                if (ratio >= 0.35 || n.isJunction) { screen.selectNode(n.id, Toggle.ON) }
                else {
                    val inputMatched = selectPorts(screen, w, Side.INPUT, n.visibleInputIndices, minX, minY, maxX, maxY)
                    val outputMatched = selectPorts(screen, w, Side.OUTPUT, n.visibleOutputIndices, minX, minY, maxX, maxY)
                    if (!inputMatched && !outputMatched && ratio > 0.15) screen.selectNode(n.id, Toggle.ON)
                }
            }
            for (f in screen.graph.boxes) { if (f.posX < maxX && f.posX + f.width > minX && f.posY < maxY && f.posY + f.height > minY) screen.selectionModel.selectBox(f.id, Toggle.ON) }
            for (note in screen.graph.stickyNotes) { if (note.posX < maxX && note.posX + note.width > minX && note.posY < maxY && note.posY + note.height > minY) screen.selectionModel.selectNote(note.id, Toggle.ON) }
        }

        fun renderMarquee(graphics: GuiGraphics, screen: ClientGuiScreen) {
            val minX = floor(min(boxSelectStartX, boxSelectCurX)).toInt()
            val maxX = ceil(max(boxSelectStartX, boxSelectCurX)).toInt()
            val minY = floor(min(boxSelectStartY, boxSelectCurY)).toInt()
            val maxY = ceil(max(boxSelectStartY, boxSelectCurY)).toInt()
            // Highlight the machines the box touches.
            for (w in screen.nodeWidgets) {
                val n = w.node
                val nw = n.cardWidth
                val nh = w.height
                if (n.posX < maxX && n.posX + nw > minX && n.posY < maxY && n.posY + nh > minY) {
                    val x = n.posX.toInt()
                    val y = n.posY.toInt()
                    graphics.fill(x - 2, y - 2, x + nw + 2, y + nh + 2, Theme.alpha(Theme.SELECTED, 0x2E))
                    graphics.renderOutline(x - 2, y - 2, nw + 4, nh + 4, Theme.SELECTED)
                }
            }
            graphics.fill(minX, minY, maxX, maxY, Theme.alpha(Theme.SELECTED, 0x18))
            graphics.renderOutline(minX, minY, maxX - minX, maxY - minY, Theme.SELECTED)
        }

        fun selectPorts(screen: ClientGuiScreen, w: ClientGuiCard, side: Side, indices: List<Int>, minX: Double, minY: Double, maxX: Double, maxY: Double) = indices.filter { w.isPortOverlapping(side, it, minX, minY, maxX, maxY) }.onEach { screen.selectionModel.selectPort(w.node.id, side, it, Toggle.ON) }.isNotEmpty()
    }
}
