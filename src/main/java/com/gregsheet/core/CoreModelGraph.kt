package com.gregsheet.core
import com.gregsheet.core.CoreSolverBalance.Round
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.atomic.AtomicReference
import java.util.function.Predicate
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import net.minecraft.nbt.*
/** One slot of a machine. [PortKey] is the same slot by the machine's id, for what outlives the machine object (undo, selection) or looks it up. */
data class Port(val node: CoreModelNode, val side: Side, val index: Int) {
    val stack get() = node.slots(side).getOrNull(index)
}

data class PortKey(val nodeId: String, val side: Side, val portIndex: Int)

/** One board: nodes, wires and their saving. The maths is in CoreSolver and CoreSolverModules. */
class CoreModelGraph {
    val nodeList = ArrayList<CoreModelNode>()
    val edgeList = ArrayList<ConnectionEdge>()
    val nodeMap = HashMap<String, CoreModelNode>()
    val portStatsCache = HashMap<PortKey, CoreSolver.PortFlowStats>()
    val currentSnapshot = AtomicReference(Snapshot.EMPTY)
    var cachedSummary: CoreSolverSummary.Balance? = null

    fun captureSnapshot() =
        Snapshot(nodeList.associateTo(HashMap()) { it.id to it.role.captureSnapshot(this) }, System.currentTimeMillis()).also { currentSnapshot.set(it) }

    fun getNodeSnapshot(nodeId: String): CoreModelRoles.CalcSnapshot {
        val snap = currentSnapshot.get()
        return (if (snap === Snapshot.EMPTY && nodeList.isNotEmpty()) captureSnapshot() else snap).getNodeSnapshot(nodeId)
    }


    fun invalidatePortStatsCache() {
        portStatsCache.clear()
        markSummaryDirty()
        for (n in nodeList) { n.role.markDirty() }
    }

    /** The board's worked-out flows; cleared with every change. */
    var flow: CoreSolver.Flow? = null

    /** The machine types on this page, for the list on its module cards ([CoreSolverModules.inside]); null until worked out and after a change. */
    var machineTypes: List<CoreSolverModules.Inside>? = null
    /** What the left panel shows of this page ([CoreSolverModules.sample]); null until asked for and after a change. */
    var moduleSample: CoreModelNode? = null

    fun markSummaryDirty() {
        cachedSummary = null
        machineTypes = null
        moduleSample = null
        flow = null
    }

    /** A wire. A plain class, not a record, because the constructor tidies its numbers; equals, hashCode and toString are a record's. */
    class ConnectionEdge constructor(fromNodeId: String, outputIndex: Int, toNodeId: String, inputIndex: Int, fixedFlowLimit: Double = 0.0, priority: Int = 0,
        weight: Double = 1.0) {
        @get:JvmName("fromNodeId") val fromNodeId = fromNodeId
        @get:JvmName("outputIndex") val outputIndex = outputIndex
        @get:JvmName("toNodeId") val toNodeId = toNodeId
        @get:JvmName("inputIndex") val inputIndex = inputIndex
        @get:JvmName("fixedFlowLimit") val fixedFlowLimit = if (fixedFlowLimit.isFinite()) max(0.0, fixedFlowLimit) else 0.0
        @get:JvmName("priority") val priority = clamp(priority, 0, 99)
        @get:JvmName("weight") val weight = sanitizeWeight(weight)
        fun hasFixedLimit() = fixedFlowLimit > EPS
        override fun equals(other: Any?) = other is ConnectionEdge && fromNodeId == other.fromNodeId && outputIndex == other.outputIndex
            && toNodeId == other.toNodeId && inputIndex == other.inputIndex && fixedFlowLimit.compareTo(other.fixedFlowLimit) == 0 && priority == other.priority
            && weight.compareTo(other.weight) == 0
        override fun hashCode() = (((((fromNodeId.hashCode() * 31 + outputIndex) * 31 + toNodeId.hashCode()) * 31 + inputIndex) * 31 + fixedFlowLimit.hashCode()) * 31 + priority) * 31 + weight.hashCode()
        override fun toString() = "ConnectionEdge[fromNodeId=$fromNodeId, outputIndex=$outputIndex, toNodeId=$toNodeId, inputIndex=$inputIndex, fixedFlowLimit=$fixedFlowLimit, priority=$priority, weight=$weight]"

        fun serializeNBT(): CompoundTag {
            val tag = CompoundTag()
            tag.putString("fromNode", fromNodeId)
            tag.putInt("outIdx", outputIndex)
            tag.putString("toNode", toNodeId)
            tag.putInt("inIdx", inputIndex)
            if (hasFixedLimit()) { tag.putDouble("fixedLimit", fixedFlowLimit) }
            if (priority != 0) { tag.putInt("priority", priority) }
            if (abs(weight - 1.0) > EPS) { tag.putDouble("weight", weight) }
            return tag
        }

        companion object {
            /** The wire between a slot and the slot of another card. */
            fun at(side: Side, nodeId: String, port: Int, otherId: String, otherPort: Int = 0) =
                if (side == Side.INPUT) ConnectionEdge(otherId, otherPort, nodeId, port)
                else ConnectionEdge(nodeId, port, otherId, otherPort)
            fun sanitizeWeight(w: Double) = if (w.isFinite() && w >= 0.0) w else 1.0

            fun deserializeNBT(tag: CompoundTag): ConnectionEdge {
                // A missing key reads as 0; a negative weight loads as 0, not as the default 1.
                val weight = if (tag.contains("weight")) max(0.0, tag.getDouble("weight")) else 1.0
                return ConnectionEdge(tag.getString("fromNode"), tag.getInt("outIdx"), tag.getString("toNode"), tag.getInt("inIdx"),
                    tag.getDouble("fixedLimit"), tag.getInt("priority"), weight)
            }
        }
    }

