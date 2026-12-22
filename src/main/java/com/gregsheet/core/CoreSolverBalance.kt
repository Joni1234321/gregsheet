package com.gregsheet.core
import com.gregsheet.core.CoreModelProps.Divergence
import java.util.ArrayDeque
import java.util.Collections
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import net.minecraft.resources.ResourceLocation
/**
 * Balance: machine counts that make every wire carry what its consumer needs, starting from one anchor machine.
 * Machines that feed the anchor (upstream) grow to what is asked of them; machines it feeds (downstream) grow to use what
 * reaches them. The counts are spread without rounding until they stop changing, then rounded up once. A side branch, fed by a machine before the
 * anchor but not leading to it, keeps its size: its machines are fitted to each other first ([fitSideBranches]).
 * Several machines can keep their count ([sizeAround]): those that do not feed each other are all anchors, and of a chain the one that is used up first.
 */
object CoreSolverBalance {
    const val MAX_BALANCE_COUNT = 100_000.0
    enum class Mode { FRACTIONAL, INTEGER_CEIL, HARMONIZED }
    /** Machine counts as whole machines, or with four decimals. */
    enum class Counts { WHOLE, FRACTIONAL }
    enum class Rounding { UP, DOWN }
    /** What a loop asks of its own machines: all it uses; nothing of those with users outside it ([Spread.exits]); nothing at all. */
    enum class LoopDemand { ALL, FEEDS_ITSELF, NONE }

    /** divergentNodeIds get a warning badge; clampedBySafetyLimit means a count hit MAX_BALANCE_COUNT. */
    data class Result(val totalNodesUpdated: Int, val divergentNodeIds: Set<String>, val clampedBySafetyLimit: Toggle) {
        fun hasDivergence() = divergentNodeIds.isNotEmpty() || clampedBySafetyLimit == ON
        companion object { val EMPTY = Result(0, setOf(), OFF) }
    }

    /** Whole machines are rounded up (or down), shared machines, modules whose count is a rate and the exact mode keep four decimals. */
    fun quantize(graph: CoreModelGraph, node: CoreModelNode, raw: Double, countMode: Counts, rounding: Rounding) =
        if (countMode == Counts.FRACTIONAL || graph.isShared(node) || node.isModule && node.dedicatedSubPage?.perSecond == ON) round4(raw)
        else max(1.0, if (rounding == Rounding.DOWN) floor(raw + 1e-6) else ceil(raw - 1e-6))

    /** Balances around the anchor and every other machine marked for it. */
    fun balanceFromAnchor(graph: CoreModelGraph, anchor: CoreModelNode, countMode: Counts): Result {
        if (graph.nodes.isEmpty()) { return Result.EMPTY }
        graph.cleanupInvalidConnections()
        for (n in graph.nodes) {
            n.properties.remove(CoreModelProps.DIVERGENCE_WARNING)
            n.properties.remove(CoreModelProps.DIVERGENCE_REASON)
            n.properties.remove(CoreModelProps.DIVERGENCE_DETAIL)
        }
        val warnings = LinkedHashMap<String, Divergence>()
        val clamped = booleanArrayOf(false)
        val marked = (listOf(anchor) + graph.baseNodes).distinct()
        val held = marked.flatMapTo(HashSet()) { groupOf(graph, it) }
        for (m in marked) {
            val count = m.machineCount
            val keepFraction = countMode == Counts.FRACTIONAL || abs(count - Math.round(count)) > EPS && CoreStorage.isPreserveFractionalAnchor
            setCount(graph, m, when {
                m.isJunction -> 1.0
                m.isModule -> count // a part of a module, exact: 1/11 of it so that it holds 1 Greenhouse
                keepFraction -> round4(count)
                else -> quantize(graph, m, count, Counts.WHOLE, Rounding.UP)
            })
        }
        val targets = marked.associateWith { it.machineCount }
        val needed = sizeAround(graph, marked, held, countMode, warnings, clamped)
        // A loop that cannot run at full speed gets a warning on its machines. That shows before rounding, as a rounded-up machine is slow without harm.
        CoreSolver.solve(graph)
        for (loop in CoreSolver.loops(graph)) {
            val machines = loop.nodeIds.map { graph.findNodeById(it)!! }.filter { !it.isJunction }
            if (machines.none { it.efficiency < 0.95 && (needed.containsKey(it.id) || CoreSolver.reason(graph, it)?.spare == 0.0) }) { continue }
            for (n in machines) { warnings[n.id] = if (loop.gain > 1.0 + EPS) Divergence.POSITIVE_FEEDBACK else Divergence.RECIRCULATION_LOOP }
        }
        for ((id, c) in needed) {
            val n = graph.findNodeById(id)!!
            if (!n.isJunction && !held.contains(id)) { setCount(graph, n, quantize(graph, n, c, countMode, Rounding.UP)) }
        }
        targets.forEach { (m, count) -> setCount(graph, m, count) }
        CoreSolver.solve(graph)
        warnings.forEach { (id, reason) ->
            val n = graph.findNodeById(id)!!
            n.properties.set(CoreModelProps.DIVERGENCE_WARNING, true)
            n.properties.set(CoreModelProps.DIVERGENCE_REASON, reason)
        }
        return Result(graph.nodes.size, Collections.unmodifiableSet(warnings.keys), toggle(clamped[0]))
    }

