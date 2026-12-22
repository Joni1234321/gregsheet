package com.gregsheet
import com.gregsheet.compat.*
import com.gregsheet.core.*
import com.gregsheet.core.CoreSolverBalance.Counts
import net.minecraft.world.item.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
/** Overclocks, generators, turbines, Overview totals, Balance from an anchor, slowdowns and tier chance boosts. */
@ExtendWith(TestMinecraftBootstrap::class)
class CalculationTest {
    fun hatch(tier: Voltage) = CompatGregtechAddons.EnergyHatch("gtceu:${tier.name.lowercase()}_energy_hatch", "Energy Hatch", "", null, tier, 1)

    @Test
    fun perfectOverclock() {
        val res = Overclock.PERFECT.calculate(100.0, 30.0, 2)
        assertEquals(6.25, res.durationTicks, 0.001)
        assertEquals(480.0, res.eut, 0.001)
        assertEquals(20.0 / 6.25, res.cyclesPerSecond, 0.001)
    }

    /** 2 mB every tick stays 40 mB/s when an overclock or batch mode changes how long a run is; what is used once a run doubles. Saved and loaded too. */
    @Test
    fun whatGoesThroughEveryTickIgnoresOverclocks() {
        val machine = CoreModelNode.create(rl("gtceu:large_chemical_reactor"), "Reactor", 40.0, 30.0, Voltage.LV)
        machine.overclockMode = Overclock.STANDARD
        machine.addInput(item("minecraft:iron_ingot", 1.0))
        machine.addInput(fluid("minecraft:water", 80.0).apply { perTicks = 40.0 })
        val rates = { n: CoreModelNode -> (0..1).map { n.getInputSlotRate(it, RateBasis.NOMINAL) } }
        assertEquals(listOf(0.5, 40.0), rates(machine))
        machine.targetTier = Voltage.MV
        assertEquals(listOf(1.0, 40.0), rates(machine))
        assertEquals(listOf(1.0, 40.0), rates(CoreStorageNodes.deserialize(CoreStorageNodes.serialize(machine))!!))
        machine.addAddon(CoreCatalogAddon("gtceu:batch_mode", "Batch Mode", CoreCatalogAddon.Category.MULTIBLOCK_TRAIT, "", null))
        assertEquals(5, CompatGregtechPower.computeBatchMultiplier(machine))
        assertEquals(listOf(1.0, 40.0), rates(machine))
    }

    /** What Create's recipe and its outputs are asked for, by name. */
    class SequencedRecipe(val resultPool: List<Result>)
    class Result(val stack: ItemStack, val chance: Float)

    /** Create gives weights, not chances: 120 of 150 is 80%. */
    @Test
    fun sequencedAssemblyChances() {
        val pool = listOf(Result(ItemStack(Items.CLOCK), 120f), Result(ItemStack(Items.GOLD_INGOT), 22f), Result(ItemStack(Items.IRON_INGOT), 8f))
        assertEquals(listOf(0.8, 22.0 / 150.0, 8.0 / 150.0), CompatCreate.Sequenced.results(SequencedRecipe(pool)).map { it.chance })
    }

    /** A generator's output is taken off the page's power use; a generator never overclocks. */
    @Test
    fun generatorPowerSubtraction() {
        val graph = CoreModelGraph()
        val machine = CoreModelNode.create("Electric Furnace", 100.0, 120.0, Voltage.MV)
        machine.machineCount = 2.0
        graph.addNode(machine)
        val generator = CoreModelNode.create("Gas Turbine", 100.0, 512.0, Voltage.HV)
        generator.setGenerator(PowerFlow.GENERATOR)
        graph.addNode(generator)
        val summary = graph.computeSummary()
        assertEquals(-272.0, summary.totalEUt, 0.001)
        assertEquals(Voltage.HV, summary.highestVoltageTier)
        generator.targetTier = Voltage.ZPM
        assertEquals(100.0 / 20.0, generator.role.effectiveDurationSeconds, 0.001)
        generator.parallel = 1152
        assertEquals(512.0 * 1152, generator.role.totalPower, 0.001)
    }

