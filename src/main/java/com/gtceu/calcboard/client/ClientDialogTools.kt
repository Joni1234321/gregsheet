package com.gtceu.calcboard.client
import com.gtceu.calcboard.CalcBoardMod
import com.gtceu.calcboard.client.ClientDialog.Kit
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.item
import com.gtceu.calcboard.core.CoreUtil.text
import com.gtceu.calcboard.core.CoreUtil.toggle
import java.util.function.Consumer
import java.io.File
import kotlin.reflect.KMutableProperty0
import net.minecraft.Util
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
/** The smaller tool pop-ups: Settings, the Auto Connect filter and Backups. */
class ClientDialogTools {
    /** Settings dialog: a sidebar of tabs for HUD, units, Balance, presets and the web dashboard. */
    class Settings(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 510, 275) {
        enum class SettingsTab(val key: String) { HUD("tab_hud"), UNITS("tab_units"), RATIO("tab_ratio"), PRESETS("tab_presets"), WEB("tab_web") }
        /** One checkbox setting: its label, current value and what a click does. */
        data class Check(val label: () -> String, val checked: () -> Boolean, val toggle: () -> Unit)
        /** One "label ........ [value ▾]" dropdown: its name, the value in use and the menu of values. */
        class Choice(val labelKey: String, val text: () -> String, val picture: (() -> ClientDialog.Menu.Picture)?, val fill: Consumer<ClientDialog.Menu>)
        var activeTab = SettingsTab.HUD
        val presetScroll = ClientDialog.Scroll()
        val maxScaleInput = ClientGuiDock.newField(Component.empty(), 4)
        val hudChoices = listOf(choice("gui_scale_label", CoreModelTypes.GuiScale.entries, { it.displayName }, { CoreStorage.settings.boardGuiScale }) {
            CoreStorage.settings.boardGuiScale = it
            parent.onGuiScaleChanged()
        }, choice("show_pulse_anim", CoreModelTypes.WireAnimation.entries, { it.displayName }, { CoreStorage.settings.wireAnimationMode }) { CoreStorage.settings.wireAnimationMode = it }, choice("wire_style", CoreModelTypes.WireStyle.entries, { it.displayName }, { CoreStorage.settings.wireStyle }) { CoreStorage.settings.wireStyle = it }, choice("font", CoreModelTypes.Typeface.entries, { it.family }, { CoreStorage.typeface }) {
            CoreStorage.settings.typeface = it
            for (w in parent.nodeWidgets) w.invalidateCache()
        }, Choice("tier_labels", { "" }, { tierSample(CoreStorage.tierLabels) }) { m ->
            for (design in CoreModelTypes.TierDesign.entries) m.add(tierSample(design), changes {
                CoreStorage.settings.tierLabels = design
                for (w in parent.nodeWidgets) w.invalidateCache()
            })
        })

        val hudChecks = listOf(check("collapse_summary", CoreStorage.settings::summaryOverlayCollapsed), check("grid_snap", CoreStorage.settings::gridSnapEnabled), check("show_debug_info", CoreStorage.settings::showDebugInfo))
        val unitChoices = listOf(choice("time_unit_label", CoreModelTypes.RateUnit.entries, { it.suffix + " (" + text(it.translationKey) + ")" }, { CoreStorage.settings.timeUnit }) {
            CoreStorage.settings.timeUnit = it
            ClientGuiFormat.activeTimeUnit = it
        }, choice("fluid_unit_label", CoreModelTypes.FluidUnit.entries, { it.label + " (" + text(it.translationKey) + ")" }, { CoreStorage.settings.fluidUnitMode }) {
            CoreStorage.settings.fluidUnitMode = it
            ClientGuiFormat.activeFluidUnitMode = it
        }, choice("power_unit_label", CoreModelTypes.PowerDisplay.entries, { it.label }, { CoreStorage.settings.powerDisplayMode }) { CoreStorage.settings.powerDisplayMode = it })

        val ratioMode = listOf(choice("auto_ratio_default_mode", listOf(Toggle.OFF, Toggle.ON), { tr(if (it == Toggle.ON) "auto_ratio_mode_fractional" else "auto_ratio_mode_integer") }, { CoreStorage.settings.balanceFractionalDefault }) { CoreStorage.settings.balanceFractionalDefault = it })
        val tolerance = listOf(choice("surplus_tolerance_label", listOf(0.0, 0.01, 0.02, 0.05, 0.10, 0.20), { fmt("%.0f%% (%s)", it * 100.0, tr(if (it <= EPS) "exact_match_only" else "tolerance_allowed")) }, { CoreStorage.settings.harmonizeSurplusTolerance }) { CoreStorage.settings.harmonizeSurplusTolerance = it })

