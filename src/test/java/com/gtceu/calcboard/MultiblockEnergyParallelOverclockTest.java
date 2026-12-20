package com.gtceu.calcboard;
import com.gtceu.calcboard.compat.*;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreModelTypes.Build;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

public class MultiblockEnergyParallelOverclockTest {

    @BeforeAll
    public static void setUp() {
        ResourceLocation destabilizer = ResourceLocation.tryParse("gtceu:molten_destabilizer");
        ResourceLocation lcr = ResourceLocation.tryParse("gtceu:large_chemical_reactor");
        CoreCatalogMultiblocks.registerMultiblock(destabilizer);
        CoreCatalogMultiblocks.registerParallelHatchMultiblock(destabilizer);
        CoreCatalogMultiblocks.registerMultiblock(lcr);
        CoreCatalogMultiblocks.registerParallelHatchMultiblock(lcr);
    }

    @Test
    public void testUV4AEnergyHatchLimits64xParallelTo8x() {
        ResourceLocation machineId = ResourceLocation.tryParse("gtceu:molten_destabilizer");
        // Recipe consuming 245,760 EU/t (0.47 A UV), 42.0s duration
        CoreModelNode node = CoreModelNode.create(machineId, "Molten Destabilizing", 840.0, 245760.0, CoreModelTypes.Voltage.UV);
        node.setMultiblock(Build.MULTIBLOCK);
        node.setTargetTier(CoreModelTypes.Voltage.UV);

        // Install 64x parallel hatch
        ResourceLocation parHatchId = ResourceLocation.tryParse("gtceu:luv_parallel_hatch");
        CompatGregtechAddons.ParallelHatch parHatch = new CompatGregtechAddons.ParallelHatch(
                parHatchId.toString(), "LuV Parallel Hatch", "64x Parallel", parHatchId, 64, Toggle.OFF
        );
        node.getAddons().add(parHatch);

        // Install 4A UV Energy Hatch (4 * 524,288 = 2,097,152 EU/t)
        ResourceLocation energyHatchId = ResourceLocation.tryParse("gtceu:uv_energy_input_hatch_4a");
        CompatGregtechAddons.EnergyHatch energyHatch = new CompatGregtechAddons.EnergyHatch(
                energyHatchId.toString(), "4A UV Energy Hatch", "Energy Hatch", energyHatchId,
                CoreModelTypes.Voltage.UV, 4, Toggle.OFF, Toggle.OFF, Toggle.OFF
        );
        node.getAddons().add(energyHatch);
        node.markOverclockDirty();

        // Available capacity is 2,097,152 EU/t. Single recipe is 245,760 EU/t.
        // 2,097,152 / 245,760 = 8.53 -> max 8 parallels.
        Assertions.assertEquals(8, node.getTotalParallel(), "Parallel must be capped at 8x due to 4A UV energy hatch");
        Assertions.assertEquals(8, CompatGregtechPower.getMaxParallelCapacity(node), "Max capacity must report 8");

        // 8 parallels * 245,760 = 1,966,080 EU/t.
        // Next overclock would require 1,966,080 * 4 = 7,864,320 > 2,097,152, so 0 overclocks occur.
        Assertions.assertEquals(0, node.getOverclockResult().overclocks(), "Overclocks should be 0 because 8x batch consumes available energy");
        Assertions.assertEquals(42.0, node.role.getEffectiveDurationSeconds(), 1e-4, "Duration must remain 42.0s");
        Assertions.assertEquals(1966080.0, node.role.getSingleMachinePower(), 1e-4, "Total consumption must be 1,966,080 EU/t");
    }

