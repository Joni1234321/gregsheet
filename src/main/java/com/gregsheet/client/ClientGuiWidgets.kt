package com.gregsheet.client
import com.gregsheet.client.ClientDialog.Companion.inside
import com.gregsheet.client.ClientDialog.Kit
import com.gregsheet.client.ClientGui.Safety.clickSound
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.core.*
import kotlin.math.max
import kotlin.math.min
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.client.gui.*
import net.minecraft.client.gui.components.MultiLineEditBox
import net.minecraft.client.gui.screens.*
import net.minecraft.network.chat.Component
import net.minecraft.world.item.*
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraftforge.client.event.RenderGuiEvent
import net.minecraftforge.common.MinecraftForge
import net.minecraftforge.event.entity.player.PlayerInteractEvent
import net.minecraftforge.eventbus.api.SubscribeEvent
import org.lwjgl.glfw.GLFW
object ClientGuiWidgets {
    fun renderTooltip(graphics: GuiGraphics, screen: ClientGuiScreen, text: Component, mouseX: Int, mouseY: Int) {
        ClientRenderTooltips.Board.renderTooltip(graphics, text, mouseX, mouseY, screen.width, screen.height)
    }

    class StatusBar(val screen: ClientGuiScreen) {
        companion object { const val BAR_HEIGHT = 20 }
        val kit = Kit()
        var pauseHovered = Toggle.OFF

        fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTicks: Float) {
            val width = screen.width
            val y = screen.height - BAR_HEIGHT
            val k = kit.begin(graphics, mouseX, mouseY)
            graphics.layer(320.0f) {
                graphics.fill(0, y, width, y + BAR_HEIGHT, Theme.BAR)
                graphics.fill(0, y, width, y + 1, Theme.LINE)
                if (width >= 520) k.textCenter(tr("statusbar.hint_shortcuts"), width / 2, y + 6, Theme.FAINT)
                // Pause toggle, only in single player
                pauseHovered = Toggle.OFF
                if (Minecraft.getInstance().hasSingleplayerServer()) {
                    val on = CoreStorage.isPauseGameInSingleplayer
                    val label = tr(if (on) "statusbar.pause_on" else "statusbar.pause_off")
                    val w = font.width(label) + 12
                    pauseHovered = toggle(k.tab(label, width - 8 - w, y + 2, w, BAR_HEIGHT - 4, toggle(on), this::togglePause))
                }
            }
        }

        fun togglePause() {
            val on = !CoreStorage.isPauseGameInSingleplayer
            CoreStorage.settings.pauseGameInSingleplayer = toggle(on)
            screen.rebuildWidgets()
            screen.markSummaryDirty()
            Notice.show(label("toast.pause_toggle_hint", if (on) "ON" else "OFF"))
        }

        fun renderTooltips(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
            if (pauseHovered == Toggle.ON) renderTooltip(graphics, screen, label("tooltip.btn_pause_toggle"), mouseX, mouseY)
        }

