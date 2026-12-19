package com.gtceu.calcboard.client.gui.search;

import com.gtceu.calcboard.api.model.RecipeNode;
import com.gtceu.calcboard.api.model.SearchableRecipe;
import com.gtceu.calcboard.api.solver.OreLineSwapper;
import com.gtceu.calcboard.client.gui.dialog.RecipeSearchNodeSpawner;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The recipes of the recipe viewer, looked up per machine category. Create a new one for every action,
 * so it never holds on to recipes from before a reload.
 */
public final class IndexedRecipeSource implements OreLineSwapper.RecipeSource {

    private final List<SearchableRecipe> recipes = RecipeSearchCacheManager.getGlobalRecipes();
    private final Map<ResourceLocation, List<SearchableRecipe>> byCategory = new HashMap<>();

    @Override
    public List<SearchableRecipe> inCategory(ResourceLocation categoryId) {
        if (categoryId == null) return List.of();
        // The index keeps only the path of a category, so recipes from same-named categories are
        // told apart when they are built.
        return byCategory.computeIfAbsent(categoryId, id -> recipes.stream()
                .filter(recipe -> id.getPath().equalsIgnoreCase(recipe.categoryId()) || id.toString().equalsIgnoreCase(recipe.categoryId()))
                .toList());
    }

    @Override
    public RecipeNode build(SearchableRecipe recipe) {
        return RecipeSearchNodeSpawner.convertRecipeToNode(recipe.recipe());
    }
}