    /**
     * Sizes a whole line to make [rate] a second of one thing, loops and byproducts included, which [balanceFromAnchor] can't when a loop gives back only part of
     * what it uses. It is a linear program: nothing bought that the line makes itself but the [common] things, like an acid, then as little as can be left over
     * half done, so every byproduct is worked on. What has to be bought gets a fixed source, and a machine with nothing to do goes. False when the line can't make it.
     */
    fun sizeLine(graph: CoreModelGraph, makes: ResourceLocation, rate: Double, common: Set<ResourceLocation> = setOf()): Boolean {
        val machines = graph.nodes.filter { !it.isJunction }
        machines.forEach { it.machineCount = 1.0 }
        /** What one machine makes of an item a second, less what it uses. */
        fun net(n: CoreModelNode, id: ResourceLocation?) = n.outputs.indices.filter { n.outputs[it].id == id }.sumOf { n.getOutputSlotRate(it, RateBasis.NOMINAL) } -
            n.inputs.indices.filter { n.inputs[it].id == id }.sumOf { n.getInputSlotRate(it, RateBasis.NOMINAL) }
        val inside = machines.flatMap { it.outputs }.filter { out -> out.id != makes && machines.any { m -> m.inputs.any { it.id == out.id } } }.distinctBy { it.id }
        // One item weighs as much as a bucket. Each machine is measured in runs of like size, so that no number gets tiny beside another.
        val rows = inside.map { s -> DoubleArray(machines.size) { net(machines[it], s.id) * (if (s.isFluid) 1.0 else 1000.0) } } + DoubleArray(machines.size) { net(machines[it], makes) }
        val size = machines.indices.map { m -> rows.maxOf { abs(it[m]) }.takeIf { it > 0 } ?: 1.0 }
        val bought = machines.size
        val left = bought + inside.size
        val unmade = left + inside.size
        fun isCommon(i: Int) = inside[i].id in common
        val cost = DoubleArray(unmade + 1) {
            when {
                it < bought -> 1e-7
                it < left -> if (isCommon(it - bought)) 1e-4 else 1e3
                it < unmade -> if (isCommon(it - left)) 1e-6 else 1e-3
                else -> 1e7
            }
        }
        val table = rows.mapIndexed { r, row ->
            DoubleArray(unmade + 2).also { t ->
                for (m in machines.indices) t[m] = row[m] / size[m]
                if (r < inside.size) { t[bought + r] = 1.0; t[left + r] = -1.0 }
                else { t[unmade] = 1.0; t[unmade + 1] = rate }
            }
        }
        val basis = IntArray(rows.size) { if (it < inside.size) bought + it else unmade }
        for (step in 0 until 1000) {
            val enter = (0..unmade).firstOrNull { c -> cost[c] - table.indices.sumOf { cost[basis[it]] * table[it][c] } < -1e-9 } ?: break
            val leave = table.indices.filter { table[it][enter] > 1e-9 }.minWithOrNull(compareBy({ table[it][unmade + 1] / table[it][enter] }, { basis[it] })) ?: return false
            val pivot = table[leave][enter]
            for (c in table[leave].indices) table[leave][c] /= pivot
            for (r in table.indices) {
                val factor = table[r][enter]
                if (r != leave && factor != 0.0) { for (c in table[r].indices) table[r][c] -= factor * table[leave][c] }
            }
            basis[leave] = enter
        }
        fun value(c: Int) = basis.indexOf(c).let { if (it < 0) 0.0 else table[it][unmade + 1] }
        if (value(unmade) > EPS * rate) return false
        machines.forEachIndexed { m, node -> setCount(graph, node, value(m) / size[m]) }
        fun tile(stack: Stack) = CoreModelNode.createJunction(0.0, 0.0).also {
            it.bindJunctionIngredient(stack)
            it.targetBatchAmount = 0.0
            graph.addNode(it)
        }
        for ((i, stack) in inside.withIndex()) {
            // Slots without a wire take what they need by themselves, as when a machine gives back its own solution.
            val wires = graph.connections.filter { graph.findNodeById(it.fromNodeId)!!.outputs.getOrNull(it.outputIndex)?.id == stack.id }
            val makers = wires.map { it.fromNodeId to it.outputIndex }.distinct()
            val users = wires.map { it.toNodeId to it.inputIndex }.distinct()
            val short = value(bought + i) / (if (stack.isFluid) 1.0 else 1000.0)
            val source = if (value(bought + i) <= 1e-3 || users.isEmpty()) null else tile(stack).also {
                it.supplyMode = Supply.FIXED_RATE
                it.externalSupplyRate = short * (1 + 1e-6)
            }
            val feeds = makers + listOfNotNull(source?.let { it.id to 0 })
            if (feeds.size < 2 || users.size < 2) { source?.let { graph.addConnection(it.id, 0, users[0].first, users[0].second) } }
            else {
                // Shared out from one place: wired across, one user could take the other's part, and a loop behind that one would die out.
                val shared = tile(stack)
                wires.forEach { graph.removeConnection(it) }
                for ((from, slot) in feeds) graph.addConnection(from, slot, shared.id, 0)
                for ((to, slot) in users) graph.addConnection(shared.id, 0, to, slot)
            }
        }
        machines.filterIndexed { m, _ -> value(m) <= 1e-9 }.forEach { graph.removeNode(it) }
        graph.markSummaryDirty()
        return true
    }

