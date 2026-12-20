package com.gtceu.calcboard.core
import com.gtceu.calcboard.core.CoreModelBox.BoxKind
import com.gtceu.calcboard.core.CoreModelNode.Anchoring
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.PowerFlow
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreSolver.Wiring
import com.gtceu.calcboard.core.CoreSolverBalance.Counts
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.clamp
import com.gtceu.calcboard.core.CoreUtil.listTag
import java.util.Collections
import java.util.IdentityHashMap
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import java.util.function.Predicate
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import net.minecraft.nbt.*
/** One board: nodes, wires, boxes and notes, and their saving. The maths is in CoreSolver and CoreSolverModules. */
class CoreModelGraph {
    val nodeList = ArrayList<CoreModelNode>()
    val edgeList = ArrayList<ConnectionEdge>()
    val boxList = ArrayList<CoreModelBox>()
    val noteList = ArrayList<CoreModelBox.Note>()
    val nodeMap = HashMap<String, CoreModelNode>()
    val portStatsCache = HashMap<PortKey, CoreSolver.PortFlowStats>()
    val currentSnapshot = AtomicReference(Snapshot.EMPTY)
    @JvmField var cachedSummary: CoreSolverSummary.Balance? = null

    fun captureSnapshot() = Snapshot(nodeList.associateTo(HashMap()) { it.id to it.role.captureSnapshot(this) }, System.currentTimeMillis()).also { currentSnapshot.set(it) }

    fun getNodeSnapshot(nodeId: String): CoreModelRoles.CalcSnapshot {
        val snap = currentSnapshot.get()
        return (if (snap === Snapshot.EMPTY && nodeList.isNotEmpty()) captureSnapshot() else snap).getNodeSnapshot(nodeId)
    }

    data class PortKey(val nodeId: String, val side: Side, val portIndex: Int)

    fun invalidatePortStatsCache() {
        portStatsCache.clear()
        markSummaryDirty()
        for (n in nodeList) { n.role.markDirty() }
    }

    /** The board's worked-out flows; cleared with every change. */
    var flow: CoreSolver.Flow? = null

    fun markSummaryDirty() {
        cachedSummary = null
        flow = null
    }

    fun setCachedSummary(cachedSummary: CoreSolverSummary.Balance?) { this.cachedSummary = cachedSummary }

    /** A wire. A plain class, not a record, because the constructor tidies its numbers; equals, hashCode and toString are a record's. */
    class ConnectionEdge @JvmOverloads constructor(fromNodeId: String, outputIndex: Int, toNodeId: String, inputIndex: Int, fixedFlowLimit: Double = 0.0, priority: Int = 0, weight: Double = 1.0) {
        @get:JvmName("fromNodeId") val fromNodeId = fromNodeId
        @get:JvmName("outputIndex") val outputIndex = outputIndex
        @get:JvmName("toNodeId") val toNodeId = toNodeId
        @get:JvmName("inputIndex") val inputIndex = inputIndex
        @get:JvmName("fixedFlowLimit") val fixedFlowLimit = if (fixedFlowLimit.isFinite()) max(0.0, fixedFlowLimit) else 0.0
        @get:JvmName("priority") val priority = clamp(priority, 0, 99)
        @get:JvmName("weight") val weight = sanitizeWeight(weight)
        fun hasFixedLimit() = fixedFlowLimit > EPS
        override fun equals(other: Any?) = other is ConnectionEdge && fromNodeId == other.fromNodeId && outputIndex == other.outputIndex && toNodeId == other.toNodeId && inputIndex == other.inputIndex && fixedFlowLimit.compareTo(other.fixedFlowLimit) == 0 && priority == other.priority && weight.compareTo(other.weight) == 0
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
            fun sanitizeWeight(w: Double) = if (w.isFinite() && w >= 0.0) w else 1.0