    /** Rotor efficiency stretches a turbine's fuel; its parallels follow the tier it is set to. */
    @Test
    fun turbineRotorEfficiencyScaling() {
        val turbine = CoreModelNode.create("Large Gas Turbine", 40.0, 32.0, Voltage.LV)
        turbine.setGenerator(PowerFlow.GENERATOR)
        turbine.addInput(fluid("gtceu:nitrobenzene", 1.0))
        assertEquals(2.0, turbine.role.effectiveDurationSeconds, 0.001)
        assertEquals(32.0, turbine.role.totalPower, 0.001)
        turbine.rotorEfficiency = 220
        assertEquals(4.40, turbine.role.effectiveDurationSeconds, 0.001)
        turbine.parallel = 1152
        assertEquals(36864.0, turbine.role.totalPower, 0.001)
        val nitrobenzene = turbine.inputs[0]
        assertEquals(1152.0 / 4.40, turbine.calculateInputRates()[nitrobenzene]!!, 0.01)
        turbine.rotorEfficiency = 180
        assertEquals(3.60, turbine.role.effectiveDurationSeconds, 0.001)
        assertEquals(32.0 * 1152, turbine.role.totalPower, 0.001)
        assertEquals(1152.0 / 3.60, turbine.calculateInputRates()[nitrobenzene]!!, 0.01)
        turbine.rotorEfficiency = 200
        turbine.rotorPower = 450
        turbine.targetTier = Voltage.IV
        turbine.autoCalculateTurbineParallel()
        assertEquals(1152, turbine.parallel)
        assertEquals(36864.0, turbine.role.totalPower, 0.001)
        assertEquals(4.40, turbine.role.effectiveDurationSeconds, 0.001)
        assertEquals(1152.0 / 4.40, turbine.calculateInputRates()[nitrobenzene]!!, 0.01)
        turbine.targetTier = Voltage.EV
        turbine.autoCalculateTurbineParallel()
        assertEquals(576, turbine.parallel)
        assertEquals(18432.0, turbine.role.totalPower, 0.001)
        assertEquals(4.00, turbine.role.effectiveDurationSeconds, 0.001)
    }

    /** One oven makes 125 mB/s of wood tar, three towers want 600: 475 comes from outside. */
    @Test
    fun pyrolyseAndDistillationTowerFlowBalance() {
        val graph = CoreModelGraph()
        val pyrolyse = CoreModelNode.create("Pyrolyse Oven (Charcoal)", 320.0, 64.0, Voltage.MV)
        pyrolyse.addons.add(hatch(Voltage.HV))
        pyrolyse.targetTier = Voltage.HV
        pyrolyse.addInput(item("minecraft:oak_log", 16.0))
        pyrolyse.addOutput(item("minecraft:charcoal", 20.0))
        pyrolyse.addOutput(fluid("gtceu:wood_tar", 1000.0))
        graph.addNode(pyrolyse)
        val tower = CoreModelNode.create("Distillation Tower (Wood Tar)", 200.0, 120.0, Voltage.MV)
        tower.addons.add(hatch(Voltage.HV))
        tower.targetTier = Voltage.HV
        tower.machineCount = 3.0
        tower.addInput(fluid("gtceu:wood_tar", 1000.0))
        tower.addOutput(fluid("gtceu:creosote", 500.0))
        tower.addOutput(fluid("gtceu:phenol", 100.0))
        graph.addNode(tower)
        val summary = graph.computeSummary()
        assertEquals(1696.0, summary.totalEUt, 0.001)
        assertEquals(Voltage.HV, summary.highestVoltageTier)
        assertEquals(475.0, summary.rawInputs[fluid("gtceu:wood_tar", 1000.0)]!!, 0.001)
        assertEquals(2.5, summary.netOutputs[item("minecraft:charcoal", 20.0)]!!, 0.001)
    }

    /** Halving the count for each tier up keeps the rate the same, and back down again. */
    @Test
    fun tierScalingPreservesProductionRate() {
        val node = CoreModelNode.create("Test Machine", 100.0, 32.0, Voltage.LV)
        node.machineCount = 4.0
        node.targetTier = Voltage.LV
        node.overclockMode = Overclock.STANDARD
        node.addOutput(item("minecraft:iron_ingot", 1.0))
        fun rate() = node.calculateOutputRates().values.first()
        assertEquals(0.8, rate(), 0.001)
        val speed = node.overclockMode.speedFactor
        node.machineCount = node.machineCount / speed
        node.targetTier = Voltage.MV
        assertEquals(0.8, rate(), 0.001)
        node.machineCount = node.machineCount / speed
        node.targetTier = Voltage.HV
        assertEquals(0.8, rate(), 0.001)
        node.machineCount = node.machineCount * speed * speed
        node.targetTier = Voltage.LV
        assertEquals(4.0, node.machineCount, 0.001)
        assertEquals(0.8, rate(), 0.001)
    }

