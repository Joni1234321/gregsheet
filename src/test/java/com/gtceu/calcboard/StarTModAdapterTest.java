package com.gtceu.calcboard;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests verifying CompatStart SPI compliance, SPT/NPT fluid booster synchronization,
 * and exact consumption rates according to Star Technology Core physics.
 */
class StarTModAdapterTest {

    @BeforeAll
    static void setup() {
        ApiMods.init();
    }

    private ApiModelNode createSPTNode() {
        ApiModelNode node = new ApiModelNode("test_spt", "Supreme Plasma Turbine", 20.0, 98304.0, ApiModelTypes.Voltage.UHV);
        node.setGenerator(true);
        node.setMachineIcon(ResourceLocation.tryParse("start_core:supreme_plasma_turbine"));
        node.setRecipeCategoryId(ResourceLocation.tryParse("start_core:plasma_generator"));
        node.setMultiblock(true);
        node.setBaseEUt(-98304.0);
        node.setTargetTier(ApiModelTypes.Voltage.UHV);
        node.setRotorEfficiency(100);
        node.setRotorPower(100);
        node.setParallel(6);
        // Base plasma input
        node.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:argon_plasma"), "Argon Plasma", 20.0, 1.0));
        return node;
    }

    private ApiModelNode createNPTNode() {
        ApiModelNode node = new ApiModelNode("test_npt", "Nyinsane Plasma Turbine", 20.0, 196608.0, ApiModelTypes.Voltage.UEV);
        node.setGenerator(true);
        node.setMachineIcon(ResourceLocation.tryParse("start_core:nyinsane_plasma_turbine"));
        node.setRecipeCategoryId(ResourceLocation.tryParse("start_core:plasma_generator"));
        node.setMultiblock(true);
        node.setBaseEUt(-196608.0);
        node.setTargetTier(ApiModelTypes.Voltage.UEV);
        node.setRotorEfficiency(100);
        node.setRotorPower(100);
        node.setParallel(12);
        // Base plasma input
        node.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:argon_plasma"), "Argon Plasma", 20.0, 1.0));
        return node;
    }

    @Test
    @DisplayName("CompatStart: Adapter Resolution & Booster SPI Support")
    void testStarTAdapterResolutionAndBoosterSPI() {
        ApiModelNode spt = createSPTNode();
        ApiMods.Adapter adapter = ApiMods.getAdapterForNode(spt);
        assertNotNull(adapter);
        assertTrue(adapter instanceof CompatStart, "SPT should be handled by CompatStart");
        assertTrue(adapter.supportsBoosterControl(spt), "SPT should support booster control");

        // Verify colors and display components
        Component display = adapter.getBoosterDisplayComponent(spt);
        assertNotNull(display);
        assertTrue(display.getString().contains("0.9x") || display.toString().contains("0.9x") || display.getString().contains("turbine_boost_none"),
                "Default unboosted SPT display should indicate 0.9x or boost translation key");

        int bg = adapter.getBoosterBackgroundColor(spt, false);
        int border = adapter.getBoosterBorderColor(spt, false);
        int text = adapter.getBoosterTextColor(spt, false);
        assertNotEquals(0, bg);
        assertNotEquals(0, border);
        assertNotEquals(0, text);

        List<Component> tooltip = new ArrayList<>();
        adapter.buildBoosterTooltip(spt, tooltip);
        assertFalse(tooltip.isEmpty(), "Booster tooltip should not be empty");
    }

    @Test
    @DisplayName("CompatStart: SPT Booster Cycling and Exact Fluid Rates")
    void testSPTBoosterFluidSynchronization() {
        ApiModelNode spt = createSPTNode();
        ApiMods.Adapter adapter = ApiMods.getAdapterForNode(spt);
        assertNotNull(adapter);

        // 1. Initial State: Unboosted (0.9x, no booster fluids)
        adapter.syncBoosterInputs(spt);
        assertEquals(1, spt.getInputs().size(), "Only base plasma input should exist initially");

        // 2. Cycle to Passive Boost (WS2 only: 1.25x)
        adapter.cycleBooster(spt, 1);
        assertEquals(1.25, CompatGregtechTurbines.getTurbineBoostMultiplier(spt), 1e-6);
        assertEquals(2, spt.getInputs().size(), "WS2 fluid input should be added");
        ApiModelRecipe.Stack ws2Stack = spt.getInputs().get(1);
        assertEquals("gtceu:tungsten_disulfide", ws2Stack.getId().toString());

        // Verify continuous flow rate: 1000 B/hr = 277.7778 mB/s per machine (1000 mB / 3.6s)
        Map<ApiModelRecipe.Stack, Double> rates = ApiModelNodeLogic.Rates.calculateInputRates(spt);
        double ws2Rate = rates.get(ws2Stack);
        assertEquals(1000.0 / 3.6, ws2Rate, 1e-4, "WS2 consumption rate should match 1000 B/hr");

        // 3. Cycle to Full Boost (WS2 + SS-He3: 2.0x)
        adapter.cycleBooster(spt, 1);
        assertEquals(2.0, CompatGregtechTurbines.getTurbineBoostMultiplier(spt), 1e-6);
        assertEquals(3, spt.getInputs().size(), "Both WS2 and SS-He3 fluid inputs should exist");
        ApiModelRecipe.Stack he3Stack = spt.getInputs().get(2);
        assertEquals("gtceu:superstate_helium_3", he3Stack.getId().toString());

        Map<ApiModelRecipe.Stack, Double> fullRates = ApiModelNodeLogic.Rates.calculateInputRates(spt);
        double fullWs2Rate = fullRates.get(ws2Stack);
        double he3Rate = fullRates.get(he3Stack);
        assertEquals(1000.0 / 3.6, fullWs2Rate, 1e-4, "WS2 consumption rate should match 1000 B/hr");
        assertEquals(2500.0 / 3.6, he3Rate, 1e-4, "SS-He3 consumption rate should match 2500 B/hr");

        // 4. Cycle back to Unboosted (0.9x)
        adapter.cycleBooster(spt, 1);
        assertEquals(0.9, CompatGregtechTurbines.getTurbineBoostMultiplier(spt), 1e-6);
        assertEquals(1, spt.getInputs().size(), "Booster fluids should be removed when unboosted");
    }

