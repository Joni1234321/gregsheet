package com.gtceu.calcboard.core
import com.gtceu.calcboard.core.CoreModelGraph.ConnectionEdge
import com.gtceu.calcboard.core.CoreModelTypes.Ports.CrossPageTarget
import com.gtceu.calcboard.core.CoreModelTypes.RateBasis
import com.gtceu.calcboard.core.CoreModelTypes.Supply
import com.gtceu.calcboard.core.CoreStoragePages.Page
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import java.util.ArrayDeque
import java.util.Collections
import kotlin.math.max
import kotlin.math.min
/**
 * Junctions linked across pages. A source junction shares its flow over its wires and its links to other pages; each
 * linked junction then supplies what it was given. Pages are worked out source first; pages that link in a circle get nothing over those links.
 */
object CoreSolverWorkspace {
    @JvmRecord data class InterPageLink(val sourcePageId: String, val sourceNodeId: String, val targetPageId: String, val targetNodeId: String, val priority: Int, val fixedLimit: Double)

    @JvmRecord data class WorkspaceFlowResult(val topologicalOrder: List<String>, val circularPageIds: Set<String>, val circularNodeIds: Set<String>, val brokenLinkNodeIds: Set<String>, val starvedNodeIds: Set<String>, val allocatedRates: Map<String, Double>, val demandRates: Map<String, Double>) {
        fun hasCycles() = circularPageIds.isNotEmpty()
        fun isBroken(nodeId: String) = brokenLinkNodeIds.contains(nodeId)
        fun isCircular(nodeId: String) = circularNodeIds.contains(nodeId)
        fun isStarved(nodeId: String) = starvedNodeIds.contains(nodeId)
        fun getAllocatedRate(nodeId: String) = allocatedRates.getOrDefault(nodeId, 0.0)
        fun getDemandRate(nodeId: String) = demandRates.getOrDefault(nodeId, 0.0)
        companion object { @JvmField val EMPTY = WorkspaceFlowResult(listOf(), setOf(), setOf(), setOf(), setOf(), mapOf(), mapOf()) }
    }

    @JvmRecord data class SourceJunctionMetrics(val totalProduction: Double, val localDemand: Double, val remoteExport: Double, val totalUsage: Double, val availableSurplus: Double) { companion object { @JvmField val EMPTY = SourceJunctionMetrics(0.0, 0.0, 0.0, 0.0, 0.0) } }

    @JvmField @Volatile var lastResult = WorkspaceFlowResult.EMPTY
    @Volatile var lastPageMap: Map<String, Page> = mapOf()
    @Volatile var lastLinks: List<InterPageLink> = listOf()

    @JvmStatic fun calculateSourceJunctionMetrics(page: Page?, node: CoreModelNode?): SourceJunctionMetrics {
        if (page == null || node == null || page.graph == null) { return SourceJunctionMetrics.EMPTY }
        val made = calculateJunctionProduction(node, page.graph)
        val local = CoreSolver.portDemand(page.graph, node, 0, RateBasis.EFFECTIVE) + (if (node.isFixedDrain) node.externalDrainRate else 0.0)
        val used = local + node.allocatedExportRate
        return SourceJunctionMetrics(made, local, node.allocatedExportRate, used, if (made.isInfinite()) Double.POSITIVE_INFINITY else max(0.0, made - used))
    }

    @JvmStatic fun calculateJunctionProduction(node: CoreModelNode?, graph: CoreModelGraph?): Double = when {
        node == null -> 0.0
        node.isInfiniteSupply -> Double.POSITIVE_INFINITY
        node.isExternalSupply -> node.externalSupplyRate
        graph == null || graph.connections.none { it.toNodeId == node.id && it.inputIndex == 0 } -> 0.0
        else -> CoreSolverSummary.Eta.calculateNetInflowRate(graph, node, 0)
    }

    /** The highest wire priority after a node, looking through junctions on unprioritised wires. */
    @JvmStatic @JvmOverloads fun getOutgoingMaxPriority(graph: CoreModelGraph?, node: CoreModelNode?, seen: MutableSet<String> = HashSet()): Int {
        if (graph == null || node == null || !seen.add(node.id)) { return 0 }
        var best = 0
        for (e in graph.connections) {
            if (e.fromNodeId != node.id || e.outputIndex != 0) { continue }
            best = max(best, e.priority)
            val next = graph.findNodeById(e.toNodeId)
            if (next != null && next.isJunction && e.priority == 0) { best = max(best, getOutgoingMaxPriority(graph, next, seen)) }
        }
        return best
    }

    fun getPage(pageId: String?): Page? = if (pageId == null) null else lastPageMap[pageId] ?: CoreStorage.getInstance().pageManager.getPage(pageId).orElse(null)

