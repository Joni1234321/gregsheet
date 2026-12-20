package com.gtceu.calcboard.client
import com.gtceu.calcboard.compat.CompatSteam
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.Events
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelGraph.ConnectionEdge
import com.gtceu.calcboard.core.CoreUtil.clamp
import com.gtceu.calcboard.client.ClientGui.PortRef
import com.gtceu.calcboard.client.ClientGui.Safety.clickSound
import com.gtceu.calcboard.client.ClientGui.Safety.playSound
import com.gtceu.calcboard.viewer.Viewer
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraftforge.common.MinecraftForge
object ClientGuiWires {
    /** The stack in a slot, or null when the slot does not exist. */
    fun stackAt(node: CoreModelNode, side: Side, idx: Int) = (if (side == Side.INPUT) node.inputs else node.outputs).getOrNull(idx)

    /** Dropping a wire dragged from several selected slots at once. */
    object Bundle {
        fun handleBundleDrop(canvasMouseX: Double, canvasMouseY: Double, wireStartNode: ClientGuiCard, screen: ClientGuiScreen) {
            val bundlePorts = HashSet<PortRef>(screen.selectionModel.selectedPorts)
            val targetBox = screen.graph.boxes.firstOrNull { canvasMouseX >= it.posX && canvasMouseX <= it.posX + it.width && canvasMouseY >= it.posY && canvasMouseY <= it.posY + it.height }
            if (targetBox != null) { handleBundleConnectToBox(targetBox, bundlePorts, screen) }
            else {
                val targetWidget = screen.nodeWidgets.firstOrNull { it !== wireStartNode && it.isPointInside(canvasMouseX, canvasMouseY) }
                if (targetWidget != null) { handleBundleConnectToNode(targetWidget, bundlePorts, screen) }
                else { handleBundleCreateJunctions(canvasMouseX, canvasMouseY, bundlePorts, screen) }
            }
            screen.selectionModel.clearPorts()
        }

        /** Dropped on empty canvas: one junction per slot, stacked in the slots' top-to-bottom order. */
        fun handleBundleCreateJunctions(canvasX: Double, canvasY: Double, ports: Set<PortRef>, screen: ClientGuiScreen) {
            val graph = screen.graph
            if (ports.isEmpty()) return
            val createdNodes = ArrayList<CoreModelNode>()
            val createdEdges = ArrayList<ConnectionEdge>()
            val sortedPorts = ports.sortedWith(compareBy<PortRef> { graph.findNodeById(it.nodeId)?.posY ?: 0.0 }.thenBy { it.nodeId }.thenBy { it.portIndex })
            val count = sortedPorts.size
            val startY = canvasY - ((count - 1) * 36.0 / 2.0)
            screen.clearSelection()
            for (i in 0 until count) {
                val pref = sortedPorts[i]
                val srcNode = graph.findNodeById(pref.nodeId) ?: continue
                val stack = stackAt(srcNode, pref.side, pref.portIndex) ?: continue
                val junction = CoreModelNode.createJunction(canvasX - 16, startY + (i * 36.0) - 16)
                junction.bindJunctionIngredient(stack)
                graph.addNode(junction)
                val edge = if (pref.side == Side.INPUT) ConnectionEdge(junction.id, 0, srcNode.id, pref.portIndex) else ConnectionEdge(srcNode.id, pref.portIndex, junction.id, 0)
                graph.addConnection(edge)
                createdNodes.add(junction)
                createdEdges.add(edge)
            }
            if (createdNodes.isNotEmpty()) {
                screen.rebuildWidgets()
                for (junction in createdNodes) { screen.selectNode(junction.id, Toggle.ON) }
                screen.recordCommand(CoreHistory.AddNodes(createdNodes, createdEdges, "Create $count Junction Hubs"))
                screen.markSummaryDirty()
                ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.bundle_junctions_created", count))
                playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f)
            }
        }

