package com.gtceu.calcboard;

import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import com.gtceu.calcboard.CompatGregtechRecipes.Handler;
import com.gtceu.calcboard.CoreUtil.RecipeConversion;
import com.gtceu.calcboard.ViewerEmi.Chances;
import com.gtceu.calcboard.ViewerEmi.Chances.SlotChance;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.registries.ForgeRegistries;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Turns an EMI recipe into a board node. */
public class ViewerEmiConverter {

    public static CoreModelNode convert(EmiRecipe recipe) {
        CoreModelRecipe.Details details = ViewerEmi.Details.extractRecipeDetails(recipe);
        ResourceLocation catId = recipe.getCategory() != null ? recipe.getCategory().getId() : null;

        CoreModelNode node = CoreModelNode.create(recipeName(recipe), details.durationTicks, details.eut, details.tier);
        node.setGenerator(details.isGenerator);
        if (details.energyType != null && details.energyType != CoreModelTypes.Energy.ELECTRIC_EU) {
            node.setEnergyType(details.energyType);
        }
        if (catId != null) {
            node.setRecipeCategoryId(catId);
            var cap = CoreCatalogCapabilities.getInstance().getCapability(catId);
            if (cap != null && cap.hasMultiblockOption() && !cap.hasSingleblockOption()) node.setMultiblock(true);
        }
        assignWorkstationsAndIcon(node, recipe, details);
        Object backing = ViewerEmi.Details.unwrapBackingRecipe(recipe);
        applyRecipeProperties(node, recipe, details, backing, catId);
        addIngredients(node, recipe, details, backing);
        chooseMachineKind(node, recipe, catId);
        applyDefaultEquipment(node);
        finishTierAndSpec(node);
        return node;
    }

    /** "Category (First Input)", falling back to the recipe ID or the first input. */
    private static String recipeName(EmiRecipe recipe) {
        String catName = null;
        if (recipe.getCategory() != null && recipe.getCategory().getId() != null) {
            String catPath = recipe.getCategory().getId().getPath();
            if (!catPath.equals("default") && !catPath.isEmpty()) catName = RecipeConversion.formatName(catPath);
        }
        String inputName = null;
        if (!recipe.getInputs().isEmpty() && !recipe.getInputs().get(0).getEmiStacks().isEmpty()) {
            inputName = recipe.getInputs().get(0).getEmiStacks().get(0).getName().getString();
        }
        boolean hasInputName = inputName != null && !inputName.isEmpty();
        if (catName != null && !catName.isEmpty()) return hasInputName ? catName + " (" + inputName + ")" : catName;

        String idPath = recipe.getId() != null ? recipe.getId().getPath() : "";
        idPath = idPath.substring(idPath.lastIndexOf('/') + 1);
        boolean isHash = idPath.length() > 16 && !idPath.contains("_") && idPath.matches("^[a-zA-Z0-9]+$");
        if (!isHash && !idPath.isEmpty()) return RecipeConversion.formatName(idPath);
        return hasInputName ? inputName + " Recipe" : "Recipe";
    }

    /** Lists the machines that can run the recipe and picks the one shown on the card. */
    private static void assignWorkstationsAndIcon(CoreModelNode node, EmiRecipe recipe, CoreModelRecipe.Details details) {
        List<ResourceLocation> workstations = node.getAvailableWorkstations();
        workstations.clear();
        for (ResourceLocation ws : findAllWorkstations(recipe)) {
            if (ws != null && !RecipeConversion.isIgnoredWorkstation(ws)) workstations.add(ws);
        }
        var adapter = CoreMods.getAdapterForNode(node);
        CoreModelTypes.Voltage initialTier = details.tier != null ? details.tier : CoreModelTypes.Voltage.LV;
        if (adapter != null) initialTier = adapter.sanitizeTargetTier(node, initialTier);
        ResourceLocation tieredWs = node.getWorkstationForTier(initialTier);
        ResourceLocation icon = tieredWs != null && (workstations.contains(tieredWs) || ForgeRegistries.ITEMS.containsKey(tieredWs))
                ? tieredWs : findMachineIcon(recipe);
        if (icon != null && !RecipeConversion.isIgnoredWorkstation(icon)) {
            node.setMachineIcon(icon);
            if (!workstations.contains(icon)) workstations.add(0, icon);
        } else if (!workstations.isEmpty()) {
            node.setMachineIcon(workstations.get(0));
        }
    }