    fun findPageIdForGraph(graph: CoreModelGraph?): String? {
        if (graph == null) { return null }
        return lastPageMap.entries.firstOrNull { it.value.graph === graph }?.key ?: CoreStorage.getInstance().pageManager.pages.firstOrNull { it.graph === graph }?.id
    }

    /** A source junction's links to other pages, as extra wires asking what each page needs. */
    fun virtualDemands(graph: CoreModelGraph, junction: CoreModelNode): Map<ConnectionEdge, Double> {
        if (junction.exportTargets.isEmpty() && lastLinks.isEmpty()) { return mapOf() }
        val pageId = findPageIdForGraph(graph)
        val out = LinkedHashMap<ConnectionEdge, Double>()
        val done = HashSet<String>()
        for (t in junction.exportTargets) {
            done.add(t.targetPageId)
            val dst = getPage(t.targetPageId)
            val consumer = findConsumerNode(dst, pageId, junction.id)
            val priority = if (consumer != null) max(t.priority, getOutgoingMaxPriority(dst!!.graph, consumer)) else t.priority
            val demand = if (consumer != null) lastResult.getDemandRate(consumer.id) else if (t.hasFixedLimit()) t.fixedLimit else 0.0
            out[ConnectionEdge(junction.id, 0, "__cross_page__:" + t.targetPageId, 0, t.fixedLimit, priority, 1.0)] = demand
        }
        for (link in lastLinks) {
            if (link.sourceNodeId != junction.id || link.sourcePageId != pageId || !done.add(link.targetPageId)) { continue }
            val dst = getPage(link.targetPageId)
            val consumer = if (dst == null) null else if (link.targetNodeId.isBlank()) findConsumerNode(dst, pageId, junction.id) else dst.graph.findNodeById(link.targetNodeId)
            out[ConnectionEdge(junction.id, 0, "__cross_page__:" + link.targetPageId, 0, link.fixedLimit, link.priority, 1.0)] = if (consumer != null) lastResult.getDemandRate(consumer.id) else 0.0
        }
        return out
    }

    @JvmStatic fun coordinate(): WorkspaceFlowResult = coordinate(CoreStorage.getInstance().pageManager.pages)

    @JvmStatic fun coordinate(pages: List<Page?>?): WorkspaceFlowResult {
        val pageMap = LinkedHashMap<String, Page>()
        if (pages != null) { for (p in pages) { if (p != null && p.id != null) { pageMap[p.id] = p } } }
        lastPageMap = Collections.unmodifiableMap(pageMap)
        val broken = HashSet<String>()
        val brokenPages = HashSet<String>()
        val links = collectLinks(pageMap, broken, brokenPages)
        lastLinks = Collections.unmodifiableList(links)
        if (links.isEmpty() && broken.isEmpty()) {
            if (lastResult.allocatedRates.isNotEmpty() || lastResult.demandRates.isNotEmpty()) { pageMap.values.forEach { resetRates(it) } }
            lastResult = WorkspaceFlowResult.EMPTY
            return lastResult
        }
        val involved = LinkedHashSet(brokenPages)
        for (l in links) {
            involved.add(l.sourcePageId)
            involved.add(l.targetPageId)
        }
        val next = involved.associateWithTo(LinkedHashMap<String, MutableSet<String>>()) { LinkedHashSet() }
        for (l in links) { next.getValue(l.sourcePageId).add(l.targetPageId) }
        val circular = HashSet<String>()
        val circularNodes = HashSet<String>()
        for (part in CoreSolver.stronglyConnected(involved, next)) {
            val only = part.first()
            if (part.size < 2 && !next.getValue(only).contains(only)) { continue }
            circular.addAll(part)
            for (l in links) {
                if (!part.contains(l.sourcePageId) || !part.contains(l.targetPageId)) { continue }
                circularNodes.add(l.sourceNodeId)
                if (!l.targetNodeId.isBlank()) { circularNodes.add(l.targetNodeId) }
            }
        }
        val order = order(involved, next, circular)
        for (id in involved) { resetRates(pageMap[id]) }
        val allocated = LinkedHashMap<String, Double>()
        val demands = LinkedHashMap<String, Double>()
        val starved = HashSet<String>()
        for (id in order) {
            val page = pageMap[id]
            if (page == null || page.graph == null) { continue }
            page.graph.setCachedSummary(CoreSolverSummary.computeSummary(page.graph))
            for (n in page.graph.nodes) { if (n.isJunction) { shareOut(page, n, pageMap, links, circular, broken, allocated, demands, starved) } }
        }
        for (id in circularNodes + broken) {
            allocated[id] = 0.0
            demands[id] = 0.0
        }
        lastResult = WorkspaceFlowResult(order, Collections.unmodifiableSet(circular), Collections.unmodifiableSet(circularNodes), Collections.unmodifiableSet(broken), Collections.unmodifiableSet(starved), Collections.unmodifiableMap(allocated), Collections.unmodifiableMap(demands))
        // Worked out again now that the source pages know what their links ask for.
        for (id in involved) {
            val page = pageMap[id]
            if (page != null && page.graph != null) { page.graph.setCachedSummary(CoreSolverSummary.computeSummary(page.graph)) }
        }
        return lastResult
    }

