package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(TestMinecraftBootstrap.class)
public class CombustionAndGeneratorOverclockTest {

    private CompatGregtech adapter;

    @BeforeEach
    public void setUp() {
        adapter = new CompatGregtech();
        CoreCatalogAddon.Catalog.getInstance().reset();
        CoreCatalogAddon.Catalog.getInstance().refresh();
    }

    @Test
    @DisplayName("Test EBF Perfect Overclock from Excess Temperature (1800K per POC)")
    public void testEbfPerfectOverclockCalculation() {
        CoreModelNode node = new CoreModelNode("node-ebf", "EBF Node", 100.0, 120.0, CoreModelTypes.Voltage.MV);
        node.setTargetTier(CoreModelTypes.Voltage.IV);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:electric_blast_furnace"));
        node.setRecipeTemperature(1200);

        CompatGregtechHardware.Coils.CoilStats stats = new CompatGregtechHardware.Coils.CoilStats(2700, 200, 80, 125, 80, 32);
        CompatGregtechAddons.Coil coil = new CompatGregtechAddons.Coil("gtceu:kanthal_coil", "Kanthal Coil", "2700K", null, stats);
        adapter.onAddonInstalled(node, coil);

        Assertions.assertEquals(1, node.getProperties().get(CompatGregtech.Properties.EBF_PERFECT_OC_COUNT));

        CoreModelTypes.Overclock.OverclockResult result = CompatGregtechPower.computeOverclock(node, CoreModelTypes.Voltage.IV, false);
        Assertions.assertTrue(result.durationTicks() <= 30.0);
    }

    @Test
    @DisplayName("Test Simple Generator Parallel Scaling Without Duration Reduction")
    public void testSimpleGeneratorNoDurationReduction() {
        CoreModelNode node = new CoreModelNode("node-gen", "Generator Node", 8.0, -32.0, CoreModelTypes.Voltage.MV);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:combustion_generator"));
        node.setGenerator(true);

        Assertions.assertTrue(node.isGenerator());
        Assertions.assertEquals(8.0, node.getOverclockResult().durationTicks(), 0.001);

        int effectiveParallel = CompatGregtechPower.computeEffectiveParallel(node);
        Assertions.assertEquals(4, effectiveParallel);

        double power = CompatGregtechPower.computeSingleMachinePower(node);
        Assertions.assertEquals(128.0, power, 0.001);
    }

    @Test
    @DisplayName("Test Large Combustion Engine Oxygen Boosting")
    public void testLargeCombustionEngineOxygenBoost() {
        CoreModelNode node = new CoreModelNode("node-lce", "LCE Node", 20.0, -160.0, CoreModelTypes.Voltage.EV);
        node.setMachineIcon(CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE);
        adapter.onMachineIconChanged(node, null, CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE);

        Assertions.assertTrue(node.isGenerator());
        int baseParallel = CompatGregtechPower.computeEffectiveParallel(node);
        Assertions.assertEquals(12, baseParallel);
        Assertions.assertEquals(1920.0, CompatGregtechPower.computeSingleMachinePower(node), 0.001);

        CoreCatalogAddon boostAddon = CoreCatalogAddon.Catalog.getInstance().getAddon("gtceu:oxygen_boost");
        Assertions.assertNotNull(boostAddon);
        adapter.onAddonInstalled(node, boostAddon);

        Assertions.assertTrue(Boolean.TRUE.equals(node.getProperties().get(CompatGregtech.Properties.OXYGEN_BOOST)));
        int boostedParallel = CompatGregtechPower.computeEffectiveParallel(node);
        Assertions.assertEquals(24, boostedParallel);
        Assertions.assertEquals(5760.0, CompatGregtechPower.computeSingleMachinePower(node), 0.001);

        adapter.onAddonRemoved(node, boostAddon);
        Assertions.assertFalse(Boolean.TRUE.equals(node.getProperties().get(CompatGregtech.Properties.OXYGEN_BOOST)));
        Assertions.assertEquals(12, CompatGregtechPower.computeEffectiveParallel(node));
        Assertions.assertEquals(1920.0, CompatGregtechPower.computeSingleMachinePower(node), 0.001);
    }

    @Test
    @DisplayName("Test Extreme Combustion Engine Liquid Oxygen Boosting")
    public void testExtremeCombustionEngineLiquidOxygenBoost() {
        CoreModelNode node = new CoreModelNode("node-ece", "ECE Node", 20.0, -160.0, CoreModelTypes.Voltage.IV);
        node.setMachineIcon(CompatGregtechCombustion.EXTREME_COMBUSTION_ENGINE);
        adapter.onMachineIconChanged(node, null, CompatGregtechCombustion.EXTREME_COMBUSTION_ENGINE);

        Assertions.assertTrue(node.isGenerator());
        int baseParallel = CompatGregtechPower.computeEffectiveParallel(node);
        Assertions.assertEquals(51, baseParallel);
        Assertions.assertEquals(8160.0, CompatGregtechPower.computeSingleMachinePower(node), 0.001);

        CoreCatalogAddon boostAddon = CoreCatalogAddon.Catalog.getInstance().getAddon("gtceu:liquid_oxygen_boost");
        Assertions.assertNotNull(boostAddon);
        adapter.onAddonInstalled(node, boostAddon);

        Assertions.assertTrue(Boolean.TRUE.equals(node.getProperties().get(CompatGregtech.Properties.LIQUID_OXYGEN_BOOST)));
        int boostedParallel = CompatGregtechPower.computeEffectiveParallel(node);
        Assertions.assertEquals(102, boostedParallel);
        Assertions.assertEquals(32640.0, CompatGregtechPower.computeSingleMachinePower(node), 0.001);
    }

