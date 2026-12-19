package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

public class MCFComplexIntegrationTest {

    @BeforeEach
    void setUp() {
        TestGTEnvironment.setupFullEnvironment();
        CompatGregtechCombustion.setForceStarTForTesting(true);
    }

    @AfterEach
    void tearDown() {
        CompatGregtechCombustion.setForceStarTForTesting(false);
        TestGTEnvironment.tearDownEnvironment();
    }

    private ApiModelNode createMCFNode() {
        ApiModelNode node = new ApiModelNode("mcf_test_node", "Modular Combustion Frame", 0.0, 0.0, ApiModelTypes.Voltage.EV);
        node.setMachineIcon(CompatGregtechCombustion.START_MCF);
        node.setMultiblock(true);
        node.setEnergyType(ApiModelTypes.Energy.ELECTRIC_EU);
        node.setGenerator(true);
        node.setRecipeTier(ApiModelTypes.Voltage.EV);
        node.setTargetTier(ApiModelTypes.Voltage.EV);
        node.setBaseDurationTicks(72);
        node.setBaseEUt(160.0);
        return node;
    }

    private ApiModelNode createStandaloneModuleNode(ResourceLocation moduleIcon, ApiModelTypes.Voltage tier) {
        ApiModelNode node = new ApiModelNode("ucm_test_node", "LuV Combustion Module", 0.0, 0.0, tier);
        node.setMachineIcon(moduleIcon);
        node.setMultiblock(true);
        node.setEnergyType(ApiModelTypes.Energy.ELECTRIC_EU);
        node.setGenerator(true);
        node.setRecipeTier(tier);
        node.setTargetTier(tier);
        node.setBaseDurationTicks(72);
        node.setBaseEUt(160.0);
        return node;
    }

    @Test
    @DisplayName("REQ-MCF-01: Slot configuration serialization and preset management")
    void testSlotConfigurationAndPresets() {
        ApiModelNode node = createMCFNode();

        CompatGregtechMcf.SlotConfig initialCfg = CompatGregtechCombustion.getMCFConfiguration(node);
        assertEquals(0, initialCfg.getActiveSlotCount());

        initialCfg.applyPreset8xUCM();
        assertEquals(8, initialCfg.getActiveSlotCount());
        for (CompatGregtechMcf.Slot slot : initialCfg.getActiveSlots()) {
            assertEquals(CompatGregtechMcf.ModuleType.UCM, slot.getModuleType());
            assertEquals(CompatGregtechMcf.Fuel.CETANE_DIESEL, slot.getFuel());
            assertTrue(slot.isOxidizerBoosted());
        }

        initialCfg.saveToNode(node);

        CompatGregtechMcf.SlotConfig loadedCfg = CompatGregtechCombustion.getMCFConfiguration(node);
        assertEquals(8, loadedCfg.getActiveSlotCount());
        assertEquals(CompatGregtechMcf.ModuleType.UCM, loadedCfg.getSlot(0).getModuleType());

        loadedCfg.applyPreset8xSCM();
        assertEquals(8, loadedCfg.getActiveSlotCount());
        assertEquals(CompatGregtechMcf.ModuleType.SCM, loadedCfg.getSlot(0).getModuleType());

        loadedCfg.clearAll();
        assertEquals(0, loadedCfg.getActiveSlotCount());
    }

    @Test
    @DisplayName("REQ-MCF-02: Physics formula exact match for 8x UCM with Deionized Water")
    void test8xUCMDeionizedPhysicsExactMatch() {
        ApiModelNode node = createMCFNode();

        CompatGregtechMcf.SlotConfig cfg = new CompatGregtechMcf.SlotConfig();
        cfg.applyPreset8xUCM();
        cfg.saveToNode(node);

        CompatGregtechCombustion.setMCFCoolantType(node, "deionized_water");
        assertEquals("deionized_water", CompatGregtechCombustion.getMCFCoolantType(node));

        double totalPower = CompatGregtechPower.computeCombustionPower(node);
        assertEquals(1835008.0, totalPower, 0.001);

        CompatGregtechCombustion.LaserHatchRecommendation rec = CompatGregtechCombustion.getLaserHatchRecommendation(totalPower);
        assertEquals(ApiModelTypes.Voltage.UV, rec.tier());
        assertEquals(3.5, rec.amps(), 0.001);
        assertEquals("UV Laser Hatch, 3.5A", rec.label());
    }

