package com.gtceu.calcboard.client
import com.gtceu.calcboard.client.ClientGuiCanvas.captureNodePositions
import com.gtceu.calcboard.client.ClientGuiCanvas.findMovable
import com.gtceu.calcboard.client.ClientGuiCanvas.posOf
import com.gtceu.calcboard.client.ClientGuiCanvas.recordMove
import com.gtceu.calcboard.client.ClientGuiCanvas.setPosOf
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Supply
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.clamp
import kotlin.math.*
import net.minecraft.client.gui.GuiGraphics
/** High-level canvas interaction coordinator delegating events to the StateMachine. */
class ClientGuiInput(val screen: ClientGuiScreen) {
    val ctx = Context(screen)
    val stateMachine = StateMachine(ctx)
    val isDraggingWire get() = stateMachine.currentState is WireConnecting || ctx.wires.isDraggingWire
    val isBoxSelecting get() = stateMachine.currentState is BoxSelecting

    fun cancelWireDrag() {
        stateMachine.cancelCurrentInteraction()
        ctx.wires.cancelWireDrag()
    }

    fun mouseClicked(mouseX: Double, mouseY: Double, button: Int) = stateMachine.currentState.onMouseDown(ctx, screen.toCanvasX(mouseX), screen.toCanvasY(mouseY), button)

    fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, dragX: Double, dragY: Double): Boolean {
        val canvasMouseX = screen.toCanvasX(mouseX)
        val canvasMouseY = screen.toCanvasY(mouseY)
        return screen.nodeWidgets.any { it.isAnyEditorActive && it.mouseDragged(canvasMouseX, canvasMouseY, button, dragX, dragY) } || stateMachine.currentState.onMouseDrag(ctx, canvasMouseX, canvasMouseY, button, dragX, dragY)
    }

    fun mouseReleased(mouseX: Double, mouseY: Double, button: Int) = stateMachine.currentState.onMouseUp(ctx, screen.toCanvasX(mouseX), screen.toCanvasY(mouseY), button)
    fun mouseScrolled(mouseX: Double, mouseY: Double, delta: Double) = ctx.panZoom.handleMouseScrolled(mouseX, mouseY, delta, screen).also { if (it) ClientTutorial.onPanOrZoom() }
    fun renderMarquee(graphics: GuiGraphics) { if (isBoxSelecting) ctx.selection.renderMarquee(graphics, screen) }
    /** Every frame: carried cards keep gliding to their spot while the mouse rests. */
    fun tick() { (stateMachine.currentState as? NodeDragging)?.glide(ctx) }

    /** Shared state for the interaction states: the canvas handlers and what the current gesture started from. */
    class Context(val screen: ClientGuiScreen) {
        val panZoom = ClientGuiCanvas.PanZoom()
        val selection = ClientGuiCanvas.Selection()
        val quickAdd = ClientGuiCanvas.QuickAdd()
        val boxes = ClientGuiCanvas.Boxes()
        val notes = ClientGuiCanvas.Notes()
        val wires = ClientGuiWires.Interaction()
        val contextMenu = ClientGuiCanvas.ContextMenu(screen)
        lateinit var stateMachine: StateMachine
        val dragStartPositions = HashMap<String, DoubleArray>()
        var draggingNode: ClientGuiCard? = null
        var lastDragX = 0.0
        var lastDragY = 0.0
        var dragStartMouseX = 0.0
        var dragStartMouseY = 0.0
        var resizingNode: ClientGuiCard? = null
        var resizeStartX = 0.0
        var resizeStartY = 0.0
        var origNodeWidth = 0
        var origNodeHeight = 0
        var origCardHeight = 0
        var rightClickStartMouseX = 0.0
        var rightClickStartMouseY = 0.0
        var rightClickStartCanvasX = 0.0
        var rightClickStartCanvasY = 0.0
        var potentialRightClick = Toggle.OFF
        /** Whether the mouse at this board point has gone [ClientGui.DRAG_SLOP] from where it was pressed. */
        fun pastSlop(canvasX: Double, canvasY: Double) = ClientGui.pastSlop(screen.toScreenX(dragStartMouseX), screen.toScreenY(dragStartMouseY), screen.toScreenX(canvasX), screen.toScreenY(canvasY))
    }

    /** A user interaction state on the board canvas. */
    interface State {
        fun onExit(ctx: Context) {}
        fun onMouseDown(ctx: Context, canvasX: Double, canvasY: Double, button: Int) = false
        fun onMouseDrag(ctx: Context, canvasX: Double, canvasY: Double, button: Int, dx: Double, dy: Double) = false
        fun onMouseUp(ctx: Context, canvasX: Double, canvasY: Double, button: Int) = false
        /** Leaving the state runs onExit, which does the cleanup for most states. */
        fun cancel(ctx: Context) { ctx.stateMachine.returnToIdle() }
    }

    /** Switches between the interaction states. */
    class StateMachine(val context: Context) {
        val idleState = Idle()
        var currentState: State = idleState

        init { context.stateMachine = this }

        fun transitionTo(newState: State) {
            if (newState === currentState) return
            currentState.onExit(context)
            currentState = newState
        }

        fun returnToIdle() { transitionTo(idleState) }

        fun cancelCurrentInteraction() {
            currentState.cancel(context)
            returnToIdle()
        }
    }

    /** Dragging a marquee selection box across the canvas. */
    class BoxSelecting : State {
        override fun onMouseDrag(ctx: Context, canvasX: Double, canvasY: Double, button: Int, dx: Double, dy: Double): Boolean {
            if (button != 0) return false
            ctx.selection.updateBoxSelection(canvasX, canvasY)
            return true
        }

        override fun onMouseUp(ctx: Context, canvasX: Double, canvasY: Double, button: Int): Boolean {
            if (button != 0) return false
            finishMarqueeBoxSelection(ctx)
            ctx.stateMachine.returnToIdle()
            return true
        }

        fun finishMarqueeBoxSelection(ctx: Context) {
            val handler = ctx.selection
            val screen = ctx.screen
            ctx.quickAdd.clearQuickAddMarker()
            // A click without a real drag only ends the box; onExit stops it.
            if (!ClientGui.pastSlop(screen.toScreenX(handler.boxSelectStartX), screen.toScreenY(handler.boxSelectStartY), screen.toScreenX(handler.boxSelectCurX), screen.toScreenY(handler.boxSelectCurY))) return
            handler.finishBoxSelection(screen, if (ClientGui.Safety.isShiftDown) Toggle.ON else Toggle.OFF)
            val selection = screen.selectionModel
            val onlyNodes = selection.selectedNoteIds.isEmpty() && selection.selectedBoxIds.isEmpty()
            if (selection.selectedNodeIds.size == 1 && onlyNodes) { screen.selectNode(selection.selectedNodeIds.first(), Toggle.OFF) }
            else if ((selection.selectedNodeIds.isNotEmpty() || !onlyNodes) && screen.detailsPanel.isPageSettingsMode) { screen.detailsPanel.close() }
        }
    }

    /** Dragging or resizing a Box or a note, once past [ClientGui.DRAG_SLOP]; its own handler does the work. */
    class ItemInteracting(val item: ClientGuiCanvas.Carrying) : State {
        var moving = Toggle.OFF
        override fun onExit(ctx: Context) { ctx.dragStartPositions.clear() }

        override fun onMouseDrag(ctx: Context, canvasX: Double, canvasY: Double, button: Int, dx: Double, dy: Double): Boolean {
            if (moving == Toggle.OFF && !ctx.pastSlop(canvasX, canvasY)) return true
            moving = Toggle.ON
            if (!item.handleMouseDragged(canvasX, canvasY, ctx.screen, ctx.lastDragX, ctx.lastDragY, ctx.dragStartPositions)) return false
            ctx.lastDragX = canvasX
            ctx.lastDragY = canvasY
            return true
        }

        override fun onMouseUp(ctx: Context, canvasX: Double, canvasY: Double, button: Int) = button == 0 && item.handleMouseReleased(ctx.screen, ctx.dragStartPositions).also { ctx.stateMachine.returnToIdle() }
    }

    /** Default state, listening for clicks that start the other states. */
    class Idle : State {
        override fun cancel(ctx: Context) {
            ctx.wires.cancelWireDrag()
            ctx.dragStartPositions.clear()
            ctx.draggingNode = null
            ctx.resizingNode = null
            ctx.potentialRightClick = Toggle.OFF
        }

        override fun onMouseDown(ctx: Context, canvasX: Double, canvasY: Double, button: Int): Boolean {
            val screen = ctx.screen
            if (ctx.contextMenu.open == Toggle.ON) {
                if (ctx.contextMenu.mouseClicked(screen.toScreenX(canvasX), screen.toScreenY(canvasY), button)) return true
                ctx.contextMenu.close()
            }
            if (handleHiddenPortsPopupClick(ctx, canvasX, canvasY, button) || handleNodeWidgetsClick(ctx, canvasX, canvasY, button)) { return true }
            if (screen.nodeWidgets.none { it.isPointInside(canvasX, canvasY) } && ctx.wires.handleWireClick(canvasX, canvasY, button, screen)) { return true }
            val onBox = ctx.boxes.handleMouseClicked(canvasX, canvasY, button, screen, ctx.dragStartPositions)
            if (onBox || ctx.notes.handleMouseClicked(canvasX, canvasY, button, screen, ctx.dragStartPositions)) {
                ctx.lastDragX = canvasX
                ctx.dragStartMouseX = canvasX
                ctx.lastDragY = canvasY
                ctx.dragStartMouseY = canvasY
                ctx.stateMachine.transitionTo(ItemInteracting(if (onBox) ctx.boxes else ctx.notes))
                return true
            }
            commitActiveNodeWidgetEdits(screen)
            if (handleQuickAddButtonsClick(ctx, canvasX, canvasY, button)) return true
            if (button == 0) {
                ctx.quickAdd.clearQuickAddMarker()
                ctx.selection.startBoxSelection(canvasX, canvasY)
                if (!ClientGui.Safety.isShiftDown) screen.clearSelection()
                ctx.stateMachine.transitionTo(BoxSelecting())
                return true
            }
            if (button == 1 || button == 2) {
                ctx.rightClickStartMouseX = screen.toScreenX(canvasX)
                ctx.rightClickStartMouseY = screen.toScreenY(canvasY)
                ctx.rightClickStartCanvasX = canvasX
                ctx.rightClickStartCanvasY = canvasY
                ctx.potentialRightClick = if (button == 1) Toggle.ON else Toggle.OFF
                ctx.panZoom.startPan(ctx.rightClickStartMouseX, ctx.rightClickStartMouseY)
                ctx.stateMachine.transitionTo(Panning())
                return true
            }
            return false
        }

        fun handleHiddenPortsPopupClick(ctx: Context, canvasX: Double, canvasY: Double, button: Int): Boolean {
            val nodeWidgets = ctx.screen.nodeWidgets
            for (i in nodeWidgets.indices.reversed()) {
                val popup = nodeWidgets[i].hiddenPortsPopup
                if (popup.visible == Toggle.OFF) continue
                if (popup.isPointInside(canvasX, canvasY)) return popup.mouseClicked(canvasX, canvasY, button)
                if (button == 0) popup.close()
            }
            return false
        }

        fun handleNodeWidgetsClick(ctx: Context, canvasX: Double, canvasY: Double, button: Int): Boolean {
            val screen = ctx.screen
            val nodeWidgets = screen.nodeWidgets
            for (i in nodeWidgets.indices.reversed()) {
                val widget = nodeWidgets[i]
                if (!widget.isPointInside(canvasX, canvasY)) continue
                if (button == 0) screen.actionHandler.bringNodeToFront(widget.node)
                // The resize handle comes first: its corner overlaps the last output tile.
                if (button == 0 && widget.getLayoutBounds().resizeHandleBounds.contains(canvasX, canvasY)) {
                    ctx.resizingNode = widget
                    ctx.resizeStartX = canvasX
                    ctx.resizeStartY = canvasY
                    ctx.origNodeWidth = widget.node.getCardWidth()
                    ctx.origNodeHeight = widget.height
                    ctx.origCardHeight = widget.node.getCardHeight()
                    ctx.stateMachine.transitionTo(NodeResizing())
                    return true
                }
                if (ctx.wires.handlePortClick(widget, canvasX, canvasY, button, screen)) {
                    ctx.dragStartMouseX = canvasX
                    ctx.dragStartMouseY = canvasY
                    if (ctx.wires.isDraggingWire) ctx.stateMachine.transitionTo(WireConnecting())
                    return true
                }
                if ((button == 0 && widget.checkHeaderDoubleClick(canvasX, canvasY)) || widget.mouseClicked(canvasX, canvasY, button)) return true
                if (button == 0) {
                    val id = widget.node.id
                    if (ClientGui.Safety.isShiftDown) { screen.selectionModel.toggle(id) }
                    else if (!screen.selectionModel.isSelected(id)) { screen.selectNode(id, Toggle.OFF) }
                    if (widget.getLayoutBounds().isGrabArea(canvasX, canvasY) && widget.nameEditor.editor.isEditing == Toggle.OFF) { startNodeDrag(ctx, widget, canvasX, canvasY) }
                    return true
                }
            }
            return false
        }

        fun startNodeDrag(ctx: Context, widget: ClientGuiCard, canvasX: Double, canvasY: Double) {
            ctx.draggingNode = widget
            ctx.lastDragX = canvasX
            ctx.lastDragY = canvasY
            ctx.dragStartMouseX = canvasX
            ctx.dragStartMouseY = canvasY
            ctx.dragStartPositions.clear()
            val selection = ctx.screen.selectionModel
            val graph = ctx.screen.graph
            if (selection.isSelected(widget.node.id)) {
                for (id in selection.selectedNodeIds) graph.findNodeById(id)?.let { captureNodePositions(graph, it, ctx.dragStartPositions) }
                for (id in selection.selectedNoteIds) graph.findStickyNoteById(id)?.let { ctx.dragStartPositions[it.id] = posOf(it) }
                for (id in selection.selectedBoxIds) graph.findBoxById(id)?.let { ctx.dragStartPositions[it.id] = posOf(it) }
            }
            else { captureNodePositions(graph, widget.node, ctx.dragStartPositions) }
            ctx.stateMachine.transitionTo(NodeDragging())
        }

        /** Commits open count edits one by one, stopping at an editor that stays open. */
        fun commitActiveNodeWidgetEdits(screen: ClientGuiScreen) {
            while (true) {
                val active = screen.nodeWidgets.firstOrNull { it.isAnyEditorActive } ?: return
                active.commitCountEdit()
                if (active.isAnyEditorActive) return
            }
        }

        /** The quick-add marker's buttons: search, junction, box and note, left to right. */
        fun handleQuickAddButtonsClick(ctx: Context, canvasX: Double, canvasY: Double, button: Int): Boolean {
            val marker = ctx.quickAdd
            if (button != 0 || !marker.hasQuickAddMarker()) return false
            val markerX = marker.quickAddMarkerCanvasX
            val markerY = marker.quickAddMarkerCanvasY
            if (handleQuickAddFlyoutClick(ctx, markerX, markerY, canvasX, canvasY)) return true
            if (canvasY < markerY - 10 || canvasY > markerY + 10) return false
            val actions = ctx.screen.actionHandler
            if (canvasX >= markerX - 44 && canvasX <= markerX - 24) {
                if (marker.hasQuickAddWireContext()) { ctx.screen.dialogManager.searchDialog?.openForContextualWire(marker.quickAddWireSourceNode!!, marker.quickAddWirePortIdx, marker.quickAddWireSide, marker.quickAddWireStack!!, markerX, markerY, marker.quickAddWireShiftBalance) }
                else { ctx.screen.dialogManager.searchDialog?.openAt(markerX, markerY) }
            } else if (canvasX >= markerX - 21 && canvasX <= markerX - 1) {
                if (marker.hasQuickAddWireContext()) {
                    addWiredJunction(ctx, markerX, markerY, null, 0.0)
                    return true
                }
                actions.addJunctionAt(markerX, markerY)
            }
            else if (canvasX >= markerX + 2 && canvasX <= markerX + 22) { actions.createBoxAt(markerX, markerY) }
            else if (canvasX >= markerX + 25 && canvasX <= markerX + 45) { actions.createNoteAt(markerX, markerY) }
            else { return false }
            marker.clearQuickAddMarker()
            return true
        }

        /** The flyout above the junction button when the marker came from a wire: a fixed-rate or an endless junction. */
        fun handleQuickAddFlyoutClick(ctx: Context, markerX: Double, markerY: Double, canvasX: Double, canvasY: Double): Boolean {
            val marker = ctx.quickAdd
            if (!marker.hasQuickAddWireContext() || canvasX < markerX - 21 || canvasX > markerX - 1) return false
            val inSub1 = canvasY >= markerY - 34 && canvasY <= markerY - 14
            val inSub2 = canvasY >= markerY - 58 && canvasY <= markerY - 38
            if (!inSub1 && !inSub2) return false
            val side = marker.quickAddWireSide
            val missing = ClientGuiActions.missingRate(ctx.screen.graph, marker.quickAddWireSourceNode!!, side, marker.quickAddWirePortIdx)
            val endless = if (side == Side.INPUT) Supply.INFINITE else Supply.VOID_SINK
            if (missing > EPS && inSub1) addWiredJunction(ctx, markerX, markerY, if (side == Side.INPUT) Supply.FIXED_RATE else Supply.FIXED_DRAIN, missing)
            else if (missing > EPS || inSub1) addWiredJunction(ctx, markerX, markerY, endless, 0.0)
            else return false
            return true
        }

        /** Adds a junction at the marker wired to the marker's slot; mode null keeps a plain junction. */
        fun addWiredJunction(ctx: Context, markerX: Double, markerY: Double, mode: Supply?, rate: Double) {
            val marker = ctx.quickAdd
            ctx.screen.actionHandler.addWiredJunction(marker.quickAddWireSourceNode!!, marker.quickAddWireSide, marker.quickAddWirePortIdx, marker.quickAddWireStack!!, markerX, markerY, mode, rate)
            marker.clearQuickAddMarker()
        }
    }

    /**
     * Dragging one or more machines, boxes and notes across the canvas, as one block. Nothing moves until the mouse is
     * past [ClientGui.DRAG_SLOP]. The cards never land on another card: each move takes them to the clear spot
     * nearest the mouse, so they hug what is in the way and come out the far side once the mouse is past its middle,
     * gliding there instead of jumping. Notes pass over cards, and a card already on another when the drag began may
     * leave it.
     */
    class NodeDragging : State {
        var moving = Toggle.OFF
        var gliding = Toggle.OFF
        /** The carried cards, the cards in the way and those of them near the mouse, as {x, y, w, h} when the drag began; block is the carried cards' bounds, the same way. */
        val carried = ArrayList<DoubleArray>()
        val obstacles = ArrayList<DoubleArray>()
        val near = ArrayList<DoubleArray>()
        val block = DoubleArray(4)
        var targetDx = 0.0
        var targetDy = 0.0
        var glideDx = 0.0
        var glideDy = 0.0
        var offDx = 0.0
        var offDy = 0.0
        var glideNanos = 0L
        override fun onExit(ctx: Context) { ctx.draggingNode = null }

        override fun cancel(ctx: Context) {
            for ((id, start) in ctx.dragStartPositions) findMovable(ctx.screen.graph, id)?.let { setPosOf(it, start[0], start[1]) }
            ctx.screen.wireRenderer.markDirty()
            ctx.dragStartPositions.clear()
            ctx.stateMachine.returnToIdle()
        }

        override fun onMouseDrag(ctx: Context, canvasX: Double, canvasY: Double, button: Int, dx: Double, dy: Double): Boolean {
            val dragging = ctx.draggingNode
            if (dragging == null || button != 0) return false
            if (moving == Toggle.OFF) {
                if (!ctx.pastSlop(canvasX, canvasY)) return true
                moving = Toggle.ON
                glideNanos = System.nanoTime()
                collectRects(ctx)
            }
            var wantDx = canvasX - ctx.dragStartMouseX
            var wantDy = canvasY - ctx.dragStartMouseY
            var step = STEP
            val grid = ClientGuiCanvas.snapping
            if (grid) {
                // The grabbed machine snaps to the grid; everything else moves by the same amount.
                step = max(16, CoreStorage.getInstance().gridSnapSize)
                val start = ctx.dragStartPositions[dragging.node.id]!!
                wantDx = Math.round((start[0] + wantDx) / step) * step.toDouble() - start[0]
                wantDy = Math.round((start[1] + wantDy) / step) * step.toDouble() - start[1]
            }
            val to = nearestClear(wantDx, wantDy, step)
            // With the grid every new spot glides; without it only a jump away from the mouse does, like coming out the far side of a card.
            if ((grid && (to[0] != targetDx || to[1] != targetDy)) || hypot(to[0] - wantDx - offDx, to[1] - wantDy - offDy) > JUMP) gliding = Toggle.ON
            targetDx = to[0]
            targetDy = to[1]
            offDx = to[0] - wantDx
            offDy = to[1] - wantDy
            glide(ctx)
            return true
        }

        /** The carried cards, and every other card as something in the way unless a carried card already sits on it. */
        fun collectRects(ctx: Context) {
            block.fill(Double.MAX_VALUE, 0, 2)
            block.fill(-Double.MAX_VALUE, 2, 4)
            for (w in ctx.screen.nodeWidgets) {
                val b = w.getLayoutBounds().cardBounds
                val r = doubleArrayOf(b.x.toDouble(), b.y.toDouble(), b.width.toDouble(), b.height.toDouble())
                if (w.node.id !in ctx.dragStartPositions) { obstacles.add(r) }
                else {
                    carried.add(r)
                    block[0] = min(block[0], r[0])
                    block[1] = min(block[1], r[1])
                    block[2] = max(block[2], r[0] + r[2])
                    block[3] = max(block[3], r[1] + r[3])
                }
            }
            block[2] -= block[0]
            block[3] -= block[1]
            obstacles.removeIf { o -> carried.any { overlaps(it, 0.0, 0.0, o, 0.0) } }
        }

        /** The move nearest (wantDx, wantDy) that puts no carried card on another: itself if clear, else the first clear spot on rings of steps round it, else itself. */
        fun nearestClear(wantDx: Double, wantDy: Double, step: Int): DoubleArray {
            if (carried.isEmpty()) return doubleArrayOf(wantDx, wantDy)
            val reach = RINGS * step + MARGIN
            val area = doubleArrayOf(block[0] + wantDx - reach, block[1] + wantDy - reach, block[2] + 2 * reach, block[3] + 2 * reach)
            near.clear()
            obstacles.filterTo(near) { overlaps(area, 0.0, 0.0, it, 0.0) }
            if (clearAt(wantDx, wantDy)) return doubleArrayOf(wantDx, wantDy)
            for (r in 1..RINGS) { for (o in ring(r)) { if (clearAt(wantDx + o[0] * step, wantDy + o[1] * step)) return doubleArrayOf(wantDx + o[0] * step, wantDy + o[1] * step) } }
            return doubleArrayOf(wantDx, wantDy)
        }

        fun clearAt(dx: Double, dy: Double) = near.none { o -> overlaps(block, dx, dy, o, MARGIN) && carried.any { overlaps(it, dx, dy, o, MARGIN) } }

        /** Moves the carried things a step of their glide toward the target spot; called on every move and every frame. */
        fun glide(ctx: Context) {
            if (moving == Toggle.OFF) return
            val now = System.nanoTime()
            val k = 1 - exp(-min(0.05, (now - glideNanos) / 1e9) / EASE_SECONDS)
            glideNanos = now
            if (gliding == Toggle.ON) {
                glideDx += (targetDx - glideDx) * k
                glideDy += (targetDy - glideDy) * k
                if (abs(targetDx - glideDx) < 0.5 && abs(targetDy - glideDy) < 0.5) { gliding = Toggle.OFF }
            }
            if (gliding == Toggle.OFF) {
                glideDx = targetDx
                glideDy = targetDy
            }
            val node = ctx.draggingNode?.node ?: return
            val start = ctx.dragStartPositions[node.id]
            if (start == null || (node.posX == start[0] + glideDx && node.posY == start[1] + glideDy)) return
            for ((id, s) in ctx.dragStartPositions) findMovable(ctx.screen.graph, id)?.let { setPosOf(it, s[0] + glideDx, s[1] + glideDy) }
            ctx.screen.wireRenderer.markDirty()
        }

        override fun onMouseUp(ctx: Context, canvasX: Double, canvasY: Double, button: Int): Boolean {
            if (button != 0 || ctx.draggingNode == null) return false
            gliding = Toggle.OFF
            glide(ctx)
            recordMove(ctx.screen, ctx.dragStartPositions)
            ctx.stateMachine.returnToIdle()
            return true
        }

        companion object {
            /** The gap kept between a carried card and the cards it must not land on. */
            const val MARGIN = 6.0
            /** The search step without the grid, in board pixels. */
            const val STEP = 8
            /** How many rings of steps round the mouse are searched before the cards are let overlap. */
            const val RINGS = 40
            /** How quickly the glide closes in on its spot: there in about 120 ms. */
            const val EASE_SECONDS = 0.035
            /** When the spot jumps this far (board pixels) away from where the mouse wants it, it glides; otherwise it follows the mouse at once. */
            const val JUMP = 12.0
            /** Whether rectangle a, moved by (dx, dy), comes closer than margin to rectangle b. */
            fun overlaps(a: DoubleArray, dx: Double, dy: Double, b: DoubleArray, margin: Double) = a[0] + dx - margin < b[0] + b[2] && b[0] < a[0] + dx + a[2] + margin && a[1] + dy - margin < b[1] + b[3] && b[1] < a[1] + dy + a[3] + margin
            /** The steps {dx, dy} at ring r (the larger of |dx| and |dy| is r), nearest first. */
            fun ring(r: Int) = (-r..r).flatMap { y -> (-r..r).filter { x -> max(abs(x), abs(y)) == r }.map { x -> intArrayOf(x, y) } }.sortedBy { it[0] * it[0] + it[1] * it[1] }
        }
    }

    /** Dragging a machine card's resize handle. */
    class NodeResizing : State {
        override fun onExit(ctx: Context) { ctx.resizingNode = null }

        override fun cancel(ctx: Context) {
            ctx.resizingNode?.let {
                it.node.setCardWidth(ctx.origNodeWidth)
                it.node.setCardHeight(ctx.origCardHeight)
                it.textCache.markDirty()
                ctx.screen.wireRenderer.markDirty()
            }
            ctx.stateMachine.returnToIdle()
        }

        override fun onMouseDrag(ctx: Context, canvasX: Double, canvasY: Double, button: Int, dx: Double, dy: Double): Boolean {
            val resizingNode = ctx.resizingNode
            if (resizingNode == null || button != 0) return false
            val origX = resizingNode.node.posX
            val origY = resizingNode.node.posY
            val rawDeltaX = canvasX - ctx.resizeStartX
            val rawDeltaY = canvasY - ctx.resizeStartY
            var newWidth = ctx.origNodeWidth + rawDeltaX
            var newHeight = ctx.origNodeHeight + rawDeltaY
            if (ClientGuiCanvas.snapping) {
                // Snap the card's right and bottom edges to the grid.
                val gridSize = max(16, CoreStorage.getInstance().gridSnapSize).toDouble()
                newWidth = Math.round((origX + ctx.origNodeWidth + rawDeltaX) / gridSize) * gridSize - origX
                newHeight = Math.round((origY + ctx.origNodeHeight + rawDeltaY) / gridSize) * gridSize - origY
            }
            resizingNode.node.setCardWidth(min(500.0, newWidth).toInt())
            resizingNode.node.setCardHeight(clamp(newHeight, resizingNode.calculateAutoHeight().toDouble(), 600.0).toInt())
            return true
        }

        override fun onMouseUp(ctx: Context, canvasX: Double, canvasY: Double, button: Int): Boolean {
            val resizingNode = ctx.resizingNode
            if (button != 0 || resizingNode == null) return false
            resizingNode.textCache.markDirty()
            ctx.screen.wireRenderer.markDirty()
            ctx.stateMachine.returnToIdle()
            return true
        }
    }

    /** Dragging with the right or middle button to pan; a right click without moving opens the menu. */
    class Panning : State {
        override fun onExit(ctx: Context) { ctx.potentialRightClick = Toggle.OFF }

        override fun onMouseDrag(ctx: Context, canvasX: Double, canvasY: Double, button: Int, dx: Double, dy: Double): Boolean {
            ctx.panZoom.panTo(ctx.screen.toScreenX(canvasX), ctx.screen.toScreenY(canvasY), ctx.screen)
            return true
        }

        override fun onMouseUp(ctx: Context, canvasX: Double, canvasY: Double, button: Int): Boolean {
            if (button != 1 && button != 2) return false
            if (button == 1 && ctx.potentialRightClick == Toggle.ON) {
                ctx.potentialRightClick = Toggle.OFF
                val screenX = ctx.screen.toScreenX(canvasX)
                val screenY = ctx.screen.toScreenY(canvasY)
                if (!ClientGui.pastSlop(ctx.rightClickStartMouseX, ctx.rightClickStartMouseY, screenX, screenY)) { openAppropriateContextMenu(ctx, screenX, screenY, ctx.rightClickStartCanvasX, ctx.rightClickStartCanvasY) }
            }
            ctx.stateMachine.returnToIdle()
            return true
        }

        fun openAppropriateContextMenu(ctx: Context, mouseX: Double, mouseY: Double, canvasX: Double, canvasY: Double) {
            val screen = ctx.screen
            if (screen.wireRenderer.findHoveredWire(canvasX, canvasY, 8.0) != null) return
            val multi = screen.selectionModel.selectedNodeIds.size > 1
            val card = screen.nodeWidgets.lastOrNull { it.isPointInside(canvasX, canvasY) }
            when {
                card != null && !(multi && screen.selectionModel.isSelected(card.node.id)) -> ctx.contextMenu.openForNode(mouseX, mouseY, card)
                card != null || (multi && isInsideSelectionBounds(screen, canvasX, canvasY)) -> ctx.contextMenu.openForSelection(mouseX, mouseY)
                else -> ctx.contextMenu.openForCanvas(mouseX, mouseY, canvasX, canvasY)
            }
        }

        fun isInsideSelectionBounds(screen: ClientGuiScreen, canvasX: Double, canvasY: Double): Boolean {
            val cards = screen.nodeWidgets.filter { screen.selectionModel.isSelected(it.node.id) }
            return cards.isNotEmpty() && canvasX >= cards.minOf { it.node.posX } && canvasX <= cards.maxOf { it.node.posX + it.node.getCardWidth() } && canvasY >= cards.minOf { it.node.posY } && canvasY <= cards.maxOf { it.node.posY + it.height }
        }
    }

    /** Dragging a wire from a slot. */
    class WireConnecting : State {
        override fun onExit(ctx: Context) { if (ctx.wires.isDraggingWire) ctx.wires.cancelWireDrag() }

        override fun cancel(ctx: Context) {
            ctx.wires.cancelWireDrag()
            ctx.stateMachine.returnToIdle()
        }

        override fun onMouseDown(ctx: Context, canvasX: Double, canvasY: Double, button: Int): Boolean {
            if (button != 1) return false
            cancel(ctx)
            return true
        }

        override fun onMouseUp(ctx: Context, canvasX: Double, canvasY: Double, button: Int): Boolean {
            if (button != 0) return false
            val screen = ctx.screen
            // A click on a slot, or a wire put back on its own card, wires nothing.
            if (ctx.pastSlop(canvasX, canvasY) && ctx.wires.wireStartNode?.isPointInside(canvasX, canvasY) == false) { ctx.wires.handleWireReleased(screen.toScreenX(canvasX), screen.toScreenY(canvasY), button, screen, ctx.quickAdd) }
            else { screen.selectionModel.clearPorts() }
            ctx.stateMachine.returnToIdle()
            return true
        }
    }
}
