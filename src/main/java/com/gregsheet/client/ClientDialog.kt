package com.gregsheet.client
import com.gregsheet.client.ClientGui.Safety.clickSound
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.core.*
import java.util.ArrayDeque
import java.util.function.BiConsumer
import java.util.function.Consumer
import java.util.function.IntUnaryOperator
import net.minecraft.client.gui.*
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.components.events.GuiEventListener
import net.minecraft.network.chat.Component
import org.lwjgl.glfw.GLFW
/** Manages modal dialogs, their lifecycles, rendering order, and input event routing for ClientGuiScreen. */
class ClientDialog(val screen: ClientGuiScreen) {
    /** Open modals, top first. */
    val active = ArrayDeque<Modal>()
    val allModals = ArrayList<Modal>()
    val welcomeDialog = ClientTutorialUi.Welcome()
    val tutorialLauncherDialog = ClientTutorialUi.Launcher()
    var quickPageSwitcherDialog: ClientDialogPages.QuickSwitcher? = null
    var templateCloneDialog: ClientDialogEdit.TemplateClone? = null
    var searchDialog: ClientSearchDialog? = null
    var machineConfigDialog: ClientDialogMachine? = null
    var notesDialog: ClientNotebook? = null
    var confirmDialog: Confirm? = null
    var tutorialExitDialog: ClientTutorialUi.ExitConfirm? = null
    var allPagesDialog: ClientDialogAllPages? = null
    var backupsDialog: ClientDialogTools.Backups? = null
    var tasksDialog: ClientDialogTasks? = null
    var settingsDialog: ClientDialogTools.Settings? = null
    var autoConnectDialog: ClientDialogTools.AutoConnect? = null
    var patternBindingDialog: ClientDialogPages.PatternBinding? = null
    var junctionSupplyDialog: ClientDialogJunction? = null
    var crossPageSourceSearchDialog: ClientDialogPages.SourceSearch? = null
    var targetOutputRateDialog: ClientDialogEdit.TargetRate? = null
    var insideCountDialog: ClientDialogEdit.InsideCount? = null
    var pageSettingsDialog: ClientDialogPages.Settings? = null
    var swapOreDialog: ClientDialogEdit.SwapOre? = null
    var oreRoutesDialog: ClientDialogOres? = null
    var powerDialog: ClientDialogPower? = null
    var veinsDialog: ClientDialogVeins? = null
    var templatesDialog: ClientDialogTemplates? = null
    var moduleNoteDialog: ClientDialogModuleNote? = null
    var recipeTable: ClientSearchTable? = null

    fun init() {
        quickPageSwitcherDialog = quickPageSwitcherDialog ?: ClientDialogPages.QuickSwitcher(screen)
        templateCloneDialog = templateCloneDialog ?: ClientDialogEdit.TemplateClone(screen)
        searchDialog = searchDialog ?: ClientSearchDialog(screen)
        machineConfigDialog = machineConfigDialog ?: ClientDialogMachine(screen)
        notesDialog = notesDialog ?: ClientNotebook(screen)
        confirmDialog = confirmDialog ?: Confirm(screen)
        tutorialExitDialog = tutorialExitDialog ?: ClientTutorialUi.ExitConfirm(screen)
        allPagesDialog = allPagesDialog ?: ClientDialogAllPages(screen)
        backupsDialog = backupsDialog ?: ClientDialogTools.Backups(screen)
        tasksDialog = tasksDialog ?: ClientDialogTasks(screen)
        settingsDialog = settingsDialog ?: ClientDialogTools.Settings(screen)
        autoConnectDialog = autoConnectDialog ?: ClientDialogTools.AutoConnect(screen)
        patternBindingDialog = patternBindingDialog ?: ClientDialogPages.PatternBinding(screen)
        junctionSupplyDialog = junctionSupplyDialog ?: ClientDialogJunction(screen)
        crossPageSourceSearchDialog = crossPageSourceSearchDialog ?: ClientDialogPages.SourceSearch(screen)
        targetOutputRateDialog = targetOutputRateDialog ?: ClientDialogEdit.TargetRate(screen)
        insideCountDialog = insideCountDialog ?: ClientDialogEdit.InsideCount(screen)
        pageSettingsDialog = pageSettingsDialog ?: ClientDialogPages.Settings(screen)
        swapOreDialog = swapOreDialog ?: ClientDialogEdit.SwapOre(screen)
        welcomeDialog.screen = screen
        tutorialLauncherDialog.screen = screen
        allModals.clear()
        for (modal in listOf(quickPageSwitcherDialog, templateCloneDialog, welcomeDialog, tutorialLauncherDialog, settingsDialog, allPagesDialog, notesDialog,
            searchDialog, machineConfigDialog, tutorialExitDialog, backupsDialog, tasksDialog, autoConnectDialog, patternBindingDialog, junctionSupplyDialog,
            crossPageSourceSearchDialog, targetOutputRateDialog, insideCountDialog, pageSettingsDialog, swapOreDialog, confirmDialog)) { trackModal(modal) }
    }

    fun trackModal(modal: Modal?) { if (modal != null && modal !in allModals) allModals.add(modal) }

    /** Opens a dialog created in init(); does nothing if init() has not run yet. */
    fun <T : Modal> show(modal: T?, opener: (T) -> Unit) {
        if (modal == null) return
        opener(modal)
        push(modal)
    }