    @Test
    @DisplayName("REQ-MCF-03: Physics formula verification across Distilled Water and No Coolant")
    void testCoolantMultipliersPhysics() {
        ApiModelNode node = createMCFNode();

        CompatGregtechMcf.SlotConfig cfg = new CompatGregtechMcf.SlotConfig();
        cfg.applyPreset8xUCM();
        cfg.saveToNode(node);

        CompatGregtechCombustion.setMCFCoolantType(node, "distilled_water");
        double distilledPower = CompatGregtechPower.computeCombustionPower(node);
        assertEquals(1572864.0, distilledPower, 0.001);

        CompatGregtechCombustion.setMCFCoolantType(node, "none");
        double noCoolantPower = CompatGregtechPower.computeCombustionPower(node);
        assertEquals(1179648.0, noCoolantPower, 0.001);
    }

    @Test
    @DisplayName("REQ-MCF-04: Central coolant demand scales with active docked modules (N * 500 B/hr)")
    void testCentralCoolantDemand() {
        ApiModelNode node = createMCFNode();

        CompatGregtechMcf.SlotConfig cfg = new CompatGregtechMcf.SlotConfig();
        cfg.applyPreset8xUCM();
        cfg.saveToNode(node);

        CompatGregtechCombustion.setMCFCoolantType(node, "deionized_water");
        double demand8 = CompatGregtechCombustion.getCentralCoolantDemandMbPerSec(node);
        assertEquals(8.0 * (500000.0 / 3600.0), demand8, 0.01);

        cfg.getSlot(6).setEnabled(false);
        cfg.getSlot(7).setEnabled(false);
        cfg.saveToNode(node);

        double demand6 = CompatGregtechCombustion.getCentralCoolantDemandMbPerSec(node);
        assertEquals(6.0 * (500000.0 / 3600.0), demand6, 0.01);

        CompatGregtechCombustion.setMCFCoolantType(node, "none");
        double demandNone = CompatGregtechCombustion.getCentralCoolantDemandMbPerSec(node);
        assertEquals(0.0, demandNone, 0.001);
    }

    @Test
    @DisplayName("REQ-MCF-05: Input synchronization injects single central coolant and aggregates module fluids")
    void testInputSynchronization() {
        ApiModelNode node = createMCFNode();

        CompatGregtechMcf.SlotConfig cfg = new CompatGregtechMcf.SlotConfig();
        cfg.applyPreset8xUCM();
        cfg.saveToNode(node);
        CompatGregtechCombustion.setMCFCoolantType(node, "deionized_water");

        CompatGregtechCombustion.syncCombustionInputs(node);

        long deionizedCount = node.getInputs().stream()
                .filter(in -> CompatGregtechCombustion.DEIONIZED_WATER.equals(in.getId()))
                .count();
        assertEquals(1, deionizedCount, "Must have exactly 1 central coolant input");

        long distilledCount = node.getInputs().stream()
                .filter(in -> CompatGregtechCombustion.DISTILLED_WATER.equals(in.getId()))
                .count();
        assertEquals(0, distilledCount, "Must have no distilled water when deionized is chosen");

        long lubeCount = node.getInputs().stream()
                .filter(in -> CompatGregtechCombustion.LUBRICANT.equals(in.getId()))
                .count();
        assertEquals(1, lubeCount, "Must aggregate lubricant into single port");

        long oxCount = node.getInputs().stream()
                .filter(in -> CompatGregtechCombustion.WHITE_FUMING_NITRIC_ACID.equals(in.getId()))
                .count();
        assertEquals(1, oxCount, "Must aggregate oxidizer into single port");
    }