        fun mouseClicked(mouse: Mouse): Boolean {
            if (mouse.y < screen.height - BAR_HEIGHT || mouse.y > screen.height || mouse.button != 0) return false
            kit.click(mouse)
            return true
        }
    }

    class BoardEditBox(font: Font, x: Int, y: Int, width: Int, height: Int, placeholder: Component,
        narration: Component) : MultiLineEditBox(font, x, y, width, height, placeholder, narration) {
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

        /** The board's colours in place of the game's black and white box. */
        override fun renderBackground(graphics: GuiGraphics) {
            graphics.fill(x, y, x + width, y + height, Theme.SLOT)
            graphics.renderOutline(x, y, width, height, if (isFocused) Theme.HOVER_LINE else Theme.SLOT_LINE)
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

        fun render(graphics: GuiGraphics, screenWidth: Int, screenHeight: Int) {
            val message = currentMessage ?: return
            val elapsed = System.currentTimeMillis() - showTimestamp
            if (elapsed >= DURATION_MS) {
                currentMessage = null
                return
            }
            val alphaInt = (clamp(if (elapsed < FADE_MS) elapsed.toFloat() / FADE_MS
                else if (elapsed > DURATION_MS - FADE_MS) (DURATION_MS - elapsed).toFloat() / FADE_MS else 1.0f, 0.0f, 1.0f) * 255).toInt()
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

    /** Keyboard shortcut cheat sheet at the bottom left of the board. */
    class HotkeyHud(val screen: ClientGuiScreen) {
        companion object {
            const val WIDTH = 195
            const val HEADER_HEIGHT = 18
            const val BOTTOM_OFFSET = StatusBar.BAR_HEIGHT + 6
            const val LINE_HEIGHT = 12
            /** Key, then the lang key of what it does. */
            val KEYS = listOf(
                    "Tab" to "gui.gregsheet.hotkey_hud.browser",
                    "Ctrl + K / P" to "gui.gregsheet.hotkey_hud.quick_jump",
                    "B" to "gui.gregsheet.hotkey_hud.balance",
                    "Shift+B / M" to "gui.gregsheet.hotkey_hud.bom",
                    "K" to "gui.gregsheet.hotkey_hud.tasks",
                    "T" to "gui.gregsheet.hotkey_hud.time_unit",
                    "Shift + T" to "gui.gregsheet.hotkey_hud.fluid_unit",
                    "G" to "gui.gregsheet.hotkey_hud.grid_snap",
                    "Alt + R" to "gui.gregsheet.auto_ratio",
                    "Shift + C" to "gui.gregsheet.auto_connect",
                    "J" to "gui.gregsheet.hotkey_hud.junction",
                    "Space / Dbl-Click" to "gui.gregsheet.hotkey_hud.add",
                    "Shift + Drag" to "gui.gregsheet.hotkey_hud.shift_wire",
                    "Ctrl + Shift + S" to "gui.gregsheet.hotkey_hud.shared_machine",
                    "Ctrl + Shift + G" to "gui.gregsheet.hotkey_hud.group",
                    "Ctrl + Z / Y" to "gui.gregsheet.hotkey_hud.undo_redo",
                    "Ctrl + C / V / X" to "gui.gregsheet.hotkey_hud.clipboard",
                    "Home / F" to "gui.gregsheet.hotkey_hud.fit_view",
                    "Right-Click Wire" to "gui.gregsheet.hotkey_hud.sever",
                    "Delete" to "gui.gregsheet.hotkey_hud.delete")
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
            k.text(tr("hotkey_hud.title"), x + 6, y + 5, Theme.TEXT)
            k.closeBox(x + WIDTH - 16, y + 2, this::toggle)
            val tutorial = tr("tutorial_btn")
            val tutW = font.width(tutorial) + 10
            k.button(tutorial, x + WIDTH - 20 - tutW, y + 2, tutW, 14) {
                expanded = Toggle.OFF
                ClientTutorial.startTutorial(screen)
            }
            k.list(scroll, KEYS, x, y + HEADER_HEIGHT, WIDTH, h - HEADER_HEIGHT, LINE_HEIGHT) { line, _, rx, ry, rw ->
                k.text(line.first, rx + 5, ry + 2, Theme.TEXT)
                k.textRight(text(line.second), rx + rw - 5, ry + 2, Theme.MUTED)
            }
        }

        fun isMouseOver(mouse: Mouse) = expanded == Toggle.ON && inside(mouse, panelX(), panelY(), WIDTH, panelHeight())
        fun mouseScrolled(mouse: Mouse) = isMouseOver(mouse) && kit.scroll(mouse)
        fun mouseDragged(mouse: Mouse) = kit.drag(mouse.y)
        fun mouseReleased(mouse: Mouse) = kit.release()

        fun mouseClicked(mouse: Mouse): Boolean {
            if (!isMouseOver(mouse)) return false
            kit.click(mouse)
            return true
        }
    }

    /** Popup from All-Page Totals: how much each page makes and uses of one item or fluid. */
    class ContributionPopup(val parent: ClientGuiScreen) {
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

        fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
            val stack = targetStack
            if (visible == Toggle.OFF || stack == null) return
            val px = (parent.width - POPUP_WIDTH) / 2
            val py = (parent.height - POPUP_HEIGHT) / 2
            val right = px + POPUP_WIDTH
            val k = kit.begin(graphics, mouseX, mouseY)
            graphics.layer(750.0f) {
                k.frame(px, py, POPUP_WIDTH, POPUP_HEIGHT, "")
                ClientRender.Ingredients.render(graphics, stack, px + 6, py + 2)
                k.text(font.plainSubstrByWidth(stack.displayName, POPUP_WIDTH - 52), px + 26, py + 6, Theme.TEXT)
                k.closeBox(right - 18, py + 3, this::close)
                k.text(tr("global_balance.breakdown_header"), px + 8, py + 27, Theme.MUTED)
                val listY = py + 40
                val footerY = py + POPUP_HEIGHT - 26
                // Each page's name, with what it makes and uses on the right
                k.list(scroll, contributions, px + 6, listY, POPUP_WIDTH - 12, footerY - listY - 2, ROW_HEIGHT) { contrib, _, x, y, w ->
                    k.text(font.plainSubstrByWidth(contrib.pageName, 110), x + 3, y + 6, Theme.TEXT)
                    val end =
                        if (contrib.hasConsumption()) {
                            k.textRight("-" + ClientGuiFormat.formatRate(contrib.consumedRate, stack), x + w - 5, y + 6, Theme.INPUT) - 6
                        }
                        else x + w - 5
                    if (contrib.hasProduction()) { k.textRight("+" + ClientGuiFormat.formatRate(contrib.producedRate, stack), end, y + 6, Theme.OUTPUT) }
                }
                if (contributions.isEmpty()) k.text(tr("none"), px + 10, listY + 6, Theme.FAINT)
                graphics.fill(px + 6, footerY, right - 6, footerY + 1, Theme.LINE)
                k.text(tr("global_balance.net_total"), px + 8, footerY + 9, Theme.MUTED)
                k.textRight((if (netRate > EPS) "+" else "") + ClientGuiFormat.formatRate(netRate, stack), right - 8, footerY + 9,
                    if (netRate < -EPS) Theme.PROBLEM else Theme.POWER)
            }
        }

        /** Swallows every click while open; the close button or a click outside closes it. */
        fun mouseClicked(mouse: Mouse): Boolean {
            if (visible == Toggle.OFF) return false
            if (!inside(mouse, (parent.width - POPUP_WIDTH) / 2, (parent.height - POPUP_HEIGHT) / 2, POPUP_WIDTH, POPUP_HEIGHT)) { close() }
            else if (mouse.button == 0) { kit.click(mouse) }
            return true
        }

        fun keyPressed(key: Key): Boolean {
            if (visible == Toggle.OFF) return false
            if (key.isEscape) close()
            return true
        }
    }

    /** Floating bar above a multi-selection: wire, module, shared machine, Balance and delete. */
    class SelectionBar(val screen: ClientGuiScreen) {
        companion object {
            const val BAR_HEIGHT = 22
            const val BTN_SPACING = 3
        }

        class BarAction(key: String, val action: Runnable, val available: () -> Boolean) {
            val label = tr("floating_bar.$key")
            val tooltipKey = "gui.gregsheet.floating_bar.tooltip.$key"
        }

        val kit = Kit()
        val actions = listOf(BarAction("auto_connect", screen::performAutoConnectForSelection) { screen.selectionModel.selectedNodeIds.size >= 2 },
            BarAction("module", { screen.toolbarWidget.actionHandler.performGroupIntoModule() }) { true },
            BarAction("shared_frame", { screen.actionHandler.shareSelection() }) { true })
        var barX = 0
        var barY = 0
        var barWidth = 0
        var visible = Toggle.OFF
        var hovered: BarAction? = null

        fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
            hovered = null
            val bounds = if (!screen.dialogManager.isAnyModalOpen && selectedTotal() >= 2 && !screen.canvasHandler.isBoxSelecting) selectionBounds() else null
            visible = toggle(bounds != null)
            if (bounds == null) return
            val shown = actions.filter { it.available() }
            barWidth = 3 + shown.sumOf { font.width(it.label) + 10 + BTN_SPACING }
            place(bounds)
            val k = kit.begin(graphics, mouseX, mouseY)
            graphics.layer(310.0f) {
                k.box(barX, barY, barWidth, BAR_HEIGHT, Theme.PANEL, Theme.CARD_LINE)
                var x = barX + 3
                for (a in shown) {
                    val w = font.width(a.label) + 10
                    if (k.button(a.label, x, barY + 3, w, 16, a.action)) hovered = a
                    x += w + BTN_SPACING
                }
            }
        }

        /** Places the bar above the selection, or below it if there is no room. */
        fun place(b: DoubleArray) {
            val minAllowedY = screen.headerBottomY + 6
            var targetY = Math.round(screen.toScreenY(b[1]) - BAR_HEIGHT - 8).toInt()
            if (targetY < minAllowedY) targetY = Math.round(screen.toScreenY(b[3]) + 8).toInt()
            barY = clamp(targetY, minAllowedY, screen.height - StatusBar.BAR_HEIGHT - BAR_HEIGHT - 6)
            barX = clamp(Math.round(screen.toScreenX((b[0] + b[2]) / 2.0) - barWidth / 2.0).toInt(), screen.canvasLeft + 6,
                screen.width - barWidth - screen.summaryRightOffset - 6)
        }

        fun selectedTotal() = screen.selectionModel.selectedNodeIds.size

        /** Canvas bounds {minX, minY, maxX, maxY} of the selected machines, or null. */
        fun selectionBounds(): DoubleArray? {
            val sel = screen.selectionModel
            val b = doubleArrayOf(Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE)
            for (nw in screen.nodeWidgets) { if (sel.selectedNodeIds.contains(nw.node.id)) ClientGuiActions.grow(b, nw.node, nw.height) }
            return if (b[0] == Double.MAX_VALUE) null else b
        }

        fun mouseClicked(mouse: Mouse): Boolean {
            if (visible == Toggle.OFF || !inside(mouse, barX, barY, barWidth, BAR_HEIGHT)) return false
            if (mouse.button == 0) kit.click(mouse)
            return true
        }

        fun renderTooltips(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
            hovered?.let { renderTooltip(graphics, screen, Component.translatable(it.tooltipKey), mouseX, mouseY) }
        }
    }

    /** The Details panel on the right: a junction or a module. A machine's settings are in its pop-up (ClientDialogMachine). */
    class DetailsPanel(val screen: ClientGuiScreen) {
        companion object { const val PANEL_WIDTH = 195 }
        @JvmField var targetWidget: ClientGuiCard? = null
        var visible = Toggle.OFF
        var pendingTooltip: Component? = null
        val moduleSection = ClientDialogDetails.Module(screen)
        val junctionSection = ClientDialogDetails.Junction(screen)

        /** Visible, and its machine is still on the page. */
        val isVisible: Boolean get() {
            val widget = targetWidget
            if (visible == Toggle.OFF || widget == null) return false
            return screen.graph.findNodeById(widget.node.id) != null
        }

        fun setTargetWidget(widget: ClientGuiCard?) {
            val wasVisible = visible == Toggle.ON
            targetWidget = widget
            visible = toggle(widget != null)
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
            pendingTooltip = null
            unbindAllSections()
            screen.onDetailsClosed()
        }

        fun unbindAllSections() {
            moduleSection.bind(null)
            junctionSection.bind(null)
        }

        val panelWidth get() = if (isVisible) PANEL_WIDTH else 0
        fun panelX() = screen.width - PANEL_WIDTH - 6
        fun panelY() = screen.toolbarY + 22
        fun isMouseOver(mouse: Mouse) = isVisible && inside(mouse, panelX(), panelY(), PANEL_WIDTH, panelHeight())
        /** Swallows scrolling over the panel. */
        fun mouseScrolled(mouse: Mouse) = isMouseOver(mouse)

        fun panelHeight(): Int {
            val minH = max(160, screen.height - panelY() - 32)
            val node = targetWidget?.node ?: return minH
            return max(minH, if (node.isJunction) junctionSection.contentHeight else moduleSection.contentHeight)
        }

        val activeSection: ClientDialogDetails.Section? get() = targetWidget?.let { if (it.node.isJunction) junctionSection else moduleSection }

        fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTicks: Float) {
            if (!isVisible) return
            pendingTooltip = null
            val px = panelX()
            val py = panelY()
            val ph = panelHeight()
            graphics.layer(350.0f) {
                graphics.fill(px, py, px + PANEL_WIDTH, py + ph, Theme.PANEL)
                graphics.renderOutline(px, py, PANEL_WIDTH, ph, Theme.LINE)
                activeSection?.let {
                    it.bind(targetWidget)
                    it.render(graphics, px, py, ph, mouseX, mouseY)
                    pendingTooltip = it.pendingTooltip
                }
            }
        }

        fun mouseClicked(mouse: Mouse): Boolean {
            if (!isMouseOver(mouse)) return false
            val px = panelX()
            val py = panelY()
            if (mouse.button == 0) {
                if (inside(mouse, px + PANEL_WIDTH - 16, py + 5, 12, 12)) {
                    close()
                    return true
                }
                activeSection?.let {
                    it.bind(targetWidget)
                    it.mouseClicked(mouse)
                }
            }
            return true
        }

        fun renderTooltips(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
            val tip = pendingTooltip
            if (!isVisible || tip == null) return
            renderTooltip(graphics, screen, tip, mouseX, mouseY)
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

    fun charTyped(char: Char): Boolean {
        if (isEditing == Toggle.OFF || (char.code < 32 && char != '\t') || !charFilter(char)) return false
        insertText(char.toString())
        return true
    }

    fun charIndexAt(relativeX: Double): Int {
        if (relativeX <= 0) return 0
        var accW = 0
        for (i in buffer.indices) {
            val charW = font.width(buffer[i].toString())
            if (relativeX < accW + charW / 2.0) return i
            accW += charW
        }
        return buffer.length
    }

    fun onClick(relativeX: Double, shiftDown: Toggle) {
        cursorPos = charIndexAt(relativeX)
        if (shiftDown == Toggle.OFF) highlightPos = cursorPos
    }

    fun onDrag(relativeX: Double) { cursorPos = charIndexAt(relativeX) }

    /** Always consumes the key while editing, so it does not reach the canvas shortcuts. */
    fun keyPressed(key: Key): Boolean {
        if (isEditing == Toggle.OFF) return false
        val ctrl = key.ctrl || Screen.hasControlDown()
        val shift = key.shift || Screen.hasShiftDown()
        val keyboard = Minecraft.getInstance().keyboardHandler
        val len = buffer.length
        if (ctrl && key.code == GLFW.GLFW_KEY_A) {
            highlightPos = 0
            cursorPos = len
        } else if (ctrl && (key.code == GLFW.GLFW_KEY_C || key.code == GLFW.GLFW_KEY_X)) {
            if (hasSelection()) {
                keyboard.clipboard = selectedText
                if (key.code == GLFW.GLFW_KEY_X) deleteSelection()
            }
        }
        else if (ctrl && key.code == GLFW.GLFW_KEY_V) { insertText(keyboard.clipboard) }
        else if (key.code == GLFW.GLFW_KEY_HOME || key.code == GLFW.GLFW_KEY_END) {
            cursorPos = if (key.code == GLFW.GLFW_KEY_HOME) 0 else len
            if (!shift) highlightPos = cursorPos
        } else if (key.code == GLFW.GLFW_KEY_LEFT || key.code == GLFW.GLFW_KEY_RIGHT) {
            if (ctrl) { cursorPos = if (key.code == GLFW.GLFW_KEY_LEFT) previousWordBreak(cursorPos) else nextWordBreak(cursorPos) }
            else if (!shift && hasSelection()) { cursorPos = if (key.code == GLFW.GLFW_KEY_LEFT) selectionStart else selectionEnd }
            else { cursorPos = if (key.code == GLFW.GLFW_KEY_LEFT) max(0, cursorPos - 1) else min(len, cursorPos + 1) }
            if (!shift) highlightPos = cursorPos
        } else if (key.code == GLFW.GLFW_KEY_BACKSPACE || key.code == GLFW.GLFW_KEY_DELETE) {
            if (hasSelection()) { deleteSelection() }
            else if (key.code == GLFW.GLFW_KEY_BACKSPACE && cursorPos > 0) {
                val from = if (ctrl) previousWordBreak(cursorPos) else cursorPos - 1
                buffer.delete(from, cursorPos)
                cursorPos = from
                highlightPos = from
            } else if (key.code == GLFW.GLFW_KEY_DELETE && cursorPos < len) {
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
            if ((System.currentTimeMillis() / 500) % 2 == 0L && !editor.hasSelection()) {
                return if (cursor >= txt.length) txt + "_" else txt.substring(0, cursor) + "|" + txt.substring(cursor)
            }
            return txt
        }

        open fun charTyped(char: Char) = editor.charTyped(char)

        fun keyPressed(key: Key): Boolean {
            if (editor.isEditing == Toggle.OFF) return false
            if (key.isEnter || (escapeCommits == Toggle.ON && key.isEscape)) {
                commit()
                return true
            }
            if (key.isEscape) {
                editor.stopEditing()
                return true
            }
            return editor.keyPressed(key)
        }

        fun onClick(mouseX: Double, textStartX: Double, shiftDown: Toggle) { editor.onClick(mouseX - textStartX, shiftDown) }
        fun onDrag(mouseX: Double, textStartX: Double) { editor.onDrag(mouseX - textStartX) }
    }

    /** Machine count, or how much a module kept at 1 a second makes ("100 mB/s"). */
    class Count(widget: ClientGuiCard) : Field(widget, ClientGuiEditors(16) { c ->
        c.isDigit() || c == '.' || CoreSolverModules.ratedBy(widget.node) != null && (c.isLetter() || c == '/' || c == ' ')
    }, Toggle.ON) {
        companion object {
            fun formatCount(count: Double) = fmt("%.2f", count).replace(Regex("\\.?0+$"), "")

            /** A rate as text that can be typed over and read back. */
            fun editableRate(rate: Double, stack: CoreModelRecipe.Stack): String {
                val unit = ClientGuiFormat.activeTimeUnit.takeIf { !it.isRecipeBatchMode } ?: RateUnit.PER_SECOND
                return fmt("%.4f", rate * unit.factor).replace(Regex("\\.?0+$"), "") + (if (stack.isFluid) " mB" else "") + unit.suffix
            }
        }

        var shownCount = Double.NaN
        var shownText = ""
        fun startEditing() {
            val node = widget.node
            editor.startEditing(CoreSolverModules.ratedBy(node)?.let { editableRate(it.amount * node.machineCount, it) } ?: formatCount(node.machineCount))
        }

        override fun apply(text: String) {
            val node = widget.node
            val oldVal = node.machineCount
            val rated = CoreSolverModules.ratedBy(node)
            val parsed = (if (rated == null) text.toDoubleOrNull()
                else ClientGui.RateParser.parseRate(text, ClientGuiFormat.activeTimeUnit).let { if (it.isEmpty) null else it.asDouble / rated.amount }) ?: return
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
            CoreSolverModules.ratedBy(widget.node)?.let { return ClientGuiFormat.formatRate(it.amount * count, it) }
            if (count != shownCount) {
                shownCount = count
                shownText = formatCount(count)
            }
            return shownText
        }

        override fun charTyped(char: Char): Boolean {
            if (editor.isEditing == Toggle.OFF) return false
            if (char == '.' && editor.text.contains(".") && !editor.selectedText.contains(".")) { return false }
            return editor.charTyped(char)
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
            CoreSolverModules.rename(node, text)
            widget.parent?.recordCommand(CoreHistory.ModifyProperty.customName(node.id, oldName, text))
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

        override fun idleText(): String = label("parallel", widget.node.parallel.toString()).string
    }

    /** Target batch amount on junctions and goal nodes. Escape cancels. */
    class TargetBatch(widget: ClientGuiCard) : Field(widget, ClientGuiEditors(24) { it.isDigit() || it == '.' || it == ' ' || it.isLetter() }, Toggle.OFF) {
        fun startEditing() { editor.startEditing(ClientGuiFormat.formatEditAmount(widget.node.targetBatchAmount, type())) }

        override fun apply(text: String) {
            val node = widget.node
            val parsed = ClientGuiFormat.parseBatchAmount(text, type())
            if (parsed < 0 || Math.abs(parsed - node.targetBatchAmount) <= EPS) return
            node.targetBatchAmount = parsed
            widget.parent?.markSummaryDirty()
            ClientTutorial.onTargetBatchConfigured(node, parsed)
        }

        /** What the first input is; an item when there is none. */
        fun type() = widget.node.inputs.firstOrNull()?.type ?: CoreModelRecipe.Stack.Type.ITEM
        override fun idleText(): String = widget.node.targetBatchAmount.let { if (it <= 0) "" else ClientGuiFormat.formatBatchAmount(it, type()) }
    }
}

/**
 * The pinned tasks on the game screen, top left: each one's title, how many of its machines are built, and the ones still to build. While the chat is open the
 * mouse is free, and a click on a row ticks it off.
 */
object ClientPinned {
    /** A machine still to build; without a task it is the "+2 more" line. */
    class Row(val icon: ItemStack, val text: String, val task: CoreTasks.Task?, val thing: CoreTasks.Thing?)
    class Listing(val title: String, val progress: String, val color: Int, val rows: List<Row>)
    const val ROW_H = 12
    const val PAD = 4
    /** Under the FPS counter in the corner. */
    const val TOP = 16
    var lists = listOf<Listing>()
    var ticks = 0
    /** The row under the mouse while the chat is open. */
    var hovered: Row? = null

    /** Signs up here, not at mod start, so that a live push can bring it: the first game tick after it makes this object. */
    init { MinecraftForge.EVENT_BUS.register(this) }

    /** Every game tick; the list is worked out again once a second. */
    fun tick() {
        ClientPlaced.tick()
        if (ticks++ % 20 == 0) refresh()
    }

    fun refresh() {
        CoreTasks.reloadIfOld()
        val playing = Minecraft.getInstance().screen !is ClientGuiScreen
        for (t in CoreTasks.tasks) {
            CoreTasks.follow(t)
            if (playing) CoreTasks.forget(t)
        }
        lists = CoreTasks.tasks.filter(CoreTasks::shown).map { t ->
            val left = t.things.filter { it.ticked == Toggle.OFF && CoreTasks.gone(it) == null }
            Listing(t.title, progress(t), if (left.isEmpty()) Theme.POWER else Theme.MUTED, left.map {
                Row(CoreTasks.itemOf(it)?.let(::ItemStack) ?: ItemStack.EMPTY, "${(CoreTasks.count(it) ?: 0) - it.built}× ${it.machine}", t, it)
            })
        }
    }

    /** "3/7": the machines built, of all the task needs. Empty for a task without machines. */
    fun progress(task: CoreTasks.Task): String {
        val counts = task.things.map { it.built to (CoreTasks.count(it) ?: 0) }
        return if (counts.isEmpty()) "" else "${counts.sumOf { min(it.first, it.second) }}/${counts.sumOf { it.second }}"
    }

    fun flip(task: CoreTasks.Task) {
        CoreTasks.flipPin(task)
        changed()
    }

    fun tick(task: CoreTasks.Task, thing: CoreTasks.Thing) {
        CoreTasks.tick(task, thing)
        changed()
    }

    fun changed() {
        ClientDialogTasks.save()
        refresh()
    }

    /** A click while the chat is open: ticks off the row under the mouse. False when there is none. */
    fun click(): Boolean {
        val row = hovered ?: return false
        hovered = null
        tick(row.task!!, row.thing!!)
        clickSound()
        return true
    }

    /** Down to the middle of the screen at most, since the chat is under it. */
    @SubscribeEvent
    fun render(event: RenderGuiEvent.Post) {
        val mc = Minecraft.getInstance()
        hovered = null
        if (mc.options.renderDebug || mc.screen is ClientGuiScreen) return
        val g = event.guiGraphics
        val mouseX = mc.mouseHandler.xpos() * event.window.guiScaledWidth / event.window.screenWidth
        val mouseY = mc.mouseHandler.ypos() * event.window.guiScaledHeight / event.window.screenHeight
        // Room for the tick boxes
        val boxW = if (mc.screen is ChatScreen) 12 else 0
        var y = TOP
        for (list in lists) {
            val fit = (event.window.guiScaledHeight / 2 - y - ROW_H - PAD) / ROW_H
            if (fit < 1) return
            val rows = if (list.rows.size <= fit) list.rows
                else list.rows.take(fit - 1) + Row(ItemStack.EMPTY, tr("pins.more", list.rows.size - fit + 1), null, null)
            val w = max(font.width(list.title) + 8 + font.width(list.progress), (rows.maxOfOrNull { font.width(it.text) } ?: 0) + 14 + boxW) + 2 * PAD
            g.fill(PAD, y, PAD + w, y + ROW_H * (rows.size + 1) + PAD, Theme.alpha(Theme.PANEL, 0xB0))
            g.drawString(font, list.title, 2 * PAD, y + 3, Theme.TEXT, false)
            g.drawString(font, list.progress, w - font.width(list.progress), y + 3, list.color, false)
            y += ROW_H
            for (row in rows) {
                if (boxW > 0 && row.task != null) {
                    if (mouseX >= PAD && mouseX < PAD + w && mouseY >= y && mouseY < y + ROW_H) {
                        hovered = row
                        Theme.hoverBox(g, PAD + 1, y, w - 2, ROW_H)
                    }
                    g.fill(2 * PAD, y + 2, 2 * PAD + 8, y + 10, Theme.SLOT)
                    g.renderOutline(2 * PAD, y + 2, 8, 8, if (hovered === row) Theme.HOVER_LINE else Theme.SLOT_LINE)
                }
                g.at(2 * PAD + boxW, y + 1, 0.625f) { g.renderItem(row.icon, 0, 0) }
                g.drawString(font, row.text, 2 * PAD + 14 + boxW, y + 2, Theme.TEXT, false)
                y += ROW_H
            }
            y += 2 * PAD
        }
    }
}

/**
 * Counts machines for the tasks as the player places them, and takes one off again when it is gone from where it was placed. All on the player's own side,
 * so it works on servers without the mod too.
 */
object ClientPlaced {
    /** A block being placed. The game shows it at once and the server may take it back, so it is looked at half a second later. */
    class Placing(val pos: BlockPos, val item: BlockItem) { var ticks = 10 }
    val placing = ArrayList<Placing>()
    init { MinecraftForge.EVENT_BUS.register(this) }

    /** Comes for the game's own server too, on another thread. */
    @SubscribeEvent
    fun onUse(event: PlayerInteractEvent.RightClickBlock) {
        if (event.level.isClientSide && event.entity === Minecraft.getInstance().player && event.itemStack.item is BlockItem) {
            watch(BlockPlaceContext(event.entity, event.hand, event.itemStack, event.hitVec))
        }
    }

    fun watch(use: BlockPlaceContext) {
        val item = use.itemInHand.item as BlockItem
        if (use.level.getBlockState(use.clickedPos).block !== item.block && placing.none { it.pos == use.clickedPos }) placing.add(Placing(use.clickedPos, item))
    }

    fun tick() {
        val level = Minecraft.getInstance().level!!
        for (p in placing.toList()) {
            if (--p.ticks > 0) continue
            placing.remove(p)
            if (level.getBlockState(p.pos).block === p.item.block) count(p)
        }
        if (ClientPinned.ticks % 20 == 0) lookForMissing()
    }

    fun count(p: Placing) {
        val mc = Minecraft.getInstance()
        val task = CoreTasks.place(p.item, CoreTasks.spot(mc.level!!.dimension().location(), p.pos.asLong())) ?: return
        ClientPinned.changed()
        if (task.status == CoreTasks.Status.DONE) mc.player?.displayClientMessage(label("pins.done", task.title), true)
    }

    /** Only where the world is loaded, and not for finished tasks. */
    fun lookForMissing() {
        val level = Minecraft.getInstance().level!!
        val here = level.dimension().location().toString()
        var changed = false
        for (thing in CoreTasks.tasks.filter { it.status != CoreTasks.Status.DONE }.flatMap { it.things }) {
            if (blank(thing.placed)) continue
            val block = (CoreTasks.itemOf(thing) as? BlockItem)?.block ?: continue
            for (spot in thing.placed.toList()) {
                val pos = BlockPos.of(spot.substringAfter(' ').toLong())
                if (spot.substringBefore(' ') != here || !level.isLoaded(pos) || level.getBlockState(pos).block === block) continue
                CoreTasks.takeAway(thing, spot)
                changed = true
            }
        }
        if (changed) ClientPinned.changed()
    }
}
