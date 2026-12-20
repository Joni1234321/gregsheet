package com.gtceu.calcboard.client
import com.gtceu.calcboard.CalcBoardMod
import com.gtceu.calcboard.client.ClientGui.Safety.clickSound
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.compat.CompatPipes
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelRecipe.Stack.Type
import com.gtceu.calcboard.core.CoreModelTypes.PipeMod
import com.gtceu.calcboard.core.CoreModelTypes.RateUnit
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.clamp
import com.gtceu.calcboard.core.CoreUtil.item
import com.gtceu.calcboard.core.CoreUtil.lower
import com.gtceu.calcboard.core.CoreUtil.text
import com.gtceu.calcboard.viewer.Viewer
import com.mojang.blaze3d.platform.InputConstants
import com.mojang.blaze3d.systems.RenderSystem
import java.util.EnumMap
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.*
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.*
import org.lwjgl.glfw.GLFW
/** Top horizontal toolbar widget managing quick access buttons, layout modes, tools, and dropdown menus. */
class ClientGuiToolbar(val screen: ClientGuiScreen) {
    val actionHandler = ClientGuiActions.Toolbar(screen)
    /** A button on the bar, with an item drawn before its label when the icon is not empty. Positions are worked out each frame. */
    class Button(val label: String, val tooltipKey: String, val color: Int, val action: () -> Unit, val x: Int, val w: Int, val icon: ItemStack)

    /** A row in a menu. A null label draws a dividing line. A selected row is lit up. A tier, when given, is drawn before the shortcut. */
    class MenuItem(val label: String?, val shortcut: String?, val tooltipKey: String?, val action: () -> Unit, val keepOpen: Toggle, val selected: Toggle = Toggle.OFF, val icon: ItemStack = ItemStack.EMPTY, val tier: CoreModelTypes.Voltage? = null) {
        fun height() = if (label == null) 5 else ROW_H
    }

    /** The dropdowns on the bar. */
    enum class Menu { RATE, PIPES, MORE }

    val buttons = ArrayList<Button>()
    val menuItems = ArrayList<MenuItem>()
    var menuOpen = Toggle.OFF
    var openMenu = Menu.MORE
    /** In the Pipes menu: the GT material list for fluid or item pipes, or null for the main rows. */
    var pipePick: Type? = null
    var fitInMenu = Toggle.OFF
    /** Each dropdown button's x and width, by Menu. */
    val menuBtnX = IntArray(3)
    val menuBtnW = IntArray(3)
    var menuX = 0
    var menuW = 0
    var menuH = 0
    var menuScroll = 0
    var tbX = 0
    var tbY = 0
    var tbW = 0
    var tbH = 18

    fun closeDropdown() { menuOpen = Toggle.OFF }

    fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        graphics.pose().pushPose()
        graphics.pose().translate(0f, 0f, 300.0f)
        RenderSystem.disableDepthTest()
        val font = Minecraft.getInstance().font
        tbX = screen.dynamicLeftMargin
        tbY = screen.toolbarY
        tbW = Math.max(200, screen.width - tbX - 8)
        graphics.fill(tbX, tbY, tbX + tbW, tbY + tbH, Theme.BAR)
        graphics.renderOutline(tbX, tbY, tbW, tbH, Theme.LINE)
        layoutButtons(font)
        for (b in buttons) drawButton(graphics, font, b, mouseX, mouseY)
        if (menuOpen == Toggle.ON) renderMenu(graphics, font, mouseX, mouseY)
        graphics.pose().popPose()
    }

    /** Lays out the bar. On a narrow window Fit View and Tasks move into More (Tasks is always there too). */
    fun layoutButtons(font: Font) {
        val rightStart = tbX + tbW - 70
        for (hide in 0..1) {
            buttons.clear()
            fitInMenu = if (hide >= 1) Toggle.ON else Toggle.OFF
            var x = tbX + 2
            x = add(font, x, text("gui.gtcalcboard.arrange"), "gui.gtcalcboard.tooltip.btn_arrange", Theme.TEXT, screen.actionHandler::arrangeBoard)
            x = add(font, x, text("gui.gtcalcboard.auto_ratio"), "gui.gtcalcboard.tooltip.btn_auto_ratio", Theme.TEXT, actionHandler::performDefaultBalance)
            if (fitInMenu == Toggle.OFF) x = add(font, x, text("gui.gtcalcboard.fit_view"), "gui.gtcalcboard.tooltip.btn_fit_view", Theme.TEXT, screen.actionHandler::fitToView)
            x = addMenu(font, x, Menu.RATE, ClientGuiFormat.activeTimeUnit.suffix + " ▼", "gui.gtcalcboard.tooltip.btn_time_unit")
            val pipes = CoreStorage.getInstance().pipeMod
            x = addMenu(font, x, Menu.PIPES, (if (pipes == PipeMod.OFF) text("gui.gtcalcboard.settings.pipes") else pipes.displayName) + " ▼", "gui.gtcalcboard.tooltip.btn_pipes", if (pipes == PipeMod.OFF) ItemStack.EMPTY else pipeIcon(pipes))
            if (fitInMenu == Toggle.OFF) x = add(font, x, text("gui.gtcalcboard.toolbar.tasks"), "gui.gtcalcboard.tooltip.btn_tasks", Theme.TEXT, screen.dialogManager::openTasks)
            x = add(font, x, text("gui.gtcalcboard.toolbar.settings"), "gui.gtcalcboard.tooltip.btn_settings", Theme.TEXT, screen.dialogManager::openSettingsDialog)
            x = addMenu(font, x, Menu.MORE, text("gui.gtcalcboard.toolbar.more") + " ▼", "gui.gtcalcboard.toolbar.more_tooltip")
            if (x <= rightStart) break
        }
        var x = rightStart + 6
        x = add(font, x, "↶", "gui.gtcalcboard.tooltip.btn_undo", Theme.MUTED, screen.actionHandler::undo) - GAP + 2
        x = add(font, x, "↷", "gui.gtcalcboard.tooltip.btn_redo", Theme.MUTED, screen.actionHandler::redo) - GAP + 6
        add(font, x, "✕", "gui.gtcalcboard.tooltip.btn_close", Theme.MUTED, { screen.onClose() })
    }

    fun addMenu(font: Font, x: Int, menu: Menu, label: String, tooltipKey: String, icon: ItemStack = ItemStack.EMPTY): Int {
        menuBtnX[menu.ordinal] = x
        val end = add(font, x, label, tooltipKey, if (menuOpen == Toggle.ON && openMenu == menu) Theme.SELECTED else Theme.TEXT, { toggleMenu(menu) }, icon)
        menuBtnW[menu.ordinal] = end - GAP - x
        return end
    }

    fun add(font: Font, x: Int, label: String, tooltipKey: String, color: Int, action: () -> Unit, icon: ItemStack = ItemStack.EMPTY): Int {
        val w = Math.max(18, font.width(label) + 10 + (if (icon.isEmpty) 0 else ICON_W))
        buttons.add(Button(label, tooltipKey, color, action, x, w, icon))
        return x + w + GAP
    }

    fun drawButton(graphics: GuiGraphics, font: Font, b: Button, mouseX: Int, mouseY: Int) {
        val hovered = isHovered(mouseX.toDouble(), mouseY.toDouble(), b.x, b.w) || (menuOpen == Toggle.ON && b.x == anchorX())
        val close = "✕" == b.label
        graphics.fill(b.x, tbY + 1, b.x + b.w, tbY + tbH - 1, if (!hovered) Theme.PANEL else if (close) 0xFF4A2224.toInt() else 0xFF29292D.toInt())
        graphics.renderOutline(b.x, tbY + 1, b.w, tbH - 2, if (!hovered) Theme.LINE else if (close) Theme.PROBLEM else Theme.HOVER_LINE)
        val iconW = if (b.icon.isEmpty) 0 else ICON_W
        if (iconW > 0) drawIcon(graphics, b.icon, b.x + 4, tbY + 3, 0.75f)
        graphics.drawCenteredString(font, b.label, b.x + iconW + (b.w - iconW) / 2, tbY + 5, if (hovered) Theme.TEXT else b.color)
    }

    fun setTimeUnit(unit: RateUnit) {
        ClientGuiFormat.activeTimeUnit = unit
        CoreStorage.getInstance().timeUnit = unit
        CoreStorage.getInstance().saveForCurrentContext()
        screen.markSummaryDirty()
        hintIfTiny(unit)
    }

    fun hintIfTiny(unit: RateUnit) {
        val summary = screen.cachedSummary
        if (summary == null || unit == RateUnit.PER_RECIPE) return
        val rates = ArrayList(summary.rawInputs.values)
        rates.addAll(summary.netOutputs.values)
        if (rates.isEmpty() || !mostlyTiny(rates, unit)) return
        val bigger = RateUnit.entries.firstOrNull { it != RateUnit.PER_RECIPE && it.factor > unit.factor && !mostlyTiny(rates, it) } ?: return
        ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.small_numbers", unit.suffix, bigger.suffix))
    }

    /** Opens a dropdown, or closes it when it is already open. */
    fun toggleMenu(menu: Menu) {
        menuOpen = if (!(menuOpen == Toggle.ON && openMenu == menu)) Toggle.ON else Toggle.OFF
        openMenu = menu
        menuScroll = 0
        pipePick = null
        if (menuOpen == Toggle.ON) buildMenu()
    }

    fun anchorX() = menuBtnX[openMenu.ordinal]

    // ---------------------------------------------------------------- the menus
    fun buildMenu() {
        menuItems.clear()
        when (openMenu) {
            Menu.RATE -> {
                val active = ClientGuiFormat.activeTimeUnit
                for (unit in RateUnit.entries) { menuItems.add(MenuItem(text(unit.translationKey), unit.suffix, null, { setTimeUnit(unit) }, Toggle.OFF, if (unit == active) Toggle.ON else Toggle.OFF)) }
            }
            Menu.PIPES -> pipePick.let { if (it != null) buildPipeMaterials(it) else buildPipesMenu() }
            Menu.MORE -> buildMoreMenu()
        }
        val font = Minecraft.getInstance().font
        menuW = if (openMenu == Menu.MORE) 160 else 0
        for (row in menuItems) {
            if (row.label != null) { menuW = Math.max(menuW, font.width(row.label) + (if (row.icon.isEmpty) 0 else ICON_W) + (if (row.shortcut != null) font.width(row.shortcut) + 16 else 0) + (if (row.tier != null) ClientGui.TierLabel.width(row.tier) + 8 else 0) + 20) }
        }
        val contentH = contentHeight()
        menuH = Math.min(contentH, Math.max(60, screen.height - menuTop() - 24))
        menuX = clamp(anchorX(), tbX, screen.width - menuW - 8)
        menuScroll = clamp(contentH - menuH, 0, menuScroll)
    }

    fun buildPipesMenu() {
        val storage = CoreStorage.getInstance()
        for (mod in PipeMod.entries) {
            menuItems.add(MenuItem(mod.displayName, null, "gui.gtcalcboard.tooltip.pipes_" + lower(mod.name), {
                storage.pipeMod = mod
                storage.saveForCurrentContext()
            }, if (mod == PipeMod.GT) Toggle.ON else Toggle.OFF, if (mod == storage.pipeMod) Toggle.ON else Toggle.OFF, pipeIcon(mod)))
        }
        if (storage.pipeMod != PipeMod.GT) return
        menuItems.add(divider())
        for (type in Type.entries) {
            val picked = CompatPipes.materials(type).firstOrNull { it.id == storage.getGtPipe(type) }
            val label = text(if (type == Type.FLUID) "gui.gtcalcboard.pipes.gt_fluid" else "gui.gtcalcboard.pipes.gt_item", picked?.name ?: text("gui.gtcalcboard.pipes.auto"))
            menuItems.add(MenuItem(label, "▸", "gui.gtcalcboard.tooltip.pipes_pick_material", { pipePick = type }, Toggle.ON, Toggle.OFF, picked?.let { CompatPipes.icon(it, type) } ?: ItemStack.EMPTY))
        }
    }

    /** The GT materials for the fluid or item pipe, weakest first, after Back and Auto. */
    fun buildPipeMaterials(type: Type) {
        val picked = CoreStorage.getInstance().getGtPipe(type)
        menuItems.add(MenuItem(text("gui.gtcalcboard.pipes.back"), null, null, { pipePick = null }, Toggle.ON))
        menuItems.add(MenuItem(text("gui.gtcalcboard.pipes.gt_auto"), null, "gui.gtcalcboard.tooltip.pipes_gt_auto", { pickPipe(type, "") }, Toggle.ON, if (picked.isEmpty()) Toggle.ON else Toggle.OFF))
        for (m in CompatPipes.materials(type)) { menuItems.add(MenuItem(m.name, CompatPipes.normalRate(m, type), "gui.gtcalcboard.tooltip.pipes_material", { pickPipe(type, m.id) }, Toggle.ON, if (m.id == picked) Toggle.ON else Toggle.OFF, CompatPipes.icon(m, type), Viewer.getActiveAdapter().earliestTier(CompatPipes.pipeId(m, type)))) }
    }

    fun pickPipe(type: Type, material: String) {
        val storage = CoreStorage.getInstance()
        storage.setGtPipe(type, material)
        storage.saveForCurrentContext()
        pipePick = null
    }

    fun buildMoreMenu() {
        val storage = CoreStorage.getInstance()
        menuItems.add(MenuItem(text("gui.gtcalcboard.auto_connect"), "Shift+C", "gui.gtcalcboard.tooltip.btn_auto_connect", actionHandler::performAutoConnect, Toggle.OFF))
        menuItems.add(MenuItem(text("gui.gtcalcboard.auto_ratio_fractional"), "Shift+Alt+R", "gui.gtcalcboard.tooltip.btn_auto_ratio_exact", { actionHandler.performBalance(CoreSolverBalance.Mode.FRACTIONAL) }, Toggle.OFF))
        menuItems.add(MenuItem(text("gui.gtcalcboard.max_flow"), null, "gui.gtcalcboard.tooltip.btn_max_flow", actionHandler::performMaxThroughputOptimization, Toggle.OFF))
        menuItems.add(MenuItem(text("gui.gtcalcboard.dialog.batch_run.title"), null, "gui.gtcalcboard.tooltip.btn_batch_run", { screen.dialogManager.openBatchRunCalculator(null, Side.INPUT) }, Toggle.OFF))
        menuItems.add(divider())
        if (fitInMenu == Toggle.ON) { menuItems.add(MenuItem(text("gui.gtcalcboard.fit_view"), "Home", "gui.gtcalcboard.tooltip.btn_fit_view", screen.actionHandler::fitToView, Toggle.OFF)) }
        val fluidMode = ClientGuiFormat.activeFluidUnitMode
        menuItems.add(MenuItem(text("gui.gtcalcboard.toolbar.fluid_unit") + ": " + fluidMode.label, "Shift+T", "gui.gtcalcboard.tooltip.btn_fluid_unit", {
            val next = fluidMode.next()
            ClientGuiFormat.activeFluidUnitMode = next
            storage.fluidUnitMode = next
            storage.saveForCurrentContext()
            screen.markSummaryDirty()
        }, Toggle.ON))
        menuItems.add(MenuItem(text("gui.gtcalcboard.toolbar.grid_snap") + ": " + (if (storage.isGridSnapEnabled) "ON" else "OFF"), "G", "gui.gtcalcboard.tooltip.btn_grid_snap", {
            storage.setGridSnapEnabled(if (storage.isGridSnapEnabled) Toggle.OFF else Toggle.ON)
            storage.saveForCurrentContext()
        }, Toggle.ON))
        menuItems.add(divider())
        menuItems.add(MenuItem(text("gui.gtcalcboard.png.copy"), null, "gui.gtcalcboard.tooltip.btn_png", screen::copyFlowAsPng, Toggle.OFF))
        menuItems.add(MenuItem(text("gui.gtcalcboard.export"), null, "gui.gtcalcboard.tooltip.btn_export", { screen.dialogManager.openBlueprints(ClientDialogBlueprints.Tab.EXPORT) }, Toggle.OFF))
        menuItems.add(MenuItem(text("gui.gtcalcboard.import"), null, "gui.gtcalcboard.tooltip.btn_import", { screen.dialogManager.openBlueprints(ClientDialogBlueprints.Tab.IMPORT) }, Toggle.OFF))
        menuItems.add(MenuItem(text("gui.gtcalcboard.web.open"), null, "gui.gtcalcboard.web.open.tooltip", screen::openWebDashboard, Toggle.OFF))
        if (CoreUtil.ModCompat.isAe2Loaded()) {
            val activePage = storage.pageManager.activePage
            menuItems.add(MenuItem(text("gui.gtcalcboard.ae2.btn_bind"), null, "gui.gtcalcboard.tooltip.btn_ae2_bind", { screen.dialogManager.patternBindingDialog?.open(activePage) }, Toggle.OFF))
        }
        menuItems.add(divider())
        menuItems.add(MenuItem(text("gui.gtcalcboard.toolbar.tasks"), "K", "gui.gtcalcboard.tooltip.btn_tasks", screen.dialogManager::openTasks, Toggle.OFF))
        menuItems.add(MenuItem(text("gui.gtcalcboard.toolbar.blueprints"), null, "gui.gtcalcboard.tooltip.btn_blueprints", { screen.dialogManager.openBlueprints(ClientDialogBlueprints.Tab.FILES) }, Toggle.OFF))
        if (CoreUtil.ModCompat.isBoMSupported()) { menuItems.add(MenuItem(text("gui.gtcalcboard.toolbar.parts_list"), "M", "gui.gtcalcboard.tooltip.btn_parts_list", { screen.dialogManager.openAllPages(ClientDialogAllPages.Tab.PARTS) }, Toggle.OFF)) }
        menuItems.add(MenuItem(text("gui.gtcalcboard.toolbar.totals"), "B", "gui.gtcalcboard.tooltip.btn_totals", { screen.dialogManager.openAllPages(ClientDialogAllPages.Tab.TOTALS) }, Toggle.OFF))
        menuItems.add(divider())
        menuItems.add(MenuItem(text("gui.gtcalcboard.guide.modal_title"), null, "gui.gtcalcboard.tooltip.btn_guide", { screen.dialogManager.guideDialog?.open() }, Toggle.OFF))
        menuItems.add(MenuItem(text("gui.gtcalcboard.tutorial_btn"), null, "gui.gtcalcboard.tooltip.btn_tutorial", screen.dialogManager::openTutorialLauncher, Toggle.OFF))
        menuItems.add(MenuItem(text("gui.gtcalcboard.toolbar.hotkeys"), "H", "gui.gtcalcboard.tooltip.btn_hotkeys", screen.hotkeyHudWidget::toggle, Toggle.OFF))
    }

    fun menuTop() = tbY + tbH + 2
    fun contentHeight() = 4 + menuItems.sumOf { it.height() }
    fun overMenu(mouseX: Double, mouseY: Double) = mouseX >= menuX && mouseX <= menuX + menuW && mouseY >= menuTop() && mouseY <= menuTop() + menuH

    /** The menu row under the mouse, or -1. */
    fun rowAt(mouseX: Double, mouseY: Double): Int {
        if (menuOpen == Toggle.OFF || !overMenu(mouseX, mouseY)) return -1
        var y = menuTop() + 2 - menuScroll
        for ((i, row) in menuItems.withIndex()) {
            if (mouseY >= y && mouseY < y + row.height()) return if (row.label != null) i else -1
            y += row.height()
        }
        return -1
    }

    fun renderMenu(graphics: GuiGraphics, font: Font, mouseX: Int, mouseY: Int) {
        val top = menuTop()
        graphics.pose().pushPose()
        graphics.pose().translate(0f, 0f, 420.0f)
        graphics.fill(menuX, top, menuX + menuW, top + menuH, Theme.PANEL)
        graphics.renderOutline(menuX, top, menuW, menuH, Theme.CARD_LINE)
        ClientGui.Scissor.enableScissor(graphics, menuX + 1, top + 1, menuX + menuW - 1, top + menuH - 1)
        val hoveredRow = rowAt(mouseX.toDouble(), mouseY.toDouble())
        var y = top + 2 - menuScroll
        for ((i, row) in menuItems.withIndex()) {
            if (row.label == null) { graphics.fill(menuX + 4, y + 2, menuX + menuW - 4, y + 3, Theme.LINE) }
            else {
                if (i == hoveredRow) Theme.hoverBox(graphics, menuX + 2, y, menuW - 4, ROW_H)
                if (!row.icon.isEmpty) drawIcon(graphics, row.icon, menuX + 5, y + 2, 0.625f)
                graphics.drawString(font, row.label, menuX + 6 + (if (row.icon.isEmpty) 0 else ICON_W), y + 3, if (row.selected == Toggle.ON) Theme.SELECTED else if (i == hoveredRow) Theme.TEXT else Theme.MUTED, false)
                if (row.shortcut != null) { graphics.drawString(font, row.shortcut, menuX + menuW - font.width(row.shortcut) - 6, y + 3, Theme.FAINT, false) }
                if (row.tier != null) { ClientGui.TierLabel.draw(graphics, row.tier, menuX + menuW - (if (row.shortcut != null) font.width(row.shortcut) + 12 else 6) - ClientGui.TierLabel.width(row.tier), y + 2) }
            }
            y += row.height()
        }
        graphics.disableScissor()
        val contentH = contentHeight()
        if (contentH > menuH) {
            val barH = Math.max(12, menuH * menuH / contentH)
            val barY = top + (menuH - barH) * menuScroll / Math.max(1, contentH - menuH)
            graphics.fill(menuX + menuW - 3, barY, menuX + menuW - 1, barY + barH, Theme.HOVER_LINE)
        }
        graphics.pose().popPose()
    }

    fun renderTooltips(graphics: GuiGraphics, font: Font, mouseX: Int, mouseY: Int) {
        if (menuOpen == Toggle.ON) {
            val row = rowAt(mouseX.toDouble(), mouseY.toDouble())
            val key = (if (row < 0) null else menuItems[row].tooltipKey) ?: return
            // Beside the menu rather than at the cursor, so it does not cover the other rows.
            ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable(key), menuX + menuW - 6, mouseY + 8, screen.width, screen.height)
            return
        }
        val b = buttons.firstOrNull { isHovered(mouseX.toDouble(), mouseY.toDouble(), it.x, it.w) } ?: return
        ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable(b.tooltipKey), mouseX, mouseY, screen.width, screen.height)
    }

    fun isHovered(mouseX: Double, mouseY: Double, x: Int, width: Int) = mouseX >= x && mouseX <= x + width && mouseY >= tbY + 1 && mouseY <= tbY + tbH - 1

    fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (button != 0) return false
        if (menuOpen == Toggle.ON) {
            val row = rowAt(mouseX, mouseY)
            if (row >= 0) {
                clickSound()
                if (menuItems[row].keepOpen == Toggle.OFF) menuOpen = Toggle.OFF
                menuItems[row].action()
                if (menuOpen == Toggle.ON) buildMenu()
                return true
            }
            if (overMenu(mouseX, mouseY)) return true
            if (!isHovered(mouseX, mouseY, anchorX(), menuBtnW[openMenu.ordinal])) menuOpen = Toggle.OFF
        }
        val b = buttons.firstOrNull { isHovered(mouseX, mouseY, it.x, it.w) }
        if (b != null) {
            clickSound()
            b.action()
            return true
        }
        return mouseX >= tbX && mouseX <= tbX + tbW && mouseY >= tbY && mouseY <= tbY + tbH
    }

    fun mouseReleased(mouseX: Double, mouseY: Double, button: Int) = false
    fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, dragX: Double, dragY: Double) = false

    fun mouseScrolled(mouseX: Double, mouseY: Double, delta: Double): Boolean {
        if (menuOpen == Toggle.OFF || !overMenu(mouseX, mouseY)) return false
        menuScroll = clamp(menuScroll - Math.signum(delta).toInt() * ROW_H * 2, 0, contentHeight() - menuH)
        return true
    }

    companion object {
        const val ROW_H = 14
        const val GAP = 3
        /** Width an item icon takes in a button or menu row. */
        const val ICON_W = 13
        /** The item shown for each Pipes choice: the first of its ids the pack has. */
        val PIPE_ICONS = EnumMap<PipeMod, ItemStack>(PipeMod::class.java)
        fun divider() = MenuItem(null, null, null, {}, Toggle.OFF)

        fun pipeIcon(mod: PipeMod): ItemStack = PIPE_ICONS.computeIfAbsent(mod) { m ->
            val ids = when (m) {
                PipeMod.OFF -> listOf("minecraft:barrier")
                PipeMod.GT -> listOf("gtceu:steel_normal_fluid_pipe", "gtceu:bronze_normal_fluid_pipe", "gtceu:wood_normal_fluid_pipe")
                PipeMod.PIPEZ -> listOf("pipez:universal_pipe", "pipez:item_pipe")
                PipeMod.AE2 -> listOf("ae2:import_bus")
            }
            ids.firstNotNullOfOrNull { id -> item(ResourceLocation.tryParse(id))?.takeIf { it !== Items.AIR }?.let { ItemStack(it) } } ?: ItemStack.EMPTY
        }

        /** An item drawn at 12 or 10 pixels, so it fits a bar button or a menu row. */
        fun drawIcon(graphics: GuiGraphics, icon: ItemStack, x: Int, y: Int, scale: Float) {
            graphics.pose().pushPose()
            graphics.pose().translate(x.toFloat(), y.toFloat(), 0f)
            graphics.pose().scale(scale, scale, scale)
            graphics.renderItem(icon, 0, 0)
            graphics.pose().popPose()
        }

        /** Whether most of these rates (per second) would show as less than 0.1 in this unit. */
        fun mostlyTiny(rates: List<Double>, unit: RateUnit) = rates.count { Math.abs(it) * unit.factor < 0.1 } * 2 > rates.size
    }
}