    /** Opens a dialog, creating it first if needed, and returns it so the caller can keep it. */
    fun <T : Modal> show(modal: T?, factory: () -> T, opener: (T) -> Unit): T {
        val shown = modal ?: factory().also { trackModal(it) }
        opener(shown)
        push(shown)
        return shown
    }

    fun push(modal: Modal) {
        active.remove(modal)
        active.push(modal)
    }

    fun prune() { active.removeIf { !it.isVisible } }

    /** Adds dialogs that opened themselves, and returns the top one. */
    fun syncActiveModals(): Modal? {
        prune()
        for (modal in allModals) { if (modal.isVisible && modal !in active) push(modal) }
        return active.peekFirst()
    }

    fun markDirty() { allPagesDialog?.markDirty() }
    val isAnyModalOpen get() = syncActiveModals() != null
    val activeFocusedWidget: GuiEventListener? get() = syncActiveModals()?.focusedWidget

    fun renderModals(graphics: GuiGraphics, width: Int, height: Int, mouseX: Int, mouseY: Int, partialTicks: Float) {
        syncActiveModals()
        if (active.isEmpty()) return
        if (active.any { it.requiresBackdropDim() }) { graphics.layer(500.0f) { graphics.fill(0, 0, width, height, Theme.SHADE) } }
        val context = ModalContext(graphics, width, height, mouseX, mouseY, partialTicks)
        // Only the top one sees the mouse, so nothing under it lights up or shows a tooltip.
        val covered = ModalContext(graphics, width, height, OFF_SCREEN, OFF_SCREEN, partialTicks)
        // Each open pop-up sits a layer above the one under it, so items in a lower one never show through.
        graphics.pose().pushPose()
        for (modal in active.descendingIterator()) {
            if (modal.isVisible) modal.renderModal(if (modal === active.peekFirst()) context else covered)
            graphics.pose().translate(0f, 0f, 400.0f)
        }
        graphics.pose().popPose()
    }

    fun handleMouseClicked(mouse: Mouse): Boolean {
        val top = syncActiveModals() ?: return false
        if (!top.mouseClicked(mouse) && top.closesOnOutsideClick()) { active.pop().close() }
        return true
    }

    fun handleMouseReleased(mouse: Mouse) = syncActiveModals()?.mouseReleased(mouse) == true
    fun handleMouseDragged(mouse: Mouse) = syncActiveModals()?.mouseDragged(mouse) == true
    fun handleMouseScrolled(mouse: Mouse) = syncActiveModals()?.mouseScrolled(mouse) == true
    fun handleKeyPressed(key: Key) = syncActiveModals()?.keyPressed(key) == true
    fun handleCharTyped(char: Char) = syncActiveModals()?.charTyped(char) == true

    fun tick() {
        syncActiveModals()
        for (modal in active) modal.tick()
    }

    fun closeAllDialogs() {
        while (!active.isEmpty()) active.pop().close()
        for (modal in allModals) { if (modal.isVisible) modal.close() }
    }

    fun destroy() {
        closeAllDialogs()
        searchDialog?.destroy()
    }

    fun openSettingsDialog() { show(settingsDialog) { it.open() } }
    fun openAllPages(tab: ClientDialogAllPages.Tab) { show(allPagesDialog) { it.open(tab) } }
    fun openBackups() { show(backupsDialog) { it.open() } }
    /** Notes, on the page with that key, or the one read last. */
    fun openNotes(page: String? = null) { show(notesDialog) { it.open(page) } }
    fun openTasks() { show(tasksDialog) { it.open() } }
    /** Tasks, on that task's page. */
    fun openTask(task: CoreTasks.Task) {
        openTasks()
        tasksDialog!!.openTask(task)
    }
    /** Asks before doing something that can't be undone. */
    fun openConfirm(title: String, message: String, button: String, action: Runnable) { show(confirmDialog) { it.open(title, message, button, action) } }

    /** Moves pages to the Archive. Pages already in it are deleted for good, after asking. */
    fun openDeletePagesDialog(pageIds: List<String>) {
        val (archived, rest) = pageIds.partition { CoreStoragePages.isArchived(CoreStorage.PageRegistry.resolvePage(it)!!) }
        if (rest.isNotEmpty()) {
            ClientDialogPages.delete(screen, rest, OFF)
            notice("gui.gregsheet.toast.archived", rest.size)
        }
        if (archived.isEmpty()) return
        val message = if (archived.size == 1) tr("page_delete.desc", CoreStorage.PageRegistry.resolvePage(archived[0])?.name)
            else tr("dialog.delete_multiple_pages_desc", archived.size)
        openConfirm(tr("page_delete.title"), message, tr("page_delete.confirm")) { ClientDialogPages.delete(screen, archived, ON) }
    }

    fun openJunctionSupplyDialog(node: CoreModelNode) { show(junctionSupplyDialog) { it.open(node) } }
    fun openTutorialExitDialog(targetPageIndex: Int) { show(tutorialExitDialog) { it.openForSwitch(targetPageIndex) } }
    fun openQuickPageSwitcher() { quickPageSwitcherDialog = show(quickPageSwitcherDialog, { ClientDialogPages.QuickSwitcher(screen) }) { it.open() } }
    fun openTemplateCloneDialog(page: Page) { templateCloneDialog = show(templateCloneDialog, { ClientDialogEdit.TemplateClone(screen) }) { it.open(page) } }
    fun openAutoConnectDialog() { autoConnectDialog = show(autoConnectDialog, { ClientDialogTools.AutoConnect(screen) }) { it.open() } }
    fun openRecipeSwitchDialog(node: CoreModelNode, clicked: Port? = null) { show(searchDialog) { it.openForSwitch(node, clicked) } }
    /** Every recipe of a machine, over the board. */
    fun openRecipeTable(machine: ClientSearch.Query.Machine) { recipeTable = show(recipeTable, { ClientSearchTable(screen) }) { it.open(machine) } }
    /** `module` is the module card whose page holds the slot, or null for a slot on this page. */
    fun openSwapOreDialog(slot: CoreSolverOres.OreSlot, module: CoreModelNode?) { show(swapOreDialog) { it.open(slot, module) } }

