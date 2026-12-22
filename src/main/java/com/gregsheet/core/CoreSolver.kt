package com.gregsheet.core
import java.util.ArrayDeque
import java.util.Collections
import java.util.TreeMap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
/**
 * The steady state of one board: how fast each machine runs and how much each wire carries.
 * Every machine starts at full speed; then, until nothing changes, each wire gets its share of what its producer makes and
 * each machine slows to what its inputs can feed. Loops settle by themselves this way. [flow] keeps the result on
 * the graph until the board changes.
 */
object CoreSolver {
    /** Whether a slot has a wire. */
    enum class Wiring { UNWIRED, WIRED }

    /** What one slot needs or makes, and what its wires bring or take. */
    data class PortFlowStats(val requiredOrProducedRate: Double, val connectedRate: Double, val connectionCount: Int, val wiring: Wiring,
        val effectiveRate: Double, val upstreamThrottled: Toggle, val recirculating: Toggle, val externalSupplyRate: Double, val loopSupplyRate: Double,
        val recirculationRatio: Double, val unfedDampedLoop: Toggle) {
        constructor(requiredOrProducedRate: Double, connectedRate: Double, connectionCount: Int, wiring: Wiring) : this(requiredOrProducedRate, connectedRate,
            connectionCount, wiring, requiredOrProducedRate, OFF, OFF, 0.0, 0.0, 0.0, OFF)
        @get:JvmName("getRatio") val ratio: Double get() = if (requiredOrProducedRate <= EPS) 1.0 else connectedRate / requiredOrProducedRate
        @get:JvmName("getPercent") val percent: Double get() = ratio * 100.0
        fun surplusRate() = max(0.0, requiredOrProducedRate - connectedRate)
        /** A difference this small is not worth a word: half a percent, as for the reason on a card ([FULL_SPEED]). */
        val slack get() = max(0.001, min(requiredOrProducedRate, connectedRate) * (1 - FULL_SPEED))
        val isBalanced: Boolean get() = wiring == Wiring.WIRED && abs(connectedRate - requiredOrProducedRate) <= slack
        val isInputDeficit: Boolean get() = wiring != Wiring.UNWIRED && recirculating != ON && connectedRate < requiredOrProducedRate - slack
            && connectedRate <= (if (effectiveRate > EPS) effectiveRate else requiredOrProducedRate) + slack
        val isOutputSurplus: Boolean get() = wiring == Wiring.WIRED && connectedRate < requiredOrProducedRate - slack
        val isOutputDeficit: Boolean get() = wiring == Wiring.WIRED && connectedRate > requiredOrProducedRate + slack
        companion object { val NONE = PortFlowStats(0.0, 0.0, 0, Wiring.UNWIRED) }
    }

    /** A loop on the board: its members, how much comes back round, and its slowest machine's speed. */
    data class Loop(val nodeIds: Set<String>, val gain: Double, val speed: Double) {
        fun contains(n: CoreModelNode) = nodeIds.contains(n.id)
        /** Runs below full speed: Fit Loop scales its machines down to that speed. */
        val isDamped: Boolean get() = speed > EPS && speed < 1.0 - EPS
    }

    /** A machine below this speed says why on its card. */
    const val FULL_SPEED = 0.995

    /**
     * Why a machine runs below full speed: its speed, the input that holds it back most (-1 when none does), and the kind. [spare] is the part of a machine
     * left over when only rounding the count up makes it slow (10.67 needed, 11 built: nothing to fix), and 0 when a whole machine could go.
     * In a dead loop [back] is the part of what goes round that comes back each time (1 when it is enough, or not known), whatever the machine counts, and
     * [outside] what the input needs per second from outside the loop for full speed.
     */
    data class Reason(val kind: Kind, val speed: Double, val port: Int, val spare: Double = 0.0, val back: Double = 1.0, val outside: Double = 0.0) {
        /** Short of an input; stopped because an input gets nothing; stopped in a loop whose machines all wait on each other. */
        enum class Kind { SHORT, STARVED, DEAD_LOOP }
        fun backPercent() = clamp(Math.round(back * 100).toInt(), 0, 99)
        fun percent() = if (kind == Kind.SHORT) max(1, Math.round(speed * 100).toInt()) else 0

        /** "0.33 machines spare", "62% · short Iron Dust", "Not running · no Iron Dust" or "Dead loop · gives back only 33%". */
        fun text(n: CoreModelNode): String {
            if (spare > 0) { return tr("reason.spare", Numbers.formatCount(spare)) }
            val item = if (port >= 0) n.inputs[port].displayName else null
            return when (kind) {
                Kind.SHORT -> if (item == null) tr("reason.slow", percent()) else tr("reason.short", percent(), item)
                Kind.STARVED -> if (item == null) tr("reason.stopped") else tr("reason.starved", item)
                Kind.DEAD_LOOP -> if (back < 1.0) tr("reason.dead_loop_back", backPercent()) else tr("reason.dead_loop")
            }
        }
    }

    /** Why a machine runs below full speed, or null when it runs at full speed. */
    fun reason(g: CoreModelGraph, n: CoreModelNode): Reason? = flow(g).reasons()[n.id]
    fun flow(g: CoreModelGraph): Flow = g.flow ?: Flow(g, OFF).settle().also { g.flow = it }

