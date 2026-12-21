package com.gtceu.calcboard.client
import com.gtceu.calcboard.client.ClientGui.Safety.clickSound
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.client.ClientRenderTooltips.Tip
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.text
import com.gtceu.calcboard.viewer.Viewer
import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.*
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import org.lwjgl.glfw.GLFW
/** The Overview tab: the page's power, inputs, outputs, used inside, voided, and machines. */
class ClientGuiSummary(val screen: ClientGuiScreen) {
    /** Where the dock last drew this tab. */
    var areaX = 0
    var areaY = 0
    var areaW = 0
    var areaBottom = 0
    val scroll = ClientDialog.Scroll()
    val foldedSections = HashSet(setOf("inside", "underused"))
    var lastSummary: CoreSolverSummary.Balance? = null
    /** Machines lit up on the board by the row under the mouse. Clicking the row moves the view to them. */
    val highlightIds = HashSet<String>()
    var slowMachines: List<SlowMachine> = listOf()
    var powerPools: List<CoreSolverSummary.PowerPool> = listOf()
    /** What the mouse is on, worked out while drawing. */
    var hover: Hover = Header.NONE

    sealed interface Hover
    /** A line of the fixed header on top, or NONE when the mouse is on nothing. */
    enum class Header : Hover { NONE, STRESS, FUSION }
    /** A section heading, which folds on click. */
    class Fold(val section: String) : Hover
    class SlowRow(val machine: SlowMachine) : Hover
    class Power(val pool: CoreSolverSummary.PowerPool) : Hover
    class Machine(val name: String) : Hover
    /** An item or fluid row; onButton when the mouse is on its void or restore button. Rows that only pass through the page open no Batch Run. */
    class Row(val stack: CoreModelRecipe.Stack, val section: String, val rate: Double, val side: Side, val noBatchRun: Toggle, val onButton: Toggle) : Hover
    /** A machine that can't run, or runs below full speed (then reason is set, the same as its card's reason bar). */
    class SlowMachine(val node: CoreModelNode, val reason: CoreSolver.Reason?, val warnings: List<Component>)

    /** What the scrolling part of the panel needs to draw a row. */
    class Area(val graphics: GuiGraphics, val font: Font, val x: Int, val width: Int, val top: Int, val height: Int, val mouseX: Int, val mouseY: Int) {
        fun shows(rowY: Int) = rowY >= top - 16 && rowY <= top + height
        fun hovers(rowY: Int, rowH: Int) = mouseX >= x + 8 && mouseX <= x + width - 8 && mouseY >= rowY - 2 && mouseY <= rowY + rowH && mouseY >= top && mouseY <= top + height
    }

    /** Fills highlightIds from whatever row the mouse is on. */
    fun updateHighlight() {
        highlightIds.clear()
        val h = hover
        if (h is SlowRow) highlightIds.add(h.machine.node.id)
        if (h is Power) { for (node in h.pool.shares.keys) highlightIds.add(node.id) }
        for (node in screen.graph.nodes) {
            if (node.isJunction) continue
            if (h is Machine && !node.isModule && h.name == node.machineDisplayName) highlightIds.add(node.id)
            if (h is Row && ((h.section != "inputs" && has(node.outputs, h.stack)) || ((h.section == "inputs" || h.section == "inside") && has(node.inputs, h.stack)))) highlightIds.add(node.id)
        }
    }

    /** Forgets the row under the mouse, for when the tab is not drawn. */
    fun clearHover() {
        highlightIds.clear()
        hover = Header.NONE
    }

    fun inArea(mouseX: Double, mouseY: Double) = mouseX >= areaX && mouseX <= areaX + areaW && mouseY >= areaY && mouseY <= areaBottom

