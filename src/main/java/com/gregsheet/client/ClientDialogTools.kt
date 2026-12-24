package com.gregsheet.client
import com.gregsheet.GregsheetMod
import com.gregsheet.client.ClientDialog.Kit
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.core.*
import java.io.File
import java.util.function.Consumer
import kotlin.reflect.KMutableProperty0
import net.minecraft.Util
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.resources.language.I18n
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
/** The smaller tool pop-ups: Settings, the Auto Connect filter and Backups. */
class ClientDialogTools {
    /** Every setting on one page, a row each under quiet headings: a click on a row lists its values, or ticks it. */
    class Settings(parent: ClientGuiScreen) : ClientDialog.Popup(parent, WIDTH, 0) {
        /** The pop-up is as high as its rows, which are counted when they are drawn. */
        val scroll = ClientDialog.Scroll().apply { total = 480 }

        /** The slider that the mouse holds: [move] sets it from where the mouse is. */
        class Slide(val key: String, val move: (Double) -> Unit)
        var sliding: Slide? = null

        override fun mouseDragged(mouse: Mouse) = sliding?.move(mouse.x) != null || super.mouseDragged(mouse)
        override fun mouseReleased(mouse: Mouse): Boolean {
            if (sliding != null) { CoreStorage.saveForCurrentContext() }
            sliding = null
            return super.mouseReleased(mouse)
        }

        fun open() {
            scroll.toTop()
            visible = ON
        }

        /** The action, followed by saving and refreshing the board. */
        fun changes(action: () -> Unit) = Runnable {
            action()
            CoreStorage.saveForCurrentContext()
            parent.rebuildWidgets()
        }

        override fun renderModal(context: ClientDialog.ModalContext) {
            fitSize(WIDTH, 22 + scroll.total)
            super.renderModal(context)
        }

        override fun draw(k: Kit, x: Int, y: Int) {
            frame(k, x, y, tr("toolbar.settings"))
            k.area(scroll, x + 1, y + 21, w - 2, h - 22, ROW_H) { top -> Rows(k, x + 12, top - 2, w - 24).apply { all() }.y + 8 }
        }

        override fun closesOnOutsideClick() = true