    @Test
    @DisplayName("CompatStart: NPT Booster Cycling and Exact Fluid Rates")
    void testNPTBoosterFluidSynchronization() {
        ApiModelNode npt = createNPTNode();
        ApiMods.Adapter adapter = ApiMods.getAdapterForNode(npt);
        assertNotNull(adapter);

        // 1. Initial State: Unboosted (0.8x)
        adapter.syncBoosterInputs(npt);
        assertEquals(1, npt.getInputs().size());
        assertEquals(0.8, CompatGregtechTurbines.getTurbineBoostMultiplier(npt), 1e-6);

        // 2. Cycle to Passive Boost (WS2: 1.50x, 2,500 B/hr)
        adapter.cycleBooster(npt, 1);
        assertEquals(1.50, CompatGregtechTurbines.getTurbineBoostMultiplier(npt), 1e-6);
        assertEquals(2, npt.getInputs().size());
        ApiModelRecipe.Stack ws2Stack = npt.getInputs().get(1);
        assertEquals("gtceu:tungsten_disulfide", ws2Stack.getId().toString());

        Map<ApiModelRecipe.Stack, Double> rates = ApiModelNodeLogic.Rates.calculateInputRates(npt);
        double ws2Rate = rates.get(ws2Stack);
        assertEquals(2500.0 / 3.6, ws2Rate, 1e-4, "NPT WS2 consumption rate should match 2500 B/hr");

        // 3. Cycle to Full Boost (WS2 + BEC-Og: 3.0x, 800 B/hr)
        adapter.cycleBooster(npt, 1);
        assertEquals(3.0, CompatGregtechTurbines.getTurbineBoostMultiplier(npt), 1e-6);
        assertEquals(3, npt.getInputs().size());
        ApiModelRecipe.Stack ogStack = npt.getInputs().get(2);
        assertEquals("gtceu:bec_og", ogStack.getId().toString());

        Map<ApiModelRecipe.Stack, Double> fullRates = ApiModelNodeLogic.Rates.calculateInputRates(npt);
        double ogRate = fullRates.get(ogStack);
        assertEquals(800.0 / 3.6, ogRate, 1e-4, "BEC-Og consumption rate should match 800 B/hr");
    }

    @Test
    @DisplayName("GTCEu Standard Turbines Do Not Support Booster Control")
    void testStandardGTCEuTurbinesNoBooster() {
        ApiModelNode lpt = new ApiModelNode("test_lpt", "Large Plasma Turbine", 20.0, 16384.0, ApiModelTypes.Voltage.LuV);
        lpt.setGenerator(true);
        lpt.setMachineIcon(ResourceLocation.tryParse("gtceu:large_plasma_turbine"));
        lpt.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:plasma_generator"));
        lpt.setMultiblock(true);

        ApiMods.Adapter adapter = ApiMods.getAdapterForNode(lpt);
        assertNotNull(adapter);
        assertFalse(adapter.supportsBoosterControl(lpt), "Standard LPT should not support booster control");
        assertNull(adapter.getBoosterDisplayComponent(lpt));
    }