    @Test
    @DisplayName("REQ-MCF-06: Standalone module normalization isolates local coolant and runs at 1.0x base")
    void testStandaloneModuleIsolation() {
        ApiModelNode ucm = createStandaloneModuleNode(CompatGregtechCombustion.START_T1_COMBUSTION, ApiModelTypes.Voltage.LuV);

        assertFalse(CompatGregtechCombustion.isModularCombustionFrame(ucm));
        assertTrue(CompatGregtechCombustion.isStarTCombustionModule(ucm));

        ApiCatalogAddon coolantAddon = new ApiCatalogAddon(
                "start_core:deionized_water_coolant",
                "Deionized Water Coolant",
                ApiCatalogAddon.Category.MULTIBLOCK_TRAIT,
                "+40% power",
                null
        );
        assertFalse(CompatGregtechCombustion.Addon.isCombustionBoostCompatible(ucm, coolantAddon),
                "Coolant addon must be rejected on standalone module");

        CompatGregtechCombustion.syncCombustionInputs(ucm);
        boolean hasCoolantInput = ucm.getInputs().stream()
                .anyMatch(in -> CompatGregtechCombustion.DEIONIZED_WATER.equals(in.getId())
                        || CompatGregtechCombustion.DISTILLED_WATER.equals(in.getId()));
        assertFalse(hasCoolantInput, "Standalone module must NOT receive local coolant inputs");

        double mult = CompatGregtechCombustion.getCombustionPowerMultiplier(ucm);
        assertEquals(1.0, mult, 0.001, "Standalone unboosted module power multiplier must be 1.0x base");
    }

    @Test
    @DisplayName("REQ-MCF-07: Addon category and dialog default category routing")
    void testCategoryRouting() {
        ApiModelNode mcf = createMCFNode();
        List<ApiCatalogAddon.Category> cats = CompatGregtechAddons.Compatibility.getApplicableAddonCategories(mcf);

        assertTrue(cats.contains(ApiCatalogAddon.Category.MCF_MODULE));
        assertFalse(cats.contains(ApiCatalogAddon.Category.MULTIBLOCK_TRAIT));

        ApiCatalogAddon.Category defaultCat = ClientDialogMachine.getDefaultCategoryForNode(mcf);
        assertEquals(ApiCatalogAddon.Category.MCF_MODULE, defaultCat);

        List<ApiCatalogAddon.Category> filterChips = com.gtceu.calcboard.ClientDialogAddons.CategoryChips.getAllCategoriesForFilter(mcf);
        assertTrue(filterChips.contains(ApiCatalogAddon.Category.MCF_MODULE), "Category filter chips bar must include MCF_MODULE tab");

        ApiModelNode ucm = createStandaloneModuleNode(CompatGregtechCombustion.START_T1_COMBUSTION, ApiModelTypes.Voltage.LuV);
        List<ApiCatalogAddon.Category> ucmCats = CompatGregtechAddons.Compatibility.getApplicableAddonCategories(ucm);
        assertFalse(ucmCats.contains(ApiCatalogAddon.Category.MCF_MODULE));
        assertTrue(ucmCats.contains(ApiCatalogAddon.Category.MULTIBLOCK_TRAIT));
    }

    @Test
    @DisplayName("REQ-MCF-08: Multiblock BOM aggregation counts 1 + N multiblocks and includes module parts")
    void testMultiblockBOMAggregation() {
        ApiModelNode mcf = createMCFNode();
        CompatGregtechMcf.SlotConfig cfg = new CompatGregtechMcf.SlotConfig();
        cfg.applyPreset8xUCM();
        cfg.saveToNode(mcf);
        CompatGregtechCombustion.setMCFCoolantType(mcf, "deionized_water");

        ApiCatalogParts.Structures.registerManualStructure(new ApiCatalogParts.StructureDef(
                CompatGregtechCombustion.START_MCF,
                "Modular Combustion Frame",
                List.of(
                        new ApiCatalogParts.StructurePart(CompatGregtechCombustion.START_MCF, "Modular Combustion Frame", 1, ApiCatalogParts.Category.CONTROLLER),
                        new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:solid_machine_casing"), "Solid Casing", 50, ApiCatalogParts.Category.CASING)
                ),
                0, 0, 0, 0, 1, 0, 1
        ));

        ApiCatalogParts.Summary summary = ApiCatalogParts.calculateBOM(List.of(mcf), false);

        assertEquals(9, summary.totalMultiblockCount(), "1x MCF Frame + 8x UCM modules must equal 9 total multiblocks");

        boolean hasMCFController = summary.aggregatedItems().stream()
                .anyMatch(i -> CompatGregtechCombustion.START_MCF.equals(i.itemId()));
        assertTrue(hasMCFController, "BOM must contain MCF Frame Controller");

        boolean hasUCMController = summary.aggregatedItems().stream()
                .anyMatch(i -> CompatGregtechCombustion.START_T1_COMBUSTION.equals(i.itemId()) && i.totalAmount() == 8);
        assertTrue(hasUCMController, "BOM must contain 8x UCM Controllers");

        ResourceLocation expectedLaser = ResourceLocation.tryParse("gtceu:uv_laser_source_hatch");
        boolean hasLaserHatch = summary.aggregatedItems().stream()
                .anyMatch(i -> expectedLaser != null && expectedLaser.equals(i.itemId()));
        assertTrue(hasLaserHatch, "BOM must contain recommended Laser Hatch");
    }