            @JvmStatic fun deserializeNBT(tag: CompoundTag): ConnectionEdge {
                // A missing key reads as 0; a negative weight loads as 0, not as the default 1.
                val weight = if (tag.contains("weight")) max(0.0, tag.getDouble("weight")) else 1.0
                return ConnectionEdge(tag.getString("fromNode"), tag.getInt("outIdx"), tag.getString("toNode"), tag.getInt("inIdx"), tag.getDouble("fixedLimit"), tag.getInt("priority"), weight)
            }
        }
    }

    val nodes: List<CoreModelNode> get() = Collections.unmodifiableList(nodeList)
    val connections: List<ConnectionEdge> get() = Collections.unmodifiableList(edgeList)
    val boxes: List<CoreModelBox> get() = Collections.unmodifiableList(boxList)
    val stickyNotes: List<CoreModelBox.Note> get() = Collections.unmodifiableList(noteList)
    fun addStickyNote(note: CoreModelBox.Note) { if (!noteList.contains(note)) { noteList.add(note) } }
    fun removeStickyNote(note: CoreModelBox.Note) { noteList.remove(note) }
    fun findStickyNoteById(id: String?) = noteList.firstOrNull { it.id == id }
    fun addBox(box: CoreModelBox) { if (!boxList.contains(box)) { boxList.add(box) } }

    fun removeBox(box: CoreModelBox) {
        if (box.boxKind == BoxKind.COMPOUND && box.compoundGroupId.isNotEmpty()) { deleteCompoundGroup(box.compoundGroupId) }
        else { boxList.remove(box) }
    }

    fun findBoxById(id: String?) = boxList.firstOrNull { it.id == id }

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
        for (f in boxList) { f.removeNode(node.id) }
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

    fun findCompoundBox(compoundGroupId: String): CoreModelBox? {
        if (compoundGroupId.isEmpty()) { return null }
        return boxList.firstOrNull { it.boxKind == BoxKind.COMPOUND && compoundGroupId == it.compoundGroupId }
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
        boxList.removeIf { it.boxKind == BoxKind.COMPOUND && compoundGroupId == it.compoundGroupId }
        for (f in boxList) { siblingIds.forEach(f::removeNode) }
        invalidatePortStatsCache()
    }

    @Transient var syncingCompound = Toggle.OFF
    fun markCompoundGroupRolesDirty(compoundGroupId: String) { for (n in nodeList) { if (compoundGroupId == n.compoundGroupId) { n.role.markDirty() } } }

    fun syncCompoundParameters(sourceNode: CoreModelNode) {
        if (syncingCompound == Toggle.ON || !sourceNode.isCompoundNode) { return }
        val groupId = sourceNode.compoundGroupId
        val siblings = findCompoundSiblingNodes(groupId)
        syncingCompound = Toggle.ON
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
        } finally { syncingCompound = Toggle.OFF }
        invalidatePortStatsCache()
    }

    fun findNodeById(id: String?): CoreModelNode? {
        if (id == null) { return null }
        // The map can miss nodes added straight to the list.
        return nodeMap[id] ?: nodeList.firstOrNull { it.id == id }?.also { nodeMap[id] = it }
    }

    fun findBaseNode() = nodeList.firstOrNull { it.anchoring == Anchoring.ANCHOR }
    fun setBaseNode(target: CoreModelNode?) { for (n in nodeList) { n.anchoring = if (n === target) Anchoring.ANCHOR else Anchoring.FREE } }

    fun clear() {
        for (n in nodeList) { n.parentGraph = null }
        nodeList.clear()
        edgeList.clear()
        boxList.clear()
        noteList.clear()
        nodeMap.clear()
        invalidatePortStatsCache()
    }

    @JvmOverloads fun addConnection(fromNodeId: String, outIdx: Int, toNodeId: String, inIdx: Int, fixedFlowLimit: Double = 0.0, priority: Int = 0, weight: Double = 1.0) {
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

    fun indexOf(fromNodeId: String, outIdx: Int, toNodeId: String, inIdx: Int) = edgeList.indexOfFirst { it.fromNodeId == fromNodeId && it.outputIndex == outIdx && it.toNodeId == toNodeId && it.inputIndex == inIdx }
    fun addConnection(edge: ConnectionEdge) { addConnection(edge.fromNodeId, edge.outputIndex, edge.toNodeId, edge.inputIndex, edge.fixedFlowLimit, edge.priority, edge.weight) }
    fun addConnections(edges: Collection<ConnectionEdge>) { for (e in edges) { addConnection(e) } }

    fun removeConnection(edge: ConnectionEdge): Boolean {
        if (!edgeList.remove(edge)) { return false }
        invalidatePortStatsCache()
        return true
    }

    fun removeConnection(fromNodeId: String, outIdx: Int, toNodeId: String, inIdx: Int) = removeConnectionIf { it.fromNodeId == fromNodeId && it.outputIndex == outIdx && it.toNodeId == toNodeId && it.inputIndex == inIdx }

    fun removeConnectionIf(filter: Predicate<ConnectionEdge>): Boolean {
        if (!edgeList.removeIf(filter)) { return false }
        invalidatePortStatsCache()
        return true
    }

    fun clearConnections() {
        edgeList.clear()
        invalidatePortStatsCache()
    }

    fun clearBoxes() { boxList.clear() }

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
        copyWiresAndBoxes(other)
    }

    fun copyWiresAndBoxes(other: CoreModelGraph) {
        edgeList.addAll(other.edgeList)
        for (f in other.boxList) { boxList.add(f.copy()) }
        for (sn in other.noteList) { noteList.add(sn.copy()) }
    }

    // ---------------------------------------------------------------- solver calls
    @JvmOverloads fun balanceFromAnchor(anchor: CoreModelNode?, counts: Counts = Counts.WHOLE) = CoreSolverBalance.balanceFromAnchor(this, anchor, counts)
    fun computeNodeEfficiencies() = CoreSolver.solve(this)
    fun balanceHarmonized(anchor: CoreModelNode?) = CoreSolverBalance.balanceHarmonized(this, anchor)
    fun getEdgeFlow(edge: ConnectionEdge) = CoreSolver.edgeFlow(this, edge)
    /** A wire that carries power (steam to a steam machine or turbine), drawn on the power rail. */
    /** Steam goes through the page's steam pool, like EU, so no wire may carry it into a power slot or out of a boiler. */
    fun isPowerWire(edge: ConnectionEdge) = findNodeById(edge.toNodeId)?.isPowerInput(edge.inputIndex) == true || findNodeById(edge.fromNodeId)?.isPowerOutput(edge.outputIndex) == true
    /** Drops steam wires that older versions made: on load, and on pages already open when new code is pushed. */
    fun dropPowerWires() { if (edgeList.removeIf { isPowerWire(it) }) invalidatePortStatsCache() }
    fun getInputPortStats(node: CoreModelNode?, inputIndex: Int) = cachedPortStats(node, Side.INPUT, inputIndex)
    fun getOutputPortStats(node: CoreModelNode?, outputIndex: Int) = cachedPortStats(node, Side.OUTPUT, outputIndex)

    fun cachedPortStats(node: CoreModelNode?, side: Side, index: Int): CoreSolver.PortFlowStats {
        if (node == null) { return CoreSolver.PortFlowStats(0.0, 0.0, 0, Wiring.UNWIRED) }
        return portStatsCache.getOrPut(PortKey(node.id, side, index)) { if (side == Side.INPUT) CoreSolverSummary.getInputPortStats(this, node, index) else CoreSolverSummary.getOutputPortStats(this, node, index) }
    }

    fun getBatchInputPortStats(node: CoreModelNode?, inputIndex: Int) = if (node == null) CoreSolver.PortFlowStats(0.0, 0.0, 0, Wiring.UNWIRED) else CoreSolverSummary.getBatchInputPortStats(this, node, inputIndex)
    fun getBatchOutputPortStats(node: CoreModelNode?, outputIndex: Int) = if (node == null) CoreSolver.PortFlowStats(0.0, 0.0, 0, Wiring.UNWIRED) else CoreSolverSummary.getBatchOutputPortStats(this, node, outputIndex)

    fun computeSummary() = CoreSolverSummary.computeSummary(this).also { setCachedSummary(it) }

    // ---------------------------------------------------------------- modules
    fun groupIntoModule(moduleName: String?) = CoreSolverModules.groupIntoModule(this, null, moduleName)
    @JvmOverloads fun groupIntoModule(targetNodeIds: Set<String>?, moduleName: String?, primaryBox: CoreModelBox? = null) = CoreSolverModules.groupIntoModule(this, targetNodeIds, moduleName, primaryBox)

    // ---------------------------------------------------------------- saving
    @JvmOverloads fun serializeNBT(panX: Double = 0.0, panY: Double = 0.0, zoom: Double = 1.0, visitedGraphs: MutableSet<CoreModelGraph> = Collections.newSetFromMap(IdentityHashMap()), depth: Int = 0): CompoundTag {
        val tag = CompoundTag()
        tag.putDouble("panX", panX)
        tag.putDouble("panY", panY)
        tag.putDouble("zoom", zoom)
        tag.putInt("layoutVersion", LAYOUT_VERSION)
        visitedGraphs.add(this)
        tag.put("nodes", listTag(nodeList) { it.serializeNBT(visitedGraphs, depth) })
        tag.put("connections", listTag(edgeList) { it.serializeNBT() })
        if (boxList.isNotEmpty()) { tag.put("frames", listTag(boxList) { it.serializeNBT() }) }
        if (noteList.isNotEmpty()) { tag.put("stickyNotes", listTag(noteList) { it.serializeNBT() }) }
        return tag
    }

    /** An old shared machine box becomes a shared group of its recipes, with normal cards and no box. */
    fun readBox(box: CoreModelBox) {
        if (box.legacySharedMachine == Toggle.OFF) {
            boxList.add(box)
            return
        }
        for (n in box.containedNodeIds.mapNotNull { findNodeById(it) }.ifEmpty { box.getEnclosedNodes(nodeList) }) {
            if (n.isJunction) { continue }
            n.properties.set(CoreModelProps.SHARED_GROUP, box.id)
            n.cardWidth = CoreModelNode.DEFAULT_CARD_WIDTH
            n.cardHeight = 0
        }
    }

    fun copy(visitedGraphs: MutableSet<CoreModelGraph> = Collections.newSetFromMap(IdentityHashMap()), depth: Int = 0): CoreModelGraph? {
        if (depth >= 10 || !visitedGraphs.add(this)) { return null }
        val graph = CoreModelGraph()
        for (n in nodeList) { graph.addNode(n.copy(n.id, visitedGraphs, depth)) }
        graph.copyWiresAndBoxes(this)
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
        var incomingSpec = newRecipeTemplate.baseSpec
        if (incomingSpec.baseInputs.isEmpty() && incomingSpec.baseOutputs.isEmpty()) { incomingSpec = CoreModelRecipe.Spec(targetNode.id, newRecipeTemplate.recipeCategoryId, newRecipeTemplate.baseDurationTicks, newRecipeTemplate.baseEUt, newRecipeTemplate.inputs, newRecipeTemplate.outputs) }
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
            newEdges.add(if (incoming) ConnectionEdge(edge.fromNodeId, edge.outputIndex, nodeId, newIdx, edge.fixedFlowLimit, edge.priority, edge.weight) else ConnectionEdge(nodeId, newIdx, edge.toNodeId, edge.inputIndex, edge.fixedFlowLimit, edge.priority, edge.weight))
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

    fun setConnectionPriority(fromNodeId: String, outputIndex: Int, toNodeId: String, inputIndex: Int, priority: Int) = replaceEdge(fromNodeId, outputIndex, toNodeId, inputIndex) { ConnectionEdge(fromNodeId, outputIndex, toNodeId, inputIndex, it.fixedFlowLimit, priority, it.weight) }
    fun setConnectionProperties(fromNodeId: String, outputIndex: Int, toNodeId: String, inputIndex: Int, limit: Double, priority: Int, weight: Double) = replaceEdge(fromNodeId, outputIndex, toNodeId, inputIndex) { ConnectionEdge(fromNodeId, outputIndex, toNodeId, inputIndex, limit, priority, weight) }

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
            to.steamMode = from.steamMode
            to.overclockMode = from.overclockMode
            to.parallel = from.parallel
            to.customParallel = from.customParallel
            to.rotorName = from.rotorName
            to.rotorEfficiency = from.rotorEfficiency
            to.rotorPower = from.rotorPower
            to.boilerThrottle = from.boilerThrottle
            to.markOverclockDirty()
        }

        fun readList(tag: CompoundTag, key: String, read: (CompoundTag) -> Unit) {
            if (!tag.contains(key, Tag.TAG_LIST.toInt())) { return }
            val list = tag.getList(key, Tag.TAG_COMPOUND.toInt())
            for (i in 0 until list.size) { read(list.getCompound(i)) }
        }

        @JvmStatic fun deserializeNBT(tag: CompoundTag): CoreModelGraph {
            val graph = CoreModelGraph()
            readList(tag, "nodes") { graph.addNode(CoreModelNode.deserializeNBT(it)) }
            readList(tag, "connections") { graph.edgeList.add(ConnectionEdge.deserializeNBT(it)) }
            graph.edgeList.removeIf { !graph.nodeMap.containsKey(it.fromNodeId) || !graph.nodeMap.containsKey(it.toNodeId) }
            graph.dropPowerWires()
            val boxes = ArrayList<CoreModelBox>()
            readList(tag, "frames") { boxes.add(CoreModelBox.deserializeNBT(it)) }
            readList(tag, "stickyNotes") { graph.noteList.add(CoreModelBox.Note.deserializeNBT(it)) }
            if (tag.getInt("layoutVersion") < LAYOUT_VERSION) CoreLayout.spreadOldLayout(graph.nodeList, graph.noteList, boxes)
            boxes.forEach { graph.readBox(it) }
            return graph
        }

        fun findMatchingPortIndex(ports: List<CoreModelRecipe.Stack>, target: CoreModelRecipe.Stack): Int {
            if (target.id == null) { return -1 }
            return ports.indexOfFirst { target.id == it.id && it.isFluid == target.isFluid }
        }
    }
}

