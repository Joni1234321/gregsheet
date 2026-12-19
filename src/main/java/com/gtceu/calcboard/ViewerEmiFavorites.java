package com.gtceu.calcboard;

import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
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
 * The favourites dock when EMI is loaded: EMI's favourites in a list, a flyout with the recipes of a hovered
 * stack favourite, and a recipe preview card beside them. Rows can be clicked or dragged onto the board.
 */
public class ViewerEmiFavorites implements ClientGuiWidgets.FavoritesDockHandler {

    private static final int EXPANDED_WIDTH = 145;
    private static final int HEADER_HEIGHT = 18;
    private static final int ROW_HEIGHT = 22;
    private static final int SUB_WIDTH = 185;
    private static final int SUB_ROW_HEIGHT = 28;
    private static final int SCROLLBAR_TRACK_WIDTH = 3;
    private static final int SCROLLBAR_HIT_WIDTH = 6;
    private static final int MIN_SCROLLBAR_HEIGHT = 12;

    private static final Map<EmiFavorite, List<EmiRecipe>> FAVORITE_RECIPES_CACHE = new WeakHashMap<>();

    private final ClientGuiWidgets.FavoritesDock parent;
    private final ClientGui.ScreenContext screen;

    /** The favourites list and the flyout each have their own scroll bar. */
    private final Scroll scroll = new Scroll();
    private final Scroll subScroll = new Scroll();

    private EmiFavorite activeFlyoutFavorite = null;
    private List<EmiRecipe> activeFlyoutRecipes = new ArrayList<>();

    private EmiFavorite draggingFavorite = null;
    private EmiRecipe draggingFlyoutRecipe = null;
    private double dragStartX = 0;
    private double dragStartY = 0;
    private boolean isDragging = false;

    private EmiFavorite hoveredFavorite = null;
    private int hoveredFavRowY = 0;
    private EmiRecipe activePreviewRecipe = null;
    private int activePreviewRowY = 0;

    public ViewerEmiFavorites(ClientGuiWidgets.FavoritesDock parent, ClientGui.ScreenContext screen) {
        this.parent = parent;
        this.screen = screen;
        ClientSearchFilter.Config.getInstance().addChangeListener(this::onFilterConfigChanged);
    }

    private void onFilterConfigChanged() {
        clearCache();
        if (activeFlyoutFavorite == null) return;
        activeFlyoutRecipes = findRecipesForFavorite(activeFlyoutFavorite);
        if (activeFlyoutRecipes.isEmpty()) {
            closeFlyout();
        } else {
            subScroll.fit(activeFlyoutRecipes.size() * SUB_ROW_HEIGHT, screen.getScreenHeight() - 40 - HEADER_HEIGHT - 4);
        }
    }

    private int dockX() { return screen.getCanvasLeft(); }
    private int dockY() { return screen.getFavoritesDockY(); }
    private int subX() { return dockX() + EXPANDED_WIDTH + 3; }
    private int maxH() { return Math.min(240, screen.getScreenHeight() - dockY() - 60); }
    private int listY() { return dockY() + HEADER_HEIGHT + 2; }
    private int listH() { return maxH() - HEADER_HEIGHT - 4; }

    @Override
    public void closeFlyout() {
        activeFlyoutFavorite = null;
        activeFlyoutRecipes = Collections.emptyList();
        subScroll.y = 0;
        subScroll.dragging = false;
        activePreviewRecipe = null;
        hoveredFavorite = null;
    }

    @Override
    public void resetScrollBarDrag() {
        scroll.dragging = false;
        subScroll.dragging = false;
    }

