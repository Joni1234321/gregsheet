package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

public class CategoryCapabilityMatrixTest {

    private ApiCatalogCapabilities matrix;

    @BeforeEach
    void setUp() {
        com.gtceu.calcboard.TestMultiblockFixtures.initTestEnvironmentDefaults();
        matrix = ApiCatalogCapabilities.getInstance();
    }

    @Test
    void testLargeChemicalReactorCapability() {
        ResourceLocation lcrCat = ResourceLocation.tryParse("gtceu:large_chemical_reactor");
        ApiCatalogCapabilities.Capability cap = matrix.getCapability(lcrCat);

        Assertions.assertNotNull(cap);
        Assertions.assertTrue(cap.hasMultiblockOption());
        Assertions.assertTrue(cap.canUseCoils());
        Assertions.assertFalse(cap.isTurbine());
        Assertions.assertFalse(cap.isThermal());

        ApiModelNode lcrNode = ApiModelNode.create("Large Chemical Reactor (Benzene)", 20.0, 120.0, ApiModelTypes.Voltage.HV);
        lcrNode.setRecipeCategoryId(lcrCat);
        lcrNode.setMultiblock(true);

        List<com.gtceu.calcboard.ApiCatalogAddon.Category> activeCats = cap.getActiveCategoriesForNode(lcrNode);
        Assertions.assertTrue(activeCats.contains(com.gtceu.calcboard.ApiCatalogAddon.Category.ENERGY_HATCH));
        Assertions.assertTrue(activeCats.contains(com.gtceu.calcboard.ApiCatalogAddon.Category.COIL));
        Assertions.assertTrue(activeCats.contains(com.gtceu.calcboard.ApiCatalogAddon.Category.PARALLEL));
        Assertions.assertTrue(activeCats.contains(com.gtceu.calcboard.ApiCatalogAddon.Category.MAINTENANCE));
        Assertions.assertTrue(activeCats.contains(com.gtceu.calcboard.ApiCatalogAddon.Category.MULTIBLOCK_TRAIT));
    }

