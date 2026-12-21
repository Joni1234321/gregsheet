package com.gtceu.calcboard.client
import com.gtceu.calcboard.CalcBoardMod
import com.gtceu.calcboard.client.ClientDialog.Kit
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.clamp
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.item
import com.gtceu.calcboard.core.CoreUtil.text
import com.gtceu.calcboard.core.CoreUtil.toggle
import java.io.File
import java.util.ArrayDeque
import kotlin.reflect.KMutableProperty0
import net.minecraft.Util
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
/** The smaller tool pop-ups: Settings, Batch Run, the Auto Connect filter and Backups. */
class ClientDialogTools {
    /** Settings dialog: a sidebar of tabs for HUD, units, Balance, presets and the web dashboard. */
    class Settings(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 510, 275) {
        enum class SettingsTab(val key: String) { HUD("tab_hud"), UNITS("tab_units"), RATIO("tab_ratio"), PRESETS("tab_presets"), WEB("tab_web") }
        /** One checkbox setting: its label, current value and what a click does. */
        data class Check(val label: () -> String, val checked: () -> Boolean, val toggle: () -> Unit)
        /** One "label ........ [value]" button that cycles a setting. */
        data class Cycle(val labelKey: String, val text: () -> String, val action: () -> Unit)
        var activeTab = SettingsTab.HUD
        val presetScroll = ClientDialog.Scroll()
        val maxScaleInput = ClientGuiDock.newField(Component.empty(), 4)
        val hudChecks = listOf(Check({ tr("show_pulse_anim") + ": " + CoreStorage.wireAnimationMode.displayName }, { CoreStorage.isShowWirePulseAnimation }, { CoreStorage.cycleWireAnimationMode() }), check("collapse_summary", CoreStorage.settings::summaryOverlayCollapsed), Check({ tr("wire_style") + ": " + CoreStorage.wireStyle.displayName }, { CoreStorage.wireStyle != CoreModelTypes.WireStyle.CURVED }, { CoreStorage.cycleWireStyle() }), Check({ tr("font") + ": " + CoreStorage.typeface.family }, { CoreStorage.typeface != CoreModelTypes.Typeface.PIXEL }, {
            CoreStorage.cycleTypeface()
            for (w in parent.nodeWidgets) w.invalidateCache()
        }), check("grid_snap", CoreStorage.settings::gridSnapEnabled), check("show_debug_info", CoreStorage.settings::showDebugInfo))
        val cycles = listOf(Cycle("time_unit_label", { CoreStorage.timeUnit.suffix + " (" + text(CoreStorage.timeUnit.translationKey) + ")" }, { ClientGuiFormat.activeTimeUnit = CoreStorage.cycleTimeUnit() }), Cycle("fluid_unit_label", { CoreStorage.fluidUnitMode.label + " (" + text(CoreStorage.fluidUnitMode.translationKey) + ")" }, { ClientGuiFormat.activeFluidUnitMode = CoreStorage.cycleFluidUnitMode() }), Cycle("power_unit_label", { CoreStorage.powerDisplayMode.label }, { CoreStorage.cyclePowerDisplayMode() }))

        val preserveUnits = Check({ tr("preserve_units") }, { ClientGui.Prefs.isPreserveUnitPreferences }) {
            val cur = ClientGui.Prefs.isPreserveUnitPreferences
            ClientGui.Prefs.setPreserveUnitPreferences(toggle(!cur))
            if (!cur) {
                ClientGui.Prefs.onTimeUnitChanged(CoreStorage.timeUnit)
                ClientGui.Prefs.onFluidUnitModeChanged(CoreStorage.fluidUnitMode)
            }
        }

        val pause = check("singleplayer_pause", CoreStorage.settings::pauseGameInSingleplayer)

        init {
            maxScaleInput.setFilter { it.matches(Regex("\\d*")) }
            maxScaleInput.setResponder { s ->
                if (s.isEmpty() || s.toInt() <= 0) return@setResponder
                CoreStorage.maxHarmonizeScale = s.toInt()
                CoreStorage.saveForCurrentContext()
            }
        }

