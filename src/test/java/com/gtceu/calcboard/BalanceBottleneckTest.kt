package com.gtceu.calcboard
import com.gtceu.calcboard.compat.CompatGregtechAddons
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelNode.Anchoring
import com.gtceu.calcboard.core.CoreModelRecipe.Stack
import com.gtceu.calcboard.core.CoreSolverBalance.Counts
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
/** Whole-number Balance gives every machine enough: chanced outputs, the scarcest of several slots, long chains and loops that must not blow up. */
class BalanceBottleneckTest {
    /** A machine whose stacks go straight into its slot lists. */
    fun CoreModelGraph.node(id: String, name: String, tier: Voltage, ins: List<Stack> = listOf(), outs: List<Stack> = listOf(), count: Double? = null, anchor: Anchoring = Anchoring.FREE): CoreModelNode {
        val n = CoreModelNode.create(rl("gtceu:$id"), name, 20.0, 30.0, tier)
        n.inputs.addAll(ins)
        n.outputs.addAll(outs)
        count?.let { n.machineCount = it }
        n.anchoring = anchor
        addNode(n)
        return n
    }

    fun CoreModelGraph.wire(from: CoreModelNode, out: Int, to: CoreModelNode, input: Int) { addConnection(from.id, out, to.id, input) }

    /** A 50% shard needs twice the autoclaves, and they twice the extractors. */
    @Test
    fun balanceResolvesChanceAndUpstreamBottlenecks() {
        val g = CoreModelGraph()
        val extractor = g.node("extractor", "Extractor", Voltage.LV, outs = listOf(item("gtceu:nether_star_plate", 1.0)))
        val autoclave = g.node("autoclave", "Autoclave", Voltage.LV, listOf(item("gtceu:nether_star_plate", 1.0)), listOf(item("gtceu:lightning_shard", 1.0, 0.5)))
        val press = g.node("forming_press", "Forming Press", Voltage.LV, listOf(item("gtceu:lightning_shard", 1.0)), count = 1.0, anchor = Anchoring.ANCHOR)
        g.wire(extractor, 0, autoclave, 0)
        g.wire(autoclave, 0, press, 0)
        CoreSolverBalance.balanceFromAnchor(g, press, Counts.WHOLE)
        assertTrue(autoclave.machineCount >= 2.0, "Autoclave must be at least 2 machines to fulfill 50% chance shard demand without bottleneck! Actual: " + autoclave.machineCount)
        assertTrue(extractor.machineCount >= 2.0, "Extractor must be at least 2 machines to supply 2 Autoclaves! Actual: " + extractor.machineCount)
        val eff = CoreSolver.solve(g)
        for (n in listOf(press, autoclave, extractor)) assertEquals(1.0, eff[n.id] ?: 0.0, 1e-3, n.name + " must run at full speed")
    }

    /** Balance rounds turbines up, so they run part of the time: together they give the power of the fuel that arrives, not nothing. */
    @Test
    fun turbinesShortOfFuelStillGivePower() {
        val g = CoreModelGraph()
        val well = g.node("well", "Well", Voltage.LV, outs = listOf(fluid("gtceu:benzene", 5.0)), count = 1.0, anchor = Anchoring.ANCHOR)
        val turbine = g.node("lv_gas_turbine", "Basic Gas Turbine Generator", Voltage.LV, listOf(fluid("gtceu:benzene", 2.0)))
        turbine.recipeCategoryId = rl("gtceu:gas_turbine")
        turbine.setGenerator(PowerFlow.GENERATOR)
        g.wire(well, 0, turbine, 0)
        CoreSolverBalance.balanceFromAnchor(g, well, Counts.WHOLE)
        CoreSolver.solve(g)
        assertTrue(turbine.isTurbine && turbine.role.isOperational(g))
        assertEquals(3.0, turbine.machineCount)
        assertEquals(2.5 * 30.0, Math.abs(turbine.effectiveTotalEUt), 0.01)
    }