    @Test
    public void testLVRecipeWith64xParallelInEVMultiblockRunsAtLVSpeed() {
        ResourceLocation machineId = ResourceLocation.tryParse("gtceu:large_chemical_reactor");
        // Recipe consuming 30 EU/t (LV), 5.0s duration (100 ticks)
        CoreModelNode node = CoreModelNode.create(machineId, "LV Recipe in EV Multiblock", 100.0, 30.0, CoreModelTypes.Voltage.LV);
        node.setMultiblock(Build.MULTIBLOCK);
        node.setTargetTier(CoreModelTypes.Voltage.EV);

        // Install 64x parallel hatch
        ResourceLocation parHatchId = ResourceLocation.tryParse("gtceu:luv_parallel_hatch");
        CompatGregtechAddons.ParallelHatch parHatch = new CompatGregtechAddons.ParallelHatch(
                parHatchId.toString(), "LuV Parallel Hatch", "64x Parallel", parHatchId, 64, Toggle.OFF
        );
        node.getAddons().add(parHatch);

        ResourceLocation energyHatchId = ResourceLocation.tryParse("gtceu:ev_energy_input_hatch_2a");
        CompatGregtechAddons.EnergyHatch energyHatch = new CompatGregtechAddons.EnergyHatch(
                energyHatchId.toString(), "2A EV Energy Hatch", "Energy Hatch", energyHatchId,
                CoreModelTypes.Voltage.EV, 2, Toggle.OFF, Toggle.OFF, Toggle.OFF
        );
        node.getAddons().add(energyHatch);
        node.markOverclockDirty();

        // 64 parallels of 30 EU/t = 1,920 EU/t.
        // EV machine capacity = 2A EV = 3,920 EU/t (or 1,960 EU/t).
        // 1,920 <= 3,920 -> 64 parallels can run.
        Assertions.assertEquals(64, node.getTotalParallel(), "Should run 64 parallels");

        // Next overclock: 1,920 * 4 = 7,680 > 3,920 (exceeds EV capacity).
        // So 0 overclocks performed, running at LV base duration!
        Assertions.assertEquals(0, node.getOverclockResult().overclocks(), "0 overclocks should be performed");
        Assertions.assertEquals(5.0, node.role.getEffectiveDurationSeconds(), 1e-4, "Duration must remain LV speed (5.0s)");
        Assertions.assertEquals(1920.0, node.role.getSingleMachinePower(), 1e-4, "Total consumption must be 1,920 EU/t (EV tier, not ZPM)");
    }

    @Test
    public void testLVRecipeInLVMultiblockWith4AEnergyHatchAllows4xParallel() {
        ResourceLocation machineId = ResourceLocation.tryParse("gtceu:large_chemical_reactor");
        CoreModelNode node = CoreModelNode.create(machineId, "Ammonia Borane Dust", 80.0, 30.0, CoreModelTypes.Voltage.LV);
        node.setMultiblock(Build.MULTIBLOCK);
        node.setTargetTier(CoreModelTypes.Voltage.LV);

        // Install 4x parallel hatch
        ResourceLocation parHatchId = ResourceLocation.tryParse("gtceu:ev_parallel_hatch");
        CompatGregtechAddons.ParallelHatch parHatch = new CompatGregtechAddons.ParallelHatch(
                parHatchId.toString(), "EV Parallel Hatch", "4x Parallel", parHatchId, 4, Toggle.OFF
        );
        node.getAddons().add(parHatch);

        // Install 4A LV Energy Hatch (4A power-of-4 elevates overclock voltage to 1A MV = 128V)
        ResourceLocation energyHatchId = ResourceLocation.tryParse("gtceu:lv_energy_input_hatch_4a");
        CompatGregtechAddons.EnergyHatch energyHatch = new CompatGregtechAddons.EnergyHatch(
                energyHatchId.toString(), "4A LV Energy Hatch", "4A LV", energyHatchId,
                CoreModelTypes.Voltage.LV, 4, Toggle.OFF, Toggle.OFF, Toggle.OFF
        );
        node.getAddons().add(energyHatch);
        node.markOverclockDirty();

        // 128V / 30 EU/t = 4 parallels
        Assertions.assertEquals(4, node.getTotalParallel(), "4A hatch provides 128V effective overclock voltage for 4x parallel");
        Assertions.assertEquals(4, CompatGregtechPower.getMaxParallelCapacity(node), "Max parallel capacity must be 4");
        Assertions.assertEquals(120.0, node.role.getSingleMachinePower(), 1e-4, "Total consumption must be 120.0 EU/t");
    }