    /** Recipe properties: mod-specific values, temperature, RF energy and circuit number. */
    private static void applyRecipeProperties(CoreModelNode node, EmiRecipe recipe, CoreModelRecipe.Details details, Object backing, ResourceLocation catId) {
        CoreModelProps.Extractors.extractAll(backing, Handler.extractRecipeDataTag(backing), catId, node.getProperties());

        boolean isSupported = CoreMods.isCategorySupported(catId)
                || (recipe.getId() != null && CoreMods.isRecipeSupported(recipe.getId().getNamespace(), catId));
        if (!isSupported) node.getProperties().set(CoreModelProps.IS_GENERIC_UNSUPPORTED, true);

        if (details.backingRecipeTemp > 0) node.setRecipeTemperature(details.backingRecipeTemp);

        if (details.energyType == CoreModelTypes.Energy.ELECTRIC_FE || (catId != null && (catId.getNamespace().equals("thermal") || catId.getNamespace().equals("systeams")))) {
            long energyRF = CompatThermal.extractEnergyRF(backing);
            if (energyRF > 0) {
                node.getProperties().set(CompatThermal.Properties.THERMAL_BASE_ENERGY_RF, (double) energyRF);
            } else if (details.durationTicks > 0 && details.eut > 0) {
                node.getProperties().set(CompatThermal.Properties.THERMAL_BASE_ENERGY_RF, details.durationTicks * details.eut);
            }
        }

        if (details.circuitNumber >= 0) node.setCircuitNumber(details.circuitNumber);
    }

    /** Inputs and outputs, including per-tick GregTech ingredients and extras added by mod adapters. */
    private static void addIngredients(CoreModelNode node, EmiRecipe recipe, CoreModelRecipe.Details details, Object backing) {
        List<CoreModelRecipe.Stack> tickInputs = null;
        List<CoreModelRecipe.Stack> tickOutputs = null;
        if (backing != null && Handler.isGTRecipe(backing)) {
            tickInputs = Handler.extractTickIngredients(backing, "tickInputs", details.durationTicks);
            tickOutputs = Handler.extractTickIngredients(backing, "tickOutputs", details.durationTicks);
        }

        List<SlotChance> inputChances = Chances.extractSlotChances(recipe, true);
        boolean[] usedInputChances = new boolean[inputChances.size()];
        for (int i = 0; i < recipe.getInputs().size(); i++) {
            CoreModelRecipe.Stack in = convertInput(node, recipe.getInputs().get(i), tickInputs);
            if (in == null) continue;
            Chances.applySlotChance(in, i, inputChances, usedInputChances);
            node.addInput(in);
        }
        addMissingTickIngredients(tickInputs, node.getInputs(), node::addInput);

        List<SlotChance> outputChances = Chances.extractSlotChances(recipe, false);
        boolean[] usedOutputChances = new boolean[outputChances.size()];
        for (int i = 0; i < recipe.getOutputs().size(); i++) {
            EmiStack outStack = recipe.getOutputs().get(i);
            if (outStack == null || outStack.isEmpty() || RecipeConversion.isDummyConditionMarker(outStack.getId())) continue;
            CoreModelRecipe.Stack os = convertEmiStack(outStack, outStack.getAmount(), outStack.getChance());
            if (os != null && !RecipeConversion.isDummyConditionMarker(os.getId())) {
                os = scaleToTickIngredient(os, tickOutputs);
                Chances.applySlotChance(os, i, outputChances, usedOutputChances);
                node.addOutput(os);
            }
        }
        addMissingTickIngredients(tickOutputs, node.getOutputs(), node::addOutput);

        // Composite recipes from mod adapters (e.g. Systeams water + fuel -> steam)
        if (details.overrideOutputs && !details.customOutputs.isEmpty()) {
            node.getOutputs().clear();
            details.customOutputs.forEach(s -> node.addOutput(s.copy()));
        }
        details.extraInputs.forEach(s -> node.addInput(s.copy()));
        details.extraOutputs.forEach(s -> node.addOutput(s.copy()));
    }