    val nodes: List<CoreModelNode> get() = Collections.unmodifiableList(nodeList)
    val connections: List<ConnectionEdge> get() = Collections.unmodifiableList(edgeList)

    // ---------------------------------------------------------------- shared machines
    /** The recipes sharing this node's machine, itself included, in board order. */
    fun sharedGroup(node: CoreModelNode): List<CoreModelNode> {
        val group = node.properties.get(CoreModelProps.SHARED_GROUP)
        if (group.isEmpty() || node.isJunction) { return listOf(node) }
        return nodeList.filter { !it.isJunction && group == it.properties.get(CoreModelProps.SHARED_GROUP) }
    }

    /** Whether the node takes turns in one machine with at least one other recipe on this page. */
    fun isShared(node: CoreModelNode) = sharedGroup(node).size > 1
    /** Every group of two or more recipes sharing a machine, by group id. */
    fun sharedGroups() = CoreModelGraph.sharedGroups(nodeList)

    /** How busy the one shared machine is: the machine counts of the working recipes added up. */
    fun sharedBusy(group: List<CoreModelNode>) = group.filter { it.role.isOperational(this) }.sumOf { it.machineCount }

    /** Whole machines to build for that card; recipes that share a machine count together. */
    fun toBuild(node: CoreModelNode) = machinesToBuild(sharedGroup(node).let { if (it.size > 1) sharedBusy(it) else node.machineCount })

    /** Copies the source's machine, tier and settings to its shared group (circuits stay). */
    fun syncSharedHardware(source: CoreModelNode) { for (target in sharedGroup(source)) { if (target !== source) { copyHardware(source, target) } } }

    fun addNode(node: CoreModelNode?) {
        if (node == null) { return }
        node.parentGraph = this
        nodeList.add(node)
        nodeMap[node.id] = node
        if (node.isCompoundNode) { findCompoundSiblingNodes(node.compoundGroupId).forEach { it.markOverclockDirty() } }
        invalidatePortStatsCache()
    }

    /** A throwaway graph of the given nodes and the wires between them, for sums. The nodes still belong to this graph. */
    fun subset(ids: Set<String>): CoreModelGraph {
        val sub = CoreModelGraph()
        for (n in nodeList) {
            if (!ids.contains(n.id)) { continue }
            sub.nodeList.add(n)
            sub.nodeMap[n.id] = n
        }
        for (e in edgeList) { if (ids.contains(e.fromNodeId) && ids.contains(e.toNodeId)) { sub.edgeList.add(e) } }
        return sub
    }

    fun removeNode(nodeId: String?) { removeNode(findNodeById(nodeId)) }

    fun removeNode(node: CoreModelNode?) {
        if (node == null) { return }
        if (node.isCompoundNode) {
            deleteCompoundGroup(node.compoundGroupId)
            return
        }
        nodeList.remove(node)
        nodeMap.remove(node.id)
        node.parentGraph = null
        edgeList.removeIf { it.fromNodeId == node.id || it.toNodeId == node.id }
        invalidatePortStatsCache()
    }