    @Test
    @DisplayName("Test StarT Combustion Module Oxidizer Boosting")
    public void testStarTCombustionModuleBoosting() {
        CoreModelNode t1Node = new CoreModelNode("node-t1", "T1 Module", 20.0, -160.0, CoreModelTypes.Voltage.LuV);
        t1Node.setMachineIcon(CompatGregtechCombustion.START_T1_COMBUSTION);
        adapter.onMachineIconChanged(t1Node, null, CompatGregtechCombustion.START_T1_COMBUSTION);

        Assertions.assertEquals(204, CompatGregtechPower.computeEffectiveParallel(t1Node));
        Assertions.assertEquals(32640.0, CompatGregtechPower.computeSingleMachinePower(t1Node), 0.001);

        CoreCatalogAddon t1Boost = CoreCatalogAddon.Catalog.getInstance().getAddon("start_core:t1_oxidizer_boost");
        Assertions.assertNotNull(t1Boost);
        adapter.onAddonInstalled(t1Node, t1Boost);

        Assertions.assertEquals(408, CompatGregtechPower.computeEffectiveParallel(t1Node));
        Assertions.assertEquals(163200.0, CompatGregtechPower.computeSingleMachinePower(t1Node), 0.001);

        CoreModelNode t2Node = new CoreModelNode("node-t2", "T2 Module", 20.0, -160.0, CoreModelTypes.Voltage.ZPM);
        t2Node.setMachineIcon(CompatGregtechCombustion.START_T2_COMBUSTION);
        adapter.onMachineIconChanged(t2Node, null, CompatGregtechCombustion.START_T2_COMBUSTION);

        Assertions.assertEquals(819, CompatGregtechPower.computeEffectiveParallel(t2Node));
        Assertions.assertEquals(131040.0, CompatGregtechPower.computeSingleMachinePower(t2Node), 0.001);

        CoreCatalogAddon t2Boost = CoreCatalogAddon.Catalog.getInstance().getAddon("start_core:t2_oxidizer_boost");
        Assertions.assertNotNull(t2Boost);
        adapter.onAddonInstalled(t2Node, t2Boost);

        Assertions.assertEquals(1638, CompatGregtechPower.computeEffectiveParallel(t2Node));
        Assertions.assertEquals(786240.0, CompatGregtechPower.computeSingleMachinePower(t2Node), 0.001);
    }

    @Test
    @DisplayName("Test StarT Modular Combustion Frame Coolant Multipliers")
    public void testStarTModularCombustionFrameCoolant() {
        CoreModelNode mcfNode = new CoreModelNode("node-mcf", "MCF", 20.0, -160.0, CoreModelTypes.Voltage.LuV);
        mcfNode.setMachineIcon(CompatGregtechCombustion.START_MCF);
        adapter.onMachineIconChanged(mcfNode, null, CompatGregtechCombustion.START_MCF);

        Assertions.assertEquals(0.9, CompatGregtechCombustion.getFrameCoolantMultiplier(mcfNode), 0.001);

        CoreCatalogAddon distWater = CoreCatalogAddon.Catalog.getInstance().getAddon("start_core:distilled_water_coolant");
        Assertions.assertNotNull(distWater);
        adapter.onAddonInstalled(mcfNode, distWater);

        Assertions.assertEquals(1.2, CompatGregtechCombustion.getFrameCoolantMultiplier(mcfNode), 0.001);

        CoreCatalogAddon deionWater = CoreCatalogAddon.Catalog.getInstance().getAddon("start_core:deionized_water_coolant");
        Assertions.assertNotNull(deionWater);
        adapter.onAddonInstalled(mcfNode, deionWater);

        Assertions.assertEquals(1.4, CompatGregtechCombustion.getFrameCoolantMultiplier(mcfNode), 0.001);

        adapter.onAddonRemoved(mcfNode, deionWater);
        Assertions.assertEquals(0.9, CompatGregtechCombustion.getFrameCoolantMultiplier(mcfNode), 0.001);
    }

    @Test
    @DisplayName("Test Singleblock Combustion Generator Power Capping (1A Rated Voltage Max)")
    public void testSingleblockCombustionGeneratorPowerCapping() {
        CoreModelNode mvNode = new CoreModelNode("node-cg-mv", "MV Combustion Generator", 8.0, -7680.0, CoreModelTypes.Voltage.MV);
        mvNode.setMachineIcon(CompatGregtechCombustion.MV_COMBUSTION_GENERATOR);
        mvNode.setGenerator(true);
        mvNode.setMultiblock(false);

        Assertions.assertTrue(CompatGregtechCombustion.isCombustionFamily(mvNode));
        double power = CompatGregtechPower.computeSingleMachinePower(mvNode);
        Assertions.assertEquals(128.0, power, 0.001);

        CoreModelNode hvNode = new CoreModelNode("node-cg-hv", "HV Combustion Generator", 8.0, -7680.0, CoreModelTypes.Voltage.HV);
        hvNode.setMachineIcon(CompatGregtechCombustion.HV_COMBUSTION_GENERATOR);
        hvNode.setGenerator(true);
        hvNode.setMultiblock(false);

        double hvPower = CompatGregtechPower.computeSingleMachinePower(hvNode);
        Assertions.assertEquals(512.0, hvPower, 0.001);
    }

