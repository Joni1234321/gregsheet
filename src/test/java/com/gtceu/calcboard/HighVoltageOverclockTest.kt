package com.gtceu.calcboard
import com.gtceu.calcboard.compat.CompatGregtechAddons
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.RateBasis
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import net.minecraft.resources.ResourceLocation
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
/** Overclocking stops at one tick for single blocks; multiblocks then run several recipes a tick. */
class HighVoltageOverclockTest {
    fun barrel(tier: Voltage): CoreModelNode {
        val barrel = CoreModelNode.create("Industrial Barrel", 80.0, 15.0, Voltage.LV)
        barrel.machineIcon = ResourceLocation.tryParse("gtceu:industrial_barrel")
        barrel.setMultiblock(Build.SINGLEBLOCK)
        barrel.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1000.0))
        barrel.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:chloroplatinic_acid"), "Acid", 1000.0))
        barrel.targetTier = tier
        return barrel
    }

    @Test
    fun singleblockIntegerTickTruncationAndZPMOverclock() {
        val barrel = barrel(Voltage.ZPM)
        assertEquals(1.0 / 20.0, barrel.role.effectiveDurationSeconds, 1e-6)
        assertEquals(20.0, barrel.effectiveCyclesPerSecond, 1e-6)
        assertEquals(61440.0, barrel.role.singleMachinePower, 1e-6)
        assertEquals(20000.0, barrel.getInputSlotRate(0, RateBasis.EFFECTIVE), 1e-6)
        assertEquals(20000.0, barrel.getOutputSlotRate(0, RateBasis.EFFECTIVE), 1e-6)
    }

    @Test
    fun singleblockEarlyBreakBelowOneTick() {
        val barrel = barrel(Voltage.UV)
        assertEquals(1.0 / 20.0, barrel.role.effectiveDurationSeconds, 1e-6)
        assertEquals(20.0, barrel.effectiveCyclesPerSecond, 1e-6)
        assertEquals(61440.0, barrel.role.singleMachinePower, 1e-6)
    }

    @Test
    fun multiblockSubtickParallelOverclock() {
        val multiblock = CoreModelNode.create("Cracking Unit", 80.0, 15.0, Voltage.LV)
        multiblock.machineIcon = ResourceLocation.tryParse("gtceu:cracker")
        multiblock.setMultiblock(Build.MULTIBLOCK)
        multiblock.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1000.0))
        multiblock.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 1000.0))
        multiblock.addAddon(CompatGregtechAddons.EnergyHatch("gtceu:zpm_energy_hatch", "ZPM Energy Hatch", "", ResourceLocation.tryParse("gtceu:zpm_energy_hatch"), Voltage.ZPM, 1))
        multiblock.targetTier = Voltage.ZPM
        assertEquals(1.0 / 20.0, multiblock.role.effectiveDurationSeconds, 1e-6)
        assertEquals(20.0, multiblock.effectiveCyclesPerSecond, 1e-6)
        assertEquals(61440.0, multiblock.role.singleMachinePower, 1e-6)
        multiblock.removeAddon("gtceu:zpm_energy_hatch")
        multiblock.addAddon(CompatGregtechAddons.EnergyHatch("gtceu:uv_energy_hatch", "UV Energy Hatch", "", ResourceLocation.tryParse("gtceu:uv_energy_hatch"), Voltage.UV, 1))
        multiblock.targetTier = Voltage.UV
        assertEquals(1.0 / 20.0, multiblock.role.effectiveDurationSeconds, 1e-6)
        assertEquals(40.0, multiblock.effectiveCyclesPerSecond, 1e-6)
        assertEquals(245760.0, multiblock.role.singleMachinePower, 1e-6)
        assertEquals(40000.0, multiblock.getInputSlotRate(0, RateBasis.EFFECTIVE), 1e-6)
        assertEquals(40000.0, multiblock.getOutputSlotRate(0, RateBasis.EFFECTIVE), 1e-6)
    }
}
