package com.gtceu.calcboard;

import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.*;
import dev.emi.emi.api.stack.*;
import dev.emi.emi.bom.BoM;
import dev.emi.emi.runtime.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

/**
 * The left dock's Favorites tab when EMI is loaded: EMI's favourites in a list, a flyout right of the dock with the
 * recipes of a hovered stack favourite, and a recipe preview card beside them. Rows can be clicked or dragged onto the board.
 */
public class ViewerEmiFavorites implements ClientGuiWidgets.FavoritesDockHandler {

    private static final int HEADER_HEIGHT = 18;
    private static final int ROW_HEIGHT = 22;
    private static final int ADD_W = 28;
    private static final int SUB_WIDTH = 185;
    private static final int SUB_ROW_HEIGHT = 28;
    private static final int SCROLLBAR_TRACK_WIDTH = 3;
    private static final int SCROLLBAR_HIT_WIDTH = 6;
    private static final int MIN_SCROLLBAR_HEIGHT = 12;

    private static final Map<EmiFavorite, List<EmiRecipe>> FAVORITE_RECIPES_CACHE = new WeakHashMap<>();

    private final ClientGuiScreen screen;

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

    public ViewerEmiFavorites(ClientGuiScreen screen) {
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
            subScroll.fit(activeFlyoutRecipes.size() * SUB_ROW_HEIGHT, subListH());
        }
    }

    // The list fills the dock's content area; the flyout opens right of the dock.
    private int dockW() { return screen.dock.width() - 1; }
    private int dockY() { return screen.dock.contentTop(); }
    private int listY() { return dockY() + 2; }
    private int listH() { return screen.dock.bottom() - listY() - 2; }
    private int subX() { return screen.dock.width() + 3; }
    private int subH() { return Math.min(260, screen.dock.bottom() - dockY()); }
    private int subListH() { return subH() - HEADER_HEIGHT - 4; }

    @Override
    public void onHidden() {
        closeFlyout();
        scroll.dragging = false;
        subScroll.dragging = false;
        draggingFavorite = null;
        draggingFlyoutRecipe = null;
        isDragging = false;
    }

    private void closeFlyout() {
        activeFlyoutFavorite = null;
        activeFlyoutRecipes = Collections.emptyList();
        subScroll.y = 0;
        subScroll.dragging = false;
        activePreviewRecipe = null;
        hoveredFavorite = null;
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
        return activeFlyoutFavorite != null ? subX() + SUB_WIDTH + 6 : dockW() + 6;
    }

    private int[] previewBounds(EmiRecipe recipe) {
        return ClientSearchPreview.calculateEmiPreviewBounds(recipe, previewAnchorX(), previewRowY(), screen.width, screen.height);
    }

    private Object previewIngredientAt(EmiRecipe recipe, double mouseX, double mouseY) {
        return ClientSearchPreview.getEmiHoveredIngredient(recipe, previewAnchorX(), previewRowY(), (int) mouseX, (int) mouseY, screen.width, screen.height);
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
        EmiRecipe preview = previewRecipe();
        double mouseX = screen.lastMouseX;
        double mouseY = screen.lastMouseY;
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
        int dockW = dockW();
        int dockY = dockY();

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
        int subListY = dockY + HEADER_HEIGHT + 2;
        if (activeFlyoutFavorite != null && !activeFlyoutRecipes.isEmpty()
                && mouseX >= subX && mouseX <= subX + SUB_WIDTH && mouseY >= dockY && mouseY <= dockY + subH()) {
            if (button == 0 && subScroll.click(mouseX, mouseY, subX + SUB_WIDTH, subListY, subListH(), activeFlyoutRecipes.size() * SUB_ROW_HEIGHT)) return true;
            int row = rowAt(mouseX, mouseY, subX, SUB_WIDTH, subListY, subListH(), SUB_ROW_HEIGHT, subScroll.y, activeFlyoutRecipes.size());
            if (row >= 0 && button == 0) {
                EmiRecipe recipe = activeFlyoutRecipes.get(row);
                int addBtnX = subX + SUB_WIDTH - ADD_W - 6;
                int addBtnY = rowTop(subListY, row, SUB_ROW_HEIGHT, subScroll.y) + 6;
                if (mouseX >= addBtnX && mouseX <= addBtnX + ADD_W && mouseY >= addBtnY && mouseY <= addBtnY + 16) {
                    spawnAtCenter(recipe);
                } else {
                    startDrag(null, recipe, mouseX, mouseY);
                }
            }
            return true;
        }

        List<EmiFavorite> favorites = getFavorites();
        if (button == 0 && scroll.click(mouseX, mouseY, dockW, listY, listH, favorites.size() * ROW_HEIGHT)) return true;
        int row = rowAt(mouseX, mouseY, 0, dockW, listY, listH, ROW_HEIGHT, scroll.y, favorites.size());
        if (row < 0 || (button != 0 && button != 1)) return false;
        EmiFavorite fav = favorites.get(row);
        int rowY = rowTop(listY, row, ROW_HEIGHT, scroll.y);
        int removeBtnX = dockW - 17;
        if (button == 1 || (mouseX >= removeBtnX && mouseX <= removeBtnX + 10 && mouseY >= rowY + 5 && mouseY <= rowY + 17)) {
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
            if (activeFlyoutFavorite != null) subScroll.drag(mouseY, dockY() + HEADER_HEIGHT + 2, subListH(), activeFlyoutRecipes.size() * SUB_ROW_HEIGHT);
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
            scroll.dragging = false;
            subScroll.dragging = false;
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
        int dockY = dockY();
        int subX = subX();
        if (activeFlyoutFavorite != null && !activeFlyoutRecipes.isEmpty() && subScroll.max > 0
                && mouseX >= subX && mouseX <= subX + SUB_WIDTH && mouseY >= dockY && mouseY <= dockY + subH()) {
            subScroll.y = subScroll.clamp(subScroll.y - delta * SUB_ROW_HEIGHT);
            return true;
        }
        if (scroll.max > 0 && mouseX >= 0 && mouseX <= dockW() && mouseY >= dockY && mouseY <= screen.dock.bottom()) {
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
        if (screen.dialogManager.isAnyModalOpen() || (activeFlyoutFavorite != null && !favorites.contains(activeFlyoutFavorite))) {
            closeFlyout();
        }

        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 10);

        int dockW = dockW();
        int dockY = dockY();
        int listY = listY();
        int listH = listH();
        int subX = subX();

        // Close the flyout once the mouse leaves the dock, the flyout, the preview card and the gap between them.
        EmiRecipe preview = previewRecipe();
        int[] previewBounds = preview != null ? previewBounds(preview) : null;
        boolean mouseInPreview = inside(previewBounds, mouseX, mouseY);
        int right = activeFlyoutFavorite != null ? subX + SUB_WIDTH : dockW;
        boolean mouseInDockArea = mouseX >= 0 && mouseX <= right && mouseY >= dockY && mouseY <= screen.dock.bottom();
        boolean mouseInBridge = activeFlyoutFavorite != null && previewBounds != null
                && mouseX >= subX + SUB_WIDTH && mouseX <= previewBounds[0]
                && mouseY >= Math.min(dockY, previewBounds[1]) && mouseY <= Math.max(dockY + subH(), previewBounds[1] + previewBounds[3]);
        if (!scroll.dragging && !subScroll.dragging && !isDragging && !mouseInDockArea && !mouseInPreview && !mouseInBridge) {
            closeFlyout();
        }

        if (favorites.isEmpty()) {
            if (loading) {
                drawCenteredLines(graphics, font, Component.translatable("gui.gtcalcboard.favorites_dock.syncing"), listY + 16, ClientGui.Theme.MUTED);
            } else {
                drawCenteredLines(graphics, font, Component.translatable("gui.gtcalcboard.favorites_dock.empty"), listY + 16, ClientGui.Theme.MUTED);
                drawCenteredLines(graphics, font, Component.translatable("gui.gtcalcboard.favorites_dock.empty_hint"), listY + 30, ClientGui.Theme.FAINT);
            }
        } else {
            renderFavoritesList(graphics, font, favorites, listY, listH, mouseInPreview, mouseX, mouseY);
        }

        if (activeFlyoutFavorite != null && !activeFlyoutRecipes.isEmpty()) {
            renderFlyout(graphics, font, subX, dockY, subH(), mouseX, mouseY);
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
        for (FormattedCharSequence line : font.split(text, dockW() - 16)) {
            graphics.drawString(font, line, (dockW() - font.width(line)) / 2, y, color, false);
            y += 11;
        }
    }

    private void renderFavoritesList(GuiGraphics graphics, Font font, List<EmiFavorite> favorites, int listY, int listH,
                                     boolean mouseInPreview, int mouseX, int mouseY) {
        int dockW = dockW();
        int totalH = favorites.size() * ROW_HEIGHT;
        scroll.fit(totalH, listH);
        boolean barDragging = scroll.dragging || subScroll.dragging;

        ClientGui.Scissor.enableScissor(graphics, 0, listY, dockW, listY + listH);
        for (int i = 0; i < favorites.size(); i++) {
            EmiFavorite fav = favorites.get(i);
            int rowY = rowTop(listY, i, ROW_HEIGHT, scroll.y);
            if (rowY + ROW_HEIGHT < listY || rowY > listY + listH) continue;

            boolean isFlyoutActive = activeFlyoutFavorite == fav;
            boolean mouseOverScrollBar = scroll.max > 0 && mouseX >= dockW - SCROLLBAR_HIT_WIDTH;
            boolean rowHover = !barDragging && !mouseOverScrollBar
                    && mouseX >= 2 && mouseX <= dockW - 2 && mouseY >= rowY && mouseY <= rowY + ROW_HEIGHT;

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

            if (rowHover) ClientGui.Theme.hoverBox(graphics, 2, rowY, dockW - 4, ROW_HEIGHT - 1);
            else if (isFlyoutActive) graphics.fill(2, rowY, dockW - 2, rowY + ROW_HEIGHT - 1, ClientGui.Theme.CARD_LINE);

            renderFavoriteIcon(graphics, fav, 6, rowY + 3);
            String name = ViewerEmi.FavoritesSpawner.extractFavoriteName(fav);
            int nameW = dockW - 26 - (rowHover || isFlyoutActive ? 20 : 6);
            graphics.drawString(font, font.plainSubstrByWidth(name, nameW), 26, rowY + 7, ClientGui.Theme.TEXT, false);

            if (rowHover || isFlyoutActive) {
                int removeBtnX = dockW - 17;
                boolean removeHover = !barDragging && mouseX >= removeBtnX && mouseX <= removeBtnX + 10 && mouseY >= rowY + 5 && mouseY <= rowY + 17;
                graphics.drawString(font, "✕", removeBtnX, rowY + 6, removeHover ? ClientGui.Theme.PROBLEM : ClientGui.Theme.FAINT, false);
            }
        }
        graphics.disableScissor();

        boolean barHover = mouseX >= dockW - SCROLLBAR_HIT_WIDTH && mouseX <= dockW && mouseY >= listY && mouseY <= listY + listH;
        scroll.render(graphics, dockW, listY, listH, totalH, barHover);
    }

    /** The recipes of the hovered stack favourite, EMI's default one starred. */
    private void renderFlyout(GuiGraphics graphics, Font font, int subX, int subY, int subH, int mouseX, int mouseY) {
        int subW = SUB_WIDTH;
        graphics.fill(subX, subY, subX + subW, subY + subH, ClientGui.Theme.PANEL);
        graphics.renderOutline(subX, subY, subW, subH, ClientGui.Theme.CARD_LINE);

        String favName = ViewerEmi.FavoritesSpawner.extractFavoriteName(activeFlyoutFavorite);
        String count = String.valueOf(activeFlyoutRecipes.size());
        graphics.fill(subX + 1, subY + 1, subX + subW - 1, subY + HEADER_HEIGHT, ClientGui.Theme.BAR);
        graphics.fill(subX + 1, subY + HEADER_HEIGHT, subX + subW - 1, subY + HEADER_HEIGHT + 1, ClientGui.Theme.LINE);
        String title = font.plainSubstrByWidth(favName, subW - 16 - font.width(count));
        graphics.drawString(font, title, subX + 6, subY + 5, ClientGui.Theme.TEXT, false);
        graphics.drawString(font, count, subX + 10 + font.width(title), subY + 5, ClientGui.Theme.FAINT, false);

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

            if (rowHover) ClientGui.Theme.hoverBox(graphics, subX + 2, rowY, subW - 4, SUB_ROW_HEIGHT - 1);

            renderRecipeIcon(graphics, recipe, subX + 5, rowY + 6, preferredWs);
            int textX = subX + 25;
            int textW = subW - 31 - ADD_W - 6;
            if (isDefault) textX = graphics.drawString(font, "★ ", textX, rowY + 4, ClientGui.Theme.SELECTED, false);
            graphics.drawString(font, font.plainSubstrByWidth(recipeRowName(recipe, preferredWs), subX + 25 + textW - textX), textX, rowY + 4, ClientGui.Theme.TEXT, false);
            graphics.drawString(font, font.plainSubstrByWidth(workstationName(recipe), textW), subX + 25, rowY + 15, ClientGui.Theme.MUTED, false);

            int addBtnX = subX + subW - ADD_W - 6;
            int addBtnY = rowY + 6;
            boolean addHover = !barDragging && mouseX >= addBtnX && mouseX <= addBtnX + ADD_W && mouseY >= addBtnY && mouseY <= addBtnY + 16;
            graphics.fill(addBtnX, addBtnY, addBtnX + ADD_W, addBtnY + 16, addHover ? ClientGui.Theme.CARD_LINE : ClientGui.Theme.CARD);
            graphics.renderOutline(addBtnX, addBtnY, ADD_W, 16, addHover ? ClientGui.Theme.HOVER_LINE : ClientGui.Theme.CARD_LINE);
            graphics.drawCenteredString(font, Component.translatable("gui.gtcalcboard.favorites_dock.add").getString(), addBtnX + ADD_W / 2, addBtnY + 4, ClientGui.Theme.TEXT);
        }
        graphics.disableScissor();

        int right = subX + subW;
        boolean barHover = mouseX >= right - SCROLLBAR_HIT_WIDTH && mouseX <= right && mouseY >= listY && mouseY <= listY + listH;
        subScroll.render(graphics, right, listY, listH, totalH, barHover);
    }

    @Override
    public boolean renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        if (isDragging) return false;
        int screenW = screen.width;
        int screenH = screen.height;
        boolean onFlyout = activeFlyoutFavorite != null && mouseX >= subX() && mouseX <= subX() + SUB_WIDTH && mouseY >= dockY() && mouseY <= dockY() + subH();

        if (activePreviewRecipe != null && activeFlyoutFavorite != null) {
            ClientSearchPreview.renderEmiPreviewDirect(graphics, activePreviewRecipe, subX() + SUB_WIDTH + 6, activePreviewRowY, mouseX, mouseY, 0, screenW, screenH);
            return true;
        }
        if (hoveredFavorite == null) return onFlyout;
        if (hoveredFavorite.getRecipe() != null) {
            ClientSearchPreview.renderEmiPreviewDirect(graphics, hoveredFavorite.getRecipe(), dockW() + 6, hoveredFavRowY, mouseX, mouseY, 0, screenW, screenH);
            return true;
        }
        List<Component> tooltip = new ClientRenderTooltips.Tip()
                .line(ViewerEmi.FavoritesSpawner.extractFavoriteName(hoveredFavorite))
                .line(ClientDialog.text("gui.gtcalcboard.recipes_count", findRecipesForFavorite(hoveredFavorite).size()))
                .hint(ClientDialog.text("gui.gtcalcboard.favorites_dock.hover_flyout_hint"))
                .hint(ClientDialog.text("gui.gtcalcboard.favorites_dock.click_hint"))
                .hint(ClientDialog.text("gui.gtcalcboard.favorites_dock.remove_hint"));
        ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, tooltip, mouseX, mouseY, screenW, screenH);
        return true;
    }

    private static void renderFavoriteIcon(GuiGraphics graphics, EmiFavorite fav, int x, int y) {
        if (fav.getRecipe() != null && !fav.getRecipe().getOutputs().isEmpty()) {
            fav.getRecipe().getOutputs().get(0).render(graphics, x, y, 0, EmiIngredient.RENDER_ICON);
        } else if (!fav.getEmiStacks().isEmpty()) {
            fav.getEmiStacks().get(0).render(graphics, x, y, 0, EmiIngredient.RENDER_ICON);
        } else {
            graphics.fill(x, y, x + 16, y + 16, ClientGui.Theme.INPUT);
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
        graphics.fill(x, y, x + 16, y + 16, ClientGui.Theme.INPUT);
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
            graphics.fill(trackX, listY, trackX + SCROLLBAR_TRACK_WIDTH, listY + listH, ClientGui.Theme.BAR);
            graphics.fill(trackX, thumbY, trackX + SCROLLBAR_TRACK_WIDTH, thumbY + thumbH, (dragging || hover) ? ClientGui.Theme.TEXT : ClientGui.Theme.HOVER_LINE);
        }
    }
}