    /** Works out every machine's speed from scratch and stores it on the machines. */
    fun solve(g: CoreModelGraph): Map<String, Double> {
        g.cleanupInvalidConnections()
        return Flow(g, ON).settle().also { g.invalidatePortStatsCache(); g.flow = it }.eff
    }

    fun edgeFlow(g: CoreModelGraph, e: ConnectionEdge): Double = flow(g).flow.getOrDefault(e, 0.0)
    /** What flows through a source or sink tile's one slot: out of a source, into a sink. */
    fun tileFlow(g: CoreModelGraph, n: CoreModelNode) =
        g.connections.filter { if (n.supplyMode.tile == Side.OUTPUT) it.fromNodeId == n.id else it.toNodeId == n.id }.sumOf { edgeFlow(g, it) }
    /** What a producer slot sends out (a junction: what passes through it). */
    fun output(g: CoreModelGraph, n: CoreModelNode, out: Int) = flow(g).output(n, out)
    /** What one consumer slot takes at its current speed; through a junction, what the machines after it take. */
    fun demand(g: CoreModelGraph, n: CoreModelNode, input: Int) = flow(g).demand(n, input, RateBasis.EFFECTIVE)
    /** What all consumers on an output slot take, at their current speed or at full speed. */
    fun portDemand(g: CoreModelGraph, n: CoreModelNode, out: Int, basis: RateBasis) = flow(g).portDemand(n, out, basis)
    fun loopOf(g: CoreModelGraph, n: CoreModelNode) = flow(g).loops.firstOrNull { it.contains(n) }
    fun loops(g: CoreModelGraph): List<Loop> = flow(g).loops
    /** How a producer slot's output would be shared over its wires, by the split rules. */
    fun share(g: CoreModelGraph, p: CoreModelNode, out: Int, total: Double) = flow(g).allocate(p, flow(g).outs(p.id, out), total, mapOf())

    /** Fit Loop: slows a loop's machines to the speed it can keep. Returns old and new counts. */
    fun fitLoop(g: CoreModelGraph, n: CoreModelNode): Map<String, DoubleArray> {
        val changed = LinkedHashMap<String, DoubleArray>()
        val loop = loopOf(g, n)
        if (loop == null || !loop.isDamped) { return changed }
        for (id in loop.nodeIds) {
            val m = g.findNodeById(id)!!
            val before = m.machineCount
            val after = max(0.001, before * loop.speed)
            if (m.isJunction || abs(before - after) <= EPS) { continue }
            m.machineCount = after
            changed[id] = doubleArrayOf(before, after)
        }
        g.markSummaryDirty()
        return changed
    }

    /** What of an item goes round inside loops on a board, and the total flow into the loops' machines. */
    fun circulation(g: CoreModelGraph, item: Stack): DoubleArray {
        var inside = 0.0
        var total = 0.0
        for (loop in loops(g)) {
            for (e in g.connections) {
                val c = g.findNodeById(e.toNodeId)
                if (!loop.nodeIds.contains(e.toNodeId) || c!!.isJunction || e.inputIndex >= c.inputs.size
                    || !c.inputs[e.inputIndex].matchesOrAlternative(item)) { continue }
                total += edgeFlow(g, e)
                if (loop.nodeIds.contains(e.fromNodeId)) { inside += edgeFlow(g, e) }
            }
        }
        return doubleArrayOf(inside, total)
    }

    /** Finds a buffer junction feeding a consumer slot. */
    fun findConnectedBufferNode(graph: CoreModelGraph?, consumer: CoreModelNode, inputIndex: Int) = if (graph == null) null
        else flow(graph).ins(consumer.id, inputIndex).firstNotNullOfOrNull { e -> graph.findNodeById(e.fromNodeId)?.takeIf { it.isJunctionBuffer } }

    /** Wires by slot; with solving, every machine at full speed until [settle] or Balance moves them. */
    class Flow(val g: CoreModelGraph, val solving: Toggle) {
        val ins = HashMap<PortKey, MutableList<ConnectionEdge>>()
        val outs = HashMap<PortKey, MutableList<ConnectionEdge>>()
        val eff = HashMap<String, Double>()
        val flow = HashMap<ConnectionEdge, Double>()
        val through = HashMap<String, Double>()
        /** While working out speeds: each machine input's supply as a fraction of its need, from the last round. */
        val fed = HashMap<String, DoubleArray>()
        /** While working out speeds: the loop each node is in, and how fast each machine in one has to run for what its wires ask of it. */
        val ringOf = HashMap<String, Set<String>>()
        val wanted = HashMap<String, Double>()
        val loops = ArrayList<Loop>()
        val loopOf = HashMap<String, Loop>()
        /** Wires Balance leaves out when it sizes producers: demand from inside a loop that cannot feed itself. */
        val skip = HashSet<ConnectionEdge>()
        /** Producers whose void sinks get nothing while Balance sizes the machines after them, so those grow to use all of it. */
        val noVoid = HashSet<String>()
        /** Why each machine below full speed runs slow; worked out when first asked. */
        var reasons: Map<String, Reason>? = null

