package com.gtceu.calcboard;
import com.gtceu.calcboard.compat.*;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreModelTypes.RateBasis;
import com.gtceu.calcboard.core.CoreModelTypes.Build;
import com.gtceu.calcboard.core.CoreModelTypes.PowerFlow;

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

        CompatGregtechHardware.Coils.CoilStats stats = new CompatGregtechHardware.Coils.CoilStats(2700, 200, 80, 125, 80, 32, 16);
        CompatGregtechAddons.Coil coil = new CompatGregtechAddons.Coil("gtceu:kanthal_coil", "Kanthal Coil", "2700K", null, stats);
        adapter.onAddonInstalled(node, coil);

        Assertions.assertEquals(1, node.properties.get(CompatGregtech.Properties.EBF_PERFECT_OC_COUNT));

        CoreModelTypes.Overclock.OverclockResult result = CompatGregtechPower.computeOverclock(node, CoreModelTypes.Voltage.IV, PowerFlow.CONSUMER);
        Assertions.assertTrue(result.durationTicks() <= 30.0);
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

        Assertions.assertTrue(Boolean.TRUE.equals(node.properties.get(CompatGregtech.Properties.OXYGEN_BOOST)));
        int boostedParallel = CompatGregtechPower.computeEffectiveParallel(node);
        Assertions.assertEquals(24, boostedParallel);
        Assertions.assertEquals(5760.0, CompatGregtechPower.computeSingleMachinePower(node), 0.001);

        adapter.onAddonRemoved(node, boostAddon);
        Assertions.assertFalse(Boolean.TRUE.equals(node.properties.get(CompatGregtech.Properties.OXYGEN_BOOST)));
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

        Assertions.assertTrue(Boolean.TRUE.equals(node.properties.get(CompatGregtech.Properties.LIQUID_OXYGEN_BOOST)));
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
    @DisplayName("Test Singleblock Combustion Generator Power Capping (1A Rated Voltage Max)")
    public void testSingleblockCombustionGeneratorPowerCapping() {
        CoreModelNode mvNode = new CoreModelNode("node-cg-mv", "MV Combustion Generator", 8.0, -7680.0, CoreModelTypes.Voltage.MV);
        mvNode.setMachineIcon(CompatGregtechCombustion.MV_COMBUSTION_GENERATOR);
        mvNode.setGenerator(PowerFlow.GENERATOR);
        mvNode.setMultiblock(Build.SINGLEBLOCK);

        Assertions.assertTrue(CompatGregtechCombustion.isCombustionFamily(mvNode));
        double power = CompatGregtechPower.computeSingleMachinePower(mvNode);
        Assertions.assertEquals(128.0, power, 0.001);

        CoreModelNode hvNode = new CoreModelNode("node-cg-hv", "HV Combustion Generator", 8.0, -7680.0, CoreModelTypes.Voltage.HV);
        hvNode.setMachineIcon(CompatGregtechCombustion.HV_COMBUSTION_GENERATOR);
        hvNode.setGenerator(PowerFlow.GENERATOR);
        hvNode.setMultiblock(Build.SINGLEBLOCK);

        double hvPower = CompatGregtechPower.computeSingleMachinePower(hvNode);
        Assertions.assertEquals(512.0, hvPower, 0.001);
    }

    @Test
    @DisplayName("Test High Octane Gasoline (HOG) Fuel Rates Across All Combustion Tiers")
    public void testHOGCombustionFuelConsumptionRates() {
        // HOG: 1 mB, 100 ticks (5s, 0.2/s), 32 EU/t
        CoreModelRecipe.Stack hogInput = CoreModelRecipe.Stack.fluid(
                ResourceLocation.tryParse("gtceu:high_octane_gasoline"), "High Octane Gasoline", 1.0
        );

        // LV
        CoreModelNode lv = new CoreModelNode("n-lv", "LV Gen", 100.0, -32.0, CoreModelTypes.Voltage.LV);
        lv.setMachineIcon(CompatGregtechCombustion.LV_COMBUSTION_GENERATOR);
        lv.setGenerator(PowerFlow.GENERATOR);
        lv.inputs.add(hogInput);
        Assertions.assertEquals(1, CompatGregtechPower.computeEffectiveParallel(lv));
        Assertions.assertEquals(32.0, CompatGregtechPower.computeSingleMachinePower(lv), 0.001);
        Assertions.assertEquals(0.01, lv.getInputSlotRate(0, RateBasis.NOMINAL) / 20.0, 0.0001); // mB/t

        // MV
        CoreModelNode mv = new CoreModelNode("n-mv", "MV Gen", 100.0, -32.0, CoreModelTypes.Voltage.MV);
        mv.setMachineIcon(CompatGregtechCombustion.MV_COMBUSTION_GENERATOR);
        mv.setGenerator(PowerFlow.GENERATOR);
        mv.inputs.add(hogInput);
        Assertions.assertEquals(4, CompatGregtechPower.computeEffectiveParallel(mv));
        Assertions.assertEquals(128.0, CompatGregtechPower.computeSingleMachinePower(mv), 0.001);
        Assertions.assertEquals(0.04, mv.getInputSlotRate(0, RateBasis.NOMINAL) / 20.0, 0.0001); // mB/t

        // HV
        CoreModelNode hv = new CoreModelNode("n-hv", "HV Gen", 100.0, -32.0, CoreModelTypes.Voltage.HV);
        hv.setMachineIcon(CompatGregtechCombustion.HV_COMBUSTION_GENERATOR);
        hv.setGenerator(PowerFlow.GENERATOR);
        hv.inputs.add(hogInput);
        Assertions.assertEquals(16, CompatGregtechPower.computeEffectiveParallel(hv));
        Assertions.assertEquals(512.0, CompatGregtechPower.computeSingleMachinePower(hv), 0.001);
        Assertions.assertEquals(0.16, hv.getInputSlotRate(0, RateBasis.NOMINAL) / 20.0, 0.0001); // mB/t

        // EV (Large Combustion Engine)
        CoreModelNode ev = new CoreModelNode("n-ev", "LCE", 100.0, -32.0, CoreModelTypes.Voltage.EV);
        ev.setMachineIcon(CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE);
        ev.setGenerator(PowerFlow.GENERATOR);
        ev.setMultiblock(Build.MULTIBLOCK);
        ev.inputs.add(hogInput);
        Assertions.assertEquals(64, CompatGregtechPower.computeEffectiveParallel(ev));
        Assertions.assertEquals(2048.0, CompatGregtechPower.computeSingleMachinePower(ev), 0.001);
        Assertions.assertEquals(0.64, ev.getInputSlotRate(0, RateBasis.NOMINAL) / 20.0, 0.0001); // mB/t

        // IV (Extreme Combustion Engine)
        CoreModelNode iv = new CoreModelNode("n-iv", "ECE", 100.0, -32.0, CoreModelTypes.Voltage.IV);
        iv.setMachineIcon(CompatGregtechCombustion.EXTREME_COMBUSTION_ENGINE);
        iv.setGenerator(PowerFlow.GENERATOR);
        iv.setMultiblock(Build.MULTIBLOCK);
        iv.inputs.add(hogInput);
        Assertions.assertEquals(256, CompatGregtechPower.computeEffectiveParallel(iv));
        Assertions.assertEquals(8192.0, CompatGregtechPower.computeSingleMachinePower(iv), 0.001);
        Assertions.assertEquals(2.56, iv.getInputSlotRate(0, RateBasis.NOMINAL) / 20.0, 0.0001); // mB/t

        // LuV (Unreal Combustion Module)
        CoreModelNode luv = new CoreModelNode("n-luv", "UCM", 100.0, -32.0, CoreModelTypes.Voltage.LuV);
        luv.inputs.add(hogInput);
        luv.setMachineIcon(CompatGregtechCombustion.START_T1_COMBUSTION);
        luv.setGenerator(PowerFlow.GENERATOR);
        luv.setMultiblock(Build.MULTIBLOCK);
        Assertions.assertEquals(1024, CompatGregtechPower.computeEffectiveParallel(luv));
        Assertions.assertEquals(32768.0, CompatGregtechPower.computeSingleMachinePower(luv), 0.001);
        Assertions.assertEquals(10.24, luv.getInputSlotRate(0, RateBasis.NOMINAL) / 20.0, 0.0001); // mB/t

        // ZPM (Supreme Combustion Module)
        CoreModelNode zpm = new CoreModelNode("n-zpm", "SCM", 100.0, -32.0, CoreModelTypes.Voltage.ZPM);
        zpm.inputs.add(hogInput);
        zpm.setMachineIcon(CompatGregtechCombustion.START_T2_COMBUSTION);
        zpm.setGenerator(PowerFlow.GENERATOR);
        zpm.setMultiblock(Build.MULTIBLOCK);
        Assertions.assertEquals(4096, CompatGregtechPower.computeEffectiveParallel(zpm));
        Assertions.assertEquals(131072.0, CompatGregtechPower.computeSingleMachinePower(zpm), 0.001);
        Assertions.assertEquals(40.96, zpm.getInputSlotRate(0, RateBasis.NOMINAL) / 20.0, 0.0001); // mB/t
    }
}