    /** Ore Routes, on that ore or the one looked at last. */
    fun openOreRoutes(material: String? = null) { oreRoutesDialog = show(oreRoutesDialog, { ClientDialogOres(screen) }) { it.open(material) } }

    /** Power Options, for what the page is short of, or that much at a tier; a notes page opens it on a tier with a fuel typed. */
    fun openPowerOptions(tier: Voltage? = null, fuel: String = "", short: Double? = null) {
        powerDialog = show(powerDialog, { ClientDialogPower(screen) }) { it.open(tier, fuel, short) }
    }
    fun openTemplates() { templatesDialog = show(templatesDialog, { ClientDialogTemplates(screen) }) { it.open() } }
    fun openModuleNote(module: Page) { moduleNoteDialog = show(moduleNoteDialog, { ClientDialogModuleNote(screen) }) { it.open(module) } }
    fun openFluidVeins() { veinsDialog = show(veinsDialog, { ClientDialogVeins(screen) }) { it.open() } }

    fun openMachineConfigDialog(node: CoreModelNode?, initialCategory: CoreCatalogAddon.Category? = null, onCloseCallback: Runnable? = null) {
        if (node == null) return
        machineConfigDialog = show(machineConfigDialog, { ClientDialogMachine(screen) }) { dialog ->
            ClientTutorial.onMachineConfigOpened()
            val graph = screen.graph
            dialog.open(node, initialCategory) {
                if (graph.isShared(node)) graph.syncSharedHardware(node)
                screen.rebuildWidgets()
                onCloseCallback?.run()
            }
        }
    }

    fun openSlotRateDialog(port: Port) { targetOutputRateDialog = show(targetOutputRateDialog, { ClientDialogEdit.TargetRate(screen) }) { it.open(port) } }

    /** Asks for the rate the page should make (or take) of a thing; every machine count is scaled to give it. */
    fun openPageRateDialog(stack: Stack, rate: Double) {
        targetOutputRateDialog = show(targetOutputRateDialog, { ClientDialogEdit.TargetRate(screen) }) { it.open(null, stack, rate, rate) }
    }

    /** Asks how many of a machine inside a module its card should hold. */
    fun openInsideCountDialog(module: CoreModelNode, type: CoreSolverModules.Inside) {
        insideCountDialog = show(insideCountDialog, { ClientDialogEdit.InsideCount(screen) }) { it.open(module, type) }
    }

    fun openTutorialLauncher() { show(tutorialLauncherDialog) { it.open() } }
    fun openPageSettingsDialog(page: Page) { pageSettingsDialog = show(pageSettingsDialog, { ClientDialogPages.Settings(screen) }) { it.open(page) } }
    fun openCrossPageSourceSearchDialog(consumerNode: CoreModelNode, initialPageId: String?, initialNodeId: String?, onSelect: BiConsumer<String, String>) {
        crossPageSourceSearchDialog = show(crossPageSourceSearchDialog, { ClientDialogPages.SourceSearch(screen) }) {
            it.open(consumerNode, initialPageId, initialNodeId, onSelect)
        }
    }

    /**
     * Draws pop-up parts in the Theme colours and remembers what each one does when clicked.
     * Call begin() at the start of every draw, draw the parts with their actions, and let click() handle the mouse:
     * positions are worked out once, while drawing.
     */
    class Kit {
        enum class Style { NORMAL, PRIMARY, DANGER }
        data class Hit(val x: Int, val y: Int, val w: Int, val h: Int, val button: Int, val action: Runnable)
        data class Field(val box: EditBox, val x: Int, val y: Int, val w: Int, val h: Int)
        val hits = ArrayList<Hit>()
        val fields = ArrayList<Field>()
        val scrolls = ArrayList<Scroll>()
        /** The list whose rows are being drawn: nothing outside it can be hovered or clicked. */
        var clip: Scroll? = null
        /** The list whose scroll bar is being dragged, and how far down its bar the mouse holds it. */
        var dragged: Scroll? = null
        var grab = 0.0
        /** Tooltip for what is under the mouse; a Popup draws it last. */
        var tooltip: List<Component>? = null
        /** How lists clip their rows; the machine settings, drawn scaled, set their own. */
        var scissor = Clipper { g, x1, y1, x2, y2 -> ClientGui.Scissor.enableScissor(g, x1, y1, x2, y2) }
        lateinit var g: GuiGraphics
        var mouseX = 0
        var mouseY = 0

        fun begin(graphics: GuiGraphics, mouseX: Int, mouseY: Int): Kit {
            hits.clear()
            fields.clear()
            scrolls.clear()
            tooltip = null
            g = graphics
            this.mouseX = mouseX
            this.mouseY = mouseY
            return this
        }