    private static void addMissingTickIngredients(List<CoreModelRecipe.Stack> tick, List<CoreModelRecipe.Stack> existing, Consumer<CoreModelRecipe.Stack> add) {
        if (tick == null) return;
        for (CoreModelRecipe.Stack t : tick) {
            if (t == null || t.getId() == null) continue;
            boolean present = existing.stream().anyMatch(s -> s != null && Objects.equals(s.getId(), t.getId()) && s.isFluid() == t.isFluid());
            if (!present) add.accept(t.copy());
        }
    }

    /**
     * One input slot: the first usable stack, scaled to its per-tick GregTech amount, with every usable stack
     * (and fluid tag member) as an alternative. Also picks up the programmed circuit number.
     */
    private static CoreModelRecipe.Stack convertInput(CoreModelNode node, EmiIngredient input, List<CoreModelRecipe.Stack> tickInputs) {
        long reqAmount = input.getAmount();
        float reqChance = input.getChance();
        CoreModelRecipe.Stack primary = null;
        List<ResourceLocation> altIds = new ArrayList<>();
        for (EmiStack stack : input.getEmiStacks()) {
            if (stack == null || stack.isEmpty()) continue;
            if (RecipeConversion.isProgrammedCircuit(stack.getId()) && node.getCircuitNumber() < 0) {
                int circuit = circuitNumber(stack);
                if (circuit >= 0) node.setCircuitNumber(circuit);
            }
            if (RecipeConversion.isIgnoredInput(stack.getId(), reqChance > 0 ? reqChance : stack.getChance())) continue;
            long amount = reqAmount > 0 ? reqAmount : Math.max(1, stack.getAmount());
            float chance = reqChance > 0 ? reqChance : (stack.getChance() > 0 ? stack.getChance() : 1.0f);
            CoreModelRecipe.Stack is = convertEmiStack(stack, amount, chance);
            if (is == null || is.getId() == null || RecipeConversion.isIgnoredInput(is.getId(), is.getChance())) continue;
            if (!altIds.contains(is.getId())) altIds.add(is.getId());
            if (primary == null) primary = is;
        }
        if (primary == null) return null;

        if (primary.isFluid()) {
            try {
                var tagKey = TagKey.create(Registries.FLUID, primary.getId());
                if (ForgeRegistries.FLUIDS.tags().isKnownTagName(tagKey)) {
                    for (Fluid fluid : ForgeRegistries.FLUIDS.tags().getTag(tagKey)) {
                        ResourceLocation fId = ForgeRegistries.FLUIDS.getKey(fluid);
                        if (fId != null && !altIds.contains(fId)) altIds.add(fId);
                    }
                }
            } catch (Throwable ignored) {}
        }
        primary = scaleToTickIngredient(primary, tickInputs);
        primary.setAlternatives(altIds);
        return primary;
    }

    private static int circuitNumber(EmiStack stack) {
        CompoundTag nbt = stack.getNbt();
        if (nbt != null && nbt.contains("Configuration")) return nbt.getInt("Configuration");
        ItemStack is = stack.getItemStack();
        if (is != null && is.hasTag() && is.getTag().contains("Configuration")) return is.getTag().getInt("Configuration");
        return -1;
    }

    /** Decides between single-block and multiblock machines, and handles fusion reactors. */
    private static void chooseMachineKind(CoreModelNode node, EmiRecipe recipe, ResourceLocation catId) {
        if (catId != null) {
            node.setRecipeCategoryId(catId);
            CoreCatalogCapabilities.Capability cap = CoreCatalogCapabilities.getInstance().getCapability(catId);
            if (cap != null && !cap.availableWorkstations().isEmpty()) {
                node.setAvailableWorkstations(new ArrayList<>(cap.availableWorkstations()));
                if (cap.hasMultiblockOption() && !cap.hasSingleblockOption()) {
                    node.setMultiblock(true);
                    node.getAvailableWorkstations().removeIf(ws -> !CoreCatalogMultiblocks.isMultiblock(ws));
                }
            }
        }
        if (node.getAvailableWorkstations().isEmpty()) node.setAvailableWorkstations(findAllWorkstations(recipe));

        boolean hasAnySingle = false;
        boolean hasAnyMulti = false;
        for (ResourceLocation ws : node.getAvailableWorkstations()) {
            if (CoreCatalogMultiblocks.isMultiblock(ws) || CoreModelNode.isMultiblockWorkstation(ws)) hasAnyMulti = true;
            else hasAnySingle = true;
        }
        if (hasAnyMulti && !hasAnySingle) {
            node.setMultiblock(true);
            usePreferredMultiblockIcon(node);
        }
        if (node.isFusion()) {
            node.setMultiblock(true);
            node.setTargetTier(node.getMinFusionVoltageTier());
            usePreferredMultiblockIcon(node);
        }
    }

