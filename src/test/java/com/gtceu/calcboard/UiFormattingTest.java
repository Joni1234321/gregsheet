package com.gtceu.calcboard;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Unit tests for UI state, Number & TimeUnit Formatting, ClientSearchFilter.Config, and i18n localization consistency.
 */
public class UiFormattingTest {

    @org.junit.jupiter.api.BeforeEach
    public void setUp() {
        com.gtceu.calcboard.ClientPrefs.getInstance().resetForTesting();
        com.gtceu.calcboard.ApiStorage.getInstance().resetToDefault();
        com.gtceu.calcboard.ClientGuiFormat.setActiveTimeUnit(com.gtceu.calcboard.ApiModelTypes.RateUnit.PER_SECOND);
        com.gtceu.calcboard.ClientGuiFormat.setActiveFluidUnitMode(com.gtceu.calcboard.ApiModelTypes.FluidUnit.AUTO);
    }

    @org.junit.jupiter.api.AfterEach
    public void tearDown() {
        com.gtceu.calcboard.ClientPrefs.getInstance().resetForTesting();
        com.gtceu.calcboard.ApiStorage.getInstance().resetToDefault();
        com.gtceu.calcboard.ClientGuiFormat.setActiveTimeUnit(com.gtceu.calcboard.ApiModelTypes.RateUnit.PER_SECOND);
        com.gtceu.calcboard.ClientGuiFormat.setActiveFluidUnitMode(com.gtceu.calcboard.ApiModelTypes.FluidUnit.AUTO);
    }

    @Test
    public void testTutorialStepEnumProperties() {
        Assertions.assertEquals(1, com.gtceu.calcboard.ClientTutorial.Step.STEP_1_ADD_RECIPE.getStepNumber());
        Assertions.assertEquals(2, com.gtceu.calcboard.ClientTutorial.Step.STEP_2_DRAG_TO_SEARCH.getStepNumber());
        Assertions.assertEquals(3, com.gtceu.calcboard.ClientTutorial.Step.STEP_3_JUNCTION.getStepNumber());
        Assertions.assertEquals(4, com.gtceu.calcboard.ClientTutorial.Step.STEP_4_SHIFT_WIRING.getStepNumber());
        Assertions.assertEquals(5, com.gtceu.calcboard.ClientTutorial.Step.STEP_5_JUNCTION_ETA.getStepNumber());
        Assertions.assertEquals(6, com.gtceu.calcboard.ClientTutorial.Step.STEP_6_MACHINE_SELECTOR.getStepNumber());
        Assertions.assertEquals(7, com.gtceu.calcboard.ClientTutorial.Step.STEP_7_MACHINE_CONFIG.getStepNumber());
        Assertions.assertEquals(8, com.gtceu.calcboard.ClientTutorial.Step.STEP_8_GROUP_FRAME.getStepNumber());
        Assertions.assertEquals(9, com.gtceu.calcboard.ClientTutorial.Step.STEP_9_COMPOUND_MODULE.getStepNumber());
        Assertions.assertEquals(10, com.gtceu.calcboard.ClientTutorial.Step.STEP_10_SHARED_MACHINE.getStepNumber());
        Assertions.assertEquals(11, com.gtceu.calcboard.ClientTutorial.Step.STEP_11_BOM_INSPECTION.getStepNumber());
        Assertions.assertEquals(12, com.gtceu.calcboard.ClientTutorial.Step.STEP_12_JUNCTION_SUPPLY.getStepNumber());
        Assertions.assertEquals(13, com.gtceu.calcboard.ClientTutorial.Step.STEP_13_FOLDER_BROWSER.getStepNumber());
        Assertions.assertEquals(14, com.gtceu.calcboard.ClientTutorial.Step.COMPLETED.getStepNumber());
    }

    @Test
    public void testBoardManagerWelcomePromptFlag() {
        ApiStorage mgr = ApiStorage.getInstance();
        mgr.setHasSeenWelcomePrompt(true);
        Assertions.assertTrue(mgr.hasSeenWelcomePrompt());

        mgr.setHasSeenWelcomePrompt(false);
        Assertions.assertFalse(mgr.hasSeenWelcomePrompt());
    }

    @Test
    public void testPowerDisplayModeConversions() {
        // LV (32V)
        Assertions.assertEquals("2A LV", ApiModelTypes.PowerDisplay.formatAmps(2.0, ApiModelTypes.Voltage.LV));
        Assertions.assertEquals("0.5A LV", ApiModelTypes.PowerDisplay.formatAmps(0.5, ApiModelTypes.Voltage.LV));
        Assertions.assertEquals("1.25A LV", ApiModelTypes.PowerDisplay.formatAmps(1.25, ApiModelTypes.Voltage.LV));

        // HV (512V)
        Assertions.assertEquals("1A HV", ApiModelTypes.PowerDisplay.formatAmps(1.0, ApiModelTypes.Voltage.HV));
        Assertions.assertEquals("5A HV", ApiModelTypes.PowerDisplay.formatAmps(5.0, ApiModelTypes.Voltage.HV));

        // Node card formatting in different modes
        ApiModelNode turbine = ApiModelNode.create("Gas Turbine", 100.0, 512.0, ApiModelTypes.Voltage.HV);
        turbine.setGenerator(true);

        String eutStr = ApiModelTypes.PowerDisplay.EUT.formatNodePower(turbine);
        Assertions.assertTrue(eutStr.contains("512.0 EU/t"));

        String ampsStr = ApiModelTypes.PowerDisplay.AMPS.formatNodePower(turbine);
        Assertions.assertTrue(ampsStr.contains("1.0A HV"));

        String bothStr = ApiModelTypes.PowerDisplay.BOTH.formatNodePower(turbine);
        Assertions.assertTrue(bothStr.contains("512.0 EU/t") && bothStr.contains("1A HV"));
    }

