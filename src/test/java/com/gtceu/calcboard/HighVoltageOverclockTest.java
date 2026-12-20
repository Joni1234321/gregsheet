package com.gtceu.calcboard;
import com.gtceu.calcboard.compat.CompatGregtechAddons;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreModelTypes.RateBasis;
import com.gtceu.calcboard.core.CoreModelTypes.Build;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class HighVoltageOverclockTest {

    @Test
    public void testSingleblockIntegerTickTruncationAndZPMOverclock() {
        CoreModelNode barrel = CoreModelNode.create("Industrial Barrel", 80.0, 15.0, CoreModelTypes.Voltage.LV);
        barrel.setMachineIcon(ResourceLocation.tryParse("gtceu:industrial_barrel"));
        barrel.setMultiblock(Build.SINGLEBLOCK);

        CoreModelRecipe.Stack water = CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1000);
        CoreModelRecipe.Stack greenFluid = CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:chloroplatinic_acid"), "Acid", 1000);
        barrel.addInput(water);
        barrel.addOutput(greenFluid);

        barrel.setTargetTier(CoreModelTypes.Voltage.ZPM);

        Assertions.assertEquals(1.0 / 20.0, barrel.role.getEffectiveDurationSeconds(), 1e-6);
        Assertions.assertEquals(20.0, barrel.getEffectiveCyclesPerSecond(), 1e-6);
        Assertions.assertEquals(61440.0, barrel.role.getSingleMachinePower(), 1e-6);
        Assertions.assertEquals(20000.0, barrel.getInputSlotRate(0, RateBasis.EFFECTIVE), 1e-6);
        Assertions.assertEquals(20000.0, barrel.getOutputSlotRate(0, RateBasis.EFFECTIVE), 1e-6);
    }

    @Test
    public void testSingleblockEarlyBreakBelowOneTick() {
        CoreModelNode barrel = CoreModelNode.create("Industrial Barrel", 80.0, 15.0, CoreModelTypes.Voltage.LV);
        barrel.setMachineIcon(ResourceLocation.tryParse("gtceu:industrial_barrel"));
        barrel.setMultiblock(Build.SINGLEBLOCK);

        barrel.setTargetTier(CoreModelTypes.Voltage.UV);

        Assertions.assertEquals(1.0 / 20.0, barrel.role.getEffectiveDurationSeconds(), 1e-6);
        Assertions.assertEquals(20.0, barrel.getEffectiveCyclesPerSecond(), 1e-6);
        Assertions.assertEquals(61440.0, barrel.role.getSingleMachinePower(), 1e-6);
    }

    @Test
    public void testMultiblockSubtickParallelOverclock() {
        CoreModelNode multiblock = CoreModelNode.create("Cracking Unit", 80.0, 15.0, CoreModelTypes.Voltage.LV);
        multiblock.setMachineIcon(ResourceLocation.tryParse("gtceu:cracker"));
        multiblock.setMultiblock(Build.MULTIBLOCK);

        CoreModelRecipe.Stack fluidIn = CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1000);
        CoreModelRecipe.Stack fluidOut = CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 1000);
        multiblock.addInput(fluidIn);
        multiblock.addOutput(fluidOut);

        multiblock.addAddon(new CompatGregtechAddons.EnergyHatch("gtceu:zpm_energy_hatch", "ZPM Energy Hatch", "", ResourceLocation.tryParse("gtceu:zpm_energy_hatch"), CoreModelTypes.Voltage.ZPM, 1, Toggle.OFF, Toggle.OFF, Toggle.OFF));
        multiblock.setTargetTier(CoreModelTypes.Voltage.ZPM);
        Assertions.assertEquals(1.0 / 20.0, multiblock.role.getEffectiveDurationSeconds(), 1e-6);
        Assertions.assertEquals(20.0, multiblock.getEffectiveCyclesPerSecond(), 1e-6);
        Assertions.assertEquals(61440.0, multiblock.role.getSingleMachinePower(), 1e-6);

        multiblock.removeAddon("gtceu:zpm_energy_hatch");
        multiblock.addAddon(new CompatGregtechAddons.EnergyHatch("gtceu:uv_energy_hatch", "UV Energy Hatch", "", ResourceLocation.tryParse("gtceu:uv_energy_hatch"), CoreModelTypes.Voltage.UV, 1, Toggle.OFF, Toggle.OFF, Toggle.OFF));
        multiblock.setTargetTier(CoreModelTypes.Voltage.UV);
        Assertions.assertEquals(1.0 / 20.0, multiblock.role.getEffectiveDurationSeconds(), 1e-6);
        Assertions.assertEquals(40.0, multiblock.getEffectiveCyclesPerSecond(), 1e-6);
        Assertions.assertEquals(245760.0, multiblock.role.getSingleMachinePower(), 1e-6);
        Assertions.assertEquals(40000.0, multiblock.getInputSlotRate(0, RateBasis.EFFECTIVE), 1e-6);
        Assertions.assertEquals(40000.0, multiblock.getOutputSlotRate(0, RateBasis.EFFECTIVE), 1e-6);
    }
}