    @Test
    @DisplayName("Test Combustion Generator Tier Progression Up and Down")
    public void testCombustionGeneratorTierProgressionUpAndDown() {
        CoreModelNode node = new CoreModelNode("node-cg-prog", "Combustion Generator", 8.0, -32.0, CoreModelTypes.Voltage.LV);
        node.setMachineIcon(CompatGregtechCombustion.LV_COMBUSTION_GENERATOR);
        node.setGenerator(true);
        node.setMultiblock(false);

        com.gtceu.calcboard.ClientGuiCard widget = new com.gtceu.calcboard.ClientGuiCard(node, null);

        // LV -> MV
        Assertions.assertTrue(widget.changeTier(1));
        Assertions.assertEquals(CoreModelTypes.Voltage.MV, node.getTargetTier());
        Assertions.assertEquals(CompatGregtechCombustion.MV_COMBUSTION_GENERATOR, node.getMachineIcon());
        Assertions.assertFalse(node.isMultiblock());

        // MV -> HV
        Assertions.assertTrue(widget.changeTier(1));
        Assertions.assertEquals(CoreModelTypes.Voltage.HV, node.getTargetTier());
        Assertions.assertEquals(CompatGregtechCombustion.HV_COMBUSTION_GENERATOR, node.getMachineIcon());
        Assertions.assertFalse(node.isMultiblock());

        // HV -> EV (Auto-promote to Large Combustion Engine multiblock!)
        Assertions.assertTrue(widget.changeTier(1));
        Assertions.assertEquals(CoreModelTypes.Voltage.EV, node.getTargetTier());
        Assertions.assertEquals(CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE, node.getMachineIcon());
        Assertions.assertTrue(node.isMultiblock());

        // EV -> IV (Auto-promote to Extreme Combustion Engine multiblock!)
        Assertions.assertTrue(widget.changeTier(1));
        Assertions.assertEquals(CoreModelTypes.Voltage.IV, node.getTargetTier());
        Assertions.assertEquals(CompatGregtechCombustion.EXTREME_COMBUSTION_ENGINE, node.getMachineIcon());
        Assertions.assertTrue(node.isMultiblock());

        // IV -> EV (Step down)
        Assertions.assertTrue(widget.changeTier(-1));
        Assertions.assertEquals(CoreModelTypes.Voltage.EV, node.getTargetTier());
        Assertions.assertEquals(CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE, node.getMachineIcon());
        Assertions.assertTrue(node.isMultiblock());

        // EV -> HV (Auto-demote to HV Combustion Generator singleblock!)
        Assertions.assertTrue(widget.changeTier(-1));
        Assertions.assertEquals(CoreModelTypes.Voltage.HV, node.getTargetTier());
        Assertions.assertEquals(CompatGregtechCombustion.HV_COMBUSTION_GENERATOR, node.getMachineIcon());
        Assertions.assertFalse(node.isMultiblock());

        // HV -> MV
        Assertions.assertTrue(widget.changeTier(-1));
        Assertions.assertEquals(CoreModelTypes.Voltage.MV, node.getTargetTier());
        Assertions.assertEquals(CompatGregtechCombustion.MV_COMBUSTION_GENERATOR, node.getMachineIcon());
        Assertions.assertFalse(node.isMultiblock());

        // MV -> LV
        Assertions.assertTrue(widget.changeTier(-1));
        Assertions.assertEquals(CoreModelTypes.Voltage.LV, node.getTargetTier());
        Assertions.assertEquals(CompatGregtechCombustion.LV_COMBUSTION_GENERATOR, node.getMachineIcon());
        Assertions.assertFalse(node.isMultiblock());

        // LV -> lower (Should not step below LV)
        Assertions.assertFalse(widget.changeTier(-1));
        Assertions.assertEquals(CoreModelTypes.Voltage.LV, node.getTargetTier());
    }

    @Test
    @DisplayName("Test High Octane Gasoline (HOG) Fuel Rates Across All Combustion Tiers")
    public void testHOGCombustionFuelConsumptionRates() {
        // HOG: 1 mB, 100 ticks (5s, 0.2/s), 32 EU/t
        com.gtceu.calcboard.CoreModelRecipe.Stack hogInput = com.gtceu.calcboard.CoreModelRecipe.Stack.fluid(
                ResourceLocation.tryParse("gtceu:high_octane_gasoline"), "High Octane Gasoline", 1.0
        );

        // LV
        CoreModelNode lv = new CoreModelNode("n-lv", "LV Gen", 100.0, -32.0, CoreModelTypes.Voltage.LV);
        lv.setMachineIcon(CompatGregtechCombustion.LV_COMBUSTION_GENERATOR);
        lv.setGenerator(true);
        lv.getInputs().add(hogInput);
        Assertions.assertEquals(1, CompatGregtechPower.computeEffectiveParallel(lv));
        Assertions.assertEquals(32.0, CompatGregtechPower.computeSingleMachinePower(lv), 0.001);
        Assertions.assertEquals(0.01, lv.getInputSlotRate(0, false) / 20.0, 0.0001); // mB/t

        // MV
        CoreModelNode mv = new CoreModelNode("n-mv", "MV Gen", 100.0, -32.0, CoreModelTypes.Voltage.MV);
        mv.setMachineIcon(CompatGregtechCombustion.MV_COMBUSTION_GENERATOR);
        mv.setGenerator(true);
        mv.getInputs().add(hogInput);
        Assertions.assertEquals(4, CompatGregtechPower.computeEffectiveParallel(mv));
        Assertions.assertEquals(128.0, CompatGregtechPower.computeSingleMachinePower(mv), 0.001);
        Assertions.assertEquals(0.04, mv.getInputSlotRate(0, false) / 20.0, 0.0001); // mB/t

        // HV
        CoreModelNode hv = new CoreModelNode("n-hv", "HV Gen", 100.0, -32.0, CoreModelTypes.Voltage.HV);
        hv.setMachineIcon(CompatGregtechCombustion.HV_COMBUSTION_GENERATOR);
        hv.setGenerator(true);
        hv.getInputs().add(hogInput);
        Assertions.assertEquals(16, CompatGregtechPower.computeEffectiveParallel(hv));
        Assertions.assertEquals(512.0, CompatGregtechPower.computeSingleMachinePower(hv), 0.001);
        Assertions.assertEquals(0.16, hv.getInputSlotRate(0, false) / 20.0, 0.0001); // mB/t

        // EV (Large Combustion Engine)
        CoreModelNode ev = new CoreModelNode("n-ev", "LCE", 100.0, -32.0, CoreModelTypes.Voltage.EV);
        ev.setMachineIcon(CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE);
        ev.setGenerator(true);
        ev.setMultiblock(true);
        ev.getInputs().add(hogInput);
        Assertions.assertEquals(64, CompatGregtechPower.computeEffectiveParallel(ev));
        Assertions.assertEquals(2048.0, CompatGregtechPower.computeSingleMachinePower(ev), 0.001);
        Assertions.assertEquals(0.64, ev.getInputSlotRate(0, false) / 20.0, 0.0001); // mB/t

        // IV (Extreme Combustion Engine)
        CoreModelNode iv = new CoreModelNode("n-iv", "ECE", 100.0, -32.0, CoreModelTypes.Voltage.IV);
        iv.setMachineIcon(CompatGregtechCombustion.EXTREME_COMBUSTION_ENGINE);
        iv.setGenerator(true);
        iv.setMultiblock(true);
        iv.getInputs().add(hogInput);
        Assertions.assertEquals(256, CompatGregtechPower.computeEffectiveParallel(iv));
        Assertions.assertEquals(8192.0, CompatGregtechPower.computeSingleMachinePower(iv), 0.001);
        Assertions.assertEquals(2.56, iv.getInputSlotRate(0, false) / 20.0, 0.0001); // mB/t

        // LuV (Unreal Combustion Module)
        CoreModelNode luv = new CoreModelNode("n-luv", "UCM", 100.0, -32.0, CoreModelTypes.Voltage.LuV);
        luv.getInputs().add(hogInput);
        luv.setMachineIcon(CompatGregtechCombustion.START_T1_COMBUSTION);
        luv.setGenerator(true);
        luv.setMultiblock(true);
        Assertions.assertEquals(1024, CompatGregtechPower.computeEffectiveParallel(luv));
        Assertions.assertEquals(32768.0, CompatGregtechPower.computeSingleMachinePower(luv), 0.001);
        Assertions.assertEquals(10.24, luv.getInputSlotRate(0, false) / 20.0, 0.0001); // mB/t

        // ZPM (Supreme Combustion Module)
        CoreModelNode zpm = new CoreModelNode("n-zpm", "SCM", 100.0, -32.0, CoreModelTypes.Voltage.ZPM);
        zpm.getInputs().add(hogInput);
        zpm.setMachineIcon(CompatGregtechCombustion.START_T2_COMBUSTION);
        zpm.setGenerator(true);
        zpm.setMultiblock(true);
        Assertions.assertEquals(4096, CompatGregtechPower.computeEffectiveParallel(zpm));
        Assertions.assertEquals(131072.0, CompatGregtechPower.computeSingleMachinePower(zpm), 0.001);
        Assertions.assertEquals(40.96, zpm.getInputSlotRate(0, false) / 20.0, 0.0001); // mB/t
    }