        /** Wires each slot to a free match in the box; unmatched outputs get a new recipe if one uses them. */
        fun handleBundleConnectToBox(box: CoreModelBox, ports: Set<PortRef>, screen: ClientGuiScreen): Boolean {
            val graph = screen.graph
            if (ports.isEmpty()) return false
            val boxNodes = ArrayList<CoreModelNode>(box.getEnclosedNodes(graph))
            if (boxNodes.isEmpty()) { for (nid in box.containedNodeIds) { graph.findNodeById(nid)?.let { if (!it.isJunction) boxNodes.add(it) } } }
            if (boxNodes.isEmpty()) return false
            val templateNode = boxNodes.firstOrNull { !it.isJunction } ?: boxNodes[0]
            val origBoxX = box.posX
            val origBoxY = box.posY
            val origBoxW = box.width
            val origBoxH = box.height
            // New recipes go below the lowest card.
            val curMaxY = boxNodes.maxOf { it.posY + it.displayHeight }.let { if (it <= -100000) box.posY + CoreModelBox.HEADER_HEIGHT + 16 else it + 16 }
            val targetPosX = boxNodes[0].posX
            val createdNodes = ArrayList<CoreModelNode>()
            val createdEdges = ArrayList<ConnectionEdge>()
            val subCmds = ArrayList<CoreHistory.Command>()
            var connectedCount = 0
            val shiftDown = if (ClientGui.Safety.isShiftDown) Toggle.ON else Toggle.OFF
            for (pref in ports) {
                val srcNode = graph.findNodeById(pref.nodeId) ?: continue
                val srcStacks = if (pref.side == Side.INPUT) srcNode.inputs else srcNode.outputs
                if (pref.portIndex >= srcStacks.size) continue
                var linked = 0
                for (tn in boxNodes) {
                    if (tn.id == srcNode.id) continue
                    linked = linkFirstMatch(graph, screen, srcNode, pref.portIndex, pref.side, tn, null, shiftDown, subCmds)
                    if (linked > 0) break
                }
                if (linked == 0 && pref.side == Side.OUTPUT) { linked = spawnAndConnectRecipe(srcNode, pref.portIndex, srcStacks[pref.portIndex], templateNode, targetPosX, curMaxY, box, boxNodes, graph, shiftDown, subCmds, createdNodes, createdEdges) }
                connectedCount += linked
            }
            if (createdNodes.isNotEmpty()) {
                box.recomputeBounds(boxNodes, CoreModelBox.DEFAULT_PADDING)
                if (origBoxX != box.posX || origBoxY != box.posY || origBoxW != box.width || origBoxH != box.height) { subCmds.add(CoreHistory.ResizeBox(box.id, origBoxX, origBoxY, origBoxW, origBoxH, box.posX, box.posY, box.width, box.height, "Auto-fit Frame")) }
                screen.rebuildWidgets()
                subCmds.add(0, CoreHistory.AddNodes(createdNodes, createdEdges, "Spawn " + createdNodes.size + " Missing Recipes"))
            }
            if (subCmds.isNotEmpty()) {
                screen.recordCommand(CoreHistory.Compound(subCmds, "Batch connect " + connectedCount + " wires to " + box.title))
                screen.markSummaryDirty()
                for (nw in screen.nodeWidgets) { nw.invalidateCache() }
                ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.bundle_frame_connected", connectedCount, box.title))
                playSound(SoundEvents.PLAYER_LEVELUP, 1.2f)
            }
            return connectedCount > 0 || createdNodes.isNotEmpty()
        }

        /** Wires the slot to tn's first free matching slot. Returns 1 if wired. tnWidget may be null. */
        fun linkFirstMatch(graph: CoreModelGraph, screen: ClientGuiScreen, src: CoreModelNode, portIdx: Int, srcSide: Side, tn: CoreModelNode, tnWidget: ClientGuiCard?, shiftDown: Toggle, subCmds: MutableList<CoreHistory.Command>): Int {
            val srcStack = (if (srcSide == Side.INPUT) src.inputs else src.outputs)[portIdx]
            val tnStacks = if (srcSide == Side.INPUT) tn.outputs else tn.inputs
            for (i in tnStacks.indices) {
                if (srcSide == Side.INPUT) {
                    if (Connection.matchesIngredient(tnStacks[i], srcStack) && !Connection.isAlreadyConnected(graph, tn.id, i, src.id, portIdx)) {
                        linkWire(graph, tn, i, src, portIdx, shiftDown, screen.findWidgetForNode(src), subCmds)
                        return 1
                    }
                } else if (Connection.matchesIngredient(srcStack, tnStacks[i]) && !Connection.isAlreadyConnected(graph, src.id, portIdx, tn.id, i)) {
                    linkWire(graph, src, portIdx, tn, i, shiftDown, tnWidget ?: screen.findWidgetForNode(tn), subCmds)
                    return 1
                }
            }
            return 0
        }