    fun bringNodeToFront(node: CoreModelNode) { if (nodeList.remove(node)) { nodeList.add(node) } }

    fun findCompoundSiblingNodes(compoundGroupId: String): List<CoreModelNode> {
        if (compoundGroupId.isEmpty()) { return Collections.emptyList() }
        val siblings = nodeList.filter { compoundGroupId == it.compoundGroupId }
        // Repairs layer numbers that are doubled or have no layer 0.
        val seen = HashSet<Int>()
        if (siblings.size <= 1 || siblings.all { seen.add(it.compoundLayerIndex) } && siblings.any { it.compoundLayerIndex == 0 }) { return siblings }
        val masterId = siblings.firstOrNull { it.compoundMasterNodeId.isNotEmpty() && it.id == it.compoundMasterNodeId }?.compoundMasterNodeId ?: siblings[0].id
        val totalLayers = max(siblings.size, siblings[0].compoundTotalLayers)
        var nextIdx = 1
        for (sibling in siblings) { sibling.setCompoundMetadata(compoundGroupId, if (sibling.id == masterId) 0 else nextIdx++, totalLayers, masterId) }
        return siblings
    }

    fun deleteCompoundGroup(compoundGroupId: String) {
        if (compoundGroupId.isEmpty()) { return }
        val siblings = findCompoundSiblingNodes(compoundGroupId)
        val siblingIds = HashSet<String>()
        for (n in siblings) {
            siblingIds.add(n.id)
            nodeList.remove(n)
            nodeMap.remove(n.id)
            n.parentGraph = null
        }
        edgeList.removeIf { siblingIds.contains(it.fromNodeId) || siblingIds.contains(it.toNodeId) }
        invalidatePortStatsCache()
    }

    @Transient var syncingCompound = OFF
    fun markCompoundGroupRolesDirty(compoundGroupId: String) { for (n in nodeList) { if (compoundGroupId == n.compoundGroupId) { n.role.markDirty() } } }

    fun syncCompoundParameters(sourceNode: CoreModelNode) {
        if (syncingCompound == ON || !sourceNode.isCompoundNode) { return }
        val groupId = sourceNode.compoundGroupId
        val siblings = findCompoundSiblingNodes(groupId)
        syncingCompound = ON
        try {
            for (sibling in siblings) {
                if (sibling.id == sourceNode.id) { continue }
                val layer = sibling.compoundLayerIndex
                val totalLayers = sibling.compoundTotalLayers
                val masterId = sibling.compoundMasterNodeId
                sibling.setGenerator(if (sourceNode.isGenerator) PowerFlow.GENERATOR else PowerFlow.CONSUMER)
                sibling.properties.copyFrom(sourceNode.properties)
                sibling.setCompoundMetadata(groupId, layer, totalLayers, masterId)
                sibling.machineCount = sourceNode.machineCount
                copyHardware(sourceNode, sibling)
            }
            for (sibling in siblings) { sibling.syncProjectedPorts() }
        } finally { syncingCompound = OFF }
        invalidatePortStatsCache()
    }

    fun findNodeById(id: String?): CoreModelNode? {
        if (id == null) { return null }
        // The map can miss nodes added straight to the list.
        return nodeMap[id] ?: nodeList.firstOrNull { it.id == id }?.also { nodeMap[id] = it }
    }

    /** The machines Balance keeps the count of ("Balance Around This"). */
    val baseNodes get() = nodeList.filter { it.anchoring == Anchoring.ANCHOR }
    fun findBaseNode() = nodeList.firstOrNull { it.anchoring == Anchoring.ANCHOR }
    fun setBaseNodes(ids: Set<String>) { for (n in nodeList) { n.anchoring = if (n.id in ids) Anchoring.ANCHOR else Anchoring.FREE } }

    fun clear() {
        for (n in nodeList) { n.parentGraph = null }
        nodeList.clear()
        edgeList.clear()
        nodeMap.clear()
        invalidatePortStatsCache()
    }