    @Test
    @DisplayName("Test Combustion Generator Tier Limits Cap at ZPM (No Roll to Rocket Module)")
    public void testCombustionGeneratorMaxTierCapAtZpm() {
        Assertions.assertNull(CompatGregtechCombustion.getCombustionMachineForTier(CoreModelTypes.Voltage.UV));
        Assertions.assertNull(CompatGregtechCombustion.getCombustionMachineForTier(CoreModelTypes.Voltage.UEV));

        CoreModelNode zpmNode = new CoreModelNode("node-zpm", "SCM", 100.0, -32.0, CoreModelTypes.Voltage.ZPM);
        zpmNode.setMachineIcon(CompatGregtechCombustion.START_T2_COMBUSTION);
        zpmNode.setGenerator(true);

        boolean syncedToUv = CompatGregtechCombustion.syncCombustionMachine(zpmNode, CoreModelTypes.Voltage.UV);
        Assertions.assertFalse(syncedToUv);
        Assertions.assertEquals(CompatGregtechCombustion.START_T2_COMBUSTION, zpmNode.getMachineIcon());
        Assertions.assertEquals(CoreModelTypes.Voltage.ZPM, zpmNode.getTargetTier());
    }

    @Test
    @DisplayName("Test StarT Combustion Module MCF Coolant Boosting Compatibility")
    public void testStarTCombustionModuleCoolantAddonCompatibility() {
        CoreModelNode t1Node = new CoreModelNode("node-t1-coolant", "T1 Module", 100.0, -32.0, CoreModelTypes.Voltage.LuV);
        t1Node.setMachineIcon(CompatGregtechCombustion.START_T1_COMBUSTION);
        adapter.onMachineIconChanged(t1Node, null, CompatGregtechCombustion.START_T1_COMBUSTION);

        CoreCatalogAddon distWater = CoreCatalogAddon.Catalog.getInstance().getAddon("start_core:distilled_water_coolant");
        CoreCatalogAddon deionWater = CoreCatalogAddon.Catalog.getInstance().getAddon("start_core:deionized_water_coolant");

        Assertions.assertNotNull(distWater);
        Assertions.assertNotNull(deionWater);

        // Under RFC-013 / ADR-013 US-05, standalone modules reject coolant addons and operate at 1.0x base
        Assertions.assertFalse(adapter.isAddonCompatible(t1Node, distWater));
        Assertions.assertFalse(adapter.isAddonCompatible(t1Node, deionWater));
        Assertions.assertEquals(1.0, CompatGregtechCombustion.getCombustionPowerMultiplier(t1Node), 0.001);
        Assertions.assertEquals(32768.0, CompatGregtechPower.computeSingleMachinePower(t1Node), 0.001);
    }

    @Test
    @DisplayName("Test Combustion Generator Exact In-Game Machine IDs and Legacy Migration")
    public void testCombustionGeneratorExactMachineIdsAndLegacyMigration() {
        Assertions.assertEquals("gtceu:lv_combustion", CompatGregtechCombustion.LV_COMBUSTION.toString());
        Assertions.assertEquals("gtceu:mv_combustion", CompatGregtechCombustion.MV_COMBUSTION.toString());
        Assertions.assertEquals("gtceu:hv_combustion", CompatGregtechCombustion.HV_COMBUSTION.toString());

        CoreModelNode node = new CoreModelNode("legacy-node", "Legacy Combustion", 100.0, -32.0, CoreModelTypes.Voltage.LV);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:lv_combustion_generator"));

        Assertions.assertTrue(CompatGregtechCombustion.isCombustionFamily(node));
        Assertions.assertEquals(CoreModelTypes.Voltage.LV, CompatGregtechCombustion.getCombustionTierForMachine(node.getMachineIcon()));

        adapter.onMachineIconChanged(node, null, node.getMachineIcon());
        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:lv_combustion"), node.getMachineIcon());

        boolean synced = CompatGregtechCombustion.syncCombustionMachine(node, CoreModelTypes.Voltage.MV);
        Assertions.assertTrue(synced);
        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:mv_combustion"), node.getMachineIcon());
    }

