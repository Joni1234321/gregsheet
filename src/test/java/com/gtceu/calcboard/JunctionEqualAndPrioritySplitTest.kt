package com.gtceu.calcboard
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelGraph.ConnectionEdge
import com.gtceu.calcboard.core.CoreModelTypes.SplitMode
import com.gtceu.calcboard.core.CoreModelTypes.Supply
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
/** How a junction shares its flow over its wires: by priority (a full higher tier first), equally, and with capped wires. */
class JunctionEqualAndPrioritySplitTest {
    /** One wire to a machine wanting `demand`/s, with an optional cap and a priority. */
    class Line(val demand: Double, val limit: Double = 0.0, val priority: Int = 0)

    /** A junction feeding one machine per line. */
    class Split(mode: SplitMode, vararg lines: Line) {
        val graph = CoreModelGraph()
        val junction: CoreModelNode = CoreModelNode.createJunction(0.0, 0.0)
        val edges = ArrayList<ConnectionEdge>()

        init {
            junction.outputs.add(item("minecraft:iron_ingot", 1.0))
            junction.junctionSplitMode = mode
            graph.addNode(junction)
            for ((i, line) in lines.withIndex()) {
                val m = CoreModelNode.create(rl("gtceu:m$i"), "M$i", 20.0, 30.0, CoreModelTypes.Voltage.LV)
                m.inputs.add(item("minecraft:iron_ingot", line.demand))
                graph.addNode(m)
                wire(m, line.limit, line.priority)
            }
        }

        fun wire(to: CoreModelNode, limit: Double, priority: Int) { edges.add(ConnectionEdge(junction.id, 0, to.id, 0, limit, priority).also { graph.addConnection(it) }) }

        /** Each wire's share of `total`, in line order. */
        fun check(total: Double, vararg want: Double) {
            val shares = CoreSolver.share(graph, junction, 0, total)
            for ((i, e) in edges.withIndex()) assertEquals(want[i], shares[e]!!, 0.001, "wire $i of $total")
        }
    }

    @Test
    fun prioritySplitCascadeSequential() {
        val s = Split(SplitMode.PROPORTIONAL, Line(60.0, priority = 2), Line(60.0, priority = 1), Line(60.0))
        s.check(100.0, 60.0, 40.0, 0.0)
        s.check(150.0, 60.0, 60.0, 30.0)
        s.check(180.0, 60.0, 60.0, 60.0)
        s.check(40.0, 40.0, 0.0, 0.0)
    }

    /** What the machines leave goes into the void at the lowest priority. */
    @Test
    fun prioritySplitSurplusWithVoidSink() {
        val s = Split(SplitMode.PROPORTIONAL, Line(60.0, priority = 2), Line(60.0, priority = 1))
        val sink = CoreModelNode.createJunction(0.0, 0.0)
        sink.supplyMode = Supply.VOID_SINK
        s.graph.addNode(sink)
        s.wire(sink, 0.0, 0)
        s.check(150.0, 60.0, 60.0, 30.0)
    }

    @Test
    fun connectionEdgeSerializationWithPriority() {
        val e = ConnectionEdge.deserializeNBT(ConnectionEdge("src", 0, "dst", 1, 25.5, 7).serializeNBT())
        assertEquals(listOf<Any>("src", 0, "dst", 1, 7), listOf<Any>(e.fromNodeId, e.outputIndex, e.toNodeId, e.inputIndex, e.priority))
        assertEquals(25.5, e.fixedFlowLimit, 0.001)
    }

    /** Equal split gives each wire the same, with no jump when the smaller machine is full. */
    @Test
    fun equalSplitUnequalDemands() {
        val s = Split(SplitMode.EQUAL, Line(20.0), Line(80.0))
        s.check(80.0, 40.0, 40.0)
        s.check(100.0, 50.0, 50.0)
        s.check(110.0, 55.0, 55.0)
    }

    @Test
    fun prioritySplitWithCapAndCascade() { Split(SplitMode.PROPORTIONAL, Line(60.0, 30.0, 2), Line(60.0, priority = 1)).check(50.0, 30.0, 20.0) }

    @Test
    fun equalSplitWithFixedLimits() {
        val s = Split(SplitMode.EQUAL, Line(100.0, 30.0), Line(100.0))
        s.check(40.0, 20.0, 20.0)
        s.check(80.0, 30.0, 50.0)
    }

    /** Equal split with priority tiers fills the higher tier first and splits equally inside a tier. */
    @Test
    fun equalSplitWithPriorityTiers() {
        val s = Split(SplitMode.EQUAL, Line(60.0, priority = 2), Line(60.0, priority = 1), Line(60.0, priority = 1), Line(60.0))
        s.check(120.0, 60.0, 30.0, 30.0, 0.0)
        s.check(160.0, 60.0, 50.0, 50.0, 0.0)
        s.check(200.0, 60.0, 60.0, 60.0, 20.0)
    }
}
