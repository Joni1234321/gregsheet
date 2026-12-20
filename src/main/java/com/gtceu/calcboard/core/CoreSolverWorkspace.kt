package com.gtceu.calcboard.core
import com.gtceu.calcboard.core.CoreModelGraph.ConnectionEdge
import com.gtceu.calcboard.core.CoreModelNode.Naming
import com.gtceu.calcboard.core.CoreModelNode.PortOrigin
import com.gtceu.calcboard.core.CoreModelRecipe.Stack
import com.gtceu.calcboard.core.CoreModelTypes.Ports.CrossPageTarget
import com.gtceu.calcboard.core.CoreModelTypes.PowerFlow
import com.gtceu.calcboard.core.CoreModelTypes.RateBasis
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Supply
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreStoragePages.Page
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import java.util.ArrayDeque
import java.util.Collections
import java.util.Optional
import java.util.UUID
import kotlin.math.abs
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
        companion object { val EMPTY = WorkspaceFlowResult(listOf(), setOf(), setOf(), setOf(), setOf(), mapOf(), mapOf()) }
    }

    @JvmRecord data class SourceJunctionMetrics(val totalProduction: Double, val localDemand: Double, val remoteExport: Double, val totalUsage: Double, val availableSurplus: Double) { companion object { val EMPTY = SourceJunctionMetrics(0.0, 0.0, 0.0, 0.0, 0.0) } }

    @Volatile var lastResult = WorkspaceFlowResult.EMPTY
    @Volatile var lastPageMap: Map<String, Page> = mapOf()
    @Volatile var lastLinks: List<InterPageLink> = listOf()

    fun calculateSourceJunctionMetrics(page: Page?, node: CoreModelNode?): SourceJunctionMetrics {
        if (page == null || node == null || page.graph == null) { return SourceJunctionMetrics.EMPTY }
        val made = calculateJunctionProduction(node, page.graph)
        val local = CoreSolver.portDemand(page.graph, node, 0, RateBasis.EFFECTIVE) + (if (node.isFixedDrain) node.externalDrainRate else 0.0)
        val used = local + node.allocatedExportRate
        return SourceJunctionMetrics(made, local, node.allocatedExportRate, used, if (made.isInfinite()) Double.POSITIVE_INFINITY else max(0.0, made - used))
    }

    fun calculateJunctionProduction(node: CoreModelNode?, graph: CoreModelGraph?): Double = when {
        node == null -> 0.0
        node.isInfiniteSupply -> Double.POSITIVE_INFINITY
        node.isExternalSupply -> node.externalSupplyRate
        graph == null || graph.connections.none { it.toNodeId == node.id && it.inputIndex == 0 } -> 0.0
        else -> CoreSolverSummary.Eta.calculateNetInflowRate(graph, node, 0)
    }

    /** The highest wire priority after a node, looking through junctions on unprioritised wires. */
    fun getOutgoingMaxPriority(graph: CoreModelGraph?, node: CoreModelNode?, seen: MutableSet<String> = HashSet()): Int {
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

/**
 * Compound modules: packing machines into one card, keeping its slots in step with its page, and unpacking it.
 * A module's slots are its page's Overview: what the page needs from outside comes in, what is left over goes out.
 */
object CoreSolverModules {
    /** How many module pages this page sits inside. */
    fun nestingDepth(page: Page?): Int {
        val visited = hashSetOf(page?.id)
        return generateSequence(page?.parentPageId) { CoreStorage.PageRegistry.resolvePage(it)?.parentPageId }.takeWhile { it.isNotEmpty() && visited.add(it) }.count()
    }

    fun removeModuleSubPageSafely(subPageId: String?) { if (!subPageId.isNullOrEmpty()) { CoreStorage.PageRegistry.removeModuleSubPage(subPageId) } }

    /** Groups selected nodes (or all nodes if targetNodeIds is null/empty) into a single Compound Module node. */
    @JvmStatic @JvmOverloads fun groupIntoModule(graph: CoreModelGraph?, targetNodeIds: Set<String>?, moduleName: String?, primaryBox: CoreModelBox? = null): CoreModelNode? {
        if (graph == null) { return null }
        val parentPage = CoreStorage.PageRegistry.findPageForGraph(graph)
        if (nestingDepth(parentPage) >= 3) { return null }
        val module = pack(graph, graph.nodes.filter { targetNodeIds.isNullOrEmpty() || it.id in targetNodeIds }, moduleName, primaryBox, Toggle.ON) ?: return null
        val subPageId = UUID.randomUUID().toString()
        module.subPageId = subPageId
        CoreStorage.PageRegistry.addModuleSubPage(subPageId, module.name, module.subGraph, parentPage?.id ?: "", module.id)
        return module
    }

    /** A module that only lives for one calculation, used by Balance on a Box. It gets no page of its own. */
    fun compressToVirtualModule(graph: CoreModelGraph?, targetNodeIds: Set<String>?, moduleName: String?) = if (graph == null || targetNodeIds.isNullOrEmpty()) null else pack(graph, graph.nodes.filter { it.id in targetNodeIds }, moduleName, null, Toggle.OFF)

    /** Replaces the nodes with one module card; crossing wires move to the slot with their item. */
    fun pack(graph: CoreModelGraph, nodes: List<CoreModelNode>, moduleName: String?, primaryBox: CoreModelBox?, takeBoxes: Toggle): CoreModelNode? {
        if (nodes.isEmpty()) { return null }
        CoreSolverSummary.computeSummary(graph)
        val selected = nodes.mapTo(HashSet()) { it.id }
        val subGraph = CoreModelGraph()
        for (n in nodes) { subGraph.addNode(n) }
        for (e in graph.connections) { if (e.fromNodeId in selected && e.toNodeId in selected) { subGraph.addConnection(e) } }
        // Java's trim: only characters up to a space count as blank.
        val module = CoreModelNode.create(moduleName?.trim { it <= ' ' }?.ifEmpty { null } ?: "Compound Module", 20.0, 1.0, Voltage.LV)
        module.setModule(Toggle.ON)
        module.subGraph = subGraph
        module.setPos(nodes.sumOf { it.posX } / nodes.size, nodes.sumOf { it.posY } / nodes.size)
        syncModulePortsFromSubGraph(module, subGraph)
        if (takeBoxes == Toggle.ON) { transferBoxesAndNotes(graph, subGraph, primaryBox, nodes, selected) }
        val outside = graph.connections.mapNotNull { e ->
            val toInside = e.toNodeId in selected
            when {
                e.fromNodeId in selected == toInside -> e.takeIf { !toInside }
                toInside -> port(graph, e, module.inputs)?.let { ConnectionEdge(e.fromNodeId, e.outputIndex, module.id, it, e.fixedFlowLimit, e.priority, e.weight) }
                else -> port(graph, e, module.outputs)?.let { ConnectionEdge(module.id, it, e.toNodeId, e.inputIndex, e.fixedFlowLimit, e.priority, e.weight) }
            }
        }
        for (n in nodes) { graph.removeNode(n) }
        graph.addNode(module)
        graph.clearConnections()
        graph.addConnections(outside)
        return module
    }

    /** The module slot for the item a wire carries (the source's slot, or the target's when the source is a junction), or null. */
    fun port(graph: CoreModelGraph, e: ConnectionEdge, slots: List<Stack?>): Int? {
        val item = graph.findNodeById(e.fromNodeId)?.takeIf { !it.isJunction }?.outputs?.getOrNull(e.outputIndex) ?: graph.findNodeById(e.toNodeId)?.takeIf { !it.isJunction }?.inputs?.getOrNull(e.inputIndex)
        return slots.indexOf(item).takeIf { it >= 0 }
    }

    /** Moves the Boxes around the packed machines (the given one, else the tightest Box holding only them) and the notes in them onto the module's page. */
    fun transferBoxesAndNotes(graph: CoreModelGraph, subGraph: CoreModelGraph, primaryBox: CoreModelBox?, nodes: List<CoreModelNode>, selected: Set<String>) {
        val candidates = if (primaryBox != null) graph.boxes else graph.boxes.filter { b -> b.getEnclosedNodes(graph).let { it.isNotEmpty() && it.all { n -> n.id in selected } } }
        val outer = primaryBox ?: candidates.minByOrNull { it.width * it.height }
        val boxes = listOfNotNull(outer) + candidates.filter { outer != null && it != outer && inside(it, outer, 5.0) }
        val minX = nodes.minOf { it.posX }
        val minY = nodes.minOf { it.posY }
        val maxX = nodes.maxOf { it.posX + it.cardWidth }
        val maxY = nodes.maxOf { it.posY + it.displayHeight }
        val notes = HashSet<CoreModelBox.Note>()
        for (b in boxes) { notes.addAll(b.getEnclosedNotes(graph)) }
        notes.addAll(graph.stickyNotes.filter { it.posX >= minX - 10 && it.posY >= minY - 10 && it.posX + it.width <= maxX + 10 && it.posY + it.height <= maxY + 10 })
        for (b in boxes) {
            graph.removeBox(b)
            subGraph.addBox(b)
        }
        for (n in notes) {
            graph.removeStickyNote(n)
            subGraph.addStickyNote(n)
        }
    }

    fun inside(a: CoreModelBox, b: CoreModelBox, margin: Double) = a.posX >= b.posX - margin && a.posY >= b.posY - margin && a.posX + a.width <= b.posX + b.width + margin && a.posY + a.height <= b.posY + b.height + margin
    fun syncModulePortsFromSubPage(module: CoreModelNode?, subPage: Page?) { if (module != null && subPage != null) { syncModule(CoreStorage.PageRegistry.resolvePage(subPage.parentPageId)?.graph, module, subPage.graph) } }

    /** Refreshes the module's slots from its page and keeps the parent page's wires on their items. */
    @JvmStatic fun syncModule(parentGraph: CoreModelGraph?, module: CoreModelNode, subGraph: CoreModelGraph?) {
        val inputsBefore = module.inputs.toList()
        val outputsBefore = module.outputs.toList()
        syncModulePortsFromSubGraph(module, subGraph)
        if (parentGraph != null) { rewireMovedModulePorts(parentGraph, module, inputsBefore, outputsBefore) }
    }

    /** Saves from when modules had pin cards: the pins are dropped on load, so the module's slots point at missing nodes. */
    fun pointsAtMissingNodes(module: CoreModelNode, subGraph: CoreModelGraph) = (module.moduleInputOrigins + module.moduleOutputOrigins).flatten().any { subGraph.findNodeById(it.internalNodeId) == null }

    /** Refreshes the module card on the parent page after its page changed. */
    fun syncParentModule(subPage: Page?) {
        if (subPage == null || !subPage.isModuleSubPage) { return }
        val parent = CoreStorage.PageRegistry.resolvePage(subPage.parentPageId) ?: return
        syncModulePortsFromSubPage(parent.graph.findNodeById(subPage.parentModuleNodeId), subPage)
    }

    /** Slots follow the page. Parent wires stay on the slot with their item, or go when it is gone. */
    fun rewireMovedModulePorts(parentGraph: CoreModelGraph, module: CoreModelNode, inputsBefore: List<Stack>, outputsBefore: List<Stack>) {
        val edges = parentGraph.connections.toList()
        val rewired = edges.mapNotNull { e ->
            val inputIndex = if (e.toNodeId == module.id) movedPort(e.inputIndex, inputsBefore, module.inputs) else e.inputIndex
            val outputIndex = if (e.fromNodeId == module.id) movedPort(e.outputIndex, outputsBefore, module.outputs) else e.outputIndex
            if (inputIndex < 0 || outputIndex < 0) null else ConnectionEdge(e.fromNodeId, outputIndex, e.toNodeId, inputIndex, e.fixedFlowLimit, e.priority, e.weight)
        }
        if (rewired == edges) { return }
        parentGraph.clearConnections()
        parentGraph.addConnections(rewired)
    }

    fun movedPort(i: Int, before: List<Stack>, after: List<Stack>) = before.getOrNull(i)?.let { after.indexOf(it) } ?: -1

    /**
     * Sets the module's slots from its page: inputs are what the page needs from outside, outputs what is left over
     * (voided slots excluded), as the Overview shows them. Slots already on the card keep their place.
     */
    fun syncModulePortsFromSubGraph(module: CoreModelNode?, subGraph: CoreModelGraph?) {
        if (module == null || subGraph == null) { return }
        val summary = CoreSolverSummary.computeSummaryPreservingEfficiencies(subGraph)
        val inputs = slotOrder(module.inputs, summary.rawInputs, subGraph, Side.INPUT)
        val outputs = slotOrder(module.outputs, summary.netOutputs, subGraph, Side.OUTPUT)
        module.inputs.clear()
        module.moduleInputOrigins.clear()
        for (s in inputs) {
            module.addInput(slot(s, summary.rawInputs.getValue(s)))
            module.moduleInputOrigins.add(origins(subGraph, s, Side.INPUT))
        }
        module.outputs.clear()
        module.moduleOutputOrigins.clear()
        for (s in outputs) {
            module.addOutput(slot(s, summary.netOutputs.getValue(s)))
            module.moduleOutputOrigins.add(origins(subGraph, s, Side.OUTPUT))
        }
        module.containedMachineCount = summary.totalMachineCount
        module.baseEUt = max(1.0, abs(summary.totalEUt))
        module.setGenerator(if (summary.totalEUt < -0.001) PowerFlow.GENERATOR else PowerFlow.CONSUMER)
        module.targetTier = summary.highestVoltageTier
        applyAutoName(module, module.dedicatedSubPage)
    }

    /** A module nobody renamed is called after what it takes in and makes, and so is its page (null while it has none). */
    fun applyAutoName(module: CoreModelNode, page: Page?) {
        val name = autoName(module)
        if (module.naming == Naming.CUSTOM || name.isEmpty()) { return }
        module.name = name
        page?.setName(name)
    }

    /** "Raw Iron → Iron Dust": main input and output, items first, then biggest rate. */
    fun autoName(module: CoreModelNode): String {
        val i = main(module.inputs).orElse(null)?.displayName ?: ""
        val o = main(module.outputs).orElse(null)?.displayName ?: ""
        return if (i.isEmpty() || o.isEmpty()) i + o else "$i → $o"
    }

    /** The slot a module is mostly about: items before fluids, then the biggest rate. */
    fun main(slots: List<Stack>): Optional<Stack> = Optional.ofNullable(slots.maxWithOrNull(compareBy({ !it.isFluid }, { it.amount })))

    /** A name typed for a module or for its page goes to both, and stays when the module changes. */
    fun rename(module: CoreModelNode, name: String) {
        module.name = name
        module.naming = Naming.CUSTOM
        module.dedicatedSubPage?.setName(name)
    }

    /** Items already on the card first, then new ones in the order the page's machines list them. */
    fun slotOrder(current: List<Stack>, rates: Map<Stack, Double>, subGraph: CoreModelGraph, side: Side) = ((current + subGraph.nodes.flatMap { if (side == Side.INPUT) it.inputs else it.outputs }).filter { it in rates } + rates.keys).distinct()
    fun slot(stack: Stack, ratePerSecond: Double) = stack.withAmount(ratePerSecond).apply { chance = 1.0; tierChanceBoost = 0.0 }

    /** The machine slots behind a module slot, so Unpack can rewire them. */
    fun origins(subGraph: CoreModelGraph, stack: Stack, side: Side) = subGraph.nodes.filter { !it.isJunction }.flatMapTo(ArrayList()) { n ->
        val input = side == Side.INPUT
        val slots = if (input) n.inputs else n.outputs
        slots.indices.filter { i -> stack == slots[i] && (input || !n.portVisibility.isOutputPortVoided(i)) }.filter { i ->
            val rate = if (input) n.getInputSlotRate(i, RateBasis.NOMINAL) else n.getOutputSlotRate(i, RateBasis.NOMINAL)
            val stats = if (input) CoreSolverSummary.getInputPortStats(subGraph, n, i) else CoreSolverSummary.getOutputPortStats(subGraph, n, i)
            rate - stats.connectedRate > EPS
        }.map { PortOrigin(n.id, it) }
    }

    /** The module's own page graph, from the card or else from the page list. */
    fun pageGraph(module: CoreModelNode): CoreModelGraph? = if (module.subGraph != null || module.subPageId.isEmpty()) module.subGraph else CoreStorage.PageRegistry.resolvePage(module.subPageId)?.graph

    /** Expands a Compound Module back into its constituent sub-graph nodes, Boxes, and N:N connections. */
    @JvmStatic fun expandModule(graph: CoreModelGraph?, module: CoreModelNode?): Boolean {
        if (graph == null || module == null || !module.isModule) { return false }
        val subGraph = module.subGraph?.takeIf { it.nodes.isNotEmpty() } ?: return false
        removeModuleSubPageSafely(module.subPageId)
        val nodes = subGraph.nodes
        val offsetX = module.posX - nodes.sumOf { it.posX } / nodes.size
        val offsetY = module.posY - nodes.sumOf { it.posY } / nodes.size
        val scale = module.machineCount
        val rewired = graph.connections.flatMap { e ->
            when (module.id) {
                e.toNodeId -> module.moduleInputOrigins.getOrNull(e.inputIndex).orEmpty().map { ConnectionEdge(e.fromNodeId, e.outputIndex, it.internalNodeId, it.internalPortIndex, e.fixedFlowLimit, e.priority, e.weight) }
                e.fromNodeId -> module.moduleOutputOrigins.getOrNull(e.outputIndex).orEmpty().map { ConnectionEdge(it.internalNodeId, it.internalPortIndex, e.toNodeId, e.inputIndex, e.fixedFlowLimit, e.priority, e.weight) }
                else -> listOf(e)
            }
        }
        graph.removeNode(module)
        for (n in nodes) {
            n.setPos(n.posX + offsetX, n.posY + offsetY)
            if (scale > 0.0 && abs(scale - 1.0) > 1e-6) { n.machineCount *= scale }
            graph.addNode(n)
        }
        graph.clearConnections()
        graph.addConnections(rewired + subGraph.connections)
        for (b in subGraph.boxes) {
            b.moveBy(offsetX, offsetY)
            graph.addBox(b)
        }
        for (note in subGraph.stickyNotes) {
            note.moveBy(offsetX, offsetY)
            graph.addStickyNote(note)
        }
        return true
    }
}