        fun openTab(tab: SettingsTab?) {
            if (tab != null) activeTab = tab
            visible = Toggle.ON
            maxScaleInput.value = CoreStorage.maxHarmonizeScale.toString()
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

        fun drawChecks(k: Kit, checks: List<Check>, x: Int, y: Int, w: Int) { for ((i, c) in checks.withIndex()) k.checkbox(c.label(), x, y + i * 24, w, 22, toggle(c.checked()), changes(c.toggle)) }

        /** GUI scale, HUD overlays, animations and card layout. */
        fun drawHud(k: Kit, x: Int, y: Int, w: Int) {
            k.text(tr("hud_desc"), x, y, Theme.MUTED)
            k.text(tr("gui_scale_label"), x, y + 25, Theme.TEXT)
            k.button(CoreStorage.boardGuiScale.displayName, x + w - 124, y + 20, 120, 20) {
                CoreStorage.cycleBoardGuiScale()
                changed()
                parent.onGuiScaleChanged()
            }
            drawChecks(k, hudChecks, x, y + 46, w)
        }

        /** Measurement units, rate display and game pause (singleplayer only). */
        fun drawUnits(k: Kit, x: Int, y: Int, w: Int) {
            k.text(tr("units_desc"), x, y, Theme.MUTED)
            for ((i, c) in cycles.withIndex()) {
                k.text(tr(c.labelKey), x, y + 25 + i * 26, Theme.TEXT)
                k.button(c.text(), x + w - 154, y + 20 + i * 26, 150, 20, changes(c.action))
            }
            drawChecks(k, if (Minecraft.getInstance().hasSingleplayerServer()) listOf(preserveUnits, pause) else listOf(preserveUnits), x, y + 98, w)
        }

        /** Balance preferences, harmonize limits and tolerances. */
        fun drawRatio(k: Kit, x: Int, y: Int, w: Int) {
            val btnX = x + w - 154
            k.text(tr("ratio_desc"), x, y, Theme.MUTED)
            k.text(tr("auto_ratio_default_mode"), x, y + 18, Theme.TEXT)
            k.button(tr(if (CoreStorage.isBalanceFractionalDefault) "auto_ratio_mode_fractional" else "auto_ratio_mode_integer"), btnX, y + 14, 150, 18, changes { CoreStorage.settings.balanceFractionalDefault = CoreStorage.settings.balanceFractionalDefault.other() })
            k.checkbox(tr("preserve_fractional_anchor"), x, y + 36, w, 18, toggle(CoreStorage.isPreserveFractionalAnchor), changes { CoreStorage.settings.preserveFractionalAnchor = CoreStorage.settings.preserveFractionalAnchor.other() })
            k.text(tr("max_harmonize_scale_label"), x, y + 60, Theme.TEXT)
            k.button("-", x + w - 84, y + 56, 16, 16) { setScale(Math.max(1, CoreStorage.maxHarmonizeScale - 1)) }
            k.input(maxScaleInput, x + w - 66, y + 56, 44, 16)
            k.button("+", x + w - 20, y + 56, 16, 16) { setScale(Math.min(256, CoreStorage.maxHarmonizeScale + 1)) }
            for ((i, scale) in SCALE_PRESETS.withIndex()) k.tab("${scale}x", x + w - 190 + i * 31, y + 76, 28, 14, toggle(scale == CoreStorage.maxHarmonizeScale)) { setScale(scale) }
            k.text(tr("surplus_tolerance_label"), x, y + 100, Theme.TEXT)
            val tol = CoreStorage.harmonizeSurplusTolerance
            k.button(fmt("%.0f%% (%s)", tol * 100.0, tr(if (tol <= EPS) "exact_match_only" else "tolerance_allowed")), btnX, y + 96, 150, 18, changes { CoreStorage.cycleHarmonizeSurplusTolerance() })
            val hintY = y + 118
            k.box(x, hintY, w - 4, 52, Theme.CARD, Theme.LINE)
            k.text(tr("ratio_hint_title"), x + 8, hintY + 5, Theme.TEXT)
            for (i in 1..3) k.text(tr("ratio_hint_line$i"), x + 8, hintY + 6 + i * 12, Theme.MUTED)
        }

        fun setScale(value: Int) {
            CoreStorage.maxHarmonizeScale = value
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
            const val HEADER_H = 20
            const val TAB_BTN_H = 24
            val SCALE_PRESETS = listOf(4, 8, 16, 32, 64, 128)
            fun tr(key: String, vararg args: Any?) = text("gui.gtcalcboard.settings.$key", *args)
            fun check(key: String, setting: KMutableProperty0<Toggle>) = Check({ tr(key) }, { setting.get() == Toggle.ON }) { setting.set(setting.get().other()) }
        }
    }

