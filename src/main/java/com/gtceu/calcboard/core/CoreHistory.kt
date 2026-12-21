package com.gtceu.calcboard.core
import com.gtceu.calcboard.core.CoreModelGraph.ConnectionEdge
import com.gtceu.calcboard.core.CoreModelNode.Anchoring
import com.gtceu.calcboard.core.CoreModelNode.Facing
import java.util.ArrayDeque
import java.util.Collections
import java.util.Deque
import java.util.IdentityHashMap
import net.minecraft.nbt.CompoundTag
import net.minecraft.resources.ResourceLocation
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

    fun undo(graph: CoreModelGraph): Command? = if (undoStack.isEmpty()) null else undoStack.pop().also { it.undo(graph); redoStack.push(it) }
    fun redo(graph: CoreModelGraph): Command? = if (redoStack.isEmpty()) null else redoStack.pop().also { it.redo(graph); undoStack.push(it) }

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
     * Deletes machines from a board, the same way for the in-game board and the web board.
     * The layers of a compound machine go together, and a module's sub-page goes with the module.
     */
    object Deleter {
        /** [command] is null when nothing was deleted. It is already applied, so only record it. */
        data class Result(val command: Command?, val removedNodes: List<CoreModelNode>)

        fun delete(graph: CoreModelGraph, nodeIds: Set<String>): Result {
            val allTargetNodeIds = HashSet(nodeIds)
            for (n in graph.nodes) {
                if (nodeIds.contains(n.id) && n.isCompoundNode) { graph.findCompoundSiblingNodes(n.compoundGroupId).mapTo(allTargetNodeIds) { it.id } }
            }
            val removedNodes = graph.nodes.filter { allTargetNodeIds.contains(it.id) }
            val removedEdges = graph.connections.filter { allTargetNodeIds.contains(it.fromNodeId) || allTargetNodeIds.contains(it.toNodeId) }
            for (n in removedNodes) {
                graph.removeNode(n.id)
            }
            removedEdges.forEach { graph.removeConnection(it) }
            return Result(if (removedNodes.isEmpty()) null else RemoveNodes(removedNodes, removedEdges, "Delete ${removedNodes.size} machines"), removedNodes)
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
    open class Placement<T>(items: List<T>, override val description: String, val placing: Placing, val add: (CoreModelGraph, T) -> Unit,
        val remove: (CoreModelGraph, T) -> Unit) : Command {
        val items: List<T> = ArrayList(items)
        open fun put(graph: CoreModelGraph) { items.forEach { add(graph, it) } }
        open fun take(graph: CoreModelGraph) { items.forEach { remove(graph, it) } }
        override fun undo(graph: CoreModelGraph) = if (placing == Placing.ADD) take(graph) else put(graph)
        override fun redo(graph: CoreModelGraph) = if (placing == Placing.ADD) put(graph) else take(graph)
    }

    /** Recipe nodes and their wires. */
    open class AddNodes constructor(nodes: List<CoreModelNode>, edges: List<ConnectionEdge>?, description: String,
        placing: Placing = Placing.ADD) : Placement<CoreModelNode>(nodes, description, placing, { g, n -> addMissing(g, n) }, { g, n -> g.removeNode(n) }) {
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

    /** Delete or cut. A deleted module card leaves its module in the Modules list. */
    class RemoveNodes(nodes: List<CoreModelNode>, edges: List<ConnectionEdge>?, description: String) : AddNodes(nodes, edges, description, Placing.REMOVE)

    /** Several commands as one step (Balance, auto-connect, Max Flow...). */
    class Compound(commands: List<Command>, override val description: String) : Command {
        val commands = ArrayList(commands)
        override fun undo(graph: CoreModelGraph) { commands.asReversed().forEach { it.undo(graph) } }
        override fun redo(graph: CoreModelGraph) { commands.forEach { it.redo(graph) } }
    }

    /** A new wire, optionally with the machine count Shift-drag balanced. */
    class ConnectWire constructor(val edge: ConnectionEdge, val scaledNodeId: String? = null, val oldMachineCount: Double? = null,
        val newMachineCount: Double? = null) : TwoWay {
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
    abstract class ModuleSwap(val moduleNode: CoreModelNode, innerNodes: List<CoreModelNode>, innerEdges: List<ConnectionEdge>,
        moduleEdges: List<ConnectionEdge>, capturedSubPage: CoreStoragePages.Page?) : Command {
        val innerNodes = ArrayList(innerNodes)
        val innerEdges = ArrayList(innerEdges)
        val moduleEdges = ArrayList(moduleEdges)
        val capturedSubPage: CoreStoragePages.Page? = capturedSubPage ?: CoreStorage.PageRegistry.resolvePage(moduleNode.subPageId)

        fun showInside(graph: CoreModelGraph) {
            graph.removeNode(moduleNode)
            moduleEdges.forEach { graph.removeConnection(it) }
            for (n in innerNodes) addMissing(graph, n)
            innerEdges.forEach { graph.addConnection(it) }
        }

        fun subPageId() = capturedSubPage?.id ?: moduleNode.subPageId
    }

    /** Unpack: copies of the module's machines take the card's place; the module itself stays in the Modules list. */
    class ExpandModule(moduleNode: CoreModelNode, expandedNodes: List<CoreModelNode>, restoredEdges: List<ConnectionEdge>,
        moduleEdges: List<ConnectionEdge>) : ModuleSwap(moduleNode, expandedNodes, restoredEdges, moduleEdges, null) {
        override fun undo(graph: CoreModelGraph) {
            innerNodes.forEach { graph.removeNode(it) }
            innerEdges.forEach { graph.removeConnection(it) }
            addMissing(graph, moduleNode)
            moduleEdges.forEach { graph.addConnection(it) }
        }

        override fun redo(graph: CoreModelGraph) { showInside(graph) }

        override val description get() = "Expand Module into ${innerNodes.size} components"
    }

    class GroupModule(groupedNodes: List<CoreModelNode>, moduleNode: CoreModelNode, originalEdges: List<ConnectionEdge>,
        rewires: List<ConnectionEdge>) : ModuleSwap(moduleNode, groupedNodes, originalEdges, rewires, null) {
        override fun undo(graph: CoreModelGraph) {
            showInside(graph)
            subPageId()?.let { CoreSolverModules.removeModuleSubPageSafely(it) }
        }

        override fun redo(graph: CoreModelGraph) {
            innerNodes.forEach { graph.removeNode(it) }
            addMissing(graph, moduleNode)
            moduleEdges.forEach { graph.addConnection(it) }
            CoreStorage.PageRegistry.restoreModuleSubPage(capturedSubPage)
        }

        override val description get() = "Group ${innerNodes.size} components into Module"
    }

    class FlipNodes(previousStates: Map<String, Facing>, newStates: Map<String, Facing>) : TwoWay {
        val previousStates = HashMap(previousStates)
        val newStates = HashMap(newStates)
        override val description get() = "Flip ${newStates.size} nodes horizontally"
        constructor(node: CoreModelNode, previousState: Facing, newState: Facing) : this(mapOf(node.id to previousState), mapOf(node.id to newState))
        override fun apply(graph: CoreModelGraph, replay: Replay) {
            replay.pick(previousStates, newStates).forEach { (id, facing) -> graph.findNodeById(id)?.facing = facing }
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
            fun machineCount(nodeId: String, oldVal: Double, newVal: Double) =
                ModifyProperty<Double>(nodeId, "machine count", oldVal, newVal) { _, n, v -> n.machineCount = v }
            fun targetTier(nodeId: String, oldVal: Voltage?, newVal: Voltage?) =
                ModifyProperty<Voltage>(nodeId, "target tier", oldVal, newVal) { _, n, v -> n.targetTier = v }
            fun overclockMode(nodeId: String, oldVal: Overclock?, newVal: Overclock?) =
                ModifyProperty<Overclock>(nodeId, "overclock mode", oldVal, newVal) { _, n, v -> n.overclockMode = v }
            fun parallel(nodeId: String, oldVal: Int, newVal: Int) = ModifyProperty<Int>(nodeId, "parallel", oldVal, newVal) { _, n, v -> n.parallel = v }
            /** Which module a card stands for, by its page's id. */
            fun moduleLink(nodeId: String, oldVal: String, newVal: String) = ModifyProperty<String>(nodeId, "module", oldVal, newVal) { _, n, v -> n.subPageId = v }
            fun customName(nodeId: String, oldVal: String?, newVal: String?) =
                ModifyProperty<String>(nodeId, "custom name", oldVal, newVal) { _, n, v -> n.name = v }

            /** Turning the anchor on takes it off every other node. */
            fun baseAnchor(nodeId: String, oldVal: Anchoring?,
                newVal: Anchoring?) = ModifyProperty<Anchoring>(nodeId, "base anchor", oldVal, newVal) { g, n, v ->
                if (v == Anchoring.FREE) { n.anchoring = Anchoring.FREE }
                else { for (other in g.nodes) other.anchoring = if (other.id == nodeId) Anchoring.ANCHOR else Anchoring.FREE }
            }
        }
    }

    /** Arrange, as one undo step: where every card was before and after, by node id. */
    class ArrangeBoard(val before: Map<String, DoubleArray>, val after: Map<String, DoubleArray>) : TwoWay {
        override fun apply(graph: CoreModelGraph, replay: Replay) {
            replay.pick(before, after).forEach { (id, p) -> graph.findNodeById(id)?.setPos(p[0], p[1]) }
        }
        override val description get() = "Arrange"
    }

    /** Moves nodes by {dx, dy}. */
    class MoveComponents(val deltas: Map<String, DoubleArray>) : TwoWay {
        override val description get() = "Move ${deltas.size} components"

        override fun apply(graph: CoreModelGraph, replay: Replay) {
            val s = replay.pick(-1.0, 1.0)
            deltas.forEach { (id, d) -> graph.findNodeById(id)?.let { it.setPos(it.posX + s * d[0], it.posY + s * d[1]) } }
        }
    }

    /** Picks an alternative ingredient on a slot. */
    class SelectAlternative(val nodeId: String, val slotIndex: Int, val side: Side, val oldAlternativeId: ResourceLocation?,
        val newAlternativeId: ResourceLocation?) : TwoWay {
        override val description get() = "Select alternative ingredient"

        override fun apply(graph: CoreModelGraph, replay: Replay) {
            val node = graph.findNodeById(nodeId) ?: return
            val list = node.slots(side)
            list.getOrNull(slotIndex)?.selectAlternative(replay.pick(oldAlternativeId, newAlternativeId))
        }
    }

    /** Swap Ore on a module card, its slots and outer wires, as one undo step. */
    class SwapModuleOre(val moduleId: String, val onPage: Command, val inputsBefore: List<CoreModelRecipe.Stack>,
        val outputsBefore: List<CoreModelRecipe.Stack>, val inputsAfter: List<CoreModelRecipe.Stack>, val outputsAfter: List<CoreModelRecipe.Stack>,
        val edgesBefore: List<ConnectionEdge>, val edgesAfter: List<ConnectionEdge>) : TwoWay {
        override val description get() = "Swap ore in module"

        override fun apply(graph: CoreModelGraph, replay: Replay) {
            val module = graph.findNodeById(moduleId) ?: return
            val page = CoreSolverModules.pageGraph(module) ?: return
            if (replay == Replay.REDO) { onPage.redo(page) }
            else { onPage.undo(page) }
            // The card's slots first in their old order, so the sync keeps it and the saved wires point at the right slots.
            module.clearInputs()
            module.clearOutputs()
            replay.pick(inputsBefore, inputsAfter).forEach { module.addInput(it.copy()) }
            replay.pick(outputsBefore, outputsAfter).forEach { module.addOutput(it.copy()) }
            CoreSolverModules.syncModulePortsFromSubGraph(module, page)
            graph.clearConnections()
            graph.addConnections(replay.pick(edgesBefore, edgesAfter))
            graph.invalidatePortStatsCache()
            CoreSolverModules.syncParentModule(module.dedicatedSubPage)
        }
    }

    /** A module kept at 1 a second, or no longer: its page's counts go one way ([inside]) and its cards' the other, so every card makes what it made. */
    class PerSecond(val pageId: String, val on: Toggle, val inside: List<Command>, val cards: Map<String, Pair<Double, Double>>) : TwoWay {
        override val description get() = if (on == Toggle.ON) "Module makes 1 per second" else "Module makes any rate"

        override fun apply(graph: CoreModelGraph, replay: Replay) {
            val page = CoreStorage.PageRegistry.resolvePage(pageId) ?: return
            page.perSecond = if (replay == Replay.REDO) on else on.other()
            for (step in inside) {
                if (replay == Replay.REDO) { step.redo(page.graph) }
                else { step.undo(page.graph) }
            }
            for ((_, card) in CoreSolverModules.users(pageId)) { cards[card.id]?.let { card.machineCount = replay.pick(it.first, it.second) } }
            page.graph.markSummaryDirty()
            CoreSolverModules.syncParentModule(page)
        }
    }

    /** A step done on a module's page from its card, whose slots then follow. */
    class InModule(val moduleId: String, val onPage: Command) : TwoWay {
        override val description get() = onPage.description

        override fun apply(graph: CoreModelGraph, replay: Replay) {
            val page = graph.findNodeById(moduleId)?.dedicatedSubPage ?: return
            if (replay == Replay.REDO) { onPage.redo(page.graph) }
            else { onPage.undo(page.graph) }
            page.graph.markSummaryDirty()
            CoreSolverModules.syncParentModule(page)
        }
    }

    /**
     * Any change to the machine, settings or recipe of some nodes, as one undo step: each node's saved data before and after,
     * put back on the node with the same id, which keeps its place on the board. With wires given, the wires touching those nodes are put back too.
     */
    class SetNodes(before: Map<String, CompoundTag>, after: Map<String, CompoundTag>, edgesBefore: List<ConnectionEdge>?, edgesAfter: List<ConnectionEdge>?,
        override val description: String) : TwoWay {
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
            fun save(nodes: Collection<CoreModelNode>): MutableMap<String, CompoundTag> =
                LinkedHashMap<String, CompoundTag>().also { saved -> nodes.forEach { save(saved, it) } }

            /** Adds the node, and a compound machine's other layers, unless they are saved already. */
            fun save(saved: MutableMap<String, CompoundTag>, node: CoreModelNode) {
                val layers =
                    if (node.isCompoundNode && node.parentGraph != null) node.parentGraph!!.findCompoundSiblingNodes(node.compoundGroupId)
                    else listOf(node)
                for (n in layers) saved.computeIfAbsent(n.id) { n.serializeNBT() }
            }

            /** The step from [before] to now. [edgesBefore] is every wire before, or null if wires did not change. */
            fun since(graph: CoreModelGraph, before: Map<String, CompoundTag>, edgesBefore: List<ConnectionEdge>?, description: String) = SetNodes(before,
                before.keys.mapNotNull { id -> graph.findNodeById(id)?.let { id to it.serializeNBT() } }.toMap(), edgesBefore,
                if (edgesBefore != null) graph.connections else null, description)

            fun touching(edges: List<ConnectionEdge>, ids: Set<String>) = edges.filter { ids.contains(it.fromNodeId) || ids.contains(it.toNodeId) }
        }
    }

    companion object {
        const val MAX_HISTORY = 100
        fun addMissing(graph: CoreModelGraph, node: CoreModelNode) { if (!graph.nodes.contains(node)) graph.addNode(node) }
    }
}
