package com.gtceu.calcboard;

import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.recipe.EmiRecipeManager;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** EMI side of {@link CoreMods.ViewerBridge}: catalog scans over EMI's recipes. Registered by name, so it must not touch EMI unless it is loaded. */
public final class ViewerEmiBridge implements CoreMods.ViewerBridge {

    private static final ViewerEmiBridge INSTANCE = new ViewerEmiBridge();
    private static final Map<Item, String> ITEM_NAME_CACHE = new ConcurrentHashMap<>();

    private ViewerEmiBridge() {}

    public static ViewerEmiBridge getInstance() {
        return INSTANCE;
    }

    @Override
    public void invalidateTextCaches() {
        ITEM_NAME_CACHE.clear();
    }

    @Override
    public String getViewerId() {
        return "emi";
    }

    @Override
    public boolean isAvailable() {
        return CoreUtil.ModCompat.isEmiLoaded();
    }

    @Override
    public boolean isRecipeBakingComplete() {
        return ViewerEmi.Lifecycle.isEmiRecipeBakingComplete();
    }

    private boolean ready() {
        return isAvailable() && isRecipeBakingComplete();
    }

    /** Recipes in EMI's multiblock preview categories (GregTech's "multiblock_info" and the like). */
    private static void forEachMultiblockRecipe(BiConsumer<ResourceLocation, EmiRecipe> action) {
        try {
            EmiRecipeManager rm = EmiApi.getRecipeManager();
            if (rm == null || rm.getCategories() == null) return;
            for (EmiRecipeCategory cat : rm.getCategories()) {
                if (cat == null || cat.getId() == null || !cat.getId().getPath().toLowerCase(Locale.ROOT).contains("multiblock")) continue;
                List<EmiRecipe> recipes = rm.getRecipes(cat);
                if (recipes == null) continue;
                for (EmiRecipe r : recipes) {
                    if (r != null) action.accept(cat.getId(), r);
                }
            }
        } catch (Throwable ignored) {}
    }

    @Override
    public void discoverMultiblockStructures(Consumer<CoreCatalogParts.StructureDef> consumer) {
        if (!isAvailable()) return;
        if (!isRecipeBakingComplete()) {
            ViewerEmi.Lifecycle.runWhenEmiReady(() -> discoverMultiblockStructures(consumer));
            return;
        }
        forEachMultiblockRecipe((catId, recipe) -> {
            CoreCatalogParts.StructureDef def = parseStructure(recipe);
            if (def != null) consumer.accept(def);
        });
    }

    private record ControllerInfo(ResourceLocation id, String name) {}