/** A box on the board around machines: a plain group or a compound machine. */
class CoreModelBox(@JvmField val id: String, @JvmField var title: String, color: Int, @JvmField var posX: Double, @JvmField var posY: Double, width: Double, height: Double) {
    @JvmField var color = if (color != 0) color else COLOR_BLUE
    var width = max(MIN_WIDTH, width)
        set(value) { field = max(MIN_WIDTH, value) }
    var height = max(MIN_HEIGHT, height)
        set(value) { field = max(MIN_HEIGHT, value) }
    @JvmField var note = ""
    val containedNodeIds: MutableSet<String> = LinkedHashSet()
    /** A normal Box, or a compound one that moves as one piece. */
    enum class BoxKind { NORMAL, COMPOUND }
    @JvmField var boxKind = BoxKind.NORMAL
    @JvmField var compoundGroupId = ""
    /** Read from old saves only: the page turns such a box into a shared group (see CoreModelGraph.deserializeNBT). */
    @Transient var legacySharedMachine = Toggle.OFF

    fun fitAround(b: DoubleArray, padding: Double) {
        if (b[0] == Double.MAX_VALUE) return
        posX = b[0] - padding
        posY = b[1] - padding - HEADER_HEIGHT
        width = (b[2] - b[0]) + padding * 2
        height = (b[3] - b[1]) + padding * 2 + HEADER_HEIGHT
    }

