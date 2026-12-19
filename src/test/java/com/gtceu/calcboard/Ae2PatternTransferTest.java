package com.gtceu.calcboard;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.Set;

public class Ae2PatternTransferTest {

    @Test
    public void testIsPatternEncodingScreenValidation() {
        Assertions.assertFalse(IntegrationAe2Gui.PatternTerm.isPatternEncodingScreen(null));

        Screen dummyScreen = new Screen(Component.literal("Dummy")) {};
        Assertions.assertFalse(IntegrationAe2Gui.PatternTerm.isPatternEncodingScreen(dummyScreen));
    }

    @Test
    public void testTransferBoMRejectsInvalidInputsSafely() {
        Assertions.assertFalse(IntegrationAe2Gui.Transfer.transferBoMToPatternTerminal(null, null, Collections.emptySet()));

        Screen dummyScreen = new Screen(Component.literal("Dummy")) {};
        ApiCatalogParts.Summary emptySummary = new ApiCatalogParts.Summary(List.of(), List.of(), 0, 0);
        Assertions.assertFalse(IntegrationAe2Gui.Transfer.transferBoMToPatternTerminal(dummyScreen, emptySummary, Collections.emptySet()));
    }

    @Test
    public void testBoMPreparedFilteringBehavior() {
        ResourceLocation casingId = ResourceLocation.tryParse("gtceu:solid_machine_casing");
        ResourceLocation controllerId = ResourceLocation.tryParse("gtceu:electric_blast_furnace");

        ApiCatalogParts.Summary.BOMItemEntry casingEntry = new ApiCatalogParts.Summary.BOMItemEntry(
                casingId, "Solid Machine Casing", 10, 0, 10, ApiCatalogParts.Category.CASING, List.of("Electric Blast Furnace")
        );
        ApiCatalogParts.Summary.BOMItemEntry controllerEntry = new ApiCatalogParts.Summary.BOMItemEntry(
                controllerId, "Electric Blast Furnace", 1, 0, 1, ApiCatalogParts.Category.CONTROLLER, List.of("Electric Blast Furnace")
        );

        ApiCatalogParts.Summary summary = new ApiCatalogParts.Summary(
                List.of(casingEntry, controllerEntry),
                List.of(),
                1,
                2
        );

        Set<ResourceLocation> preparedAll = Set.of(casingId, controllerId);
        ApiCatalogParts.Summary filtered = summary.filterPrepared(preparedAll);
        Assertions.assertTrue(filtered.aggregatedItems().isEmpty());

        Set<ResourceLocation> preparedCasing = Set.of(casingId);
        ApiCatalogParts.Summary filteredRemaining = summary.filterPrepared(preparedCasing);
        Assertions.assertEquals(1, filteredRemaining.aggregatedItems().size());
        Assertions.assertEquals(controllerId, filteredRemaining.aggregatedItems().get(0).itemId());
    }

    @Test
    public void testAllBoMItemsIncludedInPatternInputs() {
        Assertions.assertTrue(IntegrationAe2Gui.Transfer.buildPatternIngredients(null).isEmpty());

        ResourceLocation casingId = ResourceLocation.tryParse("minecraft:iron_block");
        ResourceLocation controllerId = ResourceLocation.tryParse("minecraft:furnace");

        ApiCatalogParts.Summary.BOMItemEntry casingEntry = new ApiCatalogParts.Summary.BOMItemEntry(
                casingId, "Iron Block", 10, 0, 10, ApiCatalogParts.Category.CASING, List.of("Blast Furnace")
        );
        ApiCatalogParts.Summary.BOMItemEntry controllerEntry = new ApiCatalogParts.Summary.BOMItemEntry(
                controllerId, "Furnace", 1, 0, 1, ApiCatalogParts.Category.CONTROLLER, List.of("Blast Furnace")
        );

        ApiCatalogParts.Summary summary = new ApiCatalogParts.Summary(
                List.of(casingEntry, controllerEntry),
                List.of(),
                1,
                2
        );

        var ingredients = IntegrationAe2Gui.Transfer.buildPatternIngredients(summary);
        Assertions.assertEquals(2, ingredients.size());
        Assertions.assertEquals(10, ingredients.get(0).get(0).amount());
        Assertions.assertEquals(1, ingredients.get(1).get(0).amount());
    }
}