    /**
     * Unrounded counts round all [marked] machines, whose counts stay as they are. The anchors are those that do not feed each other. When another one would
     * then need more than it has, it is used up first, so it takes the place of the anchors it is linked to and they have room to spare: one Distillation
     * Tower and one Cracker both stay at one, whichever is the bigger. What feeds a marked machine before an anchor is sized for all of it.
     */
    fun sizeAround(graph: CoreModelGraph, marked: List<CoreModelNode>, held: Set<String>, countMode: Counts, warnings: MutableMap<String, Divergence>,
        clamped: BooleanArray): Map<String, Double> {
        val start = graph.nodes.associate { it.id to it.machineCount }
        val order = ArrayDeque(marked)
        val first = HashSet<CoreModelNode>()
        fun size(anchors: List<CoreModelNode>, fixed: Set<String>): Map<String, Double> {
            start.forEach { (id, c) -> graph.findNodeById(id)!!.machineCount = c }
            warnings.clear()
            clamped[0] = false
            fitSideBranches(graph, anchors, null, countMode, warnings, clamped)
            return spread(graph, anchors, warnings, clamped, null, fixed)
        }
        while (true) {
            val anchors = ArrayList<CoreModelNode>()
            for (m in order) { if (anchors.none { groupOf(graph, it).contains(m.id) || graph.reaches(it.id, m.id) || graph.reaches(m.id, it.id) }) { anchors.add(m) } }
            val needed = size(anchors, setOf())
            if (anchors.size == marked.size) { return needed }
            fun use(m: CoreModelNode) = needed.getOrDefault(m.id, 0.0) / start.getValue(m.id)
            val short = marked.maxBy { use(it) }
            if (use(short) <= 1 + 1e-6) { return size(anchors, held) }
            if (!first.add(short)) { return size(anchors, held).also { warnings[short.id] = Divergence.ANCHOR_CONFLICT } }
            order.remove(short)
            order.addFirst(short)
        }
    }

    fun setCount(graph: CoreModelGraph, n: CoreModelNode, count: Double) {
        n.machineCount = count
        if (n.isCompoundNode) { graph.syncCompoundParameters(n) }
    }