    private CoreCatalogParts.StructureDef parseStructure(EmiRecipe recipe) {
        ControllerInfo controller = resolveController(recipe);
        if (controller == null) return null;
        boolean hasName = controller.name != null && !controller.name.isBlank();

        // The first stack of each input is one part; the controller goes first.
        CoreCatalogParts.Structures.StructureSlotCounts slotCounts = new CoreCatalogParts.Structures.StructureSlotCounts();
        List<CoreCatalogParts.StructurePart> parts = new ArrayList<>();
        for (EmiIngredient ing : recipe.getInputs()) {
            if (ing == null) continue;
            for (EmiStack stack : ing.getEmiStacks()) {
                if (stack == null || stack.getItemStack() == null) continue;
                ItemStack is = stack.getItemStack();
                if (is.isEmpty()) continue;
                ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(is.getItem());
                if (itemId == null) continue;
                int amount = Math.max(1, (int) stack.getAmount());
                String name = ITEM_NAME_CACHE.computeIfAbsent(is.getItem(), itm -> is.getHoverName().getString());
                CoreCatalogParts.Category category = CoreCatalogParts.Structures.classifyPart(itemId);
                CoreMods.accumulateStructureSlots(itemId, category, amount, slotCounts);
                if (!itemId.equals(controller.id)) parts.add(new CoreCatalogParts.StructurePart(itemId, name, amount, category));
                break;
            }
        }
        parts.add(0, new CoreCatalogParts.StructurePart(controller.id, hasName ? controller.name : controller.id.getPath(), 1, CoreCatalogParts.Category.CONTROLLER));

        Set<ResourceLocation> candidateBlocks = new HashSet<>();
        boolean isSteam = CoreCatalogMultiblocks.isSteamMultiblock(controller.id) || controller.id.getPath().startsWith("steam_");
        for (CoreCatalogParts.StructurePart p : parts) {
            if (p == null || p.itemId() == null) continue;
            candidateBlocks.add(p.itemId());
            String path = p.itemId().getPath().toLowerCase(Locale.ROOT);
            if (path.startsWith("steam_import_") || path.startsWith("steam_export_") || path.startsWith("steam_input_")
                    || path.startsWith("steam_output_") || path.equals("steam_bus") || path.equals("steam_hatch")) {
                isSteam = true;
            }
        }

        // Coils only count on machines that take coils; elsewhere they are plain casings.
        boolean isCoilCapable = CoreCatalogMultiblocks.isCoilMultiblock(controller.id);
        if (!isCoilCapable) {
            slotCounts.coilSlots = 0;
            parts.replaceAll(p -> p != null && p.category() == CoreCatalogParts.Category.COIL
                    ? new CoreCatalogParts.StructurePart(p.itemId(), p.displayName(), p.amount(), CoreCatalogParts.Category.CASING) : p);
        }

        Set<String> abilities = new HashSet<>();
        if (slotCounts.inputBusSlots > 0 || !isSteam) abilities.add(isSteam ? "STEAM_IMPORT_ITEMS" : "IMPORT_ITEMS");
        if (slotCounts.outputBusSlots > 0 || !isSteam) abilities.add(isSteam ? "STEAM_EXPORT_ITEMS" : "EXPORT_ITEMS");
        if (slotCounts.inputHatchSlots > 0 || !isSteam) abilities.add(isSteam ? "STEAM_IMPORT_FLUIDS" : "IMPORT_FLUIDS");
        if (slotCounts.outputHatchSlots > 0 || !isSteam) abilities.add(isSteam ? "STEAM_EXPORT_FLUIDS" : "EXPORT_FLUIDS");
        if (!isSteam) {
            abilities.add("INPUT_ENERGY");
            abilities.add("MAINTENANCE");
        }
        if (slotCounts.coilSlots > 0 && isCoilCapable) abilities.add("HEATING_COILS");

        return new CoreCatalogParts.StructureDef(
                controller.id,
                hasName ? controller.name : CoreUtil.RecipeConversion.formatName(controller.id.getPath()),
                parts,
                slotCounts.coilSlots,
                slotCounts.energyHatchSlots,
                slotCounts.inputBusSlots,
                slotCounts.outputBusSlots,
                slotCounts.inputHatchSlots,
                slotCounts.outputHatchSlots,
                slotCounts.maintenanceSlots,
                Collections.unmodifiableSet(abilities),
                Collections.unmodifiableSet(candidateBlocks));
    }

    /** The controller is the recipe's output item, else the last part of the recipe ID ("gtceu:multiblock/ebf" gives "gtceu:ebf"). */
    private ControllerInfo resolveController(EmiRecipe recipe) {
        ResourceLocation id = null;
        String name = "";
        if (!recipe.getOutputs().isEmpty()) {
            EmiStack out = recipe.getOutputs().get(0);
            ItemStack stack = out != null ? out.getItemStack() : null;
            if (stack != null && !stack.isEmpty()) {
                id = ForgeRegistries.ITEMS.getKey(stack.getItem());
                name = ITEM_NAME_CACHE.computeIfAbsent(stack.getItem(), itm -> itm.getDescription().getString());
            }
        }
        if (id == null && recipe.getId() != null) {
            String rPath = recipe.getId().getPath();
            if (rPath.contains("/")) {
                String machineName = rPath.substring(rPath.lastIndexOf('/') + 1);
                ResourceLocation strippedId = ResourceLocation.tryParse(recipe.getId().getNamespace() + ":" + machineName);
                if (strippedId != null) {
                    id = strippedId;
                    name = CoreUtil.RecipeConversion.formatName(machineName);
                }
            } else {
                id = recipe.getId();
                name = CoreUtil.RecipeConversion.formatName(rPath);
            }
        }
        return id != null ? new ControllerInfo(id, name) : null;
    }

