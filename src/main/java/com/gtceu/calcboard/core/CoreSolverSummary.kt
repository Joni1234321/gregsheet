package com.gtceu.calcboard.core
import com.gtceu.calcboard.core.CoreModelGraph.ConnectionEdge
import com.gtceu.calcboard.core.CoreModelRecipe.Stack
import com.gtceu.calcboard.core.CoreModelTypes.Energy
import com.gtceu.calcboard.core.CoreModelTypes.RateBasis
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.Numbers.TICKS_PER_SECOND
import java.util.ArrayDeque
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
/** The Overview: inputs, outputs, power and machines; per-cycle slot amounts; time estimates; all-page totals. */
object CoreSolverSummary {
    const val MAX_MODULE_DEPTH = 16
    fun getInputPortStats(graph: CoreModelGraph, node: CoreModelNode?, input: Int) = CoreSolver.flow(graph).inputStats(node, input)
    fun getOutputPortStats(graph: CoreModelGraph, node: CoreModelNode?, out: Int) = CoreSolver.flow(graph).outputStats(node, out)
    /** Sums with the machines' current speeds, for a selection or module page that must not slow itself. */
    fun computeSummaryPreservingEfficiencies(graph: CoreModelGraph?) = computeSummary(graph, Toggle.OFF)

    fun computeSubsetSummary(graph: CoreModelGraph, ids: Set<String>?): Balance {
        if (ids.isNullOrEmpty() || ids.size == graph.nodes.size) { return computeSummaryPreservingEfficiencies(graph) }
        val sub = graph.subset(ids)
        return computeSummaryPreservingEfficiencies(if (sub.nodes.isEmpty()) graph else sub)
    }

    /** With recomputeEfficiencies (the default), works out every machine's speed again, then sums up the board. */
    @JvmStatic @JvmOverloads fun computeSummary(graph: CoreModelGraph?, recomputeEfficiencies: Toggle = Toggle.ON): Balance {
        val summary = sum(graph, recomputeEfficiencies, 0, Collections.newSetFromMap(IdentityHashMap()))
        if (graph != null) {
            if (recomputeEfficiencies == Toggle.ON) { graph.setCachedSummary(summary) }
            graph.captureSnapshot()
        }
        return summary
    }

    fun sum(graph: CoreModelGraph?, solve: Toggle, depth: Int, visited: MutableSet<CoreModelGraph>): Balance {
        if (graph == null || depth > MAX_MODULE_DEPTH || !visited.add(graph)) { return Balance.EMPTY }
        if (solve == Toggle.ON) { CoreSolver.solve(graph) }
        val t = Totals()
        val shared = HashSet<String>()
        for (group in graph.sharedGroups().values) {
            for (n in group) { shared.add(n.id) }
            t.machines(group[0].machineDisplayName, CoreModelGraph.machinesToBuild(graph.sharedBusy(group)))
        }
        val made = HashMap<Stack, Double>()
        val used = HashMap<Stack, Double>()
        val voided = HashMap<Stack, Double>()
        for (n in graph.nodes) {
            if (n.isJunction) {
                addJunction(graph, n, made, used, voided)
                continue
            }
            if (!n.isCompoundNode || n.isCompoundMaster) {
                val count = max(1.0, ceil(n.machineCount - 0.00001)).toInt()
                if (!shared.contains(n.id)) {
                    if (!n.isModule) { t.machines(n.machineDisplayName, count) }
                    else if (n.subGraph == null) { t.machines(n.machineDisplayName, max(1, n.containedMachineCount) * count) }
                    else { t.add(sum(n.subGraph, Toggle.OFF, depth + 1, visited), count) }
                }
                t.fusion(n, count)
                t.power(n)
            }
            // Steam for power goes through the page's steam pool (the Power section), not Inputs and Outputs.
            for (i in n.outputs.indices) { if (!n.isPowerOutput(i)) merge(made, n.outputs[i], n.getOutputSlotRate(i, RateBasis.EFFECTIVE)) }
            for (i in n.inputs.indices) { if (!n.isPowerInput(i)) merge(used, n.inputs[i], n.getInputSlotRate(i, RateBasis.EFFECTIVE)) }
            for (out in n.outputs.indices) {
                if (!n.portVisibility.isOutputPortVoided(out)) { continue }
                val rest = n.calculateSingleMachineOutputRate(n.outputs[out]) * n.machineCount * n.efficiency - takenFrom(graph, n.id, out)
                if (rest > EPS) { merge(voided, n.outputs[out], rest) }
            }
        }
        val raw = LinkedHashMap<Stack, Double>()
        val net = LinkedHashMap<Stack, Double>()
        val balanced = LinkedHashMap<Stack, Double>()
        val voidedOut = LinkedHashMap<Stack, Double>()
        for (s in made.keys + used.keys + voided.keys) {
            val p = made.getOrDefault(s, 0.0)
            val surplus = p - used.getOrDefault(s, 0.0)
            val v = min(max(0.0, surplus), voided.getOrDefault(s, 0.0))
            if (v > EPS) { voidedOut[s] = v }
            val delta = surplus - v
            when {
                abs(delta) < EPS -> balanced[s] = p
                delta > 0 -> net[s] = delta
                else -> raw[s] = -delta
            }
        }
        graph.captureSnapshot()
        return Balance(t.usedEUt - t.madeEUt, t.madeSU - t.usedSU, t.madeFE - t.usedFE, t.tier, t.machineCount, t.breakdown, raw, net, balanced, made, used, voidedOut, t.fusionEU, t.fusionCounts, t.fusionStartEU, t.peakUsedEUt - t.peakMadeEUt)
    }

