package com.gtceu.calcboard;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.forge.ForgeTypes;
import mezz.jei.api.gui.builder.IIngredientAcceptor;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotTooltipCallback;
import mezz.jei.api.ingredients.IIngredientRenderer;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.recipe.IFocus;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IBookmarkOverlay;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

@JeiPlugin
public class ViewerJei implements IModPlugin {

    public static final ResourceLocation PLUGIN_UID = ResourceLocation.tryParse("gtcalcboard:jei_plugin");

    @Override
    public ResourceLocation getPluginUid() {
        return PLUGIN_UID;
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        ViewerJeiAdapter.setJeiRuntime(jeiRuntime);
        com.gtceu.calcboard.CoreCatalogCapabilities.getInstance().bake(jeiRuntime);
    }

    /**
     * Provides reflection-based integration with JEI++ (Just Enough Items Plus Plus) Recipe Tree system.
     */
    public static class PlusPlus {

        private static final String JEI_PLUS_PLUS_MOD_ID = "jei_plus_plus";

        public static boolean isJeiPlusPlusLoaded() {
            if (!CoreUtil.ModCompat.isModLoaded(JEI_PLUS_PLUS_MOD_ID)) return false;
            try {
                Class.forName("com.lingmu0.JeiPlusPlusMod.client.RecipeTreeSession");
                return true;
            } catch (Throwable ignored) {
                return false;
            }
        }

        public static boolean registerBoMGoal(IJeiRuntime jeiRuntime, CoreCatalogParts.Summary summary) {
            if (!isJeiPlusPlusLoaded() || summary == null || jeiRuntime == null) return false;

            try {
                Class<?> recipeInputCls = Class.forName("com.lingmu0.JeiPlusPlusMod.client.RecipeTreeData$RecipeInput");
                Class<?> recipeRefCls = Class.forName("com.lingmu0.JeiPlusPlusMod.client.RecipeTreeData$RecipeRef");
                Class<?> snapshotCls = Class.forName("com.lingmu0.JeiPlusPlusMod.client.RecipeTreeData$RecipeSnapshot");
                Class<?> treeCls = Class.forName("com.lingmu0.JeiPlusPlusMod.client.RecipeTreeData$Tree");
                Class<?> sessionCls = Class.forName("com.lingmu0.JeiPlusPlusMod.client.RecipeTreeSession");

                // 1. Build inputs list for RecipeSnapshot
                Constructor<?> inputCtor = recipeInputCls.getConstructor(List.class, List.class);
                List<Object> inputList = new ArrayList<>();
                List<ItemStack> outputList = new ArrayList<>();

                int slotIdx = 0;
                for (CoreCatalogParts.Summary.BOMItemEntry item : summary.aggregatedItems()) {
                    ItemStack stack = item.resolveItemStack();
                    if (stack.isEmpty()) continue;

                    // Create ItemStack with required amount (or max stack count if large)
                    ItemStack inputStack = stack.copy();
                    inputStack.setCount(Math.min(item.totalAmount(), 64));

                    Object inputObj = inputCtor.newInstance(List.of(inputStack), List.of(slotIdx++));
                    inputList.add(inputObj);
                }

                if (inputList.isEmpty()) return false;

                // Pick primary controller/block as root output
                ItemStack rootOutput = ItemStack.EMPTY;
                for (CoreCatalogParts.Summary.BOMItemEntry item : summary.aggregatedItems()) {
                    if (item.category() == com.gtceu.calcboard.CoreCatalogParts.Category.CONTROLLER) {
                        rootOutput = item.resolveItemStack().copy();
                        break;
                    }
                }
                if (rootOutput.isEmpty()) {
                    rootOutput = summary.aggregatedItems().get(0).resolveItemStack().copy();
                }
                rootOutput.setCount(1);
                outputList.add(rootOutput);

                IRecipeCategory<?> primaryCategory = null;
                try {
                    var rm = jeiRuntime.getRecipeManager();
                    if (rm != null) {
                        primaryCategory = rm.createRecipeCategoryLookup().get().findFirst().orElse(null);
                    }
                } catch (Throwable ignored) {}

                Constructor<?> refCtor = recipeRefCls.getConstructor(
                    IRecipeCategory.class,
                    Object.class,
                    String.class,
                    String.class
                );
                Object refObj = refCtor.newInstance(
                    primaryCategory,
                    "gtcalcboard:multiblock_bom",
                    "gtcalcboard:multiblock_bom",
                    "gtcalcboard:multiblock_bom"
                );

                Constructor<?> snapshotCtor = snapshotCls.getConstructor(
                    recipeRefCls,
                    List.class,
                    int.class,
                    List.class
                );
                Object snapshotObj = snapshotCtor.newInstance(refObj, inputList, inputList.size(), outputList);

                Constructor<?> treeCtor = treeCls.getDeclaredConstructor(snapshotCls, ItemStack.class);
                treeCtor.setAccessible(true);
                Object treeObj = treeCtor.newInstance(snapshotObj, rootOutput);

                Method setCraftingModeMethod = treeCls.getMethod("setCraftingMode", boolean.class);
                setCraftingModeMethod.invoke(treeObj, true);

                Method rebuildMethod = treeCls.getMethod("rebuild");
                rebuildMethod.invoke(treeObj);

                Field treeField = sessionCls.getDeclaredField("tree");
                treeField.setAccessible(true);
                treeField.set(null, treeObj);

                Field craftingTreeField = sessionCls.getDeclaredField("craftingTree");
                craftingTreeField.setAccessible(true);
                craftingTreeField.set(null, treeObj);

                Method sessionSetCraftingMode = sessionCls.getMethod("setCraftingMode", boolean.class);
                sessionSetCraftingMode.invoke(null, true);

                try {
                    Class<?> favCls = Class.forName("com.lingmu0.JeiPlusPlusMod.client.RecipeTreeFavorites");
                    Method refreshMethod = favCls.getMethod("refreshNow");
                    refreshMethod.invoke(null);
                } catch (Throwable ignored) {}

                CalcBoard.LOGGER.info("[GTCalcBoard] Successfully registered {} Multiblock BOM items to JEI++ Recipe Tree!", inputList.size());
                return true;
            } catch (Throwable t) {
                CalcBoard.LOGGER.warn("[GTCalcBoard] Failed to register Multiblock BOM into JEI++ Recipe Tree: {}", t.getMessage(), t);
                return false;
            }
        }
    }

