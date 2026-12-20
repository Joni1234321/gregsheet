package com.gtceu.calcboard.client
import com.gtceu.calcboard.client.ClientWeb.obj
import com.gtceu.calcboard.compat.CompatPipes
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelNode.Facing
import com.gtceu.calcboard.core.CoreModelTypes.PowerFlow
import com.gtceu.calcboard.core.CoreModelTypes.RateBasis
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.or
import com.google.gson.*
import kotlin.math.abs
/** Turns a board page into the JSON the web dashboard reads. */
object ClientWebJson {
    val GSON: Gson = GsonBuilder().setPrettyPrinting().create()
    fun serialize(page: CoreStoragePages.Page?) = if (page == null) "{}" else serialize(page.graph, page.id, page.name, page.panX, page.panY, page.zoom)
    fun serialize(graph: CoreModelGraph?, pageId: String?, pageTitle: String?, panX: Double, panY: Double, zoom: Double): String = GSON.toJson(serializeToJson(graph, pageId, pageTitle, panX, panY, zoom))

    fun serializeToJson(graph: CoreModelGraph?, pageId: String?, pageTitle: String?, panX: Double, panY: Double, zoom: Double): JsonObject {
        val root = obj("version" to 1, "pageId" to or(pageId, "default"), "pageTitle" to or(pageTitle, "Untitled Page"), "timestamp" to System.currentTimeMillis(), "wireStyle" to CoreStorage.getInstance().wireStyle.name, "cardWidth" to CoreModelNode.DEFAULT_CARD_WIDTH, "viewport" to obj("panX" to panX, "panY" to panY, "zoom" to zoom))
        val wired = HashSet<String>()
        graph?.connections?.forEach { wired += "${it.fromNodeId}|out|${it.outputIndex}"; wired += "${it.toNodeId}|in|${it.inputIndex}" }
        root.add("nodes", JsonArray().apply { graph?.nodes?.forEach { add(node(it, graph, wired)) } })
        root.add("connections", JsonArray().apply { graph?.connections?.forEach { add(connection(it, graph)) } })
        root.add("frames", JsonArray().apply { graph?.boxes?.forEach { add(obj("id" to it.id, "title" to it.title, "color" to it.color, "posX" to it.posX, "posY" to it.posY, "width" to it.width, "height" to it.height)) } })
        root.add("stickyNotes", JsonArray().apply { graph?.stickyNotes?.forEach { add(obj("id" to it.id, "title" to it.title, "content" to it.content, "color" to it.color, "posX" to it.posX, "posY" to it.posY, "width" to it.width, "height" to it.height)) } })
        if (graph != null) {
            val overview = overview(CoreSolverSummary.computeSummaryPreservingEfficiencies(graph))
            overview.add("power", JsonArray().apply { for (row in CoreSolverSummary.powerRows(graph)) add(obj("node" to row.node.id, "name" to row.node.machineDisplayName, "maker" to (row.flow == PowerFlow.GENERATOR), "eut" to round3(row.eut), "amps" to round3(row.eut / or(row.node.targetTier, Voltage.LV).voltage), "tier" to or(row.node.targetTier, Voltage.LV).name, "steamPerSec" to row.steam?.let { round3(row.steamRate) })) })
            CoreSolverSummary.steam(graph)?.let { overview.add("steam", obj("made" to round3(it.made), "burned" to round3(it.burned))) }
            root.add("overview", overview)
        }
        return root
    }

    /** The page totals shown in the web Overview panel. Rates are per second. */
    fun overview(balance: CoreSolverSummary.Balance) = obj("inputs" to totals(balance.rawInputs, -1), "outputs" to totals(balance.netOutputs, 1), "inside" to totals(balance.usedInside(), 1), "voided" to totals(balance.voidedOutputs, 1), "totalEUt" to round3(balance.totalEUt))
    fun totals(rates: Map<CoreModelRecipe.Stack, Double>, sign: Int) = JsonArray().apply { rates.entries.sortedByDescending { abs(it.value) }.forEach { add(stack(it.key, sign * abs(it.value))) } }