    /** What a producer slot's wires take, leaving out void sinks. */
    fun takenFrom(graph: CoreModelGraph, id: String, out: Int): Double {
        var taken = 0.0
        for (e in graph.connections) {
            if (e.fromNodeId != id || e.outputIndex != out) { continue }
            val c = graph.findNodeById(e.toNodeId)
            if (c != null && !c.isVoidSink) { taken += CoreSolver.demand(graph, c, e.inputIndex) }
        }
        return taken
    }

    /**
     * A source's supply is not made here, so what it feeds counts as an Input; a fixed drain does not use, so what it takes counts as an Output.
     * Void sinks add what they swallow to Voided. A page link makes and uses on its two pages, so the item is used inside on both.
     */
    fun addJunction(graph: CoreModelGraph, n: CoreModelNode, made: MutableMap<Stack, Double>, used: MutableMap<Stack, Double>, voided: MutableMap<Stack, Double>) {
        val item = n.junctionIngredient
        if (n.isVoidSink) {
            for (e in graph.connections) {
                if (e.toNodeId != n.id) { continue }
                val p = graph.findNodeById(e.fromNodeId)
                if (p == null || e.outputIndex >= p.outputs.size) { continue }
                val rest = CoreSolver.output(graph, p, e.outputIndex) - takenFrom(graph, p.id, e.outputIndex)
                if (rest > EPS) { merge(voided, p.outputs[e.outputIndex], rest) }
            }
            return
        }
        if (item == null) { return }
        if (n.isLinkedJunction && n.externalSupplyRate > 0.0) { merge(made, item, n.externalSupplyRate) }
        if (n.allocatedExportRate > 0.0) { merge(used, item, n.allocatedExportRate) }
    }

    fun merge(map: MutableMap<Stack, Double>, stack: Stack?, rate: Double) { if (stack != null) { map.merge(stack, rate) { a, b -> a + b } } }

    /** Running totals for one board: power by kind, machines by name, and fusion start-up energy. */
    class Totals {
        var usedEUt = 0.0
        var madeEUt = 0.0
        var peakUsedEUt = 0.0
        var peakMadeEUt = 0.0
        var usedSU = 0.0
        var madeSU = 0.0
        var usedFE = 0.0
        var madeFE = 0.0
        var tier = Voltage.ULV
        var machineCount = 0
        val breakdown = LinkedHashMap<String, Int>()
        var fusionEU = 0L
        val fusionCounts = LinkedHashMap<Int, Int>()
        val fusionStartEU = LinkedHashMap<Int, Long>()

        fun machines(name: String, count: Int) {
            machineCount += count
            breakdown.merge(name, count) { a, b -> a + b }
        }