    /** The anchor and the other layers of its compound recipe. */
    fun groupOf(graph: CoreModelGraph, n: CoreModelNode): Set<String> =
        linkedSetOf(n.id).apply { if (n.isCompoundNode) { graph.findCompoundSiblingNodes(n.compoundGroupId).mapTo(this) { it.id } } }

    /**
     * Fits the machines of each side branch to each other: the machine that lets the most of the others keep their count is the branch's own anchor (the
     * bigger branch on a tie), so a second Balance changes nothing. Branches of a branch go first, as their demand counts for the machine feeding them.
     */
    fun fitSideBranches(graph: CoreModelGraph, around: List<CoreModelNode>, part: Set<String>?, countMode: Counts, warnings: MutableMap<String, Divergence>,
        clamped: BooleanArray) {
        for (branch in Spread(graph, around, LoopDemand.ALL, warnings, clamped, part).sideBranches()) {
            val machines = branch.map { graph.findNodeById(it)!! }.filter { !it.isJunction }
            val start = machines.associate { it.id to it.machineCount }
            fun sized(from: CoreModelNode, warnings: MutableMap<String, Divergence>, clamped: BooleanArray): Map<String, Double> {
                val counts = spread(graph, listOf(from), warnings, clamped, branch).filterKeys { start.containsKey(it) }
                return counts.mapValues { (id, c) -> quantize(graph, graph.findNodeById(id)!!, c, countMode, Rounding.UP) }
            }
            val own = machines.map { m ->
                val counts = sized(m, HashMap(), booleanArrayOf(false))
                start.forEach { (id, c) -> graph.findNodeById(id)!!.machineCount = c }
                Triple(m, counts.count { (id, c) -> abs(c - start.getValue(id)) > 1e-3 }, start.entries.sumOf { (id, c) -> counts[id] ?: c })
            }.minWithOrNull(compareBy({ it.second }, { -it.third }))?.first ?: continue
            fitSideBranches(graph, listOf(own), branch, countMode, warnings, clamped)
            sized(own, warnings, clamped).forEach { (id, c) -> setCount(graph, graph.findNodeById(id)!!, c) }
        }
    }

    /**
     * Unrounded counts for everything linked to the anchor. A loop that gives back all it uses fits at any size, so it is first sized only by what is asked of
     * it from outside, and that stands when the loop then feeds itself. Otherwise what the loop asks counts too; if the counts then keep growing (it cannot
     * feed itself), it runs once more with no demand from inside the loops. Each run begins at the counts the board had.
     *
     * An anchor used only inside its loop, like an electrolyzer between two reactors, says how big the loop is but not how the others share it: then the line
     * is sized round one of those that are used outside, and scaled to the anchor's count.
     */
    fun spread(graph: CoreModelGraph, around: List<CoreModelNode>, warnings: MutableMap<String, Divergence>, clamped: BooleanArray,
        part: Set<String>? = null, fixed: Set<String> = setOf()): Map<String, Double> {
        val start = graph.nodes.associateTo(HashMap()) { it.id to it.machineCount }
        fun reset() = start.forEach { (id, c) -> graph.findNodeById(id)!!.machineCount = c }
        val over = booleanArrayOf(false)
        val small = Spread(graph, around, LoopDemand.FEEDS_ITSELF, HashMap(), over, part, fixed)
        val anchor = around.first()
        for (other in if (around.size == 1) small.usedForAnchor(anchor) else listOf()) {
            other.machineCount = 1.0
            val capped = booleanArrayOf(false)
            val round = Spread(graph, listOf(other), LoopDemand.FEEDS_ITSELF, HashMap(), capped, part)
            val made = if (round.run() && !capped[0]) round.counts[anchor.id] else null
            if (made != null) {
                val counts = round.counts.mapValues { it.value * start.getValue(anchor.id) / made }
                counts.forEach { (id, c) -> graph.findNodeById(id)!!.machineCount = c }
                if (round.loopsAreFed()) { return counts }
            }
            reset()
        }
        if (small.exits.isNotEmpty()) {
            if (small.run() && !over[0] && small.loopsAreFed()) { return small.counts }
            reset()
        }
        val s = Spread(graph, around, LoopDemand.ALL, warnings, clamped, part, fixed)
        if (s.run()) { return s.counts }
        reset()
        return Spread(graph, around, LoopDemand.NONE, warnings, clamped, part, fixed).apply { run() }.counts
    }