    @Override
    public boolean isEmiLoading() {
        try {
            if (!EmiReloadManager.isLoaded()) return true;
            var rm = EmiApi.getRecipeManager();
            return rm == null || rm.getRecipes().isEmpty();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void clearCache() {
        FAVORITE_RECIPES_CACHE.clear();
    }

    /** Hidden by the search filter settings. */
    private static boolean isExcluded(EmiRecipeCategory category) {
        if (category == null || category.getId() == null) return false;
        ClientSearchFilter.Config config = ClientSearchFilter.Config.getInstance();
        return config.isCategoryExcluded(category.getId().toString()) || config.isCategoryExcluded(category.getId().getPath());
    }

    private static boolean isExcluded(EmiRecipe recipe) {
        return recipe != null && isExcluded(recipe.getCategory());
    }

    /** EMI's favourites sidebar (or its favourites list), without recipe favourites from filtered categories. */
    private List<EmiFavorite> getFavorites() {
        List<EmiFavorite> raw = List.of();
        try {
            if (EmiFavorites.favoriteSidebar != null && !EmiFavorites.favoriteSidebar.isEmpty()) raw = EmiFavorites.favoriteSidebar;
            else if (EmiFavorites.favorites != null) raw = EmiFavorites.favorites;
        } catch (Throwable ignored) {}
        List<EmiFavorite> filtered = new ArrayList<>(raw.size());
        for (EmiFavorite fav : raw) {
            if (fav == null || !isExcluded(fav.getRecipe())) filtered.add(fav);
        }
        return filtered;
    }

    /**
     * A recipe favourite gives its recipe. A stack favourite gives every recipe making it plus every recipe
     * run by it as a machine, with EMI's default recipe for it first.
     */
    private List<EmiRecipe> findRecipesForFavorite(EmiFavorite fav) {
        if (fav == null) return List.of();
        List<EmiRecipe> cached = FAVORITE_RECIPES_CACHE.get(fav);
        if (cached != null) return cached;

        List<EmiRecipe> result;
        if (fav.getRecipe() != null) {
            result = isExcluded(fav.getRecipe()) ? List.of() : List.of(fav.getRecipe());
        } else {
            Set<EmiRecipe> found = new LinkedHashSet<>();
            var rm = EmiApi.getRecipeManager();
            if (rm != null && !fav.getEmiStacks().isEmpty()) {
                EmiRecipe defaultRecipe = null;
                try {
                    for (var stack : fav.getEmiStacks()) {
                        EmiRecipe def = BoM.getRecipe(stack);
                        if (def != null && !isExcluded(def)) {
                            defaultRecipe = def;
                            break;
                        }
                    }
                } catch (Throwable ignored) {}

                for (EmiStack stack : fav.getEmiStacks()) {
                    addRecipes(rm.getRecipesByOutput(stack), found);
                    try {
                        for (EmiRecipeCategory cat : rm.getCategories()) {
                            var workstations = rm.getWorkstations(cat);
                            if (isExcluded(cat) || workstations == null) continue;
                            boolean isMachine = workstations.stream().anyMatch(ws -> ws != null && ws.getEmiStacks() != null
                                    && ws.getEmiStacks().stream().anyMatch(wsStack -> wsStack != null && wsStack.isEqual(stack)));
                            if (isMachine) addRecipes(rm.getRecipes(cat), found);
                        }
                    } catch (Throwable ignored) {}
                }
                if (defaultRecipe != null && found.remove(defaultRecipe)) {
                    List<EmiRecipe> ordered = new ArrayList<>();
                    ordered.add(defaultRecipe);
                    ordered.addAll(found);
                    found = new LinkedHashSet<>(ordered);
                }
            }
            result = List.copyOf(found);
        }
        FAVORITE_RECIPES_CACHE.put(fav, result);
        return result;
    }

    private static void addRecipes(List<EmiRecipe> recipes, Set<EmiRecipe> into) {
        if (recipes == null) return;
        for (EmiRecipe r : recipes) {
            if (r != null && !isExcluded(r)) into.add(r);
        }
    }

    // ---- Preview card: a hovered flyout row, else a hovered recipe favourite ----

    private EmiRecipe previewRecipe() {
        if (activePreviewRecipe != null) return activePreviewRecipe;
        return hoveredFavorite != null ? hoveredFavorite.getRecipe() : null;
    }

    private int previewRowY() {
        return activePreviewRecipe != null ? activePreviewRowY : hoveredFavRowY;
    }

    private int previewAnchorX() {
        return activeFlyoutFavorite != null ? subX() + SUB_WIDTH + 6 : dockX() + EXPANDED_WIDTH + 6;
    }

    private int[] previewBounds(EmiRecipe recipe) {
        return ClientSearchPreview.calculateEmiPreviewBounds(recipe, previewAnchorX(), previewRowY(), screen.getScreenWidth(), screen.getScreenHeight());
    }

    private Object previewIngredientAt(EmiRecipe recipe, double mouseX, double mouseY) {
        return ClientSearchPreview.getEmiHoveredIngredient(recipe, previewAnchorX(), previewRowY(), (int) mouseX, (int) mouseY, screen.getScreenWidth(), screen.getScreenHeight());
    }

    private static boolean inside(int[] b, double x, double y) {
        return b != null && x >= b[0] && x <= b[0] + b[2] && y >= b[1] && y <= b[1] + b[3];
    }

    private void spawnAtCenter(EmiRecipe recipe) {
        double[] pos = screen.getScreenCenterCanvasPosition();
        ViewerEmi.FavoritesSpawner.spawnRecipeNode(screen, recipe, pos[0], pos[1]);
    }

    private static void playClick(float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), pitch));
    }

    // ---- Input ----

    /** Over the preview card: R / U look up the hovered ingredient, Space / Enter add the recipe. */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!parent.isExpanded()) return false;
        EmiRecipe preview = previewRecipe();
        double mouseX = screen.getLastMouseX();
        double mouseY = screen.getLastMouseY();
        if (preview == null || !inside(previewBounds(preview), mouseX, mouseY)) return false;
        if (previewIngredientAt(preview, mouseX, mouseY) instanceof EmiIngredient ing) {
            if (keyCode == GLFW.GLFW_KEY_R) {
                EmiApi.displayRecipes(ing);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_U) {
                EmiApi.displayUses(ing);
                return true;
            }
        }
        if (keyCode == GLFW.GLFW_KEY_SPACE || keyCode == GLFW.GLFW_KEY_ENTER) {
            spawnAtCenter(preview);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!parent.isExpanded()) return false;
        int dockX = dockX();
        int dockY = dockY();

        if (button == 0 && mouseX >= dockX && mouseX <= dockX + EXPANDED_WIDTH && mouseY >= dockY && mouseY <= dockY + HEADER_HEIGHT) {
            parent.toggle();
            playClick(1.0F);
            return true;
        }

        // Preview card: left click looks up recipes for an ingredient (or adds the recipe), right click looks up uses.
        EmiRecipe preview = previewRecipe();
        if (preview != null && inside(previewBounds(preview), mouseX, mouseY)) {
            if (previewIngredientAt(preview, mouseX, mouseY) instanceof EmiIngredient ing && (button == 0 || button == 1)) {
                if (button == 0) EmiApi.displayRecipes(ing);
                else EmiApi.displayUses(ing);
            } else if (button == 0) {
                spawnAtCenter(preview);
            }
            return true;
        }

        int listY = listY();
        int listH = listH();
        int subX = subX();
        if (activeFlyoutFavorite != null && !activeFlyoutRecipes.isEmpty()
                && mouseX >= subX && mouseX <= subX + SUB_WIDTH && mouseY >= dockY && mouseY <= dockY + maxH()) {
            if (button == 0 && subScroll.click(mouseX, mouseY, subX + SUB_WIDTH, listY, listH, activeFlyoutRecipes.size() * SUB_ROW_HEIGHT)) return true;
            int row = rowAt(mouseX, mouseY, subX, SUB_WIDTH, listY, listH, SUB_ROW_HEIGHT, subScroll.y, activeFlyoutRecipes.size());
            if (row >= 0 && button == 0) {
                EmiRecipe recipe = activeFlyoutRecipes.get(row);
                int addBtnX = subX + SUB_WIDTH - 24;
                int addBtnY = rowTop(listY, row, SUB_ROW_HEIGHT, subScroll.y) + 6;
                if (mouseX >= addBtnX && mouseX <= addBtnX + 18 && mouseY >= addBtnY && mouseY <= addBtnY + 16) {
                    spawnAtCenter(recipe);
                } else {
                    startDrag(null, recipe, mouseX, mouseY);
                }
            }
            return true;
        }

        List<EmiFavorite> favorites = getFavorites();
        if (button == 0 && scroll.click(mouseX, mouseY, dockX + EXPANDED_WIDTH, listY, listH, favorites.size() * ROW_HEIGHT)) return true;
        int row = rowAt(mouseX, mouseY, dockX, EXPANDED_WIDTH, listY, listH, ROW_HEIGHT, scroll.y, favorites.size());
        if (row < 0 || button != 0) return false;
        EmiFavorite fav = favorites.get(row);
        int rowY = rowTop(listY, row, ROW_HEIGHT, scroll.y);
        int removeBtnX = dockX + EXPANDED_WIDTH - 17;
        if (mouseX >= removeBtnX && mouseX <= removeBtnX + 10 && mouseY >= rowY + 5 && mouseY <= rowY + 17) {
            EmiFavorites.removeFavorite(fav);
            clearCache();
            closeFlyout();
            playClick(0.8F);
        } else {
            startDrag(fav, null, mouseX, mouseY);
        }
        return true;
    }

    private static int rowTop(int listY, int index, int rowHeight, double scrollY) {
        return (int) (listY + (index * rowHeight) - scrollY);
    }

    /** Index of the visible row under the mouse in a list of the given x and width, or -1. */
    private static int rowAt(double mouseX, double mouseY, int x, int width, int listY, int listH, int rowHeight, double scrollY, int count) {
        for (int i = 0; i < count; i++) {
            int rowY = rowTop(listY, i, rowHeight, scrollY);
            if (rowY + rowHeight < listY || rowY > listY + listH) continue;
            if (mouseX >= x + 2 && mouseX <= x + width - 2 && mouseY >= rowY && mouseY <= rowY + rowHeight) return i;
        }
        return -1;
    }

    private void startDrag(EmiFavorite fav, EmiRecipe recipe, double mouseX, double mouseY) {
        draggingFavorite = fav;
        draggingFlyoutRecipe = recipe;
        dragStartX = mouseX;
        dragStartY = mouseY;
        isDragging = false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button != 0) return false;
        if (scroll.dragging) {
            scroll.drag(mouseY, listY(), listH(), getFavorites().size() * ROW_HEIGHT);
            return true;
        }
        if (subScroll.dragging) {
            if (activeFlyoutFavorite != null) subScroll.drag(mouseY, listY(), listH(), activeFlyoutRecipes.size() * SUB_ROW_HEIGHT);
            return true;
        }
        if (draggingFavorite != null || draggingFlyoutRecipe != null) {
            if (!isDragging && Math.hypot(mouseX - dragStartX, mouseY - dragStartY) > 5) isDragging = true;
            return true;
        }
        return false;
    }

    /**
     * Ends a drag: a dragged row lands where it was dropped; a click adds a recipe at the screen centre,
     * or opens the flyout for a stack favourite.
     */
    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && (scroll.dragging || subScroll.dragging)) {
            resetScrollBarDrag();
            return true;
        }
        if (draggingFavorite == null && draggingFlyoutRecipe == null) return false;

        double[] pos = isDragging ? new double[]{screen.toCanvasX(mouseX), screen.toCanvasY(mouseY)} : screen.getScreenCenterCanvasPosition();
        if (draggingFlyoutRecipe != null) {
            ViewerEmi.FavoritesSpawner.spawnRecipeNode(screen, draggingFlyoutRecipe, pos[0], pos[1]);
        } else if (isDragging || draggingFavorite.getRecipe() != null) {
            ViewerEmi.FavoritesSpawner.spawnFavoriteNode(screen, draggingFavorite, pos[0], pos[1]);
        } else {
            activeFlyoutFavorite = draggingFavorite;
            activeFlyoutRecipes = findRecipesForFavorite(draggingFavorite);
            subScroll.y = 0;
        }
        draggingFlyoutRecipe = null;
        draggingFavorite = null;
        isDragging = false;
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!parent.isExpanded()) return false;
        int dockY = dockY();
        int maxH = maxH();
        int subX = subX();
        if (activeFlyoutFavorite != null && !activeFlyoutRecipes.isEmpty() && subScroll.max > 0
                && mouseX >= subX && mouseX <= subX + SUB_WIDTH && mouseY >= dockY && mouseY <= dockY + maxH) {
            subScroll.y = subScroll.clamp(subScroll.y - delta * SUB_ROW_HEIGHT);
            return true;
        }
        if (scroll.max > 0 && mouseX >= dockX() && mouseX <= dockX() + EXPANDED_WIDTH && mouseY >= dockY && mouseY <= dockY + maxH) {
            scroll.y = scroll.clamp(scroll.y - delta * ROW_HEIGHT);
            return true;
        }
        return false;
    }

    // ---- Drawing ----

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        Font font = Minecraft.getInstance().font;
        boolean loading = isEmiLoading();
        List<EmiFavorite> favorites = getFavorites();
        hoveredFavorite = null;

        boolean drawerBlocking = screen.getPageBrowserDrawer() != null && screen.getPageBrowserDrawer().isOpen();
        if (screen.isAnyModalOpen() || drawerBlocking || (activeFlyoutFavorite != null && !favorites.contains(activeFlyoutFavorite))) {
            closeFlyout();
        }
        if (!parent.isExpanded()) return;

        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 10);

        int dockX = dockX();
        int dockY = dockY();
        int maxH = maxH();
        graphics.fill(dockX, dockY, dockX + EXPANDED_WIDTH, dockY + maxH, 0xF00F172A);
        graphics.renderOutline(dockX, dockY, EXPANDED_WIDTH, maxH, loading ? 0xFFF59E0B : 0xFF38BDF8);

        boolean headerHover = !drawerBlocking && mouseX >= dockX && mouseX <= dockX + EXPANDED_WIDTH && mouseY >= dockY && mouseY <= dockY + HEADER_HEIGHT;
        graphics.fill(dockX + 1, dockY + 1, dockX + EXPANDED_WIDTH - 1, dockY + HEADER_HEIGHT, headerHover ? 0xFF1E293B : 0xFF172033);
        graphics.fill(dockX + 1, dockY + HEADER_HEIGHT, dockX + EXPANDED_WIDTH - 1, dockY + HEADER_HEIGHT + 1, 0xFF334155);
        String countDisplay = loading ? Component.translatable("gui.gtcalcboard.favorites_dock.loading").getString() : String.valueOf(favorites.size());
        String title = "⭐ " + Component.translatable("gui.gtcalcboard.favorites").getString() + " (" + countDisplay + ")";
        graphics.drawString(font, font.plainSubstrByWidth(title, EXPANDED_WIDTH - 24), dockX + 6, dockY + 5, loading ? 0xFFFDE047 : 0xFFFFD700, false);
        graphics.drawString(font, "◀", dockX + EXPANDED_WIDTH - 14, dockY + 5, headerHover ? 0xFFFF5555 : 0xFF94A3B8, false);

        int listY = listY();
        int listH = listH();
        int subX = subX();

        // Close the flyout once the mouse leaves the dock, the flyout, the preview card and the gap between them.
        EmiRecipe preview = previewRecipe();
        int[] previewBounds = preview != null ? previewBounds(preview) : null;
        boolean mouseInPreview = !drawerBlocking && inside(previewBounds, mouseX, mouseY);
        int dockRight = activeFlyoutFavorite != null ? subX + SUB_WIDTH : dockX + EXPANDED_WIDTH;
        boolean mouseInDockArea = !drawerBlocking && mouseX >= dockX && mouseX <= dockRight && mouseY >= dockY && mouseY <= dockY + maxH;
        boolean mouseInBridge = activeFlyoutFavorite != null && previewBounds != null
                && mouseX >= subX + SUB_WIDTH && mouseX <= previewBounds[0]
                && mouseY >= Math.min(dockY, previewBounds[1]) && mouseY <= Math.max(dockY + maxH, previewBounds[1] + previewBounds[3]);
        if (!scroll.dragging && !subScroll.dragging && !isDragging && !mouseInDockArea && !mouseInPreview && !mouseInBridge) {
            closeFlyout();
        }

        if (favorites.isEmpty()) {
            if (loading) {
                drawCenteredLines(graphics, font, Component.translatable("gui.gtcalcboard.favorites_dock.syncing"), listY + 20, 0xFFFDE047);
            } else {
                graphics.drawCenteredString(font, "§7" + Component.translatable("gui.gtcalcboard.favorites_dock.empty").getString(), dockX + EXPANDED_WIDTH / 2, listY + 16, 0xFF94A3B8);
                drawCenteredLines(graphics, font, Component.translatable("gui.gtcalcboard.favorites_dock.empty_hint"), listY + 30, 0xFF64748B);
            }
        } else {
            renderFavoritesList(graphics, font, favorites, listY, listH, drawerBlocking, mouseInPreview, mouseX, mouseY);
        }

        if (activeFlyoutFavorite != null && !activeFlyoutRecipes.isEmpty()) {
            renderFlyout(graphics, font, subX, dockY, maxH, mouseX, mouseY);
        }

        if (isDragging && (draggingFavorite != null || draggingFlyoutRecipe != null)) {
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 300);
            if (draggingFlyoutRecipe != null) renderRecipeIcon(graphics, draggingFlyoutRecipe, mouseX - 8, mouseY - 8, null);
            else renderFavoriteIcon(graphics, draggingFavorite, mouseX - 8, mouseY - 8);
            graphics.pose().popPose();
        }

        graphics.pose().popPose();
    }

    private void drawCenteredLines(GuiGraphics graphics, Font font, Component text, int y, int color) {
        for (FormattedCharSequence line : font.split(text, EXPANDED_WIDTH - 16)) {
            graphics.drawString(font, line, dockX() + (EXPANDED_WIDTH - font.width(line)) / 2, y, color, false);
            y += 11;
        }
    }

    private void renderFavoritesList(GuiGraphics graphics, Font font, List<EmiFavorite> favorites, int listY, int listH,
                                     boolean drawerBlocking, boolean mouseInPreview, int mouseX, int mouseY) {
        int dockX = dockX();
        int totalH = favorites.size() * ROW_HEIGHT;
        scroll.fit(totalH, listH);
        boolean barDragging = scroll.dragging || subScroll.dragging;

        ClientGui.Scissor.enableScissor(graphics, dockX, listY, dockX + EXPANDED_WIDTH, listY + listH);
        for (int i = 0; i < favorites.size(); i++) {
            EmiFavorite fav = favorites.get(i);
            int rowY = rowTop(listY, i, ROW_HEIGHT, scroll.y);
            if (rowY + ROW_HEIGHT < listY || rowY > listY + listH) continue;

            boolean isFlyoutActive = activeFlyoutFavorite == fav;
            boolean mouseOverScrollBar = scroll.max > 0 && mouseX >= dockX + EXPANDED_WIDTH - SCROLLBAR_HIT_WIDTH;
            boolean rowHover = !drawerBlocking && !barDragging && !mouseOverScrollBar
                    && mouseX >= dockX + 2 && mouseX <= dockX + EXPANDED_WIDTH - 2 && mouseY >= rowY && mouseY <= rowY + ROW_HEIGHT;

            // Hovering a row opens its flyout, unless the mouse is on its way into the preview card.
            if (rowHover) {
                hoveredFavorite = fav;
                hoveredFavRowY = rowY;
                if (activeFlyoutFavorite != fav && !mouseInPreview) {
                    activeFlyoutFavorite = fav;
                    activeFlyoutRecipes = findRecipesForFavorite(fav);
                    subScroll.y = 0;
                }
            }

            int rowBg = (isFlyoutActive || rowHover) ? 0xFF1E293B : (i % 2 == 0 ? 0x880F172A : 0x440F172A);
            graphics.fill(dockX + 2, rowY, dockX + EXPANDED_WIDTH - 2, rowY + ROW_HEIGHT - 1, rowBg);
            if (isFlyoutActive || rowHover) {
                graphics.renderOutline(dockX + 2, rowY, EXPANDED_WIDTH - 4, ROW_HEIGHT - 1, isFlyoutActive ? 0xFF38BDF8 : 0xFFFFD700);
            }

            renderFavoriteIcon(graphics, fav, dockX + 4, rowY + 3);
            String name = ViewerEmi.FavoritesSpawner.extractFavoriteName(fav);
            int textColor = isFlyoutActive ? 0xFF38BDF8 : (rowHover ? 0xFFFFD700 : 0xFFE2E8F0);
            graphics.drawString(font, font.plainSubstrByWidth(name, EXPANDED_WIDTH - 42), dockX + 24, rowY + 7, textColor, false);

            if (rowHover || isFlyoutActive) {
                int removeBtnX = dockX + EXPANDED_WIDTH - 17;
                boolean removeHover = !drawerBlocking && !barDragging
                        && mouseX >= removeBtnX && mouseX <= removeBtnX + 10 && mouseY >= rowY + 5 && mouseY <= rowY + 17;
                graphics.drawString(font, "✕", removeBtnX, rowY + 6, removeHover ? 0xFFFF5555 : 0xFF64748B, false);
            }
        }
        ClientGui.Scissor.disableScissor(graphics);

        int right = dockX + EXPANDED_WIDTH;
        boolean barHover = !drawerBlocking && mouseX >= right - SCROLLBAR_HIT_WIDTH && mouseX <= right && mouseY >= listY && mouseY <= listY + listH;
        scroll.render(graphics, right, listY, listH, totalH, barHover);
    }

    /** The recipes of the hovered stack favourite, EMI's default one starred. */
    private void renderFlyout(GuiGraphics graphics, Font font, int subX, int subY, int subH, int mouseX, int mouseY) {
        int subW = SUB_WIDTH;
        graphics.fill(subX, subY, subX + subW, subY + subH, 0xF00F172A);
        graphics.renderOutline(subX, subY, subW, subH, 0xFF38BDF8);

        String favName = ViewerEmi.FavoritesSpawner.extractFavoriteName(activeFlyoutFavorite);
        graphics.fill(subX + 1, subY + 1, subX + subW - 1, subY + HEADER_HEIGHT, 0xFF1E293B);
        graphics.fill(subX + 1, subY + HEADER_HEIGHT, subX + subW - 1, subY + HEADER_HEIGHT + 1, 0xFF334155);
        graphics.drawString(font, font.plainSubstrByWidth(favName + " (" + activeFlyoutRecipes.size() + ")", subW - 8), subX + 6, subY + 5, 0xFF38BDF8, false);

        int listY = subY + HEADER_HEIGHT + 2;
        int listH = subH - HEADER_HEIGHT - 4;
        int totalH = activeFlyoutRecipes.size() * SUB_ROW_HEIGHT;
        subScroll.fit(totalH, listH);
        boolean barDragging = scroll.dragging || subScroll.dragging;

        ClientGui.Scissor.enableScissor(graphics, subX, listY, subX + subW, listY + listH);
        ResourceLocation preferredWs = null;
        if (!activeFlyoutFavorite.getEmiStacks().isEmpty() && activeFlyoutFavorite.getEmiStacks().get(0).getItemStack() != null) {
            preferredWs = ForgeRegistries.ITEMS.getKey(activeFlyoutFavorite.getEmiStacks().get(0).getItemStack().getItem());
        }

        for (int i = 0; i < activeFlyoutRecipes.size(); i++) {
            EmiRecipe recipe = activeFlyoutRecipes.get(i);
            int rowY = rowTop(listY, i, SUB_ROW_HEIGHT, subScroll.y);
            if (rowY + SUB_ROW_HEIGHT < listY || rowY > listY + listH) continue;

            boolean mouseOverSubScrollBar = subScroll.max > 0 && mouseX >= subX + subW - SCROLLBAR_HIT_WIDTH;
            boolean rowHover = !barDragging && !mouseOverSubScrollBar
                    && mouseX >= subX + 2 && mouseX <= subX + subW - 2 && mouseY >= rowY && mouseY <= rowY + SUB_ROW_HEIGHT;
            boolean isDefault = isDefaultRecipe(activeFlyoutFavorite, recipe);
            if (rowHover) {
                activePreviewRecipe = recipe;
                activePreviewRowY = rowY;
            }

            int rowBg = rowHover ? 0xFF2A3649 : (isDefault ? 0xFF1A2638 : (i % 2 == 0 ? 0x880F172A : 0x440F172A));
            graphics.fill(subX + 2, rowY, subX + subW - 2, rowY + SUB_ROW_HEIGHT - 1, rowBg);
            if (rowHover || isDefault) {
                graphics.renderOutline(subX + 2, rowY, subW - 4, SUB_ROW_HEIGHT - 1, rowHover ? 0xFFFFD700 : 0xFF38BDF8);
            }

            renderRecipeIcon(graphics, recipe, subX + 5, rowY + 6, preferredWs);
            int textColor = isDefault ? 0xFF38BDF8 : (rowHover ? 0xFFFFD700 : 0xFFFFFFFF);
            graphics.drawString(font, font.plainSubstrByWidth((isDefault ? "★ " : "") + recipeRowName(recipe, preferredWs), subW - 55), subX + 25, rowY + 4, textColor, false);
            graphics.drawString(font, font.plainSubstrByWidth("§7" + workstationName(recipe), subW - 55), subX + 25, rowY + 15, 0xFF94A3B8, false);

            int addBtnX = subX + subW - 24;
            int addBtnY = rowY + 6;
            boolean addHover = !barDragging && mouseX >= addBtnX && mouseX <= addBtnX + 18 && mouseY >= addBtnY && mouseY <= addBtnY + 16;
            graphics.fill(addBtnX, addBtnY, addBtnX + 18, addBtnY + 16, addHover ? 0xFF2B4466 : 0xFF1C2C44);
            graphics.renderOutline(addBtnX, addBtnY, 18, 16, addHover ? 0xFF55AAFF : 0xFF355580);
            graphics.drawCenteredString(font, "➕", addBtnX + 9, addBtnY + 4, 0xFFFFFFFF);
        }
        ClientGui.Scissor.disableScissor(graphics);

        int right = subX + subW;
        boolean barHover = mouseX >= right - SCROLLBAR_HIT_WIDTH && mouseX <= right && mouseY >= listY && mouseY <= listY + listH;
        subScroll.render(graphics, right, listY, listH, totalH, barHover);
    }

    @Override
    public void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        if (!parent.isExpanded() || isDragging) return;
        int screenW = screen.getScreenWidth();
        int screenH = screen.getScreenHeight();

        if (activePreviewRecipe != null && activeFlyoutFavorite != null) {
            ClientSearchPreview.renderEmiPreviewDirect(graphics, activePreviewRecipe, subX() + SUB_WIDTH + 6, activePreviewRowY, mouseX, mouseY, 0, screenW, screenH);
            return;
        }
        if (hoveredFavorite == null) return;
        if (hoveredFavorite.getRecipe() != null) {
            ClientSearchPreview.renderEmiPreviewDirect(graphics, hoveredFavorite.getRecipe(), dockX() + EXPANDED_WIDTH + 6, hoveredFavRowY, mouseX, mouseY, 0, screenW, screenH);
            return;
        }
        List<Component> tooltip = List.of(
                Component.literal("§6⭐ " + ViewerEmi.FavoritesSpawner.extractFavoriteName(hoveredFavorite)),
                Component.literal("§7" + Component.translatable("gui.gtcalcboard.recipes_count", findRecipesForFavorite(hoveredFavorite).size()).getString()),
                Component.literal("§e" + Component.translatable("gui.gtcalcboard.favorites_dock.hover_flyout_hint").getString()),
                Component.literal("§8" + Component.translatable("gui.gtcalcboard.favorites_dock.click_hint").getString()),
                Component.literal("§c" + Component.translatable("gui.gtcalcboard.favorites_dock.remove_hint").getString()));
        ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, tooltip, mouseX, mouseY, screenW, screenH);
    }

    private static void renderFavoriteIcon(GuiGraphics graphics, EmiFavorite fav, int x, int y) {
        if (fav.getRecipe() != null && !fav.getRecipe().getOutputs().isEmpty()) {
            fav.getRecipe().getOutputs().get(0).render(graphics, x, y, 0, EmiIngredient.RENDER_ICON);
        } else if (!fav.getEmiStacks().isEmpty()) {
            fav.getEmiStacks().get(0).render(graphics, x, y, 0, EmiIngredient.RENDER_ICON);
        } else {
            graphics.fill(x, y, x + 16, y + 16, 0xFF4A90E2);
        }
    }

    /** First output, else first input, else the favourited machine, else the category's first machine. */
    private static void renderRecipeIcon(GuiGraphics graphics, EmiRecipe recipe, int x, int y, ResourceLocation preferredWs) {
        if (!recipe.getOutputs().isEmpty() && !recipe.getOutputs().get(0).getEmiStacks().isEmpty()) {
            recipe.getOutputs().get(0).render(graphics, x, y, 0, EmiIngredient.RENDER_ICON);
            return;
        }
        if (!recipe.getInputs().isEmpty() && !recipe.getInputs().get(0).getEmiStacks().isEmpty()) {
            recipe.getInputs().get(0).render(graphics, x, y, 0, EmiIngredient.RENDER_ICON);
            return;
        }
        var item = preferredWs != null ? ForgeRegistries.ITEMS.getValue(preferredWs) : null;
        if (item != null) {
            EmiStack.of(item).render(graphics, x, y, 0, EmiIngredient.RENDER_ICON);
            return;
        }
        var workstations = EmiApi.getRecipeManager().getWorkstations(recipe.getCategory());
        if (workstations != null && !workstations.isEmpty() && !workstations.get(0).getEmiStacks().isEmpty()) {
            workstations.get(0).getEmiStacks().get(0).render(graphics, x, y, 0, EmiIngredient.RENDER_ICON);
            return;
        }
        graphics.fill(x, y, x + 16, y + 16, 0xFF4A90E2);
    }

    private static String recipeRowName(EmiRecipe recipe, ResourceLocation preferredWs) {
        for (List<? extends EmiIngredient> slots : List.of(recipe.getOutputs(), recipe.getInputs())) {
            if (slots.isEmpty()) continue;
            var stacks = slots.get(0).getEmiStacks();
            if (!stacks.isEmpty() && !stacks.get(0).getName().getString().isEmpty()) return stacks.get(0).getName().getString();
        }
        return preferredWs != null ? CoreUtil.RecipeConversion.formatName(preferredWs.getPath()) : workstationName(recipe);
    }

    private static String workstationName(EmiRecipe recipe) {
        EmiRecipeCategory cat = recipe.getCategory();
        if (cat != null) {
            String name = cat.getName().getString();
            if (!name.isEmpty()) return name;
        }
        if (recipe.getId() == null) return "Recipe";
        String path = recipe.getId().getPath();
        return path.contains("/") ? path.substring(0, path.indexOf('/')) : path;
    }

    private static boolean isDefaultRecipe(EmiFavorite fav, EmiRecipe recipe) {
        if (fav == null || fav.getEmiStacks().isEmpty()) return false;
        try {
            EmiRecipe def = BoM.getRecipe(fav.getEmiStacks().get(0));
            return def != null && def.getId() != null && recipe.getId() != null && def.getId().equals(recipe.getId());
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Scroll position of one list and its draggable scroll bar. */
    private static final class Scroll {
        double y;
        double max;
        boolean dragging;
        private double grabOffset;

        void fit(int contentH, int viewH) {
            max = Math.max(0, contentH - viewH);
            y = clamp(y);
        }

        double clamp(double value) {
            return Math.max(0, Math.min(max, value));
        }

        private static int thumbHeight(int listH, int totalH) {
            return Math.max(MIN_SCROLLBAR_HEIGHT, (int) ((float) listH / totalH * listH));
        }

        private int thumbY(int listY, int listH, int thumbH) {
            return (int) (listY + (y / max) * (listH - thumbH));
        }

        /** A press in the bar column left of {@code right}: grab the thumb, or jump so the thumb centres on the mouse. */
        boolean click(double mouseX, double mouseY, int right, int listY, int listH, int totalH) {
            if (max <= 0 || mouseX < right - SCROLLBAR_HIT_WIDTH || mouseX > right || mouseY < listY || mouseY > listY + listH) return false;
            int thumbH = thumbHeight(listH, totalH);
            int thumbY = thumbY(listY, listH, thumbH);
            if (mouseY >= thumbY && mouseY <= thumbY + thumbH) {
                grabOffset = mouseY - thumbY;
            } else {
                y = clamp((mouseY - listY - thumbH / 2.0) / Math.max(1.0, listH - thumbH) * max);
                grabOffset = thumbH / 2.0;
            }
            dragging = true;
            return true;
        }

        void drag(double mouseY, int listY, int listH, int totalH) {
            if (max <= 0) return;
            y = clamp((mouseY - listY - grabOffset) / Math.max(1.0, listH - thumbHeight(listH, totalH)) * max);
        }

        void render(GuiGraphics graphics, int right, int listY, int listH, int totalH, boolean hover) {
            if (max <= 0) return;
            int thumbH = thumbHeight(listH, totalH);
            int thumbY = thumbY(listY, listH, thumbH);
            int trackX = right - SCROLLBAR_TRACK_WIDTH - 1;
            graphics.fill(trackX, listY, trackX + SCROLLBAR_TRACK_WIDTH, listY + listH, 0x44000000);
            graphics.fill(trackX, thumbY, trackX + SCROLLBAR_TRACK_WIDTH, thumbY + thumbH, (dragging || hover) ? 0xFF7DD3FC : 0xFF38BDF8);
        }
    }
}