        /** An unknown (null) energy type counts nothing. */
        fun power(n: CoreModelNode) {
            val now = n.effectiveTotalEUt
            val full = n.role.totalPower
            val gen = n.isGenerator
            when (n.energyType) {
                Energy.KINETIC_SU -> {
                    if (gen) { madeSU += now }
                    else { usedSU += now }
                }
                Energy.ELECTRIC_FE -> {
                    if (gen) {
                        madeFE += now
                        madeEUt += now / 4.0
                        peakMadeEUt += full / 4.0
                    } else {
                        usedFE += now
                        usedEUt += now / 4.0
                        peakUsedEUt += full / 4.0
                    }
                }
                Energy.ELECTRIC_EU -> {
                    if (gen) {
                        madeEUt += now
                        peakMadeEUt += full
                    } else {
                        usedEUt += now
                        peakUsedEUt += full
                    }
                    n.targetTier!!.takeIf { it.ordinal > tier.ordinal }?.let { tier = it }
                }
                else -> {}
            }
        }

        fun fusion(n: CoreModelNode, count: Int) {
            if (n.euToStart <= 0 || !n.isFusion) { return }
            val eu = n.euToStart * count
            fusionEU += eu
            fusionCounts.merge(n.fusionTier, count) { a, b -> a + b }
            fusionStartEU.merge(n.fusionTier, eu) { a, b -> a + b }
        }

        /** A module page counts its machines, power and fusion once per module. */
        fun add(sub: Balance, times: Int) {
            machineCount += sub.totalMachineCount * times
            sub.machineBreakdown.forEach { (k, v) -> breakdown.merge(k, v * times) { a, b -> a + b } }
            if (sub.totalSU < 0) { usedSU -= sub.totalSU * times }
            else { madeSU += sub.totalSU * times }
            if (sub.totalFE < 0) { usedFE -= sub.totalFE * times }
            else { madeFE += sub.totalFE * times }
            if (sub.highestVoltageTier.ordinal > tier.ordinal) { tier = sub.highestVoltageTier }
            fusionEU += sub.totalFusionStartupEU * times
            sub.fusionTierCounts.forEach { (k, v) -> fusionCounts.merge(k, v * times) { a, b -> a + b } }
            sub.fusionTierStartupEU.forEach { (k, v) -> fusionStartEU.merge(k, v * times) { a, b -> a + b } }
        }
    }

    /** Per-cycle slot amounts: the rate numbers scaled to what one run of the recipe needs or makes. A junction has no cycle and keeps its rates. */
    fun getBatchInputPortStats(graph: CoreModelGraph, node: CoreModelNode, input: Int): CoreSolver.PortFlowStats {
        val s = getInputPortStats(graph, node, input)
        return if (node.isJunction || s === CoreSolver.PortFlowStats.NONE) s else perCycle(node, s, node.inputs[input].amount)
    }

    fun getBatchOutputPortStats(graph: CoreModelGraph, node: CoreModelNode, out: Int): CoreSolver.PortFlowStats {
        val s = getOutputPortStats(graph, node, out)
        return if (node.isJunction || s === CoreSolver.PortFlowStats.NONE) s else perCycle(node, s, node.outputs[out].amount * node.outputs[out].chance)
    }

    fun perCycle(node: CoreModelNode, s: CoreSolver.PortFlowStats, amount: Double): CoreSolver.PortFlowStats {
        val per = if (node.role.isOperational(null)) amount else 0.0
        val scale = if (s.requiredOrProducedRate > 1e-12) per / s.requiredOrProducedRate else 0.0
        return CoreSolver.PortFlowStats(per, s.connectedRate * scale, s.connectionCount, s.wiring)
    }

    /** One card that makes or takes power. eut is for all its machines; a steam machine has its steam slot and rate too, and eut is what that steam is worth. */
    @JvmRecord data class PowerRow(val node: CoreModelNode, val flow: CoreModelTypes.PowerFlow, val eut: Double, val steam: Stack?, val steamRate: Double)

