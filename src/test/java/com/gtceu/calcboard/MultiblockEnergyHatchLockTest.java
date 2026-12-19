package com.gtceu.calcboard;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.List;

@ExtendWith(TestMinecraftBootstrap.class)
public class MultiblockEnergyHatchLockTest {

    @Test
    @DisplayName("Electric multiblock without energy hatch must fail validation and report missing warning")
    void testMissingEnergyHatchOnElectricMultiblockFailsValidation() {
        ApiModelNode lbv = ApiModelNode.create("Large Brewing Vat", 300.0, 240.0, ApiModelTypes.Voltage.HV);
        lbv.setMultiblock(true);
        lbv.setMachineIcon(ResourceLocation.tryParse("gtceu:large_brewing_vat"));

        Assertions.assertTrue(CompatGregtechAddons.Compatibility.requiresEnergyHatch(lbv));
        Assertions.assertFalse(CompatGregtechAddons.Compatibility.hasEnergyHatch(lbv));

        List<Component> warnings = new ArrayList<>();
        boolean valid = CompatGregtechMachines.Validator.validateNode(lbv, null, warnings);

        Assertions.assertFalse(valid);
        Assertions.assertEquals(1, warnings.size());
        Component warning = warnings.get(0);
        Assertions.assertTrue(warning.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc
                && "gui.gtcalcboard.node_warning.energy_hatch_missing".equals(tc.getKey()));

        List<Component> nodeWarnings = lbv.getOperationalWarnings(null);
        Assertions.assertEquals(1, nodeWarnings.size());
        Assertions.assertTrue(nodeWarnings.get(0).getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc2
                && "gui.gtcalcboard.node_warning.energy_hatch_missing".equals(tc2.getKey()));
    }

    @Test
    @DisplayName("Equipping energy hatch on electric multiblock must pass validation and synchronize target tier")
    void testEquippedEnergyHatchPassesValidation() {
        ApiModelNode lbv = ApiModelNode.create("Large Brewing Vat", 300.0, 240.0, ApiModelTypes.Voltage.HV);
        lbv.setMultiblock(true);
        lbv.setMachineIcon(ResourceLocation.tryParse("gtceu:large_brewing_vat"));

        CompatGregtechAddons.EnergyHatch luvHatch = new CompatGregtechAddons.EnergyHatch(
                "gtceu:luv_energy_hatch", "LuV Energy Hatch", "",
                ResourceLocation.tryParse("gtceu:luv_energy_hatch"), ApiModelTypes.Voltage.LuV, 1, false, false, false);
        var adapter = ApiMods.getAdapterForNode(lbv);
        adapter.onAddonInstalled(lbv, luvHatch);

        Assertions.assertTrue(CompatGregtechAddons.Compatibility.hasEnergyHatch(lbv));
        Assertions.assertEquals(ApiModelTypes.Voltage.LuV, lbv.getTargetTier());

        List<Component> warnings = new ArrayList<>();
        boolean valid = CompatGregtechMachines.Validator.validateNode(lbv, null, warnings);

        Assertions.assertTrue(valid);
        Assertions.assertTrue(warnings.isEmpty());
        Assertions.assertTrue(lbv.getOperationalWarnings(null).isEmpty());
    }

    @Test
    @DisplayName("Target tier must be strictly locked to installed energy hatch and ignore scroll or setTargetTier")
    void testVoltageTierLockedWhenEnergyHatchEquipped() {
        ApiModelNode lbv = ApiModelNode.create("Large Brewing Vat", 300.0, 240.0, ApiModelTypes.Voltage.HV);
        lbv.setMultiblock(true);
        lbv.setMachineIcon(ResourceLocation.tryParse("gtceu:large_brewing_vat"));

        CompatGregtechAddons.EnergyHatch luvHatch = new CompatGregtechAddons.EnergyHatch(
                "gtceu:luv_energy_hatch", "LuV Energy Hatch", "",
                ResourceLocation.tryParse("gtceu:luv_energy_hatch"), ApiModelTypes.Voltage.LuV, 1, false, false, false);
        var adapter = ApiMods.getAdapterForNode(lbv);
        adapter.onAddonInstalled(lbv, luvHatch);

        Assertions.assertEquals(ApiModelTypes.Voltage.LuV, lbv.getTargetTier());

        // Attempting to set target tier to UV directly
        lbv.setTargetTier(ApiModelTypes.Voltage.UV);
        Assertions.assertEquals(ApiModelTypes.Voltage.LuV, lbv.getTargetTier());

        // Attempting to set target tier to MV directly
        lbv.setTargetTier(ApiModelTypes.Voltage.MV);
        Assertions.assertEquals(ApiModelTypes.Voltage.LuV, lbv.getTargetTier());

        // Scroll tier change must be rejected
        boolean scrollResult = ClientGuiNode.TierChange.changeTier(null, lbv, null, 1);
        Assertions.assertFalse(scrollResult);
        Assertions.assertEquals(ApiModelTypes.Voltage.LuV, lbv.getTargetTier());
    }