        /** The page being drawn: each row goes to [y] and moves it on. */
        inner class Rows(val k: Kit, val x: Int, var y: Int, val w: Int) {
            fun all() {
                val settings = CoreStorage.settings
                heading("screen")
                pick("board_size", GuiScale.entries, settings::boardGuiScale, { it.displayName }) { parent.onGuiScaleChanged() }
                pick("font", Typeface.entries, settings::typeface, { it.family }, null, ::redrawCards)
                pick("tier_labels", TierDesign.entries, settings::tierLabels, { "" }, ::tierSample, ::redrawCards)
                outsideLabels()
                formulas()
                molecules()
                pick("wire_style", WireStyle.entries, settings::wireStyle, picture = { wireSample(it) })
                pick("wire_animation", WireAnimation.entries, settings::wireAnimationMode, { it.displayName })
                check("grid_snap", settings::gridSnapEnabled)
                if (Minecraft.getInstance().hasSingleplayerServer()) check("pause", settings::pauseGameInSingleplayer)
                check("developer", settings::showDebugInfo)
                heading("units")
                pick("rates", RateUnit.entries, ClientGuiFormat::activeTimeUnit, { text(it.translationKey) })
                check("slow_rates", settings::slowRatesAsTime)
                pick("fluids", FluidUnit.entries, ClientGuiFormat::activeFluidUnitMode, { text(it.translationKey) })
                pick("power", PowerDisplay.entries, settings::powerDisplayMode, { it.displayName })
                check("same_units", toggle(ClientGui.Prefs.isPreserveUnitPreferences)) { ClientGui.Prefs.setPreserveUnitPreferences(it) }
                heading("no_waste")
                k.textRight(tr("settings.no_waste_keys"), x + w, y - 12, Theme.FAINT)
                pick("leftovers", listOf(0.0, 0.01, 0.02, 0.05, 0.10, 0.20), settings::harmonizeSurplusTolerance,
                    { if (it <= EPS) tr("settings.leftovers_none") else fmt("%.0f%%", it * 100.0) })
                pick("max_count", listOf(4, 8, 16, 32, 64, 128, 256), settings::maxHarmonizeScale, { "$it" })
                defaults()
                heading("web")
                check("web_on", toggle(GregsheetMod.Config.ENABLE_LOCAL_WEB_SERVER.get())) {
                    GregsheetMod.Config.ENABLE_LOCAL_WEB_SERVER.set(it == ON)
                    GregsheetMod.Config.SPEC.save()
                    if (it == OFF) { ClientWeb.stop() }
                    else {
                        ClientWeb.start()
                        ClientWeb.SyncBus.publishCurrentBoard()
                    }
                }
            }

            /** These are functions of their own, so that the rows after them keep their numbers and a push into the running game is not refused. */
            fun outsideLabels() {
                pick("outside_labels", OutsideLabels.entries, CoreStorage.settings::outsideLabels, { tr("outside_labels." + lower(it.name)) })
                check("item_labels", CoreStorage.settings::itemLabels)
                slider("item_label_size", CoreStorage.settings::itemLabelSize) { g, x, y ->
                    g.renderItem(ItemStack(item(id("gtceu:lv_electric_motor"))!!), x, y)
                    ClientItemMarks.drawTier(g, Voltage.LV, x, y, 300f)
                }
                check("bright_icons", CoreStorage.settings::brightIcons)
            }
            fun formulas() {
                pick("formulas", FormulaLook.entries, CoreStorage.settings::formulas, { tr("formulas." + lower(it.name)) }, { look ->
                    ClientDialog.Menu.Picture(CoreModelNode.TILE_W + 8, CoreModelNode.TILE_H) { g, x, y -> ClientFormulas.sample(g, look, x + 8, y) }
                })
                check("emi_formulas", CoreStorage.settings::emiFormulas)
                pick("outside_card", OutsideCard.entries, CoreStorage.settings::outsideCard, { tr("outside_card." + lower(it.name)) })
                // A mark at each size where the letters are sharp in the game.
                val gui = Minecraft.getInstance().window.guiScale.toInt()
                slider("count_size", CoreStorage.settings::countSize, (1..gui).map { it * 100 / gui }.filter { it >= 30 }, ClientFormulas.Counts::sample)
            }

            /** From 30 to 100 percent, with an item to see it on. */
            fun slider(key: String, setting: KMutableProperty0<Int>, marks: List<Int> = emptyList(), sample: (GuiGraphics, Int, Int) -> Unit) {
                val top = y
                val left = x + w - TRACK_W - 34
                row(key, null)
                fun at(percent: Int) = left + (percent - 30) * TRACK_W / 70
                val over = k.hit(left - 4, top, TRACK_W + 8, ROW_H) {
                    sliding = Slide(key) { mouseX -> setting.set(30 + Math.round((mouseX - left) * 70 / TRACK_W).toInt()) }
                    sliding!!.move(k.mouseX.toDouble())
                }
                for (mark in marks) at(mark).let { k.g.fill(it, top + 12, it + 1, top + 15, Theme.FAINT) }
                k.g.fill(left, top + 8, left + TRACK_W, top + 9, Theme.HOVER_LINE)
                at(setting.get()).let { k.g.fill(it - 1, top + 4, it + 2, top + 13, if (over || sliding?.key == key) Theme.TEXT else Theme.MUTED) }
                sample(k.g, left - 28, top + 1)
                k.textRight("${setting.get()}%", x + w, top + 5, Theme.TEXT)
            }

            /** Shown on benzene. */
            fun molecules() {
                val benzene = ClientRenderTooltips.Molecules.all["benzene"]!!
                fun small(shown: ClientRenderTooltips.Molecules.Picture?) = ClientDialog.Menu.Picture(34, if (shown == null) 10 else 30) { g, x, y ->
                    shown?.let { (it.width * 28 / it.height).let { w -> g.picture(it.texture, x + 34 - w, y + 1, w, 28) } }
                }
                pick("molecules", FlatLook.entries, CoreStorage.settings::molecules, { tr("molecules." + lower(it.name)) }, { small(benzene.flat[it]) })
                pick("molecules_3d", SolidLook.entries, CoreStorage.settings::molecules3d, { tr("molecules." + lower(it.name)) }, { small(benzene.solid[it]) })
            }

            fun heading(key: String, count: Int? = null) {
                k.heading(tr("settings.$key"), x, y + 12, count)
                y += 24
            }

            /** The name on the left. The whole row is the button, and its tooltip is there for a name that does not say it all. */
            fun row(key: String, action: Runnable?): Boolean {
                val over = k.hit(x - 6, y, w + 12, ROW_H, action)
                if (over) {
                    Theme.hoverBox(k.g, x - 6, y, w + 12, ROW_H)
                    if (I18n.exists("gui.gregsheet.settings.$key.tip")) k.tooltip = listOf(ClientDialog.line(tr("settings.$key.tip"), Theme.TEXT))
                }
                k.text(tr("settings.$key"), x, y + 5, if (over) Theme.TEXT else Theme.MUTED)
                y += ROW_H
                return over
            }

            /** A setting with several values, which opens the list of them. The one in use is on the right, by name where its picture is too high for the row. */
            fun <T> pick(key: String, values: List<T>, setting: KMutableProperty0<T>, name: (T) -> String = { "" },
                picture: ((T) -> ClientDialog.Menu.Picture)? = null, after: () -> Unit = {}) {
                val top = y
                row(key) {
                    menu.clear()
                    for (v in values) menu.add(name(v), picture?.invoke(v), toggle(v == setting.get()), changes {
                        setting.set(v)
                        after()
                    })
                    menu.openAt(x + w + 6.0, top + ROW_H + 0.0, 4, x + w + 6, parent.height - 4)
                }
                k.textRight("▾", x + w, top + 5, Theme.MUTED)
                val shown = picture?.invoke(setting.get())?.takeIf { it.height < ROW_H }
                if (shown != null) { shown.draw(k.g, x + w - VALUE_END - shown.width, top + 4) }
                else k.textRight(name(setting.get()), x + w - VALUE_END, top + 5, Theme.TEXT)
            }

            fun check(key: String, setting: KMutableProperty0<Toggle>) { check(key, setting.get()) { setting.set(it) } }

            fun check(key: String, value: Toggle, set: (Toggle) -> Unit) {
                val top = y
                k.tick(x + w - 12, top + 3, value, toggle(row(key, changes { set(value.other()) })))
            }

            /** The machines whose settings are saved for new cards. */
            fun defaults() {
                val presets = Presets.allPresets
                heading("defaults", presets.size.takeIf { it > 0 })
                if (presets.isEmpty()) {
                    k.text(k.fit(tr("settings.no_defaults"), w), x, y + 1, Theme.FAINT)
                    y += 14
                }
                if (presets.size > 1) k.button(tr("settings.clear_defaults"), x + w - 60, y - 16, 60, 14) {
                    parent.dialogManager.openConfirm(tr("settings.clear_defaults_title"), tr("settings.clear_defaults_ask", presets.size),
                        tr("settings.clear_defaults"), changes { Presets.clearAll() })
                }
                for ((category, preset) in presets) {
                    preset.machineIcon?.let { item(it) }?.let { k.g.renderItem(ItemStack(it), x, y + 1) }
                    val tierX = x + w - VALUE_END - ClientGui.TierLabel.WIDTH
                    ClientGui.TierLabel.draw(k.g, preset.targetTier, tierX, y + 4)
                    val parts = listOfNotNull(tr("multiblock_badge").takeIf { preset.build == Build.MULTIBLOCK },
                        tr("settings.default_parallel", preset.parallel).takeIf { preset.parallel > 1 },
                        tr("settings.default_parts", preset.addons.size).takeIf { preset.addons.isNotEmpty() })
                    k.text(k.fit(CoreCatalogParts.Structures.formatMachineName(ClientDialogMachine.Machines.singleKey(category)),
                        k.textRight(parts.joinToString(" · "), tierX - 8, y + 5, Theme.MUTED) - x - 30), x + 22, y + 5, Theme.TEXT)
                    if (k.hover(x - 6, y, w + 12, ROW_H)) k.closeBox(x + w - 9, y + 2, changes { Presets.removePreset(category) })
                    y += ROW_H
                }
            }
        }