    @Test
    fun balanceFromAnchorNode() {
        val graph = CoreModelGraph()
        val pyrolyse = CoreModelNode.create("Pyrolyse Oven", 320.0, 64.0, Voltage.MV)
        pyrolyse.addons.add(hatch(Voltage.MV))
        pyrolyse.targetTier = Voltage.MV
        pyrolyse.addOutput(fluid("gtceu:wood_tar", 1000.0))
        graph.addNode(pyrolyse)
        val tower = CoreModelNode.create("Distillation Tower", 100.0, 120.0, Voltage.MV)
        tower.addons.add(hatch(Voltage.MV))
        tower.targetTier = Voltage.MV
        tower.machineCount = 2.0
        tower.addInput(fluid("gtceu:wood_tar", 1000.0))
        tower.addOutput(fluid("gtceu:creosote", 500.0))
        tower.anchoring = Anchoring.ANCHOR
        graph.addNode(tower)
        graph.addConnection(pyrolyse.id, 0, tower.id, 0)
        graph.balanceFromAnchor(tower)
        assertEquals(7.0, pyrolyse.machineCount, 0.001)
        assertEquals(2.0, tower.machineCount, 0.001)
        val summary = graph.computeSummary()
        val woodTar = fluid("gtceu:wood_tar", 1000.0)
        assertFalse(summary.rawInputs.containsKey(woodTar))
        assertTrue(summary.netOutputs.containsKey(woodTar) || summary.fullyBalanced.containsKey(woodTar))
    }

    /** Wood tar from two makers into one tower. */
    @Test
    fun multipleProducersMergingIntoOneConsumer() {
        val graph = CoreModelGraph()
        val a = graph.machine("Log To Creosote", 160.0, listOf(item("minecraft:oak_log", 1.0)), listOf(item("minecraft:charcoal", 20.0), fluid("gtceu:wood_tar", 4000.0)), tier = Voltage.EV)
        val b = graph.machine("Charcoal Extraction", 8.0, listOf(item("minecraft:charcoal", 1.0)), listOf(fluid("gtceu:wood_tar", 100.0)), tier = Voltage.EV)
        val c = graph.machine("Distill Wood Tar", 60.0, listOf(fluid("gtceu:wood_tar", 1500.0)), tier = Voltage.HV)
        for (n in listOf(a, b)) n.baseEUt = 1024.0
        c.baseEUt = 256.0
        graph.addConnection(a.id, 0, b.id, 0)
        graph.addConnection(a.id, 1, c.id, 0)
        graph.addConnection(b.id, 0, c.id, 0)
        a.anchoring = Anchoring.ANCHOR
        graph.balanceFromAnchor(a)
        assertEquals(listOf(1.0, 1.0, 2.0), listOf(a, b, c).map { it.machineCount })
        val summary = graph.computeSummary()
        val woodTar = fluid("gtceu:wood_tar", 1000.0)
        assertFalse(summary.rawInputs.containsKey(woodTar))
        assertTrue(summary.netOutputs.containsKey(woodTar) || summary.fullyBalanced.containsKey(woodTar))
    }

    /** Anchored in the middle, Balance works out both what feeds it and what it feeds. */
    @Test
    fun bidirectionalBalanceFromMiddleAnchor() {
        val graph = CoreModelGraph()
        val producer = graph.machine("Producer", 20.0, outs = listOf(fluid("gtceu:fuel", 200.0)))
        val middle = graph.machine("Middle Generator", 20.0, listOf(fluid("gtceu:fuel", 100.0)), listOf(fluid("gtceu:exhaust", 50.0)), 4.0)
        middle.anchoring = Anchoring.ANCHOR
        val consumer = graph.machine("Exhaust Filter", 20.0, listOf(fluid("gtceu:exhaust", 20.0)))
        graph.addConnection(producer.id, 0, middle.id, 0)
        graph.addConnection(middle.id, 0, consumer.id, 0)
        graph.balanceFromAnchor(middle, Counts.FRACTIONAL)
        assertEquals(4.0, middle.machineCount, 0.001)
        assertEquals(2.0, producer.machineCount, 0.001)
        assertEquals(10.0, consumer.machineCount, 0.001)
    }

