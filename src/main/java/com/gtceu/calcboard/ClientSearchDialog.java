package com.gtceu.calcboard;

import com.gtceu.calcboard.ClientGui.Theme;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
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

    public record ContextualWireTarget(CoreModelNode sourceNode, int sourcePortIdx, boolean sourceIsInput, CoreModelRecipe.Stack sourceStack,
                                       double canvasX, double canvasY, boolean shiftAutoRatio) {}

    private final ClientSearch.Query queryEngine = new ClientSearch.Query();
    private boolean showFavoritesOnly = false;
    private final List<CoreModelRecipe.Searchable> filteredRecipes = new ArrayList<>();
    private List<ClientSearch.Query.Tab> tabs = List.of();
    /** The chosen machine tab's category id, or null for All. */
    private String selectedTab = null;
    private static final int TAB_ARROW_W = 12;
    private int tabScroll = 0;
    private int maxTabScroll = 0;
    /** Time and power per result row, worked out once when the row is first shown. */
    private final java.util.Map<CoreModelRecipe.Searchable, String> rowInfo = new java.util.IdentityHashMap<>();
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
    /** The lit row, by index into the results: what Enter picks. Up/Down move it, and so does the mouse once it moves. */
    private int cursor = 0;
    /** Whether the row under the mouse takes the light; off after typing or Up/Down until the mouse moves. */
    private boolean mouseCursor = false;
    private int lastMouseX = 0;
    private int lastMouseY = 0;
    private long lastObservedGlobalVersion = -1;
    private boolean isDraggingScrollBar = false;
    private double dragGrabOffsetY = 0;
    /** Re-runs the search while open; also the favorites listener and the "recipes loaded" callback. */
    private final Runnable refreshIfVisible;

    private static final int BASE_DIALOG_WIDTH = 460;
    private static final int BASE_DIALOG_HEIGHT = 300;
    private static final int ROW_HEIGHT = 32;
    private static final int TOP_BTN_W = 20;
    private static final int TOP_BTN_H = 16;
    private static final int TAB_H = 14;

    /** Where the dialog goes on a screen of the given size; the machine tab row only takes room when shown. */
    private record Layout(int x, int y, int w, int h, boolean hasTabs, int helpW, int filterW) {
        static Layout of(int screenWidth, int screenHeight, boolean hasTabs) {
            Font font = Minecraft.getInstance().font;
            int w = Math.min(BASE_DIALOG_WIDTH, screenWidth - 24);
            int h = Math.min(BASE_DIALOG_HEIGHT, screenHeight - 24);
            return new Layout((screenWidth - w) / 2, (screenHeight - h) / 2, w, h, hasTabs,
                    font.width(Component.translatable("gui.gtcalcboard.search.help_btn")) + 12,
                    font.width(Component.translatable("gui.gtcalcboard.filter.btn")) + 12);
        }

        int tabY() { return y + 51; }
        int listX() { return x + 12; }
        int listY() { return y + (hasTabs ? 70 : 52); }
        int listW() { return w - 24; }
        int listH() { return h - (hasTabs ? 90 : 72); }
        int hintY() { return y + h - 14; }
        int visibleRows() { return Math.max(1, listH() / ROW_HEIGHT); }
        int filterBtnX() { return x + w - 12 - filterW; }
        int favBtnX() { return filterBtnX() - TOP_BTN_W - 3; }
        int helpBtnX() { return favBtnX() - helpW - 3; }
        int searchW() { return helpBtnX() - 3 - listX(); }
    }

    /** A machine tab as drawn: its category id (null for All), text, count and place on screen. */
    private record Chip(String id, String name, String count, int x, int w) {}

    private Layout layout(int screenWidth, int screenHeight) {
        return Layout.of(screenWidth, screenHeight, tabs.size() >= 2);
    }

    /** The tab row's chips, already shifted by the sideways scroll: All first, then one per machine. */
    private List<Chip> chips(Font font, Layout l) {
        List<Chip> chips = new ArrayList<>(tabs.size() + 1);
        int x = l.listX() - tabScroll;
        int total = tabs.stream().mapToInt(ClientSearch.Query.Tab::count).sum();
        chips.add(chip(font, null, Component.translatable("gui.gtcalcboard.search.tab_all").getString(), total, x));
        for (ClientSearch.Query.Tab t : tabs) {
            Chip last = chips.get(chips.size() - 1);
            chips.add(chip(font, t.categoryId(), t.name(), t.count(), last.x() + last.w() + 3));
        }
        return chips;
    }

    private static Chip chip(Font font, String id, String name, int count, int x) {
        String c = String.valueOf(count);
        return new Chip(id, name, c, x, font.width(name) + font.width(c) + 14);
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
        this.searchBox.setBordered(false);
        this.searchBox.setTextColor(Theme.TEXT);
        this.searchBox.setResponder(this::onSearchQueryChanged);
        this.searchBox.setHint(Component.translatable("gui.gtcalcboard.search.search_help"));

        this.filterDialog.onFilterChanged = () -> onSearchQueryChanged(searchBox.getValue());
        this.refreshIfVisible = () -> {
            if (this.visible) onSearchQueryChanged(searchBox.getValue());
        };
        ClientSearch.Cache.registerFavoritesListener(refreshIfVisible);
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
        } else if (frame.title != null && !frame.title.isEmpty()) {
            prefill = "[" + frame.title + "] ";
        }
        show(prefill);
    }

    private void show(String prefill) {
        this.visible = true;
        this.scrollOffset = 0;
        this.selectedTab = null;
        this.tabScroll = 0;
        this.stickyHoverRecipe = null;
        this.lastObservedGlobalVersion = ClientSearch.Cache.GLOBAL_VERSION;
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
        queryEngine.scheduleSearch(query, contextualWireTarget, showFavoritesOnly, selectedTab, this::applyResults);
    }

    private void updateSearchResultsSynchronously(String query) {
        applyResults(queryEngine.computeSearchResults(query, contextualWireTarget, showFavoritesOnly, selectedTab));
    }

    private void applyResults(ClientSearch.Query.Results results) {
        filteredRecipes.clear();
        rowInfo.clear();
        filteredRecipes.addAll(results.recipes());
        tabs = results.tabs();
        if (selectedTab != null && tabs.stream().noneMatch(t -> t.categoryId().equals(selectedTab))) selectedTab = null;
        cursor = scrollOffset;
        mouseCursor = false;
    }

    /** The lit row, kept inside the results. Only call with results present. */
    private int cursorIndex() {
        return Math.max(0, Math.min(cursor, filteredRecipes.size() - 1));
    }

    /** Up/Down: moves the lit row, scrolls it into view and shows its preview. */
    private void moveCursor(int step) {
        Layout l = layout(parent.width, parent.height);
        cursor = Math.max(0, Math.min(filteredRecipes.size() - 1, cursorIndex() + step));
        mouseCursor = false;
        scrollOffset = Math.max(cursor - l.visibleRows() + 1, Math.min(scrollOffset, cursor));
        stickyHoverRecipe = filteredRecipes.get(cursor);
        stickyHoverRowY = l.listY() + (cursor - scrollOffset) * ROW_HEIGHT;
    }

    @Override
    public GuiEventListener getFocusedWidget() {
        if (filterDialog.visible) {
            EditBox fb = filterDialog.searchBox;
            if (fb != null && fb.isFocused() && fb.isVisible()) return fb;
        }
        return searchBox.isFocused() && searchBox.isVisible() ? searchBox : null;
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
        if (filterDialog.visible) {
            return filterDialog.mouseClicked(mouseX, mouseY, button, screenWidth, screenHeight);
        }

        Layout l = layout(screenWidth, screenHeight);
        int x = l.x(), y = l.y(), dialogW = l.w(), dialogH = l.h();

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
        if (hit(mouseX, mouseY, l.helpBtnX(), btnY, l.helpW(), TOP_BTN_H)) {
            click(1.0F);
            hide();
            if (parent.dialogManager.guideDialog != null) {
                parent.dialogManager.guideDialog.openCategory(ClientTutorialUi.Guide.GuideCategory.SEARCH);
            }
            return true;
        }
        if (hit(mouseX, mouseY, l.favBtnX(), btnY, TOP_BTN_W, TOP_BTN_H)) {
            showFavoritesOnly = !showFavoritesOnly;
            updateSearchResultsSynchronously(searchBox.getValue());
            click(showFavoritesOnly ? 1.4F : 1.0F);
            return true;
        }
        if (hit(mouseX, mouseY, l.filterBtnX(), btnY, l.filterW(), TOP_BTN_H)) {
            filterDialog.updateCategories(ClientSearch.discoverCategories(ClientSearch.Cache.getGlobalRecipes()));
            filterDialog.setVisible(true);
            return true;
        }
        if (hit(mouseX, mouseY, l.listX(), btnY, l.searchW(), 16)) {
            searchBox.setFocused(true);
            searchBox.mouseClicked(mouseX, mouseY, button);
            return true;
        }

        int listX = l.listX(), listY = l.listY(), listW = l.listW();
        if (l.hasTabs() && hit(mouseX, mouseY, listX, l.tabY(), listW, TAB_H)) {
            boolean left = tabScroll > 0 && mouseX <= listX + TAB_ARROW_W;
            boolean right = tabScroll < maxTabScroll && mouseX >= listX + listW - TAB_ARROW_W;
            if (left || right) {
                tabScroll = Math.max(0, Math.min(maxTabScroll, tabScroll + (right ? 120 : -120)));
                click(1.0F);
                return true;
            }
            for (Chip c : chips(Minecraft.getInstance().font, l)) {
                if (hit(mouseX, mouseY, c.x(), l.tabY(), c.w(), TAB_H) && !Objects.equals(c.id(), selectedTab)) {
                    selectedTab = c.id();
                    scrollOffset = 0;
                    updateSearchResultsSynchronously(searchBox.getValue());
                    click(1.1F);
                }
            }
            return true;
        }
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
            if ((button == 0 && hit(mouseX, mouseY, starX(l), rowY + 7, 16, 18)) || button == 1) {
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
        mouseCursor = true; // the light stays on the row just clicked
        click(1.2F);
        return true;
    }

    /** The favourite star's x on every row: at the right edge, clear of the scroll bar. */
    private static int starX(Layout l) {
        return l.listX() + l.listW() - 26;
    }

    private boolean handleRowLeftClick(CoreModelRecipe.Searchable sr, int screenWidth, int screenHeight) {
        if (switchTargetNode != null) {
            CoreModelNode template = Viewer.getActiveAdapter().convertToNode(sr.recipe());
            if (template != null) {
                parent.actionHandler.switchNodeRecipe(switchTargetNode, template);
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
            parent.recordCommand(new CoreHistoryCommands.AddRecipeToSharedFrame(targetSharedFrame.id, template, template.getMachineCount(), "Add Recipe to Shared Frame"));
            if (contextualWireTarget != null) {
                Spawner.linkContextualWire(parent, contextualWireTarget, template);
                contextualWireTarget = null;
            }
            parent.rebuildWidgets();
            parent.markSummaryDirty();
            if (parent.wireRenderer != null) parent.wireRenderer.markDirty();
            click(1.1F);
        }
        hide();
    }

    private void addRecipeAt(CoreModelRecipe.Searchable sr, int screenWidth, int screenHeight) {
        ContextualWireTarget target = contextualWireTarget;
        double spawnX, spawnY;
        if (target != null) {
            spawnX = target.sourceIsInput() ? target.canvasX() - CoreModelNode.DEFAULT_CARD_WIDTH : target.canvasX();
            spawnY = target.canvasY() - 30;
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
            cluster.nodes().forEach(parent.actionHandler::addNode);
            if (cluster.frame() != null) parent.getGraph().addFrame(cluster.frame());
            for (CoreModelGraph.ConnectionEdge edge : cluster.internalEdges()) {
                parent.getGraph().addConnection(edge.fromNodeId(), edge.outputIndex(), edge.toNodeId(), edge.inputIndex());
            }
            if (target != null) {
                linkAndRebuild(target, target.sourceIsInput() ? cluster.nodes().get(cluster.nodes().size() - 1) : cluster.nodes().get(0));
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
        node.posX = spawnX;
        node.posY = spawnY;
        parent.actionHandler.addNode(node);
        CalcBoard.LOGGER.info("[GTCalcBoard] [UI] Added recipe node '{}' to board (Category: {}, Outputs: {}).",
                node.name, node.getRecipeCategoryId(), node.outputs.size());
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
        if (filterDialog.visible) {
            return filterDialog.mouseScrolled(mouseX, mouseY, delta, parent.width, parent.height);
        }
        Layout l = layout(parent.width, parent.height);
        if (l.hasTabs() && hit(mouseX, mouseY, l.listX(), l.tabY(), l.listW(), TAB_H)) {
            tabScroll = Math.max(0, tabScroll - (int) Math.signum(delta) * 40); // the upper bound is applied when drawing
            return true;
        }
        int maxScroll = maxScroll(l);
        if (maxScroll > 0) {
            scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset - (int) Math.signum(delta) * 2));
            mouseCursor = true;
        }
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!visible) return false;
        if (filterDialog.visible) {
            return filterDialog.keyPressed(keyCode, scanCode, modifiers);
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            hide();
            return true;
        }
        // Enter does what a click on the lit row does; Up/Down move the light
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && !filteredRecipes.isEmpty()) {
            return handleRowLeftClick(filteredRecipes.get(cursorIndex()), parent.width, parent.height);
        }
        if ((keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_DOWN) && !filteredRecipes.isEmpty()) {
            moveCursor(keyCode == GLFW.GLFW_KEY_DOWN ? 1 : -1);
            return true;
        }
        // R / U look up the recipes or uses of the ingredient hovered in the preview card
        if ((keyCode == GLFW.GLFW_KEY_R || keyCode == GLFW.GLFW_KEY_U) && stickyHoverRecipe != null) {
            Layout l = layout(parent.width, parent.height);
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
        if (filterDialog.visible) {
            return filterDialog.charTyped(codePoint, modifiers);
        }
        return searchBox.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY, int screenWidth, int screenHeight) {
        if (!visible || !isDraggingScrollBar || button != 0) return false;
        Layout l = layout(screenWidth, screenHeight);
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

    /** "20 s · 2 EU/t" for a result row; empty when the recipe has neither. */
    private String rowInfo(CoreModelRecipe.Searchable sr) {
        return rowInfo.computeIfAbsent(sr, k -> {
            CoreModelNode node;
            try {
                node = Spawner.convertRecipeToNode(k.recipe());
            } catch (RuntimeException e) {
                return "";
            }
            if (node == null) return "";
            List<String> parts = new ArrayList<>();
            double seconds = node.getBaseDurationTicks() / 20.0;
            if (seconds > 0) {
                parts.add((seconds == Math.rint(seconds) ? String.valueOf((long) seconds) : String.format(Locale.ROOT, "%.2f", seconds)) + " s");
            }
            double power = Math.abs(node.getBaseEUt());
            if (power > 0) {
                String unit = node.getEnergyType() != null ? node.getEnergyType().unitLabel : "EU/t";
                parts.add((node.isGenerator() ? "+" : "") + CoreUtil.Numbers.formatCompactNumber(power) + " " + unit);
            }
            return String.join(" · ", parts);
        });
    }

    // ---- Rendering ----

    @Override
    public void renderModal(ClientDialog.ModalContext context) {
        if (!visible) return;
        GuiGraphics graphics = context.graphics();
        int screenWidth = context.screenWidth(), screenHeight = context.screenHeight();
        int mouseX = context.mouseX(), mouseY = context.mouseY();

        // Retry if the recipe viewer was not ready yet when the dialog opened
        if (!ClientSearch.Cache.GLOBAL_CACHED && !ClientSearch.Cache.IS_CACHING) {
            ClientSearch.Cache.ensureGlobalRecipesCachedAsync(refreshIfVisible);
        }
        // Refresh when background indexing finishes or the recipe cache changes
        long currentGlobalVer = ClientSearch.Cache.GLOBAL_VERSION;
        if (currentGlobalVer != lastObservedGlobalVersion) {
            lastObservedGlobalVersion = currentGlobalVer;
            onSearchQueryChanged(searchBox.getValue());
        }
        if (mouseX != lastMouseX || mouseY != lastMouseY) mouseCursor = true;
        this.lastMouseX = mouseX;
        this.lastMouseY = mouseY;

        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 600);
        Font font = Minecraft.getInstance().font;
        Layout l = layout(screenWidth, screenHeight);
        int x = l.x(), y = l.y(), dialogW = l.w(), dialogH = l.h();

        graphics.fill(0, 0, screenWidth, screenHeight, Theme.alpha(Theme.BAR, 170));

        graphics.fill(x, y, x + dialogW, y + dialogH, Theme.PANEL);
        graphics.renderOutline(x, y, dialogW, dialogH, Theme.CARD_LINE);

        // Header
        graphics.fill(x + 1, y + 1, x + dialogW - 1, y + 24, Theme.BAR);
        graphics.drawString(font, font.plainSubstrByWidth(headerTitle(), dialogW - 36), x + 10, y + 8, Theme.TEXT, false);
        int closeX = x + dialogW - 18;
        boolean closeHover = hit(mouseX, mouseY, closeX, y + 6, 12, 12);
        if (closeHover) Theme.hoverBox(graphics, closeX - 1, y + 4, 12, 13);
        graphics.drawString(font, "✕", closeX + 2, y + 7, closeHover ? Theme.PROBLEM : Theme.MUTED, false);

        // Search box and the help, favorites and filter buttons
        int boxW = l.searchW();
        graphics.fill(x + 12, y + 30, x + 12 + boxW, y + 46, Theme.BAR);
        graphics.renderOutline(x + 12, y + 30, boxW, 16, searchBox.isFocused() ? Theme.HOVER_LINE : Theme.CARD_LINE);
        searchBox.setX(x + 16);
        searchBox.setY(y + 34);
        searchBox.setWidth(boxW - 8);
        searchBox.render(graphics, mouseX, mouseY, 0);
        renderTopButtons(graphics, font, l, mouseX, mouseY, screenWidth, screenHeight);
        if (l.hasTabs()) renderTabs(graphics, font, l, mouseX, mouseY);

        renderListArea(graphics, font, l, mouseX, mouseY, screenWidth, screenHeight);
        String hint = Component.translatable(switchTargetNode != null ? "gui.gtcalcboard.search.hint_switch" : "gui.gtcalcboard.search.hint").getString();
        graphics.drawString(font, font.plainSubstrByWidth(hint, l.listW()), l.listX(), l.hintY(), Theme.FAINT, false);

        graphics.pose().popPose();

        if (filterDialog.visible) {
            filterDialog.render(graphics, mouseX, mouseY, screenWidth, screenHeight);
        }
    }

    private String headerTitle() {
        if (switchTargetNode != null) {
            return Component.translatable("gui.gtcalcboard.switch_recipe.title", switchTargetNode.name).getString();
        }
        ContextualWireTarget target = contextualWireTarget;
        if (target != null) {
            String stackName = target.sourceStack() != null ? target.sourceStack().getDisplayName() : "Item";
            return Component.translatable(target.sourceIsInput() ? "gui.gtcalcboard.search.producers_for" : "gui.gtcalcboard.search.consumers_for", stackName).getString();
        }
        return Component.translatable("gui.gtcalcboard.hotkey_hud.add").getString();
    }

    private void renderTopButtons(GuiGraphics graphics, Font font, Layout l, int mouseX, int mouseY, int sw, int sh) {
        int btnY = l.y() + 30;
        boolean tooltips = !filterDialog.visible;

        String help = Component.translatable("gui.gtcalcboard.search.help_btn").getString();
        if (topButton(graphics, font, l.helpBtnX(), btnY, l.helpW(), help, false, mouseX, mouseY) && tooltips) {
            renderTooltipKey(graphics, font, "gui.gtcalcboard.search.help_tooltip", mouseX, mouseY, sw, sh);
        }
        if (topButton(graphics, font, l.favBtnX(), btnY, TOP_BTN_W, showFavoritesOnly ? "★" : "☆", showFavoritesOnly, mouseX, mouseY) && tooltips) {
            ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable("gui.gtcalcboard.filter.favorites_tooltip"), mouseX, mouseY, sw, sh);
        }
        boolean filterActive = !ClientSearchFilter.Config.getInstance().getExcludedCategories().isEmpty();
        String filters = Component.translatable("gui.gtcalcboard.filter.btn").getString();
        if (topButton(graphics, font, l.filterBtnX(), btnY, l.filterW(), filters, filterActive, mouseX, mouseY) && tooltips) {
            renderTooltipKey(graphics, font, "gui.gtcalcboard.filter.btn_tooltip", mouseX, mouseY, sw, sh);
        }
    }

    /** One of the small buttons beside the search box. Returns whether the mouse is on it. */
    private static boolean topButton(GuiGraphics graphics, Font font, int x, int y, int w, String label, boolean on, int mouseX, int mouseY) {
        boolean hover = hit(mouseX, mouseY, x, y, w, TOP_BTN_H);
        graphics.fill(x, y, x + w, y + TOP_BTN_H, hover ? Theme.ROW_HOVER : Theme.CARD);
        graphics.renderOutline(x, y, w, TOP_BTN_H, on ? Theme.SELECTED : hover ? Theme.HOVER_LINE : Theme.CARD_LINE);
        graphics.drawString(font, label, x + (w - font.width(label)) / 2, y + 4, on ? Theme.SELECTED : hover ? Theme.TEXT : Theme.MUTED, false);
        return hover;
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
        graphics.fill(listX, listY, listX + listW, listY + listH, Theme.BAR);
        graphics.renderOutline(listX, listY, listW, listH, Theme.LINE);

        int visibleRows = l.visibleRows();
        int maxScroll = maxScroll(l);
        scrollOffset = Math.max(0, Math.min(scrollOffset, maxScroll));

        if (filteredRecipes.isEmpty()) {
            if (ClientSearch.Cache.getCachedRecipeCount() == 0 || !ClientSearch.Cache.GLOBAL_CACHED) {
                renderLoadingProgressBar(graphics, font, listX, listY, listW, listH);
            } else {
                String emptyMsg = Component.translatable("gui.gtcalcboard.no_matching_recipes").getString();
                graphics.drawString(font, emptyMsg, listX + (listW - font.width(emptyMsg)) / 2, listY + listH / 2 - 4, Theme.MUTED, false);
            }
        } else {
            renderRecipeRows(graphics, font, l, mouseX, mouseY);
            if (filteredRecipes.size() > visibleRows) {
                int scrollTrackH = listH - 4;
                int barH = scrollBarHeight(l);
                int barY = listY + 2 + (int) ((double) scrollOffset / maxScroll * (scrollTrackH - barH));
                int barX = listX + listW - 4;
                boolean barHover = mouseX >= barX - 4 && mouseX <= barX + 8 && mouseY >= listY + 2 && mouseY <= listY + 2 + scrollTrackH;
                graphics.fill(barX, listY + 2, barX + 3, listY + 2 + scrollTrackH, Theme.LINE);
                graphics.fill(barX, barY, barX + 3, barY + barH, isDraggingScrollBar || barHover ? Theme.MUTED : Theme.HOVER_LINE);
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
        if (stickyHoverRecipe != null && !filterDialog.visible) {
            ClientSearchPreview.renderPreview(graphics, stickyHoverRecipe, l.x(), l.y(), l.w(), l.h(), stickyHoverRowY, mouseX, mouseY, 0, sw, sh);
        }
    }

    private static void renderLoadingProgressBar(GuiGraphics graphics, Font font, int listX, int listY, int listW, int listH) {
        String dots = ".".repeat((int) ((System.currentTimeMillis() / 400L) % 4));
        var progress = ClientSearch.Cache.CACHING_PROGRESS;
        String phaseText = Component.translatable(progress.phaseKey()).getString();
        String phaseTitle = Component.translatable("gui.gtcalcboard.loading_recipes_phase",
                progress.currentPhase(), progress.totalPhases(), phaseText).getString() + dots;

        int centerX = listX + listW / 2;
        int centerY = listY + listH / 2;
        graphics.drawCenteredString(font, phaseTitle, centerX, centerY - 20, Theme.SELECTED);

        int barW = Math.min(220, listW - 40);
        int barH = 6;
        int barX = centerX - barW / 2;
        int barY = centerY - 4;
        graphics.fill(barX, barY, barX + barW, barY + barH, Theme.PANEL);
        graphics.renderOutline(barX, barY, barW, barH, Theme.CARD_LINE);
        float fillRatio = Math.max(0.15f, (float) progress.currentPhase() / progress.totalPhases());
        graphics.fill(barX + 1, barY + 1, barX + (int) (barW * fillRatio) - 1, barY + barH - 1, Theme.SELECTED);

        if (progress.detail() != null && !progress.detail().isEmpty()) {
            graphics.drawCenteredString(font, progress.detail(), centerX, centerY + 8, Theme.MUTED);
        }
        graphics.drawCenteredString(font, Component.translatable("gui.gtcalcboard.loading_recipe_phase_hint").getString(), centerX, centerY + 20, Theme.FAINT);
    }

    private void renderRecipeRows(GuiGraphics graphics, Font font, Layout l, int mouseX, int mouseY) {
        int listX = l.listX(), listY = l.listY(), listW = l.listW(), visibleRows = l.visibleRows();
        int end = Math.min(filteredRecipes.size(), scrollOffset + visibleRows);
        boolean mouseOverScrollBar = filteredRecipes.size() > visibleRows && mouseX >= listX + listW - 8;

        // Once the mouse moves, the row under it takes the light and shows its preview
        if (mouseCursor && !isDraggingScrollBar && !mouseOverScrollBar && mouseX >= listX && mouseX < listX + listW && mouseY >= listY) {
            int hovered = scrollOffset + (mouseY - listY) / ROW_HEIGHT;
            if (hovered < end) {
                cursor = hovered;
                stickyHoverRecipe = filteredRecipes.get(hovered);
                stickyHoverRowY = listY + (hovered - scrollOffset) * ROW_HEIGHT;
            }
        }

        int lit = cursorIndex();
        for (int i = scrollOffset; i < end; i++) {
            renderRow(graphics, font, filteredRecipes.get(i), i, listX, listY + (i - scrollOffset) * ROW_HEIGHT, l, i == lit, mouseX, mouseY);
        }
    }

    private void renderRow(GuiGraphics graphics, Font font, CoreModelRecipe.Searchable sr, int rowIdx, int listX, int rowY, Layout l, boolean highlighted, int mouseX, int mouseY) {
        int listW = l.listW();
        int starX = starX(l);
        int starY = rowY + 7;
        ContextualWireTarget target = contextualWireTarget;

        boolean isDefault = CoreUtil.ModCompat.isEmiLoaded() && ViewerEmi.Search.isDefaultRecipe(sr.recipe(), target != null,
                queryEngine.currentContextualDefaultRecipeId, !searchBox.getValue().trim().isEmpty(), searchBox.getValue().trim());

        // Background
        graphics.fill(listX + 1, rowY + 1, listX + listW - 1, rowY + ROW_HEIGHT - 1,
                highlighted ? Theme.ROW_HOVER : rowIdx % 2 == 0 ? Theme.PANEL : Theme.BAR);
        if (highlighted) graphics.renderOutline(listX + 1, rowY + 1, listW - 2, ROW_HEIGHT - 2, Theme.HOVER_LINE);
        // The recipe EMI would pick gets an amber bar on its left edge.
        if (isDefault) graphics.fill(listX + 1, rowY + 1, listX + 3, rowY + ROW_HEIGHT - 1, Theme.SELECTED);

        boolean hasStack = target != null && target.sourceStack() != null;
        ClientSearch.MatchedOutputResult matched = ClientSearch.findMatchedOutput(sr, queryEngine.currentParsedQuery,
                hasStack ? target.sourceStack().id : null, hasStack ? target.sourceStack().getDisplayName() : null);
        ResourceLocation matchedId = matched != null ? matched.id() : null;
        String matchedName = matched != null ? matched.name() : null;
        int iconW = Viewer.getActiveAdapter().renderRowIcon(graphics, font, sr.recipe(), listX, rowY, matchedId, matchedName);

        // Text: name on the first line. Second line: the recipe type (unless its tab is picked), time and power, and the matched output.
        String rName = sr.displayName();
        List<String> second = new ArrayList<>();
        String cat = !sr.categoryName().isEmpty() ? sr.categoryName() : sr.categoryId();
        if (selectedTab == null && !cat.isEmpty()) second.add(cat);
        String info = rowInfo(sr);
        if (!info.isEmpty()) second.add(info);
        if (matchedName != null && !matchedName.isEmpty() && !matchedName.equalsIgnoreCase(rName)) second.add(matchedName);
        String line1 = (sr.isSupported() ? "" : "[" + Component.translatable("gui.gtcalcboard.search.badge.unsupported").getString() + "] ") + rName;
        String line2 = String.join(" · ", second);

        int textStartX = listX + Math.max(58, iconW + 4);
        int maxTextW = starX - 4 - textStartX;
        if (maxTextW > 20) {
            graphics.drawString(font, font.plainSubstrByWidth(line1, maxTextW), textStartX, rowY + 6, isDefault ? Theme.SELECTED : Theme.TEXT, false);
            if (!line2.isEmpty()) {
                graphics.drawString(font, font.plainSubstrByWidth(line2, maxTextW), textStartX, rowY + 18, Theme.MUTED, false);
            }
        }

        // Favorite star at the right edge: shown when it is a favourite or the row is lit
        boolean isFav = ClientSearch.Cache.isRecipeFavorite(sr.recipe());
        boolean starHover = hit(mouseX, mouseY, starX, starY, 16, 18);
        if (starHover) Theme.hoverBox(graphics, starX, starY, 16, 18);
        if (isFav || starHover || highlighted) {
            graphics.drawString(font, isFav ? "★" : "☆", starX + 4, starY + 5, isFav ? Theme.SELECTED : starHover ? Theme.TEXT : Theme.FAINT, false);
        }
    }

    /** The machine tab row: All, then one chip per recipe type; the chosen one lit up. Scrolls sideways when too long. */
    private void renderTabs(GuiGraphics graphics, Font font, Layout l, int mouseX, int mouseY) {
        int rowX = l.listX(), rowW = l.listW(), y = l.tabY();
        List<Chip> chips = chips(font, l);
        Chip last = chips.get(chips.size() - 1);
        maxTabScroll = Math.max(0, last.x() + last.w() + tabScroll - rowX - rowW);
        if (tabScroll > maxTabScroll) {
            tabScroll = maxTabScroll;
            chips = chips(font, l);
        }
        graphics.enableScissor(rowX, y, rowX + rowW, y + TAB_H);
        for (Chip c : chips) {
            if (c.x() + c.w() < rowX || c.x() > rowX + rowW) continue;
            boolean on = Objects.equals(c.id(), selectedTab);
            boolean hover = hit(mouseX, mouseY, c.x(), y, c.w(), TAB_H) && hit(mouseX, mouseY, rowX, y, rowW, TAB_H);
            graphics.fill(c.x(), y, c.x() + c.w(), y + TAB_H, hover ? Theme.ROW_HOVER : Theme.CARD);
            graphics.renderOutline(c.x(), y, c.w(), TAB_H, on ? Theme.SELECTED : hover ? Theme.HOVER_LINE : Theme.CARD_LINE);
            graphics.drawString(font, c.name(), c.x() + 5, y + 3, on ? Theme.SELECTED : Theme.TEXT, false);
            graphics.drawString(font, c.count(), c.x() + 9 + font.width(c.name()), y + 3, Theme.FAINT, false);
        }
        graphics.disableScissor();
        if (tabScroll > 0) tabArrow(graphics, font, rowX, y, "<", mouseX, mouseY);
        if (tabScroll < maxTabScroll) tabArrow(graphics, font, rowX + rowW - TAB_ARROW_W, y, ">", mouseX, mouseY);
    }

    /** Covers the cut-off tab at one end of the row; a click scrolls the tabs. */
    private static void tabArrow(GuiGraphics graphics, Font font, int x, int y, String glyph, int mouseX, int mouseY) {
        boolean hover = hit(mouseX, mouseY, x, y, TAB_ARROW_W, TAB_H);
        graphics.fill(x - 4, y, x + TAB_ARROW_W + 4, y + TAB_H, Theme.PANEL);
        graphics.fill(x, y, x + TAB_ARROW_W, y + TAB_H, hover ? Theme.ROW_HOVER : Theme.CARD);
        graphics.renderOutline(x, y, TAB_ARROW_W, TAB_H, hover ? Theme.SELECTED : Theme.CARD_LINE);
        graphics.drawString(font, glyph, x + (TAB_ARROW_W - font.width(glyph)) / 2 + 1, y + 3, hover ? Theme.SELECTED : Theme.TEXT, false);
    }

    public static final class Spawner {

        private Spawner() {}

        /** Wires the new node to the slot the search was started from, with Balance when Shift was held. */
        public static void linkContextualWire(ClientGuiScreen parent, ContextualWireTarget target, CoreModelNode node) {
            CoreModelNode sourceNode = target.sourceNode();
            boolean forward = !target.sourceIsInput(); // from the source's output into the new node
            int idx = forward ? findMatchedInputIndex(node, target.sourceStack()) : findMatchedOutputIndex(node, target.sourceStack());
            if (idx < 0) return;

            CoreModelGraph graph = parent.getGraph();
            String fromId = forward ? sourceNode.id : node.id;
            int fromIdx = forward ? target.sourcePortIdx() : idx;
            String toId = forward ? node.id : sourceNode.id;
            int toIdx = forward ? idx : target.sourcePortIdx();
            CoreModelGraph.ConnectionEdge newEdge = new CoreModelGraph.ConnectionEdge(fromId, fromIdx, toId, toIdx);
            graph.addConnection(fromId, fromIdx, toId, toIdx);

            Double oldMachineCount = null;
            Double newMachineCount = null;
            if (target.shiftAutoRatio()) {
                oldMachineCount = node.getMachineCount();
                double matched = forward
                        ? CoreSolverHarmonize.calculateConsumerMatchCount(graph, sourceNode, target.sourcePortIdx(), node, idx)
                        : CoreSolverHarmonize.calculateProducerMatchCount(graph, node, idx, sourceNode, target.sourcePortIdx());
                newMachineCount = matched;
                node.setMachineCount(matched);
                ClientGuiWidgets.Notice.show(Component.empty().append(Component.literal("⚡ ").withStyle(s -> s.withColor(Theme.POWER))).append(
                        Component.translatable("message.gtcalcboard.shift_connect_matched", node.name, String.format(Locale.ROOT, "%.0f", matched))));
                CalcBoardClient.Safety.playSoundSafely(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.2F));
            } else {
                CoreModelNode from = forward ? sourceNode : node;
                CoreModelNode to = forward ? node : sourceNode;
                ClientGuiWidgets.Notice.show(Component.empty().append(Component.literal("✔ ").withStyle(s -> s.withColor(Theme.POWER))).append(
                        Component.translatable("gui.gtcalcboard.toast.drag_auto_connected", from.name, to.name)));
                CalcBoardClient.Safety.playSoundSafely(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F));
            }
            parent.recordCommand(new CoreHistoryCommands.ConnectWire(newEdge, target.shiftAutoRatio() ? node.id : null, oldMachineCount, newMachineCount));
            ClientTutorial.INSTANCE.onWireConnected(target.shiftAutoRatio());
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

        static int findMatchedInputIndex(CoreModelNode node, CoreModelRecipe.Stack sourceStack) {
            for (int inIdx = 0; inIdx < node.inputs.size(); inIdx++) {
                CoreModelRecipe.Stack in = node.inputs.get(inIdx);
                if (in.equals(sourceStack) || in.matchesOrAlternative(sourceStack) || (in.isStressUnit() && sourceStack.isStressUnit())) {
                    if (!in.equals(sourceStack) && !in.isStressUnit()) {
                        in.selectAlternative(sourceStack.id);
                    }
                    return inIdx;
                }
            }
            return -1;
        }

        static int findMatchedOutputIndex(CoreModelNode node, CoreModelRecipe.Stack sourceStack) {
            for (int outIdx = 0; outIdx < node.outputs.size(); outIdx++) {
                CoreModelRecipe.Stack out = node.outputs.get(outIdx);
                if (out.equals(sourceStack) || sourceStack.matchesOrAlternative(out) || (out.isStressUnit() && sourceStack.isStressUnit())) {
                    if (!out.equals(sourceStack) && !out.isStressUnit()) {
                        sourceStack.selectAlternative(out.id);
                    }
                    return outIdx;
                }
            }
            return -1;
        }
    }
}
