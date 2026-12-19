package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(TestMinecraftBootstrap.class)
public class GTCEuPerfectOverclockTest {

    private static final ResourceLocation LCR_ID = ResourceLocation.tryParse("gtceu:large_chemical_reactor");
    private static final ResourceLocation EBF_ID = ResourceLocation.tryParse("gtceu:electric_blast_furnace");
    private static final ResourceLocation CUSTOM_POC_ID = ResourceLocation.tryParse("gtceu:custom_perfect_machine");

    private CompatGregtech adapter;

    @BeforeEach
    public void setup() {
        CoreUtil.ModCompat.setTestOverride("start_core", false);
        CoreUtil.ModCompat.setTestOverride("start", false);
        CompatGregtechHardware.CoilModifiers.clearCache();
        CoreCatalogMultiblocks.reinitialize();
        TestMultiblockFixtures.initTestEnvironmentDefaults();
        adapter = new CompatGregtech();
    }

    @AfterEach
    public void tearDown() {
        CoreUtil.ModCompat.clearTestOverrides();
        CompatGregtechHardware.CoilModifiers.clearCache();
        CoreCatalogMultiblocks.reinitialize();
    }

    @Test
    @DisplayName("Modifier names are deterministically classified as POC or non-POC")
    public void testModifierNameMatching() {
        Assertions.assertTrue(CompatGregtechMachines.Overclock.isPerfectOverclockModifierName("OC_PERFECT"));
        Assertions.assertTrue(CompatGregtechMachines.Overclock.isPerfectOverclockModifierName("OC_PERFECT_SUBTICK"));
        Assertions.assertTrue(CompatGregtechMachines.Overclock.isPerfectOverclockModifierName("oc_perfect_subtick"));
        Assertions.assertTrue(CompatGregtechMachines.Overclock.isPerfectOverclockModifierName("PERFECT_OC"));
        Assertions.assertTrue(CompatGregtechMachines.Overclock.isPerfectOverclockModifierName("PERFECT_OVERCLOCK"));

        Assertions.assertFalse(CompatGregtechMachines.Overclock.isPerfectOverclockModifierName("NON_PERFECT_OVERCLOCK_SUBTICK"));
        Assertions.assertFalse(CompatGregtechMachines.Overclock.isPerfectOverclockModifierName("NONPERFECT_OVERCLOCK"));
        Assertions.assertFalse(CompatGregtechMachines.Overclock.isPerfectOverclockModifierName("NOT_PERFECT_OVERCLOCK"));
        Assertions.assertFalse(CompatGregtechMachines.Overclock.isPerfectOverclockModifierName("IMPERFECT_OVERCLOCK"));
        Assertions.assertFalse(CompatGregtechMachines.Overclock.isPerfectOverclockModifierName("ebfOverclock"));
        Assertions.assertFalse(CompatGregtechMachines.Overclock.isPerfectOverclockModifierName("EBF_PERFECT_OC"));
        Assertions.assertFalse(CompatGregtechMachines.Overclock.isPerfectOverclockModifierName("STANDARD_OVERCLOCK"));
        Assertions.assertFalse(CompatGregtechMachines.Overclock.isPerfectOverclockModifierName(""));
        Assertions.assertFalse(CompatGregtechMachines.Overclock.isPerfectOverclockModifierName(null));
    }

    @Test
    @DisplayName("LCR is recognized as perfect overclock in baseline GTCEu")
    public void testBaselineLcrIsPerfectOverclockMachine() {
        Assertions.assertTrue(CoreCatalogMultiblocks.isPerfectOverclockMachine(LCR_ID));
        Assertions.assertTrue(adapter.hasNativePerfectOverclock(LCR_ID));
        Assertions.assertFalse(CoreCatalogMultiblocks.isPerfectOverclockMachine(EBF_ID));
        Assertions.assertFalse(adapter.hasNativePerfectOverclock(EBF_ID));
    }