    /**
     * One Balance run: the board's own flow rules ([CoreSolver.Flow]) at full speed, with the counts moved on the board until they settle. It sizes only
     * machines in [part] when that is given, and leaves those before the anchors that are [fixed] at the count they have.
     */
    class Spread(val g: CoreModelGraph, around: List<CoreModelNode>, demand: LoopDemand, val warnings: MutableMap<String, Divergence>, val clamped: BooleanArray,
        val part: Set<String>? = null, val fixed: Set<String> = setOf()) {
        val f = CoreSolver.Flow(g, ON)
        val ins = HashMap<String, MutableList<ConnectionEdge>>()
        val outs = HashMap<String, MutableList<ConnectionEdge>>()
        val counts = LinkedHashMap<String, Double>()
        val loop = HashMap<String, Set<String>>()
        val anchors: Set<String>
        val down: Set<String>
        val up = LinkedHashSet<String>()
        /** Loop machines sized only by their users outside the loop, like a reactor whose hydrogen goes round while its fuel leaves. */
        val exits = LinkedHashSet<String>()

        init {
            for (e in g.connections) {
                ins.getOrPut(e.toNodeId + ":" + e.inputIndex) { ArrayList() }.add(e)
                ins.getOrPut(e.toNodeId) { ArrayList() }.add(e)
                outs.getOrPut(e.fromNodeId) { ArrayList() }.add(e)
            }
            for (part in CoreSolver.stronglyConnected(g)) {
                if (part.size > 1 || outs(part.first()).any { part.contains(it.toNodeId) }) { for (id in part) { loop[id] = part } }
            }
            anchors = around.flatMapTo(LinkedHashSet()) { groupOf(g, it) }
            if (demand == LoopDemand.NONE) {
                for (e in g.connections) {
                    if (loop.containsKey(e.fromNodeId) && loop.getValue(e.fromNodeId).contains(e.toNodeId) && !anchors.contains(e.toNodeId)) { f.skip.add(e) }
                }
            }
            val suppliers = HashSet<String>()
            for (id in anchors) { feeders(id, null, suppliers, OFF) }
            down = reach(anchors, ON) { !anchors.contains(it) && !suppliers.contains(it) }
            val from = anchors + down
            up.addAll(reach(from, OFF) { !anchors.contains(it) && !down.contains(it) })
            f.noVoid.addAll(from)
            for (id in anchors) { counts[id] = g.findNodeById(id)!!.machineCount }
            if (demand == LoopDemand.FEEDS_ITSELF) { findExits() }
        }

        /**
         * Before the anchor: every loop machine with a user outside the loop. After it: only one that nothing outside the loop drives, and whose users are
         * all reached another way too, or nothing would size those.
         */
        fun findExits() {
            for (id in down + up) {
                val ring = loop[id] ?: continue
                if (node(id).isJunction || down.contains(id) && ring.any { anchors.contains(it) }) { continue }
                val users = usersOutside(id, ring)
                val isExit = if (up.contains(id)) users.any { up.contains(it) || down.contains(it) || anchors.contains(it) }
                    else users.isNotEmpty() && ins(id).none { !ring.contains(it.fromNodeId) && (anchors.contains(it.fromNodeId) || down.contains(it.fromNodeId)) }
                        && reach(anchors, ON) { down.contains(it) && it != id && !exits.contains(it) }.containsAll(users)
                if (isExit) { exits.add(id) }
            }
            g.connections.filterTo(f.skip) { exits.contains(it.fromNodeId) && loop.getValue(it.fromNodeId).contains(it.toNodeId) && !anchors.contains(it.toNodeId) }
        }

        /** The machines outside its loop that a loop machine feeds, looking through junctions. */
        fun usersOutside(id: String, ring: Set<String>) = (reach(setOf(id), ON) { !ring.contains(it) && node(it).isJunction } + id).flatMap { outs(it) }
            .map { it.toNodeId }.filter { !ring.contains(it) && !node(it).isJunction }

        /** For an anchor used only inside its loop: the machines of that loop with users outside it. */
        fun usedForAnchor(anchor: CoreModelNode): List<CoreModelNode> {
            val ring = loop[anchor.id]
            if (ring == null || anchor.isJunction || usersOutside(anchor.id, ring).isNotEmpty()) { return listOf() }
            return g.nodes.filter { ring.contains(it.id) && !it.isJunction && !anchors.contains(it.id) && usersOutside(it.id, ring).isNotEmpty() }
        }

        /** Whether every loop machine of this run gets all it needs at the counts now on the board. */
        fun loopsAreFed(): Boolean {
            val now = CoreSolver.Flow(g, ON).apply { computeWires() }
            return (anchors + down + up).none { loop.containsKey(it) && hasUnmetDemand(g, node(it), now) }
        }

        fun ins(key: String): List<ConnectionEdge> = ins[key] ?: listOf()
        fun outs(key: String): List<ConnectionEdge> = outs[key] ?: listOf()
        fun node(id: String) = g.findNodeById(id)!!

        /**
         * Sizes every machine after the anchor to what reaches it and every machine before it to what is asked of it, until nothing moves. A loop
         * that feeds back slowly settles geometrically, so once the steps shrink by a steady ratio the counts jump to where that ends.
         * False if the counts were still moving at the end.
         */
        fun run(): Boolean {
            val ids = down.filter { !node(it).isJunction } + up.filter { !node(it).isJunction && !fixed.contains(it) }
            var step: DoubleArray? = null
            var ratio = 0.0
            for (pass in 0 until 500) {
                val before = DoubleArray(ids.size) { node(ids[it]).machineCount }
                val now = DoubleArray(ids.size)
                f.computeWires()
                var moved = 0.0
                for (id in ids) {
                    val need = if (down.contains(id) && !exits.contains(id)) reached(node(id)) else asked(node(id))
                    if (need > EPS) { moved = max(moved, put(node(id), need)) }
                }
                if (moved < 1e-9) { return true }
                var size = 0.0
                var last = 0.0
                for (i in ids.indices) {
                    now[i] = node(ids[i]).machineCount - before[i]
                    size += abs(now[i])
                    if (step != null) { last += abs(step[i]) }
                }
                val r = if (last > 0) size / last else 0.0
                if (r > 0 && r < 0.999 && abs(r - ratio) < 1e-3 * r) {
                    for (i in ids.indices) { put(node(ids[i]), max(1e-4, node(ids[i]).machineCount + now[i] * r / (1 - r))) }
                    step = null
                    ratio = 0.0
                    continue
                }
                step = now
                ratio = r
            }
            return false
        }

        /**
         * A machine after the anchor: as many as its worst-fed slot can keep busy. Each wire into a slot covers an even part; only the wires from the
         * anchor's side size it (an infinite source gives what is asked, so it sizes nothing). The producers before it are split again first, so a chain
         * settles in one pass. With [exits], what comes round its own loop sizes a machine only when nothing else does.
         */
        fun reached(n: CoreModelNode): Double {
            val ring = if (exits.isEmpty()) null else loop[n.id]
            var need = Double.MAX_VALUE
            var round = Double.MAX_VALUE
            for (i in n.inputs.indices) {
                var supply = 0.0
                var driven = 0
                val wires = ins(n.id + ":" + i)
                for (e in wires) {
                    val from = HashSet<String>()
                    val p = node(e.fromNodeId)
                    if (p.isJunction) {
                        feeders(p.id, 0, from, ON)
                        from.add(p.id)
                    }
                    else { from.addAll(groupOf(g, p)) }
                    if (p.isInfiniteSupply || from.none { anchors.contains(it) || down.contains(it) && (!exits.contains(it) || loop[it] == ring) }) { continue }
                    driven++
                    val out = if (p.isJunction) 0 else e.outputIndex
                    f.split(p, out, f.output(p, out))
                    supply += f.flow.getOrDefault(e, 0.0)
                }
                val single = n.calculateSingleMachineInputRate(n.inputs[i])
                if (driven == 0 || single <= 1e-4) { continue }
                val count = supply * wires.size / driven / single
                if (ring != null && wires.all { ring.contains(it.fromNodeId) }) { round = min(round, count) }
                else { need = min(need, count) }
            }
            return when { need < Double.MAX_VALUE -> need; round < Double.MAX_VALUE -> round; else -> 0.0 }
        }

        /** A machine before the anchor: enough for its most asked-for output, shared by the split rules. */
        fun asked(n: CoreModelNode): Double {
            var need = 0.0
            for (out in n.outputs.indices) {
                val single = n.calculateSingleMachineOutputRate(n.outputs[out])
                if (single > 1e-4) { need = max(need, f.portDemand(n, out, RateBasis.NOMINAL) / single) }
            }
            return need
        }

        /** Sets a count on the board (and its compound layers), at most the safety ceiling; returns how far it moved, relative to its size. */
        fun put(n: CoreModelNode, count: Double): Double {
            var c = count
            if (c >= MAX_BALANCE_COUNT - EPS) {
                warnings[n.id] = if (n.outputs.any { n.calculateSingleMachineOutputRate(it) < EPS }) Divergence.MICRO_YIELD_CLAMP else Divergence.SAFETY_CLAMP
                clamped[0] = true
                c = MAX_BALANCE_COUNT
            }
            var moved = 0.0
            for (id in groupOf(g, n)) {
                val old = counts.put(id, c)
                node(id).machineCount = c
                moved = max(moved, if (old == null) 1.0 else abs(old - c) / max(1.0, c))
            }
            return moved
        }

        /** Machines feeding a slot (any slot when input is null), looking through junctions; supply junctions count too when asked. */
        fun feeders(id: String, input: Int?, out: MutableSet<String>, junctionSources: Toggle) {
            val todo = ArrayDeque(listOf(if (input == null) id else "$id:$input"))
            val seen = HashSet<String>()
            while (!todo.isEmpty()) {
                for (e in ins(todo.poll())) {
                    val p = node(e.fromNodeId)
                    if (!p.isJunction) {
                        out.addAll(groupOf(g, p))
                        continue
                    }
                    if (junctionSources == ON && (p.isExternalSupply || p.isInfiniteSupply || p.anchoring == Anchoring.ANCHOR)) { out.add(p.id) }
                    if (seen.add(p.id)) { todo.add(p.id + ":0") }
                }
            }
        }

        /** The linked groups this run does not size but whose input comes from a machine it does size. */
        fun sideBranches(): List<Set<String>> {
            val sized = anchors + down + up
            val seen = HashSet<String>()
            fun isSide(id: String) = !sized.contains(id) && (part == null || part.contains(id))
            return sized.flatMap { outs(it) }.map { it.toNodeId }.filter { isSide(it) }.mapNotNull { first ->
                if (!seen.add(first)) { return@mapNotNull null }
                val branch = LinkedHashSet<String>()
                val todo = ArrayDeque(listOf(first))
                while (!todo.isEmpty()) {
                    val id = todo.poll()
                    branch.add(id)
                    for (next in outs(id).map { it.toNodeId } + ins(id).map { it.fromNodeId } + groupOf(g, node(id))) {
                        if (isSide(next) && seen.add(next)) { todo.add(next) }
                    }
                }
                branch
            }
        }

        /** Everything reachable along (or against) the wires, with compound layers, passing the filter. */
        fun reach(start: Set<String>, forward: Toggle, keep: (String) -> Boolean): Set<String> {
            val found = LinkedHashSet<String>()
            val todo = ArrayDeque(start)
            while (!todo.isEmpty()) {
                val id = todo.poll()
                for (e in if (forward == ON) outs(id) else ins(id)) {
                    for (next in groupOf(g, node(if (forward == ON) e.toNodeId else e.fromNodeId))) {
                        if ((part == null || part.contains(next)) && keep(next) && found.add(next)) { todo.add(next) }
                    }
                }
            }
            return found
        }
    }

