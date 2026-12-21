package com.gregsheet.client
import com.gregsheet.GregsheetMod
import com.gregsheet.client.ClientGui.Safety.clickSound
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.compat.CompatPipes
import com.gregsheet.core.*
import com.gregsheet.core.CoreModelRecipe.Stack.Type
import com.gregsheet.viewer.Viewer
import com.mojang.blaze3d.platform.InputConstants
import com.mojang.blaze3d.systems.RenderSystem
import java.util.EnumMap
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
    class MenuItem(val label: String?, val shortcut: String?, val tooltipKey: String?, val action: () -> Unit, val keepOpen: Toggle,
        val selected: Toggle = Toggle.OFF, val icon: ItemStack = ItemStack.EMPTY, val tier: Voltage? = null) {
        fun height() = if (label == null) 5 else ROW_H
    }

    /** The dropdowns on the bar. */
    enum class Menu { RATE, PIPES, MORE }

    val buttons = ArrayList<Button>()
    /** Where the lines between the groups stand. */
    val lines = ArrayList<Int>()
    val menuItems = ArrayList<MenuItem>()
    var menuOpen = Toggle.OFF
    var openMenu = Menu.MORE
    /** In the Pipes menu: the GT material list for fluid or item pipes, or null for the main rows. */
    var pipePick: Type? = null
    /** Each dropdown button's x and width, by Menu. */
    val menuBtnX = IntArray(3)
    val menuBtnW = IntArray(3)
    var menuX = 0
    var menuW = 0
    var menuH = 0
    var menuScroll = 0
    var tbX = 0
    var tbY = 0
    var tbH = 18

    fun closeDropdown() { menuOpen = Toggle.OFF }

    fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        graphics.layer(300.0f) {
            RenderSystem.disableDepthTest()
            tbX = screen.dynamicLeftMargin
            tbY = screen.toolbarY
            layoutBar()
            for (x in lines) graphics.fill(x, tbY + 4, x + 1, tbY + tbH - 4, Theme.CARD_LINE)
            for (b in buttons) drawButton(graphics, b, mouseX, mouseY)
            if (menuOpen == Toggle.ON) renderMenu(graphics, mouseX, mouseY)
        }
    }

    /**
     * The page's buttons on the left and the board's on the right. When they would meet, Tasks and Notes go first (they are in More), then Undo and Redo, the
     * long names of Pipes and 1 per Second, and Settings, which More then has.
     */
    fun layoutBar() {
        for (hide in 0..4) {
            buttons.clear()
            lines.clear()
            if (addPageButtons(hide) <= addBoardButtons(hide)) break
        }
    }

    /** Gives where the next button would start. */
    fun addPageButtons(hide: Int): Int {
        var x = add(tbX, tr("arrange"), "gui.gregsheet.tooltip.btn_arrange", Theme.TEXT, screen.actionHandler::arrangeBoard)
        x = add(x, tr("auto_ratio"), "gui.gregsheet.tooltip.btn_auto_ratio", Theme.TEXT, actionHandler::performDefaultBalance)
        x = lineAfter(addPerSecond(x, hide))
        x = addMenu(x, Menu.RATE, ClientGuiFormat.activeTimeUnit.suffix + " ▼", "gui.gregsheet.tooltip.btn_time_unit")
        val pipes = CoreStorage.settings.pipeMod
        x = addMenu(x, Menu.PIPES, when { pipes == PipeMod.OFF -> tr("settings.pipes") + " "; hide > 2 -> ""; else -> pipes.displayName + " " } + "▼",
            "gui.gregsheet.tooltip.btn_pipes",
            if (pipes == PipeMod.OFF) ItemStack.EMPTY else pipeIcon(pipes))
        if (hide > 0) return x
        x = add(lineAfter(x), tr("toolbar.tasks"), "gui.gregsheet.tooltip.btn_tasks", Theme.TEXT, { screen.dialogManager.openTasks() })
        return add(x, tr("toolbar.notes"), "gui.gregsheet.tooltip.btn_notes", Theme.TEXT, { screen.dialogManager.openNotes() })
    }

    /** From the right edge inwards. Gives where the first button starts. */
    fun addBoardButtons(hide: Int): Int {
        var x = before(screen.width - tbX + GAP, "✕")
        add(x, "✕", "gui.gregsheet.tooltip.btn_close", Theme.MUTED, { screen.onClose() })
        val more = tr("toolbar.more") + " ▼"
        x = before(lineBefore(x), more)
        addMenu(x, Menu.MORE, more, "gui.gregsheet.toolbar.more_tooltip")
        if (hide > 3) return x
        x = before(x, tr("toolbar.settings"))
        add(x, tr("toolbar.settings"), "gui.gregsheet.tooltip.btn_settings", Theme.TEXT, { screen.dialogManager.openSettingsDialog() })
        if (hide > 1) return x
        x = before(lineBefore(x), "↷")
        add(x, "↷", "gui.gregsheet.tooltip.btn_redo", Theme.MUTED, { screen.actionHandler.redo() })
        x = before(x, "↶")
        add(x, "↶", "gui.gregsheet.tooltip.btn_undo", Theme.MUTED, { screen.actionHandler.undo() })
        return x
    }

    /** Where a button with this label starts when the one at x comes right after it. */
    fun before(x: Int, label: String) = x - GAP - buttonW(label)

    /** A line between two groups. Gives where the next group starts. */
    fun lineAfter(x: Int): Int {
        lines.add(x + 1)
        return x + 6
    }

    /** The same going left: the group before the line ends as if a button started where this gives. */
    fun lineBefore(x: Int): Int {
        lines.add(x - 5)
        return x - 6
    }

    /** While a module is open. Apart from [addPageButtons], whose function references a live push can only swap while they keep their order. */
    fun addPerSecond(x: Int, hide: Int): Int {
        val page = CoreStorage.pageManager.activePage
        if (!page.isModuleSubPage) return x
        return add(x, tr(if (hide > 2) "subpage.per_second_short" else "subpage.per_second"), "gui.gregsheet.subpage.per_second_tip",
            if (page.perSecond == Toggle.ON) Theme.SELECTED else Theme.TEXT, { screen.actionHandler.togglePerSecond(page) })
    }

    /** Settings in More, while its button has no room. */
    fun addSettingsRow() {
        menuItems.add(MenuItem(tr("toolbar.settings"), null, "gui.gregsheet.tooltip.btn_settings", { screen.dialogManager.openSettingsDialog() }, Toggle.OFF))
    }

    fun addMenu(x: Int, menu: Menu, label: String, tooltipKey: String, icon: ItemStack = ItemStack.EMPTY): Int {
        menuBtnX[menu.ordinal] = x
        val end = add(x, label, tooltipKey, if (menuOpen == Toggle.ON && openMenu == menu) Theme.SELECTED else Theme.TEXT, { toggleMenu(menu) }, icon)
        menuBtnW[menu.ordinal] = end - GAP - x
        return end
    }

    fun add(x: Int, label: String, tooltipKey: String, color: Int, action: () -> Unit, icon: ItemStack = ItemStack.EMPTY): Int {
        val w = buttonW(label) + (if (icon.isEmpty) 0 else ICON_W)
        buttons.add(Button(label, tooltipKey, color, action, x, w, icon))
        return x + w + GAP
    }

    fun buttonW(label: String) = Math.max(18, font.width(label) + 10)

    fun drawButton(graphics: GuiGraphics, b: Button, mouseX: Int, mouseY: Int) {
        val hovered = isHovered(mouseX.toDouble(), mouseY.toDouble(), b.x, b.w) || (menuOpen == Toggle.ON && b.x == anchorX())
        val close = "✕" == b.label
        graphics.fill(b.x, tbY + 1, b.x + b.w, tbY + tbH - 1, when { !hovered -> Theme.PANEL; close -> 0xFF4A2224.toInt(); else -> 0xFF29292D.toInt() })
        graphics.renderOutline(b.x, tbY + 1, b.w, tbH - 2, when { !hovered -> Theme.LINE; close -> Theme.PROBLEM; else -> Theme.HOVER_LINE })
        val iconW = if (b.icon.isEmpty) 0 else ICON_W
        if (iconW > 0) drawIcon(graphics, b.icon, b.x + 4, tbY + 3, 0.75f)
        val color = if (hovered) Theme.TEXT else b.color
        // The font's arrows are half as big as its letters.
        if (b.label == "↶" || b.label == "↷") {
            graphics.at(b.x + b.w / 2f, tbY + tbH / 2f, 2f) { graphics.drawString(font, b.label, -font.width(b.label) / 2, -4, color, false) }
        }
        else { graphics.drawCenteredString(font, b.label, b.x + iconW + (b.w - iconW) / 2, tbY + 5, color) }
    }

    fun setTimeUnit(unit: RateUnit) {
        ClientGuiFormat.activeTimeUnit = unit
        CoreStorage.settings.timeUnit = unit
        CoreStorage.saveForCurrentContext()
        screen.markSummaryDirty()
        hintIfTiny(unit)
    }

    fun hintIfTiny(unit: RateUnit) {
        val summary = screen.cachedSummary
        if (summary == null || unit == RateUnit.PER_RECIPE || CoreStorage.settings.slowRatesAsTime == Toggle.ON) return
        val rates = ArrayList(summary.rawInputs.values)
        rates.addAll(summary.netOutputs.values)
        if (rates.isEmpty() || !mostlyTiny(rates, unit)) return
        val bigger = RateUnit.entries.firstOrNull { it != RateUnit.PER_RECIPE && it.factor > unit.factor && !mostlyTiny(rates, it) } ?: return
        ClientGuiWidgets.Notice.show(label("toast.small_numbers", unit.suffix, bigger.suffix))
    }

    /** Opens a dropdown, or closes it when it is already open. */
    fun toggleMenu(menu: Menu) {
        menuOpen = toggle(!(menuOpen == Toggle.ON && openMenu == menu))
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
                for (unit in RateUnit.entries) {
                    menuItems.add(MenuItem(text(unit.translationKey), unit.suffix, null, { setTimeUnit(unit) }, Toggle.OFF, toggle(unit == active)))
                }
                menuItems.add(divider())
                val slow = CoreStorage.settings.slowRatesAsTime
                menuItems.add(MenuItem(tr("settings.slow_rates"), if (slow == Toggle.ON) "ON" else "OFF", "gui.gregsheet.tooltip.slow_rates", {
                    CoreStorage.settings.slowRatesAsTime = slow.other()
                    CoreStorage.saveForCurrentContext()
                    screen.markSummaryDirty()
                }, Toggle.ON, slow))
            }
            Menu.PIPES -> pipePick.let { if (it != null) buildPipeMaterials(it) else buildPipesMenu() }
            Menu.MORE -> buildMoreMenu()
        }
        menuW = if (openMenu == Menu.MORE) 160 else 0
        for (row in menuItems) {
            if (row.label != null) {
                menuW = Math.max(menuW,
                    font.width(row.label) + (if (row.icon.isEmpty) 0 else ICON_W) + (if (row.shortcut != null) font.width(row.shortcut) + 16 else 0) + (if (row.tier != null) ClientGui.TierLabel.WIDTH + 8 else 0) + 20)
            }
        }
        val contentH = contentHeight()
        menuH = Math.min(contentH, Math.max(60, screen.height - menuTop() - 4))
        menuX = clamp(anchorX(), tbX, screen.width - menuW - 8)
        menuScroll = clamp(contentH - menuH, 0, menuScroll)
    }

    fun buildPipesMenu() {
        for (mod in PipeMod.entries) {
            menuItems.add(MenuItem(mod.displayName, null, "gui.gregsheet.tooltip.pipes_" + lower(mod.name), {
                CoreStorage.settings.pipeMod = mod
                CoreStorage.saveForCurrentContext()
            }, toggle(mod == PipeMod.GT), toggle(mod == CoreStorage.settings.pipeMod), pipeIcon(mod)))
        }
        if (CoreStorage.settings.pipeMod != PipeMod.GT) return
        menuItems.add(divider())
        for (type in Type.entries) {
            val picked = CompatPipes.materials(type).firstOrNull { it.id == CoreStorage.getGtPipe(type) }
            val label = tr(if (type == Type.FLUID) "pipes.gt_fluid" else "pipes.gt_item", picked?.name ?: tr("pipes.auto"))
            menuItems.add(MenuItem(label, "▸", "gui.gregsheet.tooltip.pipes_pick_material", { pipePick = type }, Toggle.ON, Toggle.OFF,
                picked?.let { CompatPipes.icon(it, type) } ?: ItemStack.EMPTY))
        }
    }

    /** The GT materials for the fluid or item pipe, weakest first, after Back and Auto. */
    fun buildPipeMaterials(type: Type) {
        val picked = CoreStorage.getGtPipe(type)
        menuItems.add(MenuItem(tr("pipes.back"), null, null, { pipePick = null }, Toggle.ON))
        menuItems.add(MenuItem(tr("pipes.gt_auto"), null, "gui.gregsheet.tooltip.pipes_gt_auto", { pickPipe(type, "") }, Toggle.ON, toggle(picked.isEmpty())))
        for (m in CompatPipes.materials(type)) {
            menuItems.add(MenuItem(m.name, CompatPipes.normalRate(m, type), "gui.gregsheet.tooltip.pipes_material", { pickPipe(type, m.id) }, Toggle.ON,
                toggle(m.id == picked), CompatPipes.icon(m, type), Viewer.activeAdapter.earliestTier(CompatPipes.pipeId(m, type))))
        }
    }

    fun pickPipe(type: Type, material: String) {
        CoreStorage.setGtPipe(type, material)
        CoreStorage.saveForCurrentContext()
        pipePick = null
    }

    fun buildMoreMenu() {
        menuItems.add(MenuItem(tr("auto_connect"), "Shift+C", "gui.gregsheet.tooltip.btn_auto_connect", actionHandler::performAutoConnect, Toggle.OFF))
        menuItems.add(MenuItem(tr("auto_ratio_fractional"), "Shift+Alt+R", "gui.gregsheet.tooltip.btn_auto_ratio_exact",
            { actionHandler.performBalance(CoreSolverBalance.Mode.FRACTIONAL) }, Toggle.OFF))
        menuItems.add(MenuItem(tr("max_flow"), null, "gui.gregsheet.tooltip.btn_max_flow", actionHandler::performMaxThroughputOptimization, Toggle.OFF))
        menuItems.add(divider())
        addOreRoutes()
        menuItems.add(MenuItem(tr("fit_view"), "Home", "gui.gregsheet.tooltip.btn_fit_view", screen.actionHandler::fitToView, Toggle.OFF))
        val fluidMode = ClientGuiFormat.activeFluidUnitMode
        menuItems.add(MenuItem(tr("toolbar.fluid_unit") + ": " + fluidMode.label, "Shift+T", "gui.gregsheet.tooltip.btn_fluid_unit", {
            val next = fluidMode.next()
            ClientGuiFormat.activeFluidUnitMode = next
            CoreStorage.settings.fluidUnitMode = next
            CoreStorage.saveForCurrentContext()
            screen.markSummaryDirty()
        }, Toggle.ON))
        menuItems.add(MenuItem(tr("toolbar.grid_snap") + ": " + (if (CoreStorage.isGridSnapEnabled) "ON" else "OFF"), "G", "gui.gregsheet.tooltip.btn_grid_snap", {
            CoreStorage.settings.gridSnapEnabled = CoreStorage.settings.gridSnapEnabled.other()
            CoreStorage.saveForCurrentContext()
        }, Toggle.ON))
        menuItems.add(divider())
        menuItems.add(MenuItem(tr("png.copy"), null, "gui.gregsheet.tooltip.btn_png", screen::copyFlowAsPng, Toggle.OFF))
        menuItems.add(MenuItem(tr("web.open"), null, "gui.gregsheet.web.open.tooltip", screen::openWebDashboard, Toggle.OFF))
        if (ModCompat.isAe2Loaded()) {
            val activePage = CoreStorage.pageManager.activePage
            menuItems.add(MenuItem(tr("ae2.btn_bind"), null, "gui.gregsheet.tooltip.btn_ae2_bind",
                { screen.dialogManager.patternBindingDialog?.open(activePage) }, Toggle.OFF))
        }
        menuItems.add(divider())
        menuItems.add(MenuItem(tr("toolbar.tasks"), "K", "gui.gregsheet.tooltip.btn_tasks", screen.dialogManager::openTasks, Toggle.OFF))
        menuItems.add(MenuItem(tr("toolbar.notes"), "N", "gui.gregsheet.tooltip.btn_notes", { screen.dialogManager.openNotes() }, Toggle.OFF))
        menuItems.add(MenuItem(tr("backups.title"), null, "gui.gregsheet.tooltip.btn_backups", screen.dialogManager::openBackups, Toggle.OFF))
        if (ModCompat.isBoMSupported()) {
            menuItems.add(MenuItem(tr("toolbar.parts_list"), "M", "gui.gregsheet.tooltip.btn_parts_list",
                { screen.dialogManager.openAllPages(ClientDialogAllPages.Tab.PARTS) }, Toggle.OFF))
        }
        menuItems.add(MenuItem(tr("toolbar.totals"), "B", "gui.gregsheet.tooltip.btn_totals",
            { screen.dialogManager.openAllPages(ClientDialogAllPages.Tab.TOTALS) }, Toggle.OFF))
        menuItems.add(divider())
        menuItems.add(MenuItem(tr("guide.modal_title"), null, "gui.gregsheet.tooltip.btn_guide", { screen.dialogManager.openNotes("manual") }, Toggle.OFF))
        menuItems.add(MenuItem(tr("tutorial_btn"), null, "gui.gregsheet.tooltip.btn_tutorial", screen.dialogManager::openTutorialLauncher, Toggle.OFF))
        menuItems.add(MenuItem(tr("toolbar.hotkeys"), "H", "gui.gregsheet.tooltip.btn_hotkeys", screen.hotkeyHudWidget::toggle, Toggle.OFF))
        if (buttons.none { it.label == tr("toolbar.settings") }) { addSettingsRow() }
    }

    /** Apart from [buildMoreMenu] for the same reason as [addPerSecond]. */
    fun addOreRoutes() {
        menuItems.add(MenuItem(tr("ore_routes.menu"), null, "gui.gregsheet.tooltip.btn_ore_routes", { screen.dialogManager.openOreRoutes() }, Toggle.OFF))
        menuItems.add(MenuItem(tr("power_options.menu"), null, "gui.gregsheet.tooltip.btn_power_options", { screen.dialogManager.openPowerOptions() }, Toggle.OFF))
        menuItems.add(MenuItem(tr("fluid_veins.menu"), null, "gui.gregsheet.tooltip.btn_fluid_veins", { screen.dialogManager.openFluidVeins() }, Toggle.OFF))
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

    fun renderMenu(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        val top = menuTop()
        graphics.layer(420.0f) {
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
                    graphics.drawString(font, row.label, menuX + 6 + (if (row.icon.isEmpty) 0 else ICON_W), y + 3, if (row.selected == Toggle.ON) Theme.SELECTED
                        else if (i == hoveredRow) Theme.TEXT else Theme.MUTED, false)
                    if (row.shortcut != null) {
                        graphics.drawString(font, row.shortcut, menuX + menuW - font.width(row.shortcut) - 6, y + 3, Theme.FAINT, false)
                    }
                    if (row.tier != null) {
                        ClientGui.TierLabel.draw(graphics, row.tier,
                            menuX + menuW - (if (row.shortcut != null) font.width(row.shortcut) + 12 else 6) - ClientGui.TierLabel.WIDTH, y + 2)
                    }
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
        }
    }

    fun renderTooltips(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        if (menuOpen == Toggle.ON) {
            val row = rowAt(mouseX.toDouble(), mouseY.toDouble())
            val tip = text((if (row < 0) null else menuItems[row].tooltipKey) ?: return)
            // Beside the menu rather than at the cursor, so it does not cover the other rows: on its left when the right has no room.
            val w = tip.lines().maxOf { font.width(it) } + 10
            ClientRenderTooltips.Board.renderTooltip(graphics, Component.literal(tip), if (menuX + menuW + 4 + w <= screen.width) menuX + menuW - 6
                else Math.max(-6, menuX - 14 - w), mouseY + 8, screen.width, screen.height)
            return
        }
        val b = buttons.firstOrNull { isHovered(mouseX.toDouble(), mouseY.toDouble(), it.x, it.w) } ?: return
        // Under the bar, so it covers no other button.
        ClientRenderTooltips.Board.renderTooltip(graphics, Component.translatable(b.tooltipKey), b.x - 10, screen.headerBottomY + 16, screen.width, screen.height)
    }

    fun isHovered(mouseX: Double, mouseY: Double, x: Int, width: Int) = mouseX >= x && mouseX <= x + width && mouseY >= tbY + 1 && mouseY <= tbY + tbH - 1

    fun mouseClicked(mouse: Mouse): Boolean {
        if (mouse.button != 0) return false
        if (menuOpen == Toggle.ON) {
            val row = rowAt(mouse.x, mouse.y)
            if (row >= 0) {
                clickSound()
                if (menuItems[row].keepOpen == Toggle.OFF) menuOpen = Toggle.OFF
                menuItems[row].action()
                if (menuOpen == Toggle.ON) buildMenu()
                return true
            }
            if (overMenu(mouse.x, mouse.y)) return true
            if (!isHovered(mouse.x, mouse.y, anchorX(), menuBtnW[openMenu.ordinal])) menuOpen = Toggle.OFF
        }
        val b = buttons.firstOrNull { isHovered(mouse.x, mouse.y, it.x, it.w) } ?: return false
        clickSound()
        b.action()
        return true
    }

    fun mouseScrolled(mouse: Mouse): Boolean {
        if (menuOpen == Toggle.OFF || !overMenu(mouse.x, mouse.y)) return false
        menuScroll = clamp(menuScroll - Math.signum(mouse.scroll).toInt() * ROW_H * 2, 0, contentHeight() - menuH)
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
    fun keyPressed(screen: ClientGuiScreen, key: Key): Boolean {
        if (screen.dialogManager.handleKeyPressed(key) || screen.dialogManager.isAnyModalOpen) return true
        val tabs = screen.pageTabBar
        if (tabs.isEditing) return tabs.keyPressed(key)
        if (screen.dock.keyPressed(key) || tabs.keyPressed(key)) return true
        if (Viewer.isAnySearchFocused()) return false
        if (ClientTutorial.active == Toggle.ON && ClientTutorial.stepActionCompleted == Toggle.ON
            && (key.code == GLFW.GLFW_KEY_SPACE || key.isEnter)) {
            ClientTutorial.nextStep()
            return true
        }
        return boardKeyPressed(screen, key)
    }

    fun charTyped(screen: ClientGuiScreen, char: Char): Boolean {
        if (screen.dialogManager.handleCharTyped(char) || screen.dialogManager.isAnyModalOpen) return true
        val tabs = screen.pageTabBar
        if (tabs.isEditing) return tabs.charTyped(char)
        if (screen.dock.charTyped(char) || tabs.charTyped(char)) return true
        return !Viewer.isAnySearchFocused() && screen.nodeWidgets.any { it.charTyped(char) }
    }

    /** The board shortcuts, once no pop-up, tab or dock took the key. */
    fun boardKeyPressed(screen: ClientGuiScreen, key: Key): Boolean {
        if (key.isEscape && closeTopmost(screen)) return true
        val editing = screen.nodeWidgets.firstOrNull { it.isAnyEditorActive }
        if (editing != null) {
            editing.keyPressed(key)
            return true
        }
        if (GregsheetMod.Keys.OPEN_BOARD.isActiveAndMatches(InputConstants.getKey(key.code, key.scan)) && screen.activeFocusedWidget == null) {
            screen.onClose()
            return true
        }
        val isControl = key.ctrl || Screen.hasControlDown()
        val isAlt = key.alt || Screen.hasAltDown()
        val isShift = key.shift || Screen.hasShiftDown()
        val noMods = !isControl && !isAlt && !isShift
        // The checks further down read only the event's own modifier bits, not the live key state.
        if (isControl && controlKey(screen, key.code, toggle(isShift))) return true
        if (isAlt && !isControl && altKey(screen, key.code, toggle(isShift))) return true
        val mx = screen.toCanvasX(screen.lastMouseX)
        val my = screen.toCanvasY(screen.lastMouseY)
        val search = screen.dialogManager.searchDialog
        when (key.code) {
            GLFW.GLFW_KEY_C -> if (isShift && !isControl && !isAlt) {
                closePopups(screen)
                if (screen.selectionModel.selectedNodeIds.size >= 2) screen.performAutoConnectForSelection()
                else screen.toolbarWidget.actionHandler.performAutoConnect()
                return true
            }
            GLFW.GLFW_KEY_G -> if (noMods) {
                val snap = !CoreStorage.isGridSnapEnabled
                CoreStorage.settings.gridSnapEnabled = toggle(snap)
                CoreStorage.saveForCurrentContext()
                ClientGuiWidgets.Notice.show(label("toolbar.grid_snap").append(": " + (if (snap) "ON" else "OFF")))
                clickSound()
                return true
            }
            GLFW.GLFW_KEY_TAB -> if (key.modifiers == 0) {
                screen.dock.togglePages()
                return true
            }
            GLFW.GLFW_KEY_J -> if (noMods) {
                screen.actionHandler.addJunctionAt(mx, my)
                return true
            }
            GLFW.GLFW_KEY_DELETE, GLFW.GLFW_KEY_BACKSPACE -> if (!screen.selectionModel.isEmpty) {
                screen.deleteSelection()
                return true
            }
            // Recipe lookup under the cursor: R (recipes) / U (uses)
            GLFW.GLFW_KEY_R, GLFW.GLFW_KEY_U -> if (!isControl && !isAlt) {
                if (screen.dock.shows(ClientGuiDock.Tab.OVERVIEW) && screen.summaryOverlay.keyPressed(key)) return true
                for (i in screen.nodeWidgets.indices.reversed()) { if (recipeLookup(screen.nodeWidgets[i], mx, my, key.code)) return true }
            }
            GLFW.GLFW_KEY_SPACE -> if (!key.ctrl && search != null && !search.isVisible) {
                search.openAt(mx, my)
                return true
            }
            GLFW.GLFW_KEY_H -> if (!key.ctrl) {
                screen.hotkeyHudWidget.toggle()
                return true
            }
            // All Pages: B opens it on Totals, M or Shift+B on Parts. Once open, the pop-up handles these keys itself.
            GLFW.GLFW_KEY_B, GLFW.GLFW_KEY_M -> if (!key.ctrl) {
                screen.dialogManager.openAllPages(ClientDialogAllPages.Tab.forKey(key.code, toggle(key.shift)))
                return true
            }
            GLFW.GLFW_KEY_K -> if (noMods) {
                screen.dialogManager.openTasks()
                return true
            }
            GLFW.GLFW_KEY_N -> if (noMods) {
                screen.dialogManager.openNotes()
                return true
            }
            // T cycles the time unit, Shift+T the fluid unit
            GLFW.GLFW_KEY_T -> if (!key.ctrl) {
                cycleUnit(toggle(key.shift))
                clickSound()
                screen.markSummaryDirty()
                return true
            }
            GLFW.GLFW_KEY_HOME, GLFW.GLFW_KEY_0 -> if (key.code != GLFW.GLFW_KEY_0 || key.ctrl) {
                screen.actionHandler.fitToView()
                return true
            }
            // F flips the selected machines, or fits the view with Shift or nothing selected
            GLFW.GLFW_KEY_F -> if (!key.ctrl) {
                if (key.shift || screen.selectionModel.isEmpty) screen.actionHandler.fitToView() else screen.flipSelectedNodes()
                return true
            }
        }
        // WASD and the arrow keys pan the canvas elsewhere; here they are only swallowed when panning applies.
        return !key.ctrl && !key.alt && screen.activeFocusedWidget == null && search?.isVisible != true
            && key.code in intArrayOf(GLFW.GLFW_KEY_W, GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_S, GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_A, GLFW.GLFW_KEY_LEFT,
                GLFW.GLFW_KEY_D, GLFW.GLFW_KEY_RIGHT)
    }

    /** Escape closes the topmost thing that is open, in this order. */
    fun closeTopmost(screen: ClientGuiScreen): Boolean {
        val canvas = screen.canvasHandler
        when {
            canvas.ctx.contextMenu.open == Toggle.ON -> canvas.ctx.contextMenu.close()
            screen.toolbarWidget.menuOpen == Toggle.ON -> screen.toolbarWidget.closeDropdown()
            canvas.isDraggingWire -> canvas.cancelWireDrag()
            CoreStorage.pageManager.activePage.isModuleSubPage -> screen.returnToParentPage()
            ClientTutorial.active == Toggle.ON -> ClientTutorial.stopTutorial()
            else -> return false
        }
        return true
    }

    fun cycleUnit(fluid: Toggle) {
        if (fluid == Toggle.ON) {
            val next = ClientGuiFormat.activeFluidUnitMode.next()
            ClientGuiFormat.activeFluidUnitMode = next
            ClientGuiWidgets.Notice.show(label("toast.fluid_unit_changed", text(next.translationKey)))
        } else {
            val next = ClientGuiFormat.activeTimeUnit.next()
            ClientGuiFormat.activeTimeUnit = next
            ClientGuiWidgets.Notice.show(label("toast.time_unit_changed", next.suffix, text(next.translationKey)))
            ClientTutorial.onRateUnitToggled()
        }
        CoreStorage.saveForCurrentContext()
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
            GLFW.GLFW_KEY_G -> if (shift == Toggle.ON) screen.toolbarWidget.actionHandler.performGroupIntoModule() else return false
            GLFW.GLFW_KEY_S -> if (shift == Toggle.ON) screen.actionHandler.shareSelection() else return false
            GLFW.GLFW_KEY_F3 -> {
                CoreStorage.toggleDebugInfo()
                CoreStorage.saveForCurrentContext()
                ClientGuiWidgets.Notice.show(label(if (CoreStorage.isShowDebugInfo) "toast.debug_enabled" else "toast.debug_disabled"))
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
                if (shift == Toggle.ON) screen.toolbarWidget.actionHandler.performBalance(CoreSolverBalance.Mode.FRACTIONAL)
                else screen.toolbarWidget.actionHandler.performDefaultBalance()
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
        val adapter = Viewer.activeAdapter
        if (!(if (keyCode == GLFW.GLFW_KEY_R) adapter.displayRecipes(hovered) else adapter.displayUses(hovered))) return false
        ClientTutorial.onRecipeLookup()
        return true
    }
}
