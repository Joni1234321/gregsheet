package com.gtceu.calcboard.client
import com.gtceu.calcboard.client.ClientDialog.Companion.inside
import com.gtceu.calcboard.client.ClientDialog.Kit
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelNode.Naming
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.clamp
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.text
import com.gtceu.calcboard.viewer.ViewerEmiFavorites
import kotlin.math.max
import kotlin.math.min
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.*
import net.minecraft.client.gui.components.MultiLineEditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import org.lwjgl.glfw.GLFW
object ClientGuiWidgets {
    fun renderTooltip(graphics: GuiGraphics, font: Font, screen: ClientGuiScreen, text: Component, mouseX: Int, mouseY: Int) { ClientRenderTooltips.Board.renderTooltip(graphics, font, text, mouseX, mouseY, screen.width, screen.height) }

    class StatusBar(val screen: ClientGuiScreen) {
        companion object { const val BAR_HEIGHT = 20 }
        val kit = Kit()
        var pauseHovered = Toggle.OFF

        fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTicks: Float) {
            val width = screen.width
            val y = screen.height - BAR_HEIGHT
            val k = kit.begin(graphics, mouseX, mouseY)
            graphics.pose().pushPose()
            graphics.pose().translate(0f, 0f, 320.0f)
            graphics.fill(0, y, width, y + BAR_HEIGHT, Theme.BAR)
            graphics.fill(0, y, width, y + 1, Theme.LINE)
            val selectedCount = screen.selectionModel.selectedNodeIds.size
            k.text(if (selectedCount > 0) text("gui.gtcalcboard.statusbar.selected_nodes", selectedCount) else text("gui.gtcalcboard.statusbar.total_nodes", screen.graph.nodes.size, screen.graph.connections.size), 8, y + 6, Theme.MUTED)
            if (width >= 520) k.textCenter(text("gui.gtcalcboard.statusbar.hint_shortcuts"), width / 2, y + 6, Theme.FAINT)
            // Pause toggle, only in single player
            pauseHovered = Toggle.OFF
            if (Minecraft.getInstance().hasSingleplayerServer()) {
                val on = CoreStorage.getInstance().isPauseGameInSingleplayer
                val label = text(if (on) "gui.gtcalcboard.statusbar.pause_on" else "gui.gtcalcboard.statusbar.pause_off")
                val w = k.font.width(label) + 12
                pauseHovered = if (k.tab(label, width - 8 - w, y + 2, w, BAR_HEIGHT - 4, if (on) Toggle.ON else Toggle.OFF, this::togglePause)) Toggle.ON else Toggle.OFF
            }
            graphics.pose().popPose()
        }

        fun togglePause() {
            val on = !CoreStorage.getInstance().isPauseGameInSingleplayer
            CoreStorage.getInstance().setPauseGameInSingleplayer(if (on) Toggle.ON else Toggle.OFF)
            screen.rebuildWidgets()
            screen.markSummaryDirty()
            Notice.show(Component.translatable("gui.gtcalcboard.toast.pause_toggle_hint", if (on) "ON" else "OFF"))
        }

        fun renderTooltips(graphics: GuiGraphics, font: Font, mouseX: Int, mouseY: Int) { if (pauseHovered == Toggle.ON) renderTooltip(graphics, font, screen, Component.translatable("gui.gtcalcboard.tooltip.btn_pause_toggle"), mouseX, mouseY) }

        fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
            if (mouseY < screen.height - BAR_HEIGHT || mouseY > screen.height || button != 0) return false
            kit.click(mouseX, mouseY)
            return true
        }
    }

    class BoardEditBox(font: Font, x: Int, y: Int, width: Int, height: Int, placeholder: Component, narration: Component) : MultiLineEditBox(font, x, y, width, height, placeholder, narration) {
        override fun renderWidget(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTicks: Float) {
            if (!visible) return
            renderBackground(graphics)
            ClientGui.Scissor.enableScissor(graphics, x + 1, y + 1, x + width - 1, y + height - 1)
            graphics.pose().pushPose()
            graphics.pose().translate(0.0, -scrollAmount(), 0.0)
            renderContents(graphics, mouseX, mouseY, partialTicks)
            graphics.pose().popPose()
            graphics.disableScissor()
            renderDecorations(graphics)
        }
    }

    /** Toast message at the bottom center of the board, fading in and out. */
    object Notice {
        const val DURATION_MS = 2200L
        const val FADE_MS = 250L
        var currentMessage: Component? = null
        var currentColor = Theme.TEXT
        var showTimestamp = 0L
        fun show(message: Component) { show(message, Theme.TEXT) }
        /** For something that did not work, or worked out badly. */
        fun problem(message: Component) { show(Component.literal("⚠ ").append(message), Theme.PROBLEM) }

        fun show(message: Component, color: Int) {
            currentMessage = message
            currentColor = color
            showTimestamp = System.currentTimeMillis()
            // With no screen open, show it above the hotbar instead
            val mc = Minecraft.getInstance()
            if (mc.screen == null) mc.player?.displayClientMessage(message, true)
        }

        fun render(graphics: GuiGraphics, font: Font, screenWidth: Int, screenHeight: Int) {
            val message = currentMessage ?: return
            val elapsed = System.currentTimeMillis() - showTimestamp
            if (elapsed >= DURATION_MS) {
                currentMessage = null
                return
            }
            val alphaInt = (clamp(if (elapsed < FADE_MS) elapsed.toFloat() / FADE_MS else if (elapsed > DURATION_MS - FADE_MS) (DURATION_MS - elapsed).toFloat() / FADE_MS else 1.0f, 0.0f, 1.0f) * 255).toInt()
            if (alphaInt <= 4) return
            val boxW = font.width(message) + 28
            val boxH = 22
            val boxX = (screenWidth - boxW) / 2
            val boxY = screenHeight - 48 // bottom center, clear of the top bar and side panels
            graphics.fill(boxX, boxY, boxX + boxW, boxY + boxH, Theme.alpha(Theme.PANEL, alphaInt))
            graphics.renderOutline(boxX, boxY, boxW, boxH, Theme.alpha(Theme.CARD_LINE, alphaInt))
            graphics.drawString(font, message, boxX + 14, boxY + 7, Theme.alpha(currentColor, alphaInt), false)
        }
    }

    /** The Favorites tab. EMI code sits behind FavoritesDockHandler, so this loads without EMI. */
    class FavoritesDock(screen: ClientGuiScreen) {
        companion object {
            fun createEmiHandler(screen: ClientGuiScreen): FavoritesDockHandler = ViewerEmiFavorites(screen)
            fun clearCache() { if (CoreUtil.ModCompat.isEmiLoaded()) ViewerEmiFavorites.clearCache() }
        }

        /** Only set when EMI is loaded. */
        val handler: FavoritesDockHandler? = if (CoreUtil.ModCompat.isEmiLoaded()) createEmiHandler(screen) else null
        fun available() = handler != null
        /** The dock switched to another tab or folded. */
        fun onHidden() { handler?.onHidden() }
        val isEmiLoading get() = handler?.isEmiLoading() == true
        fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) { handler?.render(graphics, mouseX, mouseY, partialTick) }
        fun renderTooltips(graphics: GuiGraphics, font: Font, mouseX: Int, mouseY: Int) = handler?.renderTooltips(graphics, font, mouseX, mouseY) == true
        fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int) = handler?.keyPressed(keyCode, scanCode, modifiers) == true
        fun mouseClicked(mouseX: Double, mouseY: Double, button: Int) = handler?.mouseClicked(mouseX, mouseY, button) == true
        fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, dragX: Double, dragY: Double) = handler?.mouseDragged(mouseX, mouseY, button, dragX, dragY) == true
        fun mouseReleased(mouseX: Double, mouseY: Double, button: Int) = handler?.mouseReleased(mouseX, mouseY, button) == true
        fun mouseScrolled(mouseX: Double, mouseY: Double, delta: Double) = handler?.mouseScrolled(mouseX, mouseY, delta) == true
    }

    /** The EMI side of the Favorites tab; may open a flyout right of the dock. */
    interface FavoritesDockHandler {
        fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float)
        /** Returns true when it drew one, or the mouse is on the flyout, so the board shows none. */
        fun renderTooltips(graphics: GuiGraphics, font: Font, mouseX: Int, mouseY: Int): Boolean
        fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean
        fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean
        fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, dragX: Double, dragY: Double): Boolean
        fun mouseReleased(mouseX: Double, mouseY: Double, button: Int): Boolean
        fun mouseScrolled(mouseX: Double, mouseY: Double, delta: Double): Boolean
        fun onHidden()
        fun isEmiLoading(): Boolean
    }

    /** Dropdown under a machine card listing its hidden slots; clicking one shows it again. */
    class HiddenPortsPopup(val widget: ClientGuiCard) {
        companion object {
            const val WIDTH = 170
            fun popupHeight(portCount: Int) = 22 + max(1, portCount) * 20 + 4
        }

        class HiddenPortEntry(val side: Side, val portIndex: Int, val stack: CoreModelRecipe.Stack)
        val kit = Kit()
        var visible = Toggle.OFF
        fun toggle() { visible = visible.other() }
        fun close() { visible = Toggle.OFF }
        fun isPointInside(mouseX: Double, mouseY: Double) = visible == Toggle.ON && inside(mouseX, mouseY, popupX(), popupY(), WIDTH, popupHeight(hiddenPorts().size))

        fun hiddenPorts(): List<HiddenPortEntry> {
            val node = widget.node
            return node.portVisibility.hiddenInputIndices.filter { it in node.inputs.indices }.map { HiddenPortEntry(Side.INPUT, it, node.inputs[it]) } + node.portVisibility.hiddenOutputIndices.filter { it in node.outputs.indices }.map { HiddenPortEntry(Side.OUTPUT, it, node.outputs[it]) }
        }

        fun popupX() = widget.node.posX.toInt() + widget.node.cardWidth - WIDTH - 4
        fun popupY() = widget.node.posY.toInt() + widget.height + 2

        fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
            if (visible == Toggle.OFF) return
            val ports = hiddenPorts()
            if (ports.isEmpty()) {
                visible = Toggle.OFF
                return
            }
            val px = popupX()
            val py = popupY()
            val k = kit.begin(graphics, mouseX, mouseY)
            k.panel(px, py, WIDTH, popupHeight(ports.size))
            k.text(text("gui.gtcalcboard.hidden_port_popup_title") + " (" + ports.size + ")", px + 6, py + 6, Theme.TEXT)
            var rowY = py + 20
            for (entry in ports) {
                if (k.hit(px + 3, rowY, WIDTH - 6, 18) { unhide(entry) }) Theme.hoverBox(graphics, px + 3, rowY, WIDTH - 6, 18)
                k.text(text(if (entry.side == Side.INPUT) "gui.gtcalcboard.input" else "gui.gtcalcboard.output"), px + 6, rowY + 5, if (entry.side == Side.INPUT) Theme.INPUT else Theme.OUTPUT)
                ClientRender.Ingredients.render(graphics, entry.stack, px + 44, rowY + 1)
                k.text(k.font.plainSubstrByWidth(entry.stack.displayName, WIDTH - 70), px + 64, rowY + 5, Theme.TEXT)
                rowY += 20
            }
        }

        fun unhide(entry: HiddenPortEntry) {
            val node = widget.node
            if (entry.side == Side.INPUT) { node.portVisibility.unhideInputPort(entry.portIndex) }
            else { node.portVisibility.unhideOutputPort(entry.portIndex) }
            widget.invalidateCache()
            widget.parent?.markSummaryDirty()
            if (node.portVisibility.totalHiddenCount <= 0) visible = Toggle.OFF
        }

        fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
            if (visible == Toggle.OFF || button != 0) return false
            if (!isPointInside(mouseX, mouseY)) {
                visible = Toggle.OFF
                return false
            }
            kit.click(mouseX, mouseY)
            return true
        }
    }

    /** Keyboard shortcut cheat sheet at the bottom left of the board. */
    class HotkeyHud(val screen: ClientGuiScreen) {
        companion object {
            const val WIDTH = 195
            const val HEADER_HEIGHT = 18
            const val BOTTOM_OFFSET = StatusBar.BAR_HEIGHT + 6
            const val LINE_HEIGHT = 12
            /** Key, then the lang key of what it does. */
            val KEYS = listOf(
                    "Tab" to "gui.gtcalcboard.hotkey_hud.browser",
                    "Ctrl + K / P" to "gui.gtcalcboard.hotkey_hud.quick_jump",
                    "B" to "gui.gtcalcboard.hotkey_hud.balance",
                    "Shift+B / M" to "gui.gtcalcboard.hotkey_hud.bom",
                    "K" to "gui.gtcalcboard.hotkey_hud.tasks",
                    "T" to "gui.gtcalcboard.hotkey_hud.time_unit",
                    "Shift + T" to "gui.gtcalcboard.hotkey_hud.fluid_unit",
                    "G" to "gui.gtcalcboard.hotkey_hud.grid_snap",
                    "Alt + R" to "gui.gtcalcboard.auto_ratio",
                    "Shift + C" to "gui.gtcalcboard.auto_connect",
                    "J" to "gui.gtcalcboard.hotkey_hud.junction",
                    "N" to "gui.gtcalcboard.hotkey_hud.note",
                    "Space / Dbl-Click" to "gui.gtcalcboard.hotkey_hud.add",
                    "Shift + Drag" to "gui.gtcalcboard.hotkey_hud.shift_wire",
                    "Ctrl + G" to "gui.gtcalcboard.hotkey_hud.frame",
                    "Ctrl + Shift + S" to "gui.gtcalcboard.hotkey_hud.shared_machine",
                    "Ctrl + Shift + G" to "gui.gtcalcboard.hotkey_hud.group",
                    "Ctrl + Z / Y" to "gui.gtcalcboard.hotkey_hud.undo_redo",
                    "Ctrl + C / V / X" to "gui.gtcalcboard.hotkey_hud.clipboard",
                    "Home / F" to "gui.gtcalcboard.hotkey_hud.fit_view",
                    "Right-Click Wire" to "gui.gtcalcboard.hotkey_hud.sever",
                    "Delete" to "gui.gtcalcboard.hotkey_hud.delete")
        }

        val kit = Kit()
        var expanded = Toggle.OFF
        val scroll = ClientDialog.Scroll()
        fun toggle() { expanded = expanded.other() }
        fun panelX() = screen.canvasLeft + 4
        fun panelHeight() = min(HEADER_HEIGHT + KEYS.size * LINE_HEIGHT + 6, screen.height - BOTTOM_OFFSET - 16)
        fun panelY() = screen.height - panelHeight() - BOTTOM_OFFSET

        fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
            if (expanded == Toggle.OFF) return
            val x = panelX()
            val y = panelY()
            val h = panelHeight()
            val k = kit.begin(graphics, mouseX, mouseY)
            k.panel(x, y, WIDTH, h)
            k.box(x, y, WIDTH, HEADER_HEIGHT, Theme.BAR, Theme.LINE)
            k.text(text("gui.gtcalcboard.hotkey_hud.title"), x + 6, y + 5, Theme.TEXT)
            k.closeBox(x + WIDTH - 16, y + 2, this::toggle)
            val tutorial = text("gui.gtcalcboard.tutorial_btn")
            val tutW = k.font.width(tutorial) + 10
            k.button(tutorial, x + WIDTH - 20 - tutW, y + 2, tutW, 14) {
                expanded = Toggle.OFF
                ClientTutorial.startTutorial(screen)
            }
            k.list(scroll, KEYS, x, y + HEADER_HEIGHT, WIDTH, h - HEADER_HEIGHT, LINE_HEIGHT) { line, _, rx, ry, rw ->
                k.text(line.first, rx + 5, ry + 2, Theme.TEXT)
                k.textRight(text(line.second), rx + rw - 5, ry + 2, Theme.MUTED)
            }
        }

        fun isMouseOver(mouseX: Double, mouseY: Double) = expanded == Toggle.ON && inside(mouseX, mouseY, panelX(), panelY(), WIDTH, panelHeight())
        fun mouseScrolled(mouseX: Double, mouseY: Double, delta: Double) = isMouseOver(mouseX, mouseY) && kit.scroll(mouseX, mouseY, delta)
        fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, dragX: Double, dragY: Double) = kit.drag(mouseY)
        fun mouseReleased(mouseX: Double, mouseY: Double, button: Int) = kit.release()

        fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
            if (!isMouseOver(mouseX, mouseY)) return false
            kit.click(mouseX, mouseY, button)
            return true
        }
    }

    /** Popup from All-Page Totals: how much each page makes and uses of one item or fluid. */
    class ContributionPopup {
        companion object {
            const val POPUP_WIDTH = 280
            const val POPUP_HEIGHT = 200
            const val ROW_HEIGHT = 20
        }

        val kit = Kit()
        var visible = Toggle.OFF
        var targetStack: CoreModelRecipe.Stack? = null
        var contributions: List<CoreSolverSummary.GlobalSummary.PageContribution> = listOf()
        var netRate = 0.0
        val scroll = ClientDialog.Scroll()

        fun open(stack: CoreModelRecipe.Stack, contributions: List<CoreSolverSummary.GlobalSummary.PageContribution>, netRate: Double) {
            targetStack = stack
            this.contributions = contributions
            this.netRate = netRate
            scroll.toTop()
            visible = Toggle.ON
        }

        fun close() {
            visible = Toggle.OFF
            targetStack = null
            contributions = listOf()
        }

        fun render(graphics: GuiGraphics, screenWidth: Int, screenHeight: Int, mouseX: Int, mouseY: Int) {
            val stack = targetStack
            if (visible == Toggle.OFF || stack == null) return
            val px = (screenWidth - POPUP_WIDTH) / 2
            val py = (screenHeight - POPUP_HEIGHT) / 2
            val right = px + POPUP_WIDTH
            val k = kit.begin(graphics, mouseX, mouseY)
            graphics.pose().pushPose()
            graphics.pose().translate(0f, 0f, 750.0f)
            k.frame(px, py, POPUP_WIDTH, POPUP_HEIGHT, "")
            ClientRender.Ingredients.render(graphics, stack, px + 6, py + 2)
            k.text(k.font.plainSubstrByWidth(stack.displayName, POPUP_WIDTH - 52), px + 26, py + 6, Theme.TEXT)
            k.closeBox(right - 18, py + 3, this::close)
            k.text(text("gui.gtcalcboard.global_balance.breakdown_header"), px + 8, py + 27, Theme.MUTED)
            val listY = py + 40
            val footerY = py + POPUP_HEIGHT - 26
            // Each page's name, with what it makes and uses on the right
            k.list(scroll, contributions, px + 6, listY, POPUP_WIDTH - 12, footerY - listY - 2, ROW_HEIGHT) { contrib, _, x, y, w ->
                k.text(k.font.plainSubstrByWidth(contrib.pageName, 110), x + 3, y + 6, Theme.TEXT)
                val end = if (contrib.hasConsumption()) k.textRight("-" + ClientGuiFormat.formatRate(contrib.consumedRate, stack), x + w - 5, y + 6, Theme.INPUT) - 6 else x + w - 5
                if (contrib.hasProduction()) { k.textRight("+" + ClientGuiFormat.formatRate(contrib.producedRate, stack), end, y + 6, Theme.OUTPUT) }
            }
            if (contributions.isEmpty()) k.text(text("gui.gtcalcboard.none"), px + 10, listY + 6, Theme.FAINT)
            graphics.fill(px + 6, footerY, right - 6, footerY + 1, Theme.LINE)
            k.text(text("gui.gtcalcboard.global_balance.net_total"), px + 8, footerY + 9, Theme.MUTED)
            k.textRight((if (netRate > EPS) "+" else "") + ClientGuiFormat.formatRate(netRate, stack), right - 8, footerY + 9, if (netRate < -EPS) Theme.PROBLEM else Theme.POWER)
            graphics.pose().popPose()
        }

        /** Swallows every click while open; the close button or a click outside closes it. */
        fun mouseClicked(mouseX: Double, mouseY: Double, button: Int, screenWidth: Int, screenHeight: Int): Boolean {
            if (visible == Toggle.OFF) return false
            if (!inside(mouseX, mouseY, (screenWidth - POPUP_WIDTH) / 2, (screenHeight - POPUP_HEIGHT) / 2, POPUP_WIDTH, POPUP_HEIGHT)) { close() }
            else if (button == 0) { kit.click(mouseX, mouseY) }
            return true
        }

        fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
            if (visible == Toggle.OFF) return false
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) close()
            return true
        }
    }

    /** Floating bar above a multi-selection: wire, box, module, shared box, Balance and delete. */
    class SelectionBar(val screen: ClientGuiScreen) {
        companion object {
            const val BAR_HEIGHT = 22
            const val BTN_SPACING = 3
        }

        class BarAction(key: String, val style: Kit.Style, val action: Runnable, val available: () -> Boolean) {
            val label = text("gui.gtcalcboard.floating_bar.$key")
            val tooltipKey = "gui.gtcalcboard.floating_bar.tooltip.$key"
        }

        val kit = Kit()
        val actions = listOf(BarAction("auto_connect", Kit.Style.NORMAL, screen::performAutoConnectForSelection) { screen.effectiveSelectedNodeIds.size >= 2 }, BarAction("frame", Kit.Style.NORMAL, { screen.actionHandler.createBoxFromSelection() }) { true }, BarAction("module", Kit.Style.NORMAL, { screen.toolbarWidget.actionHandler.performGroupIntoModule() }) { true }, BarAction("shared_frame", Kit.Style.NORMAL, { screen.actionHandler.shareSelection() }) { true }, BarAction("auto_ratio", Kit.Style.NORMAL, { screen.toolbarWidget.actionHandler.performBalance() }) { true }, BarAction("delete", Kit.Style.DANGER, screen::deleteSelection) { true })
        var barX = 0
        var barY = 0
        var barWidth = 0
        var visible = Toggle.OFF
        var hovered: BarAction? = null

        fun render(graphics: GuiGraphics, font: Font, mouseX: Int, mouseY: Int) {
            hovered = null
            val bounds = if (!screen.dialogManager.isAnyModalOpen && selectedTotal() >= 2 && !screen.canvasHandler.isBoxSelecting) selectionBounds() else null
            visible = if (bounds != null) Toggle.ON else Toggle.OFF
            if (bounds == null) return
            val shown = actions.filter { it.available() }
            val count = text("gui.gtcalcboard.floating_bar.count", selectedTotal())
            val buttonsX = font.width(count) + 19
            barWidth = buttonsX + 3 + shown.sumOf { font.width(it.label) + 10 + BTN_SPACING }
            place(bounds)
            val k = kit.begin(graphics, mouseX, mouseY)
            graphics.pose().pushPose()
            graphics.pose().translate(0f, 0f, 310.0f)
            k.box(barX, barY, barWidth, BAR_HEIGHT, Theme.PANEL, Theme.CARD_LINE)
            k.text(count, barX + 6, barY + 7, Theme.SELECTED)
            graphics.fill(barX + buttonsX - 5, barY + 4, barX + buttonsX - 4, barY + BAR_HEIGHT - 4, Theme.CARD_LINE)
            var x = barX + buttonsX
            for (a in shown) {
                val w = font.width(a.label) + 10
                if (k.button(a.label, x, barY + 3, w, 16, a.style, a.action)) hovered = a
                x += w + BTN_SPACING
            }
            graphics.pose().popPose()
        }

        /** Places the bar above the selection, or below it if there is no room. */
        fun place(b: DoubleArray) {
            val minAllowedY = screen.headerBottomY + 6
            var targetY = Math.round(screen.toScreenY(b[1]) - BAR_HEIGHT - 8).toInt()
            if (targetY < minAllowedY) targetY = Math.round(screen.toScreenY(b[3]) + 8).toInt()
            barY = clamp(targetY, minAllowedY, screen.height - StatusBar.BAR_HEIGHT - BAR_HEIGHT - 6)
            barX = clamp(Math.round(screen.toScreenX((b[0] + b[2]) / 2.0) - barWidth / 2.0).toInt(), screen.canvasLeft + 6, screen.width - barWidth - screen.summaryRightOffset - 6)
        }

        fun selectedTotal() = screen.selectionModel.selectedNodeIds.size + screen.selectionModel.selectedBoxIds.size + screen.selectionModel.selectedNoteIds.size

        /** Canvas bounds {minX, minY, maxX, maxY} of the selected machines, boxes and notes, or null. */
        fun selectionBounds(): DoubleArray? {
            val sel = screen.selectionModel
            val b = doubleArrayOf(Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE)
            for (nw in screen.nodeWidgets) { if (sel.selectedNodeIds.contains(nw.node.id)) CoreModelBox.grow(b, nw.node.posX, nw.node.posY, nw.node.cardWidth.toDouble(), nw.height.toDouble()) }
            for (f in screen.graph.boxes) { if (sel.selectedBoxIds.contains(f.id)) CoreModelBox.grow(b, f.posX, f.posY, f.width, f.height) }
            for (note in screen.graph.stickyNotes) { if (sel.selectedNoteIds.contains(note.id)) CoreModelBox.grow(b, note.posX, note.posY, note.width, note.height) }
            return if (b[0] == Double.MAX_VALUE) null else b
        }

        fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
            if (visible == Toggle.OFF || !inside(mouseX, mouseY, barX, barY, barWidth, BAR_HEIGHT)) return false
            if (button == 0) kit.click(mouseX, mouseY)
            return true
        }

        fun renderTooltips(graphics: GuiGraphics, font: Font, mouseX: Int, mouseY: Int) { hovered?.let { renderTooltip(graphics, font, screen, Component.translatable(it.tooltipKey), mouseX, mouseY) } }
    }

    /** The Details panel on the right: machine, junction, module slot or page settings. */
    class DetailsPanel(val screen: ClientGuiScreen) {
        companion object { const val PANEL_WIDTH = 195 }
        @JvmField var targetWidget: ClientGuiCard? = null
        var visible = Toggle.OFF
        var pageSettingsMode = Toggle.OFF
        var pendingTooltip: Component? = null
        val machineSection = ClientDialogDetails.Machine(screen)
        val junctionSection = ClientDialogDetails.Junction(screen)
        val pageSettingsSection = ClientDialogDetails.PageSettings(screen, this::close)

        /** Visible, and its machine is still on the page. */
        val isVisible: Boolean get() {
            if (pageSettingsMode == Toggle.ON) return visible == Toggle.ON
            val widget = targetWidget
            if (visible == Toggle.OFF || widget == null) return false
            return screen.graph.findNodeById(widget.node.id) != null
        }

        val isPageSettingsMode get() = pageSettingsMode == Toggle.ON && visible == Toggle.ON

        fun openPageSettings() {
            val wasVisible = visible == Toggle.ON
            unbindAllSections()
            targetWidget = null
            pageSettingsMode = Toggle.ON
            visible = Toggle.ON
            pageSettingsSection.bind(null)
            if (!wasVisible) screen.onDetailsOpened()
        }

        fun setTargetWidget(widget: ClientGuiCard?) {
            val wasVisible = visible == Toggle.ON
            targetWidget = widget
            pageSettingsMode = Toggle.OFF
            visible = if (widget != null) Toggle.ON else Toggle.OFF
            if (visible == Toggle.ON) {
                activeSection?.bind(widget)
                if (!wasVisible) screen.onDetailsOpened()
            } else {
                unbindAllSections()
                if (wasVisible) screen.onDetailsClosed()
            }
        }

        fun close() {
            if (visible == Toggle.OFF) return
            visible = Toggle.OFF
            targetWidget = null
            pageSettingsMode = Toggle.OFF
            pendingTooltip = null
            unbindAllSections()
            screen.onDetailsClosed()
        }

        fun unbindAllSections() {
            machineSection.bind(null)
            junctionSection.bind(null)
            pageSettingsSection.bind(null)
        }

        val panelWidth get() = if (isVisible) PANEL_WIDTH else 0
        fun panelX() = screen.width - PANEL_WIDTH - 6
        fun panelY() = screen.toolbarY + 22
        fun isMouseOver(mouseX: Double, mouseY: Double) = isVisible && inside(mouseX, mouseY, panelX(), panelY(), PANEL_WIDTH, panelHeight())
        /** Swallows scrolling over the panel. */
        fun mouseScrolled(mouseX: Double, mouseY: Double, delta: Double) = isMouseOver(mouseX, mouseY)

        fun panelHeight(): Int {
            val minH = max(160, screen.height - panelY() - 32)
            if (pageSettingsMode == Toggle.ON) return clamp(minH, pageSettingsSection.contentHeight, 250)
            val node = targetWidget?.node ?: return minH
            return max(minH, if (node.isJunction) junctionSection.contentHeight else machineSection.calculateContentHeight(node))
        }

        val activeSection: ClientDialogDetails.Section? get() = if (pageSettingsMode == Toggle.ON) pageSettingsSection else targetWidget?.let { if (it.node.isJunction) junctionSection else machineSection }

        fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTicks: Float) {
            if (!isVisible) return
            pendingTooltip = null
            val px = panelX()
            val py = panelY()
            val ph = panelHeight()
            graphics.pose().pushPose()
            graphics.pose().translate(0f, 0f, 350.0f)
            graphics.fill(px, py, px + PANEL_WIDTH, py + ph, Theme.PANEL)
            graphics.renderOutline(px, py, PANEL_WIDTH, ph, Theme.LINE)
            activeSection?.let {
                it.bind(targetWidget)
                it.render(graphics, Minecraft.getInstance().font, px, py, ph, mouseX, mouseY)
                pendingTooltip = it.pendingTooltip
            }
            graphics.pose().popPose()
        }

        fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
            if (!isMouseOver(mouseX, mouseY)) return false
            val px = panelX()
            val py = panelY()
            if (button == 0) {
                if (inside(mouseX, mouseY, px + PANEL_WIDTH - 16, py + 5, 12, 12)) {
                    close()
                    return true
                }
                activeSection?.let {
                    it.bind(targetWidget)
                    it.mouseClicked(px, py, mouseX, mouseY, button)
                }
            }
            return true
        }

        fun renderTooltips(graphics: GuiGraphics, font: Font, mouseX: Int, mouseY: Int) {
            val tip = pendingTooltip
            if (!isVisible || tip == null) return
            renderTooltip(graphics, font, screen, tip, mouseX, mouseY)
            pendingTooltip = null
        }
    }
}