        fun hover(x: Int, y: Int, w: Int, h: Int) = inside(mouseX.toDouble(), mouseY.toDouble(), x, y, w, h) && clip.let {
            it == null || inside(mouseX.toDouble(), mouseY.toDouble(), it.x, it.y, it.w, it.h)
        }
        /** Makes a box clickable without drawing it. A null action is ignored. Returns whether it is hovered. */
        fun hit(x: Int, y: Int, w: Int, h: Int, action: Runnable?) = hit(x, y, w, h, GLFW.GLFW_MOUSE_BUTTON_LEFT, action)
        /** The same for the right mouse button. */
        fun rightHit(x: Int, y: Int, w: Int, h: Int, action: Runnable?) = hit(x, y, w, h, GLFW.GLFW_MOUSE_BUTTON_RIGHT, action)

        fun hit(x: Int, y: Int, w: Int, h: Int, button: Int, action: Runnable?): Boolean {
            if (action != null) {
                val c = clip
                val top = if (c == null) y else Math.max(y, c.y)
                val bottom = if (c == null) y + h else Math.min(y + h, c.y + c.h)
                hits.add(Hit(x, top, w, bottom - top, button, action))
            }
            return hover(x, y, w, h)
        }

        /** Runs the topmost clickable under the mouse, as drawn last frame. */
        fun click(mouse: Mouse): Boolean {
            if (mouse.button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                for (f in fields) f.box.setFocused(inside(mouse, f.x, f.y, f.w, f.h))
                val focused = focused()
                if (focused != null) {
                    focused.onClick(mouse.x, mouse.y)
                    return true
                }
                for (s in scrolls) {
                    if (!s.overBar(mouse)) continue
                    dragged = s
                    val thumb = s.thumbY()
                    grab = if (mouse.y >= thumb && mouse.y <= thumb + s.thumbH()) mouse.y - thumb else s.thumbH() / 2.0
                    return drag(mouse.y)
                }
            }
            val hit = hits.lastOrNull { it.button == mouse.button && inside(mouse, it.x, it.y, it.w, it.h) } ?: return false
            clickSound(1.0f)
            hit.action.run()
            return true
        }

        /** Turns the wheel over a list, that many steps a notch. */
        fun scroll(mouse: Mouse, steps: Double = 1.0): Boolean {
            val s = scrolls.firstOrNull { inside(mouse, it.x, it.y, it.w, it.h) } ?: return false
            s.moveTo(s.offset - Math.round(mouse.scroll * steps * s.step).toInt())
            return true
        }

        /** Moves the scroll bar that was pressed. */
        fun drag(my: Double): Boolean {
            val d = dragged ?: return false
            d.moveTo(Math.round((my - grab - d.y) * d.max() / (d.h - d.thumbH())).toInt())
            return true
        }

        fun release() = (dragged != null).also { dragged = null }

        /** A scrolling list with striped rows, wheel and draggable bar. Keep one Scroll per list. */
        fun <T> list(s: Scroll, items: List<T>, x: Int, y: Int, w: Int, h: Int, rowH: Int, rows: RowDrawer<T>) {
            box(x, y, w, h, Theme.SLOT, Theme.SLOT_LINE)
            s.place(x + 1, y + 1, w - 2, h - 2, rowH, items.size * rowH)
            val rowW = if (s.max() > 0) s.w - Scroll.BAR_W else s.w
            scissor.enable(g, s.x, s.y, s.x + s.w, s.y + s.h)
            clip = s
            var i = s.offset / rowH
            while (i < items.size && i * rowH < s.offset + s.h) {
                val rowY = s.y + i * rowH - s.offset
                if (i % 2 == 1) g.fill(s.x, rowY, s.x + rowW, rowY + rowH, Theme.alpha(Theme.CARD, 0xA0))
                rows.draw(items[i], i, s.x, rowY, rowW)
                i++
            }
            clip = null
            g.disableScissor()
            bar(s)
        }

        /**
         * Content of any height that scrolls, with no frame or stripes: draw gets the y to start at and returns where it ended. That height counts from the
         * next frame on.
         */
        fun area(s: Scroll, x: Int, y: Int, w: Int, h: Int, step: Int, draw: IntUnaryOperator) {
            s.place(x, y, w, h, step, s.total)
            scissor.enable(g, x, y, x + w, y + h)
            clip = s
            s.total = draw.applyAsInt(y - s.offset) - y + s.offset
            clip = null
            g.disableScissor()
            s.moveTo(s.offset)
            bar(s)
        }

        /** The scroll bar along the right edge, when there is more than fits. */
        fun bar(s: Scroll) {
            if (s.max() > 0) {
                val barX = s.x + s.w - Scroll.BAR_W
                val hov = dragged === s || s.overBar(Mouse(mouseX.toDouble(), mouseY.toDouble()))
                g.fill(barX + 1, s.y, s.x + s.w, s.y + s.h, Theme.BAR)
                g.fill(barX + 2, s.thumbY(), s.x + s.w - 1, s.thumbY() + s.thumbH(), if (hov) Theme.MUTED else Theme.HOVER_LINE)
            }
            scrolls.add(s)
        }

        /** Draws a text box made by [ClientGuiDock.newField]. In a Popup, clicks and keys then reach it by themselves. */
        fun input(box: EditBox, x: Int, y: Int, w: Int, h: Int) {
            ClientGuiDock.field(g, box, x, y, w, h, mouseX, mouseY, 0f)
            fields.add(Field(box, x, y, w, h))
        }

