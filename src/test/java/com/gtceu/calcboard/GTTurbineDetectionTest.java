package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class GTTurbineDetectionTest {

    @BeforeAll
    public static void setup() {
        ApiMods.init();
        com.gtceu.calcboard.ApiCatalogCapabilities.getInstance().reset();
        ApiCatalogMultiblocks.reinitialize();
        com.gtceu.calcboard.TestMultiblockFixtures.initTestEnvironmentDefaults();
    }

    @Test
    @DisplayName("Verify that EBF node with plasma recipe name is not classified as turbine")
    void testEbfNodeWithPlasmaInNameIsNotTurbine() {
        ResourceLocation ebfId = ResourceLocation.tryParse("gtceu:electric_blast_furnace");
        ApiModelNode node = ApiModelNode.create(ebfId, "Electric Blast Furnace (Abyssal Plasma Ingot)", 100.0, 1920.0, ApiModelTypes.Voltage.EV);
        node.setRecipeCategoryId(ebfId);
        node.setMultiblock(true);

        assertFalse(CompatGregtechTurbines.isTurbine(node), "EBF node with plasma in name must not be classified as a turbine");
        assertFalse(CompatGregtechTurbines.isLargeTurbine(node), "EBF node must not be classified as a large turbine");
        assertFalse(node.isTurbine(), "ApiModelNode.isTurbine() must return false for EBF");
        assertFalse(node.isLargeTurbine(), "ApiModelNode.isLargeTurbine() must return false for EBF");

        List<ApiCatalogAddon.Category> cats = ApiCatalogAddon.getRelevantCategories(node);
        assertFalse(cats.contains(ApiCatalogAddon.Category.ROTOR), "EBF must not have ROTOR addon category");
        assertTrue(cats.contains(ApiCatalogAddon.Category.COIL), "EBF must have COIL addon category");
        assertTrue(cats.contains(ApiCatalogAddon.Category.ENERGY_HATCH), "EBF must have ENERGY_HATCH addon category");
        assertTrue(cats.contains(ApiCatalogAddon.Category.MAINTENANCE), "EBF must have MAINTENANCE addon category");
        assertTrue(cats.contains(ApiCatalogAddon.Category.HATCH_BUS), "EBF must have HATCH_BUS addon category");
        assertFalse(cats.contains(ApiCatalogAddon.Category.PARALLEL), "Standard EBF must not have PARALLEL addon category");
    }

    @Test
    @DisplayName("Verify that EBF node with turbine recipe name is not classified as turbine")
    void testEbfNodeWithTurbineInNameIsNotTurbine() {
        ResourceLocation ebfId = ResourceLocation.tryParse("gtceu:electric_blast_furnace");
        ApiModelNode node = ApiModelNode.create(ebfId, "Electric Blast Furnace (Turbine Housing)", 100.0, 1920.0, ApiModelTypes.Voltage.EV);
        node.setRecipeCategoryId(ebfId);
        node.setMultiblock(true);

        assertFalse(CompatGregtechTurbines.isTurbine(node));
        assertFalse(CompatGregtechTurbines.isLargeTurbine(node));
        assertFalse(node.isTurbine());
        assertFalse(node.isLargeTurbine());

        List<ApiCatalogAddon.Category> cats = ApiCatalogAddon.getRelevantCategories(node);
        assertFalse(cats.contains(ApiCatalogAddon.Category.ROTOR));
        assertTrue(cats.contains(ApiCatalogAddon.Category.COIL));
    }

    @Test
    @DisplayName("Verify that actual Large Steam Turbine is correctly detected and has rotor category")
    void testActualLargeSteamTurbineIsDetected() {
        ResourceLocation turbineId = ResourceLocation.tryParse("gtceu:large_steam_turbine");
        ResourceLocation categoryId = ResourceLocation.tryParse("gtceu:steam_turbine");
        ApiModelNode node = ApiModelNode.create(turbineId, "Large Steam Turbine", 20.0, 1024.0, ApiModelTypes.Voltage.HV);
        node.setRecipeCategoryId(categoryId);
        node.setMultiblock(true);
        node.setGenerator(true);

        assertTrue(CompatGregtechTurbines.isTurbine(node), "Large Steam Turbine must be detected as turbine");
        assertTrue(CompatGregtechTurbines.isLargeTurbine(node), "Large Steam Turbine must be detected as large turbine");
        assertTrue(node.isTurbine());
        assertTrue(node.isLargeTurbine());

        List<ApiCatalogAddon.Category> cats = ApiCatalogAddon.getRelevantCategories(node);
        assertTrue(cats.contains(ApiCatalogAddon.Category.ROTOR), "Turbine must have ROTOR category");
        assertTrue(cats.contains(ApiCatalogAddon.Category.MAINTENANCE), "Turbine must have MAINTENANCE category");
        assertFalse(cats.contains(ApiCatalogAddon.Category.COIL), "Turbine must not have COIL category");
        assertFalse(cats.contains(ApiCatalogAddon.Category.ENERGY_HATCH), "Turbine must not have regular consumer ENERGY_HATCH category in applicable list");
    }

    @Test
    @DisplayName("Verify that actual Large Plasma Turbine is correctly detected")
    void testActualLargePlasmaTurbineIsDetected() {
        ResourceLocation turbineId = ResourceLocation.tryParse("gtceu:large_plasma_turbine");
        ResourceLocation categoryId = ResourceLocation.tryParse("gtceu:plasma_turbine");
        ApiModelNode node = ApiModelNode.create(turbineId, "Large Plasma Turbine", 20.0, 16384.0, ApiModelTypes.Voltage.IV);
        node.setRecipeCategoryId(categoryId);
        node.setMultiblock(true);
        node.setGenerator(true);

        assertTrue(CompatGregtechTurbines.isTurbine(node));
        assertTrue(CompatGregtechTurbines.isLargeTurbine(node));
        assertTrue(node.isTurbine());
        assertTrue(node.isLargeTurbine());

        List<ApiCatalogAddon.Category> cats = ApiCatalogAddon.getRelevantCategories(node);
        assertTrue(cats.contains(ApiCatalogAddon.Category.ROTOR));
        assertTrue(cats.contains(ApiCatalogAddon.Category.MULTIBLOCK_TRAIT));
    }

    @Test
    @DisplayName("Verify that EBF node with Beryllium and mixed workstations is not classified as turbine")
    void testEbfBerylliumWithTurbineInWorkstationsIsNotTurbine() {
        ResourceLocation ebfId = ResourceLocation.tryParse("gtceu:electric_blast_furnace");
        ResourceLocation turbineWs = ResourceLocation.tryParse("gtceu:large_gas_turbine");
        ApiModelNode node = ApiModelNode.create(ebfId, "Electric Blast Furnace (Beryllium Ingot)", 120.0, 1920.0, ApiModelTypes.Voltage.EV);
        node.setRecipeCategoryId(ebfId);
        node.setMultiblock(true);
        // Even if candidate workstations somehow contain a turbine
        node.getAvailableWorkstations().add(turbineWs);

        assertFalse(CompatGregtechTurbines.isTurbine(node), "EBF with turbine in candidate workstations must still not be classified as a turbine");
        assertFalse(CompatGregtechTurbines.isLargeTurbine(node));
        assertFalse(node.isTurbine());
        assertFalse(node.isLargeTurbine());

        List<ApiCatalogAddon.Category> cats = ApiCatalogAddon.getRelevantCategories(node);
        assertFalse(cats.contains(ApiCatalogAddon.Category.ROTOR));
        assertTrue(cats.contains(ApiCatalogAddon.Category.COIL));
        assertTrue(cats.contains(ApiCatalogAddon.Category.ENERGY_HATCH));
    }

    @Test
    @DisplayName("Verify that Catalytic Hellfire Energized Furnace (CHEF / ultimate_ebf) with rotor holder is not classified as turbine")
    void testChefIsNotTurbine() {
        ResourceLocation chefId = ResourceLocation.tryParse("gtceu:ultimate_ebf");
        ResourceLocation ebfCatId = ResourceLocation.tryParse("gtceu:electric_blast_furnace");
        ApiCatalogMultiblocks.registerCoilMultiblock(chefId, ebfCatId);

        ApiModelNode node = ApiModelNode.create(chefId, "Catalytic Hellfire Energized Furnace [CHEF]", 120.0, 1920.0, ApiModelTypes.Voltage.UIV);
        node.setRecipeCategoryId(ebfCatId);
        node.setMultiblock(true);

        assertFalse(CompatGregtechTurbines.isTurbine(node), "CHEF must not be classified as a turbine");
        assertFalse(CompatGregtechTurbines.isLargeTurbine(node));
        assertFalse(node.isTurbine());
        assertFalse(node.isLargeTurbine());

        List<ApiCatalogAddon.Category> cats = ApiCatalogAddon.getRelevantCategories(node);
        assertFalse(cats.contains(ApiCatalogAddon.Category.ROTOR), "CHEF must not have ROTOR category");
        assertTrue(cats.contains(ApiCatalogAddon.Category.COIL), "CHEF must have COIL category");
        assertTrue(cats.contains(ApiCatalogAddon.Category.ENERGY_HATCH), "CHEF must have ENERGY_HATCH category");
    }

    @Test
    @DisplayName("Verify that a non-turbine multiblock using rotor holder as building block is NOT classified as turbine")
    void testBuildingBlockUsingRotorHolderIsNotClassifiedAsTurbine() {
        ResourceLocation crackerId = ResourceLocation.tryParse("gtceu:cracker");
        ResourceLocation crackingCat = ResourceLocation.tryParse("gtceu:cracker");

        ApiModelNode node = ApiModelNode.create(crackerId, "Oil Cracking Unit", 1.0, 120.0, ApiModelTypes.Voltage.MV);
        node.setRecipeCategoryId(crackingCat);
        node.setMultiblock(true);
        node.setMachineIcon(crackerId);

        assertFalse(node.isTurbine(), "Cracker using rotor holder as casing must NOT be classified as a turbine");
        assertFalse(node.isLargeTurbine(), "Cracker must NOT be classified as large turbine");
        assertFalse(ApiCatalogMultiblocks.isTurbineMachine(crackerId));

        List<ApiCatalogAddon.Category> cats = ApiCatalogAddon.getRelevantCategories(node);
        assertFalse(cats.contains(ApiCatalogAddon.Category.ROTOR), "Cracker must NOT have ROTOR category");
    }

    @Test
    @DisplayName("Verify Large Gas Turbine with official GTCEu naming has ROTOR category")
    void testLargeGasTurbineDetectionAndRotorCategory() {
        ResourceLocation gasTurbineId = ResourceLocation.tryParse("gtceu:gas_large_turbine");
        ResourceLocation fuelCatId = ResourceLocation.tryParse("gtceu:gas_turbine_fuels");
        ApiCatalogMultiblocks.registerTurbine(gasTurbineId, fuelCatId, ApiModelTypes.Voltage.EV, 4096.0);

        ApiModelNode node = ApiModelNode.create(gasTurbineId, "Gas Turbine (Nitrobenzene)", 1.0, 4096.0, ApiModelTypes.Voltage.EV);
        node.setRecipeCategoryId(fuelCatId);
        node.setMultiblock(true);
        node.setMachineIcon(gasTurbineId);

        assertTrue(node.isTurbine(), "Gas turbine node must be recognized as turbine");
        assertTrue(node.isLargeTurbine(), "Gas turbine multiblock must be recognized as large turbine");

        List<ApiCatalogAddon.Category> cats = ApiCatalogAddon.getRelevantCategories(node);
        assertTrue(cats.contains(ApiCatalogAddon.Category.ROTOR), "Gas turbine must include ROTOR category");
        assertTrue(cats.contains(ApiCatalogAddon.Category.MAINTENANCE), "Gas turbine must include MAINTENANCE category");
    }

    @Test
    @DisplayName("Verify Large Steam Turbine with official GTCEu naming has ROTOR category")
    void testLargeSteamTurbineDetectionAndRotorCategory() {
        ResourceLocation steamTurbineId = ResourceLocation.tryParse("gtceu:steam_large_turbine");
        ResourceLocation steamCatId = ResourceLocation.tryParse("gtceu:steam_turbine_fuels");
        ApiCatalogMultiblocks.registerTurbine(steamTurbineId, steamCatId, ApiModelTypes.Voltage.HV, 1024.0);

        ApiModelNode node = ApiModelNode.create(steamTurbineId, "Large Steam Turbine", 1.0, 1024.0, ApiModelTypes.Voltage.HV);
        node.setRecipeCategoryId(steamCatId);
        node.setMultiblock(true);
        node.setMachineIcon(steamTurbineId);

        assertTrue(node.isTurbine(), "Steam turbine node must be recognized as turbine");
        assertTrue(node.isLargeTurbine(), "Steam turbine multiblock must be recognized as large turbine");

        List<ApiCatalogAddon.Category> cats = ApiCatalogAddon.getRelevantCategories(node);
        assertTrue(cats.contains(ApiCatalogAddon.Category.ROTOR), "Steam turbine must include ROTOR category");
    }

    @Test
    @DisplayName("Verify Large Plasma Turbine with official GTCEu naming has ROTOR category")
    void testLargePlasmaTurbineDetectionAndRotorCategory() {
        ResourceLocation plasmaTurbineId = ResourceLocation.tryParse("gtceu:plasma_large_turbine");
        ResourceLocation plasmaCatId = ResourceLocation.tryParse("gtceu:plasma_generator_fuels");
        ApiCatalogMultiblocks.registerTurbine(plasmaTurbineId, plasmaCatId, ApiModelTypes.Voltage.IV, 16384.0);

        ApiModelNode node = ApiModelNode.create(plasmaTurbineId, "Large Plasma Turbine", 1.0, 16384.0, ApiModelTypes.Voltage.IV);
        node.setRecipeCategoryId(plasmaCatId);
        node.setMultiblock(true);
        node.setMachineIcon(plasmaTurbineId);

        assertTrue(node.isTurbine(), "Plasma turbine node must be recognized as turbine");
        assertTrue(node.isLargeTurbine(), "Plasma turbine multiblock must be recognized as large turbine");

        List<ApiCatalogAddon.Category> cats = ApiCatalogAddon.getRelevantCategories(node);
        assertTrue(cats.contains(ApiCatalogAddon.Category.ROTOR), "Plasma turbine must include ROTOR category");
    }

    @Test
    @DisplayName("Verify bidirectional alias mapping between official and legacy turbine IDs")
    void testTurbineBidirectionalAliasRegistration() {
        ResourceLocation officialGas = ResourceLocation.tryParse("gtceu:gas_large_turbine");
        ResourceLocation legacyGas = ResourceLocation.tryParse("gtceu:large_gas_turbine");

        ApiCatalogMultiblocks.registerTurbine(officialGas, null, ApiModelTypes.Voltage.EV, 4096.0);

        assertTrue(ApiCatalogMultiblocks.isTurbineMachine(officialGas));
        assertTrue(ApiCatalogMultiblocks.isTurbineMachine(legacyGas));
        assertEquals(ApiModelTypes.Voltage.EV, ApiCatalogMultiblocks.getTurbineBaseTier(officialGas));
        assertEquals(ApiModelTypes.Voltage.EV, ApiCatalogMultiblocks.getTurbineBaseTier(legacyGas));
    }

    @Test
    @DisplayName("Verify Distillation Tower is strictly excluded from turbine classification")
    void testDistillationTowerRegressionNotTurbine() {
        ResourceLocation dtId = ResourceLocation.tryParse("gtceu:distillation_tower");
        ApiModelNode node = ApiModelNode.create(dtId, "Distillation Tower (Light Fuel)", 100.0, 64.0, ApiModelTypes.Voltage.MV);
        node.setRecipeCategoryId(dtId);
        node.setMachineIcon(dtId);
        node.setMultiblock(true);
        node.setGenerator(false);

        assertFalse(CompatGregtechTurbines.isTurbine(node));
        assertFalse(CompatGregtechTurbines.isLargeTurbine(node));
        assertFalse(node.isTurbine());
        assertFalse(node.isLargeTurbine());
        assertFalse(ApiCatalogMultiblocks.isTurbineMachine(dtId));
        assertFalse(ApiCatalogMultiblocks.isTurbineRecipeCategory(dtId));

        List<ApiCatalogAddon.Category> cats = ApiCatalogAddon.getRelevantCategories(node);
        assertFalse(cats.contains(ApiCatalogAddon.Category.ROTOR), "Distillation Tower must never have ROTOR category");
    }
}