    fun addConnection(fromNodeId: String, outIdx: Int, toNodeId: String, inIdx: Int, fixedFlowLimit: Double = 0.0, priority: Int = 0, weight: Double = 1.0) {
        val wanted = ConnectionEdge(fromNodeId, outIdx, toNodeId, inIdx, fixedFlowLimit, priority, weight)
        if (isPowerWire(wanted)) { return }
        val i = indexOf(fromNodeId, outIdx, toNodeId, inIdx)
        if (i < 0) { edgeList.add(wanted) }
        else {
            val edge = edgeList[i]
            if (abs(edge.fixedFlowLimit - fixedFlowLimit) <= EPS && edge.priority == priority && abs(edge.weight - wanted.weight) <= EPS) { return }
            edgeList[i] = wanted
        }
        invalidatePortStatsCache()
    }

    fun indexOf(fromNodeId: String, outIdx: Int, toNodeId: String, inIdx: Int) =
        edgeList.indexOfFirst { it.fromNodeId == fromNodeId && it.outputIndex == outIdx && it.toNodeId == toNodeId && it.inputIndex == inIdx }
    fun addConnection(edge: ConnectionEdge) {
        addConnection(edge.fromNodeId, edge.outputIndex, edge.toNodeId, edge.inputIndex, edge.fixedFlowLimit, edge.priority, edge.weight)
    }
    fun addConnections(edges: Collection<ConnectionEdge>) { for (e in edges) { addConnection(e) } }

    fun removeConnection(edge: ConnectionEdge): Boolean {
        if (!edgeList.remove(edge)) { return false }
        invalidatePortStatsCache()
        return true
    }

    fun removeConnection(fromNodeId: String, outIdx: Int, toNodeId: String, inIdx: Int) =
        removeConnectionIf { it.fromNodeId == fromNodeId && it.outputIndex == outIdx && it.toNodeId == toNodeId && it.inputIndex == inIdx }

    fun removeConnectionIf(filter: Predicate<ConnectionEdge>): Boolean {
        if (!edgeList.removeIf(filter)) { return false }
        invalidatePortStatsCache()
        return true
    }

    fun clearConnections() {
        edgeList.clear()
        invalidatePortStatsCache()
    }

    fun cleanupInvalidConnections() = removeConnectionIf { edge ->
        val from = findNodeById(edge.fromNodeId)
        val to = findNodeById(edge.toNodeId)
        if (from == null || to == null) { return@removeConnectionIf true }
        if (edge.outputIndex < 0 || (!from.isJunction && edge.outputIndex >= from.outputs.size)) { return@removeConnectionIf true }
        if (edge.inputIndex < 0 || (!to.isJunction && edge.inputIndex >= to.inputs.size)) { return@removeConnectionIf true }
        val outStack = if (from.isJunction) from.outputs.firstOrNull() else from.outputs[edge.outputIndex]
        val inStack = if (to.isJunction) to.inputs.firstOrNull() else to.inputs[edge.inputIndex]
        // A junction with no ingredient yet keeps its wires.
        if (outStack == null || inStack == null || outStack.id == null || inStack.id == null) { return@removeConnectionIf !from.isJunction && !to.isJunction }
        if (outStack.isFluid != inStack.isFluid) { return@removeConnectionIf true }
        !(outStack.id == inStack.id || outStack.matchesOrAlternative(inStack) || inStack.matchesOrAlternative(outStack) || (outStack.isStressUnit && inStack.isStressUnit))
    }

    fun copyFrom(other: CoreModelGraph) {
        clear()
        for (n in other.nodeList) { addNode(n) }
        edgeList.addAll(other.edgeList)
    }

