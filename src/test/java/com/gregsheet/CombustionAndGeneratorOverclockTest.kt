package com.gregsheet
import com.gregsheet.compat.*
import com.gregsheet.core.*
import net.minecraft.resources.ResourceLocation
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
/** EBF perfect overclocks from spare heat, combustion engines and their oxygen boosts, and combustion generators' power and fuel per tier. */
@ExtendWith(TestMinecraftBootstrap::class)
class CombustionAndGeneratorOverclockTest {
    val adapter = CompatGregtech()

    @BeforeEach
    fun setUp() {
        CoreCatalogAddon.Catalog.reset()
        CoreCatalogAddon.Catalog.refresh()
    }

    fun addon(id: String) = CoreCatalogAddon.Catalog.getAddon(id)!!
    fun parallel(n: CoreModelNode) = CompatGregtechPower.computeEffectiveParallel(n)
    fun power(n: CoreModelNode) = CompatGregtechPower.computeSingleMachinePower(n)

    /** An engine as the adapter sets it up when its machine is picked. */
    fun engine(id: String, tier: Voltage, icon: ResourceLocation?): CoreModelNode {
        val node = CoreModelNode(id, id, 20.0, -160.0, tier)
        node.machineIcon = icon
        adapter.onMachineIconChanged(node, null, icon)
        return node
    }

    /** A generator burning 1 mB of High Octane Gasoline a cycle; the Star Technology modules get their fuel before their machine is set. */
    fun generator(id: String, tier: Voltage, icon: ResourceLocation?, build: Build?): CoreModelNode {
        val node = CoreModelNode(id, id, 100.0, -32.0, tier)
        val fuel = Stack.fluid(rl("gtceu:high_octane_gasoline"), "High Octane Gasoline", 1.0)
        val fuelFirst = icon == CompatGregtechCombustion.START_T1_COMBUSTION || icon == CompatGregtechCombustion.START_T2_COMBUSTION
        if (fuelFirst) node.inputs.add(fuel)
        node.machineIcon = icon
        node.setGenerator(PowerFlow.GENERATOR)
        build?.let { node.setMultiblock(it) }
        if (!fuelFirst) node.inputs.add(fuel)
        return node
    }

    /** Star Technology's Compound Generator: a 32 EU/t fuel fits twice into each LV slice's 2A dynamo; one of 512 EU/t needs all eight. */
    @Test
    fun compoundGeneratorGrowsByItsSlices() {
        val icon = rl("gtceu:lv_compound_generator")
        CoreCatalogMultiblocks.registerMultiblock(icon)
        val node = generator("compound", Voltage.LV, icon, Build.MULTIBLOCK)
        node.recipeCategoryId = CompatGregtechCombustion.COMBUSTION_CATEGORY_ID
        adapter.onMachineIconChanged(node, null, icon)
        val made = { eut: Double, slices: Int ->
            node.baseEUt = -eut
            node.addons.clear()
            repeat(slices) {
                node.addAddon(CompatGregtechAddons.EnergyHatch("gtceu:lv_energy_output_hatch", "Dynamo", "", null, Voltage.LV, 2,
                    CompatGregtechAddons.EnergyHatch.Kind.NORMAL, CompatGregtechAddons.EnergyHatch.Direction.OUTPUT))
            }
            node.markOverclockDirty()
            Math.abs(power(node)) to node.targetTier
        }
        assertEquals(listOf(64.0, 128.0, 512.0, 512.0, 512.0, 0.0),
            listOf(made(32.0, 1), made(32.0, 2), made(32.0, 8), made(32.0, 0), made(512.0, 8), made(512.0, 7)).map { it.first })
        assertEquals(Voltage.LV, made(32.0, 2).second)
        assertFalse(node.isTurbine)
    }

    /** 1200 K recipe in 2700 K Kanthal coils: one perfect overclock from 1800 K spare heat. */
    @Test
    fun ebfPerfectOverclockCalculation() {
        val node = CoreModelNode("node-ebf", "EBF Node", 100.0, 120.0, Voltage.MV)
        node.targetTier = Voltage.IV
        node.machineIcon = rl("gtceu:electric_blast_furnace")
        node.recipeTemperature = 1200
        adapter.onAddonInstalled(node, CompatGregtechAddons.Coil("gtceu:kanthal_coil", "Kanthal Coil", "2700K", null, CompatGregtechHardware.Coils.CoilStats(2700, 200, 80, 125, 80, 32, 16)))
        assertEquals(1, CompatGregtechHardware.CoilModifiers.perfectOverclocks(node))
        assertTrue(CompatGregtechPower.computeOverclock(node, Voltage.IV, PowerFlow.CONSUMER).durationTicks <= 30.0)
    }

    /** 1900 K in 2700 K Kanthal coils: 800 K to spare at MV, nothing yet; an HV hatch adds 100 K, so 5% less power, and back at MV it is gone. */
    @Test
    fun coilBonusFollowsTheTier() {
        val node = CoreModelNode("node-ebf", "EBF Node", 100.0, 100.0, Voltage.MV)
        node.setMultiblock(Build.MULTIBLOCK)
        node.machineIcon = rl("gtceu:electric_blast_furnace")
        node.recipeTemperature = 1900
        CompatGregtechHardware.Coils.installCoil(node, CompatGregtechHardware.Coils.standardCoils[1])
        val eut = { tier: Voltage ->
            node.addons.removeIf { it is CompatGregtechAddons.EnergyHatch }
            node.addAddon(CompatGregtechAddons.EnergyHatch("gtceu:hatch", "Hatch", "", null, tier, 2))
            node.overclockResult.eut
        }
        assertEquals(listOf(100.0, 380.0, 100.0), listOf(eut(Voltage.MV), eut(Voltage.HV), eut(Voltage.MV)))
        // A board saved with the bonus of another tier loads right
        eut(Voltage.HV)
        CompatGregtechHardware.Coils.getInstalledCoil(node)!!.eutMultiplier = 1.0
        assertEquals(380.0, CoreModelNode.deserializeNBT(node.serializeNBT())!!.overclockResult.eut)
    }

