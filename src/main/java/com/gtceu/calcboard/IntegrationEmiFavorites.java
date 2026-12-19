package com.gtceu.calcboard;

import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.recipe.EmiRecipeManager;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.bom.BoM;
import dev.emi.emi.runtime.EmiFavorite;
import dev.emi.emi.runtime.EmiFavorites;
import dev.emi.emi.runtime.EmiReloadManager;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

/**
 * EMI-backed Favorites Dock implementation.
 * Encapsulates all interactions with the EMI runtime and recipe view.
 */
public class IntegrationEmiFavorites implements ClientGuiWidgets.FavoritesDockHandler {

    private final ClientGuiWidgets.FavoritesDock parent;
    private final ClientGui.ScreenContext screen;

    private double scrollY = 0;
    private double maxScrollY = 0;

    private double subScrollY = 0;
    private double subMaxScrollY = 0;
    private EmiFavorite activeFlyoutFavorite = null;
    private List<EmiRecipe> activeFlyoutRecipes = new ArrayList<>();
    private EmiRecipe hoveredFlyoutRecipe = null;

    public static final int EXPANDED_WIDTH = Renderer.EXPANDED_WIDTH;
    public static final int HEADER_HEIGHT = Renderer.HEADER_HEIGHT;
    public static final int ROW_HEIGHT = Renderer.ROW_HEIGHT;
    public static final int SUB_WIDTH = Renderer.SUB_WIDTH;
    public static final int SUB_ROW_HEIGHT = Renderer.SUB_ROW_HEIGHT;
    public static final int SCROLLBAR_TRACK_WIDTH = Renderer.SCROLLBAR_TRACK_WIDTH;
    public static final int SCROLLBAR_HIT_WIDTH = Renderer.SCROLLBAR_HIT_WIDTH;
    public static final int MIN_SCROLLBAR_HEIGHT = Renderer.MIN_SCROLLBAR_HEIGHT;

    private boolean isDraggingScrollBar = false;
    private boolean isDraggingSubScrollBar = false;
    private double scrollDragGrabOffsetY = 0;

    private EmiFavorite draggingFavorite = null;
    private EmiRecipe draggingFlyoutRecipe = null;
    private double dragStartX = 0;
    private double dragStartY = 0;
    private boolean isDragging = false;

    private EmiFavorite hoveredFavorite = null;
    private int hoveredFavRowY = 0;
    private EmiRecipe activePreviewRecipe = null;
    private int activePreviewRowY = 0;

    private static final Map<EmiFavorite, List<EmiRecipe>> FAVORITE_RECIPES_CACHE = new WeakHashMap<>();

    public IntegrationEmiFavorites(ClientGuiWidgets.FavoritesDock parent, ClientGui.ScreenContext screen) {
        this.parent = parent;
        this.screen = screen;
        ClientSearchFilter.Config.getInstance().addChangeListener(this::onFilterConfigChanged);
    }

    private void onFilterConfigChanged() {
        clearCache();
        if (activeFlyoutFavorite != null) {
            activeFlyoutRecipes = findRecipesForFavorite(activeFlyoutFavorite);
            if (activeFlyoutRecipes.isEmpty()) {
                closeFlyout();
            } else {
                int subH = screen.getScreenHeight() - 40;
                int totalH = activeFlyoutRecipes.size() * SUB_ROW_HEIGHT;
                int listH = subH - HEADER_HEIGHT - 4;
                subMaxScrollY = Math.max(0, totalH - listH);
                subScrollY = Math.max(0, Math.min(subMaxScrollY, subScrollY));
            }
        }
    }

    ClientGuiWidgets.FavoritesDock getParent() { return parent; }
    public ClientGui.ScreenContext getScreen() { return screen; }
    int getDockX() { return ClientGuiWidgets.ActivityBar.BAR_WIDTH; }
    int getDockY() { return screen.getFavoritesDockY(); }

    double getScrollY() { return scrollY; }
    void setScrollY(double scrollY) { this.scrollY = scrollY; }
    double getMaxScrollY() { return maxScrollY; }
    void setMaxScrollY(double maxScrollY) { this.maxScrollY = maxScrollY; }

    double getSubScrollY() { return subScrollY; }
    void setSubScrollY(double subScrollY) { this.subScrollY = subScrollY; }
    double getSubMaxScrollY() { return subMaxScrollY; }
    void setSubMaxScrollY(double subMaxScrollY) { this.subMaxScrollY = subMaxScrollY; }

    EmiFavorite getActiveFlyoutFavorite() { return activeFlyoutFavorite; }
    void setActiveFlyoutFavorite(EmiFavorite activeFlyoutFavorite) { this.activeFlyoutFavorite = activeFlyoutFavorite; }
    List<EmiRecipe> getActiveFlyoutRecipes() { return activeFlyoutRecipes; }
    void setActiveFlyoutRecipes(List<EmiRecipe> activeFlyoutRecipes) { this.activeFlyoutRecipes = activeFlyoutRecipes; }

    EmiFavorite getHoveredFavorite() { return hoveredFavorite; }
    void setHoveredFavorite(EmiFavorite hoveredFavorite) { this.hoveredFavorite = hoveredFavorite; }
    int getHoveredFavRowY() { return hoveredFavRowY; }
    void setHoveredFavRowY(int hoveredFavRowY) { this.hoveredFavRowY = hoveredFavRowY; }

    EmiRecipe getActivePreviewRecipe() { return activePreviewRecipe; }
    void setActivePreviewRecipe(EmiRecipe activePreviewRecipe) { this.activePreviewRecipe = activePreviewRecipe; }
    int getActivePreviewRowY() { return activePreviewRowY; }
    void setActivePreviewRowY(int activePreviewRowY) { this.activePreviewRowY = activePreviewRowY; }

    void setHoveredFlyoutRecipe(EmiRecipe hoveredFlyoutRecipe) { this.hoveredFlyoutRecipe = hoveredFlyoutRecipe; }

    boolean isDraggingScrollBar() { return isDraggingScrollBar; }
    boolean isDraggingSubScrollBar() { return isDraggingSubScrollBar; }
    boolean isDragging() { return isDragging; }
    EmiFavorite getDraggingFavorite() { return draggingFavorite; }
    EmiRecipe getDraggingFlyoutRecipe() { return draggingFlyoutRecipe; }

    @Override
    public void closeFlyout() {
        activeFlyoutFavorite = null;
        activeFlyoutRecipes = Collections.emptyList();
        subScrollY = 0;
        isDraggingSubScrollBar = false;
        activePreviewRecipe = null;
        hoveredFavorite = null;
    }

    @Override
    public void resetScrollBarDrag() {
        isDraggingScrollBar = false;
        isDraggingSubScrollBar = false;
    }