    // ---------------------------------------------------------------- solver calls
    fun balanceFromAnchor(anchor: CoreModelNode, round: Round = Round.UP) = CoreSolverBalance.balanceFromAnchor(this, anchor, round)
    fun balanceHarmonized(anchor: CoreModelNode) = CoreSolverBalance.balanceHarmonized(this, anchor)
    /** A wire that carries power (steam to a steam machine or turbine), drawn on the power rail. */
    /** Steam goes through the page's steam pool, like EU, so no wire may carry it into a power slot or out of a boiler. */
    fun isPowerWire(edge: ConnectionEdge) =
        findNodeById(edge.toNodeId)?.isPowerInput(edge.inputIndex) == true || findNodeById(edge.fromNodeId)?.isPowerOutput(edge.outputIndex) == true
    /** Whether following the wires from one machine leads to the other. */
    fun reaches(fromId: String, toId: String): Boolean {
        val seen = linkedSetOf(fromId)
        val queue = ArrayDeque(seen)
        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            if (id == toId) return true
            for (edge in edgeList) { if (edge.fromNodeId == id && seen.add(edge.toNodeId)) queue.add(edge.toNodeId) }
        }
        return false
    }

    /** Drops steam wires that older versions made: on load, and on pages already open when new code is pushed. */
    fun dropPowerWires() { if (edgeList.removeIf { isPowerWire(it) }) invalidatePortStatsCache() }

    /** Merges the double outputs of every card and moves their wires; two wires to the same slot become one. ON when a card changed. */
    fun mergeDoubleOutputs(): Toggle {
        var changed = OFF
        for (n in nodeList) {
            val moved = n.mergeDoubleOutputs() ?: continue
            changed = ON
            edgeList.replaceAll { e ->
                if (e.fromNodeId != n.id) e
                else ConnectionEdge(e.fromNodeId, moved.getOrElse(e.outputIndex) { it }, e.toNodeId, e.inputIndex, e.fixedFlowLimit, e.priority, e.weight)
            }
        }
        if (changed == ON) {
            val seen = HashSet<Pair<PortKey, PortKey>>()
            edgeList.removeIf { !seen.add(PortKey(it.fromNodeId, Side.OUTPUT, it.outputIndex) to PortKey(it.toNodeId, Side.INPUT, it.inputIndex)) }
            invalidatePortStatsCache()
        }
        return changed
    }

    /** What a slot still lacks (an input) or has left over (an output) past its wires, per second. In a dead loop, what the loop can't bring once it runs. */
    fun missingRate(port: Port) = CoreSolver.reason(this, port.node)?.takeIf { port.side == Side.INPUT && it.outside > 0 && it.port == port.index }?.outside
        ?: portStats(port.node, port.side, port.index).let { max(0.0, it.requiredOrProducedRate - it.connectedRate) }
    fun getInputPortStats(node: CoreModelNode, inputIndex: Int) = portStats(node, Side.INPUT, inputIndex)
    fun getOutputPortStats(node: CoreModelNode, outputIndex: Int) = portStats(node, Side.OUTPUT, outputIndex)

    fun portStats(node: CoreModelNode, side: Side, index: Int): CoreSolver.PortFlowStats {
        return portStatsCache.getOrPut(PortKey(node.id, side, index)) {
            if (side == Side.INPUT) CoreSolverSummary.getInputPortStats(this, node, index) else CoreSolverSummary.getOutputPortStats(this, node, index)
        }
    }

    fun getBatchInputPortStats(node: CoreModelNode, inputIndex: Int) = CoreSolverSummary.getBatchInputPortStats(this, node, inputIndex)
    fun getBatchOutputPortStats(node: CoreModelNode, outputIndex: Int) = CoreSolverSummary.getBatchOutputPortStats(this, node, outputIndex)

    fun computeSummary() = CoreSolverSummary.computeSummary(this).also { cachedSummary = it }

    // ---------------------------------------------------------------- modules
    fun groupIntoModule(moduleName: String?) = CoreSolverModules.groupIntoModule(this, null, moduleName)
    fun groupIntoModule(targetNodeIds: Set<String>, moduleName: String?) = CoreSolverModules.groupIntoModule(this, targetNodeIds, moduleName)

    // ---------------------------------------------------------------- saving
    fun serializeNBT(visitedGraphs: MutableSet<CoreModelGraph> = Collections.newSetFromMap(IdentityHashMap()), depth: Int = 0): CompoundTag {
        val tag = CompoundTag()
        tag.putInt("layoutVersion", LAYOUT_VERSION)
        visitedGraphs.add(this)
        tag.put("nodes", listTag(nodeList) { it.serializeNBT(visitedGraphs, depth) })
        tag.put("connections", listTag(edgeList) { it.serializeNBT() })
        return tag
    }

    fun copy(visitedGraphs: MutableSet<CoreModelGraph> = Collections.newSetFromMap(IdentityHashMap()), depth: Int = 0): CoreModelGraph? {
        if (depth >= 10 || !visitedGraphs.add(this)) { return null }
        val graph = CoreModelGraph()
        for (n in nodeList) { graph.addNode(n.copy(n.id, visitedGraphs, depth)) }
        graph.edgeList.addAll(edgeList)
        return graph
    }

    /** Puts another recipe on a node, keeping the wires whose ingredient (same id, fluid or not) is still there. */
    fun switchNodeRecipe(targetNode: CoreModelNode, newRecipeTemplate: CoreModelNode): CoreHistory.SetNodes {
        val nodeId = targetNode.id
        val touches = { e: ConnectionEdge -> e.fromNodeId == nodeId || e.toNodeId == nodeId }
        val before = CoreHistory.SetNodes.save(listOf(targetNode))
        val edgesBefore = edgeList.toList()
        val oldEdges = edgesBefore.filter(touches)
        val oldInputs = ArrayList(targetNode.inputs)
        val oldOutputs = ArrayList(targetNode.outputs)
        targetNode.name = newRecipeTemplate.rawName
        targetNode.baseDurationTicks = newRecipeTemplate.baseDurationTicks
        targetNode.baseEUt = newRecipeTemplate.baseEUt
        targetNode.recipeTier = newRecipeTemplate.recipeTier
        targetNode.recipeCategoryId = newRecipeTemplate.recipeCategoryId
        targetNode.properties.takeRecipe(newRecipeTemplate.properties)
        var incomingSpec = newRecipeTemplate.baseSpec
        if (incomingSpec.baseInputs.isEmpty() && incomingSpec.baseOutputs.isEmpty()) {
            incomingSpec = CoreModelRecipe.Spec(targetNode.id, newRecipeTemplate.recipeCategoryId, newRecipeTemplate.baseDurationTicks,
                newRecipeTemplate.baseEUt, newRecipeTemplate.inputs, newRecipeTemplate.outputs)
        }
        targetNode.setBaseSpec(incomingSpec)
        CoreModelNodeLogic.HardwareSync.reconcileForRecipe(targetNode, newRecipeTemplate)
        targetNode.syncProjectedPorts()
        val newEdges = ArrayList<ConnectionEdge>()
        for (edge in oldEdges) {
            val incoming = edge.toNodeId == nodeId
            val oldPorts = if (incoming) oldInputs else oldOutputs
            val oldIdx = if (incoming) edge.inputIndex else edge.outputIndex
            if (oldIdx < 0 || oldIdx >= oldPorts.size) { continue }
            val newIdx = findMatchingPortIndex(if (incoming) targetNode.inputs else targetNode.outputs, oldPorts[oldIdx])
            if (newIdx < 0) { continue }
            newEdges.add(if (incoming) ConnectionEdge(edge.fromNodeId, edge.outputIndex, nodeId, newIdx, edge.fixedFlowLimit, edge.priority, edge.weight)
                else ConnectionEdge(nodeId, newIdx, edge.toNodeId, edge.inputIndex, edge.fixedFlowLimit, edge.priority, edge.weight))
        }
        edgeList.removeIf { touches(it) }
        for (e in newEdges) { if (!edgeList.contains(e)) { edgeList.add(e) } }
        invalidatePortStatsCache()
        return CoreHistory.SetNodes.since(this, before, edgesBefore, "Switch recipe to " + targetNode.rawName)
    }

    fun replaceEdge(fromNodeId: String, outputIndex: Int, toNodeId: String, inputIndex: Int, change: (ConnectionEdge) -> ConnectionEdge): Boolean {
        val i = indexOf(fromNodeId, outputIndex, toNodeId, inputIndex)
        if (i < 0) { return false }
        edgeList[i] = change(edgeList[i])
        invalidatePortStatsCache()
        return true
    }

    fun setConnectionPriority(fromNodeId: String, outputIndex: Int, toNodeId: String, inputIndex: Int,
        priority: Int) = replaceEdge(fromNodeId, outputIndex, toNodeId, inputIndex) {
        ConnectionEdge(fromNodeId, outputIndex, toNodeId, inputIndex, it.fixedFlowLimit, priority, it.weight)
    }
    fun setConnectionProperties(fromNodeId: String, outputIndex: Int, toNodeId: String, inputIndex: Int, limit: Double, priority: Int, weight: Double) =
        replaceEdge(fromNodeId, outputIndex, toNodeId, inputIndex) { ConnectionEdge(fromNodeId, outputIndex, toNodeId, inputIndex, limit, priority, weight) }

    /** The calculation state of every node on a board. Only captureSnapshot makes one, from a map nothing else holds. */
    data class Snapshot(val nodeSnapshots: Map<String, CoreModelRoles.CalcSnapshot>, val timestamp: Long) {
        fun getNodeSnapshot(nodeId: String): CoreModelRoles.CalcSnapshot = nodeSnapshots.getOrDefault(nodeId, CoreModelRoles.CalcSnapshot.EMPTY)
        companion object { val EMPTY = Snapshot(mapOf(), 0L) }
    }

    companion object {
        /** Saved with every graph. Older pages were laid out for 120-wide cards and get spread out once when read ([CoreLayout.spreadOldLayout]). */
        const val LAYOUT_VERSION = 2

        fun sharedGroups(from: Collection<CoreModelNode>): Map<String, List<CoreModelNode>> {
            val groups = LinkedHashMap<String, MutableList<CoreModelNode>>()
            for (n in from) {
                val group = n.properties.get(CoreModelProps.SHARED_GROUP)
                if (group.isNotEmpty() && !n.isJunction) { groups.getOrPut(group) { ArrayList() }.add(n) }
            }
            groups.values.removeIf { it.size < 2 }
            return groups
        }

        /** Whole machines needed for that much work. */
        fun machinesToBuild(busy: Double) = max(1, ceil(busy - 0.00001).toInt())
        /** How much of the time those machines are working, 0 to 1. */
        fun sharedLoad(busy: Double) = busy / machinesToBuild(busy)

        /** A recipe's machine and its settings, for shared machines and compound layers. New machine settings go here. */
        fun copyHardware(from: CoreModelNode, to: CoreModelNode) {
            if (from.machineIcon != null) { to.machineIcon = from.machineIcon }
            to.setMultiblock(if (from.isMultiblock) Build.MULTIBLOCK else Build.SINGLEBLOCK)
            to.addons.clear()
            for (addon in from.addons) { to.addons.add(addon.copy()) }
            to.targetTier = from.targetTier
            to.powerTier = from.powerTier
            to.steamMode = from.steamMode
            to.overclockMode = from.overclockMode
            to.parallel = from.parallel
            to.customParallel = from.customParallel
            to.rotorName = from.rotorName
            to.rotorEfficiency = from.rotorEfficiency
            to.rotorPower = from.rotorPower
            to.boilerThrottle = from.boilerThrottle
            to.walls = from.walls
            to.markOverclockDirty()
        }

        fun readList(tag: CompoundTag, key: String, read: (CompoundTag) -> Unit) {
            if (!tag.contains(key, Tag.TAG_LIST.toInt())) { return }
            val list = tag.getList(key, Tag.TAG_COMPOUND.toInt())
            for (i in 0 until list.size) { read(list.getCompound(i)) }
        }

        fun deserializeNBT(tag: CompoundTag): CoreModelGraph {
            val graph = CoreModelGraph()
            readList(tag, "nodes") { graph.addNode(CoreModelNode.deserializeNBT(it)) }
            readList(tag, "connections") { graph.edgeList.add(ConnectionEdge.deserializeNBT(it)) }
            graph.edgeList.removeIf { !graph.nodeMap.containsKey(it.fromNodeId) || !graph.nodeMap.containsKey(it.toNodeId) }
            graph.dropPowerWires()
            if (tag.getInt("layoutVersion") < LAYOUT_VERSION) CoreLayout.spreadOldLayout(graph.nodeList)
            // Old saves keep the recipes of a shared machine in a box; other old boxes, and notes, are left out.
            readList(tag, "frames") { box ->
                if (!box.getBoolean("isSharedMachineFrame")) return@readList
                for (n in box.getList("nodes", Tag.TAG_STRING.toInt()).mapNotNull { graph.findNodeById(it.asString) }) {
                    if (n.isJunction) { continue }
                    n.properties.set(CoreModelProps.SHARED_GROUP, box.getString("id"))
                    n.cardWidth = CoreModelNode.DEFAULT_CARD_WIDTH
                    n.cardHeight = 0
                }
            }
            return graph
        }

        /** The slot with this item, else one that takes it as a choice, which is then set to it. */
        fun findMatchingPortIndex(ports: List<Stack>, target: Stack): Int {
            if (target.id == null) { return -1 }
            return ports.indexOfFirst { it.matches(target) }.takeIf { it >= 0 }
                ?: ports.indexOfFirst { it.matchesOrAlternative(target) }.also { if (it >= 0) { ports[it].selectAlternative(target.id) } }
        }
    }
}
