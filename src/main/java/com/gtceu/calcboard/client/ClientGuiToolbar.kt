package com.gtceu.calcboard.client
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
import com.mojang.blaze3d.systems.RenderSystem
import java.util.EnumMap
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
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