/** Keyboard: Esc for pop-ups, board shortcuts, and EMI recipe lookups. Keys go to dialogs first, then the page tabs and the left dock, then the board. */
object ClientGuiHotkeys {
    fun keyPressed(screen: ClientGuiScreen, keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (screen.dialogManager.handleKeyPressed(keyCode, scanCode, modifiers) || screen.dialogManager.isAnyModalOpen) return true
        val tabs = screen.pageTabBar
        if (tabs.isEditing) return tabs.keyPressed(keyCode, scanCode, modifiers)
        if (screen.dock.keyPressed(keyCode, scanCode, modifiers) || tabs.keyPressed(keyCode, scanCode, modifiers)) return true
        if (Viewer.isAnySearchFocused()) return false
        if (ClientTutorial.active == Toggle.ON && ClientTutorial.stepActionCompleted == Toggle.ON && (keyCode == GLFW.GLFW_KEY_SPACE || keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
            ClientTutorial.nextStep()
            return true
        }
        return boardKeyPressed(screen, keyCode, scanCode, modifiers)
    }

    fun charTyped(screen: ClientGuiScreen, codePoint: Char, modifiers: Int): Boolean {
        if (screen.dialogManager.handleCharTyped(codePoint, modifiers) || screen.dialogManager.isAnyModalOpen) return true
        val tabs = screen.pageTabBar
        if (tabs.isEditing) return tabs.charTyped(codePoint, modifiers)
        if (screen.dock.charTyped(codePoint, modifiers) || tabs.charTyped(codePoint, modifiers)) return true
        return !Viewer.isAnySearchFocused() && screen.nodeWidgets.any { it.charTyped(codePoint, modifiers) }
    }

    /** The board shortcuts, once no pop-up, tab or dock took the key. */
    fun boardKeyPressed(screen: ClientGuiScreen, keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && closeTopmost(screen)) return true
        val editing = screen.nodeWidgets.firstOrNull { it.isAnyEditorActive }
        if (editing != null) {
            editing.keyPressed(keyCode, scanCode, modifiers)
            return true
        }
        if (CalcBoardMod.Keys.OPEN_BOARD.isActiveAndMatches(InputConstants.getKey(keyCode, scanCode)) && screen.activeFocusedWidget == null) {
            screen.onClose()
            return true
        }
        val isControl = (modifiers and GLFW.GLFW_MOD_CONTROL) != 0 || Screen.hasControlDown()
        val isAlt = (modifiers and GLFW.GLFW_MOD_ALT) != 0 || Screen.hasAltDown()
        val isShift = (modifiers and GLFW.GLFW_MOD_SHIFT) != 0 || Screen.hasShiftDown()
        val noMods = !isControl && !isAlt && !isShift
        // The checks further down read only the event's own modifier bits, not the live key state.
        val ctrlBit = (modifiers and GLFW.GLFW_MOD_CONTROL) != 0
        val shiftBit = (modifiers and GLFW.GLFW_MOD_SHIFT) != 0
        if (isControl && controlKey(screen, keyCode, if (isShift) Toggle.ON else Toggle.OFF)) return true
        if (isAlt && !isControl && altKey(screen, keyCode, if (isShift) Toggle.ON else Toggle.OFF)) return true
        val mx = screen.toCanvasX(screen.lastMouseX)
        val my = screen.toCanvasY(screen.lastMouseY)
        val search = screen.dialogManager.searchDialog
        when (keyCode) {
            GLFW.GLFW_KEY_C -> if (isShift && !isControl && !isAlt) {
                closePopups(screen)
                if (screen.effectiveSelectedNodeIds.size >= 2) screen.performAutoConnectForSelection() else screen.toolbarWidget.actionHandler.performAutoConnect()
                return true
            }
            GLFW.GLFW_KEY_G -> if (noMods) {
                val snap = !CoreStorage.getInstance().isGridSnapEnabled
                CoreStorage.getInstance().setGridSnapEnabled(if (snap) Toggle.ON else Toggle.OFF)
                CoreStorage.getInstance().saveForCurrentContext()
                ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toolbar.grid_snap").append(": " + (if (snap) "ON" else "OFF")))
                clickSound()
                return true
            }
            GLFW.GLFW_KEY_TAB -> if (modifiers == 0) {
                screen.dock.togglePages()
                return true
            }
            GLFW.GLFW_KEY_J, GLFW.GLFW_KEY_N -> if (noMods) {
                if (keyCode == GLFW.GLFW_KEY_J) screen.actionHandler.addJunctionAt(mx, my) else screen.actionHandler.createNoteAt(mx, my)
                return true
            }
            GLFW.GLFW_KEY_DELETE, GLFW.GLFW_KEY_BACKSPACE -> if (!screen.selectionModel.isEmpty) {
                screen.deleteSelection()
                return true
            }
            // Recipe lookup under the cursor: R (recipes) / U (uses)
            GLFW.GLFW_KEY_R, GLFW.GLFW_KEY_U -> if (!isControl && !isAlt) {
                if (screen.dock.shows(ClientGuiDock.Tab.OVERVIEW) && screen.summaryOverlay.keyPressed(keyCode, scanCode, modifiers)) return true
                for (i in screen.nodeWidgets.indices.reversed()) { if (recipeLookup(screen.nodeWidgets[i], mx, my, keyCode)) return true }
            }
            GLFW.GLFW_KEY_SPACE -> if (!ctrlBit && search != null && !search.isVisible) {
                search.openAt(mx, my)
                return true
            }
            GLFW.GLFW_KEY_H -> if (!ctrlBit) {
                screen.hotkeyHudWidget.toggle()
                return true
            }
            // All Pages: B opens it on Totals, M or Shift+B on Parts. Once open, the pop-up handles these keys itself.
            GLFW.GLFW_KEY_B, GLFW.GLFW_KEY_M -> if (!ctrlBit) {
                screen.dialogManager.openAllPages(ClientDialogAllPages.Tab.forKey(keyCode, if (shiftBit) Toggle.ON else Toggle.OFF))
                return true
            }
            GLFW.GLFW_KEY_K -> if (noMods) {
                screen.dialogManager.openTasks()
                return true
            }
            // T cycles the time unit, Shift+T the fluid unit
            GLFW.GLFW_KEY_T -> if (!ctrlBit) {
                cycleUnit(if (shiftBit) Toggle.ON else Toggle.OFF)
                clickSound()
                screen.markSummaryDirty()
                return true
            }
            GLFW.GLFW_KEY_HOME, GLFW.GLFW_KEY_0 -> if (keyCode != GLFW.GLFW_KEY_0 || ctrlBit) {
                screen.actionHandler.fitToView()
                return true
            }
            // F flips the selected machines, or fits the view with Shift or nothing selected
            GLFW.GLFW_KEY_F -> if (!ctrlBit) {
                if (shiftBit || screen.selectionModel.isEmpty) screen.actionHandler.fitToView() else screen.flipSelectedNodes()
                return true
            }
        }
        // WASD and the arrow keys pan the canvas elsewhere; here they are only swallowed when panning applies.
        return (modifiers and (GLFW.GLFW_MOD_CONTROL or GLFW.GLFW_MOD_ALT)) == 0 && screen.activeFocusedWidget == null && search?.isVisible != true && keyCode in intArrayOf(GLFW.GLFW_KEY_W, GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_S, GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_A, GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_D, GLFW.GLFW_KEY_RIGHT)
    }

