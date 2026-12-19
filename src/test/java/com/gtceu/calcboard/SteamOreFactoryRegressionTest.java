package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class SteamOreFactoryRegressionTest {

    private static final CompatGregtech ADAPTER = new CompatGregtech();
    private static final ResourceLocation STEAM_ORE_FACTORY = ResourceLocation.tryParse("gtceu:steam_ore_factory");
    private static final ResourceLocation BRONZE_STEAM_ORE_FACTORY = ResourceLocation.tryParse("gtceu:bronze_steam_ore_factory");
    private static final ResourceLocation STEEL_STEAM_ORE_FACTORY = ResourceLocation.tryParse("gtceu:steel_steam_ore_factory");

    @Test
    @DisplayName("Steam Ore Factory variants are correctly recognized as steam multiblocks with parallel 6")
    public void testSteamOreFactoryRecognition() {
        assertTrue(ApiCatalogMultiblocks.isSteamMultiblock(STEAM_ORE_FACTORY));
        assertTrue(ApiCatalogMultiblocks.isSteamMultiblock(BRONZE_STEAM_ORE_FACTORY));
        assertTrue(ApiCatalogMultiblocks.isSteamMultiblock(STEEL_STEAM_ORE_FACTORY));

        assertEquals(6, ApiCatalogMultiblocks.getDefaultParallel(STEAM_ORE_FACTORY));
        assertEquals(6, ApiCatalogMultiblocks.getDefaultParallel(BRONZE_STEAM_ORE_FACTORY));
        assertEquals(6, ApiCatalogMultiblocks.getDefaultParallel(STEEL_STEAM_ORE_FACTORY));
    }

    @Test
    @DisplayName("Steam Ore Factory retains steam mode and requires no energy hatch when multiblock is toggled")
    public void testSteamOreFactoryModeAndEnergyHatch() {
        ApiModelNode node = ApiModelNode.create("Steam Ore Processing", 100.0, 16.0, ApiModelTypes.Voltage.ULV);
        node.setMachineIcon(STEAM_ORE_FACTORY);
        node.setEnergyType(ApiModelTypes.Energy.ELECTRIC_EU);
        node.setMultiblock(true);

        assertTrue(ApiCatalogMultiblocks.isSteamMultiblock(node));
        assertEquals(ApiModelTypes.SteamMode.HIGH_PRESSURE, node.getSteamMode());
        assertEquals(6, node.getParallel());
        assertFalse(CompatGregtechAddons.Compatibility.requiresEnergyHatch(node));
    }

    @Test
    @DisplayName("Steam Ore Factory isolates steam hatches and rejects electrical addons")
    public void testSteamOreFactoryAddonIsolation() {
        ApiModelNode node = ApiModelNode.create("Steam Ore Processing", 100.0, 16.0, ApiModelTypes.Voltage.ULV);
        node.setMachineIcon(STEAM_ORE_FACTORY);
        node.setMultiblock(true);

        List<ApiCatalogAddon.Category> categories = ADAPTER.getApplicableAddonCategories(node);
        assertTrue(categories.contains(ApiCatalogAddon.Category.HATCH_BUS));
        assertTrue(categories.contains(ApiCatalogAddon.Category.CUSTOM));
        assertFalse(categories.contains(ApiCatalogAddon.Category.ENERGY_HATCH));
        assertFalse(categories.contains(ApiCatalogAddon.Category.PARALLEL));
        assertFalse(categories.contains(ApiCatalogAddon.Category.MAINTENANCE));
        assertFalse(categories.contains(ApiCatalogAddon.Category.COIL));

        List<ApiCatalogAddon> allHatches = new ArrayList<>();
        CompatGregtechHatches.Hatches.discoverGTCEuHatches(allHatches);

        CompatGregtechAddons.Hatch steamInHatch = (CompatGregtechAddons.Hatch) allHatches.stream()
                .filter(h -> h.getId().contains("steam_input_hatch") || h.getId().contains("steam_hatch"))
                .findFirst().orElseThrow();
        CompatGregtechAddons.Hatch steamInBus = (CompatGregtechAddons.Hatch) allHatches.stream()
                .filter(h -> h.getId().contains("steam_input_bus"))
                .findFirst().orElseThrow();
        CompatGregtechAddons.Hatch lvInBus = (CompatGregtechAddons.Hatch) allHatches.stream()
                .filter(h -> h.getId().equals("gtceu:lv_input_bus"))
                .findFirst().orElseThrow();

        CompatGregtechAddons.EnergyHatch lvEnergyHatch = new CompatGregtechAddons.EnergyHatch("gtceu:lv_energy_input_hatch", "LV Energy Hatch", "",
                ResourceLocation.tryParse("gtceu:lv_energy_input_hatch"), ApiModelTypes.Voltage.LV, 2, false, false, false);
        ApiCatalogAddon maintHatch = new ApiCatalogAddon("gtceu:maintenance_hatch", "Maintenance Hatch", ApiCatalogAddon.Category.MAINTENANCE, "",
                ResourceLocation.tryParse("gtceu:maintenance_hatch"));
        CompatGregtechAddons.ParallelHatch parallelHatch = new CompatGregtechAddons.ParallelHatch("gtceu:parallel_hatch", "Parallel Hatch", "",
                ResourceLocation.tryParse("gtceu:parallel_hatch"), 4, false);

        assertTrue(ADAPTER.isAddonCompatible(node, steamInHatch));
        assertTrue(ADAPTER.isAddonCompatible(node, steamInBus));
        assertFalse(ADAPTER.isAddonCompatible(node, lvInBus));
        assertFalse(ADAPTER.isAddonCompatible(node, lvEnergyHatch));
        assertFalse(ADAPTER.isAddonCompatible(node, maintHatch));
        assertFalse(ADAPTER.isAddonCompatible(node, parallelHatch));
    }
}