    /** Draws the tab in the dock's content area: x, y and width w, down to bottom. */
    fun render(k: ClientDialog.Kit, x: Int, y: Int, w: Int, bottom: Int, summary: CoreSolverSummary.Balance) {
        val graphics = k.g
        val font = k.font
        val mouseX = k.mouseX
        val mouseY = k.mouseY
        areaX = x
        areaY = y
        areaW = w
        areaBottom = bottom
        clearHover()
        if (summary !== lastSummary) {
            slowMachines = findSlowMachines(screen.graph)
            powerPools = CoreSolverSummary.powerPools(screen.graph.nodes.filter { it.id in screen.selectionModel.selectedNodeIds }.ifEmpty { screen.graph.nodes })
        }
        lastSummary = summary
        // Fixed header: stress and fusion lines, on the few pages that have them
        var curY = y + 6
        val showSU = Math.abs(summary.totalSU) > 0.001
        val stressY = curY
        if (showSU) { curY = renderLabelValue(graphics, font, x, w, curY, text("gui.gtcalcboard.total_stress"), fmt("%,.0f SU", summary.totalSU)) }
        val showFusion = summary.totalFusionStartupEU > 0
        val fusionY = curY
        if (showFusion) { curY = renderLabelValue(graphics, font, x, w, curY, text("gui.gtcalcboard.fusion_start_buffer"), CoreUtil.Numbers.formatCompactNumber(summary.totalFusionStartupEU.toDouble()) + " EU") }
        if (mouseX >= x + 8 && mouseX <= x + w - 8) {
            if (showSU && mouseY >= stressY - 2 && mouseY <= stressY + 12) { hover = Header.STRESS }
            else if (showFusion && mouseY >= fusionY - 2 && mouseY <= fusionY + 12) { hover = Header.FUSION }
        }
        val headerBottom = if (showSU || showFusion) curY + 1 else y
        if (showSU || showFusion) graphics.fill(x + 8, headerBottom, x + w - 8, headerBottom + 1, Theme.LINE)
        // Scrolling sections. Their height is measured while drawing, so scrolling uses last frame's height.
        val area = Area(graphics, font, x, w, headerBottom + 4, bottom - headerBottom - 8, mouseX, mouseY)
        k.area(scroll, x + 1, area.top, w - 2, area.height, 18) { rowY ->
            var r = rowY
            val (underused, stopped) = slowMachines.partition { it.reason?.kind == CoreSolver.Reason.Kind.SHORT && it.warnings.isEmpty() }
            if (stopped.isNotEmpty()) r = renderSlowSection(area, r, "stopped", "gui.gtcalcboard.summary.stopped", Theme.PROBLEM, stopped)
            if (powerPools.isNotEmpty()) r = renderPowerSection(area, r, summary)
            r = renderStackSection(area, r, "inputs", "gui.gtcalcboard.raw_inputs", "gui.gtcalcboard.summary.no_inputs", summary.rawInputs, -1.0, Theme.INPUT, Toggle.OFF, Toggle.OFF, Side.INPUT)
            r = renderStackSection(area, r, "outputs", "gui.gtcalcboard.net_outputs", "gui.gtcalcboard.summary.no_outputs", summary.netOutputs, 1.0, Theme.OUTPUT, Toggle.OFF, Toggle.ON, Side.OUTPUT)
            // Rows here can't open the batch calculator: nothing enters or leaves the page.
            r = renderStackSection(area, r, "inside", "gui.gtcalcboard.summary.used_inside", "gui.gtcalcboard.summary.none_inside", summary.usedInside(), 1.0, Theme.MUTED, Toggle.ON, Toggle.OFF, Side.OUTPUT)
            if (summary.hasVoidedOutputs()) { r = renderStackSection(area, r, "voided", "gui.gtcalcboard.voided_outputs", null, summary.voidedOutputs, 1.0, Theme.VOIDED, Toggle.ON, Toggle.ON, Side.OUTPUT) }
            if (underused.isNotEmpty()) r = renderSlowSection(area, r, "underused", "gui.gtcalcboard.summary.underused", Theme.MUTED, underused)
            renderMachinesSection(area, r, summary)
        }
        updateHighlight()
    }

    fun renderSummaryRow(area: Area, key: String, y: Int, stack: CoreModelRecipe.Stack, rate: Double, rateColor: Int, noBatchRun: Toggle, hasActionButton: Toggle, side: Side) {
        val graphics = area.graphics
        val font = area.font
        val x = area.x
        val panelW = area.width
        val mouseX = area.mouseX
        val mouseY = area.mouseY
        val inContent = mouseY >= area.top && mouseY <= area.top + area.height
        val rowHover = inContent && mouseX >= x + 1 && mouseX <= x + panelW - 2 && mouseY >= y - 1 && mouseY <= y + 16
        if (rowHover) Theme.hoverBox(graphics, x + 1, y - 1, panelW - 3, 18)
        ClientRender.Ingredients.render(graphics, stack, x + 18, y)
        val rateStr = (if (rate > 0) "+" else "") + withoutTimeUnit(ClientGuiFormat.formatRate(rate, stack))
        val rateW = font.width(rateStr)
        val padRight = if (hasActionButton == Toggle.ON) 18 else 0
        graphics.drawString(font, rateStr, x + panelW - 10 - rateW - padRight, y + 4, rateColor, false)
        graphics.drawString(font, font.plainSubstrByWidth(stack.displayName, Math.max(20, panelW - rateW - 56 - padRight)), x + 38, y + 4, Theme.TEXT, false)
        var onButton = false
        if (hasActionButton == Toggle.ON) {
            val btnX = x + panelW - 22
            onButton = inContent && mouseX >= btnX && mouseX <= btnX + 14 && mouseY >= y && mouseY <= y + 15
            if (onButton) Theme.hoverBox(graphics, btnX - 1, y + 1, 15, 14)
            graphics.drawString(font, if (noBatchRun == Toggle.ON) "↩" else "✖", btnX + 2, y + 4, if (noBatchRun == Toggle.ON) Theme.POWER else Theme.VOIDED, false)
        }
        if (rowHover) hover = Row(stack, key, rate, side, noBatchRun, if (onButton) Toggle.ON else Toggle.OFF)
    }