        val preserveUnits = Check({ tr("preserve_units") }, { ClientGui.Prefs.isPreserveUnitPreferences }) {
            val cur = ClientGui.Prefs.isPreserveUnitPreferences
            ClientGui.Prefs.setPreserveUnitPreferences(toggle(!cur))
            if (!cur) {
                ClientGui.Prefs.onTimeUnitChanged(CoreStorage.settings.timeUnit)
                ClientGui.Prefs.onFluidUnitModeChanged(CoreStorage.settings.fluidUnitMode)
            }
        }

        val pause = check("singleplayer_pause", CoreStorage.settings::pauseGameInSingleplayer)

        init {
            maxScaleInput.setFilter { it.matches(Regex("\\d*")) }
            maxScaleInput.setResponder { s ->
                if (s.isEmpty() || s.toInt() <= 0) return@setResponder
                CoreStorage.settings.maxHarmonizeScale = s.toInt()
                CoreStorage.saveForCurrentContext()
            }
        }

        fun openTab(tab: SettingsTab?) {
            if (tab != null) activeTab = tab
            visible = Toggle.ON
            maxScaleInput.value = CoreStorage.settings.maxHarmonizeScale.toString()
            maxScaleInput.setFocused(false)
        }

        fun changed() {
            CoreStorage.saveForCurrentContext()
            parent.rebuildWidgets()
            parent.markSummaryDirty()
        }

        /** The action, followed by saving and refreshing the board. */
        fun changes(action: () -> Unit) = Runnable {
            action()
            changed()
        }

        override fun renderModal(context: ClientDialog.ModalContext) {
            fitSize(510, 275)
            super.renderModal(context)
        }

        override fun draw(k: Kit, x: Int, y: Int) {
            frame(k, x, y, tr("title"))
            k.box(x, y + HEADER_H, SIDEBAR_WIDTH, h - HEADER_H, Theme.BAR, Theme.LINE)
            for (tab in SettingsTab.entries) { k.tab(tr(tab.key), x + 4, y + HEADER_H + 6 + tab.ordinal * (TAB_BTN_H + 4), SIDEBAR_WIDTH - 8, TAB_BTN_H, toggle(tab == activeTab)) { activeTab = tab } }
            val cx = x + SIDEBAR_WIDTH + 8
            val cy = y + HEADER_H + 8
            val cw = w - SIDEBAR_WIDTH - 16
            when (activeTab) {
                SettingsTab.HUD -> drawHud(k, cx, cy, cw)
                SettingsTab.UNITS -> drawUnits(k, cx, cy, cw)
                SettingsTab.RATIO -> drawRatio(k, cx, cy, cw)
                SettingsTab.PRESETS -> drawPresets(k, cx, cy, cw, h - HEADER_H - 16)
                SettingsTab.WEB -> drawWeb(k, cx, cy, cw)
            }
        }

        fun <T> choice(labelKey: String, values: List<T>, name: (T) -> String, current: () -> T, set: (T) -> Unit) = Choice(labelKey, { name(current()) }, null) { m -> for (v in values) m.add(name(v), changes { set(v) }) }

        /** A few tiers in this design, shown in the dropdown in place of a name. */
        fun tierSample(design: CoreModelTypes.TierDesign) = ClientDialog.Menu.Picture(6 * 27) { g, x, y -> for (i in 0 until 6) ClientGui.TierLabel.draw(g, CoreModelTypes.Voltage.entries[i + 1], x + i * 27, y, design) }

        /** The choices one under another, 24 apart: the name on the left, and on the right a field that opens its menu under itself. */
        fun drawChoices(k: Kit, choices: List<Choice>, x: Int, y: Int, w: Int) {
            for ((i, c) in choices.withIndex()) {
                val fy = y + i * 24
                val hov = k.hit(x + w - 4 - CHOICE_W, fy, CHOICE_W, 18) { openMenu(x + w - 4 - CHOICE_W, fy + 18, c.fill) }
                k.text(tr(c.labelKey), x, fy + 5, Theme.TEXT)
                k.box(x + w - 4 - CHOICE_W, fy, CHOICE_W, 18, if (hov) Theme.CARD_LINE else Theme.SLOT, if (hov) Theme.HOVER_LINE else Theme.SLOT_LINE)
                if (c.picture != null) { c.picture.invoke().draw(k.g, x + w + 1 - CHOICE_W, fy + 4) }
                else { k.text(k.fit(c.text(), CHOICE_W - 20), x + w + 1 - CHOICE_W, fy + 5, Theme.TEXT) }
                k.textRight("▾", x + w - 9, fy + 5, Theme.MUTED)
            }
        }

