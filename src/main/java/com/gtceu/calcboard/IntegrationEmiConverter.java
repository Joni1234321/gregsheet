package com.gtceu.calcboard;

import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import com.gtceu.calcboard.IntegrationEmi.Chances.SlotChance;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.registries.ForgeRegistries;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class IntegrationEmiConverter {

    public static ApiModelNode convert(EmiRecipe recipe) {
        return convert(recipe, null);
    }

    public static ApiModelNode convert(EmiRecipe recipe, ResourceLocation preferredWorkstation) {
        String name = buildRecipeName(recipe, preferredWorkstation);
        RecipeDetails details = extractRecipeDetails(recipe, preferredWorkstation);
        ResourceLocation catId = recipe.getCategory() != null ? recipe.getCategory().getId() : null;

        ApiModelNode node = createNode(name, details, catId);
        assignWorkstationsAndIcon(node, recipe, preferredWorkstation, details);
        Object backing = unwrapBackingRecipe(recipe);
        applyRecipeProperties(node, recipe, details, backing, catId);
        addIngredients(node, recipe, details, backing);
        chooseMachineKind(node, recipe, catId);
        applyDefaultEquipment(node, preferredWorkstation);
        finishTierAndSpec(node);
        return node;
    }

    /** "Machine (First Input)", falling back to the category, the recipe ID or the first input. */
    private static String buildRecipeName(EmiRecipe recipe, ResourceLocation preferredWorkstation) {
        String catName = null;
        if (recipe.getCategory() != null && recipe.getCategory().getId() != null) {
            String catPath = recipe.getCategory().getId().getPath();
            if (!catPath.equals("default") && !catPath.isEmpty()) {
                catName = ApiUtil.RecipeConversion.formatName(catPath);
            }
        }

        String inputItemName = null;
        if (!recipe.getInputs().isEmpty() && !recipe.getInputs().get(0).getEmiStacks().isEmpty()) {
            inputItemName = recipe.getInputs().get(0).getEmiStacks().get(0).getName().getString();
        }

        String rawIdPath = recipe.getId() != null ? recipe.getId().getPath() : "";
        if (rawIdPath.contains("/")) {
            rawIdPath = rawIdPath.substring(rawIdPath.lastIndexOf('/') + 1);
        }

        boolean isHash = rawIdPath.length() > 16 && !rawIdPath.contains("_") && rawIdPath.matches("^[a-zA-Z0-9]+$");

        String name;
        if (preferredWorkstation != null) {
            String wsName = ApiUtil.RecipeConversion.formatName(preferredWorkstation.getPath());
            if (inputItemName != null && !inputItemName.isEmpty()) {
                name = wsName + " (" + inputItemName + ")";
            } else {
                name = wsName;
            }
        } else if (catName != null && !catName.isEmpty()) {
            if (inputItemName != null && !inputItemName.isEmpty()) {
                name = catName + " (" + inputItemName + ")";
            } else {
                name = catName;
            }
        } else if (!isHash && !rawIdPath.isEmpty()) {
            name = ApiUtil.RecipeConversion.formatName(rawIdPath);
        } else if (inputItemName != null && !inputItemName.isEmpty()) {
            name = inputItemName + " Recipe";
        } else {
            name = "Recipe";
        }
        return name;
    }

    private static ApiModelNode createNode(String name, RecipeDetails details, ResourceLocation catId) {
        ApiModelNode node = ApiModelNode.create(name, details.durationTicks, details.eut, details.tier);
        node.setGenerator(details.isGenerator);
        if (details.energyType != null && details.energyType != ApiModelTypes.Energy.ELECTRIC_EU) {
            node.setEnergyType(details.energyType);
        }
        if (catId != null) {
            node.setRecipeCategoryId(catId);
            var cap = com.gtceu.calcboard.ApiCatalogCapabilities.getInstance().getCapability(catId);
            if (cap != null && cap.hasMultiblockOption() && !cap.hasSingleblockOption()) {
                node.setMultiblock(true);
            }
        }
        return node;
    }

    /** Lists the machines that can run the recipe and picks the one shown on the card. */
    private static void assignWorkstationsAndIcon(ApiModelNode node, EmiRecipe recipe, ResourceLocation preferredWorkstation, RecipeDetails details) {
        List<ResourceLocation> allWs = findAllWorkstations(recipe);
        node.getAvailableWorkstations().clear();
        for (ResourceLocation ws : allWs) {
            if (ws != null && !isIgnoredWorkstation(ws)) {
                node.getAvailableWorkstations().add(ws);
            }
        }
        ResourceLocation icon = preferredWorkstation;
        if (icon == null) {
            var adapter = ApiMods.getAdapterForNode(node);
            ApiModelTypes.Voltage initialTier = details.tier != null ? details.tier : ApiModelTypes.Voltage.LV;
            if (adapter != null) {
                initialTier = adapter.sanitizeTargetTier(node, initialTier);
            }
            ResourceLocation tieredWs = node.getWorkstationForTier(initialTier);
            if (tieredWs != null && (node.getAvailableWorkstations().contains(tieredWs) || ForgeRegistries.ITEMS.containsKey(tieredWs))) {
                icon = tieredWs;
            } else {
                icon = findMachineIcon(recipe);
            }
        }
        if (icon != null && !isIgnoredWorkstation(icon)) {
            node.setMachineIcon(icon);
            if (!node.getAvailableWorkstations().contains(icon)) {
                node.getAvailableWorkstations().add(0, icon);
            }
        } else if (!node.getAvailableWorkstations().isEmpty()) {
            node.setMachineIcon(node.getAvailableWorkstations().get(0));
        }
    }

    /** Recipe properties: mod-specific values, temperature, RF energy and circuit number. */
    private static void applyRecipeProperties(ApiModelNode node, EmiRecipe recipe, RecipeDetails details, Object backing, ResourceLocation catId) {
        CompoundTag recipeDataTag = com.gtceu.calcboard.CompatGregtechRecipes.Handler.extractRecipeDataTag(backing);
        com.gtceu.calcboard.ApiModelProps.Extractors.extractAll(backing, recipeDataTag, catId, node.getProperties());

        boolean isSupported = ApiMods.isCategorySupported(catId);
        String rModId = (recipe.getId() != null) ? recipe.getId().getNamespace() : null;
        if (!isSupported && rModId != null) {
            isSupported = ApiMods.isRecipeSupported(rModId, catId);
        }
        if (!isSupported) {
            node.getProperties().set(com.gtceu.calcboard.ApiModelProps.IS_GENERIC_UNSUPPORTED, true);
        }

        if (details.backingRecipeTemp > 0) {
            node.setRecipeTemperature(details.backingRecipeTemp);
        }

        if (details.energyType == ApiModelTypes.Energy.ELECTRIC_FE || (catId != null && (catId.getNamespace().equals("thermal") || catId.getNamespace().equals("systeams")))) {
            long energyRF = com.gtceu.calcboard.CompatThermal.extractEnergyRF(backing);
            if (energyRF > 0) {
                node.getProperties().set(com.gtceu.calcboard.CompatThermal.Properties.THERMAL_BASE_ENERGY_RF, (double) energyRF);
            } else if (details.durationTicks > 0 && details.eut > 0) {
                node.getProperties().set(com.gtceu.calcboard.CompatThermal.Properties.THERMAL_BASE_ENERGY_RF, details.durationTicks * details.eut);
            }
        }

        if (details.circuitNumber >= 0) {
            node.setCircuitNumber(details.circuitNumber);
        }
    }

    /** Inputs and outputs, including per-tick GregTech ingredients and extras added by mod adapters. */
    private static void addIngredients(ApiModelNode node, EmiRecipe recipe, RecipeDetails details, Object backing) {
        List<ApiModelRecipe.Stack> gtTickInputs = null;
        List<ApiModelRecipe.Stack> gtTickOutputs = null;
        if (backing != null && com.gtceu.calcboard.CompatGregtechRecipes.Handler.isGTRecipe(backing)) {
            gtTickInputs = com.gtceu.calcboard.CompatGregtechRecipes.Handler.extractTickIngredients(backing, "tickInputs", details.durationTicks);
            gtTickOutputs = com.gtceu.calcboard.CompatGregtechRecipes.Handler.extractTickIngredients(backing, "tickOutputs", details.durationTicks);
        }

        List<SlotChance> extractedInputChances = extractSlotChances(recipe, true);
        boolean[] usedInputChances = new boolean[extractedInputChances.size()];

        for (int inIdx = 0; inIdx < recipe.getInputs().size(); inIdx++) {
            processRecipeInput(node, recipe.getInputs().get(inIdx), inIdx, gtTickInputs, extractedInputChances, usedInputChances);
        }

        if (gtTickInputs != null) {
            for (ApiModelRecipe.Stack tickIn : gtTickInputs) {
                if (tickIn != null && tickIn.getId() != null && !containsIngredient(node.getInputs(), tickIn)) {
                    node.addInput(tickIn.copy());
                }
            }
        }

        List<SlotChance> extractedChances = extractSlotChances(recipe, false);
        boolean[] usedChances = new boolean[extractedChances.size()];

        for (int i = 0; i < recipe.getOutputs().size(); i++) {
            EmiStack outStack = recipe.getOutputs().get(i);
            if (outStack == null || outStack.isEmpty()) continue;
            if (isDummyConditionMarker(outStack.getId())) continue;

            ApiModelRecipe.Stack os = convertEmiStack(outStack, outStack.getAmount(), outStack.getChance());
            if (os != null && !isDummyConditionMarker(os.getId())) {
                os = applyTickIngredientScaling(os, gtTickOutputs);
                applySlotChance(os, i, extractedChances, usedChances);
                node.addOutput(os);
            }
        }

        if (gtTickOutputs != null) {
            for (ApiModelRecipe.Stack tickOut : gtTickOutputs) {
                if (tickOut != null && tickOut.getId() != null && !containsIngredient(node.getOutputs(), tickOut)) {
                    node.addOutput(tickOut.copy());
                }
            }
        }

        // Apply Composite Recipe Overrides / Additions from Adapters (e.g. Systeams Water + Fuel -> Steam)
        if (details.overrideOutputs && !details.customOutputs.isEmpty()) {
            node.getOutputs().clear();
            for (ApiModelRecipe.Stack cos : details.customOutputs) {
                node.addOutput(cos.copy());
            }
        }
        for (ApiModelRecipe.Stack ein : details.extraInputs) {
            node.addInput(ein.copy());
        }
        for (ApiModelRecipe.Stack eout : details.extraOutputs) {
            node.addOutput(eout.copy());
        }
    }

    /** Decides between single-block and multiblock machines, and handles fusion reactors. */
    private static void chooseMachineKind(ApiModelNode node, EmiRecipe recipe, ResourceLocation catId) {
        if (catId != null) {
            node.setRecipeCategoryId(catId);
            com.gtceu.calcboard.ApiCatalogCapabilities.Capability cap = com.gtceu.calcboard.ApiCatalogCapabilities.getInstance().getCapability(catId);
            if (cap != null && !cap.availableWorkstations().isEmpty()) {
                node.setAvailableWorkstations(new ArrayList<>(cap.availableWorkstations()));
                if (cap.hasMultiblockOption() && !cap.hasSingleblockOption()) {
                    node.setMultiblock(true);
                    node.getAvailableWorkstations().removeIf(ws -> !ApiCatalogMultiblocks.isMultiblock(ws));
                }
            }
        }

        if (node.getAvailableWorkstations().isEmpty()) {
            node.setAvailableWorkstations(findAllWorkstations(recipe));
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
    }

    /** Installs the coil, reflector, turbine parallel and default traits the recipe needs. */
    private static void applyDefaultEquipment(ApiModelNode node, ResourceLocation preferredWorkstation) {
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

        node.autoCalculateTurbineParallel();
        com.gtceu.calcboard.CompatGregtechMachines.Lifecycle.ensureDefaultMachineTraits(node, node.getMachineIcon());
        if (preferredWorkstation == null) {
            com.gtceu.calcboard.ApiModelPresets.getInstance().applyPresetIfPresent(node);
        }
    }

    private static void finishTierAndSpec(ApiModelNode node) {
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
    }

    public static List<ResourceLocation> findAllWorkstations(EmiRecipe recipe) {
        List<ResourceLocation> list = new ArrayList<>();
        if (recipe == null) return list;

        try {
            Method m = recipe.getClass().getMethod("getWorkstations");
            Object res = m.invoke(recipe);
            if (res instanceof List<?> workstations && !workstations.isEmpty()) {
                for (Object ws : workstations) {
                    addEmiIngredientToWorkstations(ws, list);
                }
            }
        } catch (Throwable ignored) {}

        try {
            if (recipe.getCategory() != null) {
                addCategoryDeclaredWorkstations(recipe, list);
                addCategoryManagerWorkstations(recipe, list);
            }
        } catch (Throwable ignored) {}

        return list;
    }

    private static void addCategoryDeclaredWorkstations(EmiRecipe recipe, List<ResourceLocation> list) {
        try {
            Method mCat = recipe.getCategory().getClass().getMethod("getWorkstations");
            Object catRes = mCat.invoke(recipe.getCategory());
            if (catRes instanceof List<?> catWorkstations) {
                for (Object ws : catWorkstations) {
                    addEmiIngredientToWorkstations(ws, list);
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void addCategoryManagerWorkstations(EmiRecipe recipe, List<ResourceLocation> list) {
        try {
            var rm = dev.emi.emi.api.EmiApi.getRecipeManager();
            if (rm == null) return;
            var catWs = rm.getWorkstations(recipe.getCategory());
            if (catWs == null) return;
            for (Object ws : catWs) {
                addEmiIngredientToWorkstations(ws, list);
            }
        } catch (Throwable ignored) {}
    }

    private static void addEmiIngredientToWorkstations(Object ws, List<ResourceLocation> list) {
        if (!(ws instanceof EmiIngredient ei)) return;
        for (EmiStack es : ei.getEmiStacks()) {
            addSingleEmiStackToWorkstations(es, list);
        }
    }

    private static void addSingleEmiStackToWorkstations(EmiStack es, List<ResourceLocation> list) {
        if (es == null || es.isEmpty() || es.getId() == null) return;
        if (!list.contains(es.getId())) {
            list.add(es.getId());
        }
    }

    public static boolean isIgnoredInput(ResourceLocation id, double chance) {
        return ApiUtil.RecipeConversion.isIgnoredInput(id, chance);
    }

    public static boolean isProgrammedCircuit(ResourceLocation id) {
        return ApiUtil.RecipeConversion.isProgrammedCircuit(id);
    }

    public static int extractCircuitFromEmiStack(EmiStack stack) {
        if (stack == null) return -1;
        CompoundTag nbt = stack.getNbt();
        if (nbt != null && nbt.contains("Configuration")) {
            return nbt.getInt("Configuration");
        }
        ItemStack is = stack.getItemStack();
        if (is != null && is.hasTag() && is.getTag().contains("Configuration")) {
            return is.getTag().getInt("Configuration");
        }
        return -1;
    }

    private static void checkAndApplyCircuitInput(ApiModelNode node, EmiStack stack) {
        if (node == null || stack == null) return;
        if (!isProgrammedCircuit(stack.getId())) return;
        if (node.getCircuitNumber() >= 0) return;
        int circuit = extractCircuitFromEmiStack(stack);
        if (circuit >= 0) {
            node.setCircuitNumber(circuit);
        }
    }

    public static boolean isDummyConditionMarker(ResourceLocation id) {
        return ApiUtil.RecipeConversion.isDummyConditionMarker(id);
    }

    public static boolean isIgnoredWorkstation(ResourceLocation id) {
        return ApiUtil.RecipeConversion.isIgnoredWorkstation(id);
    }

    public static ResourceLocation findMachineIcon(EmiRecipe recipe) {
        if (recipe == null) return null;

        List<ResourceLocation> allWs = findAllWorkstations(recipe);
        for (ResourceLocation ws : allWs) {
            if (ws != null && !isDummyConditionMarker(ws) && !isIgnoredWorkstation(ws) && !ApiCatalogMultiblocks.isMultiblock(ws)) {
                return ws;
            }
        }
        for (ResourceLocation ws : allWs) {
            if (ws != null && !isDummyConditionMarker(ws) && !isIgnoredWorkstation(ws)) {
                return ws;
            }
        }

        // 2. Try Category ID matching in ForgeRegistries.ITEMS
        if (recipe.getCategory() != null && recipe.getCategory().getId() != null) {
            ResourceLocation catId = recipe.getCategory().getId();
            String ns = catId.getNamespace();
            String path = catId.getPath();

            if (ForgeRegistries.ITEMS.containsKey(catId)) {
                return catId;
            }

            ResourceLocation lvId = ResourceLocation.tryParse(ns + ":lv_" + path);
            if (lvId != null && ForgeRegistries.ITEMS.containsKey(lvId)) {
                return lvId;
            }

            ResourceLocation lvId2 = ResourceLocation.tryParse(ns + ":" + path + "_lv");
            if (lvId2 != null && ForgeRegistries.ITEMS.containsKey(lvId2)) {
                return lvId2;
            }

            ResourceLocation gtLvId = ResourceLocation.tryParse("gtceu:lv_" + path);
            if (gtLvId != null && ForgeRegistries.ITEMS.containsKey(gtLvId)) {
                return gtLvId;
            }

            ResourceLocation gtId = ResourceLocation.tryParse("gtceu:" + path);
            if (gtId != null && ForgeRegistries.ITEMS.containsKey(gtId)) {
                return gtId;
            }
        }

        return null;
    }

    public static ApiModelRecipe.Stack convertEmiStack(EmiStack stack, long amount, float chance) {
        if (stack.isEmpty()) return null;

        ResourceLocation id = stack.getId();
        String displayName = stack.getName().getString();

        Object key = stack.getKey();
        if (key instanceof Fluid fluid && fluid != Fluids.EMPTY) {
            ResourceLocation fluidId = ForgeRegistries.FLUIDS.getKey(fluid);
            return ApiModelRecipe.Stack.fluid(fluidId != null ? fluidId : id, displayName, amount, chance);
        } else if (key != null && key.getClass().getName().contains("FluidStack")) {
            try {
                Method getFluidMethod = key.getClass().getMethod("getFluid");
                Object fl = getFluidMethod.invoke(key);
                if (fl instanceof Fluid fluid && fluid != Fluids.EMPTY) {
                    ResourceLocation fluidId = ForgeRegistries.FLUIDS.getKey(fluid);
                    return ApiModelRecipe.Stack.fluid(fluidId != null ? fluidId : id, displayName, amount, chance);
                }
            } catch (Throwable ignored) {}
            return ApiModelRecipe.Stack.fluid(id, displayName, amount, chance);
        } else if (id != null) {
            if (ForgeRegistries.FLUIDS.containsKey(id)) {
                return ApiModelRecipe.Stack.fluid(id, displayName, amount, chance);
            }
            ResourceLocation tagFluid = findFirstFluidInTag(id);
            if (tagFluid != null) {
                return ApiModelRecipe.Stack.fluid(tagFluid, displayName, amount, chance);
            }
            return ApiModelRecipe.Stack.item(id, displayName, amount, chance);
        } else {
            return ApiModelRecipe.Stack.item(id, displayName, amount, chance);
        }
    }

    private static ResourceLocation findFirstFluidInTag(ResourceLocation tagId) {
        try {
            var tagKey = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.FLUID, tagId);
            if (!ForgeRegistries.FLUIDS.tags().isKnownTagName(tagKey)) return null;
            var it = ForgeRegistries.FLUIDS.tags().getTag(tagKey).iterator();
            if (!it.hasNext()) return null;
            Fluid firstFluid = it.next();
            if (firstFluid != null && firstFluid != Fluids.EMPTY) {
                return ForgeRegistries.FLUIDS.getKey(firstFluid);
            }
            return tagId;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void processRecipeInput(
            ApiModelNode node,
            EmiIngredient input,
            int inIdx,
            List<ApiModelRecipe.Stack> gtTickInputs,
            List<SlotChance> extractedInputChances,
            boolean[] usedInputChances
    ) {
        long reqAmount = input.getAmount();
        float reqChance = input.getChance();
        ApiModelRecipe.Stack primaryStack = null;
        List<ResourceLocation> altIds = new ArrayList<>();

        for (EmiStack stack : input.getEmiStacks()) {
            primaryStack = collectEmiInputStack(node, stack, reqAmount, reqChance, primaryStack, altIds);
        }

        if (primaryStack == null) return;

        collectFluidTagAlternatives(primaryStack, altIds);
        primaryStack = applyTickIngredientScaling(primaryStack, gtTickInputs);
        applySlotChance(primaryStack, inIdx, extractedInputChances, usedInputChances);
        primaryStack.setAlternatives(altIds);
        node.addInput(primaryStack);
    }

    private static ApiModelRecipe.Stack collectEmiInputStack(
            ApiModelNode node,
            EmiStack stack,
            long reqAmount,
            float reqChance,
            ApiModelRecipe.Stack currentPrimary,
            List<ResourceLocation> altIds
    ) {
        if (stack == null || stack.isEmpty()) return currentPrimary;
        checkAndApplyCircuitInput(node, stack);
        float effectiveChance = reqChance > 0 ? reqChance : stack.getChance();
        if (isIgnoredInput(stack.getId(), effectiveChance)) return currentPrimary;

        long finalAmount = reqAmount > 0 ? reqAmount : Math.max(1, stack.getAmount());
        float finalChance = reqChance > 0 ? reqChance : (stack.getChance() > 0 ? stack.getChance() : 1.0f);
        ApiModelRecipe.Stack is = convertEmiStack(stack, finalAmount, finalChance);
        if (is == null || is.getId() == null || isIgnoredInput(is.getId(), is.getChance())) {
            return currentPrimary;
        }

        if (!altIds.contains(is.getId())) {
            altIds.add(is.getId());
        }
        return currentPrimary != null ? currentPrimary : is;
    }

    private static void collectFluidTagAlternatives(ApiModelRecipe.Stack primaryStack, List<ResourceLocation> altIds) {
        if (!primaryStack.isFluid() || primaryStack.getId() == null) return;
        try {
            var tagKey = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.FLUID, primaryStack.getId());
            if (!ForgeRegistries.FLUIDS.tags().isKnownTagName(tagKey)) return;
            for (Fluid fluid : ForgeRegistries.FLUIDS.tags().getTag(tagKey)) {
                addFluidAlternative(altIds, fluid);
            }
        } catch (Throwable ignored) {}
    }

    private static void addFluidAlternative(List<ResourceLocation> altIds, Fluid fluid) {
        ResourceLocation fId = ForgeRegistries.FLUIDS.getKey(fluid);
        if (fId != null && !altIds.contains(fId)) {
            altIds.add(fId);
        }
    }

    private static void applySlotChance(ApiModelRecipe.Stack stack, int index, List<SlotChance> chances, boolean[] used) {
        IntegrationEmi.Chances.applySlotChance(stack, index, chances, used);
    }

    private static List<SlotChance> extractSlotChances(EmiRecipe recipe, boolean isInput) {
        return IntegrationEmi.Chances.extractSlotChances(recipe, isInput);
    }

    public static Object unwrapBackingRecipe(EmiRecipe recipe) {
        return IntegrationEmi.Details.unwrapBackingRecipe(recipe);
    }

    public static class RecipeDetails extends com.gtceu.calcboard.ApiModelRecipe.Details {
    }

    public static RecipeDetails extractRecipeDetails(EmiRecipe recipe, ResourceLocation preferredWorkstation) {
        return IntegrationEmi.Details.extractRecipeDetails(recipe, preferredWorkstation);
    }

    private static ApiModelRecipe.Stack applyTickIngredientScaling(ApiModelRecipe.Stack stack, List<ApiModelRecipe.Stack> tickList) {
        if (stack == null || tickList == null || tickList.isEmpty()) {
            return stack;
        }
        ApiModelRecipe.Stack matchingTick = com.gtceu.calcboard.CompatGregtechRecipes.Handler.findMatchingTickIngredient(tickList, stack);
        if (matchingTick == null) {
            return stack;
        }
        ApiModelRecipe.Stack scaled = stack.withAmount(matchingTick.getAmount());
        if (matchingTick.getChance() > 0) {
            scaled.setChance(matchingTick.getChance());
            scaled.setTierChanceBoost(matchingTick.getTierChanceBoost());
        }
        return scaled;
    }

    private static boolean containsIngredient(List<ApiModelRecipe.Stack> list, ApiModelRecipe.Stack target) {
        if (list == null || target == null || target.getId() == null) {
            return false;
        }
        for (ApiModelRecipe.Stack s : list) {
            if (s != null && Objects.equals(s.getId(), target.getId()) && s.isFluid() == target.isFluid()) {
                return true;
            }
        }
        return false;
    }
}