    @Test
    @DisplayName("Test Singleblock Combustion Generator Rejects Boosts and Multiblock Traits")
    public void testSingleblockCombustionGeneratorRejectsBoostAndTraits() {
        CoreModelNode lvNode = new CoreModelNode("lv-comb", "Basic Combustion", 100.0, -32.0, CoreModelTypes.Voltage.LV);
        lvNode.setMachineIcon(CompatGregtechCombustion.LV_COMBUSTION);
        lvNode.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:combustion_generator"));
        lvNode.getAvailableWorkstations().add(CompatGregtechCombustion.LV_COMBUSTION);
        lvNode.getAvailableWorkstations().add(CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE);
        lvNode.getAvailableWorkstations().add(CompatGregtechCombustion.EXTREME_COMBUSTION_ENGINE);
        adapter.onMachineIconChanged(lvNode, null, CompatGregtechCombustion.LV_COMBUSTION);

        Assertions.assertTrue(lvNode.isGenerator());
        Assertions.assertFalse(lvNode.isMultiblock());
        Assertions.assertFalse(adapter.supportsAddons(lvNode));

        var applicableCats = adapter.getApplicableAddonCategories(lvNode);
        Assertions.assertFalse(applicableCats.contains(com.gtceu.calcboard.CoreCatalogAddon.Category.MULTIBLOCK_TRAIT));
        Assertions.assertFalse(applicableCats.contains(com.gtceu.calcboard.CoreCatalogAddon.Category.MAINTENANCE));
        Assertions.assertFalse(applicableCats.contains(com.gtceu.calcboard.CoreCatalogAddon.Category.HATCH_BUS));
        Assertions.assertTrue(applicableCats.contains(com.gtceu.calcboard.CoreCatalogAddon.Category.CUSTOM));

        CoreCatalogAddon oxygenBoost = CoreCatalogAddon.Catalog.getInstance().getAddon("gtceu:oxygen_boost");
        CoreCatalogAddon liquidOxygenBoost = CoreCatalogAddon.Catalog.getInstance().getAddon("gtceu:liquid_oxygen_boost");
        Assertions.assertNotNull(oxygenBoost);
        Assertions.assertNotNull(liquidOxygenBoost);

        Assertions.assertFalse(adapter.isAddonCompatible(lvNode, oxygenBoost));
        Assertions.assertFalse(adapter.isAddonCompatible(lvNode, liquidOxygenBoost));

        CoreModelNode lceNode = new CoreModelNode("lce-node", "Large Combustion Engine", 100.0, -160.0, CoreModelTypes.Voltage.EV);
        lceNode.setMachineIcon(CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE);
        lceNode.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:combustion_generator"));
        adapter.onMachineIconChanged(lceNode, null, CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE);

        Assertions.assertTrue(lceNode.isGenerator());
        Assertions.assertTrue(lceNode.isMultiblock());
        Assertions.assertTrue(adapter.supportsAddons(lceNode));
        Assertions.assertTrue(adapter.isAddonCompatible(lceNode, oxygenBoost));
        Assertions.assertFalse(adapter.isAddonCompatible(lceNode, liquidOxygenBoost));

        CoreModelNode eceNode = new CoreModelNode("ece-node", "Extreme Combustion Engine", 100.0, -160.0, CoreModelTypes.Voltage.IV);
        eceNode.setMachineIcon(CompatGregtechCombustion.EXTREME_COMBUSTION_ENGINE);
        eceNode.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:combustion_generator"));
        adapter.onMachineIconChanged(eceNode, null, CompatGregtechCombustion.EXTREME_COMBUSTION_ENGINE);

        Assertions.assertTrue(eceNode.isGenerator());
        Assertions.assertTrue(eceNode.isMultiblock());
        Assertions.assertTrue(adapter.supportsAddons(eceNode));
        Assertions.assertFalse(adapter.isAddonCompatible(eceNode, oxygenBoost));
        Assertions.assertTrue(adapter.isAddonCompatible(eceNode, liquidOxygenBoost));
    }

    @Test
    @DisplayName("Test LCE and ECE Never Classified as Turbine and Never Accept Rotors")
    public void testCombustionEnginesNeverAcceptRotors() {
        CoreModelNode lce = new CoreModelNode("test-lce", "Large Combustion Engine", 100.0, -160.0, CoreModelTypes.Voltage.EV);
        lce.setMachineIcon(CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE);
        lce.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:combustion_generator"));
        adapter.onMachineIconChanged(lce, null, CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE);

        CoreModelNode ece = new CoreModelNode("test-ece", "Extreme Combustion Engine", 100.0, -160.0, CoreModelTypes.Voltage.IV);
        ece.setMachineIcon(CompatGregtechCombustion.EXTREME_COMBUSTION_ENGINE);
        ece.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:combustion_generator"));
        adapter.onMachineIconChanged(ece, null, CompatGregtechCombustion.EXTREME_COMBUSTION_ENGINE);

        Assertions.assertFalse(lce.isTurbine(), "LCE must never be classified as a turbine");
        Assertions.assertFalse(ece.isTurbine(), "ECE must never be classified as a turbine");
        Assertions.assertFalse(com.gtceu.calcboard.CompatGregtechTurbines.isTurbine(lce), "CompatGregtechTurbines.isTurbine(LCE) must be false");
        Assertions.assertFalse(com.gtceu.calcboard.CompatGregtechTurbines.isTurbine(ece), "CompatGregtechTurbines.isTurbine(ECE) must be false");

        Assertions.assertFalse(com.gtceu.calcboard.CoreCatalogMultiblocks.supportsTurbineRotor(CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE, null));
        Assertions.assertFalse(com.gtceu.calcboard.CoreCatalogMultiblocks.supportsTurbineRotor(CompatGregtechCombustion.EXTREME_COMBUSTION_ENGINE, null));
        Assertions.assertFalse(com.gtceu.calcboard.CoreCatalogMultiblocks.supportsTurbineRotor(CompatGregtechCombustion.START_T1_COMBUSTION, null));
        Assertions.assertFalse(com.gtceu.calcboard.CoreCatalogMultiblocks.isTurbineMachine(CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE));
        Assertions.assertFalse(com.gtceu.calcboard.CoreCatalogMultiblocks.isTurbineMachine(CompatGregtechCombustion.EXTREME_COMBUSTION_ENGINE));
        Assertions.assertFalse(com.gtceu.calcboard.CoreCatalogMultiblocks.isTurbineRecipeCategory(ResourceLocation.tryParse("gtceu:combustion_generator")));

        CoreCatalogAddon dummyRotor = new CoreCatalogAddon("gtceu:test_rotor", "Test Rotor", CoreCatalogAddon.Category.ROTOR, "desc", null);
        Assertions.assertFalse(adapter.isAddonCompatible(lce, dummyRotor), "LCE must reject rotor addons");
        Assertions.assertFalse(adapter.isAddonCompatible(ece, dummyRotor), "ECE must reject rotor addons");

        CoreCatalogAddon oxygenBoost = CoreCatalogAddon.Catalog.getInstance().getAddon("gtceu:oxygen_boost");
        CoreCatalogAddon liquidOxygenBoost = CoreCatalogAddon.Catalog.getInstance().getAddon("gtceu:liquid_oxygen_boost");
        Assertions.assertNotNull(oxygenBoost);
        Assertions.assertNotNull(liquidOxygenBoost);

        Assertions.assertTrue(adapter.isAddonCompatible(lce, oxygenBoost), "LCE must accept oxygen boost");
        Assertions.assertTrue(adapter.isAddonCompatible(ece, liquidOxygenBoost), "ECE must accept liquid oxygen boost");

        var lceCats = adapter.getApplicableAddonCategories(lce);
        Assertions.assertFalse(lceCats.contains(CoreCatalogAddon.Category.ROTOR), "LCE applicable categories must not contain ROTOR");
        Assertions.assertTrue(lceCats.contains(com.gtceu.calcboard.CoreCatalogAddon.Category.MULTIBLOCK_TRAIT), "LCE must contain MULTIBLOCK_TRAIT");

        var eceCats = adapter.getApplicableAddonCategories(ece);
        Assertions.assertFalse(eceCats.contains(CoreCatalogAddon.Category.ROTOR), "ECE applicable categories must not contain ROTOR");
        Assertions.assertTrue(eceCats.contains(com.gtceu.calcboard.CoreCatalogAddon.Category.MULTIBLOCK_TRAIT), "ECE must contain MULTIBLOCK_TRAIT");
    }