        /** The text box that has the keyboard, or null. */
        fun focused() = fields.firstOrNull { it.box.isFocused }?.box
        /** The text, cut off with ".." when it is wider than that. */
        fun fit(s: String, w: Int) = ClientRenderCard.fit(s, w)
        /** The faint line at the bottom of a pop-up that says what a click and the keys do. */
        fun hint(s: String, x: Int, y: Int, w: Int) { text(fit(s, w), x, y, Theme.FAINT) }

        fun box(x: Int, y: Int, w: Int, h: Int, fill: Int, border: Int) {
            g.fill(x, y, x + w, y + h, fill)
            g.renderOutline(x, y, w, h, border)
        }

        /** The pop-up itself: dimmed board, panel and a title bar 20 high. */
        fun frame(x: Int, y: Int, w: Int, h: Int, title: String) {
            g.fill(0, 0, g.guiWidth(), g.guiHeight(), Theme.SHADE)
            panel(x, y, w, h)
            box(x, y, w, 20, Theme.BAR, Theme.LINE)
            g.drawString(font, title, x + 8, y + 6, Theme.TEXT, false)
        }

        /** A plain panel, for the pop-up body or an inner section. */
        fun panel(x: Int, y: Int, w: Int, h: Int) { box(x, y, w, h, Theme.PANEL, Theme.LINE) }
        fun button(label: String, x: Int, y: Int, w: Int, h: Int, action: Runnable?) = button(label, x, y, w, h, Style.NORMAL, action)

        /** A null action draws the button switched off: faint and without hover. */
        fun button(label: String, x: Int, y: Int, w: Int, h: Int, style: Style, action: Runnable?): Boolean {
            if (action == null) {
                box(x, y, w, h, Theme.PANEL, Theme.LINE)
                textCenter(label, x + w / 2, y + (h - 8) / 2, Theme.FAINT)
                return false
            }
            val hov = hit(x, y, w, h, action)
            val accent = when (style) {
                Style.PRIMARY -> Theme.POWER
                Style.DANGER -> Theme.PROBLEM
                Style.NORMAL -> if (hov) Theme.HOVER_LINE else Theme.CARD_LINE
            }
            box(x, y, w, h, if (hov) Theme.CARD_LINE else Theme.CARD, accent)
            g.drawCenteredString(font, label, x + w / 2, y + (h - 8) / 2, if (style == Style.NORMAL || hov) Theme.TEXT else accent)
            return hov
        }

        /** A button that is lit while it is the current choice: tabs, chips and toggles. */
        fun tab(label: String, x: Int, y: Int, w: Int, h: Int, selected: Toggle, action: Runnable?): Boolean {
            val hov = hit(x, y, w, h, action)
            box(x, y, w, h, if (selected == ON || hov) Theme.CARD_LINE else Theme.CARD, if (selected == ON) Theme.SELECTED
                else if (hov) Theme.HOVER_LINE else Theme.CARD_LINE)
            g.drawCenteredString(font, label, x + w / 2, y + (h - 8) / 2, when { selected == ON -> Theme.SELECTED; hov -> Theme.TEXT; else -> Theme.MUTED })
            return hov
        }

        /** A choice has a quiet box of its own, a tab is only a word. */
        enum class Look { CHOICE, TAB }

        /** What is behind a choice or a tab: lit under the mouse, with an amber line under the one picked. */
        fun pickBox(x: Int, y: Int, w: Int, h: Int, selected: Toggle, hovered: Toggle, look: Look = Look.CHOICE) {
            if (hovered == ON) { Theme.hoverBox(g, x, y, w, h) }
            else if (look == Look.CHOICE) { g.fill(x, y, x + w, y + h, if (selected == ON) Theme.CARD_LINE else Theme.CARD) }
            if (selected == ON) g.fill(x, y + h - 2, x + w, y + h, Theme.SELECTED)
        }

        /** One of a few choices side by side. */
        fun choice(label: String, x: Int, y: Int, w: Int, h: Int, selected: Toggle, action: Runnable?): Boolean {
            val hov = hit(x, y, w, h, action)
            pickBox(x, y, w, h, selected, toggle(hov))
            textCenter(label, x + w / 2, y + (h - 8) / 2, if (selected == ON || hov) Theme.TEXT else Theme.MUTED)
            return hov
        }

        /** A quiet heading in capitals, with how many there are after it. */
        fun heading(s: String, x: Int, y: Int, count: Int? = null) {
            val end = text(s.uppercase(), x, y, Theme.MUTED)
            if (count != null) text("$count", end + 4, y, Theme.FAINT)
        }

        /** A field that opens a list. [draw] fills it from where its text starts. */
        fun dropdown(x: Int, y: Int, w: Int, h: Int, open: Runnable, draw: (Int, Int) -> Unit): Boolean {
            val hov = hit(x, y, w, h, open)
            box(x, y, w, h, if (hov) Theme.CARD_LINE else Theme.SLOT, if (hov) Theme.HOVER_LINE else Theme.SLOT_LINE)
            draw(x + 5, y + (h - 8) / 2)
            textRight("▾", x + w - 5, y + (h - 8) / 2, Theme.MUTED)
            return hov
        }

        /** The 14x14 close box, usually at x + width - 18, y + 3. */
        fun closeBox(x: Int, y: Int, action: Runnable?): Boolean {
            val hov = hit(x, y, 14, 14, action)
            g.drawCenteredString(font, "✕", x + 7, y + 3, if (hov) Theme.PROBLEM else Theme.MUTED)
            return hov
        }

