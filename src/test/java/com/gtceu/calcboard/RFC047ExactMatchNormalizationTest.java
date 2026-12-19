package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

public class RFC047ExactMatchNormalizationTest {

    @BeforeEach
    void setUp() {
        com.gtceu.calcboard.TestMultiblockFixtures.initTestEnvironmentDefaults();
    }

    @Test
    void testEnergyHatchExactTokenMatchingAndEvBugPrevention() {
        ResourceLocation evHatchId = ResourceLocation.tryParse("gtceu:ev_energy_input_hatch");
        CompatGregtechHatches.EnergyHatches.EnergyHatchStats evStats = CompatGregtechHatches.EnergyHatches.getEnergyHatchStats(evHatchId);
        Assertions.assertNotNull(evStats);
        Assertions.assertEquals(ApiModelTypes.Voltage.EV, evStats.tier());

        ResourceLocation uevHatchId = ResourceLocation.tryParse("gtceu:uev_energy_input_hatch_16a");
        CompatGregtechHatches.EnergyHatches.EnergyHatchStats uevStats = CompatGregtechHatches.EnergyHatches.getEnergyHatchStats(uevHatchId);
        Assertions.assertNotNull(uevStats);
        Assertions.assertEquals(ApiModelTypes.Voltage.UEV, uevStats.tier());
        Assertions.assertEquals(16, uevStats.amperage());

        ResourceLocation uhvHatchId = ResourceLocation.tryParse("gtceu:uhv_energy_input_hatch_4a");
        CompatGregtechHatches.EnergyHatches.EnergyHatchStats uhvStats = CompatGregtechHatches.EnergyHatches.getEnergyHatchStats(uhvHatchId);
        Assertions.assertNotNull(uhvStats);
        Assertions.assertEquals(ApiModelTypes.Voltage.UHV, uhvStats.tier());
        Assertions.assertEquals(4, uhvStats.amperage());

        ResourceLocation uivHatchId = ResourceLocation.tryParse("start_core:uiv_256a_dream_link_energy_hatch");
        CompatGregtechHatches.EnergyHatches.EnergyHatchStats uivStats = CompatGregtechHatches.EnergyHatches.getEnergyHatchStats(uivHatchId);
        Assertions.assertNotNull(uivStats);
        Assertions.assertEquals(ApiModelTypes.Voltage.UIV, uivStats.tier());

        ResourceLocation dreamLinkWithoutEnergy = ResourceLocation.tryParse("start_core:uiv_256a_dream_link_hatch");
        CompatGregtechHatches.EnergyHatches.EnergyHatchStats dlStats = CompatGregtechHatches.EnergyHatches.getEnergyHatchStats(dreamLinkWithoutEnergy);
        Assertions.assertNotNull(dlStats, "Dream-link hatch without 'energy' keyword in path must be recognized");
        Assertions.assertEquals(ApiModelTypes.Voltage.UIV, dlStats.tier());
        Assertions.assertEquals(256, dlStats.amperage());

        ResourceLocation devHatchId = ResourceLocation.tryParse("gtceu:developer_energy_hatch");
        CompatGregtechHatches.EnergyHatches.EnergyHatchStats devStats = CompatGregtechHatches.EnergyHatches.getEnergyHatchStats(devHatchId);
        Assertions.assertNull(devStats);
    }

