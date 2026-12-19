package com.gtceu.calcboard;

import com.gtceu.calcboard.ClientSearch.ParsedQuery;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;

public class ClientSearchDialog implements ClientDialog.Modal {
    private final ClientGuiScreen parent;
    private final EditBox searchBox;

    public static class ContextualWireTarget {
        public final ApiModelNode sourceNode;
        public final int sourcePortIdx;
        public final boolean sourceIsInput;
        public final ApiModelRecipe.Stack sourceStack;
        public final double canvasX;
        public final double canvasY;
        public final boolean shiftAutoRatio;

        public ContextualWireTarget(ApiModelNode sourceNode, int sourcePortIdx, boolean sourceIsInput, ApiModelRecipe.Stack sourceStack, double canvasX, double canvasY, boolean shiftAutoRatio) {
            this.sourceNode = sourceNode;
            this.sourcePortIdx = sourcePortIdx;
            this.sourceIsInput = sourceIsInput;
            this.sourceStack = sourceStack;
            this.canvasX = canvasX;
            this.canvasY = canvasY;
            this.shiftAutoRatio = shiftAutoRatio;
        }
    }

    private final ClientSearch.Query queryEngine = new ClientSearch.Query();
    private boolean showFavoritesOnly = false;
    private final List<ApiModelRecipe.Searchable> filteredRecipes = new ArrayList<>();
    private final ClientSearchFilter filterDialog = new ClientSearchFilter();
    private int scrollOffset = 0;
    private boolean visible = false;
    private boolean hasTargetSpawnPos = false;
    private double targetSpawnCanvasX = 0;
    private double targetSpawnCanvasY = 0;
    private ContextualWireTarget contextualWireTarget = null;
    private ApiModelNode switchTargetNode = null;
    private ApiModelBox targetSharedFrame = null;
    private ApiModelRecipe.Searchable stickyHoverRecipe = null;
    private int stickyHoverRowY = 0;
    private int lastMouseX = 0;
    private int lastMouseY = 0;
    private long lastObservedGlobalVersion = -1;
    private boolean isDraggingScrollBar = false;
    private double dragGrabOffsetY = 0;
    private final Runnable favoritesListener;

    public static void registerFavoritesListener(Runnable listener) {
        ClientSearch.Cache.registerFavoritesListener(listener);
    }

    public static void unregisterFavoritesListener(Runnable listener) {
        ClientSearch.Cache.unregisterFavoritesListener(listener);
    }

    public static void notifyFavoritesChanged() {
        ClientSearch.Cache.notifyFavoritesChanged();
    }

    private static final int BASE_DIALOG_WIDTH = 460;
    private static final int BASE_DIALOG_HEIGHT = 300;
    private static final int ROW_HEIGHT = 32;

    public static int getDialogWidth(int screenWidth) {
        return Math.min(BASE_DIALOG_WIDTH, screenWidth - 24);
    }

    public static int getDialogHeight(int screenHeight) {
        return Math.min(BASE_DIALOG_HEIGHT, screenHeight - 24);
    }

    public record PrefixGuideItem(
            String prefix,
            String labelKey,
            String descKey,
            int color,
            int hoverBg
    ) {}

    public static final List<PrefixGuideItem> PREFIX_ITEMS = List.of(
            new PrefixGuideItem("m:", "gui.gtcalcboard.search.prefix.machine", "gui.gtcalcboard.search.prefix.machine.desc", 0xFF6EE7B7, 0xFF163E32),
            new PrefixGuideItem("@", "gui.gtcalcboard.search.prefix.mod", "gui.gtcalcboard.search.prefix.mod.desc", 0xFF38BDF8, 0xFF1C2C44),
            new PrefixGuideItem("#", "gui.gtcalcboard.search.prefix.tag", "gui.gtcalcboard.search.prefix.tag.desc", 0xFFFBBF24, 0xFF3D351C),
            new PrefixGuideItem("[", "gui.gtcalcboard.search.prefix.category", "gui.gtcalcboard.search.prefix.category.desc", 0xFF4ADE80, 0xFF1B3D26),
            new PrefixGuideItem(">", "gui.gtcalcboard.search.prefix.input", "gui.gtcalcboard.search.prefix.input.desc", 0xFFFB923C, 0xFF3D2C1C),
            new PrefixGuideItem("<", "gui.gtcalcboard.search.prefix.output", "gui.gtcalcboard.search.prefix.output.desc", 0xFFF472B6, 0xFF3D1C34),
            new PrefixGuideItem("!", "gui.gtcalcboard.search.prefix.exclude", "gui.gtcalcboard.search.prefix.exclude.desc", 0xFFF87171, 0xFF3D1C1C),
            new PrefixGuideItem("|", "gui.gtcalcboard.search.prefix.or", "gui.gtcalcboard.search.prefix.or.desc", 0xFFA78BFA, 0xFF2A1C44),
            new PrefixGuideItem("\"", "gui.gtcalcboard.search.prefix.exact", "gui.gtcalcboard.search.prefix.exact.desc", 0xFFE2E8F0, 0xFF282E3B)
    );

    public ClientSearchDialog(ClientGuiScreen parent) {
        this.parent = parent;
        Minecraft mc = Minecraft.getInstance();
        Font font = mc != null ? mc.font : null;
        if (font != null) {
            this.searchBox = new EditBox(font, 0, 0, BASE_DIALOG_WIDTH - 48, 16, Component.translatable("gui.gtcalcboard.search"));
            this.searchBox.setMaxLength(256);
            this.searchBox.setResponder(this::onSearchQueryChanged);
            this.searchBox.setHint(Component.translatable("gui.gtcalcboard.search.search_help"));
        } else {
            this.searchBox = null;
        }

        this.filterDialog.setOnFilterChanged(() -> {
            String query = searchBox != null ? searchBox.getValue() : "";
            updateSearchResults(query);
        });
        this.favoritesListener = () -> {
            if (this.visible) {
                String query = searchBox != null ? searchBox.getValue() : "";
                updateSearchResults(query);
            }
        };
        registerFavoritesListener(this.favoritesListener);
    }

    public static Set<ResourceLocation> getFavoriteRecipeIds() {
        return ClientSearch.Cache.getFavoriteRecipeIds();
    }

    public static boolean isRecipeFavorite(Object recipe) {
        return ClientSearch.Cache.isRecipeFavorite(recipe);
    }

    public static void toggleFavoriteRecipe(Object recipe) {
        ClientSearch.Cache.toggleFavoriteRecipe(recipe);
    }

    public static void clearGlobalCache() {
        ClientSearch.Cache.clearGlobalCache();
    }

    public static void invalidateCache() {
        ClientSearch.Cache.invalidateCache();
    }

    public static boolean isGlobalCached() {
        return ClientSearch.Cache.isGlobalCached();
    }

    public static long getGlobalVersion() {
        return ClientSearch.Cache.getGlobalVersion();
    }

    public static int getCachedRecipeCount() {
        return ClientSearch.Cache.getCachedRecipeCount();
    }

    public static List<ApiModelRecipe.Searchable> getGlobalRecipes() {
        return ClientSearch.Cache.getGlobalRecipes();
    }

    public static ClientSearch.Cache.RecipeLoadingProgress getCachingProgress() {
        return ClientSearch.Cache.getCachingProgress();
    }

    public static boolean isCaching() {
        return ClientSearch.Cache.isCaching();
    }

    public static void ensureGlobalRecipesCachedAsync(Runnable onComplete) {
        ClientSearch.Cache.ensureGlobalRecipesCachedAsync(onComplete);
    }

    public void openForContextualWire(ApiModelNode sourceNode, int sourcePortIdx, boolean sourceIsInput, ApiModelRecipe.Stack sourceStack, double canvasX, double canvasY, boolean shiftAutoRatio) {
        this.contextualWireTarget = new ContextualWireTarget(sourceNode, sourcePortIdx, sourceIsInput, sourceStack, canvasX, canvasY, shiftAutoRatio);
        this.hasTargetSpawnPos = true;
        this.targetSpawnCanvasX = canvasX;
        this.targetSpawnCanvasY = canvasY;
        com.gtceu.calcboard.CalcBoard.LOGGER.info(
                "[GTCalcBoard] [UI] ClientSearchDialog opened (Contextual Drag & Search for stack: '{}', isInput: {}).",
                sourceStack != null ? sourceStack.getDisplayName() : "null", sourceIsInput
        );
        setVisible(true, true, canvasX, canvasY);
    }

    public void openAt(double canvasX, double canvasY) {
        this.contextualWireTarget = null;
        this.hasTargetSpawnPos = true;
        this.targetSpawnCanvasX = canvasX;
        this.targetSpawnCanvasY = canvasY;
        com.gtceu.calcboard.CalcBoard.LOGGER.info("[GTCalcBoard] [UI] ClientSearchDialog opened at canvas pos ({}, {}).", canvasX, canvasY);
        setVisible(true, true, canvasX, canvasY);
    }