        init {
            for (e in g.connections) {
                ins.getOrPut(PortKey(e.toNodeId, Side.INPUT, e.inputIndex)) { ArrayList() }.add(e)
                outs.getOrPut(PortKey(e.fromNodeId, Side.OUTPUT, e.outputIndex)) { ArrayList() }.add(e)
            }
            for (n in g.nodes) { eff[n.id] = if (solving == ON || n.isJunction) 1.0 else n.efficiency }
        }

        /**
         * Wire flows, then (when solving) speeds again and again until they stop moving, then the loops. A board with loops does this twice, the second time
         * knowing how far what comes from outside a loop feeds its machines: what a loop shares out wrongly before that never comes back to it, though in a
         * factory it would wait in a tank.
         */
        fun settle(): Flow {
            settleSpeeds()
            val rings = if (solving == ON) stronglyConnected(g).filter { it.size > 1 } else listOf()
            if (rings.isNotEmpty()) {
                eff.keys.forEach { eff[it] = 1.0 }
                for (ring in rings) for (id in ring) {
                    ringOf[id] = ring
                    val ratios = fed[id] ?: continue
                    for (i in ratios.indices) if (ins(id, i).any { it.fromNodeId in ring }) ratios[i] = 1.0
                    wanted[id] = 1.0
                }
                settleSpeeds()
            }
            if (solving == ON) {
                for (n in g.nodes) {
                    val e = eff.getValue(n.id)
                    n.efficiency = if (e < 1e-9) 0.0 else e
                }
            }
            findLoops()
            return this
        }

        fun settleSpeeds() {
            for (pass in 0 until 5000) {
                computeWires()
                if (solving == OFF || !updateSpeeds()) { return }
            }
        }

        fun ins(id: String, port: Int): List<ConnectionEdge> = ins[PortKey(id, Side.INPUT, port)] ?: listOf()
        fun outs(id: String, port: Int): List<ConnectionEdge> = outs[PortKey(id, Side.OUTPUT, port)] ?: listOf()
        fun node(id: String) = g.findNodeById(id)
        fun speed(n: CoreModelNode): Double = eff.getOrDefault(n.id, 1.0)

        /** Every wire's flow from the current speeds; junctions pass on what came in last round until that stops changing. */
        fun computeWires() {
            through.clear()
            for (round in 0 until 200) {
                val before = HashMap(flow)
                for (p in g.nodes) { for (out in 0 until (if (p.isJunction) 1 else p.outputs.size)) { split(p, out, output(p, out)) } }
                var settled = true
                for (n in g.nodes) {
                    if (!n.isJunction) { continue }
                    val got = supply(ins(n.id, 0))
                    val old = through.put(n.id, got)
                    if (old == null || !close(old, got)) { settled = false }
                }
                for ((e, v) in flow) { if (!close(before.getOrDefault(e, Double.NaN), v)) { settled = false } }
                if (settled) { return }
            }
        }

        /** A machine's new speed: its worst-fed input decides. Returns whether any speed moved. */
        fun updateSpeeds(): Boolean {
            var changed = false
            for (n in g.nodes) {
                if (n.isJunction) { continue }
                var speed = 1.0
                val ratios = DoubleArray(n.inputs.size)
                for (i in n.inputs.indices) {
                    ratios[i] = fedRatio(n, i)
                    speed = min(speed, ratios[i])
                }
                fed[n.id] = ratios
                speed = max(0.0, speed)
                if (!close(eff.getValue(n.id), speed)) { changed = true }
                eff[n.id] = speed
            }
            // Halfway each time: two machines that feed one mixer would take turns otherwise.
            for ((id, old) in wanted) {
                val now = (old + wantedSpeed(node(id)!!)) / 2
                if (!close(old, now)) { changed = true }
                wanted[id] = now
            }
            // A layer of a compound recipe runs no faster than the layer before it.
            for (n in g.nodes) {
                if (!n.isCompoundNode || n.compoundLayerIndex <= 0) { continue }
                val prev = g.nodes.firstOrNull { it.isCompoundNode && it.compoundGroupId == n.compoundGroupId && it.compoundLayerIndex == n.compoundLayerIndex - 1 } ?: continue
                if (eff.getValue(prev.id) < eff.getValue(n.id) - 1e-12) {
                    eff[n.id] = eff.getValue(prev.id)
                    changed = true
                }
            }
            return changed
        }

        /** The speed that makes what its wires ask, at most 1. The least wanted output decides, as a machine stops when one is full; an unwired or voided one never is. */
        fun wantedSpeed(n: CoreModelNode) = min(1.0, n.outputs.indices.filter { out ->
            !n.voidedOutputs.contains(out) && n.getOutputSlotRate(out, RateBasis.NOMINAL) > EPS && outs(n.id, out).let { w -> w.isNotEmpty() && w.none { node(it.toNodeId)!!.isVoidSink } }
        }.minOfOrNull { portDemand(n, it, RateBasis.EFFECTIVE) / n.getOutputSlotRate(it, RateBasis.NOMINAL) } ?: 1.0)