        fun drawChecks(k: Kit, checks: List<Check>, x: Int, y: Int, w: Int) { for ((i, c) in checks.withIndex()) k.checkbox(c.label(), x, y + i * 24, w, 22, toggle(c.checked()), changes(c.toggle)) }

        /** GUI scale, HUD overlays, animations and card layout. */
        fun drawHud(k: Kit, x: Int, y: Int, w: Int) {
            k.text(tr("hud_desc"), x, y, Theme.MUTED)
            drawChoices(k, hudChoices, x, y + 18, w)
            drawChecks(k, hudChecks, x, y + 142, w)
        }

        /** Measurement units, rate display and game pause (singleplayer only). */
        fun drawUnits(k: Kit, x: Int, y: Int, w: Int) {
            k.text(tr("units_desc"), x, y, Theme.MUTED)
            drawChoices(k, unitChoices, x, y + 18, w)
            drawChecks(k, if (Minecraft.getInstance().hasSingleplayerServer()) listOf(preserveUnits, pause) else listOf(preserveUnits), x, y + 98, w)
        }

        /** Balance preferences, harmonize limits and tolerances. */
        fun drawRatio(k: Kit, x: Int, y: Int, w: Int) {
            k.text(tr("ratio_desc"), x, y, Theme.MUTED)
            drawChoices(k, ratioMode, x, y + 14, w)
            k.checkbox(tr("preserve_fractional_anchor"), x, y + 36, w, 18, toggle(CoreStorage.isPreserveFractionalAnchor), changes { CoreStorage.settings.preserveFractionalAnchor = CoreStorage.settings.preserveFractionalAnchor.other() })
            k.text(tr("max_harmonize_scale_label"), x, y + 60, Theme.TEXT)
            k.button("-", x + w - 84, y + 56, 16, 16) { setScale(Math.max(1, CoreStorage.settings.maxHarmonizeScale - 1)) }
            k.input(maxScaleInput, x + w - 66, y + 56, 44, 16)
            k.button("+", x + w - 20, y + 56, 16, 16) { setScale(Math.min(256, CoreStorage.settings.maxHarmonizeScale + 1)) }
            for ((i, scale) in SCALE_PRESETS.withIndex()) k.tab("${scale}x", x + w - 190 + i * 31, y + 76, 28, 14, toggle(scale == CoreStorage.settings.maxHarmonizeScale)) { setScale(scale) }
            drawChoices(k, tolerance, x, y + 96, w)
            val hintY = y + 118
            k.box(x, hintY, w - 4, 52, Theme.CARD, Theme.LINE)
            k.text(tr("ratio_hint_title"), x + 8, hintY + 5, Theme.TEXT)
            for (i in 1..3) k.text(tr("ratio_hint_line$i"), x + 8, hintY + 6 + i * 12, Theme.MUTED)
        }

        fun setScale(value: Int) {
            CoreStorage.settings.maxHarmonizeScale = value
            maxScaleInput.value = value.toString()
            changed()
        }