    /**
     * Provides reflection-based integration with JEI Unofficial (by StardustMINUS) Bookmark Group and Recipe Tree systems.
     */
    public static class Unofficial {

        public static boolean isJeiUnofficialLoaded(IJeiRuntime jeiRuntime) {
            if (jeiRuntime == null) return false;
            try {
                IBookmarkOverlay bookmarkOverlay = jeiRuntime.getBookmarkOverlay();
                if (bookmarkOverlay == null) return false;

                Object bookmarkList = resolveBookmarkList(bookmarkOverlay);
                if (bookmarkList == null) return false;

                Method createGroupMethod = bookmarkList.getClass().getMethod("createGroupForBookmarks", String.class, List.class);
                return createGroupMethod != null;
            } catch (Throwable ignored) {
                return false;
            }
        }

        public static boolean registerBoMGroup(IJeiRuntime jeiRuntime, CoreCatalogParts.Summary summary) {
            if (jeiRuntime == null || summary == null) return false;

            try {
                IBookmarkOverlay bookmarkOverlay = jeiRuntime.getBookmarkOverlay();
                if (bookmarkOverlay == null) return false;

                Object bookmarkList = resolveBookmarkList(bookmarkOverlay);
                if (bookmarkList == null) return false;

                IIngredientManager ingredientManager = jeiRuntime.getIngredientManager();
                if (ingredientManager == null) return false;

                Class<?> ingredientBookmarkCls = Class.forName("mezz.jei.gui.bookmarks.IngredientBookmark");
                Method createPreservingAmountMethod = ingredientBookmarkCls.getMethod(
                    "createPreservingAmount",
                    ITypedIngredient.class,
                    IIngredientManager.class
                );

                Method addBookmarkMethod = bookmarkList.getClass().getMethod("add", Class.forName("mezz.jei.gui.bookmarks.IBookmark"));
                Method createGroupForBookmarksMethod = bookmarkList.getClass().getMethod("createGroupForBookmarks", String.class, List.class);

                List<Object> createdBookmarks = new ArrayList<>();
                ItemStack primaryControllerStack = ItemStack.EMPTY;

                for (CoreCatalogParts.Summary.BOMItemEntry item : summary.aggregatedItems()) {
                    ItemStack stack = item.resolveItemStack();
                    if (stack.isEmpty()) continue;

                    if (primaryControllerStack.isEmpty() && item.category() == CoreCatalogParts.Category.CONTROLLER) {
                        primaryControllerStack = stack.copy();
                    }

                    ItemStack countStack = stack.copy();
                    countStack.setCount(item.totalAmount());

                    Optional<ITypedIngredient<ItemStack>> typedOpt = ingredientManager.createTypedIngredient(VanillaTypes.ITEM_STACK, countStack);
                    if (typedOpt.isEmpty()) continue;

                    Object bookmarkObj = createPreservingAmountMethod.invoke(null, typedOpt.get(), ingredientManager);
                    if (bookmarkObj != null) {
                        addBookmarkMethod.invoke(bookmarkList, bookmarkObj);
                        createdBookmarks.add(bookmarkObj);
                    }
                }

                if (createdBookmarks.isEmpty()) return false;

                String groupTitle;
                if (!primaryControllerStack.isEmpty()) {
                    groupTitle = "GTCalc: " + primaryControllerStack.getHoverName().getString();
                } else {
                    groupTitle = "GTCalc: Multiblock BOM (" + summary.totalUniqueItemTypes() + ")";
                }

                Object groupId = createGroupForBookmarksMethod.invoke(bookmarkList, groupTitle, createdBookmarks);

                // Activate Crafting Mode for the newly created group if supported
                try {
                    Method setCraftingModeMethod = bookmarkList.getClass().getMethod("setGroupCraftingMode", String.class, boolean.class);
                    setCraftingModeMethod.invoke(bookmarkList, groupId, true);
                } catch (Throwable ignored) {}

                // Open the bookmark panel if supported
                try {
                    Method showBookmarkPanelMethod = bookmarkOverlay.getClass().getMethod("showBookmarkPanel");
                    showBookmarkPanelMethod.invoke(bookmarkOverlay);
                } catch (Throwable ignored) {}

                CalcBoard.LOGGER.info("[GTCalcBoard] Successfully registered {} Multiblock BOM items to JEI Unofficial group '{}'!",
                    createdBookmarks.size(), groupTitle);
                return true;
            } catch (Throwable t) {
                CalcBoard.LOGGER.warn("[GTCalcBoard] Failed to register Multiblock BOM into JEI Unofficial: {}", t.getMessage(), t);
                return false;
            }
        }

