package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class SteamKilnRegressionTest {

    private static final CompatGregtech ADAPTER = new CompatGregtech();
    private static final ResourceLocation STEAM_KILN_ID = ResourceLocation.tryParse("gtceu:steam_kiln");

    @Test
    @DisplayName("Steam Kiln is correctly recognized as steam multiblock with fixed parallel")
    public void testSteamKilnRecognition() {
        assertTrue(ApiCatalogMultiblocks.isSteamMultiblock(STEAM_KILN_ID));
        assertEquals(8, ApiCatalogMultiblocks.getDefaultParallel(STEAM_KILN_ID));
    }

    @Test
    @DisplayName("Steam Kiln requires no energy hatch and permits only steam hatches")
    public void testSteamKilnAddonIsolation() {
        ApiModelNode node = ApiModelNode.create("Brick Smelting", 100.0, 10.0, ApiModelTypes.Voltage.ULV);
        node.setMultiblock(true);
        node.setMachineIcon(STEAM_KILN_ID);
        node.setEnergyType(ApiModelTypes.Energy.ELECTRIC_EU);

        assertTrue(ApiCatalogMultiblocks.isSteamMultiblock(node));
        assertFalse(CompatGregtechAddons.Compatibility.requiresEnergyHatch(node));

        List<ApiCatalogAddon.Category> categories = ADAPTER.getApplicableAddonCategories(node);
        assertTrue(categories.contains(ApiCatalogAddon.Category.HATCH_BUS));
        assertTrue(categories.contains(ApiCatalogAddon.Category.CUSTOM));
        assertFalse(categories.contains(ApiCatalogAddon.Category.ENERGY_HATCH));
        assertFalse(categories.contains(ApiCatalogAddon.Category.PARALLEL));
        assertFalse(categories.contains(ApiCatalogAddon.Category.MAINTENANCE));
        assertFalse(categories.contains(ApiCatalogAddon.Category.COIL));
        assertFalse(categories.contains(ApiCatalogAddon.Category.THREADING));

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