    @Test
    @DisplayName("Test Large Combustion Engine Oxygen Boost Input Slot Generation and Removal")
    public void testLargeCombustionEngineOxygenBoostInputSlotSync() {
        CoreModelNode lce = new CoreModelNode("test-lce", "LCE", 100.0, -32.0, CoreModelTypes.Voltage.EV);
        lce.setMachineIcon(CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE);
        lce.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:combustion_generator"));
        lce.setGenerator(true);
        lce.setMultiblock(true);
        CoreModelRecipe.Stack fuel = CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:diesel"), "Diesel", 1.0);
        lce.addInput(fuel);
        adapter.onMachineIconChanged(lce, null, CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE);

        Assertions.assertEquals(1, lce.getInputs().size());
        Assertions.assertEquals(fuel, lce.getInputs().get(0));

        CoreCatalogAddon oxygenBoost = CoreCatalogAddon.Catalog.getInstance().getAddon("gtceu:oxygen_boost");
        Assertions.assertNotNull(oxygenBoost);
        adapter.onAddonInstalled(lce, oxygenBoost);

        Assertions.assertEquals(2, lce.getInputs().size());
        CoreModelRecipe.Stack o2 = lce.getInputs().get(1);
        Assertions.assertEquals(CompatGregtechCombustion.OXYGEN, o2.getId());
        Assertions.assertEquals(20.0, lce.getInputSlotRate(1, false), 0.001);

        lce.setMachineCount(2.0);
        Assertions.assertEquals(40.0, lce.getInputSlotRate(1, false), 0.001);

        adapter.onAddonRemoved(lce, oxygenBoost);
        Assertions.assertEquals(1, lce.getInputs().size());
        Assertions.assertEquals(fuel, lce.getInputs().get(0));
    }

    @Test
    @DisplayName("Test Extreme Combustion Engine Liquid Oxygen Boost Input Slot Generation and Removal")
    public void testExtremeCombustionEngineLiquidOxygenBoostInputSlotSync() {
        CoreModelNode ece = new CoreModelNode("test-ece", "ECE", 100.0, -32.0, CoreModelTypes.Voltage.IV);
        ece.setMachineIcon(CompatGregtechCombustion.EXTREME_COMBUSTION_ENGINE);
        ece.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:combustion_generator"));
        ece.setGenerator(true);
        ece.setMultiblock(true);
        CoreModelRecipe.Stack fuel = CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:bio_diesel"), "Bio Diesel", 1.0);
        ece.addInput(fuel);
        adapter.onMachineIconChanged(ece, null, CompatGregtechCombustion.EXTREME_COMBUSTION_ENGINE);

        Assertions.assertEquals(1, ece.getInputs().size());
        Assertions.assertEquals(fuel, ece.getInputs().get(0));

        CoreCatalogAddon loxBoost = CoreCatalogAddon.Catalog.getInstance().getAddon("gtceu:liquid_oxygen_boost");
        Assertions.assertNotNull(loxBoost);
        adapter.onAddonInstalled(ece, loxBoost);

        Assertions.assertEquals(2, ece.getInputs().size());
        CoreModelRecipe.Stack lox = ece.getInputs().get(1);
        Assertions.assertEquals(CompatGregtechCombustion.LIQUID_OXYGEN, lox.getId());
        Assertions.assertEquals(80.0, ece.getInputSlotRate(1, false), 0.001);

        ece.setMachineCount(3.0);
        Assertions.assertEquals(240.0, ece.getInputSlotRate(1, false), 0.001);

        adapter.onAddonRemoved(ece, loxBoost);
        Assertions.assertEquals(1, ece.getInputs().size());
        Assertions.assertEquals(fuel, ece.getInputs().get(0));
    }