/** Text editing: cursor, selection, word jumps, and the usual Ctrl keys. */
class ClientGuiEditors(val maxLength: Int, val charFilter: (Char) -> Boolean) {
    val buffer = StringBuilder()
    var cursorPos = 0
    var highlightPos = 0
    var isEditing = Toggle.OFF

    fun startEditing(initialText: String?) {
        isEditing = Toggle.ON
        buffer.setLength(0)
        if (initialText != null) buffer.append(initialText)
        cursorPos = buffer.length
        highlightPos = cursorPos
    }

    fun stopEditing() { isEditing = Toggle.OFF }
    val text: String get() = buffer.toString()
    val selectionStart get() = min(cursorPos, highlightPos)
    val selectionEnd get() = max(cursorPos, highlightPos)
    fun hasSelection() = cursorPos != highlightPos
    val selectedText: String get() = buffer.substring(selectionStart, selectionEnd)

    fun deleteSelection() {
        val start = selectionStart
        buffer.delete(start, selectionEnd)
        cursorPos = start
        highlightPos = start
    }

    fun insertText(str: String?) {
        if (str.isNullOrEmpty()) return
        deleteSelection()
        for (c in str) { if (charFilter(c) && buffer.length < maxLength) buffer.insert(cursorPos++, c) }
        highlightPos = cursorPos
    }