    @Test
    @DisplayName("REQ-MCF-09: Idle MCF with zero active modules consumes zero coolant and generates zero power")
    void testZeroModulesCoolantDemandAndPowerZero() {
        ApiModelNode mcf = createMCFNode();
        CompatGregtechMcf.SlotConfig cfg = new CompatGregtechMcf.SlotConfig();
        cfg.saveToNode(mcf);

        CompatGregtechCombustion.setMCFCoolantType(mcf, "deionized_water");

        double demand = CompatGregtechCombustion.getCentralCoolantDemandMbPerSec(mcf);
        assertEquals(0.0, demand, 0.001);

        double totalPower = CompatGregtechCombustion.computeMCFTotalPower(mcf);
        assertEquals(0.0, totalPower, 0.001);

        double combustionPower = CompatGregtechPower.computeCombustionPower(mcf);
        assertEquals(0.0, combustionPower, 0.001);

        CompatGregtechCombustion.syncCombustionInputs(mcf);
        assertFalse(CompatGregtechCombustion.areCombustionInputsOutOfSync(mcf));
    }

    @Test
    @DisplayName("REQ-MCF-10: Multiblock BOM avoids duplicate module controllers when structure catalog already includes controller")
    void testBOMAggregationNoDuplicateControllers() {
        ApiModelNode mcf = createMCFNode();
        CompatGregtechMcf.SlotConfig cfg = new CompatGregtechMcf.SlotConfig();
        cfg.applyPreset8xUCM();
        cfg.saveToNode(mcf);

        ApiCatalogParts.Structures.registerManualStructure(new ApiCatalogParts.StructureDef(
                CompatGregtechCombustion.START_MCF,
                "Modular Combustion Frame",
                List.of(
                        new ApiCatalogParts.StructurePart(CompatGregtechCombustion.START_MCF, "Modular Combustion Frame", 1, ApiCatalogParts.Category.CONTROLLER),
                        new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:solid_machine_casing"), "Solid Casing", 50, ApiCatalogParts.Category.CASING)
                ),
                0, 0, 0, 0, 1, 0, 1
        ));

        ApiCatalogParts.Structures.registerManualStructure(new ApiCatalogParts.StructureDef(
                CompatGregtechCombustion.START_T1_COMBUSTION,
                "LuV Combustion Module",
                List.of(
                        new ApiCatalogParts.StructurePart(CompatGregtechCombustion.START_T1_COMBUSTION, "LuV Combustion Module", 1, ApiCatalogParts.Category.CONTROLLER),
                        new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:solid_machine_casing"), "Solid Casing", 20, ApiCatalogParts.Category.CASING)
                ),
                0, 0, 0, 0, 0, 0, 0
        ));

        ApiCatalogParts.Summary summary = ApiCatalogParts.calculateBOM(List.of(mcf), false);

        int totalUcmControllers = summary.aggregatedItems().stream()
                .filter(i -> CompatGregtechCombustion.START_T1_COMBUSTION.equals(i.itemId()))
                .mapToInt(ApiCatalogParts.Summary.BOMItemEntry::totalAmount)
                .sum();
        assertEquals(8, totalUcmControllers, "BOM must contain exactly 8 UCM controllers without duplication");
    }