    /** Escape closes the topmost thing that is open, in this order. */
    fun closeTopmost(screen: ClientGuiScreen): Boolean {
        val canvas = screen.canvasHandler
        when {
            canvas.ctx.contextMenu.open == Toggle.ON -> canvas.ctx.contextMenu.close()
            screen.toolbarWidget.menuOpen == Toggle.ON -> screen.toolbarWidget.closeDropdown()
            canvas.isDraggingWire -> canvas.cancelWireDrag()
            CoreStorage.getInstance().pageManager.activePage.isModuleSubPage -> screen.returnToParentPage()
            ClientTutorial.active == Toggle.ON -> ClientTutorial.stopTutorial()
            else -> return false
        }
        return true
    }

    fun cycleUnit(fluid: Toggle) {
        if (fluid == Toggle.ON) {
            val next = ClientGuiFormat.activeFluidUnitMode.next()
            ClientGuiFormat.activeFluidUnitMode = next
            ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.fluid_unit_changed", text(next.translationKey)))
        } else {
            val next = ClientGuiFormat.activeTimeUnit.next()
            ClientGuiFormat.activeTimeUnit = next
            ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.time_unit_changed", next.suffix, text(next.translationKey)))
            ClientTutorial.onRateUnitToggled()
        }
        CoreStorage.getInstance().saveForCurrentContext()
    }