        /** Machine category default presets: browse and clear. */
        fun drawPresets(k: Kit, x: Int, y: Int, w: Int, h: Int) {
            k.text(tr("presets_desc"), x, y, Theme.MUTED)
            val presets = CoreModelTypes.Presets.allPresets
            if (presets.isEmpty()) {
                k.text(tr("no_presets"), x + 4, y + 28, Theme.MUTED)
                k.text(tr("no_presets_hint"), x + 4, y + 42, Theme.FAINT)
                return
            }
            k.button(tr("clear_all_presets"), x + w - 68, y - 2, 64, 16, Kit.Style.DANGER, changes { CoreModelTypes.Presets.clearAll() })
            k.list(presetScroll, presets.entries.toList(), x, y + 18, w - 4, h - 18, 24) { (catId, preset), _, rx, ry, rw ->
                k.row(rx, ry, rw, 24, Toggle.OFF, null)
                preset.machineIcon?.let { item(it) }?.let { k.g.renderItem(ItemStack(it), rx + 4, ry + 4) }
                k.text(k.fit(catId.toString(), 124), rx + 26, ry + 8, Theme.TEXT)
                val parts = ArrayList<String>()
                if (preset.build == Build.MULTIBLOCK) parts.add(text("gui.gtcalcboard.multiblock_badge"))
                parts.add(preset.targetTier.name)
                if (preset.parallel > 1) parts.add(text("gui.gtcalcboard.parallel", preset.parallel))
                if (preset.addons.isNotEmpty()) parts.add(tr("preset_addons", preset.addons.size))
                k.text(k.fit(parts.joinToString(", "), rw - 186), rx + 156, ry + 8, Theme.MUTED)
                k.button("✕", rx + rw - 24, ry + 3, 20, 18, Kit.Style.DANGER, changes { CoreModelTypes.Presets.removePreset(catId) })
            }
        }

        /** Turns the local web dashboard on and off. */
        fun drawWeb(k: Kit, x: Int, y: Int, w: Int) {
            k.text(tr("web_server_section"), x, y, Theme.MUTED)
            k.checkbox(tr("enable_web_server"), x, y + 12, w, 20, toggle(CalcBoardMod.Config.ENABLE_LOCAL_WEB_SERVER.get())) {
                val wasEnabled = CalcBoardMod.Config.ENABLE_LOCAL_WEB_SERVER.get()
                CalcBoardMod.Config.ENABLE_LOCAL_WEB_SERVER.set(!wasEnabled)
                CalcBoardMod.Config.SPEC.save()
                if (wasEnabled) { ClientWeb.stop() }
                else {
                    ClientWeb.start()
                    ClientWeb.SyncBus.publishCurrentBoard()
                }
            }
        }

        override fun closesOnOutsideClick() = true

        companion object {
            const val SIDEBAR_WIDTH = 125
            /** Wide enough for the longest value in Consolas. */
            const val CHOICE_W = 184
            const val HEADER_H = 20
            const val TAB_BTN_H = 24
            val SCALE_PRESETS = listOf(4, 8, 16, 32, 64, 128)
            fun tr(key: String, vararg args: Any?) = text("gui.gtcalcboard.settings.$key", *args)
            fun check(key: String, setting: KMutableProperty0<Toggle>) = Check({ tr(key) }, { setting.get() == Toggle.ON }) { setting.set(setting.get().other()) }
        }
    }

    /** What auto-connect would wire, by resource, so common ones (water, steam...) can be left out. */
    class AutoConnect(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 360, 280) {
        class ResourceEntry(val stack: CoreModelRecipe.Stack) {
            var wires = 0
            var selected = Toggle.ON
        }

        var entries: List<ResourceEntry> = listOf()
        val scroll = ClientDialog.Scroll()

        fun open() {
            val candidates = scanCandidates(parent.graph)
            if (candidates.isEmpty()) {
                ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.dialog.auto_connect.no_connections"))
                return
            }
            entries = candidates
            scroll.toTop()
            visible = Toggle.ON
        }

        val selectedWireCount get() = entries.filter { it.selected == Toggle.ON }.sumOf { it.wires }
        fun selectAll(selected: Toggle) { for (e in entries) e.selected = selected }

        override fun renderModal(context: ClientDialog.ModalContext) {
            fitSize(360, 280)
            super.renderModal(context)
        }

        override fun draw(k: Kit, x: Int, y: Int) {
            frame(k, x, y, tr("title"))
            k.text(tr("desc"), x + 10, y + 30, Theme.MUTED)
            k.button(tr("select_all"), x + w - 170, y + 26, 74, 16) { selectAll(Toggle.ON) }
            k.button(tr("deselect_all"), x + w - 92, y + 26, 82, 16) { selectAll(Toggle.OFF) }
            k.list(scroll, entries, x + 10, y + 46, w - 20, h - 80, ROW_H) { entry, _, rx, ry, rw ->
                k.row(rx, ry, rw, ROW_H, Toggle.OFF, null)
                k.checkbox("", rx, ry, rw, ROW_H, entry.selected) { entry.selected = entry.selected.other() }
                ClientRender.Ingredients.render(k.g, entry.stack, rx + 22, ry + 2)
                val wiresX = k.textRight(tr("wire_count", entry.wires), rx + rw - 6, ry + 6, if (entry.selected == Toggle.ON) Theme.MUTED else Theme.FAINT)
                k.text(k.fit(entry.stack.displayName, wiresX - rx - 50), rx + 42, ry + 6, if (entry.selected == Toggle.ON) Theme.TEXT else Theme.FAINT)
            }
            val wires = selectedWireCount
            k.button(text("gui.gtcalcboard.cancel"), x + 10, y + h - 28, 80, 20, ::close)
            k.button(tr("connect_count", wires), x + 96, y + h - 28, w - 106, 20, Kit.Style.PRIMARY, if (wires > 0) Runnable { executeConnect() } else null)
        }