    fun node(node: CoreModelNode, graph: CoreModelGraph, wired: Set<String>): JsonObject {
        val size = CoreLayout.savedSize(node)
        val group = graph.sharedGroup(node)
        val o = obj("id" to node.id, "type" to if (node.isJunction) "JUNCTION" else if (node.isModule) "COMPOUND" else node.role.roleType.name, "title" to node.name, "machineId" to machineId(node), "tier" to (node.targetTier?.name ?: "LV"), "posX" to node.posX, "posY" to node.posY, "width" to size[0], "height" to size[1], "isFlipped" to (node.facing == Facing.FLIPPED))
        if (group.size > 1) { o.add("shared", obj("index" to group.indexOf(node) + 1, "size" to group.size, "busy" to round3(graph.sharedBusy(group)), "group" to node.properties.get(CoreModelProps.SHARED_GROUP))) }
        o.add("metrics", obj("eut" to round3(if (node.isGenerator) node.role.totalPower else -node.role.totalPower), "durationSec" to round3(node.role.effectiveDurationSeconds), "parallel" to node.totalParallel, "efficiency" to node.efficiency, "machineCount" to node.machineCount, "overclockMode" to node.overclockMode.name, "isGenerator" to node.isGenerator))
        /** The card's parts, from its top left, laid out as in the game. Hidden slots are left out. */
        val layout = ClientGuiLayout.compute(node, 0, 0, 0, Toggle.OFF)
        val card = layout.cardBounds
        for (side in listOf(Side.INPUT, Side.OUTPUT)) {
            val stacks = if (side == Side.INPUT) node.inputs else node.outputs
            val dir = if (side == Side.INPUT) "in" else "out"
            o.add(if (side == Side.INPUT) "inputs" else "outputs", JsonArray().apply {
                for (port in layout.ports(side)) {
                    val i = port.portIndex
                    if (i >= stacks.size) continue
                    val p = stack(stacks[i], if (side == Side.INPUT) CoreModelNodeLogic.Rates.getInputSlotRate(node, i, RateBasis.EFFECTIVE) else CoreModelNodeLogic.Rates.getOutputSlotRate(node, i, RateBasis.EFFECTIVE))
                    p.addProperty("portId", "${dir}_$i")
                    p.addProperty("wired", "${node.id}|$dir|$i" in wired)
                    if (side == Side.OUTPUT && node.portVisibility.isOutputPortVoided(i)) p.addProperty("voided", true)
                    // Steam goes through the page's steam pool: no wire, a power tile, and the pipe its rate needs.
                    if (node.isPowerPort(side, i)) {
                        p.addProperty("power", true)
                        CompatPipes.fit(stacks[i], p.get("ratePerSec").asDouble)?.tag?.let { p.addProperty("pipeTag", it) }
                    }
                    p.add("tile", rect(port.slotBounds, card))
                    p.add("anchor", JsonArray().apply { add(port.anchorX - card.x); add(port.anchorY - card.y) })
                    add(p)
                }
            })
        }
        if (!node.isJunction) o.addProperty("middleY", layout.countBoxBounds.y - 34 - card.y)
        if (node.hasPowerTile()) { o.add("powerTile", obj("port" to node.powerSlot(), "tile" to rect(layout.powerTileBounds, card), "eut" to round3(abs(node.effectiveTotalEUt)), "amps" to round3(abs(node.effectiveTotalEUt) / or(node.targetTier, Voltage.LV).voltage))) }
        CoreSolver.reason(graph, node)?.let { o.add("reason", obj("kind" to it.kind.name, "port" to it.port, "text" to it.text(node))) }
        if (node.isJunction) {
            o.addProperty("supplyMode", node.supplyMode.name)
            /** A source or sink tile: the rate over its one slot, and the fixed supply or drain it is set to. */
            if (node.isSupplyTile()) {
                o.addProperty("tileRate", round3(CoreSolver.tileFlow(graph, node)))
                o.addProperty("setRate", round3(if (node.isFixedDrain) node.externalDrainRate else node.externalSupplyRate))
            }
            o.addProperty("allocatedInputRate", round3(node.allocatedInputRate))
            o.addProperty("allocatedExportRate", round3(node.allocatedExportRate))
            if (node.isLinkedJunction) o.add("linkedSource", linkedSource(node, graph))
            if (node.exportTargets.isNotEmpty()) { o.add("exportTargets", JsonArray().apply { for (t in node.exportTargets) add(obj("targetPageId" to t.targetPageId, "targetPageName" to pageName(CoreStorage.PageRegistry.resolvePage(t.targetPageId), t.targetPageId), "priority" to t.priority, "fixedLimit" to round3(t.fixedLimit))) }) }
        }
        return o
    }

    /** A tile {x, y, w, h} from the card's top left. */
    fun rect(r: ClientGuiLayout.Bounds.RectBounds, card: ClientGuiLayout.Bounds.RectBounds) = JsonArray().apply { for (v in intArrayOf(r.x - card.x, r.y - card.y, r.width, r.height)) add(v) }

