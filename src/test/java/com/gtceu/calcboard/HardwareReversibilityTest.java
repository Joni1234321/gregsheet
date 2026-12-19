package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HardwareReversibilityTest {

    private ApiStoragePages.Page page;
    private TestCanvasHarness harness;

    @BeforeEach
    void setUp() {
        com.gtceu.calcboard.TestGTEnvironment.setupFullEnvironment();
        ApiStorage.getInstance().resetToDefault();
        page = ApiStoragePages.Page.createDefault("Reversibility Page");
        harness = new TestCanvasHarness(page);
    }

    @AfterEach
    void tearDown() {
        com.gtceu.calcboard.TestGTEnvironment.tearDownEnvironment();
        ApiStorage.getInstance().resetToDefault();
    }

    @Test
    void testRoundTripMachineChangeAndAddonBoosting() {
        ResourceLocation standardEbf = ResourceLocation.tryParse("gtceu:electric_blast_furnace");
        ResourceLocation megaEbf = ResourceLocation.tryParse("gtceu:mega_electric_blast_furnace");

        ApiModelNode node = ApiModelNode.create(standardEbf, "Electric Blast Furnace", 200.0, 120.0, ApiModelTypes.Voltage.MV);
        node.setId("ebf-1");
        node.setTargetTier(ApiModelTypes.Voltage.MV);
        ApiModelNodeLogic.HardwareSync.reconcileForMachine(node, standardEbf);
        node.getInputs().add(TestFixtures.item("minecraft:iron_ingot", "Iron Ingot", 2.0));
        node.getOutputs().add(TestFixtures.item("gtceu:iron_plate", "Iron Plate", 1.0));
        page.getGraph().addNode(node);
        harness.getContext().rebuildWidgets();

        TestHardwareSnapshot baseline = harness.captureHardwareSnapshot("ebf-1");

        harness.changeMachine("ebf-1", megaEbf);
        ApiCatalogAddon booster = new ApiCatalogAddon("gtceu:throughput_boosting", "Throughput Boosting", ApiCatalogAddon.Category.MULTIBLOCK_TRAIT, "2x Speed", null);
        harness.attachAddon("ebf-1", booster);
        harness.setVoltageTier("ebf-1", ApiModelTypes.Voltage.HV);
        harness.setParallel("ebf-1", 8);

        Assertions.assertNotEquals(baseline.machineIcon(), node.getMachineIcon());
        Assertions.assertNotEquals(baseline.targetTier(), node.getTargetTier());
        Assertions.assertNotEquals(baseline.parallel(), node.getParallel());
        Assertions.assertFalse(node.getAddons().isEmpty());

        harness.detachAddon("ebf-1", ApiCatalogAddon.Category.MULTIBLOCK_TRAIT);
        harness.changeMachine("ebf-1", standardEbf);
        harness.setVoltageTier("ebf-1", baseline.targetTier());
        harness.setParallel("ebf-1", baseline.parallel());

        harness.assertReversible("ebf-1", baseline);
        harness.assertSpecUnpolluted("ebf-1", baseline.recipeSpec());
    }

    @Test
    void testVoltageTierRoundTrip() {
        ApiModelNode node = ApiModelNode.create("Chemical Reactor", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        node.setId("chem-1");
        node.setTargetTier(ApiModelTypes.Voltage.LV);
        page.getGraph().addNode(node);
        harness.getContext().rebuildWidgets();

        TestHardwareSnapshot baseline = harness.captureHardwareSnapshot("chem-1");

        harness.setVoltageTier("chem-1", ApiModelTypes.Voltage.UV);
        Assertions.assertEquals(ApiModelTypes.Voltage.UV, node.getTargetTier());

        harness.setVoltageTier("chem-1", ApiModelTypes.Voltage.LV);
        harness.assertReversible("chem-1", baseline);
    }

    @Test
    void testParallelHatchAddonRoundTrip() {
        ApiModelNode node = ApiModelNode.create("Large Chemical Reactor", 100.0, 30.0, ApiModelTypes.Voltage.HV);
        node.setId("lcr-1");
        node.setMultiblock(true);
        node.setTargetTier(ApiModelTypes.Voltage.HV);
        node.setParallel(1);
        ApiModelNodeLogic.HardwareSync.reconcileForMachine(node, node.getMachineIcon());
        page.getGraph().addNode(node);
        harness.getContext().rebuildWidgets();

        TestHardwareSnapshot baseline = harness.captureHardwareSnapshot("lcr-1");

        ApiCatalogAddon parallelAddon = TestFixtures.createParallelHatch("gtceu:parallel_4", "Parallel Hatch 4x", 4, false);
        harness.attachAddon("lcr-1", parallelAddon);
        Assertions.assertEquals(1, node.getAddons().size());

        harness.detachAddon("lcr-1", ApiCatalogAddon.Category.PARALLEL);
        harness.setParallel("lcr-1", baseline.parallel());
        harness.assertReversible("lcr-1", baseline);
    }

    @Test
    void testSnapshotDirectRestore() {
        ResourceLocation lvAssembler = ResourceLocation.tryParse("gtceu:lv_assembler");
        ApiModelNode node = ApiModelNode.create(lvAssembler, "Assembler", 80.0, 16.0, ApiModelTypes.Voltage.LV);
        node.setId("assembler-1");
        node.setTargetTier(ApiModelTypes.Voltage.LV);
        node.getInputs().add(TestFixtures.item("minecraft:copper_ingot", "Copper Ingot", 4.0));
        node.getOutputs().add(TestFixtures.item("gtceu:copper_wire", "Copper Wire", 8.0));
        page.getGraph().addNode(node);
        harness.getContext().rebuildWidgets();

        TestHardwareSnapshot baseline = harness.captureHardwareSnapshot("assembler-1");

        harness.changeMachine("assembler-1", ResourceLocation.tryParse("gtceu:large_assembler"));
        harness.setVoltageTier("assembler-1", ApiModelTypes.Voltage.EV);
        harness.setParallel("assembler-1", 16);

        baseline.restoreTo(node);
        harness.assertReversible("assembler-1", baseline);
        harness.assertSpecUnpolluted("assembler-1", baseline.recipeSpec());
    }

    @Test
    void testRotorAddonRoundTrip() {
        ApiModelNode node = ApiModelNode.create("Large Gas Turbine", 20.0, 32.0, ApiModelTypes.Voltage.EV);
        node.setId("turbine-1");
        ApiModelNodeLogic.HardwareSync.reconcileForMachine(node, node.getMachineIcon());
        node.setRotorEfficiency(100);
        node.setRotorPower(100);
        node.setRotorName("Standard (100%)");
        page.getGraph().addNode(node);
        harness.getContext().rebuildWidgets();

        TestHardwareSnapshot baseline = harness.captureHardwareSnapshot("turbine-1");

        node.setRotorEfficiency(145);
        node.setRotorPower(120);
        node.setRotorName("High-Efficiency Rotor");
        Assertions.assertEquals(145, node.getRotorEfficiency());

        baseline.restoreTo(node);
        harness.assertReversible("turbine-1", baseline);
        Assertions.assertEquals(100, node.getRotorEfficiency());
        Assertions.assertEquals(100, node.getRotorPower());
        Assertions.assertEquals("Standard (100%)", node.getRotorName());
    }

    @Test
    void testOverclockModeRoundTrip() {
        ApiModelNode node = ApiModelNode.create("Centrifuge", 100.0, 30.0, ApiModelTypes.Voltage.MV);
        node.setId("cent-1");
        ApiModelNodeLogic.HardwareSync.reconcileForMachine(node, node.getMachineIcon());
        node.setOverclockMode(com.gtceu.calcboard.ApiModelTypes.Overclock.STANDARD);
        page.getGraph().addNode(node);
        harness.getContext().rebuildWidgets();

        TestHardwareSnapshot baseline = harness.captureHardwareSnapshot("cent-1");

        node.setOverclockMode(com.gtceu.calcboard.ApiModelTypes.Overclock.PERFECT);
        node.markOverclockDirty();
        Assertions.assertEquals(com.gtceu.calcboard.ApiModelTypes.Overclock.PERFECT, node.getOverclockMode());

        baseline.restoreTo(node);
        harness.assertReversible("cent-1", baseline);
        Assertions.assertEquals(com.gtceu.calcboard.ApiModelTypes.Overclock.STANDARD, node.getOverclockMode());
    }
}
