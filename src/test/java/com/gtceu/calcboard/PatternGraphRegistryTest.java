package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

public class PatternGraphRegistryTest {

    private IntegrationAe2.Patterns registry;
    private ApiStorage boardManager;

    @BeforeEach
    public void setup() {
        boardManager = ApiStorage.getInstance();
        boardManager.resetToDefault();
        registry = IntegrationAe2.Patterns.getInstance();
        registry.clear();
    }

    @Test
    public void testPatternBindingAndQuery() {
        ApiStoragePages.Page page = boardManager.addPage("Titanium Page", "ae2");
        IntegrationAe2.PatternId patternId = IntegrationAe2.PatternId.ofKey("gtceu:titanium_ingot", "Titanium Ingot", ItemStack.EMPTY);

        Assertions.assertFalse(registry.isPageBound(page.getId()));
        Assertions.assertFalse(registry.isPatternBound(patternId));

        registry.bind(patternId, page);

        Assertions.assertTrue(registry.isPageBound(page.getId()));
        Assertions.assertTrue(registry.isPatternBound(patternId));

        Optional<ApiStoragePages.Page> boundOpt = registry.getBoundPage(patternId);
        Assertions.assertTrue(boundOpt.isPresent());
        Assertions.assertEquals(page.getId(), boundOpt.get().getId());

        Optional<IntegrationAe2.Binding> entryOpt = registry.getBindingForPage(page.getId());
        Assertions.assertTrue(entryOpt.isPresent());
        Assertions.assertEquals(patternId.getKey(), entryOpt.get().patternId().getKey());
    }

    @Test
    public void testPatternUnbinding() {
        ApiStoragePages.Page page = boardManager.addPage("EBF Page", "ae2");
        IntegrationAe2.PatternId patternId = IntegrationAe2.PatternId.ofKey("gtceu:ebf_recipe", "EBF Recipe", ItemStack.EMPTY);

        registry.bind(patternId, page);
        Assertions.assertTrue(registry.isPageBound(page.getId()));

        registry.unbind(patternId);
        Assertions.assertFalse(registry.isPageBound(page.getId()));
        Assertions.assertFalse(registry.isPatternBound(patternId));

        registry.bind(patternId, page);
        Assertions.assertTrue(registry.isPageBound(page.getId()));

        registry.unbindPage(page.getId());
        Assertions.assertFalse(registry.isPageBound(page.getId()));
        Assertions.assertFalse(registry.isPatternBound(patternId));
    }

    @Test
    public void testAutomaticUnbindOnPageRemoval() {
        ApiStoragePages.Page page1 = boardManager.addPage("Auto Page", "ae2");
        ApiStoragePages.Page page2 = boardManager.addPage("Spare Page", "ae2");
        IntegrationAe2.PatternId patternId = IntegrationAe2.PatternId.ofKey("test:auto_pattern", "Auto Pattern", ItemStack.EMPTY);

        registry.bind(patternId, page1);
        Assertions.assertTrue(registry.isPageBound(page1.getId()));

        int pageIndex = boardManager.getPages().indexOf(page1);
        boardManager.removePage(pageIndex);

        Assertions.assertFalse(registry.isPageBound(page1.getId()));
        Assertions.assertFalse(registry.isPatternBound(patternId));
    }

    @Test
    public void testSerializationRoundtrip() {
        ApiStoragePages.Page page = boardManager.addPage("Serialized Page", "ae2");
        IntegrationAe2.PatternId patternId = IntegrationAe2.PatternId.ofKey("gtceu:superconductor", "Superconductor", ItemStack.EMPTY);

        registry.bind(patternId, page);

        CompoundTag tag = registry.serializeNBT();
        Assertions.assertNotNull(tag);

        registry.clear();
        Assertions.assertFalse(registry.isPageBound(page.getId()));

        registry.deserializeNBT(tag);
        Assertions.assertTrue(registry.isPageBound(page.getId()));
        Assertions.assertTrue(registry.isPatternBound(patternId));

        Optional<ApiStoragePages.Page> boundOpt = registry.getBoundPage(patternId);
        Assertions.assertTrue(boundOpt.isPresent());
        Assertions.assertEquals(page.getId(), boundOpt.get().getId());
    }

    @Test
    public void testUnboundExistingPageMustNotBeDetectedAsBound() {
        ApiStoragePages.Page wirePage = boardManager.addPage("Black Steel Wire Page");
        com.gtceu.calcboard.ApiModelNode wiremill = com.gtceu.calcboard.ApiModelNode.create(
                "Wiremill", 10.0, 32.0, com.gtceu.calcboard.ApiModelTypes.Voltage.LV
        );
        wiremill.addOutput(com.gtceu.calcboard.ApiModelRecipe.Stack.item(
                net.minecraft.resources.ResourceLocation.tryParse("gtceu:fine_black_steel_wire"),
                "Fine Black Steel Wire", 1.0, 1.0
        ));
        wirePage.getGraph().addNode(wiremill);

        IntegrationAe2.PatternId wirePattern = IntegrationAe2.PatternId.ofKey("gtceu:fine_black_steel_wire", "Fine Black Steel Wire", ItemStack.EMPTY);
        Optional<ApiStoragePages.Page> detectedOpt = registry.getBoundPage(wirePattern);

        // Unbound page must NEVER be treated as bound, preventing false AE2 linked page badges
        Assertions.assertTrue(detectedOpt.isEmpty());
        Assertions.assertFalse(registry.isPageBound(wirePage.getId()));
    }

    @Test
    public void testUnboundPatternReturnsEmpty() {
        IntegrationAe2.PatternId missingPattern = IntegrationAe2.PatternId.ofKey("gtceu:non_existent_wire", "Non Existent Wire", ItemStack.EMPTY);
        Optional<ApiStoragePages.Page> boundOpt = registry.getBoundPage(missingPattern);
        Assertions.assertTrue(boundOpt.isEmpty());
    }
}
