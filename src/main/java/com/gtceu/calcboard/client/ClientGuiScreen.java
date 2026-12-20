package com.gtceu.calcboard.client;
import com.gtceu.calcboard.CalcBoardMod;
import com.gtceu.calcboard.compat.CompatGui;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.viewer.*;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreModelTypes.Side;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;
import static com.gtceu.calcboard.core.CoreUtil.blank;
import static com.gtceu.calcboard.client.ClientGui.Safety.*;
/** The calculator screen: holds the board, pop-ups and actions. */
public class ClientGuiScreen extends AbstractContainerScreen<ViewerEmiMenu> {
    public static double lastPanX = 0, lastPanY = 0;
    public static double lastZoom = 1.0;
    public double panX = lastPanX;
    public double panY = lastPanY;
    public double zoom = lastZoom;
    public final List<ClientGuiCard> nodeWidgets = new ArrayList<>();
    private final Map<CoreModelNode, ClientGuiCard> widgetByNode = new HashMap<>();
    private final Map<String, ClientGuiCard> widgetByNodeId = new HashMap<>();
    public final ClientGui.Selection selectionModel = new ClientGui.Selection();
    public final ClientGui.ViewportTransform viewportTransform = new ClientGui.ViewportTransform();
    public final ClientGuiPages.Tabs pageTabBar = new ClientGuiPages.Tabs(this);
    public final ClientGuiSummary summaryOverlay = new ClientGuiSummary(this);
    public final ClientGuiToolbar toolbarWidget = new ClientGuiToolbar(this);
    public final ClientGuiWidgets.HotkeyHud hotkeyHudWidget = new ClientGuiWidgets.HotkeyHud(this);
    public final ClientGuiWidgets.FavoritesDock favoritesDockWidget = new ClientGuiWidgets.FavoritesDock(this);
    public final ClientGuiPages.Browser pageBrowserDrawer = new ClientGuiPages.Browser(this);
    /** The left panel holding the Overview, the page list and the favourites above. */
    public final ClientGuiDock dock = new ClientGuiDock(this);
    public final ClientGuiInput canvasHandler = new ClientGuiInput(this);
    public final ClientRender.Wires wireRenderer = new ClientRender.Wires();
    public final ClientGuiWidgets.DetailsPanel detailsPanel = new ClientGuiWidgets.DetailsPanel(this);
    public final ClientGuiWidgets.StatusBar statusBar = new ClientGuiWidgets.StatusBar(this);
    public final ClientGuiWidgets.SelectionBar selectionToolbarWidget = new ClientGuiWidgets.SelectionBar(this);
    public final ClientDialog dialogManager = new ClientDialog(this);
    private final ClientRender.Canvas canvasRenderer = new ClientRender.Canvas();
    public final ClientGuiActions actionHandler = new ClientGuiActions(this);
    public CoreSolverSummary.Balance cachedSummary = null;
    private CoreSolverSummary.Balance cachedSelectionSummary = null;
    private Set<String> lastSelectedNodeIds = Collections.emptySet();
    private Toggle summaryDirty = Toggle.ON;
    public double lastMouseX, lastMouseY;
    private int nudgeScanTicks = 0;
    private Toggle pngCaptureRequested = Toggle.OFF;
    private double wasdVelX = 0.0;
    private double wasdVelY = 0.0;
    private long lastFrameTimeNano = 0;
    public Screen previousScreen;
    private Toggle returningToPreviousScreen = Toggle.OFF;

    public ClientGuiScreen(Screen previousScreen) {
        super(new ViewerEmiMenu(0, Minecraft.getInstance().player != null ? Minecraft.getInstance().player.getInventory() : null), Minecraft.getInstance().player != null ? Minecraft.getInstance().player.getInventory() : new Inventory(null), Component.translatable("gui.gtcalcboard.title"));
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
        if (previousScreen instanceof ClientGuiScreen existingBoard) { previousScreen = existingBoard.previousScreen; }
        ClientGuiScreen newScreen = new ClientGuiScreen(previousScreen);
        if (previousScreen != null) { mc.screen = null; }
        mc.setScreen(newScreen);
    }