    fun getEnclosedNodes(nodes: Collection<CoreModelNode>): MutableList<CoreModelNode> {
        val result = ArrayList<CoreModelNode>()
        for (n in nodes) { if (isPointInside(n.posX + n.cardWidth / 2.0, n.posY + n.displayHeight / 2.0)) result.add(n) }
        return result
    }

    /** Whatever sits inside the box. */
    fun getEnclosedNodes(graph: CoreModelGraph?): List<CoreModelNode> = if (graph == null) listOf() else getEnclosedNodes(graph.nodes)

    fun getEnclosedNotes(graph: CoreModelGraph): MutableList<Note> {
        val result = ArrayList<Note>()
        for (note in graph.stickyNotes) { if (isPointInside(note.posX + note.width / 2.0, note.posY + note.height / 2.0)) result.add(note) }
        return result
    }

    fun recomputeBounds(nodes: Collection<CoreModelNode>, padding: Double) {
        val bounds = emptyBounds()
        for (n in nodes) grow(bounds, n.posX, n.posY, n.cardWidth.toDouble(), n.displayHeight.toDouble())
        fitAround(bounds, padding)
    }

    fun autoFit(graph: CoreModelGraph, padding: Double): Boolean {
        val targets = ArrayList<CoreModelNode>()
        for (nid in containedNodeIds) {
            val n = graph.findNodeById(nid)
            if (n != null && !targets.contains(n)) targets.add(n)
        }
        for (n in graph.nodes) {
            if (targets.contains(n)) continue
            val w = n.cardWidth
            val h = n.displayHeight
            // Its centre is inside, or it overlaps the box at all.
            if (isPointInside(n.posX + w / 2.0, n.posY + h / 2.0) || (n.posX < posX + width && n.posX + w > posX && n.posY < posY + height && n.posY + h > posY)) { targets.add(n) }
        }
        if (targets.isEmpty()) return false
        recomputeBounds(targets, padding)
        for (n in targets) containedNodeIds.add(n.id)
        return true
    }