        fun redrawCards() { for (w in parent.nodeWidgets) w.invalidateCache() }

        /** A few tiers in this design, shown in place of a name. */
        fun tierSample(design: TierDesign) =
            ClientDialog.Menu.Picture(6 * 27) { g, x, y -> for (i in 0 until 6) ClientGui.TierLabel.draw(g, Voltage.entries[i + 1], x + i * 27, y, design) }

        /** A wire stepping down from one slot to another in this style, shown in place of a name. */
        fun wireSample(style: WireStyle) = ClientDialog.Menu.Picture(44) { g, x, y ->
            g.at(x, y, 0.5f) {
                with(ClientRender.Connections) {
                    beginBatch(g)
                    addPathToBatch(SCRATCH_PATH, path(4f, 3f, 84f, 17f, 1f, -1f, Float.NaN, SCRATCH_PATH, style), Theme.TEXT, 2.5f)
                    addDotToBatch(4f, 3f, 3f, Theme.WIRE_ITEM)
                    addDotToBatch(84f, 17f, 3f, Theme.WIRE_ITEM)
                    endBatch()
                }
            }
        }

        companion object {
            const val WIDTH = 344
            const val ROW_H = 18
            const val TRACK_W = 105
            /** What the ▾ after a value takes. */
            const val VALUE_END = 12
        }
    }

