package com.gtceu.calcboard.core
import com.gtceu.calcboard.core.CoreModelGraph.ConnectionEdge
import com.gtceu.calcboard.core.CoreModelNode.Naming
import com.gtceu.calcboard.core.CoreModelNode.PortOrigin
import com.gtceu.calcboard.core.CoreModelRecipe.Stack
import com.gtceu.calcboard.core.CoreModelTypes.PowerFlow
import com.gtceu.calcboard.core.CoreModelTypes.RateBasis
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreStoragePages.Page
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import java.util.Optional
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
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

    @JvmStatic fun removeModuleSubPageSafely(subPageId: String?) { if (!subPageId.isNullOrEmpty()) { CoreStorage.PageRegistry.removeModuleSubPage(subPageId) } }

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
        val maxX = nodes.maxOf { it.posX + it.getCardWidth() }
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
    @JvmStatic fun syncModulePortsFromSubPage(module: CoreModelNode?, subPage: Page?) { if (module != null && subPage != null) { syncModule(CoreStorage.PageRegistry.resolvePage(subPage.parentPageId)?.graph, module, subPage.graph) } }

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
    @JvmStatic fun syncParentModule(subPage: Page?) {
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
        module.setName(name)
        page?.setName(name)
    }

    /** "Raw Iron → Iron Dust": main input and output, items first, then biggest rate. */
    fun autoName(module: CoreModelNode): String {
        val i = main(module.inputs).orElse(null)?.getDisplayName() ?: ""
        val o = main(module.outputs).orElse(null)?.getDisplayName() ?: ""
        return if (i.isEmpty() || o.isEmpty()) i + o else "$i → $o"
    }

    /** The slot a module is mostly about: items before fluids, then the biggest rate. */
    @JvmStatic fun main(slots: List<Stack>): Optional<Stack> = Optional.ofNullable(slots.maxWithOrNull(compareBy({ !it.isFluid }, { it.amount })))

    /** A name typed for a module or for its page goes to both, and stays when the module changes. */
    @JvmStatic fun rename(module: CoreModelNode, name: String) {
        module.setName(name)
        module.naming = Naming.CUSTOM
        module.dedicatedSubPage?.setName(name)
    }

    /** Items already on the card first, then new ones in the order the page's machines list them. */
    fun slotOrder(current: List<Stack>, rates: Map<Stack, Double>, subGraph: CoreModelGraph, side: Side) = ((current + subGraph.nodes.flatMap { if (side == Side.INPUT) it.inputs else it.outputs }).filter { it in rates } + rates.keys).distinct()
    fun slot(stack: Stack, ratePerSecond: Double) = stack.withAmount(ratePerSecond).apply { setChance(1.0); tierChanceBoost = 0.0 }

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
    @JvmStatic fun pageGraph(module: CoreModelNode): CoreModelGraph? = if (module.subGraph != null || module.subPageId.isEmpty()) module.subGraph else CoreStorage.PageRegistry.resolvePage(module.subPageId)?.graph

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