    /** Balanced around several machines, all keep their count: the one used up first sizes the line, and lines of their own are sized each round their own. */
    @Test
    fun balanceAroundSeveralMachines() {
        val graph = CoreModelGraph()
        val pump = graph.machine("Pump", 20.0, outs = listOf(fluid("gtceu:oil", 10.0)))
        val tower = graph.machine("Tower", 20.0, listOf(fluid("gtceu:oil", 100.0)), listOf(fluid("gtceu:naphtha", 60.0), fluid("gtceu:gas", 30.0)))
        val splitter = graph.machine("Splitter", 20.0, listOf(fluid("gtceu:naphtha", 40.0)), listOf(fluid("gtceu:ethylene", 40.0)))
        val plastic = graph.machine("Plastic", 20.0, listOf(fluid("gtceu:ethylene", 5.0)))
        val freezer = graph.machine("Freezer", 20.0, listOf(fluid("gtceu:oil", 50.0)), count = 2.0)
        val saw = graph.machine("Saw", 20.0, outs = listOf(item("minecraft:oak_planks", 8.0)))
        val press = graph.machine("Press", 20.0, listOf(item("minecraft:oak_planks", 2.0)))
        for ((from, to) in listOf(pump to tower, tower to splitter, splitter to plastic, pump to freezer, saw to press)) { graph.addConnection(from.id, 0, to.id, 0) }
        fun counts() = listOf(pump, tower, splitter, plastic, freezer, saw, press).map { it.machineCount }
        // The Splitter takes 40 of the Tower's 60, so the Tower has room to spare, but gets all the oil it asks for; the Freezer's oil comes on top.
        graph.setBaseNodes(setOf(tower.id, splitter.id, freezer.id, saw.id))
        for (first in listOf(tower, splitter, freezer, saw)) {
            for (n in listOf(pump, plastic, press)) { n.machineCount = 7.0 }
            assertFalse(graph.balanceFromAnchor(first).hasDivergence())
            assertEquals(listOf(20.0, 1.0, 1.0, 8.0, 2.0, 1.0, 4.0), counts(), "from ${first.name}")
        }
        // With two Splitters the Tower is used up first.
        splitter.machineCount = 2.0
        assertFalse(graph.balanceFromAnchor(splitter).hasDivergence())
        assertEquals(listOf(20.0, 1.0, 2.0, 12.0, 2.0, 1.0, 4.0), counts())
    }

    /** A machine fed 80% runs at 80%, makes 80% and uses 80% of its power; what it feeds may still run full. */
    @Test
    fun bottleneckEfficiencyAndThroughputPropagation() {
        val graph = CoreModelGraph()
        val producer = graph.machine("Producer A", 20.0, outs = listOf(fluid("gtceu:fluid_a", 80.0)))
        val consumer = CoreModelNode.create("Consumer B", 20.0, 100.0, Voltage.LV)
        consumer.addInput(fluid("gtceu:fluid_a", 100.0))
        consumer.addOutput(fluid("gtceu:fluid_b", 50.0))
        graph.addNode(consumer)
        graph.addConnection(producer.id, 0, consumer.id, 0)
        val eff = CoreSolver.solve(graph)
        assertEquals(1.0, eff[producer.id]!!, 0.001)
        assertEquals(1.0, producer.efficiency, 0.001)
        assertEquals(0.80, eff[consumer.id]!!, 0.001)
        assertEquals(0.80, consumer.efficiency, 0.001)
        assertEquals(40.0, consumer.calculateEffectiveOutputRates().values.first(), 0.001)
        assertEquals(80.0, consumer.effectiveTotalEUt, 0.001)
        val last = CoreModelNode.create("Final C", 20.0, 50.0, Voltage.LV)
        last.addInput(fluid("gtceu:fluid_b", 40.0))
        last.addOutput(item("minecraft:iron_ingot", 10.0))
        graph.addNode(last)
        graph.addConnection(consumer.id, 0, last.id, 0)
        CoreSolver.solve(graph)
        assertEquals(1.0, last.efficiency, 0.001)
        assertEquals(10.0, last.calculateEffectiveOutputRates().values.first(), 0.001)
        assertEquals(160.0, graph.computeSummary().totalEUt, 0.001)
    }