    public void open() {
        this.contextualWireTarget = null;
        this.hasTargetSpawnPos = false;
        this.switchTargetNode = null;
        com.gtceu.calcboard.CalcBoard.LOGGER.info("[GTCalcBoard] [UI] ClientSearchDialog opened.");
        setVisible(true, false, 0, 0);
    }

    public String getSearchQuery() {
        return searchBox != null ? searchBox.getValue() : "";
    }

    public void openForSwitch(ApiModelNode targetNode) {
        if (targetNode == null) return;
        this.switchTargetNode = targetNode;
        this.contextualWireTarget = null;
        this.hasTargetSpawnPos = false;
        this.visible = true;
        this.scrollOffset = 0;
        this.stickyHoverRecipe = null;
        this.lastObservedGlobalVersion = ClientSearch.Cache.getGlobalVersion();

        String prefill = "";
        if (targetNode.getMachineIcon() != null) {
            prefill = "m:" + targetNode.getMachineIcon().getPath() + " ";
        } else if (targetNode.getRecipeCategoryId() != null) {
            prefill = "[" + targetNode.getRecipeCategoryId().getPath() + "] ";
        }
        if (searchBox != null) {
            searchBox.setValue(prefill);
            searchBox.setFocused(true);
        }
        ensureGlobalRecipesCachedAsync(() -> {
            if (this.visible) {
                updateSearchResults(getSearchQuery());
            }
        });
        updateSearchResultsSynchronously(prefill);
    }

    public boolean isVisible() {
        return visible;
    }

    public void openForSharedFrame(ApiModelBox frame) {
        openForSharedFrame(frame, null, -1, false, null, false);
    }

    public void openForSharedFrame(ApiModelBox frame, ApiModelNode sourceNode, int sourcePortIdx, boolean sourceIsInput, ApiModelRecipe.Stack sourceStack, boolean shiftAutoRatio) {
        if (frame == null) return;
        this.targetSharedFrame = frame;
        if (sourceNode != null && sourcePortIdx >= 0) {
            this.contextualWireTarget = new ContextualWireTarget(sourceNode, sourcePortIdx, sourceIsInput, sourceStack, 0, 0, shiftAutoRatio);
        } else {
            this.contextualWireTarget = null;
        }
        this.switchTargetNode = null;
        this.hasTargetSpawnPos = false;
        this.visible = true;
        this.scrollOffset = 0;
        this.stickyHoverRecipe = null;
        this.lastObservedGlobalVersion = ClientSearch.Cache.getGlobalVersion();

        String prefill = "";
        ApiModelGraph graph = parent != null ? parent.getGraph() : null;
        ResourceLocation icon = frame.getSharedMachineIcon(graph);
        if (icon != null) {
            prefill = "m:" + icon.getPath() + " ";
        } else {
            ResourceLocation catId = frame.getSharedRecipeCategoryId(graph);
            if (catId != null) {
                prefill = "[" + catId.getPath() + "] ";
            } else if (frame.getTitle() != null && !frame.getTitle().isEmpty()) {
                prefill = "[" + frame.getTitle() + "] ";
            }
        }

        if (searchBox != null) {
            searchBox.setValue(prefill);
            searchBox.setFocused(true);
        }
        ensureGlobalRecipesCachedAsync(() -> {
            if (this.visible) {
                updateSearchResults(getSearchQuery());
            }
        });
        updateSearchResultsSynchronously(prefill);
    }

    public void setVisible(boolean visible, boolean isLeftClick, double canvasX, double canvasY) {
        this.visible = visible;
        if (visible) {
            this.scrollOffset = 0;
            this.hasTargetSpawnPos = isLeftClick;
            this.targetSpawnCanvasX = canvasX;
            this.targetSpawnCanvasY = canvasY;
            this.stickyHoverRecipe = null;
            this.lastObservedGlobalVersion = ClientSearch.Cache.getGlobalVersion();
            if (searchBox != null) {
                searchBox.setValue("");
                searchBox.setFocused(true);
            }
            ensureGlobalRecipesCachedAsync(() -> {
                if (this.visible) {
                    updateSearchResults(getSearchQuery());
                }
            });
            updateSearchResultsSynchronously("");
        } else {
            this.contextualWireTarget = null;
            this.switchTargetNode = null;
            this.targetSharedFrame = null;
            this.stickyHoverRecipe = null;
            this.isDraggingScrollBar = false;
        }
    }

    public void setVisible(boolean visible) {
        setVisible(visible, false, 0, 0);
    }

    @Override
    public void close() {
        setVisible(false);
    }

    @Override
    public void renderModal(ClientDialog.ModalContext context) {
        render(context.graphics(), context.screenWidth(), context.screenHeight(), context.mouseX(), context.mouseY());
    }

    private void onSearchQueryChanged(String query) {
        scrollOffset = 0;
        queryEngine.scheduleSearch(query, contextualWireTarget, showFavoritesOnly, results -> {
            this.filteredRecipes.clear();
            this.filteredRecipes.addAll(results);
        });
    }

    public static List<ApiModelRecipe.Searchable> getTutorialDummyRecipes() {
        return ClientSearch.Query.getTutorialDummyRecipes();
    }

    private void updateSearchResults(String query) {
        onSearchQueryChanged(query);
    }

    private void updateSearchResultsSynchronously(String query) {
        List<ApiModelRecipe.Searchable> results = queryEngine.computeSearchResults(query, contextualWireTarget, showFavoritesOnly);
        filteredRecipes.clear();
        filteredRecipes.addAll(results);
    }

    public void render(GuiGraphics graphics, int screenWidth, int screenHeight, int mouseX, int mouseY) {
        if (!visible) return;

        // Auto-retry trigger if EMI was not yet ready when opened
        if (!ClientSearch.Cache.isGlobalCached() && !ClientSearch.Cache.isCaching()) {
            ensureGlobalRecipesCachedAsync(() -> {
                if (this.visible) {
                    updateSearchResults(getSearchQuery());
                }
            });
        }

        // Auto-refresh when background indexing completes or global recipe cache is updated
        long currentGlobalVer = ClientSearch.Cache.getGlobalVersion();
        if (currentGlobalVer != lastObservedGlobalVersion) {
            lastObservedGlobalVersion = currentGlobalVer;
            updateSearchResults(getSearchQuery());
        }

        this.lastMouseX = mouseX;
        this.lastMouseY = mouseY;

        Renderer.render(this, graphics, screenWidth, screenHeight, mouseX, mouseY);
    }

    public ClientGuiScreen getParent() {
        return parent;
    }

    public EditBox getSearchBox() {
        return searchBox;
    }

    @Override
    public GuiEventListener getFocusedWidget() {
        if (filterDialog != null && filterDialog.isVisible()) {
            EditBox fb = filterDialog.getSearchBox();
            if (fb != null && fb.isFocused() && fb.isVisible()) {
                return fb;
            }
        }
        if (searchBox != null && searchBox.isFocused() && searchBox.isVisible()) {
            return searchBox;
        }
        return null;
    }

    public List<ApiModelRecipe.Searchable> getFilteredRecipes() {
        return filteredRecipes;
    }

    public boolean isShowFavoritesOnly() {
        return showFavoritesOnly;
    }

    public ClientSearchFilter getFilterDialog() {
        return filterDialog;
    }

    public ApiModelNode getSwitchTargetNode() {
        return switchTargetNode;
    }

    public ContextualWireTarget getContextualWireTarget() {
        return contextualWireTarget;
    }

    public ApiModelRecipe.Searchable getStickyHoverRecipe() {
        return stickyHoverRecipe;
    }

    public void setStickyHoverRecipe(ApiModelRecipe.Searchable stickyHoverRecipe) {
        this.stickyHoverRecipe = stickyHoverRecipe;
    }

    public int getStickyHoverRowY() {
        return stickyHoverRowY;
    }

    public void setStickyHoverRowY(int stickyHoverRowY) {
        this.stickyHoverRowY = stickyHoverRowY;
    }

    public ClientSearch.Query getQueryEngine() {
        return queryEngine;
    }

    private boolean handlePrefixSidePanelClick(double mouseX, double mouseY, int sideX, int y, int sideW, int dialogH) {
        if (mouseX < sideX || mouseX > sideX + sideW || mouseY < y || mouseY > y + dialogH) {
            return false;
        }

        int itemW = sideW - 12;
        int itemSpacing = Math.min(28, (dialogH - 32) / Math.max(1, PREFIX_ITEMS.size()));
        int itemH = Math.min(24, itemSpacing - 2);
        for (int i = 0; i < PREFIX_ITEMS.size(); i++) {
            int itemY = y + 28 + i * itemSpacing;
            if (mouseX >= sideX + 6 && mouseX <= sideX + 6 + itemW && mouseY >= itemY && mouseY <= itemY + itemH) {
                appendSearchPrefix(PREFIX_ITEMS.get(i).prefix());
                return true;
            }
        }
        return true;
    }

