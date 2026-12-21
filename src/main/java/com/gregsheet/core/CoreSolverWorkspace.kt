package com.gregsheet.core
import com.gregsheet.core.CoreModelGraph.ConnectionEdge
import com.gregsheet.core.CoreModelNode.Naming
import com.gregsheet.core.CoreModelNode.PortOrigin
import com.gregsheet.core.CoreModelRecipe.Stack
import com.gregsheet.core.CoreStoragePages.Page
import com.gregsheet.core.Ports.CrossPageTarget
import java.util.ArrayDeque
import java.util.Collections
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
/**
 * Junctions linked across pages. A source junction shares its flow over its wires and its links to other pages; each
 * linked junction then supplies what it was given. Pages are worked out source first; pages that link in a circle get nothing over those links.
 */
object CoreSolverWorkspace {
    data class InterPageLink(val sourcePageId: String, val sourceNodeId: String, val targetPageId: String, val targetNodeId: String, val priority: Int,
        val fixedLimit: Double)

    data class WorkspaceFlowResult(val topologicalOrder: List<String>, val circularPageIds: Set<String>, val circularNodeIds: Set<String>,
        val brokenLinkNodeIds: Set<String>, val starvedNodeIds: Set<String>, val allocatedRates: Map<String, Double>, val demandRates: Map<String, Double>) {
        fun isBroken(nodeId: String) = brokenLinkNodeIds.contains(nodeId)
        fun isCircular(nodeId: String) = circularNodeIds.contains(nodeId)
        fun isStarved(nodeId: String) = starvedNodeIds.contains(nodeId)
        fun getDemandRate(nodeId: String) = demandRates.getOrDefault(nodeId, 0.0)
        companion object { val EMPTY = WorkspaceFlowResult(listOf(), setOf(), setOf(), setOf(), setOf(), mapOf(), mapOf()) }
    }

    data class SourceJunctionMetrics(val totalProduction: Double, val localDemand: Double, val remoteExport: Double, val totalUsage: Double,
        val availableSurplus: Double) {
        companion object { val EMPTY = SourceJunctionMetrics(0.0, 0.0, 0.0, 0.0, 0.0) }
    }

    @Volatile var lastResult = WorkspaceFlowResult.EMPTY
    @Volatile var lastPageMap: Map<String, Page> = mapOf()
    @Volatile var lastLinks: List<InterPageLink> = listOf()

    fun calculateSourceJunctionMetrics(page: Page, node: CoreModelNode): SourceJunctionMetrics {
        val made = calculateJunctionProduction(node, page.graph)
        val local = CoreSolver.portDemand(page.graph, node, 0, RateBasis.EFFECTIVE) + (if (node.isFixedDrain) node.externalDrainRate else 0.0)
        val used = local + node.allocatedExportRate
        return SourceJunctionMetrics(made, local, node.allocatedExportRate, used, if (made.isInfinite()) Double.POSITIVE_INFINITY else max(0.0, made - used))
    }

    fun calculateJunctionProduction(node: CoreModelNode, graph: CoreModelGraph): Double = when {
        node.isInfiniteSupply -> Double.POSITIVE_INFINITY
        node.isExternalSupply -> node.externalSupplyRate
        graph.connections.none { it.toNodeId == node.id && it.inputIndex == 0 } -> 0.0
        else -> CoreSolverSummary.Eta.calculateNetInflowRate(graph, node, 0)
    }

    /** The highest wire priority after a node, looking through junctions on unprioritised wires. */
    fun getOutgoingMaxPriority(graph: CoreModelGraph, node: CoreModelNode, seen: MutableSet<String> = HashSet()): Int {
        if (!seen.add(node.id)) { return 0 }
        var best = 0
        for (e in graph.connections) {
            if (e.fromNodeId != node.id || e.outputIndex != 0) { continue }
            best = max(best, e.priority)
            val next = graph.findNodeById(e.toNodeId)
            if (next != null && next.isJunction && e.priority == 0) { best = max(best, getOutgoingMaxPriority(graph, next, seen)) }
        }
        return best
    }