        /** Adds the wire; with Shift the receiving machine count is set to use exactly what arrives. */
        fun linkWire(graph: CoreModelGraph, from: CoreModelNode, outIdx: Int, to: CoreModelNode, inIdx: Int, shiftDown: Toggle, toWidget: ClientGuiCard?, subCmds: MutableList<CoreHistory.Command>): ConnectionEdge {
            val edge = ConnectionEdge(from.id, outIdx, to.id, inIdx)
            graph.addConnection(edge)
            val oldMachineCount = if (shiftDown == Toggle.ON) to.machineCount else null
            var newMachineCount: Double? = null
            if (shiftDown == Toggle.ON) {
                val matchedCount = CoreSolverBalance.calculateConsumerMatchCount(graph, from, outIdx, to, inIdx)
                newMachineCount = matchedCount
                to.machineCount = matchedCount
                toWidget?.invalidateCache()
            }
            subCmds.add(CoreHistory.ConnectWire(edge, if (shiftDown == Toggle.ON) to.id else null, oldMachineCount, newMachineCount))
            return edge
        }

        fun spawnAndConnectRecipe(srcNode: CoreModelNode, srcPortIdx: Int, srcOut: CoreModelRecipe.Stack, templateNode: CoreModelNode, targetPosX: Double, curMaxY: Double, box: CoreModelBox, boxNodes: MutableList<CoreModelNode>, graph: CoreModelGraph, shiftDown: Toggle, subCmds: MutableList<CoreHistory.Command>, createdNodes: MutableList<CoreModelNode>, createdEdges: MutableList<ConnectionEdge>): Int {
            val recipe = ClientSearch.findRecipeForInput(templateNode, srcOut.id)?.recipe ?: return 0
            val newNode = Viewer.getActiveAdapter().convertToNode(recipe) ?: return 0
            // Same machine settings as the template.
            templateNode.machineIcon?.let { newNode.machineIcon = it }
            newNode.setMultiblock(if (templateNode.isMultiblock) Build.MULTIBLOCK else Build.SINGLEBLOCK)
            newNode.targetTier = templateNode.targetTier
            newNode.steamMode = templateNode.steamMode
            newNode.overclockMode = templateNode.overclockMode
            newNode.parallel = templateNode.parallel
            newNode.addons.clear()
            for (addon in templateNode.addons) { newNode.addons.add(addon.copy()) }
            newNode.properties.copyFrom(templateNode.properties)
            newNode.properties.set(CoreModelProps.SHARED_GROUP, "")
            newNode.posX = targetPosX
            newNode.posY = curMaxY
            graph.addNode(newNode)
            box.addNode(newNode.id)
            boxNodes.add(newNode)
            createdNodes.add(newNode)
            for (inIdx in newNode.inputs.indices) {
                if (Connection.matchesIngredient(srcOut, newNode.inputs[inIdx])) {
                    createdEdges.add(linkWire(graph, srcNode, srcPortIdx, newNode, inIdx, shiftDown, null, subCmds))
                    return 1
                }
            }
            return 0
        }

