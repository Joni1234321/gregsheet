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
public class ClientGuiScreen extends AbstractContainerScreen<ViewerEmiMenu> {
    public static double lastPanX = 0, lastPanY = 0;
    public static double lastZoom = 1.0;

    public double panX = lastPanX;
    public double panY = lastPanY;
    public double zoom = lastZoom;

    public final List<ClientGuiCard> nodeWidgets = new ArrayList<>();
    private final Map<CoreModelNode, ClientGuiCard> widgetByNode = new HashMap<>();
    private final Map<String, ClientGuiCard> widgetByNodeId = new HashMap<>();

    public final ClientGuiSelection selectionModel = new ClientGuiSelection();
    public final ClientGui.ViewportTransform viewportTransform = new ClientGui.ViewportTransform();
    public final ClientGuiPages.Tabs pageTabBar = new ClientGuiPages.Tabs(this);
    public final ClientGuiSummary summaryOverlay = new ClientGuiSummary(this);
    public final ClientGuiToolbar toolbarWidget = new ClientGuiToolbar(this);
    public final ClientGuiWidgets.HotkeyHud hotkeyHudWidget = new ClientGuiWidgets.HotkeyHud(this);
    public final ClientGuiWidgets.FavoritesDock favoritesDockWidget = new ClientGuiWidgets.FavoritesDock(this);
    public final ClientGuiPages.Browser pageBrowserDrawer = new ClientGuiPages.Browser(this);
    public final ClientGuiInput canvasHandler = new ClientGuiInput(this);
    public final ClientRender.Wires wireRenderer = new ClientRender.Wires();
    public final ClientGuiWidgets.DetailsPanel nodeInspectorPanel = new ClientGuiWidgets.DetailsPanel(this);
    public final ClientGuiWidgets.StatusBar statusBar = new ClientGuiWidgets.StatusBar(this);
    public final ClientGuiWidgets.ActivityBar leftActivityBar = new ClientGuiWidgets.ActivityBar(this);
    public final ClientGuiWidgets.SelectionBar selectionToolbarWidget = new ClientGuiWidgets.SelectionBar(this);

    public final ClientDialog dialogManager = new ClientDialog(this);
    private final ClientRender.Canvas canvasRenderer = new ClientRender.Canvas();
    public final ClientGuiActions actionHandler = new ClientGuiActions(this);

    public CoreSolverSummary.Balance cachedSummary = null;
    private CoreSolverSummary.Balance cachedSelectionSummary = null;
    private Set<String> lastSelectedNodeIds = Collections.emptySet();
    private boolean summaryDirty = true;
    public double lastMouseX, lastMouseY;
    private boolean summaryAutoCollapsedForInspector = false;
    private int nudgeScanTicks = 0;
    private boolean pngCaptureRequested;

    private double wasdVelX = 0.0;
    private double wasdVelY = 0.0;
    private long lastFrameTimeNano = 0;

    public Screen previousScreen;
    private boolean returningToPreviousScreen = false;

    public ClientGuiScreen(Screen previousScreen) {
        super(new ViewerEmiMenu(0, Minecraft.getInstance().player != null ? Minecraft.getInstance().player.getInventory() : null),
                Minecraft.getInstance().player != null ? Minecraft.getInstance().player.getInventory() : new Inventory(null),
                Component.translatable("gui.gtcalcboard.title"));
        this.previousScreen = previousScreen;
        this.imageWidth = 0;
        this.imageHeight = 0;
        CoreStoragePages.Page activePage = CoreStorage.getInstance().pageManager.getActivePage();
        if (activePage != null) {
            this.panX = activePage.panX;
            this.panY = activePage.panY;
            this.zoom = activePage.zoom;
        }
        lastPanX = this.panX;
        lastPanY = this.panY;
        lastZoom = this.zoom;
    }

    public static void openScreen(Screen previousScreen) {
        Minecraft mc = Minecraft.getInstance();
        if (previousScreen instanceof ClientGuiScreen existingBoard) {
            previousScreen = existingBoard.previousScreen;
        }
        ClientGuiScreen newScreen = new ClientGuiScreen(previousScreen);
        if (previousScreen != null) {
            mc.screen = null;
        }
        mc.setScreen(newScreen);
    }

