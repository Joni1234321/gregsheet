package com.gtceu.calcboard.client.gui.search.spec;

import com.gtceu.calcboard.api.model.SearchableRecipe;

/**
 * Standard specification predicate contract for searchable recipes.
 */
public interface RecipeSpecification {

    boolean isSatisfiedBy(SearchableRecipe recipe, SearchExecutionContext context);

    default int getCost() {
        return 50;
    }
}
