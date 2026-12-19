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
public class ClientGuiScreen extends AbstractContainerScreen<IntegrationEmiMenu> implements ClientGui.ScreenContext {
    public static final int LEFT_MARGIN = 48;
    private static long lastBoardScreenActiveTime = 0;

    public static double lastPanX = 0, lastPanY = 0;
    public static double lastZoom = 1.0;

    private double panX = lastPanX;
    private double panY = lastPanY;
    private double zoom = lastZoom;

    private final List<ClientGuiNode> nodeWidgets = new ArrayList<>();
    private final Map<ApiModelNode, ClientGuiNode> widgetByNode = new HashMap<>();
    private final Map<String, ClientGuiNode> widgetByNodeId = new HashMap<>();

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
    private final Navigation navigationHandler = new Navigation(this);
    private final InputRouter inputRouter = new InputRouter(this);
    private final Layers widgetLayerRenderer = new Layers(this);

    private ApiSolverSummary.Balance cachedSummary = null;
    private ApiSolverSummary.Balance cachedSelectionSummary = null;
    private Set<String> lastSelectedNodeIds = java.util.Collections.emptySet();
    private boolean summaryDirty = true;
    private double lastMouseX, lastMouseY;
    private boolean summaryAutoCollapsedForInspector = false;
    private int nudgeScanTicks = 0;

    private Screen previousScreen = null;
    private boolean returningToPreviousScreen = false;

    public ClientGuiScreen() {
        this((Screen) null);
    }

    public ClientGuiScreen(Screen previousScreen) {
        this(new IntegrationEmiMenu(0, Minecraft.getInstance() != null && Minecraft.getInstance().player != null ? Minecraft.getInstance().player.getInventory() : null), previousScreen);
    }

    public ClientGuiScreen(IntegrationEmiMenu menu) {
        this(menu, null);
    }

    public ClientGuiScreen(IntegrationEmiMenu menu, Screen previousScreen) {
        super(menu, Minecraft.getInstance() != null && Minecraft.getInstance().player != null ? Minecraft.getInstance().player.getInventory() : new Inventory(null), Component.translatable("gui.gtcalcboard.title"));
        this.previousScreen = previousScreen;
        this.imageWidth = 0;
        this.imageHeight = 0;
        ApiStoragePages.Page activePage = ApiStorage.getInstance().getActivePage();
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
        if (mc == null) return;
        if (previousScreen instanceof ClientGuiScreen existingBoard) {
            previousScreen = existingBoard.getPreviousScreen();
        }
        ClientGuiScreen newScreen = new ClientGuiScreen(previousScreen);
        if (previousScreen != null) {
            mc.screen = null;
        }
        mc.setScreen(newScreen);
    }

    public static void openScreen() {
        Minecraft mc = Minecraft.getInstance();
        openScreen(mc != null ? mc.screen : null);
    }

    public Screen getPreviousScreen() {
        return previousScreen;
    }

    @Override
    protected void renderBg(GuiGraphics guiGraphics, float partialTick, int mouseX, int mouseY) {}

    @Override
    protected void renderLabels(GuiGraphics guiGraphics, int mouseX, int mouseY) {}

    public ApiModelGraph getGraph() {
        return ApiStorage.getInstance().getActiveGraph();
    }

    @Override
    protected void init() {
        if (this.minecraft == null || this.minecraft.player == null || this.minecraft.level == null) {
            if (this.minecraft != null) this.minecraft.setScreen(null);
            return;
        }
        super.init();
        clearForeignWidgets();

        viewportTransform.update(this.minecraft);
        if (viewportTransform.isScaled()) {
            this.width = viewportTransform.getVirtualWidth();
            this.height = viewportTransform.getVirtualHeight();
        }

        dialogManager.init();

        ApiStorage.getInstance().setPageRemovalListener(page -> {
            if (ClientTutorial.getInstance().isTutorialPage(page.getId())) {
                ClientTutorial.getInstance().stopTutorial();
            }
        });
        rebuildWidgets();
        ClientWebIcons.Prewarmer.getInstance().enqueue(getGraph());

        ClientSearchDialog.ensureGlobalRecipesCachedAsync(null);

        this.summaryOverlay.setCollapsed(ApiStorage.getInstance().isSummaryOverlayCollapsed() || this.width < 640);
        this.hotkeyHudWidget.setExpanded(ApiStorage.getInstance().isHotkeyHudExpanded());
        this.favoritesDockWidget.setExpanded(ApiStorage.getInstance().isFavoritesDockExpanded());

        checkWelcomePrompt();
        clearForeignWidgets();
        CompatGui.InventoryProfiles.ensureIntegrationHintInstalled();
        CalcBoard.LOGGER.info("[GTCalcBoard] [UI] ClientGuiScreen opened. (Active Page: '{}', Nodes: {}, Wires: {})",
                ApiStorage.getInstance().getActivePage() != null ? ApiStorage.getInstance().getActivePage().getName() : "Main",
                getGraph().getNodes().size(), getGraph().getConnections().size());
    }

    @Override
    public void removed() {
        if (this.dialogManager != null) {
            this.dialogManager.destroy();
        }
        if (!this.returningToPreviousScreen) {
            super.removed();
        }
    }

    public void clearForeignWidgets() {
        this.clearWidgets();
    }

    private void checkWelcomePrompt() {
        if (!ApiStorage.getInstance().hasSeenWelcomePrompt() && getGraph().getNodes().isEmpty()) {
            dialogManager.getWelcomeDialog().show();
            summaryOverlay.setCollapsed(true);
            ApiStorage.getInstance().setHasSeenWelcomePrompt(true);
            ApiStorage.getInstance().saveToFile(ApiStorage.getInstance().getDefaultSaveFile());
        }
    }