    fun moveBy(dx: Double, dy: Double) {
        posX += dx
        posY += dy
    }

    fun isPointInside(canvasX: Double, canvasY: Double) = inside(canvasX, canvasY, posX, posY, width, height)
    fun isPointInHeader(canvasX: Double, canvasY: Double) = inside(canvasX, canvasY, posX, posY, width, HEADER_HEIGHT)
    fun containsNode(nodeId: String) = containedNodeIds.contains(nodeId)
    fun addNode(nodeId: String) { containedNodeIds.add(nodeId) }
    fun removeNode(nodeId: String) { containedNodeIds.remove(nodeId) }
    fun cycleColor() { color = nextColor(PALETTE, color) }

    // ---------------------------------------------------------------- saving
    fun serializeNBT(): CompoundTag {
        val tag = CompoundTag()
        tag.putString("id", id)
        tag.putString("title", title)
        tag.putInt("color", color)
        tag.putDouble("posX", posX)
        tag.putDouble("posY", posY)
        tag.putDouble("width", width)
        tag.putDouble("height", height)
        tag.putString("note", note)
        if (boxKind == BoxKind.COMPOUND) {
            tag.putBoolean("isCompoundFrame", true)
            if (compoundGroupId.isNotEmpty()) tag.putString("compoundGroupId", compoundGroupId)
        }
        tag.put("nodes", listTag(containedNodeIds) { StringTag.valueOf(it) })
        return tag
    }