    fun charTyped(codePoint: Char, modifiers: Int): Boolean {
        if (isEditing == Toggle.OFF || (codePoint.code < 32 && codePoint != '\t') || !charFilter(codePoint)) return false
        insertText(codePoint.toString())
        return true
    }

    fun charIndexAt(font: Font, relativeX: Double): Int {
        if (relativeX <= 0) return 0
        var accW = 0
        for (i in buffer.indices) {
            val charW = font.width(buffer[i].toString())
            if (relativeX < accW + charW / 2.0) return i
            accW += charW
        }
        return buffer.length
    }

    fun onClick(font: Font, relativeX: Double, shiftDown: Toggle) {
        cursorPos = charIndexAt(font, relativeX)
        if (shiftDown == Toggle.OFF) highlightPos = cursorPos
    }

    fun onDrag(font: Font, relativeX: Double) { cursorPos = charIndexAt(font, relativeX) }

    /** Always consumes the key while editing, so it does not reach the canvas shortcuts. */
    fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (isEditing == Toggle.OFF) return false
        val ctrl = (modifiers and GLFW.GLFW_MOD_CONTROL) != 0 || Screen.hasControlDown()
        val shift = (modifiers and GLFW.GLFW_MOD_SHIFT) != 0 || Screen.hasShiftDown()
        val keyboard = Minecraft.getInstance().keyboardHandler
        val len = buffer.length
        if (ctrl && keyCode == GLFW.GLFW_KEY_A) {
            highlightPos = 0
            cursorPos = len
        } else if (ctrl && (keyCode == GLFW.GLFW_KEY_C || keyCode == GLFW.GLFW_KEY_X)) {
            if (hasSelection()) {
                keyboard.clipboard = selectedText
                if (keyCode == GLFW.GLFW_KEY_X) deleteSelection()
            }
        }
        else if (ctrl && keyCode == GLFW.GLFW_KEY_V) { insertText(keyboard.clipboard) }
        else if (keyCode == GLFW.GLFW_KEY_HOME || keyCode == GLFW.GLFW_KEY_END) {
            cursorPos = if (keyCode == GLFW.GLFW_KEY_HOME) 0 else len
            if (!shift) highlightPos = cursorPos
        } else if (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT) {
            if (ctrl) { cursorPos = if (keyCode == GLFW.GLFW_KEY_LEFT) previousWordBreak(cursorPos) else nextWordBreak(cursorPos) }
            else if (!shift && hasSelection()) { cursorPos = if (keyCode == GLFW.GLFW_KEY_LEFT) selectionStart else selectionEnd }
            else { cursorPos = if (keyCode == GLFW.GLFW_KEY_LEFT) max(0, cursorPos - 1) else min(len, cursorPos + 1) }
            if (!shift) highlightPos = cursorPos
        } else if (keyCode == GLFW.GLFW_KEY_BACKSPACE || keyCode == GLFW.GLFW_KEY_DELETE) {
            if (hasSelection()) { deleteSelection() }
            else if (keyCode == GLFW.GLFW_KEY_BACKSPACE && cursorPos > 0) {
                val from = if (ctrl) previousWordBreak(cursorPos) else cursorPos - 1
                buffer.delete(from, cursorPos)
                cursorPos = from
                highlightPos = from
            } else if (keyCode == GLFW.GLFW_KEY_DELETE && cursorPos < len) {
                buffer.delete(cursorPos, if (ctrl) nextWordBreak(cursorPos) else cursorPos + 1)
                highlightPos = cursorPos
            }
        }
        return true
    }

    fun previousWordBreak(from: Int): Int {
        if (from <= 0) return 0
        var idx = from - 1
        while (idx > 0 && Character.isWhitespace(buffer[idx])) idx--
        while (idx > 0 && !Character.isWhitespace(buffer[idx - 1])) idx--
        return idx
    }

    fun nextWordBreak(from: Int): Int {
        var idx = from
        while (idx < buffer.length && !Character.isWhitespace(buffer[idx])) idx++
        while (idx < buffer.length && Character.isWhitespace(buffer[idx])) idx++
        return idx
    }

    /** Shared part of the inline editors on a machine card. */
    abstract class Field(val widget: ClientGuiCard, val editor: ClientGuiEditors, val escapeCommits: Toggle) {
        /** Applies the trimmed text once editing has stopped. */
        abstract fun apply(text: String)
        abstract fun idleText(): String

        open fun commit() {
            if (editor.isEditing == Toggle.OFF) return
            val text = editor.text.trim()
            editor.stopEditing()
            apply(text)
            widget.invalidateCache()
        }

        val displayText: String get() {
            if (editor.isEditing == Toggle.OFF) return idleText()
            val txt = editor.text
            val cursor = editor.cursorPos
            if ((System.currentTimeMillis() / 500) % 2 == 0L && !editor.hasSelection()) { return if (cursor >= txt.length) txt + "_" else txt.substring(0, cursor) + "|" + txt.substring(cursor) }
            return txt
        }

        open fun charTyped(codePoint: Char, modifiers: Int) = editor.charTyped(codePoint, modifiers)

        fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
            if (editor.isEditing == Toggle.OFF) return false
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER || (escapeCommits == Toggle.ON && keyCode == GLFW.GLFW_KEY_ESCAPE)) {
                commit()
                return true
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                editor.stopEditing()
                return true
            }
            return editor.keyPressed(keyCode, scanCode, modifiers)
        }

        fun onClick(font: Font, mouseX: Double, textStartX: Double, shiftDown: Toggle) { editor.onClick(font, mouseX - textStartX, shiftDown) }
        fun onDrag(font: Font, mouseX: Double, textStartX: Double) { editor.onDrag(font, mouseX - textStartX) }
    }

    /** Machine count. */
    class Count(widget: ClientGuiCard) : Field(widget, ClientGuiEditors(12) { it.isDigit() || it == '.' }, Toggle.ON) {
        companion object { fun formatCount(count: Double) = fmt("%.2f", count).replace(Regex("\\.?0+$"), "") }
        var shownCount = Double.NaN
        var shownText = ""
        fun startEditing() { editor.startEditing(formatCount(widget.node.machineCount)) }

        override fun apply(text: String) {
            val node = widget.node
            val oldVal = node.machineCount
            val parsed = text.toDoubleOrNull() ?: return
            if (parsed <= 0 || Math.abs(parsed - oldVal) <= EPS) return
            node.machineCount = parsed
            val parent = widget.parent ?: return
            parent.recordCommand(CoreHistory.ModifyProperty.machineCount(node.id, oldVal, parsed))
            if (node.isCompoundNode) parent.graph.syncCompoundParameters(node)
            if (node.isCompoundNode || node.isModule) {
                parent.rebuildWidgets()
                parent.markSummaryDirty()
            }
        }

        /** Formatted again only when the count changes, as the card asks for it many times a frame. */
        override fun idleText(): String {
            val count = widget.node.machineCount
            if (count != shownCount) {
                shownCount = count
                shownText = formatCount(count)
            }
            return shownText
        }

        override fun charTyped(codePoint: Char, modifiers: Int): Boolean {
            if (editor.isEditing == Toggle.OFF) return false
            if (codePoint == '.' && editor.text.contains(".") && !editor.selectedText.contains(".")) { return false }
            return editor.charTyped(codePoint, modifiers)
        }
    }

    /** Node, group and module names. Escape cancels. */
    class Name(widget: ClientGuiCard, val node: CoreModelNode) : Field(widget, ClientGuiEditors(48) { true }, Toggle.OFF) {
        fun startEditing() { editor.startEditing(node.name) }

        fun commitEdit() {
            if (editor.isEditing == Toggle.OFF) return
            val text = editor.text.trim()
            editor.stopEditing()
            apply(text)
        }

        override fun commit() { commitEdit() }

        override fun apply(text: String) {
            val oldName = node.name
            if (text.isEmpty() || text == oldName) return
            if (node.isModule) CoreSolverModules.rename(node, text)
            else node.name = text
            node.naming = Naming.CUSTOM
            widget.parent?.recordCommand(CoreHistory.ModifyProperty.customName(node.id, oldName, text))
            ClientTutorial.onNodeRenamed()
        }

        override fun idleText() = node.name.orEmpty()
    }

    /** Machine parallel factor. */
    class Parallel(widget: ClientGuiCard) : Field(widget, ClientGuiEditors(8) { it.isDigit() }, Toggle.ON) {
        fun startEditing() { editor.startEditing(widget.node.parallel.toString()) }

        override fun apply(text: String) {
            val parsed = text.toIntOrNull() ?: return
            val node = widget.node
            val oldVal = node.parallel
            val newVal = min(65536, parsed)
            if (parsed < 1 || oldVal == newVal) return
            node.parallel = newVal
            widget.invalidateCache()
            val parent = widget.parent ?: return
            parent.recordCommand(CoreHistory.ModifyProperty.parallel(node.id, oldVal, newVal))
            if (node.isCompoundNode) {
                parent.graph.syncCompoundParameters(node)
                parent.rebuildWidgets()
            }
            parent.markSummaryDirty()
        }

        override fun idleText(): String = Component.translatable("gui.gtcalcboard.parallel", widget.node.parallel.toString()).string
    }

    /** Target batch amount on junctions and goal nodes. Escape cancels. */
    class TargetBatch(widget: ClientGuiCard) : Field(widget, ClientGuiEditors(24) { it.isDigit() || it == '.' || it == ' ' || it.isLetter() }, Toggle.OFF) {
        fun startEditing() { editor.startEditing(ClientGuiFormat.formatEditAmount(widget.node.targetBatchAmount, fluid())) }

        override fun apply(text: String) {
            val node = widget.node
            val parsed = ClientGuiFormat.parseBatchAmount(text, fluid())
            if (parsed < 0 || Math.abs(parsed - node.targetBatchAmount) <= EPS) return
            node.targetBatchAmount = parsed
            widget.parent?.markSummaryDirty()
            ClientTutorial.onTargetBatchConfigured(node, parsed)
        }

        /** ON when the first input is a fluid. */
        fun fluid() = if (widget.node.inputs.isNotEmpty() && widget.node.inputs[0].isFluid) Toggle.ON else Toggle.OFF
        override fun idleText(): String = widget.node.targetBatchAmount.let { if (it <= 0) "" else ClientGuiFormat.formatBatchAmount(it, fluid()) }
    }
}
