package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class HighVoltageOverclockTest {

    @Test
    public void testSingleblockIntegerTickTruncationAndZPMOverclock() {
        ApiModelNode barrel = ApiModelNode.create("Industrial Barrel", 80.0, 15.0, ApiModelTypes.Voltage.LV);
        barrel.setMachineIcon(ResourceLocation.tryParse("gtceu:industrial_barrel"));
        barrel.setMultiblock(false);

        ApiModelRecipe.Stack water = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1000);
        ApiModelRecipe.Stack greenFluid = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:chloroplatinic_acid"), "Acid", 1000);
        barrel.addInput(water);
        barrel.addOutput(greenFluid);

        barrel.setTargetTier(ApiModelTypes.Voltage.ZPM);

        Assertions.assertEquals(1.0 / 20.0, barrel.getEffectiveDurationSeconds(), 1e-6);
        Assertions.assertEquals(20.0, barrel.getEffectiveCyclesPerSecond(), 1e-6);
        Assertions.assertEquals(61440.0, barrel.getSingleMachineEUt(), 1e-6);
        Assertions.assertEquals(20000.0, barrel.getInputSlotRate(0, true), 1e-6);
        Assertions.assertEquals(20000.0, barrel.getOutputSlotRate(0, true), 1e-6);
    }

    @Test
    public void testSingleblockEarlyBreakBelowOneTick() {
        ApiModelNode barrel = ApiModelNode.create("Industrial Barrel", 80.0, 15.0, ApiModelTypes.Voltage.LV);
        barrel.setMachineIcon(ResourceLocation.tryParse("gtceu:industrial_barrel"));
        barrel.setMultiblock(false);

        barrel.setTargetTier(ApiModelTypes.Voltage.UV);

        Assertions.assertEquals(1.0 / 20.0, barrel.getEffectiveDurationSeconds(), 1e-6);
        Assertions.assertEquals(20.0, barrel.getEffectiveCyclesPerSecond(), 1e-6);
        Assertions.assertEquals(61440.0, barrel.getSingleMachineEUt(), 1e-6);
    }

    @Test
    public void testMultiblockSubtickParallelOverclock() {
        ApiModelNode multiblock = ApiModelNode.create("Cracking Unit", 80.0, 15.0, ApiModelTypes.Voltage.LV);
        multiblock.setMachineIcon(ResourceLocation.tryParse("gtceu:cracker"));
        multiblock.setMultiblock(true);

        ApiModelRecipe.Stack fluidIn = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1000);
        ApiModelRecipe.Stack fluidOut = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 1000);
        multiblock.addInput(fluidIn);
        multiblock.addOutput(fluidOut);

        multiblock.addAddon(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:zpm_energy_hatch", "ZPM Energy Hatch", "", ResourceLocation.tryParse("gtceu:zpm_energy_hatch"), ApiModelTypes.Voltage.ZPM, 1, false, false, false));
        multiblock.setTargetTier(ApiModelTypes.Voltage.ZPM);
        Assertions.assertEquals(1.0 / 20.0, multiblock.getEffectiveDurationSeconds(), 1e-6);
        Assertions.assertEquals(20.0, multiblock.getEffectiveCyclesPerSecond(), 1e-6);
        Assertions.assertEquals(61440.0, multiblock.getSingleMachineEUt(), 1e-6);

        multiblock.removeAddon("gtceu:zpm_energy_hatch");
        multiblock.addAddon(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:uv_energy_hatch", "UV Energy Hatch", "", ResourceLocation.tryParse("gtceu:uv_energy_hatch"), ApiModelTypes.Voltage.UV, 1, false, false, false));
        multiblock.setTargetTier(ApiModelTypes.Voltage.UV);
        Assertions.assertEquals(1.0 / 20.0, multiblock.getEffectiveDurationSeconds(), 1e-6);
        Assertions.assertEquals(40.0, multiblock.getEffectiveCyclesPerSecond(), 1e-6);
        Assertions.assertEquals(245760.0, multiblock.getSingleMachineEUt(), 1e-6);
        Assertions.assertEquals(40000.0, multiblock.getInputSlotRate(0, true), 1e-6);
        Assertions.assertEquals(40000.0, multiblock.getOutputSlotRate(0, true), 1e-6);
    }

    @Test
    public void testOneTickRecipeSingleblockBehavior() {
        ApiModelNode oneTickNode = ApiModelNode.create("Fast Machine", 1.0, 30.0, ApiModelTypes.Voltage.LV);
        oneTickNode.setMachineIcon(ResourceLocation.tryParse("gtceu:fast_machine"));
        oneTickNode.setMultiblock(false);

        oneTickNode.setTargetTier(ApiModelTypes.Voltage.HV);
        Assertions.assertEquals(1.0 / 20.0, oneTickNode.getEffectiveDurationSeconds(), 1e-6);
        Assertions.assertEquals(20.0, oneTickNode.getEffectiveCyclesPerSecond(), 1e-6);
        Assertions.assertEquals(30.0, oneTickNode.getSingleMachineEUt(), 1e-6);
    }

    @Test
    public void testThroughputBoostingModifierIntegerTickFloor() {
        ResourceLocation vesselId = ResourceLocation.tryParse("gtceu:industrial_accumulation_vessel");
        com.gtceu.calcboard.ApiCatalogMultiblocks.registerThroughputBoostingMultiblock(vesselId);

        ApiModelNode barrel = ApiModelNode.create("Industrial Accumulation Vessel", 80.0, 15.0, ApiModelTypes.Voltage.LV);
        barrel.setMachineIcon(vesselId);
        barrel.setMultiblock(false);
        barrel.setTargetTier(ApiModelTypes.Voltage.LuV);

        ApiModelRecipe.Stack water = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1000);
        ApiModelRecipe.Stack seaWater = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:sea_water"), "Sea Water", 1000);
        barrel.addInput(water);
        barrel.addOutput(seaWater);

        com.gtceu.calcboard.ApiCatalogAddon tpbAddon = new com.gtceu.calcboard.ApiCatalogAddon(
                "gtceu:throughput_boosting",
                "Throughput Boosting",
                com.gtceu.calcboard.ApiCatalogAddon.Category.MULTIBLOCK_TRAIT,
                "",
                null
        );
        tpbAddon.setParallelMultiplier(4);
        tpbAddon.setDurationMultiplier(1.6);
        tpbAddon.setEutMultiplier(0.95);
        barrel.getAddons().add(tpbAddon);
        barrel.markOverclockDirty();

        Assertions.assertEquals(3.0 / 20.0, barrel.getEffectiveDurationSeconds(), 1e-6);
        Assertions.assertEquals(3.0, barrel.getOverclockResult().durationTicks(), 1e-6);
        Assertions.assertEquals(58368.0, barrel.getSingleMachineEUt(), 1e-6);
        Assertions.assertEquals(20.0 / 3.0 * 4.0 * 1000.0, barrel.getOutputSlotRate(0, true), 1e-4);
    }
}