    /** What auto-connect would wire, by resource, so common ones (water, steam...) can be left out. */
    class AutoConnect(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 360, 280) {
        class ResourceEntry(val stack: Stack) {
            var wires = 0
            var selected = ON
        }

        var entries: List<ResourceEntry> = listOf()
        val scroll = ClientDialog.Scroll()

        fun open() {
            val candidates = scanCandidates(parent.graph)
            if (candidates.isEmpty()) {
                notice("gui.gregsheet.dialog.auto_connect.no_connections")
                return
            }
            entries = candidates
            scroll.toTop()
            visible = ON
        }

        val selectedWireCount get() = entries.filter { it.selected == ON }.sumOf { it.wires }
        fun selectAll(selected: Toggle) { for (e in entries) e.selected = selected }

        override fun renderModal(context: ClientDialog.ModalContext) {
            fitSize(360, 280)
            super.renderModal(context)
        }

        override fun draw(k: Kit, x: Int, y: Int) {
            frame(k, x, y, tr("dialog.auto_connect.title"))
            k.text(tr("dialog.auto_connect.desc"), x + 10, y + 30, Theme.MUTED)
            k.button(tr("dialog.auto_connect.select_all"), x + w - 170, y + 26, 74, 16) { selectAll(ON) }
            k.button(tr("dialog.auto_connect.deselect_all"), x + w - 92, y + 26, 82, 16) { selectAll(OFF) }
            k.list(scroll, entries, x + 10, y + 46, w - 20, h - 80, ROW_H) { entry, _, rx, ry, rw ->
                k.row(rx, ry, rw, ROW_H, OFF, null)
                k.checkbox("", rx, ry, rw, ROW_H, entry.selected) { entry.selected = entry.selected.other() }
                ClientRender.Ingredients.render(k.g, entry.stack, rx + 22, ry + 2)
                val wiresX = k.textRight(tr("dialog.auto_connect.wire_count", entry.wires), rx + rw - 6, ry + 6,
                    if (entry.selected == ON) Theme.MUTED else Theme.FAINT)
                k.text(k.fit(entry.stack.displayName, wiresX - rx - 50), rx + 42, ry + 6, if (entry.selected == ON) Theme.TEXT else Theme.FAINT)
            }
            val wires = selectedWireCount
            k.button(tr("cancel"), x + 10, y + h - 28, 80, 20, ::close)
            k.button(tr("dialog.auto_connect.connect_count", wires), x + 96, y + h - 28, w - 106, 20, Kit.Style.PRIMARY,
                if (wires > 0) Runnable { executeConnect() } else null)
        }

        override fun closesOnOutsideClick() = true
        override fun enter() { if (selectedWireCount > 0) executeConnect() }