    @Test
    void testIsLikelyEnergyHatchPathNormalization() {
        Assertions.assertTrue(CompatGregtechHatches.EnergyHatches.isLikelyEnergyHatchPath("ev_energy_input_hatch"));
        Assertions.assertTrue(CompatGregtechHatches.EnergyHatches.isLikelyEnergyHatchPath("uiv_256a_dream_link_hatch"));
        Assertions.assertTrue(CompatGregtechHatches.EnergyHatches.isLikelyEnergyHatchPath("iv_substation_input_hatch_64a"));
        Assertions.assertTrue(CompatGregtechHatches.EnergyHatches.isLikelyEnergyHatchPath("zpm_laser_target_hatch"));

        Assertions.assertFalse(CompatGregtechHatches.EnergyHatches.isLikelyEnergyHatchPath("ev_energy_output_hatch"));
        Assertions.assertFalse(CompatGregtechHatches.EnergyHatches.isLikelyEnergyHatchPath("ev_dynamo_hatch"));
        Assertions.assertFalse(CompatGregtechHatches.EnergyHatches.isLikelyEnergyHatchPath("tin_single_cable"));
        Assertions.assertFalse(CompatGregtechHatches.EnergyHatches.isLikelyEnergyHatchPath("cover_energy_detector"));
    }