    /**
     * The user's Benzene page: Balance goes round the sapling loop's Compressor, and the Greenhouse's logs run off to an oven, a still and turbines. These
     * are fitted to each other round the still, which leaves the most counts alone, and a second Balance changes nothing.
     */
    @Test
    fun sideBranchIsFittedToItself() {
        for (mode in Counts.entries) {
            val g = CoreModelGraph()
            val greenhouse = g.node("greenhouse", "Greenhouse", Voltage.MV, outs = listOf(item("minecraft:oak_log", 2.0), item("minecraft:oak_sapling", 0.125)))
            val compressor = g.node("compressor", "Compressor", Voltage.LV, listOf(item("minecraft:oak_sapling", 0.5)), count = 15.0, anchor = Anchoring.ANCHOR)
            val oven = g.node("oven", "Oven", Voltage.MV, listOf(item("minecraft:oak_log", 0.375)), listOf(fluid("gtceu:wood_tar", 35.15625)), 5.3333)
            val still = g.node("still", "Still", Voltage.MV, listOf(fluid("gtceu:wood_tar", 250.0)), listOf(fluid("gtceu:benzene", 87.5)), 1.0)
            val turbine = g.node("turbine", "Turbine", Voltage.MV, listOf(fluid("gtceu:benzene", 7.2727)), count = 12.0313)
            g.wire(greenhouse, 0, oven, 0)
            g.wire(greenhouse, 1, compressor, 0)
            g.wire(oven, 0, still, 0)
            g.wire(still, 0, turbine, 0)
            val want = if (mode == Counts.WHOLE) listOf(60.0, 15.0, 8.0, 1.0, 13.0) else listOf(60.0, 15.0, 7.1111, 1.0, 12.0313)
            for (press in 1..2) {
                CoreSolverBalance.balanceFromAnchor(g, compressor, mode)
                g.nodes.forEachIndexed { i, n -> assertEquals(want[i], n.machineCount, 2e-4, "$mode, press $press: ${n.name}") }
            }
        }
    }

    /** Two chanced outputs feed one machine: the 45% one decides, so 3 producers. */
    @Test
    fun multiSlotLimitingReagentBottleneckResolution() {
        val g = CoreModelGraph()
        val producer = g.node("autoclave", "Autoclave", Voltage.LV, outs = listOf(item("gtceu:item_a", 1.0, 0.5), item("gtceu:item_b", 1.0, 0.45f.toDouble())))
        val consumer = g.node("forming_press", "Forming Press", Voltage.LV, listOf(item("gtceu:item_a", 1.0), item("gtceu:item_b", 1.0)), count = 1.0, anchor = Anchoring.ANCHOR)
        g.wire(producer, 0, consumer, 0)
        g.wire(producer, 1, consumer, 1)
        CoreSolverBalance.balanceFromAnchor(g, consumer, Counts.WHOLE)
        assertTrue(producer.machineCount >= 3.0, "Producer must scale up to bottleneck (45% slot) needing 3 machines! Actual: " + producer.machineCount)
        assertEquals(1.0, CoreSolver.solve(g)[consumer.id] ?: 0.0, 1e-3, "Consumer must operate at 100% efficiency without bottleneck")
    }

    /** Four lapidary stages each burn diamonds and the steam of the one before; one sieve junction feeds them all. */
    @Test
    fun complexCascadeWithSharedRawMaterialBalance() {
        val g = CoreModelGraph()
        val diamond = "minecraft:diamond"
        val sieve = g.node("sieve", "Mechanical Sieve", Voltage.EV, outs = listOf(item(diamond, 3.2)), count = 10.0)
        val junction = CoreModelNode.createJunction(0.0, 0.0)
        junction.bindJunctionIngredient(item(diamond, 1.0))
        g.addNode(junction)
        val lap1 = g.node("lapidary_1", "Lapidary Fuel 1", Voltage.EV, listOf(item(diamond, 1.875)), listOf(fluid("gtceu:steam_tier1", 562.5)), 1.0, Anchoring.ANCHOR)
        val lap2 = g.node("lapidary_2", "Lapidary Fuel 2", Voltage.EV, listOf(item(diamond, 3.75), fluid("gtceu:steam_tier1", 140.625)), listOf(fluid("gtceu:steam_tier2", 562.5)), 1.0)
        val lap3 = g.node("lapidary_3", "Lapidary Fuel 3", Voltage.EV, listOf(item(diamond, 1.875), fluid("gtceu:steam_tier2", 70.3125)), listOf(fluid("gtceu:steam_tier3", 576.0)), 1.0)
        val lap4 = g.node("lapidary_4", "Lapidary Fuel 4", Voltage.EV, listOf(item(diamond, 1.875), fluid("gtceu:steam_tier3", 70.3125)), listOf(fluid("gtceu:superhot_steam", 576.0)), 1.0)
        val turbine = g.node("turbine", "Steam Turbine", Voltage.EV, listOf(fluid("gtceu:superhot_steam", 95.2126)), count = 1.0)
        g.wire(sieve, 0, junction, 0)
        for (lap in listOf(lap1, lap2, lap3, lap4)) g.wire(junction, 0, lap, 0)
        g.wire(lap1, 0, lap2, 1)
        g.wire(lap2, 0, lap3, 1)
        g.wire(lap3, 0, lap4, 1)
        g.wire(lap4, 0, turbine, 0)
        CoreSolverBalance.balanceFromAnchor(g, lap1, Counts.WHOLE)
        assertEquals(listOf(1.0, 4.0, 32.0, 263.0), listOf(lap1, lap2, lap3, lap4).map { it.machineCount }, "each stage burns all the steam of the one before")
        assertTrue(turbine.machineCount in 1586.0..1592.0, "Turbine must scale to ~1586 machines! Actual: " + turbine.machineCount)
        assertEquals(179.0, sieve.machineCount, 1.0, "Sieve machine count should be ~179! Actual: " + sieve.machineCount)
        val eff = CoreSolver.solve(g)
        for (n in listOf(sieve, lap1, lap2, lap3)) assertEquals(1.0, eff[n.id] ?: 0.0, 1e-3, n.name)
        assertEquals(262.144 / 263.0, eff[lap4.id] ?: 0.0, 1e-3)
        assertEquals(1585.872 / turbine.machineCount, eff[turbine.id] ?: 0.0, 1e-3)
    }

