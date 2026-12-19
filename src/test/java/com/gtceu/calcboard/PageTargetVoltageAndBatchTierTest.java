package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.List;

@ExtendWith(TestMinecraftBootstrap.class)
public class PageTargetVoltageAndBatchTierTest {

    @Test
    @DisplayName("ApiStoragePages.Page defaultVoltageTier and autoEquipEnergyHatches serialize, deserialize, and copy correctly")
    void testBoardPageSerializationAndCopy() {
        ApiStoragePages.Page page = new ApiStoragePages.Page("test_page", "Test Page", new ApiModelGraph());
        page.setFolderPath("folder/sub");
        Assertions.assertNull(page.getDefaultVoltageTier());
        Assertions.assertTrue(page.isAutoEquipEnergyHatches());

        page.setDefaultVoltageTier(ApiModelTypes.Voltage.EV);
        page.setAutoEquipEnergyHatches(false);

        ApiStoragePages.Page copy = page.copy();
        Assertions.assertEquals(ApiModelTypes.Voltage.EV, copy.getDefaultVoltageTier());
        Assertions.assertFalse(copy.isAutoEquipEnergyHatches());

        CompoundTag tag = page.serializeNBT();
        ApiStoragePages.Page restored = ApiStoragePages.Page.deserializeNBT(tag);
        Assertions.assertEquals(ApiModelTypes.Voltage.EV, restored.getDefaultVoltageTier());
        Assertions.assertFalse(restored.isAutoEquipEnergyHatches());

        page.setDefaultVoltageTier(null);
        CompoundTag nullTierTag = page.serializeNBT();
        ApiStoragePages.Page restoredNull = ApiStoragePages.Page.deserializeNBT(nullTierTag);
        Assertions.assertNull(restoredNull.getDefaultVoltageTier());
    }