    @Test
    public void testSmallNumberPrecisionFormatting() {
        // Fluid rates: 0.05 mB/s, 0.005 mB/s must not become "0 mB/s"
        Assertions.assertEquals("0.05 mB/s", com.gtceu.calcboard.ClientRenderCard.formatRate(0.05, true));
        Assertions.assertEquals("0.005 mB/s", com.gtceu.calcboard.ClientRenderCard.formatRate(0.005, true));
        Assertions.assertEquals("0.25 mB/s", com.gtceu.calcboard.ClientRenderCard.formatRate(0.25, true));
        Assertions.assertEquals("0 mB/s", com.gtceu.calcboard.ClientRenderCard.formatRate(0.0, true));

        // Item rates: 0.005/s, 0.001/s must not become "0/s"
        Assertions.assertEquals("0.05/s", com.gtceu.calcboard.ClientRenderCard.formatRate(0.05, false));
        Assertions.assertEquals("0.005/s", com.gtceu.calcboard.ClientRenderCard.formatRate(0.005, false));
        Assertions.assertEquals("0.001/s", com.gtceu.calcboard.ClientRenderCard.formatRate(0.001, false));
        Assertions.assertEquals("0/s", com.gtceu.calcboard.ClientRenderCard.formatRate(0.0, false));

        // Compact number
        Assertions.assertEquals("0.005", com.gtceu.calcboard.ClientRenderCard.formatCompactNumber(0.005));
        Assertions.assertEquals("0.0005", com.gtceu.calcboard.ClientRenderCard.formatCompactNumber(0.0005));

        // Scientific E-notation for extremely small numbers (< 0.0001)
        Assertions.assertEquals("1.01E-24", com.gtceu.calcboard.ClientRenderCard.formatCompactNumber(1.01e-24));
        Assertions.assertEquals("5E-5", com.gtceu.calcboard.ClientRenderCard.formatCompactNumber(0.00005));
        Assertions.assertEquals("1.25E-6/s", com.gtceu.calcboard.ClientRenderCard.formatRate(1.25e-6, false));
        Assertions.assertEquals("1.01E-24 mB/s", com.gtceu.calcboard.ClientRenderCard.formatRate(1.01e-24, true));

        // Small amperes with E-notation
        Assertions.assertEquals("0.004A LV", ApiModelTypes.PowerDisplay.formatAmps(0.004, ApiModelTypes.Voltage.LV));
        Assertions.assertEquals("1.01E-24A LV", ApiModelTypes.PowerDisplay.formatAmps(1.01e-24, ApiModelTypes.Voltage.LV));

        // High SI Prefixes (k, M, G, T, P, E, Z, Y)
        Assertions.assertEquals("1.5k", com.gtceu.calcboard.ClientGuiFormat.formatCompactNumber(1500));
        Assertions.assertEquals("2.5M", com.gtceu.calcboard.ClientGuiFormat.formatCompactNumber(2_500_000));
        Assertions.assertEquals("3.5G", com.gtceu.calcboard.ClientGuiFormat.formatCompactNumber(3_500_000_000.0));
        Assertions.assertEquals("11.8T", com.gtceu.calcboard.ClientGuiFormat.formatCompactNumber(11_796_470_000_000.0));
        Assertions.assertEquals("5.2P", com.gtceu.calcboard.ClientGuiFormat.formatCompactNumber(5.2e15));
        Assertions.assertEquals("8E", com.gtceu.calcboard.ClientGuiFormat.formatCompactNumber(8.0e18));
        Assertions.assertEquals("9.1Z", com.gtceu.calcboard.ClientGuiFormat.formatCompactNumber(9.1e21));
        Assertions.assertEquals("4.2Y", com.gtceu.calcboard.ClientGuiFormat.formatCompactNumber(4.2e24));
    }

    @Test
    public void testContinuousWireCollisionDetection() {
        float x1 = 100f, y1 = 100f;
        float x2 = 500f, y2 = 300f;

        Assertions.assertTrue(com.gtceu.calcboard.ClientRender.Connections.isPointNearBezier(x1, y1, x2, y2, 100, 100, 8.0));
        Assertions.assertTrue(com.gtceu.calcboard.ClientRender.Connections.isPointNearBezier(x1, y1, x2, y2, 500, 300, 8.0));

        for (int i = 0; i <= 50; i++) {
            float t = i / 50.0f;
            float it = 1.0f - t;
            float dx = Math.max(Math.abs(x2 - x1) * 0.5f, 40f);
            float cx1 = x1 + dx, cy1 = y1, cx2 = x2 - dx, cy2 = y2;
            float bx = it * it * it * x1 + 3 * it * it * t * cx1 + 3 * it * t * t * cx2 + t * t * t * x2;
            float by = it * it * it * y1 + 3 * it * it * t * cy1 + 3 * it * t * t * cy2 + t * t * t * y2;

            Assertions.assertTrue(com.gtceu.calcboard.ClientRender.Connections.isPointNearBezier(x1, y1, x2, y2, bx, by, 8.0),
                    "Collision detection must succeed at t=" + t);
        }

        Assertions.assertFalse(com.gtceu.calcboard.ClientRender.Connections.isPointNearBezier(x1, y1, x2, y2, 100, 500, 8.0));
        Assertions.assertFalse(com.gtceu.calcboard.ClientRender.Connections.isPointNearBezier(x1, y1, x2, y2, 800, 100, 8.0));
    }

    @Test
    public void testBoardManagerPowerDisplayModeCycling() {
        ApiStorage mgr = ApiStorage.getInstance();
        mgr.setPowerDisplayMode(ApiModelTypes.PowerDisplay.EUT);
        Assertions.assertEquals(ApiModelTypes.PowerDisplay.EUT, mgr.getPowerDisplayMode());

        ApiModelTypes.PowerDisplay m1 = mgr.cyclePowerDisplayMode();
        Assertions.assertEquals(ApiModelTypes.PowerDisplay.AMPS, m1);

        ApiModelTypes.PowerDisplay m2 = mgr.cyclePowerDisplayMode();
        Assertions.assertEquals(ApiModelTypes.PowerDisplay.BOTH, m2);

        ApiModelTypes.PowerDisplay m3 = mgr.cyclePowerDisplayMode();
        Assertions.assertEquals(ApiModelTypes.PowerDisplay.EUT, m3);

        double largeEUt = 18_186_905_076_480.0;
        String formattedSummary = ApiModelTypes.PowerDisplay.EUT.formatSummaryPower(largeEUt, ApiModelTypes.Voltage.UEV);
        Assertions.assertTrue(formattedSummary.contains("18.2T EU/t") || formattedSummary.contains("18.19T EU/t") || formattedSummary.contains("18.18T EU/t"));
    }

    @Test
    public void testTagAlternativesAndAutoMatching() {
        ApiModelRecipe.Stack input = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:diesel"), "Diesel", 1000, 1.0);
        input.addAlternative(ResourceLocation.tryParse("gtceu:bio_diesel"));
        input.addAlternative(ResourceLocation.tryParse("thermal:refined_fuel"));

        Assertions.assertTrue(input.hasAlternatives());
        Assertions.assertEquals(3, input.getAlternatives().size());
        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:diesel"), input.getId());

        input.cycleAlternative(1);
        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:bio_diesel"), input.getId());

        ApiModelRecipe.Stack bioDieselOutput = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:bio_diesel"), "Bio Diesel", 1000, 1.0);
        Assertions.assertTrue(input.matchesOrAlternative(bioDieselOutput));

        input.selectAlternative(bioDieselOutput.getId());
        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:bio_diesel"), input.getId());
        Assertions.assertTrue(input.equals(bioDieselOutput));
    }

    @Test
    public void testDuplicateOutputsWithDifferentChances() {
        ApiModelNode greenhouse = ApiModelNode.create("Crop Greenhouse", 600.0, 15.0, ApiModelTypes.Voltage.LV);
        greenhouse.setMachineCount(1.0);
        greenhouse.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:potato"), "Potato", 16.0, 1.0));
        greenhouse.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:potato"), "Potato", 8.0, 0.5));

        ApiModelGraph graph = new ApiModelGraph();
        graph.addNode(greenhouse);

        ApiSolver.PortFlowStats stats0 = graph.getOutputPortStats(greenhouse, 0);
        ApiSolver.PortFlowStats stats1 = graph.getOutputPortStats(greenhouse, 1);

        Assertions.assertEquals(16.0 / 30.0, stats0.requiredOrProducedRate(), 0.001);
        Assertions.assertEquals(4.0 / 30.0, stats1.requiredOrProducedRate(), 0.001);
        Assertions.assertNotEquals(stats0.requiredOrProducedRate(), stats1.requiredOrProducedRate());
    }