    fun renderTooltips(graphics: GuiGraphics, font: Font, mouseX: Int, mouseY: Int) {
        val tip = Tip()
        val summary = lastSummary
        val h = hover
        if (h == Header.STRESS && summary != null) {
            val amount = fmt("%,.0f", Math.abs(summary.totalSU))
            tip.line(text("gui.gtcalcboard.total_stress"))
            if (summary.totalSU >= 0) { tip.line(text("gui.gtcalcboard.summary.capacity_surplus", amount)) }
            else {
                tip.line(Theme.PROBLEM, text("gui.gtcalcboard.summary.stress_deficit", amount))
                tip.line(Theme.PROBLEM, "⚠ " + text("gui.gtcalcboard.tooltip.overstressed"))
            }
        }
        else if (h == Header.FUSION && summary != null) {
            tip.line(text("gui.gtcalcboard.fusion_start_buffer_title"))
            tip.line(text("gui.gtcalcboard.badge.required_ignition_energy", fmt("%,d", summary.totalFusionStartupEU)))
            tip.line(Theme.TEXT, text("gui.gtcalcboard.fusion_breakdown_title"))
            summary.fusionTierCounts.forEach { (fTier, count) -> tip.value("Fusion Mk$fTier", Theme.TEXT, "×$count", " (" + CoreUtil.Numbers.formatCompactNumber(summary.fusionTierStartupEU.getOrDefault(fTier, 0L).toDouble()) + " EU)") }
            tip.hint(text("gui.gtcalcboard.fusion_start_buffer_desc"))
        }
        else if (h is Row && h.onButton == Toggle.ON) { tip.line(text(if (h.noBatchRun == Toggle.ON) "gui.gtcalcboard.tooltip.unmark_void" else "gui.gtcalcboard.tooltip.mark_as_void")) }
        else if (h is SlowRow) {
            val p = h.machine
            tip.line(p.node.machineDisplayName)
            if (p.reason != null) { tip.line(ClientRenderCard.reasonColor(p.reason), p.reason.text(p.node)) }
            if (p.reason != null && p.reason.kind == CoreSolver.Reason.Kind.DEAD_LOOP) { tip.line(text("gui.gtcalcboard.reason.dead_loop_desc")) }
            else if (p.reason == null && p.warnings.isEmpty()) { tip.problems(listOf()) }
            for (w in p.warnings) tip.line(Theme.PROBLEM, w.string)
            tip.hint(text("gui.gtcalcboard.summary.click_show"))
        }
        else if (h is Power) {
            tip.line(text(if (h.pool.steam == null) "gui.gtcalcboard.summary.power" else "gui.gtcalcboard.summary.steam"))
            if (screen.selectionModel.selectedNodeIds.isNotEmpty()) tip.line(text("gui.gtcalcboard.tooltip.selection_summary_hint", screen.selectionModel.selectedNodeIds.size))
            val machines = h.pool.byMachine()
            for ((name, amount) in machines.take(12)) tip.value(name, if (amount > 0) Theme.POWER else Theme.OUTPUT, powerAmount(h.pool, amount), "")
            if (machines.size > 12) tip.line(text("gui.gtcalcboard.summary.power_more", machines.size - 12))
            if (h.pool.steam == null && summary != null && Math.abs(summary.peakEUt + h.pool.left) > 0.01) tip.value(text("gui.gtcalcboard.summary.power_full_speed"), powerAmount(h.pool, -summary.peakEUt))
            tip.hint(text("gui.gtcalcboard.summary.click_show"))
        }
        else if (h is Machine) { tip.line(h.name).hint(text("gui.gtcalcboard.summary.click_select")) }
        else if (h is Row) {
            tip.line(h.stack.displayName)
            tip.line(text("gui.gtcalcboard.summary.rate", (if (h.rate > 0) "+" else "") + ClientGuiFormat.formatExactRate(h.rate, h.stack)))
            tip.hint(text("gui.gtcalcboard.summary.click_show"))
            if (h.noBatchRun == Toggle.OFF) tip.hint(text("gui.gtcalcboard.dialog.batch_run.summary_hint"))
            tip.hint(text("gui.gtcalcboard.tooltip.recipes_uses"))
        }
        ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, tip, mouseX, mouseY)
    }

    fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        val h = hover
        if (h is Fold && button == 0) {
            if (!foldedSections.remove(h.section)) foldedSections.add(h.section)
            clickSound(1.1f)
            return true
        }
        if (h is Row && h.onButton == Toggle.ON && button == 0) {
            if (setVoided(screen.graph, h.stack, h.noBatchRun.other())) {
                screen.markSummaryDirty()
                clickSound(if (h.noBatchRun == Toggle.ON) 1.4f else 0.9f)
            }
            return true
        }
        if (h is Machine && button == 0 && highlightIds.isNotEmpty()) {
            screen.selectionModel.clear()
            screen.selectionModel.selectedNodeIds.addAll(highlightIds)
            clickSound(1.0f)
            return true
        }
        if (h is Machine && button == 1) {
            screen.canvasHandler.ctx.contextMenu.openForTasks(mouseX, mouseY, h.name, highlightIds.toList())
            return true
        }
        // A row click shows its machines on the board; right-click opens the batch run calculator.
        if ((h is SlowRow || h is Power || h is Row) && button == 0) {
            screen.actionHandler.showNodes(highlightIds)
            clickSound(1.0f)
            return true
        }
        if (h is Row && h.noBatchRun == Toggle.OFF && button == 1) {
            screen.dialogManager.openBatchRunCalculator(h.stack, h.side)
            clickSound(1.0f)
            return true
        }
        return inArea(mouseX, mouseY)
    }

    fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        val r = hover as? Row ?: return false
        if (r.onButton == Toggle.ON || (modifiers and GLFW.GLFW_MOD_CONTROL) != 0 || Screen.hasControlDown() || (modifiers and GLFW.GLFW_MOD_ALT) != 0 || Screen.hasAltDown()) return false
        if (keyCode != GLFW.GLFW_KEY_R && keyCode != GLFW.GLFW_KEY_U) return false
        val adapter = Viewer.getActiveAdapter()
        val success = if (keyCode == GLFW.GLFW_KEY_R) adapter.displayRecipes(r.stack) else adapter.displayUses(r.stack)
        if (success) ClientTutorial.onRecipeLookup()
        return success
    }

    /** "▼ INPUTS 2 ... /s": fold arrow, coloured name, count (if any), and the unit on the right. Returns where the rows start. */
    fun renderSectionHeader(area: Area, curY: Int, key: String, color: Int, labelKey: String, count: Int?, right: String): Int {
        val font = area.font
        val g = area.graphics
        val x = area.x + 6
        val y = curY + 4
        val lit = area.hovers(y, 12)
        if (lit) {
            hover = Fold(key)
            Theme.hoverBox(g, area.x + 1, y - 2, area.width - 3, 13)
        }
        g.drawString(font, if (foldedSections.contains(key)) "▶" else "▼", x, y, Theme.FAINT, false)
        val name = text(labelKey).uppercase()
        g.drawString(font, name, x + 10, y, if (lit) Theme.TEXT else color, false)
        if (count != null) g.drawString(font, count.toString(), x + 14 + font.width(name), y, Theme.FAINT, false)
        g.drawString(font, right, area.x + area.width - 10 - font.width(right), y, Theme.FAINT, false)
        return y + 14
    }

    fun renderStackSection(area: Area, startY: Int, key: String, labelKey: String, emptyKey: String?, stacks: Map<CoreModelRecipe.Stack, Double>, sign: Double, rateColor: Int, noBatchRun: Toggle, hasActionButton: Toggle, side: Side): Int {
        var curY = renderSectionHeader(area, startY, key, rateColor, labelKey, stacks.size, ClientGuiFormat.activeTimeUnit.suffix)
        if (foldedSections.contains(key)) return curY
        if (stacks.isEmpty() && emptyKey != null) {
            area.graphics.drawString(area.font, text(emptyKey), area.x + 18, curY + 2, Theme.FAINT, false)
            curY += 14
        }
        for ((stack, rate) in stacks) {
            if (area.shows(curY)) { renderSummaryRow(area, key, curY, stack, sign * rate, rateColor, noBatchRun, hasActionButton, side) }
            curY += 18
        }
        return curY + 2
    }

    /** Not Running (stopped machines, on top) or Underused (slower than they could be, above Machines). */
    fun renderSlowSection(area: Area, startY: Int, key: String, labelKey: String, color: Int, machines: List<SlowMachine>): Int {
        var curY = renderSectionHeader(area, startY, key, color, labelKey, machines.size, "")
        if (foldedSections.contains(key)) return curY
        val font = area.font
        for (p in machines) {
            if (area.shows(curY)) {
                if (area.hovers(curY, 14)) {
                    hover = SlowRow(p)
                    Theme.hoverBox(area.graphics, area.x + 1, curY - 1, area.width - 3, 18)
                }
                val right = if (p.reason == null) "" else if (p.reason.kind == CoreSolver.Reason.Kind.DEAD_LOOP) text("gui.gtcalcboard.reason.loop") else p.reason.percent().toString() + "%"
                val rightW = font.width(right)
                var textX = area.x + 18
                if (p.reason != null && p.reason.port >= 0) {
                    ClientRender.Ingredients.render(area.graphics, p.node.inputs[p.reason.port], textX, curY)
                    textX += 20
                }
                area.graphics.drawString(font, font.plainSubstrByWidth(p.node.machineDisplayName, area.x + area.width - 14 - rightW - textX), textX, curY + 4, Theme.TEXT, false)
                area.graphics.drawString(font, right, area.x + area.width - 10 - rightW, curY + 4, if (p.reason == null) Theme.PROBLEM else ClientRenderCard.reasonColor(p.reason), false)
            }
            curY += 18
        }
        return curY + 2
    }

    /** Two rows: Power, "+6 EU/t · 0.19A" and the page's highest tier, and Steam, "+96 mB/t". Each is what is left over, or below 0 what is used from outside: red when the page's own makers fall short. */
    fun renderPowerSection(area: Area, startY: Int, summary: CoreSolverSummary.Balance): Int {
        var curY = renderSectionHeader(area, startY, "power", Theme.WIRE_POWER, "gui.gtcalcboard.summary.power", null, "")
        if (foldedSections.contains("power")) return curY
        val tier = summary.highestVoltageTier
        for (pool in powerPools) {
            if (area.shows(curY)) {
                if (area.hovers(curY, 12)) {
                    hover = Power(pool)
                    Theme.hoverBox(area.graphics, area.x + 1, curY - 1, area.width - 3, 13)
                }
                var right = area.x + area.width - 10
                if (pool.steam == null) {
                    right -= ClientGui.TierLabel.width(tier)
                    ClientGui.TierLabel.draw(area.graphics, tier, right, curY + 1)
                    right -= 4
                }
                val amps = CoreUtil.Numbers.formatAmps(pool.left / tier.voltage, null)
                val value = if (pool.steam != null) powerAmount(pool, pool.left) else if (CoreStorage.getInstance().powerDisplayMode == CoreModelTypes.PowerDisplay.AMPS) (if (pool.left > EPS) "+" else "") + amps else powerAmount(pool, pool.left) + " · " + amps.removePrefix("-")
                area.graphics.drawString(area.font, text(if (pool.steam == null) "gui.gtcalcboard.summary.power" else "gui.gtcalcboard.summary.steam"), area.x + 18, curY + 2, Theme.TEXT, false)
                area.graphics.drawString(area.font, value, right - area.font.width(value), curY + 2, if (pool.left >= -EPS) Theme.POWER else if (pool.made > 0) Theme.PROBLEM else Theme.OUTPUT, false)
            }
            curY += 14
        }
        return curY + 2
    }

    fun renderMachinesSection(area: Area, startY: Int, summary: CoreSolverSummary.Balance): Int {
        var curY = renderSectionHeader(area, startY, "machines", Theme.TEXT, "gui.gtcalcboard.summary.machines", summary.totalMachineCount, "")
        if (foldedSections.contains("machines")) return curY
        val font = area.font
        for ((name, n) in summary.machineBreakdown) {
            if (area.shows(curY)) {
                if (area.hovers(curY, 12)) {
                    hover = Machine(name)
                    Theme.hoverBox(area.graphics, area.x + 1, curY - 1, area.width - 3, 13)
                }
                val count = "×$n"
                val countW = font.width(count)
                area.graphics.drawString(font, font.plainSubstrByWidth(name, area.width - countW - 32), area.x + 18, curY + 2, Theme.TEXT, false)
                area.graphics.drawString(font, count, area.x + area.width - 10 - countW, curY + 2, Theme.MUTED, false)
            }
            curY += 14
        }
        return curY + 2
    }

    companion object {
        /** Machines that can't run first, then dead loops, stopped machines and short ones. */
        fun findSlowMachines(graph: CoreModelGraph) = graph.nodes.filter { !it.isJunction }.mapNotNull { node ->
            val warnings = node.getOperationalWarnings(graph)
            val reason = CoreSolver.reason(graph, node)
            if (warnings.isNotEmpty() || reason != null || !node.role.isOperational(graph)) SlowMachine(node, reason, warnings) else null
        }.sortedBy { if (it.reason == null) 0 else 3 - it.reason.kind.ordinal }

        fun has(stacks: List<CoreModelRecipe.Stack?>, stack: CoreModelRecipe.Stack) = stacks.any { it != null && it == stack }

        /** "+224 EU/t" or "-64 mB/t". */
        fun powerAmount(pool: CoreSolverSummary.PowerPool, amount: Double) = (if (amount > EPS) "+" else if (amount < -EPS) "-" else "") + (if (pool.steam == null) CoreUtil.Numbers.formatCompactNumber(Math.abs(amount)) + " EU/t" else ClientGuiFormat.formatRate(Math.abs(amount), pool.steam))

        fun renderLabelValue(graphics: GuiGraphics, font: Font, x: Int, w: Int, curY: Int, label: String, value: String): Int {
            graphics.drawString(font, label, x + 8, curY, Theme.MUTED, false)
            graphics.drawString(font, value, x + w - 8 - font.width(value), curY, Theme.TEXT, false)
            return curY + 13
        }

        /** Marks every matching machine output on the page as voided, or not. Returns whether anything changed. */
        fun setVoided(graph: CoreModelGraph, stack: CoreModelRecipe.Stack, voided: Toggle): Boolean {
            var changed = false
            for (node in graph.nodes) {
                if (node.isJunction) continue
                for ((i, out) in node.outputs.withIndex()) {
                    if (out == stack && node.portVisibility.isOutputPortVoided(i) != (voided == Toggle.ON)) {
                        node.setOutputPortVoided(i, voided)
                        changed = true
                    }
                }
            }
            return changed
        }

        /** A rate with the time unit taken off, since each section heading shows it. */
        fun withoutTimeUnit(rate: String) = rate.removeSuffix(ClientGuiFormat.activeTimeUnit.suffix)
    }
}