    private static void usePreferredMultiblockIcon(CoreModelNode node) {
        var adapter = CoreMods.getAdapterForNode(node);
        if (adapter == null) return;
        var preferredWs = adapter.getPreferredMultiblockWorkstation(node, node.getAvailableWorkstations());
        if (preferredWs != null) node.setMachineIcon(preferredWs);
    }

    /** Installs the coil, reflector, turbine parallel, default traits and saved preset the recipe needs. */
    private static void applyDefaultEquipment(CoreModelNode node) {
        int reqTemp = node.getProperties().get(CompatGregtech.Properties.EBF_TEMPERATURE);
        if (reqTemp <= 0) reqTemp = node.getRecipeTemperature();
        if (reqTemp > 0) {
            var coil = CompatGregtechHardware.Coils.getCoilForTemperature(reqTemp);
            if (coil != null) CompatGregtechHardware.Coils.installCoil(node, coil);
        }
        int reqReflector = node.getProperties().get(CompatGregtech.Properties.REQUIRED_REFLECTOR_TIER);
        if (reqReflector > 0) CompatGregtechHardware.Reflectors.installReflector(node, reqReflector);

        node.autoCalculateTurbineParallel();
        CompatGregtechMachines.Lifecycle.ensureDefaultMachineTraits(node, node.getMachineIcon());
        CoreModelPresets.getInstance().applyPresetIfPresent(node);
    }

    private static void finishTierAndSpec(CoreModelNode node) {
        var adapter = CoreMods.getAdapterForNode(node);
        CoreModelTypes.Voltage tier = node.getTargetTier() != null ? node.getTargetTier()
                : node.getRecipeTier() != null ? node.getRecipeTier() : CoreModelTypes.Voltage.LV;
        if (adapter != null) tier = adapter.sanitizeTargetTier(node, tier);
        node.setTargetTier(tier);
        List<CoreModelRecipe.Stack> pureInputs = node.getInputs();
        var projection = CoreMods.findExtension(node, CoreMods.PortProjection.class).orElse(null);
        if (projection != null) pureInputs = projection.sanitizeLegacyCoreInputs(node, pureInputs);
        node.setBaseSpec(CoreModelRecipe.Spec.of(node.getId(), node.getRecipeCategoryId(), node.getBaseDurationTicks(), node.getBaseEUt(), pureInputs, node.getOutputs()));
        CompatGregtechCombustion.ensureCombustionInputs(node);
    }

    /** Machines EMI lists for the recipe: the recipe's own, its category's, and the recipe manager's, without repeats. */
    public static List<ResourceLocation> findAllWorkstations(EmiRecipe recipe) {
        List<ResourceLocation> list = new ArrayList<>();
        if (recipe == null) return list;
        try {
            addWorkstations(recipe.getClass().getMethod("getWorkstations").invoke(recipe), list);
        } catch (Throwable ignored) {}
        if (recipe.getCategory() != null) {
            try {
                addWorkstations(recipe.getCategory().getClass().getMethod("getWorkstations").invoke(recipe.getCategory()), list);
            } catch (Throwable ignored) {}
            try {
                var rm = dev.emi.emi.api.EmiApi.getRecipeManager();
                if (rm != null) addWorkstations(rm.getWorkstations(recipe.getCategory()), list);
            } catch (Throwable ignored) {}
        }
        return list;
    }

    private static void addWorkstations(Object workstations, List<ResourceLocation> list) {
        if (!(workstations instanceof List<?> wsList)) return;
        for (Object ws : wsList) {
            if (!(ws instanceof EmiIngredient ei)) continue;
            for (EmiStack es : ei.getEmiStacks()) {
                if (es != null && !es.isEmpty() && es.getId() != null && !list.contains(es.getId())) list.add(es.getId());
            }
        }
    }