        private static Object resolveBookmarkList(IBookmarkOverlay bookmarkOverlay) {
            try {
                Method getBookmarkListMethod = bookmarkOverlay.getClass().getMethod("getBookmarkList");
                getBookmarkListMethod.setAccessible(true);
                return getBookmarkListMethod.invoke(bookmarkOverlay);
            } catch (Throwable t1) {
                try {
                    Method getBookmarkListMethod = bookmarkOverlay.getClass().getDeclaredMethod("getBookmarkList");
                    getBookmarkListMethod.setAccessible(true);
                    return getBookmarkListMethod.invoke(bookmarkOverlay);
                } catch (Throwable t2) {
                    try {
                        Field bookmarkListField = bookmarkOverlay.getClass().getDeclaredField("bookmarkList");
                        bookmarkListField.setAccessible(true);
                        return bookmarkListField.get(bookmarkOverlay);
                    } catch (Throwable t3) {
                        return null;
                    }
                }
            }
        }
    }

    public record Wrapper<T>(
            IRecipeCategory<T> category,
            T recipe
    ) {
        public ResourceLocation getCategoryId() {
            if (category == null || category.getRecipeType() == null) return null;
            return category.getRecipeType().getUid();
        }

        public Component getCategoryTitle() {
            return category != null ? category.getTitle() : Component.empty();
        }

        public ResourceLocation getRecipeId() {
            if (category != null && recipe != null) {
                try {
                    ResourceLocation rName = category.getRegistryName(recipe);
                    if (rName != null) return rName;
                } catch (Throwable ignored) {}
            }
            if (recipe instanceof Recipe<?> r) {
                return r.getId();
            }
            if (recipe != null) {
                try {
                    var m = recipe.getClass().getMethod("getId");
                    Object res = m.invoke(recipe);
                    if (res instanceof ResourceLocation rl) return rl;
                } catch (Throwable ignored) {}
            }
            return null;
        }

        public String getModId() {
            ResourceLocation rId = getRecipeId();
            if (rId != null) return rId.getNamespace().toLowerCase(Locale.ROOT);
            ResourceLocation cId = getCategoryId();
            if (cId != null) return cId.getNamespace().toLowerCase(Locale.ROOT);
            return "minecraft";
        }
    }

    /**
     * Isolated indexing implementation for JEI recipes.
     */
    public static final class Indexer {

        private record StackSearchData(String name, String searchText) {}
        private static final Map<ResourceLocation, StackSearchData> STACK_DATA_CACHE = new ConcurrentHashMap<>();
        private static final Map<ResourceLocation, String> CATEGORY_CATALYST_TEXT_CACHE = new ConcurrentHashMap<>();

        private Indexer() {}