    /** Batch Run: how long an amount of input lasts, or what it takes to make an amount of output. */
    class BatchRun(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 480, 290) {
        data class Row(val stack: CoreModelRecipe.Stack, val amount: Double, val kind: RowKind)
        /** A breakdown row: an input used up, an output made, or an output thrown away. */
        enum class RowKind(val sign: String, val color: Int) { INPUT("-", Theme.PROBLEM), OUTPUT("+", Theme.POWER), VOIDED("", Theme.VOIDED) }
        var modeSide = Side.INPUT
        var selectedIngredient: CoreModelRecipe.Stack? = null
        val amountEditBox = ClientGuiDock.newField(Component.empty(), 32)
        var currentResult = CoreSolver.Batch.Result.empty()
        var candidateOffset = 0
        /** The inputs column and the outputs column. */
        val scroll = listOf(ClientDialog.Scroll(), ClientDialog.Scroll())
        init { amountEditBox.setResponder { recalculate() } }

        fun open(preselected: CoreModelRecipe.Stack?, side: Side) {
            visible = Toggle.ON
            modeSide = side
            resetScroll()
            val candidates = getCandidates(effectiveSummary)
            selectedIngredient = findMatchingStack(candidates, preselected) ?: preselected ?: candidates.firstOrNull()
            adjustCandidateOffsetToSelected(candidates)
            amountEditBox.value = getDefaultAmountString(selectedIngredient)
            amountEditBox.setFocused(true)
            recalculate()
        }

        override fun closesOnOutsideClick() = true

        fun resetScroll() {
            candidateOffset = 0
            for (s in scroll) s.toTop()
        }

        fun getDefaultAmountString(stack: CoreModelRecipe.Stack?) = when {
            stack == null -> "100"
            stack.isFluid -> if (stack.amount >= 1000.0) ClientGuiFormat.formatEditAmount(stack.amount, stack.type) else "10000mB"
            else -> if (stack.amount > 1.0) ClientGuiFormat.formatEditAmount(stack.amount, stack.type) else "64"
        }

        fun recalculate() {
            val summary = effectiveSummary
            val selected = selectedIngredient
            currentResult = if (summary == null || selected == null) CoreSolver.Batch.Result.empty() else CoreSolver.Batch.calculate(summary, selected, ClientGuiFormat.parseBatchAmount(amountEditBox.value, selected.type), modeSide)
        }

        fun switchMode(side: Side) {
            if (modeSide == side) return
            modeSide = side
            resetScroll()
            val candidates = getCandidates(effectiveSummary)
            if (findMatchingStack(candidates, selectedIngredient) == null) {
                selectedIngredient = candidates.firstOrNull()
                amountEditBox.value = getDefaultAmountString(selectedIngredient)
            }
            adjustCandidateOffsetToSelected(candidates)
            recalculate()
        }

        fun selectCandidate(stack: CoreModelRecipe.Stack) {
            if (stack == selectedIngredient) return
            selectedIngredient = stack
            amountEditBox.value = getDefaultAmountString(stack)
            recalculate()
        }

        override fun draw(k: Kit, x: Int, y: Int) {
            frame(k, x, y, tr("title"))
            k.tab(tr("tab_input"), x + 12, y + 26, TAB_W, 18, toggle(modeSide == Side.INPUT)) { switchMode(Side.INPUT) }
            k.tab(tr("tab_output"), x + 18 + TAB_W, y + 26, TAB_W, 18, toggle(modeSide == Side.OUTPUT)) { switchMode(Side.OUTPUT) }
            drawCandidates(k, x + 12, y + 62, effectiveSummary)
            k.text(tr("amount_label"), x + 322, y + 48, Theme.MUTED)
            k.input(amountEditBox, x + 322, y + 62, 146, 18)
            // Summary bar: duration on the left, energy and machine count on the right
            k.box(x + 12, y + 96, w - 24, 22, Theme.CARD, Theme.LINE)
            drawDuration(k, x + 20, y + 103)
            drawEnergy(k, x + w - 20, y + 103)
            k.text(tr("required_inputs"), x + 12, y + 122, Theme.MUTED)
            k.text(tr("produced_outputs"), x + 18 + COL_W, y + 122, Theme.MUTED)
            for (col in 0 until 2) { drawList(k, col, x + 12 + col * (COL_W + 6), y + 136, COL_W, h - 144) }
        }

