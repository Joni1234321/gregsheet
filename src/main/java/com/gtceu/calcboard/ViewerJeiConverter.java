package com.gtceu.calcboard;

import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.IntStream;

/** Turns a JEI recipe into a board node. */
public class ViewerJeiConverter {

    private static final Map<ResourceLocation, ResourceLocation> VANILLA_CATEGORY_ICON_FALLBACKS = Map.of(
            ResourceLocation.tryParse("minecraft:smelting"), ResourceLocation.tryParse("minecraft:furnace"),
            ResourceLocation.tryParse("minecraft:blasting"), ResourceLocation.tryParse("minecraft:blast_furnace"),
            ResourceLocation.tryParse("minecraft:smoking"), ResourceLocation.tryParse("minecraft:smoker"),
            ResourceLocation.tryParse("minecraft:crafting"), ResourceLocation.tryParse("minecraft:crafting_table"),
            ResourceLocation.tryParse("minecraft:stonecutting"), ResourceLocation.tryParse("minecraft:stonecutter"),
            ResourceLocation.tryParse("minecraft:smithing"), ResourceLocation.tryParse("minecraft:smithing_table"),
            ResourceLocation.tryParse("minecraft:brewing"), ResourceLocation.tryParse("minecraft:brewing_stand"),
            ResourceLocation.tryParse("minecraft:campfire_cooking"), ResourceLocation.tryParse("minecraft:campfire"),
            ResourceLocation.tryParse("minecraft:anvil"), ResourceLocation.tryParse("minecraft:anvil")
    );

    static ResourceLocation categoryId(IRecipeCategory<?> category) {
        return category.getRecipeType() != null ? category.getRecipeType().getUid() : null;
    }

    static boolean isGT(Object recipe, ResourceLocation catId) {
        return CompatGregtechRecipes.Handler.isGTRecipe(recipe) || (catId != null && CompatGregtechRecipes.Handler.isGTCategoryNamespace(catId.getNamespace()));
    }

    private static void addAll(List<CoreModelRecipe.Stack> target, List<CoreModelRecipe.Stack> source) {
        if (source != null) target.addAll(source);
    }

