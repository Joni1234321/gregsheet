package com.gtceu.calcboard;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;

/**
 * Main GUI Screen for GregTech Calculator Board.
 * Acts as the master orchestrator coordinating canvas rendering, dialog management, and editor actions.
 */
public class ClientGuiScreen extends AbstractContainerScreen<ViewerEmiMenu> implements ClientGui.ScreenContext {
    public static double lastPanX = 0, lastPanY = 0;
    public static double lastZoom = 1.0;

    private double panX = lastPanX;
    private double panY = lastPanY;
    private double zoom = lastZoom;

    private final List<ClientGuiCard> nodeWidgets = new ArrayList<>();
    private final Map<CoreModelNode, ClientGuiCard> widgetByNode = new HashMap<>();
    private final Map<String, ClientGuiCard> widgetByNodeId = new HashMap<>();

    private final ClientGuiSelection selectionModel = new ClientGuiSelection();
    private final ClientGui.ViewportTransform viewportTransform = new ClientGui.ViewportTransform();
    private final ClientGuiPages.Tabs pageTabBar = new ClientGuiPages.Tabs(this);
    private final ClientGuiSummary summaryOverlay = new ClientGuiSummary(this);
    private final ClientGuiToolbar toolbarWidget = new ClientGuiToolbar(this);
    private final ClientGuiWidgets.HotkeyHud hotkeyHudWidget = new ClientGuiWidgets.HotkeyHud(this);
    private final ClientGuiWidgets.FavoritesDock favoritesDockWidget = new ClientGuiWidgets.FavoritesDock(this);
    private final ClientGuiPages.Browser pageBrowserDrawer = new ClientGuiPages.Browser(this);
    private final ClientGuiInput canvasHandler = new ClientGuiInput(this);
    private final ClientRender.Wires wireRenderer = new ClientRender.Wires();
    private final ClientGuiWidgets.DetailsPanel nodeInspectorPanel = new ClientGuiWidgets.DetailsPanel(this);
    private final ClientGuiWidgets.StatusBar statusBar = new ClientGuiWidgets.StatusBar(this);
    private final ClientGuiWidgets.ActivityBar leftActivityBar = new ClientGuiWidgets.ActivityBar(this);
    private final ClientGuiWidgets.SelectionBar selectionToolbarWidget = new ClientGuiWidgets.SelectionBar(this);

    private final ClientDialog dialogManager = new ClientDialog(this);
    private final ClientRender.Canvas canvasRenderer = new ClientRender.Canvas();
    private final ClientGuiActions actionHandler = new ClientGuiActions(this);

    private CoreSolverSummary.Balance cachedSummary = null;
    private CoreSolverSummary.Balance cachedSelectionSummary = null;
    private Set<String> lastSelectedNodeIds = Collections.emptySet();
    private boolean summaryDirty = true;
    private double lastMouseX, lastMouseY;
    private boolean summaryAutoCollapsedForInspector = false;
    private int nudgeScanTicks = 0;
    private boolean pngCaptureRequested;

    private double wasdVelX = 0.0;
    private double wasdVelY = 0.0;
    private long lastFrameTimeNano = 0;

    private Screen previousScreen;
    private boolean returningToPreviousScreen = false;

    public ClientGuiScreen(Screen previousScreen) {
        super(new ViewerEmiMenu(0, Minecraft.getInstance().player != null ? Minecraft.getInstance().player.getInventory() : null),
                Minecraft.getInstance().player != null ? Minecraft.getInstance().player.getInventory() : new Inventory(null),
                Component.translatable("gui.gtcalcboard.title"));
        this.previousScreen = previousScreen;
        this.imageWidth = 0;
        this.imageHeight = 0;
        CoreStoragePages.Page activePage = CoreStorage.getInstance().getActivePage();
        if (activePage != null) {
            this.panX = activePage.getPanX();
            this.panY = activePage.getPanY();
            this.zoom = activePage.getZoom();
        }
        lastPanX = this.panX;
        lastPanY = this.panY;
        lastZoom = this.zoom;
    }

    public static void openScreen(Screen previousScreen) {
        Minecraft mc = Minecraft.getInstance();
        if (previousScreen instanceof ClientGuiScreen existingBoard) {
            previousScreen = existingBoard.getPreviousScreen();
        }
        ClientGuiScreen newScreen = new ClientGuiScreen(previousScreen);
        if (previousScreen != null) {
            mc.screen = null;
        }
        mc.setScreen(newScreen);
    }

