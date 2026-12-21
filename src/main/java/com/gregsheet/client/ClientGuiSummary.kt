package com.gregsheet.client
import com.gregsheet.client.ClientGui.Safety.clickSound
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.client.ClientRenderTooltips.Tip
import com.gregsheet.core.*
import com.gregsheet.viewer.Viewer
import com.mojang.blaze3d.systems.RenderSystem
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
    var slowMachines: List<Problem> = listOf()
    var powerPools: List<CoreSolverSummary.PowerPool> = listOf()
    /** The EU split by voltage, when there is more than one. */
    var powerTiers: List<CoreSolverSummary.PowerPool> = listOf()
    /** What the mouse is on, worked out while drawing. */
    var hover: Hover = Header.NONE
    /** The mouse is on the Make Task button of the Machines heading. */
    var overTask = Toggle.OFF

    sealed interface Hover
    /** A line of the fixed header on top, or NONE when the mouse is on nothing. */
    enum class Header : Hover { NONE, STRESS, FUSION }
    /** A section heading, which folds on click. */
    class Fold(val section: String) : Hover
    class ProblemRow(val machine: Problem) : Hover
    class Power(val pool: CoreSolverSummary.PowerPool) : Hover
    class Machine(val name: String) : Hover
    /** An item or fluid row; onButton when the mouse is on its void or restore button. */
    class Row(val stack: CoreModelRecipe.Stack, val section: String, val rate: Double, val side: Side, val voided: Toggle, val onButton: Toggle) : Hover
    /** A machine that can't run, or runs below full speed (then reason is set, the same as its card's reason bar). */
    class Problem(val node: CoreModelNode, val reason: CoreSolver.Reason?, val warnings: List<Component>)

    /** What the scrolling part of the panel needs to draw a row. */
    class Area(val graphics: GuiGraphics, val x: Int, val width: Int, val top: Int, val height: Int, val mouseX: Int, val mouseY: Int) {
        fun shows(rowY: Int) = rowY >= top - 16 && rowY <= top + height
        fun hovers(rowY: Int, rowH: Int) =
            mouseX >= x + 8 && mouseX <= x + width - 8 && mouseY >= rowY - 2 && mouseY <= rowY + rowH && mouseY >= top && mouseY <= top + height
    }

    /** Fills highlightIds from whatever row the mouse is on. */
    fun updateHighlight() {
        highlightIds.clear()
        val h = hover
        if (h is ProblemRow) highlightIds.add(h.machine.node.id)
        if (h is Power) { for (node in h.pool.shares.keys) highlightIds.add(node.id) }
        for (node in screen.graph.nodes) {
            if (node.isJunction) continue
            if (h is Machine && !node.isModule && h.name == node.machineDisplayName) highlightIds.add(node.id)
            if (h is Row
                && ((h.section != "inputs" && has(node.outputs, h.stack)) || ((h.section == "inputs" || h.section == "inside") && has(node.inputs, h.stack)))) {
                highlightIds.add(node.id)
            }
        }
    }

    /** Forgets the row under the mouse, for when the tab is not drawn. */
    fun clearHover() {
        highlightIds.clear()
        hover = Header.NONE
        overTask = Toggle.OFF
    }

    fun inArea(mouseX: Double, mouseY: Double) = mouseX >= areaX && mouseX <= areaX + areaW && mouseY >= areaY && mouseY <= areaBottom

    /** Draws the tab in the dock's content area: x, y and width w, down to bottom. */
    fun render(k: ClientDialog.Kit, x: Int, y: Int, w: Int, bottom: Int, summary: CoreSolverSummary.Balance) {
        val graphics = k.g
        val mouseX = k.mouseX
        val mouseY = k.mouseY
        areaX = x
        areaY = y
        areaW = w
        areaBottom = bottom
        clearHover()
        if (summary !== lastSummary) {
            slowMachines = findSlowMachines(screen.graph)
            val cards = screen.graph.nodes.filter { it.id in screen.selectionModel.selectedNodeIds }.ifEmpty { screen.graph.nodes }
            powerPools = CoreSolverSummary.powerPools(cards)
            powerTiers = CoreSolverSummary.powerByTier(cards)
        }
        lastSummary = summary
        // Fixed header: stress and fusion lines, on the few pages that have them
        var curY = y + 6
        val showSU = Math.abs(summary.totalSU) > 0.001
        val stressY = curY
        if (showSU) { curY = renderLabelValue(graphics, x, w, curY, tr("total_stress"), fmt("%,.0f SU", summary.totalSU)) }
        val showFusion = summary.totalFusionStartupEU > 0
        val fusionY = curY
        if (showFusion) {
            curY = renderLabelValue(graphics, x, w, curY, tr("fusion_start_buffer"),
                Numbers.formatCompactNumber(summary.totalFusionStartupEU.toDouble()) + " EU")
        }
        if (mouseX >= x + 8 && mouseX <= x + w - 8) {
            if (showSU && mouseY >= stressY - 2 && mouseY <= stressY + 12) { hover = Header.STRESS }
            else if (showFusion && mouseY >= fusionY - 2 && mouseY <= fusionY + 12) { hover = Header.FUSION }
        }
        val headerBottom = if (showSU || showFusion) curY + 1 else y
        if (showSU || showFusion) graphics.fill(x + 8, headerBottom, x + w - 8, headerBottom + 1, Theme.LINE)
        // Scrolling sections. Their height is measured while drawing, so scrolling uses last frame's height.
        val area = Area(graphics, x, w, headerBottom + 4, bottom - headerBottom - 8, mouseX, mouseY)
        k.area(scroll, x + 1, area.top, w - 2, area.height, 18) { rowY ->
            var r = rowY
            val (underused, stopped) = slowMachines.partition { it.reason?.kind == CoreSolver.Reason.Kind.SHORT && it.warnings.isEmpty() }
            if (stopped.isNotEmpty()) r = renderSlowSection(area, r, "stopped", "gui.gregsheet.summary.stopped", Theme.PROBLEM, stopped)
            if (powerPools.isNotEmpty()) r = renderPowerSection(area, r, summary)
            r = renderStackSection(area, r, "inputs", "gui.gregsheet.raw_inputs", "gui.gregsheet.summary.no_inputs", summary.rawInputs, -1.0, Theme.INPUT,
                Toggle.OFF, Toggle.OFF, Side.INPUT)
            r = renderStackSection(area, r, "outputs", "gui.gregsheet.net_outputs", "gui.gregsheet.summary.no_outputs", summary.netOutputs, 1.0,
                Theme.OUTPUT, Toggle.OFF, Toggle.ON, Side.OUTPUT)
            // Rows here can't open the batch calculator: nothing enters or leaves the page.
            r = renderStackSection(area, r, "inside", "gui.gregsheet.summary.used_inside", "gui.gregsheet.summary.none_inside", summary.usedInside(), 1.0,
                Theme.MUTED, Toggle.OFF, Toggle.OFF, Side.OUTPUT)
            if (summary.hasVoidedOutputs()) {
                r = renderStackSection(area, r, "voided", "gui.gregsheet.voided_outputs", null, summary.voidedOutputs, 1.0, Theme.VOIDED, Toggle.ON,
                    Toggle.ON, Side.OUTPUT)
            }
            if (underused.isNotEmpty()) r = renderSlowSection(area, r, "underused", "gui.gregsheet.summary.underused", Theme.MUTED, underused)
            renderMachinesSection(k, area, r, summary)
        }
        updateHighlight()
    }

    fun renderSummaryRow(area: Area, key: String, y: Int, stack: CoreModelRecipe.Stack, rate: Double, rateColor: Int, voided: Toggle, hasActionButton: Toggle,
        side: Side) {
        val graphics = area.graphics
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
            graphics.drawString(font, if (voided == Toggle.ON) "↩" else "✖", btnX + 2, y + 4, if (voided == Toggle.ON) Theme.POWER else Theme.VOIDED, false)
        }
        if (rowHover) hover = Row(stack, key, rate, side, voided, toggle(onButton))
    }

    fun renderTooltips(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        val tip = Tip()
        val summary = lastSummary
        val h = hover
        if (overTask == Toggle.ON) { tip.line(tr("summary.task_tip")).hint(tr("summary.task_hint")) }
        else if (h == Header.STRESS && summary != null) {
            val amount = fmt("%,.0f", Math.abs(summary.totalSU))
            tip.line(tr("total_stress"))
            if (summary.totalSU >= 0) { tip.line(tr("summary.capacity_surplus", amount)) }
            else {
                tip.line(Theme.PROBLEM, tr("summary.stress_deficit", amount))
                tip.line(Theme.PROBLEM, "⚠ " + tr("tooltip.overstressed"))
            }
        }
        else if (h == Header.FUSION && summary != null) {
            tip.line(tr("fusion_start_buffer_title"))
            tip.line(tr("badge.required_ignition_energy", fmt("%,d", summary.totalFusionStartupEU)))
            tip.line(Theme.TEXT, tr("fusion_breakdown_title"))
            summary.fusionTierCounts.forEach { (fTier, count) ->
                tip.value("Fusion Mk$fTier", Theme.TEXT, "×$count",
                    " (" + Numbers.formatCompactNumber(summary.fusionTierStartupEU.getOrDefault(fTier, 0L).toDouble()) + " EU)")
            }
            tip.hint(tr("fusion_start_buffer_desc"))
        }
        else if (h is Row && h.onButton == Toggle.ON) { tip.line(tr(if (h.voided == Toggle.ON) "tooltip.unmark_void" else "tooltip.mark_as_void")) }
        else if (h is ProblemRow) {
            val p = h.machine
            tip.line(p.node.machineDisplayName)
            if (p.reason != null) { tip.line(ClientRenderCard.reasonColor(p.reason), p.reason.text(p.node)) }
            if (p.reason != null && p.reason.kind == CoreSolver.Reason.Kind.DEAD_LOOP) { tip.deadLoop(p.node, p.reason) }
            else if (p.reason == null && p.warnings.isEmpty()) { tip.problems(listOf()) }
            for (w in p.warnings) tip.line(Theme.PROBLEM, w.string)
            tip.hint(tr("summary.click_show"))
        }
        else if (h is Power) {
            tip.line(if (h.pool.tier != null) tr("summary.power_at", h.pool.tier.name) else tr(if (h.pool.steam == null) "summary.power" else "summary.steam"))
            if (screen.selectionModel.selectedNodeIds.isNotEmpty()) tip.line(tr("tooltip.selection_summary_hint", screen.selectionModel.selectedNodeIds.size))
            val machines = h.pool.byMachine()
            for ((name, amount) in machines.take(12)) tip.value(name, if (amount > 0) Theme.POWER else Theme.OUTPUT, powerAmount(h.pool, amount), "")
            if (machines.size > 12) tip.line(tr("summary.power_more", machines.size - 12))
            if (h.pool.steam == null && h.pool.tier == null && summary != null && Math.abs(summary.peakEUt + h.pool.left) > 0.01) {
                tip.value(tr("summary.power_full_speed"), powerAmount(h.pool, -summary.peakEUt))
            }
            tip.hint(tr("summary.click_show"))
        }
        else if (h is Machine) { tip.line(h.name).hint(tr("summary.click_select")) }
        else if (h is Row) {
            tip.line(h.stack.displayName)
            tip.line(tr("summary.rate", (if (h.rate > 0) "+" else "") + ClientGuiFormat.formatExactRate(h.rate, h.stack)))
            tip.hint(tr("summary.click_show"))
            if (h.section == "inputs" || h.section == "outputs") tip.hint(tr("summary.right_click_rate"))
            tip.hint(tr("tooltip.recipes_uses"))
        }
        ClientRenderTooltips.Board.renderComponentTooltip(graphics, tip, mouseX, mouseY)
    }

    fun mouseClicked(mouse: Mouse): Boolean {
        val h = hover
        if (h is Fold && mouse.button == 0) {
            if (!foldedSections.remove(h.section)) foldedSections.add(h.section)
            clickSound(1.1f)
            return true
        }
        if (h is Row && h.onButton == Toggle.ON && mouse.button == 0) {
            if (setVoided(screen.graph, h.stack, h.voided.other())) {
                screen.markSummaryDirty()
                clickSound(if (h.voided == Toggle.ON) 1.4f else 0.9f)
            }
            return true
        }
        if (h is Machine && mouse.button == 0 && highlightIds.isNotEmpty()) {
            screen.selectionModel.clear()
            screen.selectionModel.selectedNodeIds.addAll(highlightIds)
            clickSound(1.0f)
            return true
        }
        if (h is Row && mouse.button == 1 && (h.section == "inputs" || h.section == "outputs")) {
            screen.dialogManager.openPageRateDialog(h.stack, Math.abs(h.rate))
            return true
        }
        if (h is Power && h.pool.steam == null && mouse.button == 1) {
            screen.dialogManager.openPowerOptions(h.pool.tier, short = -h.pool.left)
            return true
        }
        if (h is Machine && mouse.button == 1) {
            screen.canvasHandler.ctx.contextMenu.openForMachine(mouse.x, mouse.y, h.name)
            return true
        }
        // A row click shows its machines on the board.
        if ((h is ProblemRow || h is Power || h is Row) && mouse.button == 0) {
            screen.actionHandler.showNodes(highlightIds)
            clickSound(1.0f)
            return true
        }
        return inArea(mouse.x, mouse.y)
    }

    fun keyPressed(key: Key): Boolean {
        val r = hover as? Row ?: return false
        if (r.onButton == Toggle.ON || key.ctrl || Screen.hasControlDown() || key.alt
            || Screen.hasAltDown()) {
            return false
        }
        if (key.code != GLFW.GLFW_KEY_R && key.code != GLFW.GLFW_KEY_U) return false
        val adapter = Viewer.activeAdapter
        val success = if (key.code == GLFW.GLFW_KEY_R) adapter.displayRecipes(r.stack) else adapter.displayUses(r.stack)
        if (success) ClientTutorial.onRecipeLookup()
        return success
    }

    /** "▼ INPUTS 2 ... /s": fold arrow, coloured name, count (if any), and the unit on the right. Returns where the rows start. */
    fun renderSectionHeader(area: Area, curY: Int, key: String, color: Int, labelKey: String, count: Int?, right: String): Int {
        val g = area.graphics
        val x = area.x + 6
        val y = curY + 4
        val lit = area.hovers(y, 12)
        if (lit) {
            hover = Fold(key)
            Theme.hoverBox(g, area.x + 1, y - 2, area.width - 3, 13)
        }
        ClientGuiPages.Browser.drawChevron(g, x, y + 1, toggle(foldedSections.contains(key)), if (lit) Theme.TEXT else Theme.FAINT)
        val name = text(labelKey).uppercase()
        g.drawString(font, name, x + 10, y, if (lit) Theme.TEXT else color, false)
        if (count != null) g.drawString(font, count.toString(), x + 14 + font.width(name), y, Theme.FAINT, false)
        g.drawString(font, right, area.x + area.width - 10 - font.width(right), y, Theme.FAINT, false)
        return y + 14
    }

    fun renderStackSection(area: Area, startY: Int, key: String, labelKey: String, emptyKey: String?, stacks: Map<CoreModelRecipe.Stack, Double>, sign: Double,
        rateColor: Int, voided: Toggle, hasActionButton: Toggle, side: Side): Int {
        var curY = renderSectionHeader(area, startY, key, rateColor, labelKey, stacks.size, ClientGuiFormat.activeTimeUnit.suffix)
        if (foldedSections.contains(key)) return curY
        if (stacks.isEmpty() && emptyKey != null) {
            area.graphics.drawString(font, text(emptyKey), area.x + 18, curY + 2, Theme.FAINT, false)
            curY += 14
        }
        for ((stack, rate) in stacks) {
            if (area.shows(curY)) { renderSummaryRow(area, key, curY, stack, sign * rate, rateColor, voided, hasActionButton, side) }
            curY += 18
        }
        return curY + 2
    }

    /** Not Running (stopped machines, on top) or Underused (slower than they could be, above Machines). */
    fun renderSlowSection(area: Area, startY: Int, key: String, labelKey: String, color: Int, machines: List<Problem>): Int {
        var curY = renderSectionHeader(area, startY, key, color, labelKey, machines.size, "")
        if (foldedSections.contains(key)) return curY
        for (p in machines) {
            if (area.shows(curY)) {
                if (area.hovers(curY, 14)) {
                    hover = ProblemRow(p)
                    Theme.hoverBox(area.graphics, area.x + 1, curY - 1, area.width - 3, 18)
                }
                val right = when {
                    p.reason == null -> ""
                    p.reason.kind == CoreSolver.Reason.Kind.DEAD_LOOP -> tr("reason.loop")
                    else -> p.reason.percent().toString() + "%"
                }
                val rightW = font.width(right)
                var textX = area.x + 18
                if (p.reason != null && p.reason.port >= 0) {
                    ClientRender.Ingredients.render(area.graphics, p.node.inputs[p.reason.port], textX, curY)
                    textX += 20
                }
                area.graphics.drawString(font, font.plainSubstrByWidth(p.node.machineDisplayName, area.x + area.width - 14 - rightW - textX), textX, curY + 4,
                    Theme.TEXT, false)
                area.graphics.drawString(font, right, area.x + area.width - 10 - rightW, curY + 4, if (p.reason == null) Theme.PROBLEM
                    else ClientRenderCard.reasonColor(p.reason), false)
            }
            curY += 18
        }
        return curY + 2
    }

    /**
     * Two rows: Power, "+6 EU/t · 0.19A" and the page's highest tier, and Steam, "+96 mB/t". Each is what is left over, or below 0 what is used from outside:
     * red when the page's own makers fall short. Under Power comes a line per voltage when there is more than one. When the page both makes and uses it, Made,
     * Used and their ratio follow, "4.4 : 1 · 77% kept".
     */
    fun renderPowerSection(area: Area, startY: Int, summary: CoreSolverSummary.Balance): Int {
        var curY = renderSectionHeader(area, startY, "power", Theme.WIRE_POWER, "gui.gregsheet.summary.power", null, "")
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
                    right -= ClientGui.TierLabel.WIDTH
                    ClientGui.TierLabel.draw(area.graphics, tier, right, curY + 1)
                    right -= 4
                }
                val end = area.graphics.drawString(font, tr(if (pool.steam == null) "summary.power" else "summary.steam"), area.x + 18, curY + 2, Theme.TEXT, false)
                /** In a small window the amps go, not the label. */
                val value = powerWithAmps(pool, tier).let { if (end + 4 + font.width(it) <= right) it else powerText(pool, pool.left, tier) }
                area.graphics.drawString(font, value, right - font.width(value), curY + 2, if (pool.left >= -EPS) Theme.POWER
                    else if (pool.made > 0) Theme.PROBLEM else Theme.OUTPUT, false)
            }
            curY += 14
            if (pool.steam == null) { curY = renderPowerTiers(area, curY) }
            if (pool.made <= EPS || pool.used <= EPS) continue
            val ratio = pool.made / pool.used
            val share = fmt("%.0f%%", (if (ratio >= 1) pool.left / pool.made else ratio) * 100)
            for ((label, full, color) in listOf(Triple("global_balance.power_made", powerText(pool, pool.made, tier), Theme.POWER),
                Triple("global_balance.power_used", powerText(pool, -pool.used, tier), Theme.OUTPUT), Triple("summary.power_ratio",
                    tr(if (ratio >= 1) "summary.power_kept" else "summary.power_covered", Numbers.formatCompactNumber(ratio), share),
                    if (ratio >= 1) Theme.TEXT else Theme.PROBLEM))) {
                if (area.shows(curY)) {
                    if (area.hovers(curY, 12)) { hover = Power(pool) }
                    val end = area.graphics.drawString(font, tr(label), area.x + 28, curY + 2, Theme.MUTED, false)
                    val right = area.x + area.width - 10
                    val value = if (end + 4 + font.width(full) <= right) full else full.substringAfter(" · ")
                    area.graphics.drawString(font, value, right - font.width(value), curY + 2, color, false)
                }
                curY += 14
            }
        }
        return curY + 2
    }

    /** A line per voltage the page uses, its label first: "-480 EU/t · 3.75A" at MV, or above 0 when more is made at that tier than used. */
    fun renderPowerTiers(area: Area, startY: Int): Int {
        var curY = startY
        for (pool in powerTiers) {
            if (area.shows(curY)) {
                if (area.hovers(curY, 12)) {
                    hover = Power(pool)
                    Theme.hoverBox(area.graphics, area.x + 1, curY - 1, area.width - 3, 13)
                }
                ClientGui.TierLabel.draw(area.graphics, pool.tier!!, area.x + 28, curY + 1)
                val value = powerWithAmps(pool, pool.tier)
                area.graphics.drawString(font, value, area.x + area.width - 10 - font.width(value), curY + 2,
                    if (pool.left >= -EPS) Theme.POWER else Theme.OUTPUT, false)
            }
            curY += 14
        }
        return curY
    }

    /** "+6 EU/t · 0.19A", or only the amps when the setting says so. */
    fun powerWithAmps(pool: CoreSolverSummary.PowerPool, tier: Voltage) = if (pool.steam != null || inAmps()) powerText(pool, pool.left, tier)
        else powerAmount(pool, pool.left) + " · " + Numbers.formatAmps(pool.left / tier.voltage, null).removePrefix("-")
    fun inAmps() = CoreStorage.settings.powerDisplayMode == PowerDisplay.AMPS
    /** An amount of power with its sign, EU as amps of the tier when the setting says so. */
    fun powerText(pool: CoreSolverSummary.PowerPool, amount: Double, tier: Voltage) = if (pool.steam != null || !inAmps()) powerAmount(pool, amount)
        else (if (amount > EPS) "+" else "") + Numbers.formatAmps(amount / tier.voltage, null)

    /** Make Task on the right of its heading makes the page a task, and Open Task opens it; a page with a task has a box in each row to tick once built. */
    fun renderMachinesSection(k: ClientDialog.Kit, area: Area, startY: Int, summary: CoreSolverSummary.Balance): Int {
        val page = CoreStorage.pageManager.activePage
        val task = CoreTasks.ofPage(page.id)
        var curY = renderSectionHeader(area, startY, "machines", Theme.TEXT, "gui.gregsheet.summary.machines", summary.totalMachineCount, "")
        renderTaskButton(k, area, startY + 2, page, task)
        if (foldedSections.contains("machines")) return curY
        for ((name, n) in summary.machineBreakdown) {
            if (area.shows(curY)) {
                if (area.hovers(curY, 12)) {
                    hover = Machine(name)
                    Theme.hoverBox(area.graphics, area.x + 1, curY - 1, area.width - 3, 13)
                }
                val thing = task?.things?.firstOrNull { it.machine == name }
                val built = thing?.ticked == Toggle.ON
                val count = if (thing != null && thing.built > 0 && !built) "${thing.built}/${CoreTasks.count(thing)}" else "×$n"
                val countW = font.width(count)
                val textX = area.x + (if (thing == null) 18 else 22)
                area.graphics.drawString(font, font.plainSubstrByWidth(name, area.x + area.width - countW - 14 - textX), textX, curY + 2,
                    if (built) Theme.MUTED else Theme.TEXT, false)
                if (thing != null) renderTick(k, area, curY, task, thing)
                area.graphics.drawString(font, count, area.x + area.width - 10 - countW, curY + 2, Theme.MUTED, false)
            }
            curY += 14
        }
        return curY + 2
    }

    fun renderTaskButton(k: ClientDialog.Kit, area: Area, y: Int, page: CoreStoragePages.Page, task: CoreTasks.Task?) {
        val name = ClientDialogTasks.buttonName(page)
        val x = area.x + area.width - 18 - font.width(name)
        if (k.button(name, x, y, font.width(name) + 10, 13) { ClientDialogTasks.openForPage(screen, page) }) overTask = Toggle.ON
        if (task != null) k.textRight(ClientPinned.progress(task), x - 6, y + 2, if (CoreTasks.ticked(task) == task.things.size) Theme.POWER else Theme.MUTED)
    }

    fun renderTick(k: ClientDialog.Kit, area: Area, y: Int, task: CoreTasks.Task, thing: CoreTasks.Thing) {
        k.checkbox("", area.x + 2, y - 1, 18, 14, thing.ticked) { ClientPinned.tick(task, thing) }
    }

    companion object {
        /** Machines that can't run first, then dead loops, stopped machines and short ones. One with only part of a machine spare is fine. */
        fun findSlowMachines(graph: CoreModelGraph) = graph.nodes.filter { !it.isJunction }.mapNotNull { node ->
            val warnings = node.getOperationalWarnings(graph)
            val reason = CoreSolver.reason(graph, node)?.takeIf { it.spare == 0.0 }
            if (warnings.isNotEmpty() || reason != null || !node.role.isOperational(graph)) Problem(node, reason, warnings) else null
        }.sortedBy { if (it.reason == null) 0 else 3 - it.reason.kind.ordinal }

        fun has(stacks: List<CoreModelRecipe.Stack?>, stack: CoreModelRecipe.Stack) = stacks.any { it != null && it == stack }

        /** "+224 EU/t" or "-64 mB/t". */
        fun powerAmount(pool: CoreSolverSummary.PowerPool, amount: Double) = (when { amount > EPS -> "+"; amount < -EPS -> "-"; else -> "" }) + (if (pool.steam == null) Numbers.formatCompactNumber(Math.abs(amount)) + " EU/t" else ClientGuiFormat.formatRate(Math.abs(amount),
            pool.steam))

        fun renderLabelValue(graphics: GuiGraphics, x: Int, w: Int, curY: Int, label: String, value: String): Int {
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
                    if (out == stack && i in node.voidedOutputs != (voided == Toggle.ON)) {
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
 * The folding panel on the left edge, under the top bar, with the tabs Overview, Pages and Modules.
 * Folded it is a thin strip. [ClientGuiScreen.canvasLeft] starts the board right of it.
 * The tabs' contents are [ClientGuiSummary], [ClientGuiPages.Browser] and [Modules].
 */
class ClientGuiDock(val screen: ClientGuiScreen) {
    enum class Tab(val key: String) {
        OVERVIEW("gui.gregsheet.summary"), PAGES("gui.gregsheet.dock.pages"), MODULES("gui.gregsheet.dock.modules")
    }

    /**
     * The Modules tab: search, New Module and Templates, then every module of the board, the ones with a card on some page first. A click opens the module's
     * page, dragging one onto the board or its + puts a card of it on the open page (all cards of a module show the same page), right-click has the rest.
     */
    inner class Modules {
        val scroll = ClientDialog.Scroll()
        val searchBox = newField(label("dock.search"), 40).apply { setResponder { scroll.toTop() } }
        var hovered: CoreStoragePages.Page? = null
        var overAdd = false
        var overNew = false
        /** The module being renamed in its row, and the box it is typed in. */
        var renaming: CoreStoragePages.Page? = null
        var renameBox: EditBox? = null
        /** Where the mouse went down, the row it went down on, and whether it has moved far enough to drag that module instead of opening it. */
        var pressed = Mouse(0.0, 0.0)
        var held: CoreStoragePages.Page? = null
        var dragging = Toggle.OFF
        /** The text box with the keyboard. */
        val focused get() = renameBox ?: searchBox.takeIf { it.isFocused }

        fun startRename(page: CoreStoragePages.Page) {
            searchBox.isFocused = false
            renaming = page
            renameBox = newField(Component.empty(), 64).apply {
                value = page.name
                moveCursorToEnd()
                setHighlightPos(0)
                setFocused(true)
            }
        }

        fun finishRename(keep: Toggle) {
            val page = renaming ?: return
            val name = renameBox!!.value.trim()
            renaming = null
            renameBox = null
            if (keep == Toggle.OFF || name.isEmpty() || name == page.name) return
            CoreSolverModules.rename(page, name)
            screen.markSummaryDirty()
        }

        /** The dock switched to another tab or folded. */
        fun onHidden() {
            finishRename(Toggle.ON)
            searchBox.isFocused = false
            held = null
            dragging = Toggle.OFF
        }

        /** Every key goes to the text being typed. Enter and Esc end it; Esc drops a new name. */
        fun keyPressed(key: Key): Boolean {
            val box = focused ?: return false
            when {
                !key.isEnter && !key.isEscape -> box.keyPressed(key)
                box === searchBox -> box.isFocused = false
                else -> finishRename(toggle(key.isEnter))
            }
            return true
        }

        fun render(k: ClientDialog.Kit, x: Int, y: Int, w: Int, bottom: Int) {
            hovered = null
            overAdd = false
            val templatesW = font.width(tr("templates.button")) + 12
            val newX = x + w - templatesW - 25
            k.input(searchBox, x + 6, y + 4, newX - x - 9, 16)
            k.rightHit(x + 6, y + 4, newX - x - 9, 16) { searchBox.value = "" }
            overNew = k.hit(newX, y + 4, 16, 16) { screen.actionHandler.newModule() }
            if (overNew) Theme.hoverBox(k.g, newX, y + 4, 16, 16)
            val newColor = if (overNew) Theme.TEXT else Theme.MUTED
            ClientGuiPages.Browser.drawModuleIcon(k.g, newX + 2, y + 7, newColor)
            ClientGuiPages.Browser.drawPlus(k.g, newX + 8, y + 12, newColor)
            k.button(tr("templates.button"), newX + 19, y + 4, templatesW, 16) { screen.dialogManager.openTemplates() }
            val modules = ClientGuiPages.Browser.byName(CoreStorage.pageManager.pages.filter { it.isModuleSubPage })
            val query = lower(searchBox.value.trim())
            val found = modules.filter { query in lower(it.name) }
            val top = y + 24
            if (found.isEmpty()) {
                for ((i, line) in font.split(label(if (modules.isEmpty()) "modules.empty" else "none"), w - 16).withIndex()) {
                    k.g.drawString(font, line, x + 8, top + 4 + i * 10, Theme.FAINT, false)
                }
                return
            }
            val used = CoreStorage.pageManager.pages.flatMapTo(HashSet()) { p -> p.graph.nodes.filter { it.isModule }.map { it.subPageId } }
            val (inUse, notUsed) = found.partition { it.id in used }
            val folded = screen.summaryOverlay.foldedSections
            k.area(scroll, x, top, w, bottom - top - 2, ROW_H) { start ->
                val area = ClientGuiSummary.Area(k.g, x, w, top, bottom - top - 2, k.mouseX, k.mouseY)
                var rowY = start
                for ((key, group) in listOf("modules.in_use" to inUse, "modules.not_used" to notUsed)) {
                    if (group.isEmpty()) continue
                    rowY = screen.summaryOverlay.renderSectionHeader(area, rowY, key, Theme.MUTED, "gui.gregsheet.$key", group.size, "")
                    k.hit(x + 8, rowY - 16, w - 16, 14) { ClientGuiPages.Browser.flip(folded, key) }
                    if (key in folded && query.isEmpty()) continue
                    for (page in group) {
                        if (rowY > top - ROW_H && rowY < bottom) { renderRow(k, page, x + 1, rowY, w - 2) }
                        rowY += ROW_H
                    }
                }
                rowY
            }
            if (dragging == Toggle.ON) { renderDragged(k) }
        }

        /** What the module makes, its name and the highest tier inside; under the mouse a + in place of the tier. */
        fun renderRow(k: ClientDialog.Kit, page: CoreStoragePages.Page, x: Int, y: Int, w: Int) {
            val card = CoreSolverModules.sample(page)
            val open = page === CoreStorage.pageManager.activePage
            val right = x + w - 4 - ClientDialog.Scroll.BAR_W
            if (k.row(x, y, w, ROW_H, toggle(open)) { held = page } && dragging == Toggle.OFF) hovered = page
            if (hovered === page && !open) {
                overAdd = k.hit(right - 16, y + 2, 16, ROW_H - 4) { screen.actionHandler.placeModule(page) }
                if (overAdd) Theme.hoverBox(k.g, right - 16, y + 2, 16, ROW_H - 4)
                k.text("+", right - 11, y + 6, Theme.TEXT)
            }
            else if (ClientGuiLayout.showsTier(card)) { ClientGui.TierLabel.draw(k.g, card.targetTier, right - ClientGui.TierLabel.WIDTH, y + 5) }
            val made = CoreSolverModules.main(card, Side.OUTPUT)
            if (made == null) { ClientGuiPages.Browser.drawModuleIcon(k.g, x + 8, y + 6, Theme.FAINT) }
            else { ClientRender.Ingredients.render(k.g, made, x + 5, y + 2) }
            val room = right - ClientGui.TierLabel.WIDTH - 6 - (x + 27)
            val box = renameBox
            if (page === renaming && box != null) { field(k.g, box, x + 23, y + 1, room + 4, ROW_H - 2, k.mouseX, k.mouseY, 0f) }
            else { k.text(k.fit(page.name, room), x + 27, y + 6, Theme.TEXT) }
        }

        /** The dragged module's name at the mouse, and over the board the outline of the card it will be. */
        fun renderDragged(k: ClientDialog.Kit) {
            val page = held ?: return
            k.g.layer(420f) {
                if (overBoard(Mouse(k.mouseX.toDouble(), k.mouseY.toDouble()))) {
                    val card = CoreSolverModules.sample(page)
                    val cardW = (card.cardWidth * screen.zoom).toInt()
                    val left = k.mouseX - cardW / 2
                    val top = k.mouseY - (GRAB_Y * screen.zoom).toInt()
                    k.scissor.enable(k.g, screen.canvasLeft, screen.headerBottomY, screen.width - screen.summaryRightOffset, screen.height)
                    k.box(left, top, cardW, (card.displayHeight * screen.zoom).toInt(), Theme.alpha(Theme.CARD, 0xB0), Theme.MODULE)
                    k.g.disableScissor()
                }
                val nameW = font.width(page.name) + 12
                val nameX = Math.min(k.mouseX + 8, screen.width - nameW)
                k.box(nameX, k.mouseY + 4, nameW, 14, Theme.PANEL, Theme.HOVER_LINE)
                k.text(page.name, nameX + 6, k.mouseY + 7, Theme.TEXT)
            }
        }

        fun overBoard(mouse: Mouse) = !isMouseOver(mouse) && mouse.y >= screen.headerBottomY && mouse.x < screen.width - screen.summaryRightOffset

        fun mouseDragged(mouse: Mouse): Boolean {
            if (held == null) return false
            if (ClientGui.pastSlop(pressed.x, pressed.y, mouse.x, mouse.y)) dragging = Toggle.ON
            return true
        }

        /** Opens the module that was clicked, or puts a card of the dragged one where it is let go; back on the dock nothing happens. */
        fun mouseReleased(mouse: Mouse): Boolean {
            val page = held ?: return false
            val dragged = dragging
            held = null
            dragging = Toggle.OFF
            if (dragged == Toggle.OFF) { screen.openModule(page) }
            else if (overBoard(mouse)) { screen.actionHandler.placeModule(page, at = doubleArrayOf(screen.toCanvasX(mouse.x), screen.toCanvasY(mouse.y) - GRAB_Y)) }
            return true
        }

        fun rightClick(mouse: Mouse) {
            val page = hovered
            if (page == null) { kit.click(mouse) }
            else { screen.canvasHandler.ctx.contextMenu.openForModule(mouse.x, mouse.y, page) { startRename(page) } }
        }

        fun renderTooltip(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
            if (overNew) return ClientRenderTooltips.Board.renderTooltip(graphics, label("modules.new"), mouseX, mouseY)
            val page = hovered ?: return
            val tip = Tip().line(page.name)
            val on = CoreSolverModules.users(page.id).groupingBy { it.first.name }.eachCount()
            if (overAdd) { tip.line(tr("modules.add_here")) }
            else {
                if (on.isEmpty()) tip.line(tr("modules.unused_tip"))
                for ((name, count) in on) tip.value(name, "×$count")
                tip.hint(tr("modules.hint"))
            }
            ClientRenderTooltips.Board.renderComponentTooltip(graphics, tip, mouseX, mouseY)
        }
    }

    val modules = Modules()

    val kit = ClientDialog.Kit()
    var tab = tabs().lastOrNull { it.name == CoreStorage.settings.dockTab } ?: Tab.OVERVIEW
    @JvmField var folded = toggle(CoreStorage.isSummaryOverlayCollapsed)
    /** Folded only to make room for the Details panel on a narrow window: unfolds again when it closes. */
    var foldedForDetails = Toggle.OFF
    var hoveredTab: Tab? = null

    // ---------------------------------------------------------------- state
    fun tab() = tab
    val isFolded get() = folded == Toggle.ON
    /** Open on this tab. */
    fun shows(t: Tab) = folded == Toggle.OFF && tab == t

    /** Written out, not Tab.entries: after a live push that still holds a removed tab. */
    fun tabs() = listOf(Tab.OVERVIEW, Tab.PAGES, Tab.MODULES)

    fun setFolded(folded: Toggle) {
        if (this.folded == folded) return
        if (folded == Toggle.ON) leave(tab)
        this.folded = folded
        CoreStorage.settings.summaryOverlayCollapsed = folded
        if (folded == Toggle.OFF) enter(tab)
    }

    /** Unfolds the dock on this tab. */
    fun show(t: Tab) {
        foldedForDetails = Toggle.OFF
        if (t != tab && folded == Toggle.OFF) leave(tab)
        val changed = t != tab || folded == Toggle.ON
        tab = t
        CoreStorage.settings.dockTab = t.name
        if (folded == Toggle.ON) {
            folded = Toggle.OFF
            CoreStorage.settings.summaryOverlayCollapsed = Toggle.OFF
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
        if (t == Tab.MODULES) modules.onHidden()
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
    fun bottom() = screen.height
    /** Width when open. */
    fun width() = Math.min(MAX_W, Math.max(160, screen.width / 3))
    /** How much of the left edge the dock covers, open or folded. */
    fun reservedWidth() = if (folded == Toggle.ON) STRIP_W else width()
    /** Where the open tab's content starts, under the tab buttons. */
    fun contentTop() = top() + HEADER_H
    fun isMouseOver(mouse: Mouse) = mouse.x >= 0 && mouse.x <= reservedWidth() && mouse.y >= top() && mouse.y <= bottom()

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
            graphics.drawString(font, "»", 4, top + 8, if (hover) Theme.TEXT else Theme.MUTED, false)
            graphics.pose().popPose()
            return
        }
        val w = width()
        graphics.fill(0, top, w, bottom, Theme.PANEL)
        graphics.fill(w - 1, top, w, bottom, Theme.LINE)
        graphics.fill(0, top + HEADER_H - 1, w - 1, top + HEADER_H, Theme.LINE)
        renderTabs(w - 1, top)
        when (tab) {
            Tab.OVERVIEW -> screen.activeSummary?.let { screen.summaryOverlay.render(kit, 0, contentTop(), w - 1, bottom, it) }
            Tab.PAGES -> screen.pageBrowserDrawer.render(graphics, 0, contentTop(), w - 1, bottom, mouseX, mouseY, partialTicks)
            else -> modules.render(kit, 0, contentTop(), w - 1, bottom)
        }
        if (tab != Tab.OVERVIEW) screen.summaryOverlay.clearHover()
        graphics.pose().popPose()
    }

    /** Plain words that share the header, each with its width plus an even part of the space left; the open one is bright with an amber line, like a page tab. */
    fun renderTabs(w: Int, top: Int) {
        val tabs = tabs()
        val extra = Math.max(0, (w - tabs.sumOf { font.width(label(it)) }) / tabs.size)
        var x = 0
        for ((i, t) in tabs.withIndex()) {
            val tw = if (i == tabs.size - 1) w - x else font.width(label(t)) + extra
            if (kit.hit(x, top, tw, HEADER_H - 1) { clickTab(t) }) hoveredTab = t
            if (hoveredTab == t) Theme.hoverBox(kit.g, x, top, tw, HEADER_H - 1)
            if (t == tab) kit.g.fill(x, top + HEADER_H - 2, x + tw, top + HEADER_H, Theme.SELECTED)
            kit.textCenter(label(t), x + tw / 2, top + 7, if (t == tab || hoveredTab == t) Theme.TEXT else Theme.MUTED)
            x += tw
        }
    }

    fun label(t: Tab): String {
        val selected = screen.selectionModel.selectedNodeIds.size
        return if (t == Tab.OVERVIEW && selected > 0) text(t.key) + " (" + selected + ")" else text(t.key)
    }

    /** Draws the dock's tooltips. True when the mouse is on the dock, so the board shows none. */
    fun renderTooltips(graphics: GuiGraphics, mouseX: Int, mouseY: Int): Boolean {
        if (modules.dragging == Toggle.ON) return true
        if (!isMouseOver(Mouse(mouseX.toDouble(), mouseY.toDouble()))) return false
        if (folded == Toggle.ON) { ClientRenderTooltips.Board.renderTooltip(graphics, label("dock.unfold_hint"), mouseX, mouseY) }
        else if (hoveredTab == tab) { ClientRenderTooltips.Board.renderTooltip(graphics, label("dock.fold_hint"), mouseX, mouseY) }
        else if (tab == Tab.OVERVIEW) { screen.summaryOverlay.renderTooltips(graphics, mouseX, mouseY) }
        else if (tab == Tab.PAGES) { screen.pageBrowserDrawer.renderTooltips(graphics, mouseX, mouseY) }
        else if (tab == Tab.MODULES) { modules.renderTooltip(graphics, mouseX, mouseY) }
        return true
    }

    // ---------------------------------------------------------------- input
    fun mouseClicked(mouse: Mouse): Boolean {
        if (modules.renameBox?.mouseClicked(mouse) == true) return true
        modules.finishRename(Toggle.ON)
        modules.searchBox.isFocused = false
        modules.pressed = mouse
        if (shows(Tab.PAGES) && screen.pageBrowserDrawer.mouseClicked(mouse)) return true
        if (!isMouseOver(mouse)) return false
        if (mouse.button == 0 && kit.click(mouse)) return true
        if (shows(Tab.MODULES) && mouse.button == 1) modules.rightClick(mouse)
        if (shows(Tab.OVERVIEW)) screen.summaryOverlay.mouseClicked(mouse)
        return true // the rest of the dock swallows clicks, so they don't reach the board
    }

    fun mouseReleased(mouse: Mouse) = kit.release() || modules.mouseReleased(mouse) || (shows(Tab.PAGES) && screen.pageBrowserDrawer.mouseReleased(mouse))
    fun mouseDragged(mouse: Mouse) = kit.drag(mouse.y) || modules.mouseDragged(mouse) || (shows(Tab.PAGES) && screen.pageBrowserDrawer.mouseDragged(mouse))

    fun mouseScrolled(mouse: Mouse): Boolean {
        if (!isMouseOver(mouse)) return false
        if (shows(Tab.PAGES)) screen.pageBrowserDrawer.mouseScrolled(mouse)
        if (shows(Tab.OVERVIEW) || shows(Tab.MODULES)) kit.scroll(mouse)
        return true
    }

    fun keyPressed(key: Key) = (shows(Tab.PAGES) && screen.pageBrowserDrawer.keyPressed(key)) || modules.keyPressed(key)
    fun charTyped(char: Char) = modules.focused?.charTyped(char)
        ?: (shows(Tab.PAGES) && screen.pageBrowserDrawer.charTyped(char))
    /** The Pages tab's search or name box, or the Modules tab's, while it has the keyboard, else null. */
    val focusedEditBox: EditBox? get() = modules.focused ?: if (shows(Tab.PAGES)) screen.pageBrowserDrawer.focusedEditBox else null

    fun tick() {
        modules.focused?.tick()
        if (shows(Tab.PAGES)) screen.pageBrowserDrawer.tick()
    }

    companion object {
        const val MAX_W = 240
        const val STRIP_W = 14
        const val HEADER_H = 22
        const val ROW_H = 20
        /** How far under its top edge, in board units, a module's card hangs on the mouse that drags it in. */
        const val GRAB_Y = 10

        // ---------------------------------------------------------------- shared parts for the dock's tabs
        /** A text box to draw with [field]. */
        fun newField(hint: Component, maxLength: Int) = EditBox(font, 0, 0, 100, 10, hint).apply {
            setHint(hint)
            setMaxLength(maxLength)
        }

        /** Sets a box's width and scrolls it again: text put in before the box was drawn was scrolled for the width it had then, and its start stayed hidden. */
        fun widen(box: EditBox, width: Int) {
            val cursor = box.cursorPosition
            val marked = box.highlighted
            box.setWidth(width)
            box.setHighlightPos(0)
            box.setHighlightPos(cursor)
            if (marked.isNotEmpty()) {
                box.setHighlightPos(cursor + (if (cursor >= marked.length && box.value.startsWith(marked, cursor - marked.length)) -marked.length else marked.length))
            }
        }

        /** Draws a text box in the board's colours instead of the game's black one, and moves it there. */
        fun field(graphics: GuiGraphics, box: EditBox, x: Int, y: Int, w: Int, h: Int, mouseX: Int, mouseY: Int, partialTicks: Float) {
            graphics.fill(x, y, x + w, y + h, Theme.SLOT)
            graphics.renderOutline(x, y, w, h, if (box.isFocused) Theme.HOVER_LINE else Theme.SLOT_LINE)
            box.setBordered(false)
            box.setTextColor(Theme.TEXT)
            box.setX(x + 4)
            box.setY(y + (h - 8) / 2)
            if (box.width != w - 8) { widen(box, w - 8) }
            box.render(graphics, mouseX, mouseY, partialTicks)
        }
    }
}
