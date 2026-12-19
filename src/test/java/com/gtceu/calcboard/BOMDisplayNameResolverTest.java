package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BOMDisplayNameResolverTest {

    @Test
    void testResolveItemStackNull() {
        ItemStack stack = ApiCatalogParts.Names.resolveItemStack(null);
        assertNotNull(stack);
        assertTrue(stack.isEmpty());
    }

    @Test
    void testResolveFallback() {
        String resolved = ApiCatalogParts.Names.resolve(null, "Fallback Machine");
        assertEquals("Fallback Machine", resolved);
    }

    @Test
    void testResolveUnknownWhenNull() {
        String resolved = ApiCatalogParts.Names.resolve(null, null);
        assertEquals("Unknown", resolved);
    }

    @Test
    void testIsValidDisplayName() {
        assertFalse(ApiCatalogParts.Names.isValidDisplayName(null));
        assertFalse(ApiCatalogParts.Names.isValidDisplayName(""));
        assertFalse(ApiCatalogParts.Names.isValidDisplayName("   "));
        assertFalse(ApiCatalogParts.Names.isValidDisplayName("block.minecraft.stone"));
        assertFalse(ApiCatalogParts.Names.isValidDisplayName("item.gtceu.wrench"));
        assertFalse(ApiCatalogParts.Names.isValidDisplayName("tagprefix.frame"));
        assertFalse(ApiCatalogParts.Names.isValidDisplayName("gtceu.machine.steam_miner"));
        assertFalse(ApiCatalogParts.Names.isValidDisplayName("some.gtceu.block"));

        assertTrue(ApiCatalogParts.Names.isValidDisplayName("Bronze Brick Casing"));
        assertTrue(ApiCatalogParts.Names.isValidDisplayName("ULV Machine Hull"));
        assertTrue(ApiCatalogParts.Names.isValidDisplayName("Water"));
    }

    @Test
    void testHeadlessFormattingFallback() {
        ResourceLocation id = ResourceLocation.tryParse("gtceu:solid_machine_casing");
        String resolved = ApiCatalogParts.Names.resolve(id, null);
        assertNotNull(resolved);
        assertFalse(resolved.isBlank());
        assertEquals("Solid Machine Casing", resolved);
    }
}
