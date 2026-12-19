package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class ModAdapterSupportTest {

    @BeforeEach
    public void setup() {
        ApiMods.init();
    }

    @Test
    public void testSupportedCategories() {
        assertTrue(ApiMods.isCategorySupported(ResourceLocation.tryParse("gtceu:electric_blast_furnace")));
        assertTrue(ApiMods.isCategorySupported(ResourceLocation.tryParse("gtceu:centrifuge")));
        assertTrue(ApiMods.isCategorySupported(ResourceLocation.tryParse("gtceu:chemical_reactor")));

        // Create Categories
        assertTrue(ApiMods.isCategorySupported(ResourceLocation.tryParse("create:mixing")));
        assertTrue(ApiMods.isCategorySupported(ResourceLocation.tryParse("create:pressing")));
        assertTrue(ApiMods.isCategorySupported(ResourceLocation.tryParse("create:cutting")));

        // Thermal Categories
        assertTrue(ApiMods.isCategorySupported(ResourceLocation.tryParse("thermal:furnace")));
        assertTrue(ApiMods.isCategorySupported(ResourceLocation.tryParse("thermal:pulverizer")));
        assertTrue(ApiMods.isCategorySupported(ResourceLocation.tryParse("thermal:sawmill")));

        // Systeams Categories
        assertTrue(ApiMods.isCategorySupported(ResourceLocation.tryParse("systeams:steam_boiler")));

        // Vanilla Categories
        assertTrue(ApiMods.isCategorySupported(ResourceLocation.tryParse("minecraft:crafting")));
        assertTrue(ApiMods.isCategorySupported(ResourceLocation.tryParse("minecraft:smelting")));
        assertTrue(ApiMods.isCategorySupported(ResourceLocation.tryParse("minecraft:blasting")));
        assertTrue(ApiMods.isCategorySupported(ResourceLocation.tryParse("minecraft:smoking")));
        assertTrue(ApiMods.isCategorySupported(ResourceLocation.tryParse("minecraft:stonecutting")));
        assertTrue(ApiMods.isCategorySupported(ResourceLocation.tryParse("minecraft:smithing")));

        // Synthetic Categories
        assertTrue(ApiMods.isCategorySupported(ResourceLocation.tryParse("gtcalcboard:kinetic_generation")));
        assertEquals("create", ApiMods.getAdapterForCategory(ResourceLocation.tryParse("gtcalcboard:kinetic_generation")).getModId());
    }

    @Test
    public void testUnsupportedCategories() {
        // Unsupported Third-party mod categories
        assertFalse(ApiMods.isCategorySupported(ResourceLocation.tryParse("mekanism:crusher")));
        assertFalse(ApiMods.isCategorySupported(ResourceLocation.tryParse("mekanism:enrichment_chamber")));
        assertFalse(ApiMods.isCategorySupported(ResourceLocation.tryParse("botania:mana_pool")));
        assertFalse(ApiMods.isCategorySupported(ResourceLocation.tryParse("bloodmagic:altar")));
        assertFalse(ApiMods.isCategorySupported(ResourceLocation.tryParse("farmersdelight:cooking")));
        assertFalse(ApiMods.isCategorySupported(null));
    }

    @Test
    public void testRecipeFilterConfigIncludeUnsupported() {
        ClientSearchFilter.Config config = ClientSearchFilter.Config.getInstance();
        config.resetDefaults();
        assertFalse(config.isIncludeUnsupported(), "Default should be false (unsupported recipes excluded)");

        config.setIncludeUnsupported(true);
        assertTrue(config.isIncludeUnsupported());

        config.setIncludeUnsupported(false);
        assertFalse(config.isIncludeUnsupported());
    }

    @Test
    public void testGenericUnsupportedNodeBadge() {
        ApiModelNode supportedNode = ApiModelNode.create("GT Centrifuge", 20.0, 30.0, com.gtceu.calcboard.ApiModelTypes.Voltage.LV);
        List<ApiModelProps.Badge> badgesSupported = ApiModelProps.Badges.getBadgesForNode(supportedNode);
        boolean hasGenericBadge = badgesSupported.stream().anyMatch(b -> b.text().contains("Generic") || b.text().contains("수동") || b.text().contains("node_badge.generic_unsupported"));
        assertFalse(hasGenericBadge, "Supported node must not have generic badge");

        ApiModelNode unsupportedNode = ApiModelNode.create("Mekanism Crusher", 20.0, 0.0, com.gtceu.calcboard.ApiModelTypes.Voltage.ULV);
        unsupportedNode.getProperties().set(ApiModelProps.IS_GENERIC_UNSUPPORTED, true);
        List<ApiModelProps.Badge> badgesUnsupported = ApiModelProps.Badges.getBadgesForNode(unsupportedNode);
        boolean hasGenericBadge2 = badgesUnsupported.stream().anyMatch(b -> b.text().contains("Generic") || b.text().contains("수동") || b.text().contains("node_badge.generic_unsupported"));
        assertTrue(hasGenericBadge2, "Unsupported node must have generic badge");
    }
}