    @Test
    public void testDummyConditionMarkerFiltering() {
        Assertions.assertTrue(com.gtceu.calcboard.ApiUtil.RecipeConversion.isDummyConditionMarker(ResourceLocation.tryParse("gtceu:overworld_marker")));
        Assertions.assertTrue(com.gtceu.calcboard.ApiUtil.RecipeConversion.isDummyConditionMarker(ResourceLocation.tryParse("gtceu:nether_marker")));
        Assertions.assertTrue(com.gtceu.calcboard.ApiUtil.RecipeConversion.isDummyConditionMarker(ResourceLocation.tryParse("gtceu:the_end_marker")));
        Assertions.assertTrue(com.gtceu.calcboard.ApiUtil.RecipeConversion.isDummyConditionMarker(ResourceLocation.tryParse("gtceu:dimension_marker")));
        Assertions.assertTrue(com.gtceu.calcboard.ApiUtil.RecipeConversion.isDummyConditionMarker(ResourceLocation.tryParse("gtceu:biome_marker")));
        Assertions.assertTrue(com.gtceu.calcboard.ApiUtil.RecipeConversion.isDummyConditionMarker(ResourceLocation.tryParse("gtceu:altitude_marker")));
        Assertions.assertTrue(com.gtceu.calcboard.ApiUtil.RecipeConversion.isDummyConditionMarker(ResourceLocation.tryParse("start_core:abydos_marker")));
        Assertions.assertTrue(com.gtceu.calcboard.ApiUtil.RecipeConversion.isDummyConditionMarker(ResourceLocation.tryParse("sgjourney:chulak_marker")));
        Assertions.assertTrue(com.gtceu.calcboard.ApiUtil.RecipeConversion.isDummyConditionMarker(ResourceLocation.tryParse("kubejs:custom_planet_marker")));

        Assertions.assertFalse(com.gtceu.calcboard.ApiUtil.RecipeConversion.isDummyConditionMarker(ResourceLocation.tryParse("gtceu:programmed_circuit")));
        Assertions.assertFalse(com.gtceu.calcboard.ApiUtil.RecipeConversion.isDummyConditionMarker(ResourceLocation.tryParse("gtceu:integrated_circuit")));
        Assertions.assertFalse(com.gtceu.calcboard.ApiUtil.RecipeConversion.isDummyConditionMarker(ResourceLocation.tryParse("minecraft:potato")));
        Assertions.assertFalse(com.gtceu.calcboard.ApiUtil.RecipeConversion.isDummyConditionMarker(ResourceLocation.tryParse("gtceu:lv_electric_motor")));
        Assertions.assertFalse(com.gtceu.calcboard.ApiUtil.RecipeConversion.isDummyConditionMarker(ResourceLocation.tryParse("gtceu:enderium_ingot")));
        Assertions.assertFalse(com.gtceu.calcboard.ApiUtil.RecipeConversion.isDummyConditionMarker(ResourceLocation.tryParse("minecraft:ender_pearl")));
        Assertions.assertFalse(com.gtceu.calcboard.ApiUtil.RecipeConversion.isDummyConditionMarker(ResourceLocation.tryParse("minecraft:end_stone")));
        Assertions.assertFalse(com.gtceu.calcboard.ApiUtil.RecipeConversion.isDummyConditionMarker(ResourceLocation.tryParse("thermal:enderium_dust")));
        Assertions.assertFalse(com.gtceu.calcboard.ApiUtil.RecipeConversion.isDummyConditionMarker(ResourceLocation.tryParse("create:blender")));
    }

    @Test
    public void testConnectedRateFormattingPlusMinusWithoutDoubleSlash() {
        String inSurplus = com.gtceu.calcboard.ClientGuiFormat.formatConnectedInput(3_480_000, 3_200_000, false, false);
        Assertions.assertTrue(inSurplus.contains("+3.48M"));
        Assertions.assertTrue(inSurplus.contains("-3.2M/s"));
        Assertions.assertTrue(inSurplus.contains("+"));
        Assertions.assertFalse(inSurplus.contains("/3.2M/s"));

        String inDeficit = com.gtceu.calcboard.ClientGuiFormat.formatConnectedInput(2_500_000, 3_200_000, false, true);
        Assertions.assertTrue(inDeficit.contains("+2.5M"));
        Assertions.assertTrue(inDeficit.contains("-3.2M/s"));
        Assertions.assertTrue(inDeficit.contains("⚠"));

        String outSurplus = com.gtceu.calcboard.ClientGuiFormat.formatConnectedOutput(3_200_000, 2_000_000, true, false);
        Assertions.assertTrue(outSurplus.contains("+3.2k"));
        Assertions.assertTrue(outSurplus.contains("-2k B/s"));
        Assertions.assertTrue(outSurplus.contains("+"));
        Assertions.assertFalse(outSurplus.contains("/2"));

        String outDeficit = com.gtceu.calcboard.ClientGuiFormat.formatConnectedOutput(3_200_000, 4_500_000, true, true);
        Assertions.assertTrue(outDeficit.contains("+3.2k"));
        Assertions.assertTrue(outDeficit.contains("-4.5k B/s"));
        Assertions.assertTrue(outDeficit.contains("⚠"));
    }

    @Test
    public void testRecipeFilterConfigAndCategoryDiscovery() {
        ClientSearchFilter.Config config = ClientSearchFilter.Config.getInstance();
        config.resetDefaults();

        Assertions.assertTrue(config.isCategoryExcluded("gtceu:world_interaction"));
        Assertions.assertTrue(config.isCategoryExcluded("world_interaction"));
        Assertions.assertTrue(config.isCategoryExcluded("gtceu:fluid_canning"));
        Assertions.assertTrue(config.isCategoryExcluded("gtceu:fluid_encapsulation"));
        Assertions.assertFalse(config.isCategoryExcluded("gtceu:chemical_reactor"));

        config.setCategoryExcluded("gtceu:chemical_reactor", true);
        Assertions.assertTrue(config.isCategoryExcluded("gtceu:chemical_reactor"));
        Assertions.assertTrue(config.isCategoryExcluded("chemical_reactor"));
        config.setCategoryExcluded("gtceu:chemical_reactor", false);
        Assertions.assertFalse(config.isCategoryExcluded("gtceu:chemical_reactor"));
        Assertions.assertFalse(config.isCategoryExcluded("chemical_reactor"));

        // Test path-only exclusion matching namespace ID
        config.setCategoryExcluded("ore_processing_diagram", true);
        Assertions.assertTrue(config.isCategoryExcluded("ore_processing_diagram"));
        Assertions.assertTrue(config.isCategoryExcluded("gtceu:ore_processing_diagram"));
        config.setCategoryExcluded("ore_processing_diagram", false);
        Assertions.assertFalse(config.isCategoryExcluded("ore_processing_diagram"));
        Assertions.assertFalse(config.isCategoryExcluded("gtceu:ore_processing_diagram"));

        // Test listener
        boolean[] listenerFired = new boolean[]{false};
        Runnable listener = () -> listenerFired[0] = true;
        config.addChangeListener(listener);
        config.setCategoryExcluded("test_cat", true);
        Assertions.assertTrue(listenerFired[0]);
        config.removeChangeListener(listener);
        config.setCategoryExcluded("test_cat", false);

        ApiModelRecipe.Searchable r1 = new ApiModelRecipe.Searchable(
                new Object(), "Reaction 1", "gtceu", "chemical_reactor", "Chemical Reactor",
                "", ""
        );
        ApiModelRecipe.Searchable r2 = new ApiModelRecipe.Searchable(
                new Object(), "Reaction 2", "gtceu", "chemical_reactor", "Chemical Reactor",
                "", ""
        );
        ApiModelRecipe.Searchable r3 = new ApiModelRecipe.Searchable(
                new Object(), "Distillation 1", "gtceu", "distillation_tower", "Distillation Tower",
                "", ""
        );

        var discovered = ClientSearch.discoverCategories(List.of(r1, r2, r3));
        Assertions.assertEquals(2, discovered.size());
        Assertions.assertEquals(2, discovered.get("chemical_reactor").count());
        Assertions.assertEquals("Chemical Reactor", discovered.get("chemical_reactor").displayName());
        Assertions.assertEquals(1, discovered.get("distillation_tower").count());
        Assertions.assertEquals("Distillation Tower", discovered.get("distillation_tower").displayName());

        config.resetDefaults();
    }