    @Test
    @DisplayName("REQ-MCF-11: Coolant addon installation and removal synchronizes MCF coolant properties")
    void testCoolantAddonMCFPropertySynchronization() {
        ApiModelNode mcf = createMCFNode();

        ApiCatalogAddon deionizedAddon = new ApiCatalogAddon(
                "start_core:deionized_water_coolant",
                "Deionized Coolant",
                ApiCatalogAddon.Category.MULTIBLOCK_TRAIT,
                "+40%",
                null
        );
        CompatGregtechCombustion.Addon.applyCombustionBoostInstallation(mcf, deionizedAddon);

        assertEquals("deionized_water", mcf.getProperties().get(CompatGregtech.Properties.MCF_COOLANT_TYPE));
        assertEquals("deionized_water", mcf.getProperties().get(CompatGregtech.Properties.COMBUSTION_COOLANT_TYPE));
        assertEquals("deionized_water", CompatGregtechCombustion.getMCFCoolantType(mcf));

        ApiCatalogAddon distilledAddon = new ApiCatalogAddon(
                "start_core:distilled_water_coolant",
                "Distilled Coolant",
                ApiCatalogAddon.Category.MULTIBLOCK_TRAIT,
                "+20%",
                null
        );
        CompatGregtechCombustion.Addon.applyCombustionBoostInstallation(mcf, distilledAddon);

        assertEquals("distilled_water", mcf.getProperties().get(CompatGregtech.Properties.MCF_COOLANT_TYPE));
        assertEquals("distilled_water", mcf.getProperties().get(CompatGregtech.Properties.COMBUSTION_COOLANT_TYPE));
        assertEquals("distilled_water", CompatGregtechCombustion.getMCFCoolantType(mcf));

        CompatGregtechCombustion.Addon.applyCombustionBoostRemoval(mcf, distilledAddon);

        assertEquals("none", mcf.getProperties().get(CompatGregtech.Properties.MCF_COOLANT_TYPE));
        assertEquals("none", mcf.getProperties().get(CompatGregtech.Properties.COMBUSTION_COOLANT_TYPE));
        assertEquals("none", CompatGregtechCombustion.getMCFCoolantType(mcf));
    }

    @Test
    @DisplayName("REQ-MCF-12: Switching machine away from MCF purges coolant properties and addons")
    void testMachineSwitchClearsCoolantOnStandaloneModule() {
        ApiModelNode node = createMCFNode();
        CompatGregtechMcf.SlotConfig cfg = new CompatGregtechMcf.SlotConfig();
        cfg.applyPreset8xUCM();
        cfg.saveToNode(node);

        ApiCatalogAddon coolantAddon = new ApiCatalogAddon(
                "start_core:deionized_water_coolant",
                "Deionized Coolant",
                ApiCatalogAddon.Category.MULTIBLOCK_TRAIT,
                "+40%",
                null
        );
        com.gtceu.calcboard.ApiMods.Adapter adapter = com.gtceu.calcboard.ApiMods.getAdapterForNode(node);
        assertNotNull(adapter);
        adapter.onAddonInstalled(node, coolantAddon);

        assertEquals("deionized_water", node.getProperties().get(CompatGregtech.Properties.MCF_COOLANT_TYPE));
        assertFalse(node.getAddons().isEmpty());

        adapter.onMachineIconChanged(node, CompatGregtechCombustion.START_MCF, CompatGregtechCombustion.START_T1_COMBUSTION);

        assertEquals("none", node.getProperties().get(CompatGregtech.Properties.MCF_COOLANT_TYPE));
        assertEquals("none", node.getProperties().get(CompatGregtech.Properties.COMBUSTION_COOLANT_TYPE));
        assertEquals("[]", node.getProperties().get(CompatGregtech.Properties.MCF_SLOTS_DATA));
        boolean hasCoolantAddon = node.getAddons().stream().anyMatch(CompatGregtechCombustion.Addon::isCoolantAddon);
        assertFalse(hasCoolantAddon);
    }