    fun linkedSource(node: CoreModelNode, graph: CoreModelGraph): JsonObject {
        val srcPageId = node.linkedSourcePageId
        val srcNodeId = node.linkedSourceNodeId
        val srcPage = if (!blank(srcPageId)) CoreStorage.PageRegistry.resolvePage(srcPageId) else null
        val srcNode = srcPage?.graph?.findNodeById(srcNodeId)
        val demand = CoreSolver.portDemand(graph, node, 0, RateBasis.NOMINAL)
        val link = obj("pageId" to srcPageId, "nodeId" to srcNodeId, "pageName" to pageName(srcPage, srcPageId), "nodeName" to (srcNode?.name?.takeIf { !blank(it) } ?: srcNodeId), "isBroken" to (srcPage == null || srcNode == null), "isCircular" to CoreSolverWorkspace.lastResult.isCircular(node.id), "demandRate" to round3(demand), "isStarved" to (demand > EPS && node.allocatedInputRate < demand - EPS), "priority" to CoreSolverWorkspace.getOutgoingMaxPriority(graph, node))
        if (srcPage != null && srcNode != null) { CoreSolverWorkspace.calculateSourceJunctionMetrics(srcPage, srcNode).let { link.add("metrics", obj("totalProduction" to round3(it.totalProduction), "totalUsage" to round3(it.totalUsage), "availableSurplus" to round3(it.availableSurplus))) } }
        return link
    }

    fun pageName(page: CoreStoragePages.Page?, fallbackId: String?): String = page?.name?.takeIf { !blank(it) } ?: or(fallbackId, "")

    fun machineId(node: CoreModelNode): String {
        if (node.isModule) return CoreSolverModules.main(node.outputs).filter { !it.isFluid && it.id != null }.map { it.id.toString() }.orElse("")
        node.machineIcon?.let { return it.toString() }
        if (!blank(node.availableWorkstations)) { return node.availableWorkstations[0].toString() }
        return node.recipeCategoryId?.toString() ?: ""
    }

    fun stack(stack: CoreModelRecipe.Stack, rate: Double) = obj("type" to if (stack.isFluid) "FLUID" else if (stack.isStressUnit) "STRESS" else "ITEM", "id" to (stack.id?.toString() ?: ""), "displayName" to stack.getDisplayName(), "amount" to stack.amount, "ratePerSec" to round3(rate))

    fun connection(edge: CoreModelGraph.ConnectionEdge, graph: CoreModelGraph): JsonObject {
        val out = graph.findNodeById(edge.fromNodeId)?.outputs?.getOrNull(edge.outputIndex)
        val rate = if (out != null) flowRate(graph, edge) else 0.0
        val o = obj("fromNode" to edge.fromNodeId, "fromPort" to "out_${edge.outputIndex}", "toNode" to edge.toNodeId, "toPort" to "in_${edge.inputIndex}", "flowRate" to round3(rate))
        out?.let { CompatPipes.fit(it, rate) }?.let { o.add("pipe", obj("step" to it.step, "count" to it.count, "text" to it.text, "tag" to it.tag)) }
        o.addProperty("unit", if (out?.isFluid == true) "L/s" else if (out?.isStressUnit == true) "su" else "items/s")
        o.addProperty("priority", edge.priority)
        o.addProperty("weight", edge.weight)
        return o
    }

    /** What a wire carries, as the rate math shares it out; into a machine, no more than the machine uses. */
    fun flowRate(graph: CoreModelGraph, edge: CoreModelGraph.ConnectionEdge): Double {
        val flow = CoreSolver.edgeFlow(graph, edge)
        val to = graph.findNodeById(edge.toNodeId)
        return if (to != null && !to.isJunction) minOf(flow, CoreSolver.demand(graph, to, edge.inputIndex)) else flow
    }

    /** The Task board for the web: each thing with its live count, page name, machine icon and why it is gone; waiting and the tasks it may wait on come from CoreTasks too. */
    fun tasks(): JsonObject {
        CoreTasks.reloadIfOld()
        return obj("tasks" to JsonArray().apply {
            for (t in CoreTasks.tasks) add(obj("id" to t.id, "title" to t.title, "status" to t.status.name, "priority" to t.priority.name, "notes" to t.notes, "made" to t.made, "statusSince" to t.statusSince, "waiting" to CoreTasks.waiting(t), "waitingOn" to strings(t.waitingOn), "candidates" to strings(CoreTasks.candidates(t).map { it.id }), "things" to JsonArray().apply { for (th in t.things) add(obj("pageId" to th.pageId, "pageName" to CoreStorage.PageRegistry.resolvePage(th.pageId)?.name, "machine" to th.machine, "icon" to CoreTasks.firstNode(th)?.let(::machineId), "count" to CoreTasks.count(th), "gone" to CoreTasks.gone(th)?.name, "ticked" to (th.ticked == Toggle.ON), "nodeIds" to strings(th.nodeIds))) }))
        })
    }

    fun strings(list: List<String>) = JsonArray().apply { list.forEach { add(it) } }
    fun round3(v: Double) = Math.round(v * 1000.0) / 1000.0
}