    @Test
    @DisplayName("CompatStart: Machine switch preserves regular recipe booster fluids on non-plasma machines")
    void testStarTMachineSwitchPreservesRegularRecipeIngredients() {
        ApiModelNode chem = new ApiModelNode("chem_reactor", "Chemical Reactor", 100.0, 480.0, ApiModelTypes.Voltage.HV);
        chem.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:chemical_reactor"));
        chem.setMachineIcon(ResourceLocation.tryParse("gtceu:hv_chemical_reactor"));

        ApiModelRecipe.Stack ws2 = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:tungsten_disulfide"), "Tungsten Disulfide", 1000.0);
        chem.addInput(ws2);

        ApiMods.Adapter adapter = ApiMods.getAdapterForNode(chem);
        assertNotNull(adapter);

        ResourceLocation oldIcon = ResourceLocation.tryParse("gtceu:hv_chemical_reactor");
        ResourceLocation newIcon = ResourceLocation.tryParse("gtceu:large_chemical_reactor");
        chem.setMachineIcon(newIcon);
        adapter.onMachineIconChanged(chem, oldIcon, newIcon);

        assertEquals(1, chem.getInputs().size());
        assertEquals("gtceu:tungsten_disulfide", chem.getInputs().get(0).getId().toString());
    }

    @Test
    @DisplayName("CompatStart: Switching from Plasma Turbine to Non-Turbine machine cleans boosters")
    void testStarTTurbineToNonTurbineSwitchCleansBoosters() {
        ApiModelNode spt = createSPTNode();
        ApiMods.Adapter adapter = ApiMods.getAdapterForNode(spt);
        assertNotNull(adapter);

        adapter.cycleBooster(spt, 1); // WS2 boost
        assertEquals(2, spt.getInputs().size());

        ResourceLocation oldIcon = ResourceLocation.tryParse("start_core:supreme_plasma_turbine");
        ResourceLocation newIcon = ResourceLocation.tryParse("gtceu:mixer");
        spt.setMachineIcon(newIcon);
        spt.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:mixer"));
        adapter.onMachineIconChanged(spt, oldIcon, newIcon);

        assertEquals(1, spt.getInputs().size());
        assertEquals("gtceu:argon_plasma", spt.getInputs().get(0).getId().toString());
    }

    @Test
    @DisplayName("CompatStart: Booster fluid rate invariance across parallel, duration, and machine count")
    void testSPTBoosterRateInvarianceAcrossParallelAndMachineCount() {
        ApiModelNode spt = createSPTNode();
        ApiMods.Adapter adapter = ApiMods.getAdapterForNode(spt);
        assertNotNull(adapter);

        adapter.cycleBooster(spt, 1);
        adapter.cycleBooster(spt, 1);
        assertEquals(3, spt.getInputs().size());

        ApiModelRecipe.Stack ws2Stack = spt.getInputs().get(1);
        ApiModelRecipe.Stack he3Stack = spt.getInputs().get(2);

        double baseWs2Expected = 1000.0 / 3.6;
        double baseHe3Expected = 2500.0 / 3.6;

        Map<ApiModelRecipe.Stack, Double> initialRates = ApiModelNodeLogic.Rates.calculateInputRates(spt);
        assertEquals(baseWs2Expected, initialRates.get(ws2Stack), 1e-4);
        assertEquals(baseHe3Expected, initialRates.get(he3Stack), 1e-4);
        assertEquals(baseWs2Expected, ApiModelNodeLogic.Rates.calculateSingleMachineInputRate(spt, ws2Stack), 1e-4);
        assertEquals(baseHe3Expected, ApiModelNodeLogic.Rates.calculateSingleMachineInputRate(spt, he3Stack), 1e-4);

        spt.setParallel(24);
        spt.setRotorEfficiency(150);

        Map<ApiModelRecipe.Stack, Double> modifiedParallelRates = ApiModelNodeLogic.Rates.calculateInputRates(spt);
        assertEquals(baseWs2Expected, modifiedParallelRates.get(ws2Stack), 1e-4);
        assertEquals(baseHe3Expected, modifiedParallelRates.get(he3Stack), 1e-4);
        assertEquals(baseWs2Expected, ApiModelNodeLogic.Rates.calculateSingleMachineInputRate(spt, ws2Stack), 1e-4);

        spt.setMachineCount(3);
        Map<ApiModelRecipe.Stack, Double> multiMachineRates = ApiModelNodeLogic.Rates.calculateInputRates(spt);
        assertEquals(baseWs2Expected * 3.0, multiMachineRates.get(ws2Stack), 1e-4);
        assertEquals(baseHe3Expected * 3.0, multiMachineRates.get(he3Stack), 1e-4);
        assertEquals(baseWs2Expected, ApiModelNodeLogic.Rates.calculateSingleMachineInputRate(spt, ws2Stack), 1e-4);

        spt.setRequiredReflectorTier(2);
        assertFalse(spt.isOperational());
        Map<ApiModelRecipe.Stack, Double> offlineRates = ApiModelNodeLogic.Rates.calculateInputRates(spt);
        assertEquals(0.0, offlineRates.get(ws2Stack), 1e-4);
        assertEquals(0.0, offlineRates.get(he3Stack), 1e-4);
        assertEquals(0.0, ApiModelNodeLogic.Rates.calculateSingleMachineInputRate(spt, ws2Stack), 1e-4);
    }
}