        public static <T> CoreModelRecipe.Searchable buildIndex(Wrapper<T> wrapper, IJeiRuntime jeiRuntime) {
            if (wrapper == null) return null;
            return buildIndex(wrapper.category(), wrapper.recipe(), jeiRuntime);
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        public static CoreModelRecipe.Searchable buildIndexUntyped(IRecipeCategory<?> category, Object recipe, IJeiRuntime jeiRuntime) {
            if (category == null || recipe == null) return null;
            return buildIndex((IRecipeCategory) category, recipe, jeiRuntime);
        }

        public static <T> CoreModelRecipe.Searchable buildIndex(IRecipeCategory<T> category, T recipe, IJeiRuntime jeiRuntime) {
            if (category == null || recipe == null) return null;

            ResourceLocation catResId = (category.getRecipeType() != null) ? category.getRecipeType().getUid() : null;
            String modId = "";
            String categoryId = "";
            String categoryName = "";

            if (catResId != null) {
                categoryId = catResId.getPath().toLowerCase(Locale.ROOT).intern();
                modId = catResId.getNamespace().toLowerCase(Locale.ROOT).intern();
            }

            try {
                Component catComp = category.getTitle();
                if (catComp != null) {
                    categoryName = catComp.getString().intern();
                }
            } catch (Throwable ignored) {}

            ResourceLocation recipeId = null;
            try {
                recipeId = category.getRegistryName(recipe);
            } catch (Throwable ignored) {}

            if (recipeId != null) {
                modId = recipeId.getNamespace().toLowerCase(Locale.ROOT).intern();
            }

            // Layout collection
            Layouts collector = new Layouts();
            try {
                mezz.jei.api.gui.builder.IRecipeLayoutBuilder builder = Layouts.createProxyBuilder(collector);
                category.setRecipe(builder, recipe, Layouts.EmptyFocusGroup.INSTANCE);
            } catch (Throwable ignored) {}

            List<CoreModelRecipe.Stack> inputs = new ArrayList<>();
            List<CoreModelRecipe.Stack> outputs = new ArrayList<>();

            boolean isGT = CompatGregtechRecipes.Handler.isGTRecipe(recipe) || (catResId != null && CompatGregtechRecipes.Handler.isGTCategoryNamespace(catResId.getNamespace()));
            if (isGT) {
                List<CoreModelRecipe.Stack> gtIns = CompatGregtechRecipes.Handler.extractGTRecipeContents(recipe, "inputs");
                List<CoreModelRecipe.Stack> gtOuts = CompatGregtechRecipes.Handler.extractGTRecipeContents(recipe, "outputs");
                if (gtIns != null && !gtIns.isEmpty()) inputs.addAll(gtIns);
                if (gtOuts != null && !gtOuts.isEmpty()) outputs.addAll(gtOuts);
            }

            if (inputs.isEmpty()) {
                inputs.addAll(collector.extractInputs());
            }
            if (outputs.isEmpty()) {
                outputs.addAll(collector.extractOutputs());
            }

            // Vanilla Recipe Fallback extraction (Smelting, Crafting, Blasting, Stonecutting, etc.)
            if (inputs.isEmpty() || outputs.isEmpty()) {
                ViewerJeiConverter.extractVanillaRecipeContents(recipe, inputs, outputs);
            }

            StringBuilder inSb = new StringBuilder();
            StringBuilder outSb = new StringBuilder();
            List<ResourceLocation> inputIds = new ArrayList<>();
            List<ResourceLocation> outputIds = new ArrayList<>();
            List<String> inputNames = new ArrayList<>();
            List<String> outputNames = new ArrayList<>();

            for (CoreModelRecipe.Stack out : outputs) {
                indexIngredientStack(out, outSb, outputIds, outputNames);
            }

            for (CoreModelRecipe.Stack in : inputs) {
                indexIngredientStack(in, inSb, inputIds, inputNames);
            }

            String wsText = (catResId != null) ? getCategoryCatalystText(category, jeiRuntime) : "";
            if (!wsText.isEmpty()) {
                inSb.append(wsText);
            }

            if (catResId != null && com.gtceu.calcboard.CoreUtil.ModCompat.isCreateFamilyNamespace(catResId.getNamespace())) {
                inSb.append(" create:stress_units stress_units stress units su kinetic 스트레스");
                inputNames.add("stress units");
                inputNames.add("Stress Units");
                inputIds.add(ResourceLocation.tryParse("create:stress_units"));
            }

            String displayName = !outputs.isEmpty() ? outputs.get(0).getDisplayName() : (!categoryName.isEmpty() ? categoryName : "Recipe");

            ResourceLocation[] inArr = inputIds.isEmpty() ? null : inputIds.toArray(new ResourceLocation[0]);
            ResourceLocation[] outArr = outputIds.isEmpty() ? null : outputIds.toArray(new ResourceLocation[0]);
            String[] inNamesArr = inputNames.isEmpty() ? null : inputNames.toArray(new String[0]);
            String[] outNamesArr = outputNames.isEmpty() ? null : outputNames.toArray(new String[0]);

            boolean isSupported = CoreMods.isCategorySupported(catResId);
            if (!isSupported && !modId.isEmpty()) {
                isSupported = CoreMods.isRecipeSupported(modId, catResId);
            }

            Wrapper<T> wrapper = new Wrapper<>(category, recipe);

            return new CoreModelRecipe.Searchable(
                    wrapper,
                    recipeId,
                    displayName,
                    modId,
                    categoryId,
                    categoryName,
                    inSb.toString().trim(),
                    outSb.toString().trim(),
                    inArr,
                    outArr,
                    inNamesArr,
                    outNamesArr,
                    isSupported,
                    wsText.trim()
            );
        }

        private static String getCategoryCatalystText(IRecipeCategory<?> category, IJeiRuntime jeiRuntime) {
            if (category == null || category.getRecipeType() == null) return "";
            ResourceLocation catId = category.getRecipeType().getUid();
            return CATEGORY_CATALYST_TEXT_CACHE.computeIfAbsent(catId, id -> {
                StringBuilder sb = new StringBuilder();
                var cap = com.gtceu.calcboard.CoreCatalogCapabilities.getInstance().getCapability(catId);
                if (cap != null) {
                    for (ResourceLocation wsId : cap.availableWorkstations()) {
                        if (wsId != null) {
                            sb.append(' ').append(wsId.toString().toLowerCase(Locale.ROOT));
                            sb.append(' ').append(wsId.getPath().toLowerCase(Locale.ROOT));
                        }
                    }
                }
                if (jeiRuntime != null) {
                    appendCatalystSearchText(category, jeiRuntime, sb);
                }
                return sb.toString();
            });
        }

        private static void appendCatalystSearchText(IRecipeCategory<?> category, IJeiRuntime jeiRuntime, StringBuilder sb) {
            try {
                var catalystLookup = jeiRuntime.getRecipeManager().createRecipeCatalystLookup(category.getRecipeType());
                if (catalystLookup == null) return;
                for (var cat : catalystLookup.get().toList()) {
                    indexSingleCatalyst(cat, sb);
                }
            } catch (Throwable ignored) {}
        }

        private static void indexSingleCatalyst(Object cat, StringBuilder sb) {
            if (cat == null) return;
            ItemStack is = ViewerJeiConverter.extractCatalystItemStack(cat);
            if (is.isEmpty()) return;
            ResourceLocation iId = ForgeRegistries.ITEMS.getKey(is.getItem());
            if (iId == null) return;

            sb.append(' ').append(iId.toString().toLowerCase(Locale.ROOT));
            sb.append(' ').append(iId.getPath().toLowerCase(Locale.ROOT));
            String name = is.getHoverName().getString();
            if (!name.isEmpty()) {
                sb.append(' ').append(name.toLowerCase(Locale.ROOT));
            }
        }

        private static void indexIngredientStack(CoreModelRecipe.Stack stack, StringBuilder sb, List<ResourceLocation> ids, List<String> names) {
            if (stack == null || stack.getId() == null) return;
            ResourceLocation id = stack.getId();
            ids.add(id);

            StackSearchData data = STACK_DATA_CACHE.get(id);
            if (data == null) {
                String n = stack.getDisplayName() != null ? stack.getDisplayName() : "";
                StringBuilder ssb = new StringBuilder();
                ssb.append(' ').append(id.toString().toLowerCase(Locale.ROOT));
                ssb.append(' ').append(id.getPath().toLowerCase(Locale.ROOT));
                if (com.gtceu.calcboard.Compat.Categories.isKineticUnitOrGear(id)) {
                    ssb.append(" su stress units kinetic 스트레스");
                }
                if (!n.isEmpty()) {
                    ssb.append(' ').append(n.toLowerCase(Locale.ROOT));
                }
                data = new StackSearchData(n, ssb.toString());
                STACK_DATA_CACHE.put(id, data);
            }

            sb.append(data.searchText());
            if (!data.name().isEmpty()) {
                names.add(data.name());
            }
        }

        public static void clearCaches() {
            STACK_DATA_CACHE.clear();
            CATEGORY_CATALYST_TEXT_CACHE.clear();
        }
    }