        fun checkbox(label: String, x: Int, y: Int, w: Int, h: Int, checked: Toggle, action: Runnable?): Boolean {
            val hov = hit(x, y, w, h, action)
            tick(x + 4, y + (h - 12) / 2, checked, toggle(hov))
            g.drawString(font, label, x + 22, y + (h - 8) / 2, if (hov) Theme.TEXT else Theme.MUTED, false)
            return hov
        }

        /** Only the 12x12 box of a checkbox. */
        fun tick(x: Int, y: Int, checked: Toggle, hovered: Toggle) {
            box(x, y, 12, 12, Theme.SLOT, when { checked == ON -> Theme.POWER; hovered == ON -> Theme.HOVER_LINE; else -> Theme.SLOT_LINE })
            if (checked == ON) g.drawCenteredString(font, "✔", x + 6, y + 2, Theme.POWER)
        }

        /** A list row background: lit when selected, lighter when hovered. */
        fun row(x: Int, y: Int, w: Int, h: Int, selected: Toggle, action: Runnable?): Boolean {
            val hov = hit(x, y, w, h, action)
            if (selected == ON || hov) g.fill(x, y, x + w, y + h, if (selected == ON) Theme.CARD_LINE else Theme.ROW_HOVER)
            if (selected == ON) g.fill(x, y, x + 2, y + h, Theme.SELECTED)
            return hov
        }

        /** Returns where the text ends, to write on from there. */
        fun text(s: String, x: Int, y: Int, color: Int) = g.drawString(font, s, x, y, color, false)
        fun textCenter(s: String, centerX: Int, y: Int, color: Int) { g.drawString(font, s, centerX - font.width(s) / 2, y, color, false) }
        /** Returns where the text starts. */
        fun textRight(s: String, right: Int, y: Int, color: Int) = (right - font.width(s)).also { g.drawString(font, s, it, y, color, false) }
    }

    fun interface RowDrawer<T> { fun draw(item: T, index: Int, x: Int, y: Int, w: Int) }
    /** How a Kit clips a list to its box. */
    fun interface Clipper { fun enable(g: GuiGraphics, x1: Int, y1: Int, x2: Int, y2: Int) }

    /** Where a [Kit.list] or [Kit.area] is, how high its content is and how far it is scrolled, in pixels. A wheel notch moves it one step. */
    class Scroll {
        var x = 0
        var y = 0
        var w = 0
        var h = 0
        var step = 0
        var total = 0
        var offset = 0

        fun place(x: Int, y: Int, w: Int, h: Int, step: Int, total: Int) {
            this.x = x
            this.y = y
            this.w = w
            this.h = h
            this.step = step
            this.total = total
            moveTo(offset)
        }

        fun max() = Math.max(0, total - h)
        fun thumbH() = Math.max(14, h * h / total)
        fun thumbY() = y + (h - thumbH()) * offset / max()
        fun moveTo(offset: Int) { this.offset = clamp(offset, 0, max()) }
        fun overBar(mouse: Mouse) = max() > 0 && inside(mouse, x + w - BAR_W, y, BAR_W, h)
        fun toTop() { offset = 0 }
        fun offset() = offset
        fun by(pixels: Int) { moveTo(offset + pixels) }
        /** Scrolls just far enough to show that row of a list. */
        fun show(row: Int) { show(row * step, step) }
        /** Scrolls just far enough to show the part from top down, that high. */
        fun show(top: Int, height: Int) { moveTo(clamp(top, top + height - h, offset)) }
        companion object { const val BAR_W = 6 }
    }

    /** Tabs beside each other from (x, y), on to a new line when the width is full. Afterwards [y] is the last line's. */
    class TabRow(val k: Kit, val x: Int, var y: Int, val w: Int) {
        var next = x
        /** Where a tab this wide goes. */
        fun place(width: Int): Int {
            if (next > x && next + width > x + w) {
                next = x
                y += 21
            }
            return next.also { next += width + 3 }
        }

        fun tab(text: String, selected: Toggle, action: Runnable) {
            val width = font.width(text) + 10
            k.tab(text, place(width), y, width, 18, selected, action)
        }
    }

    /**
     * A centred pop-up: keeps the open flag, the Kit and the size, and sends the mouse and the keys to the parts drawn:
     * buttons, lists, text boxes and the right-click menu. Esc closes it and Enter runs [enter].
     * Subclasses set w and h and draw themselves in draw().
     */
    abstract class Popup(parent: ClientGuiScreen?, var w: Int, var h: Int) : Modal {
        /** The tutorial pop-ups are made before the screen and pass null; they keep their own screen. */
        lateinit var parent: ClientGuiScreen
        val kit = Kit()
        val menu = Menu()
        var visible = OFF
        init { if (parent != null) this.parent = parent }
        open fun x() = (parent.width - w) / 2
        open fun y() = (parent.height - h) / 2

        /** Call before drawing: this size, or less on a small window. */
        open fun fitSize(maxW: Int, maxH: Int) {
            w = Math.min(maxW, parent.width - 16)
            h = Math.min(maxH, parent.height - 16)
        }

        override val isVisible get() = visible == ON

        override fun close() {
            visible = OFF
            menu.open = OFF
        }