    @Test
    void testChemicalReactorCapability() {
        ResourceLocation crCat = ResourceLocation.tryParse("gtceu:chemical_reactor");
        ApiCatalogCapabilities.Capability cap = matrix.getCapability(crCat);

        Assertions.assertNotNull(cap);
        Assertions.assertTrue(cap.hasSingleblockOption());
        Assertions.assertTrue(cap.hasMultiblockOption());
        Assertions.assertTrue(cap.canUseCoils());

        ApiModelNode lcrNode = ApiModelNode.create("Large Chemical Reactor (Rubber)", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        lcrNode.setRecipeCategoryId(crCat);
        lcrNode.setMachineIcon(ResourceLocation.tryParse("gtceu:large_chemical_reactor"));
        lcrNode.setMultiblock(true);

        List<com.gtceu.calcboard.ApiCatalogAddon.Category> activeCats = cap.getActiveCategoriesForNode(lcrNode);
        Assertions.assertTrue(activeCats.contains(com.gtceu.calcboard.ApiCatalogAddon.Category.COIL));
        Assertions.assertTrue(activeCats.contains(com.gtceu.calcboard.ApiCatalogAddon.Category.PARALLEL));
    }

    @Test
    void testChemicalReactorMultiblockWorkstationsDiscovery() {
        ResourceLocation crCat = ResourceLocation.tryParse("gtceu:chemical_reactor");
        ApiCatalogCapabilities.Capability cap = matrix.getCapability(crCat);

        Assertions.assertNotNull(cap);
        List<ResourceLocation> wsList = cap.availableWorkstations();
        Assertions.assertTrue(wsList.contains(ResourceLocation.tryParse("gtceu:large_chemical_reactor")));
        Assertions.assertTrue(wsList.contains(ResourceLocation.tryParse("gtceu:extreme_chemical_reactor")));
        Assertions.assertTrue(wsList.contains(ResourceLocation.tryParse("gtceu:incomprehensible_chemical_reactor")));

        // Verify Multiblock & Capability detection
        ResourceLocation lcr = ResourceLocation.tryParse("gtceu:large_chemical_reactor");
        ResourceLocation ecr = ResourceLocation.tryParse("gtceu:extreme_chemical_reactor");
        ResourceLocation icr = ResourceLocation.tryParse("gtceu:incomprehensible_chemical_reactor");

        Assertions.assertTrue(ApiCatalogMultiblocks.isMultiblock(lcr));
        Assertions.assertTrue(ApiCatalogMultiblocks.isMultiblock(ecr));
        Assertions.assertTrue(ApiCatalogMultiblocks.isMultiblock(icr));

        Assertions.assertTrue(ApiCatalogMultiblocks.supportsParallelHatch(lcr, wsList));
        Assertions.assertTrue(ApiCatalogMultiblocks.supportsParallelHatch(ecr, wsList));
        Assertions.assertTrue(ApiCatalogMultiblocks.supportsParallelHatch(icr, wsList));

        Assertions.assertTrue(ApiCatalogMultiblocks.supportsBatchMode(lcr, wsList));
        Assertions.assertTrue(ApiCatalogMultiblocks.supportsBatchMode(ecr, wsList));
        Assertions.assertTrue(ApiCatalogMultiblocks.supportsBatchMode(icr, wsList));
    }

    @Test
    void testSteamTurbineCapability() {
        ResourceLocation turbineCat = ResourceLocation.tryParse("gtceu:steam_turbine");
        ApiCatalogCapabilities.Capability cap = matrix.getCapability(turbineCat);

        Assertions.assertNotNull(cap);
        Assertions.assertTrue(cap.isTurbine());
        Assertions.assertFalse(cap.canUseCoils());
        Assertions.assertEquals(ApiModelTypes.Voltage.HV, cap.turbineBaseTier());
        Assertions.assertEquals(1024.0, cap.turbineBaseProduction());

        ApiModelNode turbineNode = ApiModelNode.create("Large Steam Turbine", 20.0, 1024.0, ApiModelTypes.Voltage.HV);
        turbineNode.setRecipeCategoryId(turbineCat);
        turbineNode.setGenerator(true);
        turbineNode.setMultiblock(true);

        List<com.gtceu.calcboard.ApiCatalogAddon.Category> activeCats = cap.getActiveCategoriesForNode(turbineNode);
        Assertions.assertTrue(activeCats.contains(com.gtceu.calcboard.ApiCatalogAddon.Category.ROTOR));
        Assertions.assertFalse(activeCats.contains(com.gtceu.calcboard.ApiCatalogAddon.Category.COIL));
    }

    @Test
    void testThermalDynamoCapability() {
        ResourceLocation lapidaryCat = ResourceLocation.tryParse("thermal:lapidary_fuel");
        ApiCatalogCapabilities.Capability cap = matrix.getCapability(lapidaryCat);

        Assertions.assertNotNull(cap);
        Assertions.assertTrue(cap.isThermal());
        Assertions.assertFalse(cap.isTurbine());
        Assertions.assertFalse(cap.canUseCoils());

        ApiModelNode dynamoNode = ApiModelNode.create("Lapidary Dynamo", 20.0, 100.0, ApiModelTypes.Voltage.LV);
        dynamoNode.setRecipeCategoryId(lapidaryCat);
        dynamoNode.setGenerator(true);

        List<com.gtceu.calcboard.ApiCatalogAddon.Category> activeCats = cap.getActiveCategoriesForNode(dynamoNode);
        Assertions.assertTrue(activeCats.contains(com.gtceu.calcboard.ApiCatalogAddon.Category.THERMAL_AUGMENT));
        Assertions.assertFalse(activeCats.contains(com.gtceu.calcboard.ApiCatalogAddon.Category.COIL));
    }

    @Test
    void testRockFiltratorCoilRejection() {
        ResourceLocation rockCat = ResourceLocation.tryParse("gtceu:rock_filtrator");
        ApiCatalogCapabilities.Capability cap = matrix.getCapability(rockCat);

        Assertions.assertNotNull(cap);
        Assertions.assertFalse(cap.canUseCoils());
    }

    @Test
    void testGasTurbineCapabilityAndRotorCategory() {
        ResourceLocation gasTurbineCat = ResourceLocation.tryParse("gtceu:gas_turbine");
        ApiCatalogCapabilities.Capability cap = matrix.getCapability(gasTurbineCat);

        Assertions.assertNotNull(cap);
        Assertions.assertTrue(cap.isTurbine());
        Assertions.assertEquals(ApiModelTypes.Voltage.EV, cap.turbineBaseTier());
        Assertions.assertEquals(4096.0, cap.turbineBaseProduction());

        ApiModelNode turbineNode = ApiModelNode.create("Gas Turbine (Nitrobenzene)", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        turbineNode.setRecipeCategoryId(gasTurbineCat);
        turbineNode.setGenerator(true);
        turbineNode.setMultiblock(true);

        List<com.gtceu.calcboard.ApiCatalogAddon.Category> activeCats = cap.getActiveCategoriesForNode(turbineNode);
        Assertions.assertTrue(activeCats.contains(com.gtceu.calcboard.ApiCatalogAddon.Category.ROTOR));
        Assertions.assertTrue(activeCats.contains(com.gtceu.calcboard.ApiCatalogAddon.Category.MAINTENANCE));
        Assertions.assertFalse(activeCats.contains(com.gtceu.calcboard.ApiCatalogAddon.Category.PARALLEL));
        Assertions.assertFalse(activeCats.contains(com.gtceu.calcboard.ApiCatalogAddon.Category.MULTIBLOCK_TRAIT));

        List<com.gtceu.calcboard.ApiCatalogAddon.Category> relCats = ApiCatalogAddon.getRelevantCategories(turbineNode);
        Assertions.assertTrue(relCats.contains(com.gtceu.calcboard.ApiCatalogAddon.Category.ROTOR));
        Assertions.assertTrue(relCats.contains(com.gtceu.calcboard.ApiCatalogAddon.Category.MAINTENANCE));
        Assertions.assertFalse(relCats.contains(com.gtceu.calcboard.ApiCatalogAddon.Category.PARALLEL));
    }

    @Test
    void testCustomMaterialTurbineRotorMatching() {
        ApiCatalogAddon enderiumRotor = new ApiCatalogAddon(
                "gtceu:rotor_enderium",
                "Enderium Turbine Rotor",
                ApiCatalogAddon.Category.ROTOR,
                "Turbine Fuel Efficiency 140%",
                ResourceLocation.tryParse("gtceu:turbine_rotor")
        );
        enderiumRotor.setDurationMultiplier(1.40);
        enderiumRotor.setRotorPower(130);

        ApiModelNode node = ApiModelNode.create("Gas Turbine (Nitrobenzene)", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        node.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:gas_turbine"));
        node.setGenerator(true);

        Assertions.assertTrue(ApiCatalogAddon.isTurbineMachine(node));
        node.addAddon(enderiumRotor);

        Assertions.assertEquals(1.40, node.getCombinedDurationMultiplier(), 0.001);
        Assertions.assertEquals("Enderium Turbine Rotor", enderiumRotor.getName());
        Assertions.assertEquals("gtceu:rotor_enderium", enderiumRotor.getId());
    }

    @Test
    void testTwoTrackCatalogLifecycle() {
        ApiCatalogAddon.Catalog catalog = ApiCatalogAddon.Catalog.getInstance();
        catalog.reset();

        Assertions.assertFalse(catalog.isReady());
        catalog.ensureFastLoaded();
        Assertions.assertTrue(catalog.isReady());
        Assertions.assertFalse(catalog.getAllAddons().isEmpty());

        // Fast load should provide basic traits
        Assertions.assertTrue(catalog.getAllAddons().stream().anyMatch(a -> a.getCategory() == ApiCatalogAddon.Category.MULTIBLOCK_TRAIT));
    }

    @Test
    void testDynamicMachineIconSynchronization() {
        ApiModelNode node = ApiModelNode.create("Chemical Reactor (Rubber)", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        node.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:chemical_reactor"));
        node.setAvailableWorkstations(List.of(
                ResourceLocation.tryParse("gtceu:lv_chemical_reactor"),
                ResourceLocation.tryParse("gtceu:mv_chemical_reactor"),
                ResourceLocation.tryParse("gtceu:hv_chemical_reactor"),
                ResourceLocation.tryParse("gtceu:ev_chemical_reactor"),
                ResourceLocation.tryParse("gtceu:large_chemical_reactor")
        ));
        node.setMultiblock(false);
        node.setTargetTier(ApiModelTypes.Voltage.LV);

        // 1. Initial LV icon
        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:lv_chemical_reactor"), node.getMachineIcon());

        // 2. Voltage Tier change LV -> HV
        node.setTargetTier(ApiModelTypes.Voltage.HV);
        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:hv_chemical_reactor"), node.getMachineIcon());

        // 3. Voltage Tier change HV -> EV
        node.setTargetTier(ApiModelTypes.Voltage.EV);
        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:ev_chemical_reactor"), node.getMachineIcon());

        // 4. Singleblock -> Multiblock switch
        node.setMultiblock(true);
        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:large_chemical_reactor"), node.getMachineIcon());

        // 5. Multiblock -> Singleblock switch (restores EV icon)
        node.setMultiblock(false);
        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:ev_chemical_reactor"), node.getMachineIcon());
    }

    @Test
    void testVoidExcavationDoesNotSupportHeatingCoilEvenWithStaticCoilBlocks() {
        ResourceLocation voidCat = ResourceLocation.tryParse("gtceu:void_excavation");
        ApiCatalogCapabilities.Capability cap = matrix.getCapability(voidCat);

        Assertions.assertNotNull(cap);
        Assertions.assertFalse(cap.canUseCoils(), "Void Excavation / Void Miner must NOT support heating coils even if static coil blocks are part of structure");

        ApiModelNode voidNode = ApiModelNode.create("Void Excavation", 20.0, 1000.0, ApiModelTypes.Voltage.EV);
        voidNode.setRecipeCategoryId(voidCat);
        voidNode.setMachineIcon(ResourceLocation.tryParse("gtceu:void_extractor"));
        voidNode.setMultiblock(true);

        List<ApiCatalogAddon.Category> activeCats = cap.getActiveCategoriesForNode(voidNode);
        Assertions.assertFalse(activeCats.contains(ApiCatalogAddon.Category.COIL), "Coil category must not be active for Void Extractor");
        Assertions.assertFalse(voidNode.canUseCoils(), "ApiModelNode.canUseCoils must return false for Void Extractor");
        Assertions.assertFalse(ApiCatalogMultiblocks.isCoilMultiblock(ResourceLocation.tryParse("gtceu:void_extractor")), "void_extractor must not be coil multiblock");
        Assertions.assertFalse(ApiCatalogMultiblocks.isCoilMultiblock(ResourceLocation.tryParse("gtceu:void_miner")), "void_miner must not be coil multiblock");
        Assertions.assertFalse(ApiCatalogMultiblocks.isCoilMultiblock(ResourceLocation.tryParse("gtceu:void_excavator")), "void_excavator must not be coil multiblock");
    }
}