    /** Whether a machine (or a draining junction) gets less than it needs at the current counts, with every machine at full speed. */
    fun hasUnmetDemand(graph: CoreModelGraph, n: CoreModelNode, f: CoreSolver.Flow = CoreSolver.Flow(graph, ON).apply { computeWires() }): Boolean {
        if (n.isJunction) { return n.isFixedDrain && n.externalDrainRate > 0.0 && f.supply(f.ins(n.id, 0)) < n.externalDrainRate - 2e-4 }
        for (i in n.inputs.indices) {
            val need = n.getInputSlotRate(i, RateBasis.NOMINAL)
            if (f.ins(n.id, i).isNotEmpty() && need > 1e-5 && f.supply(f.ins(n.id, i)) < need * (1.0 - EPS) - EPS) { return true }
        }
        return false
    }

    /** No waste: the smallest anchor count (up to the limit) where every machine is whole, within tolerance. */
    fun balanceHarmonized(graph: CoreModelGraph, anchor: CoreModelNode): Result {
        val before = graph.nodes.associateTo(HashMap()) { it.id to it.machineCount }
        anchor.machineCount = 1.0
        balanceFromAnchor(graph, anchor, Counts.FRACTIONAL)
        val ratios = graph.nodes.filter { !it.isJunction && it.machineCount > EPS }.map { it.machineCount }
        before.forEach { (id, c) -> graph.findNodeById(id)!!.machineCount = c }
        val maxScale = max(1, CoreStorage.settings.maxHarmonizeScale)
        val tolerance = max(0.0, CoreStorage.settings.harmonizeSurplusTolerance)
        var best = 1
        var bestScore = Double.MAX_VALUE
        for (scale in 1..maxScale) {
            var score = 0.0
            var worst = 0.0
            var machines = 0.0
            var fits = true
            for (r in ratios) {
                val scaled = r * scale
                val whole = max(1.0, Math.round(scaled).toDouble())
                val err = abs(scaled - whole) / max(1.0, scaled)
                fits = fits and (if (tolerance <= 1e-5) abs(scaled - Math.round(scaled)) <= 0.005
                    else scaled < 0.8 || abs(scaled - whole) / scaled <= tolerance)
                if (scaled >= 0.8) { worst = max(worst, err) }
                score += err * 10.0
                machines += whole
            }
            if (fits) {
                best = scale
                break
            }
            score += (if (worst <= tolerance) 0.0 else (worst - tolerance) * 100.0) + machines * 0.1
            if (score < bestScore) {
                bestScore = score
                best = scale
            }
        }
        anchor.machineCount = best.toDouble()
        return balanceFromAnchor(graph, anchor, Counts.WHOLE)
    }