    @Test
    void testThermalDynamoExactCategoryAndIconMatching() {
        ApiModelNode stirlingNode = ApiModelNode.create("Stirling", 100.0, 40.0, ApiModelTypes.Voltage.LV);
        stirlingNode.setRecipeCategoryId(ResourceLocation.tryParse("thermal:stirling_fuel"));
        Assertions.assertTrue(CompatThermal.Augments.isDynamoNode(stirlingNode));

        ApiModelNode magmaticNode = ApiModelNode.create("Magmatic", 100.0, 40.0, ApiModelTypes.Voltage.LV);
        magmaticNode.setMachineIcon(ResourceLocation.tryParse("thermal:dynamo_magmatic"));
        Assertions.assertTrue(CompatThermal.Augments.isDynamoNode(magmaticNode));

        ApiModelNode chemicalNode = ApiModelNode.create("Biofuel Mixer Unit", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        chemicalNode.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:chemical_reactor"));
        chemicalNode.setMachineIcon(ResourceLocation.tryParse("gtceu:chemical_reactor"));
        Assertions.assertFalse(CompatThermal.Augments.isDynamoNode(chemicalNode));

        ApiModelNode gtNode = ApiModelNode.create("Dynamo Test Bench", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        gtNode.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:assembler"));
        Assertions.assertFalse(CompatThermal.Augments.isDynamoNode(gtNode));
    }

    @Test
    void testThermalDynamoAndBoilerRecipeDeterministicChecks() {
        DummyThermalFuelRecipe fuelRecipe = new DummyThermalFuelRecipe();
        Assertions.assertTrue(CompatThermal.Augments.isDynamoRecipe(fuelRecipe));

        DummyBoilingRecipe boilingRecipe = new DummyBoilingRecipe();
        Assertions.assertTrue(CompatThermal.Augments.isBoilerRecipe(boilingRecipe));

        DummyUnrelatedRecipe unrelatedRecipe = new DummyUnrelatedRecipe();
        Assertions.assertFalse(CompatThermal.Augments.isDynamoRecipe(unrelatedRecipe));
        Assertions.assertFalse(CompatThermal.Augments.isBoilerRecipe(unrelatedRecipe));
    }

    @Test
    void testCreateSequencedAssemblyExactMatchingWithoutHeuristics() {
        DeployerApplicationRecipe deployerRecipe = new DeployerApplicationRecipe();
        ResourceLocation deployerIcon = CompatCreate.Sequenced.extractStepMachineIcon(deployerRecipe);
        Assertions.assertEquals(ResourceLocation.tryParse("create:deployer"), deployerIcon);

        FillingRecipe fillingRecipe = new FillingRecipe();
        ResourceLocation spoutIcon = CompatCreate.Sequenced.extractStepMachineIcon(fillingRecipe);
        Assertions.assertEquals(ResourceLocation.tryParse("create:spout"), spoutIcon);

        PressingRecipe pressingRecipe = new PressingRecipe();
        ResourceLocation pressIcon = CompatCreate.Sequenced.extractStepMachineIcon(pressingRecipe);
        Assertions.assertEquals(ResourceLocation.tryParse("create:mechanical_press"), pressIcon);

        CuttingRecipe cuttingRecipe = new CuttingRecipe();
        ResourceLocation sawIcon = CompatCreate.Sequenced.extractStepMachineIcon(cuttingRecipe);
        Assertions.assertEquals(ResourceLocation.tryParse("create:mechanical_saw"), sawIcon);

        DummyUnknownRecipe unknownRecipe = new DummyUnknownRecipe();
        ResourceLocation fallbackIcon = CompatCreate.Sequenced.extractStepMachineIcon(unknownRecipe);
        Assertions.assertEquals(ResourceLocation.tryParse("create:deployer"), fallbackIcon);
    }

    @Test
    void testMultiblockMachineInspectorDeterministicThreadingDetection() {
        DummyThreadingMachineDef defWithModifier = new DummyThreadingMachineDef(new ThreadingMachineRecipeModifier());
        Assertions.assertTrue(ApiCatalogMultiblocks.Inspector.hasThreadingModifier(DummyThreadingMachineDef.class, defWithModifier));

        DummyThreadingMachineDef defWithInnerModifier = new DummyThreadingMachineDef(new StartRecipeModifiers.Threading());
        Assertions.assertTrue(ApiCatalogMultiblocks.Inspector.hasThreadingModifier(DummyThreadingMachineDef.class, defWithInnerModifier));

        DummyThreadingMachineDef defWithList = new DummyThreadingMachineDef(List.of(new ThreadingMachineRecipeModifier()));
        Assertions.assertTrue(ApiCatalogMultiblocks.Inspector.hasThreadingModifier(DummyThreadingMachineDef.class, defWithList));

        DummyThreadingMachineDef defWithToStringTrick = new DummyThreadingMachineDef(new NonThreadingModifier());
        Assertions.assertFalse(ApiCatalogMultiblocks.Inspector.hasThreadingModifier(DummyThreadingMachineDef.class, defWithToStringTrick));

        Assertions.assertTrue(ApiCatalogMultiblocks.Inspector.isThreadingMachineClass(StarTThreadingCapableMachine.class));
        Assertions.assertFalse(ApiCatalogMultiblocks.Inspector.isThreadingMachineClass(NormalMachineClass.class));
    }

    @Test
    void testStarTMaintenanceHatchExactIdMatching() {
        ResourceLocation validHatch = ResourceLocation.tryParse("start_core:sterile_cleaning_maintenance_hatch");
        ApiCatalogAddon addon = CompatStart.Crawler.parseStarTMaintenanceHatch(ItemStack.EMPTY, validHatch);
        Assertions.assertNotNull(addon);
        Assertions.assertEquals(ApiCatalogAddon.Category.MAINTENANCE, addon.getCategory());

        ResourceLocation fakeHatch = ResourceLocation.tryParse("start_core:maintenance_pipe_casing");
        ApiCatalogAddon fakeAddon = CompatStart.Crawler.parseStarTMaintenanceHatch(ItemStack.EMPTY, fakeHatch);
        Assertions.assertNull(fakeAddon);
    }

    private static class DeployerApplicationRecipe {}
    private static class FillingRecipe {}
    private static class PressingRecipe {}
    private static class CuttingRecipe {}
    private static class DummyUnknownRecipe {}

    public static class DummyThermalFuelRecipe {}
    public static class DummyBoilingRecipe {}
    public static class DummyUnrelatedRecipe {}

    public static class ThreadingMachineRecipeModifier {}

    public static class StartRecipeModifiers {
        public static class Threading {}
    }

    public static class NonThreadingModifier {
        @Override
        public String toString() {
            return "threading_machine_heuristic_string";
        }
    }

    public static class DummyThreadingMachineDef {
        private final Object modifiers;

        public DummyThreadingMachineDef(Object modifiers) {
            this.modifiers = modifiers;
        }

        public Object getRecipeModifiers() {
            return modifiers;
        }
    }

    public static class StarTThreadingCapableMachine {}
    public static class NormalMachineClass {}
}