/**
 * The folding panel on the left edge, under the top bar, with the tabs Overview, Pages and Favorites.
 * Folded it is a thin strip. [ClientGuiScreen.canvasLeft] starts the board right of it.
 * The tabs' contents are [ClientGuiSummary], [ClientGuiPages.Browser] and [ClientGuiWidgets.FavoritesDock].
 */
class ClientGuiDock(val screen: ClientGuiScreen) {
    enum class Tab(val key: String) { OVERVIEW("gui.gtcalcboard.summary"), PAGES("gui.gtcalcboard.dock.pages"), FAVORITES("gui.gtcalcboard.favorites") }

    val kit = ClientDialog.Kit()
    var tab = tabs().lastOrNull { it.name == CoreStorage.getInstance().dockTab } ?: Tab.OVERVIEW
    @JvmField var folded = if (CoreStorage.getInstance().isSummaryOverlayCollapsed) Toggle.ON else Toggle.OFF
    /** Folded only to make room for the Details panel on a narrow window: unfolds again when it closes. */
    var foldedForDetails = Toggle.OFF
    var hoveredTab: Tab? = null

    // ---------------------------------------------------------------- state
    fun tab() = tab
    val isFolded get() = folded == Toggle.ON
    /** Open on this tab. */
    fun shows(t: Tab) = folded == Toggle.OFF && tab == t
    fun tabs() = listOfNotNull(Tab.OVERVIEW, Tab.PAGES, if (screen.favoritesDockWidget.available()) Tab.FAVORITES else null)