    @Override
    public void discoverCategoryWorkstations(BiConsumer<ResourceLocation, ResourceLocation> workstationConsumer) {
        if (!ready()) return;
        try {
            EmiRecipeManager rm = EmiApi.getRecipeManager();
            if (rm == null || rm.getCategories() == null) return;
            for (EmiRecipeCategory category : rm.getCategories()) {
                if (category == null || category.getId() == null) continue;
                List<EmiIngredient> workstations = rm.getWorkstations(category);
                if (workstations == null) continue;
                for (EmiIngredient ingredient : workstations) {
                    if (ingredient == null || ingredient.getEmiStacks() == null) continue;
                    for (EmiStack stack : ingredient.getEmiStacks()) {
                        if (stack != null && !stack.isEmpty() && stack.getId() != null) workstationConsumer.accept(category.getId(), stack.getId());
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    @Override
    public void discoverRecipeOutputs(Consumer<ItemStack> outputConsumer) {
        if (!ready()) return;
        try {
            EmiRecipeManager rm = EmiApi.getRecipeManager();
            if (rm == null || rm.getRecipes() == null) return;
            for (EmiRecipe recipe : rm.getRecipes()) {
                if (recipe != null) addOutputs(recipe.getOutputs(), outputConsumer);
            }
        } catch (Throwable ignored) {}
    }

    @Override
    public boolean extractRecipeOutputs(Object recipe, List<ItemStack> outputs) {
        if (recipe instanceof EmiRecipe emiRecipe) {
            addOutputs(emiRecipe.getOutputs(), outputs::add);
            return true;
        }
        if (recipe instanceof EmiStack emiStack) {
            addOutputs(List.of(emiStack), outputs::add);
            return true;
        }
        return false;
    }

    /** Item outputs as ItemStacks, carrying the EMI stack's NBT when the ItemStack has none. */
    private static void addOutputs(List<EmiStack> stacks, Consumer<ItemStack> consumer) {
        if (stacks == null) return;
        for (EmiStack es : stacks) {
            if (es == null || es.isEmpty()) continue;
            ItemStack is = es.getItemStack();
            if (is == null || is.isEmpty()) continue;
            if (!is.hasTag() && es.getNbt() != null) {
                is = is.copy();
                is.setTag(es.getNbt().copy());
            }
            consumer.accept(is);
        }
    }

    @Override
    public void discoverMultiblockControllers(Consumer<ResourceLocation> controllerConsumer) {
        if (!ready()) return;
        forEachMultiblockRecipe((catId, recipe) -> {
            ResourceLocation controllerId = null;
            if (recipe.getId() != null) {
                String rPath = recipe.getId().getPath();
                controllerId = rPath.contains("/")
                        ? ResourceLocation.tryParse(recipe.getId().getNamespace() + ":" + rPath.substring(rPath.lastIndexOf('/') + 1))
                        : recipe.getId();
            }
            if (controllerId == null && recipe.getOutputs() != null) {
                for (var es : recipe.getOutputs()) {
                    if (es != null && es.getId() != null) {
                        controllerId = es.getId();
                        break;
                    }
                }
            }
            if (controllerId != null) controllerConsumer.accept(controllerId);
        });
    }

    @Override
    public ResourceLocation findMachineIcon(Object recipe) {
        return recipe instanceof EmiRecipe emi ? ViewerEmiConverter.findMachineIcon(emi) : null;
    }

    @Override
    public List<ResourceLocation> findAllWorkstations(Object recipe) {
        return recipe instanceof EmiRecipe emi ? ViewerEmiConverter.findAllWorkstations(emi) : List.of();
    }
}
