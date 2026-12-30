package com.gregsheet.client
import com.gregsheet.client.ClientDialog.Companion.inside
import com.gregsheet.client.ClientDialog.Kit
import com.gregsheet.client.ClientGui.Safety.clickSound
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.core.*
import com.gregsheet.core.CoreCatalogParts.Summary.BOMItemEntry
import com.gregsheet.viewer.Viewer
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
/** A short message at the bottom of the board, by its full lang key; [problem] is red, for what did not work. */
fun notice(key: String, vararg args: Any?) = ClientGuiWidgets.Notice.show(Component.translatable(key, *args))
fun problem(key: String, vararg args: Any?) = ClientGuiWidgets.Notice.problem(Component.translatable(key, *args))
object ClientGuiWidgets {
    fun renderTooltip(graphics: GuiGraphics, screen: ClientGuiScreen, text: Component, mouseX: Int, mouseY: Int) {
        ClientRenderTooltips.Board.renderTooltip(graphics, text, mouseX, mouseY, screen.width, screen.height)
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

    /** Toast message at the bottom center of the board, above the Tip box while one shows, fading in and out. */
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

        fun render(graphics: GuiGraphics, screen: ClientGuiScreen) {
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
            val boxX = (screen.canvasLeft + screen.width - screen.summaryRightOffset - boxW) / 2
            val boxY = screen.height - boxH - 8 - (if (ClientTutorial.NudgeToast.shown(screen) == null) 0 else ClientTutorial.NudgeToast.TOAST_HEIGHT + 8)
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
            const val BOTTOM_OFFSET = 6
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
                    "Shift + Alt + R" to "gui.gregsheet.auto_ratio_fractional",
                    "Ctrl + Alt + R" to "gui.gregsheet.auto_ratio_down",
                    "Shift + C" to "gui.gregsheet.auto_connect",
                    "J" to "gui.gregsheet.hotkey_hud.junction",
                    "Space / Dbl-Click" to "gui.gregsheet.hotkey_hud.add",
                    "Shift + Drag" to "gui.gregsheet.hotkey_hud.shift_wire",
                    "Hold Shift" to "gui.gregsheet.hotkey_hud.slot_controls",
                    "Ctrl + Shift + S" to "gui.gregsheet.hotkey_hud.shared_machine",
                    "Ctrl + Shift + G" to "gui.gregsheet.hotkey_hud.group",
                    "Ctrl + Z / Y" to "gui.gregsheet.hotkey_hud.undo_redo",
                    "Ctrl + C / V / X" to "gui.gregsheet.hotkey_hud.clipboard",
                    "Home / F" to "gui.gregsheet.hotkey_hud.fit_view",
                    "Right-Click Wire" to "gui.gregsheet.hotkey_hud.sever",
                    "Delete" to "gui.gregsheet.hotkey_hud.delete")
        }

        val kit = Kit()
        var expanded = OFF
        val scroll = ClientDialog.Scroll()
        fun toggle() { expanded = expanded.other() }
        fun panelX() = screen.canvasLeft + 4
        fun panelHeight() = min(HEADER_HEIGHT + KEYS.size * LINE_HEIGHT + 6, screen.height - BOTTOM_OFFSET - 16)
        fun panelY() = screen.height - panelHeight() - BOTTOM_OFFSET

        fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
            if (expanded == OFF) return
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
                expanded = OFF
                ClientTutorial.startTutorial(screen)
            }
            k.list(scroll, KEYS, x, y + HEADER_HEIGHT, WIDTH, h - HEADER_HEIGHT, LINE_HEIGHT) { line, _, rx, ry, rw ->
                k.text(line.first, rx + 5, ry + 2, Theme.TEXT)
                k.textRight(text(line.second), rx + rw - 5, ry + 2, Theme.MUTED)
            }
        }

        fun isMouseOver(mouse: Mouse) = expanded == ON && inside(mouse, panelX(), panelY(), WIDTH, panelHeight())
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
        var visible = OFF
        var targetStack: Stack? = null
        var contributions: List<CoreSolverSummary.GlobalSummary.PageContribution> = listOf()
        var netRate = 0.0
        val scroll = ClientDialog.Scroll()

        fun open(stack: Stack, contributions: List<CoreSolverSummary.GlobalSummary.PageContribution>, netRate: Double) {
            targetStack = stack
            this.contributions = contributions
            this.netRate = netRate
            scroll.toTop()
            visible = ON
        }

        fun close() {
            visible = OFF
            targetStack = null
            contributions = listOf()
        }

        fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
            val stack = targetStack
            if (visible == OFF || stack == null) return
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
                    val end = if (contrib.hasConsumption()) {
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
            if (visible == OFF) return false
            if (!inside(mouse, (parent.width - POPUP_WIDTH) / 2, (parent.height - POPUP_HEIGHT) / 2, POPUP_WIDTH, POPUP_HEIGHT)) { close() }
            else if (mouse.button == 0) { kit.click(mouse) }
            return true
        }

        fun keyPressed(key: Key): Boolean {
            if (visible == OFF) return false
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
        var visible = OFF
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
            barY = clamp(targetY, minAllowedY, screen.height - BAR_HEIGHT - 6)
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
            if (visible == OFF || !inside(mouse, barX, barY, barWidth, BAR_HEIGHT)) return false
            if (mouse.button == 0) kit.click(mouse)
            return true
        }

        fun renderTooltips(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
            hovered?.let { renderTooltip(graphics, screen, Component.translatable(it.tooltipKey), mouseX, mouseY) }
        }
    }

    /**
     * The Details panel on the right edge, as high as it needs: what the card of the selected junction or module has no room for. What a module takes, makes and
     * uses is in the Overview, which shows the selected card; a machine's settings are in its pop-up (ClientDialogMachine).
     */
    class DetailsPanel(val screen: ClientGuiScreen) {
        /** What comes into or goes out of a junction: at a wire's other end a card, or without one the junction's own supply, drain or other page. */
        class Flow(val name: String, val rate: Double, val card: CoreModelNode?, val action: Runnable)

        companion object {
            const val WIDTH = 200
            const val HEADER_H = 22
        }
        val kit = Kit()
        val scroll = ClientDialog.Scroll()
        var card: ClientGuiCard? = null
        /** Open, and its card is still on the page. */
        val isVisible get() = card?.let { screen.graph.findNodeById(it.node.id) } != null
        val x get() = screen.width - WIDTH
        val y get() = screen.headerBottomY
        val height get() = min(HEADER_H + 1 + scroll.total, screen.height - y)
        fun isMouseOver(mouse: Mouse) = isVisible && inside(mouse, x, y, WIDTH, height)

        /** Opens the panel for a card, or closes it when there is none. */
        fun show(widget: ClientGuiCard?) {
            val before = card
            card = widget
            if (widget?.node !== before?.node) scroll.toTop()
            if (before == null && widget != null) screen.dock.onDetailsOpened()
            if (before != null && widget == null) screen.dock.onDetailsClosed()
        }

        fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
            val card = card?.takeIf { isVisible } ?: return
            val k = kit.begin(graphics, mouseX, mouseY)
            val bottom = y + height
            graphics.layer(350f) {
                graphics.fill(x, y, x + WIDTH, bottom, Theme.PANEL)
                graphics.fill(x, y, x + 1, bottom, Theme.LINE)
                graphics.fill(x, bottom - 1, x + WIDTH, bottom, Theme.LINE)
                graphics.fill(x, y + HEADER_H - 1, x + WIDTH, y + HEADER_H, Theme.LINE)
                renderHeader(k, card)
                val area = ClientGuiSummary.Area(graphics, x + 1, WIDTH - 1, y + HEADER_H, height - HEADER_H - 1, mouseX, mouseY)
                k.area(scroll, x + 1, area.top, WIDTH - 2, area.height, ClientGuiSummary.ROW_H) { top ->
                    (if (card.node.isJunction) renderJunction(k, area, top + 6, card) else renderModule(k, area, top + 6, card.node)) + 4
                }
            }
        }

        /** The item and the name; a module's name is typed over with a click. */
        fun renderHeader(k: Kit, card: ClientGuiCard) {
            val node = card.node
            val stack = if (node.isJunction) node.junctionIngredient else CoreSolverModules.main(node, Side.OUTPUT)
            if (stack != null) { ClientRender.Ingredients.render(k.g, stack, x + 7, y + 2) }
            else if (node.isModule) { ClientGuiPages.Browser.drawModuleIcon(k.g, x + 10, y + 7, Theme.FAINT) }
            val nameX = x + ClientGuiSummary.NAME_X + 1
            val room = WIDTH - ClientGuiSummary.NAME_X - 24
            if (node.isModule && k.hit(nameX - 3, y + 3, room + 6, 15) { card.nameEditor.startEditing() }) {
                Theme.hoverBox(k.g, nameX - 3, y + 3, room + 6, 15)
                k.tooltip = listOf(label("menu.rename"))
            }
            val name = if (node.isModule) card.nameEditor.displayText
                else node.name.takeIf { node.naming == Naming.CUSTOM } ?: stack?.displayName ?: tr("details.junction")
            k.text(if (card.nameEditor.editor.isEditing == ON) font.plainSubstrByWidth(name, room, true) else k.fit(name, room), nameX, y + 7, Theme.TEXT)
            k.closeBox(x + WIDTH - 18, y + 4) { show(null) }
        }

        /** Its page and note, how its count works, and its other cards. Returns where it ends. */
        fun renderModule(k: Kit, area: ClientGuiSummary.Area, top: Int, node: CoreModelNode): Int {
            val page = node.dedicatedSubPage ?: return top
            val half = (WIDTH - 24) / 2
            k.button(tr("subpage.open_canvas"), x + 10, top, half, 18) { screen.openModuleSubPage(node) }
            k.button(tr("menu.module_note"), x + 14 + half, top, half, 18) { screen.dialogManager.openModuleNote(page) }
            if (k.checkbox(tr("subpage.per_second"), x + 6, top + 22, WIDTH - 14, 16, page.perSecond) { screen.actionHandler.togglePerSecond(page) }) {
                k.tooltip = listOf(label("subpage.per_second_tip"))
            }
            if (k.checkbox(tr("menu.toggle_base_anchor"), x + 6, top + 40, WIDTH - 14, 16, toggle(node.anchoring == Anchoring.ANCHOR)) {
                    ClientGuiCard.Interaction.handleTargetBaseToggle(screen, node)
                }) { k.tooltip = listOf(label("details.balance_tip")) }
            var rowY = top + 58
            if (page.note.isNotEmpty()) {
                rowY = heading(k, area, rowY, "details.note", null, "")
                if (!folded("details.note")) {
                    val lines = font.split(Component.literal(page.note), WIDTH - 22)
                    if (k.hit(x + 1, rowY - 2, WIDTH - 2, lines.size * 10 + 3) { screen.dialogManager.openModuleNote(page) }) {
                        Theme.hoverBox(k.g, x + 2, rowY - 2, WIDTH - 4, lines.size * 10 + 3)
                    }
                    for ((i, line) in lines.withIndex()) k.g.drawString(font, line, x + 11, rowY + i * 10, Theme.MUTED, false)
                    rowY += lines.size * 10 + 2
                }
            }
            val others = CoreSolverModules.users(page.id).filter { it.second !== node }
            if (others.isEmpty()) return rowY
            rowY = heading(k, area, rowY, "details.also_on", others.size, "")
            if (folded("details.also_on")) return rowY
            for ((p, other) in others) {
                val count = CoreSolverModules.ratedBy(other)?.let { ClientGuiFormat.formatRate(it.amount * other.machineCount, it) }
                    ?: ("×" + Numbers.formatCount(other.machineCount))
                row(k, area, rowY, p.name, count, { iconX -> ClientGuiPages.Browser.drawIcon(k.g, p, iconX, rowY) }) {
                    screen.openPageAndFocusNode(p.id, other.id)
                }
                rowY += ClientGuiSummary.ROW_H
            }
            return rowY
        }

        /** What comes in and goes out with what is left over or short, then the amount to fill or use up, and the buffer and split when they are set. */
        fun renderJunction(k: Kit, area: ClientGuiSummary.Area, top: Int, card: ClientGuiCard): Int {
            val node = card.node
            val graph = screen.graph
            val stack = node.junctionIngredient
            k.button(tr("menu.configure_junction"), x + 10, top, WIDTH - 20, 18) { screen.dialogManager.openJunctionSupplyDialog(node) }
            val into = flows(graph.connections.filter { it.toNodeId == node.id }, Side.INPUT, node)
            val got = into.sumOf { it.rate }
            val out = flows(graph.connections.filter { it.fromNodeId == node.id }, Side.OUTPUT, node, got)
            val gone = out.sumOf { it.rate }
            val wanted = CoreSolver.portDemand(graph, node, 0, RateBasis.NOMINAL) + node.allocatedExportRate +
                if (node.isFixedDrain) node.externalDrainRate else 0.0
            var rowY = top + 20
            if (into.isEmpty() && out.isEmpty()) {
                k.text(tr("details.no_wires"), x + 11, rowY + 4, Theme.FAINT)
                rowY += 16
            }
            for ((key, list, total) in listOf(Triple("details.in", into, got), Triple("details.out", out, gone))) {
                if (list.isEmpty()) continue
                rowY = heading(k, area, rowY, key, list.size, rate(total, stack))
                if (folded(key)) continue
                for (f in list) {
                    val icon = { iconX: Int ->
                        val item = if (f.card?.isJunction == true) f.card.junctionIngredient else stack.takeIf { f.card == null }
                        if (f.card?.isJunction == false) { k.g.renderItem(ClientRenderCard.iconOf(f.card), iconX, rowY) }
                        else if (item != null) { ClientRender.Ingredients.render(k.g, item, iconX, rowY) }
                    }
                    if (row(k, area, rowY, f.name, ClientGuiSummary.withoutTimeUnit(rate(f.rate, stack)), icon, f.action) && f.card != null) {
                        screen.summaryOverlay.highlightIds.add(f.card.id)
                    }
                    rowY += ClientGuiSummary.ROW_H
                }
            }
            if (!got.isInfinite() && got - gone > EPS) { rowY = line(k, area, rowY, tr("details.left_over"), rate(got - gone, stack), Theme.POWER, null) }
            else if (!got.isInfinite() && wanted - got > EPS) { rowY = line(k, area, rowY, tr("details.short"), rate(wanted - got, stack), Theme.PROBLEM, null) }
            k.g.fill(x + 10, rowY + 2, x + WIDTH - 10, rowY + 3, Theme.LINE)
            rowY += 6
            val amount = card.targetBatchEditor
            val type = stack?.type ?: StackType.ITEM
            val typed = when {
                amount.editor.isEditing == ON -> amount.displayText
                node.hasTargetBatch() -> ClientGuiFormat.formatBatchAmount(node.targetBatchAmount, type)
                else -> tr("none_plain")
            }
            rowY = line(k, area, rowY, tr("details.target"), typed, if (amount.editor.isEditing == ON || node.hasTargetBatch()) Theme.TEXT else Theme.FAINT) {
                amount.startEditing()
            }
            if (k.hover(x + 1, rowY - ClientGuiSummary.LINE_H, WIDTH - 2, ClientGuiSummary.LINE_H)) { k.tooltip = listOf(label("details.target_tip")) }
            if (node.hasTargetBatch()) {
                val eta = CoreSolverSummary.Eta
                val source = ClientRenderCard.isInputSourceJunction(graph, node)
                rowY = line(k, area, rowY, tr(if (source) "details.empty_in" else "details.full_in"), ClientGuiFormat.formatETA(
                    if (source) eta.calculateDepletionTime(graph, node, node.targetBatchAmount, eta.calculateNetOutflowRate(graph, node))
                    else eta.calculateETA(graph, node, node.targetBatchAmount, eta.calculateNetInflowRate(graph, node, 0))), Theme.TEXT, null)
            }
            val allocation = Runnable {
                screen.dialogManager.openJunctionSupplyDialog(node)
                screen.dialogManager.junctionSupplyDialog!!.activeTab = ClientDialogJunction.Tab.ALLOCATION
            }
            if (node.isJunctionBuffer) {
                rowY = line(k, area, rowY, tr("details.buffer"), ClientGuiFormat.formatBatchAmount(node.junctionBufferSize, type), Theme.TEXT, allocation)
            }
            if (out.size > 1 && node.junctionSplitMode != SplitMode.PROPORTIONAL) {
                rowY = line(k, area, rowY, tr("details.split"), tr("junction.split_mode." + lower(node.junctionSplitMode.name)), Theme.TEXT, allocation)
            }
            return rowY
        }

        /** A junction's wires on one side, then its own supply, drain or other pages there. [got] is what comes in: a void takes all of it. */
        fun flows(wires: List<ConnectionEdge>, side: Side, node: CoreModelNode, got: Double = 0.0): List<Flow> {
            val settings = Runnable { screen.dialogManager.openJunctionSupplyDialog(node) }
            val own = when {
                side == Side.INPUT && node.supplyMode == Supply.INFINITE -> Flow(text(node.supplyMode.translationKey), Double.POSITIVE_INFINITY, null, settings)
                side == Side.INPUT && node.supplyMode == Supply.FIXED_RATE -> Flow(text(node.supplyMode.translationKey), node.externalSupplyRate, null, settings)
                side == Side.INPUT && node.isLinkedJunction -> CoreStorage.PageRegistry.resolvePage(node.linkedSourcePageId.orEmpty()).let {
                    if (it == null) Flow(tr("junction.badge_broken_link"), 0.0, null, settings)
                    else Flow(it.name, node.allocatedInputRate, null) { screen.openPageAndFocusNode(it.id, node.linkedSourceNodeId) }
                }
                side == Side.OUTPUT && node.isFixedDrain -> Flow(text(node.supplyMode.translationKey), node.externalDrainRate, null, settings)
                side == Side.OUTPUT && node.isVoidSink -> Flow(text(node.supplyMode.translationKey), got, null, settings)
                else -> null
            }
            val pages = if (side == Side.INPUT || node.exportTargets.isEmpty()) null
                else Flow(node.exportTargets.joinToString { CoreStorage.PageRegistry.resolvePage(it.targetPageId)?.name ?: it.targetPageId },
                    node.allocatedExportRate, null, settings)
            return wires.mapNotNull { e ->
                screen.graph.findNodeById(if (side == Side.INPUT) e.fromNodeId else e.toNodeId)?.let {
                    Flow(if (it.isJunction) it.name ?: tr("details.junction") else it.machineDisplayName, ClientWebJson.flowRate(screen.graph, e), it) {
                        screen.actionHandler.showNodes(listOf(node.id, it.id))
                    }
                }
            } + listOfNotNull(own, pages)
        }

        fun rate(rate: Double, stack: Stack?) = if (rate.isInfinite()) "∞" else ClientGuiFormat.formatRate(rate, stack)
        fun folded(key: String) = key in screen.summaryOverlay.foldedSections

        /** A heading like the left panel's, which folds on a click, with a total on the right. Returns where its rows start. */
        fun heading(k: Kit, area: ClientGuiSummary.Area, rowY: Int, key: String, count: Int?, total: String): Int {
            val end = screen.summaryOverlay.renderSectionHeader(area, rowY, key, Theme.MUTED, "gui.gregsheet.$key", count, "")
            k.textRight(total, area.right, rowY + 4, Theme.TEXT)
            k.hit(x + 1, end - 16, WIDTH - 2, 14) { ClientGuiPages.Browser.flip(screen.summaryOverlay.foldedSections, key) }
            return end
        }

        /** An icon, a name and a value. Returns whether the mouse is on it. */
        fun row(k: Kit, area: ClientGuiSummary.Area, rowY: Int, name: String, value: String, icon: (Int) -> Unit, action: Runnable): Boolean {
            if (!area.shows(rowY)) return false
            val lit = area.row(rowY, ClientGuiSummary.ROW_H)
            k.hit(x + 1, rowY - 1, WIDTH - 2, ClientGuiSummary.ROW_H, action)
            icon(x + 7)
            val nameX = x + 1 + ClientGuiSummary.NAME_X
            k.text(k.fit(name, k.textRight(value, area.right, rowY + 4, Theme.TEXT) - 6 - nameX), nameX, rowY + 4, Theme.TEXT)
            return lit
        }

        /** A quiet name and its value, which lights up when a click does something. Returns where the next line goes. */
        fun line(k: Kit, area: ClientGuiSummary.Area, rowY: Int, name: String, value: String, color: Int, action: Runnable?): Int {
            if (action != null) {
                area.row(rowY, ClientGuiSummary.LINE_H)
                k.hit(x + 1, rowY - 1, WIDTH - 2, ClientGuiSummary.LINE_H, action)
            }
            k.text(name, x + 11, rowY + 2, Theme.MUTED)
            k.textRight(value, area.right, rowY + 2, color)
            return rowY + ClientGuiSummary.LINE_H
        }

        /** A click in the panel ends what was being typed. */
        fun mouseClicked(mouse: Mouse): Boolean {
            if (!isMouseOver(mouse)) return false
            card?.commitCountEdit()
            if (mouse.button == 0) kit.click(mouse)
            return true
        }

        fun mouseScrolled(mouse: Mouse) = isMouseOver(mouse).also { if (it) kit.scroll(mouse) }
        fun renderTooltips(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
            kit.tooltip?.takeIf { isVisible }?.let { ClientRenderTooltips.Board.renderComponentTooltip(graphics, it, mouseX, mouseY) }
        }
    }
}