    @Test
    @DisplayName("Non-electric multiblock machines must not require energy hatches")
    void testNonElectricMultiblockDoesNotRequireEnergyHatch() {
        ApiModelNode boiler = ApiModelNode.create("Large Bronze Boiler", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        boiler.setMultiblock(true);
        boiler.setMachineIcon(ResourceLocation.tryParse("gtceu:bronze_large_boiler"));
        boiler.setEnergyType(ApiModelTypes.Energy.HEAT_OR_SELF);

        Assertions.assertFalse(CompatGregtechAddons.Compatibility.requiresEnergyHatch(boiler));

        List<Component> warnings = new ArrayList<>();
        boolean valid = CompatGregtechMachines.Validator.validateNode(boiler, null, warnings);

        Assertions.assertTrue(valid);
        Assertions.assertTrue(warnings.isEmpty());
    }

    @Test
    @DisplayName("Custom electric multiblock with omitted INPUT_ENERGY ability must still allow standard energy hatches")
    void testCustomKubeJsMultiblockEnergyHatchCompatibility() {
        ResourceLocation mdId = ResourceLocation.tryParse("gtceu:molten_destabiliser");
        com.gtceu.calcboard.ApiCatalogParts.StructureDef customDef = new com.gtceu.calcboard.ApiCatalogParts.StructureDef(
                mdId,
                "Molten Destabiliser",
                java.util.Collections.emptyList(),
                0,
                0,
                0,
                0,
                0,
                0,
                0,
                java.util.Set.of("PARALLEL_HATCH", "BATCH_MODE", "BLOCKS"),
                java.util.Collections.emptySet()
        );
        com.gtceu.calcboard.ApiCatalogParts.Structures.registerManualStructure(customDef);

        ApiModelNode mdNode = ApiModelNode.create("Molten Destabiliser", 100.0, 512.0, ApiModelTypes.Voltage.EV);
        mdNode.setMultiblock(true);
        mdNode.setMachineIcon(mdId);
        mdNode.setEnergyType(ApiModelTypes.Energy.ELECTRIC_EU);

        CompatGregtechAddons.EnergyHatch standardHatch = new CompatGregtechAddons.EnergyHatch(
                "gtceu:ev_energy_hatch", "EV Energy Hatch", "",
                ResourceLocation.tryParse("gtceu:ev_energy_hatch"), ApiModelTypes.Voltage.EV, 1, false, false, false);
        var adapter = ApiMods.getAdapterForNode(mdNode);

        Assertions.assertTrue(adapter.isAddonCompatible(mdNode, standardHatch));

        CompatGregtechAddons.EnergyHatch dreamLinkHatch = new CompatGregtechAddons.EnergyHatch(
                "start_core:uev_16a_dream_link_energy_hatch", "UEV 16A Dream-Link Energy Hatch", "",
                ResourceLocation.tryParse("start_core:uev_16a_dream_link_energy_hatch"), ApiModelTypes.Voltage.UEV, 16, false, false, false);
        Assertions.assertTrue(adapter.isAddonCompatible(mdNode, dreamLinkHatch));
    }

    @Test
    @DisplayName("Single energy hatch multiblock (e.g. Rock Filtrator) must enforce max 1 hatch and forbid tier skip overclock")
    void testSingleEnergyHatchMultiblockRejectsSecondHatch() {
        ResourceLocation rfId = ResourceLocation.tryParse("gtceu:rock_filtrator");
        com.gtceu.calcboard.ApiCatalogParts.StructureDef rfDef = new com.gtceu.calcboard.ApiCatalogParts.StructureDef(
                rfId,
                "Rock Filtrator",
                java.util.Collections.emptyList(),
                0,
                1,
                1,
                4,
                1,
                0,
                1,
                java.util.Set.of("INPUT_ENERGY", "IMPORT_ITEMS", "EXPORT_ITEMS", "IMPORT_FLUIDS", "MAINTENANCE"),
                java.util.Collections.emptySet()
        );
        com.gtceu.calcboard.ApiCatalogParts.Structures.registerManualStructure(rfDef);

        ApiModelNode rfNode = ApiModelNode.create("Rock Filtrator (Sand)", 48.0, 60.0, ApiModelTypes.Voltage.MV);
        rfNode.setMultiblock(true);
        rfNode.setMachineIcon(rfId);
        rfNode.setEnergyType(ApiModelTypes.Energy.ELECTRIC_EU);

        Assertions.assertEquals(1, com.gtceu.calcboard.CompatGregtechHatches.EnergyCalculator.getMaxAllowedEnergyHatches(rfNode));

        var adapter = ApiMods.getAdapterForNode(rfNode);

        CompatGregtechAddons.EnergyHatch mvHatch1 = new CompatGregtechAddons.EnergyHatch(
                "gtceu:mv_energy_hatch_1", "MV Energy Hatch", "",
                ResourceLocation.tryParse("gtceu:mv_energy_hatch"), ApiModelTypes.Voltage.MV, 2, false, false, false);
        adapter.onAddonInstalled(rfNode, mvHatch1);

        Assertions.assertEquals(1, rfNode.getAddons().size());
        Assertions.assertEquals(ApiModelTypes.Voltage.MV, rfNode.getTargetTier());

        CompatGregtechAddons.EnergyHatch mvHatch2 = new CompatGregtechAddons.EnergyHatch(
                "gtceu:mv_energy_hatch_2", "MV Energy Hatch", "",
                ResourceLocation.tryParse("gtceu:mv_energy_hatch"), ApiModelTypes.Voltage.MV, 2, false, false, false);
        adapter.onAddonInstalled(rfNode, mvHatch2);

        Assertions.assertEquals(1, rfNode.getAddons().size(), "Must not allow more than 1 energy hatch");
        Assertions.assertEquals(ApiModelTypes.Voltage.MV, rfNode.getTargetTier(), "Tier must not skip to HV");
    }
}

