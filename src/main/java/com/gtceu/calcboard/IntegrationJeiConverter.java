package com.gtceu.calcboard;

import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Converts JEI recipes and categories into standard ApiModelNode domain models.
 */
public class IntegrationJeiConverter {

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

    public static <T> ApiModelNode convert(IntegrationJei.Wrapper<T> wrapper) {
        if (wrapper == null) return null;
        return convert(wrapper.category(), wrapper.recipe(), null);
    }

    public static <T> ApiModelNode convert(IRecipeCategory<T> category, T recipe) {
        return convert(category, recipe, null);
    }

    @SuppressWarnings("unchecked")
    public static <T> ApiModelNode convert(IRecipeCategory<T> category, T recipe, ResourceLocation preferredWorkstation) {
        if (recipe == null) return null;
        if (recipe instanceof ApiModelNode rn) {
            return rn.copy();
        }

        ResourceLocation catId = (category != null && category.getRecipeType() != null)
                ? category.getRecipeType().getUid()
                : null;

        String catName = "";
        if (category != null) {
            try {
                Component comp = category.getTitle();
                if (comp != null) catName = comp.getString();
            } catch (Throwable ignored) {}
        }
        if (catName.isEmpty() && catId != null) {
            catName = formatName(catId.getPath());
        }

        // Extract recipe inputs & outputs via Layout Collector
        IntegrationJei.Layouts collector = new IntegrationJei.Layouts();
        if (category != null) {
            try {
                mezz.jei.api.gui.builder.IRecipeLayoutBuilder builder = IntegrationJei.Layouts.createProxyBuilder(collector);
                category.setRecipe(builder, recipe, IntegrationJei.Layouts.EmptyFocusGroup.INSTANCE);
            } catch (Throwable ignored) {}
        }

        List<ApiModelRecipe.Stack> inputs = new ArrayList<>();
        List<ApiModelRecipe.Stack> outputs = new ArrayList<>();

        // Details extraction
        boolean isGT = CompatGregtechRecipes.Handler.isGTRecipe(recipe) || (catId != null && CompatGregtechRecipes.Handler.isGTCategoryNamespace(catId.getNamespace()));
        ApiModelRecipe.Details details = new ApiModelRecipe.Details();
        if (isGT) {
            CompatGregtechRecipes.Handler.extractGTRecipeDetails(recipe, details);
            CompatGregtechRecipes.Handler.adaptRecipeDetails(null, recipe, details);
        }

        if (isGT) {
            List<ApiModelRecipe.Stack> gtIns = CompatGregtechRecipes.Handler.extractGTRecipeContents(recipe, "inputs");
            List<ApiModelRecipe.Stack> gtOuts = CompatGregtechRecipes.Handler.extractGTRecipeContents(recipe, "outputs");
            List<ApiModelRecipe.Stack> gtTickIns = CompatGregtechRecipes.Handler.extractTickIngredients(recipe, "tickInputs", details.durationTicks);
            List<ApiModelRecipe.Stack> gtTickOuts = CompatGregtechRecipes.Handler.extractTickIngredients(recipe, "tickOutputs", details.durationTicks);
            if (gtIns != null && !gtIns.isEmpty()) inputs.addAll(gtIns);
            if (gtTickIns != null && !gtTickIns.isEmpty()) inputs.addAll(gtTickIns);
            if (gtOuts != null && !gtOuts.isEmpty()) outputs.addAll(gtOuts);
            if (gtTickOuts != null && !gtTickOuts.isEmpty()) outputs.addAll(gtTickOuts);
        }

        if (inputs.isEmpty()) {
            inputs.addAll(collector.extractInputs());
        }
        if (outputs.isEmpty()) {
            outputs.addAll(collector.extractOutputs());
        }

        if (isGT && !inputs.isEmpty()) {
            syncSlotChances(inputs, CompatGregtechRecipes.Handler.extractGTRecipeContents(recipe, "inputs"));
        }

        if (isGT && !outputs.isEmpty()) {
            syncSlotChances(outputs, CompatGregtechRecipes.Handler.extractGTRecipeContents(recipe, "outputs"));
        }

        // Vanilla Recipe Fallback extraction (Smelting, Crafting, Blasting, Stonecutting, etc.)
        if (inputs.isEmpty() || outputs.isEmpty()) {
            extractVanillaRecipeContents(recipe, inputs, outputs);
        }

        if (!isGT && ApiUtil.ModCompat.isThermalLoaded() && catId != null && "thermal".equals(catId.getNamespace())) {
            CompatThermal.Recipes.adaptRecipeDetails(null, recipe, details);
        } else if (!isGT && ApiUtil.ModCompat.isCreateLoaded() && catId != null && !"create_new_age".equals(catId.getNamespace()) && ApiUtil.ModCompat.isCreateFamilyNamespace(catId.getNamespace())) {
            CompatCreate.Recipes.adaptRecipeDetails(null, recipe, details);
        } else if (!isGT && ApiUtil.ModCompat.isCreateNewAgeLoaded() && catId != null && CompatNewAge.Recipes.MOD_ID.equals(catId.getNamespace())) {
            CompatNewAge.Recipes.adaptRecipeDetails(null, recipe, details);
        }

        if (catId != null && "systeams".equals(catId.getNamespace())) {
            var adapter = ApiMods.getAdapterForModId("systeams");
            if (adapter != null) {
                adapter.adaptRecipeDetails(null, recipe, details);
            }
        }

        if (recipe instanceof net.minecraft.world.item.crafting.AbstractCookingRecipe cr) {
            details.durationTicks = cr.getCookingTime();
            details.eut = 0.0;
            details.energyType = ApiModelTypes.Energy.NONE;
        } else if (catId != null && CompatGregtech.VANILLA_COOKING_RECIPE_TYPES.contains(catId)) {
            details.durationTicks = 200.0;
            details.eut = 0.0;
            details.energyType = ApiModelTypes.Energy.NONE;
        } else if (catId != null && (catId.equals(ResourceLocation.tryParse("minecraft:crafting")) || catId.equals(ResourceLocation.tryParse("minecraft:stonecutting")))) {
            details.durationTicks = 0.0;
            details.eut = 0.0;
            details.energyType = ApiModelTypes.Energy.NONE;
        }

        if (details.overrideOutputs && !details.customOutputs.isEmpty()) {
            outputs.clear();
            outputs.addAll(details.customOutputs);
        }
        if (!details.extraInputs.isEmpty()) {
            inputs.addAll(details.extraInputs);
        }

        String inputItemName = !inputs.isEmpty() ? inputs.get(0).getDisplayName() : (!outputs.isEmpty() ? outputs.get(0).getDisplayName() : null);
        String name;
        if (preferredWorkstation != null) {
            String wsName = formatName(preferredWorkstation.getPath());
            name = (inputItemName != null) ? wsName + " (" + inputItemName + ")" : wsName;
        } else if (!catName.isEmpty()) {
            name = (inputItemName != null) ? catName + " (" + inputItemName + ")" : catName;
        } else if (inputItemName != null) {
            name = inputItemName + " Recipe";
        } else {
            name = "Recipe";
        }

        ApiModelNode node = ApiModelNode.create(preferredWorkstation != null ? preferredWorkstation : catId, name, details.durationTicks, details.eut, details.tier);
        node.setGenerator(details.isGenerator);
        if (details.energyType != null && details.energyType != ApiModelTypes.Energy.ELECTRIC_EU) {
            node.setEnergyType(details.energyType);
        }
        node.getAvailableWorkstations().clear();

        if (catId != null) {
            node.setRecipeCategoryId(catId);
            com.gtceu.calcboard.ApiCatalogCapabilities.Capability cap = ApiCatalogCapabilities.getInstance().getCapability(catId);
            if (cap != null && !cap.availableWorkstations().isEmpty()) {
                node.getAvailableWorkstations().addAll(cap.availableWorkstations());
                if (cap.hasMultiblockOption() && !cap.hasSingleblockOption()) {
                    node.setMultiblock(true);
                    node.getAvailableWorkstations().removeIf(ws -> !ApiCatalogMultiblocks.isMultiblock(ws));
                }
            }
        }

        IJeiRuntime runtime = IntegrationJeiAdapter.getJeiRuntime();
        if (runtime != null && category != null && category.getRecipeType() != null) {
            populateCatalystWorkstations(runtime, category, node);
        }

        // Fallback workstation from vanilla Recipe.getToastSymbol()
        if (recipe instanceof Recipe<?> vanillaRecipe) {
            try {
                ItemStack toast = vanillaRecipe.getToastSymbol();
                if (toast != null && !toast.isEmpty()) {
                    ResourceLocation tId = ForgeRegistries.ITEMS.getKey(toast.getItem());
                    if (tId != null && !node.getAvailableWorkstations().contains(tId)) {
                        node.getAvailableWorkstations().add(tId);
                    }
                }
            } catch (Throwable ignored) {}
        }

        ResourceLocation icon = preferredWorkstation;
        if (icon == null && !node.getAvailableWorkstations().isEmpty()) {
            var adapter = ApiMods.getAdapterForNode(node);
            ApiModelTypes.Voltage initialTier = details.tier != null ? details.tier : ApiModelTypes.Voltage.LV;
            if (adapter != null) {
                initialTier = adapter.sanitizeTargetTier(node, initialTier);
            }
            ResourceLocation tieredWs = !node.isMultiblock() ? node.getWorkstationForTier(initialTier) : null;
            if (tieredWs != null && (node.getAvailableWorkstations().contains(tieredWs) || ForgeRegistries.ITEMS.containsKey(tieredWs))) {
                icon = tieredWs;
            } else {
                icon = findPreferredWorkstation(node.getAvailableWorkstations());
            }
        }
        if (icon == null && catId != null) {
            if (ForgeRegistries.ITEMS.containsKey(catId)) {
                icon = catId;
            } else {
                icon = VANILLA_CATEGORY_ICON_FALLBACKS.getOrDefault(catId, catId);
            }
        }
        if (icon != null) {
            node.setMachineIcon(icon);
            if (!node.getAvailableWorkstations().contains(icon)) {
                node.getAvailableWorkstations().add(0, icon);
            }
        }

        boolean hasAnySingle = false;
        boolean hasAnyMulti = false;
        for (ResourceLocation ws : node.getAvailableWorkstations()) {
            if (ApiCatalogMultiblocks.isMultiblock(ws) || ApiModelNode.isMultiblockWorkstation(ws)) {
                hasAnyMulti = true;
            } else {
                hasAnySingle = true;
            }
        }
        if (hasAnyMulti && !hasAnySingle) {
            node.setMultiblock(true);
            var adapter = ApiMods.getAdapterForNode(node);
            if (adapter != null) {
                var preferredWs = adapter.getPreferredMultiblockWorkstation(node, node.getAvailableWorkstations());
                if (preferredWs != null) {
                    node.setMachineIcon(preferredWs);
                }
            }
        }

        // Extensible property pipeline
        CompoundTag recipeDataTag = CompatGregtechRecipes.Handler.extractRecipeDataTag(recipe);
        com.gtceu.calcboard.ApiModelProps.Extractors.extractAll(recipe, recipeDataTag, catId, node.getProperties());

        String modId = catId != null ? catId.getNamespace().toLowerCase(Locale.ROOT) : "";
        boolean isSupported = ApiMods.isCategorySupported(catId);
        if (!isSupported && !modId.isEmpty()) {
            isSupported = ApiMods.isRecipeSupported(modId, catId);
        }
        if (!isSupported) {
            node.getProperties().set(com.gtceu.calcboard.ApiModelProps.IS_GENERIC_UNSUPPORTED, true);
        }

        if (details.backingRecipeTemp > 0) {
            node.setRecipeTemperature(details.backingRecipeTemp);
        }

        if (details.circuitNumber >= 0) {
            node.setCircuitNumber(details.circuitNumber);
        }

        if (node.isFusion()) {
            node.setMultiblock(true);
            ApiModelTypes.Voltage minTier = node.getMinFusionVoltageTier();
            node.setTargetTier(minTier);
            var adapter = ApiMods.getAdapterForNode(node);
            if (adapter != null) {
                var preferredWs = adapter.getPreferredMultiblockWorkstation(node, node.getAvailableWorkstations());
                if (preferredWs != null) {
                    node.setMachineIcon(preferredWs);
                }
            }
        }

        for (ApiModelRecipe.Stack in : inputs) {
            if (in != null && in.getId() != null && !ApiUtil.RecipeConversion.isIgnoredInput(in.getId(), in.getChance())) {
                node.addInput(in);
            }
        }
        for (ApiModelRecipe.Stack out : outputs) {
            if (out != null && out.getId() != null && !ApiUtil.RecipeConversion.isDummyConditionMarker(out.getId())) {
                node.addOutput(out);
            }
        }

        // Auto-provision Heating Coil if temperature is required
        int reqTemp = node.getProperties().get(com.gtceu.calcboard.CompatGregtech.Properties.EBF_TEMPERATURE);
        if (reqTemp <= 0) reqTemp = node.getRecipeTemperature();
        if (reqTemp > 0) {
            var coil = com.gtceu.calcboard.CompatGregtechHardware.Coils.getCoilForTemperature(reqTemp);
            if (coil != null) {
                com.gtceu.calcboard.CompatGregtechHardware.Coils.installCoil(node, coil);
            }
        }

        // Auto-provision Fusion Reflector if required
        int reqReflector = node.getProperties().get(com.gtceu.calcboard.CompatGregtech.Properties.REQUIRED_REFLECTOR_TIER);
        if (reqReflector > 0) {
            com.gtceu.calcboard.CompatGregtechHardware.Reflectors.installReflector(node, reqReflector);
        }

        if (preferredWorkstation == null) {
            com.gtceu.calcboard.ApiModelPresets.getInstance().applyPresetIfPresent(node);
        }

        var adapter = ApiMods.getAdapterForNode(node);
        ApiModelTypes.Voltage effectiveTier = node.getTargetTier() != null ? node.getTargetTier() : (node.getRecipeTier() != null ? node.getRecipeTier() : ApiModelTypes.Voltage.LV);
        if (adapter != null) {
            effectiveTier = adapter.sanitizeTargetTier(node, effectiveTier);
        }
        node.setTargetTier(effectiveTier);
        List<ApiModelRecipe.Stack> pureInputs = node.getInputs();
        var projectionProvider = ApiMods.findExtension(node, com.gtceu.calcboard.ApiMods.PortProjection.class).orElse(null);
        if (projectionProvider != null) {
            pureInputs = projectionProvider.sanitizeLegacyCoreInputs(node, pureInputs);
        }
        node.setBaseSpec(ApiModelRecipe.Spec.of(
                node.getId(),
                node.getRecipeCategoryId(),
                node.getBaseDurationTicks(),
                node.getBaseEUt(),
                pureInputs,
                node.getOutputs()
        ));
        com.gtceu.calcboard.CompatGregtechCombustion.ensureCombustionInputs(node);

        return node;
    }