    @Test
    public void testEnergyDiscountDoesNotIncreaseParallelAmount() {
        ResourceLocation machineId = ResourceLocation.tryParse("gtceu:large_chemical_reactor");
        // Recipe consuming 500 EU/t (HV tier, 512V)
        CoreModelNode node = CoreModelNode.create(machineId, "HV Recipe with Coil Discount", 100.0, 500.0, CoreModelTypes.Voltage.HV);
        node.setMultiblock(Build.MULTIBLOCK);
        node.setTargetTier(CoreModelTypes.Voltage.HV);

        // Install 4x parallel hatch
        ResourceLocation parHatchId = ResourceLocation.tryParse("gtceu:ev_parallel_hatch");
        CompatGregtechAddons.ParallelHatch parHatch = new CompatGregtechAddons.ParallelHatch(
                parHatchId.toString(), "EV Parallel Hatch", "4x Parallel", parHatchId, 4, Toggle.OFF
        );
        node.getAddons().add(parHatch);

        // Install standard 2A HV Energy Hatch (2A * 512V buffer, but 1A overclock voltage = 512V)
        ResourceLocation energyHatchId = ResourceLocation.tryParse("gtceu:hv_energy_input_hatch");
        CompatGregtechAddons.EnergyHatch energyHatch = new CompatGregtechAddons.EnergyHatch(
                energyHatchId.toString(), "HV Energy Hatch", "2A HV", energyHatchId,
                CoreModelTypes.Voltage.HV, 2, Toggle.OFF, Toggle.OFF, Toggle.OFF
        );
        node.getAddons().add(energyHatch);

        // Install custom addon with 50% EU/t discount (simulating coil discount)
        CoreCatalogAddon coilAddon = new CoreCatalogAddon(
                "custom:discount_coil", "Super Coil", CoreCatalogAddon.Category.COIL,
                "50% EU/t discount", ResourceLocation.tryParse("minecraft:iron_block")
        );
        coilAddon.setEutMultiplier(0.5);
        node.getAddons().add(coilAddon);
        node.markOverclockDirty();

        // Without discount: 512V / 500 EU/t = 1 parallel.
        // If discount were applied before parallel: 512V / 250 EU/t = 2 parallels (INCORRECT).
        // GTCEu runs PARALLEL_HATCH before discount, so parallels must remain 1.
        Assertions.assertEquals(1, node.getTotalParallel(), "Parallel must be calculated BEFORE coil discounts");
        Assertions.assertEquals(1, CompatGregtechPower.getMaxParallelCapacity(node), "Max parallel capacity must remain 1");
        Assertions.assertEquals(250.0, node.role.getSingleMachinePower(), 1e-4, "Total power must reflect 50% discount on single parallel: 250 EU/t");
    }

    @Test
    public void testLargeCentrifuge16xParallelWith2AHVEnergyHatchDoesNotOverclockIntoSecondAmp() {
        ResourceLocation centrifugeId = ResourceLocation.tryParse("gtceu:large_centrifuge");
        CoreCatalogMultiblocks.registerMultiblock(centrifugeId);
        CoreCatalogMultiblocks.registerParallelHatchMultiblock(centrifugeId);

        CoreModelNode node = CoreModelNode.create(centrifugeId, "Sea Water Centrifuging", 50.0, 15.0, CoreModelTypes.Voltage.LV);
        node.setMultiblock(Build.MULTIBLOCK);
        node.setTargetTier(CoreModelTypes.Voltage.HV);

        ResourceLocation parHatchId = ResourceLocation.tryParse("gtceu:advanced_parallel_hatch");
        CompatGregtechAddons.ParallelHatch parHatch = new CompatGregtechAddons.ParallelHatch(
                parHatchId.toString(), "Advanced Parallel Hatch", "16x Parallel", parHatchId, 16, Toggle.OFF
        );
        node.getAddons().add(parHatch);

        ResourceLocation energyHatchId = ResourceLocation.tryParse("gtceu:hv_energy_input_hatch_2a");
        CompatGregtechAddons.EnergyHatch energyHatch = new CompatGregtechAddons.EnergyHatch(
                energyHatchId.toString(), "2A HV Energy Hatch", "2A HV", energyHatchId,
                CoreModelTypes.Voltage.HV, 2, Toggle.OFF, Toggle.OFF, Toggle.OFF
        );
        node.getAddons().add(energyHatch);

        node.outputs.add(CoreModelRecipe.Stack.item(
                ResourceLocation.tryParse("minecraft:sand"), "Mineral Sand", 1.0, 1.0));

        node.markOverclockDirty();

        Assertions.assertEquals(16, node.getTotalParallel(), "Should run 16 parallels");
        Assertions.assertEquals(0, node.getOverclockResult().overclocks(), "Overclocks must be 0 because 960 EU/t exceeds 1A HV limit (512 EU/t)");
        Assertions.assertEquals(2.50, node.role.getEffectiveDurationSeconds(), 1e-4, "Duration must remain 2.50s");
        Assertions.assertEquals(240.0, node.role.getSingleMachinePower(), 1e-4, "Total consumption must be 240.0 EU/t (0.47A HV), not 960.0 EU/t (1.9A HV)");

        double rate = node.calculateSingleMachineOutputRate(node.outputs.get(0));
        Assertions.assertEquals(6.4, rate, 1e-4, "Output rate must be 6.4/s (matching 16x 1A LV centrifuges), not 12.8/s");
    }
}