    @Test
    fun largeCombustionEngineOxygenBoost() {
        val node = engine("node-lce", Voltage.EV, CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE)
        assertTrue(node.isGenerator)
        assertEquals(listOf(12.0, 1920.0), listOf(parallel(node).toDouble(), power(node)))
        val boost = addon("gtceu:oxygen_boost")
        adapter.onAddonInstalled(node, boost)
        assertTrue(node.properties.get(CompatGregtech.Properties.OXYGEN_BOOST))
        assertEquals(listOf(24.0, 5760.0), listOf(parallel(node).toDouble(), power(node)))
        adapter.onAddonRemoved(node, boost)
        assertFalse(node.properties.get(CompatGregtech.Properties.OXYGEN_BOOST))
        assertEquals(listOf(12.0, 1920.0), listOf(parallel(node).toDouble(), power(node)))
    }

    @Test
    fun extremeCombustionEngineLiquidOxygenBoost() {
        val node = engine("node-ece", Voltage.IV, CompatGregtechCombustion.EXTREME_COMBUSTION_ENGINE)
        assertTrue(node.isGenerator)
        assertEquals(listOf(51.0, 8160.0), listOf(parallel(node).toDouble(), power(node)))
        adapter.onAddonInstalled(node, addon("gtceu:liquid_oxygen_boost"))
        assertTrue(node.properties.get(CompatGregtech.Properties.LIQUID_OXYGEN_BOOST))
        assertEquals(listOf(102.0, 32640.0), listOf(parallel(node).toDouble(), power(node)))
    }

    @Test
    fun starTCombustionModuleBoosting() {
        val t1 = engine("node-t1", Voltage.LuV, CompatGregtechCombustion.START_T1_COMBUSTION)
        assertEquals(listOf(204.0, 32640.0), listOf(parallel(t1).toDouble(), power(t1)))
        adapter.onAddonInstalled(t1, addon("start_core:t1_oxidizer_boost"))
        assertEquals(listOf(408.0, 163200.0), listOf(parallel(t1).toDouble(), power(t1)))
        val t2 = engine("node-t2", Voltage.ZPM, CompatGregtechCombustion.START_T2_COMBUSTION)
        assertEquals(listOf(819.0, 131040.0), listOf(parallel(t2).toDouble(), power(t2)))
        adapter.onAddonInstalled(t2, addon("start_core:t2_oxidizer_boost"))
        assertEquals(listOf(1638.0, 786240.0), listOf(parallel(t2).toDouble(), power(t2)))
    }

    /** A single block combustion generator makes at most 1A of its own tier. */
    @Test
    fun singleblockCombustionGeneratorPowerCapping() {
        for ((tier, icon, max) in listOf(Triple(Voltage.MV, CompatGregtechCombustion.MV_COMBUSTION_GENERATOR, 128.0), Triple(Voltage.HV, CompatGregtechCombustion.HV_COMBUSTION_GENERATOR, 512.0))) {
            val node = CoreModelNode("node-cg", "Combustion Generator", 8.0, -7680.0, tier)
            node.machineIcon = icon
            node.setGenerator(PowerFlow.GENERATOR)
            node.setMultiblock(Build.SINGLEBLOCK)
            assertTrue(CompatGregtechCombustion.isCombustionFamily(node))
            assertEquals(max, power(node), 0.001)
        }
    }

    /** High Octane Gasoline: parallels, EU/t and mB/t at every combustion tier. */
    @Test
    fun hogCombustionFuelConsumptionRates() {
        val cases = listOf(generator("n-lv", Voltage.LV, CompatGregtechCombustion.LV_COMBUSTION_GENERATOR, null) to Triple(1, 32.0, 0.01), generator("n-mv", Voltage.MV, CompatGregtechCombustion.MV_COMBUSTION_GENERATOR, null) to Triple(4, 128.0, 0.04), generator("n-hv", Voltage.HV, CompatGregtechCombustion.HV_COMBUSTION_GENERATOR, null) to Triple(16, 512.0, 0.16), generator("n-ev", Voltage.EV, CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE, Build.MULTIBLOCK) to Triple(64, 2048.0, 0.64), generator("n-iv", Voltage.IV, CompatGregtechCombustion.EXTREME_COMBUSTION_ENGINE, Build.MULTIBLOCK) to Triple(256, 8192.0, 2.56), generator("n-luv", Voltage.LuV, CompatGregtechCombustion.START_T1_COMBUSTION, Build.MULTIBLOCK) to Triple(1024, 32768.0, 10.24), generator("n-zpm", Voltage.ZPM, CompatGregtechCombustion.START_T2_COMBUSTION, Build.MULTIBLOCK) to Triple(4096, 131072.0, 40.96))
        for ((node, want) in cases) {
            assertEquals(want.first, parallel(node), node.id)
            assertEquals(want.second, power(node), 0.001, node.id)
            assertEquals(want.third, node.getInputSlotRate(0, RateBasis.NOMINAL) / 20.0, 0.0001, node.id)
        }
    }
}
