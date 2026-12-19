package com.gtceu.calcboard;

import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiPlayerInventory;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeManager;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.bom.BoM;
import dev.emi.emi.config.SidebarType;
import dev.emi.emi.runtime.EmiFavorite;
import dev.emi.emi.runtime.EmiFavorites;
import dev.emi.emi.runtime.EmiPersistentData;
import dev.emi.emi.screen.EmiScreenManager;
import dev.emi.emi.screen.RecipeScreen;
import dev.emi.emi.screen.WidgetGroup;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Field;
import java.util.*;

/** Created by {@link Viewer} only when EMI is loaded. */
public class ViewerEmiAdapter implements Viewer.Adapter {

    private static final Field CURRENT_PAGE_FIELD = privateField("dev.emi.emi.screen.RecipeScreen", "currentPage");
    private static final Field SEARCH_IS_FOCUSED_FIELD = privateField("dev.emi.emi.screen.widget.EmiSearchWidget", "isFocused");
    private static final Field SEARCH_HIGHLIGHT_FIELD = privateField("dev.emi.emi.screen.widget.EmiSearchWidget", "highlight");

    private static Field privateField(String className, String name) {
        try {
            Field f = Class.forName(className).getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (Throwable ignored) {
            return null;
        }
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

    @Override
    public void runWhenReady(Runnable callback) {
        ViewerEmi.Lifecycle.runWhenEmiReady(callback);
    }

    private static List<EmiRecipe> bakedRecipes() {
        if (!ViewerEmi.Lifecycle.isEmiRecipeBakingComplete()) return List.of();
        EmiRecipeManager rm = EmiApi.getRecipeManager();
        return rm == null || rm.getRecipes() == null ? List.of() : rm.getRecipes();
    }

    @Override
    public CoreModelRecipe.Fingerprint computeFingerprint() {
        try {
            List<EmiRecipe> recipes = bakedRecipes();
            if (recipes.isEmpty()) return CoreModelRecipe.Fingerprint.EMPTY;
            long hash = 1125899906842597L;
            for (EmiRecipe r : recipes) {
                if (r != null && r.getId() != null) hash = hash * 31L + r.getId().hashCode();
            }
            return new CoreModelRecipe.Fingerprint(getViewerId(), recipes.size(), hash);
        } catch (Throwable t) {
            return CoreModelRecipe.Fingerprint.EMPTY;
        }
    }

    @Override
    public List<CoreModelRecipe.Searchable> collectSearchableRecipes() {
        try {
            List<EmiRecipe> recipes = bakedRecipes();
            List<CoreModelRecipe.Searchable> list = new ArrayList<>(recipes.size());
            for (EmiRecipe r : recipes) {
                try {
                    CoreModelRecipe.Searchable sr = ClientSearch.buildIndex(r);
                    if (sr != null) list.add(sr);
                } catch (Throwable ignored) {}
            }
            return list;
        } catch (Throwable t) {
            return Collections.emptyList();
        }
    }

    @Override
    public CoreModelNode convertToNode(Object viewerRecipe) {
        if (viewerRecipe instanceof EmiRecipe er) return ViewerEmiConverter.convert(er);
        if (viewerRecipe instanceof CoreModelNode rn) return rn.copy();
        return null;
    }

    @Override
    public boolean displayRecipes(CoreModelRecipe.Stack ingredient) {
        return display(ingredient, true);
    }

    @Override
    public boolean displayUses(CoreModelRecipe.Stack ingredient) {
        return display(ingredient, false);
    }

    private static boolean display(CoreModelRecipe.Stack ingredient, boolean recipes) {
        if (ingredient == null) return false;
        try {
            EmiStack stack = ViewerEmi.Stacks.toEmiStack(ingredient);
            if (stack.isEmpty()) return false;
            if (recipes) EmiApi.displayRecipes(stack);
            else EmiApi.displayUses(stack);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Recipes favourited in EMI, plus every recipe making a favourited stack. */
    @Override
    public Set<ResourceLocation> getFavoriteRecipeIds() {
        Set<ResourceLocation> ids = new HashSet<>();
        try {
            var rm = EmiApi.getRecipeManager();
            for (var favs : Arrays.asList(EmiFavorites.favorites, EmiFavorites.favoriteSidebar)) {
                if (favs == null) continue;
                for (EmiFavorite fav : favs) {
                    if (fav == null) continue;
                    if (fav.getRecipe() != null && fav.getRecipe().getId() != null) {
                        ids.add(fav.getRecipe().getId());
                    } else if (rm != null) {
                        for (EmiStack stack : fav.getEmiStacks()) {
                            var outRecipes = rm.getRecipesByOutput(stack);
                            if (outRecipes == null) continue;
                            for (var r : outRecipes) {
                                if (r != null && r.getId() != null) ids.add(r.getId());
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        return ids;
    }

    @Override
    public boolean isFavorite(Object viewerRecipe) {
        return viewerRecipe instanceof EmiRecipe er && er.getId() != null && getFavoriteRecipeIds().contains(er.getId());
    }

    @Override
    public void toggleFavorite(Object viewerRecipe) {
        if (!(viewerRecipe instanceof EmiRecipe recipe)) return;
        try {
            var outputs = recipe.getOutputs();
            EmiIngredient stack = !outputs.isEmpty() ? outputs.get(0) : null;
            if (stack == null || EmiFavorites.favorites == null) return;
            EmiFavorite existing = null;
            for (var fav : EmiFavorites.favorites) {
                if (fav.getRecipe() != null && recipe.getId() != null && recipe.getId().equals(fav.getRecipe().getId())) {
                    existing = fav;
                    break;
                }
            }
            if (existing != null) EmiFavorites.removeFavorite(existing);
            else EmiFavorites.addFavorite(stack, recipe);
            ClientSearch.Cache.notifyFavoritesChanged();
        } catch (Throwable ignored) {}
    }

    @Override
    public boolean handleHoveredIngredientClick(Object hoveredIngredient, EditBox searchBox) {
        if (!(hoveredIngredient instanceof EmiIngredient ing) || ing.isEmpty() || ing.getEmiStacks().isEmpty()) return false;
        if (searchBox != null) {
            searchBox.setValue(ing.getEmiStacks().get(0).getName().getString());
            searchBox.setFocused(true);
        }
        return true;
    }

    @Override
    public boolean handleHoveredIngredientLookup(Object hoveredIngredient, boolean isRecipes) {
        if (!(hoveredIngredient instanceof EmiIngredient ing) || ing.isEmpty()) return false;
        if (isRecipes) EmiApi.displayRecipes(ing);
        else EmiApi.displayUses(ing);
        return true;
    }

    @Override
    public int renderRowIcon(GuiGraphics graphics, Font font, Object viewerRecipe, int listX, int rowY, ResourceLocation matchedOutputId, String matchedOutputName) {
        if (viewerRecipe instanceof EmiRecipe r) {
            List<EmiStack> inputs = r.getInputs().stream()
                    .filter(in -> !in.isEmpty() && !in.getEmiStacks().isEmpty())
                    .map(in -> in.getEmiStacks().get(0)).toList();
            return Viewer.renderRowIcon(graphics, font, listX, rowY, inputs, false, r.getOutputs(),
                    s -> (matchedOutputId != null && matchedOutputId.equals(s.getId()))
                            || (matchedOutputName != null && s.getName() != null && matchedOutputName.equalsIgnoreCase(s.getName().getString())),
                    (s, x) -> s.render(graphics, x, rowY + 8, 0));
        }
        if (viewerRecipe instanceof CoreModelNode rn) {
            return Viewer.renderNodeRowIcon(graphics, font, rn, listX, rowY, matchedOutputId, matchedOutputName);
        }
        return 58;
    }

    @Override
    public boolean isBoMGoalRegistrationSupported() {
        return true;
    }

    /** Sets the parts list as EMI's craft goal, resolving each part to its first known recipe. */
    @Override
    @SuppressWarnings("deprecation")
    public void registerBoMGoal(CoreCatalogParts.Summary summary) {
        Minecraft mc = Minecraft.getInstance();
        if (summary == null || mc.player == null) return;
        try {
            BoM.setGoal(ViewerEmi.PartsRecipe.createProjectRootRecipe(summary));
            BoM.craftingMode = true;
            if (BoM.tree != null) {
                var recipeManager = EmiApi.getRecipeManager();
                for (CoreCatalogParts.Summary.BOMItemEntry item : summary.aggregatedItems()) {
                    ItemStack is = item.resolveItemStack();
                    if (is.isEmpty()) continue;
                    EmiStack stack = EmiStack.of(is, 1);
                    EmiRecipe rec = BoM.getRecipe(stack);
                    if (rec == null && recipeManager != null) {
                        List<EmiRecipe> recs = recipeManager.getRecipesByOutput(stack);
                        if (recs != null && !recs.isEmpty()) rec = recs.get(0);
                    }
                    if (rec != null) BoM.tree.addResolution(stack, rec);
                }
                BoM.tree.recalculate();
                EmiPlayerInventory inv = new EmiPlayerInventory(mc.player);
                BoM.tree.calculateProgress(inv);
                EmiFavorites.updateSynthetic(inv);
            }
            EmiPersistentData.save();
            EmiScreenManager.repopulatePanels(SidebarType.FAVORITES);
            mc.player.displayClientMessage(Component.translatable("message.gtcalcboard.bom_registered_emi", summary.totalUniqueItemTypes()), true);
        } catch (Throwable t) {
            if (mc.player != null) {
                mc.player.displayClientMessage(Component.literal("§c[GTCalcBoard] Failed to register EMI BoM: " + t.getMessage()), false);
            }
        }
    }

    @Override
    public boolean isSearchFieldFocused() {
        try {
            if (EmiApi.isSearchFocused()) return true;
        } catch (Throwable ignored) {}
        try {
            var search = EmiScreenManager.search;
            return search != null && (search.isFocused() || search.canConsumeInput()
                    || (SEARCH_IS_FOCUSED_FIELD != null && Boolean.TRUE.equals(SEARCH_IS_FOCUSED_FIELD.get(search)))
                    || (SEARCH_HIGHLIGHT_FIELD != null && Boolean.TRUE.equals(SEARCH_HIGHLIGHT_FIELD.get(search))));
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Shift+A: the recipe under the mouse in EMI's panels, else the first recipe for the hovered stack, else the hovered (or first) recipe on EMI's recipe screen. */
    @Override
    public boolean tryAddHoveredRecipeToBoard(Screen screen, double mouseX, double mouseY) {
        int mX = (int) Math.round(mouseX);
        int mY = (int) Math.round(mouseY);
        try {
            var interaction = EmiScreenManager.getHoveredStack(mX, mY, true);
            if (interaction != null) {
                EmiRecipe r = interaction.getRecipeContext() != null ? interaction.getRecipeContext() : firstRecipeMaking(interaction.getStack());
                if (r != null) {
                    ViewerEmi.addRecipeToBoard(r);
                    return true;
                }
            }
        } catch (Throwable ignored) {}
        try {
            if (screen instanceof RecipeScreen recipeScreen && CURRENT_PAGE_FIELD != null
                    && CURRENT_PAGE_FIELD.get(recipeScreen) instanceof List<?> page) {
                EmiRecipe first = null;
                for (Object o : page) {
                    if (!(o instanceof WidgetGroup wg) || wg.recipe == null) continue;
                    if (mX >= wg.x() && mX <= wg.x() + wg.getWidth() && mY >= wg.y() && mY <= wg.y() + wg.getHeight()) {
                        first = wg.recipe;
                        break;
                    }
                    if (first == null) first = wg.recipe;
                }
                if (first != null) {
                    ViewerEmi.addRecipeToBoard(first);
                    return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static EmiRecipe firstRecipeMaking(EmiIngredient ing) {
        if (ing == null || ing.isEmpty() || ing.getEmiStacks().isEmpty()) return null;
        var rm = EmiApi.getRecipeManager();
        if (rm == null) return null;
        List<EmiRecipe> recipes = rm.getRecipesByOutput(ing.getEmiStacks().get(0));
        return recipes != null && !recipes.isEmpty() ? recipes.get(0) : null;
    }
}