    /**
     * Capture builder for JEI recipes implementing {@link IRecipeLayoutBuilder}.
     * Collects all inputs, outputs, catalysts, item stacks, fluid stacks, and ingredients.
     */
    public static class Layouts implements IRecipeLayoutBuilder {

        public static class EmptyFocusGroup implements IFocusGroup {
            public static final EmptyFocusGroup INSTANCE = new EmptyFocusGroup();

            @Override
            public boolean isEmpty() {
                return true;
            }

            @Override
            public List<IFocus<?>> getAllFocuses() {
                return Collections.emptyList();
            }

            @Override
            public Stream<IFocus<?>> getFocuses(RecipeIngredientRole role) {
                return Stream.empty();
            }

            @Override
            public <T> Stream<IFocus<T>> getFocuses(IIngredientType<T> ingredientType) {
                return Stream.empty();
            }

            @Override
            public <T> Stream<IFocus<T>> getFocuses(IIngredientType<T> ingredientType, RecipeIngredientRole role) {
                return Stream.empty();
            }
        }

        public static class CollectedSlot implements IRecipeSlotBuilder {
            private final RecipeIngredientRole role;
            private final int x;
            private final int y;
            private final List<ItemStack> itemStacks = new ArrayList<>();
            private final List<FluidStack> fluidStacks = new ArrayList<>();
            private String slotName = "";

            public CollectedSlot(RecipeIngredientRole role, int x, int y) {
                this.role = role != null ? role : RecipeIngredientRole.INPUT;
                this.x = x;
                this.y = y;
            }

            public RecipeIngredientRole getRole() {
                return role;
            }

            public List<ItemStack> getItemStacks() {
                return Collections.unmodifiableList(itemStacks);
            }

            public List<FluidStack> getFluidStacks() {
                return Collections.unmodifiableList(fluidStacks);
            }

            public String getSlotName() {
                return slotName;
            }