    public static <T> CoreModelNode convert(ViewerJei.Wrapper<T> wrapper) {
        if (wrapper == null || wrapper.recipe() == null) return null;
        IRecipeCategory<T> category = wrapper.category();
        T recipe = wrapper.recipe();
        ResourceLocation catId = categoryId(category);

        String catName = "";
        try {
            Component comp = category.getTitle();
            if (comp != null) catName = comp.getString();
        } catch (Throwable ignored) {}
        if (catName.isEmpty() && catId != null) catName = formatName(catId.getPath());

        ViewerJei.Layouts collector = ViewerJei.Layouts.of(category, recipe);
        List<CoreModelRecipe.Stack> inputs = new ArrayList<>();
        List<CoreModelRecipe.Stack> outputs = new ArrayList<>();
        boolean isGT = isGT(recipe, catId);
        CoreModelRecipe.Details details = new CoreModelRecipe.Details();
        if (isGT) {
            CompatGregtechRecipes.Handler.extractGTRecipeDetails(recipe, details);
            CompatGregtechRecipes.Handler.adaptRecipeDetails(null, recipe, details);
            addAll(inputs, CompatGregtechRecipes.Handler.extractGTRecipeContents(recipe, "inputs"));
            addAll(inputs, CompatGregtechRecipes.Handler.extractTickIngredients(recipe, "tickInputs", details.durationTicks));
            addAll(outputs, CompatGregtechRecipes.Handler.extractGTRecipeContents(recipe, "outputs"));
            addAll(outputs, CompatGregtechRecipes.Handler.extractTickIngredients(recipe, "tickOutputs", details.durationTicks));
        }
        if (inputs.isEmpty()) inputs.addAll(collector.extract(false));
        if (outputs.isEmpty()) outputs.addAll(collector.extract(true));
        if (isGT) {
            syncSlotChances(inputs, CompatGregtechRecipes.Handler.extractGTRecipeContents(recipe, "inputs"));
            syncSlotChances(outputs, CompatGregtechRecipes.Handler.extractGTRecipeContents(recipe, "outputs"));
        }
        if (inputs.isEmpty() || outputs.isEmpty()) extractVanillaRecipeContents(recipe, inputs, outputs);

        String ns = catId != null ? catId.getNamespace() : null;
        if (!isGT && CoreUtil.ModCompat.isThermalLoaded() && "thermal".equals(ns)) {
            CompatThermal.Recipes.adaptRecipeDetails(null, recipe, details);
        } else if (!isGT && CoreUtil.ModCompat.isCreateLoaded() && ns != null && !"create_new_age".equals(ns) && CoreUtil.ModCompat.isCreateFamilyNamespace(ns)) {
            CompatCreate.Recipes.adaptRecipeDetails(null, recipe, details);
        } else if (!isGT && CoreUtil.ModCompat.isCreateNewAgeLoaded() && CompatNewAge.Recipes.MOD_ID.equals(ns)) {
            CompatNewAge.Recipes.adaptRecipeDetails(null, recipe, details);
        }
        if ("systeams".equals(ns)) {
            var adapter = CoreMods.getAdapterForModId("systeams");
            if (adapter != null) adapter.adaptRecipeDetails(null, recipe, details);
        }

        // Furnace-type recipes take their cooking time; crafting and stonecutting are instant. None use power.
        Double vanillaTicks = recipe instanceof AbstractCookingRecipe cr ? Double.valueOf(cr.getCookingTime())
                : catId == null ? null
                : CompatGregtech.VANILLA_COOKING_RECIPE_TYPES.contains(catId) ? Double.valueOf(200.0)
                : catId.equals(ResourceLocation.tryParse("minecraft:crafting")) || catId.equals(ResourceLocation.tryParse("minecraft:stonecutting")) ? Double.valueOf(0.0)
                : null;
        if (vanillaTicks != null) {
            details.durationTicks = vanillaTicks;
            details.eut = 0.0;
            details.energyType = CoreModelTypes.Energy.NONE;
        }

        if (details.overrideOutputs && !details.customOutputs.isEmpty()) {
            outputs.clear();
            outputs.addAll(details.customOutputs);
        }
        inputs.addAll(details.extraInputs);

        String inputItemName = !inputs.isEmpty() ? inputs.get(0).getDisplayName() : (!outputs.isEmpty() ? outputs.get(0).getDisplayName() : null);
        String name = !catName.isEmpty() ? (inputItemName != null ? catName + " (" + inputItemName + ")" : catName)
                : inputItemName != null ? inputItemName + " Recipe" : "Recipe";

        CoreModelNode node = CoreModelNode.create(catId, name, details.durationTicks, details.eut, details.tier);
        node.setGenerator(details.isGenerator);
        if (details.energyType != null && details.energyType != CoreModelTypes.Energy.ELECTRIC_EU) node.setEnergyType(details.energyType);
        List<ResourceLocation> workstations = node.getAvailableWorkstations();
        workstations.clear();

        if (catId != null) {
            node.setRecipeCategoryId(catId);
            CoreCatalogCapabilities.Capability cap = CoreCatalogCapabilities.getInstance().getCapability(catId);
            if (cap != null && !cap.availableWorkstations().isEmpty()) {
                workstations.addAll(cap.availableWorkstations());
                if (cap.hasMultiblockOption() && !cap.hasSingleblockOption()) {
                    node.setMultiblock(true);
                    workstations.removeIf(ws -> !CoreCatalogMultiblocks.isMultiblock(ws));
                }
            }
        }

        IJeiRuntime runtime = ViewerJeiAdapter.getJeiRuntime();
        if (runtime != null && category.getRecipeType() != null) {
            for (ItemStack is : catalystItems(runtime, category)) addIfMissing(workstations, ForgeRegistries.ITEMS.getKey(is.getItem()));
        }
        if (recipe instanceof Recipe<?> vanillaRecipe) {
            try {
                ItemStack toast = vanillaRecipe.getToastSymbol();
                if (toast != null && !toast.isEmpty()) addIfMissing(workstations, ForgeRegistries.ITEMS.getKey(toast.getItem()));
            } catch (Throwable ignored) {}
        }

        ResourceLocation icon = null;
        if (!workstations.isEmpty()) {
            var adapter = CoreMods.getAdapterForNode(node);
            CoreModelTypes.Voltage initialTier = details.tier != null ? details.tier : CoreModelTypes.Voltage.LV;
            if (adapter != null) initialTier = adapter.sanitizeTargetTier(node, initialTier);
            ResourceLocation tieredWs = !node.isMultiblock() ? node.getWorkstationForTier(initialTier) : null;
            icon = tieredWs != null && (workstations.contains(tieredWs) || ForgeRegistries.ITEMS.containsKey(tieredWs))
                    ? tieredWs
                    : workstations.stream().filter(ws -> ws != null && !CoreCatalogMultiblocks.isMultiblock(ws)).findFirst().orElse(workstations.get(0));
        }
        if (icon == null && catId != null) {
            icon = ForgeRegistries.ITEMS.containsKey(catId) ? catId : VANILLA_CATEGORY_ICON_FALLBACKS.getOrDefault(catId, catId);
        }
        if (icon != null) {
            node.setMachineIcon(icon);
            if (!workstations.contains(icon)) workstations.add(0, icon);
        }

        boolean onlyMultiblocks = !workstations.isEmpty()
                && workstations.stream().allMatch(ws -> CoreCatalogMultiblocks.isMultiblock(ws) || CoreModelNode.isMultiblockWorkstation(ws));
        if (onlyMultiblocks) {
            node.setMultiblock(true);
            usePreferredMultiblockIcon(node);
        }

        CoreModelProps.Extractors.extractAll(recipe, CompatGregtechRecipes.Handler.extractRecipeDataTag(recipe), catId, node.getProperties());

        String modId = ns != null ? ns.toLowerCase(Locale.ROOT) : "";
        boolean isSupported = CoreMods.isCategorySupported(catId) || (!modId.isEmpty() && CoreMods.isRecipeSupported(modId, catId));
        if (!isSupported) node.getProperties().set(CoreModelProps.IS_GENERIC_UNSUPPORTED, true);
        if (details.backingRecipeTemp > 0) node.setRecipeTemperature(details.backingRecipeTemp);
        if (details.circuitNumber >= 0) node.setCircuitNumber(details.circuitNumber);

        if (node.isFusion()) {
            node.setMultiblock(true);
            node.setTargetTier(node.getMinFusionVoltageTier());
            usePreferredMultiblockIcon(node);
        }

        for (CoreModelRecipe.Stack in : inputs) {
            if (in != null && in.getId() != null && !CoreUtil.RecipeConversion.isIgnoredInput(in.getId(), in.getChance())) node.addInput(in);
        }
        for (CoreModelRecipe.Stack out : outputs) {
            if (out != null && out.getId() != null && !CoreUtil.RecipeConversion.isDummyConditionMarker(out.getId())) node.addOutput(out);
        }

        // Install the heating coil or fusion reflector the recipe needs.
        int reqTemp = node.getProperties().get(CompatGregtech.Properties.EBF_TEMPERATURE);
        if (reqTemp <= 0) reqTemp = node.getRecipeTemperature();
        if (reqTemp > 0) {
            var coil = CompatGregtechHardware.Coils.getCoilForTemperature(reqTemp);
            if (coil != null) CompatGregtechHardware.Coils.installCoil(node, coil);
        }
        int reqReflector = node.getProperties().get(CompatGregtech.Properties.REQUIRED_REFLECTOR_TIER);
        if (reqReflector > 0) CompatGregtechHardware.Reflectors.installReflector(node, reqReflector);

        CoreModelPresets.getInstance().applyPresetIfPresent(node);

        var adapter = CoreMods.getAdapterForNode(node);
        CoreModelTypes.Voltage effectiveTier = node.getTargetTier() != null ? node.getTargetTier() : (node.getRecipeTier() != null ? node.getRecipeTier() : CoreModelTypes.Voltage.LV);
        if (adapter != null) effectiveTier = adapter.sanitizeTargetTier(node, effectiveTier);
        node.setTargetTier(effectiveTier);
        List<CoreModelRecipe.Stack> pureInputs = node.getInputs();
        var projectionProvider = CoreMods.findExtension(node, CoreMods.PortProjection.class).orElse(null);
        if (projectionProvider != null) pureInputs = projectionProvider.sanitizeLegacyCoreInputs(node, pureInputs);
        node.setBaseSpec(CoreModelRecipe.Spec.of(node.getId(), node.getRecipeCategoryId(), node.getBaseDurationTicks(), node.getBaseEUt(), pureInputs, node.getOutputs()));
        CompatGregtechCombustion.ensureCombustionInputs(node);
        return node;
    }