    fun setFolded(folded: Toggle) {
        if (this.folded == folded) return
        if (folded == Toggle.ON) leave(tab)
        this.folded = folded
        CoreStorage.getInstance().setSummaryOverlayCollapsed(folded)
        if (folded == Toggle.OFF) enter(tab)
    }

    /** Unfolds the dock on this tab. */
    fun show(t: Tab) {
        foldedForDetails = Toggle.OFF
        if (t != tab && folded == Toggle.OFF) leave(tab)
        val changed = t != tab || folded == Toggle.ON
        tab = t
        CoreStorage.getInstance().dockTab = t.name
        if (folded == Toggle.ON) {
            folded = Toggle.OFF
            CoreStorage.getInstance().setSummaryOverlayCollapsed(Toggle.OFF)
        }
        if (changed) enter(t)
    }

    /** Tab key: the Pages tab, or back to the Overview when it already shows. */
    fun togglePages() { show(if (shows(Tab.PAGES)) Tab.OVERVIEW else Tab.PAGES) }

    /** A click on the open tab folds the dock; a click on another one switches to it. */
    fun clickTab(t: Tab) {
        if (tab == t) {
            foldedForDetails = Toggle.OFF
            setFolded(Toggle.ON)
        }
        else { show(t) }
    }

    fun enter(t: Tab) { if (t == Tab.PAGES) ClientTutorial.onPagesTabOpened() }