    @Test
    @DisplayName("In Star Technology, LCR is a coil reactor and NOT a POC machine")
    public void testStarTLcrIsNotPerfectOverclockMachine() {
        try {
            CoreUtil.ModCompat.setTestOverride("start_core", true);
            CompatGregtechHardware.CoilModifiers.clearCache();
            CoreCatalogMultiblocks.reinitialize();
            TestMultiblockFixtures.initTestEnvironmentDefaults();

            Assertions.assertFalse(CoreCatalogMultiblocks.isPerfectOverclockMachine(LCR_ID));
            Assertions.assertFalse(adapter.hasNativePerfectOverclock(LCR_ID));

            CoreModelNode lcrNode = CoreModelNode.create(LCR_ID, "LCR Synthesis", 100.0, 30.0, CoreModelTypes.Voltage.LV);
            Assertions.assertEquals(CoreModelTypes.Overclock.STANDARD, lcrNode.getOverclockMode());
        } finally {
            CoreUtil.ModCompat.setTestOverride("start_core", false);
            CompatGregtechHardware.CoilModifiers.clearCache();
            CoreCatalogMultiblocks.reinitialize();
            TestMultiblockFixtures.initTestEnvironmentDefaults();
        }
    }

    @Test
    @DisplayName("Custom machine registered via scanner or catalog is recognized as POC")
    public void testCustomMachineRegistration() {
        Assertions.assertFalse(CoreCatalogMultiblocks.isPerfectOverclockMachine(CUSTOM_POC_ID));

        CoreCatalogMultiblocks.registerPerfectOverclockMachine(CUSTOM_POC_ID);
        Assertions.assertTrue(CoreCatalogMultiblocks.isPerfectOverclockMachine(CUSTOM_POC_ID));

        CoreCatalogMultiblocks.unregisterPerfectOverclockMachine(CUSTOM_POC_ID);
        Assertions.assertFalse(CoreCatalogMultiblocks.isPerfectOverclockMachine(CUSTOM_POC_ID));
    }

    @Test
    @DisplayName("Creating node with POC machine defaults to CoreModelTypes.Overclock.PERFECT")
    public void testNodeCreationSetsDefaultPerfectOverclock() {
        CoreModelNode lcrNode = CoreModelNode.create(LCR_ID, "LCR Synthesis", 100.0, 30.0, CoreModelTypes.Voltage.LV);
        Assertions.assertEquals(CoreModelTypes.Overclock.PERFECT, lcrNode.getOverclockMode());

        CoreModelNode ebfNode = CoreModelNode.create(EBF_ID, "EBF Smelting", 100.0, 30.0, CoreModelTypes.Voltage.LV);
        Assertions.assertEquals(CoreModelTypes.Overclock.STANDARD, ebfNode.getOverclockMode());
    }

    @Test
    @DisplayName("Icon transition from non-POC to POC sets PERFECT, and POC to non-POC reverts to STANDARD")
    public void testIconTransitionUpdatesOverclockMode() {
        CoreModelNode node = CoreModelNode.create(EBF_ID, "Processing Node", 100.0, 30.0, CoreModelTypes.Voltage.LV);
        Assertions.assertEquals(CoreModelTypes.Overclock.STANDARD, node.getOverclockMode());

        node.setMachineIcon(LCR_ID);
        Assertions.assertEquals(CoreModelTypes.Overclock.PERFECT, node.getOverclockMode());

        node.setMachineIcon(EBF_ID);
        Assertions.assertEquals(CoreModelTypes.Overclock.STANDARD, node.getOverclockMode());
    }

    @Test
    @DisplayName("Icon transition from POC to another POC preserves overclock mode")
    public void testPocToPocPreservesOverclockMode() {
        CoreCatalogMultiblocks.registerPerfectOverclockMachine(CUSTOM_POC_ID);

        CoreModelNode node = CoreModelNode.create(LCR_ID, "LCR Synthesis", 100.0, 30.0, CoreModelTypes.Voltage.LV);
        Assertions.assertEquals(CoreModelTypes.Overclock.PERFECT, node.getOverclockMode());

        node.setMachineIcon(CUSTOM_POC_ID);
        Assertions.assertEquals(CoreModelTypes.Overclock.PERFECT, node.getOverclockMode());
    }

