package com.gregsheet
import com.gregsheet.compat.CompatGregtechAddons
import com.gregsheet.core.*
import com.gregsheet.core.CoreSolver.Wiring
import com.gregsheet.core.CoreSolverBalance.Counts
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
        val eff = CoreSolver.solve(graph)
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
        val eff = CoreSolver.solve(graph)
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

    /** The diesel line: two reactors and an electrolyzer pass all their hydrogen round, so that loop fits at any size. */
    fun dieselLine(): CoreModelGraph {
        val g = CoreModelGraph()
        fun link(from: String, out: Int, to: String, input: Int) = g.addConnection(g.named(from).id, out, g.named(to).id, input)
        g.machine("Light Distillery", 20.0, outs = listOf(fluid("gtceu:sulfuric_light_fuel", 75.0)))
        g.machine("Heavy Distillery", 20.0, outs = listOf(fluid("gtceu:sulfuric_heavy_fuel", 15.0)))
        for ((name, amount) in listOf("light" to 12000.0, "heavy" to 8000.0)) {
            g.machine("$name reactor", 80.0, listOf(fluid("gtceu:sulfuric_${name}_fuel", amount), fluid("gtceu:hydrogen", 2000.0)),
                listOf(fluid("gtceu:hydrogen_sulfide", 1000.0), fluid("gtceu:${name}_fuel", amount)))
        }
        g.machine("Electrolyzer", 18.0, listOf(fluid("gtceu:hydrogen_sulfide", 1000.0)), listOf(fluid("gtceu:hydrogen", 2000.0)))
        g.machine("Mixer", 20.0, listOf(fluid("gtceu:light_fuel", 5000.0), fluid("gtceu:heavy_fuel", 1000.0)), listOf(fluid("gtceu:diesel", 6000.0)))
        g.machine("Generator", 20.0, listOf(fluid("gtceu:diesel", 100.0)))
        link("Light Distillery", 0, "light reactor", 0)
        link("Heavy Distillery", 0, "heavy reactor", 0)
        for (name in listOf("light", "heavy")) {
            link("$name reactor", 0, "Electrolyzer", 0)
            link("Electrolyzer", 0, "$name reactor", 1)
            link("$name reactor", 1, "Mixer", if (name == "light") 0 else 1)
        }
        link("Mixer", 0, "Generator", 0)
        return g
    }

    /** Such a loop gets the size the Mixer needs, whatever its counts were, and no warning for machines that are only rounded up. */
    @Test
    fun balanceSizesFullyClosedLoop() {
        for (start in listOf(0.01, 1.0, 5.0)) {
            for (name in listOf("Light Distillery", "Heavy Distillery", "light reactor", "heavy reactor", "Electrolyzer", "Mixer", "Generator")) {
                val g = dieselLine()
                g.nodes.forEach { it.machineCount = start }
                g.named(name).machineCount = 100.0
                val result = g.balanceFromAnchor(g.named(name), Counts.FRACTIONAL)
                val light = g.named("Light Distillery").machineCount
                assertFalse(result.hasDivergence(), "$name, from $start")
                assertEquals(light, g.named("Heavy Distillery").machineCount, light * 0.01, "$name, from $start")
            }
            val g = dieselLine()
            g.nodes.forEach { it.machineCount = start }
            g.named("Light Distillery").machineCount = 1.0
            assertFalse(g.balanceFromAnchor(g.named("Light Distillery"), Counts.WHOLE).hasDivergence(), "whole, from $start")
            for (n in g.nodes) assertEquals(1.0, n.machineCount, "${n.name}, from $start")
            // Rounded up, each reactor gets the hydrogen its fuel is needed for, also when no Distillery holds it back.
            for (bought in listOf("nothing", "Distillery")) {
                val inside = dieselLine()
                inside.nodes.filter { it.name!!.contains(bought) }.forEach { inside.removeNode(it) }
                inside.nodes.forEach { it.machineCount = start }
                val electrolyzer = inside.named("Electrolyzer").also { it.machineCount = 1.0 }
                assertFalse(inside.balanceFromAnchor(electrolyzer, Counts.WHOLE).hasDivergence(), "Electrolyzer, whole, from $start, bought: $bought")
                for ((name, count, busy) in listOf(Triple("light reactor", 4.0, 3.4188), Triple("heavy reactor", 2.0, 1.0256), Triple("Electrolyzer", 1.0, 1.0), Triple("Mixer", 3.0, 2.0513))) {
                    assertEquals(count, inside.named(name).machineCount, "$name, from $start, bought: $bought")
                    assertEquals(busy, count * inside.named(name).efficiency, 1e-3, "$name, from $start, bought: $bought")
                }
            }
        }
    }
}