    /** Pages with every source before the pages it feeds; pages in a circle go last. */
    fun order(pages: Set<String>, next: Map<String, Set<String>>, circular: Set<String>): List<String> {
        val waiting = pages.associateWithTo(LinkedHashMap()) { 0 }
        next.forEach { (u, vs) -> vs.forEach { v -> if (!(circular.contains(u) && circular.contains(v))) { waiting.merge(v, 1) { a, b -> a + b } } } }
        val ready = ArrayDeque<String>()
        waiting.forEach { (p, n) -> if (n == 0) { ready.add(p) } }
        val order = ArrayList<String>()
        while (!ready.isEmpty()) {
            val u = ready.poll()
            order.add(u)
            for (v in next[u] ?: setOf()) {
                if (circular.contains(u) && circular.contains(v)) { continue }
                if (waiting.merge(v, -1) { a, b -> a + b } == 0) { ready.add(v) }
            }
        }
        for (p in pages) { if (!order.contains(p)) { order.add(p) } }
        return order
    }

    fun collectLinks(pageMap: Map<String, Page>, broken: MutableSet<String>, brokenPages: MutableSet<String>): MutableList<InterPageLink> {
        val links = ArrayList<InterPageLink>()
        for (page in pageMap.values) {
            if (page.graph == null) { continue }
            for (n in page.graph.nodes) {
                if (!n.isJunction) { continue }
                for (t in n.exportTargets) {
                    val dst = pageMap[t.targetPageId]
                    if (dst == null) {
                        broken.add(n.id)
                        brokenPages.add(page.id)
                        continue
                    }
                    val consumer = findConsumerNode(dst, page.id, n.id)
                    val priority = if (consumer != null && dst.graph != null) max(t.priority, getOutgoingMaxPriority(dst.graph, consumer)) else t.priority
                    links.add(InterPageLink(page.id, n.id, t.targetPageId, consumer?.id ?: "", priority, t.fixedLimit))
                }
                if (!n.isLinkedJunction || n.linkedSourcePageId.isBlank()) { continue }
                val src = pageMap[n.linkedSourcePageId]
                val srcNode = if (src == null) null else src.graph.findNodeById(n.linkedSourceNodeId)
                if (srcNode == null || !srcNode.isJunction) {
                    broken.add(n.id)
                    brokenPages.add(page.id)
                }
                else if (srcNode.exportTargets.none { it.targetPageId == page.id }) { links.add(InterPageLink(src!!.id, srcNode.id, page.id, n.id, getOutgoingMaxPriority(page.graph, n), 0.0)) }
            }
        }
        return links
    }