    @Test
    public void testRateTimeUnitScaling() {
        try {
            com.gtceu.calcboard.ClientGuiFormat.setActiveTimeUnit(ApiModelTypes.RateUnit.PER_SECOND);
            Assertions.assertEquals("50 mB/s", com.gtceu.calcboard.ClientGuiFormat.formatRate(50.0, true));
            Assertions.assertEquals("10/s", com.gtceu.calcboard.ClientGuiFormat.formatRate(10.0, false));
            Assertions.assertEquals("1.5k B/s", com.gtceu.calcboard.ClientGuiFormat.formatRate(1_500_000.0, true));

            com.gtceu.calcboard.ClientGuiFormat.setActiveTimeUnit(ApiModelTypes.RateUnit.PER_TICK);
            Assertions.assertEquals("2.5 mB/t", com.gtceu.calcboard.ClientGuiFormat.formatRate(50.0, true));
            Assertions.assertEquals("0.5/t", com.gtceu.calcboard.ClientGuiFormat.formatRate(10.0, false));
            Assertions.assertEquals("75 B/t", com.gtceu.calcboard.ClientGuiFormat.formatRate(1_500_000.0, true));

            com.gtceu.calcboard.ClientGuiFormat.setActiveTimeUnit(ApiModelTypes.RateUnit.PER_MINUTE);
            Assertions.assertEquals("3 B/min", com.gtceu.calcboard.ClientGuiFormat.formatRate(50.0, true));
            Assertions.assertEquals("600/min", com.gtceu.calcboard.ClientGuiFormat.formatRate(10.0, false));

            com.gtceu.calcboard.ClientGuiFormat.setActiveTimeUnit(ApiModelTypes.RateUnit.PER_HOUR);
            Assertions.assertEquals("180 B/h", com.gtceu.calcboard.ClientGuiFormat.formatRate(50.0, true));
            Assertions.assertEquals("36k/h", com.gtceu.calcboard.ClientGuiFormat.formatRate(10.0, false));

            com.gtceu.calcboard.ClientGuiFormat.setActiveTimeUnit(ApiModelTypes.RateUnit.PER_DAY);
            Assertions.assertEquals("4.32k B/d", com.gtceu.calcboard.ClientGuiFormat.formatRate(50.0, true));
            Assertions.assertEquals("864k/d", com.gtceu.calcboard.ClientGuiFormat.formatRate(10.0, false));

            String inPerDay = com.gtceu.calcboard.ClientGuiFormat.formatConnectedInput(10.0, 10.0, false, false);
            Assertions.assertTrue(inPerDay.contains("864k/d"));

            String exactPerMin = com.gtceu.calcboard.ClientGuiFormat.formatExactRate(50.0, true);
            Assertions.assertTrue(exactPerMin.contains("4,320 B/d") || exactPerMin.contains("4,320.00 B/d"));

            Assertions.assertEquals(ApiModelTypes.RateUnit.PER_RECIPE, ApiModelTypes.RateUnit.PER_DAY.next());
            Assertions.assertEquals(ApiModelTypes.RateUnit.PER_TICK, ApiModelTypes.RateUnit.PER_RECIPE.next());
            Assertions.assertEquals(ApiModelTypes.RateUnit.PER_SECOND, ApiModelTypes.RateUnit.PER_TICK.next());
        } finally {
            com.gtceu.calcboard.ClientGuiFormat.setActiveTimeUnit(ApiModelTypes.RateUnit.PER_SECOND);
        }
    }

    @Test
    public void testBoardManagerTimeUnitDirectReflection() {
        try {
            ApiStorage.getInstance().setTimeUnit(ApiModelTypes.RateUnit.PER_MINUTE);
            Assertions.assertEquals("3 B/min", ClientGuiFormat.formatRate(50.0, true));
            Assertions.assertEquals("600/min", ClientGuiFormat.formatRate(10.0, false));

            ApiStorage.getInstance().setTimeUnit(ApiModelTypes.RateUnit.PER_TICK);
            Assertions.assertEquals("2.5 mB/t", ClientGuiFormat.formatRate(50.0, true));
            Assertions.assertEquals("0.5/t", ClientGuiFormat.formatRate(10.0, false));
        } finally {
            ApiStorage.getInstance().setTimeUnit(ApiModelTypes.RateUnit.PER_SECOND);
            ClientGuiFormat.setActiveTimeUnit(ApiModelTypes.RateUnit.PER_SECOND);
        }
    }

    @Test
    public void testRecipeBatchModeFormatting() {
        try {
            ClientGuiFormat.setActiveTimeUnit(ApiModelTypes.RateUnit.PER_RECIPE);

            // 1. Exact amount matching for integer mB (e.g. 288 mB)
            Assertions.assertEquals("288 mB", ClientGuiFormat.formatRate(288.0, true));
            Assertions.assertEquals("288 mB", ClientGuiFormat.formatExactRate(288.0, true));

            boolean[] hiddenRef = new boolean[]{false};
            String normalTooltip = com.gtceu.calcboard.ClientRenderTooltips.Board.formatPortRate(288.0, true, false, hiddenRef);
            Assertions.assertEquals("288 mB", normalTooltip);
            Assertions.assertFalse(hiddenRef[0], "Identical compact and exact rates must not trigger shift-exact hint");

            String shiftTooltip = com.gtceu.calcboard.ClientRenderTooltips.Board.formatPortRate(288.0, true, true, hiddenRef);
            Assertions.assertEquals("288 mB", shiftTooltip, "Shift tooltip must remain clean without duplicate parenthesis or 1x suffix");

            // 2. Exact item amounts
            Assertions.assertEquals("4", ClientGuiFormat.formatRate(4.0, false));
            Assertions.assertEquals("4", ClientGuiFormat.formatExactRate(4.0, false));

            // 3. Large amounts where compact differs from exact (e.g. thousand separator)
            Assertions.assertEquals("10000 B", ClientGuiFormat.formatRate(10_000_000.0, true));
            Assertions.assertEquals("10,000 B", ClientGuiFormat.formatExactRate(10_000_000.0, true));

            boolean[] largeHiddenRef = new boolean[]{false};
            String largeNormal = com.gtceu.calcboard.ClientRenderTooltips.Board.formatPortRate(10_000_000.0, true, false, largeHiddenRef);
            Assertions.assertEquals("10000 B", largeNormal);
            Assertions.assertTrue(largeHiddenRef[0], "Differing compact rate must trigger shift hint");

            String largeShift = com.gtceu.calcboard.ClientRenderTooltips.Board.formatPortRate(10_000_000.0, true, true, largeHiddenRef);
            Assertions.assertEquals("10000 B §8(10,000 B)", largeShift);
        } finally {
            ClientGuiFormat.setActiveTimeUnit(ApiModelTypes.RateUnit.PER_SECOND);
        }
    }