    public static void extractVanillaRecipeContents(Object recipe, List<ApiModelRecipe.Stack> inputs, List<ApiModelRecipe.Stack> outputs) {
        if (!(recipe instanceof Recipe<?> vanillaRecipe)) return;
        try {
            if (inputs != null && inputs.isEmpty()) {
                for (var ing : vanillaRecipe.getIngredients()) {
                    addVanillaIngredient(ing, inputs);
                }
            }
            if (outputs != null && outputs.isEmpty()) {
                ItemStack result = resolveVanillaResultItem(vanillaRecipe);
                addVanillaResultOutput(result, outputs);
            }
        } catch (Throwable ignored) {}
    }

    private static void addVanillaIngredient(net.minecraft.world.item.crafting.Ingredient ing, List<ApiModelRecipe.Stack> inputs) {
        if (ing == null || ing.isEmpty()) return;
        ItemStack[] items = ing.getItems();
        if (items == null || items.length == 0) return;
        ApiModelRecipe.Stack stack = createIngredientStackFromItems(items);
        if (stack != null) {
            inputs.add(stack);
        }
    }

    private static ApiModelRecipe.Stack createIngredientStackFromItems(ItemStack[] items) {
        ItemStack primary = items[0];
        ResourceLocation iId = ForgeRegistries.ITEMS.getKey(primary.getItem());
        if (iId == null) return null;
        String name = primary.getHoverName().getString();
        if (name.isEmpty()) name = formatName(iId.getPath());
        ApiModelRecipe.Stack stack = ApiModelRecipe.Stack.item(iId, name, Math.max(1, primary.getCount()));
        for (int i = 1; i < items.length; i++) {
            addAlternativeItem(stack, items[i]);
        }
        return stack;
    }