    /** A byproduct's chance grows 5% per overclock tier, up to always. */
    @Test
    fun tierChanceBoostOnOverclock() {
        val centrifuge = CoreModelNode.create("Centrifuge", 20.0, 30.0, Voltage.LV)
        centrifuge.addInput(item("minecraft:iron_ore", 1.0))
        val byproduct = item("gtceu:nickel_dust", 1.0, 0.50)
        byproduct.tierChanceBoost = 0.05
        centrifuge.addOutput(byproduct)
        for ((tier, delta, chance, speed) in listOf(Quad(null, 0, 0.50, 1.0), Quad(Voltage.MV, 1, 0.55, 2.0), Quad(Voltage.HV, 2, 0.60, 4.0))) {
            tier?.let { centrifuge.targetTier = it }
            assertEquals(delta, centrifuge.tierDelta)
            assertEquals(chance, byproduct.getEffectiveChance(centrifuge.tierDelta), 0.001)
            assertEquals(chance * speed, centrifuge.calculateOutputRates()[byproduct]!!, 0.001)
        }
        centrifuge.targetTier = Voltage.MAX
        assertEquals(1.00, byproduct.getEffectiveChance(centrifuge.tierDelta), 0.001)
    }

    /** An HV machine on MV power runs like an MV one; the setting is saved, and its own tier takes it off again. */
    @Test
    fun powerTierUnderclocks() {
        val node = CoreModelNode.create("Centrifuge", 80.0, 30.0, Voltage.LV)
        node.targetTier = Voltage.HV
        assertEquals(listOf(Voltage.LV, Voltage.MV, Voltage.HV), node.powerTiers())
        node.powerTier = Voltage.MV
        val loaded = CoreModelNode.deserializeNBT(node.serializeNBT())!!
        for (n in listOf(node, loaded, node.copy())) {
            assertEquals(Voltage.HV, n.targetTier)
            assertEquals(Voltage.MV, n.powerTier)
            assertEquals(120.0, n.role.singleMachinePower, 0.001)
            assertEquals(2.0, n.role.effectiveDurationSeconds, 0.001)
        }
        node.powerTier = Voltage.HV
        assertEquals(480.0, node.role.singleMachinePower, 0.001)
    }

    /** The tier a machine had on EU does nothing once it runs on steam. */
    @Test
    fun steamIgnoresTheOldTier() {
        val node = CoreModelNode.create("Macerator", 80.0, 2.0, Voltage.ULV)
        node.targetTier = Voltage.UEV
        node.steamMode = SteamMode.HIGH_PRESSURE
        assertEquals(0, node.tierDelta)
        val graph = CoreModelGraph()
        graph.addNode(node)
        assertEquals(Voltage.ULV, graph.computeSummary().highestVoltageTier)
    }

    /** A ULV recipe runs the same on ULV and LV, and overclocks from MV on. */
    @Test
    fun ulvOverclockAndChanceBoost() {
        val breaker = CoreModelNode.create("Rock Breaker", 16.0, 7.0, Voltage.ULV)
        val dust = item("gtceu:stone_dust", 1.0, 0.10)
        dust.tierChanceBoost = 0.05
        breaker.addOutput(item("minecraft:cobblestone", 1.0))
        breaker.addOutput(dust)
        for ((tier, delta, eut, seconds) in listOf(Quad(Voltage.ULV, 0, 7.0, 0.8), Quad(Voltage.LV, 0, 7.0, 0.8), Quad(Voltage.MV, 1, 28.0, 0.4), Quad(Voltage.HV, 2, 112.0, 0.2))) {
            breaker.targetTier = tier
            assertEquals(delta, breaker.tierDelta)
            assertEquals(eut, breaker.role.singleMachinePower, 0.001)
            assertEquals(seconds, breaker.role.effectiveDurationSeconds, 0.001)
            assertEquals(1.0 / seconds, breaker.effectiveCyclesPerSecond, 0.001)
            assertEquals(0.10 + 0.05 * delta, dust.getEffectiveChance(breaker.tierDelta), 0.001)
        }
    }

    data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}