    private static void usePreferredMultiblockIcon(CoreModelNode node) {
        var adapter = CoreMods.getAdapterForNode(node);
        if (adapter == null) return;
        var preferredWs = adapter.getPreferredMultiblockWorkstation(node, node.getAvailableWorkstations());
        if (preferredWs != null) node.setMachineIcon(preferredWs);
    }

    private static void addIfMissing(List<ResourceLocation> list, ResourceLocation id) {
        if (id != null && !list.contains(id)) list.add(id);
    }

    /** Fills whichever of the lists is empty from a plain Minecraft recipe (smelting, crafting, stonecutting...). */
    public static void extractVanillaRecipeContents(Object recipe, List<CoreModelRecipe.Stack> inputs, List<CoreModelRecipe.Stack> outputs) {
        if (!(recipe instanceof Recipe<?> vanillaRecipe)) return;
        try {
            if (inputs.isEmpty()) {
                for (Ingredient ing : vanillaRecipe.getIngredients()) {
                    if (ing == null || ing.isEmpty()) continue;
                    ItemStack[] items = ing.getItems();
                    if (items == null || items.length == 0) continue;
                    var stack = itemStack(Arrays.asList(items), Math.max(1, items[0].getCount()));
                    if (stack != null) inputs.add(stack);
                }
            }
            if (outputs.isEmpty()) {
                ItemStack result = resultItem(vanillaRecipe);
                var stack = result.isEmpty() ? null : itemStack(List.of(result), Math.max(1, result.getCount()));
                if (stack != null) outputs.add(stack);
            }
        } catch (Throwable ignored) {}
    }