    fun controlKey(screen: ClientGuiScreen, keyCode: Int, shift: Toggle): Boolean {
        when (keyCode) {
            GLFW.GLFW_KEY_K, GLFW.GLFW_KEY_P -> {
                closePopups(screen)
                screen.dialogManager.openQuickPageSwitcher()
            }
            GLFW.GLFW_KEY_Z -> if (shift == Toggle.ON) screen.actionHandler.redo() else screen.actionHandler.undo()
            GLFW.GLFW_KEY_Y -> screen.actionHandler.redo()
            GLFW.GLFW_KEY_W -> if (!screen.pageTabBar.closeActiveTab()) return false
            GLFW.GLFW_KEY_X -> screen.cutSelection()
            GLFW.GLFW_KEY_C -> screen.copySelection()
            GLFW.GLFW_KEY_V -> screen.pasteSelection(screen.toCanvasX(screen.lastMouseX), screen.toCanvasY(screen.lastMouseY))
            GLFW.GLFW_KEY_D -> screen.duplicateSelection()
            GLFW.GLFW_KEY_A -> screen.selectAll()
            GLFW.GLFW_KEY_G -> if (shift == Toggle.ON) screen.toolbarWidget.actionHandler.performGroupIntoModule() else screen.actionHandler.createBoxFromSelection()
            GLFW.GLFW_KEY_S -> if (shift == Toggle.ON) screen.actionHandler.shareSelection() else return false
            GLFW.GLFW_KEY_F3 -> {
                CoreStorage.getInstance().toggleDebugInfo()
                CoreStorage.getInstance().saveForCurrentContext()
                ClientGuiWidgets.Notice.show(Component.translatable(if (CoreStorage.getInstance().isShowDebugInfo) "gui.gtcalcboard.toast.debug_enabled" else "gui.gtcalcboard.toast.debug_disabled"))
                clickSound()
            }
            else -> return false
        }
        return true
    }