    @Override
    public boolean isEmiLoading() {
        try {
            if (!EmiReloadManager.isLoaded()) {
                return true;
            }
            var rm = EmiApi.getRecipeManager();
            if (rm == null || rm.getRecipes().isEmpty()) {
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static void clearCache() {
        FAVORITE_RECIPES_CACHE.clear();
    }

    private static boolean isCategoryExcluded(EmiRecipeCategory category) {
        if (category == null || category.getId() == null) return false;
        ClientSearchFilter.Config config = ClientSearchFilter.Config.getInstance();
        return config.isCategoryExcluded(category.getId().toString())
                || config.isCategoryExcluded(category.getId().getPath());
    }

    private static boolean isRecipeExcluded(EmiRecipe recipe) {
        if (recipe == null) return false;
        return isCategoryExcluded(recipe.getCategory());
    }

    private static boolean isFavoriteRecipeExcluded(EmiFavorite fav) {
        if (fav == null) return false;
        return isRecipeExcluded(fav.getRecipe());
    }

    List<EmiFavorite> getFavorites() {
        List<EmiFavorite> raw = getRawFavorites();
        if (raw.isEmpty()) return List.of();

        List<EmiFavorite> filtered = new ArrayList<>(raw.size());
        for (EmiFavorite fav : raw) {
            if (!isFavoriteRecipeExcluded(fav)) {
                filtered.add(fav);
            }
        }
        return filtered;
    }

    private List<EmiFavorite> getRawFavorites() {
        try {
            if (EmiFavorites.favoriteSidebar != null && !EmiFavorites.favoriteSidebar.isEmpty()) {
                return EmiFavorites.favoriteSidebar;
            }
            if (EmiFavorites.favorites != null) {
                return EmiFavorites.favorites;
            }
        } catch (Throwable ignored) {}
        return List.of();
    }

    List<EmiRecipe> findRecipesForFavorite(EmiFavorite fav) {
        if (fav == null) return List.of();
        List<EmiRecipe> cached = FAVORITE_RECIPES_CACHE.get(fav);
        if (cached != null) return cached;

        if (fav.getRecipe() != null) {
            return cacheSingleFavoriteRecipe(fav);
        }

        List<EmiRecipe> list = new ArrayList<>();
        if (!fav.getEmiStacks().isEmpty()) {
            collectStackRecipes(fav, list);
        }

        List<EmiRecipe> unmodifiable = Collections.unmodifiableList(list);
        FAVORITE_RECIPES_CACHE.put(fav, unmodifiable);
        return unmodifiable;
    }

    private List<EmiRecipe> cacheSingleFavoriteRecipe(EmiFavorite fav) {
        if (isRecipeExcluded(fav.getRecipe())) {
            FAVORITE_RECIPES_CACHE.put(fav, List.of());
            return List.of();
        }
        List<EmiRecipe> list = List.of(fav.getRecipe());
        FAVORITE_RECIPES_CACHE.put(fav, list);
        return list;
    }

    private void collectStackRecipes(EmiFavorite fav, List<EmiRecipe> list) {
        var rm = EmiApi.getRecipeManager();
        if (rm == null) return;

        EmiRecipe defaultRecipe = findDefaultRecipe(fav);
        for (var stack : fav.getEmiStacks()) {
            collectOutputRecipes(rm, stack, list);
            collectWorkstationRecipes(rm, stack, list);
        }

        if (defaultRecipe != null && list.contains(defaultRecipe)) {
            list.remove(defaultRecipe);
            list.add(0, defaultRecipe);
        }
    }

    private EmiRecipe findDefaultRecipe(EmiFavorite fav) {
        try {
            for (var stack : fav.getEmiStacks()) {
                EmiRecipe def = BoM.getRecipe(stack);
                if (def != null && !isRecipeExcluded(def)) {
                    return def;
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private void collectOutputRecipes(EmiRecipeManager rm, EmiStack stack, List<EmiRecipe> list) {
        var outRecipes = rm.getRecipesByOutput(stack);
        if (outRecipes == null || outRecipes.isEmpty()) return;
        for (var r : outRecipes) {
            if (r != null && !list.contains(r) && !isRecipeExcluded(r)) {
                list.add(r);
            }
        }
    }

    private void collectWorkstationRecipes(EmiRecipeManager rm, EmiStack stack, List<EmiRecipe> list) {
        try {
            for (EmiRecipeCategory cat : rm.getCategories()) {
                if (isCategoryExcluded(cat)) continue;
                if (isMatchingWorkstationCategory(rm, cat, stack)) {
                    collectMatchingCategoryRecipes(rm, cat, stack, list);
                }
            }
        } catch (Throwable ignored) {}
    }

    private boolean isMatchingWorkstationCategory(EmiRecipeManager rm, EmiRecipeCategory cat, EmiStack stack) {
        var workstations = rm.getWorkstations(cat);
        if (workstations == null) return false;
        for (EmiIngredient wsIng : workstations) {
            if (containsMatchingIngredient(wsIng, stack)) {
                return true;
            }
        }
        return false;
    }

    private boolean containsMatchingIngredient(EmiIngredient wsIng, EmiStack stack) {
        if (wsIng == null || wsIng.getEmiStacks() == null) return false;
        for (EmiStack wsStack : wsIng.getEmiStacks()) {
            if (wsStack != null && wsStack.isEqual(stack)) {
                return true;
            }
        }
        return false;
    }

    private void collectMatchingCategoryRecipes(EmiRecipeManager rm, EmiRecipeCategory cat,
                                                EmiStack stack, List<EmiRecipe> list) {
        List<EmiRecipe> catRecipes = rm.getRecipes(cat);
        if (catRecipes == null) return;
        for (EmiRecipe cr : catRecipes) {
            if (cr != null && !list.contains(cr) && !isRecipeExcluded(cr)) {
                list.add(cr);
            }
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        Renderer.render(this, graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        Renderer.renderTooltips(this, graphics, font, mouseX, mouseY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!parent.isExpanded()) return false;
        EmiRecipe activeEmi = (activePreviewRecipe != null) ? activePreviewRecipe : (hoveredFavorite != null && hoveredFavorite.getRecipe() != null ? hoveredFavorite.getRecipe() : null);
        if (activeEmi == null) return false;

        int screenW = screen.getScreenWidth();
        int screenH = screen.getScreenHeight();
        double mouseX = screen.getLastMouseX();
        double mouseY = screen.getLastMouseY();

        int subX = getDockX() + EXPANDED_WIDTH + 3;
        int previewAnchorX = (activeFlyoutFavorite != null) ? (subX + SUB_WIDTH + 6) : (getDockX() + EXPANDED_WIDTH + 6);
        int activeEmiRowY = (activePreviewRecipe != null) ? activePreviewRowY : hoveredFavRowY;

        int[] bounds = ClientSearchPreview.calculateEmiPreviewBounds(activeEmi, previewAnchorX, activeEmiRowY, screenW, screenH);
        if (bounds != null && mouseX >= bounds[0] && mouseX <= bounds[0] + bounds[2] && mouseY >= bounds[1] && mouseY <= bounds[1] + bounds[3]) {
            var ing = ClientSearchPreview.getEmiHoveredIngredient(activeEmi, previewAnchorX, activeEmiRowY, (int) mouseX, (int) mouseY, screenW, screenH);
            if (ing instanceof EmiIngredient emiIng) {
                if (keyCode == GLFW.GLFW_KEY_R) {
                    EmiApi.displayRecipes(emiIng);
                    return true;
                } else if (keyCode == GLFW.GLFW_KEY_U) {
                    EmiApi.displayUses(emiIng);
                    return true;
                }
            }
            if (keyCode == GLFW.GLFW_KEY_SPACE || keyCode == GLFW.GLFW_KEY_ENTER) {
                double[] pos = screen.getScreenCenterCanvasPosition();
                IntegrationEmi.FavoritesSpawner.spawnRecipeNode(screen, activeEmi, pos[0], pos[1]);
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!parent.isExpanded()) {
            return false;
        }

        int dockY = getDockY();
        int maxH = Math.min(240, screen.getScreenHeight() - dockY - 60);

        if (button == 0 && mouseX >= getDockX() && mouseX <= getDockX() + EXPANDED_WIDTH && mouseY >= dockY && mouseY <= dockY + HEADER_HEIGHT) {
            parent.toggle();
            Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F)
            );
            return true;
        }

        if (handleActivePreviewClick(mouseX, mouseY, button)) {
            return true;
        }

        if (activeFlyoutFavorite != null && !activeFlyoutRecipes.isEmpty()) {
            if (handleFlyoutPanelClick(mouseX, mouseY, button, dockY, maxH)) {
                return true;
            }
        }

        int listY = dockY + HEADER_HEIGHT + 2;
        int listH = maxH - HEADER_HEIGHT - 4;
        List<EmiFavorite> favorites = getFavorites();
        int totalH = favorites.size() * ROW_HEIGHT;

        if (button == 0 && handleMainScrollBarClick(mouseX, mouseY, listY, listH, totalH)) {
            return true;
        }

        return handleFavoritesListClick(mouseX, mouseY, button, listY, listH, favorites);
    }

    private boolean handleActivePreviewClick(double mouseX, double mouseY, int button) {
        EmiRecipe activeEmi = (activePreviewRecipe != null) ? activePreviewRecipe : (hoveredFavorite != null && hoveredFavorite.getRecipe() != null ? hoveredFavorite.getRecipe() : null);
        if (activeEmi == null) return false;

        int activeEmiRowY = (activePreviewRecipe != null) ? activePreviewRowY : hoveredFavRowY;
        int subX = getDockX() + EXPANDED_WIDTH + 3;
        int previewAnchorX = (activeFlyoutFavorite != null) ? (subX + SUB_WIDTH + 6) : (getDockX() + EXPANDED_WIDTH + 6);
        int screenW = screen.getScreenWidth();
        int screenH = screen.getScreenHeight();

        int[] bounds = ClientSearchPreview.calculateEmiPreviewBounds(activeEmi, previewAnchorX, activeEmiRowY, screenW, screenH);
        if (bounds == null || mouseX < bounds[0] || mouseX > bounds[0] + bounds[2] || mouseY < bounds[1] || mouseY > bounds[1] + bounds[3]) {
            return false;
        }

        var ing = ClientSearchPreview.getEmiHoveredIngredient(activeEmi, previewAnchorX, activeEmiRowY, (int) mouseX, (int) mouseY, screenW, screenH);
        if (ing instanceof EmiIngredient emiIng) {
            if (button == 0) {
                EmiApi.displayRecipes(emiIng);
                return true;
            }
            if (button == 1) {
                EmiApi.displayUses(emiIng);
                return true;
            }
        }

        if (button == 0) {
            double[] pos = screen.getScreenCenterCanvasPosition();
            IntegrationEmi.FavoritesSpawner.spawnRecipeNode(screen, activeEmi, pos[0], pos[1]);
            return true;
        }
        return true;
    }

    private boolean handleFlyoutPanelClick(double mouseX, double mouseY, int button, int dockY, int maxH) {
        int subX = getDockX() + EXPANDED_WIDTH + 3;
        if (mouseX < subX || mouseX > subX + SUB_WIDTH || mouseY < dockY || mouseY > dockY + maxH) {
            return false;
        }

        int listY = dockY + HEADER_HEIGHT + 2;
        int listH = maxH - HEADER_HEIGHT - 4;
        int totalH = activeFlyoutRecipes.size() * SUB_ROW_HEIGHT;

        if (button == 0 && handleSubScrollBarClick(mouseX, mouseY, subX, listY, listH, totalH)) {
            return true;
        }

        for (int i = 0; i < activeFlyoutRecipes.size(); i++) {
            EmiRecipe recipe = activeFlyoutRecipes.get(i);
            int rowY = (int) (listY + (i * SUB_ROW_HEIGHT) - subScrollY);
            if (rowY + SUB_ROW_HEIGHT < listY || rowY > listY + listH) continue;

            if (mouseX >= subX + 2 && mouseX <= subX + SUB_WIDTH - 2 && mouseY >= rowY && mouseY <= rowY + SUB_ROW_HEIGHT) {
                int addBtnX = subX + SUB_WIDTH - 24;
                int addBtnY = rowY + 6;
                boolean addHover = mouseX >= addBtnX && mouseX <= addBtnX + 18 && mouseY >= addBtnY && mouseY <= addBtnY + 16;

                if (button == 0 && addHover) {
                    double[] pos = screen.getScreenCenterCanvasPosition();
                    IntegrationEmi.FavoritesSpawner.spawnRecipeNode(screen, recipe, pos[0], pos[1]);
                    return true;
                }

                if (button == 0) {
                    draggingFlyoutRecipe = recipe;
                    dragStartX = mouseX;
                    dragStartY = mouseY;
                    isDragging = false;
                    return true;
                }
            }
        }
        return true;
    }

    private boolean handleFavoritesListClick(double mouseX, double mouseY, int button, int listY, int listH, List<EmiFavorite> favorites) {
        for (int i = 0; i < favorites.size(); i++) {
            EmiFavorite fav = favorites.get(i);
            int rowY = (int) (listY + (i * ROW_HEIGHT) - scrollY);
            if (rowY + ROW_HEIGHT < listY || rowY > listY + listH) continue;

            if (mouseX >= getDockX() + 2 && mouseX <= getDockX() + EXPANDED_WIDTH - 2 && mouseY >= rowY && mouseY <= rowY + ROW_HEIGHT) {
                int removeBtnX = getDockX() + EXPANDED_WIDTH - 17;
                boolean removeHover = mouseX >= removeBtnX && mouseX <= removeBtnX + 10 && mouseY >= rowY + 5 && mouseY <= rowY + 17;

                if (button == 0 && removeHover) {
                    EmiFavorites.removeFavorite(fav);
                    clearCache();
                    closeFlyout();
                    Minecraft.getInstance().getSoundManager().play(
                        SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 0.8F)
                    );
                    return true;
                }

                if (button == 0) {
                    draggingFavorite = fav;
                    dragStartX = mouseX;
                    dragStartY = mouseY;
                    isDragging = false;
                    return true;
                }
            }
        }
        return false;
    }

    private boolean handleMainScrollBarClick(double mouseX, double mouseY, int listY, int listH, int totalH) {
        if (maxScrollY <= 0) return false;
        int barX = getDockX() + EXPANDED_WIDTH - SCROLLBAR_HIT_WIDTH;
        if (mouseX < barX || mouseX > getDockX() + EXPANDED_WIDTH || mouseY < listY || mouseY > listY + listH) {
            return false;
        }

        int scrollBarH = Math.max(MIN_SCROLLBAR_HEIGHT, (int) ((float) listH / totalH * listH));
        int scrollBarY = (int) (listY + (scrollY / maxScrollY) * (listH - scrollBarH));

        if (mouseY >= scrollBarY && mouseY <= scrollBarY + scrollBarH) {
            isDraggingScrollBar = true;
            scrollDragGrabOffsetY = mouseY - scrollBarY;
        } else {
            double relativeY = mouseY - listY - scrollBarH / 2.0;
            double ratio = relativeY / Math.max(1.0, listH - scrollBarH);
            scrollY = Math.max(0, Math.min(maxScrollY, ratio * maxScrollY));
            isDraggingScrollBar = true;
            scrollDragGrabOffsetY = scrollBarH / 2.0;
        }
        return true;
    }

    private boolean handleSubScrollBarClick(double mouseX, double mouseY, int subX, int listY, int listH, int totalH) {
        if (subMaxScrollY <= 0) return false;
        int subBarX = subX + SUB_WIDTH - SCROLLBAR_HIT_WIDTH;
        if (mouseX < subBarX || mouseX > subX + SUB_WIDTH || mouseY < listY || mouseY > listY + listH) {
            return false;
        }

        int scrollBarH = Math.max(MIN_SCROLLBAR_HEIGHT, (int) ((float) listH / totalH * listH));
        int scrollBarY = (int) (listY + (subScrollY / subMaxScrollY) * (listH - scrollBarH));

        if (mouseY >= scrollBarY && mouseY <= scrollBarY + scrollBarH) {
            isDraggingSubScrollBar = true;
            scrollDragGrabOffsetY = mouseY - scrollBarY;
        } else {
            double relativeY = mouseY - listY - scrollBarH / 2.0;
            double ratio = relativeY / Math.max(1.0, listH - scrollBarH);
            subScrollY = Math.max(0, Math.min(subMaxScrollY, ratio * subMaxScrollY));
            isDraggingSubScrollBar = true;
            scrollDragGrabOffsetY = scrollBarH / 2.0;
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button != 0) return false;

        if (isDraggingScrollBar) {
            updateMainScrollBarDrag(mouseY);
            return true;
        }

        if (isDraggingSubScrollBar) {
            updateSubScrollBarDrag(mouseY);
            return true;
        }

        if (draggingFavorite != null || draggingFlyoutRecipe != null) {
            if (!isDragging && Math.hypot(mouseX - dragStartX, mouseY - dragStartY) > 5) {
                isDragging = true;
            }
            return true;
        }
        return false;
    }

    private void updateMainScrollBarDrag(double mouseY) {
        if (maxScrollY <= 0) return;
        int dockY = getDockY();
        int maxH = Math.min(240, screen.getScreenHeight() - dockY - 60);
        int listY = dockY + HEADER_HEIGHT + 2;
        int listH = maxH - HEADER_HEIGHT - 4;
        int totalH = getFavorites().size() * ROW_HEIGHT;
        int scrollBarH = Math.max(MIN_SCROLLBAR_HEIGHT, (int) ((float) listH / totalH * listH));
        double relativeY = mouseY - listY - scrollDragGrabOffsetY;
        double ratio = relativeY / Math.max(1.0, listH - scrollBarH);
        scrollY = Math.max(0, Math.min(maxScrollY, ratio * maxScrollY));
    }

    private void updateSubScrollBarDrag(double mouseY) {
        if (subMaxScrollY <= 0 || activeFlyoutFavorite == null) return;
        int dockY = getDockY();
        int maxH = Math.min(240, screen.getScreenHeight() - dockY - 60);
        int listY = dockY + HEADER_HEIGHT + 2;
        int listH = maxH - HEADER_HEIGHT - 4;
        int totalH = activeFlyoutRecipes.size() * SUB_ROW_HEIGHT;
        int scrollBarH = Math.max(MIN_SCROLLBAR_HEIGHT, (int) ((float) listH / totalH * listH));
        double relativeY = mouseY - listY - scrollDragGrabOffsetY;
        double ratio = relativeY / Math.max(1.0, listH - scrollBarH);
        subScrollY = Math.max(0, Math.min(subMaxScrollY, ratio * subMaxScrollY));
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && (isDraggingScrollBar || isDraggingSubScrollBar)) {
            isDraggingScrollBar = false;
            isDraggingSubScrollBar = false;
            return true;
        }

        if (draggingFlyoutRecipe != null) {
            if (isDragging) {
                double canvasX = screen.toCanvasX(mouseX);
                double canvasY = screen.toCanvasY(mouseY);
                IntegrationEmi.FavoritesSpawner.spawnRecipeNode(screen, draggingFlyoutRecipe, canvasX, canvasY);
            } else {
                double[] pos = screen.getScreenCenterCanvasPosition();
                IntegrationEmi.FavoritesSpawner.spawnRecipeNode(screen, draggingFlyoutRecipe, pos[0], pos[1]);
            }
            draggingFlyoutRecipe = null;
            draggingFavorite = null;
            isDragging = false;
            return true;
        }

        if (draggingFavorite != null) {
            if (isDragging) {
                double canvasX = screen.toCanvasX(mouseX);
                double canvasY = screen.toCanvasY(mouseY);
                IntegrationEmi.FavoritesSpawner.spawnFavoriteNode(screen, draggingFavorite, canvasX, canvasY);
            } else {
                if (draggingFavorite.getRecipe() != null) {
                    double[] pos = screen.getScreenCenterCanvasPosition();
                    IntegrationEmi.FavoritesSpawner.spawnFavoriteNode(screen, draggingFavorite, pos[0], pos[1]);
                } else {
                    activeFlyoutFavorite = draggingFavorite;
                    activeFlyoutRecipes = findRecipesForFavorite(draggingFavorite);
                    subScrollY = 0;
                }
            }
            draggingFavorite = null;
            isDragging = false;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!parent.isExpanded()) return false;
        int dockY = getDockY();
        int maxH = Math.min(240, screen.getScreenHeight() - dockY - 60);

        int subX = getDockX() + EXPANDED_WIDTH + 3;
        if (activeFlyoutFavorite != null && !activeFlyoutRecipes.isEmpty()) {
            if (mouseX >= subX && mouseX <= subX + SUB_WIDTH && mouseY >= dockY && mouseY <= dockY + maxH) {
                if (subMaxScrollY > 0) {
                    subScrollY = Math.max(0, Math.min(subMaxScrollY, subScrollY - delta * SUB_ROW_HEIGHT));
                    return true;
                }
            }
        }

        if (mouseX >= getDockX() && mouseX <= getDockX() + EXPANDED_WIDTH && mouseY >= dockY && mouseY <= dockY + maxH) {
            if (maxScrollY > 0) {
                scrollY = Math.max(0, Math.min(maxScrollY, scrollY - delta * ROW_HEIGHT));
                return true;
            }
        }
        return false;
    }

    public static final class Renderer {

        public static final int EXPANDED_WIDTH = 145;
        public static final int HEADER_HEIGHT = 18;
        public static final int ROW_HEIGHT = 22;
        public static final int SUB_WIDTH = 185;
        public static final int SUB_ROW_HEIGHT = 28;
        public static final int SCROLLBAR_TRACK_WIDTH = 3;
        public static final int SCROLLBAR_HIT_WIDTH = 6;
        public static final int MIN_SCROLLBAR_HEIGHT = 12;

        private Renderer() {}

        public static void render(IntegrationEmiFavorites dock, GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            Font font = Minecraft.getInstance().font;
            boolean loading = dock.isEmiLoading();
            List<EmiFavorite> favorites = dock.getFavorites();
            int count = favorites.size();
            dock.setHoveredFavorite(null);

            ClientGui.ScreenContext screen = dock.getScreen();
            boolean drawerBlocking = (screen.getPageBrowserDrawer() != null && screen.getPageBrowserDrawer().isOpen());
            if (screen.isAnyModalOpen() || drawerBlocking || (dock.getActiveFlyoutFavorite() != null && !favorites.contains(dock.getActiveFlyoutFavorite()))) {
                dock.closeFlyout();
            }

            if (!dock.getParent().isExpanded()) {
                return;
            }

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 10);

            int dockX = dock.getDockX();
            int dockY = dock.getDockY();
            String countDisplay = loading ? Component.translatable("gui.gtcalcboard.favorites_dock.loading").getString() : String.valueOf(count);

            int maxH = Math.min(240, screen.getScreenHeight() - dockY - 60);
            int contentH = maxH - HEADER_HEIGHT;

            int bg = 0xF00F172A;
            int border = loading ? 0xFFF59E0B : 0xFF38BDF8;

            graphics.fill(dockX, dockY, dockX + EXPANDED_WIDTH, dockY + maxH, bg);
            graphics.renderOutline(dockX, dockY, EXPANDED_WIDTH, maxH, border);

            boolean headerHover = !drawerBlocking && mouseX >= dockX && mouseX <= dockX + EXPANDED_WIDTH && mouseY >= dockY && mouseY <= dockY + HEADER_HEIGHT;
            graphics.fill(dockX + 1, dockY + 1, dockX + EXPANDED_WIDTH - 1, dockY + HEADER_HEIGHT, headerHover ? 0xFF1E293B : 0xFF172033);
            graphics.fill(dockX + 1, dockY + HEADER_HEIGHT, dockX + EXPANDED_WIDTH - 1, dockY + HEADER_HEIGHT + 1, 0xFF334155);

            String title = "⭐ " + Component.translatable("gui.gtcalcboard.favorites").getString() + " (" + countDisplay + ")";
            graphics.drawString(font, font.plainSubstrByWidth(title, EXPANDED_WIDTH - 24), dockX + 6, dockY + 5, loading ? 0xFFFDE047 : 0xFFFFD700, false);
            graphics.drawString(font, "◀", dockX + EXPANDED_WIDTH - 14, dockY + 5, headerHover ? 0xFFFF5555 : 0xFF94A3B8, false);

            int listY = dockY + HEADER_HEIGHT + 2;
            int listH = contentH - 4;

            int subX = dockX + EXPANDED_WIDTH + 3;
            int screenW = screen.getScreenWidth();
            int screenH = screen.getScreenHeight();

            EmiRecipe activeEmiRecipe = (dock.getActivePreviewRecipe() != null) ? dock.getActivePreviewRecipe() : (dock.getHoveredFavorite() != null && dock.getHoveredFavorite().getRecipe() != null ? dock.getHoveredFavorite().getRecipe() : null);
            int activeEmiRowY = (dock.getActivePreviewRecipe() != null) ? dock.getActivePreviewRowY() : dock.getHoveredFavRowY();
            int previewAnchorX = (dock.getActiveFlyoutFavorite() != null) ? (subX + SUB_WIDTH + 6) : (dockX + EXPANDED_WIDTH + 6);

            int[] previewBounds = (activeEmiRecipe != null) ? ClientSearchPreview.calculateEmiPreviewBounds(activeEmiRecipe, previewAnchorX, activeEmiRowY, screenW, screenH) : null;

            boolean mouseInPreview = !drawerBlocking && previewBounds != null && mouseX >= previewBounds[0] && mouseX <= previewBounds[0] + previewBounds[2] && mouseY >= previewBounds[1] && mouseY <= previewBounds[1] + previewBounds[3];
            int totalDockRight = (dock.getActiveFlyoutFavorite() != null) ? (subX + SUB_WIDTH) : (dockX + EXPANDED_WIDTH);
            boolean mouseInDockArea = !drawerBlocking && mouseX >= dockX && mouseX <= totalDockRight && mouseY >= dockY && mouseY <= dockY + maxH;

            boolean mouseInBridge = false;
            if (dock.getActiveFlyoutFavorite() != null && previewBounds != null) {
                int bridgeLeft = subX + SUB_WIDTH;
                int bridgeRight = previewBounds[0];
                int bridgeTop = Math.min(dockY, previewBounds[1]);
                int bridgeBottom = Math.max(dockY + maxH, previewBounds[1] + previewBounds[3]);
                mouseInBridge = mouseX >= bridgeLeft && mouseX <= bridgeRight && mouseY >= bridgeTop && mouseY <= bridgeBottom;
            }

            if (!dock.isDraggingScrollBar() && !dock.isDraggingSubScrollBar() && !dock.isDragging() && !mouseInDockArea && !mouseInPreview && !mouseInBridge) {
                dock.closeFlyout();
            }

            if (favorites.isEmpty()) {
                renderEmptyDock(dock, graphics, font, loading, listY);
            } else {
                renderFavoritesList(dock, graphics, font, favorites, listY, listH, drawerBlocking, mouseInPreview, mouseX, mouseY);
            }

            if (dock.getActiveFlyoutFavorite() != null && !dock.getActiveFlyoutRecipes().isEmpty()) {
                renderSubFlyoutPanel(dock, graphics, font, subX, dockY, SUB_WIDTH, maxH, mouseX, mouseY);
            }

            if (dock.isDragging() && (dock.getDraggingFavorite() != null || dock.getDraggingFlyoutRecipe() != null)) {
                renderDraggingIcon(dock, graphics, mouseX, mouseY);
            }

            graphics.pose().popPose();
        }

        private static void renderEmptyDock(IntegrationEmiFavorites dock, GuiGraphics graphics, Font font, boolean loading, int listY) {
            int dockX = dock.getDockX();
            if (loading) {
                Component syncComp = Component.translatable("gui.gtcalcboard.favorites_dock.syncing");
                List<FormattedCharSequence> lines = font.split(syncComp, EXPANDED_WIDTH - 16);
                int sy = listY + 20;
                for (FormattedCharSequence line : lines) {
                    int lw = font.width(line);
                    graphics.drawString(font, line, dockX + (EXPANDED_WIDTH - lw) / 2, sy, 0xFFFDE047, false);
                    sy += 11;
                }
            } else {
                graphics.drawCenteredString(font, "§7" + Component.translatable("gui.gtcalcboard.favorites_dock.empty").getString(), dockX + EXPANDED_WIDTH / 2, listY + 16, 0xFF94A3B8);

                Component hintComp = Component.translatable("gui.gtcalcboard.favorites_dock.empty_hint");
                List<FormattedCharSequence> lines = font.split(hintComp, EXPANDED_WIDTH - 16);
                int hy = listY + 30;
                for (FormattedCharSequence line : lines) {
                    int lw = font.width(line);
                    graphics.drawString(font, line, dockX + (EXPANDED_WIDTH - lw) / 2, hy, 0xFF64748B, false);
                    hy += 11;
                }
            }
        }

        private static void renderFavoritesList(IntegrationEmiFavorites dock, GuiGraphics graphics, Font font, List<EmiFavorite> favorites,
                                               int listY, int listH, boolean drawerBlocking, boolean mouseInPreview,
                                               int mouseX, int mouseY) {
            int dockX = dock.getDockX();
            int totalH = favorites.size() * ROW_HEIGHT;
            dock.setMaxScrollY(Math.max(0, totalH - listH));
            dock.setScrollY(Math.max(0, Math.min(dock.getMaxScrollY(), dock.getScrollY())));

            ClientGui.Scissor.enableScissor(graphics, dockX, listY, dockX + EXPANDED_WIDTH, listY + listH);

            for (int i = 0; i < favorites.size(); i++) {
                EmiFavorite fav = favorites.get(i);
                int rowY = (int) (listY + (i * ROW_HEIGHT) - dock.getScrollY());

                if (rowY + ROW_HEIGHT < listY || rowY > listY + listH) continue;

                boolean isFlyoutActive = (dock.getActiveFlyoutFavorite() == fav);
                boolean mouseOverScrollBar = dock.getMaxScrollY() > 0 && mouseX >= dockX + EXPANDED_WIDTH - SCROLLBAR_HIT_WIDTH;
                boolean rowHover = !drawerBlocking && !dock.isDraggingScrollBar() && !dock.isDraggingSubScrollBar() && !mouseOverScrollBar
                        && mouseX >= dockX + 2 && mouseX <= dockX + EXPANDED_WIDTH - 2 && mouseY >= rowY && mouseY <= rowY + ROW_HEIGHT;

                if (rowHover) {
                    dock.setHoveredFavorite(fav);
                    dock.setHoveredFavRowY(rowY);
                    if (dock.getActiveFlyoutFavorite() != fav && !mouseInPreview) {
                        dock.setActiveFlyoutFavorite(fav);
                        dock.setActiveFlyoutRecipes(dock.findRecipesForFavorite(fav));
                        dock.setSubScrollY(0);
                    }
                }

                int rowBg = (isFlyoutActive || rowHover) ? 0xFF1E293B : (i % 2 == 0 ? 0x880F172A : 0x440F172A);
                graphics.fill(dockX + 2, rowY, dockX + EXPANDED_WIDTH - 2, rowY + ROW_HEIGHT - 1, rowBg);

                if (isFlyoutActive) {
                    graphics.renderOutline(dockX + 2, rowY, EXPANDED_WIDTH - 4, ROW_HEIGHT - 1, 0xFF38BDF8);
                } else if (rowHover) {
                    graphics.renderOutline(dockX + 2, rowY, EXPANDED_WIDTH - 4, ROW_HEIGHT - 1, 0xFFFFD700);
                }

                renderFavoriteIcon(graphics, fav, dockX + 4, rowY + 3);

                String name = IntegrationEmi.FavoritesSpawner.extractFavoriteName(fav);
                int textColor = isFlyoutActive ? 0xFF38BDF8 : (rowHover ? 0xFFFFD700 : 0xFFE2E8F0);
                graphics.drawString(font, font.plainSubstrByWidth(name, EXPANDED_WIDTH - 42), dockX + 24, rowY + 7, textColor, false);

                int removeBtnX = dockX + EXPANDED_WIDTH - 17;
                boolean removeHover = !drawerBlocking && !dock.isDraggingScrollBar() && !dock.isDraggingSubScrollBar()
                        && mouseX >= removeBtnX && mouseX <= removeBtnX + 10 && mouseY >= rowY + 5 && mouseY <= rowY + 17;
                if (rowHover || isFlyoutActive) {
                    graphics.drawString(font, "✕", removeBtnX, rowY + 6, removeHover ? 0xFFFF5555 : 0xFF64748B, false);
                }
            }

            ClientGui.Scissor.disableScissor(graphics);

            if (dock.getMaxScrollY() > 0) {
                int scrollBarH = Math.max(MIN_SCROLLBAR_HEIGHT, (int) ((float) listH / totalH * listH));
                int scrollBarY = (int) (listY + (dock.getScrollY() / dock.getMaxScrollY()) * (listH - scrollBarH));
                int trackX = dockX + EXPANDED_WIDTH - SCROLLBAR_TRACK_WIDTH - 1;
                boolean barHover = !drawerBlocking && mouseX >= dockX + EXPANDED_WIDTH - SCROLLBAR_HIT_WIDTH
                        && mouseX <= dockX + EXPANDED_WIDTH && mouseY >= listY && mouseY <= listY + listH;
                int thumbColor = (dock.isDraggingScrollBar() || barHover) ? 0xFF7DD3FC : 0xFF38BDF8;

                graphics.fill(trackX, listY, trackX + SCROLLBAR_TRACK_WIDTH, listY + listH, 0x44000000);
                graphics.fill(trackX, scrollBarY, trackX + SCROLLBAR_TRACK_WIDTH, scrollBarY + scrollBarH, thumbColor);
            }
        }

        private static void renderDraggingIcon(IntegrationEmiFavorites dock, GuiGraphics graphics, int mouseX, int mouseY) {
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 300);
            if (dock.getDraggingFlyoutRecipe() != null) {
                renderRecipeIcon(graphics, dock.getDraggingFlyoutRecipe(), mouseX - 8, mouseY - 8, null);
            } else {
                renderFavoriteIcon(graphics, dock.getDraggingFavorite(), mouseX - 8, mouseY - 8);
            }
            graphics.pose().popPose();
        }

        private static void renderSubFlyoutPanel(IntegrationEmiFavorites dock, GuiGraphics graphics, Font font, int subX, int subY, int subW, int subH, int mouseX, int mouseY) {
            graphics.fill(subX, subY, subX + subW, subY + subH, 0xF00F172A);
            graphics.renderOutline(subX, subY, subW, subH, 0xFF38BDF8);

            String favName = IntegrationEmi.FavoritesSpawner.extractFavoriteName(dock.getActiveFlyoutFavorite());
            graphics.fill(subX + 1, subY + 1, subX + subW - 1, subY + HEADER_HEIGHT, 0xFF1E293B);
            graphics.fill(subX + 1, subY + HEADER_HEIGHT, subX + subW - 1, subY + HEADER_HEIGHT + 1, 0xFF334155);
            graphics.drawString(font, font.plainSubstrByWidth(favName + " (" + dock.getActiveFlyoutRecipes().size() + ")", subW - 8), subX + 6, subY + 5, 0xFF38BDF8, false);

            int listY = subY + HEADER_HEIGHT + 2;
            int listH = subH - HEADER_HEIGHT - 4;
            int totalH = dock.getActiveFlyoutRecipes().size() * SUB_ROW_HEIGHT;

            dock.setSubMaxScrollY(Math.max(0, totalH - listH));
            dock.setSubScrollY(Math.max(0, Math.min(dock.getSubMaxScrollY(), dock.getSubScrollY())));

            ClientGui.Scissor.enableScissor(graphics, subX, listY, subX + subW, listY + listH);
            dock.setHoveredFlyoutRecipe(null);

            ResourceLocation preferredWs = extractPreferredWorkstation(dock.getActiveFlyoutFavorite());

            for (int i = 0; i < dock.getActiveFlyoutRecipes().size(); i++) {
                EmiRecipe recipe = dock.getActiveFlyoutRecipes().get(i);
                int rowY = (int) (listY + (i * SUB_ROW_HEIGHT) - dock.getSubScrollY());

                if (rowY + SUB_ROW_HEIGHT < listY || rowY > listY + listH) continue;

                boolean mouseOverSubScrollBar = dock.getSubMaxScrollY() > 0 && mouseX >= subX + subW - SCROLLBAR_HIT_WIDTH;
                boolean rowHover = !dock.isDraggingScrollBar() && !dock.isDraggingSubScrollBar() && !mouseOverSubScrollBar
                        && mouseX >= subX + 2 && mouseX <= subX + subW - 2 && mouseY >= rowY && mouseY <= rowY + SUB_ROW_HEIGHT;

                boolean isDefault = isDefaultRecipe(dock.getActiveFlyoutFavorite(), recipe);

                if (rowHover) {
                    dock.setHoveredFlyoutRecipe(recipe);
                    dock.setActivePreviewRecipe(recipe);
                    dock.setActivePreviewRowY(rowY);
                }

                int rowBg = rowHover ? 0xFF2A3649 : (isDefault ? 0xFF1A2638 : (i % 2 == 0 ? 0x880F172A : 0x440F172A));
                graphics.fill(subX + 2, rowY, subX + subW - 2, rowY + SUB_ROW_HEIGHT - 1, rowBg);

                if (rowHover) {
                    graphics.renderOutline(subX + 2, rowY, subW - 4, SUB_ROW_HEIGHT - 1, 0xFFFFD700);
                } else if (isDefault) {
                    graphics.renderOutline(subX + 2, rowY, subW - 4, SUB_ROW_HEIGHT - 1, 0xFF38BDF8);
                }

                renderRecipeIcon(graphics, recipe, subX + 5, rowY + 6, preferredWs);

                String rName = getRecipeRowDisplayName(recipe, preferredWs);
                String catName = getRecipeWorkstationName(recipe);

                int textColor = isDefault ? 0xFF38BDF8 : (rowHover ? 0xFFFFD700 : 0xFFFFFFFF);
                graphics.drawString(font, font.plainSubstrByWidth((isDefault ? "★ " : "") + rName, subW - 55), subX + 25, rowY + 4, textColor, false);
                graphics.drawString(font, font.plainSubstrByWidth("§7" + catName, subW - 55), subX + 25, rowY + 15, 0xFF94A3B8, false);

                int addBtnX = subX + subW - 24;
                int addBtnY = rowY + 6;
                boolean addHover = !dock.isDraggingScrollBar() && !dock.isDraggingSubScrollBar()
                        && mouseX >= addBtnX && mouseX <= addBtnX + 18 && mouseY >= addBtnY && mouseY <= addBtnY + 16;
                graphics.fill(addBtnX, addBtnY, addBtnX + 18, addBtnY + 16, addHover ? 0xFF2B4466 : 0xFF1C2C44);
                graphics.renderOutline(addBtnX, addBtnY, 18, 16, addHover ? 0xFF55AAFF : 0xFF355580);
                graphics.drawCenteredString(font, "➕", addBtnX + 9, addBtnY + 4, 0xFFFFFFFF);
            }

            ClientGui.Scissor.disableScissor(graphics);

            if (dock.getSubMaxScrollY() > 0) {
                int scrollBarH = Math.max(MIN_SCROLLBAR_HEIGHT, (int) ((float) listH / totalH * listH));
                int scrollBarY = (int) (listY + (dock.getSubScrollY() / dock.getSubMaxScrollY()) * (listH - scrollBarH));
                int trackX = subX + subW - SCROLLBAR_TRACK_WIDTH - 1;
                boolean barHover = mouseX >= subX + subW - SCROLLBAR_HIT_WIDTH && mouseX <= subX + subW && mouseY >= listY && mouseY <= listY + listH;
                int thumbColor = (dock.isDraggingSubScrollBar() || barHover) ? 0xFF7DD3FC : 0xFF38BDF8;

                graphics.fill(trackX, listY, trackX + SCROLLBAR_TRACK_WIDTH, listY + listH, 0x44000000);
                graphics.fill(trackX, scrollBarY, trackX + SCROLLBAR_TRACK_WIDTH, scrollBarY + scrollBarH, thumbColor);
            }
        }

        public static void renderTooltips(IntegrationEmiFavorites dock, GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            if (!dock.getParent().isExpanded() || dock.isDragging()) return;

            ClientGui.ScreenContext screen = dock.getScreen();
            int screenW = screen.getScreenWidth();
            int screenH = screen.getScreenHeight();

            if (dock.getActivePreviewRecipe() != null && dock.getActiveFlyoutFavorite() != null) {
                int subX = dock.getDockX() + EXPANDED_WIDTH + 3;
                int previewAnchorX = subX + SUB_WIDTH + 6;
                ClientSearchPreview.renderEmiPreviewDirect(
                    graphics, dock.getActivePreviewRecipe(), previewAnchorX, dock.getActivePreviewRowY(), mouseX, mouseY, 0, screenW, screenH
                );
                return;
            }

            if (dock.getHoveredFavorite() != null) {
                if (dock.getHoveredFavorite().getRecipe() != null) {
                    int previewAnchorX = dock.getDockX() + EXPANDED_WIDTH + 6;
                    ClientSearchPreview.renderEmiPreviewDirect(
                        graphics, dock.getHoveredFavorite().getRecipe(), previewAnchorX, dock.getHoveredFavRowY(), mouseX, mouseY, 0, screenW, screenH
                    );
                } else {
                    List<Component> tooltip = new ArrayList<>();
                    String name = IntegrationEmi.FavoritesSpawner.extractFavoriteName(dock.getHoveredFavorite());
                    tooltip.add(Component.literal("§6⭐ " + name));

                    List<EmiRecipe> recipes = dock.findRecipesForFavorite(dock.getHoveredFavorite());
                    tooltip.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.recipes_count", recipes.size()).getString()));
                    tooltip.add(Component.literal("§e" + Component.translatable("gui.gtcalcboard.favorites_dock.hover_flyout_hint").getString()));
                    tooltip.add(Component.literal("§8" + Component.translatable("gui.gtcalcboard.favorites_dock.click_hint").getString()));
                    tooltip.add(Component.literal("§c" + Component.translatable("gui.gtcalcboard.favorites_dock.remove_hint").getString()));
                    ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, tooltip, mouseX, mouseY, screenW, screenH);
                }
            }
        }

        public static void renderFavoriteIcon(GuiGraphics graphics, EmiFavorite fav, int x, int y) {
            if (fav.getRecipe() != null) {
                EmiRecipe recipe = fav.getRecipe();
                if (!recipe.getOutputs().isEmpty()) {
                    recipe.getOutputs().get(0).render(graphics, x, y, 0, EmiIngredient.RENDER_ICON);
                    return;
                }
            }
            if (!fav.getEmiStacks().isEmpty()) {
                fav.getEmiStacks().get(0).render(graphics, x, y, 0, EmiIngredient.RENDER_ICON);
            } else {
                graphics.fill(x, y, x + 16, y + 16, 0xFF4A90E2);
            }
        }

        public static void renderRecipeIcon(GuiGraphics graphics, EmiRecipe recipe, int x, int y, ResourceLocation preferredWs) {
            if (!recipe.getOutputs().isEmpty() && !recipe.getOutputs().get(0).getEmiStacks().isEmpty()) {
                recipe.getOutputs().get(0).render(graphics, x, y, 0, EmiIngredient.RENDER_ICON);
                return;
            }
            if (!recipe.getInputs().isEmpty() && !recipe.getInputs().get(0).getEmiStacks().isEmpty()) {
                recipe.getInputs().get(0).render(graphics, x, y, 0, EmiIngredient.RENDER_ICON);
                return;
            }
            if (preferredWs != null) {
                var item = ForgeRegistries.ITEMS.getValue(preferredWs);
                if (item != null) {
                    EmiStack.of(item).render(graphics, x, y, 0, EmiIngredient.RENDER_ICON);
                    return;
                }
            }
            var workstations = EmiApi.getRecipeManager().getWorkstations(recipe.getCategory());
            if (workstations != null && !workstations.isEmpty() && !workstations.get(0).getEmiStacks().isEmpty()) {
                workstations.get(0).getEmiStacks().get(0).render(graphics, x, y, 0, EmiIngredient.RENDER_ICON);
                return;
            }
            graphics.fill(x, y, x + 16, y + 16, 0xFF4A90E2);
        }

        public static String getRecipeRowDisplayName(EmiRecipe recipe, ResourceLocation preferredWs) {
            if (!recipe.getOutputs().isEmpty()) {
                var stacks = recipe.getOutputs().get(0).getEmiStacks();
                if (!stacks.isEmpty() && !stacks.get(0).getName().getString().isEmpty()) {
                    return stacks.get(0).getName().getString();
                }
            }
            if (!recipe.getInputs().isEmpty()) {
                var stacks = recipe.getInputs().get(0).getEmiStacks();
                if (!stacks.isEmpty() && !stacks.get(0).getName().getString().isEmpty()) {
                    return stacks.get(0).getName().getString();
                }
            }
            if (preferredWs != null) {
                return com.gtceu.calcboard.ApiUtil.RecipeConversion.formatName(preferredWs.getPath());
            }
            return getRecipeWorkstationName(recipe);
        }

        public static String getRecipeWorkstationName(EmiRecipe recipe) {
            EmiRecipeCategory cat = recipe.getCategory();
            if (cat != null) {
                String name = cat.getName().getString();
                if (!name.isEmpty()) return name;
            }
            if (recipe.getId() != null) {
                String path = recipe.getId().getPath();
                if (path.contains("/")) path = path.substring(0, path.indexOf('/'));
                return path;
            }
            return "Recipe";
        }

        public static ResourceLocation extractPreferredWorkstation(EmiFavorite fav) {
            if (fav != null && !fav.getEmiStacks().isEmpty()) {
                var firstStack = fav.getEmiStacks().get(0);
                if (firstStack.getItemStack() != null) {
                    return ForgeRegistries.ITEMS.getKey(firstStack.getItemStack().getItem());
                }
            }
            return null;
        }

        public static boolean isDefaultRecipe(EmiFavorite fav, EmiRecipe recipe) {
            if (fav != null && !fav.getEmiStacks().isEmpty()) {
                try {
                    EmiRecipe def = BoM.getRecipe(fav.getEmiStacks().get(0));
                    if (def != null && def.getId() != null && recipe.getId() != null && def.getId().equals(recipe.getId())) {
                        return true;
                    }
                } catch (Throwable ignored) {}
            }
            return false;
        }
    }
}