    /** Hydrogen goes round from the electrolyzer to the reactors and back; Balance must not blow the counts up. */
    @Test
    fun recirculationLoopDoesNotExplodeInBottleneckResolution() {
        val g = CoreModelGraph()
        fun f(path: String, amount: Double) = fluid("gtceu:$path", amount)
        val pyro = g.node("pyrolyse", "Pyrolyse", Voltage.MV, outs = listOf(f("wood_tar", 1.0)))
        val dtHeavy = g.node("dt_heavy", "DT Heavy", Voltage.EV, listOf(f("wood_tar", 1.0)), listOf(f("sulf_light", 0.24), f("sulf_heavy", 0.25), f("sulf_naphtha", 0.50), f("sulf_gas", 0.06)))
        val lcrs = listOf(Triple("Light", "sulf_light", "light_fuel") to 0.24, Triple("Heavy", "sulf_heavy", "heavy_fuel") to 0.25, Triple("Naphtha", "sulf_naphtha", "naphtha") to 0.50, Triple("Gas", "sulf_gas", "gas") to 0.06).map { (names, amount) -> g.node("lcr", "LCR " + names.first, Voltage.HV, listOf(f(names.second, amount), f("hydrogen", 0.1)), listOf(f(names.third, amount), f("h2s", 0.1))) }
        val elec = g.node("electrolyzer", "Electrolyzer", Voltage.MV, listOf(f("h2s", 0.4)), listOf(f("hydrogen", 0.4)))
        val crackers = listOf(Triple("Heavy", "heavy_fuel", "cracked_heavy") to 0.25, Triple("Light", "light_fuel", "cracked_light") to 0.24, Triple("Naphtha", "naphtha", "cracked_naphtha") to 0.50).map { (names, amount) ->
            g.node("cracker", "Cracker " + names.first, Voltage.HV, listOf(f(names.second, amount), f("hydrogen", 0.05)), listOf(f(names.third, amount))).also { it.addons.add(CompatGregtechAddons.EnergyHatch("gtceu:hv_energy_hatch", "HV Energy Hatch", "", null, Voltage.HV, 1)) }
        }
        val ends = listOf("Heavy" to ("cracked_heavy" to 0.25), "Light" to ("cracked_light" to 0.24), "Naphtha" to ("cracked_naphtha" to 0.50)).mapIndexed { i, (name, fuel) -> g.node("dt_end", "DT End $name", Voltage.EV, listOf(f(fuel.first, fuel.second)), count = 0.3, anchor = if (i == 0) Anchoring.ANCHOR else Anchoring.FREE) }
        val (lcrLight, lcrHeavy, lcrNaphtha) = lcrs
        g.wire(pyro, 0, dtHeavy, 0)
        lcrs.forEachIndexed { i, lcr -> g.wire(dtHeavy, i, lcr, 0) }
        for (lcr in lcrs) g.wire(lcr, 1, elec, 0)
        for (lcr in lcrs) g.wire(elec, 0, lcr, 1)
        for (c in crackers) g.wire(elec, 0, c, 1)
        g.wire(lcrLight, 0, crackers[1], 0)
        g.wire(lcrHeavy, 0, crackers[0], 0)
        g.wire(lcrNaphtha, 0, crackers[2], 0)
        crackers.forEachIndexed { i, c -> g.wire(c, 0, ends[i], 0) }
        CoreSolverBalance.balanceFromAnchor(g, ends[0], Counts.WHOLE)
        assertEquals(0.3, ends[0].machineCount, 1e-4)
        for (n in listOf(lcrHeavy, lcrLight, dtHeavy, pyro)) assertTrue(n.machineCount <= 5.0, n.name + " must not explode in count! Actual: " + n.machineCount)
    }
}
