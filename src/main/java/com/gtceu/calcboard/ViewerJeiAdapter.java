package com.gtceu.calcboard;

import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.forge.ForgeTypes;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Created by {@link Viewer} only when JEI is loaded. */
public class ViewerJeiAdapter implements Viewer.Adapter {

    private static volatile IJeiRuntime jeiRuntime = null;
    private static final List<Runnable> READY_CALLBACKS = new ArrayList<>();
    private static final Set<ResourceLocation> FAVORITE_RECIPES = ConcurrentHashMap.newKeySet();
    private static final Class<?> RECIPES_GUI_CLASS;
    private static final Field LAYOUTS_FIELD;
    private static volatile Field recipeLayoutsWithButtonsField = null;
    private static volatile Method recipeLayoutMethod = null;
    private static volatile Method ingredientHasKeyboardFocusMethod = null;
    private static volatile Method ingredientIsFilterFocusedMethod = null;
    private static volatile Method bookmarkHasKeyboardFocusMethod = null;
    private static volatile boolean focusMethodsResolved = false;

    static {
        Class<?> clazz = null;
        Field layoutsF = null;
        try {
            clazz = Class.forName("mezz.jei.gui.recipes.RecipesGui");
            layoutsF = clazz.getDeclaredField("layouts");
            layoutsF.setAccessible(true);
        } catch (Throwable ignored) {}
        RECIPES_GUI_CLASS = clazz;
        LAYOUTS_FIELD = layoutsF;
    }

    public static void setJeiRuntime(IJeiRuntime runtime) {
        synchronized (READY_CALLBACKS) {
            jeiRuntime = runtime;
            if (runtime == null) return;
            for (Runnable cb : READY_CALLBACKS) {
                try {
                    cb.run();
                } catch (Throwable ignored) {}
            }
            READY_CALLBACKS.clear();
        }
    }

    public static IJeiRuntime getJeiRuntime() {
        return jeiRuntime;
    }

    @Override
    public String getViewerId() {
        return "jei";
    }

    @Override
    public boolean isAvailable() {
        return CoreUtil.ModCompat.isJeiLoaded();
    }

    @Override
    public boolean isRecipeBakingComplete() {
        return jeiRuntime != null;
    }

    @Override
    public void runWhenReady(Runnable callback) {
        if (callback == null) return;
        synchronized (READY_CALLBACKS) {
            if (jeiRuntime == null) {
                READY_CALLBACKS.add(callback);
                return;
            }
        }
        callback.run();
    }

    /** Recipe count, and a hash of the category ids. */
    @Override
    public CoreModelRecipe.Fingerprint computeFingerprint() {
        IJeiRuntime runtime = jeiRuntime;
        if (runtime == null) return CoreModelRecipe.Fingerprint.EMPTY;
        try {
            var recipeManager = runtime.getRecipeManager();
            var categoryLookup = recipeManager.createRecipeCategoryLookup();
            if (categoryLookup == null) return CoreModelRecipe.Fingerprint.EMPTY;
            int totalCount = 0;
            long hash = 1125899906842597L;
            for (var cat : categoryLookup.get().toList()) {
                if (cat == null || cat.getRecipeType() == null) continue;
                var lookup = recipeManager.createRecipeLookup(cat.getRecipeType());
                if (lookup == null) continue;
                totalCount += lookup.get().toList().size();
                hash = hash * 31L + cat.getRecipeType().getUid().hashCode();
            }
            return new CoreModelRecipe.Fingerprint(getViewerId(), totalCount, hash);
        } catch (Throwable t) {
            return CoreModelRecipe.Fingerprint.EMPTY;
        }
    }

    @Override
    public List<CoreModelRecipe.Searchable> collectSearchableRecipes() {
        IJeiRuntime runtime = jeiRuntime;
        if (runtime == null) return Collections.emptyList();
        List<CoreModelRecipe.Searchable> list = new ArrayList<>();
        try {
            var recipeManager = runtime.getRecipeManager();
            var categoryLookup = recipeManager.createRecipeCategoryLookup();
            if (categoryLookup == null) return list;
            var categories = categoryLookup.get().toList();
            CalcBoard.LOGGER.info("[GTCalcBoard] [JEI] Discovered {} recipe categories in JEI.", categories.size());
            for (var category : categories) {
                if (category == null || category.getRecipeType() == null) continue;
                try {
                    var recipeLookup = recipeManager.createRecipeLookup(category.getRecipeType());
                    if (recipeLookup == null) continue;
                    for (var recipe : recipeLookup.get().toList()) {
                        CoreModelRecipe.Searchable sr = ViewerJei.Indexer.buildIndexUntyped(category, recipe, runtime);
                        if (sr != null) list.add(sr);
                    }
                } catch (Throwable t) {
                    CalcBoard.LOGGER.warn("[GTCalcBoard] [JEI] Failed to collect recipes for category '{}': {}", category.getRecipeType().getUid(), t.getMessage());
                }
            }
        } catch (Throwable t) {
            CalcBoard.LOGGER.error("Failed to collect searchable recipes from JEI", t);
        }
        return list;
    }

