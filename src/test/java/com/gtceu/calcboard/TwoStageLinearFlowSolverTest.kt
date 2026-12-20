package com.gtceu.calcboard
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Supply
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreSolverBalance.Counts
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
class TwoStageLinearFlowSolverTest {
    /** A three-machine chain balances in one pass. */
    @Test
    fun linearChain3Nodes() {
        val graph = CoreModelGraph()
        val a = graph.machine("Smelter", 20.0, outs = listOf(item("minecraft:iron_ingot", 4.0)))
        val b = graph.machine("Bending Machine", 20.0, listOf(item("minecraft:iron_ingot", 2.0)), listOf(item("gtceu:iron_plate", 1.0)))
        val c = graph.machine("Extruder", 20.0, listOf(item("gtceu:iron_plate", 2.0)), listOf(item("gtceu:iron_gear", 1.0)), 2.0)
        graph.addConnection(a.id, 0, b.id, 0)
        graph.addConnection(b.id, 0, c.id, 0)
        graph.balanceFromAnchor(c, Counts.WHOLE)
        assertEquals(2.0, a.machineCount, 1e-4)
        assertEquals(4.0, b.machineCount, 1e-4)
        assertEquals(2.0, c.machineCount, 1e-4)
    }

    /** A closed loop balances the same way every time. */
    @Test
    fun closedLoopRecirculationBalance() {
        val graph = CoreModelGraph()
        val a = graph.machine("Reactor", 20.0, listOf(item("gtceu:raw_material", 1.0), fluid("gtceu:recycled_fluid", 1.0)), listOf(item("gtceu:inter_product", 2.0)), 2.0)
        val b = graph.machine("Separator", 20.0, listOf(item("gtceu:inter_product", 2.0)), listOf(item("gtceu:final_product", 1.0), fluid("gtceu:recycled_fluid", 1.0)))
        graph.addConnection(a.id, 0, b.id, 0)
        graph.addConnection(b.id, 1, a.id, 1)
        graph.balanceFromAnchor(a, Counts.WHOLE)
        assertEquals(2.0, a.machineCount, 1e-4)
        assertEquals(2.0, b.machineCount, 1e-4)
    }

    /** A loop that loses more than it gets back, drained from outside, warns and still scales what feeds it. */
    @Test
    fun deficitRecirculationReportsInfeasible() {
        val graph = CoreModelGraph()
        val polarizer = graph.machine("Polarizer", 400.0, listOf(item("gtceu:nether_star_shard", 1.0)), listOf(item("gtceu:magnetic_nether_star_shard", 1.0)), tier = Voltage.EV)
        val auto1 = graph.machine("Autoclave 1", 800.0, listOf(item("gtceu:magnetic_nether_star_shard", 1.0)), listOf(item("gtceu:dust_1", 0.2)), tier = Voltage.IV)
        val auto2 = graph.machine("Autoclave 2", 800.0, listOf(item("gtceu:magnetic_nether_star_shard", 1.0)), listOf(item("gtceu:dust_2", 0.2)), tier = Voltage.IV)
        val press = graph.machine("Forming Press", 304.0, listOf(item("gtceu:dust_1", 1.0), item("gtceu:dust_2", 1.0)), listOf(item("gtceu:nether_star_plate", 1.0)), tier = Voltage.IV)
        val comp = graph.machine("Compressor", 204.0, listOf(item("gtceu:nether_star_plate", 1.0)), listOf(item("minecraft:nether_star", 1.0)), tier = Voltage.EV)
        val hammer = graph.machine("Forge Hammer", 300.0, listOf(item("minecraft:nether_star", 1.0)), listOf(item("gtceu:nether_star_shard", 5.0)), tier = Voltage.MV)
        val drain = CoreModelNode.createJunction(100.0, 100.0)
        drain.bindJunctionIngredient(item("minecraft:nether_star", 1.0))
        drain.supplyMode = Supply.FIXED_DRAIN
        drain.externalDrainRate = 1.0
        graph.addNode(drain)
        graph.addConnection(polarizer.id, 0, auto1.id, 0)
        graph.addConnection(polarizer.id, 0, auto2.id, 0)
        graph.addConnection(auto1.id, 0, press.id, 0)
        graph.addConnection(auto2.id, 0, press.id, 1)
        graph.addConnection(press.id, 0, comp.id, 0)
        graph.addConnection(comp.id, 0, drain.id, 0)
        graph.addConnection(comp.id, 0, hammer.id, 0)
        graph.addConnection(hammer.id, 0, polarizer.id, 0)
        assertTrue(CoreSolverBalance.balanceFromAnchor(graph, drain, Counts.FRACTIONAL).hasDivergence(), "Divergence warnings should be recorded for deficit loops")
        assertTrue(comp.machineCount > 1.0, "Implosion compressor count should reflect upstream scale, not minimum clamp")
    }
}