    /** How many consumers a new wire from this slot keeps busy, counting existing feeds. Rounded down. */
    fun calculateConsumerMatchCount(graph: CoreModelGraph, producer: CoreModelNode, out: Int, consumer: CoreModelNode, input: Int): Double {
        if (consumer.isJunction || out < 0 || out >= producer.outputs.size || input < 0 || input >= consumer.inputs.size) { return 1.0 }
        val speed = if (producer.efficiency > 0.00001) producer.efficiency else 1.0
        val made = if (producer.isJunction) CoreSolver.output(graph, producer, out)
            else producer.calculateSingleMachineOutputRate(producer.outputs[out]) * producer.machineCount * speed
        val single = consumer.calculateSingleMachineInputRate(consumer.inputs[input])
        if (single <= EPS) { return 1.0 }
        return quantize(graph, consumer, (made + otherSupply(graph, consumer, input, producer.id)) / single,
            if (graph.isShared(consumer)) Counts.FRACTIONAL else Counts.WHOLE, Rounding.DOWN)
    }

    /** How many producers a new wire into this consumer slot needs, after what already feeds it. Rounded up. */
    fun calculateProducerMatchCount(graph: CoreModelGraph, producer: CoreModelNode, out: Int, consumer: CoreModelNode, input: Int): Double {
        if (producer.isJunction || out < 0 || out >= producer.outputs.size || input < 0 || input >= consumer.inputs.size) { return 1.0 }
        val need = if (consumer.isJunction) CoreSolver.demand(graph, consumer, input)
            else consumer.calculateSingleMachineInputRate(consumer.inputs[input]) * consumer.machineCount
        val speed = if (producer.efficiency > 0.00001) producer.efficiency else 1.0
        val single = producer.calculateSingleMachineOutputRate(producer.outputs[out]) * speed
        if (single <= EPS) { return 1.0 }
        return quantize(graph, producer, max(0.0, need - otherSupply(graph, consumer, input, producer.id)) / single,
            if (graph.isShared(producer)) Counts.FRACTIONAL else Counts.WHOLE, Rounding.UP)
    }

    fun otherSupply(graph: CoreModelGraph, consumer: CoreModelNode, input: Int, except: String): Double {
        var total = 0.0
        for (e in graph.connections) {
            if (e.toNodeId != consumer.id || e.inputIndex != input || e.fromNodeId == except) { continue }
            val p = graph.findNodeById(e.fromNodeId)!!
            val wires = graph.connections.count { it.fromNodeId == p.id && it.outputIndex == e.outputIndex && !graph.findNodeById(it.toNodeId)!!.isVoidSink }
            if (e.outputIndex < p.outputs.size) { total += CoreSolver.output(graph, p, e.outputIndex) / max(1, wires) }
        }
        return total
    }
}
