package com.gregsheet
import com.gregsheet.core.*
import com.gregsheet.core.CoreSolver.Reason.Kind
import com.gregsheet.core.CoreSolver.Wiring
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
/** Loops that send back less than they take settle to the speed their outside feed allows. */
class DampedRecirculationLoopTest {
    /** The bromine loop: the separator gives back 89 of the 133.5 acid the extractor takes. */
    fun bromineLoop(feed: Double): CoreModelGraph {
        val graph = CoreModelGraph()
        val extractor = graph.machine("Acid Extractor", 20.0, listOf(fluid("gtceu:acid", 133.5)), listOf(fluid("gtceu:rich_slurry", 133.5)))
        val separator = graph.machine("Slurry Separator", 20.0, listOf(fluid("gtceu:rich_slurry", 133.5)), listOf(fluid("gtceu:acid", 89.0), fluid("gtceu:bromine", 44.5)))
        graph.addConnection(extractor.id, 0, separator.id, 0)
        graph.addConnection(separator.id, 0, extractor.id, 0)
        if (feed > 0.0) graph.addConnection(graph.machine("External Acid Source", 20.0, outs = listOf(fluid("gtceu:acid", feed))).id, 0, extractor.id, 0)
        return graph
    }

    /** Three machines in a ring on three fluids, fed light brown from outside. */
    fun threeMachineLoop(feed: Double): CoreModelGraph {
        val graph = CoreModelGraph()
        val top = graph.machine("Top Machine", 5.0, listOf(fluid("gtceu:light_brown", 1000.0)), listOf(fluid("gtceu:brown", 1000.0)))
        val left = graph.machine("Bottom Left Machine", 2.0, listOf(fluid("gtceu:brown", 2000.0)), listOf(fluid("gtceu:yellow", 2000.0)))
        val right = graph.machine("Bottom Right Machine", 2.0, listOf(fluid("gtceu:yellow", 3000.0)), listOf(fluid("gtceu:light_brown", 2000.0)))
        graph.addConnection(top.id, 0, left.id, 0)
        graph.addConnection(left.id, 0, right.id, 0)
        graph.addConnection(right.id, 0, top.id, 0)
        if (feed > 0.0) graph.addConnection(graph.machine("External Light Brown Source", 20.0, outs = listOf(fluid("gtceu:light_brown", feed))).id, 0, top.id, 0)
        return graph
    }

    @Test
    fun closedFormAnalyticalConvergence() {
        val graph = bromineLoop(10.0)
        val eff = CoreSolver.solve(graph)
        assertEquals(30.0 / 133.5, eff[graph.named("Extractor").id]!!, 0.005)
        assertEquals(30.0 / 133.5, eff[graph.named("Separator").id]!!, 0.005)
    }

    /** Fitting the loop scales its machines down to what the feed keeps busy. */
    @Test
    fun scaleLoopToSteadyState() {
        val graph = bromineLoop(10.0)
        CoreSolver.solve(graph)
        val extractor = graph.named("Extractor")
        val separator = graph.named("Separator")
        assertEquals(2, CoreSolver.fitLoop(graph, extractor).size)
        val scaled = Math.round(30.0 / 133.5 * 1000.0) / 1000.0
        assertEquals(scaled, extractor.machineCount, 0.001)
        assertEquals(scaled, separator.machineCount, 0.001)
        val eff = CoreSolver.solve(graph)
        assertEquals(1.0, eff[extractor.id]!!, 0.01)
        assertEquals(1.0, eff[separator.id]!!, 0.01)
        val stats = graph.getInputPortStats(extractor, 0)
        assertTrue(stats.isBalanced)
        assertEquals(OFF, stats.recirculating)
    }

    /** Without a feed the ring stops and every input is flagged as an unfed loop. */
    @Test
    fun threeMachineDampedLoopWithoutFeedExtinguishes() {
        val graph = threeMachineLoop(0.0)
        val eff = CoreSolver.solve(graph)
        for (name in listOf("Top Machine", "Bottom Left Machine", "Bottom Right Machine")) {
            val n = graph.named(name)
            assertEquals(0.0, eff[n.id]!!, 0.001)
            val st = graph.getInputPortStats(n, 0)
            assertEquals(ON, st.unfedDampedLoop)
            assertEquals(OFF, st.recirculating)
            assertTrue(st.isInputDeficit)
        }
    }

