package com.gtceu.calcboard;

import com.gtceu.calcboard.ClientSearch.ParsedQuery;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

public class RecipeSpecificationTest {

    private ApiModelRecipe.Searchable recipeA;
    private ApiModelRecipe.Searchable recipeB;
    private ApiModelRecipe.Searchable unsupportedRecipe;
    private ResourceLocation recipeIdA;
    private ResourceLocation recipeIdB;

    @BeforeEach
    public void setup() {
        recipeIdA = ResourceLocation.tryParse("gtceu:recipe_a");
        recipeIdB = ResourceLocation.tryParse("gtceu:recipe_b");

        recipeA = new ApiModelRecipe.Searchable(
                null,
                recipeIdA,
                "Chemical Reactor Nitrogen",
                "gtceu",
                "gtceu:chemical_reactor",
                "Chemical Reactor",
                "nitrogen",
                "ammonia",
                new ResourceLocation[]{ResourceLocation.tryParse("gtceu:nitrogen")},
                new ResourceLocation[]{ResourceLocation.tryParse("gtceu:ammonia")},
                new String[]{"Nitrogen"},
                new String[]{"Ammonia"},
                true
        );

        recipeB = new ApiModelRecipe.Searchable(
                null,
                recipeIdB,
                "Electric Blast Furnace Steel",
                "gtceu",
                "gtceu:electric_blast_furnace",
                "Electric Blast Furnace",
                "iron oxygen",
                "steel slag",
                new ResourceLocation[]{ResourceLocation.tryParse("minecraft:iron_ingot")},
                new ResourceLocation[]{ResourceLocation.tryParse("gtceu:steel_ingot")},
                new String[]{"Iron Ingot"},
                new String[]{"Steel Ingot"},
                true
        );

        unsupportedRecipe = new ApiModelRecipe.Searchable(
                null,
                ResourceLocation.tryParse("custom:unsupported"),
                "Unsupported Magic Craft",
                "custom",
                "custom:altar",
                "Altar",
                "dust",
                "gem",
                null,
                null,
                null,
                null,
                false
        );
    }

    @Test
    public void testCategoryBlacklistSpecification() {
        ClientSearchFilter.Config config = ClientSearchFilter.Config.getInstance();
        config.resetDefaults();
        config.setCategoryExcluded("gtceu:chemical_reactor", true);

        ClientSearch.ExecContext context = new ClientSearch.ExecContext(
                null, false, Set.of(), config, false
        );

        ClientSearch.CategoryBlacklist spec = new ClientSearch.CategoryBlacklist();
        assertFalse(spec.isSatisfiedBy(recipeA, context));
        assertTrue(spec.isSatisfiedBy(recipeB, context));

        config.setCategoryExcluded("gtceu:chemical_reactor", false);
        assertTrue(spec.isSatisfiedBy(recipeA, context));
    }

    @Test
    public void testSupportedRecipeSpecification() {
        ClientSearchFilter.Config config = ClientSearchFilter.Config.getInstance();
        config.setIncludeUnsupported(false);

        ClientSearch.ExecContext context = new ClientSearch.ExecContext(
                null, false, Set.of(), config, false
        );

        ClientSearch.Supported spec = new ClientSearch.Supported();
        assertTrue(spec.isSatisfiedBy(recipeA, context));
        assertFalse(spec.isSatisfiedBy(unsupportedRecipe, context));

        config.setIncludeUnsupported(true);
        assertTrue(spec.isSatisfiedBy(unsupportedRecipe, context));
        config.setIncludeUnsupported(false);
    }

    @Test
    public void testFavoriteOnlySpecification() {
        ClientSearch.ExecContext contextFavOnly = new ClientSearch.ExecContext(
                null, true, Set.of(recipeIdA), null, false
        );
        ClientSearch.ExecContext contextAll = new ClientSearch.ExecContext(
                null, false, Set.of(recipeIdA), null, false
        );

        ClientSearch.FavoriteOnly spec = new ClientSearch.FavoriteOnly();
        assertTrue(spec.isSatisfiedBy(recipeA, contextFavOnly));
        assertFalse(spec.isSatisfiedBy(recipeB, contextFavOnly));

        assertTrue(spec.isSatisfiedBy(recipeA, contextAll));
        assertTrue(spec.isSatisfiedBy(recipeB, contextAll));
    }

    @Test
    public void testParsedQuerySpecification() {
        ParsedQuery queryNitrogen = ClientSearch.parseQuery("nitrogen");
        ParsedQuery querySteel = ClientSearch.parseQuery("steel");

        ClientSearch.QuerySpec specNitrogen = new ClientSearch.QuerySpec(queryNitrogen);
        ClientSearch.QuerySpec specSteel = new ClientSearch.QuerySpec(querySteel);

        assertTrue(specNitrogen.isSatisfiedBy(recipeA, null));
        assertFalse(specNitrogen.isSatisfiedBy(recipeB, null));

        assertFalse(specSteel.isSatisfiedBy(recipeA, null));
        assertTrue(specSteel.isSatisfiedBy(recipeB, null));
    }

    @Test
    public void testAndShortCircuitEvaluation() {
        AtomicBoolean secondEvaluated = new AtomicBoolean(false);

        ClientSearch.Spec falseSpec = (r, c) -> false;
        ClientSearch.Spec probeSpec = (r, c) -> {
            secondEvaluated.set(true);
            return true;
        };

        ClientSearch.And andSpec = new ClientSearch.And(falseSpec, probeSpec);
        boolean result = andSpec.isSatisfiedBy(recipeA, null);

        assertFalse(result);
        assertFalse(secondEvaluated.get());
    }

    @Test
    public void testOrShortCircuitEvaluation() {
        AtomicBoolean secondEvaluated = new AtomicBoolean(false);

        ClientSearch.Spec trueSpec = (r, c) -> true;
        ClientSearch.Spec probeSpec = (r, c) -> {
            secondEvaluated.set(true);
            return false;
        };

        ClientSearch.Or orSpec = new ClientSearch.Or(trueSpec, probeSpec);
        boolean result = orSpec.isSatisfiedBy(recipeA, null);

        assertTrue(result);
        assertFalse(secondEvaluated.get());
    }

    @Test
    public void testNotSpecification() {
        ClientSearch.Spec trueSpec = (r, c) -> true;
        ClientSearch.Not notSpec = new ClientSearch.Not(trueSpec);

        assertFalse(notSpec.isSatisfiedBy(recipeA, null));
    }

    @Test
    public void testRecipeQuerySpecificationBuilderCostOrdering() {
        ClientSearchFilter.Config config = ClientSearchFilter.Config.getInstance();
        config.setCategoryExcluded("gtceu:chemical_reactor", true);

        ClientSearch.ExecContext context = new ClientSearch.ExecContext(
                null, true, Set.of(recipeIdB), config, false
        );

        ParsedQuery query = ClientSearch.parseQuery("steel");
        ClientSearch.Spec composite = ClientSearch.SpecBuilder.buildDefault(query, context);

        assertInstanceOf(ClientSearch.And.class, composite);
        ClientSearch.And andSpec = (ClientSearch.And) composite;
        List<ClientSearch.Spec> specs = andSpec.getSpecifications();

        assertTrue(specs.size() >= 2);
        for (int i = 0; i < specs.size() - 1; i++) {
            assertTrue(specs.get(i).getCost() <= specs.get(i + 1).getCost());
        }

        assertFalse(composite.isSatisfiedBy(recipeA, context));
        assertTrue(composite.isSatisfiedBy(recipeB, context));

        config.resetDefaults();
    }
}