    fun copy() = deserializeNBT(serializeNBT())
    fun setPos(posX: Double, posY: Double) { this.posX = posX; this.posY = posY }

    /** A sticky note on the board. */
    class Note(@JvmField val id: String, @JvmField var title: String, @JvmField var content: String, color: Int, @JvmField var posX: Double, @JvmField var posY: Double, width: Double, height: Double) {
        @JvmField var color = if (color != 0) color else COLOR_AMBER
        var width = max(MIN_WIDTH, width)
            set(value) { field = max(MIN_WIDTH, value) }
        var height = max(MIN_HEIGHT, height)
            set(value) { field = max(MIN_HEIGHT, value) }

        fun moveBy(dx: Double, dy: Double) {
            posX += dx
            posY += dy
        }

        fun isPointInside(canvasX: Double, canvasY: Double) = inside(canvasX, canvasY, posX, posY, width, height)
        fun isPointInHeader(canvasX: Double, canvasY: Double) = inside(canvasX, canvasY, posX, posY, width, HEADER_HEIGHT)
        fun cycleColor() { color = nextColor(PALETTE, color) }

        fun serializeNBT(): CompoundTag {
            val tag = CompoundTag()
            tag.putString("id", id)
            tag.putString("title", title)
            tag.putString("content", content)
            tag.putInt("color", color)
            tag.putDouble("posX", posX)
            tag.putDouble("posY", posY)
            tag.putDouble("width", width)
            tag.putDouble("height", height)
            return tag
        }

        fun copy() = deserializeNBT(serializeNBT())
        fun setPos(posX: Double, posY: Double) { this.posX = posX; this.posY = posY }