        fun executeConnect() {
            val allowedIds = entries.filter { it.selected == ON }.mapNotNullTo(HashSet()) { it.stack.id }
            close()
            ClientGuiActions.Toolbar.performAutoConnectWithFilter(parent, allowedIds)
        }

        companion object {
            const val ROW_H = 20

            fun scanCandidates(graph: CoreModelGraph): List<ResourceEntry> {
                val byId = LinkedHashMap<ResourceLocation, ResourceEntry>()
                val index = ClientGuiActions.Toolbar.AutoConnectGraphIndex(graph)
                for (from in graph.nodes) {
                    for ((outIdx, out) in from.outputs.withIndex()) {
                        val fromFeedsJunction = !from.isJunction && index.isOutputFeedingJunction(graph, from.id, outIdx, null)
                        for (to in graph.nodes) {
                            if (from === to || (fromFeedsJunction && !to.isJunction)) continue
                            for ((inIdx, input) in to.inputs.withIndex()) {
                                if (!ClientGuiActions.Toolbar.canConnectPort(graph, index, from, out, to, inIdx, input)
                                    || index.isPortConnected(graph, from.id, outIdx, to.id, inIdx)) {
                                    continue
                                }
                                if (!from.isJunction && !to.isJunction) {
                                    val feedingJunction = index.findFeedingJunction(graph, to.id, inIdx)
                                    if (feedingJunction != null && index.isPortConnected(graph, from.id, outIdx, feedingJunction.id, 0)) continue
                                }
                                val key = out.id ?: input.id
                                if (key != null) byId.getOrPut(key) { ResourceEntry(out.copy()) }.wires++
                            }
                        }
                    }
                }
                return byId.values.sortedWith(compareBy<ResourceEntry> { -it.wires }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.stack.displayName })
            }
        }
    }

    /** The copies made of the board file, newest first: a click loads one in place of the board. */
    class Backups(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 340, 250) {
        val scroll = ClientDialog.Scroll()
        var files: List<File> = listOf()

        fun open() {
            visible = ON
            scroll.toTop()
            files = CoreStorage.Backups.list(CoreStorage.defaultSaveFile)
        }

        override fun closesOnOutsideClick() = true

        override fun renderModal(context: ClientDialog.ModalContext) {
            fitSize(340, 250)
            super.renderModal(context)
        }

        override fun draw(k: Kit, x: Int, y: Int) {
            frame(k, x, y, tr("backups.title"))
            k.list(scroll, files, x + 10, y + 24, w - 20, h - 44, 20) { file, _, rx, ry, rw ->
                k.rightHit(rx, ry, rw, 20) { openMenu { menu -> menu.add(tr("backups.open_folder")) { Util.getPlatform().openFile(file.parentFile) } } }
                k.row(rx, ry, rw, 20, OFF) {
                    parent.dialogManager.openConfirm(tr("backups.load_title"), tr("backups.load_desc"), tr("backups.load")) { restore(file) }
                }
                val sizeX = k.textRight(fmt("%.0f KB", Math.ceil(file.length() / 1024.0)), rx + rw - 6, ry + 6, Theme.FAINT)
                val pages = CoreStorage.Backups.pages(file)
                if (pages >= 0) k.textRight(tr(if (pages == 1) "backups.page" else "backups.pages", pages), sizeX - 12, ry + 6, Theme.MUTED)
                k.text(CoreStorage.Backups.`when`(file), rx + 6, ry + 6, Theme.TEXT)
            }
            if (files.isEmpty()) k.textCenter(tr("backups.empty"), x + w / 2, y + h / 2 - 4, Theme.MUTED)
            hint(k, tr("backups.hint"))
        }

        /** Loads a backup in place of the board (backing the board up first) and reopens the screen on it. */
        fun restore(backup: File) {
            try { CoreStorage.restoreBackup(backup) } catch (e: Exception) {
                notice("message.gregsheet.backup_load_fail")
                return
            }
            ClientGui.Prefs.applyPreferences()
            notice("message.gregsheet.backup_loaded", CoreStorage.Backups.`when`(backup))
            ClientGuiScreen.openScreen(parent)
        }
    }
}