    @Test
    @DisplayName("ClientGuiActions.Provisioning upgrades singleblock nodes and protects against downgrading")
    void testNodeProvisioningSingleblock() {
        ApiStoragePages.Page page = new ApiStoragePages.Page("page_ev", "EV Page", new ApiModelGraph());
        page.setDefaultVoltageTier(ApiModelTypes.Voltage.EV);

        ApiModelNode singleblock = ApiModelNode.create("Chemical Reactor", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        singleblock.setMachineIcon(ResourceLocation.tryParse("gtceu:lv_chemical_reactor"));

        ClientGuiActions.Provisioning.provision(singleblock, page);
        Assertions.assertEquals(ApiModelTypes.Voltage.EV, singleblock.getTargetTier());
        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:ev_chemical_reactor"), singleblock.getMachineIcon());

        ApiModelNode highTierNode = ApiModelNode.create("Platinum Refinery", 200.0, 7000.0, ApiModelTypes.Voltage.IV);
        highTierNode.setMachineIcon(ResourceLocation.tryParse("gtceu:iv_chemical_reactor"));

        ClientGuiActions.Provisioning.provision(highTierNode, page);
        Assertions.assertEquals(ApiModelTypes.Voltage.IV, highTierNode.getTargetTier());

        ApiModelNode heatNode = ApiModelNode.create("Steam Boiler", 100.0, 0.0, null);
        heatNode.setEnergyType(ApiModelTypes.Energy.HEAT_OR_SELF);
        ApiModelTypes.Voltage originalTier = heatNode.getTargetTier();

        ClientGuiActions.Provisioning.provision(heatNode, page);
        Assertions.assertEquals(originalTier, heatNode.getTargetTier());
        Assertions.assertNotEquals(ApiModelTypes.Voltage.EV, heatNode.getTargetTier());
        Assertions.assertEquals(ApiModelTypes.Energy.HEAT_OR_SELF, heatNode.getEnergyType());

        ApiStoragePages.Page autoPage = new ApiStoragePages.Page("page_auto", "Auto Page", new ApiModelGraph());
        ApiModelNode autoNode = ApiModelNode.create("Centrifuge", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        ClientGuiActions.Provisioning.provision(autoNode, autoPage);
        Assertions.assertEquals(ApiModelTypes.Voltage.LV, autoNode.getTargetTier());
    }

    @Test
    @DisplayName("ClientGuiActions.Provisioning installs default energy hatches for multiblock machines")
    void testNodeProvisioningMultiblock() {
        ApiStoragePages.Page page = new ApiStoragePages.Page("page_ev", "EV Page", new ApiModelGraph());
        page.setDefaultVoltageTier(ApiModelTypes.Voltage.EV);
        page.setAutoEquipEnergyHatches(true);

        ApiModelNode multiblock = ApiModelNode.create("Large Brewing Vat", 300.0, 240.0, ApiModelTypes.Voltage.HV);
        multiblock.setMultiblock(true);
        multiblock.setMachineIcon(ResourceLocation.tryParse("gtceu:large_brewing_vat"));

        ClientGuiActions.Provisioning.provision(multiblock, page);
        Assertions.assertTrue(CompatGregtechAddons.Compatibility.hasEnergyHatch(multiblock));
        Assertions.assertEquals(ApiModelTypes.Voltage.EV, multiblock.getTargetTier());

        ApiStoragePages.Page noHatchPage = new ApiStoragePages.Page("page_no_hatch", "No Hatch Page", new ApiModelGraph());
        noHatchPage.setDefaultVoltageTier(ApiModelTypes.Voltage.EV);
        noHatchPage.setAutoEquipEnergyHatches(false);

        ApiModelNode multiblock2 = ApiModelNode.create("Large Brewing Vat", 300.0, 240.0, ApiModelTypes.Voltage.HV);
        multiblock2.setMultiblock(true);
        multiblock2.setMachineIcon(ResourceLocation.tryParse("gtceu:large_brewing_vat"));

        ClientGuiActions.Provisioning.provision(multiblock2, noHatchPage);
        Assertions.assertFalse(CompatGregtechAddons.Compatibility.hasEnergyHatch(multiblock2));

        ApiModelNode highTierMultiblock = ApiModelNode.create("Large Brewing Vat", 300.0, 8000.0, ApiModelTypes.Voltage.IV);
        highTierMultiblock.setMultiblock(true);
        highTierMultiblock.setMachineIcon(ResourceLocation.tryParse("gtceu:large_brewing_vat"));

        ClientGuiActions.Provisioning.provision(highTierMultiblock, page);
        Assertions.assertTrue(CompatGregtechAddons.Compatibility.hasEnergyHatch(highTierMultiblock));
        Assertions.assertEquals(ApiModelTypes.Voltage.IV, highTierMultiblock.getTargetTier());
    }

    @Test
    @DisplayName("ApiHistoryCommands.ChangeTiers applies target voltage atomically and supports Undo/Redo")
    void testBatchChangeTierCommandAndUndoRedo() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode singleLv = ApiModelNode.create("Chemical Reactor", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        singleLv.setMachineIcon(ResourceLocation.tryParse("gtceu:lv_chemical_reactor"));
        graph.addNode(singleLv);

        ApiModelNode multiLv = ApiModelNode.create("Large Brewing Vat", 300.0, 30.0, ApiModelTypes.Voltage.LV);
        multiLv.setMultiblock(true);
        multiLv.setMachineIcon(ResourceLocation.tryParse("gtceu:large_brewing_vat"));
        CompatGregtechAddons.EnergyHatch lvHatch = new CompatGregtechAddons.EnergyHatch(
                "gtceu:lv_energy_input_hatch", "LV Energy Hatch", "",
                ResourceLocation.tryParse("gtceu:lv_energy_input_hatch"), ApiModelTypes.Voltage.LV, 2, false, false, false
        );
        CompatGregtechAddons.Lifecycle.onAddonInstalled(multiLv, lvHatch);
        graph.addNode(multiLv);

        ApiModelNode multi4A = ApiModelNode.create("Large Brewing Vat", 300.0, 30.0, ApiModelTypes.Voltage.LV);
        multi4A.setMultiblock(true);
        multi4A.setMachineIcon(ResourceLocation.tryParse("gtceu:large_brewing_vat"));
        CompatGregtechAddons.EnergyHatch hatch4A = new CompatGregtechAddons.EnergyHatch(
                "gtceu:lv_energy_input_hatch_4a", "4A Energy Hatch", "",
                ResourceLocation.tryParse("gtceu:lv_energy_input_hatch_4a"), ApiModelTypes.Voltage.LV, 4, false, false, false
        );
        CompatGregtechAddons.Lifecycle.onAddonInstalled(multi4A, hatch4A);
        graph.addNode(multi4A);

        ApiModelNode multiLaser = ApiModelNode.create("Large Brewing Vat", 300.0, 30.0, ApiModelTypes.Voltage.LV);
        multiLaser.setMultiblock(true);
        multiLaser.setMachineIcon(ResourceLocation.tryParse("gtceu:large_brewing_vat"));
        CompatGregtechAddons.EnergyHatch laserHatch = new CompatGregtechAddons.EnergyHatch(
                "gtceu:laser_target_hatch", "Laser Hatch", "",
                ResourceLocation.tryParse("gtceu:laser_target_hatch"), ApiModelTypes.Voltage.EV, 2, true, false, false
        );
        CompatGregtechAddons.Lifecycle.onAddonInstalled(multiLaser, laserHatch);
        graph.addNode(multiLaser);

        ApiModelNode heatNode = ApiModelNode.create("Steam Boiler", 100.0, 0.0, null);
        heatNode.setEnergyType(ApiModelTypes.Energy.HEAT_OR_SELF);
        graph.addNode(heatNode);

        int applicableCount = ClientGuiActions.countBatchApplicableNodes(graph, ApiModelTypes.Voltage.EV);
        Assertions.assertEquals(2, applicableCount);

        List<ApiHistoryCommands.ChangeTiers.NodeTierSnapshot> prevSnapshots = new ArrayList<>();
        List<ApiHistoryCommands.ChangeTiers.NodeTierSnapshot> newSnapshots = new ArrayList<>();

        prevSnapshots.add(ApiHistoryCommands.ChangeTiers.NodeTierSnapshot.of(singleLv));
        singleLv.setTargetTier(ApiModelTypes.Voltage.EV);
        singleLv.setMachineIcon(ResourceLocation.tryParse("gtceu:ev_chemical_reactor"));
        newSnapshots.add(ApiHistoryCommands.ChangeTiers.NodeTierSnapshot.of(singleLv));

        prevSnapshots.add(ApiHistoryCommands.ChangeTiers.NodeTierSnapshot.of(multiLv));
        multiLv.getAddons().removeIf(a -> a.getCategory() == ApiCatalogAddon.Category.ENERGY_HATCH);
        CompatGregtechAddons.EnergyHatch evHatch = new CompatGregtechAddons.EnergyHatch(
                "gtceu:ev_energy_input_hatch", "EV Energy Hatch", "",
                ResourceLocation.tryParse("gtceu:ev_energy_input_hatch"), ApiModelTypes.Voltage.EV, 2, false, false, false
        );
        CompatGregtechAddons.Lifecycle.onAddonInstalled(multiLv, evHatch);
        newSnapshots.add(ApiHistoryCommands.ChangeTiers.NodeTierSnapshot.of(multiLv));

        ApiHistoryCommands.ChangeTiers cmd = new ApiHistoryCommands.ChangeTiers(prevSnapshots, newSnapshots, ApiModelTypes.Voltage.EV);

        Assertions.assertEquals(ApiModelTypes.Voltage.EV, singleLv.getTargetTier());
        Assertions.assertEquals(ApiModelTypes.Voltage.EV, multiLv.getTargetTier());
        Assertions.assertEquals(4, ((CompatGregtechAddons.EnergyHatch) multi4A.getAddons().get(0)).getAmperage());
        Assertions.assertTrue(((CompatGregtechAddons.EnergyHatch) multiLaser.getAddons().get(0)).isLaser());

        cmd.undo(graph);
        Assertions.assertEquals(ApiModelTypes.Voltage.LV, singleLv.getTargetTier());
        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:lv_chemical_reactor"), singleLv.getMachineIcon());
        Assertions.assertEquals(ApiModelTypes.Voltage.LV, multiLv.getTargetTier());

        cmd.redo(graph);
        Assertions.assertEquals(ApiModelTypes.Voltage.EV, singleLv.getTargetTier());
        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:ev_chemical_reactor"), singleLv.getMachineIcon());
        Assertions.assertEquals(ApiModelTypes.Voltage.EV, multiLv.getTargetTier());
    }

    @Test
    @DisplayName("Batch applicability accurately filters special hatches, non-electric nodes, and already-matching tiers")
    void testBatchApplicabilityEdgeCases() {
        ApiModelGraph graph = new ApiModelGraph();

        // 1. Multiblock without energy hatch -> applicable
        ApiModelNode mbWithoutHatch = ApiModelNode.create("Large Brewing Vat", 300.0, 30.0, ApiModelTypes.Voltage.LV);
        mbWithoutHatch.setMultiblock(true);
        mbWithoutHatch.setMachineIcon(ResourceLocation.tryParse("gtceu:large_brewing_vat"));
        graph.addNode(mbWithoutHatch);

        // 2. Multiblock with 16A hatch -> special, excluded
        ApiModelNode mb16A = ApiModelNode.create("Large Brewing Vat", 300.0, 30.0, ApiModelTypes.Voltage.LV);
        mb16A.setMultiblock(true);
        mb16A.setMachineIcon(ResourceLocation.tryParse("gtceu:large_brewing_vat"));
        CompatGregtechAddons.EnergyHatch hatch16A = new CompatGregtechAddons.EnergyHatch(
                "gtceu:lv_energy_input_hatch_16a", "16A Hatch", "",
                ResourceLocation.tryParse("gtceu:lv_energy_input_hatch_16a"), ApiModelTypes.Voltage.LV, 16, false, false, false
        );
        CompatGregtechAddons.Lifecycle.onAddonInstalled(mb16A, hatch16A);
        graph.addNode(mb16A);

        // 3. Multiblock with substation hatch -> special, excluded
        ApiModelNode mbSub = ApiModelNode.create("Large Brewing Vat", 300.0, 30.0, ApiModelTypes.Voltage.LV);
        mbSub.setMultiblock(true);
        mbSub.setMachineIcon(ResourceLocation.tryParse("gtceu:large_brewing_vat"));
        CompatGregtechAddons.EnergyHatch subHatch = new CompatGregtechAddons.EnergyHatch(
                "gtceu:substation_hatch", "Substation Hatch", "",
                ResourceLocation.tryParse("gtceu:substation_hatch"), ApiModelTypes.Voltage.EV, 64, false, true, false
        );
        CompatGregtechAddons.Lifecycle.onAddonInstalled(mbSub, subHatch);
        graph.addNode(mbSub);

        // 4. Singleblock already at target tier -> excluded
        ApiModelNode sbAlreadyEv = ApiModelNode.create("Chemical Reactor", 100.0, 30.0, ApiModelTypes.Voltage.EV);
        sbAlreadyEv.setMachineIcon(ResourceLocation.tryParse("gtceu:ev_chemical_reactor"));
        graph.addNode(sbAlreadyEv);

        // 5. Singleblock at LV -> applicable
        ApiModelNode sbLv = ApiModelNode.create("Chemical Reactor", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        sbLv.setMachineIcon(ResourceLocation.tryParse("gtceu:lv_chemical_reactor"));
        graph.addNode(sbLv);

        // 6. Kinetic machine -> excluded
        ApiModelNode rotNode = ApiModelNode.create("Mechanical Press", 20.0, 0.0, null);
        rotNode.setEnergyType(ApiModelTypes.Energy.KINETIC_SU);
        graph.addNode(rotNode);

        // Only mbWithoutHatch and sbLv are applicable to EV
        int count = ClientGuiActions.countBatchApplicableNodes(graph, ApiModelTypes.Voltage.EV);
        Assertions.assertEquals(2, count);
    }

    @Test
    @DisplayName("Workstation minimum tier sanitization prevents phantom applicability for machines that cannot downgrade")
    void testBatchApplicabilityWithSanitizedWorkstationTier() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode cleanroom = ApiModelNode.create("Cleanroom", 100.0, 30.0, null);
        cleanroom.setAvailableWorkstations(List.of(
                ResourceLocation.tryParse("gtceu:hv_cleanroom"),
                ResourceLocation.tryParse("gtceu:ev_cleanroom")
        ));
        cleanroom.setTargetTier(ApiModelTypes.Voltage.HV);
        cleanroom.setMachineIcon(ResourceLocation.tryParse("gtceu:hv_cleanroom"));
        graph.addNode(cleanroom);

        // Page target is LV, but cleanroom cannot be downgraded below HV
        int count = ClientGuiActions.countBatchApplicableNodes(graph, ApiModelTypes.Voltage.LV);
        Assertions.assertEquals(0, count);

        // Provisioning on an LV page must respect the HV minimum workstation tier
        ApiStoragePages.Page lvPage = new ApiStoragePages.Page("lv_page", "LV Page", new ApiModelGraph());
        lvPage.setDefaultVoltageTier(ApiModelTypes.Voltage.LV);

        ApiModelNode newCleanroom = ApiModelNode.create("Cleanroom", 100.0, 30.0, null);
        newCleanroom.setAvailableWorkstations(List.of(
                ResourceLocation.tryParse("gtceu:hv_cleanroom"),
                ResourceLocation.tryParse("gtceu:ev_cleanroom")
        ));
        ClientGuiActions.Provisioning.provision(newCleanroom, lvPage);
        Assertions.assertEquals(ApiModelTypes.Voltage.HV, newCleanroom.getTargetTier());
        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:hv_cleanroom"), newCleanroom.getMachineIcon());
    }
}