        companion object {
            const val COLOR_AMBER = 0xFFF59E0B.toInt()
            // amber, emerald, cyan, purple, rose, slate
            val PALETTE = intArrayOf(COLOR_AMBER, 0xFF10B981.toInt(), 0xFF06B6D4.toInt(), 0xFF8B5CF6.toInt(), 0xFFF43F5E.toInt(), 0xFF64748B.toInt())
            const val MIN_WIDTH = 100.0
            const val MIN_HEIGHT = 60.0
            const val HEADER_HEIGHT = 18.0
            @JvmStatic fun create(title: String, content: String, color: Int, posX: Double, posY: Double) = Note(UUID.randomUUID().toString(), title, content, color, posX, posY, 160.0, 100.0)
            @JvmStatic fun deserializeNBT(tag: CompoundTag) = Note(tag.getString("id"), tag.getString("title"), tag.getString("content"), tag.getInt("color"), tag.getDouble("posX"), tag.getDouble("posY"), tag.getDouble("width"), tag.getDouble("height"))
        }
    }

    companion object {
        const val COLOR_BLUE = 0xFF3B82F6.toInt()
        const val COLOR_EMERALD = 0xFF10B981.toInt()
        const val COLOR_PURPLE = 0xFF8B5CF6.toInt()
        // blue, emerald, purple, amber, rose, slate, cyan, lime
        val PALETTE = intArrayOf(COLOR_BLUE, COLOR_EMERALD, COLOR_PURPLE, 0xFFF59E0B.toInt(), 0xFFF43F5E.toInt(), 0xFF64748B.toInt(), 0xFF06B6D4.toInt(), 0xFF84CC16.toInt())
        const val HEADER_HEIGHT = 24.0
        const val MIN_WIDTH = 120.0
        const val MIN_HEIGHT = 80.0
        const val DEFAULT_PADDING = 24.0
        fun inside(x: Double, y: Double, left: Double, top: Double, w: Double, h: Double) = x >= left && x <= left + w && y >= top && y <= top + h

        fun nextColor(palette: IntArray, color: Int): Int {
            for (i in palette.indices) { if (palette[i] == color) return palette[(i + 1) % palette.size] }
            return palette[0]
        }

        fun createFromNodes(title: String, nodes: Collection<CoreModelNode>, color: Int) = createFromElements(title, nodes, listOf(), color)

        fun createFromElements(title: String, nodes: Collection<CoreModelNode>, notes: Collection<Note>, color: Int): CoreModelBox {
            val box = CoreModelBox(UUID.randomUUID().toString(), title, color, 0.0, 0.0, MIN_WIDTH, MIN_HEIGHT)
            val bounds = emptyBounds()
            for (n in nodes) {
                box.addNode(n.id)
                grow(bounds, n.posX, n.posY, n.cardWidth.toDouble(), n.displayHeight.toDouble())
            }
            for (note in notes) grow(bounds, note.posX, note.posY, note.width, note.height)
            box.fitAround(bounds, DEFAULT_PADDING)
            return box
        }

        /** {minX, minY, maxX, maxY}; minX stays at MAX_VALUE while nothing was added. */
        fun emptyBounds() = doubleArrayOf(Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE)

        fun grow(b: DoubleArray, x: Double, y: Double, w: Double, h: Double) {
            b[0] = min(b[0], x)
            b[1] = min(b[1], y)
            b[2] = max(b[2], x + w)
            b[3] = max(b[3], y + h)
        }

        @JvmStatic fun deserializeNBT(tag: CompoundTag): CoreModelBox {
            val box = CoreModelBox(tag.getString("id"), tag.getString("title"), tag.getInt("color"), tag.getDouble("posX"), tag.getDouble("posY"), tag.getDouble("width"), tag.getDouble("height"))
            box.note = tag.getString("note")
            if (tag.getBoolean("isCompoundFrame")) {
                box.boxKind = BoxKind.COMPOUND
                box.compoundGroupId = tag.getString("compoundGroupId")
            }
            box.legacySharedMachine = if (tag.getBoolean("isSharedMachineFrame")) Toggle.ON else Toggle.OFF
            if (tag.contains("nodes", Tag.TAG_LIST.toInt())) {
                val list = tag.getList("nodes", Tag.TAG_STRING.toInt())
                for (i in 0 until list.size) box.addNode(list.getString(i))
            }
            return box
        }
    }
}
