package com.gtceu.calcboard;

import java.util.*;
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
import org.lwjgl.glfw.GLFW;

public class ClientSearchDialog implements ClientDialog.Modal {
    private final ClientGuiScreen parent;
    private final EditBox searchBox;

    public static class ContextualWireTarget {
        public final CoreModelNode sourceNode;
        public final int sourcePortIdx;
        public final boolean sourceIsInput;
        public final CoreModelRecipe.Stack sourceStack;
        public final double canvasX;
        public final double canvasY;
        public final boolean shiftAutoRatio;

        public ContextualWireTarget(CoreModelNode sourceNode, int sourcePortIdx, boolean sourceIsInput, CoreModelRecipe.Stack sourceStack, double canvasX, double canvasY, boolean shiftAutoRatio) {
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
    private final List<CoreModelRecipe.Searchable> filteredRecipes = new ArrayList<>();
    private final ClientSearchFilter filterDialog = new ClientSearchFilter();
    private int scrollOffset = 0;
    private boolean visible = false;
    private boolean hasTargetSpawnPos = false;
    private double targetSpawnCanvasX = 0;
    private double targetSpawnCanvasY = 0;
    private ContextualWireTarget contextualWireTarget = null;
    private CoreModelNode switchTargetNode = null;
    private CoreModelBox targetSharedFrame = null;
    private CoreModelRecipe.Searchable stickyHoverRecipe = null;
    private int stickyHoverRowY = 0;
    private int lastMouseX = 0;
    private int lastMouseY = 0;
    private long lastObservedGlobalVersion = -1;
    private boolean isDraggingScrollBar = false;
    private double dragGrabOffsetY = 0;
    /** Re-runs the search while open; also the favorites listener and the "recipes loaded" callback. */
    private final Runnable refreshIfVisible;

    public static void notifyFavoritesChanged() {
        ClientSearch.Cache.notifyFavoritesChanged();
    }

    private static final int BASE_DIALOG_WIDTH = 460;
    private static final int BASE_DIALOG_HEIGHT = 300;
    private static final int ROW_HEIGHT = 32;
    private static final int SIDE_W = 104;
    private static final int GAP = 6;
    private static final int TOP_BTN_W = 20;
    private static final int TOP_BTN_H = 16;
    private static final int ROW_BTN_W = 44;

    private record PrefixGuideItem(String prefix, String labelKey, String descKey, int color, int hoverBg) {}

    private static final List<PrefixGuideItem> PREFIX_ITEMS = List.of(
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

    /** Where the dialog and the prefix side panel go on a screen of the given size. */
    private record Layout(int x, int y, int w, int h, int sideX, boolean hasSide) {
        static Layout of(int screenWidth, int screenHeight) {
            int w = Math.min(BASE_DIALOG_WIDTH, screenWidth - 24);
            int h = Math.min(BASE_DIALOG_HEIGHT, screenHeight - 24);
            boolean hasSide = screenWidth >= w + SIDE_W + GAP + 16;
            int startX = (screenWidth - (hasSide ? w + SIDE_W + GAP : w)) / 2;
            return new Layout(hasSide ? startX + SIDE_W + GAP : startX, (screenHeight - h) / 2, w, h, hasSide ? startX : -1000, hasSide);
        }

        int listX() { return x + 12; }
        int listY() { return y + 52; }
        int listW() { return w - 24; }
        int listH() { return h - 60; }
        int visibleRows() { return Math.max(1, listH() / ROW_HEIGHT); }
        int filterBtnX() { return x + w - 12 - TOP_BTN_W; }
        int favBtnX() { return filterBtnX() - TOP_BTN_W - 3; }
        int helpBtnX() { return favBtnX() - TOP_BTN_W - 3; }
        int itemSpacing() { return Math.min(28, (h - 32) / PREFIX_ITEMS.size()); }
    }

    private static boolean hit(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private static void click(float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), pitch));
    }

    public ClientSearchDialog(ClientGuiScreen parent) {
        this.parent = parent;
        this.searchBox = new EditBox(Minecraft.getInstance().font, 0, 0, BASE_DIALOG_WIDTH - 48, 16, Component.translatable("gui.gtcalcboard.search"));
        this.searchBox.setMaxLength(256);
        this.searchBox.setResponder(this::onSearchQueryChanged);
        this.searchBox.setHint(Component.translatable("gui.gtcalcboard.search.search_help"));

        this.filterDialog.setOnFilterChanged(() -> onSearchQueryChanged(searchBox.getValue()));
        this.refreshIfVisible = () -> {
            if (this.visible) onSearchQueryChanged(searchBox.getValue());
        };
        ClientSearch.Cache.registerFavoritesListener(refreshIfVisible);
    }

    public static boolean isRecipeFavorite(Object recipe) {
        return ClientSearch.Cache.isRecipeFavorite(recipe);
    }

    public static void clearGlobalCache() {
        ClientSearch.Cache.clearGlobalCache();
    }