    @Test
    @DisplayName("Non-standard non-perfect mode is preserved when switching away from POC")
    public void testCustomOverclockPreservedOnNonPocTransition() {
        CoreModelNode node = CoreModelNode.create(LCR_ID, "LCR Synthesis", 100.0, 30.0, CoreModelTypes.Voltage.LV);
        node.setOverclockMode(CoreModelTypes.Overclock.LOSSLESS);

        node.setMachineIcon(EBF_ID);
        Assertions.assertEquals(CoreModelTypes.Overclock.LOSSLESS, node.getOverclockMode());
    }

    @Test
    @DisplayName("Manual override to STANDARD on POC machine is preserved across NBT roundtrip")
    public void testNbtRoundtripPreservesExplicitStandardOverride() {
        CoreModelNode node = CoreModelNode.create(LCR_ID, "LCR Node", 100.0, 30.0, CoreModelTypes.Voltage.LV);
        Assertions.assertEquals(CoreModelTypes.Overclock.PERFECT, node.getOverclockMode());

        node.setOverclockMode(CoreModelTypes.Overclock.STANDARD);
        Assertions.assertEquals(CoreModelTypes.Overclock.STANDARD, node.getOverclockMode());

        CompoundTag tag = CoreStorageNodes.serialize(node);
        Assertions.assertTrue(tag.contains("overclockMode"));
        Assertions.assertEquals("STANDARD", tag.getString("overclockMode"));

        CoreModelNode loaded = CoreStorageNodes.deserialize(tag);
        Assertions.assertEquals(CoreModelTypes.Overclock.STANDARD, loaded.getOverclockMode());
    }

    @Test
    @DisplayName("Legacy save without overclockMode tag defaults to PERFECT for POC machine")
    public void testLegacySaveWithoutTagDefaultsToPerfect() {
        CoreModelNode node = CoreModelNode.create(LCR_ID, "LCR Node", 100.0, 30.0, CoreModelTypes.Voltage.LV);
        CompoundTag tag = CoreStorageNodes.serialize(node);
        tag.remove("overclockMode");

        CoreModelNode loaded = CoreStorageNodes.deserialize(tag);
        Assertions.assertEquals(CoreModelTypes.Overclock.PERFECT, loaded.getOverclockMode());
    }

    @Test
    @DisplayName("Corrupted or invalid overclockMode in NBT does not crash deserializer")
    public void testCorruptedOverclockModeTagDoesNotThrow() {
        CoreModelNode node = CoreModelNode.create(EBF_ID, "EBF Node", 100.0, 30.0, CoreModelTypes.Voltage.LV);
        CompoundTag tag = CoreStorageNodes.serialize(node);
        tag.putString("overclockMode", "NON_EXISTENT_MODE_123");

        CoreModelNode loaded = Assertions.assertDoesNotThrow(() -> CoreStorageNodes.deserialize(tag));
        Assertions.assertNotNull(loaded);
        Assertions.assertEquals(CoreModelTypes.Overclock.STANDARD, loaded.getOverclockMode());
    }

    @Test
    @DisplayName("Registering a POC machine does not automatically mark it as a multiblock")
    public void testSingleblockPocMachineIsNotForcedToMultiblock() {
        ResourceLocation singleblockPoc = ResourceLocation.tryParse("gtceu:singleblock_poc_machine");
        CoreCatalogMultiblocks.registerPerfectOverclockMachine(singleblockPoc);

        Assertions.assertTrue(CoreCatalogMultiblocks.isPerfectOverclockMachine(singleblockPoc));
        Assertions.assertFalse(CoreCatalogMultiblocks.isMultiblock(singleblockPoc));

        CoreCatalogMultiblocks.unregisterPerfectOverclockMachine(singleblockPoc);
    }
}
