package com.gtceu.calcboard;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import mezz.jei.api.*;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.*;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotTooltipCallback;
import mezz.jei.api.ingredients.*;
import mezz.jei.api.recipe.*;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.material.*;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.core.RegistryAccess;
import java.util.function.Supplier;
import java.util.stream.IntStream;

@JeiPlugin
public class ViewerJei implements IModPlugin {

    public static final ResourceLocation PLUGIN_UID = ResourceLocation.tryParse("gtcalcboard:jei_plugin");

    @Override
    public ResourceLocation getPluginUid() { return PLUGIN_UID; }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        ViewerJeiAdapter.setJeiRuntime(jeiRuntime);
        CoreCatalogCapabilities.INSTANCE.bake(jeiRuntime);
    }

    /** Puts the parts list into JEI++'s recipe tree, through reflection. */
    public static class PlusPlus {

        private static final String PKG = "com.lingmu0.JeiPlusPlusMod.client.";

        public static boolean isJeiPlusPlusLoaded() {
            if (!CoreUtil.ModCompat.isModLoaded("jei_plus_plus")) return false;
            try {
                Class.forName(PKG + "RecipeTreeSession");
                return true;
            } catch (Throwable ignored) {
                return false;
            }
        }

        public static boolean registerBoMGoal(IJeiRuntime jeiRuntime, CoreCatalogParts.Summary summary) {
            if (!isJeiPlusPlusLoaded() || summary == null || jeiRuntime == null) return false;
            try {
                Class<?> recipeRefCls = Class.forName(PKG + "RecipeTreeData$RecipeRef");
                Class<?> snapshotCls = Class.forName(PKG + "RecipeTreeData$RecipeSnapshot");
                Class<?> treeCls = Class.forName(PKG + "RecipeTreeData$Tree");
                Class<?> sessionCls = Class.forName(PKG + "RecipeTreeSession");

                Constructor<?> inputCtor = Class.forName(PKG + "RecipeTreeData$RecipeInput").getConstructor(List.class, List.class);
                List<Object> inputList = new ArrayList<>();
                for (CoreCatalogParts.Summary.BOMItemEntry item : summary.aggregatedItems()) {
                    ItemStack stack = item.resolveItemStack();
                    if (stack.isEmpty()) continue;
                    ItemStack inputStack = stack.copy();
                    inputStack.setCount(Math.min(item.totalAmount(), 64));
                    inputList.add(inputCtor.newInstance(List.of(inputStack), List.of(inputList.size())));
                }
                if (inputList.isEmpty()) return false;

                // The root is the first controller, else the first part.
                ItemStack rootOutput = summary.aggregatedItems().stream()
                        .filter(item -> item.category() == CoreCatalogParts.Category.CONTROLLER)
                        .findFirst().map(item -> item.resolveItemStack().copy()).orElse(ItemStack.EMPTY);
                if (rootOutput.isEmpty()) rootOutput = summary.aggregatedItems().get(0).resolveItemStack().copy();
                rootOutput.setCount(1);
                List<ItemStack> outputList = new ArrayList<>(List.of(rootOutput));

                IRecipeCategory<?> primaryCategory = null;
                try {
                    var rm = jeiRuntime.getRecipeManager();
                    if (rm != null) primaryCategory = rm.createRecipeCategoryLookup().get().findFirst().orElse(null);
                } catch (Throwable ignored) {}

                String bomId = "gtcalcboard:multiblock_bom";
                Object refObj = recipeRefCls.getConstructor(IRecipeCategory.class, Object.class, String.class, String.class)
                        .newInstance(primaryCategory, bomId, bomId, bomId);
                Object snapshotObj = snapshotCls.getConstructor(recipeRefCls, List.class, int.class, List.class)
                        .newInstance(refObj, inputList, inputList.size(), outputList);

                Constructor<?> treeCtor = treeCls.getDeclaredConstructor(snapshotCls, ItemStack.class);
                treeCtor.setAccessible(true);
                Object treeObj = treeCtor.newInstance(snapshotObj, rootOutput);
                treeCls.getMethod("setCraftingMode", boolean.class).invoke(treeObj, true);
                treeCls.getMethod("rebuild").invoke(treeObj);

                for (String fieldName : new String[]{"tree", "craftingTree"}) {
                    Field f = sessionCls.getDeclaredField(fieldName);
                    f.setAccessible(true);
                    f.set(null, treeObj);
                }
                sessionCls.getMethod("setCraftingMode", boolean.class).invoke(null, true);

                try {
                    Class.forName(PKG + "RecipeTreeFavorites").getMethod("refreshNow").invoke(null);
                } catch (Throwable ignored) {}

                CalcBoard.LOGGER.info("[GTCalcBoard] Successfully registered {} Multiblock BOM items to JEI++ Recipe Tree!", inputList.size());
                return true;
            } catch (Throwable t) {
                CalcBoard.LOGGER.warn("[GTCalcBoard] Failed to register Multiblock BOM into JEI++ Recipe Tree: {}", t.getMessage(), t);
                return false;
            }
        }
    }

    /** Puts the parts list into a bookmark group of JEI Unofficial (by StardustMINUS), through reflection. */
    public static class Unofficial {

        public static boolean isJeiUnofficialLoaded(IJeiRuntime jeiRuntime) {
            try {
                Object bookmarkList = bookmarkList(jeiRuntime);
                if (bookmarkList == null) return false;
                bookmarkList.getClass().getMethod("createGroupForBookmarks", String.class, List.class);
                return true;
            } catch (Throwable ignored) {
                return false;
            }
        }

        public static boolean registerBoMGroup(IJeiRuntime jeiRuntime, CoreCatalogParts.Summary summary) {
            if (summary == null) return false;
            try {
                Object bookmarkList = bookmarkList(jeiRuntime);
                if (bookmarkList == null) return false;
                IIngredientManager ingredientManager = jeiRuntime.getIngredientManager();
                if (ingredientManager == null) return false;

                Method createPreservingAmount = Class.forName("mezz.jei.gui.bookmarks.IngredientBookmark")
                        .getMethod("createPreservingAmount", ITypedIngredient.class, IIngredientManager.class);
                Method addBookmark = bookmarkList.getClass().getMethod("add", Class.forName("mezz.jei.gui.bookmarks.IBookmark"));
                Method createGroup = bookmarkList.getClass().getMethod("createGroupForBookmarks", String.class, List.class);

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
                    Optional<ITypedIngredient<ItemStack>> typed = ingredientManager.createTypedIngredient(VanillaTypes.ITEM_STACK, countStack);
                    if (typed.isEmpty()) continue;
                    Object bookmark = createPreservingAmount.invoke(null, typed.get(), ingredientManager);
                    if (bookmark != null) {
                        addBookmark.invoke(bookmarkList, bookmark);
                        createdBookmarks.add(bookmark);
                    }
                }
                if (createdBookmarks.isEmpty()) return false;

                String groupTitle = !primaryControllerStack.isEmpty()
                        ? "GTCalc: " + primaryControllerStack.getHoverName().getString()
                        : "GTCalc: Multiblock BOM (" + summary.totalUniqueItemTypes() + ")";
                Object groupId = createGroup.invoke(bookmarkList, groupTitle, createdBookmarks);
                // Crafting mode for the group, and opening the bookmark panel, where this JEI build has them.
                try {
                    bookmarkList.getClass().getMethod("setGroupCraftingMode", String.class, boolean.class).invoke(bookmarkList, groupId, true);
                } catch (Throwable ignored) {}
                try {
                    IBookmarkOverlay overlay = jeiRuntime.getBookmarkOverlay();
                    overlay.getClass().getMethod("showBookmarkPanel").invoke(overlay);
                } catch (Throwable ignored) {}

                CalcBoard.LOGGER.info("[GTCalcBoard] Successfully registered {} Multiblock BOM items to JEI Unofficial group '{}'!",
                        createdBookmarks.size(), groupTitle);
                return true;
            } catch (Throwable t) {
                CalcBoard.LOGGER.warn("[GTCalcBoard] Failed to register Multiblock BOM into JEI Unofficial: {}", t.getMessage(), t);
                return false;
            }
        }

        private static Object bookmarkList(IJeiRuntime jeiRuntime) {
            if (jeiRuntime == null) return null;
            IBookmarkOverlay overlay = jeiRuntime.getBookmarkOverlay();
            if (overlay == null) return null;
            Class<?> c = overlay.getClass();
            try {
                Method m = c.getMethod("getBookmarkList");
                m.setAccessible(true);
                return m.invoke(overlay);
            } catch (Throwable ignored) {}
            try {
                Method m = c.getDeclaredMethod("getBookmarkList");
                m.setAccessible(true);
                return m.invoke(overlay);
            } catch (Throwable ignored) {}
            try {
                Field f = c.getDeclaredField("bookmarkList");
                f.setAccessible(true);
                return f.get(overlay);
            } catch (Throwable ignored) {
                return null;
            }
        }
    }

    public record Wrapper<T>(IRecipeCategory<T> category, T recipe) {
        public ResourceLocation getRecipeId() {
            if (category != null && recipe != null) {
                try {
                    ResourceLocation rName = category.getRegistryName(recipe);
                    if (rName != null) return rName;
                } catch (Throwable ignored) {}
            }
            if (recipe instanceof Recipe<?> r) return r.getId();
            if (recipe != null) {
                try {
                    if (recipe.getClass().getMethod("getId").invoke(recipe) instanceof ResourceLocation rl) return rl;
                } catch (Throwable ignored) {}
            }
            return null;
        }
    }

    /** Builds the search index entry for a JEI recipe. */
    public static final class Indexer {

        private record StackSearchData(String name, String searchText) {}
        private static final Map<ResourceLocation, StackSearchData> STACK_DATA_CACHE = new ConcurrentHashMap<>();
        private static final Map<ResourceLocation, String> CATEGORY_CATALYST_TEXT_CACHE = new ConcurrentHashMap<>();

        public static <T> CoreModelRecipe.Searchable buildIndex(Wrapper<T> wrapper, IJeiRuntime jeiRuntime) {
            return wrapper == null ? null : buildIndex(wrapper.category(), wrapper.recipe(), jeiRuntime);
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        public static CoreModelRecipe.Searchable buildIndexUntyped(IRecipeCategory<?> category, Object recipe, IJeiRuntime jeiRuntime) {
            return buildIndex((IRecipeCategory) category, recipe, jeiRuntime);
        }

        public static <T> CoreModelRecipe.Searchable buildIndex(IRecipeCategory<T> category, T recipe, IJeiRuntime jeiRuntime) {
            if (category == null || recipe == null) return null;

            ResourceLocation catResId = ViewerJei.Converter.categoryId(category);
            String modId = catResId != null ? catResId.getNamespace().toLowerCase(Locale.ROOT).intern() : "";
            String categoryId = catResId != null ? catResId.getPath().toLowerCase(Locale.ROOT).intern() : "";
            String categoryName = "";
            try {
                Component title = category.getTitle();
                if (title != null) categoryName = title.getString().intern();
            } catch (Throwable ignored) {}
            ResourceLocation recipeId = null;
            try {
                recipeId = category.getRegistryName(recipe);
            } catch (Throwable ignored) {}
            if (recipeId != null) modId = recipeId.getNamespace().toLowerCase(Locale.ROOT).intern();

            Layouts collector = Layouts.of(category, recipe);
            List<CoreModelRecipe.Stack> inputs = new ArrayList<>();
            List<CoreModelRecipe.Stack> outputs = new ArrayList<>();
            if (ViewerJei.Converter.isGT(recipe, catResId)) {
                List<CoreModelRecipe.Stack> gtIns = CompatGregtechRecipes.Ingredients.extractGTRecipeContents(recipe, "inputs");
                List<CoreModelRecipe.Stack> gtOuts = CompatGregtechRecipes.Ingredients.extractGTRecipeContents(recipe, "outputs");
                if (gtIns != null) inputs.addAll(gtIns);
                if (gtOuts != null) outputs.addAll(gtOuts);
            }
            if (inputs.isEmpty()) inputs.addAll(collector.extract(false));
            if (outputs.isEmpty()) outputs.addAll(collector.extract(true));
            if (inputs.isEmpty() || outputs.isEmpty()) ViewerJei.Converter.extractVanillaRecipeContents(recipe, inputs, outputs);

            StringBuilder inSb = new StringBuilder();
            StringBuilder outSb = new StringBuilder();
            List<ResourceLocation> inputIds = new ArrayList<>();
            List<ResourceLocation> outputIds = new ArrayList<>();
            List<String> inputNames = new ArrayList<>();
            List<String> outputNames = new ArrayList<>();
            for (CoreModelRecipe.Stack out : outputs) indexIngredientStack(out, outSb, outputIds, outputNames);
            for (CoreModelRecipe.Stack in : inputs) indexIngredientStack(in, inSb, inputIds, inputNames);

            String wsText = catResId != null ? getCategoryCatalystText(category, catResId, jeiRuntime) : "";
            inSb.append(wsText);
            if (catResId != null && CoreUtil.ModCompat.isCreateFamilyNamespace(catResId.getNamespace())) {
                inSb.append(" create:stress_units stress_units stress units su kinetic 스트레스");
                inputNames.add("stress units");
                inputNames.add("Stress Units");
                inputIds.add(ResourceLocation.tryParse("create:stress_units"));
            }

            String displayName = !outputs.isEmpty() ? outputs.get(0).getDisplayName() : (!categoryName.isEmpty() ? categoryName : "Recipe");
            boolean isSupported = CoreMods.isCategorySupported(catResId) || (!modId.isEmpty() && CoreMods.isRecipeSupported(modId, catResId));
            return new CoreModelRecipe.Searchable(new Wrapper<>(category, recipe), recipeId, displayName, modId, categoryId, categoryName,
                    inSb.toString().trim(), outSb.toString().trim(),
                    inputIds.isEmpty() ? null : inputIds.toArray(new ResourceLocation[0]),
                    outputIds.isEmpty() ? null : outputIds.toArray(new ResourceLocation[0]),
                    inputNames.isEmpty() ? null : inputNames.toArray(new String[0]),
                    outputNames.isEmpty() ? null : outputNames.toArray(new String[0]),
                    isSupported, wsText.trim());
        }

        /** Search text for the machines that run a category: its known workstations plus JEI's catalysts. */
        private static String getCategoryCatalystText(IRecipeCategory<?> category, ResourceLocation catId, IJeiRuntime jeiRuntime) {
            return CATEGORY_CATALYST_TEXT_CACHE.computeIfAbsent(catId, id -> {
                StringBuilder sb = new StringBuilder();
                var cap = CoreCatalogCapabilities.INSTANCE.getCapability(catId);
                if (cap != null) {
                    for (ResourceLocation wsId : cap.availableWorkstations()) {
                        if (wsId != null) appendId(sb, wsId);
                    }
                }
                if (jeiRuntime != null) {
                    try {
                        for (ItemStack is : ViewerJei.Converter.catalystItems(jeiRuntime, category)) {
                            ResourceLocation iId = ForgeRegistries.ITEMS.getKey(is.getItem());
                            if (iId == null) continue;
                            appendId(sb, iId);
                            String name = is.getHoverName().getString();
                            if (!name.isEmpty()) sb.append(' ').append(name.toLowerCase(Locale.ROOT));
                        }
                    } catch (Throwable ignored) {}
                }
                return sb.toString();
            });
        }

        private static void appendId(StringBuilder sb, ResourceLocation id) {
            sb.append(' ').append(id.toString().toLowerCase(Locale.ROOT)).append(' ').append(id.getPath().toLowerCase(Locale.ROOT));
        }

        private static void indexIngredientStack(CoreModelRecipe.Stack stack, StringBuilder sb, List<ResourceLocation> ids, List<String> names) {
            if (stack == null || stack.id == null) return;
            ResourceLocation id = stack.id;
            ids.add(id);
            StackSearchData data = STACK_DATA_CACHE.computeIfAbsent(id, k -> {
                String n = stack.getDisplayName() != null ? stack.getDisplayName() : "";
                StringBuilder ssb = new StringBuilder();
                appendId(ssb, id);
                if (Compat.Categories.isKineticUnitOrGear(id)) ssb.append(" su stress units kinetic 스트레스");
                if (!n.isEmpty()) ssb.append(' ').append(n.toLowerCase(Locale.ROOT));
                return new StackSearchData(n, ssb.toString());
            });
            sb.append(data.searchText());
            if (!data.name().isEmpty()) names.add(data.name());
        }

        public static void clearCaches() {
            STACK_DATA_CACHE.clear();
            CATEGORY_CATALYST_TEXT_CACHE.clear();
        }
    }

    /**
     * Records the slots a JEI category lays out for a recipe, to read its inputs and outputs.
     * JEI gets a proxy that forwards here, so builder methods from other JEI versions cannot break it.
     */
    public static class Layouts implements IRecipeLayoutBuilder {

        public static class EmptyFocusGroup implements IFocusGroup {
            public static final EmptyFocusGroup INSTANCE = new EmptyFocusGroup();

            @Override
            public boolean isEmpty() { return true; }

            @Override
            public List<IFocus<?>> getAllFocuses() { return Collections.emptyList(); }

            @Override
            public Stream<IFocus<?>> getFocuses(RecipeIngredientRole role) { return Stream.empty(); }

            @Override
            public <T> Stream<IFocus<T>> getFocuses(IIngredientType<T> ingredientType) { return Stream.empty(); }

            @Override
            public <T> Stream<IFocus<T>> getFocuses(IIngredientType<T> ingredientType, RecipeIngredientRole role) { return Stream.empty(); }
        }

        public static class CollectedSlot implements IRecipeSlotBuilder {
            private final RecipeIngredientRole role;
            private final List<ItemStack> itemStacks = new ArrayList<>();
            private final List<FluidStack> fluidStacks = new ArrayList<>();

            public CollectedSlot(RecipeIngredientRole role) { this.role = role != null ? role : RecipeIngredientRole.INPUT; }

            /** Takes item and fluid stacks, vanilla ingredients and JEI typed ingredients; skips anything empty. */
            private void add(Object ing) {
                if (ing instanceof ItemStack is) {
                    if (!is.isEmpty()) itemStacks.add(is);
                } else if (ing instanceof FluidStack fs) {
                    if (!fs.isEmpty()) fluidStacks.add(fs);
                } else if (ing instanceof Ingredient in) {
                    if (!in.isEmpty() && in.getItems() != null) {
                        for (ItemStack is : in.getItems()) add(is);
                    }
                } else if (ing instanceof ITypedIngredient<?> typed) {
                    Object inner = typed.getIngredient();
                    if (inner instanceof ItemStack || inner instanceof FluidStack) add(inner);
                }
            }

            @Override
            public IRecipeSlotBuilder addItemStack(ItemStack stack) {
                add(stack);
                return this;
            }

            @Override
            public IRecipeSlotBuilder addItemStacks(List<ItemStack> stacks) { return addIngredientsUnsafe(stacks); }

            @Override
            public IRecipeSlotBuilder addFluidStack(Fluid fluid, long amount) { return addFluidStack(fluid, amount, null); }

            @Override
            public IRecipeSlotBuilder addFluidStack(Fluid fluid, long amount, @Nullable CompoundTag tag) {
                if (fluid != null && fluid != Fluids.EMPTY) {
                    FluidStack fs = new FluidStack(fluid, (int) Math.max(1, amount));
                    if (tag != null) fs.setTag(tag);
                    fluidStacks.add(fs);
                }
                return this;
            }

            @Override
            public IRecipeSlotBuilder addIngredients(Ingredient ingredient) {
                add(ingredient);
                return this;
            }

            @Override
            public <I> IRecipeSlotBuilder addIngredients(IIngredientType<I> ingredientType, List<@Nullable I> ingredients) {
                return addIngredientsUnsafe(ingredients);
            }

            @Override
            public <I> IRecipeSlotBuilder addIngredient(IIngredientType<I> ingredientType, I ingredient) {
                add(ingredient);
                return this;
            }

            @Override
            public IRecipeSlotBuilder addIngredientsUnsafe(List<?> ingredients) {
                if (ingredients != null) ingredients.forEach(this::add);
                return this;
            }

            @Override
            public IRecipeSlotBuilder setBackground(IDrawable background, int xOffset, int yOffset) { return this; }

            @Override
            public IRecipeSlotBuilder setOverlay(IDrawable overlay, int xOffset, int yOffset) { return this; }

            @Override
            public IRecipeSlotBuilder setFluidRenderer(long capacity, boolean showCapacity, int width, int height) { return this; }

            @Override
            public <I> IRecipeSlotBuilder setCustomRenderer(IIngredientType<I> ingredientType, IIngredientRenderer<I> ingredientRenderer) {
                return this;
            }

            @Override
            public IRecipeSlotBuilder addTooltipCallback(IRecipeSlotTooltipCallback tooltipCallback) { return this; }

            @Override
            public IRecipeSlotBuilder setSlotName(String slotName) { return this; }
        }

        private final List<CollectedSlot> slots = new ArrayList<>();

        /** Lets the category lay out the recipe into a fresh collector. */
        static <T> Layouts of(IRecipeCategory<T> category, T recipe) {
            Layouts collector = new Layouts();
            try {
                category.setRecipe(collector.proxy(), recipe, EmptyFocusGroup.INSTANCE);
            } catch (Throwable ignored) {}
            return collector;
        }

        private CollectedSlot newSlot(RecipeIngredientRole role) {
            CollectedSlot slot = new CollectedSlot(role);
            slots.add(slot);
            return slot;
        }

        @Override
        public IRecipeSlotBuilder addSlot(RecipeIngredientRole role, int x, int y) { return newSlot(role); }

        @Override
        public IIngredientAcceptor<?> addInvisibleIngredients(RecipeIngredientRole role) { return newSlot(role); }

        @Override
        public void moveRecipeTransferButton(int x, int y) {}

        @Override
        public void setShapeless() {}

        @Override
        public void setShapeless(int x, int y) {}

        @Override
        public void createFocusLink(IIngredientAcceptor<?>... acceptors) {}

        /** Outputs, or inputs with catalysts: one stack per slot, its first fluid else its first item, the rest as alternatives. */
        List<CoreModelRecipe.Stack> extract(boolean outputs) {
            List<CoreModelRecipe.Stack> list = new ArrayList<>();
            for (CollectedSlot slot : slots) {
                boolean wanted = outputs ? slot.role == RecipeIngredientRole.OUTPUT
                        : slot.role == RecipeIngredientRole.INPUT || slot.role == RecipeIngredientRole.CATALYST;
                if (!wanted) continue;
                CoreModelRecipe.Stack stack = null;
                if (!slot.fluidStacks.isEmpty()) {
                    FluidStack fs = slot.fluidStacks.get(0);
                    ResourceLocation id = ForgeRegistries.FLUIDS.getKey(fs.getFluid());
                    if (id != null) {
                        stack = CoreModelRecipe.Stack.fluid(id, ViewerJei.Converter.displayName(fs::getDisplayName, id), fs.getAmount());
                        for (int i = 1; i < slot.fluidStacks.size(); i++) {
                            ResourceLocation altId = ForgeRegistries.FLUIDS.getKey(slot.fluidStacks.get(i).getFluid());
                            if (altId != null && !stack.alternatives.contains(altId)) stack.alternatives.add(altId);
                        }
                    }
                } else if (!slot.itemStacks.isEmpty()) {
                    stack = ViewerJei.Converter.itemStack(slot.itemStacks, slot.itemStacks.get(0).getCount());
                }
                if (stack != null) list.add(stack);
            }
            return list;
        }

        /** A builder forwarding to this collector, with harmless defaults for methods it lacks. */
        private IRecipeLayoutBuilder proxy() {
            try {
                return (IRecipeLayoutBuilder) Proxy.newProxyInstance(IRecipeLayoutBuilder.class.getClassLoader(), new Class<?>[]{IRecipeLayoutBuilder.class},
                        (proxy, method, args) -> {
                            String name = method.getName();
                            if ("addSlot".equals(name) || "addInputSlot".equals(name) || "addOutputSlot".equals(name) || "addSlotToWidget".equals(name)) {
                                return slotProxy(newSlot(slotRole(name, args)));
                            }
                            try {
                                Object res = Layouts.class.getMethod(name, method.getParameterTypes()).invoke(this, args);
                                return res instanceof CollectedSlot slot ? slotProxy(slot) : res;
                            } catch (NoSuchMethodException e) {
                                Class<?> ret = method.getReturnType();
                                if (IRecipeSlotBuilder.class.isAssignableFrom(ret) || IIngredientAcceptor.class.isAssignableFrom(ret)) {
                                    return slotProxy(newSlot(RecipeIngredientRole.INPUT));
                                }
                                if (ret == boolean.class) return false;
                                if (ret == int.class) return 0;
                                return null;
                            }
                        });
            } catch (Throwable t) {
                return this;
            }
        }

        private static IRecipeSlotBuilder slotProxy(CollectedSlot slot) {
            try {
                return (IRecipeSlotBuilder) Proxy.newProxyInstance(IRecipeSlotBuilder.class.getClassLoader(), new Class<?>[]{IRecipeSlotBuilder.class},
                        (proxy, method, args) -> {
                            try {
                                Object res = CollectedSlot.class.getMethod(method.getName(), method.getParameterTypes()).invoke(slot, args);
                                return res == slot ? proxy : res;
                            } catch (NoSuchMethodException e) {
                                Class<?> ret = method.getReturnType();
                                if (IRecipeSlotBuilder.class.isAssignableFrom(ret) || IIngredientAcceptor.class.isAssignableFrom(ret)
                                        || ret.getName().endsWith("IPlaceable") || ret.isAssignableFrom(proxy.getClass())) {
                                    return proxy;
                                }
                                if (ret == int.class) return 16;
                                if (ret == boolean.class) return false;
                                return null;
                            }
                        });
            } catch (Throwable t) {
                return slot;
            }
        }

        /** Role of a slot added by an addSlot-like method: a role argument, else output for addOutputSlot, else input. */
        private static RecipeIngredientRole slotRole(String methodName, Object[] args) {
            RecipeIngredientRole role = "addOutputSlot".equals(methodName) ? RecipeIngredientRole.OUTPUT : RecipeIngredientRole.INPUT;
            if (args != null) {
                for (Object arg : args) {
                    if (arg instanceof RecipeIngredientRole r) role = r;
                }
            }
            return role;
        }
    }

    /** Turns a JEI recipe into a board node. */
        public static class Converter {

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

        private static void addAll(List<CoreModelRecipe.Stack> target, List<CoreModelRecipe.Stack> source) { if (source != null) target.addAll(source); }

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
                CompatGregtechRecipes.Details.extractGTRecipeDetails(recipe, details);
                CompatGregtechRecipes.Handler.adaptRecipeDetails(null, recipe, details);
                addAll(inputs, CompatGregtechRecipes.Ingredients.extractGTRecipeContents(recipe, "inputs"));
                addAll(inputs, CompatGregtechRecipes.Ingredients.extractTickIngredients(recipe, "tickInputs", details.durationTicks));
                addAll(outputs, CompatGregtechRecipes.Ingredients.extractGTRecipeContents(recipe, "outputs"));
                addAll(outputs, CompatGregtechRecipes.Ingredients.extractTickIngredients(recipe, "tickOutputs", details.durationTicks));
            }
            if (inputs.isEmpty()) inputs.addAll(collector.extract(false));
            if (outputs.isEmpty()) outputs.addAll(collector.extract(true));
            if (isGT) {
                syncSlotChances(inputs, CompatGregtechRecipes.Ingredients.extractGTRecipeContents(recipe, "inputs"));
                syncSlotChances(outputs, CompatGregtechRecipes.Ingredients.extractGTRecipeContents(recipe, "outputs"));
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
                CoreCatalogCapabilities.Capability cap = CoreCatalogCapabilities.INSTANCE.getCapability(catId);
                if (cap != null && !cap.availableWorkstations().isEmpty()) {
                    workstations.addAll(cap.availableWorkstations());
                    if (cap.hasMultiblockOption() && !cap.hasSingleblockOption()) {
                        node.setMultiblock(true);
                        workstations.removeIf(ws -> !CoreCatalogMultiblocks.isMultiblock(ws));
                    }
                }
            }

            IJeiRuntime runtime = ViewerJeiAdapter.jeiRuntime;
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

            CoreModelProps.Extractors.extractAll(recipe, CompatGregtechRecipes.Details.extractRecipeDataTag(recipe), catId, node.properties);

            String modId = ns != null ? ns.toLowerCase(Locale.ROOT) : "";
            boolean isSupported = CoreMods.isCategorySupported(catId) || (!modId.isEmpty() && CoreMods.isRecipeSupported(modId, catId));
            if (!isSupported) node.properties.set(CoreModelProps.IS_GENERIC_UNSUPPORTED, true);
            if (details.backingRecipeTemp > 0) node.setRecipeTemperature(details.backingRecipeTemp);
            if (details.circuitNumber >= 0) node.setCircuitNumber(details.circuitNumber);

            if (node.isFusion()) {
                node.setMultiblock(true);
                node.setTargetTier(node.getMinFusionVoltageTier());
                usePreferredMultiblockIcon(node);
            }

            for (CoreModelRecipe.Stack in : inputs) {
                if (in != null && in.id != null && !CoreUtil.RecipeConversion.isIgnoredInput(in.id, in.chance)) node.addInput(in);
            }
            for (CoreModelRecipe.Stack out : outputs) {
                if (out != null && out.id != null && !CoreUtil.RecipeConversion.isDummyConditionMarker(out.id)) node.addOutput(out);
            }

            // Install the heating coil or fusion reflector the recipe needs.
            int reqTemp = node.properties.get(CompatGregtech.Properties.EBF_TEMPERATURE);
            if (reqTemp <= 0) reqTemp = node.getRecipeTemperature();
            if (reqTemp > 0) {
                var coil = CompatGregtechHardware.Coils.getCoilForTemperature(reqTemp);
                if (coil != null) CompatGregtechHardware.Coils.installCoil(node, coil);
            }
            int reqReflector = node.properties.get(CompatGregtech.Properties.REQUIRED_REFLECTOR_TIER);
            if (reqReflector > 0) CompatGregtechHardware.Reflectors.installReflector(node, reqReflector);

            CoreModelTypes.Presets.INSTANCE.applyPresetIfPresent(node);

            var adapter = CoreMods.getAdapterForNode(node);
            CoreModelTypes.Voltage effectiveTier = node.getTargetTier() != null ? node.getTargetTier() : (node.getRecipeTier() != null ? node.getRecipeTier() : CoreModelTypes.Voltage.LV);
            if (adapter != null) effectiveTier = adapter.sanitizeTargetTier(node, effectiveTier);
            node.setTargetTier(effectiveTier);
            List<CoreModelRecipe.Stack> pureInputs = node.inputs;
            var projectionProvider = CoreMods.findExtension(node, CoreMods.PortProjection.class).orElse(null);
            if (projectionProvider != null) pureInputs = projectionProvider.sanitizeLegacyCoreInputs(node, pureInputs);
            node.setBaseSpec(CoreModelRecipe.Spec.of(node.id, node.getRecipeCategoryId(), node.getBaseDurationTicks(), node.getBaseEUt(), pureInputs, node.outputs));
            CompatGregtechCombustion.ensureCombustionInputs(node);
            return node;
        }

        private static void usePreferredMultiblockIcon(CoreModelNode node) {
            var adapter = CoreMods.getAdapterForNode(node);
            if (adapter == null) return;
            var preferredWs = adapter.getPreferredMultiblockWorkstation(node, node.getAvailableWorkstations());
            if (preferredWs != null) node.setMachineIcon(preferredWs);
        }

        private static void addIfMissing(List<ResourceLocation> list, ResourceLocation id) { if (id != null && !list.contains(id)) list.add(id); }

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
            for (int i = 1; i < items.size(); i++) addIfMissing(stack.alternatives, ForgeRegistries.ITEMS.getKey(items.get(i).getItem()));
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
                if (stack == null || stack.id == null) continue;
                ResourceLocation id = stack.id;
                int index = i;
                int j = sameUnused(gtList, used, index, id) ? index
                        : IntStream.range(0, gtList.size()).filter(k -> sameUnused(gtList, used, k, id)).findFirst().orElse(-1);
                if (j < 0) continue;
                stack.setChance(gtList.get(j).chance);
                stack.tierChanceBoost = gtList.get(j).tierChanceBoost;
                used[j] = true;
            }
        }

        private static boolean sameUnused(List<CoreModelRecipe.Stack> list, boolean[] used, int k, ResourceLocation id) {
            return k < list.size() && !used[k] && list.get(k) != null && id.equals(list.get(k).id);
        }
    }
}