    /** Shares a source junction's flow over its own wires and its links, and hands each linked junction its part. */
    fun shareOut(page: Page, node: CoreModelNode, pageMap: Map<String, Page>, links: List<InterPageLink>, circular: Set<String>, broken: MutableSet<String>, allocated: MutableMap<String, Double>, demands: MutableMap<String, Double>, starved: MutableSet<String>) {
        val consumers = LinkedHashMap<CrossPageTarget, CoreModelNode>()
        val asked = LinkedHashMap<CrossPageTarget, Double>()
        for (t in node.exportTargets) {
            val dst = pageMap[t.targetPageId]
            if (dst == null) {
                broken.add(node.id)
                continue
            }
            val consumer = findConsumerNode(dst, page.id, node.id)
            val target = if (consumer != null && getOutgoingMaxPriority(dst.graph, consumer) > t.priority) CrossPageTarget(t.targetPageId, getOutgoingMaxPriority(dst.graph, consumer), t.fixedLimit) else t
            if (consumer != null) { link(node, consumer, target, consumers) }
            val inCircle = circular.contains(page.id) && circular.contains(t.targetPageId)
            if (inCircle && consumer != null) { consumer.asJunction().setAllocatedInputRate(0.0) }
            val demand = if (consumer == null || inCircle) 0.0 else demandOf(dst.graph, consumer)
            asked[target] = demand
            if (consumer != null && !inCircle) { demands[consumer.id] = demand }
        }
        for (l in links) {
            if (l.sourcePageId != page.id || l.sourceNodeId != node.id || pageMap[l.targetPageId] == null) { continue }
            val dst = pageMap.getValue(l.targetPageId)
            val consumer = (if (!l.targetNodeId.isBlank()) dst.graph.findNodeById(l.targetNodeId) else null) ?: findConsumerNode(dst, page.id, node.id) ?: continue
            val target = CrossPageTarget(l.targetPageId, max(l.priority, getOutgoingMaxPriority(dst.graph, consumer)), l.fixedLimit)
            if (asked.containsKey(target)) { continue }
            link(node, consumer, target, consumers)
            val demand = demandOf(dst.graph, consumer)
            asked[target] = demand
            demands[consumer.id] = demand
        }
        if (asked.isEmpty()) { return }
        val flow = CoreSolver.flow(page.graph)
        val total = flow.output(node, 0)
        var exported = 0.0
        val byWire = LinkedHashMap<ConnectionEdge, CrossPageTarget>()
        val virtual = LinkedHashMap<ConnectionEdge, Double>()
        asked.forEach { (t, d) ->
            val demand = max(0.0, d)
            val e = ConnectionEdge(node.id, 0, "__cross_page__:" + t.targetPageId, 0, if (t.hasFixedLimit()) min(demand, t.fixedLimit) else 0.0, t.priority, 1.0)
            byWire[e] = t
            virtual[e] = demand
        }
        val wires = ArrayList(flow.outs(node.id, 0))
        wires.addAll(virtual.keys)
        val shares = if (total <= 0.00001) mapOf() else flow.allocate(node, wires, total, virtual)
        for ((e, t) in byWire) {
            val share = if (circular.contains(page.id) && circular.contains(t.targetPageId)) 0.0 else shares.getOrDefault(e, 0.0)
            exported += shares.getOrDefault(e, 0.0)
            val consumer = consumers[t] ?: continue
            consumer.asJunction().setAllocatedInputRate(share)
            allocated[consumer.id] = share
            if (asked.getValue(t) > EPS && share < asked.getValue(t) - 0.001) { starved.add(consumer.id) }
        }
        node.asJunction().setAllocatedExportRate(exported)
    }

    fun link(source: CoreModelNode, consumer: CoreModelNode, target: CrossPageTarget, consumers: MutableMap<CrossPageTarget, CoreModelNode>) {
        consumers[target] = consumer
        val item = source.junctionIngredient
        if (consumer.isLinkedJunction && item != null && item != consumer.junctionIngredient) { consumer.bindJunctionIngredient(item.copy()) }
    }

    /** What a linked junction asks for: what follows it, or without limit when nothing but junctions follows it. */
    fun demandOf(graph: CoreModelGraph, consumer: CoreModelNode): Double {
        val demand = CoreSolver.demand(graph, consumer, 0)
        if (demand > EPS) { return demand }
        return if (openEnded(graph, consumer, HashSet())) Double.MAX_VALUE else 0.0
    }

    fun openEnded(graph: CoreModelGraph, n: CoreModelNode?, seen: MutableSet<String>): Boolean {
        if (n == null || !n.isJunction || n.isVoidSink || !seen.add(n.id)) { return false }
        val outs = graph.connections.filter { it.fromNodeId == n.id && it.outputIndex == 0 }
        return outs.isEmpty() || outs.any { openEnded(graph, graph.findNodeById(it.toNodeId), seen) }
    }

    /** The linked junction on a page that takes from this source junction; one without a source node set is a fallback. */
    fun findConsumerNode(page: Page?, srcPageId: String?, srcNodeId: String?): CoreModelNode? {
        if (page == null || page.graph == null) { return null }
        var fallback: CoreModelNode? = null
        for (n in page.graph.nodes) {
            if (!n.isJunction || n.supplyMode != Supply.LINKED_JUNCTION) { continue }
            if (!srcPageId.isNullOrBlank() && srcPageId != n.linkedSourcePageId) { continue }
            val linked = n.linkedSourceNodeId
            if (srcNodeId.isNullOrBlank() || srcNodeId == linked) { return n }
            if (linked.isNullOrBlank() && fallback == null) { fallback = n }
        }
        return fallback
    }

    fun resetRates(page: Page?) {
        if (page == null || page.graph == null) { return }
        for (n in page.graph.nodes) {
            if (!n.isJunction) { continue }
            if (n.isLinkedJunction) { n.asJunction().setAllocatedInputRate(0.0) }
            n.asJunction().setAllocatedExportRate(0.0)
        }
    }
}
