package com.gtceu.calcboard
import com.gtceu.calcboard.compat.CompatGregtechAddons
import com.gtceu.calcboard.compat.CompatGregtechPower
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
/** A multiblock runs as many parallels as its energy hatch can power, and overclocks only with what is left. */
class MultiblockEnergyParallelOverclockTest {
    /** A multiblock running the recipe with a parallel hatch and an energy hatch. */
    fun multiblock(machine: String, name: String, ticks: Double, eut: Double, recipeTier: Voltage, tier: Voltage, parallelHatch: String, parallels: Int, energyHatch: String, amps: Int): CoreModelNode {
        val node = CoreModelNode.create(rl(machine), name, ticks, eut, recipeTier)
        node.setMultiblock(Build.MULTIBLOCK)
        node.targetTier = tier
        node.addons.add(CompatGregtechAddons.ParallelHatch(parallelHatch, "Parallel Hatch", "${parallels}x Parallel", rl(parallelHatch), parallels, Toggle.OFF))
        node.addons.add(CompatGregtechAddons.EnergyHatch(energyHatch, "Energy Hatch", "Energy Hatch", rl(energyHatch), tier, amps))
        return node
    }

    /** 4A UV gives 2,097,152 EU/t: 8 parallels of 245,760 EU/t, and no room for an overclock. */
    @Test
    fun uv4AEnergyHatchLimits64xParallelTo8x() {
        val node = multiblock("gtceu:molten_destabilizer", "Molten Destabilizing", 840.0, 245760.0, Voltage.UV, Voltage.UV, "gtceu:luv_parallel_hatch", 64, "gtceu:uv_energy_input_hatch_4a", 4)
        node.markOverclockDirty()
        assertEquals(8, node.totalParallel, "Parallel must be capped at 8x due to 4A UV energy hatch")
        assertEquals(8, CompatGregtechPower.getMaxParallelCapacity(node), "Max capacity must report 8")
        assertEquals(0, node.overclockResult.overclocks, "Overclocks should be 0 because 8x batch consumes available energy")
        assertEquals(42.0, node.role.effectiveDurationSeconds, 1e-4, "Duration must remain 42.0s")
        assertEquals(1966080.0, node.role.singleMachinePower, 1e-4, "Total consumption must be 1,966,080 EU/t")
    }

    /** 64 parallels of 30 EU/t fit in 2A EV, but a fourfold overclock would not, so it runs at LV speed. */
    @Test
    fun lvRecipeWith64xParallelInEVMultiblockRunsAtLVSpeed() {
        val node = multiblock("gtceu:large_chemical_reactor", "LV Recipe in EV Multiblock", 100.0, 30.0, Voltage.LV, Voltage.EV, "gtceu:luv_parallel_hatch", 64, "gtceu:ev_energy_input_hatch_2a", 2)
        node.markOverclockDirty()
        assertEquals(64, node.totalParallel, "Should run 64 parallels")
        assertEquals(0, node.overclockResult.overclocks, "0 overclocks should be performed")
        assertEquals(5.0, node.role.effectiveDurationSeconds, 1e-4, "Duration must remain LV speed (5.0s)")
        assertEquals(1920.0, node.role.singleMachinePower, 1e-4, "Total consumption must be 1,920 EU/t (EV tier, not ZPM)")
    }

    /** A 4A LV hatch counts as 1A MV (128 V): 4 parallels of 30 EU/t. */
    @Test
    fun lvRecipeInLVMultiblockWith4AEnergyHatchAllows4xParallel() {
        val node = multiblock("gtceu:large_chemical_reactor", "Ammonia Borane Dust", 80.0, 30.0, Voltage.LV, Voltage.LV, "gtceu:ev_parallel_hatch", 4, "gtceu:lv_energy_input_hatch_4a", 4)
        node.markOverclockDirty()
        assertEquals(4, node.totalParallel, "4A hatch provides 128V effective overclock voltage for 4x parallel")
        assertEquals(4, CompatGregtechPower.getMaxParallelCapacity(node), "Max parallel capacity must be 4")
        assertEquals(120.0, node.role.singleMachinePower, 1e-4, "Total consumption must be 120.0 EU/t")
    }

    /** GregTech works out parallels before a coil's EU discount, so halving EU/t does not double them. */
    @Test
    fun energyDiscountDoesNotIncreaseParallelAmount() {
        val node = multiblock("gtceu:large_chemical_reactor", "HV Recipe with Coil Discount", 100.0, 500.0, Voltage.HV, Voltage.HV, "gtceu:ev_parallel_hatch", 4, "gtceu:hv_energy_input_hatch", 2)
        val coil = CoreCatalogAddon("custom:discount_coil", "Super Coil", CoreCatalogAddon.Category.COIL, "50% EU/t discount", rl("minecraft:iron_block"))
        coil.setEutMultiplier(0.5)
        node.addons.add(coil)
        node.markOverclockDirty()
        assertEquals(1, node.totalParallel, "Parallel must be calculated BEFORE coil discounts")
        assertEquals(1, CompatGregtechPower.getMaxParallelCapacity(node), "Max parallel capacity must remain 1")
        assertEquals(250.0, node.role.singleMachinePower, 1e-4, "Total power must reflect 50% discount on single parallel: 250 EU/t")
    }

    /** 16 parallels of 15 EU/t in 2A HV: overclocking would need more than 1A HV, so none. */
    @Test
    fun largeCentrifuge16xParallelWith2AHVEnergyHatchDoesNotOverclockIntoSecondAmp() {
        CoreCatalogMultiblocks.registerMultiblock(rl("gtceu:large_centrifuge"))
        CoreCatalogMultiblocks.registerParallelHatchMultiblock(rl("gtceu:large_centrifuge"))
        val node = multiblock("gtceu:large_centrifuge", "Sea Water Centrifuging", 50.0, 15.0, Voltage.LV, Voltage.HV, "gtceu:advanced_parallel_hatch", 16, "gtceu:hv_energy_input_hatch_2a", 2)
        node.outputs.add(CoreModelRecipe.Stack.item(rl("minecraft:sand"), "Mineral Sand", 1.0, 1.0))
        node.markOverclockDirty()
        assertEquals(16, node.totalParallel, "Should run 16 parallels")
        assertEquals(0, node.overclockResult.overclocks, "Overclocks must be 0 because 960 EU/t exceeds 1A HV limit (512 EU/t)")
        assertEquals(2.50, node.role.effectiveDurationSeconds, 1e-4, "Duration must remain 2.50s")
        assertEquals(240.0, node.role.singleMachinePower, 1e-4, "Total consumption must be 240.0 EU/t (0.47A HV), not 960.0 EU/t (1.9A HV)")
        assertEquals(6.4, node.calculateSingleMachineOutputRate(node.outputs[0]), 1e-4, "Output rate must be 6.4/s (matching 16x 1A LV centrifuges), not 12.8/s")
    }

    companion object {
        @BeforeAll @JvmStatic
        fun setUp() {
            for (m in listOf("gtceu:molten_destabilizer", "gtceu:large_chemical_reactor")) {
                CoreCatalogMultiblocks.registerMultiblock(rl(m))
                CoreCatalogMultiblocks.registerParallelHatchMultiblock(rl(m))
            }
        }
    }
}