        /** What one machine input gets as a fraction of its need at full speed, at most 1; 1 when unwired. Stress counts only in full. */
        fun fedRatio(n: CoreModelNode, i: Int): Double {
            val nominal = n.getInputSlotRate(i, RateBasis.NOMINAL)
            if (ins(n.id, i).isEmpty() || nominal <= 1e-5) { return 1.0 }
            val ratio = supply(ins(n.id, i)) / nominal
            return if (n.inputs[i].isStressUnit && ratio < 0.9999) 0.0 else min(1.0, ratio)
        }

        fun reasons(): Map<String, Reason> = reasons ?: findReasons().also { reasons = it }

        /**
         * Every machine below full speed with its worst-fed input. A stopped machine blames the machines that should feed its empty inputs
         * (through junctions); stopped machines that blame each other round a ring are a dead loop: nothing from outside starts them.
         */
        fun findReasons(): Map<String, Reason> {
            val found = HashMap<String, Reason>()
            val blame = HashMap<String, MutableSet<String>>()
            for (n in g.nodes) {
                /** Counts are kept to 4 decimals, so a very small one can miss full speed by that rounding alone. */
                if (n.isJunction || speed(n) >= FULL_SPEED || n.machineCount * (1 - speed(n)) < EPS) { continue }
                var port = -1
                var worst = 1.0 - 1e-6
                val feeders = HashSet<String>()
                for (i in n.inputs.indices) {
                    val ratio = fedRatio(n, i)
                    if (ratio < worst) {
                        worst = ratio
                        port = i
                    }
                    if (ratio <= EPS) { feeders(ins(n.id, i), feeders, HashSet()) }
                }
                val needed = n.machineCount * speed(n)
                val rounded = !n.isModule && speed(n) > EPS && ceil(needed - 1e-3) >= ceil(n.machineCount - 1e-3)
                found[n.id] = Reason(if (speed(n) <= EPS) Reason.Kind.STARVED else Reason.Kind.SHORT, speed(n), port,
                    if (rounded) n.machineCount - needed else 0.0)
                if (speed(n) <= EPS) { blame[n.id] = feeders }
            }
            blame.values.forEach { it.retainAll(blame.keys) }
            for (part in stronglyConnected(blame.keys, blame)) {
                val first = part.iterator().next()
                if (part.size < 2 && first !in blame.getValue(first)) { continue }
                val links = part.map { ringLink(it, part) }
                val back = if (null in links) 1.0 else links.fold(1.0) { all, l -> all * l!!.made / l.need }
                part.zip(links).forEach { (id, l) ->
                    found[id] = if (back < 1.0 - EPS) Reason(Reason.Kind.DEAD_LOOP, 0.0, l!!.port, 0.0, back, l.need - min(l.need * back, l.made))
                        else Reason(Reason.Kind.DEAD_LOOP, 0.0, found.getValue(id).port)
                }
            }
            return found
        }

        /** One machine's place in a ring: the input the ring feeds, what that needs and what the machine before it makes of it, both at full speed. */
        class RingLink(val port: Int, val need: Double, val made: Double)

        /**
         * The machine's one input fed by one other machine of the ring; null when there are more, since the ring then has no single way round. All of that
         * machine's output counts, so a ring that falls short here falls short however its wires are split.
         */
        fun ringLink(id: String, ring: Set<String>): RingLink? {
            val n = node(id)!!
            val (port, before) = n.inputs.indices.map { i -> i to HashSet<String>().also { feeders(ins(id, i), it, HashSet()) }.filter { it in ring } }
                .filter { it.second.isNotEmpty() }.singleOrNull() ?: return null
            val maker = node(before.singleOrNull() ?: return null)!!
            return RingLink(port, n.getInputSlotRate(port, RateBasis.NOMINAL),
                maker.outputs.indices.filter { n.inputs[port].matchesOrAlternative(maker.outputs[it]) }.sumOf { maker.getOutputSlotRate(it, RateBasis.NOMINAL) })
        }

        /** The machines behind these wires, looking through junctions. */
        fun feeders(wires: List<ConnectionEdge>, out: MutableSet<String>, seen: MutableSet<String>) {
            for (e in wires) {
                val p = node(e.fromNodeId) ?: continue
                if (!p.isJunction) { out.add(p.id) }
                else if (seen.add(p.id)) { feeders(ins(p.id, 0), out, seen) }
            }
        }

        /**
         * How fast a machine could use one input: limited by its other inputs only. Asking for less of an input because that same input
         * is short would make a starved machine ask for ever less, until it gets nothing.
         */
        fun allowed(c: CoreModelNode, input: Int): Double {
            if (solving == OFF) { return speed(c) }
            var limit = 1.0
            fed[c.id]?.forEachIndexed { j, r -> if (j != input) { limit = min(limit, r) } }
            return limit
        }

        fun supply(wires: List<ConnectionEdge>) = wires.sumOf { flow.getOrDefault(it, 0.0) }

