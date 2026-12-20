package com.gtceu.calcboard.core
import com.gtceu.calcboard.core.CoreModelNode.Facing
import com.gtceu.calcboard.core.CoreModelNode.Anchoring
import com.gtceu.calcboard.core.CoreModelBox.BoxKind
import com.gtceu.calcboard.core.CoreModelTypes.Side
import java.util.ArrayDeque
import java.util.Collections
import java.util.Deque
import java.util.IdentityHashMap
import net.minecraft.resources.ResourceLocation
import com.gtceu.calcboard.core.CoreModelGraph.ConnectionEdge
import net.minecraft.nbt.CompoundTag
/** Manages the per-page Undo and Redo command history using a lightweight vector/delta model. */
class CoreHistory {
    val undoStack: Deque<Command> = ArrayDeque()
    val redoStack: Deque<Command> = ArrayDeque()

    fun record(command: Command?) {
        if (command == null) return
        undoStack.push(command)
        redoStack.clear()
        while (undoStack.size > MAX_HISTORY) undoStack.removeLast()
    }

    fun undo(graph: CoreModelGraph?): Command? = if (undoStack.isEmpty() || graph == null) null else undoStack.pop().also { it.undo(graph); redoStack.push(it) }
    fun redo(graph: CoreModelGraph?): Command? = if (redoStack.isEmpty() || graph == null) null else redoStack.pop().also { it.redo(graph); undoStack.push(it) }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }

    /** A reversible action on a board; the commands follow below. */
    interface Command {
        fun undo(graph: CoreModelGraph)
        fun redo(graph: CoreModelGraph)
        val description: String
    }

    /**
     * Deletes machines, notes and boxes from a board, the same way for the in-game board and the web board.
     * Grouped machines go together with their box, and a module's sub-page goes with the module.
     */
    object Deleter {
        /** [command] is null when nothing was deleted. It is already applied, so only record it. */
        @JvmRecord data class Result(val command: Command?, val removedNodes: List<CoreModelNode>)

        @JvmStatic fun delete(graph: CoreModelGraph, nodeIds: Set<String>, noteIds: Set<String>, boxIds: Set<String>): Result {
            val removedBoxes = ArrayList<CoreModelBox>()
            val allTargetNodeIds = HashSet(nodeIds)
            for (n in graph.nodes) {
                if (nodeIds.contains(n.id) && n.isCompoundNode) {
                    graph.findCompoundSiblingNodes(n.compoundGroupId).mapTo(allTargetNodeIds) { it.id }
                    val cBox = graph.findCompoundBox(n.compoundGroupId)
                    if (cBox != null && !boxIds.contains(cBox.id)) { removedBoxes.add(cBox) }
                }
            }
            for (box in graph.boxes) {
                if (!boxIds.contains(box.id)) continue
                if (!removedBoxes.contains(box)) removedBoxes.add(box)
                if (box.boxKind == BoxKind.COMPOUND) graph.findCompoundSiblingNodes(box.compoundGroupId).mapTo(allTargetNodeIds) { it.id }
            }
            val removedNodes = graph.nodes.filter { allTargetNodeIds.contains(it.id) }
            val removedEdges = graph.connections.filter { allTargetNodeIds.contains(it.fromNodeId) || allTargetNodeIds.contains(it.toNodeId) }
            val removedNotes = graph.stickyNotes.filter { noteIds.contains(it.id) }
            for (n in removedNodes) {
                graph.removeNode(n.id)
                if (n.isModule) { n.subPageId?.let { CoreSolverModules.removeModuleSubPageSafely(it) } }
            }
            removedEdges.forEach { graph.removeConnection(it) }
            removedNotes.forEach { graph.removeStickyNote(it) }
            removedBoxes.forEach { graph.removeBox(it) }
            val commands = buildList<Command> {
                if (removedNodes.isNotEmpty() || removedEdges.isNotEmpty()) add(RemoveNodes(removedNodes, removedEdges, "Delete nodes"))
                if (removedNotes.isNotEmpty()) add(RemoveNotes(removedNotes, "Delete notes"))
                if (removedBoxes.isNotEmpty()) add(RemoveBoxes(removedBoxes, "Delete frames"))
            }
            return Result(when (commands.size) { 0 -> null; 1 -> commands[0]; else -> Compound(commands, "Delete ${nodeIds.size + noteIds.size + boxIds.size} components") }, removedNodes)
        }
    }

    /** Which way a command is played. */
    enum class Replay { UNDO, REDO; fun <T> pick(old: T, new: T) = if (this == REDO) new else old }

    /** Whether a placement command put its items on the board or took them off. */
    enum class Placing { ADD, REMOVE }

    /** Undo and redo are the same step, run with the old or the new values. */
    interface TwoWay : Command {
        fun apply(graph: CoreModelGraph, replay: Replay)
        override fun undo(graph: CoreModelGraph) { apply(graph, Replay.UNDO) }
        override fun redo(graph: CoreModelGraph) { apply(graph, Replay.REDO) }
    }

    /** Puts things on the board, or for the Remove commands takes them off, with the opposite on undo. */
    open class Placement<T>(items: List<T>, override val description: String, val placing: Placing, val add: (CoreModelGraph, T) -> Unit, val remove: (CoreModelGraph, T) -> Unit) : Command {
        val items: List<T> = ArrayList(items)
        open fun put(graph: CoreModelGraph) { items.forEach { add(graph, it) } }
        open fun take(graph: CoreModelGraph) { items.forEach { remove(graph, it) } }
        override fun undo(graph: CoreModelGraph) = if (placing == Placing.ADD) take(graph) else put(graph)
        override fun redo(graph: CoreModelGraph) = if (placing == Placing.ADD) put(graph) else take(graph)
    }

    open class AddBoxes @JvmOverloads constructor(boxes: List<CoreModelBox>, description: String, placing: Placing = Placing.ADD) : Placement<CoreModelBox>(boxes, description, placing, { g, b -> g.addBox(b) }, { g, b -> g.removeBox(b) }) {
        constructor(box: CoreModelBox, description: String) : this(listOf(box), description)
    }

    class RemoveBoxes(boxes: List<CoreModelBox>, description: String) : AddBoxes(boxes, description, Placing.REMOVE)

    open class AddNotes @JvmOverloads constructor(notes: List<CoreModelBox.Note>, description: String, placing: Placing = Placing.ADD) : Placement<CoreModelBox.Note>(notes, description, placing, { g, n -> g.addStickyNote(n) }, { g, n -> g.removeStickyNote(n) }) {
        constructor(note: CoreModelBox.Note, description: String) : this(listOf(note), description)
    }

    class RemoveNotes(notes: List<CoreModelBox.Note>, description: String) : AddNotes(notes, description, Placing.REMOVE)

    /** Recipe nodes and their wires. */
    open class AddNodes @JvmOverloads constructor(nodes: List<CoreModelNode>, edges: List<ConnectionEdge>?, description: String, placing: Placing = Placing.ADD) : Placement<CoreModelNode>(nodes, description, placing, { g, n -> addMissing(g, n) }, { g, n -> g.removeNode(n) }) {
        val edges = ArrayList(edges.orEmpty())

        override fun put(graph: CoreModelGraph) {
            super.put(graph)
            edges.forEach { graph.addConnection(it) }
        }

        override fun take(graph: CoreModelGraph) {
            edges.forEach { graph.removeConnection(it) }
            super.take(graph)
        }
    }

    /** Delete or cut; a deleted module takes its sub-page with it. */
    class RemoveNodes(nodes: List<CoreModelNode>, edges: List<ConnectionEdge>?, description: String) : AddNodes(nodes, edges, description, Placing.REMOVE) {
        val capturedSubPages = nodes.filter { it.isModule }.mapNotNull { n -> n.subPageId?.let { CoreStorage.PageRegistry.resolvePage(it) } }

        override fun put(graph: CoreModelGraph) {
            super.put(graph)
            capturedSubPages.forEach { CoreStorage.PageRegistry.restoreModuleSubPage(it) }
        }

        override fun take(graph: CoreModelGraph) {
            super.take(graph)
            capturedSubPages.forEach { CoreStorage.getInstance().pageManager.removePage(it) }
        }
    }

    /** Several commands as one step (Balance, auto-connect, Max Flow...). */
    class Compound(commands: List<Command>, override val description: String) : Command {
        val commands = ArrayList(commands)
        override fun undo(graph: CoreModelGraph) { commands.asReversed().forEach { it.undo(graph) } }
        override fun redo(graph: CoreModelGraph) { commands.forEach { it.redo(graph) } }
    }

    /** A new wire, optionally with the machine count Shift-drag balanced. */
    class ConnectWire @JvmOverloads constructor(val edge: ConnectionEdge, val scaledNodeId: String? = null, val oldMachineCount: Double? = null, val newMachineCount: Double? = null) : TwoWay {
        override val description get() = "Connect wire"

        override fun apply(graph: CoreModelGraph, replay: Replay) {
            if (replay == Replay.REDO) { graph.addConnection(edge) }
            else { graph.removeConnection(edge) }
            val count = replay.pick(oldMachineCount, newMachineCount)
            if (scaledNodeId != null && count != null) graph.findNodeById(scaledNodeId)?.machineCount = count
        }
    }

    class DisconnectWire(val edge: ConnectionEdge) : Command {
        override fun undo(graph: CoreModelGraph) { graph.addConnection(edge) }
        override fun redo(graph: CoreModelGraph) { graph.removeConnection(edge) }
        override val description get() = "Disconnect wire"
    }

    /** Grouping into a module and unpacking it: the card on one side, its contents on the other. */
    abstract class ModuleSwap(val moduleNode: CoreModelNode, innerNodes: List<CoreModelNode>, innerEdges: List<ConnectionEdge>, moduleEdges: List<ConnectionEdge>, boxes: List<CoreModelBox>, notes: List<CoreModelBox.Note>, capturedSubPage: CoreStoragePages.Page?) : Command {
        val innerNodes = ArrayList(innerNodes)
        val innerEdges = ArrayList(innerEdges)
        val moduleEdges = ArrayList(moduleEdges)
        val boxes = ArrayList(boxes)
        val notes = ArrayList(notes)
        val capturedSubPage: CoreStoragePages.Page? = if (capturedSubPage != null || moduleNode.subPageId == null) capturedSubPage else CoreStorage.PageRegistry.resolvePage(moduleNode.subPageId)

        fun showInside(graph: CoreModelGraph) {
            graph.removeNode(moduleNode)
            moduleEdges.forEach { graph.removeConnection(it) }
            for (n in innerNodes) addMissing(graph, n)
            innerEdges.forEach { graph.addConnection(it) }
            boxes.forEach { graph.addBox(it) }
            notes.forEach { graph.addStickyNote(it) }
        }

        fun subPageId() = capturedSubPage?.id ?: moduleNode.subPageId
    }

    class ExpandModule(moduleNode: CoreModelNode, expandedNodes: List<CoreModelNode>, restoredEdges: List<ConnectionEdge>, moduleEdges: List<ConnectionEdge>, expandedBoxes: List<CoreModelBox>, expandedNotes: List<CoreModelBox.Note>, capturedSubPage: CoreStoragePages.Page?) : ModuleSwap(moduleNode, expandedNodes, restoredEdges, moduleEdges, expandedBoxes, expandedNotes, capturedSubPage) {
        override fun undo(graph: CoreModelGraph) {
            innerNodes.forEach { graph.removeNode(it) }
            innerEdges.forEach { graph.removeConnection(it) }
            boxes.forEach { graph.removeBox(it) }
            notes.forEach { graph.removeStickyNote(it) }
            addMissing(graph, moduleNode)
            moduleEdges.forEach { graph.addConnection(it) }
            CoreStorage.PageRegistry.restoreModuleSubPage(capturedSubPage)
        }

        override fun redo(graph: CoreModelGraph) {
            showInside(graph)
            subPageId()?.let { CoreStorage.PageRegistry.removeModuleSubPage(it) }
        }

        override val description get() = "Expand Module into ${innerNodes.size} components"
    }

    class GroupModule(groupedNodes: List<CoreModelNode>, moduleNode: CoreModelNode, originalEdges: List<ConnectionEdge>, rewires: List<ConnectionEdge>) : ModuleSwap(moduleNode, groupedNodes, originalEdges, rewires, moduleNode.subGraph?.boxes ?: listOf(), moduleNode.subGraph?.stickyNotes ?: listOf(), null) {
        override fun undo(graph: CoreModelGraph) {
            showInside(graph)
            subPageId()?.let { CoreSolverModules.removeModuleSubPageSafely(it) }
        }

        override fun redo(graph: CoreModelGraph) {
            innerNodes.forEach { graph.removeNode(it) }
            addMissing(graph, moduleNode)
            moduleEdges.forEach { graph.addConnection(it) }
            boxes.forEach { graph.removeBox(it) }
            notes.forEach { graph.removeStickyNote(it) }
            CoreStorage.PageRegistry.restoreModuleSubPage(capturedSubPage)
        }

        override val description get() = "Group ${innerNodes.size} components into Module"
    }

    class FlipNodes(previousStates: Map<String, Facing>, newStates: Map<String, Facing>) : TwoWay {
        val previousStates = HashMap(previousStates)
        val newStates = HashMap(newStates)
        override val description get() = "Flip ${newStates.size} nodes horizontally"
        constructor(node: CoreModelNode, previousState: Facing, newState: Facing) : this(mapOf(node.id to previousState), mapOf(node.id to newState))
        override fun apply(graph: CoreModelGraph, replay: Replay) { replay.pick(previousStates, newStates).forEach { (id, facing) -> graph.findNodeById(id)?.facing = facing } }
    }

    /** Title and colour of a box. */
    class ModifyBox(val boxId: String, val oldTitle: String, val newTitle: String, val oldColor: Int, val newColor: Int) : TwoWay {
        override val description get() = "Modify Frame Properties"

        override fun apply(graph: CoreModelGraph, replay: Replay) {
            val box = graph.findBoxById(boxId) ?: return
            box.setTitle(replay.pick(oldTitle, newTitle))
            box.color = replay.pick(oldColor, newColor)
        }
    }

    class ModifyNote(val noteId: String, val oldTitle: String, val newTitle: String, val oldContent: String, val newContent: String, val oldColor: Int, val newColor: Int) : TwoWay {
        override val description get() = "Modify Note Properties"

        override fun apply(graph: CoreModelGraph, replay: Replay) {
            val note = graph.findStickyNoteById(noteId) ?: return
            note.setTitle(replay.pick(oldTitle, newTitle))
            note.setContent(replay.pick(oldContent, newContent))
            note.color = replay.pick(oldColor, newColor)
        }
    }

    /** One setting of a node: count, tier, overclock, parallel, name or Balance anchor. */
    class ModifyProperty<T>(val nodeId: String, val label: String, val oldValue: T?, val newValue: T?, val setter: Setter<T>) : TwoWay {
        fun interface Setter<T> { fun set(graph: CoreModelGraph, node: CoreModelNode, value: T) }
        override val description get() = "Modify $label"

        override fun apply(graph: CoreModelGraph, replay: Replay) {
            val v = replay.pick(oldValue, newValue)
            val node = graph.findNodeById(nodeId)
            if (node == null || v == null) return
            setter.set(graph, node, v)
            if (node.isCompoundNode) graph.syncCompoundParameters(node)
            if (graph.isShared(node)) graph.syncSharedHardware(node)
        }

        companion object {
            @JvmStatic fun machineCount(nodeId: String, oldVal: Double, newVal: Double) = ModifyProperty<Double>(nodeId, "machine count", oldVal, newVal) { _, n, v -> n.machineCount = v }
            @JvmStatic fun targetTier(nodeId: String, oldVal: CoreModelTypes.Voltage?, newVal: CoreModelTypes.Voltage?) = ModifyProperty<CoreModelTypes.Voltage>(nodeId, "target tier", oldVal, newVal) { _, n, v -> n.targetTier = v }
            @JvmStatic fun overclockMode(nodeId: String, oldVal: CoreModelTypes.Overclock?, newVal: CoreModelTypes.Overclock?) = ModifyProperty<CoreModelTypes.Overclock>(nodeId, "overclock mode", oldVal, newVal) { _, n, v -> n.overclockMode = v }
            @JvmStatic fun parallel(nodeId: String, oldVal: Int, newVal: Int) = ModifyProperty<Int>(nodeId, "parallel", oldVal, newVal) { _, n, v -> n.parallel = v }
            @JvmStatic fun customName(nodeId: String, oldVal: String?, newVal: String?) = ModifyProperty<String>(nodeId, "custom name", oldVal, newVal) { _, n, v -> n.setName(v) }

            /** Turning the anchor on takes it off every other node. */
            @JvmStatic fun baseAnchor(nodeId: String, oldVal: Anchoring?, newVal: Anchoring?) = ModifyProperty<Anchoring>(nodeId, "base anchor", oldVal, newVal) { g, n, v ->
                if (v == Anchoring.FREE) { n.anchoring = Anchoring.FREE }
                else { for (other in g.nodes) other.anchoring = if (other.id == nodeId) Anchoring.ANCHOR else Anchoring.FREE }
            }
        }
    }

    /** Arrange, as one undo step: every position and box size before and after. */
    class ArrangeBoard(val before: CoreLayout.Positions, val after: CoreLayout.Positions) : TwoWay {
        override fun apply(graph: CoreModelGraph, replay: Replay) { replay.pick(before, after).restore(graph) }
        override val description get() = "Arrange"
    }

    /** Moves nodes, notes and Boxes by {dx, dy}. */
    class MoveComponents @JvmOverloads constructor(nodeDeltas: Map<String, DoubleArray>?, noteDeltas: Map<String, DoubleArray>? = null, boxDeltas: Map<String, DoubleArray>? = null) : TwoWay {
        val nodeDeltas = HashMap(nodeDeltas.orEmpty())
        val noteDeltas = HashMap(noteDeltas.orEmpty())
        val boxDeltas = HashMap(boxDeltas.orEmpty())
        override val description get() = "Move ${nodeDeltas.size + noteDeltas.size + boxDeltas.size} components"

        override fun apply(graph: CoreModelGraph, replay: Replay) {
            val s = replay.pick(-1.0, 1.0)
            nodeDeltas.forEach { (id, d) ->
                val node = graph.findNodeById(id) ?: return@forEach
                node.posX += s * d[0]
                node.posY += s * d[1]
            }
            noteDeltas.forEach { (id, d) -> graph.findStickyNoteById(id)?.moveBy(s * d[0], s * d[1]) }
            boxDeltas.forEach { (id, d) -> graph.findBoxById(id)?.moveBy(s * d[0], s * d[1]) }
        }
    }

    class ResizeBox(val boxId: String, val oldX: Double, val oldY: Double, val oldW: Double, val oldH: Double, val newX: Double, val newY: Double, val newW: Double, val newH: Double, override val description: String) : TwoWay {
        override fun apply(graph: CoreModelGraph, replay: Replay) {
            val box = graph.findBoxById(boxId) ?: return
            box.posX = replay.pick(oldX, newX)
            box.posY = replay.pick(oldY, newY)
            box.setWidth(replay.pick(oldW, newW))
            box.setHeight(replay.pick(oldH, newH))
        }
    }

    class ResizeNote(val noteId: String, val oldW: Double, val oldH: Double, val newW: Double, val newH: Double, override val description: String) : TwoWay {
        override fun apply(graph: CoreModelGraph, replay: Replay) {
            val note = graph.findStickyNoteById(noteId) ?: return
            note.setWidth(replay.pick(oldW, newW))
            note.setHeight(replay.pick(oldH, newH))
        }
    }

    /** Picks an alternative ingredient on a slot. */
    class SelectAlternative(val nodeId: String, val slotIndex: Int, val side: Side, val oldAlternativeId: ResourceLocation?, val newAlternativeId: ResourceLocation?) : TwoWay {
        override val description get() = "Select alternative ingredient"

        override fun apply(graph: CoreModelGraph, replay: Replay) {
            val node = graph.findNodeById(nodeId) ?: return
            val list = if (side == Side.INPUT) node.inputs else node.outputs
            list.getOrNull(slotIndex)?.selectAlternative(replay.pick(oldAlternativeId, newAlternativeId))
        }
    }

    /** Swap Ore on a module card, its slots and outer wires, as one undo step. */
    class SwapModuleOre(val moduleId: String, val onPage: Command, val inputsBefore: List<CoreModelRecipe.Stack>, val outputsBefore: List<CoreModelRecipe.Stack>, val inputsAfter: List<CoreModelRecipe.Stack>, val outputsAfter: List<CoreModelRecipe.Stack>, val edgesBefore: List<ConnectionEdge>, val edgesAfter: List<ConnectionEdge>) : TwoWay {
        override val description get() = "Swap ore in module"

        override fun apply(graph: CoreModelGraph, replay: Replay) {
            val module = graph.findNodeById(moduleId) ?: return
            val page = CoreSolverModules.pageGraph(module) ?: return
            if (replay == Replay.REDO) { onPage.redo(page) }
            else { onPage.undo(page) }
            // The card's slots first in their old order, so the sync keeps it and the saved wires point at the right slots.
            module.inputs.clear()
            module.outputs.clear()
            replay.pick(inputsBefore, inputsAfter).mapTo(module.inputs) { it.copy() }
            replay.pick(outputsBefore, outputsAfter).mapTo(module.outputs) { it.copy() }
            CoreSolverModules.syncModulePortsFromSubGraph(module, page)
            graph.clearConnections()
            graph.addConnections(replay.pick(edgesBefore, edgesAfter))
            graph.invalidatePortStatsCache()
        }
    }

    /**
     * Any change to the machine, settings or recipe of some nodes, as one undo step: each node's saved data before and after,
     * put back on the node with the same id, which keeps its place on the board. With wires given, the wires touching those nodes are put back too.
     */
    class SetNodes(before: Map<String, CompoundTag>, after: Map<String, CompoundTag>, edgesBefore: List<ConnectionEdge>?, edgesAfter: List<ConnectionEdge>?, override val description: String) : TwoWay {
        val before = LinkedHashMap(before)
        val after = LinkedHashMap(after)
        val edgesBefore = edgesBefore?.let { touching(it, this.before.keys) }
        val edgesAfter = edgesAfter?.let { touching(it, this.before.keys) }

        override fun apply(graph: CoreModelGraph, replay: Replay) {
            for (tag in replay.pick(before, after).values) {
                val node = graph.findNodeById(tag.getString("id")) ?: continue
                val saved = CoreModelNode.deserializeNBT(tag) ?: continue
                val x = node.posX
                val y = node.posY
                node.copyFieldsFrom(saved, Collections.newSetFromMap(IdentityHashMap<CoreModelGraph, Boolean>()), 0)
                node.setPos(x, y)
            }
            replay.pick(edgesBefore, edgesAfter)?.let { edges ->
                graph.removeConnectionIf { e -> before.containsKey(e.fromNodeId) || before.containsKey(e.toNodeId) }
                graph.addConnections(edges)
            }
            graph.invalidatePortStatsCache()
        }

        companion object {
            /** The nodes' data as it is now, a compound machine's other layers included. */
            @JvmStatic fun save(nodes: Collection<CoreModelNode>): MutableMap<String, CompoundTag> = LinkedHashMap<String, CompoundTag>().also { saved -> nodes.forEach { save(saved, it) } }

            /** Adds the node, and a compound machine's other layers, unless they are saved already. */
            @JvmStatic fun save(saved: MutableMap<String, CompoundTag>, node: CoreModelNode) {
                val layers = if (node.isCompoundNode && node.parentGraph != null) node.parentGraph!!.findCompoundSiblingNodes(node.compoundGroupId) else listOf(node)
                for (n in layers) saved.computeIfAbsent(n.id) { n.serializeNBT() }
            }

            /** The step from [before] to now. [edgesBefore] is every wire before, or null if wires did not change. */
            @JvmStatic fun since(graph: CoreModelGraph, before: Map<String, CompoundTag>, edgesBefore: List<ConnectionEdge>?, description: String) = SetNodes(before, before.keys.mapNotNull { id -> graph.findNodeById(id)?.let { id to it.serializeNBT() } }.toMap(), edgesBefore, if (edgesBefore != null) graph.connections else null, description)

            fun touching(edges: List<ConnectionEdge>, ids: Set<String>) = edges.filter { ids.contains(it.fromNodeId) || ids.contains(it.toNodeId) }
        }
    }

    companion object {
        const val MAX_HISTORY = 100
        fun addMissing(graph: CoreModelGraph, node: CoreModelNode) { if (!graph.nodes.contains(node)) graph.addNode(node) }
    }
}