    @Override
    public CoreModelNode convertToNode(Object viewerRecipe) {
        if (viewerRecipe instanceof CoreModelNode rn) return rn.copy();
        if (viewerRecipe instanceof ViewerJei.Wrapper<?> wrapper) return ViewerJeiConverter.convert(wrapper);
        return null;
    }

    @Override
    public boolean displayRecipes(CoreModelRecipe.Stack ingredient) {
        return showFocus(ingredient, RecipeIngredientRole.OUTPUT);
    }

    @Override
    public boolean displayUses(CoreModelRecipe.Stack ingredient) {
        return showFocus(ingredient, RecipeIngredientRole.INPUT);
    }

    /** Opens JEI on the recipes making (OUTPUT) or using (INPUT) the stack. */
    private static boolean showFocus(CoreModelRecipe.Stack ingredient, RecipeIngredientRole role) {
        IJeiRuntime runtime = jeiRuntime;
        if (ingredient == null || runtime == null) return false;
        try {
            var focusFactory = runtime.getJeiHelpers().getFocusFactory();
            if (ingredient.isFluid()) {
                var fluid = ForgeRegistries.FLUIDS.getValue(ingredient.getId());
                if (fluid == null || fluid == Fluids.EMPTY) return false;
                FluidStack fs = new FluidStack(fluid, (int) Math.max(1, ingredient.getAmount()));
                runtime.getRecipesGui().show(List.of(focusFactory.createFocus(role, ForgeTypes.FLUID_STACK, fs)));
            } else {
                var item = ForgeRegistries.ITEMS.getValue(ingredient.getId());
                if (item == null || item == Items.AIR) return false;
                ItemStack is = new ItemStack(item, (int) Math.max(1, Math.round(ingredient.getAmount())));
                runtime.getRecipesGui().show(List.of(focusFactory.createFocus(role, VanillaTypes.ITEM_STACK, is)));
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** JEI has no recipe favourites of its own; these live only for the session. */
    @Override
    public Set<ResourceLocation> getFavoriteRecipeIds() {
        return Collections.unmodifiableSet(FAVORITE_RECIPES);
    }

    @Override
    public boolean isFavorite(Object viewerRecipe) {
        ResourceLocation id = recipeId(viewerRecipe);
        return id != null && FAVORITE_RECIPES.contains(id);
    }

    @Override
    public void toggleFavorite(Object viewerRecipe) {
        ResourceLocation id = recipeId(viewerRecipe);
        if (id != null && !FAVORITE_RECIPES.remove(id)) FAVORITE_RECIPES.add(id);
    }

    private static ResourceLocation recipeId(Object viewerRecipe) {
        if (viewerRecipe instanceof ViewerJei.Wrapper<?> wrapper) return wrapper.getRecipeId();
        if (viewerRecipe instanceof CoreModelNode rn) return rn.getRecipeCategoryId();
        return null;
    }

    @Override
    public boolean handleHoveredIngredientLookup(Object hoveredIngredient, boolean isRecipes) {
        if (!(hoveredIngredient instanceof CoreModelRecipe.Stack is)) return false;
        return isRecipes ? displayRecipes(is) : displayUses(is);
    }

    @Override
    public int renderRowIcon(GuiGraphics graphics, Font font, Object viewerRecipe, int listX, int rowY, ResourceLocation matchedOutputId, String matchedOutputName) {
        CoreModelNode rn = viewerRecipe instanceof CoreModelNode r ? r
                : viewerRecipe instanceof ViewerJei.Wrapper<?> wrapper ? ViewerJeiConverter.convert(wrapper) : null;
        return rn != null ? Viewer.renderNodeRowIcon(graphics, font, rn, listX, rowY, matchedOutputId, matchedOutputName) : 58;
    }

    @Override
    public boolean isBoMGoalRegistrationSupported() {
        return ViewerJei.PlusPlus.isJeiPlusPlusLoaded() || ViewerJei.Unofficial.isJeiUnofficialLoaded(jeiRuntime);
    }

    @Override
    public void registerBoMGoal(CoreCatalogParts.Summary summary) {
        if (summary == null) return;
        boolean success = ViewerJei.PlusPlus.isJeiPlusPlusLoaded() ? ViewerJei.PlusPlus.registerBoMGoal(jeiRuntime, summary)
                : ViewerJei.Unofficial.isJeiUnofficialLoaded(jeiRuntime) && ViewerJei.Unofficial.registerBoMGroup(jeiRuntime, summary);
        Minecraft mc = Minecraft.getInstance();
        if (success && mc.player != null) {
            mc.player.displayClientMessage(Component.translatable("message.gtcalcboard.bom_registered_jei", summary.totalUniqueItemTypes()), true);
        }
    }

    /** Whether JEI's ingredient search or bookmark panel has the keyboard (methods looked up once, by name). */
    @Override
    public boolean isSearchFieldFocused() {
        IJeiRuntime runtime = jeiRuntime;
        if (runtime == null) return false;
        if (!focusMethodsResolved) {
            synchronized (ViewerJeiAdapter.class) {
                if (!focusMethodsResolved) {
                    var overlay = runtime.getIngredientListOverlay();
                    if (overlay != null) {
                        ingredientHasKeyboardFocusMethod = publicMethod(overlay.getClass(), "hasKeyboardFocus");
                        ingredientIsFilterFocusedMethod = publicMethod(overlay.getClass(), "isFilterFocused");
                    }
                    var bookmarkOverlay = runtime.getBookmarkOverlay();
                    if (bookmarkOverlay != null) bookmarkHasKeyboardFocusMethod = publicMethod(bookmarkOverlay.getClass(), "hasKeyboardFocus");
                    focusMethodsResolved = true;
                }
            }
        }
        try {
            var overlay = runtime.getIngredientListOverlay();
            var bookmarkOverlay = runtime.getBookmarkOverlay();
            return isTrue(ingredientHasKeyboardFocusMethod, overlay)
                    || isTrue(ingredientIsFilterFocusedMethod, overlay)
                    || isTrue(bookmarkHasKeyboardFocusMethod, bookmarkOverlay);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isTrue(Method m, Object target) throws ReflectiveOperationException {
        return m != null && target != null && Boolean.TRUE.equals(m.invoke(target));
    }

    private static Method publicMethod(Class<?> clazz, String name) {
        try {
            return clazz.getMethod(name);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Shift+A on JEI's recipe screen adds the hovered recipe, or the first one shown. */
    @Override
    public boolean tryAddHoveredRecipeToBoard(Screen screen, double mouseX, double mouseY) {
        if (jeiRuntime == null || LAYOUTS_FIELD == null || !RECIPES_GUI_CLASS.isInstance(screen)) return false;
        try {
            Object recipeGuiLayouts = LAYOUTS_FIELD.get(screen);
            if (recipeGuiLayouts == null) return false;
            if (recipeLayoutsWithButtonsField == null) {
                var f = recipeGuiLayouts.getClass().getDeclaredField("recipeLayoutsWithButtons");
                f.setAccessible(true);
                recipeLayoutsWithButtonsField = f;
            }
            if (!(recipeLayoutsWithButtonsField.get(recipeGuiLayouts) instanceof List<?> layoutsWithButtons)) return false;

            IRecipeLayoutDrawable<?> target = null;
            for (Object lwb : layoutsWithButtons) {
                IRecipeLayoutDrawable<?> layout = layoutOf(lwb);
                if (layout == null) continue;
                if (layout.isMouseOver(mouseX, mouseY)) {
                    target = layout;
                    break;
                }
                if (target == null) target = layout;
            }
            if (target == null) return false;

            var category = target.getRecipeCategory();
            var recipeObj = target.getRecipe();
            if (category == null || recipeObj == null) return false;
            @SuppressWarnings({"rawtypes", "unchecked"})
            ViewerJei.Wrapper<?> wrapper = new ViewerJei.Wrapper(category, recipeObj);
            CoreModelNode node = ViewerJeiConverter.convert(wrapper);
            if (node == null) return false;
            Viewer.addNodeToActivePage(node, ClientGuiScreen.getNextNodeCenterPosition());
            String name = node.getName();
            Viewer.announceRecipeAdded(name == null || name.isEmpty() ? category.getTitle().getString() : name, false);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** The layout inside one of JEI's internal layout-with-buttons records. */
    private static IRecipeLayoutDrawable<?> layoutOf(Object lwb) {
        if (lwb == null) return null;
        try {
            if (recipeLayoutMethod == null) recipeLayoutMethod = lwb.getClass().getMethod("recipeLayout");
            return recipeLayoutMethod.invoke(lwb) instanceof IRecipeLayoutDrawable<?> layout ? layout : null;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