    @Test
    @DisplayName("REQ-MCF-13: Out-of-sync detection accurately detects coolant switching and slot modifications")
    void testOutOfSyncDetectionOnCoolantSwitchAndClear() {
        ApiModelNode mcf = createMCFNode();
        CompatGregtechMcf.SlotConfig cfg = new CompatGregtechMcf.SlotConfig();
        cfg.applyPreset8xUCM();
        cfg.saveToNode(mcf);
        CompatGregtechCombustion.setMCFCoolantType(mcf, "distilled_water");
        CompatGregtechCombustion.syncCombustionInputs(mcf);

        assertFalse(CompatGregtechCombustion.areCombustionInputsOutOfSync(mcf));

        mcf.getProperties().set(CompatGregtech.Properties.MCF_COOLANT_TYPE, "deionized_water");
        mcf.getProperties().set(CompatGregtech.Properties.COMBUSTION_COOLANT_TYPE, "deionized_water");
        assertTrue(CompatGregtechCombustion.areCombustionInputsOutOfSync(mcf));

        CompatGregtechCombustion.syncCombustionInputs(mcf);
        assertFalse(CompatGregtechCombustion.areCombustionInputsOutOfSync(mcf));

        cfg.clearAll();
        cfg.saveToNode(mcf);
        assertTrue(CompatGregtechCombustion.areCombustionInputsOutOfSync(mcf));

        CompatGregtechCombustion.syncCombustionInputs(mcf);
        assertFalse(CompatGregtechCombustion.areCombustionInputsOutOfSync(mcf));
    }

    @Test
    @DisplayName("REQ-MCF-14: Multiblock workstation resolver includes MCF for combustion and rocket recipes")
    void testMultiblockWorkstationsIncludesMCF() {
        com.gtceu.calcboard.ApiMods.Adapter adapter = com.gtceu.calcboard.ApiMods.getAdapterForModId("gtceu");
        assertNotNull(adapter);

        // 1. Rocket Fuel Node (like user's screenshot)
        ApiModelNode rocketNode = new ApiModelNode("rocket_test", "Modular Rocket Module", 0.0, 0.0, ApiModelTypes.Voltage.UEV);
        rocketNode.setRecipeCategoryId(ResourceLocation.tryParse("start_core:modular_rocket_module"));
        rocketNode.setMachineIcon(CompatGregtechCombustion.START_T4_ROCKET);
        rocketNode.getAvailableWorkstations().add(CompatGregtechCombustion.START_T3_ROCKET);
        rocketNode.getAvailableWorkstations().add(CompatGregtechCombustion.START_T4_ROCKET);

        List<ResourceLocation> rocketMbs = adapter.getMultiblockWorkstations(rocketNode);
        assertTrue(rocketMbs.contains(CompatGregtechCombustion.START_MCF), "Rocket node must include Modular Combustion Frame in multiblock options");

        // 2. Combustion Generator Node
        ApiModelNode combustionNode = new ApiModelNode("diesel_test", "Combustion Generator", 0.0, 0.0, ApiModelTypes.Voltage.EV);
        combustionNode.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:combustion_generator"));
        combustionNode.setMachineIcon(CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE);

        List<ResourceLocation> combustionMbs = adapter.getMultiblockWorkstations(combustionNode);
        assertTrue(combustionMbs.contains(CompatGregtechCombustion.START_MCF), "Combustion node must include Modular Combustion Frame in multiblock options");

        // 3. Unrelated Macerator Node
        ApiModelNode maceratorNode = new ApiModelNode("macerator_test", "Macerator", 0.0, 0.0, ApiModelTypes.Voltage.EV);
        maceratorNode.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:macerator"));
        List<ResourceLocation> maceratorMbs = adapter.getMultiblockWorkstations(maceratorNode);
        assertFalse(maceratorMbs.contains(CompatGregtechCombustion.START_MCF), "Macerator node must not include Modular Combustion Frame");
    }