    @Test
    @DisplayName("Test StarT Combustion Module Auxiliary Inputs Sync and Machine Switching")
    public void testStarTCombustionModuleAuxiliaryInputs() {
        CoreModelNode ucm = new CoreModelNode("test-ucm", "UCM", 100.0, -32.0, CoreModelTypes.Voltage.LuV);
        ucm.setMachineIcon(CompatGregtechCombustion.START_T1_COMBUSTION);
        ucm.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:combustion_generator"));
        ucm.setGenerator(true);
        ucm.setMultiblock(true);
        CoreModelRecipe.Stack fuel = CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:diesel"), "Diesel", 1.0);
        ucm.addInput(fuel);
        adapter.onMachineIconChanged(ucm, null, CompatGregtechCombustion.START_T1_COMBUSTION);

        Assertions.assertEquals(2, ucm.getInputs().size());
        Assertions.assertEquals(fuel, ucm.getInputs().get(0));
        Assertions.assertEquals(CompatGregtechCombustion.LUBRICANT, ucm.getInputs().get(1).getId());
        Assertions.assertEquals(100.0 / 3.6, ucm.getInputSlotRate(1, false), 0.001);

        CoreCatalogAddon oxidizer = CoreCatalogAddon.Catalog.getInstance().getAddon("start_core:t1_oxidizer_boost");
        Assertions.assertNotNull(oxidizer);
        adapter.onAddonInstalled(ucm, oxidizer);
        Assertions.assertEquals(3, ucm.getInputs().size());
        Assertions.assertEquals(CompatGregtechCombustion.LUBRICANT, ucm.getInputs().get(1).getId());
        Assertions.assertEquals(CompatGregtechCombustion.WHITE_FUMING_NITRIC_ACID, ucm.getInputs().get(2).getId());
        Assertions.assertEquals(100.0 / 3.6, ucm.getInputSlotRate(1, false), 0.001);
        Assertions.assertEquals(324.0 / 3.6, ucm.getInputSlotRate(2, false), 0.001);

        adapter.onAddonRemoved(ucm, oxidizer);
        Assertions.assertEquals(2, ucm.getInputs().size());
        Assertions.assertEquals(fuel, ucm.getInputs().get(0));
        Assertions.assertEquals(CompatGregtechCombustion.LUBRICANT, ucm.getInputs().get(1).getId());

        adapter.onMachineIconChanged(ucm, CompatGregtechCombustion.START_T1_COMBUSTION, CompatGregtechCombustion.LV_COMBUSTION_GENERATOR);
        Assertions.assertEquals(1, ucm.getInputs().size());
        Assertions.assertEquals(fuel, ucm.getInputs().get(0));
    }

    @Test
    @DisplayName("Test StarT Supreme Rocket Module T3 WS2 Lubricant and O2F2 Boosting")
    public void testStarTSupremeRocketModuleT3AuxiliaryInputs() {
        CoreModelNode srm = new CoreModelNode("test-srm", "SRM", 20.0, -524288.0, CoreModelTypes.Voltage.UV);
        srm.setMachineIcon(CompatGregtechCombustion.START_T3_ROCKET);
        srm.setRecipeCategoryId(ResourceLocation.tryParse("start_core:modular_rocket_module"));
        srm.setGenerator(true);
        srm.setMultiblock(true);
        CoreModelRecipe.Stack rocketFuel = CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:rocket_fuel"), "Rocket Fuel", 1000.0);
        srm.addInput(rocketFuel);
        adapter.onMachineIconChanged(srm, null, CompatGregtechCombustion.START_T3_ROCKET);

        Assertions.assertEquals(2, srm.getInputs().size());
        Assertions.assertEquals(rocketFuel, srm.getInputs().get(0));
        Assertions.assertEquals(CompatGregtechCombustion.TUNGSTEN_DISULFIDE, srm.getInputs().get(1).getId());
        Assertions.assertEquals(200.0 / 3.6, srm.getInputSlotRate(1, false), 0.001);
        Assertions.assertEquals(1048576.0, CompatGregtechPower.computeSingleMachinePower(srm), 0.001);

        CoreCatalogAddon t3Boost = CoreCatalogAddon.Catalog.getInstance().getAddon("start_core:t3_oxidizer_boost");
        Assertions.assertNotNull(t3Boost);
        adapter.onAddonInstalled(srm, t3Boost);

        Assertions.assertEquals(3, srm.getInputs().size());
        Assertions.assertEquals(CompatGregtechCombustion.TUNGSTEN_DISULFIDE, srm.getInputs().get(1).getId());
        Assertions.assertEquals(CompatGregtechCombustion.DIOXYGEN_DIFLUORIDE, srm.getInputs().get(2).getId());
        Assertions.assertEquals(200.0 / 3.6, srm.getInputSlotRate(1, false), 0.001);
        Assertions.assertEquals(756.0 / 3.6, srm.getInputSlotRate(2, false), 0.001);
        Assertions.assertEquals(4194304.0, CompatGregtechPower.computeSingleMachinePower(srm), 0.001);

        adapter.onAddonRemoved(srm, t3Boost);
        Assertions.assertEquals(2, srm.getInputs().size());
        Assertions.assertEquals(CompatGregtechCombustion.TUNGSTEN_DISULFIDE, srm.getInputs().get(1).getId());
        Assertions.assertEquals(1048576.0, CompatGregtechPower.computeSingleMachinePower(srm), 0.001);

        adapter.onMachineIconChanged(srm, CompatGregtechCombustion.START_T3_ROCKET, CompatGregtechCombustion.LV_COMBUSTION_GENERATOR);
        Assertions.assertEquals(1, srm.getInputs().size());
        Assertions.assertEquals(rocketFuel, srm.getInputs().get(0));
    }

    @Test
    @DisplayName("Test StarT SRM Immunity to Parallel Pollution and Runaway Power Scaling")
    public void testStarTSupremeRocketModuleParallelPollutionImmunity() {
        CoreModelNode srm = new CoreModelNode("polluted-srm", "Polluted SRM", 160.0, -32.0, CoreModelTypes.Voltage.UV);
        srm.setMachineIcon(CompatGregtechCombustion.START_T3_ROCKET);
        srm.setRecipeCategoryId(ResourceLocation.tryParse("start_core:modular_rocket_module"));
        srm.setGenerator(true);
        srm.setMultiblock(true);
        CoreModelRecipe.Stack rocketFuel = CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:rocket_fuel"), "Rocket Fuel", 1.0);
        srm.addInput(rocketFuel);
        adapter.onMachineIconChanged(srm, null, CompatGregtechCombustion.START_T3_ROCKET);

        // Intentionally pollute parallel and customParallel as previously happened via dialog
        srm.setParallel(1024);
        srm.setCustomParallel(1024);

        // 1. Single machine power must stay deterministic at exactly 2A UV (1,048,576 EU/t), NOT 1.07G EU/t
        Assertions.assertEquals(1048576.0, CompatGregtechPower.computeCombustionPower(srm), 0.001);
        Assertions.assertEquals(1048576.0, CompatGregtechPower.computeSingleMachinePower(srm), 0.001);

        // 2. Effective combustion parallel must only reflect base parallels (524288 / 32 = 16384), NOT multiplied by 1024
        Assertions.assertEquals(16384, CompatGregtechPower.getEffectiveCombustionParallel(srm));
        Assertions.assertEquals(1, CompatGregtechPower.getMaxParallelCapacity(srm));

        // 3. Validation auto-heals corrupted parallel values for combustion machines
        adapter.validateNode(srm, null);
        Assertions.assertEquals(1, srm.getParallel());
        Assertions.assertEquals(0, srm.getCustomParallel());
    }