    private Map<String, JsonObject> loadAllLanguageFiles() throws Exception {
        java.nio.file.Path langDir = java.nio.file.Paths.get("src/main/resources/assets/gtcalcboard/lang");
        Assertions.assertTrue(java.nio.file.Files.exists(langDir) && java.nio.file.Files.isDirectory(langDir), "Lang directory must exist!");

        Map<String, JsonObject> langJsons = new TreeMap<>();
        try (var stream = java.nio.file.Files.list(langDir)) {
            stream.filter(p -> p.toString().endsWith(".json")).forEach(p -> {
                String fileName = p.getFileName().toString();
                try {
                    JsonObject json = JsonParser.parseString(java.nio.file.Files.readString(p)).getAsJsonObject();
                    langJsons.put(fileName, json);
                } catch (Exception e) {
                    Assertions.fail("Failed to parse JSON for language file: " + fileName, e);
                }
            });
        }
        Assertions.assertTrue(langJsons.containsKey("en_us.json"), "en_us.json must exist as baseline!");
        return langJsons;
    }

    @Test
    public void testI18nCompletenessAndConsistency() throws Exception {
        Map<String, JsonObject> langJsons = loadAllLanguageFiles();
        JsonObject enJson = langJsons.get("en_us.json");
        Set<String> enKeys = new TreeSet<>(enJson.keySet());

        for (Map.Entry<String, JsonObject> entry : langJsons.entrySet()) {
            String langFileName = entry.getKey();
            if ("en_us.json".equals(langFileName)) continue;

            JsonObject otherJson = entry.getValue();
            Set<String> otherKeys = new TreeSet<>(otherJson.keySet());

            Set<String> missingInOther = new TreeSet<>(enKeys);
            missingInOther.removeAll(otherKeys);

            Set<String> extraInOther = new TreeSet<>(otherKeys);
            extraInOther.removeAll(enKeys);

            Assertions.assertTrue(missingInOther.isEmpty(),
                    "Keys present in en_us.json but missing in " + langFileName + ": " + missingInOther);
            Assertions.assertTrue(extraInOther.isEmpty(),
                    "Keys present in " + langFileName + " but not in en_us.json: " + extraInOther);

            for (String key : enKeys) {
                String enVal = enJson.get(key).getAsString();
                String otherVal = otherJson.get(key).getAsString();

                int enTokens = countFormatTokens(enVal);
                int otherTokens = countFormatTokens(otherVal);

                Assertions.assertEquals(enTokens, otherTokens,
                        "Format token (%s, %d, etc) count mismatch for key '" + key + "' in " + langFileName + ". EN: " + enVal + " | " + langFileName + ": " + otherVal);
            }
        }
    }