        override fun renderModal(context: ModalContext) {
            if (visible == OFF) return
            val busy = menu.open == ON
            draw(kit.begin(context.graphics, if (busy) OFF_SCREEN else context.mouseX, if (busy) OFF_SCREEN else context.mouseY), x(), y())
            kit.tooltip?.let { ClientRenderTooltips.Board.renderComponentTooltip(kit.g, it, kit.mouseX, kit.mouseY) }
            menu.render(kit.g, context.mouseX, context.mouseY)
        }

        abstract fun draw(k: Kit, x: Int, y: Int)

        /** The frame with its title and close button. */
        open fun frame(k: Kit, x: Int, y: Int, title: String) {
            k.frame(x, y, w, h, title)
            k.closeBox(x + w - 18, y + 3, ::close)
        }

        /** A button in the title bar that opens the pop-up's page in Notes. */
        fun guide(k: Kit, x: Int, y: Int, page: String) {
            val text = tr("popup.guide")
            val over = k.button(text, x + w - 34 - font.width(text), y + 3, font.width(text) + 10, 14) { close(); parent.dialogManager.openNotes(page) }
            if (over) k.tooltip = listOf(line(tr("popup.guide.tip"), Theme.TEXT))
        }

        /** The hint line along the bottom of the frame. Leave 16 free for it. */
        open fun hint(k: Kit, s: String) { k.hint(s, x() + 10, y() + h - 12, w - 20) }

        /** Opens a right-click menu at the mouse; the filler adds its rows. */
        open fun openMenu(filler: Consumer<Menu>) { openMenu(kit.mouseX, kit.mouseY, filler) }

        /** The same with its top left corner there, as under a dropdown field. */
        open fun openMenu(x: Int, y: Int, filler: Consumer<Menu>) {
            filler.accept(menu.clear())
            menu.openAt(x.toDouble(), y.toDouble(), 4, parent.width - 4, parent.height - 4)
        }

        /** A tier's label that opens the list of tiers. Returns its right edge. */
        fun tierField(k: Kit, x: Int, y: Int, tier: Voltage, tip: String, pick: (Voltage) -> Unit): Int {
            val width = ClientGui.TierLabel.WIDTH + 20
            if (k.dropdown(x, y, width, 16, { openMenu(x, y + 16) { m ->
                for (t in Voltage.entries.filter { it in Voltage.LV..Voltage.UHV }) {
                    m.add("", Menu.Picture(ClientGui.TierLabel.WIDTH) { g, px, py -> ClientGui.TierLabel.draw(g, t, px, py) }, toggle(t == tier)) { pick(t) }
                }
            } }) { px, py -> ClientGui.TierLabel.draw(k.g, tier, px - 1, py - 1) }) { k.tooltip = listOf(line(tip, Theme.TEXT)) }
            return x + width
        }

        /** What the Enter key does: the main button. */
        open fun enter() {}
        /** The big text box shown now, if any: it gets the mouse and the keys before the parts drawn. */
        open val textArea: ClientGuiWidgets.BoardEditBox? get() = null
        /** The big text box while it has the keyboard. */
        val writing get() = textArea?.takeIf { it.isFocused }
        override val focusedWidget: GuiEventListener? get() = writing ?: kit.focused()

        /** Clicks go to the menu, the big text box or the parts drawn; any click inside the pop-up is swallowed. */
        override fun mouseClicked(mouse: Mouse) =
            visible == ON && (menu.mouseClicked(mouse) || clickTextArea(mouse) || kit.click(mouse) || inside(mouse, x(), y(), w, h))

        /** Its scroll bar is beside the box, so the box itself is asked first. */
        fun clickTextArea(mouse: Mouse): Boolean {
            val area = textArea ?: return false
            area.isFocused = area.mouseClicked(mouse) || area.isMouseOver(mouse)
            if (area.isFocused) kit.fields.forEach { it.box.isFocused = false }
            return area.isFocused
        }

        override fun mouseScrolled(mouse: Mouse): Boolean {
            if (menu.open == OFF) { textArea?.takeIf { it.isMouseOver(mouse) }?.mouseScrolled(mouse) ?: kit.scroll(mouse) }
            return true
        }

        override fun mouseDragged(mouse: Mouse) = writing?.mouseDragged(mouse) ?: kit.drag(mouse.y)

        override fun mouseReleased(mouse: Mouse): Boolean {
            textArea?.mouseReleased(mouse)
            return kit.release()
        }

        override fun keyPressed(key: Key): Boolean {
            when {
                key.isEscape && menu.open == ON -> menu.open = OFF
                key.isEscape -> close()
                key.isEnter && writing == null -> enter()
                else -> focusedWidget?.keyPressed(key)
            }
            return true
        }

        override fun charTyped(char: Char) = focusedWidget?.charTyped(char) == true
    }

    /** Asks before something that can't be undone. Enter does it; Esc or a click outside cancels. */
    class Confirm(parent: ClientGuiScreen) : Popup(parent, 320, 115) {
        var title = ""
        var message = ""
        var button = ""
        lateinit var action: Runnable

        fun open(title: String, message: String, button: String, action: Runnable) {
            this.title = title
            this.message = message
            this.button = button
            this.action = action
            fitSize(320, 115)
            visible = ON
        }

        override fun enter() {
            close()
            action.run()
        }

        override fun closesOnOutsideClick() = true