    fun leave(t: Tab) {
        if (t == Tab.PAGES) screen.pageBrowserDrawer.onHidden()
        if (t == Tab.FAVORITES) screen.favoritesDockWidget.onHidden()
        if (t == Tab.OVERVIEW) screen.summaryOverlay.clearHover()
    }

    fun onDetailsOpened() {
        if (screen.width < 760 && folded == Toggle.OFF) {
            setFolded(Toggle.ON)
            foldedForDetails = Toggle.ON
        }
    }

    fun onDetailsClosed() {
        if (foldedForDetails == Toggle.ON) setFolded(Toggle.OFF)
        foldedForDetails = Toggle.OFF
    }

    // ---------------------------------------------------------------- geometry
    fun top() = screen.headerBottomY
    fun bottom() = screen.height - ClientGuiWidgets.StatusBar.BAR_HEIGHT
    /** Width when open. */
    fun width() = Math.min(MAX_W, Math.max(160, screen.width / 3))
    /** How much of the left edge the dock covers, open or folded. */
    fun reservedWidth() = if (folded == Toggle.ON) STRIP_W else width()
    /** Where the open tab's content starts, under the tab buttons. */
    fun contentTop() = top() + HEADER_H
    fun isMouseOver(mouseX: Double, mouseY: Double) = mouseX >= 0 && mouseX <= reservedWidth() && mouseY >= top() && mouseY <= bottom()