        fun drawCandidates(k: Kit, areaX: Int, stripY: Int, summary: CoreSolverSummary.Balance?) {
            k.text(tr("select_resource"), areaX, stripY - 14, Theme.MUTED)
            val candidates = getCandidates(summary)
            if (summary == null || candidates.isEmpty()) {
                k.text(tr(if (modeSide == Side.INPUT) "no_inputs" else "no_outputs"), areaX + 4, stripY + 10, Theme.FAINT)
                return
            }
            val paged = candidates.size > VISIBLE_CANDIDATE_COUNT
            val startX = areaX + (if (paged) 16 else 0)
            if (paged) {
                k.button("◀", areaX, stripY, 12, CHIP_H, if (candidateOffset > 0) Runnable { candidateOffset-- } else null)
                k.button("▶", startX + VISIBLE_CANDIDATE_COUNT * (CHIP_W + 4), stripY, 12, CHIP_H, if (candidateOffset + VISIBLE_CANDIDATE_COUNT < candidates.size) Runnable { candidateOffset++ } else null)
            }
            for (i in candidateOffset until Math.min(candidates.size, candidateOffset + VISIBLE_CANDIDATE_COUNT)) {
                val c = candidates[i]
                val cx = startX + (i - candidateOffset) * (CHIP_W + 4)
                val selected = toggle(c == selectedIngredient)
                if (k.tab("", cx, stripY, CHIP_W, CHIP_H, selected) { selectCandidate(c) }) { k.tooltip = listOf(Component.literal(c.displayName), ClientDialog.line(text("gui.gtcalcboard.summary.rate", ClientGuiFormat.formatExactRate(rateOf(summary, c), c)), Theme.MUTED)) }
                ClientRender.Ingredients.render(k.g, c, cx + 4, stripY + 7)
                k.text(k.font.plainSubstrByWidth(c.displayName, CHIP_W - 24), cx + 22, stripY + 5, if (selected == Toggle.ON) Theme.SELECTED else Theme.TEXT)
                k.text(k.font.plainSubstrByWidth(ClientGuiFormat.formatRate(rateOf(summary, c), c), CHIP_W - 24), cx + 22, stripY + 16, Theme.MUTED)
            }
        }

        fun rateOf(summary: CoreSolverSummary.Balance, stack: CoreModelRecipe.Stack) = (if (modeSide == Side.INPUT) summary.rawInputs else summary.netOutputs).getOrDefault(stack, 0.0)

        fun drawDuration(k: Kit, x: Int, y: Int) {
            val seconds = currentResult.durationSeconds
            var end = k.text(tr("duration") + ": ", x, y, Theme.MUTED)
            if (seconds <= 0.0) { k.text("0s", end, y, Theme.MUTED) }
            else if (currentResult.isInfinite) { k.text(tr("duration_infinite"), end, y, Theme.PROBLEM) }
            else {
                end = k.text(ClientGuiFormat.formatETA(seconds), end, y, Theme.TEXT)
                k.text(fmt("(%.1fs / %,dt)", seconds, currentResult.durationTicks), end + 6, y, Theme.FAINT)
            }
        }

        /** Machine count and energy, from the right. A positive EU value is a drain; FE and SU are the other way round. */
        fun drawEnergy(k: Kit, right: Int, y: Int) {
            var r = k.textRight(text("gui.gtcalcboard.summary.machines") + ": " + currentResult.totalMachineCount, right, y, Theme.MUTED)
            r = drawEnergy(k, currentResult.totalEnergySU, " SU·s", r, y)
            r = drawEnergy(k, currentResult.totalEnergyFE, " FE", r, y)
            drawEnergy(k, -currentResult.totalEnergyEU, " EU", r, y)
        }