    private static void addAlternativeItem(ApiModelRecipe.Stack stack, ItemStack item) {
        ResourceLocation altId = ForgeRegistries.ITEMS.getKey(item.getItem());
        if (altId != null && !stack.getAlternatives().contains(altId)) {
            stack.getAlternatives().add(altId);
        }
    }

    private static void addVanillaResultOutput(ItemStack result, List<ApiModelRecipe.Stack> outputs) {
        if (result.isEmpty()) return;
        ResourceLocation oId = ForgeRegistries.ITEMS.getKey(result.getItem());
        if (oId == null) return;
        String name = result.getHoverName().getString();
        if (name.isEmpty()) name = formatName(oId.getPath());
        outputs.add(ApiModelRecipe.Stack.item(oId, name, Math.max(1, result.getCount())));
    }

    private static ItemStack resolveVanillaResultItem(Recipe<?> vanillaRecipe) {
        ItemStack result = ItemStack.EMPTY;
        try {
            var mc = net.minecraft.client.Minecraft.getInstance();
            if (mc != null && mc.level != null) {
                result = vanillaRecipe.getResultItem(mc.level.registryAccess());
            }
        } catch (Throwable ignored) {}
        if (!result.isEmpty()) return result;

        try {
            result = vanillaRecipe.getResultItem(net.minecraft.core.RegistryAccess.EMPTY);
        } catch (Throwable ignored) {}
        if (!result.isEmpty()) return result;

        try {
            var m = vanillaRecipe.getClass().getMethod("getResultItem");
            return (ItemStack) m.invoke(vanillaRecipe);
        } catch (Throwable ignored) {}
        return ItemStack.EMPTY;
    }

