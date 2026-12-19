package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;

/**
 * Common test fixtures and factory helpers for creating mock nodes, ingredients, and graphs.
 */
public final class TestFixtures {

    private TestFixtures() {}

    public static ApiModelNode createNode(String name, double durationTicks, double eut, ApiModelTypes.Voltage tier) {
        return ApiModelNode.create(name, durationTicks, eut, tier);
    }

    public static ApiModelNode createSimpleMachine(String name, double durationSeconds, double eut, ApiModelTypes.Voltage tier) {
        return ApiModelNode.create(name, durationSeconds * 20.0, eut, tier);
    }

    public static ApiModelRecipe.Stack item(String id, String label, double amount) {
        return ApiModelRecipe.Stack.item(ResourceLocation.tryParse(id), label, amount, 1.0);
    }

    public static ApiModelRecipe.Stack item(String id, String label, double amount, double chance) {
        return ApiModelRecipe.Stack.item(ResourceLocation.tryParse(id), label, amount, chance);
    }

    public static ApiModelRecipe.Stack fluid(String id, String label, double amount) {
        return ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse(id), label, amount, 1.0);
    }

    public static ApiModelRecipe.Stack fluid(String id, String label, double amount, double chance) {
        return ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse(id), label, amount, chance);
    }

    public static ApiCatalogAddon createParallelHatch(String id, String name, int multiplier, boolean powerConstant) {
        ApiCatalogAddon addon = new ApiCatalogAddon(id, name, ApiCatalogAddon.Category.PARALLEL, multiplier + "x Parallel", null);
        addon.setParallelMultiplier(multiplier);
        addon.setPowerConstant(powerConstant);
        return addon;
    }

    public static ApiModelGraph createEmptyGraph() {
        return new ApiModelGraph();
    }
}