    /** The machine to show: a listed single-block, else any listed machine, else an item named like the category. */
    public static ResourceLocation findMachineIcon(EmiRecipe recipe) {
        if (recipe == null) return null;
        List<ResourceLocation> allWs = findAllWorkstations(recipe);
        allWs.removeIf(ws -> ws == null || RecipeConversion.isDummyConditionMarker(ws) || RecipeConversion.isIgnoredWorkstation(ws));
        for (ResourceLocation ws : allWs) {
            if (!CoreCatalogMultiblocks.isMultiblock(ws)) return ws;
        }
        if (!allWs.isEmpty()) return allWs.get(0);

        if (recipe.getCategory() == null || recipe.getCategory().getId() == null) return null;
        ResourceLocation catId = recipe.getCategory().getId();
        String ns = catId.getNamespace();
        String path = catId.getPath();
        if (ForgeRegistries.ITEMS.containsKey(catId)) return catId;
        for (String candidate : new String[]{ns + ":lv_" + path, ns + ":" + path + "_lv", "gtceu:lv_" + path, "gtceu:" + path}) {
            ResourceLocation id = ResourceLocation.tryParse(candidate);
            if (id != null && ForgeRegistries.ITEMS.containsKey(id)) return id;
        }
        return null;
    }

    private static CoreModelRecipe.Stack convertEmiStack(EmiStack stack, long amount, float chance) {
        if (stack.isEmpty()) return null;
        ResourceLocation id = stack.getId();
        String displayName = stack.getName().getString();
        Object key = stack.getKey();
        if (key instanceof Fluid fluid && fluid != Fluids.EMPTY) {
            ResourceLocation fluidId = ForgeRegistries.FLUIDS.getKey(fluid);
            return CoreModelRecipe.Stack.fluid(fluidId != null ? fluidId : id, displayName, amount, chance);
        }
        if (key != null && key.getClass().getName().contains("FluidStack")) {
            try {
                Method getFluidMethod = key.getClass().getMethod("getFluid");
                if (getFluidMethod.invoke(key) instanceof Fluid fluid && fluid != Fluids.EMPTY) {
                    ResourceLocation fluidId = ForgeRegistries.FLUIDS.getKey(fluid);
                    return CoreModelRecipe.Stack.fluid(fluidId != null ? fluidId : id, displayName, amount, chance);
                }
            } catch (Throwable ignored) {}
            return CoreModelRecipe.Stack.fluid(id, displayName, amount, chance);
        }
        if (id != null) {
            if (ForgeRegistries.FLUIDS.containsKey(id)) return CoreModelRecipe.Stack.fluid(id, displayName, amount, chance);
            ResourceLocation tagFluid = firstFluidInTag(id);
            if (tagFluid != null) return CoreModelRecipe.Stack.fluid(tagFluid, displayName, amount, chance);
        }
        return CoreModelRecipe.Stack.item(id, displayName, amount, chance);
    }

    private static ResourceLocation firstFluidInTag(ResourceLocation tagId) {
        try {
            var tagKey = TagKey.create(Registries.FLUID, tagId);
            if (!ForgeRegistries.FLUIDS.tags().isKnownTagName(tagKey)) return null;
            var it = ForgeRegistries.FLUIDS.tags().getTag(tagKey).iterator();
            if (!it.hasNext()) return null;
            Fluid firstFluid = it.next();
            return firstFluid != null && firstFluid != Fluids.EMPTY ? ForgeRegistries.FLUIDS.getKey(firstFluid) : tagId;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static CoreModelRecipe.Stack scaleToTickIngredient(CoreModelRecipe.Stack stack, List<CoreModelRecipe.Stack> tickList) {
        if (tickList == null || tickList.isEmpty()) return stack;
        CoreModelRecipe.Stack matchingTick = Handler.findMatchingTickIngredient(tickList, stack);
        if (matchingTick == null) return stack;
        CoreModelRecipe.Stack scaled = stack.withAmount(matchingTick.getAmount());
        if (matchingTick.getChance() > 0) {
            scaled.setChance(matchingTick.getChance());
            scaled.setTierChanceBoost(matchingTick.getTierChanceBoost());
        }
        return scaled;
    }
}