    /** Who makes and takes power on the page: makers first, then takers, biggest first. A boiler's row is the steam it makes, a steam machine's the steam it burns. */
    fun powerRows(graph: CoreModelGraph): List<PowerRow> {
        val rows = ArrayList<PowerRow>()
        for (node in graph.nodes) {
            if (node.isJunction) { continue }
            val boil = node.outputs.indices.firstOrNull { node.isPowerOutput(it) }
            val slot = if (node.isGenerator) -1 else node.powerSlot()
            // Single steam machines burn 2 steam per EU.
            val steamRate = if (boil != null) node.getOutputSlotRate(boil, RateBasis.EFFECTIVE) else if (slot >= 0) node.getInputSlotRate(slot, RateBasis.EFFECTIVE) else 0.0
            val eut = if (boil != null || slot >= 0) steamRate / TICKS_PER_SECOND / 2.0 else if (node.energyType == Energy.ELECTRIC_EU) abs(node.effectiveTotalEUt) else 0.0
            if (eut > EPS) { rows.add(PowerRow(node, if (node.isGenerator || boil != null) CoreModelTypes.PowerFlow.GENERATOR else CoreModelTypes.PowerFlow.CONSUMER, eut, if (boil != null) node.outputs[boil] else if (slot >= 0) node.inputs[slot] else null, steamRate)) }
        }
        rows.sortWith(compareBy<PowerRow> { it.flow == CoreModelTypes.PowerFlow.CONSUMER }.thenByDescending { it.eut })
        return rows
    }

    /** The page's steam pool: what its boilers make and its steam machines and turbines burn, per second; null when nothing makes or burns steam. */
    @JvmRecord data class Steam(val stack: Stack, val made: Double, val burned: Double)
    fun steam(graph: CoreModelGraph): Steam? {
        var stack: Stack? = null
        var made = 0.0
        var burned = 0.0
        for (n in graph.nodes) {
            for (i in n.outputs.indices) { if (n.isPowerOutput(i)) { stack = n.outputs[i]; made += n.getOutputSlotRate(i, RateBasis.EFFECTIVE) } }
            for (i in n.inputs.indices) { if (n.isPowerInput(i)) { stack = stack ?: n.inputs[i]; burned += n.getInputSlotRate(i, RateBasis.EFFECTIVE) } }
        }
        return stack?.let { Steam(it, made, burned) }
    }

    @JvmRecord data class Balance(val totalEUt: Double, val totalSU: Double, val totalFE: Double, val highestVoltageTier: Voltage, val totalMachineCount: Int, val machineBreakdown: Map<String, Int>, val rawInputs: Map<Stack, Double>, val netOutputs: Map<Stack, Double>, val fullyBalanced: Map<Stack, Double>, val totalProduction: Map<Stack, Double>, val totalConsumption: Map<Stack, Double>, val voidedOutputs: Map<Stack, Double>, val totalFusionStartupEU: Long, val fusionTierCounts: Map<Int, Int>, val fusionTierStartupEU: Map<Int, Long>, val peakEUt: Double) {
        fun hasVoidedOutputs() = voidedOutputs.isNotEmpty()
        /** Items both made and used here, at the rate that never leaves: the smaller of the two. */
        fun usedInside() = totalProduction.mapValues { (s, made) -> min(made, totalConsumption.getOrDefault(s, 0.0)) }.filterValues { it > EPS }
        companion object { val EMPTY = Balance(0.0, 0.0, 0.0, Voltage.ULV, 0, mapOf(), mapOf(), mapOf(), mapOf(), mapOf(), mapOf(), mapOf(), 0L, mapOf(), mapOf(), 0.0) }
    }

    /** Time estimates for a junction or slot: how long until a target amount has come in, or a stock has run out. */
    object Eta {
        /** What comes into a slot per second; infinite if a source behind it is infinite. */
        fun calculateNetInflowRate(graph: CoreModelGraph?, node: CoreModelNode?, input: Int): Double {
            if (graph == null || node == null) { return 0.0 }
            if (node.isInfiniteSupply) { return Double.POSITIVE_INFINITY }
            var total = if (node.isJunction && node.isExternalSupply) node.externalSupplyRate else 0.0
            for (e in graph.connections) {
                if (e.toNodeId != node.id || e.inputIndex != input) { continue }
                if (infiniteBehind(graph, graph.findNodeById(e.fromNodeId), HashSet())) { return Double.POSITIVE_INFINITY }
                total += CoreSolver.edgeFlow(graph, e)
            }
            return total
        }

        fun infiniteBehind(graph: CoreModelGraph, p: CoreModelNode?, seen: MutableSet<String>): Boolean {
            if (p == null || !seen.add(p.id) || !p.isJunction) { return false }
            return p.isInfiniteSupply || graph.connections.any { it.toNodeId == p.id && it.inputIndex == 0 && infiniteBehind(graph, graph.findNodeById(it.fromNodeId), seen) }
        }