            @Override
            public IRecipeSlotBuilder addItemStack(ItemStack stack) {
                if (stack != null && !stack.isEmpty()) {
                    this.itemStacks.add(stack);
                }
                return this;
            }

            @Override
            public IRecipeSlotBuilder addItemStacks(List<ItemStack> itemStacks) {
                if (itemStacks != null) {
                    for (ItemStack is : itemStacks) {
                        if (is != null && !is.isEmpty()) {
                            this.itemStacks.add(is);
                        }
                    }
                }
                return this;
            }

            @Override
            public IRecipeSlotBuilder addFluidStack(Fluid fluid, long amount) {
                if (fluid != null && fluid != net.minecraft.world.level.material.Fluids.EMPTY) {
                    this.fluidStacks.add(new FluidStack(fluid, (int) Math.max(1, amount)));
                }
                return this;
            }

            @Override
            public IRecipeSlotBuilder addFluidStack(Fluid fluid, long amount, @Nullable CompoundTag tag) {
                if (fluid != null && fluid != net.minecraft.world.level.material.Fluids.EMPTY) {
                    FluidStack fs = new FluidStack(fluid, (int) Math.max(1, amount));
                    if (tag != null) {
                        fs.setTag(tag);
                    }
                    this.fluidStacks.add(fs);
                }
                return this;
            }

            @Override
            public IRecipeSlotBuilder addIngredients(Ingredient ingredient) {
                if (ingredient == null || ingredient.isEmpty()) return this;
                ItemStack[] items = ingredient.getItems();
                if (items == null) return this;
                for (ItemStack is : items) {
                    addItemStackIfValid(is);
                }
                return this;
            }

            private void addItemStackIfValid(ItemStack is) {
                if (is != null && !is.isEmpty()) {
                    this.itemStacks.add(is);
                }
            }

            @Override
            @SuppressWarnings("unchecked")
            public <I> IRecipeSlotBuilder addIngredients(IIngredientType<I> ingredientType, List<@Nullable I> ingredients) {
                if (ingredients == null) return this;
                if (ingredientType == VanillaTypes.ITEM_STACK) {
                    for (Object ing : ingredients) {
                        if (ing instanceof ItemStack is && !is.isEmpty()) {
                            this.itemStacks.add(is);
                        }
                    }
                } else if (ingredientType == ForgeTypes.FLUID_STACK) {
                    for (Object ing : ingredients) {
                        if (ing instanceof FluidStack fs && !fs.isEmpty()) {
                            this.fluidStacks.add(fs);
                        }
                    }
                } else {
                    for (I ing : ingredients) {
                        if (ing != null) {
                            addIngredient(ingredientType, ing);
                        }
                    }
                }
                return this;
            }

            @Override
            public <I> IRecipeSlotBuilder addIngredient(IIngredientType<I> ingredientType, I ingredient) {
                if (ingredient == null) return this;
                if (ingredient instanceof ItemStack is && !is.isEmpty()) {
                    this.itemStacks.add(is);
                } else if (ingredient instanceof FluidStack fs && !fs.isEmpty()) {
                    this.fluidStacks.add(fs);
                } else if (ingredient instanceof ITypedIngredient<?> typed) {
                    Object obj = typed.getIngredient();
                    if (obj instanceof ItemStack is && !is.isEmpty()) {
                        this.itemStacks.add(is);
                    } else if (obj instanceof FluidStack fs && !fs.isEmpty()) {
                        this.fluidStacks.add(fs);
                    }
                }
                return this;
            }

            @Override
            public IRecipeSlotBuilder addIngredientsUnsafe(List<?> ingredients) {
                if (ingredients == null) return this;
                for (Object ing : ingredients) {
                    addSingleIngredientUnsafe(ing);
                }
                return this;
            }

            private void addSingleIngredientUnsafe(Object ing) {
                if (ing instanceof ItemStack is) {
                    addItemStack(is);
                } else if (ing instanceof FluidStack fs) {
                    addFluidStackUnsafe(fs);
                } else if (ing instanceof Ingredient in) {
                    addIngredients(in);
                } else if (ing instanceof ITypedIngredient<?> ti) {
                    addTypedIngredient(ti);
                }
            }

            private void addFluidStackUnsafe(FluidStack fs) {
                if (!fs.isEmpty()) {
                    this.fluidStacks.add(fs);
                }
            }

            private void addTypedIngredient(ITypedIngredient<?> ti) {
                Object obj = ti.getIngredient();
                if (obj instanceof ItemStack is && !is.isEmpty()) {
                    this.itemStacks.add(is);
                } else if (obj instanceof FluidStack fs && !fs.isEmpty()) {
                    this.fluidStacks.add(fs);
                }
            }

            @Override
            public IRecipeSlotBuilder setBackground(IDrawable background, int xOffset, int yOffset) {
                return this;
            }

            @Override
            public IRecipeSlotBuilder setOverlay(IDrawable overlay, int xOffset, int yOffset) {
                return this;
            }