        override fun closesOnOutsideClick() = true
        override fun enter() { if (selectedWireCount > 0) executeConnect() }

        fun executeConnect() {
            val allowedIds = entries.filter { it.selected == Toggle.ON }.mapNotNullTo(HashSet()) { it.stack.id }
            close()
            ClientGuiActions.Toolbar.performAutoConnectWithFilter(parent, allowedIds)
        }

        companion object {
            const val ROW_H = 20
            fun tr(key: String, vararg args: Any?) = text("gui.gtcalcboard.dialog.auto_connect.$key", *args)

            fun scanCandidates(graph: CoreModelGraph): List<ResourceEntry> {
                val byId = LinkedHashMap<ResourceLocation, ResourceEntry>()
                val index = ClientGuiActions.Toolbar.AutoConnectGraphIndex(graph)
                for (from in graph.nodes) {
                    for ((outIdx, out) in from.outputs.withIndex()) {
                        val fromFeedsJunction = !from.isJunction && index.isOutputFeedingJunction(graph, from.id, outIdx, null)
                        for (to in graph.nodes) {
                            if (from === to || (fromFeedsJunction && !to.isJunction)) continue
                            for ((inIdx, input) in to.inputs.withIndex()) {
                                if (!ClientGuiActions.Toolbar.canConnectPort(graph, index, from, out, to, inIdx, input) || index.isPortConnected(graph, from.id, outIdx, to.id, inIdx)) continue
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
            visible = Toggle.ON
            scroll.toTop()
            files = CoreStorage.Backups.list(CoreStorage.defaultSaveFile)
        }

        override fun closesOnOutsideClick() = true

        override fun renderModal(context: ClientDialog.ModalContext) {
            fitSize(340, 250)
            super.renderModal(context)
        }

        override fun draw(k: Kit, x: Int, y: Int) {
            frame(k, x, y, text("gui.gtcalcboard.backups.title"))
            k.list(scroll, files, x + 10, y + 24, w - 20, h - 44, 20) { file, _, rx, ry, rw ->
                k.rightHit(rx, ry, rw, 20) { openMenu { menu -> menu.add(text("gui.gtcalcboard.backups.open_folder")) { Util.getPlatform().openFile(file.parentFile) } } }
                k.row(rx, ry, rw, 20, Toggle.OFF) { parent.dialogManager.openConfirm(text("gui.gtcalcboard.backups.load_title"), text("gui.gtcalcboard.backups.load_desc"), text("gui.gtcalcboard.backups.load")) { restore(file) } }
                val sizeX = k.textRight(fmt("%.0f KB", Math.ceil(file.length() / 1024.0)), rx + rw - 6, ry + 6, Theme.FAINT)
                val pages = CoreStorage.Backups.pages(file)
                if (pages >= 0) k.textRight(text(if (pages == 1) "gui.gtcalcboard.backups.page" else "gui.gtcalcboard.backups.pages", pages), sizeX - 12, ry + 6, Theme.MUTED)
                k.text(CoreStorage.Backups.`when`(file), rx + 6, ry + 6, Theme.TEXT)
            }
            if (files.isEmpty()) k.textCenter(text("gui.gtcalcboard.backups.empty"), x + w / 2, y + h / 2 - 4, Theme.MUTED)
            hint(k, text("gui.gtcalcboard.backups.hint"))
        }

        /** Loads a backup in place of the board (backing the board up first) and reopens the screen on it. */
        fun restore(backup: File) {
            try { CoreStorage.restoreBackup(backup) } catch (e: Exception) {
                ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.backup_load_fail"))
                return
            }
            ClientGui.Prefs.applyPreferences()
            ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.backup_loaded", CoreStorage.Backups.`when`(backup)))
            ClientGuiScreen.openScreen(parent)
        }
    }
}