    private void appendSearchPrefix(String prefix) {
        if (searchBox != null) {
            String current = searchBox.getValue();
            String spacePrefix = (!current.isEmpty() && !current.endsWith(" ")) ? " " : "";
            searchBox.setValue(current + spacePrefix + prefix);
            searchBox.setFocused(true);
            searchBox.setCursorPosition(searchBox.getValue().length());
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getSoundManager() != null) {
            mc.getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.2F)
            );
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return mouseClicked(mouseX, mouseY, button, parent.width, parent.height);
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
        if (!visible) return false;

        if (filterDialog.isVisible()) {
            return filterDialog.mouseClicked(mouseX, mouseY, button, screenWidth, screenHeight);
        }

        int dialogW = getDialogWidth(screenWidth);
        int dialogH = getDialogHeight(screenHeight);
        int sideW = 104;
        int gap = 6;
        boolean hasSideSpace = screenWidth >= (dialogW + sideW + gap + 16);
        int totalW = hasSideSpace ? (dialogW + sideW + gap) : dialogW;
        int startX = (screenWidth - totalW) / 2;
        int sideX = hasSideSpace ? startX : -1000;
        int x = hasSideSpace ? (startX + sideW + gap) : startX;
        int y = (screenHeight - dialogH) / 2;

        // Side panel click handling
        if (hasSideSpace && handlePrefixSidePanelClick(mouseX, mouseY, sideX, y, sideW, dialogH)) {
            return true;
        }

        // If mouse is inside the sticky preview card on the right
        if (stickyHoverRecipe != null) {
            int[] bounds = ClientSearchPreview.calculatePreviewBounds(stickyHoverRecipe, x, y, dialogW, dialogH, stickyHoverRowY, screenWidth, screenHeight);
            if (bounds != null && mouseX >= bounds[0] && mouseX <= bounds[0] + bounds[2] && mouseY >= bounds[1] && mouseY <= bounds[1] + bounds[3]) {
                var hoveredIngredient = ClientSearchPreview.getHoveredIngredient(stickyHoverRecipe, x, y, dialogW, dialogH, stickyHoverRowY, (int) mouseX, (int) mouseY, screenWidth, screenHeight);
                handlePreviewCardClick(hoveredIngredient, button);
                return true;
            }
        }

        // Click outside closes dialog
        if (mouseX < x || mouseX > x + dialogW || mouseY < y || mouseY > y + dialogH) {
            setVisible(false);
            return true;
        }

        // Close [X]
        int closeX = x + dialogW - 18;
        int closeY = y + 6;
        if (mouseX >= closeX && mouseX <= closeX + 12 && mouseY >= closeY && mouseY <= closeY + 12) {
            setVisible(false);
            return true;
        }

        // Top action buttons
        int btnW = 20;
        int btnH = 16;
        int filterBtnX = x + dialogW - 12 - btnW;
        int favBtnX = filterBtnX - btnW - 3;
        int helpBtnX = favBtnX - btnW - 3;
        int btnY = y + 30;