    private static ItemStack resultItem(Recipe<?> recipe) {
        try {
            var level = Minecraft.getInstance().level;
            if (level != null) {
                ItemStack result = recipe.getResultItem(level.registryAccess());
                if (!result.isEmpty()) return result;
            }
        } catch (Throwable ignored) {}
        try {
            ItemStack result = recipe.getResultItem(RegistryAccess.EMPTY);
            if (!result.isEmpty()) return result;
        } catch (Throwable ignored) {}
        try {
            return (ItemStack) recipe.getClass().getMethod("getResultItem").invoke(recipe);
        } catch (Throwable ignored) {
            return ItemStack.EMPTY;
        }
    }

    /** A stack for the first item, with the others as alternatives; null if the item has no id. */
    static CoreModelRecipe.Stack itemStack(List<ItemStack> items, double amount) {
        ItemStack primary = items.get(0);
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(primary.getItem());
        if (id == null) return null;
        var stack = CoreModelRecipe.Stack.item(id, displayName(primary::getHoverName, id), amount);
        for (int i = 1; i < items.size(); i++) addIfMissing(stack.getAlternatives(), ForgeRegistries.ITEMS.getKey(items.get(i).getItem()));
        return stack;
    }

    static String displayName(Supplier<Component> name, ResourceLocation id) {
        try {
            String s = name.get().getString();
            if (!s.isEmpty()) return s;
        } catch (Throwable ignored) {}
        return formatName(id.getPath());
    }

    /** The item catalysts JEI lists for a category (the machines that run it). */
    static List<ItemStack> catalystItems(IJeiRuntime runtime, IRecipeCategory<?> category) {
        List<ItemStack> items = new ArrayList<>();
        try {
            var catalystLookup = runtime.getRecipeManager().createRecipeCatalystLookup(category.getRecipeType());
            if (catalystLookup == null) return items;
            for (ITypedIngredient<?> typed : catalystLookup.get().toList()) {
                if (typed == null) continue;
                ItemStack is = typed.getItemStack().orElse(ItemStack.EMPTY);
                if (is.isEmpty() && typed.getIngredient() instanceof ItemStack s) is = s;
                if (!is.isEmpty()) items.add(is);
            }
        } catch (Throwable ignored) {}
        return items;
    }

    /** "some_item-name" → "Some Item Name". */
    static String formatName(String path) {
        StringBuilder sb = new StringBuilder();
        for (String part : path.split("[_\\-\\s]+")) {
            if (!part.isEmpty()) sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1)).append(' ');
        }
        return sb.toString().trim();
    }

    /** Copies GregTech chances onto matching stacks: same slot first, else the first unused stack with the same id. */
    private static void syncSlotChances(List<CoreModelRecipe.Stack> targetList, List<CoreModelRecipe.Stack> gtList) {
        if (gtList == null || gtList.isEmpty()) return;
        boolean[] used = new boolean[gtList.size()];
        for (int i = 0; i < targetList.size(); i++) {
            CoreModelRecipe.Stack stack = targetList.get(i);
            if (stack == null || stack.getId() == null) continue;
            ResourceLocation id = stack.getId();
            int index = i;
            int j = sameUnused(gtList, used, index, id) ? index
                    : IntStream.range(0, gtList.size()).filter(k -> sameUnused(gtList, used, k, id)).findFirst().orElse(-1);
            if (j < 0) continue;
            stack.setChance(gtList.get(j).getChance());
            stack.setTierChanceBoost(gtList.get(j).getTierChanceBoost());
            used[j] = true;
        }
    }

    private static boolean sameUnused(List<CoreModelRecipe.Stack> list, boolean[] used, int k, ResourceLocation id) {
        return k < list.size() && !used[k] && list.get(k) != null && id.equals(list.get(k).getId());
    }
}