    /** Called by dev/hotpush/HotPushAgent after a push, from the agent's thread. Found by name, so keep it here. */
    public static void afterHotPush(boolean textChanged) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (textChanged) mc.getLanguageManager().onResourceManagerReload(mc.getResourceManager());
            if (mc.screen instanceof ClientGuiScreen board) openScreen(board);
        });
    }

    public Screen getPreviousScreen() {
        return previousScreen;
    }

    @Override
    protected void renderBg(GuiGraphics guiGraphics, float partialTick, int mouseX, int mouseY) {}

    @Override
    protected void renderLabels(GuiGraphics guiGraphics, int mouseX, int mouseY) {}

    public CoreModelGraph getGraph() {
        return CoreStorage.getInstance().getActiveGraph();
    }

    /** Sizes the screen to the board's own GUI scale when it differs from the game's. */
    private void applyViewportSize() {
        viewportTransform.update(this.minecraft);
        if (viewportTransform.isScaled()) {
            this.width = viewportTransform.getVirtualWidth();
            this.height = viewportTransform.getVirtualHeight();
        }
    }

    @Override
    protected void init() {
        if (this.minecraft == null || this.minecraft.player == null || this.minecraft.level == null) {
            if (this.minecraft != null) this.minecraft.setScreen(null);
            return;
        }
        super.init();
        clearForeignWidgets();
        applyViewportSize();
        dialogManager.init();

        CoreStorage.getInstance().setPageRemovalListener(page -> {
            if (ClientTutorial.getInstance().isTutorialPage(page.getId())) {
                ClientTutorial.getInstance().stopTutorial();
            }
        });
        rebuildWidgets();
        ClientWebIcons.Prewarmer.getInstance().enqueue(getGraph());
        ClientSearchDialog.ensureGlobalRecipesCachedAsync(null);

        CoreStorage storage = CoreStorage.getInstance();
        this.summaryOverlay.setCollapsed(storage.isSummaryOverlayCollapsed() || this.width < 640);
        this.hotkeyHudWidget.setExpanded(storage.isHotkeyHudExpanded());
        this.favoritesDockWidget.setExpanded(storage.isFavoritesDockExpanded());

        if (!storage.hasSeenWelcomePrompt() && getGraph().getNodes().isEmpty()) {
            dialogManager.getWelcomeDialog().show();
            summaryOverlay.setCollapsed(true);
            storage.setHasSeenWelcomePrompt(true);
            storage.saveToFile(storage.getDefaultSaveFile());
        }
        clearForeignWidgets();
        CompatGui.InventoryProfiles.ensureIntegrationHintInstalled();
        CalcBoard.LOGGER.info("[GTCalcBoard] [UI] ClientGuiScreen opened. (Active Page: '{}', Nodes: {}, Wires: {})",
                storage.getActivePage() != null ? storage.getActivePage().getName() : "Main",
                getGraph().getNodes().size(), getGraph().getConnections().size());
    }

    @Override
    public void removed() {
        dialogManager.destroy();
        if (!this.returningToPreviousScreen) {
            super.removed();
        }
    }

    public void clearForeignWidgets() {
        this.clearWidgets();
    }

    public void rebuildWidgets() {
        nodeWidgets.clear();
        widgetByNode.clear();
        widgetByNodeId.clear();
        for (CoreModelNode node : getGraph().getNodes()) {
            ClientGuiCard nw = new ClientGuiCard(node, this);
            nodeWidgets.add(nw);
            widgetByNode.put(node, nw);
            widgetByNodeId.put(node.getId(), nw);
        }
        ClientGuiCard oldTarget = nodeInspectorPanel.getTargetWidget();
        if (nodeInspectorPanel.isVisible() && oldTarget != null) {
            nodeInspectorPanel.setTargetWidget(widgetByNodeId.get(oldTarget.getNode().getId()));
        }
        markSummaryDirty();
    }

    @Override
    public void rebuildBoardWidgets() {
        rebuildWidgets();
    }

    public void markSummaryDirty() {
        this.summaryDirty = true;
        if (getGraph() != null) {
            getGraph().invalidatePortStatsCache();
        }
        wireRenderer.markDirty();
        dialogManager.markDirty();
        for (ClientGuiCard nw : nodeWidgets) {
            nw.getTextCache().markDirty();
        }
    }

    @Override
    public void containerTick() {
        if (this.minecraft == null || this.minecraft.player == null) {
            if (this.minecraft != null) this.minecraft.setScreen(null);
            return;
        }
        if (!this.minecraft.player.isAlive() || this.minecraft.player.isRemoved()) {
            this.onClose();
            return;
        }
        super.containerTick();
        dialogManager.tick();
        pageBrowserDrawer.tick();
        if (++nudgeScanTicks % 20 == 0) {
            ClientTutorial.Nudges.getInstance().checkTriggers(CoreStorage.getInstance().getActivePage());
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        boolean showDebug = CoreStorage.getInstance().isShowDebugInfo();
        ClientGui.Profiler profiler = ClientGui.Profiler.getInstance();
        if (showDebug) {
            profiler.startFrame();
            profiler.startSection("Pan / Viewport");
        }

        updateSmoothPan();
        applyViewportSize();

        int localMouseX = (int) Math.round(viewportTransform.toVirtualX(mouseX));
        int localMouseY = (int) Math.round(viewportTransform.toVirtualY(mouseY));
        this.lastMouseX = localMouseX;
        this.lastMouseY = localMouseY;

        if (showDebug) profiler.startSection("Summary Solver");
        updateGraphSummaryIfDirty();
        if (pngCaptureRequested) {
            pngCaptureRequested = false;
            graphics.flush();
            ClientGui.PngExporter.capture(this);
        }

        graphics.pose().pushPose();
        viewportTransform.applyPose(graphics.pose());

        if (showDebug) profiler.startSection("Background");
        graphics.fill(0, 0, width, height, ClientGui.Theme.CANVAS);
        ClientRender.Hud.renderGridBackground(graphics, width, height, panX, panY, zoom);
        ClientRender.Hud.renderEmptyCanvasWatermark(graphics, font, width, height, getGraph().getNodes().size());

        canvasRenderer.renderCanvasScene(graphics, this, getGraph(), nodeWidgets, wireRenderer, canvasHandler, panX, panY, zoom, width, height, localMouseX, localMouseY, partialTicks);

        if (showDebug) profiler.startSection("UI Widgets");
        renderWidgetLayer(graphics, localMouseX, localMouseY, partialTicks);
        clearForeignWidgets();

        if (showDebug) profiler.startSection("Overlays / Modals");
        renderTopOverlays(graphics, localMouseX, localMouseY, partialTicks);

        if (showDebug) {
            profiler.endSection();
            profiler.render(graphics, font, width, height, ClientGuiWidgets.StatusBar.BAR_HEIGHT);
            profiler.endFrame();
        }

        graphics.pose().popPose();
    }

    private void renderWidgetLayer(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        pageTabBar.render(graphics, mouseX, mouseY, partialTicks);
        toolbarWidget.render(graphics, mouseX, mouseY);
        leftActivityBar.render(graphics, mouseX, mouseY, partialTicks);
        if (CoreStorage.getInstance().isShowHotkeyHud()) {
            hotkeyHudWidget.render(graphics, mouseX, mouseY, partialTicks);
        }
        favoritesDockWidget.render(graphics, mouseX, mouseY, partialTicks);
        pageBrowserDrawer.render(graphics, mouseX, mouseY, partialTicks);

        updateGraphSummaryIfDirty();
        summaryOverlay.render(graphics, width, height, getActiveSummary(), mouseX, mouseY);

        nodeInspectorPanel.render(graphics, mouseX, mouseY, partialTicks);
        statusBar.render(graphics, mouseX, mouseY, partialTicks);
        selectionToolbarWidget.render(graphics, font, mouseX, mouseY);
        ClientRender.Hud.renderCentralLoadingCard(graphics, font, width, height, isAnyModalOpen(), favoritesDockWidget);

        if (isAnyModalOpen()) return;
        if (!pageBrowserDrawer.isOpen()) {
            clearDepth(graphics);
            if (!toolbarWidget.isOverflowMenuOpen()) {
                ClientRenderTooltips.Board.renderTooltips(this, graphics, font, mouseX, mouseY);
            }
            toolbarWidget.renderTooltips(graphics, font, mouseX, mouseY);
            statusBar.renderTooltips(graphics, font, mouseX, mouseY);
            favoritesDockWidget.renderTooltips(graphics, font, mouseX, mouseY);
            pageTabBar.renderTooltips(graphics, font, mouseX, mouseY);
            leftActivityBar.renderTooltips(graphics, font, mouseX, mouseY);
            selectionToolbarWidget.renderTooltips(graphics, font, mouseX, mouseY);
            nodeInspectorPanel.renderTooltips(graphics, font, mouseX, mouseY);
        } else if (mouseX >= 0 && mouseX <= ClientGuiWidgets.ActivityBar.BAR_WIDTH) {
            clearDepth(graphics);
            leftActivityBar.renderTooltips(graphics, font, mouseX, mouseY);
        }
    }

    /** Draws what follows on top of everything already drawn this frame. */
    private static void clearDepth(GuiGraphics graphics) {
        graphics.flush();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        RenderSystem.disableDepthTest();
    }

    private void renderTopOverlays(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        if (isAnyModalOpen()) {
            clearDepth(graphics);
            dialogManager.renderModals(graphics, width, height, mouseX, mouseY, partialTicks);
        }
        if (canvasHandler.getContextMenuManager() != null) {
            canvasHandler.getContextMenuManager().render(graphics, font, mouseX, mouseY);
        }
        ClientTutorialUi.Overlay.render(graphics, font, this, width, height, mouseX, mouseY);
        ClientTutorial.NudgeToast.render(graphics, font, width, height, mouseX, mouseY);
        ClientGuiWidgets.Notice.render(graphics, font, width, height);
    }

    public void updateGraphSummaryIfDirty() {
        if (summaryDirty || cachedSummary == null) {
            getGraph().cleanupInvalidConnections();
            List<CoreStoragePages.Page> pages = CoreStorage.getInstance().getPages();
            if (pages != null && !pages.isEmpty()) {
                CoreSolverWorkspace.coordinate(pages);
            }
            cachedSummary = CoreSolver.computeSummary(getGraph());
            summaryDirty = false;
            ClientTutorial.Nudges.getInstance().checkTriggers(CoreStorage.getInstance().getActivePage());
        }
    }

    public boolean isAnyModalOpen() {
        return dialogManager.isAnyModalOpen();
    }

    @Override
    public int getScreenWidth() {
        return this.width;
    }

    @Override
    public int getScreenHeight() {
        return this.height;
    }

    @Override
    public ClientGui.ViewportTransform getViewportTransform() {
        return viewportTransform;
    }

    public static ClientGui.ViewportTransform getCurrentTransform() {
        return Minecraft.getInstance().screen instanceof ClientGuiScreen bs ? bs.getViewportTransform() : null;
    }

    public void onGuiScaleChanged() {
        viewportTransform.update(this.minecraft);
        this.width = viewportTransform.isScaled() ? viewportTransform.getVirtualWidth() : this.minecraft.getWindow().getGuiScaledWidth();
        this.height = viewportTransform.isScaled() ? viewportTransform.getVirtualHeight() : this.minecraft.getWindow().getGuiScaledHeight();
        rebuildWidgets();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double vx = viewportTransform.toVirtualX(mouseX);
        double vy = viewportTransform.toVirtualY(mouseY);
        if (dialogManager.handleMouseClicked(vx, vy, button, width, height)
                || ClientTutorialUi.Overlay.mouseClicked(this, width, height, vx, vy, button)
                || ClientTutorial.NudgeToast.mouseClicked(this, width, height, vx, vy, button)
                || (pageBrowserDrawer.isOpen() && pageBrowserDrawer.mouseClicked(vx, vy, button))
                || leftActivityBar.mouseClicked(vx, vy, button)
                || pageTabBar.mouseClicked(vx, vy, button)
                || favoritesDockWidget.mouseClicked(vx, vy, button)
                || (CoreStorage.getInstance().isShowHotkeyHud() && hotkeyHudWidget.mouseClicked(vx, vy, button))) {
            return true;
        }
        if (nodeInspectorPanel.mouseClicked(vx, vy, button)
                || summaryOverlay.mouseClicked(vx, vy, button, width, height)
                || statusBar.mouseClicked(vx, vy, button)
                || toolbarWidget.mouseClicked(vx, vy, button)
                || selectionToolbarWidget.mouseClicked(vx, vy, button)
                || canvasHandler.mouseClicked(vx, vy, button)) {
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        double vx = viewportTransform.toVirtualX(mouseX);
        double vy = viewportTransform.toVirtualY(mouseY);
        if (dialogManager.handleMouseReleased(vx, vy, button)
                || (pageBrowserDrawer.isOpen() && pageBrowserDrawer.mouseReleased(vx, vy, button))
                || favoritesDockWidget.mouseReleased(vx, vy, button)
                || pageTabBar.mouseReleased(vx, vy, button)
                || toolbarWidget.mouseReleased(vx, vy, button)
                || canvasHandler.mouseReleased(vx, vy, button)) {
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        double vx = viewportTransform.toVirtualX(mouseX);
        double vy = viewportTransform.toVirtualY(mouseY);
        double vdx = viewportTransform.toVirtualX(dragX);
        double vdy = viewportTransform.toVirtualY(dragY);
        if (dialogManager.handleMouseDragged(vx, vy, button, vdx, vdy, width, height)
                || (pageBrowserDrawer.isOpen() && pageBrowserDrawer.mouseDragged(vx, vy, button, vdx, vdy))
                || favoritesDockWidget.mouseDragged(vx, vy, button, vdx, vdy)
                || pageTabBar.mouseDragged(vx, vy, button, vdx, vdy)
                || toolbarWidget.mouseDragged(vx, vy, button, vdx, vdy)) {
            return true;
        }
        if (canvasHandler.mouseDragged(vx, vy, button, vdx, vdy)) {
            wireRenderer.markDirty();
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        double vx = viewportTransform.toVirtualX(mouseX);
        double vy = viewportTransform.toVirtualY(mouseY);
        if (dialogManager.handleMouseScrolled(vx, vy, delta)
                || (pageBrowserDrawer.isOpen() && pageBrowserDrawer.mouseScrolled(vx, vy, delta))
                || favoritesDockWidget.mouseScrolled(vx, vy, delta)
                || pageTabBar.mouseScrolled(vx, vy, delta)) {
            return true;
        }
        if (nodeInspectorPanel.mouseScrolled(vx, vy, delta)
                || toolbarWidget.mouseScrolled(vx, vy, delta)
                || summaryOverlay.mouseScrolled(vx, vy, delta, width, height)
                || (CoreStorage.getInstance().isShowHotkeyHud() && hotkeyHudWidget.mouseScrolled(vx, vy, delta))) {
            return true;
        }
        double canvasMouseX = toCanvasX(vx);
        double canvasMouseY = toCanvasY(vy);
        for (int i = nodeWidgets.size() - 1; i >= 0; i--) {
            if (nodeWidgets.get(i).mouseScrolled(canvasMouseX, canvasMouseY, delta)) return true;
        }
        if (canvasHandler.getWireHandler().handleWireScroll(canvasMouseX, canvasMouseY, delta, this)
                || canvasHandler.mouseScrolled(vx, vy, delta)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (ClientGuiHotkeys.Keybinds.handleCharTyped(this, codePoint, modifiers)) return true;
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (ClientGuiHotkeys.Keybinds.handleKeyPressed(this, keyCode, scanCode, modifiers, (int) lastMouseX, (int) lastMouseY)) return true;
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    public GuiEventListener getActiveFocusedWidget() {
        GuiEventListener w = dialogManager.getActiveFocusedWidget();
        if (w != null) return w;
        if (pageTabBar.isEditing()) {
            EditBox rb = pageTabBar.getRenameBox();
            if (rb != null && rb.isFocused()) return rb;
        }
        return pageBrowserDrawer.isOpen() ? pageBrowserDrawer.getFocusedEditBox() : null;
    }

    @Override
    public GuiEventListener getFocused() {
        GuiEventListener active = getActiveFocusedWidget();
        return active != null ? active : super.getFocused();
    }

    @Override
    public List<? extends GuiEventListener> children() {
        List<GuiEventListener> all = new ArrayList<>(super.children());
        GuiEventListener active = getActiveFocusedWidget();
        if (active != null && !all.contains(active)) {
            all.add(active);
        }
        return all;
    }

    public double toCanvasX(double screenX) { return (screenX - panX) / zoom; }
    public double toCanvasY(double screenY) { return (screenY - panY) / zoom; }
    public double toScreenX(double canvasX) { return canvasX * zoom + panX; }
    public double toScreenY(double canvasY) { return canvasY * zoom + panY; }

    public double getLastMouseX() { return lastMouseX; }
    public double getLastMouseY() { return lastMouseY; }

    public int getDynamicLeftMargin() {
        int maxRight = ClientGuiWidgets.ActivityBar.BAR_WIDTH + 6;
        for (var child : children()) {
            if (child instanceof AbstractWidget widget && !(widget instanceof EditBox)
                    && widget.visible && widget.getY() < 60 && widget.getX() >= 0 && widget.getX() < width / 3) {
                maxRight = Math.max(maxRight, widget.getX() + widget.getWidth() + 6);
            }
        }
        return maxRight;
    }

    public int getPageTabY() { return 2; }
    public int getToolbarY() { return 22; }
    public int getHeaderBottomY() { return 44; }

    public int getFavoritesDockY() {
        int maxBottom = getHeaderBottomY() + 6;
        for (var child : children()) {
            if (child instanceof AbstractWidget widget && !(widget instanceof EditBox)
                    && widget.visible && widget.getX() < 160 && widget.getY() < 120) {
                maxBottom = Math.max(maxBottom, widget.getY() + widget.getHeight());
            }
        }
        return maxBottom;
    }

    public int getCanvasLeft() {
        return ClientGuiWidgets.ActivityBar.BAR_WIDTH + summaryOverlay.reservedWidth(width);
    }

    public int getSummaryRightOffset() {
        return nodeInspectorPanel.isVisible() ? nodeInspectorPanel.getPanelWidth() + 6 : 0;
    }

    public void recordCommand(CoreHistory.Command cmd) {
        CoreStoragePages.Page page = CoreStorage.getInstance().getActivePage();
        if (page != null) page.getHistoryManager().record(cmd);
    }

    @Override
    public void showToast(Component message) {
        ClientGuiWidgets.Notice.show(message);
    }

    public boolean scaleLoopToSteadyState(String targetNodeId) {
        return actionHandler.scaleLoopToSteadyState(targetNodeId);
    }

    @Override
    public void batchApplyPageTargetVoltage() {
        actionHandler.batchApplyPageTargetVoltage();
    }

    public CoreModelGraph.ConnectionEdge findHoveredWire(double canvasMouseX, double canvasMouseY, double maxDist) {
        return wireRenderer.findHoveredWire(canvasMouseX, canvasMouseY, maxDist);
    }

    public ClientRender.Wires getWireRenderer() { return wireRenderer; }
    public ClientGuiCanvas.ContextMenu getContextMenuManager() { return canvasHandler.getContextMenuManager(); }
    public List<ClientGuiCard> getNodeWidgets() { return nodeWidgets; }
    public ClientGuiCard findWidgetForNode(CoreModelNode node) {
        if (node == null) return null;
        ClientGuiCard w = widgetByNode.get(node);
        return w != null ? w : widgetByNodeId.get(node.getId());
    }
    public ClientGuiCard findWidgetByNodeId(String nodeId) { return widgetByNodeId.get(nodeId); }

    public ClientGuiSelection getSelectionModel() { return selectionModel; }
    public Set<String> getSelectedNodeIds() { return selectionModel.getSelectedNodeIds(); }
    public Set<String> getSelectedNoteIds() { return selectionModel.getSelectedNoteIds(); }
    public Set<String> getSelectedFrameIds() { return selectionModel.getSelectedFrameIds(); }
    public Set<String> getEffectiveSelectedNodeIds() { return getEffectiveSelectedNodeIds(getGraph()); }
    public boolean isNodeSelected(String id) { return selectionModel.isSelected(id); }
    public boolean isNoteSelected(String id) { return selectionModel.isNoteSelected(id); }
    public boolean isFrameSelected(String id) { return selectionModel.isFrameSelected(id); }
    public void selectNode(String id, boolean multi) {
        selectionModel.select(id, multi);
        // Cards are small, so the Details panel is where a machine's settings live: it opens on click.
        if (!multi && id != null) {
            nodeInspectorPanel.setTargetWidget(widgetByNodeId.get(id));
        }
    }
    public void deselectNode(String id) {
        selectionModel.deselectNode(id);
        if (nodeInspectorPanel.isVisible() && nodeInspectorPanel.getTargetWidget() != null && id.equals(nodeInspectorPanel.getTargetWidget().getNode().getId())) {
            nodeInspectorPanel.close();
        }
    }
    public void openNodeInspector(ClientGuiCard widget) { nodeInspectorPanel.setTargetWidget(widget); }
    public ClientGuiWidgets.DetailsPanel getNodeInspectorPanel() { return nodeInspectorPanel; }

    public void onNodeInspectorOpened() {
        if (this.width < 760 && !summaryOverlay.isCollapsed()) {
            summaryOverlay.setCollapsed(true);
            summaryAutoCollapsedForInspector = true;
        }
    }

    public void onNodeInspectorClosed() {
        if (summaryAutoCollapsedForInspector) {
            summaryOverlay.setCollapsed(false);
            summaryAutoCollapsedForInspector = false;
        }
    }

    public void onSummaryOverlayToggled() {
        summaryAutoCollapsedForInspector = false;
    }
    public ClientGuiWidgets.StatusBar getStatusBar() { return statusBar; }
    public ClientGuiWidgets.SelectionBar getSelectionToolbarWidget() { return selectionToolbarWidget; }
    public void selectNote(String id, boolean multi) { selectionModel.selectNote(id, multi); }
    public void selectFrame(String id, boolean multi) { selectionModel.selectFrame(id, multi); }
    public void toggleSelectNode(String id) { selectionModel.toggle(id); }
    public void toggleSelectNote(String id) { selectionModel.toggleNote(id); }
    public void toggleSelectFrame(String id) { selectionModel.toggleFrame(id); }

    public Set<ClientGui.PortRef> getSelectedPorts() { return selectionModel.getSelectedPorts(); }
    public boolean isPortSelected(String nodeId, boolean isInput, int portIndex) { return selectionModel.isPortSelected(nodeId, isInput, portIndex); }
    public boolean isPortSelected(ClientGui.PortRef port) { return selectionModel.isPortSelected(port); }
    public boolean hasSelectedPorts() { return selectionModel.hasSelectedPorts(); }
    public void selectPort(String nodeId, boolean isInput, int portIndex, boolean multi) { selectionModel.selectPort(nodeId, isInput, portIndex, multi); }
    public void toggleSelectPort(String nodeId, boolean isInput, int portIndex) { selectionModel.togglePort(nodeId, isInput, portIndex); }
    public void selectPortRange(String nodeId, boolean isInput, int targetPortIndex) { selectionModel.selectPortRange(nodeId, isInput, targetPortIndex); }
    public void clearPortSelection() { selectionModel.clearPorts(); }
    public void clearSelection() {
        selectionModel.clear();
        nodeInspectorPanel.close();
    }
    public void selectAll() { selectionModel.selectAll(this); }
    public void deleteSelection() { selectionModel.deleteSelection(this); }
    public void copySelection() { selectionModel.copySelection(this); }
    public void pasteSelection(double canvasX, double canvasY) { selectionModel.pasteSelection(this, canvasX, canvasY); }
    public void cutSelection() { selectionModel.cutSelection(this); }
    public void duplicateSelection() { selectionModel.duplicateSelection(this, lastMouseX, lastMouseY); }
    @Override
    public boolean isBoxSelecting() {
        return canvasHandler.getSelectionHandler().isBoxSelecting();
    }

    public void addNode(CoreModelNode node) { actionHandler.addNode(node); }
    public void removeNode(ClientGuiCard widget) { actionHandler.removeNode(widget); }
    public void flipSelectedNodes() { actionHandler.flipSelectedNodes(lastMouseX, lastMouseY); }
    public void switchMachineWorkstation(CoreModelNode node, ResourceLocation newWs) { actionHandler.switchMachineWorkstation(node, newWs); }
    public void switchMachineWorkstation(CoreModelNode node, ResourceLocation newWs, String newMachineDisplayName) { actionHandler.switchMachineWorkstation(node, newWs, newMachineDisplayName); }
    public void switchNodeRecipe(CoreModelNode targetNode, CoreModelNode newRecipeTemplate) { actionHandler.switchNodeRecipe(targetNode, newRecipeTemplate); }
    @Override
    public void swapOre(CoreSolverOres.OreSlot slot, CoreSolverOres.OreChoice ore, String oreName) { actionHandler.swapOre(slot, ore, oreName); }
    public void createFrameFromSelection() { actionHandler.createFrameFromSelection(); }
    public void createSharedMachineFrameFromSelection() { actionHandler.createSharedMachineFrameFromSelection(); }
    public void createFrameAt(double canvasX, double canvasY) { actionHandler.createFrameAt(canvasX, canvasY); }
    public void createNoteAt(double canvasX, double canvasY) { actionHandler.createNoteAt(canvasX, canvasY); }
    public void addRerouteNodeAt(double canvasX, double canvasY) { actionHandler.addRerouteNodeAt(canvasX, canvasY); }
    public void groupNodesIntoModule(Set<String> targetNodeIds, String moduleName) { actionHandler.groupNodesIntoModule(targetNodeIds, moduleName, null); }
    public void groupNodesIntoModule(Set<String> targetNodeIds, String moduleName, CoreModelBox primaryFrame) { actionHandler.groupNodesIntoModule(targetNodeIds, moduleName, primaryFrame); }
    public void collapseFrameIntoModule(CoreModelBox frame) { actionHandler.collapseFrameIntoModule(frame); }
    public void bringNodeToFront(CoreModelNode node) { actionHandler.bringNodeToFront(node); }
    public boolean isModuleSubPage() { return actionHandler.isModuleSubPage(); }
    @Override
    public void addMissingModulePins() { actionHandler.addMissingModulePins(); }
    public void addModulePin(CoreModelNode node, boolean isInput, int portIndex) { actionHandler.addModulePin(node, isInput, portIndex); }
    @Override
    public boolean openPortMenu(ClientGuiCard widget, boolean isInput, int portIndex) {
        ClientGuiCanvas.ContextMenu menu = getContextMenuManager();
        if (menu == null || widget.getNode().isBoundaryPin() || widget.getNode().isReroute()) return false;
        menu.openForPort(lastMouseX, lastMouseY, widget, isInput, portIndex);
        return true;
    }
    public void undo() { actionHandler.undo(); }
    public void redo() { actionHandler.redo(); }
    public void fitToView() { actionHandler.fitToView(); }
    @Override
    public void arrangeBoard() { actionHandler.arrangeBoard(); }

    @Override
    public void copyFlowAsPng() {
        ClientGui.PngExporter.request(this);
    }

    @Override
    public void openWebDashboard() {
        if (CalcBoard.Config.ENABLE_LOCAL_WEB_SERVER != null && !CalcBoard.Config.ENABLE_LOCAL_WEB_SERVER.get()) {
            ClientGuiWidgets.Notice.show(Component.literal("⚠ ").append(Component.translatable("gui.gtcalcboard.web.disabled_hint")));
            openSettingsDialog(ClientDialogSettings.SettingsTab.WEB);
            return;
        }
        var daemon = ClientWeb.getInstance();
        if (!daemon.isRunning()) {
            daemon.start();
        }
        if (!daemon.isRunning()) {
            ClientGuiWidgets.Notice.show(Component.literal("⚠ ").append(Component.translatable("gui.gtcalcboard.web.bind_failed")));
            return;
        }
        ClientWeb.SyncBus.publishCurrentBoard();
        String url = daemon.getUrl();
        try {
            net.minecraft.Util.getPlatform().openUri(java.net.URI.create(url));
        } catch (Throwable t) {
            CalcBoard.LOGGER.warn("[GTCalcBoard] Failed to open system browser for web dashboard: {}", t.getMessage());
        }
        try {
            Minecraft.getInstance().keyboardHandler.setClipboard(url);
        } catch (Throwable ignored) {}
        ClientGuiWidgets.Notice.show(Component.literal("🌐 ").append(Component.translatable("gui.gtcalcboard.web.opened", url)));
    }

    public void requestPngCapture() { pngCaptureRequested = true; }

    public ClientDialog getDialogManager() { return dialogManager; }
    public ClientGuiInput getCanvasHandler() { return canvasHandler; }
    public ClientGuiCanvas.Boxes getFrameInteractionHandler() { return canvasHandler.getFrameHandler(); }
    public ClientGuiPages.Tabs getPageTabBar() { return pageTabBar; }
    public ClientGuiToolbar getToolbarWidget() { return toolbarWidget; }
    public ClientGuiSummary getSummaryOverlay() { return summaryOverlay; }
    public ClientGuiWidgets.HotkeyHud getHotkeyHudWidget() { return hotkeyHudWidget; }
    public ClientGuiWidgets.FavoritesDock getFavoritesDockWidget() { return favoritesDockWidget; }
    public ClientGuiPages.Browser getPageBrowserDrawer() { return pageBrowserDrawer; }
    public ClientGuiWidgets.ActivityBar getLeftActivityBar() { return leftActivityBar; }
    public Font getMinecraftFont() { return this.font; }
    public CoreSolverSummary.Balance getCachedSummary() { return cachedSummary; }

    @Override
    public CoreSolverSummary.Balance getActiveSummary() {
        Set<String> selected = getSelectedNodeIds();
        if (selected.isEmpty()) {
            return getCachedSummary();
        }
        if (cachedSelectionSummary == null || summaryDirty || !selected.equals(lastSelectedNodeIds)) {
            cachedSelectionSummary = CoreSolver.computeSubsetSummary(getGraph(), selected);
            lastSelectedNodeIds = new HashSet<>(selected);
        }
        return cachedSelectionSummary;
    }

    public void performAutoRatio() { toolbarWidget.performAutoRatio(); }
    public void performAutoConnectForSelection() {
        Set<String> targetNodeIds = getEffectiveSelectedNodeIds();
        if (targetNodeIds.size() >= 2) {
            toolbarWidget.performAutoConnectForSelection(targetNodeIds);
        }
    }
    public void performGroupIntoModule() { toolbarWidget.performGroupIntoModule(); }

    public ClientTutorialUi.Welcome getWelcomeDialog() { return dialogManager.getWelcomeDialog(); }
    public ClientSearchDialog getSearchDialog() { return dialogManager.getSearchDialog(); }
    public ClientDialogMachine getMachineConfigDialog() { return dialogManager.getMachineConfigDialog(); }
    public ClientTutorialUi.Guide getGuideDialog() { return dialogManager.getGuideDialog(); }
    public ClientDialogTotals getGlobalBalanceDialog() { return dialogManager.getGlobalBalanceDialog(); }
    public ClientDialogParts getMultiblockBOMDialog() { return dialogManager.getMultiblockBOMDialog(); }
    public ClientDialogBlueprints.Export getExportBlueprintDialog() { return dialogManager.getExportBlueprintDialog(); }
    public ClientDialogBlueprints.Import getImportBlueprintDialog() { return dialogManager.getImportBlueprintDialog(); }
    public ClientDialogBlueprints.Disk getDiskBlueprintsDialog() { return dialogManager.getDiskBlueprintsDialog(); }
    public ClientDialogPages.PatternBinding getPatternBindingDialog() { return dialogManager.getPatternBindingDialog(); }
    public ClientDialogBatchRun getBatchRunDialog() { return dialogManager.getBatchRunDialog(); }

    public void openBatchRunCalculator(CoreModelRecipe.Stack preselected, boolean isInput) { dialogManager.openBatchRunCalculator(preselected, isInput); }
    public void openSettingsDialog() { dialogManager.openSettingsDialog(); }
    public void openSettingsDialog(ClientDialogSettings.SettingsTab tab) { dialogManager.openSettingsDialog(tab); }
    public void openExportFolderDialog(String folderPath) { dialogManager.openExportFolderDialog(folderPath); }
    public void openImportFolderDialog() { dialogManager.openImportFolderDialog(); }
    public void openImportFolderDialog(CoreStorageBlueprints.FolderBundle pkg) { dialogManager.openImportFolderDialog(pkg); }
    public void openDeletePageDialog(int pageIndex, String pageName) { dialogManager.openDeletePageDialog(pageIndex, pageName); }
    public void openDeleteMultiplePagesDialog(List<String> pageIds) { dialogManager.openDeleteMultiplePagesDialog(pageIds); }
    public void openJunctionSupplyDialog(CoreModelNode node) { dialogManager.openJunctionSupplyDialog(node); }
    @Override
    public void openCrossPageSourceSearchDialog(CoreModelNode consumerNode, String initialPageId, String initialNodeId, java.util.function.BiConsumer<String, String> onSelect) {
        dialogManager.openCrossPageSourceSearchDialog(consumerNode, initialPageId, initialNodeId, onSelect);
    }
    public void openTutorialExitDialog(int targetPageIndex) { dialogManager.openTutorialExitDialog(targetPageIndex); }
    public void openTutorialExitDialogForNewPage() { dialogManager.openTutorialExitDialogForNewPage(); }
    public void openQuickPageSwitcher() { dialogManager.openQuickPageSwitcher(); }
    public void openTemplateCloneDialog(CoreStoragePages.Page page) { dialogManager.openTemplateCloneDialog(page); }
    public void openMachineSelectorDialog(CoreModelNode node) { dialogManager.openMachineSelectorDialog(node); }
    public void openAutoConnectDialog() { dialogManager.openAutoConnectDialog(); }
    public void openRecipeSwitchDialog(CoreModelNode node) { dialogManager.openRecipeSwitchDialog(node); }
    @Override
    public void openSwapOreDialog(CoreSolverOres.OreSlot slot) { dialogManager.openSwapOreDialog(slot); }
    public void openMachineConfigDialog(CoreModelNode node) { dialogManager.openMachineConfigDialog(node); }
    public void openMachineConfigDialog(CoreModelNode node, CoreCatalogAddon.Category initialCategory) { dialogManager.openMachineConfigDialog(node, initialCategory); }
    public void openMachineConfigDialog(CoreModelNode node, CoreCatalogAddon.Category initialCategory, Runnable onCloseCallback) { dialogManager.openMachineConfigDialog(node, initialCategory, onCloseCallback); }
    public void openSharedFrameConfigDialog(CoreModelBox frame) { dialogManager.openSharedFrameConfigDialog(frame); }
    @Override
    public void openRecipeSearchForSharedFrame(CoreModelBox frame) { dialogManager.openRecipeSearchForSharedFrame(frame); }
    @Override
    public void openRecipeSearchForSharedFrameWithWireContext(CoreModelBox frame, CoreModelNode sourceNode, int sourcePortIdx, boolean sourceIsInput, CoreModelRecipe.Stack sourceStack, boolean shiftAutoRatio) {
        dialogManager.openRecipeSearchForSharedFrameWithWireContext(frame, sourceNode, sourcePortIdx, sourceIsInput, sourceStack, shiftAutoRatio);
    }
    public void openFrameEditDialog(CoreModelBox frame) { dialogManager.openFrameEditDialog(frame); }
    public void openNoteEditDialog(CoreModelBox.Note note) { dialogManager.openNoteEditDialog(note); }
    public void openTargetOutputRateDialog(CoreModelNode node, int outputIndex) { dialogManager.openTargetOutputRateDialog(node, outputIndex); }
    public void openPageSettingsDialog(CoreStoragePages.Page page) { dialogManager.openPageSettingsDialog(page); }
    @Override
    public void openPageSettingsDialog() { dialogManager.openPageSettingsDialog(getActiveBoardPage()); }
    public ClientDialogPages.Settings getPageSettingsDialog() { return dialogManager.getPageSettingsDialog(); }
    @Override
    public void openTutorialLauncher() { dialogManager.openTutorialLauncher(); }

    /** Ends any wire drag or other canvas gesture before the page changes under it. */
    private void stopCanvasInteraction() {
        canvasHandler.getStateMachine().returnToIdle();
        canvasHandler.getWireHandler().cancelWireDrag();
    }

    private void saveViewTo(CoreStoragePages.Page page) {
        page.setPanX(panX);
        page.setPanY(panY);
        page.setZoom(zoom);
    }

    private void loadViewFrom(CoreStoragePages.Page page) {
        setPanX(page.getPanX());
        setPanY(page.getPanY());
        setZoom(page.getZoom());
    }

    public void openPage(String pageId) {
        if (pageId == null || pageId.isEmpty()) return;
        stopCanvasInteraction();
        CoreStorage bm = CoreStorage.getInstance();
        if (bm.getActivePage() != null) saveViewTo(bm.getActivePage());
        if (!bm.openPage(pageId)) return;
        if (bm.getActivePage() != null) loadViewFrom(bm.getActivePage());
        rebuildBoardWidgets();
    }

    public void openPage(UUID pageId) {
        if (pageId != null) {
            openPage(pageId.toString());
        }
    }

    public void openPageAndFocusNode(String pageId, String nodeId) {
        if (pageId == null || pageId.isEmpty()) return;
        openPage(pageId);
        if (nodeId == null || nodeId.isEmpty() || getGraph() == null) return;
        CoreModelNode node = getGraph().findNodeById(nodeId);
        if (node != null) {
            setPanX((this.width / 2.0) - ((node.getPosX() + 16.0) * this.zoom));
            setPanY((this.height / 2.0) - ((node.getPosY() + 16.0) * this.zoom));
        }
    }

    public void openModuleSubPage(CoreModelNode moduleNode) {
        if (moduleNode == null || !moduleNode.isModule()) return;
        String subPageId = moduleNode.getSubPageId();
        if (subPageId == null || subPageId.isEmpty()) return;
        stopCanvasInteraction();
        CoreStoragePages.Page current = CoreStorage.getInstance().getActivePage();
        if (current != null) saveViewTo(current);
        if (CoreStorage.getInstance().openPage(subPageId)) {
            CoreStoragePages.Page sub = CoreStorage.getInstance().getActivePage();
            if (sub != null) loadViewFrom(sub);
            rebuildWidgets();
            ClientTutorial.getInstance().onSubpageEntered();
            CalcBoardClient.Safety.playSoundSafely(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.1F));
        }
    }

    public void returnToParentPage() {
        CoreStoragePages.Page current = CoreStorage.getInstance().getActivePage();
        if (current == null || !current.isModuleSubPage()) return;
        stopCanvasInteraction();
        saveViewTo(current);

        String parentPageId = current.getParentPageId();
        String parentModuleNodeId = current.getParentModuleNodeId();
        if (parentPageId == null || parentPageId.isEmpty() || !CoreStorage.getInstance().openPage(parentPageId)) {
            CoreStorage.getInstance().cleanupOrphanSubpages();
            rebuildWidgets();
            return;
        }

        CoreStoragePages.Page parentPage = CoreStorage.getInstance().getActivePage();
        if (parentPage != null) {
            loadViewFrom(parentPage);
            CoreModelNode parentNode = parentPage.getGraph().findNodeById(parentModuleNodeId);
            if (parentNode != null) {
                CoreSolverModules.syncModulePortsFromSubPage(parentNode, current);
                setPanX((width / 2.0) - (parentNode.getPosX() * zoom));
                setPanY((height / 2.0) - (parentNode.getPosY() * zoom));
            }
        }
        rebuildWidgets();
        ClientTutorial.getInstance().onSubpageExited();
        CalcBoardClient.Safety.playSoundSafely(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 0.9F));
    }

    public double getPanX() { return panX; }
    public void setPanX(double panX) {
        this.panX = panX;
        lastPanX = panX;
        CoreStoragePages.Page active = CoreStorage.getInstance().getActivePage();
        if (active != null) active.setPanX(panX);
    }
    public double getPanY() { return panY; }
    public void setPanY(double panY) {
        this.panY = panY;
        lastPanY = panY;
        CoreStoragePages.Page active = CoreStorage.getInstance().getActivePage();
        if (active != null) active.setPanY(panY);
    }
    public double getZoom() { return zoom; }
    public void setZoom(double zoom) {
        this.zoom = zoom;
        lastZoom = zoom;
        CoreStoragePages.Page active = CoreStorage.getInstance().getActivePage();
        if (active != null) active.setZoom(zoom);
    }

    private void updateSmoothPan() {
        long now = System.nanoTime();
        if (lastFrameTimeNano == 0) {
            lastFrameTimeNano = now;
            return;
        }
        double dt = (now - lastFrameTimeNano) / 1_000_000_000.0;
        lastFrameTimeNano = now;
        if (dt <= 0.0 || dt > 0.1) {
            dt = 0.016;
        }

        long window = isSmoothPanBlocked() ? 0L : CalcBoardClient.Safety.getWindowHandleSafely();
        if (window == 0L) {
            wasdVelX = 0.0;
            wasdVelY = 0.0;
            return;
        }

        double dirX = (isKeyDown(window, GLFW.GLFW_KEY_A, GLFW.GLFW_KEY_LEFT) ? 1.0 : 0.0) - (isKeyDown(window, GLFW.GLFW_KEY_D, GLFW.GLFW_KEY_RIGHT) ? 1.0 : 0.0);
        double dirY = (isKeyDown(window, GLFW.GLFW_KEY_W, GLFW.GLFW_KEY_UP) ? 1.0 : 0.0) - (isKeyDown(window, GLFW.GLFW_KEY_S, GLFW.GLFW_KEY_DOWN) ? 1.0 : 0.0);
        if (dirX != 0.0 && dirY != 0.0) {
            double norm = 1.0 / Math.sqrt(2.0);
            dirX *= norm;
            dirY *= norm;
        }

        if (dirX != 0.0 || dirY != 0.0) {
            double speed = (CalcBoardClient.Safety.isShiftDown() ? 850.0 : 420.0) / Math.max(0.2, zoom);
            double blend = Math.min(1.0, dt * 22.0);
            wasdVelX += (dirX * speed - wasdVelX) * blend;
            wasdVelY += (dirY * speed - wasdVelY) * blend;
        } else {
            wasdVelX *= Math.max(0.0, 1.0 - dt * 20.0);
            wasdVelY *= Math.max(0.0, 1.0 - dt * 20.0);
            if (Math.abs(wasdVelX) < 0.2) wasdVelX = 0.0;
            if (Math.abs(wasdVelY) < 0.2) wasdVelY = 0.0;
        }
        if (wasdVelX != 0.0 || wasdVelY != 0.0) {
            setPanX(panX + wasdVelX * dt);
            setPanY(panY + wasdVelY * dt);
        }
    }

    private static boolean isKeyDown(long window, int key, int altKey) {
        return InputConstants.isKeyDown(window, key) || InputConstants.isKeyDown(window, altKey);
    }

    private boolean isSmoothPanBlocked() {
        if (Screen.hasControlDown() || Screen.hasAltDown() || isAnyModalOpen() || pageBrowserDrawer.isOpen() || pageTabBar.isEditing()) return true;
        if (dialogManager.getSearchDialog() != null && dialogManager.getSearchDialog().isVisible()) return true;
        if (Viewer.isAnySearchFocused()) return true;
        if (getFocused() instanceof EditBox editBox && editBox.canConsumeInput()) return true;
        for (var nw : nodeWidgets) {
            if (nw.isAnyEditorActive()) return true;
        }
        return false;
    }

    public static double[] getNextNodeCenterPosition() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof ClientGuiScreen bs) {
            ClientGui.ViewportTransform transform = bs.getViewportTransform();
            return transform.isScaled()
                    ? getNextNodeCenterPosition(transform.getVirtualWidth(), transform.getVirtualHeight())
                    : getNextNodeCenterPosition(bs.width, bs.height);
        }
        if (mc.getWindow() != null) {
            ClientGui.ViewportTransform transform = new ClientGui.ViewportTransform();
            transform.update(mc);
            return getNextNodeCenterPosition(transform.getVirtualWidth(), transform.getVirtualHeight());
        }
        return getNextNodeCenterPosition(800, 600);
    }

    public static double[] getNextNodeCenterPosition(int screenW, int screenH) {
        return freeSpotNear(CoreStorage.getInstance().getActiveGraph(),
                (screenW / 2.0 - lastPanX) / lastZoom - 100.0, (screenH / 2.0 - lastPanY) / lastZoom - 40.0);
    }

    public double[] getScreenCenterCanvasPosition() {
        return freeSpotNear(getGraph(), (width / 2.0 - panX) / zoom - 100.0, (height / 2.0 - panY) / zoom - 40.0);
    }

    /** Steps diagonally away from (x, y) until no machine sits there, so new machines do not stack. */
    private static double[] freeSpotNear(CoreModelGraph graph, double x, double y) {
        while (graph != null && isNodeAt(graph, x, y)) {
            x += 24.0;
            y += 24.0;
        }
        return new double[]{x, y};
    }

    private static boolean isNodeAt(CoreModelGraph graph, double x, double y) {
        for (CoreModelNode n : graph.getNodes()) {
            if (Math.abs(n.getPosX() - x) < 20.0 && Math.abs(n.getPosY() - y) < 20.0) return true;
        }
        return false;
    }

    @Override
    public void onClose() {
        lastPanX = this.panX;
        lastPanY = this.panY;
        lastZoom = this.zoom;
        CoreStorage storage = CoreStorage.getInstance();
        if (storage.getActivePage() != null) saveViewTo(storage.getActivePage());
        storage.setSummaryOverlayCollapsed(this.summaryOverlay.isCollapsed());
        storage.setHotkeyHudExpanded(this.hotkeyHudWidget.isExpanded());
        storage.setFavoritesDockExpanded(this.favoritesDockWidget.isExpanded());
        storage.saveToFile(storage.getDefaultSaveFile(), this.panX, this.panY, this.zoom);
        CalcBoard.LOGGER.info("[GTCalcBoard] [UI] ClientGuiScreen closed. State saved.");
        ClientWeb.SyncBus.publishCurrentBoard();
        if (this.previousScreen != null && this.minecraft != null && this.minecraft.player != null && this.minecraft.player.isAlive()) {
            Screen prev = this.previousScreen;
            this.returningToPreviousScreen = true;
            this.previousScreen = null;
            this.minecraft.setScreen(prev);
        } else if (this.minecraft != null) {
            super.onClose();
        }
    }

    @Override
    public void closeScreen() {
        this.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return CoreStorage.getInstance().isPauseGameInSingleplayer();
    }
}
