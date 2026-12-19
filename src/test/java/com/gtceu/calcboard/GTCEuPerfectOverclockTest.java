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
}