    public static void invalidateCache() {
        ClientSearch.Cache.invalidateCache();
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

    public void openForContextualWire(CoreModelNode sourceNode, int sourcePortIdx, boolean sourceIsInput, CoreModelRecipe.Stack sourceStack, double canvasX, double canvasY, boolean shiftAutoRatio) {
        this.contextualWireTarget = new ContextualWireTarget(sourceNode, sourcePortIdx, sourceIsInput, sourceStack, canvasX, canvasY, shiftAutoRatio);
        CalcBoard.LOGGER.info("[GTCalcBoard] [UI] ClientSearchDialog opened (Contextual Drag & Search for stack: '{}', isInput: {}).",
                sourceStack != null ? sourceStack.getDisplayName() : "null", sourceIsInput);
        showAt(canvasX, canvasY);
    }

    public void openAt(double canvasX, double canvasY) {
        this.contextualWireTarget = null;
        CalcBoard.LOGGER.info("[GTCalcBoard] [UI] ClientSearchDialog opened at canvas pos ({}, {}).", canvasX, canvasY);
        showAt(canvasX, canvasY);
    }

    private void showAt(double canvasX, double canvasY) {
        this.hasTargetSpawnPos = true;
        this.targetSpawnCanvasX = canvasX;
        this.targetSpawnCanvasY = canvasY;
        show("");
    }

    public void openForSwitch(CoreModelNode targetNode) {
        if (targetNode == null) return;
        this.switchTargetNode = targetNode;
        this.contextualWireTarget = null;
        this.hasTargetSpawnPos = false;
        String prefill = "";
        if (targetNode.getMachineIcon() != null) {
            prefill = "m:" + targetNode.getMachineIcon().getPath() + " ";
        } else if (targetNode.getRecipeCategoryId() != null) {
            prefill = "[" + targetNode.getRecipeCategoryId().getPath() + "] ";
        }
        show(prefill);
    }

    public boolean isVisible() {
        return visible;
    }

    public void openForSharedFrame(CoreModelBox frame) {
        openForSharedFrame(frame, null, -1, false, null, false);
    }

    public void openForSharedFrame(CoreModelBox frame, CoreModelNode sourceNode, int sourcePortIdx, boolean sourceIsInput, CoreModelRecipe.Stack sourceStack, boolean shiftAutoRatio) {
        if (frame == null) return;
        this.targetSharedFrame = frame;
        this.contextualWireTarget = sourceNode != null && sourcePortIdx >= 0
                ? new ContextualWireTarget(sourceNode, sourcePortIdx, sourceIsInput, sourceStack, 0, 0, shiftAutoRatio) : null;
        this.switchTargetNode = null;
        this.hasTargetSpawnPos = false;

        String prefill = "";
        CoreModelGraph graph = parent.getGraph();
        ResourceLocation icon = frame.getSharedMachineIcon(graph);
        ResourceLocation catId = icon == null ? frame.getSharedRecipeCategoryId(graph) : null;
        if (icon != null) {
            prefill = "m:" + icon.getPath() + " ";
        } else if (catId != null) {
            prefill = "[" + catId.getPath() + "] ";
        } else if (frame.getTitle() != null && !frame.getTitle().isEmpty()) {
            prefill = "[" + frame.getTitle() + "] ";
        }
        show(prefill);
    }

    private void show(String prefill) {
        this.visible = true;
        this.scrollOffset = 0;
        this.stickyHoverRecipe = null;
        this.lastObservedGlobalVersion = ClientSearch.Cache.getGlobalVersion();
        searchBox.setValue(prefill);
        searchBox.setFocused(true);
        ClientSearch.Cache.ensureGlobalRecipesCachedAsync(refreshIfVisible);
        updateSearchResultsSynchronously(prefill);
    }

    private void hide() {
        this.visible = false;
        this.contextualWireTarget = null;
        this.switchTargetNode = null;
        this.targetSharedFrame = null;
        this.stickyHoverRecipe = null;
        this.isDraggingScrollBar = false;
    }

    @Override
    public void close() {
        hide();
    }

    private void onSearchQueryChanged(String query) {
        scrollOffset = 0;
        queryEngine.scheduleSearch(query, contextualWireTarget, showFavoritesOnly, results -> {
            this.filteredRecipes.clear();
            this.filteredRecipes.addAll(results);
        });
    }

    private void updateSearchResultsSynchronously(String query) {
        List<CoreModelRecipe.Searchable> results = queryEngine.computeSearchResults(query, contextualWireTarget, showFavoritesOnly);
        filteredRecipes.clear();
        filteredRecipes.addAll(results);
    }

    @Override
    public GuiEventListener getFocusedWidget() {
        if (filterDialog.isVisible()) {
            EditBox fb = filterDialog.getSearchBox();
            if (fb != null && fb.isFocused() && fb.isVisible()) return fb;
        }
        return searchBox.isFocused() && searchBox.isVisible() ? searchBox : null;
    }

    private void appendSearchPrefix(String prefix) {
        String current = searchBox.getValue();
        searchBox.setValue(current + (!current.isEmpty() && !current.endsWith(" ") ? " " : "") + prefix);
        searchBox.setFocused(true);
        searchBox.setCursorPosition(searchBox.getValue().length());
        click(1.2F);
    }

    private int maxScroll(Layout l) {
        return Math.max(0, filteredRecipes.size() - l.visibleRows());
    }

    private int scrollBarHeight(Layout l) {
        return Math.max(16, (int) ((double) l.visibleRows() / filteredRecipes.size() * (l.listH() - 4)));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return mouseClicked(mouseX, mouseY, button, parent.width, parent.height);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
        if (!visible) return false;
        if (filterDialog.isVisible()) {
            return filterDialog.mouseClicked(mouseX, mouseY, button, screenWidth, screenHeight);
        }

        Layout l = Layout.of(screenWidth, screenHeight);
        int x = l.x(), y = l.y(), dialogW = l.w(), dialogH = l.h();

        // Prefix side panel: a click on an entry adds that prefix to the search
        if (l.hasSide() && hit(mouseX, mouseY, l.sideX(), y, SIDE_W, dialogH)) {
            for (int i = 0; i < PREFIX_ITEMS.size(); i++) {
                if (hit(mouseX, mouseY, l.sideX() + 6, y + 28 + i * l.itemSpacing(), SIDE_W - 12, Math.min(24, l.itemSpacing() - 2))) {
                    appendSearchPrefix(PREFIX_ITEMS.get(i).prefix());
                    break;
                }
            }
            return true;
        }

        if (stickyHoverRecipe != null) {
            int[] b = ClientSearchPreview.calculatePreviewBounds(stickyHoverRecipe, x, y, dialogW, dialogH, stickyHoverRowY, screenWidth, screenHeight);
            if (b != null && hit(mouseX, mouseY, b[0], b[1], b[2], b[3])) {
                handlePreviewCardClick(ClientSearchPreview.getHoveredIngredient(stickyHoverRecipe, x, y, dialogW, dialogH, stickyHoverRowY, (int) mouseX, (int) mouseY, screenWidth, screenHeight), button);
                return true;
            }
        }

        // A click outside, or on [X], closes the dialog
        if (!hit(mouseX, mouseY, x, y, dialogW, dialogH) || hit(mouseX, mouseY, x + dialogW - 18, y + 6, 12, 12)) {
            hide();
            return true;
        }

        int btnY = y + 30;
        if (hit(mouseX, mouseY, l.helpBtnX(), btnY, TOP_BTN_W, TOP_BTN_H)) {
            click(1.0F);
            hide();
            if (parent.getGuideDialog() != null) {
                parent.getGuideDialog().openCategory(ClientTutorialUi.Guide.GuideCategory.SEARCH);
            }
            return true;
        }
        if (hit(mouseX, mouseY, l.favBtnX(), btnY, TOP_BTN_W, TOP_BTN_H)) {
            showFavoritesOnly = !showFavoritesOnly;
            updateSearchResultsSynchronously(searchBox.getValue());
            click(showFavoritesOnly ? 1.4F : 1.0F);
            return true;
        }
        if (hit(mouseX, mouseY, l.filterBtnX(), btnY, TOP_BTN_W, TOP_BTN_H)) {
            filterDialog.updateCategories(ClientSearch.discoverCategories(ClientSearch.Cache.getGlobalRecipes()));
            filterDialog.setVisible(true);
            return true;
        }
        if (hit(mouseX, mouseY, x + 12, y + 30, dialogW - 24 - TOP_BTN_W * 3 - 9, 16)) {
            searchBox.setFocused(true);
            searchBox.mouseClicked(mouseX, mouseY, button);
            return true;
        }

        int listX = l.listX(), listY = l.listY(), listW = l.listW();
        int maxScroll = maxScroll(l);

        if (maxScroll > 0 && button == 0) {
            int scrollTrackH = l.listH() - 4;
            int barH = scrollBarHeight(l);
            int barY = listY + 2 + (int) ((double) scrollOffset / maxScroll * (scrollTrackH - barH));
            int barX = listX + listW - 4;
            if (mouseX >= barX - 4 && mouseX <= barX + 8 && mouseY >= listY + 2 && mouseY <= listY + 2 + scrollTrackH) {
                if (mouseY >= barY && mouseY <= barY + barH) {
                    dragGrabOffsetY = mouseY - barY;
                } else {
                    double ratio = (mouseY - (listY + 2) - barH / 2.0) / Math.max(1.0, scrollTrackH - barH);
                    scrollOffset = Math.max(0, Math.min(maxScroll, (int) Math.round(ratio * maxScroll)));
                    dragGrabOffsetY = barH / 2.0;
                }
                isDraggingScrollBar = true;
                return true;
            }
        }

        // A click anywhere on a row adds that recipe; the star or a right-click toggles it as a favorite
        for (int i = 0; i < l.visibleRows() && scrollOffset + i < filteredRecipes.size(); i++) {
            int rowY = listY + i * ROW_HEIGHT;
            if (!hit(mouseX, mouseY, listX, rowY, listW, ROW_HEIGHT)) continue;
            CoreModelRecipe.Searchable sr = filteredRecipes.get(scrollOffset + i);
            int favStarX = listX + listW - ROW_BTN_W - 6 - 20;
            if ((button == 0 && hit(mouseX, mouseY, favStarX, rowY + 7, 16, 18)) || button == 1) {
                return toggleFavorite(sr);
            }
            return button == 0 && handleRowLeftClick(sr, screenWidth, screenHeight);
        }
        return true;
    }

    private boolean toggleFavorite(CoreModelRecipe.Searchable sr) {
        if (sr.recipe() == null) return false;
        ClientSearch.Cache.toggleFavoriteRecipe(sr.recipe());
        updateSearchResultsSynchronously(searchBox.getValue());
        click(1.2F);
        return true;
    }

    private boolean handleRowLeftClick(CoreModelRecipe.Searchable sr, int screenWidth, int screenHeight) {
        if (switchTargetNode != null) {
            CoreModelNode template = Viewer.getActiveAdapter().convertToNode(sr.recipe());
            if (template != null) {
                parent.switchNodeRecipe(switchTargetNode, template);
                click(1.1F);
            }
            hide();
            return true;
        }
        if (targetSharedFrame != null) {
            addRecipeToSharedFrame(sr);
        } else {
            addRecipeAt(sr, screenWidth, screenHeight);
        }
        return true;
    }

    private void addRecipeToSharedFrame(CoreModelRecipe.Searchable sr) {
        CoreModelNode template = Viewer.getActiveAdapter().convertToNode(sr.recipe());
        CoreModelGraph graph = parent.getGraph();
        if (template != null && graph != null) {
            graph.addNode(template);
            targetSharedFrame.addRecipeInline(template, graph);
            parent.recordCommand(new CoreHistoryCommands.AddRecipeToSharedFrame(targetSharedFrame.getId(), template, template.getMachineCount(), "Add Recipe to Shared Frame"));
            if (contextualWireTarget != null) {
                Spawner.linkContextualWire(parent, contextualWireTarget, template);
                contextualWireTarget = null;
            }
            parent.rebuildWidgets();
            parent.markSummaryDirty();
            if (parent.getWireRenderer() != null) parent.getWireRenderer().markDirty();
            click(1.1F);
        }
        hide();
    }

    private void addRecipeAt(CoreModelRecipe.Searchable sr, int screenWidth, int screenHeight) {
        ContextualWireTarget target = contextualWireTarget;
        double spawnX, spawnY;
        if (target != null) {
            spawnX = target.sourceIsInput ? target.canvasX - CoreModelNode.DEFAULT_CARD_WIDTH : target.canvasX;
            spawnY = target.canvasY - 30;
        } else if (hasTargetSpawnPos) {
            spawnX = targetSpawnCanvasX - 80;
            spawnY = targetSpawnCanvasY - 30;
        } else {
            double[] center = ClientGuiScreen.getNextNodeCenterPosition(screenWidth, screenHeight);
            spawnX = center[0];
            spawnY = center[1];
        }

        CoreModelRecipe.CompoundBuilder.CompoundCluster cluster = CoreUtil.ModCompat.isEmiLoaded()
                ? ViewerEmi.StepDetector.tryDetectAndBuild(sr.recipe(), null, spawnX, spawnY) : null;
        if (cluster != null && !cluster.nodes().isEmpty()) {
            cluster.nodes().forEach(parent::addNode);
            if (cluster.frame() != null) parent.getGraph().addFrame(cluster.frame());
            for (CoreModelGraph.ConnectionEdge edge : cluster.internalEdges()) {
                parent.getGraph().addConnection(edge.fromNodeId(), edge.outputIndex(), edge.toNodeId(), edge.inputIndex());
            }
            if (target != null) {
                linkAndRebuild(target, target.sourceIsInput ? cluster.nodes().get(cluster.nodes().size() - 1) : cluster.nodes().get(0));
            }
            parent.markSummaryDirty();
            hide();
            return;
        }

        CoreModelNode node = Spawner.convertRecipeToNode(sr.recipe());
        if (node == null) {
            CalcBoard.LOGGER.warn("[GTCalcBoard] [UI] Failed to convert recipe to CoreModelNode: {}", sr.displayName());
            hide();
            return;
        }
        node.setPosX(spawnX);
        node.setPosY(spawnY);
        parent.addNode(node);
        CalcBoard.LOGGER.info("[GTCalcBoard] [UI] Added recipe node '{}' to board (Category: {}, Outputs: {}).",
                node.getName(), node.getRecipeCategoryId(), node.getOutputs().size());
        if (target != null) linkAndRebuild(target, node);
        parent.markSummaryDirty();
        hide();
    }

    private void linkAndRebuild(ContextualWireTarget target, CoreModelNode node) {
        Spawner.linkContextualWire(parent, target, node);
        contextualWireTarget = null;
        parent.rebuildWidgets();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!visible) return false;
        if (filterDialog.isVisible()) {
            return filterDialog.mouseScrolled(mouseX, mouseY, delta, parent.width, parent.height);
        }
        int maxScroll = maxScroll(Layout.of(parent.width, parent.height));
        if (maxScroll > 0) {
            scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset - (int) Math.signum(delta) * 2));
        }
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!visible) return false;
        if (filterDialog.isVisible()) {
            return filterDialog.keyPressed(keyCode, scanCode, modifiers);
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            hide();
            return true;
        }
        // Enter adds the top recipe
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && !filteredRecipes.isEmpty()) {
            addRecipeAt(filteredRecipes.get(0), parent.width, parent.height);
            return true;
        }
        // R / U look up the recipes or uses of the ingredient hovered in the preview card
        if ((keyCode == GLFW.GLFW_KEY_R || keyCode == GLFW.GLFW_KEY_U) && stickyHoverRecipe != null) {
            Layout l = Layout.of(parent.width, parent.height);
            var hoveredIngredient = ClientSearchPreview.getHoveredIngredient(stickyHoverRecipe, l.x(), l.y(), l.w(), l.h(), stickyHoverRowY, lastMouseX, lastMouseY, parent.width, parent.height);
            if (hoveredIngredient != null && Viewer.getActiveAdapter().handleHoveredIngredientLookup(hoveredIngredient, keyCode == GLFW.GLFW_KEY_R)) {
                return true;
            }
        }
        searchBox.keyPressed(keyCode, scanCode, modifiers);
        return true;
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (!visible) return false;
        if (filterDialog.isVisible()) {
            return filterDialog.charTyped(codePoint, modifiers);
        }
        return searchBox.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY, int screenWidth, int screenHeight) {
        if (!visible || !isDraggingScrollBar || button != 0) return false;
        Layout l = Layout.of(screenWidth, screenHeight);
        int maxScroll = maxScroll(l);
        if (maxScroll <= 0) return false;
        double ratio = (mouseY - (l.listY() + 2) - dragGrabOffsetY) / Math.max(1.0, l.listH() - 4 - scrollBarHeight(l));
        scrollOffset = Math.max(0, Math.min(maxScroll, (int) Math.round(ratio * maxScroll)));
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (isDraggingScrollBar && button == 0) {
            isDraggingScrollBar = false;
            return true;
        }
        return false;
    }

    public void destroy() {
        ClientSearch.Cache.unregisterFavoritesListener(refreshIfVisible);
    }

    private void handlePreviewCardClick(Object hoveredIngredient, int button) {
        if (hoveredIngredient == null) return;
        if (button == 0) {
            Viewer.getActiveAdapter().handleHoveredIngredientClick(hoveredIngredient, searchBox);
        } else if (button == 1) {
            Viewer.getActiveAdapter().handleHoveredIngredientLookup(hoveredIngredient, false);
        }
    }

    private static String resolveGenerationInfo(CoreModelRecipe.Searchable sr) {
        Object recipe = sr.recipe() instanceof Supplier<?> supp ? supp.get() : sr.recipe();
        if (recipe instanceof CoreModelNode rn && rn.isGenerator()) {
            String unit = rn.getEnergyType() != null ? rn.getEnergyType().getUnitLabel() : "EU";
            return "§a(+" + ClientGuiFormat.formatRate(rn.getBaseEUt(), false) + " " + unit + ")";
        }
        return null;
    }

    // ---- Rendering ----

    @Override
    public void renderModal(ClientDialog.ModalContext context) {
        if (!visible) return;
        GuiGraphics graphics = context.graphics();
        int screenWidth = context.screenWidth(), screenHeight = context.screenHeight();
        int mouseX = context.mouseX(), mouseY = context.mouseY();

        // Retry if the recipe viewer was not ready yet when the dialog opened
        if (!ClientSearch.Cache.isGlobalCached() && !ClientSearch.Cache.isCaching()) {
            ClientSearch.Cache.ensureGlobalRecipesCachedAsync(refreshIfVisible);
        }
        // Refresh when background indexing finishes or the recipe cache changes
        long currentGlobalVer = ClientSearch.Cache.getGlobalVersion();
        if (currentGlobalVer != lastObservedGlobalVersion) {
            lastObservedGlobalVersion = currentGlobalVer;
            onSearchQueryChanged(searchBox.getValue());
        }
        this.lastMouseX = mouseX;
        this.lastMouseY = mouseY;

        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 600);
        Font font = Minecraft.getInstance().font;
        Layout l = Layout.of(screenWidth, screenHeight);
        int x = l.x(), y = l.y(), dialogW = l.w(), dialogH = l.h();

        graphics.fill(0, 0, screenWidth, screenHeight, 0xCC000000);
        if (l.hasSide()) renderPrefixSidePanel(graphics, font, l, mouseX, mouseY);

        graphics.fill(x, y, x + dialogW, y + dialogH, 0xFF1E222B);
        graphics.renderOutline(x, y, dialogW, dialogH, 0xFF4A90E2);

        // Header
        graphics.fill(x, y, x + dialogW, y + 24, 0xFF282E3B);
        graphics.drawString(font, font.plainSubstrByWidth(headerTitle(), dialogW - 36), x + 10, y + 8, 0xFFFFFFFF, false);
        int closeX = x + dialogW - 18;
        graphics.drawString(font, "✕", closeX, y + 6, hit(mouseX, mouseY, closeX, y + 6, 12, 12) ? 0xFFFF5555 : 0xFFAAAAAA, false);

        // Search box and the help, favorites and filter buttons
        searchBox.setX(x + 12);
        searchBox.setY(y + 30);
        searchBox.setWidth(dialogW - 24 - TOP_BTN_W * 3 - 9);
        searchBox.render(graphics, mouseX, mouseY, 0);
        renderTopButtons(graphics, font, l, mouseX, mouseY, screenWidth, screenHeight);

        renderListArea(graphics, font, l, mouseX, mouseY, screenWidth, screenHeight);

        graphics.pose().popPose();

        if (filterDialog.isVisible()) {
            filterDialog.render(graphics, mouseX, mouseY, screenWidth, screenHeight);
        }
    }

    private String headerTitle() {
        if (switchTargetNode != null) {
            return "§e⟲ " + Component.translatable("gui.gtcalcboard.switch_recipe.title", switchTargetNode.getName()).getString();
        }
        ContextualWireTarget target = contextualWireTarget;
        if (target != null) {
            String stackName = target.sourceStack != null ? target.sourceStack.getDisplayName() : "Item";
            return target.sourceIsInput
                    ? "§a➔ " + Component.translatable("gui.gtcalcboard.search.producers_for", stackName).getString()
                    : "§6➔ " + Component.translatable("gui.gtcalcboard.search.consumers_for", stackName).getString();
        }
        return "§6➕ " + Component.translatable("gui.gtcalcboard.add_recipe").getString();
    }

    private void renderTopButtons(GuiGraphics graphics, Font font, Layout l, int mouseX, int mouseY, int sw, int sh) {
        int btnY = l.y() + 30;
        boolean tooltips = !filterDialog.isVisible();

        int helpX = l.helpBtnX();
        boolean helpHover = hit(mouseX, mouseY, helpX, btnY, TOP_BTN_W, TOP_BTN_H);
        graphics.fill(helpX, btnY, helpX + TOP_BTN_W, btnY + TOP_BTN_H, helpHover ? 0xFF334155 : 0xFF1E293B);
        graphics.renderOutline(helpX, btnY, TOP_BTN_W, TOP_BTN_H, helpHover ? 0xFFF59E0B : 0xFF475569);
        graphics.drawCenteredString(font, "?", helpX + TOP_BTN_W / 2, btnY + 4, helpHover ? 0xFFFBBF24 : 0xFF94A3B8);
        if (helpHover && tooltips) renderTooltipKey(graphics, font, "gui.gtcalcboard.search.help_tooltip", mouseX, mouseY, sw, sh);

        int favX = l.favBtnX();
        boolean favHover = hit(mouseX, mouseY, favX, btnY, TOP_BTN_W, TOP_BTN_H);
        boolean favOnly = showFavoritesOnly;
        graphics.fill(favX, btnY, favX + TOP_BTN_W, btnY + TOP_BTN_H, favHover ? 0xFF3D3A20 : (favOnly ? 0xFF353018 : 0xFF1E293B));
        graphics.renderOutline(favX, btnY, TOP_BTN_W, TOP_BTN_H, favOnly ? 0xFFFFD700 : (favHover ? 0xFF94A3B8 : 0xFF475569));
        graphics.drawCenteredString(font, favOnly ? "⭐" : "☆", favX + TOP_BTN_W / 2, btnY + 4, favOnly ? 0xFFFFD700 : 0xFF94A3B8);
        if (favHover && tooltips) {
            ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable("gui.gtcalcboard.filter.favorites_tooltip"), mouseX, mouseY, sw, sh);
        }

        int filterX = l.filterBtnX();
        boolean filterHover = hit(mouseX, mouseY, filterX, btnY, TOP_BTN_W, TOP_BTN_H);
        boolean filterActive = !ClientSearchFilter.Config.getInstance().getExcludedCategories().isEmpty();
        graphics.fill(filterX, btnY, filterX + TOP_BTN_W, btnY + TOP_BTN_H, filterHover ? 0xFF334155 : (filterActive ? 0xFF2A3649 : 0xFF1E293B));
        graphics.renderOutline(filterX, btnY, TOP_BTN_W, TOP_BTN_H, filterActive ? 0xFF38BDF8 : 0xFF475569);
        graphics.drawCenteredString(font, "⚙", filterX + TOP_BTN_W / 2, btnY + 4, filterActive ? 0xFF38BDF8 : 0xFF94A3B8);
        if (filterHover && tooltips) renderTooltipKey(graphics, font, "gui.gtcalcboard.filter.btn_tooltip", mouseX, mouseY, sw, sh);
    }

    /** Tooltip from a lang key, split into lines on "\n". */
    private static void renderTooltipKey(GuiGraphics graphics, Font font, String key, int mouseX, int mouseY, int sw, int sh) {
        String raw = Component.translatable(key).getString();
        if (raw.contains("\n")) {
            List<Component> lines = Arrays.stream(raw.split("\n")).<Component>map(Component::literal).toList();
            ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, lines, mouseX, mouseY, sw, sh);
        } else {
            ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable(key), mouseX, mouseY, sw, sh);
        }
    }

    private void renderListArea(GuiGraphics graphics, Font font, Layout l, int mouseX, int mouseY, int sw, int sh) {
        int listX = l.listX(), listY = l.listY(), listW = l.listW(), listH = l.listH();
        graphics.fill(listX, listY, listX + listW, listY + listH, 0xFF14171E);
        graphics.renderOutline(listX, listY, listW, listH, 0xFF3D4455);

        int visibleRows = l.visibleRows();
        int maxScroll = maxScroll(l);
        scrollOffset = Math.max(0, Math.min(scrollOffset, maxScroll));

        if (filteredRecipes.isEmpty()) {
            if (ClientSearch.Cache.getCachedRecipeCount() == 0 || !ClientSearch.Cache.isGlobalCached()) {
                renderLoadingProgressBar(graphics, font, listX, listY, listW, listH);
            } else {
                String emptyMsg = "§7" + Component.translatable("gui.gtcalcboard.no_matching_recipes").getString();
                graphics.drawCenteredString(font, emptyMsg, listX + listW / 2, listY + listH / 2 - 4, 0xFF888888);
            }
        } else {
            renderRecipeRows(graphics, font, l, mouseX, mouseY);
            if (filteredRecipes.size() > visibleRows) {
                int scrollTrackH = listH - 4;
                int barH = scrollBarHeight(l);
                int barY = listY + 2 + (int) ((double) scrollOffset / maxScroll * (scrollTrackH - barH));
                int barX = listX + listW - 4;
                boolean barHover = mouseX >= barX - 4 && mouseX <= barX + 8 && mouseY >= listY + 2 && mouseY <= listY + 2 + scrollTrackH;
                graphics.fill(barX, listY + 2, barX + 3, listY + 2 + scrollTrackH, 0x44000000);
                graphics.fill(barX, barY, barX + 3, barY + barH, isDraggingScrollBar || barHover ? 0xFF8EA5C8 : 0xFF657595);
            }
        }

        // The preview card stays while the mouse is near the dialog or the card
        if (stickyHoverRecipe != null) {
            int[] b = ClientSearchPreview.calculatePreviewBounds(stickyHoverRecipe, l.x(), l.y(), l.w(), l.h(), stickyHoverRowY, sw, sh);
            if (b == null
                    || mouseX < Math.min(l.x(), b[0]) - 16 || mouseX > Math.max(l.x() + l.w(), b[0] + b[2]) + 16
                    || mouseY < Math.min(l.y(), b[1]) - 16 || mouseY > Math.max(l.y() + l.h(), b[1] + b[3]) + 16) {
                stickyHoverRecipe = null;
            }
        }
        if (stickyHoverRecipe != null && !filterDialog.isVisible()) {
            ClientSearchPreview.renderPreview(graphics, stickyHoverRecipe, l.x(), l.y(), l.w(), l.h(), stickyHoverRowY, mouseX, mouseY, 0, sw, sh);
        }
    }

    private static void renderLoadingProgressBar(GuiGraphics graphics, Font font, int listX, int listY, int listW, int listH) {
        String dots = ".".repeat((int) ((System.currentTimeMillis() / 400L) % 4));
        var progress = ClientSearch.Cache.getCachingProgress();
        String phaseText = Component.translatable(progress.phaseKey()).getString();
        String phaseTitle = "§e⏳ " + Component.translatable("gui.gtcalcboard.loading_recipes_phase",
                progress.currentPhase(), progress.totalPhases(), phaseText).getString() + dots;

        int centerX = listX + listW / 2;
        int centerY = listY + listH / 2;
        graphics.drawCenteredString(font, phaseTitle, centerX, centerY - 20, 0xFFE0C040);

        int barW = Math.min(220, listW - 40);
        int barH = 6;
        int barX = centerX - barW / 2;
        int barY = centerY - 4;
        graphics.fill(barX, barY, barX + barW, barY + barH, 0xFF222733);
        graphics.renderOutline(barX, barY, barW, barH, 0xFF3D4659);
        float fillRatio = Math.max(0.15f, (float) progress.currentPhase() / progress.totalPhases());
        graphics.fill(barX + 1, barY + 1, barX + (int) (barW * fillRatio) - 1, barY + barH - 1, 0xFF4A90E2);

        if (progress.detail() != null && !progress.detail().isEmpty()) {
            graphics.drawCenteredString(font, "§7" + progress.detail(), centerX, centerY + 8, 0xFFAAAAAA);
        }
        graphics.drawCenteredString(font, "§8" + Component.translatable("gui.gtcalcboard.loading_recipe_phase_hint").getString(), centerX, centerY + 20, 0xFF666666);
    }

    private void renderRecipeRows(GuiGraphics graphics, Font font, Layout l, int mouseX, int mouseY) {
        int listX = l.listX(), listW = l.listW(), visibleRows = l.visibleRows();
        boolean mouseOverScrollBar = filteredRecipes.size() > visibleRows && mouseX >= listX + listW - 8;
        CoreModelRecipe.Searchable newlyHovered = null;
        int newlyHoveredRowY = 0;

        for (int i = 0; i < visibleRows && scrollOffset + i < filteredRecipes.size(); i++) {
            CoreModelRecipe.Searchable sr = filteredRecipes.get(scrollOffset + i);
            int rowY = l.listY() + i * ROW_HEIGHT;
            boolean rowHover = !isDraggingScrollBar && !mouseOverScrollBar && hit(mouseX, mouseY, listX, rowY, listW, ROW_HEIGHT);
            if (rowHover) {
                newlyHovered = sr;
                newlyHoveredRowY = rowY;
            }
            renderRow(graphics, font, sr, i, listX, rowY, listW, rowHover, mouseX, mouseY);
        }

        if (newlyHovered != null) {
            stickyHoverRecipe = newlyHovered;
            stickyHoverRowY = newlyHoveredRowY;
        }
    }

    private void renderRow(GuiGraphics graphics, Font font, CoreModelRecipe.Searchable sr, int rowIdx, int listX, int rowY, int listW, boolean rowHover, int mouseX, int mouseY) {
        int btnX = listX + listW - ROW_BTN_W - 6;
        int btnY = rowY + 7;
        int btnH = 18;
        ContextualWireTarget target = contextualWireTarget;

        boolean isDefault = CoreUtil.ModCompat.isEmiLoaded() && ViewerEmi.Search.isDefaultRecipe(sr.recipe(), target != null,
                queryEngine.getCurrentContextualDefaultRecipeId(), !searchBox.getValue().trim().isEmpty(), searchBox.getValue().trim());

        // Background
        boolean highlighted = rowHover || stickyHoverRecipe == sr;
        if (highlighted || isDefault) {
            graphics.fill(listX + 1, rowY + 1, listX + listW - 1, rowY + ROW_HEIGHT - 1, highlighted ? 0xFF2A3649 : 0xFF1B2436);
            graphics.renderOutline(listX + 1, rowY + 1, listW - 2, ROW_HEIGHT - 2, highlighted ? 0xFFFFD700 : 0xFF38BDF8);
        } else {
            graphics.fill(listX + 1, rowY + 1, listX + listW - 1, rowY + ROW_HEIGHT - 1, rowIdx % 2 == 0 ? 0xFF1A1E26 : 0xFF161A21);
        }

        boolean hasStack = target != null && target.sourceStack != null;
        ClientSearch.MatchedOutputResult matched = ClientSearch.findMatchedOutput(sr, queryEngine.getCurrentParsedQuery(),
                hasStack ? target.sourceStack.getId() : null, hasStack ? target.sourceStack.getDisplayName() : null);
        ResourceLocation matchedId = matched != null ? matched.id() : null;
        String matchedName = matched != null ? matched.name() : null;
        int iconW = Viewer.getActiveAdapter().renderRowIcon(graphics, font, sr.recipe(), listX, rowY, matchedId, matchedName);

        // Text: name on the first line; category plus power or the matched output on the second
        String rName = sr.displayName();
        String catText = !sr.categoryName().isEmpty() ? "§7[" + sr.categoryName() + "§7]" : (!sr.categoryId().isEmpty() ? "§7[" + sr.categoryId() + "§7]" : "");
        String badge = !sr.isSupported() ? "§6[" + Component.translatable("gui.gtcalcboard.search.badge.unsupported").getString() + "] " : "";
        String line1 = (isDefault ? "§6★ " : "") + badge + (isDefault ? "§b" : "§f") + rName;
        String genInfo = resolveGenerationInfo(sr);
        String extra = genInfo != null ? genInfo
                : matchedName != null && !matchedName.isEmpty() && !matchedName.equalsIgnoreCase(rName) ? "§8➔ §e" + matchedName : null;
        String line2 = extra == null ? catText : catText.isEmpty() ? extra : catText + " " + extra;

        int textStartX = listX + Math.max(58, iconW + 4);
        int maxTextW = (btnX - 24) - textStartX;
        if (maxTextW > 20) {
            graphics.drawString(font, font.plainSubstrByWidth(line1, maxTextW), textStartX, rowY + 6, isDefault ? 0xFF38BDF8 : 0xFFFFFFFF, false);
            if (!line2.isEmpty()) {
                graphics.drawString(font, font.plainSubstrByWidth(line2, maxTextW), textStartX, rowY + 18, 0xFFAAAAAA, false);
            }
        }

        // Favorite star
        boolean isFav = ClientSearch.Cache.isRecipeFavorite(sr.recipe());
        int favStarX = btnX - 20;
        boolean favStarHover = hit(mouseX, mouseY, favStarX, btnY, 16, 18);
        if (isFav || favStarHover || highlighted) {
            graphics.drawString(font, isFav ? "⭐" : "☆", favStarX + 4, btnY + 5, isFav ? 0xFFFFD700 : (favStarHover ? 0xFFFDE047 : 0xFF64748B), false);
        }

        // Add / Switch button
        boolean btnHover = hit(mouseX, mouseY, btnX, btnY, ROW_BTN_W, btnH);
        graphics.fill(btnX, btnY, btnX + ROW_BTN_W, btnY + btnH, btnHover ? 0xFF2A6840 : 0xFF1E4D2F);
        graphics.renderOutline(btnX, btnY, ROW_BTN_W, btnH, 0xFF359050);
        String btnText = switchTargetNode != null
                ? "⟲ " + Component.translatable("gui.gtcalcboard.switch_recipe.apply").getString()
                : "➕ " + Component.translatable("gui.gtcalcboard.add_btn").getString();
        graphics.drawCenteredString(font, btnText, btnX + ROW_BTN_W / 2, btnY + 5, 0xFFFFFFFF);
    }

    private void renderPrefixSidePanel(GuiGraphics graphics, Font font, Layout l, int mouseX, int mouseY) {
        int sideX = l.sideX(), y = l.y(), dialogH = l.h();
        graphics.fill(sideX, y, sideX + SIDE_W, y + dialogH, 0xFF1E222B);
        graphics.renderOutline(sideX, y, SIDE_W, dialogH, 0xFF4A90E2);
        graphics.fill(sideX, y, sideX + SIDE_W, y + 24, 0xFF282E3B);
        String headerTitle = "§e⌨ " + Component.translatable("gui.gtcalcboard.search.prefix_guide.title").getString();
        graphics.drawString(font, font.plainSubstrByWidth(headerTitle, SIDE_W - 10), sideX + 6, y + 8, 0xFFFFFFFF, false);

        int itemW = SIDE_W - 12;
        int itemH = Math.min(24, l.itemSpacing() - 2);
        int textYOffset = (itemH - 8) / 2;
        PrefixGuideItem hoveredItem = null;

        for (int i = 0; i < PREFIX_ITEMS.size(); i++) {
            PrefixGuideItem item = PREFIX_ITEMS.get(i);
            int itemX = sideX + 6;
            int itemY = y + 28 + i * l.itemSpacing();
            boolean hover = hit(mouseX, mouseY, itemX, itemY, itemW, itemH);
            if (hover) hoveredItem = item;

            graphics.fill(itemX, itemY, itemX + itemW, itemY + itemH, hover ? item.hoverBg() : 0xFF151922);
            graphics.renderOutline(itemX, itemY, itemW, itemH, hover ? item.color() : 0xFF334155);
            graphics.fill(itemX + 2, itemY + 2, itemX + 18, itemY + itemH - 2, 0xFF0F172A);
            graphics.drawCenteredString(font, item.prefix(), itemX + 10, itemY + textYOffset, item.color());

            String label = Component.translatable(item.labelKey()).getString();
            if (label.startsWith(item.prefix())) label = label.substring(item.prefix().length()).trim();
            graphics.drawString(font, font.plainSubstrByWidth(label, itemW - 22), itemX + 22, itemY + textYOffset, hover ? 0xFFFFFFFF : 0xFFCCCCCC, false);
        }

        if (hoveredItem != null && !filterDialog.isVisible()) {
            List<Component> tooltipLines = List.of(
                    Component.literal("§6§l" + Component.translatable(hoveredItem.labelKey()).getString()),
                    Component.literal("§7" + Component.translatable(hoveredItem.descKey()).getString()),
                    Component.literal("§8----------------------"),
                    Component.literal("§e★ " + Component.translatable("gui.gtcalcboard.search.prefix.click_hint").getString()));
            ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, tooltipLines, mouseX, mouseY, parent.width, parent.height);
        }
    }

    public static final class Spawner {

        private Spawner() {}

        /** Wires the new node to the slot the search was started from, with Balance when Shift was held. */
        public static void linkContextualWire(ClientGuiScreen parent, ContextualWireTarget target, CoreModelNode node) {
            CoreModelNode sourceNode = target.sourceNode;
            boolean forward = !target.sourceIsInput; // from the source's output into the new node
            int idx = forward ? findMatchedInputIndex(node, target.sourceStack) : findMatchedOutputIndex(node, target.sourceStack);
            if (idx < 0) return;

            CoreModelGraph graph = parent.getGraph();
            String fromId = forward ? sourceNode.getId() : node.getId();
            int fromIdx = forward ? target.sourcePortIdx : idx;
            String toId = forward ? node.getId() : sourceNode.getId();
            int toIdx = forward ? idx : target.sourcePortIdx;
            CoreModelGraph.ConnectionEdge newEdge = new CoreModelGraph.ConnectionEdge(fromId, fromIdx, toId, toIdx);
            graph.addConnection(fromId, fromIdx, toId, toIdx);

            Double oldMachineCount = null;
            Double newMachineCount = null;
            if (target.shiftAutoRatio) {
                oldMachineCount = node.getMachineCount();
                double matched = forward
                        ? CoreSolver.calculateConsumerMatchCount(graph, sourceNode, target.sourcePortIdx, node, idx)
                        : CoreSolver.calculateProducerMatchCount(graph, node, idx, sourceNode, target.sourcePortIdx);
                newMachineCount = matched;
                node.setMachineCount(matched);
                ClientGuiWidgets.Notice.show(Component.literal("§a⚡ ").append(
                        Component.translatable("message.gtcalcboard.shift_connect_matched", node.getName(), String.format(Locale.ROOT, "%.0f", matched))));
                CalcBoardClient.Safety.playSoundSafely(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.2F));
            } else {
                CoreModelNode from = forward ? sourceNode : node;
                CoreModelNode to = forward ? node : sourceNode;
                ClientGuiWidgets.Notice.show(Component.literal("§a✔ ").append(
                        Component.translatable("gui.gtcalcboard.toast.drag_auto_connected", from.getName(), to.getName())));
                CalcBoardClient.Safety.playSoundSafely(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F));
            }
            parent.recordCommand(new CoreHistoryCommands.ConnectWire(newEdge, target.shiftAutoRatio ? node.getId() : null, oldMachineCount, newMachineCount));
            ClientTutorial.getInstance().onWireConnected(target.shiftAutoRatio);
        }

        public static CoreModelNode convertRecipeToNode(Object recipe) {
            if (recipe instanceof Supplier<?> supp) {
                return supp.get() instanceof CoreModelNode rn ? rn : null;
            }
            if (recipe instanceof CoreModelNode rn) {
                return rn.copy();
            }
            CoreModelNode node = Viewer.getActiveAdapter().convertToNode(recipe);
            if (node == null && recipe instanceof ViewerJei.Wrapper<?> jrw) {
                return ViewerJeiConverter.convert(jrw);
            }
            return node;
        }

        private static int findMatchedInputIndex(CoreModelNode node, CoreModelRecipe.Stack sourceStack) {
            for (int inIdx = 0; inIdx < node.getInputs().size(); inIdx++) {
                CoreModelRecipe.Stack in = node.getInputs().get(inIdx);
                if (in.equals(sourceStack) || in.matchesOrAlternative(sourceStack) || (in.isStressUnit() && sourceStack.isStressUnit())) {
                    if (!in.equals(sourceStack) && !in.isStressUnit()) {
                        in.selectAlternative(sourceStack.getId());
                    }
                    return inIdx;
                }
            }
            return -1;
        }

        private static int findMatchedOutputIndex(CoreModelNode node, CoreModelRecipe.Stack sourceStack) {
            for (int outIdx = 0; outIdx < node.getOutputs().size(); outIdx++) {
                CoreModelRecipe.Stack out = node.getOutputs().get(outIdx);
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