            @Override
            public IRecipeSlotBuilder setFluidRenderer(long capacity, boolean showCapacity, int width, int height) {
                return this;
            }

            @Override
            public <I> IRecipeSlotBuilder setCustomRenderer(IIngredientType<I> ingredientType, IIngredientRenderer<I> ingredientRenderer) {
                return this;
            }

            @Override
            public IRecipeSlotBuilder addTooltipCallback(IRecipeSlotTooltipCallback tooltipCallback) {
                return this;
            }

            @Override
            public IRecipeSlotBuilder setSlotName(String slotName) {
                this.slotName = slotName != null ? slotName : "";
                return this;
            }
        }

        private final List<CollectedSlot> slots = new ArrayList<>();
        private boolean shapeless = false;

        public List<CollectedSlot> getSlots() {
            return slots;
        }

        public boolean isShapeless() {
            return shapeless;
        }

        @Override
        public IRecipeSlotBuilder addSlot(RecipeIngredientRole role, int x, int y) {
            CollectedSlot slot = new CollectedSlot(role, x, y);
            this.slots.add(slot);
            return slot;
        }

        @Override
        public IIngredientAcceptor<?> addInvisibleIngredients(RecipeIngredientRole role) {
            return addSlot(role, 0, 0);
        }

        @Override
        public void moveRecipeTransferButton(int x, int y) {}

        @Override
        public void setShapeless() {
            this.shapeless = true;
        }

        @Override
        public void setShapeless(int x, int y) {
            this.shapeless = true;
        }

        @Override
        public void createFocusLink(IIngredientAcceptor<?>... acceptors) {}

        /**
         * Converts collected slots into resolved CoreModelRecipe.Stack inputs.
         */
        public List<CoreModelRecipe.Stack> extractInputs() {
            List<CoreModelRecipe.Stack> list = new ArrayList<>();
            for (CollectedSlot slot : slots) {
                if (slot.getRole() == RecipeIngredientRole.INPUT || slot.getRole() == RecipeIngredientRole.CATALYST) {
                    appendSlotIngredients(slot, list);
                }
            }
            return list;
        }

        /**
         * Converts collected slots into resolved CoreModelRecipe.Stack outputs.
         */
        public List<CoreModelRecipe.Stack> extractOutputs() {
            List<CoreModelRecipe.Stack> list = new ArrayList<>();
            for (CollectedSlot slot : slots) {
                if (slot.getRole() == RecipeIngredientRole.OUTPUT) {
                    appendSlotIngredients(slot, list);
                }
            }
            return list;
        }

        public static IRecipeLayoutBuilder createProxyBuilder(Layouts collector) {
            if (collector == null) return null;
            try {
                return (IRecipeLayoutBuilder) java.lang.reflect.Proxy.newProxyInstance(
                        IRecipeLayoutBuilder.class.getClassLoader(),
                        new Class<?>[]{IRecipeLayoutBuilder.class},
                        (proxy, method, args) -> {
                            String name = method.getName();
                            if ("addSlot".equals(name) || "addInputSlot".equals(name) || "addOutputSlot".equals(name) || "addSlotToWidget".equals(name)) {
                                SlotRoleAndCoordinates coords = parseSlotArgs(name, args);
                                CollectedSlot slot = new CollectedSlot(coords.role, coords.x, coords.y);
                                collector.slots.add(slot);
                                return createProxySlot(slot);
                            }
                            try {
                                var m = collector.getClass().getMethod(method.getName(), method.getParameterTypes());
                                Object res = m.invoke(collector, args);
                                if (res instanceof CollectedSlot slot) {
                                    return createProxySlot(slot);
                                }
                                return res;
                            } catch (NoSuchMethodException e) {
                                if (IRecipeSlotBuilder.class.isAssignableFrom(method.getReturnType())) {
                                    CollectedSlot slot = new CollectedSlot(RecipeIngredientRole.INPUT, 0, 0);
                                    collector.slots.add(slot);
                                    return createProxySlot(slot);
                                }
                                if (IIngredientAcceptor.class.isAssignableFrom(method.getReturnType())) {
                                    CollectedSlot slot = new CollectedSlot(RecipeIngredientRole.INPUT, 0, 0);
                                    collector.slots.add(slot);
                                    return createProxySlot(slot);
                                }
                                if (method.getReturnType() == boolean.class) return false;
                                if (method.getReturnType() == int.class) return 0;
                                return null;
                            }
                        }
                );
            } catch (Throwable t) {
                return collector;
            }
        }