        /** One breakdown column: required inputs (col 0) or produced and voided outputs (col 1). */
        fun drawList(k: Kit, col: Int, cx: Int, cy: Int, cw: Int, ch: Int) {
            val rows: List<Row> = when {
                // Nothing to list: the bar above says the rate is zero.
                currentResult.isInfinite -> listOf()
                col == 0 -> currentResult.requiredInputs.map { (s, a) -> Row(s, a, RowKind.INPUT) }
                else -> currentResult.producedOutputs.map { (s, a) -> Row(s, a, RowKind.OUTPUT) } + currentResult.voidedOutputs.map { (s, a) -> Row(s, a, RowKind.VOIDED) }
            }
            k.list(scroll[col], rows, cx, cy, cw, ch, ROW_HEIGHT) { row, _, rx, ry, rw ->
                val stack = row.stack
                val sel = selectedIngredient
                val isRef = toggle(row.kind != RowKind.VOIDED && sel != null && (stack.matchesOrAlternative(sel) || sel.matchesOrAlternative(stack)))
                if (k.row(rx, ry, rw, ROW_HEIGHT, isRef, null)) { k.tooltip = listOf(Component.literal(stack.displayName), ClientDialog.line(text("gui.gtcalcboard.amount") + " " + ClientGuiFormat.formatExactBatchAmount(row.amount, stack.type), Theme.MUTED)) }
                ClientRender.Ingredients.render(k.g, stack, rx + 4, ry + 1)
                val amountX = k.textRight(row.kind.sign + ClientGuiFormat.formatRecipeBatchAmount(row.amount, stack), rx + rw - 5, ry + 5, row.kind.color)
                k.text(k.fit(stack.displayName, amountX - rx - 30), rx + 24, ry + 5, if (row.kind == RowKind.VOIDED) Theme.MUTED else if (isRef == Toggle.ON) Theme.SELECTED else Theme.TEXT)
            }
            if (rows.isEmpty()) k.text(tr(if (currentResult.isInfinite) "duration_infinite" else if (col == 0) "no_inputs" else "no_outputs"), cx + 8, cy + 8, Theme.FAINT)
        }

        /** The wheel over the item chips pages through them. */
        override fun mouseScrolled(mouseX: Double, mouseY: Double, delta: Double): Boolean {
            if (ClientDialog.inside(mouseX, mouseY, x() + 12, y() + 62, 306, 30)) candidateOffset = clamp(candidateOffset - Math.signum(delta).toInt(), 0, Math.max(0, getCandidates(effectiveSummary).size - VISIBLE_CANDIDATE_COUNT))
            return super.mouseScrolled(mouseX, mouseY, delta)
        }

        val effectiveSummary: CoreSolverSummary.Balance? get() = parent.cachedSummary ?: CoreSolverSummary.computeSummary(parent.graph)
        fun getCandidates(summary: CoreSolverSummary.Balance?): List<CoreModelRecipe.Stack> = if (summary == null) listOf() else (if (modeSide == Side.INPUT) summary.rawInputs else summary.netOutputs).keys.toList()
        fun findMatchingStack(candidates: List<CoreModelRecipe.Stack>, target: CoreModelRecipe.Stack?) = if (target == null) null else candidates.firstOrNull { it == target || it.matchesOrAlternative(target) || target.matchesOrAlternative(it) }

        fun adjustCandidateOffsetToSelected(candidates: List<CoreModelRecipe.Stack>) {
            val sel = selectedIngredient ?: return
            val i = candidates.indexOfFirst { it == sel || it.matchesOrAlternative(sel) }
            if (i < 0) return
            if (i < candidateOffset) { candidateOffset = i }
            else if (i >= candidateOffset + VISIBLE_CANDIDATE_COUNT) { candidateOffset = Math.max(0, i - VISIBLE_CANDIDATE_COUNT + 1) }
        }