    @Test
    @DisplayName("REQ-MCF-15: MCF fuel inputs dynamically synchronize with docked module configurations and purge stale recipe fuels")
    void testMCFFuelInputsExact() {
        ApiModelNode mcf = createMCFNode();
        ResourceLocation rocketFuelId = ResourceLocation.tryParse("gtceu:rocket_fuel");
        mcf.addInput(ApiModelRecipe.Stack.fluid(rocketFuelId, "Rocket Fuel", 1000.0));
        assertEquals(1, mcf.getInputs().size());
        assertEquals(rocketFuelId, mcf.getInputs().get(0).getId());

        CompatGregtechMcf.SlotConfig cfg = new CompatGregtechMcf.SlotConfig();
        for (int i = 0; i < 5; i++) {
            cfg.getSlot(i).setEnabled(true);
            cfg.getSlot(i).setModuleType(CompatGregtechMcf.ModuleType.UCM);
            cfg.getSlot(i).setFuel(CompatGregtechMcf.Fuel.HIGH_OCTANE_GASOLINE);
            cfg.getSlot(i).setOxidizerBoosted(true);
        }
        cfg.saveToNode(mcf);
        CompatGregtechCombustion.setMCFCoolantType(mcf, "deionized_water");

        CompatGregtechCombustion.syncCombustionInputs(mcf);

        boolean hasRocketFuel = mcf.getInputs().stream().anyMatch(in -> rocketFuelId.equals(in.getId()));
        assertFalse(hasRocketFuel, "Stale recipe Rocket Fuel must be purged from inputs");

        Map<CompatGregtechMcf.Fuel, Double> fuelDemands = CompatGregtechCombustion.getMCFFuelDemandMbPerSec(mcf);
        assertEquals(1, fuelDemands.size());
        assertEquals(2048.0, fuelDemands.get(CompatGregtechMcf.Fuel.HIGH_OCTANE_GASOLINE), 0.001);

        assertEquals(4, mcf.getInputs().size());

        ApiModelRecipe.Stack hogInput = mcf.getInputs().stream()
                .filter(in -> CompatGregtechMcf.Fuel.HIGH_OCTANE_GASOLINE.getFluidId().equals(in.getId()))
                .findFirst().orElse(null);
        assertNotNull(hogInput);
        assertEquals(2048.0, mcf.getInputSlotRate(mcf.getInputs().indexOf(hogInput), false), 0.01);
        assertEquals(102.4, mcf.getInputSlotRate(mcf.getInputs().indexOf(hogInput), false) / 20.0, 0.001);

        ApiModelRecipe.Stack coolantInput = mcf.getInputs().stream()
                .filter(in -> CompatGregtechCombustion.DEIONIZED_WATER.equals(in.getId()))
                .findFirst().orElse(null);
        assertNotNull(coolantInput);
        assertEquals(5 * (500000.0 / 3600.0), mcf.getInputSlotRate(mcf.getInputs().indexOf(coolantInput), false), 0.01);

        ApiModelRecipe.Stack lubeInput = mcf.getInputs().stream()
                .filter(in -> CompatGregtechCombustion.LUBRICANT.equals(in.getId()))
                .findFirst().orElse(null);
        assertNotNull(lubeInput);
        assertEquals(5 * (100.0 / 3.6), mcf.getInputSlotRate(mcf.getInputs().indexOf(lubeInput), false), 0.01);

        ApiModelRecipe.Stack oxInput = mcf.getInputs().stream()
                .filter(in -> CompatGregtechCombustion.WHITE_FUMING_NITRIC_ACID.equals(in.getId()))
                .findFirst().orElse(null);
        assertNotNull(oxInput);
        assertEquals(5 * (324.0 / 3.6), mcf.getInputSlotRate(mcf.getInputs().indexOf(oxInput), false), 0.01);

        cfg.getSlot(0).setFuel(CompatGregtechMcf.Fuel.CETANE_DIESEL);
        cfg.saveToNode(mcf);
        CompatGregtechCombustion.syncCombustionInputs(mcf);

        Map<CompatGregtechMcf.Fuel, Double> dualFuelDemands = CompatGregtechCombustion.getMCFFuelDemandMbPerSec(mcf);
        assertEquals(2, dualFuelDemands.size());
        assertEquals(1638.4, dualFuelDemands.get(CompatGregtechMcf.Fuel.HIGH_OCTANE_GASOLINE), 0.001);
        assertEquals(1820.444, dualFuelDemands.get(CompatGregtechMcf.Fuel.CETANE_DIESEL), 0.01);

        cfg.clearAll();
        cfg.saveToNode(mcf);
        CompatGregtechCombustion.syncCombustionInputs(mcf);
        assertTrue(mcf.getInputs().isEmpty());
    }
}