        // Help button [?] -> Open Chapter 2 of Guidebook
        if (mouseX >= helpBtnX && mouseX <= helpBtnX + btnW && mouseY >= btnY && mouseY <= btnY + btnH) {
            Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F)
            );
            setVisible(false);
            if (parent != null && parent.getGuideDialog() != null) {
                parent.getGuideDialog().openCategory(ClientTutorialUi.Guide.GuideCategory.SEARCH);
            }
            return true;
        }

        // Favorites toggle button [⭐]
        if (mouseX >= favBtnX && mouseX <= favBtnX + btnW && mouseY >= btnY && mouseY <= btnY + btnH) {
            showFavoritesOnly = !showFavoritesOnly;
            updateSearchResultsSynchronously(getSearchQuery());
            Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), showFavoritesOnly ? 1.4F : 1.0F)
            );
            return true;
        }

        // Filter button [⚙]
        if (mouseX >= filterBtnX && mouseX <= filterBtnX + btnW && mouseY >= btnY && mouseY <= btnY + btnH) {
            filterDialog.updateCategories(ClientSearch.discoverCategories(ClientSearch.Cache.getGlobalRecipes()));
            filterDialog.setVisible(true);
            return true;
        }

        // Search Box click
        int topBtnW = 20;
        int searchBoxW = dialogW - 24 - (topBtnW * 3) - 9;
        int searchBoxX = x + 12;
        int searchBoxY = y + 30;
        int searchBoxH = 16;
        if (searchBox != null) {
            if (mouseX >= searchBoxX && mouseX <= searchBoxX + searchBoxW && mouseY >= searchBoxY && mouseY <= searchBoxY + searchBoxH) {
                searchBox.setFocused(true);
                searchBox.mouseClicked(mouseX, mouseY, button);
                return true;
            }
        }

        // Click anywhere on a row in the list to select & add that recipe
        int listX = x + 12;
        int listY = y + 52;
        int listW = dialogW - 24;
        int listH = dialogH - 60;
        int visibleRows = Math.max(1, listH / ROW_HEIGHT);
        int maxScroll = Math.max(0, filteredRecipes.size() - visibleRows);

        // Scrollbar track / thumb click check
        if (maxScroll > 0 && button == 0) {
            int scrollTrackH = listH - 4;
            int barH = Math.max(16, (int) ((double) visibleRows / filteredRecipes.size() * scrollTrackH));
            int barY = listY + 2 + (int) ((double) scrollOffset / maxScroll * (scrollTrackH - barH));
            int barX = listX + listW - 4;

            if (mouseX >= barX - 4 && mouseX <= barX + 8 && mouseY >= listY + 2 && mouseY <= listY + 2 + scrollTrackH) {
                if (mouseY >= barY && mouseY <= barY + barH) {
                    isDraggingScrollBar = true;
                    dragGrabOffsetY = mouseY - barY;
                } else {
                    double relativeY = mouseY - (listY + 2) - barH / 2.0;
                    double ratio = relativeY / Math.max(1.0, scrollTrackH - barH);
                    scrollOffset = Math.max(0, Math.min(maxScroll, (int) Math.round(ratio * maxScroll)));
                    isDraggingScrollBar = true;
                    dragGrabOffsetY = barH / 2.0;
                }
                return true;
            }
        }

        for (int i = 0; i < visibleRows; i++) {
            int index = scrollOffset + i;
            if (index >= filteredRecipes.size()) break;

            int rowY = listY + i * ROW_HEIGHT;
            if (mouseX >= listX && mouseX <= listX + listW && mouseY >= rowY && mouseY <= rowY + ROW_HEIGHT) {
                ApiModelRecipe.Searchable sr = filteredRecipes.get(index);
                return handleRecipeRowClick(sr, rowY, mouseX, mouseY, button, listX, listW, screenWidth, screenHeight);
            }
        }

        return true;
    }

    private boolean handleRecipeRowClick(ApiModelRecipe.Searchable sr, int rowY, double mouseX, double mouseY, int button, int listX, int listW, int screenWidth, int screenHeight) {
        int rowBtnW = 44;
        int btnX = listX + listW - rowBtnW - 6;
        int favStarX = btnX - 20;
        int favStarW = 16;
        int favStarY = rowY + 7;
        int favStarH = 18;

        boolean isStarClicked = button == 0 && mouseX >= favStarX && mouseX <= favStarX + favStarW && mouseY >= favStarY && mouseY <= favStarY + favStarH;
        if (isStarClicked || button == 1) {
            return toggleFavorite(sr);
        }

        if (button == 0) {
            return handleRowLeftClick(sr, screenWidth, screenHeight);
        }
        return false;
    }

    private boolean toggleFavorite(ApiModelRecipe.Searchable sr) {
        if (sr.recipe() == null) {
            return false;
        }
        toggleFavoriteRecipe(sr.recipe());
        updateSearchResultsSynchronously(getSearchQuery());
        Minecraft.getInstance().getSoundManager().play(
            SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.2F)
        );
        return true;
    }

    private boolean handleRowLeftClick(ApiModelRecipe.Searchable sr, int screenWidth, int screenHeight) {
        if (switchTargetNode != null) {
            ApiModelNode template = com.gtceu.calcboard.Integration.getActiveAdapter().convertToNode(sr.recipe());
            if (template != null && parent != null) {
                parent.switchNodeRecipe(switchTargetNode, template);
                Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.1F)
                );
            }
            setVisible(false);
            return true;
        }
        if (targetSharedFrame != null) {
            return addRecipeToSharedFrame(sr);
        }
        addRecipeAt(sr, screenWidth, screenHeight);
        return true;
    }

    public void addRecipeAt(ApiModelRecipe.Searchable sr, int screenWidth, int screenHeight) {
        Spawner.spawnRecipeAt(this, sr, screenWidth, screenHeight, parent, contextualWireTarget, hasTargetSpawnPos, targetSpawnCanvasX, targetSpawnCanvasY);
    }

    private boolean addRecipeToSharedFrame(ApiModelRecipe.Searchable sr) {
        ApiModelNode template = com.gtceu.calcboard.Integration.getActiveAdapter().convertToNode(sr.recipe());
        if (template != null && parent != null && parent.getGraph() != null) {
            ApiModelGraph graph = parent.getGraph();
            graph.addNode(template);
            targetSharedFrame.addRecipeInline(template, graph);
            double assignedCount = template.getMachineCount();
            parent.recordCommand(new ApiHistoryCommands.AddRecipeToSharedFrame(targetSharedFrame.getId(), template, assignedCount, "Add Recipe to Shared Frame"));
            if (contextualWireTarget != null) {
                Spawner.linkContextualWire(parent, contextualWireTarget, template);
                clearContextualWireTarget();
            }
            parent.rebuildWidgets();
            parent.markSummaryDirty();
            if (parent.getWireRenderer() != null) {
                parent.getWireRenderer().markDirty();
            }
            Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.1F)
            );
        }
        setVisible(false);
        return true;
    }

    public void clearContextualWireTarget() {
        this.contextualWireTarget = null;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!visible) return false;
        if (filterDialog.isVisible()) {
            return filterDialog.mouseScrolled(mouseX, mouseY, delta, parent.width, parent.height);
        }
        int dialogH = getDialogHeight(parent.height);
        int listH = dialogH - 60;
        int visibleRows = Math.max(1, listH / ROW_HEIGHT);
        int maxScroll = Math.max(0, filteredRecipes.size() - visibleRows);
        if (maxScroll > 0) {
            scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset - (int) Math.signum(delta) * 2));
        }
        return true;
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!visible) return false;
        if (filterDialog.isVisible()) {
            return filterDialog.keyPressed(keyCode, scanCode, modifiers);
        }
        if (keyCode == 256) { // Escape closes search dialog
            setVisible(false);
            return true;
        }
        if (keyCode == 257 || keyCode == 335) { // Enter or Numpad Enter adds top recipe
            if (!filteredRecipes.isEmpty()) {
                addRecipeAt(filteredRecipes.get(0), parent.width, parent.height);
                return true;
            }
        }
        // R / U recipe lookup over preview card ingredient
        if ((keyCode == 82 || keyCode == 85) && stickyHoverRecipe != null) { // R or U
            int dialogW = getDialogWidth(parent.width);
            int dialogH = getDialogHeight(parent.height);
            int sideW = 104;
            int gap = 6;
            boolean hasSideSpace = parent.width >= (dialogW + sideW + gap + 16);
            int totalW = hasSideSpace ? (dialogW + sideW + gap) : dialogW;
            int startX = (parent.width - totalW) / 2;
            int x = hasSideSpace ? (startX + sideW + gap) : startX;
            int y = (parent.height - dialogH) / 2;

            var hoveredIngredient = ClientSearchPreview.getHoveredIngredient(stickyHoverRecipe, x, y, dialogW, dialogH, stickyHoverRowY, lastMouseX, lastMouseY, parent.width, parent.height);
            if (hoveredIngredient != null) {
                if (com.gtceu.calcboard.Integration.getActiveAdapter().handleHoveredIngredientLookup(hoveredIngredient, keyCode == 82)) {
                    return true;
                }
            }
        }
        if (searchBox != null) {
            searchBox.keyPressed(keyCode, scanCode, modifiers);
        }
        return true;
    }

    public boolean charTyped(char codePoint, int modifiers) {
        if (!visible) return false;
        if (filterDialog.isVisible()) {
            return filterDialog.charTyped(codePoint, modifiers);
        }
        return searchBox != null && searchBox.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY, int screenWidth, int screenHeight) {
        if (!visible || !isDraggingScrollBar || button != 0) return false;

        int dialogH = getDialogHeight(screenHeight);
        int listH = dialogH - 60;
        int visibleRows = Math.max(1, listH / ROW_HEIGHT);
        int maxScroll = Math.max(0, filteredRecipes.size() - visibleRows);
        if (maxScroll <= 0) return false;

        int y = (screenHeight - dialogH) / 2;
        int listY = y + 52;
        int scrollTrackH = listH - 4;
        int barH = Math.max(16, (int) ((double) visibleRows / filteredRecipes.size() * scrollTrackH));

        double relativeY = mouseY - (listY + 2) - dragGrabOffsetY;
        double ratio = relativeY / Math.max(1.0, scrollTrackH - barH);
        scrollOffset = Math.max(0, Math.min(maxScroll, (int) Math.round(ratio * maxScroll)));
        return true;
    }

    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return mouseDragged(mouseX, mouseY, button, dragX, dragY, parent != null ? parent.width : 800, parent != null ? parent.height : 600);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (isDraggingScrollBar && button == 0) {
            isDraggingScrollBar = false;
            return true;
        }
        return false;
    }

    public boolean isDraggingScrollBar() {
        return isDraggingScrollBar;
    }

    public int getScrollOffset() {
        return scrollOffset;
    }

    public void setScrollOffset(int scrollOffset) {
        this.scrollOffset = scrollOffset;
    }

    public void setFilteredRecipesForTesting(List<ApiModelRecipe.Searchable> recipes) {
        this.filteredRecipes.clear();
        if (recipes != null) {
            this.filteredRecipes.addAll(recipes);
        }
    }

    public void destroy() {
        unregisterFavoritesListener(this.favoritesListener);
    }

    private boolean handlePreviewCardClick(Object hoveredIngredient, int button) {
        if (hoveredIngredient == null) return false;
        var adapter = com.gtceu.calcboard.Integration.getActiveAdapter();
        if (button == 0) {
            return adapter.handleHoveredIngredientClick(hoveredIngredient, searchBox);
        }
        if (button == 1) {
            return adapter.handleHoveredIngredientLookup(hoveredIngredient, false);
        }
        return false;
    }

    static String resolveGenerationInfo(ApiModelRecipe.Searchable sr) {
        ApiModelNode rn = null;
        if (sr.recipe() instanceof ApiModelNode directNode) {
            rn = directNode;
        } else if (sr.recipe() instanceof java.util.function.Supplier<?> supp) {
            Object obj = supp.get();
            if (obj instanceof ApiModelNode suppliedNode) {
                rn = suppliedNode;
            }
        }
        if (rn != null && rn.isGenerator()) {
            String unit = (rn.getEnergyType() != null) ? rn.getEnergyType().getUnitLabel() : "EU";
            String rate = com.gtceu.calcboard.ClientGuiFormat.formatRate(rn.getBaseEUt(), false);
            return "§a(+" + rate + " " + unit + ")";
        }
        return null;
    }

    public static final class Renderer {

        public static final int ROW_HEIGHT = 32;

        private Renderer() {}

        public static void render(ClientSearchDialog dialog, GuiGraphics graphics, int screenWidth, int screenHeight, int mouseX, int mouseY) {
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 600);

            Font font = Minecraft.getInstance().font;
            int dialogW = ClientSearchDialog.getDialogWidth(screenWidth);
            int dialogH = ClientSearchDialog.getDialogHeight(screenHeight);
            int sideW = 104;
            int gap = 6;
            boolean hasSideSpace = screenWidth >= (dialogW + sideW + gap + 16);
            int totalW = hasSideSpace ? (dialogW + sideW + gap) : dialogW;
            int startX = (screenWidth - totalW) / 2;
            int sideX = hasSideSpace ? startX : -1000;
            int x = hasSideSpace ? (startX + sideW + gap) : startX;
            int y = (screenHeight - dialogH) / 2;

            graphics.fill(0, 0, screenWidth, screenHeight, 0xCC000000);

            if (hasSideSpace) {
                renderPrefixSidePanel(dialog, graphics, font, sideX, y, sideW, dialogH, mouseX, mouseY);
            }

            graphics.fill(x, y, x + dialogW, y + dialogH, 0xFF1E222B);
            graphics.renderOutline(x, y, dialogW, dialogH, 0xFF4A90E2);

            renderHeader(dialog, graphics, font, x, y, dialogW, mouseX, mouseY);
            renderTopControls(dialog, graphics, font, x, y, dialogW, mouseX, mouseY, screenWidth, screenHeight);
            renderListArea(dialog, graphics, font, x, y, dialogW, dialogH, mouseX, mouseY, screenWidth, screenHeight);

            graphics.pose().popPose();

            if (dialog.getFilterDialog().isVisible()) {
                dialog.getFilterDialog().render(graphics, mouseX, mouseY, screenWidth, screenHeight);
            }
        }

        private static void renderHeader(ClientSearchDialog dialog, GuiGraphics graphics, Font font, int x, int y, int dialogW, int mouseX, int mouseY) {
            graphics.fill(x, y, x + dialogW, y + 24, 0xFF282E3B);
            String headerTitle = resolveHeaderTitle(dialog);
            graphics.drawString(font, font.plainSubstrByWidth(headerTitle, dialogW - 36), x + 10, y + 8, 0xFFFFFFFF, false);

            int closeX = x + dialogW - 18;
            int closeY = y + 6;
            boolean closeHover = mouseX >= closeX && mouseX <= closeX + 12 && mouseY >= closeY && mouseY <= closeY + 12;
            graphics.drawString(font, "✕", closeX, closeY, closeHover ? 0xFFFF5555 : 0xFFAAAAAA, false);
        }

        private static String resolveHeaderTitle(ClientSearchDialog dialog) {
            if (dialog.getSwitchTargetNode() != null) {
                return "§e⟲ " + Component.translatable("gui.gtcalcboard.switch_recipe.title", dialog.getSwitchTargetNode().getName()).getString();
            }
            var target = dialog.getContextualWireTarget();
            if (target != null) {
                String stackName = target.sourceStack != null ? target.sourceStack.getDisplayName() : "Item";
                return !target.sourceIsInput
                        ? "§6➔ " + Component.translatable("gui.gtcalcboard.search.consumers_for", stackName).getString()
                        : "§a➔ " + Component.translatable("gui.gtcalcboard.search.producers_for", stackName).getString();
            }
            return "§6➕ " + Component.translatable("gui.gtcalcboard.add_recipe").getString();
        }

        private static void renderTopControls(ClientSearchDialog dialog, GuiGraphics graphics, Font font, int x, int y, int dialogW, int mouseX, int mouseY, int screenWidth, int screenHeight) {
            int topBtnW = 20;
            int topBtnH = 16;
            int filterBtnX = x + dialogW - 12 - topBtnW;
            int favBtnX = filterBtnX - topBtnW - 3;
            int helpBtnX = favBtnX - topBtnW - 3;
            int searchBoxW = dialogW - 24 - (topBtnW * 3) - 9;

            if (dialog.getSearchBox() != null) {
                dialog.getSearchBox().setX(x + 12);
                dialog.getSearchBox().setY(y + 30);
                dialog.getSearchBox().setWidth(searchBoxW);
                dialog.getSearchBox().render(graphics, mouseX, mouseY, 0);
            }

            renderHelpButton(dialog, graphics, font, helpBtnX, y + 30, topBtnW, topBtnH, mouseX, mouseY, screenWidth, screenHeight);
            renderFavoritesButton(dialog, graphics, font, favBtnX, y + 30, topBtnW, topBtnH, mouseX, mouseY, screenWidth, screenHeight);
            renderFilterButton(dialog, graphics, font, filterBtnX, y + 30, topBtnW, topBtnH, mouseX, mouseY, screenWidth, screenHeight);
        }

        private static void renderHelpButton(ClientSearchDialog dialog, GuiGraphics graphics, Font font, int btnX, int btnY, int btnW, int btnH, int mouseX, int mouseY, int sw, int sh) {
            boolean helpHover = mouseX >= btnX && mouseX <= btnX + btnW && mouseY >= btnY && mouseY <= btnY + btnH;
            graphics.fill(btnX, btnY, btnX + btnW, btnY + btnH, helpHover ? 0xFF334155 : 0xFF1E293B);
            graphics.renderOutline(btnX, btnY, btnW, btnH, helpHover ? 0xFFF59E0B : 0xFF475569);
            graphics.drawCenteredString(font, "?", btnX + btnW / 2, btnY + 4, helpHover ? 0xFFFBBF24 : 0xFF94A3B8);

            if (helpHover && !dialog.getFilterDialog().isVisible()) {
                String raw = Component.translatable("gui.gtcalcboard.search.help_tooltip").getString();
                if (raw.contains("\n")) {
                    List<Component> lines = Arrays.stream(raw.split("\n")).<Component>map(Component::literal).toList();
                    ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, lines, mouseX, mouseY, sw, sh);
                } else {
                    ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable("gui.gtcalcboard.search.help_tooltip"), mouseX, mouseY, sw, sh);
                }
            }
        }

        private static void renderFavoritesButton(ClientSearchDialog dialog, GuiGraphics graphics, Font font, int btnX, int btnY, int btnW, int btnH, int mouseX, int mouseY, int sw, int sh) {
            boolean favHover = mouseX >= btnX && mouseX <= btnX + btnW && mouseY >= btnY && mouseY <= btnY + btnH;
            boolean favOnly = dialog.isShowFavoritesOnly();
            graphics.fill(btnX, btnY, btnX + btnW, btnY + btnH, favHover ? 0xFF3D3A20 : (favOnly ? 0xFF353018 : 0xFF1E293B));
            graphics.renderOutline(btnX, btnY, btnW, btnH, favOnly ? 0xFFFFD700 : (favHover ? 0xFF94A3B8 : 0xFF475569));
            graphics.drawCenteredString(font, favOnly ? "⭐" : "☆", btnX + btnW / 2, btnY + 4, favOnly ? 0xFFFFD700 : 0xFF94A3B8);

            if (favHover && !dialog.getFilterDialog().isVisible()) {
                ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable("gui.gtcalcboard.filter.favorites_tooltip"), mouseX, mouseY, sw, sh);
            }
        }

        private static void renderFilterButton(ClientSearchDialog dialog, GuiGraphics graphics, Font font, int btnX, int btnY, int btnW, int btnH, int mouseX, int mouseY, int sw, int sh) {
            boolean filterHover = mouseX >= btnX && mouseX <= btnX + btnW && mouseY >= btnY && mouseY <= btnY + btnH;
            boolean filterActive = !ClientSearchFilter.Config.getInstance().getExcludedCategories().isEmpty();
            graphics.fill(btnX, btnY, btnX + btnW, btnY + btnH, filterHover ? 0xFF334155 : (filterActive ? 0xFF2A3649 : 0xFF1E293B));
            graphics.renderOutline(btnX, btnY, btnW, btnH, filterActive ? 0xFF38BDF8 : 0xFF475569);
            graphics.drawCenteredString(font, "⚙", btnX + btnW / 2, btnY + 4, filterActive ? 0xFF38BDF8 : 0xFF94A3B8);

            if (filterHover && !dialog.getFilterDialog().isVisible()) {
                String raw = Component.translatable("gui.gtcalcboard.filter.btn_tooltip").getString();
                if (raw.contains("\n")) {
                    List<Component> lines = Arrays.stream(raw.split("\n")).<Component>map(Component::literal).toList();
                    ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, lines, mouseX, mouseY, sw, sh);
                } else {
                    ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable("gui.gtcalcboard.filter.btn_tooltip"), mouseX, mouseY, sw, sh);
                }
            }
        }

        private static void renderListArea(ClientSearchDialog dialog, GuiGraphics graphics, Font font, int x, int y, int dialogW, int dialogH, int mouseX, int mouseY, int sw, int sh) {
            int listX = x + 12;
            int listY = y + 52;
            int listW = dialogW - 24;
            int listH = dialogH - 60;

            graphics.fill(listX, listY, listX + listW, listY + listH, 0xFF14171E);
            graphics.renderOutline(listX, listY, listW, listH, 0xFF3D4455);

            int visibleRows = Math.max(1, listH / ROW_HEIGHT);
            List<ApiModelRecipe.Searchable> filteredRecipes = dialog.getFilteredRecipes();
            int maxScroll = Math.max(0, filteredRecipes.size() - visibleRows);
            int scrollOffset = Math.max(0, Math.min(dialog.getScrollOffset(), maxScroll));
            dialog.setScrollOffset(scrollOffset);

            if (filteredRecipes.isEmpty()) {
                renderEmptyOrLoadingList(graphics, font, listX, listY, listW, listH);
            } else {
                renderRecipeRows(dialog, graphics, font, listX, listY, listW, visibleRows, scrollOffset, mouseX, mouseY);
                if (filteredRecipes.size() > visibleRows) {
                    renderScrollbar(dialog, graphics, listX, listY, listW, listH, visibleRows, maxScroll, scrollOffset, mouseX, mouseY);
                }
            }

            updateStickyHover(dialog, x, y, dialogW, dialogH, mouseX, mouseY, sw, sh);
            if (dialog.getStickyHoverRecipe() != null && !dialog.getFilterDialog().isVisible()) {
                ClientSearchPreview.renderPreview(graphics, dialog.getStickyHoverRecipe(), x, y, dialogW, dialogH, dialog.getStickyHoverRowY(), mouseX, mouseY, 0, sw, sh);
            }
        }

        private static void renderEmptyOrLoadingList(GuiGraphics graphics, Font font, int listX, int listY, int listW, int listH) {
            boolean isLoading = ClientSearch.Cache.getCachedRecipeCount() == 0 || !ClientSearch.Cache.isGlobalCached();
            if (isLoading) {
                renderLoadingProgressBar(graphics, font, listX, listY, listW, listH);
            } else {
                String emptyMsg = "§7" + Component.translatable("gui.gtcalcboard.no_matching_recipes").getString();
                graphics.drawCenteredString(font, emptyMsg, listX + listW / 2, listY + listH / 2 - 4, 0xFF888888);
            }
        }

        private static void renderLoadingProgressBar(GuiGraphics graphics, Font font, int listX, int listY, int listW, int listH) {
            long animDots = (System.currentTimeMillis() / 400L) % 4;
            String dots = ".".repeat((int) animDots);
            var progress = ClientSearch.Cache.getCachingProgress();
            String phaseText = Component.translatable(progress.phaseKey()).getString();
            String phaseTitle = "§e⏳ " + Component.translatable("gui.gtcalcboard.loading_recipes_phase",
                    progress.currentPhase(), progress.totalPhases(), phaseText).getString() + dots;

            int centerY = listY + (listH / 2);
            graphics.drawCenteredString(font, phaseTitle, listX + listW / 2, centerY - 20, 0xFFE0C040);

            int barW = Math.min(220, listW - 40);
            int barH = 6;
            int barX = (listX + listW / 2) - (barW / 2);
            int barY = centerY - 4;

            graphics.fill(barX, barY, barX + barW, barY + barH, 0xFF222733);
            graphics.renderOutline(barX, barY, barW, barH, 0xFF3D4659);

            float fillRatio = Math.max(0.15f, (float) progress.currentPhase() / (float) progress.totalPhases());
            int fillW = (int) (barW * fillRatio);
            graphics.fill(barX + 1, barY + 1, barX + fillW - 1, barY + barH - 1, 0xFF4A90E2);

            if (progress.detail() != null && !progress.detail().isEmpty()) {
                graphics.drawCenteredString(font, "§7" + progress.detail(), listX + listW / 2, centerY + 8, 0xFFAAAAAA);
            }
            String hint = "§8" + Component.translatable("gui.gtcalcboard.loading_recipe_phase_hint").getString();
            graphics.drawCenteredString(font, hint, listX + listW / 2, centerY + 20, 0xFF666666);
        }

        private static void renderRecipeRows(ClientSearchDialog dialog, GuiGraphics graphics, Font font, int listX, int listY, int listW, int visibleRows, int scrollOffset, int mouseX, int mouseY) {
            List<ApiModelRecipe.Searchable> filteredRecipes = dialog.getFilteredRecipes();
            ApiModelRecipe.Searchable newlyHoveredRecipe = null;
            int newlyHoveredRowY = 0;

            for (int i = 0; i < visibleRows; i++) {
                int index = scrollOffset + i;
                if (index >= filteredRecipes.size()) break;

                ApiModelRecipe.Searchable sr = filteredRecipes.get(index);
                int rowY = listY + i * ROW_HEIGHT;
                int btnW = 44;
                int btnH = 18;
                int btnX = listX + listW - btnW - 6;
                int btnY = rowY + 7;
                boolean btnHover = mouseX >= btnX && mouseX <= btnX + btnW && mouseY >= btnY && mouseY <= btnY + btnH;

                boolean mouseOverScrollBar = (filteredRecipes.size() > visibleRows) && (mouseX >= listX + listW - 8);
                boolean rowHover = !dialog.isDraggingScrollBar() && !mouseOverScrollBar && mouseX >= listX && mouseX <= listX + listW && mouseY >= rowY && mouseY <= rowY + ROW_HEIGHT;
                if (rowHover) {
                    newlyHoveredRecipe = sr;
                    newlyHoveredRowY = rowY;
                }

                renderSingleRow(dialog, graphics, font, sr, i, listX, rowY, listW, btnX, btnY, btnW, btnH, rowHover, btnHover, mouseX, mouseY);
            }

            if (newlyHoveredRecipe != null) {
                dialog.setStickyHoverRecipe(newlyHoveredRecipe);
                dialog.setStickyHoverRowY(newlyHoveredRowY);
            }
        }

        private static void renderSingleRow(ClientSearchDialog dialog, GuiGraphics graphics, Font font, ApiModelRecipe.Searchable sr, int rowIdx, int listX, int rowY, int listW, int btnX, int btnY, int btnW, int btnH, boolean rowHover, boolean btnHover, int mouseX, int mouseY) {
            boolean isDefault = false;
            if (ApiUtil.ModCompat.isEmiLoaded()) {
                String query = dialog.getSearchBox() != null ? dialog.getSearchBox().getValue().trim() : "";
                isDefault = IntegrationEmi.Search.isDefaultRecipe(sr.recipe(), dialog.getContextualWireTarget() != null, dialog.getQueryEngine().getCurrentContextualDefaultRecipeId(), !query.isEmpty(), query);
            }

            boolean isSelectedOrHovered = rowHover || (dialog.getStickyHoverRecipe() == sr);
            renderRowBackground(graphics, listX, rowY, listW, isSelectedOrHovered, isDefault, rowIdx);

            ClientSearch.MatchedOutputResult matched = ClientSearch.findMatchedOutput(
                    sr,
                    dialog.getQueryEngine().getCurrentParsedQuery(),
                    (dialog.getContextualWireTarget() != null && dialog.getContextualWireTarget().sourceStack != null) ? dialog.getContextualWireTarget().sourceStack.getId() : null,
                    (dialog.getContextualWireTarget() != null && dialog.getContextualWireTarget().sourceStack != null) ? dialog.getContextualWireTarget().sourceStack.getDisplayName() : null
            );
            ResourceLocation matchedId = (matched != null) ? matched.id() : null;
            String matchedName = (matched != null) ? matched.name() : null;

            int iconW = Integration.getActiveAdapter().renderRowIcon(graphics, font, sr.recipe(), listX, rowY, matchedId, matchedName);
            renderRowText(dialog, graphics, font, sr, listX, rowY, iconW, btnX, isDefault, matchedName);

            renderRowFavoriteStar(graphics, font, sr, btnX, rowY, mouseX, mouseY, isSelectedOrHovered);
            renderRowActionButton(dialog, graphics, font, btnX, btnY, btnW, btnH, btnHover);
        }

        private static void renderRowBackground(GuiGraphics graphics, int listX, int rowY, int listW, boolean isHovered, boolean isDefault, int rowIdx) {
            if (isHovered) {
                graphics.fill(listX + 1, rowY + 1, listX + listW - 1, rowY + ROW_HEIGHT - 1, 0xFF2A3649);
                graphics.renderOutline(listX + 1, rowY + 1, listW - 2, ROW_HEIGHT - 2, 0xFFFFD700);
            } else if (isDefault) {
                graphics.fill(listX + 1, rowY + 1, listX + listW - 1, rowY + ROW_HEIGHT - 1, 0xFF1B2436);
                graphics.renderOutline(listX + 1, rowY + 1, listW - 2, ROW_HEIGHT - 2, 0xFF38BDF8);
            } else {
                graphics.fill(listX + 1, rowY + 1, listX + listW - 1, rowY + ROW_HEIGHT - 1, (rowIdx % 2 == 0 ? 0xFF1A1E26 : 0xFF161A21));
            }
        }

        private static void renderRowText(ClientSearchDialog dialog, GuiGraphics graphics, Font font, ApiModelRecipe.Searchable sr, int listX, int rowY, int iconW, int btnX, boolean isDefault, String matchedName) {
            String rName = sr.displayName();
            String catText = !sr.categoryName().isEmpty() ? "§7[" + sr.categoryName() + "§7]" : (!sr.categoryId().isEmpty() ? "§7[" + sr.categoryId() + "§7]" : "");
            String star = isDefault ? "§6★ " : "";
            String genericBadge = !sr.isSupported() ? "§6[" + Component.translatable("gui.gtcalcboard.search.badge.unsupported").getString() + "] " : "";

            String line1 = star + genericBadge + (isDefault ? "§b" : "§f") + rName;
            String genInfo = dialog.resolveGenerationInfo(sr);
            String line2;
            if (genInfo != null) {
                line2 = catText.isEmpty() ? genInfo : (catText + " " + genInfo);
            } else if (matchedName != null && !matchedName.isEmpty() && !matchedName.equalsIgnoreCase(rName)) {
                line2 = catText.isEmpty() ? ("§8➔ §e" + matchedName) : (catText + " §8➔ §e" + matchedName);
            } else {
                line2 = catText;
            }

            int textStartX = listX + Math.max(58, iconW + 4);
            int maxTextW = (btnX - 24) - textStartX;
            if (maxTextW > 20) {
                graphics.drawString(font, font.plainSubstrByWidth(line1, maxTextW), textStartX, rowY + 6, isDefault ? 0xFF38BDF8 : 0xFFFFFFFF, false);
                if (!line2.isEmpty()) {
                    graphics.drawString(font, font.plainSubstrByWidth(line2, maxTextW), textStartX, rowY + 18, 0xFFAAAAAA, false);
                }
            }
        }

        private static void renderRowFavoriteStar(GuiGraphics graphics, Font font, ApiModelRecipe.Searchable sr, int btnX, int rowY, int mouseX, int mouseY, boolean isHovered) {
            boolean isFav = ClientSearchDialog.isRecipeFavorite(sr.recipe());
            int favStarX = btnX - 20;
            int favStarY = rowY + 7;
            boolean favStarHover = mouseX >= favStarX && mouseX <= favStarX + 16 && mouseY >= favStarY && mouseY <= favStarY + 18;

            if (isFav || favStarHover || isHovered) {
                graphics.drawString(font, isFav ? "⭐" : "☆", favStarX + 4, favStarY + 5, isFav ? 0xFFFFD700 : (favStarHover ? 0xFFFDE047 : 0xFF64748B), false);
            }
        }

        private static void renderRowActionButton(ClientSearchDialog dialog, GuiGraphics graphics, Font font, int btnX, int btnY, int btnW, int btnH, boolean btnHover) {
            graphics.fill(btnX, btnY, btnX + btnW, btnY + btnH, btnHover ? 0xFF2A6840 : 0xFF1E4D2F);
            graphics.renderOutline(btnX, btnY, btnW, btnH, 0xFF359050);
            String btnText = (dialog.getSwitchTargetNode() != null)
                    ? ("⟲ " + Component.translatable("gui.gtcalcboard.switch_recipe.apply").getString())
                    : ("➕ " + Component.translatable("gui.gtcalcboard.add_btn").getString());
            graphics.drawCenteredString(font, btnText, btnX + btnW / 2, btnY + 5, 0xFFFFFFFF);
        }

        private static void renderScrollbar(ClientSearchDialog dialog, GuiGraphics graphics, int listX, int listY, int listW, int listH, int visibleRows, int maxScroll, int scrollOffset, int mouseX, int mouseY) {
            int scrollTrackH = listH - 4;
            int barH = Math.max(16, (int) ((double) visibleRows / dialog.getFilteredRecipes().size() * scrollTrackH));
            int barY = listY + 2 + (int) ((double) scrollOffset / maxScroll * (scrollTrackH - barH));
            int barX = listX + listW - 4;
            boolean barHover = mouseX >= barX - 4 && mouseX <= barX + 8 && mouseY >= listY + 2 && mouseY <= listY + 2 + scrollTrackH;
            int thumbColor = (dialog.isDraggingScrollBar() || barHover) ? 0xFF8EA5C8 : 0xFF657595;
            graphics.fill(barX, listY + 2, barX + 3, listY + 2 + scrollTrackH, 0x44000000);
            graphics.fill(barX, barY, barX + 3, barY + barH, thumbColor);
        }

        private static void updateStickyHover(ClientSearchDialog dialog, int x, int y, int dialogW, int dialogH, int mouseX, int mouseY, int sw, int sh) {
            ApiModelRecipe.Searchable sticky = dialog.getStickyHoverRecipe();
            if (sticky == null) return;
            int[] bounds = ClientSearchPreview.calculatePreviewBounds(sticky, x, y, dialogW, dialogH, dialog.getStickyHoverRowY(), sw, sh);
            if (bounds != null) {
                int minX = Math.min(x, bounds[0]) - 16;
                int maxX = Math.max(x + dialogW, bounds[0] + bounds[2]) + 16;
                int minY = Math.min(y, bounds[1]) - 16;
                int maxY = Math.max(y + dialogH, bounds[1] + bounds[3]) + 16;
                if (mouseX < minX || mouseX > maxX || mouseY < minY || mouseY > maxY) {
                    dialog.setStickyHoverRecipe(null);
                }
            } else {
                dialog.setStickyHoverRecipe(null);
            }
        }

        private static void renderPrefixSidePanel(ClientSearchDialog dialog, GuiGraphics graphics, Font font, int sideX, int y, int sideW, int dialogH, int mouseX, int mouseY) {
            graphics.fill(sideX, y, sideX + sideW, y + dialogH, 0xFF1E222B);
            graphics.renderOutline(sideX, y, sideW, dialogH, 0xFF4A90E2);

            graphics.fill(sideX, y, sideX + sideW, y + 24, 0xFF282E3B);
            String headerTitle = "§e⌨ " + Component.translatable("gui.gtcalcboard.search.prefix_guide.title").getString();
            graphics.drawString(font, font.plainSubstrByWidth(headerTitle, sideW - 10), sideX + 6, y + 8, 0xFFFFFFFF, false);

            int itemW = sideW - 12;
            int itemSpacing = Math.min(28, (dialogH - 32) / Math.max(1, ClientSearchDialog.PREFIX_ITEMS.size()));
            int itemH = Math.min(24, itemSpacing - 2);
            int textYOffset = (itemH - 8) / 2;
            ClientSearchDialog.PrefixGuideItem hoveredItem = null;

            for (int i = 0; i < ClientSearchDialog.PREFIX_ITEMS.size(); i++) {
                ClientSearchDialog.PrefixGuideItem item = ClientSearchDialog.PREFIX_ITEMS.get(i);
                int itemX = sideX + 6;
                int itemY = y + 28 + i * itemSpacing;

                boolean hover = mouseX >= itemX && mouseX <= itemX + itemW && mouseY >= itemY && mouseY <= itemY + itemH;
                if (hover) hoveredItem = item;

                graphics.fill(itemX, itemY, itemX + itemW, itemY + itemH, hover ? item.hoverBg() : 0xFF151922);
                graphics.renderOutline(itemX, itemY, itemW, itemH, hover ? item.color() : 0xFF334155);

                graphics.fill(itemX + 2, itemY + 2, itemX + 18, itemY + itemH - 2, 0xFF0F172A);
                graphics.drawCenteredString(font, item.prefix(), itemX + 10, itemY + textYOffset, item.color());

                String label = Component.translatable(item.labelKey()).getString();
                if (label.startsWith(item.prefix())) {
                    label = label.substring(item.prefix().length()).trim();
                }
                graphics.drawString(font, font.plainSubstrByWidth(label, itemW - 22), itemX + 22, itemY + textYOffset, hover ? 0xFFFFFFFF : 0xFFCCCCCC, false);
            }

            if (hoveredItem != null && !dialog.getFilterDialog().isVisible()) {
                List<Component> tooltipLines = new ArrayList<>();
                tooltipLines.add(Component.literal("§6§l" + Component.translatable(hoveredItem.labelKey()).getString()));
                tooltipLines.add(Component.literal("§7" + Component.translatable(hoveredItem.descKey()).getString()));
                tooltipLines.add(Component.literal("§8----------------------"));
                tooltipLines.add(Component.literal("§e★ " + Component.translatable("gui.gtcalcboard.search.prefix.click_hint").getString()));
                ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, tooltipLines, mouseX, mouseY, dialog.getParent().width, dialog.getParent().height);
            }
        }
    }

    public static final class Spawner {

        private Spawner() {}

        public static void spawnRecipeAt(
                ClientSearchDialog dialog,
                ApiModelRecipe.Searchable sr,
                int screenWidth,
                int screenHeight,
                ClientGuiScreen parent,
                ClientSearchDialog.ContextualWireTarget contextualWireTarget,
                boolean hasTargetSpawnPos,
                double targetSpawnCanvasX,
                double targetSpawnCanvasY
        ) {
            if (sr == null) return;
            double[] pos = calculateSpawnPosition(contextualWireTarget, hasTargetSpawnPos, targetSpawnCanvasX, targetSpawnCanvasY, screenWidth, screenHeight);
            double spawnX = pos[0];
            double spawnY = pos[1];

            ApiModelRecipe.CompoundBuilder.CompoundCluster cluster = null;
            if (ApiUtil.ModCompat.isEmiLoaded()) {
                cluster = IntegrationEmi.StepDetector.tryDetectAndBuild(sr.recipe(), null, spawnX, spawnY);
            }

            if (cluster != null && !cluster.nodes().isEmpty()) {
                spawnCompoundCluster(dialog, parent, contextualWireTarget, cluster);
                return;
            }

            ApiModelNode node = convertRecipeToNode(sr.recipe());
            if (node != null) {
                node.setPosX(spawnX);
                node.setPosY(spawnY);

                parent.addNode(node);
                CalcBoard.LOGGER.info(
                        "[GTCalcBoard] [UI] Added recipe node '{}' to board (Category: {}, Outputs: {}).",
                        node.getName(), node.getRecipeCategoryId(), node.getOutputs().size()
                );

                if (contextualWireTarget != null) {
                    linkContextualWire(parent, contextualWireTarget, node);
                    dialog.clearContextualWireTarget();
                    parent.rebuildWidgets();
                }

                parent.markSummaryDirty();
                dialog.setVisible(false);
            } else {
                CalcBoard.LOGGER.warn("[GTCalcBoard] [UI] Failed to convert recipe to ApiModelNode: {}", sr.displayName());
                dialog.setVisible(false);
            }
        }

        private static double[] calculateSpawnPosition(
                ClientSearchDialog.ContextualWireTarget target,
                boolean hasTargetSpawnPos,
                double targetSpawnX,
                double targetSpawnY,
                int screenWidth,
                int screenHeight
        ) {
            if (target != null) {
                double sx = !target.sourceIsInput ? target.canvasX : target.canvasX - 245;
                return new double[]{sx, target.canvasY - 30};
            }
            if (hasTargetSpawnPos) {
                return new double[]{targetSpawnX - 80, targetSpawnY - 30};
            }
            double[] center = ClientGuiScreen.getNextNodeCenterPosition(screenWidth, screenHeight);
            return new double[]{center[0], center[1]};
        }

        private static void spawnCompoundCluster(ClientSearchDialog dialog, ClientGuiScreen parent, ClientSearchDialog.ContextualWireTarget target, ApiModelRecipe.CompoundBuilder.CompoundCluster cluster) {
            for (ApiModelNode n : cluster.nodes()) {
                parent.addNode(n);
            }
            if (cluster.frame() != null) {
                parent.getGraph().addFrame(cluster.frame());
            }
            for (ApiModelGraph.ConnectionEdge edge : cluster.internalEdges()) {
                parent.getGraph().addConnection(edge.fromNodeId(), edge.outputIndex(), edge.toNodeId(), edge.inputIndex());
            }
            if (target != null) {
                ApiModelNode targetConnectNode = !target.sourceIsInput ? cluster.nodes().get(0) : cluster.nodes().get(cluster.nodes().size() - 1);
                linkContextualWire(parent, target, targetConnectNode);
                dialog.clearContextualWireTarget();
                parent.rebuildWidgets();
            }
            parent.markSummaryDirty();
            dialog.setVisible(false);
        }

        public static void linkContextualWire(ClientGuiScreen parent, ClientSearchDialog.ContextualWireTarget target, ApiModelNode node) {
            if (!target.sourceIsInput) {
                connectContextualForwardWire(parent, target, node, target.sourceNode, target.sourceStack);
            } else {
                connectContextualReverseWire(parent, target, node, target.sourceNode, target.sourceStack);
            }
        }

        public static ApiModelNode convertRecipeToNode(Object recipe) {
            if (recipe instanceof Supplier<?> supp) {
                Object obj = supp.get();
                if (obj instanceof ApiModelNode rn) return rn;
            } else if (recipe instanceof ApiModelNode rn) {
                return rn.copy();
            } else {
                ApiModelNode node = Integration.getActiveAdapter().convertToNode(recipe);
                if (node == null && recipe instanceof IntegrationJei.Wrapper<?> jrw) {
                    return IntegrationJeiConverter.convert(jrw);
                }
                return node;
            }
            return null;
        }

        private static void connectContextualForwardWire(ClientGuiScreen parent, ClientSearchDialog.ContextualWireTarget target, ApiModelNode node, ApiModelNode sourceNode, ApiModelRecipe.Stack sourceStack) {
            ApiModelGraph graph = parent.getGraph();
            int matchedInIdx = findMatchedInputIndex(node, sourceStack);

            if (matchedInIdx >= 0) {
                ApiModelGraph.ConnectionEdge newEdge = new ApiModelGraph.ConnectionEdge(sourceNode.getId(), target.sourcePortIdx, node.getId(), matchedInIdx);
                graph.addConnection(sourceNode.getId(), target.sourcePortIdx, node.getId(), matchedInIdx);

                Double oldMachineCount = target.shiftAutoRatio ? node.getMachineCount() : null;
                Double newMachineCount = null;

                if (target.shiftAutoRatio) {
                    double matched = ApiSolver.calculateConsumerMatchCount(graph, sourceNode, target.sourcePortIdx, node, matchedInIdx);
                    newMachineCount = matched;
                    node.setMachineCount(matched);
                    ClientGuiWidgets.Notice.show(Component.literal("§a⚡ ").append(
                            Component.translatable("message.gtcalcboard.shift_connect_matched", node.getName(), String.format(java.util.Locale.ROOT, "%.0f", matched))
                    ));
                    CalcBoardClient.Safety.playSoundSafely(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.2F));
                } else {
                    ClientGuiWidgets.Notice.show(Component.literal("§a✔ ").append(
                            Component.translatable("gui.gtcalcboard.toast.drag_auto_connected", sourceNode.getName(), node.getName())
                    ));
                    CalcBoardClient.Safety.playSoundSafely(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F));
                }
                parent.recordCommand(new ApiHistoryCommands.ConnectWire(newEdge, target.shiftAutoRatio ? node.getId() : null, oldMachineCount, newMachineCount));
                ClientTutorial.getInstance().onWireConnected(target.shiftAutoRatio);
            }
        }

        private static int findMatchedInputIndex(ApiModelNode node, ApiModelRecipe.Stack sourceStack) {
            for (int inIdx = 0; inIdx < node.getInputs().size(); inIdx++) {
                ApiModelRecipe.Stack in = node.getInputs().get(inIdx);
                if (in.equals(sourceStack) || in.matchesOrAlternative(sourceStack) || (in.isStressUnit() && sourceStack.isStressUnit())) {
                    if (!in.equals(sourceStack) && !in.isStressUnit()) {
                        in.selectAlternative(sourceStack.getId());
                    }
                    return inIdx;
                }
            }
            return -1;
        }

        private static void connectContextualReverseWire(ClientGuiScreen parent, ClientSearchDialog.ContextualWireTarget target, ApiModelNode node, ApiModelNode sourceNode, ApiModelRecipe.Stack sourceStack) {
            ApiModelGraph graph = parent.getGraph();
            int matchedOutIdx = findMatchedOutputIndex(node, sourceStack);

            if (matchedOutIdx >= 0) {
                ApiModelGraph.ConnectionEdge newEdge = new ApiModelGraph.ConnectionEdge(node.getId(), matchedOutIdx, sourceNode.getId(), target.sourcePortIdx);
                graph.addConnection(node.getId(), matchedOutIdx, sourceNode.getId(), target.sourcePortIdx);

                Double oldMachineCount = target.shiftAutoRatio ? node.getMachineCount() : null;
                Double newMachineCount = null;

                if (target.shiftAutoRatio) {
                    double matched = ApiSolver.calculateProducerMatchCount(graph, node, matchedOutIdx, sourceNode, target.sourcePortIdx);
                    newMachineCount = matched;
                    node.setMachineCount(matched);
                    ClientGuiWidgets.Notice.show(Component.literal("§a⚡ ").append(
                            Component.translatable("message.gtcalcboard.shift_connect_matched", node.getName(), String.format(java.util.Locale.ROOT, "%.0f", matched))
                    ));
                    CalcBoardClient.Safety.playSoundSafely(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.2F));
                } else {
                    ClientGuiWidgets.Notice.show(Component.literal("§a✔ ").append(
                            Component.translatable("gui.gtcalcboard.toast.drag_auto_connected", node.getName(), sourceNode.getName())
                    ));
                    CalcBoardClient.Safety.playSoundSafely(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F));
                }
                parent.recordCommand(new ApiHistoryCommands.ConnectWire(newEdge, target.shiftAutoRatio ? node.getId() : null, oldMachineCount, newMachineCount));
                ClientTutorial.getInstance().onWireConnected(target.shiftAutoRatio);
            }
        }

        private static int findMatchedOutputIndex(ApiModelNode node, ApiModelRecipe.Stack sourceStack) {
            for (int outIdx = 0; outIdx < node.getOutputs().size(); outIdx++) {
                ApiModelRecipe.Stack out = node.getOutputs().get(outIdx);
                if (out.equals(sourceStack) || sourceStack.matchesOrAlternative(out) || (out.isStressUnit() && sourceStack.isStressUnit())) {
                    if (!out.equals(sourceStack) && !out.isStressUnit()) {
                        sourceStack.selectAlternative(out.getId());
                    }
                    return outIdx;
                }
            }
            return -1;
        }
    }
}