        /** What leaves a node per second: its drain plus its wires. */
        fun calculateNetOutflowRate(graph: CoreModelGraph?, node: CoreModelNode?): Double {
            if (graph == null || node == null) { return 0.0 }
            var total = if (node.isFixedDrain) node.externalDrainRate else 0.0
            for (e in graph.connections) { if (e.fromNodeId == node.id) { total += CoreSolver.edgeFlow(graph, e) } }
            return total
        }

        /** Seconds until the target amount has come in, in whole cycles of the slowest machine feeding it. */
        fun calculateETA(graph: CoreModelGraph?, node: CoreModelNode?, amount: Double, rate: Double) = wholeCycles(amount, rate, slowestCycle(graph, node, Toggle.OFF))
        /** Seconds until a stock runs out, in whole cycles of the slowest machine using it. */
        fun calculateDepletionTime(graph: CoreModelGraph?, node: CoreModelNode?, amount: Double, rate: Double) = wholeCycles(amount, rate, slowestCycle(graph, node, Toggle.ON))

        fun wholeCycles(amount: Double, rate: Double, cycle: Double): Double {
            if (amount <= 0.0) { return 0.0 }
            if (rate <= 1e-9) { return Double.POSITIVE_INFINITY }
            if (cycle > EPS && rate * cycle > 1e-9) { return ceil(amount / (rate * cycle) - 1e-7) * cycle }
            return amount / rate
        }

        /** The longest recipe time among the nearest machines before (or after) a node, looking through junctions. */
        fun slowestCycle(graph: CoreModelGraph?, start: CoreModelNode?, after: Toggle): Double {
            if (graph == null || start == null) { return 0.0 }
            var longest = 0.0
            val seen = hashSetOf(start.id)
            val todo = ArrayDeque(listOf(start.id))
            while (!todo.isEmpty()) {
                val id = todo.poll()
                for (e in graph.connections) {
                    if ((if (after == Toggle.ON) e.fromNodeId else e.toNodeId) != id) { continue }
                    val n = graph.findNodeById(if (after == Toggle.ON) e.toNodeId else e.fromNodeId)
                    if (n == null || !seen.add(n.id)) { continue }
                    if (n.isJunction) { todo.add(n.id) }
                    else { longest = max(longest, n.role.effectiveDurationSeconds) }
                }
            }
            return longest
        }

        /** EU the machines before a node use while the target amount comes in. */
        fun calculateTotalEnergyForBatch(graph: CoreModelGraph?, node: CoreModelNode?, amount: Double): Double {
            if (graph == null || node == null || amount <= 0.0) { return 0.0 }
            val seconds = calculateETA(graph, node, amount, calculateNetInflowRate(graph, node, 0))
            if (seconds.isInfinite() || seconds <= 0.0) { return 0.0 }
            var eut = 0.0
            val seen = hashSetOf(node.id)
            val todo = ArrayDeque(listOf(node.id))
            while (!todo.isEmpty()) {
                val id = todo.poll()
                for (e in graph.connections) {
                    if (e.toNodeId != id || !seen.add(e.fromNodeId)) { continue }
                    val n = graph.findNodeById(e.fromNodeId)!!
                    todo.add(n.id)
                    if (!n.isJunction && !n.isGenerator && n.role.isOperational(graph)) { eut += n.role.totalPower * n.efficiency }
                }
            }
            return eut * TICKS_PER_SECOND * seconds
        }
    }