    @Test
    public void testCodeKeysAllPresentInLanguageFiles() throws Exception {
        Map<String, JsonObject> langJsons = loadAllLanguageFiles();

        Set<String> codeKeys = new TreeSet<>();
        java.util.regex.Pattern transPattern = java.util.regex.Pattern.compile("translatable\\(\\s*\"(gui\\.gtcalcboard\\.[^\"]+|message\\.gtcalcboard\\.[^\"]+|item\\.gtcalcboard\\.[^\"]+|block\\.gtcalcboard\\.[^\"]+)\"");
        java.util.regex.Pattern toolbarDefPattern = java.util.regex.Pattern.compile("new\\s+ToolbarButtonDef\\(\\s*\"([a-zA-Z0-9_]+)\"");
        java.util.regex.Pattern hotkeyHudPattern = java.util.regex.Pattern.compile("\"(gui\\.gtcalcboard\\.hotkey_hud\\.[^\"]+)\"");

        Map<String, String> keyToSource = new TreeMap<>();

        try (var stream = java.nio.file.Files.walk(java.nio.file.Paths.get("src/main/java"))) {
            stream.filter(p -> p.toString().endsWith(".java")).forEach(p -> {
                try {
                    String content = java.nio.file.Files.readString(p);
                    var m1 = transPattern.matcher(content);
                    while (m1.find()) {
                        String k = m1.group(1);
                        codeKeys.add(k);
                        keyToSource.put(k, p.toString());
                    }
                    var m2 = toolbarDefPattern.matcher(content);
                    while (m2.find()) {
                        String k = "gui.gtcalcboard.tooltip.btn_" + m2.group(1);
                        codeKeys.add(k);
                        keyToSource.put(k, p.toString());
                    }
                    var m3 = hotkeyHudPattern.matcher(content);
                    while (m3.find()) {
                        String k = m3.group(1);
                        codeKeys.add(k);
                        keyToSource.put(k, p.toString());
                    }
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
        }

        for (Map.Entry<String, JsonObject> entry : langJsons.entrySet()) {
            String langFileName = entry.getKey();
            JsonObject langJson = entry.getValue();
            Set<String> missing = new TreeSet<>();

            for (String key : codeKeys) {
                if (!langJson.has(key)) {
                    missing.add(key + " (from " + keyToSource.get(key) + ")");
                }
            }

            Assertions.assertTrue(missing.isEmpty(),
                    "Code translation keys missing in " + langFileName + ":\n" + String.join("\n", missing));
        }
    }

    private int countFormatTokens(String s) {
        if (s == null) return 0;
        int count = 0;
        int idx = 0;
        while ((idx = s.indexOf('%', idx)) != -1) {
            if (idx + 1 < s.length()) {
                char c = s.charAt(idx + 1);
                if (c == 's' || c == 'd' || c == 'f' || c == 'x') {
                    count++;
                }
            }
            idx++;
        }
        return count;
    }

    @Test
    public void testFontScaleCycleAndProperties() {
        var mini = com.gtceu.calcboard.ClientDialogMachine.FontScale.MINI;
        var compact = com.gtceu.calcboard.ClientDialogMachine.FontScale.COMPACT;
        var normal = com.gtceu.calcboard.ClientDialogMachine.FontScale.NORMAL;
        var large = com.gtceu.calcboard.ClientDialogMachine.FontScale.LARGE;
        var huge = com.gtceu.calcboard.ClientDialogMachine.FontScale.HUGE;

        Assertions.assertEquals(0.75f, mini.getScale(), 0.001f);
        Assertions.assertEquals("0.75x", mini.getLabel());
        Assertions.assertEquals("gui.gtcalcboard.font_scale.mini", mini.getTranslationKey());

        Assertions.assertEquals(0.85f, compact.getScale(), 0.001f);
        Assertions.assertEquals("0.85x", compact.getLabel());
        Assertions.assertEquals("gui.gtcalcboard.font_scale.compact", compact.getTranslationKey());

        Assertions.assertEquals(1.0f, normal.getScale(), 0.001f);
        Assertions.assertEquals("1.0x", normal.getLabel());
        Assertions.assertEquals("gui.gtcalcboard.font_scale.normal", normal.getTranslationKey());

        Assertions.assertEquals(1.15f, large.getScale(), 0.001f);
        Assertions.assertEquals("1.15x", large.getLabel());
        Assertions.assertEquals("gui.gtcalcboard.font_scale.large", large.getTranslationKey());

        Assertions.assertEquals(1.30f, huge.getScale(), 0.001f);
        Assertions.assertEquals("1.30x", huge.getLabel());
        Assertions.assertEquals("gui.gtcalcboard.font_scale.huge", huge.getTranslationKey());

        // Forward cycling (next)
        Assertions.assertEquals(compact, mini.next());
        Assertions.assertEquals(normal, compact.next());
        Assertions.assertEquals(large, normal.next());
        Assertions.assertEquals(huge, large.next());
        Assertions.assertEquals(mini, huge.next());

        // Reverse cycling (previous)
        Assertions.assertEquals(huge, mini.previous());
        Assertions.assertEquals(large, huge.previous());
        Assertions.assertEquals(normal, large.previous());
        Assertions.assertEquals(compact, normal.previous());
        Assertions.assertEquals(mini, compact.previous());

        com.gtceu.calcboard.ClientDialogMachine.setFontScale(normal);
        Assertions.assertEquals(normal, com.gtceu.calcboard.ClientDialogMachine.getFontScale());

        com.gtceu.calcboard.ClientDialogMachine.cycleFontScale();
        Assertions.assertEquals(large, com.gtceu.calcboard.ClientDialogMachine.getFontScale());

        com.gtceu.calcboard.ClientDialogMachine.cycleFontScalePrevious();
        Assertions.assertEquals(normal, com.gtceu.calcboard.ClientDialogMachine.getFontScale());

        com.gtceu.calcboard.ClientDialogMachine.cycleFontScalePrevious();
        Assertions.assertEquals(compact, com.gtceu.calcboard.ClientDialogMachine.getFontScale());

        com.gtceu.calcboard.ClientDialogMachine.setFontScale(null);
        Assertions.assertEquals(normal, com.gtceu.calcboard.ClientDialogMachine.getFontScale());
    }

    @Test
    public void testFluidUnitModeEnumProperties() {
        Assertions.assertEquals("Auto", ApiModelTypes.FluidUnit.AUTO.getLabel());
        Assertions.assertEquals("gui.gtcalcboard.config.fluid_unit.auto", ApiModelTypes.FluidUnit.AUTO.getTranslationKey());
        Assertions.assertEquals("gui.gtcalcboard.config.fluid_unit.auto", ApiModelTypes.FluidUnit.AUTO.getLangKey());

        Assertions.assertEquals("mB", ApiModelTypes.FluidUnit.ALWAYS_MB.getLabel());
        Assertions.assertEquals("gui.gtcalcboard.config.fluid_unit.always_mb", ApiModelTypes.FluidUnit.ALWAYS_MB.getTranslationKey());
        Assertions.assertEquals("gui.gtcalcboard.config.fluid_unit.always_mb", ApiModelTypes.FluidUnit.ALWAYS_MB.getLangKey());

        Assertions.assertEquals("B", ApiModelTypes.FluidUnit.ALWAYS_B.getLabel());
        Assertions.assertEquals("gui.gtcalcboard.config.fluid_unit.always_b", ApiModelTypes.FluidUnit.ALWAYS_B.getTranslationKey());
        Assertions.assertEquals("gui.gtcalcboard.config.fluid_unit.always_b", ApiModelTypes.FluidUnit.ALWAYS_B.getLangKey());

        // Cycle next
        Assertions.assertEquals(ApiModelTypes.FluidUnit.ALWAYS_MB, ApiModelTypes.FluidUnit.AUTO.next());
        Assertions.assertEquals(ApiModelTypes.FluidUnit.ALWAYS_B, ApiModelTypes.FluidUnit.ALWAYS_MB.next());
        Assertions.assertEquals(ApiModelTypes.FluidUnit.AUTO, ApiModelTypes.FluidUnit.ALWAYS_B.next());
    }

    @Test
    public void testFluidUnitModeFormatting() {
        try {
            ClientGuiFormat.setActiveTimeUnit(ApiModelTypes.RateUnit.PER_SECOND);

            // 1. AUTO Mode
            ClientGuiFormat.setActiveFluidUnitMode(ApiModelTypes.FluidUnit.AUTO);
            Assertions.assertEquals("0 mB/s", ClientGuiFormat.formatRate(0.0, true));
            Assertions.assertEquals("0.5 mB/s", ClientGuiFormat.formatRate(0.5, true));
            Assertions.assertEquals("100 mB/s", ClientGuiFormat.formatRate(100.0, true));
            Assertions.assertEquals("1 B/s", ClientGuiFormat.formatRate(1000.0, true));
            Assertions.assertEquals("2.5 B/s", ClientGuiFormat.formatRate(2500.0, true));
            Assertions.assertEquals("50 B/s", ClientGuiFormat.formatRate(50_000.0, true));

            // 2. ALWAYS_MB Mode
            ClientGuiFormat.setActiveFluidUnitMode(ApiModelTypes.FluidUnit.ALWAYS_MB);
            Assertions.assertEquals("0 mB/s", ClientGuiFormat.formatRate(0.0, true));
            Assertions.assertEquals("0.5 mB/s", ClientGuiFormat.formatRate(0.5, true));
            Assertions.assertEquals("100 mB/s", ClientGuiFormat.formatRate(100.0, true));
            Assertions.assertEquals("1000 mB/s", ClientGuiFormat.formatRate(1000.0, true));
            Assertions.assertEquals("2500 mB/s", ClientGuiFormat.formatRate(2500.0, true));
            Assertions.assertEquals("50k mB/s", ClientGuiFormat.formatRate(50_000.0, true));
            Assertions.assertEquals("1.5M mB/s", ClientGuiFormat.formatRate(1_500_000.0, true));

            // 3. ALWAYS_B Mode
            ClientGuiFormat.setActiveFluidUnitMode(ApiModelTypes.FluidUnit.ALWAYS_B);
            Assertions.assertEquals("0 B/s", ClientGuiFormat.formatRate(0.0, true));
            Assertions.assertEquals("0.0005 B/s", ClientGuiFormat.formatRate(0.5, true));
            Assertions.assertEquals("0.1 B/s", ClientGuiFormat.formatRate(100.0, true));
            Assertions.assertEquals("1 B/s", ClientGuiFormat.formatRate(1000.0, true));
            Assertions.assertEquals("2.5 B/s", ClientGuiFormat.formatRate(2500.0, true));
            Assertions.assertEquals("50 B/s", ClientGuiFormat.formatRate(50_000.0, true));
            Assertions.assertEquals("1500 B/s", ClientGuiFormat.formatRate(1_500_000.0, true));
            Assertions.assertEquals("1.5M B/s", ClientGuiFormat.formatRate(1_500_000_000.0, true));
        } finally {
            ClientGuiFormat.setActiveFluidUnitMode(ApiModelTypes.FluidUnit.AUTO);
            ClientGuiFormat.setActiveTimeUnit(ApiModelTypes.RateUnit.PER_SECOND);
        }
    }

    @Test
    public void testFluidUnitModeWithTimeUnits() {
        try {
            // ALWAYS_MB with /t
            ClientGuiFormat.setActiveFluidUnitMode(ApiModelTypes.FluidUnit.ALWAYS_MB);
            ClientGuiFormat.setActiveTimeUnit(ApiModelTypes.RateUnit.PER_TICK);
            Assertions.assertEquals("50 mB/t", ClientGuiFormat.formatRate(1000.0, true));
            Assertions.assertEquals("2500 mB/t", ClientGuiFormat.formatRate(50_000.0, true));
            Assertions.assertEquals("25k mB/t", ClientGuiFormat.formatRate(500_000.0, true));

            // ALWAYS_B with /min
            ClientGuiFormat.setActiveFluidUnitMode(ApiModelTypes.FluidUnit.ALWAYS_B);
            ClientGuiFormat.setActiveTimeUnit(ApiModelTypes.RateUnit.PER_MINUTE);
            Assertions.assertEquals("60 B/min", ClientGuiFormat.formatRate(1000.0, true));
            Assertions.assertEquals("0.03 B/min", ClientGuiFormat.formatRate(0.5, true));

            // ALWAYS_B with /h
            ClientGuiFormat.setActiveTimeUnit(ApiModelTypes.RateUnit.PER_HOUR);
            Assertions.assertEquals("3600 B/h", ClientGuiFormat.formatRate(1000.0, true));
            Assertions.assertEquals("36k B/h", ClientGuiFormat.formatRate(10_000.0, true));
        } finally {
            ClientGuiFormat.setActiveFluidUnitMode(ApiModelTypes.FluidUnit.AUTO);
            ClientGuiFormat.setActiveTimeUnit(ApiModelTypes.RateUnit.PER_SECOND);
        }
    }

    @Test
    public void testFluidUnitModeConnectedAndExactFormatting() {
        try {
            ClientGuiFormat.setActiveTimeUnit(ApiModelTypes.RateUnit.PER_SECOND);

            // ALWAYS_MB: Connected input / output
            ClientGuiFormat.setActiveFluidUnitMode(ApiModelTypes.FluidUnit.ALWAYS_MB);
            String mbIn = ClientGuiFormat.formatConnectedInput(2500.0, 3000.0, true, true);
            Assertions.assertTrue(mbIn.contains("+2.5k"));
            Assertions.assertTrue(mbIn.contains("-3k mB/s"));
            Assertions.assertTrue(mbIn.contains("⚠"));

            String mbExact = ClientGuiFormat.formatExactRate(2500.0, true);
            Assertions.assertEquals("2,500.00 mB/s", mbExact);

            String mbBatch = ClientGuiFormat.formatBatchAmount(50_000.0, true);
            Assertions.assertEquals("50k mB", mbBatch);

            String mbEdit = ClientGuiFormat.formatEditAmount(5000.0, true);
            Assertions.assertEquals("5000mB", mbEdit);

            // ALWAYS_B: Connected input / output
            ClientGuiFormat.setActiveFluidUnitMode(ApiModelTypes.FluidUnit.ALWAYS_B);
            String bIn = ClientGuiFormat.formatConnectedInput(2500.0, 3000.0, true, false);
            Assertions.assertTrue(bIn.contains("+2.5"));
            Assertions.assertTrue(bIn.contains("-3 B/s"));

            String bExact = ClientGuiFormat.formatExactRate(2500.0, true);
            Assertions.assertTrue(bExact.contains("2.50 B/s") || bExact.contains("2.5 B/s"));

            String bBatch = ClientGuiFormat.formatBatchAmount(50_000.0, true);
            Assertions.assertEquals("50 B", bBatch);

            String bEdit = ClientGuiFormat.formatEditAmount(5000.0, true);
            Assertions.assertEquals("5B", bEdit);
        } finally {
            ClientGuiFormat.setActiveFluidUnitMode(ApiModelTypes.FluidUnit.AUTO);
            ClientGuiFormat.setActiveTimeUnit(ApiModelTypes.RateUnit.PER_SECOND);
        }
    }

    @Test
    public void testFluidUnitModePersistence() {
        ApiStorage mgr = ApiStorage.getInstance();
        mgr.setFluidUnitMode(ApiModelTypes.FluidUnit.AUTO);
        Assertions.assertEquals(ApiModelTypes.FluidUnit.AUTO, mgr.getFluidUnitMode());
        Assertions.assertEquals(ApiModelTypes.FluidUnit.AUTO, ClientGuiFormat.getActiveFluidUnitMode());

        ApiModelTypes.FluidUnit m1 = mgr.cycleFluidUnitMode();
        Assertions.assertEquals(ApiModelTypes.FluidUnit.ALWAYS_MB, m1);
        Assertions.assertEquals(ApiModelTypes.FluidUnit.ALWAYS_MB, ClientGuiFormat.getActiveFluidUnitMode());

        ApiModelTypes.FluidUnit m2 = mgr.cycleFluidUnitMode();
        Assertions.assertEquals(ApiModelTypes.FluidUnit.ALWAYS_B, m2);
        Assertions.assertEquals(ApiModelTypes.FluidUnit.ALWAYS_B, ClientGuiFormat.getActiveFluidUnitMode());

        ApiModelTypes.FluidUnit m3 = mgr.cycleFluidUnitMode();
        Assertions.assertEquals(ApiModelTypes.FluidUnit.AUTO, m3);
        Assertions.assertEquals(ApiModelTypes.FluidUnit.AUTO, ClientGuiFormat.getActiveFluidUnitMode());

        // Reset to default
        mgr.setFluidUnitMode(ApiModelTypes.FluidUnit.ALWAYS_B);
        mgr.resetToDefault();
        Assertions.assertEquals(ApiModelTypes.FluidUnit.AUTO, mgr.getFluidUnitMode());
        Assertions.assertEquals(ApiModelTypes.FluidUnit.AUTO, ClientGuiFormat.getActiveFluidUnitMode());
    }

    @Test
    public void testNoHardcodedKoreanInJavaSources() throws Exception {
        List<String> violations = new ArrayList<>();
        java.util.regex.Pattern stringLiteralPattern = java.util.regex.Pattern.compile("\"([^\"\\\\]*(?:\\\\.[^\"\\\\]*)*)\"");
        java.util.regex.Pattern koreanPattern = java.util.regex.Pattern.compile("[\\uAC00-\\uD7A3]");

        try (var stream = java.nio.file.Files.walk(java.nio.file.Paths.get("src/main/java"))) {
            stream.filter(p -> p.toString().endsWith(".java")).forEach(p -> {
                String fileName = p.getFileName().toString();
                // Allow search indexers and integration handlers to register Korean search keyword aliases
                if (fileName.equals("IntegrationEmi.java") || fileName.equals("IntegrationJei.java")) {
                    return;
                }
                try {
                    List<String> lines = java.nio.file.Files.readAllLines(p, StandardCharsets.UTF_8);
                    boolean inBlockComment = false;
                    for (int i = 0; i < lines.size(); i++) {
                        String line = lines.get(i).trim();
                        if (inBlockComment) {
                            if (line.contains("*/")) {
                                inBlockComment = false;
                                line = line.substring(line.indexOf("*/") + 2);
                            } else {
                                continue;
                            }
                        }
                        if (line.startsWith("/*")) {
                            if (!line.contains("*/")) {
                                inBlockComment = true;
                                continue;
                            } else {
                                line = line.substring(line.indexOf("*/") + 2);
                            }
                        }
                        if (line.startsWith("//") || line.startsWith("*")) {
                            continue;
                        }

                        var m = stringLiteralPattern.matcher(line);
                        while (m.find()) {
                            String literal = m.group(1);
                            if (koreanPattern.matcher(literal).find()) {
                                violations.add(fileName + ":" + (i + 1) + " -> \"" + literal + "\"");
                            }
                        }
                    }
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
        }

        Assertions.assertTrue(violations.isEmpty(),
                "Hardcoded Korean strings found in Java source code. All UI texts must use Component.translatable(...) with keys in assets/gtcalcboard/lang/*.json:\n"
                        + String.join("\n", violations));
    }

    @Test
    public void testRateTimeUnitPerRecipeCycleAndFormatting() {
        ApiModelTypes.RateUnit unit = ApiModelTypes.RateUnit.PER_SECOND;
        unit = unit.next();
        unit = unit.next();
        unit = unit.next();
        unit = unit.next();
        Assertions.assertEquals(ApiModelTypes.RateUnit.PER_RECIPE, unit);
        Assertions.assertTrue(unit.isRecipeBatchMode());
        Assertions.assertEquals("1x", unit.getSuffix());
        Assertions.assertEquals("gui.gtcalcboard.unit.per_recipe", unit.getTranslationKey());
        Assertions.assertEquals(ApiModelTypes.RateUnit.PER_TICK, unit.next());

        ClientGuiFormat.setActiveTimeUnit(ApiModelTypes.RateUnit.PER_RECIPE);
        try {
            ApiModelRecipe.Stack item = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 4.0, 1.0);
            ApiModelRecipe.Stack fluid = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 2000.0, 1.0);
            ApiModelRecipe.Stack su = ApiModelRecipe.Stack.stressUnit(512);

            Assertions.assertEquals("4", ClientGuiFormat.formatRate(4.0, item));
            Assertions.assertEquals("2 B", ClientGuiFormat.formatRate(2000.0, fluid));
            Assertions.assertEquals("512 SU", ClientGuiFormat.formatRate(512.0, su));

            String connectedIn = ClientGuiFormat.formatBatchConnectedInput(2000.0, 2000.0, fluid, false);
            Assertions.assertTrue(connectedIn.contains("2 B"));
            Assertions.assertFalse(connectedIn.contains("/s"));

            String connectedOut = ClientGuiFormat.formatBatchConnectedOutput(4.0, 4.0, item, false);
            Assertions.assertTrue(connectedOut.contains("4"));
            Assertions.assertFalse(connectedOut.contains("/s"));
        } finally {
            ClientGuiFormat.setActiveTimeUnit(ApiModelTypes.RateUnit.PER_SECOND);
        }
    }

    @Test
    public void testStressUnitConstantAcrossTimeUnits() {
        ApiModelRecipe.Stack su = ApiModelRecipe.Stack.stressUnit(2048);
        try {
            for (ApiModelTypes.RateUnit unit : ApiModelTypes.RateUnit.values()) {
                ClientGuiFormat.setActiveTimeUnit(unit);
                Assertions.assertEquals("2.05k SU", ClientGuiFormat.formatRate(2048.0, su));
                Assertions.assertEquals("2,048 SU", ClientGuiFormat.formatExactRate(2048.0, su));
                Assertions.assertFalse(ClientGuiFormat.formatRate(2048.0, su).contains("/"));
                Assertions.assertFalse(ClientGuiFormat.formatExactRate(2048.0, su).contains("/"));

                String connectedIn = ClientGuiFormat.formatConnectedInput(2048.0, 2048.0, su, false);
                Assertions.assertTrue(connectedIn.contains("2.05k SU"));
                Assertions.assertFalse(connectedIn.contains("/s") || connectedIn.contains("/min") || connectedIn.contains("/h") || connectedIn.contains("/t"));

                String connectedOut = ClientGuiFormat.formatConnectedOutput(2048.0, 2048.0, su, false);
                Assertions.assertTrue(connectedOut.contains("2.05k SU"));
                Assertions.assertFalse(connectedOut.contains("/s") || connectedOut.contains("/min") || connectedOut.contains("/h") || connectedOut.contains("/t"));
            }
        } finally {
            ClientGuiFormat.setActiveTimeUnit(ApiModelTypes.RateUnit.PER_SECOND);
        }
    }

    @Test
    public void testDeficitConnectedInputFormattingWithNominalDemand() {
        ApiModelRecipe.Stack fluid = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:brown"), "Brown", 20000.0, 1.0);
        String formatted = ClientGuiFormat.formatConnectedInput(4000.0, 20000.0, fluid, true);

        Assertions.assertTrue(formatted.contains("+4") || formatted.contains("+4.00"));
        Assertions.assertTrue(formatted.contains("-20") || formatted.contains("-20.00"));
        Assertions.assertTrue(formatted.contains("⚠"));
        Assertions.assertFalse(formatted.contains("-4.00 B/s") || formatted.contains("-4 B/s"));
    }

    @Test
    public void testFormatMultiplier() {
        Assertions.assertEquals("1", com.gtceu.calcboard.ApiUtil.Numbers.formatMultiplier(1.0));
        Assertions.assertEquals("4", com.gtceu.calcboard.ApiUtil.Numbers.formatMultiplier(4.0));
        Assertions.assertEquals("1.6", com.gtceu.calcboard.ApiUtil.Numbers.formatMultiplier(1.6));
        Assertions.assertEquals("0.95", com.gtceu.calcboard.ApiUtil.Numbers.formatMultiplier(0.95));
        Assertions.assertEquals("1.25", com.gtceu.calcboard.ApiUtil.Numbers.formatMultiplier(1.25));
        Assertions.assertEquals("0.5", com.gtceu.calcboard.ApiUtil.Numbers.formatMultiplier(0.5));
    }

    @Test
    public void testThroughputBoostingBadgeExactFormatting() {
        com.gtceu.calcboard.ApiCatalogAddon boost = com.gtceu.calcboard.ApiCatalogAddon.Catalog.getInstance().getAddon("gtceu:throughput_boosting");
        Assertions.assertNotNull(boost);
        String badge = com.gtceu.calcboard.ClientDialogMachine.formatAddonBadge(boost, null);
        Assertions.assertEquals("§a⚡4x §b⏱1.6x §e⚡0.95x", badge);
    }

    @Test
    public void testNoBrokenControlOrNewlineCharactersInLangFiles() throws Exception {
        String[] langFiles = {"en_us.json", "ko_kr.json", "ru_ru.json", "zh_cn.json"};
        List<String> allowedMultilinePrefixes = List.of(
                "gui.gtcalcboard.guide.",
                "gui.gtcalcboard.welcome.desc",
                "gui.gtcalcboard.search.help_tooltip"
        );

        List<String> violations = new ArrayList<>();
        for (String langFile : langFiles) {
            java.nio.file.Path path = java.nio.file.Paths.get("src/main/resources/assets/gtcalcboard/lang", langFile);
            String content = java.nio.file.Files.readString(path, java.nio.charset.StandardCharsets.UTF_8);
            JsonObject json = JsonParser.parseString(content).getAsJsonObject();
            for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
                checkLangEntryForBrokenCharacters(langFile, entry.getKey(), entry.getValue().getAsString(), allowedMultilinePrefixes, violations);
            }
        }

        Assertions.assertTrue(violations.isEmpty(),
                "Broken control or newline characters detected in lang files:\n" + String.join("\n", violations));
    }

    private static void checkLangEntryForBrokenCharacters(String langFile, String key, String value, List<String> allowedPrefixes, List<String> violations) {
        if (value.contains("\r")) {
            violations.add(String.format(Locale.ROOT, "[%s] Key '%s' contains Carriage Return (\\r / 0x0D)", langFile, key));
        }
        if (value.contains("\\n") || value.contains("\\r")) {
            violations.add(String.format(Locale.ROOT, "[%s] Key '%s' contains literal escaped newline (\\\\n / \\\\r)", langFile, key));
        }
        if (value.contains("\n") && allowedPrefixes.stream().noneMatch(key::startsWith)) {
            violations.add(String.format(Locale.ROOT, "[%s] UI/Tooltip Key '%s' contains unallowed raw newline (\\n / 0x0A / [LF])", langFile, key));
        }
    }
}