        public static IRecipeSlotBuilder createProxySlot(CollectedSlot slot) {
            if (slot == null) return null;
            try {
                return (IRecipeSlotBuilder) java.lang.reflect.Proxy.newProxyInstance(
                        IRecipeSlotBuilder.class.getClassLoader(),
                        new Class<?>[]{IRecipeSlotBuilder.class},
                        (proxy, method, args) -> {
                            try {
                                var m = slot.getClass().getMethod(method.getName(), method.getParameterTypes());
                                Object res = m.invoke(slot, args);
                                if (res == slot) return proxy;
                                return res;
                            } catch (NoSuchMethodException e) {
                                if (IRecipeSlotBuilder.class.isAssignableFrom(method.getReturnType())
                                        || IIngredientAcceptor.class.isAssignableFrom(method.getReturnType())
                                        || method.getReturnType().getName().endsWith("IPlaceable")
                                        || method.getReturnType().isAssignableFrom(proxy.getClass())) {
                                    return proxy;
                                }
                                if (method.getReturnType() == int.class) return 16;
                                if (method.getReturnType() == boolean.class) return false;
                                return null;
                            }
                        }
                );
            } catch (Throwable t) {
                return slot;
            }
        }

        private void appendSlotIngredients(CollectedSlot slot, List<CoreModelRecipe.Stack> target) {
            if (!slot.getFluidStacks().isEmpty()) {
                addSlotFluidIngredient(slot, target);
            } else if (!slot.getItemStacks().isEmpty()) {
                addSlotItemIngredient(slot, target);
            }
        }

        private static void addSlotFluidIngredient(CollectedSlot slot, List<CoreModelRecipe.Stack> target) {
            FluidStack fs = slot.getFluidStacks().get(0);
            if (fs == null || fs.isEmpty()) return;
            ResourceLocation fId = getFluidIdQuietly(fs.getFluid());
            if (fId == null) return;

            String name = resolveFluidDisplayName(fs, fId);
            CoreModelRecipe.Stack is = CoreModelRecipe.Stack.fluid(fId, name, fs.getAmount());
            for (int i = 1; i < slot.getFluidStacks().size(); i++) {
                addAlternativeFluid(is, slot.getFluidStacks().get(i));
            }
            target.add(is);
        }

        private static void addAlternativeFluid(CoreModelRecipe.Stack is, FluidStack altFs) {
            if (altFs == null || altFs.isEmpty()) return;
            ResourceLocation altId = getFluidIdQuietly(altFs.getFluid());
            if (altId != null && !is.getAlternatives().contains(altId)) {
                is.getAlternatives().add(altId);
            }
        }

        private static ResourceLocation getFluidIdQuietly(Fluid fluid) {
            try {
                return ForgeRegistries.FLUIDS.getKey(fluid);
            } catch (Throwable ignored) {
                return null;
            }
        }

        private static String resolveFluidDisplayName(FluidStack fs, ResourceLocation id) {
            try {
                String name = fs.getDisplayName().getString();
                if (!name.isEmpty()) return name;
            } catch (Throwable ignored) {}
            return ViewerJeiConverter.formatName(id.getPath());
        }

        private static void addSlotItemIngredient(CollectedSlot slot, List<CoreModelRecipe.Stack> target) {
            ItemStack primary = slot.getItemStacks().get(0);
            if (primary == null || primary.isEmpty()) return;
            ResourceLocation iId = getItemIdQuietly(primary.getItem());
            if (iId == null) return;

            String name = resolveItemDisplayName(primary, iId);
            CoreModelRecipe.Stack is = CoreModelRecipe.Stack.item(iId, name, primary.getCount());
            for (int i = 1; i < slot.getItemStacks().size(); i++) {
                addAlternativeItem(is, slot.getItemStacks().get(i));
            }
            target.add(is);
        }

        private static void addAlternativeItem(CoreModelRecipe.Stack is, ItemStack altIs) {
            if (altIs == null || altIs.isEmpty()) return;
            ResourceLocation altId = getItemIdQuietly(altIs.getItem());
            if (altId != null && !is.getAlternatives().contains(altId)) {
                is.getAlternatives().add(altId);
            }
        }

        private static ResourceLocation getItemIdQuietly(Item item) {
            try {
                return ForgeRegistries.ITEMS.getKey(item);
            } catch (Throwable ignored) {
                return null;
            }
        }

        private static String resolveItemDisplayName(ItemStack stack, ResourceLocation id) {
            try {
                String name = stack.getHoverName().getString();
                if (!name.isEmpty()) return name;
            } catch (Throwable ignored) {}
            return ViewerJeiConverter.formatName(id.getPath());
        }

        private record SlotRoleAndCoordinates(RecipeIngredientRole role, int x, int y) {}

        private static SlotRoleAndCoordinates parseSlotArgs(String methodName, Object[] args) {
            RecipeIngredientRole role = "addOutputSlot".equals(methodName) ? RecipeIngredientRole.OUTPUT : RecipeIngredientRole.INPUT;
            int x = 0, y = 0;
            if (args == null) return new SlotRoleAndCoordinates(role, x, y);
            for (Object arg : args) {
                if (arg instanceof RecipeIngredientRole r) {
                    role = r;
                } else if (arg instanceof Integer i) {
                    if (x == 0) x = i;
                    else y = i;
                }
            }
            return new SlotRoleAndCoordinates(role, x, y);
        }
    }
}
