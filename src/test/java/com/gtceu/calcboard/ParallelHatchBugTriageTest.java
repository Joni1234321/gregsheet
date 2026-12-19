package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class ParallelHatchBugTriageTest {

    @Test
    public void testParallelHatchWithIV16AEnergyHatch() {
        ResourceLocation machineId = ResourceLocation.tryParse("gtceu:large_chemical_reactor");
        ApiCatalogMultiblocks.registerMultiblock(machineId);
        ApiCatalogMultiblocks.registerParallelHatchController(machineId);

        ApiModelNode node = ApiModelNode.create(machineId, "Netherrack Dust", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        node.setMultiblock(true);
        node.setTargetTier(ApiModelTypes.Voltage.IV);

        ResourceLocation parHatchId = ResourceLocation.tryParse("gtceu:ultimate_parallel_hatch");
        CompatGregtechAddons.ParallelHatch parHatch = new CompatGregtechAddons.ParallelHatch(
                parHatchId.toString(), "Ultimate Parallel Control Hatch", "64x Parallel", parHatchId, 64, false
        );
        node.getAddons().add(parHatch);

        ResourceLocation energyHatchId = ResourceLocation.tryParse("gtceu:iv_energy_input_hatch_16a");
        CompatGregtechAddons.EnergyHatch energyHatch = new CompatGregtechAddons.EnergyHatch(
                energyHatchId.toString(), "16A IV Energy Hatch", "Energy Hatch", energyHatchId,
                ApiModelTypes.Voltage.IV, 16, false, false, false
        );
        node.getAddons().add(energyHatch);
        node.markOverclockDirty();

        System.out.println("DEBUG: node.getTotalParallel() = " + node.getTotalParallel());
        System.out.println("DEBUG: CompatGregtechPower.computeEffectiveParallel(node) = " + CompatGregtechPower.computeEffectiveParallel(node));
        System.out.println("DEBUG: node.getOverclockResult() = " + node.getOverclockResult());
        System.out.println("DEBUG: node.getSingleMachineEUt() = " + node.getSingleMachineEUt());

        Assertions.assertTrue(node.getTotalParallel() > 1, "Total parallel should be > 1");
        Assertions.assertEquals(64, node.getTotalParallel());
    }

    @Test
    public void testParallelHatchSelfHealingFromCustomParallelOne() {
        ResourceLocation machineId = ResourceLocation.tryParse("gtceu:large_chemical_reactor");
        ApiCatalogMultiblocks.registerMultiblock(machineId);
        ApiCatalogMultiblocks.registerParallelHatchController(machineId);

        ApiModelNode node = ApiModelNode.create(machineId, "Netherrack Dust", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        node.setMultiblock(true);
        node.setTargetTier(ApiModelTypes.Voltage.IV);

        ResourceLocation parHatchId = ResourceLocation.tryParse("gtceu:ultimate_parallel_hatch");
        CompatGregtechAddons.ParallelHatch parHatch = new CompatGregtechAddons.ParallelHatch(
                parHatchId.toString(), "Ultimate Parallel Control Hatch", "64x Parallel", parHatchId, 64, false
        );
        node.getAddons().add(parHatch);

        ResourceLocation energyHatchId = ResourceLocation.tryParse("gtceu:iv_energy_input_hatch_16a");
        CompatGregtechAddons.EnergyHatch energyHatch = new CompatGregtechAddons.EnergyHatch(
                energyHatchId.toString(), "16A IV Energy Hatch", "Energy Hatch", energyHatchId,
                ApiModelTypes.Voltage.IV, 16, false, false, false
        );
        node.getAddons().add(energyHatch);

        node.setCustomParallel(1);
        Assertions.assertEquals(1, node.getCustomParallel());

        int totalPar = node.getTotalParallel();
        Assertions.assertEquals(64, totalPar);
        Assertions.assertEquals(0, node.getCustomParallel());
    }

    @Test
    public void testAddonLifecycleHandlerResetsCustomParallel() {
        ResourceLocation machineId = ResourceLocation.tryParse("gtceu:large_chemical_reactor");
        ApiModelNode node = ApiModelNode.create(machineId, "Test Recipe", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        node.setMultiblock(true);
        node.setCustomParallel(1);

        ResourceLocation parHatchId = ResourceLocation.tryParse("gtceu:advanced_parallel_hatch");
        CompatGregtechAddons.ParallelHatch parHatch = new CompatGregtechAddons.ParallelHatch(
                parHatchId.toString(), "Advanced Parallel Hatch", "16x Parallel", parHatchId, 16, false
        );

        com.gtceu.calcboard.CompatGregtechAddons.Lifecycle.onAddonInstalled(node, parHatch);
        Assertions.assertEquals(0, node.getCustomParallel());
        Assertions.assertTrue(node.getAddons().contains(parHatch));
    }

    @Test
    public void testNodeMultiblockHelperResetsCustomParallel() {
        ResourceLocation machineId = ResourceLocation.tryParse("gtceu:chemical_reactor");
        ApiModelNode node = ApiModelNode.create(machineId, "Test Recipe", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        node.setCustomParallel(1);

        com.gtceu.calcboard.ApiModelNodeLogic.Multiblock.configureMultiblock(node, true);
        Assertions.assertEquals(0, node.getCustomParallel());

        node.setCustomParallel(1);
        com.gtceu.calcboard.ApiModelNodeLogic.Multiblock.configureMultiblock(node, false);
        Assertions.assertEquals(0, node.getCustomParallel());
    }

    @Test
    public void testNodeHardwareReconcilerClampParallelSelfHealing() {
        ResourceLocation machineId = ResourceLocation.tryParse("gtceu:large_chemical_reactor");
        ApiModelNode node = ApiModelNode.create(machineId, "Test Recipe", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        node.setMultiblock(true);

        ResourceLocation parHatchId = ResourceLocation.tryParse("gtceu:ultimate_parallel_hatch");
        CompatGregtechAddons.ParallelHatch parHatch = new CompatGregtechAddons.ParallelHatch(
                parHatchId.toString(), "Ultimate Parallel Control Hatch", "64x Parallel", parHatchId, 64, false
        );
        node.getAddons().add(parHatch);
        node.setCustomParallel(1);

        com.gtceu.calcboard.ApiModelNodeLogic.HardwareSync.clampParallel(node);
        Assertions.assertEquals(0, node.getCustomParallel());
        Assertions.assertEquals(64, node.getTotalParallel());
    }
}