        fun handleBundleConnectToNode(targetWidget: ClientGuiCard, ports: Set<PortRef>, screen: ClientGuiScreen) {
            val graph = screen.graph
            if (ports.isEmpty()) return
            val tn = targetWidget.node
            val subCmds = ArrayList<CoreHistory.Command>()
            var connectedCount = 0
            val shiftDown = if (Screen.hasShiftDown()) Toggle.ON else Toggle.OFF
            for (pref in ports) {
                val srcNode = graph.findNodeById(pref.nodeId)
                if (srcNode == null || srcNode.id == tn.id) continue
                val side = pref.side
                val idx = pref.portIndex
                val srcStacks = if (side == Side.INPUT) srcNode.inputs else srcNode.outputs
                if (idx >= srcStacks.size) continue
                if (tn.isJunction) {
                    // A junction takes the slot's ingredient.
                    tn.bindJunctionIngredient(srcStacks[idx])
                    val edge = if (side == Side.INPUT) ConnectionEdge(tn.id, 0, srcNode.id, idx) else ConnectionEdge(srcNode.id, idx, tn.id, 0)
                    if (!Connection.isAlreadyConnected(graph, edge.fromNodeId, edge.outputIndex, edge.toNodeId, edge.inputIndex)) {
                        graph.addConnection(edge)
                        subCmds.add(CoreHistory.ConnectWire(edge))
                        connectedCount++
                    }
                }
                else { connectedCount += linkFirstMatch(graph, screen, srcNode, idx, side, tn, targetWidget, shiftDown, subCmds) }
            }
            if (subCmds.isNotEmpty()) {
                screen.recordCommand(CoreHistory.Compound(subCmds, "Batch connect " + connectedCount + " wires to " + tn.name))
                screen.markSummaryDirty()
                targetWidget.invalidateCache()
                for (nw in screen.nodeWidgets) { nw.invalidateCache() }
                ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.bundle_node_connected", connectedCount, tn.name))
                playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f)
            }
        }
    }

    /** Dropping a wire dragged from one slot. */
    object Single {
        /** Wires to the slot the wire snapped to, else into the Box under the mouse, else opens recipe search when let go off every card. */
        fun handleSingleWireDrop(wire: Interaction, canvasMouseX: Double, canvasMouseY: Double, screen: ClientGuiScreen, graph: CoreModelGraph, quickAddMarkerHandler: ClientGuiCanvas.QuickAdd) {
            val start = wire.wireStartNode!!
            val target = wire.target(canvasMouseX, canvasMouseY)
            if (target != null) { connectWire(start, wire.wireStartPortIdx, wire.wireStartSide, target.card, target.index, graph, screen) }
            else if (!tryDropWireOnBox(start, wire.wireStartPortIdx, wire.wireStartSide, canvasMouseX, canvasMouseY, graph, screen) && screen.dialogManager.searchDialog != null && screen.nodeWidgets.none { it.isPointInside(canvasMouseX, canvasMouseY) }) { handleContextualWireDrag(start, wire.wireStartPortIdx, wire.wireStartSide, canvasMouseX, canvasMouseY, screen, quickAddMarkerHandler) }
            screen.selectionModel.clearPorts()
        }

        /**
         * Wires the dragged slot to a slot on another card. With Shift the other card's machine count is set to
         * match: as consumer when the drag started on an output, as producer when it started on an input.
         */
        fun connectWire(startWidget: ClientGuiCard, startIdx: Int, startSide: Side, targetWidget: ClientGuiCard, targetIdx: Int, graph: CoreModelGraph, screen: ClientGuiScreen) {
            if (startIdx < 0 || targetIdx < 0) return
            val fromNode = if (startSide == Side.INPUT) targetWidget.node else startWidget.node
            val toNode = if (startSide == Side.INPUT) startWidget.node else targetWidget.node
            val outIdx = if (startSide == Side.INPUT) targetIdx else startIdx
            val inIdx = if (startSide == Side.INPUT) startIdx else targetIdx
            bindJunctionStacks(fromNode, toNode, outIdx, inIdx)
            alignAlternativeFluids(fromNode, toNode, outIdx, inIdx, targetWidget, startWidget)
            val newEdge = ConnectionEdge(fromNode.id, outIdx, toNode.id, inIdx)
            graph.addConnection(newEdge)
            val shiftDown = ClientGui.Safety.isShiftDown
            val adjusted = targetWidget.node
            val oldMachineCount = if (shiftDown) adjusted.machineCount else null
            var newMachineCount: Double? = null
            if (shiftDown && outIdx < fromNode.outputs.size && inIdx < toNode.inputs.size) {
                val matchedCount = if (startSide == Side.INPUT) CoreSolverBalance.calculateProducerMatchCount(graph, fromNode, outIdx, toNode, inIdx) else CoreSolverBalance.calculateConsumerMatchCount(graph, fromNode, outIdx, toNode, inIdx)
                newMachineCount = matchedCount
                adjusted.machineCount = matchedCount
                targetWidget.invalidateCache()
                ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.shift_connect_matched", adjusted.name, ClientGuiEditors.Count.formatCount(matchedCount)))
                playSound(SoundEvents.PLAYER_LEVELUP, 1.2f)
            }
            else { playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f) }
            screen.recordCommand(CoreHistory.ConnectWire(newEdge, if (shiftDown) adjusted.id else null, oldMachineCount, newMachineCount))
            screen.markSummaryDirty()
            MinecraftForge.EVENT_BUS.post(Events.Graph.WireConnected(graph, newEdge, if (shiftDown) Toggle.ON else Toggle.OFF))
        }

        fun bindJunctionStacks(fromNode: CoreModelNode, toNode: CoreModelNode, outIdx: Int, inIdx: Int) {
            if (fromNode.isJunction && inIdx >= 0 && inIdx < toNode.inputs.size) { fromNode.bindJunctionIngredient(toNode.inputs[inIdx]) }
            else if (toNode.isJunction && outIdx >= 0 && outIdx < fromNode.outputs.size) { toNode.bindJunctionIngredient(fromNode.outputs[outIdx]) }
        }

        fun alignAlternativeFluids(fromNode: CoreModelNode, toNode: CoreModelNode, outIdx: Int, inIdx: Int, w1: ClientGuiCard?, w2: ClientGuiCard?) {
            val outStack = stackAt(fromNode, Side.OUTPUT, outIdx) ?: return
            val inStack = stackAt(toNode, Side.INPUT, inIdx) ?: return
            // A dynamo that can run as a boiler accepts any boiling fluid.
            if (inStack.isFluid && CompatSteam.Recipes.isDynamoToBoilerConvertible(toNode)) { inStack.setAlternatives(CompatSteam.Recipes.getAllBoilingFluidInputs()) }
            if (Connection.matchesIngredient(outStack, inStack)) {
                if (inStack.isFluid && CompatSteam.Recipes.isDynamoToBoilerConvertible(toNode)) { CompatSteam.Recipes.updateBoilerFluidRecipe(toNode, inStack.id) }
                w1?.invalidateCache()
                w2?.invalidateCache()
            }
        }

        /** Dropped on nothing: opens recipe search for the slot, or with Ctrl the small junction / drain / void popup. */
        fun handleContextualWireDrag(wireStartNode: ClientGuiCard, wireStartPortIdx: Int, wireStartSide: Side, canvasMouseX: Double, canvasMouseY: Double, screen: ClientGuiScreen, quickAddMarkerHandler: ClientGuiCanvas.QuickAdd) {
            val srcNode = wireStartNode.node
            val shiftDown = if (ClientGui.Safety.isShiftDown) Toggle.ON else Toggle.OFF
            val stack = stackAt(srcNode, wireStartSide, wireStartPortIdx)
            if (ClientGui.Safety.isControlDown) { quickAddMarkerHandler.triggerContextualMarker(canvasMouseX, canvasMouseY, srcNode, wireStartPortIdx, wireStartSide, stack, shiftDown) }
            else { screen.dialogManager.searchDialog?.openForContextualWire(srcNode, wireStartPortIdx, wireStartSide, stack, canvasMouseX, canvasMouseY, shiftDown) }
        }

        /** Dropped inside a box: wires into it like a bundle. */
        fun tryDropWireOnBox(wireStartNode: ClientGuiCard, wireStartPortIdx: Int, wireStartSide: Side, canvasMouseX: Double, canvasMouseY: Double, graph: CoreModelGraph, screen: ClientGuiScreen): Boolean {
            if (wireStartPortIdx < 0) return false
            val targetBox = graph.boxes.lastOrNull { it.isPointInside(canvasMouseX, canvasMouseY) } ?: return false
            return Bundle.handleBundleConnectToBox(targetBox, setOf(PortRef(wireStartNode.node.id, wireStartSide, wireStartPortIdx)), screen)
        }
    }

    object Connection {
        /** Same ingredient, or a shared alternative; a matching alternative becomes the selected one. */
        fun matchesIngredient(out: CoreModelRecipe.Stack?, inp: CoreModelRecipe.Stack?): Boolean {
            if (out == null || inp == null) return false
            if (out.id == inp.id) return true
            if (out.id in inp.alternatives) {
                inp.selectAlternative(out.id)
                return true
            }
            if (inp.id in out.alternatives) {
                out.selectAlternative(inp.id)
                return true
            }
            for (alt in inp.alternatives) {
                if (alt in out.alternatives) {
                    inp.selectAlternative(alt)
                    out.selectAlternative(alt)
                    return true
                }
            }
            return false
        }

        /**
         * Whether a wire dropped from this output onto this input is made and kept: not wired yet, and the same ingredient
         * (or an alternative, both stress, or any boiling fluid into a boiler-capable dynamo). A junction end is rebound to
         * the other end's ingredient when the wire is made, so an unwired junction takes anything. The glow while a wire is
         * held and the drop both use this.
         */
        fun canWire(graph: CoreModelGraph, from: CoreModelNode, outIdx: Int, to: CoreModelNode, inIdx: Int): Boolean {
            if (from === to || isAlreadyConnected(graph, from.id, outIdx, to.id, inIdx) || from.isPowerOutput(outIdx) || to.isPowerInput(inIdx)) return false
            val out = stackAt(from, Side.OUTPUT, outIdx)
            val inp = stackAt(to, Side.INPUT, inIdx)
            // The same order as Single.bindJunctionStacks: the output end rebinds first.
            if (from.isJunction && inp != null) return unwired(graph, from) || out == null || fits(out, inp, to)
            if (to.isJunction && out != null) return unwired(graph, to) || inp == null || fits(out, inp, to)
            return if (out == null || inp == null) from.isJunction && to.isJunction else fits(out, inp, to)
        }

        fun unwired(graph: CoreModelGraph, node: CoreModelNode) = graph.connections.none { it.fromNodeId == node.id || it.toNodeId == node.id }

        /** matchesIngredient without picking the alternative, plus stress and the boiler case. */
        fun fits(out: CoreModelRecipe.Stack, inp: CoreModelRecipe.Stack, to: CoreModelNode): Boolean {
            if (out.isFluid != inp.isFluid) return false
            if (out.id == inp.id || (out.isStressUnit && inp.isStressUnit) || out.id in inp.alternatives || inp.id in out.alternatives || inp.alternatives.any { it in out.alternatives }) return true
            return inp.isFluid && CompatSteam.Recipes.isDynamoToBoilerConvertible(to) && out.id in CompatSteam.Recipes.getAllBoilingFluidInputs()
        }

        fun isAlreadyConnected(graph: CoreModelGraph, fromNodeId: String, outIdx: Int, toNodeId: String, inIdx: Int) = graph.connections.any { it.fromNodeId == fromNodeId && it.outputIndex == outIdx && it.toNodeId == toNodeId && it.inputIndex == inIdx }
    }

    /** Mouse handling for slots and wires: starting and dropping drags, junctions, cutting, and priority. */
    class Interaction {
        var wireStartNode: ClientGuiCard? = null
        var wireStartPortIdx = -1
        var wireStartSide = Side.OUTPUT
        /** A slot that takes the wire in hand, and the cards they are on; worked out once when the drag starts. */
        data class Taker(val card: ClientGuiCard, val index: Int)
        val takers = ArrayList<Taker>()
        val takerCards = HashSet<ClientGuiCard>()
        var lastWireClickTime = 0L
        var lastClickedEdge: ConnectionEdge? = null
        val isDraggingWire get() = wireStartNode != null
        fun cancelWireDrag() { startWire(null, -1, Side.OUTPUT) }

        fun startWire(widget: ClientGuiCard?, portIdx: Int, side: Side) {
            wireStartNode = widget
            wireStartPortIdx = portIdx
            wireStartSide = side
            takers.clear()
            takerCards.clear()
        }

        /** The side the wire in hand plugs into. */
        fun targetSide() = if (wireStartSide == Side.INPUT) Side.OUTPUT else Side.INPUT

        /** Every visible slot on another card that a single wire from the start slot could go to (bundles drop their own way). */
        fun findTakers(screen: ClientGuiScreen) {
            val graph = screen.graph
            if (screen.selectionModel.selectedPorts.size > 1) return
            val start = wireStartNode!!.node
            for (w in screen.nodeWidgets) {
                if (w === wireStartNode) continue
                for (p in w.getLayoutBounds().ports(targetSide())) {
                    if (!(if (wireStartSide == Side.OUTPUT) Connection.canWire(graph, start, wireStartPortIdx, w.node, p.portIndex) else Connection.canWire(graph, w.node, p.portIndex, start, wireStartPortIdx))) continue
                    takers.add(Taker(w, p.portIndex))
                    takerCards.add(w)
                }
            }
        }

        /** The slot the wire goes to if let go here: the nearest taker tile within SNAP_RADIUS, else the nearest taker on the card under the mouse, else null. */
        fun target(canvasX: Double, canvasY: Double): Taker? {
            var best: Taker? = null
            var bestDist = Double.MAX_VALUE
            for (t in takers) {
                val tile = t.card.getLayoutBounds().findPort(targetSide(), t.index)?.slotBounds ?: continue
                val dist = Math.hypot(Math.max(0.0, Math.max(tile.x - canvasX, canvasX - tile.x - tile.width)), Math.max(0.0, Math.max(tile.y - canvasY, canvasY - tile.y - tile.height)))
                if ((dist <= SNAP_RADIUS || t.card.isPointInside(canvasX, canvasY)) && dist < bestDist) {
                    best = t
                    bestDist = dist
                }
            }
            return best
        }

        fun handlePortClick(widget: ClientGuiCard, canvasMouseX: Double, canvasMouseY: Double, button: Int, screen: ClientGuiScreen): Boolean {
            val outPortIdx = widget.getHoveredOutputPortIndex(canvasMouseX, canvasMouseY)
            if (outPortIdx >= 0) { return handleSlotClick(widget, outPortIdx, Side.OUTPUT, button, screen) }
            val inPortIdx = widget.getHoveredInputPortIndex(canvasMouseX, canvasMouseY)
            if (inPortIdx >= 0) { return handleSlotClick(widget, inPortIdx, Side.INPUT, button, screen) }
            return false
        }

        fun handleSlotClick(widget: ClientGuiCard, idx: Int, side: Side, button: Int, screen: ClientGuiScreen): Boolean {
            if (button == 1) {
                if (side == Side.INPUT && ClientGui.Safety.isShiftDown) {
                    // Shift+right-click on a loop input scales the loop to its steady state.
                    val graph = screen.graph
                    if (graph.getInputPortStats(widget.node, idx).recirculating == Toggle.ON || CoreSolver.loopOf(graph, widget.node) != null) { screen.actionHandler.scaleLoopToSteadyState(widget.node.id) }
                    return true
                }
                if (side == Side.OUTPUT && ClientGuiCard.isVoidToggleModifier) {
                    widget.toggleOutputPortVoid(idx)
                    return true
                }
                widget.handlePortRightClick(side, idx)
                return true
            }
            if (button != 0) return false
            val nodeId = widget.node.id
            if (ClientGui.Safety.isControlDown) {
                if (side == Side.INPUT) { screen.selectionModel.togglePort(nodeId, side, idx) }
                else { screen.dialogManager.openTargetOutputRateDialog(widget.node, idx) }
                return true
            }
            if (ClientGui.Safety.isShiftDown) {
                screen.selectionModel.selectPortRange(nodeId, side, idx)
                return true
            }
            // Steam slots take no wire: steam goes through the page's steam pool.
            if (widget.node.isPowerPort(side, idx)) return true
            if (!screen.selectionModel.isPortSelected(nodeId, side, idx) || screen.selectionModel.selectedPorts.size <= 1) {
                screen.selectionModel.clearPorts()
                screen.selectionModel.selectPort(nodeId, side, idx, Toggle.OFF)
            }
            startWire(widget, idx, side)
            findTakers(screen)
            return true
        }

        /** Left double-click on a wire inserts a junction; right-click cuts it. */
        fun handleWireClick(canvasMouseX: Double, canvasMouseY: Double, button: Int, screen: ClientGuiScreen): Boolean {
            val edge = screen.wireRenderer.findHoveredWire(canvasMouseX, canvasMouseY, 8.0) ?: return false
            val graph = screen.graph
            if (button == 0) {
                val fromNode = graph.findNodeById(edge.fromNodeId) ?: return false
                val toNode = graph.findNodeById(edge.toNodeId) ?: return false
                val now = System.currentTimeMillis()
                if (now - lastWireClickTime < 350 && edge == lastClickedEdge) {
                    insertJunctionNode(edge, fromNode, toNode, canvasMouseX, canvasMouseY, screen)
                    lastWireClickTime = 0
                    lastClickedEdge = null
                } else {
                    lastWireClickTime = now
                    lastClickedEdge = edge
                }
                return true
            }
            if (button == 1) {
                graph.removeConnection(edge)
                screen.recordCommand(CoreHistory.DisconnectWire(edge))
                screen.markSummaryDirty()
                ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.disconnect_wire"))
                playSound(SoundEvents.ITEM_BREAK, 1.2f)
                MinecraftForge.EVENT_BUS.post(Events.Graph.WireDisconnected(graph, edge))
                return true
            }
            return false
        }

        fun insertJunctionNode(clickedEdge: ConnectionEdge, fromNode: CoreModelNode, toNode: CoreModelNode, canvasMouseX: Double, canvasMouseY: Double, screen: ClientGuiScreen) {
            val graph = screen.graph
            val junction = CoreModelNode.createJunction(canvasMouseX - 16, canvasMouseY - 16)
            if (clickedEdge.outputIndex < fromNode.outputs.size) { junction.bindJunctionIngredient(fromNode.outputs[clickedEdge.outputIndex]) }
            graph.addNode(junction)
            graph.removeConnection(clickedEdge)
            graph.addConnection(fromNode.id, clickedEdge.outputIndex, junction.id, 0, clickedEdge.fixedFlowLimit, clickedEdge.priority)
            graph.addConnection(junction.id, 0, toNode.id, clickedEdge.inputIndex, clickedEdge.fixedFlowLimit, clickedEdge.priority)
            screen.rebuildWidgets()
            screen.markSummaryDirty()
            MinecraftForge.EVENT_BUS.post(Events.Graph.JunctionInserted(graph, clickedEdge, junction))
            clickSound()
        }

        /** Scrolling over a wire changes its priority (0 to 99). */
        fun handleWireScroll(canvasMouseX: Double, canvasMouseY: Double, delta: Double, screen: ClientGuiScreen): Boolean {
            val hoveredEdge = screen.wireRenderer.findHoveredWire(canvasMouseX, canvasMouseY, 8.0) ?: return false
            val currentPri = hoveredEdge.priority
            val newPri = clamp(currentPri + (if (delta > 0) 1 else -1), 0, 99)
            if (newPri != currentPri) {
                screen.graph.setConnectionPriority(hoveredEdge.fromNodeId, hoveredEdge.outputIndex, hoveredEdge.toNodeId, hoveredEdge.inputIndex, newPri)
                screen.markSummaryDirty()
                screen.wireRenderer.markDirty()
                ClientTutorial.onWirePriorityChanged(hoveredEdge, newPri)
                clickSound(Math.min(2.0, 1.0 + (newPri * 0.05)).toFloat())
                ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.priority_changed", newPri.toString()))
            }
            return true
        }

        fun handleWireReleased(mouseX: Double, mouseY: Double, button: Int, screen: ClientGuiScreen, quickAddMarkerHandler: ClientGuiCanvas.QuickAdd): Boolean {
            val start = wireStartNode
            if (start == null || button != 0) return false
            val canvasMouseX = screen.toCanvasX(mouseX)
            val canvasMouseY = screen.toCanvasY(mouseY)
            if (screen.selectionModel.hasSelectedPorts() && screen.selectionModel.isPortSelected(start.node.id, wireStartSide, wireStartPortIdx) && screen.selectionModel.selectedPorts.size > 1) { Bundle.handleBundleDrop(canvasMouseX, canvasMouseY, start, screen) }
            else { Single.handleSingleWireDrop(this, canvasMouseX, canvasMouseY, screen, screen.graph, quickAddMarkerHandler) }
            cancelWireDrag()
            return true
        }

        companion object {
            /** How near (board pixels) the mouse must come to a slot's middle for the wire to snap to it from off its card. */
            const val SNAP_RADIUS = 18.0
        }
    }
}