/** Text editing: cursor, selection, word jumps, and the usual Ctrl keys. */
class ClientGuiEditors(val maxLength: Int, val charFilter: (Char) -> Boolean) {
    val buffer = StringBuilder()
    var cursorPos = 0
    var highlightPos = 0
    var isEditing = OFF

    fun startEditing(initialText: String?) {
        isEditing = ON
        buffer.setLength(0)
        if (initialText != null) buffer.append(initialText)
        cursorPos = buffer.length
        highlightPos = cursorPos
    }

    fun stopEditing() { isEditing = OFF }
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
        if (isEditing == OFF || (char.code < 32 && char != '\t') || !charFilter(char)) return false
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
        if (shiftDown == OFF) highlightPos = cursorPos
    }

    fun onDrag(relativeX: Double) { cursorPos = charIndexAt(relativeX) }

    /** Always consumes the key while editing, so it does not reach the canvas shortcuts. */
    fun keyPressed(key: Key): Boolean {
        if (isEditing == OFF) return false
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
            if (editor.isEditing == OFF) return
            val text = editor.text.trim()
            editor.stopEditing()
            apply(text)
            widget.invalidateCache()
        }

        val displayText: String get() {
            if (editor.isEditing == OFF) return idleText()
            val txt = editor.text
            val cursor = editor.cursorPos
            if ((System.currentTimeMillis() / 500) % 2 == 0L && !editor.hasSelection()) {
                return if (cursor >= txt.length) txt + "_" else txt.substring(0, cursor) + "|" + txt.substring(cursor)
            }
            return txt
        }

        open fun charTyped(char: Char) = editor.charTyped(char)

        fun keyPressed(key: Key): Boolean {
            if (editor.isEditing == OFF) return false
            if (key.isEnter || (escapeCommits == ON && key.isEscape)) {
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
    }, ON) {
        companion object {
            /** A rate as text that can be typed over and read back. */
            fun editableRate(rate: Double, stack: Stack): String {
                val unit = ClientGuiFormat.activeTimeUnit.takeIf { !it.isRecipeBatchMode } ?: RateUnit.PER_SECOND
                return fmt("%.4f", rate * unit.factor).replace(Regex("\\.?0+$"), "") + (if (stack.isFluid) " mB" else "") + unit.suffix
            }
        }

        var shownCount = Double.NaN
        var shownText = ""
        /** What the box starts with. Left as it is, the count keeps the decimals not shown. */
        val editText get() = widget.node.let { node ->
            CoreSolverModules.ratedBy(node)?.let { editableRate(it.amount * node.machineCount, it) } ?: Numbers.formatCount(node.machineCount)
        }
        /** The number starts selected, so typing takes its place; the unit of a rate stays. */
        fun startEditing() {
            editor.startEditing(editText)
            editor.highlightPos = 0
            editor.cursorPos = editor.text.indexOfFirst { !it.isDigit() && it != '.' }.let { if (it < 0) editor.text.length else it }
            selecting = OFF
        }

        /** Whether the mouse was pressed in the text being typed: the click that opened it selects nothing as it moves. */
        var selecting = OFF
        val sign get() = if (CoreSolverModules.ratedBy(widget.node) == null) "×" else ""
        /** What stands on the card, typed or not. The cursor is no part of it, or the box would change its width with every blink. */
        val number get() = if (editor.isEditing == ON) editor.text else idleText()
        val shown get() = sign + number

        /** Where the mouse is in the typed text, which is drawn as large as the count and in its place. */
        fun textX(mouse: Mouse): Double {
            val bounds = widget.layoutBounds
            val box = bounds.countBoxBounds
            return (mouse.x - box.x - box.width / 2.0) / bounds.countScale + font.width(shown) / 2 - font.width(sign)
        }

        override fun apply(text: String) {
            if (text == editText) return
            val node = widget.node
            val oldVal = node.machineCount
            val rated = CoreSolverModules.ratedBy(node)
            val parsed = (if (rated == null) text.toDoubleOrNull()
                else ClientGui.RateParser.parseRate(text, ClientGuiFormat.activeTimeUnit).let { if (it.isEmpty) null else it.asDouble / rated.amount }) ?: return
            if (parsed <= 0 || Math.abs(parsed - oldVal) <= EPS) return
            widget.applyNewCount(parsed)
        }

        /** Formatted again only when the count changes, as the card asks for it many times a frame. */
        override fun idleText(): String {
            val count = widget.node.machineCount
            CoreSolverModules.ratedBy(widget.node)?.let { return ClientGuiFormat.formatRate(it.amount * count, it) }
            if (count != shownCount) {
                shownCount = count
                shownText = Numbers.formatCount(count)
            }
            return shownText
        }

        /** A comma is a decimal point too, as on the number pad of many keyboards. */
        override fun charTyped(char: Char): Boolean {
            if (editor.isEditing == OFF) return false
            val typed = if (char == ',') '.' else char
            if (typed == '.' && editor.text.contains(".") && !editor.selectedText.contains(".")) { return false }
            return editor.charTyped(typed)
        }
    }

    /** Node, group and module names. Escape cancels. */
    class Name(widget: ClientGuiCard, val node: CoreModelNode) : Field(widget, ClientGuiEditors(48) { true }, OFF) {
        fun startEditing() { editor.startEditing(node.name) }

        fun commitEdit() {
            if (editor.isEditing == OFF) return
            val text = editor.text.trim()
            editor.stopEditing()
            apply(text)
        }

        override fun commit() { commitEdit() }

        override fun apply(text: String) {
            val oldName = node.name
            if (text.isEmpty() || text == oldName) return
            CoreSolverModules.rename(node, text)
            widget.parent?.recordCommand(CoreHistory.ModifyProperty(node, "custom name", CoreModelNode::name, text, oldName))
        }

        override fun idleText() = node.name.orEmpty()
    }

    /** Machine parallel factor. */
    class Parallel(widget: ClientGuiCard) : Field(widget, ClientGuiEditors(8) { it.isDigit() }, ON) {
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
            parent.recordCommand(CoreHistory.ModifyProperty(node, "parallel", CoreModelNode::parallel, newVal, oldVal))
            if (node.isCompoundNode) {
                parent.graph.syncCompoundParameters(node)
                parent.rebuildWidgets()
            }
            parent.markSummaryDirty()
        }

        override fun idleText(): String = label("parallel", widget.node.parallel.toString()).string
    }

    /** Target batch amount on junctions and goal nodes. Escape cancels. */
    class TargetBatch(widget: ClientGuiCard) : Field(widget, ClientGuiEditors(24) { it.isDigit() || it == '.' || it == ' ' || it.isLetter() }, OFF) {
        /** The amount there, or a usual one, starts selected: typing replaces it. */
        fun startEditing() {
            editor.startEditing(ClientGuiFormat.formatEditAmount(widget.node.targetBatchAmount, type()))
            editor.highlightPos = 0
        }

        override fun apply(text: String) {
            val node = widget.node
            val parsed = ClientGuiFormat.parseBatchAmount(text, type())
            if (parsed < 0 || Math.abs(parsed - node.targetBatchAmount) <= EPS) return
            node.targetBatchAmount = parsed
            widget.parent?.markSummaryDirty()
            ClientTutorial.onTargetBatchConfigured(node, parsed)
        }

        /** What the first input is; an item when there is none. */
        fun type() = widget.node.inputs.firstOrNull()?.type ?: StackType.ITEM
        override fun idleText(): String = widget.node.targetBatchAmount.let { if (it <= 0) "" else ClientGuiFormat.formatBatchAmount(it, type()) }
    }
}

