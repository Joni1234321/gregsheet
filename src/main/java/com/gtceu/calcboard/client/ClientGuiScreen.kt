package com.gtceu.calcboard.client
import com.gtceu.calcboard.CalcBoardMod
import com.gtceu.calcboard.client.ClientGui.Profiler
import com.gtceu.calcboard.client.ClientGui.Safety.clickSound
import com.gtceu.calcboard.compat.CompatGui
import com.gtceu.calcboard.compat.CompatGuideMe
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.viewer.*
import com.mojang.blaze3d.platform.InputConstants
import com.mojang.blaze3d.systems.RenderSystem
import java.net.URI
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.function.Consumer
import java.util.function.Supplier
import kotlin.math.*
import net.minecraft.Util
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.*
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.components.events.GuiEventListener
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Inventory
import org.lwjgl.glfw.GLFW
import org.lwjgl.opengl.GL11
/** The calculator screen: holds the board, pop-ups and actions. */
class ClientGuiScreen(var previousScreen: Screen?) : AbstractContainerScreen<ViewerEmiMenu>(ViewerEmiMenu(0, Minecraft.getInstance().player?.inventory),
    Minecraft.getInstance().player?.inventory ?: Inventory(null), label("title")) {
    @JvmField var panX = CoreStorage.pageManager.activePage.panX
    @JvmField var panY = CoreStorage.pageManager.activePage.panY
    @JvmField var zoom = CoreStorage.pageManager.activePage.zoom
    val nodeWidgets = ArrayList<ClientGuiCard>()
    val widgetByNode = HashMap<CoreModelNode, ClientGuiCard>()
    val widgetByNodeId = HashMap<String, ClientGuiCard>()
    val selectionModel = ClientGui.Selection()
    val viewportTransform = ClientGui.ViewportTransform()
    val pageTabBar = ClientGuiPages.Tabs(this)
    val summaryOverlay = ClientGuiSummary(this)
    val toolbarWidget = ClientGuiToolbar(this)
    val hotkeyHudWidget = ClientGuiWidgets.HotkeyHud(this)
    val pageBrowserDrawer = ClientGuiPages.Browser(this)
    /** The left panel holding the Overview, the page list and the modules. */
    val dock = ClientGuiDock(this)
    val canvasHandler = ClientGuiInput(this)
    val wireRenderer = ClientRender.Wires()
    val detailsPanel = ClientGuiWidgets.DetailsPanel(this)
    val statusBar = ClientGuiWidgets.StatusBar(this)
    val selectionToolbarWidget = ClientGuiWidgets.SelectionBar(this)
    val dialogManager = ClientDialog(this)
    val canvasRenderer = ClientRender.Canvas()
    val actionHandler = ClientGuiActions(this)
    var cachedSummary: CoreSolverSummary.Balance? = null
    var cachedSelectionSummary: CoreSolverSummary.Balance? = null
    var lastSelectedNodeIds: Set<String> = emptySet()
    var summaryDirty = Toggle.ON
    var lastMouseX = 0.0
    var lastMouseY = 0.0
    var nudgeScanTicks = 0
    var pngCaptureRequested = Toggle.OFF
    var wasdVelX = 0.0
    var wasdVelY = 0.0
    var lastFrameTimeNano = 0L
    var returningToPreviousScreen = Toggle.OFF
    val graph: CoreModelGraph get() = CoreStorage.pageManager.activeGraph
    /** Where the top bars start. Other mods' buttons are cleared every frame, so nothing sits left of them. */
    val dynamicLeftMargin = 6
    val pageTabY = 2
    val toolbarY = 22
    val headerBottomY = 44
    /** Where the board starts: right of the left dock, open or folded. */
    val canvasLeft get() = dock.reservedWidth()
    val summaryRightOffset get() = if (detailsPanel.isVisible) detailsPanel.panelWidth + 6 else 0
    val activeFocusedWidget: GuiEventListener? get() =
        dialogManager.activeFocusedWidget ?: pageTabBar.renameBox?.takeIf { pageTabBar.isEditing && it.isFocused } ?: dock.focusedEditBox
    val screenCenterCanvasPosition get() = freeSpotNear(graph, (width / 2.0 - panX) / zoom - CoreModelNode.DEFAULT_CARD_WIDTH / 2.0,
        (height / 2.0 - panY) / zoom - 40.0)
    val isSmoothPanBlocked get() = Screen.hasControlDown() || Screen.hasAltDown() || dialogManager.isAnyModalOpen || pageTabBar.isEditing
        || dialogManager.searchDialog?.isVisible == true || Viewer.isAnySearchFocused() || (getFocused() as? EditBox)?.canConsumeInput() == true
        || nodeWidgets.any { it.isAnyEditorActive }

    init {
        imageWidth = 0
        imageHeight = 0
        lastPanX = panX
        lastPanY = panY
        lastZoom = zoom
    }

    override fun renderBg(guiGraphics: GuiGraphics, partialTick: Float, mouseX: Int, mouseY: Int) {}
    override fun renderLabels(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int) {}

    /** Sizes the screen to the board's own GUI scale when it differs from the game's. */
    fun applyViewportSize() {
        viewportTransform.update(minecraft)
        setZoom(zoom)
        if (viewportTransform.isScaled) {
            width = viewportTransform.virtualWidth
            height = viewportTransform.virtualHeight
        }
    }

    override fun init() {
        val mc = minecraft
        if (mc == null || mc.player == null || mc.level == null) {
            mc?.setScreen(null)
            return
        }
        font = ClientGui.BoardFont.font
        super.init()
        if (CoreStorage.unread != null) ClientGuiWidgets.Notice.problem(Component.translatable("message.gtcalcboard.board_unread"))
        clearForeignWidgets()
        applyViewportSize()
        dialogManager.init()
        CoreStorage.pageManager.openTab(CoreStorage.pageManager.activePage)
        // A board read before the game had its item tags named its modules without them, and a new version may work out their slots differently.
        CoreSolverModules.syncAll()
        CoreStorage.pageManager.pageRemovalListener = Consumer { page -> if (ClientTutorial.isTutorialPage(page.id)) { ClientTutorial.stopTutorial() } }
        rebuildWidgets()
        ClientWebIcons.Prewarmer.enqueue(graph)
        ClientSearch.Cache.ensureGlobalRecipesCachedAsync(null)
        dock.setFolded(toggle(CoreStorage.isSummaryOverlayCollapsed || width < 640))
        if (!CoreStorage.hasSeenWelcomePrompt() && graph.nodes.isEmpty()) {
            dialogManager.welcomeDialog.show()
            dock.setFolded(Toggle.ON)
            CoreStorage.settings.hasSeenWelcomePrompt = Toggle.ON
            CoreStorage.saveToFile(CoreStorage.defaultSaveFile)
        }
        clearForeignWidgets()
        CompatGui.InventoryProfiles.ensureIntegrationHintInstalled()
        CalcBoardMod.LOGGER.info("[GTCalcBoard] [UI] ClientGuiScreen opened. (Active Page: '{}', Nodes: {}, Wires: {})",
            CoreStorage.pageManager.activePage.name, graph.nodes.size, graph.connections.size)
    }

    override fun removed() {
        dialogManager.destroy()
        if (returningToPreviousScreen == Toggle.OFF) { super.removed() }
    }

    fun clearForeignWidgets() { clearWidgets() }

    public override fun rebuildWidgets() {
        nodeWidgets.clear()
        widgetByNode.clear()
        widgetByNodeId.clear()
        for (node in graph.nodes) {
            val nw = ClientGuiCard(node, this)
            nodeWidgets.add(nw)
            widgetByNode[node] = nw
            widgetByNodeId[node.id] = nw
        }
        val oldTarget = detailsPanel.targetWidget
        if (detailsPanel.isVisible && oldTarget != null) { detailsPanel.setTargetWidget(widgetByNodeId[oldTarget.node.id]) }
        markSummaryDirty()
    }

    fun markSummaryDirty() {
        summaryDirty = Toggle.ON
        graph.invalidatePortStatsCache()
        wireRenderer.markDirty()
        dialogManager.markDirty()
        for (nw in nodeWidgets) { nw.textCache.markDirty() }
        ClientWeb.SyncBus.boardChanged()
    }

    override fun containerTick() {
        val player = minecraft?.player
        if (player == null) {
            minecraft?.setScreen(null)
            return
        }
        if (!player.isAlive || player.isRemoved) {
            onClose()
            return
        }
        super.containerTick()
        dialogManager.tick()
        dock.tick()
        ClientWeb.SyncBus.tick()
        if (++nudgeScanTicks % 20 == 0) { ClientTutorial.Nudges.checkTriggers(CoreStorage.pageManager.activePage) }
    }

    override fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTicks: Float) {
        val showDebug = CoreStorage.isShowDebugInfo
        if (showDebug) {
            Profiler.startFrame()
            Profiler.startSection("Pan / Viewport")
        }
        updateSmoothPan()
        applyViewportSize()
        val localMouseX = Math.round(viewportTransform.toVirtualX(mouseX.toDouble())).toInt()
        val localMouseY = Math.round(viewportTransform.toVirtualY(mouseY.toDouble())).toInt()
        lastMouseX = localMouseX.toDouble()
        lastMouseY = localMouseY.toDouble()
        if (showDebug) Profiler.startSection("Summary Solver")
        updateGraphSummaryIfDirty()
        if (pngCaptureRequested == Toggle.ON) {
            pngCaptureRequested = Toggle.OFF
            graphics.flush()
            ClientGui.PngExporter.capture(this)
        }
        graphics.pose().pushPose()
        viewportTransform.applyPose(graphics.pose())
        if (showDebug) Profiler.startSection("Background")
        graphics.fill(0, 0, width, height, ClientGui.Theme.CANVAS)
        val inModule = CoreStorage.pageManager.activePage.isModuleSubPage
        if (inModule) graphics.fill(0, 0, width, height, ClientGui.Theme.alpha(ClientGui.Theme.MODULE, 0x14))
        ClientRender.Hud.renderGridBackground(graphics, width, height, panX, panY, zoom)
        if (graph.nodes.isEmpty()) ClientRender.Hud.renderEmptyStart(graphics, canvasLeft, width, height, localMouseX, localMouseY)
        canvasHandler.tick()
        canvasRenderer.renderCanvasScene(BoardFrame(graphics, this, localMouseX, localMouseY))
        if (showDebug) Profiler.startSection("UI Widgets")
        if (inModule) ClientRender.Hud.renderModuleFrame(graphics, Box(canvasLeft, headerBottomY, width - canvasLeft, height - ClientGuiWidgets.StatusBar.BAR_HEIGHT - headerBottomY))
        renderWidgetLayer(graphics, localMouseX, localMouseY, partialTicks)
        clearForeignWidgets()
        if (showDebug) Profiler.startSection("Overlays / Modals")
        renderTopOverlays(graphics, localMouseX, localMouseY, partialTicks)
        if (showDebug) {
            Profiler.endSection()
            Profiler.render(graphics, width, height, ClientGuiWidgets.StatusBar.BAR_HEIGHT)
            Profiler.endFrame()
        }
        graphics.pose().popPose()
    }

    fun renderWidgetLayer(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTicks: Float) {
        pageTabBar.render(graphics, mouseX, mouseY, partialTicks)
        updateGraphSummaryIfDirty()
        dock.render(graphics, mouseX, mouseY, partialTicks)
        toolbarWidget.render(graphics, mouseX, mouseY)
        hotkeyHudWidget.render(graphics, mouseX, mouseY, partialTicks)
        detailsPanel.render(graphics, mouseX, mouseY, partialTicks)
        statusBar.render(graphics, mouseX, mouseY, partialTicks)
        selectionToolbarWidget.render(graphics, mouseX, mouseY)
        ClientRender.Hud.renderCentralLoadingCard(graphics, width, height, toggle(dialogManager.isAnyModalOpen))
        if (dialogManager.isAnyModalOpen) return
        clearDepth(graphics)
        if (toolbarWidget.menuOpen == Toggle.OFF && !dock.renderTooltips(graphics, mouseX, mouseY)) {
            ClientRenderTooltips.Hover(graphics, this, mouseX, mouseY).renderTooltips()
        }
        toolbarWidget.renderTooltips(graphics, mouseX, mouseY)
        statusBar.renderTooltips(graphics, mouseX, mouseY)
        pageTabBar.renderTooltips(graphics, mouseX, mouseY)
        selectionToolbarWidget.renderTooltips(graphics, mouseX, mouseY)
        detailsPanel.renderTooltips(graphics, mouseX, mouseY)
    }

    /** Draws what follows on top of everything already drawn this frame. */
    fun clearDepth(graphics: GuiGraphics) {
        graphics.flush()
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX)
        RenderSystem.disableDepthTest()
    }

    fun renderTopOverlays(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTicks: Float) {
        if (dialogManager.isAnyModalOpen) {
            clearDepth(graphics)
            dialogManager.renderModals(graphics, width, height, mouseX, mouseY, partialTicks)
        }
        canvasHandler.ctx.contextMenu.render(graphics, mouseX, mouseY)
        ClientTutorialUi.Overlay.render(graphics, this, width, height, mouseX, mouseY)
        ClientTutorial.NudgeToast.render(graphics, this, mouseX, mouseY)
        ClientGuiWidgets.Notice.render(graphics, width, height)
    }

    fun updateGraphSummaryIfDirty() {
        if (summaryDirty == Toggle.OFF && cachedSummary != null) return
        graph.cleanupInvalidConnections()
        val pages = CoreStorage.pageManager.pages
        if (pages.isNotEmpty()) { CoreSolverWorkspace.coordinate(pages) }
        cachedSummary = CoreSolverSummary.computeSummary(graph)
        summaryDirty = Toggle.OFF
        ClientTutorial.Nudges.checkTriggers(CoreStorage.pageManager.activePage)
    }

    fun onGuiScaleChanged() {
        viewportTransform.update(minecraft)
        setZoom(zoom)
        width = if (viewportTransform.isScaled) viewportTransform.virtualWidth else minecraft!!.window.guiScaledWidth
        height = if (viewportTransform.isScaled) viewportTransform.virtualHeight else minecraft!!.window.guiScaledHeight
        rebuildWidgets()
    }

    /** The start rows in the middle of an empty page. */
    fun emptyStartClicked(vx: Double, vy: Double, button: Int): Boolean {
        if (button != 0 || graph.nodes.isNotEmpty()) return false
        when (ClientRender.Hud.emptyStartRowAt(canvasLeft, width, height, vx, vy) ?: return false) {
            ClientRender.Hud.EmptyRow.SEARCH -> screenCenterCanvasPosition.let { dialogManager.searchDialog?.openAt(it[0], it[1]) }
            ClientRender.Hud.EmptyRow.TUTORIAL -> dialogManager.openTutorialLauncher()
        }
        return true
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        val vx = viewportTransform.toVirtualX(mouseX)
        val vy = viewportTransform.toVirtualY(mouseY)
        // One edit at a time: whatever is clicked, what was typed on a card is done first. The Details panel edits a junction's amount in its own box.
        if (vx < width - summaryRightOffset) { nodeWidgets.toList().forEach { it.commitEditOutside(toCanvasX(vx), toCanvasY(vy)) } }
        return dialogManager.handleMouseClicked(vx, vy, button, width, height) || canvasHandler.ctx.contextMenu.mouseClicked(vx, vy, button)
            || (toolbarWidget.menuOpen == Toggle.ON && toolbarWidget.mouseClicked(vx, vy, button))
            || ClientTutorialUi.Overlay.mouseClicked(this, width, height, vx, vy, button) || ClientTutorial.NudgeToast.mouseClicked(vx, vy, button)
            || pageTabBar.mouseClicked(vx, vy, button) || dock.mouseClicked(vx, vy, button) || hotkeyHudWidget.mouseClicked(vx, vy, button)
            || detailsPanel.mouseClicked(vx, vy, button) || statusBar.mouseClicked(vx, vy, button) || toolbarWidget.mouseClicked(vx, vy, button)
            || selectionToolbarWidget.mouseClicked(vx, vy, button) || emptyStartClicked(vx, vy, button) || canvasHandler.mouseClicked(vx, vy, button)
            || super.mouseClicked(mouseX, mouseY, button)
    }

    override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int): Boolean {
        val vx = viewportTransform.toVirtualX(mouseX)
        val vy = viewportTransform.toVirtualY(mouseY)
        return dialogManager.handleMouseReleased(vx, vy, button) || dock.mouseReleased(vx, vy, button) || hotkeyHudWidget.mouseReleased(vx, vy, button)
            || pageTabBar.mouseReleased(vx, vy, button) || toolbarWidget.mouseReleased(vx, vy, button) || canvasHandler.mouseReleased(vx, vy, button)
            || super.mouseReleased(mouseX, mouseY, button)
    }

    override fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, dragX: Double, dragY: Double): Boolean {
        val vx = viewportTransform.toVirtualX(mouseX)
        val vy = viewportTransform.toVirtualY(mouseY)
        val vdx = viewportTransform.toVirtualX(dragX)
        val vdy = viewportTransform.toVirtualY(dragY)
        return dialogManager.handleMouseDragged(vx, vy, button, vdx, vdy, width, height) || dock.mouseDragged(vx, vy, button, vdx, vdy)
            || hotkeyHudWidget.mouseDragged(vx, vy, button, vdx, vdy) || pageTabBar.mouseDragged(vx, vy, button, vdx, vdy)
            || toolbarWidget.mouseDragged(vx, vy, button, vdx, vdy) || canvasHandler.mouseDragged(vx, vy, button, vdx, vdy)
            || super.mouseDragged(mouseX, mouseY, button, dragX, dragY)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, delta: Double): Boolean {
        val vx = viewportTransform.toVirtualX(mouseX)
        val vy = viewportTransform.toVirtualY(mouseY)
        if (dialogManager.handleMouseScrolled(vx, vy, delta) || toolbarWidget.mouseScrolled(vx, vy, delta) || dock.mouseScrolled(vx, vy, delta)
            || pageTabBar.mouseScrolled(vx, vy, delta) || detailsPanel.mouseScrolled(vx, vy, delta) || hotkeyHudWidget.mouseScrolled(vx, vy, delta)) {
            return true
        }
        val canvasMouseX = toCanvasX(vx)
        val canvasMouseY = toCanvasY(vy)
        for (i in nodeWidgets.indices.reversed()) { if (nodeWidgets[i].mouseScrolled(canvasMouseX, canvasMouseY, delta)) return true }
        return canvasHandler.ctx.wires.handleWireScroll(canvasMouseX, canvasMouseY, delta, this) || canvasHandler.mouseScrolled(vx, vy, delta)
            || super.mouseScrolled(mouseX, mouseY, delta)
    }

    override fun charTyped(codePoint: Char, modifiers: Int) = ClientGuiHotkeys.charTyped(this, codePoint, modifiers) || super.charTyped(codePoint, modifiers)
    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int) =
        ClientGuiHotkeys.keyPressed(this, keyCode, scanCode, modifiers) || super.keyPressed(keyCode, scanCode, modifiers)
    override fun getFocused(): GuiEventListener? = activeFocusedWidget ?: super.getFocused()
    override fun children(): List<GuiEventListener> =
        ArrayList<GuiEventListener>(super.children()).apply { activeFocusedWidget?.let { if (!contains(it)) add(it) } }
    fun toCanvasX(screenX: Double) = (screenX - panX) / zoom
    fun toCanvasY(screenY: Double) = (screenY - panY) / zoom
    fun toScreenX(canvasX: Double) = canvasX * zoom + panX
    fun toScreenY(canvasY: Double) = canvasY * zoom + panY
    fun recordCommand(cmd: CoreHistory.Command?) { CoreStorage.pageManager.activePage.historyManager.record(cmd) }
    fun findWidgetForNode(node: CoreModelNode) = widgetByNode[node] ?: widgetByNodeId[node.id]

    fun selectNode(id: String?, multi: Toggle) {
        selectionModel.select(id, multi)
        if (multi == Toggle.OFF && id != null) { detailsPanel.setTargetWidget(widgetByNodeId[id]?.takeIf { it.node.isJunction || it.node.isModule }) }
    }

    fun deselectNode(id: String) {
        selectionModel.deselectNode(id)
        if (detailsPanel.isVisible && detailsPanel.targetWidget?.node?.id == id) { detailsPanel.close() }
    }

    fun onDetailsOpened() { dock.onDetailsOpened() }
    fun onDetailsClosed() { dock.onDetailsClosed() }

    fun clearSelection() {
        selectionModel.clear()
        detailsPanel.close()
    }

    fun selectAll() { selectionModel.selectAll(this) }
    fun deleteSelection() { selectionModel.deleteSelection(this) }
    fun copySelection() { selectionModel.copySelection(this) }
    fun pasteSelection(canvasX: Double, canvasY: Double) { selectionModel.pasteSelection(this, canvasX, canvasY) }
    fun cutSelection() { selectionModel.cutSelection(this) }
    fun duplicateSelection() { selectionModel.duplicateSelection(this, lastMouseX, lastMouseY) }
    fun flipSelectedNodes() { actionHandler.flipSelectedNodes(lastMouseX, lastMouseY) }

    fun openPortMenu(widget: ClientGuiCard, side: Side, portIndex: Int): Boolean {
        if (widget.node.isJunction) return false
        canvasHandler.ctx.contextMenu.openForPort(lastMouseX, lastMouseY, widget, side, portIndex)
        return true
    }

    fun copyFlowAsPng() { ClientGui.PngExporter.request(this) }

    fun openWebDashboard() {
        if (!CalcBoardMod.Config.ENABLE_LOCAL_WEB_SERVER.get()) {
            ClientGuiWidgets.Notice.problem(label("web.disabled_hint"))
            dialogManager.openSettingsDialog(ClientDialogTools.Settings.SettingsTab.WEB)
            return
        }
        if (ClientWeb.running == Toggle.OFF) { ClientWeb.start() }
        if (ClientWeb.running == Toggle.OFF) {
            ClientGuiWidgets.Notice.problem(label("web.bind_failed"))
            return
        }
        val url = ClientWeb.url
        try {
            Util.getPlatform().openUri(URI.create(url))
        } catch (t: Throwable) { CalcBoardMod.LOGGER.warn("[GTCalcBoard] Failed to open system browser for web dashboard: {}", t.message) }
        try { Minecraft.getInstance().keyboardHandler.clipboard = url } catch (ignored: Throwable) {}
        ClientGuiWidgets.Notice.show(label("web.opened", url))
    }

    fun requestPngCapture() { pngCaptureRequested = Toggle.ON }

    val activeSummary: CoreSolverSummary.Balance? get() {
        val selected = selectionModel.selectedNodeIds
        if (selected.isEmpty()) return cachedSummary
        if (cachedSelectionSummary == null || summaryDirty == Toggle.ON || selected != lastSelectedNodeIds) {
            cachedSelectionSummary = CoreSolverSummary.computeSubsetSummary(graph, selected)
            lastSelectedNodeIds = HashSet(selected)
        }
        return cachedSelectionSummary
    }

    fun performAutoConnectForSelection() {
        selectionModel.selectedNodeIds.let { if (it.size >= 2) toolbarWidget.actionHandler.performAutoConnectForSelection(it) }
    }
    fun openPageSettingsDialog() { dialogManager.openPageSettingsDialog(CoreStorage.pageManager.activePage) }

    /** Ends any wire drag or other canvas gesture before the page changes under it. */
    fun stopCanvasInteraction() {
        canvasHandler.stateMachine.returnToIdle()
        canvasHandler.ctx.wires.cancelWireDrag()
    }

    fun saveViewTo(page: CoreStoragePages.Page) {
        page.panX = panX
        page.panY = panY
        page.zoom = zoom
    }

    fun loadViewFrom(page: CoreStoragePages.Page) {
        setPanX(page.panX)
        setPanY(page.panY)
        setZoom(page.zoom)
    }

    /** Leaving a module's page: it goes back to 1 a second when it is kept there, and its cards, on every page, take on what changed. */
    fun leaveModule(page: CoreStoragePages.Page) {
        val steps = CoreSolverModules.keepPerSecond(page)
        if (steps.isNotEmpty()) { page.historyManager.record(CoreHistory.Compound(steps, "Keep module at 1 per second")) }
        CoreSolverModules.syncParentModule(page)
    }

    /** Opens the page, keeping each page's own view. False when it does not exist. */
    fun openPage(pageId: String?): Boolean {
        if (blank(pageId)) return false
        stopCanvasInteraction()
        val pages = CoreStorage.pageManager
        val left = pages.activePage
        saveViewTo(left)
        leaveModule(left)
        if (!pages.openPage(pageId)) return false
        if (left.isModuleSubPage) ClientTutorial.onSubpageExited()
        loadViewFrom(pages.activePage)
        rebuildWidgets()
        markSummaryDirty()
        return true
    }

    fun openPage(pageId: UUID?) { if (pageId != null) { openPage(pageId.toString()) } }

    fun openPageAndFocusNode(pageId: String?, nodeId: String?) {
        if (blank(pageId)) return
        openPage(pageId)
        if (blank(nodeId)) return
        val node = graph.findNodeById(nodeId) ?: return
        setPanX(width / 2.0 - (node.posX + 16.0) * zoom)
        setPanY(height / 2.0 - (node.posY + 16.0) * zoom)
    }

    /** Opens a module's page from one of its cards; Esc returns to that card. */
    fun openModuleSubPage(moduleNode: CoreModelNode) {
        val from = CoreStorage.pageManager.activePage
        if (!moduleNode.isModule || !openPage(moduleNode.subPageId)) return
        CoreStorage.pageManager.activePage.parentPageId = from.id
        CoreStorage.pageManager.activePage.parentModuleNodeId = moduleNode.id
        ClientTutorial.onSubpageEntered()
        clickSound(1.1f)
    }

    /** Opens a module's page from the Modules list; Esc returns to the page that was open. */
    fun openModule(page: CoreStoragePages.Page) {
        val from = CoreStorage.pageManager.rootOf(CoreStorage.pageManager.activePage)
        if (page === CoreStorage.pageManager.activePage || !openPage(page.id)) return
        page.parentPageId = from.id
        page.parentModuleNodeId = ""
        clickSound(1.1f)
    }

    /** Esc on a module's page: back to where it was opened, its tab stays. */
    fun returnToParentPage() {
        val pages = CoreStorage.pageManager
        val current = pages.activePage
        if (!current.isModuleSubPage) return
        stopCanvasInteraction()
        saveViewTo(current)
        leaveModule(current)
        if (!pages.openPage(current.parentPageId)) pages.openPage(pages.rootOf(current).id)
        val parentPage = pages.activePage
        loadViewFrom(parentPage)
        markSummaryDirty()
        parentPage.graph.findNodeById(current.parentModuleNodeId)?.let { parentNode ->
            setPanX(width / 2.0 - parentNode.posX * zoom)
            setPanY(height / 2.0 - parentNode.posY * zoom)
        }
        rebuildWidgets()
        ClientTutorial.onSubpageExited()
        clickSound(0.9f)
    }

    fun setPanX(panX: Double) {
        this.panX = panX
        lastPanX = panX
        CoreStorage.pageManager.activePage.panX = panX
    }

    fun setPanY(panY: Double) {
        this.panY = panY
        lastPanY = panY
        CoreStorage.pageManager.activePage.panY = panY
    }

    /** The zoom rounded down so a board pixel covers whole screen pixels and text stays sharp; left free when zoomed out below one screen pixel. */
    fun crispZoom(zoom: Double) = viewportTransform.pixels().let { px -> if (zoom * px < 1) zoom else floor(zoom * px + 1e-6) / px }

    fun setZoom(zoom: Double) {
        this.zoom = crispZoom(zoom)
        lastZoom = this.zoom
        CoreStorage.pageManager.activePage.zoom = this.zoom
    }

    fun updateSmoothPan() {
        val now = System.nanoTime()
        if (lastFrameTimeNano == 0L) {
            lastFrameTimeNano = now
            return
        }
        var dt = (now - lastFrameTimeNano) / 1_000_000_000.0
        lastFrameTimeNano = now
        if (dt <= 0.0 || dt > 0.1) { dt = 0.016 }
        val window = if (isSmoothPanBlocked) 0L else ClientGui.Safety.windowHandleSafely
        if (window == 0L) {
            wasdVelX = 0.0
            wasdVelY = 0.0
            return
        }
        var dirX = (if (isKeyDown(window, GLFW.GLFW_KEY_A, GLFW.GLFW_KEY_LEFT)) 1.0 else 0.0) - (if (isKeyDown(window, GLFW.GLFW_KEY_D,
            GLFW.GLFW_KEY_RIGHT)) 1.0 else 0.0)
        var dirY = (if (isKeyDown(window, GLFW.GLFW_KEY_W, GLFW.GLFW_KEY_UP)) 1.0 else 0.0) - (if (isKeyDown(window, GLFW.GLFW_KEY_S,
            GLFW.GLFW_KEY_DOWN)) 1.0 else 0.0)
        if (dirX != 0.0 && dirY != 0.0) {
            dirX *= 1.0 / sqrt(2.0)
            dirY *= 1.0 / sqrt(2.0)
        }
        if (dirX != 0.0 || dirY != 0.0) {
            val speed = (if (ClientGui.Safety.isShiftDown) 850.0 else 420.0) / max(0.2, zoom)
            val blend = min(1.0, dt * 22.0)
            wasdVelX += (dirX * speed - wasdVelX) * blend
            wasdVelY += (dirY * speed - wasdVelY) * blend
        } else {
            wasdVelX *= max(0.0, 1.0 - dt * 20.0)
            wasdVelY *= max(0.0, 1.0 - dt * 20.0)
            if (abs(wasdVelX) < 0.2) wasdVelX = 0.0
            if (abs(wasdVelY) < 0.2) wasdVelY = 0.0
        }
        if (wasdVelX != 0.0 || wasdVelY != 0.0) {
            setPanX(panX + wasdVelX * dt)
            setPanY(panY + wasdVelY * dt)
        }
    }

    fun isKeyDown(window: Long, key: Int, altKey: Int) = InputConstants.isKeyDown(window, key) || InputConstants.isKeyDown(window, altKey)

    override fun onClose() {
        lastPanX = panX
        lastPanY = panY
        lastZoom = zoom
        saveViewTo(CoreStorage.pageManager.activePage)
        leaveModule(CoreStorage.pageManager.activePage)
        CoreStorage.settings.summaryOverlayCollapsed = toggle(dock.isFolded)
        CoreStorage.settings.dockTab = dock.tab().name
        CoreStorage.saveToFile(CoreStorage.defaultSaveFile, panX, panY, zoom)
        CalcBoardMod.LOGGER.info("[GTCalcBoard] [UI] ClientGuiScreen closed. State saved.")
        ClientWeb.SyncBus.publishCurrentBoard()
        val mc = minecraft ?: return
        val prev = previousScreen
        if (prev != null && mc.player?.isAlive == true) {
            returningToPreviousScreen = Toggle.ON
            previousScreen = null
            mc.setScreen(prev)
        }
        else { super.onClose() }
    }

    override fun isPauseScreen() = CoreStorage.isPauseGameInSingleplayer

    companion object {
        var lastPanX = 0.0
        var lastPanY = 0.0
        var lastZoom = 1.0
        val currentTransform get() = (Minecraft.getInstance().screen as? ClientGuiScreen)?.viewportTransform

        fun openScreen(previousScreen: Screen?) {
            val previous = if (previousScreen is ClientGuiScreen) previousScreen.previousScreen else previousScreen
            val newScreen = ClientGuiScreen(previous)
            if (previous != null) { Minecraft.getInstance().screen = null }
            Minecraft.getInstance().setScreen(newScreen)
        }

        /** Saves the world before a live push (dev/hotpush), so a crash loses nothing. Found by name: keep it here. */
        @JvmStatic fun beforeHotPush(): String {
            val server = Minecraft.getInstance().singleplayerServer ?: return ""
            server.submit(Supplier { server.saveEverything(true, true, true) }).get(60, TimeUnit.SECONDS)
            return " World saved first."
        }

        /** Runs a ClientCheck for dev/check.ps1 and returns its report. Found by name: keep it here. */
        @JvmStatic fun runCheck(name: String, outDir: String): String = ClientCheck.run(name, Path.of(outDir))

        /** Called by dev/hotpush/HotPushAgent after a push, from the agent's thread. Found by name, so keep it here. */
        @JvmStatic fun afterHotPush(textChanged: Toggle) {
            val mc = Minecraft.getInstance()
            mc.execute {
                if (textChanged == Toggle.ON) mc.languageManager.onResourceManagerReload(mc.resourceManager)
                if (textChanged == Toggle.ON && ModCompat.isGuideMeLoaded()) CompatGuideMe.reload()
                CoreStorage.settings.fillMissing()
                ClientGui.TierLabel.Textures.names.clear()
                ClientGui.BoardFont.smooth.clear()
                // Pages loaded before the push still hold wires the new code refuses, and double outputs.
                for (page in CoreStorage.pageManager.pages) {
                    page.graph.dropPowerWires()
                    page.graph.flow = null
                    page.graph.machineTypes = null
                }
                CoreStorage.pageManager.upgradePages()
                if (mc.screen is ClientGuiScreen) openScreen(mc.screen)
                /** Restarted, so a web address added by the push (/api/...) answers; open web pages reconnect by themselves. */
                if (ClientWeb.running == Toggle.ON) {
                    ClientWeb.stop()
                    ClientWeb.start()
                }
            }
        }

        val nextNodeCenterPosition: DoubleArray get() {
            val board = Minecraft.getInstance().screen as? ClientGuiScreen
            val transform = board?.viewportTransform ?: ClientGui.ViewportTransform().apply { update(Minecraft.getInstance()) }
            return if (board == null || transform.isScaled) getNextNodeCenterPosition(transform.virtualWidth, transform.virtualHeight)
                else getNextNodeCenterPosition(board.width, board.height)
        }

        fun getNextNodeCenterPosition(screenW: Int, screenH: Int) = freeSpotNear(CoreStorage.pageManager.activeGraph,
            (screenW / 2.0 - lastPanX) / lastZoom - CoreModelNode.DEFAULT_CARD_WIDTH / 2.0, (screenH / 2.0 - lastPanY) / lastZoom - 40.0)

        /** Steps diagonally away from (x, y) until no machine sits there, so new machines do not stack. */
        fun freeSpotNear(graph: CoreModelGraph, x: Double, y: Double): DoubleArray {
            var px = x
            var py = y
            while (graph.nodes.any { abs(it.posX - px) < 20.0 && abs(it.posY - py) < 20.0 }) {
                px += 24.0
                py += 24.0
            }
            return doubleArrayOf(px, py)
        }
    }
}
