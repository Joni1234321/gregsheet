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
        ApiUtil.ModCompat.setTestOverride("start_core", false);
        ApiUtil.ModCompat.setTestOverride("start", false);
        CompatGregtechHardware.CoilModifiers.clearCache();
        ApiCatalogMultiblocks.reinitialize();
        TestMultiblockFixtures.initTestEnvironmentDefaults();
        adapter = new CompatGregtech();
    }

    @AfterEach
    public void tearDown() {
        ApiUtil.ModCompat.clearTestOverrides();
        CompatGregtechHardware.CoilModifiers.clearCache();
        ApiCatalogMultiblocks.reinitialize();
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
        Assertions.assertTrue(ApiCatalogMultiblocks.isPerfectOverclockMachine(LCR_ID));
        Assertions.assertTrue(adapter.hasNativePerfectOverclock(LCR_ID));
        Assertions.assertFalse(ApiCatalogMultiblocks.isPerfectOverclockMachine(EBF_ID));
        Assertions.assertFalse(adapter.hasNativePerfectOverclock(EBF_ID));
    }

    @Test
    @DisplayName("In Star Technology, LCR is a coil reactor and NOT a POC machine")
    public void testStarTLcrIsNotPerfectOverclockMachine() {
        try {
            ApiUtil.ModCompat.setTestOverride("start_core", true);
            CompatGregtechHardware.CoilModifiers.clearCache();
            ApiCatalogMultiblocks.reinitialize();
            TestMultiblockFixtures.initTestEnvironmentDefaults();

            Assertions.assertFalse(ApiCatalogMultiblocks.isPerfectOverclockMachine(LCR_ID));
            Assertions.assertFalse(adapter.hasNativePerfectOverclock(LCR_ID));

            ApiModelNode lcrNode = ApiModelNode.create(LCR_ID, "LCR Synthesis", 100.0, 30.0, ApiModelTypes.Voltage.LV);
            Assertions.assertEquals(ApiModelTypes.Overclock.STANDARD, lcrNode.getOverclockMode());
        } finally {
            ApiUtil.ModCompat.setTestOverride("start_core", false);
            CompatGregtechHardware.CoilModifiers.clearCache();
            ApiCatalogMultiblocks.reinitialize();
            TestMultiblockFixtures.initTestEnvironmentDefaults();
        }
    }

    @Test
    @DisplayName("Custom machine registered via scanner or catalog is recognized as POC")
    public void testCustomMachineRegistration() {
        Assertions.assertFalse(ApiCatalogMultiblocks.isPerfectOverclockMachine(CUSTOM_POC_ID));

        ApiCatalogMultiblocks.registerPerfectOverclockMachine(CUSTOM_POC_ID);
        Assertions.assertTrue(ApiCatalogMultiblocks.isPerfectOverclockMachine(CUSTOM_POC_ID));

        ApiCatalogMultiblocks.unregisterPerfectOverclockMachine(CUSTOM_POC_ID);
        Assertions.assertFalse(ApiCatalogMultiblocks.isPerfectOverclockMachine(CUSTOM_POC_ID));
    }

    @Test
    @DisplayName("Creating node with POC machine defaults to ApiModelTypes.Overclock.PERFECT")
    public void testNodeCreationSetsDefaultPerfectOverclock() {
        ApiModelNode lcrNode = ApiModelNode.create(LCR_ID, "LCR Synthesis", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        Assertions.assertEquals(ApiModelTypes.Overclock.PERFECT, lcrNode.getOverclockMode());

        ApiModelNode ebfNode = ApiModelNode.create(EBF_ID, "EBF Smelting", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        Assertions.assertEquals(ApiModelTypes.Overclock.STANDARD, ebfNode.getOverclockMode());
    }

    @Test
    @DisplayName("Icon transition from non-POC to POC sets PERFECT, and POC to non-POC reverts to STANDARD")
    public void testIconTransitionUpdatesOverclockMode() {
        ApiModelNode node = ApiModelNode.create(EBF_ID, "Processing Node", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        Assertions.assertEquals(ApiModelTypes.Overclock.STANDARD, node.getOverclockMode());

        node.setMachineIcon(LCR_ID);
        Assertions.assertEquals(ApiModelTypes.Overclock.PERFECT, node.getOverclockMode());

        node.setMachineIcon(EBF_ID);
        Assertions.assertEquals(ApiModelTypes.Overclock.STANDARD, node.getOverclockMode());
    }

    @Test
    @DisplayName("Icon transition from POC to another POC preserves overclock mode")
    public void testPocToPocPreservesOverclockMode() {
        ApiCatalogMultiblocks.registerPerfectOverclockMachine(CUSTOM_POC_ID);

        ApiModelNode node = ApiModelNode.create(LCR_ID, "LCR Synthesis", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        Assertions.assertEquals(ApiModelTypes.Overclock.PERFECT, node.getOverclockMode());

        node.setMachineIcon(CUSTOM_POC_ID);
        Assertions.assertEquals(ApiModelTypes.Overclock.PERFECT, node.getOverclockMode());
    }

    @Test
    @DisplayName("Non-standard non-perfect mode is preserved when switching away from POC")
    public void testCustomOverclockPreservedOnNonPocTransition() {
        ApiModelNode node = ApiModelNode.create(LCR_ID, "LCR Synthesis", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        node.setOverclockMode(ApiModelTypes.Overclock.LOSSLESS);

        node.setMachineIcon(EBF_ID);
        Assertions.assertEquals(ApiModelTypes.Overclock.LOSSLESS, node.getOverclockMode());
    }

    @Test
    @DisplayName("Manual override to STANDARD on POC machine is preserved across NBT roundtrip")
    public void testNbtRoundtripPreservesExplicitStandardOverride() {
        ApiModelNode node = ApiModelNode.create(LCR_ID, "LCR Node", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        Assertions.assertEquals(ApiModelTypes.Overclock.PERFECT, node.getOverclockMode());

        node.setOverclockMode(ApiModelTypes.Overclock.STANDARD);
        Assertions.assertEquals(ApiModelTypes.Overclock.STANDARD, node.getOverclockMode());

        CompoundTag tag = ApiStorageNodes.serialize(node);
        Assertions.assertTrue(tag.contains("overclockMode"));
        Assertions.assertEquals("STANDARD", tag.getString("overclockMode"));

        ApiModelNode loaded = ApiStorageNodes.deserialize(tag);
        Assertions.assertEquals(ApiModelTypes.Overclock.STANDARD, loaded.getOverclockMode());
    }

    @Test
    @DisplayName("Legacy save without overclockMode tag defaults to PERFECT for POC machine")
    public void testLegacySaveWithoutTagDefaultsToPerfect() {
        ApiModelNode node = ApiModelNode.create(LCR_ID, "LCR Node", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        CompoundTag tag = ApiStorageNodes.serialize(node);
        tag.remove("overclockMode");

        ApiModelNode loaded = ApiStorageNodes.deserialize(tag);
        Assertions.assertEquals(ApiModelTypes.Overclock.PERFECT, loaded.getOverclockMode());
    }

    @Test
    @DisplayName("Corrupted or invalid overclockMode in NBT does not crash deserializer")
    public void testCorruptedOverclockModeTagDoesNotThrow() {
        ApiModelNode node = ApiModelNode.create(EBF_ID, "EBF Node", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        CompoundTag tag = ApiStorageNodes.serialize(node);
        tag.putString("overclockMode", "NON_EXISTENT_MODE_123");

        ApiModelNode loaded = Assertions.assertDoesNotThrow(() -> ApiStorageNodes.deserialize(tag));
        Assertions.assertNotNull(loaded);
        Assertions.assertEquals(ApiModelTypes.Overclock.STANDARD, loaded.getOverclockMode());
    }

    @Test
    @DisplayName("Registering a POC machine does not automatically mark it as a multiblock")
    public void testSingleblockPocMachineIsNotForcedToMultiblock() {
        ResourceLocation singleblockPoc = ResourceLocation.tryParse("gtceu:singleblock_poc_machine");
        ApiCatalogMultiblocks.registerPerfectOverclockMachine(singleblockPoc);

        Assertions.assertTrue(ApiCatalogMultiblocks.isPerfectOverclockMachine(singleblockPoc));
        Assertions.assertFalse(ApiCatalogMultiblocks.isMultiblock(singleblockPoc));

        ApiCatalogMultiblocks.unregisterPerfectOverclockMachine(singleblockPoc);
    }
}
