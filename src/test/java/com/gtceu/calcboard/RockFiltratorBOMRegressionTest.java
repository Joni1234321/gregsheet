package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

public class RockFiltratorBOMRegressionTest {

    private static final ResourceLocation RF_ID = ResourceLocation.tryParse("gtceu:rock_filtrator");
    private static final ResourceLocation SOLID_CASING = ResourceLocation.tryParse("gtceu:solid_machine_casing");
    private static final ResourceLocation MV_BUS = ResourceLocation.tryParse("gtceu:mv_output_bus");
    private static final ResourceLocation LV_BUS = ResourceLocation.tryParse("gtceu:lv_output_bus");

    @AfterEach
    void tearDown() {
        TestGTEnvironment.tearDownEnvironment();
    }

    @BeforeEach
    void setUp() {
        TestGTEnvironment.setupFullEnvironment();

        List<ApiCatalogParts.StructurePart> parts = List.of(
                new ApiCatalogParts.StructurePart(RF_ID, "Rock Filtrator", 1, ApiCatalogParts.Category.CONTROLLER),
                new ApiCatalogParts.StructurePart(SOLID_CASING, "Solid Machine Casing", 12, ApiCatalogParts.Category.CASING),
                new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:tempered_glass"), "Tempered Glass", 8, ApiCatalogParts.Category.CASING),
                new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:steel_firebox_casing"), "Steel Firebox Casing", 7, ApiCatalogParts.Category.CASING),
                new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:cupronickel_coil_block"), "Cupronickel Coil", 1, ApiCatalogParts.Category.COIL),
                new ApiCatalogParts.StructurePart(LV_BUS, "LV Output Bus", 2, ApiCatalogParts.Category.HATCH_BUS),
                new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:lv_energy_input_hatch"), "LV Energy Hatch", 1, ApiCatalogParts.Category.HATCH_BUS),
                new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:lv_input_bus"), "LV Input Bus", 1, ApiCatalogParts.Category.HATCH_BUS),
                new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:lv_input_hatch"), "LV Input Hatch", 1, ApiCatalogParts.Category.HATCH_BUS)
        );

        ApiCatalogParts.StructureDef rfDef = new ApiCatalogParts.StructureDef(
                RF_ID,
                "Rock Filtrator",
                parts,
                1, 1, 1, 2, 1, 0, 0,
                java.util.Set.of("INPUT_ENERGY", "IMPORT_ITEMS", "EXPORT_ITEMS", "IMPORT_FLUIDS"),
                java.util.Set.of(SOLID_CASING)
        );
        com.gtceu.calcboard.ApiCatalogParts.Structures.registerManualStructure(rfDef);
    }

    @Test
    @DisplayName("Rock Filtrator producing 6 items at MV tier should require only 1 MV Output Bus (9 slots) and restore 1 Casing")
    void testRockFiltratorMVRequiresSingleOutputBus() {
        ApiModelNode node = ApiModelNode.create("Rock Filtrator (Sand)", 48.0, 60.0, ApiModelTypes.Voltage.MV);
        node.setMultiblock(true);
        node.setMachineIcon(RF_ID);
        node.setEnergyType(ApiModelTypes.Energy.ELECTRIC_EU);
        node.setTargetTier(ApiModelTypes.Voltage.MV);

        node.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:sand"), "Sand", 1.0));
        node.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1000.0));

        for (int i = 0; i < 6; i++) {
            node.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:gem_" + i), "Gem " + i, 1.0));
        }

        ApiCatalogParts.Summary summary = ApiCatalogParts.calculateBOM(List.of(node), false);

        ApiCatalogParts.Summary.BOMItemEntry busEntry = summary.aggregatedItems().stream()
                .filter(e -> e.itemId().equals(MV_BUS))
                .findFirst().orElse(null);
        Assertions.assertNotNull(busEntry, "MV Output Bus must be present in BOM");
        Assertions.assertEquals(1, busEntry.totalAmount(), "6 items fit in 1 MV Output Bus (9 slots)");

        ApiCatalogParts.Summary.BOMItemEntry casingEntry = summary.aggregatedItems().stream()
                .filter(e -> e.itemId().equals(SOLID_CASING))
                .findFirst().orElse(null);
        Assertions.assertNotNull(casingEntry, "Solid Machine Casing must be present in BOM");
        Assertions.assertEquals(13, casingEntry.totalAmount(), "1 reduced output bus should restore 1 casing (12 + 1 = 13)");

        int totalBlocks = summary.aggregatedItems().stream().mapToInt(ApiCatalogParts.Summary.BOMItemEntry::totalAmount).sum();
        Assertions.assertEquals(34, totalBlocks, "Total structure block count must be preserved");
    }

    @Test
    @DisplayName("Rock Filtrator producing 6 items at LV tier should require 2 LV Output Buses (4 slots each)")
    void testRockFiltratorLVRequiresTwoOutputBuses() {
        ApiModelNode node = ApiModelNode.create("Rock Filtrator (Sand LV)", 48.0, 30.0, ApiModelTypes.Voltage.LV);
        node.setMultiblock(true);
        node.setMachineIcon(RF_ID);
        node.setEnergyType(ApiModelTypes.Energy.ELECTRIC_EU);
        node.setTargetTier(ApiModelTypes.Voltage.LV);

        node.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:sand"), "Sand", 1.0));
        for (int i = 0; i < 6; i++) {
            node.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:gem_" + i), "Gem " + i, 1.0));
        }

        ApiCatalogParts.Summary summary = ApiCatalogParts.calculateBOM(List.of(node), false);

        ApiCatalogParts.Summary.BOMItemEntry busEntry = summary.aggregatedItems().stream()
                .filter(e -> e.itemId().equals(LV_BUS))
                .findFirst().orElse(null);
        Assertions.assertNotNull(busEntry);
        Assertions.assertEquals(2, busEntry.totalAmount(), "6 items require 2 LV Output Buses (4 slots each = 8 slots)");

        ApiCatalogParts.Summary.BOMItemEntry casingEntry = summary.aggregatedItems().stream()
                .filter(e -> e.itemId().equals(SOLID_CASING))
                .findFirst().orElse(null);
        Assertions.assertNotNull(casingEntry);
        Assertions.assertEquals(12, casingEntry.totalAmount(), "Casing count remains 12 when 2 buses are used");
    }
}