        override fun draw(k: Kit, x: Int, y: Int) {
            k.frame(x, y, w, h, title)
            k.g.renderOutline(x, y, w, h, Theme.PROBLEM)
            var lineY = y + 28
            for (part in font.split(Component.literal(message), w - 24)) {
                k.g.drawString(font, part, x + 12, lineY, Theme.MUTED, false)
                lineY += 11
            }
            val btnW = (w - 32) / 2
            val btnY = y + h - 30
            k.button(tr("cancel"), x + 12, btnY, btnW, 20, ::close)
            k.button(button, x + w - btnW - 12, btnY, btnW, 20, Kit.Style.DANGER, ::enter)
        }
    }

    /** A small right-click menu at the mouse, kept inside the given edges. Red rows delete. */
    class Menu {
        /** The one that is [current], in a list of values, has an amber line. */
        data class Item(val label: String, val danger: Toggle, val action: Runnable, val picture: Picture? = null, val current: Toggle = OFF)
        /** Drawn at the end of a row, after its label if it has one, with its top left at x, y. */
        class Picture(val width: Int, val height: Int = 10, val draw: (GuiGraphics, Int, Int) -> Unit)
        val items = ArrayList<Item>()
        var x = 0
        var y = 0
        var w = 0
        var open = OFF

        fun clear(): Menu {
            items.clear()
            open = OFF
            return this
        }

        fun add(label: String, action: Runnable) = apply { items.add(Item(label, OFF, action)) }
        fun add(label: String, picture: Picture?, current: Toggle, action: Runnable) = apply { items.add(Item(label, OFF, action, picture, current)) }
        fun addDanger(label: String, action: Runnable) = apply { items.add(Item(label, ON, action)) }

        fun openAt(mouseX: Double, mouseY: Double, left: Int, right: Int, bottom: Int) {
            w = Math.max(100, (items.maxOfOrNull { font.width(it.label) } ?: 0) + (items.maxOfOrNull { it.picture?.width ?: 0 } ?: 0) + 16)
            x = clamp(right - w, left, mouseX.toInt())
            y = Math.min(mouseY.toInt(), bottom - height())
            open = toggle(!items.isEmpty())
        }

        val rowH get() = (items.maxOfOrNull { it.picture?.height ?: 10 } ?: 10) + 4
        fun height() = items.size * rowH + 4

        fun rowAt(mouseX: Double, mouseY: Double): Int {
            if (mouseX < x || mouseX > x + w || mouseY < y + 2) return -1
            val row = (mouseY - y - 2).toInt() / rowH
            return if (row < items.size) row else -1
        }

        fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
            if (open == OFF) return
            graphics.layer(420.0f) {
                graphics.fill(x, y, x + w, y + height(), Theme.PANEL)
                graphics.renderOutline(x, y, w, height(), Theme.CARD_LINE)
                val hovered = rowAt(mouseX.toDouble(), mouseY.toDouble())
                for ((i, item) in items.withIndex()) {
                    val ry = y + 2 + i * rowH
                    if (i == hovered) Theme.hoverBox(graphics, x + 2, ry, w - 4, rowH)
                    if (item.current == ON) graphics.fill(x + 2, ry, x + 4, ry + rowH, Theme.SELECTED)
                    graphics.drawString(font, item.label, x + 6, ry + (rowH - 8) / 2, if (item.danger == ON) Theme.PROBLEM
                        else if (i == hovered || item.current == ON) Theme.TEXT else Theme.MUTED, false)
                    item.picture?.let { it.draw(graphics, if (item.label.isEmpty()) x + 6 else x + w - 10 - it.width, ry + 2) }
                }
            }
        }

        /** While open it takes every click: a row runs, anything else just closes the menu. */
        fun mouseClicked(mouse: Mouse): Boolean {
            if (open == OFF) return false
            val row = rowAt(mouse.x, mouse.y)
            open = OFF
            if (row >= 0) {
                clickSound(1.0f)
                items[row].action.run()
            }
            return true
        }
    }

    /** Standard contract for all interactive modal dialogs on the board canvas. */
    interface Modal {
        val isVisible: Boolean
        fun close()
        fun renderModal(context: ModalContext)
        val focusedWidget: GuiEventListener? get() = null
        fun mouseClicked(mouse: Mouse) = false
        fun mouseReleased(mouse: Mouse) = false
        fun mouseDragged(mouse: Mouse) = false
        fun mouseScrolled(mouse: Mouse) = false

        fun keyPressed(key: Key): Boolean {
            if (!key.isEscape) return false
            close()
            return true
        }

        fun charTyped(char: Char) = false
        fun tick() {}
        fun requiresBackdropDim() = false
        fun closesOnOutsideClick() = false
    }

    /** Immutable rendering context passed to modal dialogs. */
    data class ModalContext(val graphics: GuiGraphics, val screenWidth: Int, val screenHeight: Int, val mouseX: Int, val mouseY: Int, val partialTicks: Float)

    companion object {
        /** A mouse position that is over nothing. */
        const val OFF_SCREEN = -10_000
        /** True if the point is inside the box, edges included. */
        fun inside(mx: Double, my: Double, x: Int, y: Int, w: Int, h: Int) = mx >= x && mx <= x + w && my >= y && my <= y + h
        fun inside(mouse: Mouse, x: Int, y: Int, w: Int, h: Int) = inside(mouse.x, mouse.y, x, y, w, h)
        /** A tooltip line in a Theme colour. */
        fun line(s: String, color: Int): Component = Component.literal(s).withStyle { it.withColor(color and 0xFFFFFF) }
        /** A tooltip line like "Amount: 12": a grey label and a coloured value. */
        fun line(label: String, value: String, color: Int): Component = line("$label: ", Theme.MUTED).copy().append(line(value, color))
    }
}