    @Test
    @DisplayName("Test Machine Switch Preserves Non-Combustion Recipe Ingredients (e.g. Liquid Oxygen in Mixer)")
    public void testMachineSwitchPreservesNonCombustionRecipeIngredients() {
        CoreModelNode mixer = new CoreModelNode("mixer-lo", "Mixer (Liquid Oxygen)", 120.0, 960.0, CoreModelTypes.Voltage.EV);
        mixer.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:mixer"));
        mixer.setMachineIcon(ResourceLocation.tryParse("gtceu:ev_mixer"));

        CoreModelRecipe.Stack liquidOxygen = CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:liquid_oxygen"), "Liquid Oxygen", 2000.0);
        CoreModelRecipe.Stack liquidNitrogen = CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:liquid_nitrogen"), "Liquid Nitrogen", 2000.0);
        mixer.addInput(liquidOxygen);
        mixer.addInput(liquidNitrogen);

        Assertions.assertEquals(2, mixer.getInputs().size());
        Assertions.assertTrue(mixer.getInputs().stream().anyMatch(in -> ResourceLocation.tryParse("gtceu:liquid_oxygen").equals(in.getId())));

        // Switch from Singleblock EV Mixer to Multiblock Large Mixing Vessel
        ResourceLocation oldIcon = ResourceLocation.tryParse("gtceu:ev_mixer");
        ResourceLocation newIcon = ResourceLocation.tryParse("gtceu:large_mixer");
        mixer.setMachineIcon(newIcon);
        adapter.onMachineIconChanged(mixer, oldIcon, newIcon);

        Assertions.assertEquals(2, mixer.getInputs().size());
        Assertions.assertTrue(mixer.getInputs().stream().anyMatch(in -> ResourceLocation.tryParse("gtceu:liquid_oxygen").equals(in.getId())));
        Assertions.assertTrue(mixer.getInputs().stream().anyMatch(in -> ResourceLocation.tryParse("gtceu:liquid_nitrogen").equals(in.getId())));
    }

    @Test
    @DisplayName("Test Combustion to Non-Combustion Switch Cleans Auxiliary Inputs")
    public void testCombustionToNonCombustionCleansAuxiliaryInputs() {
        CoreModelNode lce = new CoreModelNode("lce-node", "Large Combustion Engine", 20.0, -160.0, CoreModelTypes.Voltage.EV);
        lce.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:combustion_generator"));
        lce.setMachineIcon(CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE);
        CoreModelRecipe.Stack fuel = CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:diesel"), "Diesel", 100.0);
        lce.addInput(fuel);

        adapter.onMachineIconChanged(lce, null, CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE);
        CoreCatalogAddon boostAddon = CoreCatalogAddon.Catalog.getInstance().getAddon("gtceu:oxygen_boost");
        adapter.onAddonInstalled(lce, boostAddon);

        // Verify oxygen boost input was added
        Assertions.assertEquals(2, lce.getInputs().size());
        Assertions.assertTrue(lce.getInputs().stream().anyMatch(in -> CompatGregtechCombustion.OXYGEN.equals(in.getId())));

        // Switch from LCE to Mixer
        ResourceLocation oldIcon = CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE;
        ResourceLocation newIcon = ResourceLocation.tryParse("gtceu:mixer");
        lce.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:mixer"));
        lce.setMachineIcon(newIcon);
        adapter.onMachineIconChanged(lce, oldIcon, newIcon);

        // Auxiliary oxygen must be cleaned up, fuel remains
        Assertions.assertEquals(1, lce.getInputs().size());
        Assertions.assertEquals(fuel, lce.getInputs().get(0));
        Assertions.assertFalse(lce.isGenerator(), "Mixer must not be a generator");
    }

    @Test
    void testSingleblockCombustionGeneratorTransitions() {
        CoreModelNode node = new CoreModelNode("sb-comb-test", "Combustion Transition", 100.0, 32.0, CoreModelTypes.Voltage.LV);
        ResourceLocation macerator = ResourceLocation.tryParse("gtceu:lv_macerator");
        node.setMachineIcon(macerator);
        adapter.onMachineIconChanged(node, null, macerator);
        Assertions.assertFalse(node.isGenerator(), "Macerator must not be a generator");
        Assertions.assertFalse(node.isMultiblock());

        // Switch to singleblock LV combustion generator
        node.setMachineIcon(CompatGregtechCombustion.LV_COMBUSTION);
        adapter.onMachineIconChanged(node, macerator, CompatGregtechCombustion.LV_COMBUSTION);
        Assertions.assertTrue(node.isGenerator(), "Singleblock combustion generator must be a generator");
        Assertions.assertFalse(node.isMultiblock(), "Singleblock combustion generator must not be a multiblock");

        // Switch to Large Combustion Engine
        node.setMachineIcon(CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE);
        adapter.onMachineIconChanged(node, CompatGregtechCombustion.LV_COMBUSTION, CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE);
        Assertions.assertTrue(node.isGenerator(), "LCE must be a generator");
        Assertions.assertTrue(node.isMultiblock(), "LCE must be a multiblock");

        // Switch back to singleblock LV combustion generator
        node.setMachineIcon(CompatGregtechCombustion.LV_COMBUSTION);
        adapter.onMachineIconChanged(node, CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE, CompatGregtechCombustion.LV_COMBUSTION);
        Assertions.assertTrue(node.isGenerator(), "Singleblock LV generator must remain a generator");
        Assertions.assertFalse(node.isMultiblock(), "Singleblock LV generator must not be a multiblock");

        // Switch back to macerator
        node.setMachineIcon(macerator);
        adapter.onMachineIconChanged(node, CompatGregtechCombustion.LV_COMBUSTION, macerator);
        Assertions.assertFalse(node.isGenerator(), "Switching to consumer must reset generator flag to false");
        Assertions.assertFalse(node.isMultiblock());
    }
}
