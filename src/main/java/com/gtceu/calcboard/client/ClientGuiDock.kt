package com.gtceu.calcboard.client
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreStorage
import com.gtceu.calcboard.core.CoreUtil.text
import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.EditBox
import net.minecraft.network.chat.Component
/**
 * The folding panel on the left edge, under the top bar, with the tabs Overview, Pages and Favorites.
 * Folded it is a thin strip. [ClientGuiScreen.canvasLeft] starts the board right of it.
 * The tabs' contents are [ClientGuiSummary], [ClientGuiPages.Browser] and [ClientGuiWidgets.FavoritesDock].
 */
class ClientGuiDock(val screen: ClientGuiScreen) {
    enum class Tab(val key: String) { OVERVIEW("gui.gtcalcboard.summary"), PAGES("gui.gtcalcboard.dock.pages"), FAVORITES("gui.gtcalcboard.favorites") }

    val kit = ClientDialog.Kit()
    var tab = tabs().lastOrNull { it.name == CoreStorage.getInstance().dockTab } ?: Tab.OVERVIEW
    @JvmField var folded = if (CoreStorage.getInstance().isSummaryOverlayCollapsed) Toggle.ON else Toggle.OFF
    /** Folded only to make room for the Details panel on a narrow window: unfolds again when it closes. */
    var foldedForDetails = Toggle.OFF
    var hoveredTab: Tab? = null

    // ---------------------------------------------------------------- state
    fun tab() = tab
    val isFolded get() = folded == Toggle.ON
    /** Open on this tab. */
    fun shows(t: Tab) = folded == Toggle.OFF && tab == t
    fun tabs() = listOfNotNull(Tab.OVERVIEW, Tab.PAGES, if (screen.favoritesDockWidget.available()) Tab.FAVORITES else null)

    fun setFolded(folded: Toggle) {
        if (this.folded == folded) return
        if (folded == Toggle.ON) leave(tab)
        this.folded = folded
        CoreStorage.getInstance().setSummaryOverlayCollapsed(folded)
        if (folded == Toggle.OFF) enter(tab)
    }

    /** Unfolds the dock on this tab. */
    fun show(t: Tab) {
        foldedForDetails = Toggle.OFF
        if (t != tab && folded == Toggle.OFF) leave(tab)
        val changed = t != tab || folded == Toggle.ON
        tab = t
        CoreStorage.getInstance().dockTab = t.name
        if (folded == Toggle.ON) {
            folded = Toggle.OFF
            CoreStorage.getInstance().setSummaryOverlayCollapsed(Toggle.OFF)
        }
        if (changed) enter(t)
    }

    /** Tab key: the Pages tab, or back to the Overview when it already shows. */
    fun togglePages() { show(if (shows(Tab.PAGES)) Tab.OVERVIEW else Tab.PAGES) }

    /** A click on the open tab folds the dock; a click on another one switches to it. */
    fun clickTab(t: Tab) {
        if (tab == t) {
            foldedForDetails = Toggle.OFF
            setFolded(Toggle.ON)
        }
        else { show(t) }
    }

    fun enter(t: Tab) { if (t == Tab.PAGES) ClientTutorial.onPagesTabOpened() }

    fun leave(t: Tab) {
        if (t == Tab.PAGES) screen.pageBrowserDrawer.onHidden()
        if (t == Tab.FAVORITES) screen.favoritesDockWidget.onHidden()
        if (t == Tab.OVERVIEW) screen.summaryOverlay.clearHover()
    }

    fun onDetailsOpened() {
        if (screen.width < 760 && folded == Toggle.OFF) {
            setFolded(Toggle.ON)
            foldedForDetails = Toggle.ON
        }
    }

    fun onDetailsClosed() {
        if (foldedForDetails == Toggle.ON) setFolded(Toggle.OFF)
        foldedForDetails = Toggle.OFF
    }

