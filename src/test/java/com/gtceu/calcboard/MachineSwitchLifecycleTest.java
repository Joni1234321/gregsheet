package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class MachineSwitchLifecycleTest {

    private CompatGregtech adapter;

    @BeforeEach
    public void setup() {
        ApiCatalogMultiblocks.reinitialize();
        com.gtceu.calcboard.TestMultiblockFixtures.initTestEnvironmentDefaults();
        adapter = new CompatGregtech();
    }

    @Test
    public void testSwitchFromEbfToSingleblockPurgesCoilAndParallel() {
        ResourceLocation ebfId = ResourceLocation.tryParse("gtceu:electric_blast_furnace");
        ResourceLocation singleId = ResourceLocation.tryParse("gtceu:lv_chemical_reactor");

        ApiModelNode node = ApiModelNode.create(ebfId, "EBF Smelting", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        node.setMultiblock(true);
        node.setParallel(8);

        // Equip Coil and Parallel Addons
        CompatGregtechAddons.Coil coilAddon = new CompatGregtechAddons.Coil("gtceu:cupronickel_coil", "Cupronickel Coil", "Coil",
                ResourceLocation.tryParse("gtceu:cupronickel_coil_block"), CompatGregtechHardware.Coils.CoilStats.DEFAULT);
        ApiCatalogAddon parAddon = TestFixtures.createParallelHatch("gtceu:ev_parallel_hatch", "EV Parallel Hatch", 8, false);
        node.getAddons().add(coilAddon);
        node.getAddons().add(parAddon);

        Assertions.assertEquals(2, node.getAddons().size());
        Assertions.assertEquals(8, node.getParallel());
        Assertions.assertEquals(1800, CompatGregtechHardware.Coils.getInstalledCoilTemperature(node));

        // Switch Machine from EBF -> Singleblock Machine
        node.setMachineIcon(singleId);

        // Verify Incompatible Addons & Stats are Automatically Purged
        Assertions.assertFalse(node.isMultiblock());
        Assertions.assertEquals(1, node.getParallel(), "Parallel must reset to 1 on singleblock machine");
        Assertions.assertEquals(0, CompatGregtechHardware.Coils.getInstalledCoilTemperature(node), "Coil temp must be 0 on non-coil machine");
        Assertions.assertTrue(node.getAddons().stream().noneMatch(a -> a.getCategory() == ApiCatalogAddon.Category.COIL), "Coil addon must be purged");
        Assertions.assertTrue(node.getAddons().stream().noneMatch(a -> a.getCategory() == ApiCatalogAddon.Category.PARALLEL), "Parallel addon must be purged");
    }

    @Test
    public void testSwitchToNptApplies12xParallelAndGeneratorPreset() {
        ResourceLocation singleId = ResourceLocation.tryParse("gtceu:lv_chemical_reactor");
        ResourceLocation nptId = ResourceLocation.tryParse("gtceu:nyinsane_plasma_turbine");

        ApiModelNode node = ApiModelNode.create(singleId, "Chemical Process", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        Assertions.assertFalse(node.isGenerator());
        Assertions.assertEquals(1, node.getParallel());

        // Switch to NPT
        node.setMachineIcon(nptId);

        // Verify NPT Presets
        Assertions.assertTrue(node.isGenerator(), "NPT must enable generator mode automatically");
        Assertions.assertEquals(12, node.getParallel(), "NPT must preset to 12x turbine parallel automatically");
        Assertions.assertEquals(ApiModelTypes.Voltage.IV, node.getTargetTier(), "NPT must preset tier to at least IV");
    }

    @Test
    public void testSwitchFromNptToSingleblockPurgesRotorAndLaser() {
        ResourceLocation nptId = ResourceLocation.tryParse("gtceu:nyinsane_plasma_turbine");
        ResourceLocation singleId = ResourceLocation.tryParse("gtceu:lv_chemical_reactor");

        ApiModelNode node = ApiModelNode.create(nptId, "Plasma Generation", 20.0, 16384.0, ApiModelTypes.Voltage.IV);

        // Equip Rotor Addon and Laser Target Hatch
        ApiCatalogAddon rotorAddon = new ApiCatalogAddon("gtceu:tungstensteel_rotor", "Tungstensteel Rotor", ApiCatalogAddon.Category.ROTOR, "Rotor", null);
        CompatGregtechAddons.EnergyHatch laserHatch = new CompatGregtechAddons.EnergyHatch("gtceu:iv_laser_target_hatch", "IV Laser Target Hatch", "Laser Target",
                ResourceLocation.tryParse("gtceu:iv_laser_target_hatch_256a"), ApiModelTypes.Voltage.IV, 256, true, false, false);
        node.getAddons().add(rotorAddon);
        node.getAddons().add(laserHatch);

        Assertions.assertEquals(2, node.getAddons().size());

        // Switch from NPT -> Singleblock
        node.setMachineIcon(singleId);

        // Verify Rotor and Laser Hatch are Purged
        Assertions.assertTrue(node.getAddons().stream().noneMatch(a -> a.getCategory() == ApiCatalogAddon.Category.ROTOR), "Rotor addon must be purged");
        Assertions.assertTrue(node.getAddons().stream().noneMatch(a -> a instanceof CompatGregtechAddons.EnergyHatch eh && eh.isLaser()), "Laser hatch must be purged");
        Assertions.assertEquals(1, node.getParallel());
    }

    @Test
    public void testThreadingConfigPurgedWhenSwitchingToNonThreadingMachine() {
        ResourceLocation threadId = ResourceLocation.tryParse("gtceu:multithreaded_component_synthesis_forge");
        ResourceLocation singleId = ResourceLocation.tryParse("gtceu:lv_chemical_reactor");

        ApiModelNode node = ApiModelNode.create(threadId, "Threading Synthesis", 100.0, 30.0, ApiModelTypes.Voltage.HV);
        CompatStart.ThreadingConfig cfg = new CompatStart.ThreadingConfig();
        cfg.setHelixCount(ApiModelTypes.ThreadingHelix.UEV_SUPREME, 10);
        CompatStart.Threading.setThreadingConfig(node, cfg);

        Assertions.assertNotNull(CompatStart.Threading.getThreadingConfig(node));

        // Switch to Non-Threading Singleblock
        node.setMachineIcon(singleId);

        // Verify ThreadingConfig is Purged
        Assertions.assertEquals(0, CompatStart.Threading.getThreadingConfig(node).getTotalHelixCount(), "Threading helices must be cleared");
        Assertions.assertEquals(0, CompatStart.Threading.getThreadingConfig(node).getMaxHelixCapacity(), "Threading capacity must be 0");
    }

    @Test
    public void testCapabilitiesDetection() {
        ResourceLocation nptId = ResourceLocation.tryParse("gtceu:nyinsane_plasma_turbine");
        ResourceLocation ebfId = ResourceLocation.tryParse("gtceu:electric_blast_furnace");
        ResourceLocation rhfId = ResourceLocation.tryParse("gtceu:mega_blast_furnace");
        ResourceLocation threadId = ResourceLocation.tryParse("gtceu:multithreaded_component_synthesis_forge");

        // LPT Capabilities (No Laser, No Par Hatch, 1x)
        ResourceLocation lptId = ResourceLocation.tryParse("gtceu:large_plasma_turbine");
        ResourceLocation sptId = ResourceLocation.tryParse("gtceu:supreme_plasma_turbine");
        Assertions.assertFalse(ApiCatalogMultiblocks.supportsLaserHatch(lptId, null));
        Assertions.assertFalse(ApiCatalogMultiblocks.supportsParallelHatch(lptId, null));
        Assertions.assertTrue(ApiCatalogMultiblocks.supportsTurbineRotor(lptId, null));
        Assertions.assertEquals(1, ApiCatalogMultiblocks.getDefaultParallel(lptId));

        // SPT Capabilities (Laser, No Par Hatch, 6x)
        Assertions.assertTrue(ApiCatalogMultiblocks.supportsLaserHatch(sptId, null));
        Assertions.assertFalse(ApiCatalogMultiblocks.supportsParallelHatch(sptId, null));
        Assertions.assertTrue(ApiCatalogMultiblocks.supportsTurbineRotor(sptId, null));
        Assertions.assertEquals(6, ApiCatalogMultiblocks.getDefaultParallel(sptId));

        // NPT Capabilities (Laser, No Par Hatch, 12x)
        Assertions.assertTrue(ApiCatalogMultiblocks.supportsLaserHatch(nptId, null));
        Assertions.assertFalse(ApiCatalogMultiblocks.supportsParallelHatch(nptId, null));
        Assertions.assertTrue(ApiCatalogMultiblocks.supportsTurbineRotor(nptId, null));
        Assertions.assertEquals(12, ApiCatalogMultiblocks.getDefaultParallel(nptId));

        // EBF & RHF Capabilities
        Assertions.assertFalse(ApiCatalogMultiblocks.supportsParallelHatch(ebfId, null));
        Assertions.assertTrue(ApiCatalogMultiblocks.supportsParallelHatch(rhfId, null));
        Assertions.assertTrue(ApiCatalogMultiblocks.isCoilMultiblock(ebfId));
        Assertions.assertTrue(ApiCatalogMultiblocks.isCoilMultiblock(rhfId));

        // Threading Capabilities
        Assertions.assertEquals(24, ApiCatalogMultiblocks.getMaxHelixCount(threadId));
    }
}