        /** What a producer slot sends. A junction: what comes in + supply - drain; alone, what is asked. */
        fun output(p: CoreModelNode?, out: Int): Double = when {
            p == null || out < 0 -> 0.0
            !p.isJunction -> if (out < p.outputs.size) p.getOutputSlotRate(out, RateBasis.NOMINAL) * speed(p) else 0.0
            p.isInfiniteSupply -> portDemand(p, 0, RateBasis.EFFECTIVE)
            p.isExternalSupply && p.externalSupplyRate > 0.0 -> through.getOrDefault(p.id, 0.0) + p.externalSupplyRate
            p.isFixedDrain && p.externalDrainRate > 0.0 -> max(0.0, through.getOrDefault(p.id, 0.0) - p.externalDrainRate)
            else -> if (ins(p.id, 0).isEmpty()) portDemand(p, 0, RateBasis.EFFECTIVE) else through.getOrDefault(p.id, 0.0)
        }

        /** What a consumer slot takes: a machine at its speed; a junction its drain and what follows, less supply. */
        fun demand(c: CoreModelNode?, input: Int, basis: RateBasis, visiting: MutableSet<String> = HashSet()): Double {
            if (c == null || c.isVoidSink || !visiting.add(c.id)) { return 0.0 }
            try {
                if (!c.isJunction) {
                    return if (input < c.inputs.size) c.getInputSlotRate(input,
                        RateBasis.NOMINAL) * (if (basis == RateBasis.EFFECTIVE) allowed(c, input) else 1.0)
                        else 0.0
                }
                if (c.isInfiniteSupply) { return 0.0 }
                val d = (if (c.isFixedDrain) c.externalDrainRate else 0.0) + c.allocatedExportRate + portDemand(c, 0, basis, visiting)
                return if (c.isExternalSupply && !c.isLinkedJunction) max(0.0, d - c.externalSupplyRate) else d
            } finally { visiting.remove(c.id) }
        }

        /** What a producer slot must send so that, shared by its split rules, every wire gets what it asks. Wires in [skip] ask nothing. */
        fun portDemand(p: CoreModelNode, out: Int, basis: RateBasis, visiting: MutableSet<String> = HashSet()): Double {
            val wires = outs(p.id, out)
            val asks = wires.associateWithTo(HashMap()) { if (skip.contains(it)) 0.0 else asked(it, basis, visiting) }
            val sum = wires.sumOf { want(it, asks) }
            if (wires.size < 2 || gets(p, wires, asks, sum)) { return sum }
            var lo = sum
            var hi = max(2 * sum, EPS)
            for (i in 0 until 30) {
                if (gets(p, wires, asks, hi)) { break }
                lo = hi
                hi *= 2
            }
            if (!gets(p, wires, asks, hi)) { return sum }
            while (hi - lo > 1e-9 * hi) {
                val mid = (lo + hi) / 2
                if (gets(p, wires, asks, mid)) { hi = mid }
                else { lo = mid }
            }
            return hi
        }

        /** Whether sharing this total by the split rules gives every wire what it asks. */
        fun gets(p: CoreModelNode, wires: List<ConnectionEdge>, asked: Map<ConnectionEdge, Double>, total: Double): Boolean {
            val s = Splitter(wires, asked, setOf(), mode(p)).apply { run(total) }
            return wires.none { s.alloc.getOrDefault(it, 0.0) < want(it, asked) * (1 - 1e-9) - 1e-6 }
        }

        /** What a slot fed by several wires asks of one: what the others do not bring (as of the last round), but at least an even part. */
        fun asked(e: ConnectionEdge, basis: RateBasis, visiting: MutableSet<String>): Double {
            val need = demand(node(e.toNodeId), e.inputIndex, basis, visiting)
            val feeds = ins(e.toNodeId, e.inputIndex)
            if (feeds.size <= 1) { return need }
            return max(need / feeds.size, need - feeds.filter { it != e }.sumOf { flow.getOrDefault(it, 0.0) })
        }

        /** Shares a producer slot's output over its wires, and over links to other pages for a junction. */
        fun split(p: CoreModelNode, out: Int, total: Double) {
            val wires = ArrayList(outs(p.id, out))
            if (noVoid.contains(p.id)) { wires.removeIf { node(it.toNodeId)!!.isVoidSink } }
            val virtual = if (p.isJunction) CoreSolverWorkspace.virtualDemands(g, p) else mapOf()
            wires.addAll(virtual.keys)
            for (e in wires) { flow[e] = 0.0 }
            if (wires.isEmpty() || total <= 1e-5) { return }
            allocate(p, wires, total, virtual).forEach { (e, v) -> flow[e] = v }
        }

        /** How a producer's output is shared over these wires; links to other pages ask their given demand. */
        fun allocate(p: CoreModelNode, wires: List<ConnectionEdge>, total: Double, virtual: Map<ConnectionEdge, Double>): Map<ConnectionEdge, Double> {
            if (wires.size == 1 && !wires[0].hasFixedLimit()) {
                return mapOf(wires[0] to if (virtual.containsKey(wires[0])) min(total, virtual.getValue(wires[0])) else total)
            }
            val d = wires.associateWithTo(HashMap()) { virtual[it] ?: asked(it, RateBasis.EFFECTIVE, HashSet()) }
            if (mode(p).let { it == null || it == SplitMode.PROPORTIONAL } && wires.none { it.priority != 0 }) { ringOf[p.id]?.let { wantedFirst(d, total, it) } }
            return Splitter(wires, d, virtual.keys, mode(p)).apply { run(total) }.alloc
        }