        companion object {
            const val VISIBLE_CANDIDATE_COUNT = 3
            const val ROW_HEIGHT = 18
            const val TAB_W = 150
            const val CHIP_W = 88
            const val CHIP_H = 30
            const val COL_W = (480 - 30) / 2
            fun tr(key: String) = text("gui.gtcalcboard.dialog.batch_run.$key")

            fun drawEnergy(k: Kit, made: Double, unit: String, right: Int, y: Int): Int {
                if (Math.abs(made) <= 0.01) return right
                return k.textRight((if (made > 0) "+" else "-") + CoreUtil.Numbers.formatCompactNumber(Math.abs(made)) + unit, right - 10, y, if (made > 0) Theme.POWER else Theme.OUTPUT)
            }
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
                for (from in graph.nodes) {
                    for ((outIdx, out) in from.outputs.withIndex()) {
                        val fromFeedsJunction = !from.isJunction && isOutputFeedingJunction(graph, from.id, outIdx)
                        for (to in graph.nodes) {
                            if (from === to || (fromFeedsJunction && !to.isJunction)) continue
                            for ((inIdx, input) in to.inputs.withIndex()) {
                                if (!canConnectPort(graph, from, out, to, inIdx, input) || isPortConnected(graph, from.id, outIdx, to.id, inIdx)) continue
                                if (!from.isJunction && !to.isJunction) {
                                    val feedingJunction = findFeedingJunction(graph, to.id, inIdx)
                                    if (feedingJunction != null && isPortConnected(graph, from.id, outIdx, feedingJunction.id, 0)) continue
                                }
                                val key = out.id ?: input.id
                                if (key != null) byId.getOrPut(key) { ResourceEntry(out.copy()) }.wires++
                            }
                        }
                    }
                }
                return byId.values.sortedWith(compareBy<ResourceEntry> { -it.wires }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.stack.displayName })
            }

            /** True if the output already reaches that input, directly or through junctions. */
            fun isPortConnected(graph: CoreModelGraph, fromNodeId: String, outIdx: Int, toNodeId: String, inIdx: Int): Boolean {
                if (fromNodeId == toNodeId) return true
                val visited = HashSet<String>()
                val queue = ArrayDeque<String>()
                /** Null: the starting output port itself. */
                var current: String? = null
                do {
                    for (edge in graph.connections) {
                        val fromHere = if (current == null) edge.fromNodeId == fromNodeId && edge.outputIndex == outIdx else edge.fromNodeId == current
                        if (!fromHere) continue
                        if (edge.toNodeId == toNodeId && edge.inputIndex == inIdx) return true
                        if (isJunctionNode(graph, edge.toNodeId) && visited.add(edge.toNodeId)) queue.add(edge.toNodeId)
                    }
                    current = queue.poll()
                } while (current != null)
                return false
            }

            fun isJunctionNode(graph: CoreModelGraph, nodeId: String) = graph.findNodeById(nodeId)?.isJunction == true
            fun isOutputFeedingJunction(graph: CoreModelGraph, fromNodeId: String, outIdx: Int) = graph.connections.any { it.fromNodeId == fromNodeId && it.outputIndex == outIdx && isJunctionNode(graph, it.toNodeId) }
            fun findFeedingJunction(graph: CoreModelGraph, toNodeId: String, inIdx: Int) = graph.connections.firstOrNull { it.toNodeId == toNodeId && it.inputIndex == inIdx && isJunctionNode(graph, it.fromNodeId) }?.let { graph.findNodeById(it.fromNodeId) }

            fun isReachable(graph: CoreModelGraph, startNodeId: String, targetNodeId: String): Boolean {
                if (startNodeId == targetNodeId) return true
                val visited = hashSetOf(startNodeId)
                val queue = ArrayDeque<String>(visited)
                while (!queue.isEmpty()) {
                    val curr = queue.poll()
                    for (edge in graph.connections) {
                        if (edge.fromNodeId != curr) continue
                        if (edge.toNodeId == targetNodeId) return true
                        if (visited.add(edge.toNodeId)) queue.add(edge.toNodeId)
                    }
                }
                return false
            }

            fun canConnectPort(graph: CoreModelGraph, from: CoreModelNode, out: CoreModelRecipe.Stack, to: CoreModelNode, inIdx: Int, input: CoreModelRecipe.Stack): Boolean {
                if (out == input || out.id == input.id) return true
                return graph.connections.none { it.toNodeId == to.id && it.inputIndex == inIdx } && input.matchesOrAlternative(out) && !isReachable(graph, to.id, from.id)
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
