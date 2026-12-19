package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

public class SteamMachineBOMRegressionTest {

    private static final ResourceLocation LV_ENERGY_HATCH = ResourceLocation.tryParse("gtceu:lv_energy_input_hatch");
    private static final ResourceLocation STEAM_INPUT_HATCH = ResourceLocation.tryParse("gtceu:steam_input_hatch");

    @BeforeEach
    public void setUp() {
        ApiCatalogMultiblocks.reinitialize();
        TestMultiblockFixtures.initTestEnvironmentDefaults();
    }

    @Test
    @DisplayName("Steam Kiln must require Steam Input Hatch and never require LV Energy Hatch in BOM")
    public void testSteamKilnBOMRequiresSteamHatchNotEnergyHatch() {
        ApiModelNode node = ApiModelNode.create("Steam Kiln (철 주괴)", 100.0, 16.0, ApiModelTypes.Voltage.ULV);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:steam_kiln"));
        node.setMultiblock(true);
        node.setSteamMode(ApiModelTypes.SteamMode.HIGH_PRESSURE);
        node.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1.0));

        ApiCatalogParts.Summary summary = ApiCatalogParts.calculateBOM(List.of(node), false);

        boolean hasEnergyHatch = summary.aggregatedItems().stream()
                .anyMatch(e -> e.itemId().equals(LV_ENERGY_HATCH));
        Assertions.assertFalse(hasEnergyHatch, "Steam Kiln must not require LV Energy Hatch in BOM!");

        boolean hasSteamHatch = summary.aggregatedItems().stream()
                .anyMatch(e -> e.itemId().equals(STEAM_INPUT_HATCH));
        Assertions.assertTrue(hasSteamHatch, "Steam Kiln must require Steam Input Hatch in BOM!");
    }

    @Test
    @DisplayName("Steam Ore Processing must require Steam Input Hatch and never require LV Energy Hatch in BOM")
    public void testSteamOreProcessingBOMRequiresSteamHatchNotEnergyHatch() {
        ApiModelNode node = ApiModelNode.create("Steam Ore Processing (분쇄된 자철석 광석)", 100.0, 16.0, ApiModelTypes.Voltage.ULV);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:steam_ore_factory"));
        node.setMultiblock(true);
        node.setSteamMode(ApiModelTypes.SteamMode.HIGH_PRESSURE);

        ApiCatalogParts.Summary summary = ApiCatalogParts.calculateBOM(List.of(node), false);

        boolean hasEnergyHatch = summary.aggregatedItems().stream()
                .anyMatch(e -> e.itemId().equals(LV_ENERGY_HATCH));
        Assertions.assertFalse(hasEnergyHatch, "Steam Ore Processing must not require LV Energy Hatch in BOM!");

        boolean hasSteamHatch = summary.aggregatedItems().stream()
                .anyMatch(e -> e.itemId().equals(STEAM_INPUT_HATCH));
        Assertions.assertTrue(hasSteamHatch, "Steam Ore Processing must require Steam Input Hatch in BOM!");
    }

    @Test
    @DisplayName("Custom Steam multiblock (e.g. Greenhouse/Sieve) without catalog structure must require Steam Input Hatch")
    public void testCustomSteamMultiblockFallbackRequiresSteamHatch() {
        ApiModelNode node = ApiModelNode.create("온실 (물)", 100.0, 16.0, ApiModelTypes.Voltage.ULV);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:greenhouse"));
        node.setMultiblock(true);
        node.setSteamMode(ApiModelTypes.SteamMode.HIGH_PRESSURE);

        ApiCatalogParts.Summary summary = ApiCatalogParts.calculateBOM(List.of(node), false);

        boolean hasEnergyHatch = summary.aggregatedItems().stream()
                .anyMatch(e -> e.itemId().equals(LV_ENERGY_HATCH));
        Assertions.assertFalse(hasEnergyHatch, "Custom Steam multiblock must not require LV Energy Hatch in BOM!");

        boolean hasSteamHatch = summary.aggregatedItems().stream()
                .anyMatch(e -> e.itemId().equals(STEAM_INPUT_HATCH));
        Assertions.assertTrue(hasSteamHatch, "Custom Steam multiblock must require Steam Input Hatch in BOM!");
    }

    @Test
    @DisplayName("Dual-energy multiblock running in steam mode replaces energy hatch with Steam Input Hatch")
    public void testDualEnergyMultiblockInSteamModeReplacesEnergyHatchWithSteamHatch() {
        ResourceLocation multiId = ResourceLocation.tryParse("gtceu:dual_power_sieve");
        List<ApiCatalogParts.StructurePart> parts = List.of(
                new ApiCatalogParts.StructurePart(multiId, "Dual Power Sieve", 1, ApiCatalogParts.Category.CONTROLLER),
                new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:bronze_brick_casing"), "Bronze Brick Casing", 14, ApiCatalogParts.Category.CASING),
                new ApiCatalogParts.StructurePart(LV_ENERGY_HATCH, "LV Energy Input Hatch", 1, ApiCatalogParts.Category.HATCH_BUS)
        );
        ApiCatalogParts.Structures.registerManualStructure(new ApiCatalogParts.StructureDef(
                multiId, "Dual Power Sieve", parts, 0, 1, 0, 0, 0, 0, 0
        ));

        ApiModelNode node = ApiModelNode.create("Mechanical Sieve (자갈)", 100.0, 16.0, ApiModelTypes.Voltage.ULV);
        node.setMachineIcon(multiId);
        node.setMultiblock(true);
        node.setSteamMode(ApiModelTypes.SteamMode.HIGH_PRESSURE);

        ApiCatalogParts.Summary summary = ApiCatalogParts.calculateBOM(List.of(node), false);

        boolean hasEnergyHatch = summary.aggregatedItems().stream()
                .anyMatch(e -> e.itemId().equals(LV_ENERGY_HATCH));
        Assertions.assertFalse(hasEnergyHatch, "Dual Power Sieve running in Steam mode must not require LV Energy Hatch!");

        boolean hasSteamHatch = summary.aggregatedItems().stream()
                .anyMatch(e -> e.itemId().equals(STEAM_INPUT_HATCH));
        Assertions.assertTrue(hasSteamHatch, "Dual Power Sieve running in Steam mode must require Steam Input Hatch!");
    }
}