    fun getPage(pageId: String?): Page? = if (pageId == null) null else lastPageMap[pageId] ?: CoreStorage.pageManager.getPage(pageId).orElse(null)

    fun findPageIdForGraph(graph: CoreModelGraph): String? {
        return lastPageMap.entries.firstOrNull { it.value.graph === graph }?.key ?: CoreStorage.pageManager.pages.firstOrNull { it.graph === graph }?.id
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
            val demand = when {
                consumer != null -> lastResult.getDemandRate(consumer.id)
                t.hasFixedLimit() -> t.fixedLimit
                else -> 0.0
            }
            out[ConnectionEdge(junction.id, 0, "__cross_page__:" + t.targetPageId, 0, t.fixedLimit, priority, 1.0)] = demand
        }
        for (link in lastLinks) {
            if (link.sourceNodeId != junction.id || link.sourcePageId != pageId || !done.add(link.targetPageId)) { continue }
            val dst = getPage(link.targetPageId)
            val consumer = when {
                dst == null -> null
                link.targetNodeId.isBlank() -> findConsumerNode(dst, pageId, junction.id)
                else -> dst.graph.findNodeById(link.targetNodeId)
            }
            out[ConnectionEdge(junction.id, 0, "__cross_page__:" + link.targetPageId, 0, link.fixedLimit, link.priority,
                1.0)] = if (consumer != null) lastResult.getDemandRate(consumer.id) else 0.0
        }
        return out
    }

    fun coordinate(): WorkspaceFlowResult = coordinate(CoreStorage.pageManager.pages)

    fun coordinate(pages: List<Page?>?): WorkspaceFlowResult {
        val pageMap = LinkedHashMap<String, Page>()
        if (pages != null) { for (p in pages) { if (p != null) { pageMap[p.id] = p } } }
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
        val sharing = Sharing(pageMap, links, circular, broken)
        for (id in order) {
            val page = pageMap[id]
            if (page == null) { continue }
            page.graph.cachedSummary = CoreSolverSummary.computeSummary(page.graph)
            for (n in page.graph.nodes) { if (n.isJunction) { sharing.shareOut(page, n) } }
        }
        for (id in circularNodes + broken) {
            sharing.allocated[id] = 0.0
            sharing.demands[id] = 0.0
        }
        lastResult = WorkspaceFlowResult(order, Collections.unmodifiableSet(circular), Collections.unmodifiableSet(circularNodes),
            Collections.unmodifiableSet(broken), Collections.unmodifiableSet(sharing.starved), Collections.unmodifiableMap(sharing.allocated),
            Collections.unmodifiableMap(sharing.demands))
        // Worked out again now that the source pages know what their links ask for.
        for (id in involved) {
            val page = pageMap[id]
            if (page != null) { page.graph.cachedSummary = CoreSolverSummary.computeSummary(page.graph) }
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
                    val priority = if (consumer != null) max(t.priority, getOutgoingMaxPriority(dst.graph, consumer)) else t.priority
                    links.add(InterPageLink(page.id, n.id, t.targetPageId, consumer?.id ?: "", priority, t.fixedLimit))
                }
                if (!n.isLinkedJunction || n.linkedSourcePageId.isBlank()) { continue }
                val src = pageMap[n.linkedSourcePageId]
                val srcNode = if (src == null) null else src.graph.findNodeById(n.linkedSourceNodeId)
                if (srcNode == null || !srcNode.isJunction) {
                    broken.add(n.id)
                    brokenPages.add(page.id)
                }
                else if (srcNode.exportTargets.none { it.targetPageId == page.id }) {
                    links.add(InterPageLink(src!!.id, srcNode.id, page.id, n.id, getOutgoingMaxPriority(page.graph, n), 0.0))
                }
            }
        }
        return links
    }

    /**
     * Sharing flow out over the links between pages: what it works with, and what each linked junction got (allocated), asked for (demands) or lacks (starved).
     */
    class Sharing(val pageMap: Map<String, Page>, val links: List<InterPageLink>, val circular: Set<String>, val broken: MutableSet<String>) {
        val allocated = LinkedHashMap<String, Double>()
        val demands = LinkedHashMap<String, Double>()
        val starved = HashSet<String>()

        /** Shares a source junction's flow over its own wires and its links, and hands each linked junction its part. */
        fun shareOut(page: Page, node: CoreModelNode) {
            val consumers = LinkedHashMap<CrossPageTarget, CoreModelNode>()
            val asked = LinkedHashMap<CrossPageTarget, Double>()
            for (t in node.exportTargets) {
                val dst = pageMap[t.targetPageId]
                if (dst == null) {
                    broken.add(node.id)
                    continue
                }
                val consumer = findConsumerNode(dst, page.id, node.id)
                val target =
                    if (consumer != null && getOutgoingMaxPriority(dst.graph, consumer) > t.priority) {
                        CrossPageTarget(t.targetPageId, getOutgoingMaxPriority(dst.graph, consumer), t.fixedLimit)
                    }
                    else t
                if (consumer != null) { link(node, consumer, target, consumers) }
                val inCircle = circular.contains(page.id) && circular.contains(t.targetPageId)
                if (inCircle && consumer != null) { consumer.asJunction().allocatedInputRate = 0.0 }
                val demand = if (consumer == null || inCircle) 0.0 else demandOf(dst.graph, consumer)
                asked[target] = demand
                if (consumer != null && !inCircle) { demands[consumer.id] = demand }
            }
            for (l in links) {
                if (l.sourcePageId != page.id || l.sourceNodeId != node.id || pageMap[l.targetPageId] == null) { continue }
                val dst = pageMap.getValue(l.targetPageId)
                val consumer = (if (!l.targetNodeId.isBlank()) dst.graph.findNodeById(l.targetNodeId) else null) ?: findConsumerNode(dst, page.id,
                    node.id) ?: continue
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
                val e = ConnectionEdge(node.id, 0, "__cross_page__:" + t.targetPageId, 0, if (t.hasFixedLimit()) min(demand, t.fixedLimit) else 0.0, t.priority,
                    1.0)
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
                consumer.asJunction().allocatedInputRate = share
                allocated[consumer.id] = share
                if (asked.getValue(t) > EPS && share < asked.getValue(t) - 0.001) { starved.add(consumer.id) }
            }
            node.asJunction().allocatedExportRate = exported
        }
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
        if (page == null) { return null }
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
        if (page == null) { return }
        for (n in page.graph.nodes) {
            if (!n.isJunction) { continue }
            if (n.isLinkedJunction) { n.asJunction().allocatedInputRate = 0.0 }
            n.asJunction().allocatedExportRate = 0.0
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
        return generateSequence(page?.parentPageId) { CoreStorage.PageRegistry.resolvePage(it)?.parentPageId }.takeWhile { it.isNotEmpty() && visited.add(it) }
            .count()
    }

    /** Removes a module's page unless a card still uses it. */
    fun removeModuleSubPageSafely(subPageId: String?) {
        if (!subPageId.isNullOrEmpty() && users(subPageId).isEmpty()) { CoreStorage.PageRegistry.removeModuleSubPage(subPageId) }
    }

    /** Every card of a module, with the page it is on. A module's cards all show the one module page. */
    fun users(subPageId: String): List<Pair<Page, CoreModelNode>> =
        CoreStorage.pageManager.pages.flatMap { p -> p.graph.nodes.filter { it.isModule && it.subPageId == subPageId }.map { p to it } }

    /** Whether the module [inner] is used on [page], directly or inside a module there. A module can't go on a page it holds, or on its own. */
    fun holds(page: Page, inner: Page, seen: MutableSet<String> = HashSet()): Boolean = page.id == inner.id || (seen.add(page.id)
        && page.graph.nodes.any { n -> n.isModule && n.dedicatedSubPage?.let { holds(it, inner, seen) } == true })

    /** A new card for a module from the Modules list, named as the module is. */
    fun card(page: Page, naming: Naming = if (page.naming == Naming.AUTO) Naming.AUTO else Naming.CUSTOM): CoreModelNode {
        val module = CoreModelNode.create(page.name, 20.0, 1.0, Voltage.LV)
        module.setModule(Toggle.ON)
        module.subPageId = page.id
        module.naming = naming
        syncModulePortsFromSubGraph(module, page.graph)
        if (autoName(module) == page.name) { module.naming = Naming.AUTO }
        return module
    }

    /** A card that is never placed, for what the left panel shows of a module or page: its product, tier and size. Kept until the page changes; it renames nothing. */
    fun sample(page: Page) = page.graph.moduleSample ?: card(page, Naming.CUSTOM).also { page.graph.moduleSample = it }

    /** Groups selected nodes (or all nodes if targetNodeIds is null/empty) into a single Compound Module node. */
    fun groupIntoModule(graph: CoreModelGraph, targetNodeIds: Set<String>?, moduleName: String?): CoreModelNode? {
        val parentPage = CoreStorage.PageRegistry.findPageForGraph(graph)
        if (nestingDepth(parentPage) >= 3) { return null }
        val module = pack(graph, graph.nodes.filter { targetNodeIds.isNullOrEmpty() || it.id in targetNodeIds }, moduleName) ?: return null
        val subPageId = UUID.randomUUID().toString()
        module.subPageId = subPageId
        CoreStorage.PageRegistry.addModuleSubPage(subPageId, module.name, module.subGraph, parentPage?.id ?: "", module.id)
        return module
    }

    /** Replaces the nodes with one module card; crossing wires move to the slot with their item. */
    fun pack(graph: CoreModelGraph, nodes: List<CoreModelNode>, moduleName: String?): CoreModelNode? {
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
        val outside = graph.connections.mapNotNull { e ->
            val toInside = e.toNodeId in selected
            when {
                e.fromNodeId in selected == toInside -> e.takeIf { !toInside }
                toInside -> port(graph, e, module.inputs)?.let {
                    ConnectionEdge(e.fromNodeId, e.outputIndex, module.id, it, e.fixedFlowLimit, e.priority, e.weight)
                }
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
        val item = graph.findNodeById(e.fromNodeId)?.takeIf { !it.isJunction }?.outputs?.getOrNull(e.outputIndex) ?: graph.findNodeById(e.toNodeId)
            ?.takeIf { !it.isJunction }?.inputs?.getOrNull(e.inputIndex)
        return slots.indexOf(item).takeIf { it >= 0 }
    }

    /** Refreshes the module's slots from its page and keeps the parent page's wires on their items. */
    fun syncModule(parentGraph: CoreModelGraph?, module: CoreModelNode, subGraph: CoreModelGraph) {
        val inputsBefore = module.inputs.toList()
        val outputsBefore = module.outputs.toList()
        syncModulePortsFromSubGraph(module, subGraph)
        if (parentGraph != null) { rewireMovedModulePorts(parentGraph, module, inputsBefore, outputsBefore) }
    }

    /**
     * Saves from when modules had pin cards: the pins are dropped on load, so the module's slots point at missing nodes. Or a card whose slots were
     * saved several times over (a mistake of 2026-12-21).
     */
    fun pointsAtMissingNodes(module: CoreModelNode, subGraph: CoreModelGraph) =
        (module.moduleInputOrigins + module.moduleOutputOrigins).flatten().any { subGraph.findNodeById(it.internalNodeId) == null }
            || module.inputs.distinct().size < module.inputs.size || module.outputs.distinct().size < module.outputs.size

    /** Refreshes every card of a module, on every page, after its page changed; a module one of those cards sits in follows, and so on outward. */
    fun syncParentModule(subPage: Page?, seen: MutableSet<String> = HashSet()) {
        if (subPage == null || !subPage.isModuleSubPage || !seen.add(subPage.id)) { return }
        for (page in syncCards(subPage)) { syncParentModule(page, seen) }
    }

    /** Refreshes the cards of one module and returns the pages they are on. */
    fun syncCards(subPage: Page): List<Page> {
        val users = users(subPage.id)
        // With no card to name it by, a card made for the moment names the page.
        if (users.isEmpty() && subPage.naming == Naming.AUTO) { card(subPage) }
        for ((page, module) in users) {
            syncModule(page.graph, module, subPage.graph)
            page.graph.markSummaryDirty()
        }
        return users.map { it.first }.distinct()
    }

    /** Refreshes every module's cards, innermost modules first. Machine speeds are not saved, so each page is worked out before its cards read it. */
    fun syncAll(pages: List<Page> = CoreStorage.pageManager.pages.toList(), seen: MutableSet<String> = HashSet()) {
        for (page in pages) {
            if (!seen.add(page.id)) { continue }
            syncAll(page.graph.nodes.filter { it.isModule }.mapNotNull { it.dedicatedSubPage }, seen)
            if (page.isModuleSubPage) {
                CoreSolver.solve(page.graph)
                syncCards(page)
            }
        }
    }

    /** Slots follow the page. Parent wires stay on the slot with their item, or go when it is gone. */
    fun rewireMovedModulePorts(parentGraph: CoreModelGraph, module: CoreModelNode, inputsBefore: List<Stack>, outputsBefore: List<Stack>) {
        val edges = parentGraph.connections.toList()
        val rewired = edges.mapNotNull { e ->
            val inputIndex = if (e.toNodeId == module.id) movedPort(e.inputIndex, inputsBefore, module.inputs) else e.inputIndex
            val outputIndex = if (e.fromNodeId == module.id) movedPort(e.outputIndex, outputsBefore, module.outputs) else e.outputIndex
            if (inputIndex < 0 || outputIndex < 0) null
            else ConnectionEdge(e.fromNodeId, outputIndex, e.toNodeId, inputIndex, e.fixedFlowLimit, e.priority, e.weight)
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
    fun syncModulePortsFromSubGraph(module: CoreModelNode, subGraph: CoreModelGraph) {
        subGraph.machineTypes = null
        val summary = CoreSolverSummary.computeSummaryPreservingEfficiencies(subGraph)
        val inputs = slotOrder(module.inputs, summary.rawInputs, subGraph, Side.INPUT)
        val outputs = slotOrder(module.outputs, summary.netOutputs, subGraph, Side.OUTPUT)
        // An output stays voided by its item; clearInputs and clearOutputs also empty the card's saved recipe, which addInput would otherwise grow every time.
        val voided = module.outputs.filterIndexed { i, s -> i in module.voidedOutputs && module.outputs.indexOf(s) == i }
        module.clearInputs()
        module.moduleInputOrigins.clear()
        for (s in inputs) {
            module.addInput(slot(s, summary.rawInputs.getValue(s)))
            module.moduleInputOrigins.add(origins(subGraph, s, Side.INPUT))
        }
        module.clearOutputs()
        module.moduleOutputOrigins.clear()
        for (s in outputs) {
            module.addOutput(slot(s, summary.netOutputs.getValue(s)))
            module.moduleOutputOrigins.add(origins(subGraph, s, Side.OUTPUT))
        }
        module.voidedOutputs.clear()
        voided.mapTo(module.voidedOutputs) { module.outputs.indexOf(it) }.remove(-1)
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
        page?.name = name
        page?.naming = Naming.AUTO
    }

    /** "Raw Iron → Iron Dust": main input ("Saplings" when it takes any) and output, items first, then biggest rate. */
    fun autoName(module: CoreModelNode): String {
        val i = main(module, Side.INPUT)?.let { it.tagName ?: it.displayName } ?: ""
        val o = main(module, Side.OUTPUT)?.displayName ?: ""
        return if (i.isEmpty() || o.isEmpty()) i + o else "$i → $o"
    }

    /**
     * The slot a module is mostly about: the one picked for it, else items before fluids, then the biggest rate. Of its outputs first what no machine
     * inside uses, then what the end of the line makes (a machine none of whose outputs go on: Benzene, not the Charcoal made on the way), then a product
     * before a leftover: an output is a leftover when an earlier output of its machine is wired on, like the saplings of a Greenhouse whose logs are,
     * and so is what a module inside makes besides its own main product.
     */
    fun main(module: CoreModelNode, side: Side): Stack? {
        val slots = module.slots(side).filterIndexed { i, _ -> !module.isPowerPort(side, i) }
        module.dedicatedSubPage?.mainSlot(side)?.let { picked -> slots.firstOrNull { it.id == picked } }?.let { return it }
        val page = pageGraph(module)
        val machines = page?.nodes.orEmpty().filter { !it.isJunction }
        // A wire into a drain or void tile leaves the page, so it does not make its machine a step on the way.
        val onward = page?.connections.orEmpty().filter { page!!.findNodeById(it.toNodeId)?.isSupplyTile() != true }
        fun isEnd(s: Stack) = machines.any { m -> s in m.outputs && onward.none { it.fromNodeId == m.id } }
        fun isProduct(s: Stack) = machines.any { m -> s in m.outputs && (!m.isModule || main(m, Side.OUTPUT) == s)
            && onward.none { it.fromNodeId == m.id && it.outputIndex < m.outputs.indexOf(s) } }
        return slots.maxWithOrNull(compareBy({ s -> side == Side.INPUT || machines.none { s in it.inputs } }, { side == Side.INPUT || isEnd(it) },
            { side == Side.INPUT || isProduct(it) }, { !it.isFluid }, { it.amount }))
    }

    /** What every machine count on a module's page is multiplied by to make 1 a second (1 B for a fluid) of its main product; null when it makes nothing. */
    fun toOnePerSecond(page: Page): Double? {
        page.graph.markSummaryDirty()
        val made = main(card(page), Side.OUTPUT)?.takeIf { it.amount > 0 } ?: return null
        return (if (made.isFluid) 1000.0 else 1.0) / made.amount
    }

    /** The main product of a card whose module is kept at 1 a second: such a card shows and takes a rate of it instead of a count. Null on any other card. */
    fun ratedBy(card: CoreModelNode): Stack? = if (card.isModule && card.dedicatedSubPage?.perSecond == Toggle.ON) main(card, Side.OUTPUT)?.takeIf { it.amount > 0 } else null

    fun scale(graph: CoreModelGraph, factor: Double): List<CoreHistory.Command> {
        val steps = graph.nodes.filter { !it.isJunction }.map { CoreHistory.ModifyProperty.machineCount(it.id, it.machineCount, it.machineCount * factor) }
        steps.forEach { it.redo(graph) }
        graph.markSummaryDirty()
        return steps
    }

    /** Brings a module that is kept at 1 a second back to it after a change. The steps done, none when it is there already. */
    fun keepPerSecond(page: Page): List<CoreHistory.Command> {
        val factor = (if (page.isModuleSubPage && page.perSecond == Toggle.ON) toOnePerSecond(page) else null) ?: return listOf()
        return if (abs(factor - 1) < 1e-6) listOf() else scale(page.graph, factor)
    }

    /** A name typed for a module goes to its page and to every card of it, and stays when the module changes. */
    fun rename(module: CoreModelNode, name: String) {
        for (m in users(module.subPageId).map { it.second } + module) {
            m.name = name
            m.naming = Naming.CUSTOM
        }
        module.dedicatedSubPage?.name = name
        module.dedicatedSubPage?.naming = Naming.CUSTOM
    }

    /** The same from the module's page, which may have no card. */
    fun rename(page: Page, name: String) {
        page.name = name
        page.naming = Naming.CUSTOM
        users(page.id).firstOrNull()?.let { rename(it.second, name) }
    }

    /** Items already on the card first, then new ones in the order the page's machines list them. */
    fun slotOrder(current: List<Stack>, rates: Map<Stack, Double>, subGraph: CoreModelGraph, side: Side) =
        ((current + subGraph.nodes.flatMap { it.slots(side) }).filter { it in rates } + rates.keys).distinct()
    fun slot(stack: Stack, ratePerSecond: Double) = stack.withAmount(ratePerSecond).apply { chance = 1.0; tierChanceBoost = 0.0 }

    /** The machine slots behind a module slot, so Unpack can rewire them. */
    fun origins(subGraph: CoreModelGraph, stack: Stack, side: Side) = subGraph.nodes.filter { !it.isJunction }.flatMapTo(ArrayList()) { n ->
        val input = side == Side.INPUT
        val slots = if (input) n.inputs else n.outputs
        slots.indices.filter { i -> stack == slots[i] && (input || i !in n.voidedOutputs) }.filter { i ->
            val rate = if (input) n.getInputSlotRate(i, RateBasis.NOMINAL) else n.getOutputSlotRate(i, RateBasis.NOMINAL)
            val stats = if (input) CoreSolverSummary.getInputPortStats(subGraph, n, i) else CoreSolverSummary.getOutputPortStats(subGraph, n, i)
            rate - stats.connectedRate > CoreSolverSummary.leastLeft(stats.connectedRate)
        }.map { PortOrigin(n.id, it) }
    }

    fun pageGraph(module: CoreModelNode) = module.subGraph

    /** One machine type on a module's page, as the Overview groups them; a module on that page is a type of its own, and [parent] of the types in it. */
    class Inside(val nodes: List<CoreModelNode>, val parent: Inside?) {
        val name = nodes[0].machineDisplayName
        /** How many one of the listed module has, fractions kept. */
        val count: Double get() = nodes.sumOf { it.machineCount } * (parent?.count ?: 1.0)
        /** The module cards to go through to reach these machines, outermost first; empty on the module's own page. */
        val path: List<CoreModelNode> get() = parent?.let { it.path + it.nodes[0] } ?: listOf()
    }

    /** The machine types inside a module: the list at the foot of its card. Most machines first, then its modules, each with its own machines after it. */
    fun inside(module: CoreModelNode): List<Inside> {
        val page = pageGraph(module) ?: return listOf()
        return page.machineTypes ?: types(page, null).also { page.machineTypes = it }
    }

    fun types(page: CoreModelGraph, parent: Inside?): List<Inside> =
        page.nodes.filter { !it.isJunction && (!it.isCompoundNode || it.isCompoundMaster) }.groupBy { pageGraph(it) ?: it.machineDisplayName }.values
            .map { Inside(it, parent) }.sortedWith(compareBy<Inside> { it.nodes[0].isModule }.thenByDescending { it.count })
            .flatMap { type -> listOf(type) + (pageGraph(type.nodes[0])?.let { types(it, type) } ?: listOf()) }

    /**
     * Unpack: copies of the module's machines, with ids of their own, take the card's place, wired as the card was and scaled by its count.
     * The module stays in the Modules list for its other cards. Returns the copies, or null when there is nothing to unpack.
     */
    fun expandModule(graph: CoreModelGraph, module: CoreModelNode): List<CoreModelNode>? {
        val subGraph = module.subGraph?.takeIf { module.isModule && it.nodes.isNotEmpty() } ?: return null
        val outer = graph.connections.filter { it.fromNodeId == module.id || it.toNodeId == module.id }
        val copies = CoreStorageNodes.Clipboard.copyInto(subGraph, graph, module.posX, module.posY)?.nodes ?: return null
        val ids = subGraph.nodes.map { it.id }.zip(copies.map { it.id }).toMap()
        val rewired = outer.flatMap { e ->
            if (e.toNodeId == module.id) {
                module.moduleInputOrigins.getOrNull(e.inputIndex).orEmpty().mapNotNull { o ->
                    ids[o.internalNodeId]?.let { ConnectionEdge(e.fromNodeId, e.outputIndex, it, o.internalPortIndex, e.fixedFlowLimit, e.priority, e.weight) }
                }
            }
            else {
                module.moduleOutputOrigins.getOrNull(e.outputIndex).orEmpty().mapNotNull { o ->
                    ids[o.internalNodeId]?.let { ConnectionEdge(it, o.internalPortIndex, e.toNodeId, e.inputIndex, e.fixedFlowLimit, e.priority, e.weight) }
                }
            }
        }
        if (abs(module.machineCount - 1.0) > 1e-6) { for (n in copies) { n.machineCount *= module.machineCount } }
        graph.removeNode(module)
        graph.removeConnectionIf { it in outer }
        graph.addConnections(rewired)
        return copies
    }
}
