package com.gtceu.calcboard
import com.gtceu.calcboard.compat.CompatGregtechAddons
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreSolver.Wiring
import com.gtceu.calcboard.core.CoreSolverBalance.Counts
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
class ClosedLoopRecirculationTest {
    /** The Bayer process sends its water back round and runs at full speed, with no death spiral. */
    @Test
    fun bayerProcessClosedLoopWaterRecirculation() {
        val graph = CoreModelGraph()
        val mixer = graph.machine("Mixer", 20.0, listOf(item("gtceu:bauxite_ore", 1.0), fluid("minecraft:water", 40.0)), listOf(fluid("gtceu:bauxite_slurry", 40.0)))
        val heater = graph.machine("Fluid Heater", 20.0, listOf(fluid("minecraft:water", 4.0)), listOf(fluid("gtceu:steam", 4.0)))
        val cracker = CoreModelNode.create("Cracker", 20.0, 30.0, Voltage.LV)
        cracker.addAddon(CompatGregtechAddons.EnergyHatch("gtceu:lv_energy_hatch", "LV Energy Hatch", "", rl("gtceu:lv_energy_hatch"), Voltage.LV, 1))
        cracker.addInput(fluid("gtceu:bauxite_slurry", 40.0))
        cracker.addInput(fluid("gtceu:steam", 4.0))
        cracker.addOutput(fluid("gtceu:cracked_slurry", 40.0))
        graph.addNode(cracker)
        val centrifuge = graph.machine("Centrifuge", 20.0, listOf(fluid("gtceu:cracked_slurry", 40.0)), listOf(item("gtceu:alumina", 1.0), fluid("minecraft:water", 100.0)))
        graph.addConnection(mixer.id, 0, cracker.id, 0)
        graph.addConnection(heater.id, 0, cracker.id, 1)
        graph.addConnection(cracker.id, 0, centrifuge.id, 0)
        // The centrifuge's 100 mB/s of water goes back to the mixer (40) and the heater (4).
        graph.addConnection(centrifuge.id, 1, mixer.id, 1)
        graph.addConnection(centrifuge.id, 1, heater.id, 0)
        val eff = graph.computeNodeEfficiencies()
        for (n in listOf(mixer, heater, cracker, centrifuge)) assertEquals(1.0, eff[n.id]!!, 0.001)
        for ((n, need) in listOf(mixer to 40.0, heater to 4.0)) {
            val water = graph.getInputPortStats(n, if (n === mixer) 1 else 0)
            assertEquals(Wiring.WIRED, water.wiring)
            assertFalse(water.isInputDeficit)
            assertTrue(water.connectedRate >= need - 0.001)
        }
    }

    /** With half the ore it needs from outside, the loop runs at half speed. */
    @Test
    fun closedLoopExternalFeedThrottling() {
        val graph = CoreModelGraph()
        val ore = graph.machine("Ore Supplier", 20.0, outs = listOf(item("gtceu:bauxite_ore", 0.5)))
        val mixer = graph.machine("Mixer", 20.0, listOf(item("gtceu:bauxite_ore", 1.0), fluid("minecraft:water", 40.0)), listOf(fluid("gtceu:bauxite_slurry", 40.0)))
        val centrifuge = graph.machine("Centrifuge", 20.0, listOf(fluid("gtceu:bauxite_slurry", 40.0)), listOf(fluid("minecraft:water", 100.0)))
        graph.addConnection(ore.id, 0, mixer.id, 0)
        graph.addConnection(mixer.id, 0, centrifuge.id, 0)
        graph.addConnection(centrifuge.id, 0, mixer.id, 1)
        val eff = graph.computeNodeEfficiencies()
        assertEquals(0.5, eff[mixer.id]!!, 0.01)
        assertEquals(0.5, eff[centrifuge.id]!!, 0.01)
    }

    /** Balance settles a loop that sends 98% back, without a loop warning. */
    @Test
    fun balanceSettlesNearlyClosedLoop() {
        val graph = CoreModelGraph()
        val source = graph.machine("Acid Source", 20.0, outs = listOf(fluid("gtceu:acid", 10.0)))
        val extractor = graph.machine("Extractor", 20.0, listOf(fluid("gtceu:acid", 100.0)), listOf(fluid("gtceu:slurry", 100.0)))
        val separator = graph.machine("Separator", 20.0, listOf(fluid("gtceu:slurry", 100.0)), listOf(fluid("gtceu:acid", 98.0), fluid("gtceu:bromine", 2.0)))
        graph.addConnection(source.id, 0, extractor.id, 0)
        graph.addConnection(extractor.id, 0, separator.id, 0)
        graph.addConnection(separator.id, 0, extractor.id, 0)
        val result = graph.balanceFromAnchor(source, Counts.FRACTIONAL)
        assertFalse(result.hasDivergence(), "loop warning on " + result.divergentNodeIds)
        assertEquals(5.0, extractor.machineCount, 1e-3)
        assertEquals(5.0, separator.machineCount, 1e-3)
        assertEquals(1.0, extractor.efficiency, 1e-3)
    }
}
