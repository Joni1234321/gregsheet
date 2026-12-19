package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

public class CoilGatingRegressionTest {

    @BeforeAll
    public static void setup() {
        CompatGregtech.Badges.registerAll();
    }

    @Test
    @DisplayName("Non-coil machine in a coil-capable category must not display coil badge on card or return coil temperature")
    public void testNonCoilMachineInCoilCategoryDoesNotExposeCoilBadgeOnCard() {
        ResourceLocation categoryId = ResourceLocation.tryParse("gtceu:void_drilling");
        ResourceLocation coilMachineId = ResourceLocation.tryParse("gtceu:void_excavator");
        ResourceLocation nonCoilMachineId = ResourceLocation.tryParse("gtceu:void_extractor");

        ApiCatalogMultiblocks.registerCoilMultiblock(coilMachineId, categoryId);
        ApiCatalogMultiblocks.registerMultiblock(nonCoilMachineId);

        Assertions.assertTrue(ApiCatalogMultiblocks.isCoilRecipeCategory(categoryId));
        Assertions.assertTrue(ApiCatalogMultiblocks.isCoilMultiblock(coilMachineId));
        Assertions.assertFalse(ApiCatalogMultiblocks.isCoilMultiblock(nonCoilMachineId));

        ApiModelNode extractorNode = new ApiModelNode("test_extractor", "Void Extractor", 100, 100, ApiModelTypes.Voltage.LV);
        extractorNode.setMultiblock(true);
        extractorNode.setRecipeCategoryId(categoryId);
        extractorNode.setMachineIcon(nonCoilMachineId);
        extractorNode.setRecipeTemperature(0);

        List<ApiModelProps.Badge> badges = ApiModelProps.Badges.getBadgesForNode(extractorNode);
        boolean hasCoilBadge = badges.stream().anyMatch(b -> b.text().startsWith("♨"));
        Assertions.assertFalse(hasCoilBadge, "Card must not display ♨ coil badge when the current machine icon does not support coils");

        int installedTemp = CompatGregtechHardware.Coils.getInstalledCoilTemperature(extractorNode);
        Assertions.assertEquals(0, installedTemp, "Non-coil machine must return 0 installed coil temperature");

        List<ApiCatalogAddon.Category> categories = ApiCatalogCapabilities.Capability.DEFAULT.getActiveCategoriesForNode(extractorNode);
        Assertions.assertFalse(categories.contains(ApiCatalogAddon.Category.COIL), "Parts dialog must not contain COIL tab for non-coil machine");
    }

    @Test
    @DisplayName("Coil-capable machine in a coil category correctly exposes coil badge on card and in dialog")
    public void testCoilMachineInCoilCategoryCorrectlyExposesCoilBadgeOnCard() {
        ResourceLocation categoryId = ResourceLocation.tryParse("gtceu:void_drilling_coil");
        ResourceLocation coilMachineId = ResourceLocation.tryParse("gtceu:void_excavator_real");

        ApiCatalogMultiblocks.registerCoilMultiblock(coilMachineId, categoryId);

        ApiModelNode excavatorNode = new ApiModelNode("test_excavator", "Void Excavator", 100, 100, ApiModelTypes.Voltage.EV);
        excavatorNode.setMultiblock(true);
        excavatorNode.setRecipeCategoryId(categoryId);
        excavatorNode.setMachineIcon(coilMachineId);
        excavatorNode.setRecipeTemperature(0);

        int installedTemp = CompatGregtechHardware.Coils.getInstalledCoilTemperature(excavatorNode);
        Assertions.assertTrue(installedTemp > 0, "Coil machine must have positive default coil temperature");

        List<ApiModelProps.Badge> badges = ApiModelProps.Badges.getBadgesForNode(excavatorNode);
        boolean hasCoilBadge = badges.stream().anyMatch(b -> b.text().startsWith("♨"));
        Assertions.assertTrue(hasCoilBadge, "Card must display ♨ coil badge when machine supports coils");
    }

    @Test
    @DisplayName("Fixed structural coil casing machine must not be registered as coil multiblock")
    public void testFixedStructuralCoilMachineGating() {
        ResourceLocation fixedMachineId = ResourceLocation.tryParse("start:heat_chamber");
        ApiCatalogParts.StructureDef def = new ApiCatalogParts.StructureDef(
                fixedMachineId,
                "Heat Chamber",
                List.of(
                        new ApiCatalogParts.StructurePart(fixedMachineId, "Heat Chamber", 1, ApiCatalogParts.Category.CONTROLLER),
                        new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:cupronickel_coil_block"), "Cupronickel Coil Block", 16, ApiCatalogParts.Category.CASING)
                ),
                0, 1, 1, 1, 0, 0, 1
        );
        ApiCatalogParts.Structures.registerManualStructure(def);

        Assertions.assertFalse(ApiCatalogMultiblocks.isCoilMultiblock(fixedMachineId));

        ApiModelNode node = new ApiModelNode("test_heat", "Heat Chamber", 100, 100, ApiModelTypes.Voltage.ZPM);
        node.setMultiblock(true);
        node.setMachineIcon(fixedMachineId);

        List<ApiModelProps.Badge> badges = ApiModelProps.Badges.getBadgesForNode(node);
        boolean hasCoilBadge = badges.stream().anyMatch(b -> b.text().startsWith("♨"));
        Assertions.assertFalse(hasCoilBadge);
        Assertions.assertEquals(0, CompatGregtechHardware.Coils.getInstalledCoilTemperature(node));
    }
}