    fun altKey(screen: ClientGuiScreen, keyCode: Int, shift: Toggle): Boolean {
        when (keyCode) {
            GLFW.GLFW_KEY_R -> {
                closePopups(screen)
                if (shift == Toggle.ON) screen.toolbarWidget.actionHandler.performBalance(CoreSolverBalance.Mode.FRACTIONAL) else screen.toolbarWidget.actionHandler.performDefaultBalance()
            }
            GLFW.GLFW_KEY_P -> {
                closePopups(screen)
                screen.openPageSettingsDialog()
            }
            else -> return false
        }
        return true
    }

    fun closePopups(screen: ClientGuiScreen) {
        screen.toolbarWidget.closeDropdown()
        if (screen.canvasHandler.ctx.contextMenu.open == Toggle.ON) { screen.canvasHandler.ctx.contextMenu.close() }
    }

    fun recipeLookup(widget: ClientGuiCard, canvasX: Double, canvasY: Double, keyCode: Int): Boolean {
        if (!widget.isPointInside(canvasX, canvasY)) return false
        val hovered = widget.getHoveredIngredient(canvasX, canvasY) ?: return false
        val adapter = Viewer.getActiveAdapter()
        if (!(if (keyCode == GLFW.GLFW_KEY_R) adapter.displayRecipes(hovered) else adapter.displayUses(hovered))) return false
        ClientTutorial.onRecipeLookup()
        return true
    }
}