    /**
     * Called by dev/hotpush/HotPushAgent before a push, from the agent's thread: saves the world like Save and Quit,
     * so a push that crashes the game loses nothing. Found by name, so keep it here.
     */
    public static String beforeHotPush() throws Exception {
        var server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null) return "";
        server.submit(() -> server.saveEverything(true, true, true)).get(60, java.util.concurrent.TimeUnit.SECONDS);
        return " World saved first.";
    }

    /** Called by dev/hotpush/HotPushAgent after a push, from the agent's thread. Found by name, so keep it here. */
    public static void afterHotPush(boolean textChanged) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (textChanged) mc.getLanguageManager().onResourceManagerReload(mc.getResourceManager());
            if (mc.screen instanceof ClientGuiScreen board) openScreen(board);
        });
    }

    @Override
    protected void renderBg(GuiGraphics guiGraphics, float partialTick, int mouseX, int mouseY) {}

    @Override
    protected void renderLabels(GuiGraphics guiGraphics, int mouseX, int mouseY) {}

    public CoreModelGraph getGraph() {
        return CoreStorage.getInstance().pageManager.getActiveGraph();
    }

    /** Sizes the screen to the board's own GUI scale when it differs from the game's. */
    private void applyViewportSize() {
        viewportTransform.update(this.minecraft);
        if (viewportTransform.isScaled()) {
            this.width = viewportTransform.virtualWidth;
            this.height = viewportTransform.virtualHeight;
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
            if (ClientTutorial.INSTANCE.isTutorialPage(page.id)) {
                ClientTutorial.INSTANCE.stopTutorial();
            }
        });
        rebuildWidgets();
        ClientWebIcons.Prewarmer.INSTANCE.enqueue(getGraph());
        ClientSearch.Cache.ensureGlobalRecipesCachedAsync(null);

        CoreStorage storage = CoreStorage.getInstance();
        this.summaryOverlay.setCollapsed(storage.isSummaryOverlayCollapsed() || this.width < 640);
        this.favoritesDockWidget.setExpanded(storage.isFavoritesDockExpanded());

        if (!storage.hasSeenWelcomePrompt() && getGraph().getNodes().isEmpty()) {
            dialogManager.welcomeDialog.show();
            summaryOverlay.setCollapsed(true);
            storage.setHasSeenWelcomePrompt(true);
            storage.saveToFile(storage.getDefaultSaveFile());
        }
        clearForeignWidgets();
        CompatGui.InventoryProfiles.ensureIntegrationHintInstalled();
        CalcBoard.LOGGER.info("[GTCalcBoard] [UI] ClientGuiScreen opened. (Active Page: '{}', Nodes: {}, Wires: {})",
                storage.pageManager.getActivePage() != null ? storage.pageManager.getActivePage().name : "Main",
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
            widgetByNodeId.put(node.id, nw);
        }
        ClientGuiCard oldTarget = nodeInspectorPanel.targetWidget;
        if (nodeInspectorPanel.isVisible() && oldTarget != null) {
            nodeInspectorPanel.setTargetWidget(widgetByNodeId.get(oldTarget.node.id));
        }
        markSummaryDirty();
    }

    public void markSummaryDirty() {
        this.summaryDirty = true;
        if (getGraph() != null) {
            getGraph().invalidatePortStatsCache();
        }
        wireRenderer.markDirty();
        dialogManager.markDirty();
        for (ClientGuiCard nw : nodeWidgets) {
            nw.textCache.markDirty();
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
            ClientTutorial.Nudges.INSTANCE.checkTriggers(CoreStorage.getInstance().pageManager.getActivePage());
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        boolean showDebug = CoreStorage.getInstance().isShowDebugInfo();
        ClientGui.Profiler profiler = ClientGui.Profiler.INSTANCE;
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
        if (getGraph().getNodes().isEmpty()) ClientRender.Hud.renderEmptyStart(graphics, font, getCanvasLeft(), width, height, localMouseX, localMouseY);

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
        hotkeyHudWidget.render(graphics, mouseX, mouseY, partialTicks);
        favoritesDockWidget.render(graphics, mouseX, mouseY, partialTicks);
        pageBrowserDrawer.render(graphics, mouseX, mouseY, partialTicks);

        updateGraphSummaryIfDirty();
        summaryOverlay.render(graphics, width, height, getActiveSummary(), mouseX, mouseY);

        nodeInspectorPanel.render(graphics, mouseX, mouseY, partialTicks);
        statusBar.render(graphics, mouseX, mouseY, partialTicks);
        selectionToolbarWidget.render(graphics, font, mouseX, mouseY);
        ClientRender.Hud.renderCentralLoadingCard(graphics, font, width, height, dialogManager.isAnyModalOpen(), favoritesDockWidget);

        if (dialogManager.isAnyModalOpen()) return;
        if (!pageBrowserDrawer.open) {
            clearDepth(graphics);
            if (!toolbarWidget.menuOpen) {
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
        if (dialogManager.isAnyModalOpen()) {
            clearDepth(graphics);
            dialogManager.renderModals(graphics, width, height, mouseX, mouseY, partialTicks);
        }
        if (canvasHandler.ctx.contextMenu != null) {
            canvasHandler.ctx.contextMenu.render(graphics, font, mouseX, mouseY);
        }
        ClientTutorialUi.Overlay.render(graphics, font, this, width, height, mouseX, mouseY);
        ClientTutorial.NudgeToast.render(graphics, font, width, height, mouseX, mouseY);
        ClientGuiWidgets.Notice.render(graphics, font, width, height);
    }

    public void updateGraphSummaryIfDirty() {
        if (summaryDirty || cachedSummary == null) {
            getGraph().cleanupInvalidConnections();
            List<CoreStoragePages.Page> pages = CoreStorage.getInstance().pageManager.getPages();
            if (pages != null && !pages.isEmpty()) {
                CoreSolverWorkspace.coordinate(pages);
            }
            cachedSummary = CoreSolverSummary.computeSummary(getGraph());
            summaryDirty = false;
            ClientTutorial.Nudges.INSTANCE.checkTriggers(CoreStorage.getInstance().pageManager.getActivePage());
        }
    }

    public static ClientGui.ViewportTransform getCurrentTransform() {
        return Minecraft.getInstance().screen instanceof ClientGuiScreen bs ? bs.viewportTransform : null;
    }

    public void onGuiScaleChanged() {
        viewportTransform.update(this.minecraft);
        this.width = viewportTransform.isScaled() ? viewportTransform.virtualWidth : this.minecraft.getWindow().getGuiScaledWidth();
        this.height = viewportTransform.isScaled() ? viewportTransform.virtualHeight : this.minecraft.getWindow().getGuiScaledHeight();
        rebuildWidgets();
    }

    /** The three start rows in the middle of an empty page. */
    private boolean emptyStartClicked(double vx, double vy, int button) {
        if (button != 0 || !getGraph().getNodes().isEmpty()) return false;
        switch (ClientRender.Hud.emptyStartRowAt(font, getCanvasLeft(), width, height, vx, vy)) {
            case 0 -> {
                double[] center = getScreenCenterCanvasPosition();
                dialogManager.searchDialog.openAt(center[0], center[1]);
            }
            case 1 -> toolbarWidget.actionHandler.importBlueprintFromClipboard();
            case 2 -> dialogManager.openTutorialLauncher();
            default -> { return false; }
        }
        return true;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double vx = viewportTransform.toVirtualX(mouseX);
        double vy = viewportTransform.toVirtualY(mouseY);
        if (dialogManager.handleMouseClicked(vx, vy, button, width, height)
                || ClientTutorialUi.Overlay.mouseClicked(this, width, height, vx, vy, button)
                || ClientTutorial.NudgeToast.mouseClicked(this, width, height, vx, vy, button)
                || (pageBrowserDrawer.open && pageBrowserDrawer.mouseClicked(vx, vy, button))
                || leftActivityBar.mouseClicked(vx, vy, button)
                || pageTabBar.mouseClicked(vx, vy, button)
                || favoritesDockWidget.mouseClicked(vx, vy, button)
                || hotkeyHudWidget.mouseClicked(vx, vy, button)) {
            return true;
        }
        if (nodeInspectorPanel.mouseClicked(vx, vy, button)
                || summaryOverlay.mouseClicked(vx, vy, button, width, height)
                || statusBar.mouseClicked(vx, vy, button)
                || toolbarWidget.mouseClicked(vx, vy, button)
                || selectionToolbarWidget.mouseClicked(vx, vy, button)
                || emptyStartClicked(vx, vy, button)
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
                || (pageBrowserDrawer.open && pageBrowserDrawer.mouseReleased(vx, vy, button))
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
                || (pageBrowserDrawer.open && pageBrowserDrawer.mouseDragged(vx, vy, button, vdx, vdy))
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
                || (pageBrowserDrawer.open && pageBrowserDrawer.mouseScrolled(vx, vy, delta))
                || favoritesDockWidget.mouseScrolled(vx, vy, delta)
                || pageTabBar.mouseScrolled(vx, vy, delta)) {
            return true;
        }
        if (nodeInspectorPanel.mouseScrolled(vx, vy, delta)
                || toolbarWidget.mouseScrolled(vx, vy, delta)
                || summaryOverlay.mouseScrolled(vx, vy, delta, width, height)
                || hotkeyHudWidget.mouseScrolled(vx, vy, delta)) {
            return true;
        }
        double canvasMouseX = toCanvasX(vx);
        double canvasMouseY = toCanvasY(vy);
        for (int i = nodeWidgets.size() - 1; i >= 0; i--) {
            if (nodeWidgets.get(i).mouseScrolled(canvasMouseX, canvasMouseY, delta)) return true;
        }
        if (canvasHandler.ctx.wires.handleWireScroll(canvasMouseX, canvasMouseY, delta, this)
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
            EditBox rb = pageTabBar.renameBox;
            if (rb != null && rb.isFocused()) return rb;
        }
        return pageBrowserDrawer.open ? pageBrowserDrawer.getFocusedEditBox() : null;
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
        CoreStoragePages.Page page = CoreStorage.getInstance().pageManager.getActivePage();
        if (page != null) page.historyManager.record(cmd);
    }
    public ClientGuiCard findWidgetForNode(CoreModelNode node) {
        if (node == null) return null;
        ClientGuiCard w = widgetByNode.get(node);
        return w != null ? w : widgetByNodeId.get(node.id);
    }
    /** Selected machines plus every machine inside a selected Box. */
    public Set<String> getEffectiveSelectedNodeIds() {
        Set<String> result = new LinkedHashSet<>(selectionModel.selectedNodeIds);
        Set<String> frameIds = selectionModel.selectedFrameIds;
        CoreModelGraph graph = getGraph();
        if (graph == null || frameIds.isEmpty()) return result;
        for (CoreModelBox frame : graph.getFrames()) {
            if (!frameIds.contains(frame.id)) continue;
            for (String nid : frame.containedNodeIds) {
                if (graph.findNodeById(nid) != null) result.add(nid);
            }
        }
        return result;
    }
    public void selectNode(String id, boolean multi) {
        selectionModel.select(id, multi);
        // Cards are small, so the Details panel is where a machine's settings live: it opens on click.
        if (!multi && id != null) {
            nodeInspectorPanel.setTargetWidget(widgetByNodeId.get(id));
        }
    }
    public void deselectNode(String id) {
        selectionModel.deselectNode(id);
        if (nodeInspectorPanel.isVisible() && nodeInspectorPanel.targetWidget != null && id.equals(nodeInspectorPanel.targetWidget.node.id)) {
            nodeInspectorPanel.close();
        }
    }

    public void onNodeInspectorOpened() {
        if (this.width < 760 && !summaryOverlay.collapsed) {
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
    public void flipSelectedNodes() { actionHandler.flipSelectedNodes(lastMouseX, lastMouseY); }
    public boolean openPortMenu(ClientGuiCard widget, boolean isInput, int portIndex) {
        ClientGuiCanvas.ContextMenu menu = canvasHandler.ctx.contextMenu;
        if (menu == null || widget.node.isBoundaryPin() || widget.node.isJunction()) return false;
        menu.openForPort(lastMouseX, lastMouseY, widget, isInput, portIndex);
        return true;
    }

    public void copyFlowAsPng() {
        ClientGui.PngExporter.request(this);
    }

    public void openWebDashboard() {
        if (CalcBoard.Config.ENABLE_LOCAL_WEB_SERVER != null && !CalcBoard.Config.ENABLE_LOCAL_WEB_SERVER.get()) {
            ClientGuiWidgets.Notice.show(Component.literal("⚠ ").append(Component.translatable("gui.gtcalcboard.web.disabled_hint")));
            dialogManager.openSettingsDialog(ClientDialogSettings.SettingsTab.WEB);
            return;
        }
        var daemon = ClientWeb.INSTANCE;
        if (!daemon.running) {
            daemon.start();
        }
        if (!daemon.running) {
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
    public Font getMinecraftFont() { return this.font; }

    public CoreSolverSummary.Balance getActiveSummary() {
        Set<String> selected = selectionModel.selectedNodeIds;
        if (selected.isEmpty()) {
            return cachedSummary;
        }
        if (cachedSelectionSummary == null || summaryDirty || !selected.equals(lastSelectedNodeIds)) {
            cachedSelectionSummary = CoreSolverSummary.computeSubsetSummary(getGraph(), selected);
            lastSelectedNodeIds = new HashSet<>(selected);
        }
        return cachedSelectionSummary;
    }
    public void performAutoConnectForSelection() {
        Set<String> targetNodeIds = getEffectiveSelectedNodeIds();
        if (targetNodeIds.size() >= 2) {
            toolbarWidget.actionHandler.performAutoConnectForSelection(targetNodeIds);
        }
    }
    public void openPageSettingsDialog() { dialogManager.openPageSettingsDialog(CoreStorage.getInstance().pageManager.getActivePage()); }

    /** Ends any wire drag or other canvas gesture before the page changes under it. */
    private void stopCanvasInteraction() {
        canvasHandler.stateMachine.returnToIdle();
        canvasHandler.ctx.wires.cancelWireDrag();
    }

    private void saveViewTo(CoreStoragePages.Page page) {
        page.panX = panX;
        page.panY = panY;
        page.setZoom(zoom);
    }

    private void loadViewFrom(CoreStoragePages.Page page) {
        setPanX(page.panX);
        setPanY(page.panY);
        setZoom(page.zoom);
    }

    public void openPage(String pageId) {
        if (pageId == null || pageId.isEmpty()) return;
        stopCanvasInteraction();
        CoreStorage bm = CoreStorage.getInstance();
        if (bm.pageManager.getActivePage() != null) saveViewTo(bm.pageManager.getActivePage());
        if (!bm.pageManager.openPage(pageId)) return;
        if (bm.pageManager.getActivePage() != null) loadViewFrom(bm.pageManager.getActivePage());
        rebuildWidgets();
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
            setPanX((this.width / 2.0) - ((node.posX + 16.0) * this.zoom));
            setPanY((this.height / 2.0) - ((node.posY + 16.0) * this.zoom));
        }
    }

    public void openModuleSubPage(CoreModelNode moduleNode) {
        if (moduleNode == null || !moduleNode.isModule()) return;
        String subPageId = moduleNode.getSubPageId();
        if (subPageId == null || subPageId.isEmpty()) return;
        stopCanvasInteraction();
        CoreStoragePages.Page current = CoreStorage.getInstance().pageManager.getActivePage();
        if (current != null) saveViewTo(current);
        if (CoreStorage.getInstance().pageManager.openPage(subPageId)) {
            CoreStoragePages.Page sub = CoreStorage.getInstance().pageManager.getActivePage();
            if (sub != null) loadViewFrom(sub);
            rebuildWidgets();
            ClientTutorial.INSTANCE.onSubpageEntered();
            CalcBoardClient.Safety.playSoundSafely(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.1F));
        }
    }

    public void returnToParentPage() {
        CoreStoragePages.Page current = CoreStorage.getInstance().pageManager.getActivePage();
        if (current == null || !current.isModuleSubPage()) return;
        stopCanvasInteraction();
        saveViewTo(current);

        String parentPageId = current.parentPageId;
        String parentModuleNodeId = current.parentModuleNodeId;
        if (parentPageId == null || parentPageId.isEmpty() || !CoreStorage.getInstance().pageManager.openPage(parentPageId)) {
            CoreStorage.getInstance().pageManager.cleanupOrphanSubpages();
            rebuildWidgets();
            return;
        }

        CoreStoragePages.Page parentPage = CoreStorage.getInstance().pageManager.getActivePage();
        if (parentPage != null) {
            loadViewFrom(parentPage);
            CoreModelNode parentNode = parentPage.graph.findNodeById(parentModuleNodeId);
            if (parentNode != null) {
                CoreSolverModules.syncModulePortsFromSubPage(parentNode, current);
                setPanX((width / 2.0) - (parentNode.posX * zoom));
                setPanY((height / 2.0) - (parentNode.posY * zoom));
            }
        }
        rebuildWidgets();
        ClientTutorial.INSTANCE.onSubpageExited();
        CalcBoardClient.Safety.playSoundSafely(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 0.9F));
    }
    public void setPanX(double panX) {
        this.panX = panX;
        lastPanX = panX;
        CoreStoragePages.Page active = CoreStorage.getInstance().pageManager.getActivePage();
        if (active != null) active.panX = panX;
    }
    public void setPanY(double panY) {
        this.panY = panY;
        lastPanY = panY;
        CoreStoragePages.Page active = CoreStorage.getInstance().pageManager.getActivePage();
        if (active != null) active.panY = panY;
    }
    public void setZoom(double zoom) {
        this.zoom = zoom;
        lastZoom = zoom;
        CoreStoragePages.Page active = CoreStorage.getInstance().pageManager.getActivePage();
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
        if (Screen.hasControlDown() || Screen.hasAltDown() || dialogManager.isAnyModalOpen() || pageBrowserDrawer.open || pageTabBar.isEditing()) return true;
        if (dialogManager.searchDialog != null && dialogManager.searchDialog.isVisible()) return true;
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
            ClientGui.ViewportTransform transform = bs.viewportTransform;
            return transform.isScaled()
                    ? getNextNodeCenterPosition(transform.virtualWidth, transform.virtualHeight)
                    : getNextNodeCenterPosition(bs.width, bs.height);
        }
        if (mc.getWindow() != null) {
            ClientGui.ViewportTransform transform = new ClientGui.ViewportTransform();
            transform.update(mc);
            return getNextNodeCenterPosition(transform.virtualWidth, transform.virtualHeight);
        }
        return getNextNodeCenterPosition(800, 600);
    }

    public static double[] getNextNodeCenterPosition(int screenW, int screenH) {
        return freeSpotNear(CoreStorage.getInstance().pageManager.getActiveGraph(),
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
            if (Math.abs(n.posX - x) < 20.0 && Math.abs(n.posY - y) < 20.0) return true;
        }
        return false;
    }

    @Override
    public void onClose() {
        lastPanX = this.panX;
        lastPanY = this.panY;
        lastZoom = this.zoom;
        CoreStorage storage = CoreStorage.getInstance();
        if (storage.pageManager.getActivePage() != null) saveViewTo(storage.pageManager.getActivePage());
        storage.setSummaryOverlayCollapsed(this.summaryOverlay.collapsed);
        storage.setFavoritesDockExpanded(this.favoritesDockWidget.expanded);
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
    public boolean isPauseScreen() {
        return CoreStorage.getInstance().isPauseGameInSingleplayer();
    }
}