    // ---------------------------------------------------------------- drawing
    fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTicks: Float) {
        kit.begin(graphics, mouseX, mouseY)
        hoveredTab = null
        graphics.pose().pushPose()
        RenderSystem.disableDepthTest()
        val top = top()
        val bottom = bottom()
        if (folded == Toggle.ON) {
            screen.summaryOverlay.clearHover()
            val hover = kit.hit(0, top, STRIP_W, bottom - top) { setFolded(Toggle.OFF) }
            graphics.fill(0, top, STRIP_W, bottom, if (hover) Theme.ROW_HOVER else Theme.PANEL)
            graphics.fill(STRIP_W - 1, top, STRIP_W, bottom, Theme.LINE)
            graphics.drawString(kit.font, "»", 4, top + 8, if (hover) Theme.TEXT else Theme.MUTED, false)
            graphics.pose().popPose()
            return
        }
        val w = width()
        graphics.fill(0, top, w, bottom, Theme.PANEL)
        graphics.fill(w - 1, top, w, bottom, Theme.LINE)
        renderTabs(w, top)
        graphics.fill(0, top + HEADER_H - 1, w - 1, top + HEADER_H, Theme.LINE)
        when (tab) {
            Tab.OVERVIEW -> screen.activeSummary?.let { screen.summaryOverlay.render(kit, 0, contentTop(), w - 1, bottom, it) }
            Tab.PAGES -> screen.pageBrowserDrawer.render(graphics, 0, contentTop(), w - 1, bottom, mouseX, mouseY, partialTicks)
            Tab.FAVORITES -> screen.favoritesDockWidget.render(graphics, mouseX, mouseY, partialTicks)
        }
        if (tab != Tab.OVERVIEW) screen.summaryOverlay.clearHover()
        graphics.pose().popPose()
    }

    /** The tab buttons share the header; each gets its word plus an even part of the space left. */
    fun renderTabs(w: Int, top: Int) {
        val tabs = tabs()
        val gap = 3
        val extra = Math.max(0, (w - 8 - gap * (tabs.size - 1) - tabs.sumOf { kit.font.width(label(it)) }) / tabs.size)
        var x = 4
        for ((i, t) in tabs.withIndex()) {
            val tw = if (i == tabs.size - 1) w - 4 - x else kit.font.width(label(t)) + extra
            if (kit.tab(label(t), x, top + 4, tw, 14, if (t == tab) Toggle.ON else Toggle.OFF) { clickTab(t) }) hoveredTab = t
            x += tw + gap
        }
    }

    fun label(t: Tab): String {
        val selected = screen.selectionModel.selectedNodeIds.size
        return if (t == Tab.OVERVIEW && selected > 0) text(t.key) + " (" + selected + ")" else text(t.key)
    }

    /** Draws the dock's tooltips. True when the mouse is on the dock, so the board shows none. */
    fun renderTooltips(graphics: GuiGraphics, font: Font, mouseX: Int, mouseY: Int): Boolean {
        if (shows(Tab.FAVORITES) && screen.favoritesDockWidget.renderTooltips(graphics, font, mouseX, mouseY)) return true
        if (!isMouseOver(mouseX.toDouble(), mouseY.toDouble())) return false
        if (folded == Toggle.ON) { ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable("gui.gtcalcboard.dock.unfold_hint"), mouseX, mouseY) }
        else if (hoveredTab == tab) { ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable("gui.gtcalcboard.dock.fold_hint"), mouseX, mouseY) }
        else if (tab == Tab.OVERVIEW) { screen.summaryOverlay.renderTooltips(graphics, font, mouseX, mouseY) }
        else if (tab == Tab.PAGES) { screen.pageBrowserDrawer.renderTooltips(graphics, font, mouseX, mouseY) }
        return true
    }

    // ---------------------------------------------------------------- input
    fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (shows(Tab.PAGES) && screen.pageBrowserDrawer.mouseClicked(mouseX, mouseY, button)) return true
        if (shows(Tab.FAVORITES) && screen.favoritesDockWidget.mouseClicked(mouseX, mouseY, button)) return true
        if (!isMouseOver(mouseX, mouseY)) return false
        if (button == 0 && kit.click(mouseX, mouseY)) return true
        if (shows(Tab.OVERVIEW)) screen.summaryOverlay.mouseClicked(mouseX, mouseY, button)
        return true // the rest of the dock swallows clicks, so they don't reach the board
    }

    fun mouseReleased(mouseX: Double, mouseY: Double, button: Int) = kit.release() || (shows(Tab.PAGES) && screen.pageBrowserDrawer.mouseReleased(mouseX, mouseY, button)) || (shows(Tab.FAVORITES) && screen.favoritesDockWidget.mouseReleased(mouseX, mouseY, button))
    fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, dragX: Double, dragY: Double) = kit.drag(mouseY) || (shows(Tab.PAGES) && screen.pageBrowserDrawer.mouseDragged(mouseX, mouseY, button, dragX, dragY)) || (shows(Tab.FAVORITES) && screen.favoritesDockWidget.mouseDragged(mouseX, mouseY, button, dragX, dragY))

    fun mouseScrolled(mouseX: Double, mouseY: Double, delta: Double): Boolean {
        if (shows(Tab.FAVORITES) && screen.favoritesDockWidget.mouseScrolled(mouseX, mouseY, delta)) return true
        if (!isMouseOver(mouseX, mouseY)) return false
        if (shows(Tab.PAGES)) screen.pageBrowserDrawer.mouseScrolled(mouseX, mouseY, delta)
        if (shows(Tab.OVERVIEW)) kit.scroll(mouseX, mouseY, delta)
        return true
    }

    fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int) = (shows(Tab.PAGES) && screen.pageBrowserDrawer.keyPressed(keyCode, scanCode, modifiers)) || (shows(Tab.FAVORITES) && screen.favoritesDockWidget.keyPressed(keyCode, scanCode, modifiers))
    fun charTyped(codePoint: Char, modifiers: Int) = shows(Tab.PAGES) && screen.pageBrowserDrawer.charTyped(codePoint, modifiers)
    /** The Pages tab's search or name box while it has the keyboard, else null. */
    val focusedEditBox: EditBox? get() = if (shows(Tab.PAGES)) screen.pageBrowserDrawer.focusedEditBox else null
    fun tick() { if (shows(Tab.PAGES)) screen.pageBrowserDrawer.tick() }

    companion object {
        const val MAX_W = 240
        const val STRIP_W = 14
        const val HEADER_H = 22

        // ---------------------------------------------------------------- shared parts for the dock's tabs
        /** A text box to draw with [field]. */
        fun newField(hint: Component, maxLength: Int) = EditBox(Minecraft.getInstance().font, 0, 0, 100, 10, hint).apply {
            setHint(hint)
            setMaxLength(maxLength)
        }

        /** Draws a text box in the board's colours instead of the game's black one, and moves it there. */
        fun field(graphics: GuiGraphics, box: EditBox, x: Int, y: Int, w: Int, h: Int, mouseX: Int, mouseY: Int, partialTicks: Float) {
            graphics.fill(x, y, x + w, y + h, Theme.SLOT)
            graphics.renderOutline(x, y, w, h, if (box.isFocused) Theme.HOVER_LINE else Theme.SLOT_LINE)
            box.setBordered(false)
            box.setTextColor(Theme.TEXT)
            box.setX(x + 4)
            box.setY(y + (h - 8) / 2)
            box.setWidth(w - 8)
            box.render(graphics, mouseX, mouseY, partialTicks)
        }
    }
}