        /**
         * When a loop has too little for all, its machines first get what their own users need of them, and then what is left goes by what each could use. By that
         * alone a count that was rounded up would take from the others for something nobody uses. Machines outside the loop keep the part they had.
         */
        fun wantedFirst(asks: MutableMap<ConnectionEdge, Double>, total: Double, ring: Set<String>) {
            val all = asks.values.sum()
            val inside = asks.filterKeys { it.toNodeId in ring }
            val sum = inside.values.sum()
            if (all <= total || inside.size < 2 || sum <= EPS) { return }
            val first = inside.mapValues { (e, ask) -> ask * min(1.0, (wanted[e.toNodeId] ?: 1.0) / max(EPS, allowed(node(e.toNodeId)!!, e.inputIndex))) }
            val least = first.values.sum()
            val part = total * sum / all
            for (e in asks.keys) { asks[e] = asks.getValue(e) * total / all }
            for ((e, ask) in first) { asks[e] = if (part < least) ask * part / least else ask + (inside.getValue(e) - ask) * (part - least) / (sum - least) }
        }

        /**
         * Sharing: fixed limits, then priority, then Proportional / Equal / Weighted; voids take the rest.
         * Sums go through [total] (DoubleStream.sum, like the Java did): it adds with compensation, so a plain loop would change the last digits.
         */
        inner class Splitter(val wires: List<ConnectionEdge>, val demand: Map<ConnectionEdge, Double>, val virtual: Set<ConnectionEdge>, mode: SplitMode?) {
            val mode = mode ?: SplitMode.PROPORTIONAL
            val alloc = LinkedHashMap<ConnectionEdge, Double>()
            fun isVoid(e: ConnectionEdge) = !virtual.contains(e) && node(e.toNodeId)?.isVoidSink == true

            /** A fixed-drain junction at the end of the line takes no more than its drain. */
            fun capped(e: ConnectionEdge) = virtual.contains(e) || node(e.toNodeId)?.let { it.isFixedDrain && outs(it.id, 0).isEmpty() } == true
            fun <T> Collection<T>.total(f: (T) -> Double) = stream().mapToDouble { f(it) }.sum()
            fun weight(e: ConnectionEdge) = if (mode == SplitMode.WEIGHTED) ConnectionEdge.sanitizeWeight(e.weight) else 1.0

            fun cap(e: ConnectionEdge, whenNoDemand: Double): Double {
                val dm = demand.getValue(e)
                if (e.hasFixedLimit()) { return if (dm > EPS) min(dm, e.fixedFlowLimit) else e.fixedFlowLimit }
                return if (dm > EPS) dm else whenNoDemand
            }

            fun run(total: Double) {
                val (voids, normal) = wires.partition { isVoid(it) }
                for (e in voids) { alloc[e] = 0.0 }
                if (wires.any { it.priority != 0 }) { byPriority(normal, voids, total) }
                else if (mode != SplitMode.PROPORTIONAL) { byWeight(normal, voids, total) }
                else { proportional(total) }
            }

            fun proportional(total: Double) {
                var rest = total
                val free = ArrayList<ConnectionEdge>()
                for (e in wires) {
                    if (!e.hasFixedLimit()) {
                        free.add(e)
                        continue
                    }
                    val a = min(e.fixedFlowLimit, rest)
                    alloc[e] = a
                    rest = max(0.0, rest - a)
                }
                if (free.size == 1) { alloc[free[0]] = rest }
                if (free.size <= 1) { return }
                val (voids, normal) = free.partition { isVoid(it) }
                val need = normal.total { demand.getValue(it) }
                if (need <= EPS) {
                    share(if (voids.isEmpty()) free else voids, rest)
                    if (voids.isNotEmpty()) { share(normal, 0.0) }
                } else if (rest >= need - EPS) {
                    val surplus = rest - need
                    val shareable = normal.filter { !capped(it) }.total { demand.getValue(it) }
                    for (e in normal) {
                        val extra = !capped(e) && voids.isEmpty() && shareable > EPS
                        alloc[e] = demand.getValue(e) + (if (extra) surplus * demand.getValue(e) / shareable else 0.0)
                    }
                    share(voids, if (voids.isEmpty()) 0.0 else surplus)
                } else {
                    for (e in normal) { alloc[e] = rest * demand.getValue(e) / need }
                    share(voids, 0.0)
                }
            }

            fun byWeight(normal: List<ConnectionEdge>, voids: List<ConnectionEdge>, total: Double) {
                if (normal.isEmpty()) { return share(voids, total) }
                val caps = HashMap<ConnectionEdge, Double>()
                var uncapped = false
                var sum = 0.0
                for (e in normal) {
                    val c = if (voids.isEmpty()) (if (e.hasFixedLimit()) e.fixedFlowLimit else Double.MAX_VALUE) else cap(e, Double.MAX_VALUE)
                    caps[e] = c
                    if (c == Double.MAX_VALUE) { uncapped = true }
                    else { sum += c }
                }
                if (voids.isEmpty() || uncapped) { return fill(normal, caps, total) }
                if (sum <= EPS) {
                    share(voids, total)
                    for (e in normal) { alloc[e] = 0.0 }
                } else if (total >= sum - EPS) {
                    for (e in normal) { alloc[e] = caps.getValue(e) }
                    share(voids, max(0.0, total - sum))
                }
                else { fill(normal, caps, total) }
            }

            fun byPriority(normal: List<ConnectionEdge>, voids: List<ConnectionEdge>, total: Double) {
                if (normal.isEmpty()) { return share(voids, total) }
                val caps = normal.associateWithTo(HashMap()) { cap(it, 0.0) }
                val tiers = normal.groupByTo(TreeMap<Int, MutableList<ConnectionEdge>>(reverseOrder())) { it.priority }
                if (caps.values.total { it } <= EPS) {
                    if (voids.isNotEmpty()) {
                        share(voids, total)
                        for (e in normal) { alloc[e] = 0.0 }
                    }
                    else { tiers.values.forEachIndexed { i, tier -> share(tier, if (i == 0) total else 0.0) } }
                    return
                }
                var rest = total
                for (tier in tiers.values) {
                    val need = tier.total { caps.getValue(it) }
                    if (rest <= 1e-6 || need <= EPS) {
                        share(tier, 0.0)
                        if (rest <= 1e-6) { rest = 0.0 }
                    } else if (rest >= need - EPS) {
                        for (e in tier) { alloc[e] = caps.getValue(e) }
                        rest = max(0.0, rest - need)
                    } else {
                        if (mode == SplitMode.PROPORTIONAL) { for (e in tier) { alloc[e] = rest * caps.getValue(e) / need } }
                        else { fill(tier, caps, rest) }
                        rest = 0.0
                    }
                }
                if (rest <= EPS) { return }
                if (voids.isNotEmpty()) { return share(voids, rest) }
                val open = normal.filter { !it.hasFixedLimit() && !capped(it) }
                val need = open.total { demand.getValue(it) }
                val weights = open.total { weight(it) }
                for (e in open) {
                    val part = when {
                        mode == SplitMode.WEIGHTED -> if (weights <= EPS) 1.0 / open.size else weight(e) / weights
                        mode == SplitMode.EQUAL || need <= EPS -> 1.0 / open.size
                        else -> demand.getValue(e) / need
                    }
                    alloc.merge(e, rest * part) { a, b -> a + b }
                }
            }

            /** Shares out by weight, giving any wire whose cap is below its share just its cap, and sharing the rest again. */
            fun fill(list: List<ConnectionEdge>, caps: Map<ConnectionEdge, Double>, total: Double) {
                val active = ArrayList(list)
                var rest = total
                while (active.isNotEmpty() && rest > EPS) {
                    val weights = active.total { weight(it) }
                    val left = rest
                    val n = active.size
                    val full = active.filter { caps.getValue(it) <= (if (weights <= 1e-6) left / n else left * weight(it) / weights) + 1e-6 }
                    if (full.isEmpty()) {
                        for (e in active) { alloc[e] = if (weights <= 1e-6) left / n else left * weight(e) / weights }
                        return
                    }
                    for (e in full) {
                        alloc[e] = caps.getValue(e)
                        rest = max(0.0, rest - caps.getValue(e))
                        active.remove(e)
                    }
                }
                for (e in active) { alloc[e] = 0.0 }
            }

            fun share(list: List<ConnectionEdge>, total: Double) {
                val weights = list.total { weight(it) }
                for (e in list) { alloc[e] = when { total <= 1e-6 -> 0.0; weights <= 1e-6 -> total / list.size; else -> total * weight(e) / weights } }
            }
        }