    @Test
    fun threeMachineDampedLoopWithFeedReachesSteadyState() {
        val graph = threeMachineLoop(1000.0)
        val eff = CoreSolver.solve(graph)
        val top = graph.named("Top Machine")
        val left = graph.named("Bottom Left Machine")
        val right = graph.named("Bottom Right Machine")
        assertEquals(0.75, eff[top.id]!!, 0.01)
        assertEquals(0.15, eff[left.id]!!, 0.01)
        assertEquals(0.10, eff[right.id]!!, 0.01)
        val topStats = graph.getInputPortStats(top, 0)
        assertEquals(Wiring.WIRED, topStats.wiring)
        assertFalse(topStats.isInputDeficit)
        assertEquals(ON, topStats.recirculating)
        assertEquals(3000.0, topStats.connectedRate, 1.0)
        assertEquals(1000.0, topStats.externalSupplyRate, 1.0)
        assertEquals(2000.0, topStats.loopSupplyRate, 1.0)
        assertEquals(2.0 / 3.0, topStats.recirculationRatio, 0.001)
        for ((n, need) in listOf(left to 20000.0, right to 30000.0)) {
            val st = graph.getInputPortStats(n, 0)
            assertTrue(st.isInputDeficit)
            assertEquals(3000.0, st.connectedRate, 1.0)
            assertEquals(need, st.requiredOrProducedRate, 1.0)
        }
        val full = threeMachineLoop(4000.0 / 3.0)
        val fullEff = CoreSolver.solve(full)
        assertEquals(1.0, fullEff[full.named("Top Machine").id]!!, 0.01)
        assertEquals(0.20, fullEff[full.named("Bottom Left Machine").id]!!, 0.01)
        assertEquals(2.0 / 15.0, fullEff[full.named("Bottom Right Machine").id]!!, 0.01)
        val fullTop = full.getInputPortStats(full.named("Top Machine"), 0)
        assertTrue(fullTop.isBalanced || fullTop.recirculating == ON)
        assertFalse(fullTop.isInputDeficit)
    }

    /** An unfed loop says what comes back each round, whatever the machine counts, and fed what it lacks it runs at full speed. */
    @Test
    fun deadLoopSaysWhatItLacks() {
        val graph = bromineLoop(0.0)
        val extractor = graph.named("Extractor")
        CoreSolver.solve(graph)
        val reason = CoreSolver.reason(graph, extractor)!!
        assertEquals(89.0 / 133.5, reason.back, 1e-6)
        assertEquals(44.5, reason.outside, 1e-6)
        assertEquals(44.5, graph.missingRate(Port(extractor, Side.INPUT, 0)), 1e-6)
        extractor.machineCount = 5.0
        graph.markSummaryDirty()
        CoreSolver.solve(graph)
        assertEquals(89.0 / 133.5, CoreSolver.reason(graph, extractor)!!.back, 1e-6)
        assertEquals(5 * 133.5 - 89.0, CoreSolver.reason(graph, extractor)!!.outside, 1e-6)
        val fed = bromineLoop(44.5)
        CoreSolver.solve(fed)
        for (n in fed.nodes) assertNull(CoreSolver.reason(fed, n), n.name)
    }

    /** Card reasons: an unfed loop is a dead loop and starves what follows it; a fed one runs short of acid. */
    @Test
    fun reasons() {
        val dead = bromineLoop(0.0)
        val user = dead.machine("Bromine User", 20.0, listOf(fluid("gtceu:bromine", 44.5)))
        dead.addConnection(dead.named("Separator").id, 1, user.id, 0)
        CoreSolver.solve(dead)
        for (n in dead.nodes) assertEquals(if (n === user) Kind.STARVED else Kind.DEAD_LOOP, CoreSolver.reason(dead, n)!!.kind, n.name)
        assertEquals(0, CoreSolver.reason(dead, user)!!.port)
        val fed = bromineLoop(10.0)
        CoreSolver.solve(fed)
        val r = CoreSolver.reason(fed, fed.named("Extractor"))!!
        assertEquals(Kind.SHORT, r.kind)
        assertEquals(0, r.port)
        assertEquals(22, r.percent())
        assertNull(CoreSolver.reason(fed, fed.named("External")))
    }

    /** A count that is only rounded up has part of a machine spare; with a whole machine idle it is short. A tiny count off by its 4th decimal is at full speed. */
    @Test
    fun spare() {
        for ((count, spare) in listOf(2.0 to 0.5, 3.0 to 0.0, 0.0022 to null)) {
            val g = CoreModelGraph()
            val maker = g.machine("Maker", 20.0, outs = listOf(fluid("gtceu:bromine", if (spare == null) 0.215 else 150.0)))
            val user = g.machine("User", 20.0, listOf(fluid("gtceu:bromine", 100.0)), count = count)
            g.addConnection(maker.id, 0, user.id, 0)
            CoreSolver.solve(g)
            if (spare == null) { assertNull(CoreSolver.reason(g, user)) }
            else { assertEquals(spare, CoreSolver.reason(g, user)!!.spare, 1e-6) }
        }
    }
}