    public void rebuildWidgets() {
        nodeWidgets.clear();
        widgetByNode.clear();
        widgetByNodeId.clear();
        for (ApiModelNode node : getGraph().getNodes()) {
            ClientGuiNode nw = new ClientGuiNode(node, this);
            nodeWidgets.add(nw);
            widgetByNode.put(node, nw);
            widgetByNodeId.put(node.getId(), nw);
        }
        if (nodeInspectorPanel != null && nodeInspectorPanel.isVisible()) {
            ClientGuiNode oldTarget = nodeInspectorPanel.getTargetWidget();
            if (oldTarget != null) {
                ClientGuiNode newTarget = widgetByNodeId.get(oldTarget.getNode().getId());
                nodeInspectorPanel.setTargetWidget(newTarget);
            }
        }
        if (wireRenderer != null) {
            wireRenderer.markDirty();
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
        if (wireRenderer != null) {
            wireRenderer.markDirty();
        }
        if (dialogManager != null) {
            dialogManager.markDirty();
        }
        if (nodeWidgets != null) {
            for (ClientGuiNode nw : nodeWidgets) {
                nw.getTextCache().markDirty();
            }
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
        if (pageBrowserDrawer != null) {
            pageBrowserDrawer.tick();
        }
        if (++nudgeScanTicks % 20 == 0) {
            com.gtceu.calcboard.ClientTutorial.Nudges.getInstance().checkTriggers(com.gtceu.calcboard.ApiStorage.getInstance().getActivePage());
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        boolean showDebug = ApiStorage.getInstance().isShowDebugInfo();
        com.gtceu.calcboard.ClientGui.Profiler profiler = com.gtceu.calcboard.ClientGui.Profiler.getInstance();
        if (showDebug) {
            profiler.startFrame();
            profiler.startSection("Pan / Viewport");
        }

        navigationHandler.updateSmoothPan();
        if (this.minecraft != null) {
            viewportTransform.update(this.minecraft);
            if (viewportTransform.isScaled()) {
                this.width = viewportTransform.getVirtualWidth();
                this.height = viewportTransform.getVirtualHeight();
            }
        }

        int localMouseX = (int) Math.round(viewportTransform.toVirtualX(mouseX));
        int localMouseY = (int) Math.round(viewportTransform.toVirtualY(mouseY));

        lastBoardScreenActiveTime = System.currentTimeMillis();
        this.lastMouseX = localMouseX;
        this.lastMouseY = localMouseY;

        if (showDebug) profiler.startSection("Summary Solver");
        updateGraphSummaryIfDirty();
        if (pngCaptureRequested) {
            pngCaptureRequested = false;
            graphics.flush();
            com.gtceu.calcboard.ClientGui.PngExporter.capture(this);
        }

        graphics.pose().pushPose();
        viewportTransform.applyPose(graphics.pose());

        if (showDebug) profiler.startSection("Background");
        renderBackground(graphics);
        ClientRender.Hud.renderGridBackground(graphics, width, height, panX, panY, zoom);
        ClientRender.Hud.renderEmptyCanvasWatermark(graphics, font, width, height, getGraph().getNodes().size());

        canvasRenderer.renderCanvasScene(graphics, this, getGraph(), nodeWidgets, wireRenderer, canvasHandler, panX, panY, zoom, width, height, localMouseX, localMouseY, partialTicks);

        if (showDebug) profiler.startSection("UI Widgets");
        widgetLayerRenderer.renderWidgets(graphics, localMouseX, localMouseY, partialTicks);
        clearForeignWidgets();

        if (showDebug) profiler.startSection("Overlays / Modals");
        widgetLayerRenderer.renderTopOverlays(graphics, localMouseX, localMouseY, partialTicks);

        if (showDebug) {
            profiler.endSection();
            profiler.render(graphics, font, width, height, ClientGuiWidgets.StatusBar.BAR_HEIGHT);
            profiler.endFrame();
        }

        graphics.pose().popPose();
    }

    public void updateGraphSummaryIfDirty() {
        if (summaryDirty || cachedSummary == null) {
            getGraph().cleanupInvalidConnections();
            coordinateActiveWorkspaceFlow();
            cachedSummary = ApiSolver.computeSummary(getGraph());
            summaryDirty = false;
            com.gtceu.calcboard.ClientTutorial.Nudges.getInstance().checkTriggers(com.gtceu.calcboard.ApiStorage.getInstance().getActivePage());
        }
    }

    private void coordinateActiveWorkspaceFlow() {
        ApiStorage bm = ApiStorage.getInstance();
        if (bm != null && bm.getPages() != null && !bm.getPages().isEmpty()) {
            com.gtceu.calcboard.ApiSolverWorkspace.coordinate(bm.getPages());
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
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.screen instanceof ClientGuiScreen bs) {
            return bs.getViewportTransform();
        }
        return null;
    }

    public void onGuiScaleChanged() {
        if (this.minecraft != null) {
            viewportTransform.update(this.minecraft);
            this.width = viewportTransform.isScaled() ? viewportTransform.getVirtualWidth() : this.minecraft.getWindow().getGuiScaledWidth();
            this.height = viewportTransform.isScaled() ? viewportTransform.getVirtualHeight() : this.minecraft.getWindow().getGuiScaledHeight();
            rebuildWidgets();
            markSummaryDirty();
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (inputRouter.handleMouseClicked(mouseX, mouseY, button)) return true;
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (inputRouter.handleMouseReleased(mouseX, mouseY, button)) return true;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (inputRouter.handleMouseDragged(mouseX, mouseY, button, dragX, dragY)) return true;
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (inputRouter.handleMouseScrolled(mouseX, mouseY, delta)) return true;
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
        if (dialogManager != null) {
            GuiEventListener w = dialogManager.getActiveFocusedWidget();
            if (w != null) return w;
        }
        if (pageTabBar != null && pageTabBar.isEditing()) {
            EditBox rb = pageTabBar.getRenameBox();
            if (rb != null && rb.isFocused()) return rb;
        }
        if (pageBrowserDrawer != null && pageBrowserDrawer.isOpen()) {
            EditBox eb = pageBrowserDrawer.getFocusedEditBox();
            if (eb != null) return eb;
        }
        return null;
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

    public double toCanvasX(double screenX) { return navigationHandler.toCanvasX(screenX); }
    public double toCanvasY(double screenY) { return navigationHandler.toCanvasY(screenY); }
    public double toScreenX(double canvasX) { return navigationHandler.toScreenX(canvasX); }
    public double toScreenY(double canvasY) { return navigationHandler.toScreenY(canvasY); }
    public boolean isSmoothPanBlocked() { return navigationHandler.isSmoothPanBlocked(); }

    public double getLastMouseX() { return lastMouseX; }
    public double getLastMouseY() { return lastMouseY; }

    public static double[] getNextNodeCenterPosition() { return Navigation.getNextNodeCenterPosition(); }
    public static double[] getNextNodeCenterPosition(int screenW, int screenH) { return Navigation.getNextNodeCenterPosition(screenW, screenH); }
    public double[] getScreenCenterCanvasPosition() { return navigationHandler.getScreenCenterCanvasPosition(); }

    public int getDynamicLeftMargin() { return Layout.getDynamicLeftMargin(this); }
    public int getPageTabY() { return Layout.getPageTabY(); }
    public int getToolbarY() { return Layout.getToolbarY(); }
    public int getHeaderBottomY() { return Layout.getHeaderBottomY(); }
    public int getFavoritesDockY() { return Layout.getFavoritesDockY(this); }
    public int getSummaryRightOffset() { return Layout.getSummaryRightOffset(this); }

    public void recordCommand(ApiHistory.Command cmd) {
        ApiStoragePages.Page page = ApiStorage.getInstance().getActivePage();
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

    public ApiModelGraph.ConnectionEdge findHoveredWire(double canvasMouseX, double canvasMouseY, double maxDist) {
        return wireRenderer.findHoveredWire(canvasMouseX, canvasMouseY, maxDist);
    }

    public ClientRender.WireIndex getWireSpatialIndex() { return wireRenderer.getWireSpatialIndex(); }
    public ClientRender.Wires getWireRenderer() { return wireRenderer; }
    public ClientGuiCanvas.ContextMenu getContextMenuManager() { return canvasHandler != null ? canvasHandler.getContextMenuManager() : null; }
    public List<ClientGuiNode> getNodeWidgets() { return nodeWidgets; }
    public ClientGuiNode findWidgetForNode(ApiModelNode node) {
        if (node == null) return null;
        ClientGuiNode w = widgetByNode.get(node);
        return w != null ? w : widgetByNodeId.get(node.getId());
    }
    public ClientGuiNode findWidgetByNodeId(String nodeId) { return nodeId != null ? widgetByNodeId.get(nodeId) : null; }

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
        boolean panelFollowsSelection = nodeInspectorPanel.isVisible() || ApiStorage.getInstance().isSlimCardMode();
        if (!multi && id != null && panelFollowsSelection) {
            nodeInspectorPanel.setTargetWidget(widgetByNodeId.get(id));
        }
    }
    public void deselectNode(String id) {
        selectionModel.deselectNode(id);
        if (nodeInspectorPanel.isVisible() && nodeInspectorPanel.getTargetWidget() != null && id.equals(nodeInspectorPanel.getTargetWidget().getNode().getId())) {
            nodeInspectorPanel.close();
        }
    }
    public void openNodeInspector(ClientGuiNode widget) { nodeInspectorPanel.setTargetWidget(widget); }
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
        return canvasHandler != null && canvasHandler.getSelectionHandler().isBoxSelecting();
    }

    public void addNode(ApiModelNode node) { actionHandler.addNode(node); }
    public void removeNode(ClientGuiNode widget) { actionHandler.removeNode(widget); }
    public void flipSelectedNodes() { actionHandler.flipSelectedNodes(lastMouseX, lastMouseY); }
    public void switchMachineWorkstation(ApiModelNode node, ResourceLocation newWs) { actionHandler.switchMachineWorkstation(node, newWs); }
    public void switchMachineWorkstation(ApiModelNode node, ResourceLocation newWs, String newMachineDisplayName) { actionHandler.switchMachineWorkstation(node, newWs, newMachineDisplayName); }
    public void switchNodeRecipe(ApiModelNode targetNode, ApiModelNode newRecipeTemplate) { actionHandler.switchNodeRecipe(targetNode, newRecipeTemplate); }
    @Override
    public void swapOre(ApiSolverOres.OreSlot slot, ApiSolverOres.OreChoice ore, String oreName) { actionHandler.swapOre(slot, ore, oreName); }
    public void createFrameFromSelection() { actionHandler.createFrameFromSelection(); }
    public void createSharedMachineFrameFromSelection() { actionHandler.createSharedMachineFrameFromSelection(); }
    public void createFrameAt(double canvasX, double canvasY) { actionHandler.createFrameAt(canvasX, canvasY); }
    public void createNoteAt(double canvasX, double canvasY) { actionHandler.createNoteAt(canvasX, canvasY); }
    public void addRerouteNodeAt(double canvasX, double canvasY) { actionHandler.addRerouteNodeAt(canvasX, canvasY); }
    public void groupNodesIntoModule(Set<String> targetNodeIds, String moduleName) { actionHandler.groupNodesIntoModule(targetNodeIds, moduleName, null); }
    public void groupNodesIntoModule(Set<String> targetNodeIds, String moduleName, ApiModelBox primaryFrame) { actionHandler.groupNodesIntoModule(targetNodeIds, moduleName, primaryFrame); }
    public void collapseFrameIntoModule(ApiModelBox frame) { actionHandler.collapseFrameIntoModule(frame); }
    public void bringNodeToFront(ApiModelNode node) { actionHandler.bringNodeToFront(node); }
    public boolean isModuleSubPage() { return actionHandler.isModuleSubPage(); }
    @Override
    public void addMissingModulePins() { actionHandler.addMissingModulePins(); }
    public void addModulePin(ApiModelNode node, boolean isInput, int portIndex) { actionHandler.addModulePin(node, isInput, portIndex); }
    @Override
    public boolean openPortMenu(ClientGuiNode widget, boolean isInput, int portIndex) {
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

    private boolean pngCaptureRequested;

    @Override
    public void copyFlowAsPng() {
        com.gtceu.calcboard.ClientGui.PngExporter.request(this);
    }

    @Override
    public void openWebDashboard() {
        if (com.gtceu.calcboard.CalcBoard.Config.ENABLE_LOCAL_WEB_SERVER != null
                && !com.gtceu.calcboard.CalcBoard.Config.ENABLE_LOCAL_WEB_SERVER.get()) {
            com.gtceu.calcboard.ClientGuiWidgets.Notice.show(
                    Component.literal("⚠ ").append(Component.translatable("gui.gtcalcboard.web.disabled_hint"))
            );
            openSettingsDialog(com.gtceu.calcboard.ClientDialogSettings.SettingsTab.WEB);
            return;
        }

        var daemon = com.gtceu.calcboard.ClientWeb.getInstance();
        if (!daemon.isRunning()) {
            daemon.start();
        }
        if (!daemon.isRunning()) {
            com.gtceu.calcboard.ClientGuiWidgets.Notice.show(
                    Component.literal("⚠ ").append(Component.translatable("gui.gtcalcboard.web.bind_failed"))
            );
            return;
        }
        com.gtceu.calcboard.ClientWeb.SyncBus.publishCurrentBoard();
        String url = daemon.getUrl();
        try {
            net.minecraft.Util.getPlatform().openUri(java.net.URI.create(url));
        } catch (Throwable t) {
            CalcBoard.LOGGER.warn("[GTCalcBoard] Failed to open system browser for web dashboard: {}", t.getMessage());
        }
        try {
            Minecraft.getInstance().keyboardHandler.setClipboard(url);
        } catch (Throwable ignored) {}
        com.gtceu.calcboard.ClientGuiWidgets.Notice.show(
                Component.literal("🌐 ").append(Component.translatable("gui.gtcalcboard.web.opened", url))
        );
    }

    public void requestPngCapture() { pngCaptureRequested = true; }

    public ClientDialog getDialogManager() { return dialogManager; }
    public ClientGuiActions getActionHandler() { return actionHandler; }
    public ClientGuiInput getCanvasHandler() { return canvasHandler; }
    public ClientGuiCanvas.Boxes getFrameInteractionHandler() {
        return canvasHandler != null ? canvasHandler.getFrameHandler() : null;
    }
    public ClientGuiPages.Tabs getPageTabBar() { return pageTabBar; }
    public ClientGuiToolbar getToolbarWidget() { return toolbarWidget; }
    public ClientGuiSummary getSummaryOverlay() { return summaryOverlay; }
    public ClientGuiWidgets.HotkeyHud getHotkeyHudWidget() { return hotkeyHudWidget; }
    public ClientGuiWidgets.FavoritesDock getFavoritesDockWidget() { return favoritesDockWidget; }
    public ClientGuiPages.Browser getPageBrowserDrawer() { return pageBrowserDrawer; }
    public ClientGuiWidgets.ActivityBar getLeftActivityBar() { return leftActivityBar; }
    public Font getMinecraftFont() { return this.font; }
    public ApiSolverSummary.Balance getCachedSummary() { return cachedSummary; }

    @Override
    public ApiSolverSummary.Balance getActiveSummary() {
        Set<String> selected = getSelectedNodeIds();
        if (selected.isEmpty()) {
            return getCachedSummary();
        }
        if (cachedSelectionSummary == null || summaryDirty || !selected.equals(lastSelectedNodeIds)) {
            cachedSelectionSummary = ApiSolver.computeSubsetSummary(getGraph(), selected);
            lastSelectedNodeIds = new java.util.HashSet<>(selected);
        }
        return cachedSelectionSummary;
    }

    public void performAutoRatio() { toolbarWidget.performAutoRatio(); }
    public void performAutoConnectForSelection() {
        Set<String> targetNodeIds = getEffectiveSelectedNodeIds();
        if (targetNodeIds.size() >= 2) {
            if (this.toolbarWidget != null) {
                this.toolbarWidget.performAutoConnectForSelection(targetNodeIds);
            } else {
                ClientGuiToolbar.performAutoConnectForSelection(this, targetNodeIds);
            }
        }
    }
    public void performGroupIntoModule() { toolbarWidget.performGroupIntoModule(); }

    public ClientTutorialUi.Welcome getWelcomeDialog() { return dialogManager.getWelcomeDialog(); }
    public ClientDialogPages.QuickSwitcher getQuickPageSwitcherDialog() { return dialogManager.getQuickPageSwitcherDialog(); }
    public ClientDialogBlueprints.TemplateClone getTemplateCloneDialog() { return dialogManager.getTemplateCloneDialog(); }
    public ClientSearchDialog getSearchDialog() { return dialogManager.getSearchDialog(); }
    public ClientDialogMachine getMachineConfigDialog() { return dialogManager.getMachineConfigDialog(); }
    public ClientDialogMachinePicker getMachineSelectorDialog() { return dialogManager.getMachineSelectorDialog(); }
    public ClientTutorialUi.Guide getGuideDialog() { return dialogManager.getGuideDialog(); }
    public ClientDialogPages.DeleteConfirm getDeletePageDialog() { return dialogManager.getDeletePageDialog(); }
    public ClientTutorialUi.ExitConfirm getTutorialExitDialog() { return dialogManager.getTutorialExitDialog(); }
    public ClientDialogTotals getGlobalBalanceDialog() { return dialogManager.getGlobalBalanceDialog(); }
    public ClientDialogParts getMultiblockBOMDialog() { return dialogManager.getMultiblockBOMDialog(); }
    public ClientDialogBlueprints.Export getExportBlueprintDialog() { return dialogManager.getExportBlueprintDialog(); }
    public ClientDialogBlueprints.Import getImportBlueprintDialog() { return dialogManager.getImportBlueprintDialog(); }
    public ClientDialogBlueprints.ExportFolder getExportFolderDialog() { return dialogManager.getExportFolderDialog(); }
    public ClientDialogBlueprints.ImportFolder getImportFolderDialog() { return dialogManager.getImportFolderDialog(); }
    public ClientDialogBlueprints.Disk getDiskBlueprintsDialog() { return dialogManager.getDiskBlueprintsDialog(); }
    public ClientDialogEdit.Box getFrameEditDialog() { return dialogManager.getFrameEditDialog(); }
    public ClientDialogEdit.Note getNoteEditDialog() { return dialogManager.getNoteEditDialog(); }
    public ClientDialogSettings getSettingsDialog() { return dialogManager.getSettingsDialog(); }
    public ClientDialogAutoConnectFilter getAutoConnectDialog() { return dialogManager.getAutoConnectDialog(); }
    public ClientDialogPages.PatternBinding getPatternBindingDialog() { return dialogManager.getPatternBindingDialog(); }
    public ClientDialogJunction getJunctionSupplyDialog() { return dialogManager.getJunctionSupplyDialog(); }
    public ClientDialogBatchRun getBatchRunDialog() { return dialogManager.getBatchRunDialog(); }

    public void openBatchRunCalculator(ApiModelRecipe.Stack preselected, boolean isInput) { dialogManager.openBatchRunCalculator(preselected, isInput); }
    public void openSettingsDialog() { dialogManager.openSettingsDialog(); }
    public void openSettingsDialog(com.gtceu.calcboard.ClientDialogSettings.SettingsTab tab) { dialogManager.openSettingsDialog(tab); }
    public void openExportFolderDialog(String folderPath) { dialogManager.openExportFolderDialog(folderPath); }
    public void openImportFolderDialog() { dialogManager.openImportFolderDialog(); }
    public void openImportFolderDialog(ApiStorageBlueprints.FolderBundle pkg) { dialogManager.openImportFolderDialog(pkg); }
    public void openDeletePageDialog(int pageIndex, String pageName) { dialogManager.openDeletePageDialog(pageIndex, pageName); }
    public void openDeleteMultiplePagesDialog(List<String> pageIds) { dialogManager.openDeleteMultiplePagesDialog(pageIds); }
    public void openJunctionSupplyDialog(ApiModelNode node) { dialogManager.openJunctionSupplyDialog(node); }
    @Override
    public void openCrossPageSourceSearchDialog(ApiModelNode consumerNode, String initialPageId, String initialNodeId, java.util.function.BiConsumer<String, String> onSelect) {
        dialogManager.openCrossPageSourceSearchDialog(consumerNode, initialPageId, initialNodeId, onSelect);
    }
    public void openTutorialExitDialog(int targetPageIndex) { dialogManager.openTutorialExitDialog(targetPageIndex); }
    public void openTutorialExitDialogForNewPage() { dialogManager.openTutorialExitDialogForNewPage(); }
    public void openQuickPageSwitcher() { dialogManager.openQuickPageSwitcher(); }
    public void openTemplateCloneDialog(ApiStoragePages.Page page) { dialogManager.openTemplateCloneDialog(page); }
    public void openMachineSelectorDialog(ApiModelNode node) { dialogManager.openMachineSelectorDialog(node); }
    public void openAutoConnectDialog() { dialogManager.openAutoConnectDialog(); }
    public void openRecipeSwitchDialog(ApiModelNode node) { dialogManager.openRecipeSwitchDialog(node); }
    @Override
    public void openSwapOreDialog(ApiSolverOres.OreSlot slot) { dialogManager.openSwapOreDialog(slot); }
    public void openMachineConfigDialog(ApiModelNode node) { dialogManager.openMachineConfigDialog(node); }
    public void openMachineConfigDialog(ApiModelNode node, ApiCatalogAddon.Category initialCategory) { dialogManager.openMachineConfigDialog(node, initialCategory); }
    public void openMachineConfigDialog(ApiModelNode node, ApiCatalogAddon.Category initialCategory, Runnable onCloseCallback) { dialogManager.openMachineConfigDialog(node, initialCategory, onCloseCallback); }
    public void openSharedFrameConfigDialog(ApiModelBox frame) { dialogManager.openSharedFrameConfigDialog(frame); }
    @Override
    public void openRecipeSearchForSharedFrame(ApiModelBox frame) { dialogManager.openRecipeSearchForSharedFrame(frame); }
    @Override
    public void openRecipeSearchForSharedFrameWithWireContext(ApiModelBox frame, ApiModelNode sourceNode, int sourcePortIdx, boolean sourceIsInput, com.gtceu.calcboard.ApiModelRecipe.Stack sourceStack, boolean shiftAutoRatio) {
        dialogManager.openRecipeSearchForSharedFrameWithWireContext(frame, sourceNode, sourcePortIdx, sourceIsInput, sourceStack, shiftAutoRatio);
    }
    public void openFrameEditDialog(ApiModelBox frame) { dialogManager.openFrameEditDialog(frame); }
    public void openNoteEditDialog(ApiModelBox.Note note) { dialogManager.openNoteEditDialog(note); }
    public void openTargetOutputRateDialog(ApiModelNode node, int outputIndex) { dialogManager.openTargetOutputRateDialog(node, outputIndex); }
    public void openPageSettingsDialog(ApiStoragePages.Page page) { dialogManager.openPageSettingsDialog(page); }
    @Override
    public void openPageSettingsDialog() { dialogManager.openPageSettingsDialog(getActiveBoardPage()); }
    public ClientDialogPages.Settings getPageSettingsDialog() { return dialogManager.getPageSettingsDialog(); }
    @Override
    public void openTutorialLauncher() { dialogManager.openTutorialLauncher(); }

    public void openModuleSubPage(ApiModelNode moduleNode) { navigationHandler.openModuleSubPage(moduleNode); }
    public void returnToParentPage() { navigationHandler.returnToParentPage(); }

    public void openPage(String pageId) {
        if (pageId == null || pageId.isEmpty()) return;
        if (this.canvasHandler != null) {
            this.canvasHandler.getStateMachine().returnToIdle();
            this.canvasHandler.getWireHandler().cancelWireDrag();
        }
        openLocalPage(pageId);
    }

    private void openLocalPage(String pageId) {
        ApiStorage bm = ApiStorage.getInstance();
        ApiStoragePages.Page cur = bm.getActivePage();
        if (cur != null) {
            cur.setPanX(this.panX);
            cur.setPanY(this.panY);
            cur.setZoom(this.zoom);
        }
        if (!bm.openPage(pageId)) return;
        ApiStoragePages.Page next = bm.getActivePage();
        if (next != null) {
            this.panX = next.getPanX();
            this.panY = next.getPanY();
            this.zoom = next.getZoom();
            lastPanX = this.panX;
            lastPanY = this.panY;
            lastZoom = this.zoom;
        }
        rebuildBoardWidgets();
        markSummaryDirty();
    }

    public void openPage(UUID pageId) {
        if (pageId != null) {
            openPage(pageId.toString());
        }
    }

    public void openPageAndFocusNode(String pageId, String nodeId) {
        if (pageId == null || pageId.isEmpty()) return;
        openPage(pageId);
        if (nodeId == null || nodeId.isEmpty()) return;
        ApiModelGraph graph = getGraph();
        if (graph != null) {
            ApiModelNode node = graph.findNodeById(nodeId);
            if (node != null) {
                setPanX((this.width / 2.0) - ((node.getPosX() + 16.0) * this.zoom));
                setPanY((this.height / 2.0) - ((node.getPosY() + 16.0) * this.zoom));
            }
        }
    }

    public double getPanX() { return panX; }
    public void setPanX(double panX) {
        this.panX = panX;
        lastPanX = panX;
        ApiStoragePages.Page active = ApiStorage.getInstance().getActivePage();
        if (active != null) active.setPanX(panX);
    }
    public double getPanY() { return panY; }
    public void setPanY(double panY) {
        this.panY = panY;
        lastPanY = panY;
        ApiStoragePages.Page active = ApiStorage.getInstance().getActivePage();
        if (active != null) active.setPanY(panY);
    }
    public double getZoom() { return zoom; }
    public void setZoom(double zoom) {
        this.zoom = zoom;
        lastZoom = zoom;
        ApiStoragePages.Page active = ApiStorage.getInstance().getActivePage();
        if (active != null) active.setZoom(zoom);
    }

    @Override
    public void onClose() {
        lastPanX = this.panX;
        lastPanY = this.panY;
        lastZoom = this.zoom;
        ApiStoragePages.Page active = ApiStorage.getInstance().getActivePage();
        if (active != null) {
            active.setPanX(this.panX);
            active.setPanY(this.panY);
            active.setZoom(this.zoom);
        }
        ApiStorage.getInstance().setSummaryOverlayCollapsed(this.summaryOverlay.isCollapsed());
        ApiStorage.getInstance().setHotkeyHudExpanded(this.hotkeyHudWidget.isExpanded());
        ApiStorage.getInstance().setFavoritesDockExpanded(this.favoritesDockWidget.isExpanded());
        ApiStorage.getInstance().saveToFile(ApiStorage.getInstance().getDefaultSaveFile(), this.panX, this.panY, this.zoom);
        lastBoardScreenActiveTime = 0;
        CalcBoard.LOGGER.info("[GTCalcBoard] [UI] ClientGuiScreen closed. State saved.");
        com.gtceu.calcboard.ClientWeb.SyncBus.publishCurrentBoard();
        if (this.previousScreen != null && this.minecraft != null && this.minecraft.player != null && this.minecraft.player.isAlive()) {
            Screen prev = this.previousScreen;
            this.returningToPreviousScreen = true;
            this.previousScreen = null;
            this.minecraft.setScreen(prev);
        } else {
            if (this.minecraft != null) {
                super.onClose();
            }
        }
    }

    @Override
    public void closeScreen() {
        this.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return ApiStorage.getInstance().isPauseGameInSingleplayer();
    }

    /**
     * Calculates dynamic layout bounds, margin offsets, and header dimensions for ClientGuiScreen.
     */
    public static final class Layout {
        private Layout() {}

        public static int getDynamicLeftMargin(ClientGuiScreen screen) {
            int maxRight = ClientGuiWidgets.ActivityBar.BAR_WIDTH + 6;
            for (var child : screen.children()) {
                if (child instanceof AbstractWidget widget && !(widget instanceof EditBox)) {
                    if (widget.visible && widget.getY() < 60 && widget.getX() >= 0 && widget.getX() < screen.width / 3) {
                        maxRight = Math.max(maxRight, widget.getX() + widget.getWidth() + 6);
                    }
                }
            }
            return maxRight;
        }

        public static int getPageTabY() {
            return 2;
        }

        public static int getToolbarY() {
            return 22;
        }

        public static int getHeaderBottomY() {
            return 44;
        }

        public static int getFavoritesDockY(ClientGuiScreen screen) {
            int maxBottom = getHeaderBottomY() + 6;
            for (var child : screen.children()) {
                if (child instanceof AbstractWidget widget && !(widget instanceof EditBox)) {
                    if (widget.visible && widget.getX() < 160 && widget.getY() < 120) {
                        maxBottom = Math.max(maxBottom, widget.getY() + widget.getHeight());
                    }
                }
            }
            return maxBottom;
        }

        public static int getSummaryRightOffset(ClientGui.ScreenContext screen) {
            return (screen.getNodeInspectorPanel() != null && screen.getNodeInspectorPanel().isVisible())
                    ? (screen.getNodeInspectorPanel().getPanelWidth() + 6)
                    : 0;
        }
    }

    /**
     * Handles rendering of top-level screen widgets, docks, HUD elements, overlays, and tooltips.
     */
    public static class Layers {
        private final ClientGuiScreen screen;

        public Layers(ClientGuiScreen screen) {
            this.screen = screen;
        }

        public void renderWidgets(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
            screen.getPageTabBar().render(graphics, mouseX, mouseY, partialTicks);
            screen.getToolbarWidget().render(graphics, mouseX, mouseY);
            screen.getLeftActivityBar().render(graphics, mouseX, mouseY, partialTicks);
            if (ApiStorage.getInstance().isShowHotkeyHud()) {
                screen.getHotkeyHudWidget().render(graphics, mouseX, mouseY, partialTicks);
            }
            screen.getFavoritesDockWidget().render(graphics, mouseX, mouseY, partialTicks);
            screen.getPageBrowserDrawer().render(graphics, mouseX, mouseY, partialTicks);

            screen.updateGraphSummaryIfDirty();
            screen.getSummaryOverlay().setRightOffset(screen.getSummaryRightOffset());
            screen.getSummaryOverlay().render(graphics, screen.width, screen.height, screen.getActiveSummary(), mouseX, mouseY);

            screen.getNodeInspectorPanel().render(graphics, mouseX, mouseY, partialTicks);
            screen.getStatusBar().render(graphics, mouseX, mouseY, partialTicks);
            screen.getSelectionToolbarWidget().render(graphics, screen.getMinecraftFont(), mouseX, mouseY);
            ClientRender.Hud.renderCentralLoadingCard(graphics, screen.getMinecraftFont(), screen.width, screen.height, screen.isAnyModalOpen(), screen.getFavoritesDockWidget());

            renderTooltipsIfAppropriate(graphics, mouseX, mouseY);
        }

        private void renderTooltipsIfAppropriate(GuiGraphics graphics, int mouseX, int mouseY) {
            if (screen.isAnyModalOpen()) return;

            if (!screen.getPageBrowserDrawer().isOpen()) {
                graphics.flush();
                RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
                RenderSystem.disableDepthTest();
                if (!screen.getToolbarWidget().isOverflowMenuOpen()) {
                    ClientRenderTooltips.Board.renderTooltips(screen, graphics, screen.getMinecraftFont(), mouseX, mouseY);
                }
                screen.getToolbarWidget().renderTooltips(graphics, screen.getMinecraftFont(), mouseX, mouseY);
                screen.getStatusBar().renderTooltips(graphics, screen.getMinecraftFont(), mouseX, mouseY);
                screen.getFavoritesDockWidget().renderTooltips(graphics, screen.getMinecraftFont(), mouseX, mouseY);
                screen.getPageTabBar().renderTooltips(graphics, screen.getMinecraftFont(), mouseX, mouseY);
                screen.getLeftActivityBar().renderTooltips(graphics, screen.getMinecraftFont(), mouseX, mouseY);
                screen.getSelectionToolbarWidget().renderTooltips(graphics, screen.getMinecraftFont(), mouseX, mouseY);
                screen.getNodeInspectorPanel().renderTooltips(graphics, screen.getMinecraftFont(), mouseX, mouseY);
            } else if (mouseX >= 0 && mouseX <= ClientGuiWidgets.ActivityBar.BAR_WIDTH) {
                graphics.flush();
                RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
                RenderSystem.disableDepthTest();
                screen.getLeftActivityBar().renderTooltips(graphics, screen.getMinecraftFont(), mouseX, mouseY);
            }
        }

        public void renderTopOverlays(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
            if (screen.isAnyModalOpen()) {
                graphics.flush();
                RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
                RenderSystem.disableDepthTest();
                screen.getDialogManager().renderModals(graphics, screen.width, screen.height, mouseX, mouseY, partialTicks);
            }
            if (screen.getCanvasHandler() != null && screen.getCanvasHandler().getContextMenuManager() != null) {
                screen.getCanvasHandler().getContextMenuManager().render(graphics, screen.getMinecraftFont(), mouseX, mouseY);
            }
            ClientTutorialUi.Overlay.render(graphics, screen.getMinecraftFont(), screen, screen.width, screen.height, mouseX, mouseY);
            com.gtceu.calcboard.ClientTutorial.NudgeToast.render(graphics, screen.getMinecraftFont(), screen.width, screen.height, mouseX, mouseY);
            ClientGuiWidgets.Notice.render(graphics, screen.getMinecraftFont(), screen.width, screen.height);
        }
    }

    /**
     * Handles cascading mouse event dispatching for ClientGuiScreen widgets, dialogs, and canvas interactions.
     */
    public static class InputRouter {
        private final ClientGuiScreen screen;

        public InputRouter(ClientGuiScreen screen) {
            this.screen = screen;
        }

        public boolean handleMouseClicked(double mouseX, double mouseY, int button) {
            double vx = screen.getViewportTransform().toVirtualX(mouseX);
            double vy = screen.getViewportTransform().toVirtualY(mouseY);
            if (screen.getDialogManager().handleMouseClicked(vx, vy, button, screen.width, screen.height)) return true;
            if (ClientTutorialUi.Overlay.mouseClicked(screen, screen.width, screen.height, vx, vy, button)) return true;
            if (com.gtceu.calcboard.ClientTutorial.NudgeToast.mouseClicked(screen, screen.width, screen.height, vx, vy, button)) return true;
            if (screen.getPageBrowserDrawer() != null && screen.getPageBrowserDrawer().isOpen() && screen.getPageBrowserDrawer().mouseClicked(vx, vy, button)) return true;
            if (screen.getLeftActivityBar().mouseClicked(vx, vy, button)) return true;
            if (screen.getPageTabBar().mouseClicked(vx, vy, button)) return true;
            if (screen.getFavoritesDockWidget().mouseClicked(vx, vy, button)) return true;
            if (ApiStorage.getInstance().isShowHotkeyHud() && screen.getHotkeyHudWidget().mouseClicked(vx, vy, button)) return true;
            screen.getSummaryOverlay().setRightOffset(screen.getSummaryRightOffset());
            if (screen.getNodeInspectorPanel().mouseClicked(vx, vy, button)) return true;
            if (screen.getSummaryOverlay().mouseClicked(vx, vy, button, screen.width, screen.height)) return true;
            if (screen.getStatusBar().mouseClicked(vx, vy, button)) return true;
            if (screen.getToolbarWidget().mouseClicked(vx, vy, button)) return true;
            if (screen.getSelectionToolbarWidget().mouseClicked(vx, vy, button)) return true;
            if (screen.getCanvasHandler().mouseClicked(vx, vy, button)) return true;
            return false;
        }

        public boolean handleMouseReleased(double mouseX, double mouseY, int button) {
            double vx = screen.getViewportTransform().toVirtualX(mouseX);
            double vy = screen.getViewportTransform().toVirtualY(mouseY);
            if (screen.getDialogManager().handleMouseReleased(vx, vy, button)) return true;
            if (screen.getPageBrowserDrawer() != null && screen.getPageBrowserDrawer().isOpen() && screen.getPageBrowserDrawer().mouseReleased(vx, vy, button)) return true;
            if (screen.getFavoritesDockWidget().mouseReleased(vx, vy, button)) return true;
            if (screen.getPageTabBar().mouseReleased(vx, vy, button)) return true;
            if (screen.getToolbarWidget().mouseReleased(vx, vy, button)) return true;
            if (screen.getCanvasHandler().mouseReleased(vx, vy, button)) return true;
            return false;
        }

        public boolean handleMouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
            double vx = screen.getViewportTransform().toVirtualX(mouseX);
            double vy = screen.getViewportTransform().toVirtualY(mouseY);
            double vdx = screen.getViewportTransform().toVirtualX(dragX);
            double vdy = screen.getViewportTransform().toVirtualY(dragY);
            if (screen.getDialogManager().handleMouseDragged(vx, vy, button, vdx, vdy, screen.width, screen.height)) return true;
            if (screen.getPageBrowserDrawer() != null && screen.getPageBrowserDrawer().isOpen() && screen.getPageBrowserDrawer().mouseDragged(vx, vy, button, vdx, vdy)) return true;
            if (screen.getFavoritesDockWidget().mouseDragged(vx, vy, button, vdx, vdy)) return true;
            if (screen.getPageTabBar().mouseDragged(vx, vy, button, vdx, vdy)) return true;
            if (screen.getToolbarWidget().mouseDragged(vx, vy, button, vdx, vdy)) return true;
            if (screen.getCanvasHandler().mouseDragged(vx, vy, button, vdx, vdy)) {
                if (screen.getWireRenderer() != null) screen.getWireRenderer().markDirty();
                return true;
            }
            return false;
        }

        public boolean handleMouseScrolled(double mouseX, double mouseY, double delta) {
            double vx = screen.getViewportTransform().toVirtualX(mouseX);
            double vy = screen.getViewportTransform().toVirtualY(mouseY);
            if (screen.getDialogManager().handleMouseScrolled(vx, vy, delta)) return true;
            if (screen.getPageBrowserDrawer() != null && screen.getPageBrowserDrawer().isOpen() && screen.getPageBrowserDrawer().mouseScrolled(vx, vy, delta)) return true;
            if (screen.getFavoritesDockWidget().mouseScrolled(vx, vy, delta)) return true;
            if (screen.getPageTabBar().mouseScrolled(vx, vy, delta)) return true;
            screen.getSummaryOverlay().setRightOffset(screen.getSummaryRightOffset());
            if (screen.getNodeInspectorPanel().mouseScrolled(vx, vy, delta)) return true;
            if (screen.getSummaryOverlay().mouseScrolled(vx, vy, delta, screen.width, screen.height)) return true;
            if (screen.getToolbarWidget().mouseScrolled(vx, vy, delta)) return true;
            if (ApiStorage.getInstance().isShowHotkeyHud() && screen.getHotkeyHudWidget().mouseScrolled(vx, vy, delta)) return true;

            double canvasMouseX = screen.toCanvasX(vx);
            double canvasMouseY = screen.toCanvasY(vy);
            for (int i = screen.getNodeWidgets().size() - 1; i >= 0; i--) {
                if (screen.getNodeWidgets().get(i).mouseScrolled(canvasMouseX, canvasMouseY, delta)) return true;
            }
            if (screen.getCanvasHandler().getWireHandler().handleWireScroll(canvasMouseX, canvasMouseY, delta, screen)) {
                return true;
            }
            if (screen.getCanvasHandler().mouseScrolled(vx, vy, delta)) return true;
            return false;
        }
    }

    /**
     * Coordinates viewport navigation, WASD smooth panning, coordinate transforms,
     * and page transitions for ClientGuiScreen.
     */
    public static class Navigation {
        private final ClientGuiScreen screen;
        private double wasdVelX = 0.0;
        private double wasdVelY = 0.0;
        private long lastFrameTimeNano = 0;

        public Navigation(ClientGuiScreen screen) {
            this.screen = screen;
        }

        public void updateSmoothPan() {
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

            if (isSmoothPanBlocked()) {
                wasdVelX = 0.0;
                wasdVelY = 0.0;
                return;
            }

            long window = CalcBoardClient.Safety.getWindowHandleSafely();
            if (window == 0L) {
                wasdVelX = 0.0;
                wasdVelY = 0.0;
                return;
            }

            boolean isW = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_W) || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_UP);
            boolean isS = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_S) || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_DOWN);
            boolean isA = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_A) || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT);
            boolean isD = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_D) || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT);

            double dirX = 0.0;
            double dirY = 0.0;
            if (isA) dirX += 1.0;
            if (isD) dirX -= 1.0;
            if (isW) dirY += 1.0;
            if (isS) dirY -= 1.0;

            if (dirX != 0.0 && dirY != 0.0) {
                double norm = 1.0 / Math.sqrt(2.0);
                dirX *= norm;
                dirY *= norm;
            }

            double speed = (CalcBoardClient.Safety.isShiftDown() ? 850.0 : 420.0) / Math.max(0.2, screen.getZoom());
            applyVelocityDamping(dirX, dirY, speed, dt);
        }

        public boolean isSmoothPanBlocked() {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getWindow() != null && (Screen.hasControlDown() || Screen.hasAltDown())) {
                return true;
            }
            if (screen.isAnyModalOpen()) return true;
            if (screen.getPageBrowserDrawer() != null && screen.getPageBrowserDrawer().isOpen()) return true;
            if (screen.getPageTabBar() != null && screen.getPageTabBar().isEditing()) return true;
            if (screen.getDialogManager() != null && screen.getDialogManager().getSearchDialog() != null && screen.getDialogManager().getSearchDialog().isVisible()) return true;
            if (Integration.isAnySearchFocused()) return true;
            if (isScreenTextTypingActive()) return true;
            if (screen.getNodeWidgets() != null) {
                for (var nw : screen.getNodeWidgets()) {
                    if (nw.isAnyEditorActive()) return true;
                }
            }
            return false;
        }

        private boolean isScreenTextTypingActive() {
            return screen.getFocused() instanceof EditBox editBox && editBox.canConsumeInput();
        }

        private void applyVelocityDamping(double dirX, double dirY, double speed, double dt) {
            if (dirX != 0.0 || dirY != 0.0) {
                double targetVelX = dirX * speed;
                double targetVelY = dirY * speed;
                double blend = Math.min(1.0, dt * 22.0);
                wasdVelX += (targetVelX - wasdVelX) * blend;
                wasdVelY += (targetVelY - wasdVelY) * blend;
            } else {
                wasdVelX *= Math.max(0.0, 1.0 - dt * 20.0);
                wasdVelY *= Math.max(0.0, 1.0 - dt * 20.0);
                if (Math.abs(wasdVelX) < 0.2) wasdVelX = 0.0;
                if (Math.abs(wasdVelY) < 0.2) wasdVelY = 0.0;
            }

            if (wasdVelX != 0.0 || wasdVelY != 0.0) {
                screen.setPanX(screen.getPanX() + wasdVelX * dt);
                screen.setPanY(screen.getPanY() + wasdVelY * dt);
            }
        }

        public double toCanvasX(double screenX) { return (screenX - screen.getPanX()) / screen.getZoom(); }
        public double toCanvasY(double screenY) { return (screenY - screen.getPanY()) / screen.getZoom(); }
        public double toScreenX(double canvasX) { return canvasX * screen.getZoom() + screen.getPanX(); }
        public double toScreenY(double canvasY) { return canvasY * screen.getZoom() + screen.getPanY(); }

        public static double[] getNextNodeCenterPosition() {
            ClientGui.ViewportTransform transform = ClientGuiScreen.getCurrentTransform();
            if (transform != null && transform.isScaled()) {
                return getNextNodeCenterPosition(transform.getVirtualWidth(), transform.getVirtualHeight());
            }
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.screen instanceof ClientGuiScreen bs) {
                return getNextNodeCenterPosition(bs.width, bs.height);
            }
            if (mc != null && mc.getWindow() != null) {
                ApiModelTypes.GuiScale pref = ApiStorage.getInstance().getBoardGuiScale();
                int gameGuiScale = Math.max(1, (int) Math.round(mc.getWindow().getGuiScale()));
                int eff = pref.resolveEffectiveScale(gameGuiScale, mc.getWindow().getWidth(), mc.getWindow().getHeight());
                int sw = Math.max(320, (int) Math.floor((double) mc.getWindow().getWidth() / eff));
                int sh = Math.max(240, (int) Math.floor((double) mc.getWindow().getHeight() / eff));
                return getNextNodeCenterPosition(sw, sh);
            }
            return getNextNodeCenterPosition(800, 600);
        }

        public static double[] getNextNodeCenterPosition(int screenW, int screenH) {
            double canvasCenterX = (screenW / 2.0 - ClientGuiScreen.lastPanX) / ClientGuiScreen.lastZoom - 100.0;
            double canvasCenterY = (screenH / 2.0 - ClientGuiScreen.lastPanY) / ClientGuiScreen.lastZoom - 40.0;
            ApiModelGraph graph = ApiStorage.getInstance().getActiveGraph();
            double candX = canvasCenterX, candY = canvasCenterY;
            while (isNodeAt(graph, candX, candY)) { candX += 24.0; candY += 24.0; }
            return new double[]{candX, candY};
        }

        public double[] getScreenCenterCanvasPosition() {
            double canvasCenterX = (screen.width / 2.0 - screen.getPanX()) / screen.getZoom() - 100.0;
            double canvasCenterY = (screen.height / 2.0 - screen.getPanY()) / screen.getZoom() - 40.0;
            ApiModelGraph graph = screen.getGraph();
            double candX = canvasCenterX, candY = canvasCenterY;
            while (isNodeAt(graph, candX, candY)) { candX += 24.0; candY += 24.0; }
            return new double[]{candX, candY};
        }

        private static boolean isNodeAt(ApiModelGraph graph, double x, double y) {
            if (graph == null) return false;
            for (ApiModelNode n : graph.getNodes()) {
                if (Math.abs(n.getPosX() - x) < 20.0 && Math.abs(n.getPosY() - y) < 20.0) return true;
            }
            return false;
        }

        public void openModuleSubPage(ApiModelNode moduleNode) {
            if (moduleNode == null || !moduleNode.isModule()) return;
            String subPageId = moduleNode.getSubPageId();
            if (subPageId == null || subPageId.isEmpty()) return;

            if (screen.getCanvasHandler() != null) {
                screen.getCanvasHandler().getStateMachine().returnToIdle();
                screen.getCanvasHandler().getWireHandler().cancelWireDrag();
            }

            ApiStoragePages.Page current = ApiStorage.getInstance().getActivePage();
            if (current != null) {
                current.setPanX(screen.getPanX());
                current.setPanY(screen.getPanY());
                current.setZoom(screen.getZoom());
            }

            if (ApiStorage.getInstance().openPage(subPageId)) {
                ApiStoragePages.Page sub = ApiStorage.getInstance().getActivePage();
                if (sub != null) {
                    screen.setPanX(sub.getPanX());
                    screen.setPanY(sub.getPanY());
                    screen.setZoom(sub.getZoom());
                }
                screen.rebuildWidgets();
                screen.markSummaryDirty();
                ClientTutorial.getInstance().onSubpageEntered();
                CalcBoardClient.Safety.playSoundSafely(
                    SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.1F)
                );
            }
        }

        public void returnToParentPage() {
            ApiStoragePages.Page current = ApiStorage.getInstance().getActivePage();
            if (current == null || !current.isModuleSubPage()) return;

            if (screen.getCanvasHandler() != null) {
                screen.getCanvasHandler().getStateMachine().returnToIdle();
                screen.getCanvasHandler().getWireHandler().cancelWireDrag();
            }

            current.setPanX(screen.getPanX());
            current.setPanY(screen.getPanY());
            current.setZoom(screen.getZoom());

            String parentPageId = current.getParentPageId();
            String parentModuleNodeId = current.getParentModuleNodeId();

            if (parentPageId == null || parentPageId.isEmpty() || !ApiStorage.getInstance().openPage(parentPageId)) {
                ApiStorage.getInstance().cleanupOrphanSubpages();
                screen.rebuildWidgets();
                screen.markSummaryDirty();
                return;
            }

            ApiStoragePages.Page parentPage = ApiStorage.getInstance().getActivePage();
            if (parentPage != null) {
                screen.setPanX(parentPage.getPanX());
                screen.setPanY(parentPage.getPanY());
                screen.setZoom(parentPage.getZoom());
                ApiModelNode parentNode = parentPage.getGraph().findNodeById(parentModuleNodeId);
                if (parentNode != null) {
                    ApiSolverModules.syncModulePortsFromSubPage(parentNode, current);
                    screen.setPanX((screen.width / 2.0) - (parentNode.getPosX() * screen.getZoom()));
                    screen.setPanY((screen.height / 2.0) - (parentNode.getPosY() * screen.getZoom()));
                }
            }
            screen.rebuildWidgets();
            screen.markSummaryDirty();
            ClientTutorial.getInstance().onSubpageExited();
            CalcBoardClient.Safety.playSoundSafely(
                SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 0.9F)
            );
        }
    }
}