        /** The loops on the board, from its strongly connected parts, with the gain of what circulates inside each. */
        fun findLoops() {
            for (part in stronglyConnected(g)) {
                val selfWire = part.size == 1 && g.connections.any { part.contains(it.fromNodeId) && part.contains(it.toNodeId) }
                if (part.size < 2 && !selfWire) { continue }
                val circulating = HashMap<String, DoubleArray>()
                var slowest = 1.0
                for (id in part) {
                    val n = node(id)
                    if (n == null || n.isJunction) { continue }
                    slowest = min(slowest, speed(n))
                    for (out in n.outputs.indices) {
                        val wires = outs(id, out)
                        val inside = wires.count { part.contains(it.toNodeId) }
                        if (inside > 0) {
                            circulating.getOrPut(key(n.outputs[out])) { DoubleArray(2) }[0] += n.getOutputSlotRate(out, RateBasis.NOMINAL) * inside / wires.size
                        }
                    }
                    for (i in n.inputs.indices) {
                        if (ins(id, i).any { part.contains(it.fromNodeId) }) {
                            circulating.getOrPut(key(n.inputs[i])) { DoubleArray(2) }[1] += n.getInputSlotRate(i, RateBasis.NOMINAL)
                        }
                    }
                }
                var gain = 1.0
                for (md in circulating.values) { if (md[0] > 0 && md[1] > EPS) { gain *= md[0] / md[1] } }
                val loop = Loop(Collections.unmodifiableSet(part), gain, slowest)
                loops.add(loop)
                for (id in part) { loopOf[id] = loop }
            }
        }