    /** Saves the world before a live push (dev/hotpush), so a crash loses nothing. Found by name: keep it here. */
    public static String beforeHotPush() throws Exception {
        var server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null) return "";
        server.submit(() -> server.saveEverything(true, true, true)).get(60, java.util.concurrent.TimeUnit.SECONDS);
        return " World saved first.";
    }

    /** Runs a ClientCheck for dev/check.ps1 and returns its report. Found by name: keep it here. */
    public static String runCheck(String name, String outDir) throws Exception { return ClientCheck.run(name, java.nio.file.Path.of(outDir)); }

    /** Called by dev/hotpush/HotPushAgent after a push, from the agent's thread. Found by name, so keep it here. */
    public static void afterHotPush(Toggle textChanged) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (textChanged == Toggle.ON) mc.getLanguageManager().onResourceManagerReload(mc.getResourceManager());
            if (mc.screen instanceof ClientGuiScreen board) openScreen(board);
        });
    }

    @Override protected void renderBg(GuiGraphics guiGraphics, float partialTick, int mouseX, int mouseY) {}
    @Override protected void renderLabels(GuiGraphics guiGraphics, int mouseX, int mouseY) {}
    public CoreModelGraph getGraph() { return CoreStorage.getInstance().pageManager.getActiveGraph(); }

    /** Sizes the screen to the board's own GUI scale when it differs from the game's. */
    private void applyViewportSize() {
        viewportTransform.update(this.minecraft);
        setZoom(zoom);
        if (viewportTransform.isScaled()) {
            this.width = viewportTransform.virtualWidth;
            this.height = viewportTransform.virtualHeight;
        }
    }

    @Override protected void init() {
        if (this.minecraft == null || this.minecraft.player == null || this.minecraft.level == null) {
            if (this.minecraft != null) this.minecraft.setScreen(null);
            return;
        }
        super.init();
        clearForeignWidgets();
        applyViewportSize();
        dialogManager.init();
        CoreStorage.getInstance().setPageRemovalListener(page -> {
            if (ClientTutorial.INSTANCE.isTutorialPage(page.id)) { ClientTutorial.INSTANCE.stopTutorial(); }
        });
        rebuildWidgets();
        ClientWebIcons.Prewarmer.INSTANCE.enqueue(getGraph());
        ClientSearch.Cache.ensureGlobalRecipesCachedAsync(null);
        CoreStorage storage = CoreStorage.getInstance();
        dock.setFolded(storage.isSummaryOverlayCollapsed() || this.width < 640 ? Toggle.ON : Toggle.OFF);
        if (!storage.hasSeenWelcomePrompt() && getGraph().getNodes().isEmpty()) {
            dialogManager.welcomeDialog.show();
            dock.setFolded(Toggle.ON);
            storage.setHasSeenWelcomePrompt(Toggle.ON);
            storage.saveToFile(storage.getDefaultSaveFile());
        }
        clearForeignWidgets();
        CompatGui.InventoryProfiles.ensureIntegrationHintInstalled();
        CalcBoardMod.LOGGER.info("[GTCalcBoard] [UI] ClientGuiScreen opened. (Active Page: '{}', Nodes: {}, Wires: {})", storage.pageManager.getActivePage() != null ? storage.pageManager.getActivePage().name : "Main", getGraph().getNodes().size(), getGraph().getConnections().size());
    }

    @Override public void removed() {
        dialogManager.destroy();
        if (this.returningToPreviousScreen == Toggle.OFF) { super.removed(); }
    }

    public void clearForeignWidgets() { this.clearWidgets(); }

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
        ClientGuiCard oldTarget = detailsPanel.targetWidget;
        if (detailsPanel.isVisible() && oldTarget != null) { detailsPanel.setTargetWidget(widgetByNodeId.get(oldTarget.node.id)); }
        markSummaryDirty();
    }

    public void markSummaryDirty() {
        this.summaryDirty = Toggle.ON;
        if (getGraph() != null) { getGraph().invalidatePortStatsCache(); }
        wireRenderer.markDirty();
        dialogManager.markDirty();
        for (ClientGuiCard nw : nodeWidgets) { nw.textCache.markDirty(); }
        ClientWeb.SyncBus.boardChanged();
    }

    @Override public void containerTick() {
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
        dock.tick();
        ClientWeb.SyncBus.tick();
        if (++nudgeScanTicks % 20 == 0) { ClientTutorial.Nudges.INSTANCE.checkTriggers(CoreStorage.getInstance().pageManager.getActivePage()); }
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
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
        if (pngCaptureRequested == Toggle.ON) {
            pngCaptureRequested = Toggle.OFF;
            graphics.flush();
            ClientGui.PngExporter.capture(this);
        }
        graphics.pose().pushPose();
        viewportTransform.applyPose(graphics.pose());
        if (showDebug) profiler.startSection("Background");
        graphics.fill(0, 0, width, height, ClientGui.Theme.CANVAS);
        ClientRender.Hud.renderGridBackground(graphics, width, height, panX, panY, zoom);
        if (getGraph().getNodes().isEmpty()) ClientRender.Hud.renderEmptyStart(graphics, font, getCanvasLeft(), width, height, localMouseX, localMouseY);
        canvasHandler.tick();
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
        updateGraphSummaryIfDirty();
        dock.render(graphics, mouseX, mouseY, partialTicks);
        toolbarWidget.render(graphics, mouseX, mouseY);
        hotkeyHudWidget.render(graphics, mouseX, mouseY, partialTicks);
        detailsPanel.render(graphics, mouseX, mouseY, partialTicks);
        statusBar.render(graphics, mouseX, mouseY, partialTicks);
        selectionToolbarWidget.render(graphics, font, mouseX, mouseY);
        ClientRender.Hud.renderCentralLoadingCard(graphics, font, width, height, dialogManager.isAnyModalOpen() ? Toggle.ON : Toggle.OFF, favoritesDockWidget);
        if (dialogManager.isAnyModalOpen()) return;
        clearDepth(graphics);
        if (toolbarWidget.menuOpen == Toggle.OFF && !dock.renderTooltips(graphics, font, mouseX, mouseY)) { ClientRenderTooltips.Board.renderTooltips(this, graphics, font, mouseX, mouseY); }
        toolbarWidget.renderTooltips(graphics, font, mouseX, mouseY);
        statusBar.renderTooltips(graphics, font, mouseX, mouseY);
        pageTabBar.renderTooltips(graphics, font, mouseX, mouseY);
        selectionToolbarWidget.renderTooltips(graphics, font, mouseX, mouseY);
        detailsPanel.renderTooltips(graphics, font, mouseX, mouseY);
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
        if (canvasHandler.ctx.contextMenu != null) { canvasHandler.ctx.contextMenu.render(graphics, font, mouseX, mouseY); }
        ClientTutorialUi.Overlay.render(graphics, font, this, width, height, mouseX, mouseY);
        ClientTutorial.NudgeToast.render(graphics, this, mouseX, mouseY);
        ClientGuiWidgets.Notice.render(graphics, font, width, height);
    }

    public void updateGraphSummaryIfDirty() {
        if (summaryDirty == Toggle.ON || cachedSummary == null) {
            getGraph().cleanupInvalidConnections();
            var pages = CoreStorage.getInstance().pageManager.getPages();
            if (!blank(pages)) { CoreSolverWorkspace.coordinate(pages); }
            cachedSummary = CoreSolverSummary.computeSummary(getGraph());
            summaryDirty = Toggle.OFF;
            ClientTutorial.Nudges.INSTANCE.checkTriggers(CoreStorage.getInstance().pageManager.getActivePage());
        }
    }

    public static ClientGui.ViewportTransform getCurrentTransform() { return Minecraft.getInstance().screen instanceof ClientGuiScreen bs ? bs.viewportTransform : null; }

    public void onGuiScaleChanged() {
        viewportTransform.update(this.minecraft);
        setZoom(zoom);
        this.width = viewportTransform.isScaled() ? viewportTransform.virtualWidth : this.minecraft.getWindow().getGuiScaledWidth();
        this.height = viewportTransform.isScaled() ? viewportTransform.virtualHeight : this.minecraft.getWindow().getGuiScaledHeight();
        rebuildWidgets();
    }

    /** The three start rows in the middle of an empty page. */
    private boolean emptyStartClicked(double vx, double vy, int button) {
        ClientRender.Hud.StartRow row = button != 0 || !getGraph().getNodes().isEmpty() ? null : ClientRender.Hud.emptyStartRowAt(font, getCanvasLeft(), width, height, vx, vy);
        if (row == null) return false;
        switch (row) {
            case SEARCH -> {
                double[] center = getScreenCenterCanvasPosition();
                dialogManager.searchDialog.openAt(center[0], center[1]);
            }
            case IMPORT -> dialogManager.openBlueprints(ClientDialogBlueprints.Tab.IMPORT);
            case TUTORIAL -> dialogManager.openTutorialLauncher();
        }
        return true;
    }

    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double vx = viewportTransform.toVirtualX(mouseX);
        double vy = viewportTransform.toVirtualY(mouseY);
        if (dialogManager.handleMouseClicked(vx, vy, button, width, height) || canvasHandler.ctx.contextMenu.mouseClicked(vx, vy, button) || (toolbarWidget.menuOpen == Toggle.ON && toolbarWidget.mouseClicked(vx, vy, button)) || ClientTutorialUi.Overlay.mouseClicked(this, width, height, vx, vy, button) || ClientTutorial.NudgeToast.mouseClicked(vx, vy, button) || pageTabBar.mouseClicked(vx, vy, button) || dock.mouseClicked(vx, vy, button) || hotkeyHudWidget.mouseClicked(vx, vy, button)) { return true; }
        if (detailsPanel.mouseClicked(vx, vy, button) || statusBar.mouseClicked(vx, vy, button) || toolbarWidget.mouseClicked(vx, vy, button) || selectionToolbarWidget.mouseClicked(vx, vy, button) || emptyStartClicked(vx, vy, button) || canvasHandler.mouseClicked(vx, vy, button)) { return true; }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override public boolean mouseReleased(double mouseX, double mouseY, int button) {
        double vx = viewportTransform.toVirtualX(mouseX);
        double vy = viewportTransform.toVirtualY(mouseY);
        if (dialogManager.handleMouseReleased(vx, vy, button) || dock.mouseReleased(vx, vy, button) || hotkeyHudWidget.mouseReleased(vx, vy, button) || pageTabBar.mouseReleased(vx, vy, button) || toolbarWidget.mouseReleased(vx, vy, button) || canvasHandler.mouseReleased(vx, vy, button)) { return true; }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        double vx = viewportTransform.toVirtualX(mouseX);
        double vy = viewportTransform.toVirtualY(mouseY);
        double vdx = viewportTransform.toVirtualX(dragX);
        double vdy = viewportTransform.toVirtualY(dragY);
        if (dialogManager.handleMouseDragged(vx, vy, button, vdx, vdy, width, height) || dock.mouseDragged(vx, vy, button, vdx, vdy) || hotkeyHudWidget.mouseDragged(vx, vy, button, vdx, vdy) || pageTabBar.mouseDragged(vx, vy, button, vdx, vdy) || toolbarWidget.mouseDragged(vx, vy, button, vdx, vdy) || canvasHandler.mouseDragged(vx, vy, button, vdx, vdy)) { return true; }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        double vx = viewportTransform.toVirtualX(mouseX);
        double vy = viewportTransform.toVirtualY(mouseY);
        if (dialogManager.handleMouseScrolled(vx, vy, delta) || toolbarWidget.mouseScrolled(vx, vy, delta) || dock.mouseScrolled(vx, vy, delta) || pageTabBar.mouseScrolled(vx, vy, delta)) { return true; }
        if (detailsPanel.mouseScrolled(vx, vy, delta) || hotkeyHudWidget.mouseScrolled(vx, vy, delta)) { return true; }
        double canvasMouseX = toCanvasX(vx);
        double canvasMouseY = toCanvasY(vy);
        for (int i = nodeWidgets.size() - 1; i >= 0; i--) { if (nodeWidgets.get(i).mouseScrolled(canvasMouseX, canvasMouseY, delta)) return true; }
        if (canvasHandler.ctx.wires.handleWireScroll(canvasMouseX, canvasMouseY, delta, this) || canvasHandler.mouseScrolled(vx, vy, delta)) { return true; }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override public boolean charTyped(char codePoint, int modifiers) {
        if (ClientGuiHotkeys.Keybinds.handleCharTyped(this, codePoint, modifiers)) return true;
        return super.charTyped(codePoint, modifiers);
    }

    @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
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
        return dock.getFocusedEditBox();
    }

    @Override public GuiEventListener getFocused() {
        GuiEventListener active = getActiveFocusedWidget();
        return active != null ? active : super.getFocused();
    }

    @Override public List<? extends GuiEventListener> children() {
        var all = new ArrayList<GuiEventListener>(super.children());
        GuiEventListener active = getActiveFocusedWidget();
        if (active != null && !all.contains(active)) { all.add(active); }
        return all;
    }

    public double toCanvasX(double screenX) { return (screenX - panX) / zoom; }
    public double toCanvasY(double screenY) { return (screenY - panY) / zoom; }
    public double toScreenX(double canvasX) { return canvasX * zoom + panX; }
    public double toScreenY(double canvasY) { return canvasY * zoom + panY; }

    /** Where the top bars start. Other mods' buttons are cleared every frame, so nothing sits left of them. */
    public int getDynamicLeftMargin() { return 6; }

    public int getPageTabY() { return 2; }
    public int getToolbarY() { return 22; }
    public int getHeaderBottomY() { return 44; }
    /** Where the board starts: right of the left dock, open or folded. */
    public int getCanvasLeft() { return dock.reservedWidth(); }
    public int getSummaryRightOffset() { return detailsPanel.isVisible() ? detailsPanel.getPanelWidth() + 6 : 0; }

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
        Set<String> boxIds = selectionModel.selectedBoxIds;
        CoreModelGraph graph = getGraph();
        if (graph == null || boxIds.isEmpty()) return result;
        for (CoreModelBox box : graph.getBoxes()) {
            if (!boxIds.contains(box.id)) continue;
            for (String nid : box.containedNodeIds) { if (graph.findNodeById(nid) != null) result.add(nid); }
        }
        return result;
    }

    public void selectNode(String id, Toggle multi) {
        selectionModel.select(id, multi);
        // Cards are small, so the Details panel is where a machine's settings live: it opens on click.
        if (multi == Toggle.OFF && id != null) { detailsPanel.setTargetWidget(widgetByNodeId.get(id)); }
    }

    public void deselectNode(String id) {
        selectionModel.deselectNode(id);
        if (detailsPanel.isVisible() && detailsPanel.targetWidget != null && id.equals(detailsPanel.targetWidget.node.id)) { detailsPanel.close(); }
    }

    public void onDetailsOpened() { dock.onDetailsOpened(); }
    public void onDetailsClosed() { dock.onDetailsClosed(); }

    public void clearSelection() {
        selectionModel.clear();
        detailsPanel.close();
    }

    public void selectAll() { selectionModel.selectAll(this); }
    public void deleteSelection() { selectionModel.deleteSelection(this); }
    public void copySelection() { selectionModel.copySelection(this); }
    public void pasteSelection(double canvasX, double canvasY) { selectionModel.pasteSelection(this, canvasX, canvasY); }
    public void cutSelection() { selectionModel.cutSelection(this); }
    public void duplicateSelection() { selectionModel.duplicateSelection(this, lastMouseX, lastMouseY); }
    public void flipSelectedNodes() { actionHandler.flipSelectedNodes(lastMouseX, lastMouseY); }

    public boolean openPortMenu(ClientGuiCard widget, Side side, int portIndex) {
        ClientGuiCanvas.ContextMenu menu = canvasHandler.ctx.contextMenu;
        if (menu == null || widget.node.isJunction()) return false;
        menu.openForPort(lastMouseX, lastMouseY, widget, side, portIndex);
        return true;
    }

    public void copyFlowAsPng() { ClientGui.PngExporter.request(this); }
    /** Board pictures and blueprint files dropped on the board open as new pages. */
    @Override public void onFilesDrop(List<Path> paths) { paths.forEach(p -> dialogManager.blueprintsDialog.importDropped(p.toFile())); }

    public void openWebDashboard() {
        if (CalcBoardMod.Config.ENABLE_LOCAL_WEB_SERVER != null && !CalcBoardMod.Config.ENABLE_LOCAL_WEB_SERVER.get()) {
            ClientGuiWidgets.Notice.problem(Component.translatable("gui.gtcalcboard.web.disabled_hint"));
            dialogManager.openSettingsDialog(ClientDialogTools.Settings.SettingsTab.WEB);
            return;
        }
        var daemon = ClientWeb.INSTANCE;
        if (daemon.running == Toggle.OFF) { daemon.start(); }
        if (daemon.running == Toggle.OFF) {
            ClientGuiWidgets.Notice.problem(Component.translatable("gui.gtcalcboard.web.bind_failed"));
            return;
        }
        String url = daemon.getUrl();
        try { net.minecraft.Util.getPlatform().openUri(java.net.URI.create(url)); } catch (Throwable t) {
            CalcBoardMod.LOGGER.warn("[GTCalcBoard] Failed to open system browser for web dashboard: {}", t.getMessage());
        }
        try { Minecraft.getInstance().keyboardHandler.setClipboard(url); } catch (Throwable ignored) {}
        ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.web.opened", url));
    }

    public void requestPngCapture() { pngCaptureRequested = Toggle.ON; }
    public Font getMinecraftFont() { return this.font; }

    public CoreSolverSummary.Balance getActiveSummary() {
        Set<String> selected = selectionModel.selectedNodeIds;
        if (selected.isEmpty()) { return cachedSummary; }
        if (cachedSelectionSummary == null || summaryDirty == Toggle.ON || !selected.equals(lastSelectedNodeIds)) {
            cachedSelectionSummary = CoreSolverSummary.computeSubsetSummary(getGraph(), selected);
            lastSelectedNodeIds = new HashSet<>(selected);
        }
        return cachedSelectionSummary;
    }

    public void performAutoConnectForSelection() {
        Set<String> targetNodeIds = getEffectiveSelectedNodeIds();
        if (targetNodeIds.size() >= 2) { toolbarWidget.actionHandler.performAutoConnectForSelection(targetNodeIds); }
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
        if (blank(pageId)) return;
        stopCanvasInteraction();
        CoreStorage bm = CoreStorage.getInstance();
        if (bm.pageManager.getActivePage() != null) saveViewTo(bm.pageManager.getActivePage());
        if (!bm.pageManager.openPage(pageId)) return;
        if (bm.pageManager.getActivePage() != null) loadViewFrom(bm.pageManager.getActivePage());
        rebuildWidgets();
    }

    public void openPage(UUID pageId) {
        if (pageId != null) { openPage(pageId.toString()); }
    }

    public void openPageAndFocusNode(String pageId, String nodeId) {
        if (blank(pageId)) return;
        openPage(pageId);
        if (blank(nodeId) || getGraph() == null) return;
        CoreModelNode node = getGraph().findNodeById(nodeId);
        if (node != null) {
            setPanX((this.width / 2.0) - ((node.posX + 16.0) * this.zoom));
            setPanY((this.height / 2.0) - ((node.posY + 16.0) * this.zoom));
        }
    }

    public void openModuleSubPage(CoreModelNode moduleNode) {
        if (moduleNode == null || !moduleNode.isModule()) return;
        String subPageId = moduleNode.getSubPageId();
        if (blank(subPageId)) return;
        stopCanvasInteraction();
        CoreStoragePages.Page current = CoreStorage.getInstance().pageManager.getActivePage();
        if (current != null) saveViewTo(current);
        if (CoreStorage.getInstance().pageManager.openPage(subPageId)) {
            CoreStoragePages.Page sub = CoreStorage.getInstance().pageManager.getActivePage();
            if (sub != null) loadViewFrom(sub);
            rebuildWidgets();
            ClientTutorial.INSTANCE.onSubpageEntered();
            clickSound(1.1F);
        }
    }

    public void returnToParentPage() {
        CoreStoragePages.Page current = CoreStorage.getInstance().pageManager.getActivePage();
        if (current == null || !current.isModuleSubPage()) return;
        stopCanvasInteraction();
        saveViewTo(current);
        String parentPageId = current.parentPageId;
        String parentModuleNodeId = current.parentModuleNodeId;
        if (blank(parentPageId) || !CoreStorage.getInstance().pageManager.openPage(parentPageId)) {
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
        clickSound(0.9F);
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

    /** The zoom rounded down so a board pixel covers whole screen pixels and text stays sharp; left free when zoomed out below one screen pixel. */
    public double crispZoom(double zoom) { double px = viewportTransform.pixels(); return zoom * px < 1 ? zoom : Math.floor(zoom * px + 1e-6) / px; }

    public void setZoom(double zoom) {
        zoom = crispZoom(zoom);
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
        if (dt <= 0.0 || dt > 0.1) { dt = 0.016; }
        long window = isSmoothPanBlocked() ? 0L : ClientGui.Safety.getWindowHandleSafely();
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
            double speed = (ClientGui.Safety.isShiftDown() ? 850.0 : 420.0) / Math.max(0.2, zoom);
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

    private static boolean isKeyDown(long window, int key, int altKey) { return InputConstants.isKeyDown(window, key) || InputConstants.isKeyDown(window, altKey); }

    private boolean isSmoothPanBlocked() {
        if (Screen.hasControlDown() || Screen.hasAltDown() || dialogManager.isAnyModalOpen() || pageTabBar.isEditing()) return true;
        if (dialogManager.searchDialog != null && dialogManager.searchDialog.isVisible()) return true;
        if (Viewer.isAnySearchFocused()) return true;
        if (getFocused() instanceof EditBox editBox && editBox.canConsumeInput()) return true;
        for (var nw : nodeWidgets) { if (nw.isAnyEditorActive()) return true; }
        return false;
    }

    public static double[] getNextNodeCenterPosition() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof ClientGuiScreen bs) {
            ClientGui.ViewportTransform transform = bs.viewportTransform;
            return transform.isScaled() ? getNextNodeCenterPosition(transform.virtualWidth, transform.virtualHeight) : getNextNodeCenterPosition(bs.width, bs.height);
        }
        if (mc.getWindow() != null) {
            ClientGui.ViewportTransform transform = new ClientGui.ViewportTransform();
            transform.update(mc);
            return getNextNodeCenterPosition(transform.virtualWidth, transform.virtualHeight);
        }
        return getNextNodeCenterPosition(800, 600);
    }

    public static double[] getNextNodeCenterPosition(int screenW, int screenH) { return freeSpotNear(CoreStorage.getInstance().pageManager.getActiveGraph(), (screenW / 2.0 - lastPanX) / lastZoom - CoreModelNode.DEFAULT_CARD_WIDTH / 2.0, (screenH / 2.0 - lastPanY) / lastZoom - 40.0); }
    public double[] getScreenCenterCanvasPosition() { return freeSpotNear(getGraph(), (width / 2.0 - panX) / zoom - CoreModelNode.DEFAULT_CARD_WIDTH / 2.0, (height / 2.0 - panY) / zoom - 40.0); }

    /** Steps diagonally away from (x, y) until no machine sits there, so new machines do not stack. */
    private static double[] freeSpotNear(CoreModelGraph graph, double x, double y) {
        while (graph != null && isNodeAt(graph, x, y)) {
            x += 24.0;
            y += 24.0;
        }
        return new double[]{x, y};
    }

    private static boolean isNodeAt(CoreModelGraph graph, double x, double y) {
        for (CoreModelNode n : graph.getNodes()) { if (Math.abs(n.posX - x) < 20.0 && Math.abs(n.posY - y) < 20.0) return true; }
        return false;
    }

    @Override public void onClose() {
        lastPanX = this.panX;
        lastPanY = this.panY;
        lastZoom = this.zoom;
        CoreStorage storage = CoreStorage.getInstance();
        if (storage.pageManager.getActivePage() != null) saveViewTo(storage.pageManager.getActivePage());
        storage.setSummaryOverlayCollapsed(dock.isFolded() ? Toggle.ON : Toggle.OFF);
        storage.setDockTab(dock.tab().name());
        storage.saveToFile(storage.getDefaultSaveFile(), this.panX, this.panY, this.zoom);
        CalcBoardMod.LOGGER.info("[GTCalcBoard] [UI] ClientGuiScreen closed. State saved.");
        ClientWeb.SyncBus.publishCurrentBoard();
        if (this.previousScreen != null && this.minecraft != null && this.minecraft.player != null && this.minecraft.player.isAlive()) {
            Screen prev = this.previousScreen;
            this.returningToPreviousScreen = Toggle.ON;
            this.previousScreen = null;
            this.minecraft.setScreen(prev);
        }
        else if (this.minecraft != null) { super.onClose(); }
    }

    @Override public boolean isPauseScreen() { return CoreStorage.getInstance().isPauseGameInSingleplayer(); }
}