    /** Totals over many pages, and which page makes or uses each item. */
    object Global {
        @JvmStatic fun compute(pages: Collection<CoreStoragePages.Page>?): GlobalSummary {
            if (pages.isNullOrEmpty()) { return GlobalSummary.empty() }
            var madeEUt = 0.0
            var usedEUt = 0.0
            var tier = Voltage.ULV
            var machines = 0
            val breakdown = LinkedHashMap<String, Int>()
            val made = LinkedHashMap<Stack, Double>()
            val used = LinkedHashMap<Stack, Double>()
            val byItem = LinkedHashMap<Stack, MutableList<GlobalSummary.PageContribution>>()
            for (page in pages) {
                if (page == null || page.graph == null || page.isModuleSubPage) { continue }
                val graph = page.graph
                val s = graph.cachedSummary ?: computeSummary(graph)
                machines += s.totalMachineCount
                s.machineBreakdown.forEach { (k, v) -> breakdown.merge(k, v) { a, b -> a + b } }
                if (s.highestVoltageTier.ordinal > tier.ordinal) { tier = s.highestVoltageTier }
                for (n in graph.nodes) {
                    val eut = if (n.energyType == Energy.ELECTRIC_FE) n.effectiveTotalEUt / 4.0 else if (n.energyType == Energy.ELECTRIC_EU) n.effectiveTotalEUt else 0.0
                    if (n.isGenerator) { madeEUt += eut }
                    else { usedEUt += eut }
                    n.targetTier?.takeIf { n.energyType == Energy.ELECTRIC_EU && it.ordinal > tier.ordinal }?.let { tier = it }
                }
                for (st in distinct(s.totalProduction.keys + s.totalConsumption.keys)) {
                    val p = rate(s.totalProduction, st)
                    val c = rate(s.totalConsumption, st)
                    if (p > EPS) { add(made, st, p) }
                    if (c > EPS) { add(used, st, c) }
                    if (p <= EPS && c <= EPS) { continue }
                    byItem.getOrPut(find(byItem.keys, st) ?: st) { ArrayList() }.add(GlobalSummary.PageContribution(page.id, page.name, p, c))
                }
            }
            val raw = LinkedHashMap<Stack, Double>()
            val net = LinkedHashMap<Stack, Double>()
            val balanced = LinkedHashMap<Stack, Double>()
            for (st in distinct(made.keys + used.keys)) {
                val delta = rate(made, st) - rate(used, st)
                when {
                    abs(delta) < EPS -> balanced[st] = rate(made, st)
                    delta > 0 -> net[st] = delta
                    else -> raw[st] = -delta
                }
            }
            return GlobalSummary(ArrayList(pages), madeEUt, usedEUt, usedEUt - madeEUt, tier, machines, breakdown, made, used, net, raw, balanced, byItem)
        }

        /** Items count as the same when either accepts the other (tags and alternatives). */
        fun same(a: Stack, b: Stack) = a == b || a.matchesOrAlternative(b) || b.matchesOrAlternative(a)
        fun find(keys: Collection<Stack>, st: Stack) = keys.firstOrNull { same(it, st) }
        /** The stacks in order, leaving out any that counts as the same as an earlier one. */
        fun distinct(stacks: Collection<Stack>) = ArrayList<Stack>().apply { for (st in stacks) { if (find(this, st) == null) { add(st) } } }
        fun add(map: MutableMap<Stack, Double>, st: Stack, r: Double) { map.merge(find(map.keys, st) ?: st, r) { a, b -> a + b } }
        fun rate(map: Map<Stack, Double>, st: Stack) = find(map.keys, st)?.let { map.getValue(it) } ?: 0.0
    }

    @JvmRecord data class GlobalSummary(val selectedPages: List<CoreStoragePages.Page>, val totalGeneratedEUt: Double, val totalConsumedEUt: Double, val netEUt: Double, val highestVoltageTier: Voltage, val totalMachineCount: Int, val machineBreakdown: Map<String, Int>, val totalProduction: Map<Stack, Double>, val totalConsumption: Map<Stack, Double>, val netOutputs: Map<Stack, Double>, val rawInputs: Map<Stack, Double>, val fullyBalanced: Map<Stack, Double>, val itemContributions: Map<Stack, List<PageContribution>>) {
        @JvmRecord data class PageContribution(val pageId: String, val pageName: String, val producedRate: Double, val consumedRate: Double) {
            fun netRate() = producedRate - consumedRate
            fun hasProduction() = producedRate > EPS
            fun hasConsumption() = consumedRate > EPS
        }

        val isPowerSurplus: Boolean get() = totalGeneratedEUt >= totalConsumedEUt
        val isPowerDeficit: Boolean get() = totalConsumedEUt > totalGeneratedEUt
        @get:JvmName("getNetPower") val netPower: Double get() = totalGeneratedEUt - totalConsumedEUt
        fun getContributionsFor(stack: Stack?): List<PageContribution> = if (stack == null) listOf() else itemContributions.entries.firstOrNull { Global.same(it.key, stack) }?.value ?: listOf()
        companion object { fun empty() = GlobalSummary(listOf(), 0.0, 0.0, 0.0, Voltage.ULV, 0, mapOf(), mapOf(), mapOf(), mapOf(), mapOf(), mapOf(), mapOf()) }
    }
}
