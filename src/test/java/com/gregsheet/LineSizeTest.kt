package com.gregsheet
import com.gregsheet.core.*
import com.gregsheet.core.CoreModelGraph.ConnectionEdge
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
/** Lines sized for 1 a second as a whole, as module templates are. */
class LineSizeTest {
    /** Two thirds of the acid comes back: the rest is bought, and everything runs at full speed. */
    @Test
    fun loopThatGivesBackPartOfItsAcid() {
        val g = CoreModelGraph()
        val mixer = g.machine("Mixer", 20.0, listOf(fluid("t:nitric", 1000.0), fluid("t:acid", 1000.0)), listOf(fluid("t:mixture", 2000.0)))
        val reactor = g.machine("Reactor", 100.0, listOf(fluid("t:mixture", 2000.0), fluid("t:benzene", 500.0)), listOf(fluid("t:fuel", 1000.0), fluid("t:dilute", 1000.0)))
        val still = g.machine("Distillery", 40.0, listOf(fluid("t:dilute", 3000.0)), listOf(fluid("t:acid", 2000.0)))
        g.addConnection(ConnectionEdge(mixer.id, 0, reactor.id, 0))
        g.addConnection(ConnectionEdge(reactor.id, 1, still.id, 0))
        g.addConnection(ConnectionEdge(still.id, 0, mixer.id, 1))
        assertTrue(CoreSolverBalance.sizeLine(g, rl("t:fuel"), 1000.0, setOf(rl("t:acid"))))
        assertEquals(1.0, mixer.machineCount, 1e-6)
        assertEquals(5.0, reactor.machineCount, 1e-6)
        assertEquals(2.0 / 3, still.machineCount, 1e-6)
        val sum = CoreSolverSummary.computeSummary(g)
        assertEquals(1000.0 / 3, sum.rawInputs.entries.first { it.key.id == rl("t:acid") }.value, 0.01)
        assertEquals(setOf(rl("t:fuel")), sum.netOutputs.keys.map { it.id }.toSet())
        assertTrue(listOf(mixer, reactor, still).all { it.efficiency > 0.9999 })
    }

    /** All the chlorine and magnesium goes round, and a side branch takes the leftover that the main way does not use. */
    @Test
    fun closedLoopAndSideBranch() {
        val g = CoreModelGraph()
        val reactor = g.machine("Reactor", 20.0, listOf(item("t:ore", 1.0), item("t:salt", 2.0)), listOf(item("t:raw", 1.0), item("t:slag", 3.0)))
        val furnace = g.machine("Furnace", 200.0, listOf(item("t:raw", 1.0)), listOf(item("t:metal", 1.0), item("t:salt", 2.0)))
        val washer = g.machine("Washer", 10.0, listOf(item("t:slag", 1.0)), listOf(item("t:sand", 1.0)))
        g.addConnection(ConnectionEdge(reactor.id, 0, furnace.id, 0))
        g.addConnection(ConnectionEdge(furnace.id, 1, reactor.id, 1))
        g.addConnection(ConnectionEdge(reactor.id, 1, washer.id, 0))
        assertTrue(CoreSolverBalance.sizeLine(g, rl("t:metal"), 1.0))
        assertEquals(1.0, reactor.machineCount, 1e-6)
        assertEquals(10.0, furnace.machineCount, 1e-6)
        assertEquals(1.5, washer.machineCount, 1e-6)
        val sum = CoreSolverSummary.computeSummary(g)
        assertEquals(setOf(rl("t:ore")), sum.rawInputs.keys.map { it.id }.toSet())
        assertEquals(1.0, furnace.efficiency, 1e-3)
        assertEquals(3, g.nodes.size)
        assertFalse(CoreSolverBalance.sizeLine(g, rl("t:gold"), 1.0))
    }
}