    private static void populateCatalystWorkstations(IJeiRuntime runtime, IRecipeCategory<?> category, ApiModelNode node) {
        try {
            var catalystLookup = runtime.getRecipeManager().createRecipeCatalystLookup(category.getRecipeType());
            if (catalystLookup == null) return;
            for (var cat : catalystLookup.get().toList()) {
                addCatalystWorkstation(node, cat);
            }
        } catch (Throwable ignored) {}
    }

    private static void addCatalystWorkstation(ApiModelNode node, Object cat) {
        if (cat == null) return;
        ItemStack is = extractCatalystItemStack(cat);
        if (is.isEmpty()) return;
        ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(is.getItem());
        if (itemId != null && !node.getAvailableWorkstations().contains(itemId)) {
            node.getAvailableWorkstations().add(itemId);
        }
    }

    static ItemStack extractCatalystItemStack(Object cat) {
        if (cat instanceof mezz.jei.api.ingredients.ITypedIngredient<?> typed) {
            ItemStack is = typed.getItemStack().orElse(ItemStack.EMPTY);
            if (!is.isEmpty()) return is;
            if (typed.getIngredient() instanceof ItemStack s) return s;
        }
        return ItemStack.EMPTY;
    }

    public static String formatName(String path) {
        if (path == null || path.isEmpty()) return "";
        String[] parts = path.replace('_', ' ').replace('-', ' ').split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            sb.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) {
                sb.append(part.substring(1));
            }
            sb.append(" ");
        }
        return sb.toString().trim();
    }

    private static void syncSlotChances(List<ApiModelRecipe.Stack> targetList, List<ApiModelRecipe.Stack> gtList) {
        if (targetList == null || gtList == null || gtList.isEmpty()) return;
        boolean[] used = new boolean[gtList.size()];
        for (int i = 0; i < targetList.size(); i++) {
            matchAndApplyChance(targetList.get(i), i, gtList, used);
        }
    }

    private static void matchAndApplyChance(ApiModelRecipe.Stack stack, int index, List<ApiModelRecipe.Stack> gtList, boolean[] used) {
        if (stack == null || stack.getId() == null) return;
        ResourceLocation id = stack.getId();
        if (index < gtList.size() && !used[index] && gtList.get(index) != null && id.equals(gtList.get(index).getId())) {
            stack.setChance(gtList.get(index).getChance());
            stack.setTierChanceBoost(gtList.get(index).getTierChanceBoost());
            used[index] = true;
            return;
        }
        for (int j = 0; j < gtList.size(); j++) {
            if (used[j] || gtList.get(j) == null || !id.equals(gtList.get(j).getId())) continue;
            stack.setChance(gtList.get(j).getChance());
            stack.setTierChanceBoost(gtList.get(j).getTierChanceBoost());
            used[j] = true;
            return;
        }
    }

    private static ResourceLocation findPreferredWorkstation(List<ResourceLocation> workstations) {
        if (workstations == null || workstations.isEmpty()) return null;
        for (ResourceLocation ws : workstations) {
            if (ws != null && !ApiCatalogMultiblocks.isMultiblock(ws)) {
                return ws;
            }
        }
        return workstations.get(0);
    }
}