/**
 * The pinned tasks on the game screen, top left: each one's title, how many of its machines are built, the ones still to build, and then the blocks still to get
 * for its multiblocks. While the chat is open the mouse is free, and a click on a row ticks it off. Other screens hide the list; EMI's item list frames the machines instead (ViewerEmi.Pins).
 */
object ClientPinned {
    /** A machine still to build, or a block still to get; without a task it is the "+2 more" line. */
    class Row(val icon: ItemStack, val left: Int, val text: String, val task: CoreTasks.Task?, val thing: CoreTasks.Thing?, val block: BOMItemEntry? = null)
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
            val left = t.things.filter { it.ticked == OFF && CoreTasks.gone(it) == null }
            Listing(t.title, progress(t), if (left.isEmpty()) Theme.POWER else Theme.MUTED, left.map {
                val n = (CoreTasks.count(it) ?: 0) - it.built
                Row(CoreTasks.itemOf(it)?.let(::ItemStack) ?: ItemStack.EMPTY, n, "${n}× ${it.machine}", t, it)
            } + CoreTasks.missing(t).map { (block, n) -> Row(block.resolveItemStack(), n, "${n}× ${block.displayName}", t, null, block) })
        }
        Viewer.activeAdapter.showPinned(lists.flatMap { it.rows }.groupingBy { it.icon.item }.fold(0) { left, row -> left + row.left })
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
        if (row.block != null) {
            CoreTasks.tickBlock(row.task!!, row.block)
            changed()
        }
        else { tick(row.task!!, row.thing!!) }
        clickSound()
        return true
    }

    /** Down to the middle of the screen at most, since the chat is under it. */
    @SubscribeEvent
    fun render(event: RenderGuiEvent.Post) {
        val mc = Minecraft.getInstance()
        hovered = null
        if (mc.options.renderDebug || mc.screen != null && mc.screen !is ChatScreen) return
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
                else list.rows.take(fit - 1) + Row(ItemStack.EMPTY, 0, tr("pins.more", list.rows.size - fit + 1), null, null)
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