    // ---------------------------------------------------------------- geometry
    fun top() = screen.headerBottomY
    fun bottom() = screen.height - ClientGuiWidgets.StatusBar.BAR_HEIGHT
    /** Width when open. */
    fun width() = Math.min(MAX_W, Math.max(160, screen.width / 3))
    /** How much of the left edge the dock covers, open or folded. */
    fun reservedWidth() = if (folded == Toggle.ON) STRIP_W else width()
    /** Where the open tab's content starts, under the tab buttons. */
    fun contentTop() = top() + HEADER_H
    fun isMouseOver(mouseX: Double, mouseY: Double) = mouseX >= 0 && mouseX <= reservedWidth() && mouseY >= top() && mouseY <= bottom()

    // ---------------------------------------------------------------- drawing
    fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTicks: Float) {
        kit.begin(graphics, mouseX, mouseY)
        hoveredTab = null
        graphics.pose().pushPose()
        RenderSystem.disableDepthTest()
        val top = top()
        val bottom = bottom()
        if (folded == Toggle.ON) {
            screen.summaryOverlay.clearHover()
            val hover = kit.hit(0, top, STRIP_W, bottom - top) { setFolded(Toggle.OFF) }
            graphics.fill(0, top, STRIP_W, bottom, if (hover) Theme.ROW_HOVER else Theme.PANEL)
            graphics.fill(STRIP_W - 1, top, STRIP_W, bottom, Theme.LINE)
            graphics.drawString(kit.font, "»", 4, top + 8, if (hover) Theme.TEXT else Theme.MUTED, false)
            graphics.pose().popPose()
            return
        }
        val w = width()
        graphics.fill(0, top, w, bottom, Theme.PANEL)
        graphics.fill(w - 1, top, w, bottom, Theme.LINE)
        renderTabs(w, top)
        graphics.fill(0, top + HEADER_H - 1, w - 1, top + HEADER_H, Theme.LINE)
        when (tab) {
            Tab.OVERVIEW -> screen.activeSummary?.let { screen.summaryOverlay.render(kit, 0, contentTop(), w - 1, bottom, it) }
            Tab.PAGES -> screen.pageBrowserDrawer.render(graphics, 0, contentTop(), w - 1, bottom, mouseX, mouseY, partialTicks)
            Tab.FAVORITES -> screen.favoritesDockWidget.render(graphics, mouseX, mouseY, partialTicks)
        }
        if (tab != Tab.OVERVIEW) screen.summaryOverlay.clearHover()
        graphics.pose().popPose()
    }

    /** The tab buttons share the header; each gets its word plus an even part of the space left. */
    fun renderTabs(w: Int, top: Int) {
        val tabs = tabs()
        val gap = 3
        val extra = Math.max(0, (w - 8 - gap * (tabs.size - 1) - tabs.sumOf { kit.font.width(label(it)) }) / tabs.size)
        var x = 4
        for ((i, t) in tabs.withIndex()) {
            val tw = if (i == tabs.size - 1) w - 4 - x else kit.font.width(label(t)) + extra
            if (kit.tab(label(t), x, top + 4, tw, 14, if (t == tab) Toggle.ON else Toggle.OFF) { clickTab(t) }) hoveredTab = t
            x += tw + gap
        }
    }

    fun label(t: Tab): String {
        val selected = screen.selectionModel.selectedNodeIds.size
        return if (t == Tab.OVERVIEW && selected > 0) text(t.key) + " (" + selected + ")" else text(t.key)
    }

    /** Draws the dock's tooltips. True when the mouse is on the dock, so the board shows none. */
    fun renderTooltips(graphics: GuiGraphics, font: Font, mouseX: Int, mouseY: Int): Boolean {
        if (shows(Tab.FAVORITES) && screen.favoritesDockWidget.renderTooltips(graphics, font, mouseX, mouseY)) return true
        if (!isMouseOver(mouseX.toDouble(), mouseY.toDouble())) return false
        if (folded == Toggle.ON) { ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable("gui.gtcalcboard.dock.unfold_hint"), mouseX, mouseY) }
        else if (hoveredTab == tab) { ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable("gui.gtcalcboard.dock.fold_hint"), mouseX, mouseY) }
        else if (tab == Tab.OVERVIEW) { screen.summaryOverlay.renderTooltips(graphics, font, mouseX, mouseY) }
        else if (tab == Tab.PAGES) { screen.pageBrowserDrawer.renderTooltips(graphics, font, mouseX, mouseY) }
        return true
    }

    // ---------------------------------------------------------------- input
    fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (shows(Tab.PAGES) && screen.pageBrowserDrawer.mouseClicked(mouseX, mouseY, button)) return true
        if (shows(Tab.FAVORITES) && screen.favoritesDockWidget.mouseClicked(mouseX, mouseY, button)) return true
        if (!isMouseOver(mouseX, mouseY)) return false
        if (button == 0 && kit.click(mouseX, mouseY)) return true
        if (shows(Tab.OVERVIEW)) screen.summaryOverlay.mouseClicked(mouseX, mouseY, button)
        return true // the rest of the dock swallows clicks, so they don't reach the board
    }

    fun mouseReleased(mouseX: Double, mouseY: Double, button: Int) = kit.release() || (shows(Tab.PAGES) && screen.pageBrowserDrawer.mouseReleased(mouseX, mouseY, button)) || (shows(Tab.FAVORITES) && screen.favoritesDockWidget.mouseReleased(mouseX, mouseY, button))
    fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, dragX: Double, dragY: Double) = kit.drag(mouseY) || (shows(Tab.PAGES) && screen.pageBrowserDrawer.mouseDragged(mouseX, mouseY, button, dragX, dragY)) || (shows(Tab.FAVORITES) && screen.favoritesDockWidget.mouseDragged(mouseX, mouseY, button, dragX, dragY))

    fun mouseScrolled(mouseX: Double, mouseY: Double, delta: Double): Boolean {
        if (shows(Tab.FAVORITES) && screen.favoritesDockWidget.mouseScrolled(mouseX, mouseY, delta)) return true
        if (!isMouseOver(mouseX, mouseY)) return false
        if (shows(Tab.PAGES)) screen.pageBrowserDrawer.mouseScrolled(mouseX, mouseY, delta)
        if (shows(Tab.OVERVIEW)) kit.scroll(mouseX, mouseY, delta)
        return true
    }

    fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int) = (shows(Tab.PAGES) && screen.pageBrowserDrawer.keyPressed(keyCode, scanCode, modifiers)) || (shows(Tab.FAVORITES) && screen.favoritesDockWidget.keyPressed(keyCode, scanCode, modifiers))
    fun charTyped(codePoint: Char, modifiers: Int) = shows(Tab.PAGES) && screen.pageBrowserDrawer.charTyped(codePoint, modifiers)
    /** The Pages tab's search or name box while it has the keyboard, else null. */
    val focusedEditBox: EditBox? get() = if (shows(Tab.PAGES)) screen.pageBrowserDrawer.focusedEditBox else null
    fun tick() { if (shows(Tab.PAGES)) screen.pageBrowserDrawer.tick() }

    companion object {
        const val MAX_W = 240
        const val STRIP_W = 14
        const val HEADER_H = 22

        // ---------------------------------------------------------------- shared parts for the dock's tabs
        /** A text box to draw with [field]. */
        fun newField(hint: Component, maxLength: Int) = EditBox(Minecraft.getInstance().font, 0, 0, 100, 10, hint).apply {
            setHint(hint)
            setMaxLength(maxLength)
        }

        /** Draws a text box in the board's colours instead of the game's black one, and moves it there. */
        fun field(graphics: GuiGraphics, box: EditBox, x: Int, y: Int, w: Int, h: Int, mouseX: Int, mouseY: Int, partialTicks: Float) {
            graphics.fill(x, y, x + w, y + h, Theme.SLOT)
            graphics.renderOutline(x, y, w, h, if (box.isFocused) Theme.HOVER_LINE else Theme.SLOT_LINE)
            box.setBordered(false)
            box.setTextColor(Theme.TEXT)
            box.setX(x + 4)
            box.setY(y + (h - 8) / 2)
            box.setWidth(w - 8)
            box.render(graphics, mouseX, mouseY, partialTicks)
        }
    }
}
