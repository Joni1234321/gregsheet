package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Snapshot capturing a node's hardware attributes, immutable recipe specification, and operational metrics.
 */
public record TestHardwareSnapshot(
        String nodeId,
        ResourceLocation machineIcon,
        ApiModelTypes.Voltage targetTier,
        ApiModelTypes.Voltage recipeTier,
        int parallel,
        int customParallel,
        boolean isMultiblock,
        List<ApiCatalogAddon> addons,
        double baseDurationTicks,
        double baseEUt,
        double singleMachinePower,
        double totalPower,
        double effectiveDurationSeconds,
        com.gtceu.calcboard.ApiModelTypes.Overclock overclockMode,
        ApiModelRecipe.Spec recipeSpec,
        List<Double> inputAmounts,
        List<Double> outputAmounts,
        ApiModelProps.Store properties
) {
    public static TestHardwareSnapshot capture(ApiModelNode node) {
        Objects.requireNonNull(node, "node cannot be null");
        List<ApiCatalogAddon> addonsCopy = new ArrayList<>(node.getAddons().size());
        for (ApiCatalogAddon addon : node.getAddons()) {
            addonsCopy.add(addon.copy());
        }

        List<Double> inputs = extractAmounts(node.getInputs());
        List<Double> outputs = extractAmounts(node.getOutputs());
        ApiModelProps.Store propertiesCopy = new ApiModelProps.Store(node.getProperties());

        return new TestHardwareSnapshot(
                node.getId(),
                node.getMachineIcon(),
                node.getTargetTier(),
                node.getRecipeTier(),
                node.getParallel(),
                node.getCustomParallel(),
                node.isMultiblock(),
                addonsCopy,
                node.getBaseDurationTicks(),
                node.getBaseEUt(),
                node.getSingleMachineEUt(),
                node.getTotalEUt(),
                node.getEffectiveDurationSeconds(),
                node.getOverclockMode(),
                node.getBaseSpec(),
                inputs,
                outputs,
                propertiesCopy
        );
    }

    private static List<Double> extractAmounts(List<ApiModelRecipe.Stack> stacks) {
        List<Double> amounts = new ArrayList<>(stacks.size());
        for (ApiModelRecipe.Stack stack : stacks) {
            amounts.add(stack != null ? stack.getAmount() : 0.0);
        }
        return amounts;
    }

    public void restoreTo(ApiModelNode node) {
        Objects.requireNonNull(node, "node cannot be null");
        node.setMultiblock(isMultiblock);
        node.setTargetTier(targetTier);
        if (recipeTier != null) {
            node.setRecipeTier(recipeTier);
        }
        node.setMachineIcon(machineIcon);
        node.setCustomParallel(customParallel);
        node.setParallel(parallel);

        node.getAddons().clear();
        for (ApiCatalogAddon addon : addons) {
            node.getAddons().add(addon.copy());
        }

        node.setBaseDurationTicks(baseDurationTicks);
        node.setBaseEUt(baseEUt);
        if (overclockMode != null) {
            node.setOverclockMode(overclockMode);
        }
        if (recipeSpec != null) {
            node.setBaseSpec(recipeSpec);
        }
        if (properties != null) {
            node.getProperties().copyFrom(properties);
        }
        node.markOperationalDirty();
        node.markOverclockDirty();
    }
}