        /** Input slot numbers: need at full and current speed, what wires bring, and what comes round a loop. */
        fun inputStats(n: CoreModelNode, input: Int): PortFlowStats {
            if (input < 0 || (if (n.isJunction) input != 0 else input >= n.inputs.size)) { return PortFlowStats.NONE }
            val drain = if (n.isFixedDrain) n.externalDrainRate else 0.0
            val nominal = if (n.isJunction) portDemand(n, 0, RateBasis.NOMINAL) + drain else n.getInputSlotRate(input, RateBasis.NOMINAL)
            val wanted = if (n.isJunction) portDemand(n, 0, RateBasis.EFFECTIVE) + drain else n.getInputSlotRate(input, RateBasis.EFFECTIVE)
            val wires = ins(n.id, input)
            var got = supply(wires)
            var count = wires.size
            if (n.isJunction && (n.isInfiniteSupply || n.isExternalSupply && n.externalSupplyRate > 0.0)) {
                got = if (n.isInfiniteSupply) Double.POSITIVE_INFINITY else got + n.externalSupplyRate
                count = max(1, count)
            }
            val connected = count > 0
            val throttled = connected && wanted < nominal - 0.001 && got > wanted + 0.001
            val loop = if (n.isJunction) null else loopOf[n.id]
            val fromLoop = if (loop == null) 0.0 else wires.filter { loop.nodeIds.contains(it.fromNodeId) }.sumOf { flow.getOrDefault(it, 0.0) }
            val short = connected && got < nominal - 0.001
            val unfed = loop != null && short && got - fromLoop <= EPS && wires.any { loop.nodeIds.contains(it.fromNodeId) }
            val recirculating = loop != null && short && fromLoop > EPS && !unfed
            return PortFlowStats(nominal, got, count, if (connected) Wiring.WIRED else Wiring.UNWIRED, min(wanted, got), toggle(throttled),
                toggle(recirculating), if (recirculating) got - fromLoop else 0.0, if (recirculating) fromLoop else 0.0,
                if (recirculating || unfed) loop!!.gain else 0.0, toggle(unfed))
        }

        fun outputStats(n: CoreModelNode, out: Int): PortFlowStats {
            if (out < 0 || (if (n.isJunction) out != 0 else out >= n.outputs.size)) { return PortFlowStats.NONE }
            val made = output(n, out)
            var taken = 0.0
            var count = 0
            for (e in outs(n.id, out)) {
                val c = node(e.toNodeId)
                if (c == null || c.isVoidSink) { continue }
                count++
                if (e.hasFixedLimit()) {
                    taken += e.fixedFlowLimit
                    continue
                }
                val want = demand(c, e.inputIndex, RateBasis.EFFECTIVE)
                val into = ins(c.id, e.inputIndex).sumOf { output(node(it.fromNodeId), it.outputIndex) }
                taken += if (into > EPS) want * made / into else want
            }
            return PortFlowStats(made, taken, count, if (count > 0) Wiring.WIRED else Wiring.UNWIRED)
        }

        companion object {
            fun close(a: Double, b: Double) = abs(a - b) <= 1e-9 * max(1.0, abs(b))
            fun want(e: ConnectionEdge, asked: Map<ConnectionEdge, Double>) = if (e.hasFixedLimit()) min(asked.getValue(e), e.fixedFlowLimit)
                else asked.getValue(e)
            fun mode(p: CoreModelNode): SplitMode? = if (p.isJunction) p.junctionSplitMode else SplitMode.PROPORTIONAL
            fun key(s: Stack) = "${s.type}:${s.id}"
        }
    }

    /** Strongly connected parts of the board (Tarjan's method). */
    fun stronglyConnected(g: CoreModelGraph) = stronglyConnected(g.nodes.map { it.id }, g.connections.groupByTo(HashMap(), { it.fromNodeId }, { it.toNodeId }))

    fun stronglyConnected(ids: Collection<String>, next: Map<String, Collection<String>>): List<Set<String>> {
        val index = HashMap<String, Int>()
        val low = HashMap<String, Int>()
        val stack = ArrayDeque<String>()
        val onStack = HashSet<String>()
        val parts = ArrayList<Set<String>>()
        fun connect(u: String) {
            index[u] = index.size
            low[u] = index.getValue(u)
            stack.push(u)
            onStack.add(u)
            for (v in next[u] ?: listOf()) {
                if (!index.containsKey(v)) {
                    connect(v)
                    low[u] = min(low.getValue(u), low.getValue(v))
                }
                else if (onStack.contains(v)) { low[u] = min(low.getValue(u), index.getValue(v)) }
            }
            if (low.getValue(u) != index.getValue(u)) { return }
            val part = HashSet<String>()
            do {
                val w = stack.pop()
                onStack.remove(w)
                part.add(w)
            } while (u != w)
            parts.add(part)
        }
        for (id in ids) { if (!index.containsKey(id)) { connect(id) } }
        return parts
    }
}
