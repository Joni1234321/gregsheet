package com.gtceu.calcboard.client
import com.gtceu.calcboard.client.ClientDialog.Companion.tr
import com.gtceu.calcboard.client.ClientDialog.Kit
import com.gtceu.calcboard.client.ClientDialogMachine.Companion.line
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelNode.Anchoring
import com.gtceu.calcboard.core.CoreModelNode.Naming
import com.gtceu.calcboard.core.CoreModelTypes.Supply
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.clamp
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.lower
import com.gtceu.calcboard.core.CoreUtil.text
import kotlin.math.max
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.network.chat.Component
import net.minecraftforge.common.MinecraftForge
import org.lwjgl.glfw.GLFW
/** Junction pop-up: supply mode on one tab; buffer, split mode and per-output priority, weight and cap on the other. */
class ClientDialogJunction(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 340, 250) {
    enum class Tab(val key: String) { SUPPLY("junction.tab_supply_mode"), ALLOCATION("junction.tab_flow_allocation") }

    companion object {
        fun newBox(maxLength: Int, key: String, text: String) = EditBox(Minecraft.getInstance().font, 0, 0, 0, 14, Component.translatable("gui.gtcalcboard.junction.$key")).apply {
            setMaxLength(maxLength)
            value = text
        }

        fun tip(k: Kit, key: String, vararg args: Any?) { k.g.renderTooltip(k.font, Component.translatable("gui.gtcalcboard.$key", *args), k.mouseX, k.mouseY) }
        fun isRateMode(mode: Supply) = mode == Supply.FIXED_RATE || mode == Supply.FIXED_DRAIN
        /** Factor from per-second rates to the rate unit shown on screen. */
        fun timeFactor() = ClientGuiFormat.activeTimeUnit.let { if (!it.isRecipeBatchMode) it.factor else 1.0 }
        fun nameOr(name: String?, fallback: String) = name?.takeIf { it.isNotBlank() } ?: fallback
        fun formatWeight(weight: Double) = if (!weight.isFinite() || weight < 0.0) "1" else if (weight == Math.floor(weight)) weight.toLong().toString() else fmt("%.2f", weight).replace(Regex("\\.?0+$"), "")
        fun formatRate(rate: Double) = if (rate <= 0.0) "0.0" else fmt(if (rate >= 100.0) "%.2f" else if (rate >= 1.0) "%.3f" else "%.4f", rate).replace(Regex("\\.?0+$"), "")
        /** The number in a box, or 0 when it is not one. */
        fun num(box: EditBox) = box.value.trim().toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0
    }

    /** One line of the allocation list: an outgoing wire, or a target on another page when edge is null. */
    class Row(val edge: CoreModelGraph.ConnectionEdge?, var pageId: String?, priority: Int, weight: Double, limit: Double) {
        val priority = newBox(6, "priority_label", priority.toString())
        val weight = newBox(8, "weight_label", formatWeight(weight))
        val limit = newBox(16, "fixed_limit", if (limit > EPS) fmt("%.2f", limit) else "0.0")
    }

    lateinit var targetNode: CoreModelNode
    var activeTab = Tab.SUPPLY
    lateinit var selectedMode: Supply
    lateinit var splitMode: CoreModelTypes.SplitMode
    var isAnchor = Toggle.OFF
    var buffering = Toggle.OFF
    lateinit var nameEditBox: EditBox
    lateinit var rateEditBox: EditBox
    lateinit var bufferSizeEditBox: EditBox
    val scroll = ClientDialog.Scroll()
    val rows = ArrayList<Row>()
    /** The edit boxes drawn last frame: only these take clicks and keys. */
    val shown = ArrayList<EditBox>()
    var linkedSourcePageId: String? = null
    var linkedSourceNodeId: String? = null

    fun storedRate(mode: Supply) = if (mode == Supply.FIXED_DRAIN) targetNode.externalDrainRate else targetNode.externalSupplyRate

    fun open(node: CoreModelNode?) {
        if (node == null || !node.isJunction) return
        targetNode = node
        selectedMode = node.supplyMode
        splitMode = node.junctionSplitMode
        buffering = if (node.isJunctionBuffer) Toggle.ON else Toggle.OFF
        isAnchor = if (node.anchoring == Anchoring.ANCHOR) Toggle.ON else Toggle.OFF
        activeTab = Tab.SUPPLY
        scroll.toTop()
        visible = Toggle.ON
        nameEditBox = EditBox(Minecraft.getInstance().font, 0, 0, w - 42, 16, Component.translatable("gui.gtcalcboard.junction.name_hint"))
        nameEditBox.setMaxLength(48)
        nameEditBox.value = if (node.naming == Naming.CUSTOM) node.name else ""
        updateNameHint()
        val rate = storedRate(selectedMode)
        rateEditBox = newBox(16, "supply_rate", if (rate > 0) formatRate(rate * timeFactor()) else "100.0")
        val bufSize = node.junctionBufferSize
        bufferSizeEditBox = newBox(16, "buffer_size", if (bufSize > 0.0) fmt("%.2f", bufSize) else "500.0")
        rows.clear()
        for (edge in parent.graph.connections) { if (edge.fromNodeId == node.id) rows.add(Row(edge, null, edge.priority, edge.weight, edge.fixedFlowLimit)) }
        for (t in node.exportTargets) { rows.add(Row(null, t.targetPageId, t.priority, 1.0, t.fixedLimit)) }
        linkedSourcePageId = node.linkedSourcePageId
        linkedSourceNodeId = node.linkedSourceNodeId
    }

    fun updateNameHint() { nameEditBox.setHint(line(Theme.FAINT, targetNode.junctionIngredient?.getDisplayName() ?: tr("tooltip.reroute_junction"))) }

    /** Positions and draws an edit box, and lets it take clicks and keys this frame. */
    fun place(k: Kit, box: EditBox, bx: Int, by: Int, bw: Int) {
        ClientGuiDock.field(k.g, box, bx, by, bw, box.getHeight(), k.mouseX, k.mouseY, 0f)
        shown.add(box)
    }

    override fun draw(k: Kit, x: Int, y: Int) {
        shown.clear()
        k.frame(x, y, w, h, tr("junction.dialog_title"))
        k.closeBox(x + w - 18, y + 3, this::close)
        val bound = targetNode.junctionIngredient
        if (bound != null) ClientRender.Ingredients.render(k.g, bound, x + 10, y + 24)
        val nameX = if (bound != null) 32 else 10
        place(k, nameEditBox, x + nameX, y + 24, w - 10 - nameX)
        val tabW = (w - 24) / 2
        for (tab in Tab.entries) { k.tab(tr(tab.key), x + 10 + tab.ordinal * (tabW + 4), y + 46, tabW, 16, if (activeTab == tab) Toggle.ON else Toggle.OFF) { activeTab = tab } }
        when (activeTab) {
            Tab.SUPPLY -> drawSupplyTab(k, x, y)
            Tab.ALLOCATION -> drawAllocationTab(k, x, y)
        }
        k.button(tr("cancel_btn"), x + w - 164, y + h - 24, 75, 18, this::close)
        k.button(tr("apply_btn"), x + w - 83, y + h - 24, 75, 18, Kit.Style.PRIMARY, this::applyChanges)
    }

    fun drawSupplyTab(k: Kit, x: Int, y: Int) {
        Supply.entries.forEachIndexed { i, mode ->
            val optY = y + 68 + i * 17
            k.checkbox(text(mode.translationKey), x + 10, optY, w - 20, 14, if (selectedMode == mode) Toggle.ON else Toggle.OFF) { selectMode(mode) }
            if (selectedMode == mode && isRateMode(mode)) drawRateBox(k, x, optY)
        }
        if (isRateMode(selectedMode)) {
            if (k.checkbox(tr("junction.anchor_checkbox"), x + 10, y + 176, w - 20, 16, isAnchor) { isAnchor = isAnchor.other() }) { tip(k, "junction.anchor_tooltip") }
        }
        else if (selectedMode == Supply.LINKED_JUNCTION) { drawLinkedSource(k, x, y + 174) }
    }

    fun selectMode(mode: Supply) {
        if (mode == selectedMode) return
        selectedMode = mode
        rateEditBox.isFocused = isRateMode(mode)
        if (isRateMode(mode) && storedRate(mode) > 0.0) rateEditBox.value = formatRate(storedRate(mode) * timeFactor())
    }

    /** The rate box, its unit and the Match button that fills in what the wires around the junction ask for. */
    fun drawRateBox(k: Kit, x: Int, optY: Int) {
        val matchX = x + w - 50
        val unit = rateUnitLabel()
        val unitW = k.font.width(unit)
        val unitX = matchX - 4 - unitW
        place(k, rateEditBox, unitX - 60, optY, 56)
        k.text(unit, unitX, optY + 3, Theme.MUTED)
        if (k.hover(unitX, optY, unitW, 14)) tip(k, "junction.supply_rate_unit_tooltip")
        if (k.button(tr("junction.match_btn"), matchX, optY, 42, 14) { rateEditBox.value = formatRate(matchRate() * timeFactor()) }) { tip(k, if (selectedMode == Supply.FIXED_RATE) "junction.match_demand_tooltip" else "junction.match_inflow_tooltip", ClientGuiFormat.formatRate(matchRate(), targetNode.junctionIngredient)) }
    }

    fun matchRate() = if (selectedMode == Supply.FIXED_RATE) downstreamDemand() else upstreamInflow()

    fun rateUnitLabel(): String {
        val stack = targetNode.junctionIngredient
        if (stack != null && stack.isStressUnit) return "SU"
        val suffix = ClientGuiFormat.activeTimeUnit.suffix
        if (stack != null && stack.isFluid) { return (if (ClientGuiFormat.activeFluidUnitMode == CoreModelTypes.FluidUnit.ALWAYS_B) "B" else "mB") + suffix }
        return suffix
    }

    fun drawLinkedSource(k: Kit, x: Int, startY: Int) {
        val page = sourcePage()
        val junction = sourceJunction(page)
        selectorRow(k, x, startY, "junction.source_page_label", if (page != null) nameOr(page.name, page.id) else tr("none_plain"), this::cycleSourcePage)
        selectorRow(k, x, startY + 17, "junction.source_junction_label", if (junction != null) nameOr(junction.name, junction.id) else tr("none_plain"), this::cycleSourceJunction)
        drawSourceStatus(k, x + 14, startY + 37, page, junction)
    }

    /** Caption, ◀, the name (a click opens the search for a source) and ▶. */
    fun selectorRow(k: Kit, x: Int, rowY: Int, captionKey: String, value: String, cycle: (Int) -> Unit) {
        k.text(tr(captionKey), x + 14, rowY + 3, Theme.MUTED)
        val boxW = w - 148
        k.button("◀", x + 106, rowY, 14, 14) { cycle(-1) }
        if (k.button(ClientDialogAddons.ellipsize(k.font, value, boxW - 8), x + 122, rowY, boxW, 14, this::openSourceSearch)) { k.g.renderComponentTooltip(k.font, listOf<Component>(line(Theme.TEXT, value), line(Theme.MUTED, tr("junction.search_source"))), k.mouseX, k.mouseY) }
        k.button("▶", x + w - 24, rowY, 14, 14) { cycle(1) }
    }

    fun drawSourceStatus(k: Kit, sx: Int, sy: Int, page: CoreStoragePages.Page?, junction: CoreModelNode?) {
        if (page == null || junction == null) return
        val stack = junction.junctionIngredient
        val metrics = CoreSolverWorkspace.calculateSourceJunctionMetrics(page, junction)
        val supply = metrics.totalProduction
        val demand = metrics.totalUsage
        val net = supply - demand
        val color = if (net > EPS) Theme.POWER else if (net < -EPS) Theme.PROBLEM else Theme.MUTED
        val status = (if (net > EPS) "+" else if (net < -EPS) "-" else "") + ClientGuiFormat.formatRate(if (color == Theme.MUTED) 0.0 else Math.abs(net), stack)
        k.text(tr("junction.source_net"), sx, sy, Theme.MUTED)
        k.text(status, x() + 122, sy, color)
        if (k.hover(sx, sy - 2, x() + 122 + k.font.width(status) - sx, 12)) {
            val prod = if (supply.isInfinite()) "∞" else "+" + ClientGuiFormat.formatRate(supply, stack)
            k.g.renderComponentTooltip(k.font, listOf<Component>(line(Theme.TEXT, nameOr(junction.name, junction.id)), line(Theme.MUTED, tr("junction.source_total_production", prod)), line(Theme.MUTED, tr("junction.source_total_usage", "-" + ClientGuiFormat.formatRate(demand, stack))), line(Theme.MUTED, tr("junction.source_available_surplus", ClientGuiFormat.formatRate(max(0.0, metrics.availableSurplus), stack)))), k.mouseX, k.mouseY)
        }
    }

    /** Pages a linked junction can draw from: every page except the active one. */
    fun candidatePages(): List<CoreStoragePages.Page> {
        val pages = CoreStorage.getInstance().pageManager
        val activeId = pages.activePage.id
        return pages.pages.filter { it.id != activeId }
    }

    /** Junctions on the page that carry the same ingredient (or any junction if either side is unbound). */
    fun candidateJunctions(page: CoreStoragePages.Page?): List<CoreModelNode> {
        if (page == null) return listOf()
        val bound = targetNode.junctionIngredient
        return page.graph.nodes.filter { it.isJunction && (bound == null || it.junctionIngredient == null || bound.matches(it.junctionIngredient)) }
    }

    /** The linked source page, falling back to the first candidate. */
    fun sourcePage(): CoreStoragePages.Page? {
        val pages = candidatePages()
        return pages.firstOrNull { it.id == linkedSourcePageId } ?: pages.firstOrNull()?.also { linkedSourcePageId = it.id }
    }

    /** The linked source junction on the page, falling back to the first candidate. */
    fun sourceJunction(page: CoreStoragePages.Page?): CoreModelNode? {
        val junctions = candidateJunctions(page)
        return junctions.firstOrNull { it.id == linkedSourceNodeId } ?: junctions.firstOrNull()?.also { linkedSourceNodeId = it.id }
    }

    fun syncBoundIngredientFromLinkedSource() { sourceJunction(sourcePage())?.junctionIngredient?.let { targetNode.bindJunctionIngredient(it.copy()) } }

    fun cycleSourcePage(dir: Int) {
        val pages = candidatePages()
        if (pages.isEmpty()) return
        val next = pages[(max(0, pages.indexOfFirst { it.id == linkedSourcePageId }) + dir + pages.size) % pages.size]
        linkedSourcePageId = next.id
        linkedSourceNodeId = candidateJunctions(next).firstOrNull()?.id
    }

    fun cycleSourceJunction(dir: Int) {
        val junctions = candidateJunctions(sourcePage())
        if (junctions.isEmpty()) return
        linkedSourceNodeId = junctions[(max(0, junctions.indexOfFirst { it.id == linkedSourceNodeId }) + dir + junctions.size) % junctions.size].id
    }

    fun openSourceSearch() {
        parent.dialogManager.openCrossPageSourceSearchDialog(targetNode, linkedSourcePageId, linkedSourceNodeId) { pageId, nodeId ->
            linkedSourcePageId = pageId
            linkedSourceNodeId = nodeId
            syncBoundIngredientFromLinkedSource()
            updateNameHint()
        }
    }

    fun drawAllocationTab(k: Kit, x: Int, y: Int) {
        val inflow = CoreSolver.output(parent.graph, targetNode, 0)
        k.text(tr("junction.total_inflow", ClientGuiFormat.formatRate(inflow, targetNode.junctionIngredient)), x + 14, y + 68, Theme.MUTED)
        k.checkbox(tr(if (buffering == Toggle.ON) "junction.mode_buffer" else "junction.mode_passthrough"), x + 10, y + 84, 190, 14, buffering) { buffering = buffering.other() }
        if (buffering == Toggle.ON) {
            place(k, bufferSizeEditBox, x + w - 90, y + 83, 75)
            val size = num(bufferSizeEditBox)
            k.text(tr("junction.charge_duration", fmt("%.2fs", if (inflow > EPS && size > 0.0) size / inflow else 0.0)), x + 175, y + 68, Theme.MUTED)
        }
        val modeY = y + 102
        k.text(tr("junction.split_mode_label"), x + 14, modeY + 3, Theme.MUTED)
        for (mode in CoreModelTypes.SplitMode.entries) {
            val key = lower(mode.name)
            if (k.tab(tr("junction.split_mode.$key"), x + 78 + mode.ordinal * 84, modeY, 80, 14, if (splitMode == mode) Toggle.ON else Toggle.OFF) { splitMode = mode }) { tip(k, "junction.${key}_tooltip") }
        }
        drawRows(k, x, y + 120)
    }

    /** The outgoing wires and other-page targets, three rows high. */
    fun drawRows(k: Kit, x: Int, headerY: Int) {
        k.text(tr("junction.port_allocation"), x + 14, headerY, Theme.TEXT)
        k.button(tr("junction.add_export_target"), x + 160, headerY - 3, 80, 14, this::addExportTarget)
        if (rows.isEmpty()) {
            k.text(tr("junction.no_outgoing"), x + 14, headerY + 19, Theme.FAINT)
            return
        }
        k.list(scroll, rows, x + 10, headerY + 12, w - 20, 3 * 22 + 2, 22) { row, _, rx, ry, rw ->
            val rowY = ry + 4
            val right = rx + rw
            val edge = row.edge
            if (edge == null) {
                val pageId = row.pageId!!
                val pageName = CoreStorage.PageRegistry.resolvePage(pageId)?.let { nameOr(it.name, pageId) } ?: pageId
                if (k.button(ClientDialogAddons.ellipsize(k.font, pageName, 80), rx + 3, rowY, 88, 14) { cycleTargetPage(row) }) { k.g.renderComponentTooltip(k.font, listOf<Component>(line(Theme.TEXT, pageName), line(Theme.MUTED, tr("junction.next_page"))), k.mouseX, k.mouseY) }
                cell(k, "P:", "priority_label", row.priority, rx + 95, rowY, 12, 24)
                cell(k, "Cap:", "fixed_limit", row.limit, rx + 135, rowY, 24, right - 21 - (rx + 159))
                k.closeBox(right - 16, rowY) { rows.remove(row) }
            } else {
                val to = parent.graph.findNodeById(edge.toNodeId)
                val label = "#${edge.outputIndex + 1} → " + (if (to != null) nameOr(to.name, edge.toNodeId) else edge.toNodeId)
                val labelW = if (splitMode == CoreModelTypes.SplitMode.WEIGHTED) 88 else 137
                k.text(ClientDialogAddons.ellipsize(k.font, label, labelW), rx + 3, rowY + 3, Theme.TEXT)
                if (k.font.width(label) > labelW && k.hover(rx + 3, rowY, labelW, 14)) k.g.renderTooltip(k.font, line(Theme.TEXT, label), k.mouseX, k.mouseY)
                cell(k, "P:", "priority_label", row.priority, rx + 7 + labelW, rowY, 12, 26)
                if (splitMode == CoreModelTypes.SplitMode.WEIGHTED) cell(k, "W:", "weight_label", row.weight, rx + 137, rowY, 14, 32)
                val capX = if (splitMode == CoreModelTypes.SplitMode.WEIGHTED) rx + 187 else rx + 191
                cell(k, "Cap:", "fixed_limit", row.limit, capX, rowY, 24, right - 3 - (capX + 24))
            }
        }
    }

    /** A short caption, explained by its tooltip, and its number box. */
    fun cell(k: Kit, caption: String, key: String, box: EditBox, cx: Int, rowY: Int, captionW: Int, boxW: Int) {
        k.text(caption, cx, rowY + 3, Theme.MUTED)
        place(k, box, cx + captionW, rowY, boxW)
        if (k.hover(cx, rowY, captionW, 14)) tip(k, "junction.$key")
    }

    fun pageTaken(pageId: String, except: Row?) = rows.any { it !== except && pageId == it.pageId }
    /** Adds an other-page target for the first page that has none yet. */
    fun addExportTarget() { candidatePages().firstOrNull { !pageTaken(it.id, null) }?.let { rows.add(Row(null, it.id, 0, 1.0, 0.0)) } }

    /** Moves an other-page target to the next page that no other target uses. */
    fun cycleTargetPage(row: Row) {
        val pages = candidatePages().map { it.id }
        val cur = pages.indexOf(row.pageId)
        for (step in 1..pages.size) {
            val id = pages[(cur + step) % pages.size]
            if (!pageTaken(id, row)) {
                row.pageId = id
                return
            }
        }
    }

    /** A click focuses the edit box under it and unfocuses the others; anything else goes to the parts drawn. */
    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (visible == Toggle.OFF) return false
        var hit: EditBox? = null
        for (box in shown) {
            val over = box.isMouseOver(mouseX, mouseY)
            box.isFocused = over
            if (over) hit = box
        }
        hit?.mouseClicked(mouseX, mouseY, button)
        return hit != null || super.mouseClicked(mouseX, mouseY, button)
    }

    /** What the consumers on output 0 still need after their other suppliers. */
    fun downstreamDemand(): Double {
        val graph = parent.graph
        var totalDeficit = 0.0
        for (edge in graph.connections) {
            if (edge.fromNodeId != targetNode.id || edge.outputIndex != 0) continue
            val consumer = graph.findNodeById(edge.toNodeId) ?: continue
            val demand = CoreSolver.demand(graph, consumer, edge.inputIndex)
            var otherSupply = 0.0
            for (other in graph.connections) {
                if (other.toNodeId == consumer.id && other.inputIndex == edge.inputIndex && other.fromNodeId != targetNode.id) { otherSupply += CoreSolver.edgeFlow(graph, other) }
            }
            totalDeficit += max(0.0, demand - otherSupply)
        }
        return totalDeficit
    }

    /** What the producers feeding input 0 have left after their other consumers. */
    fun upstreamInflow(): Double {
        val graph = parent.graph
        var totalAvailable = 0.0
        for (edge in graph.connections) {
            if (edge.toNodeId != targetNode.id || edge.inputIndex != 0) continue
            val producer = graph.findNodeById(edge.fromNodeId) ?: continue
            val prodRate = CoreSolver.output(graph, producer, edge.outputIndex)
            var otherDemand = 0.0
            for (other in graph.connections) {
                if (other.fromNodeId != producer.id || other.outputIndex != edge.outputIndex || other.toNodeId == targetNode.id) continue
                graph.findNodeById(other.toNodeId)?.let { otherDemand += CoreSolver.demand(graph, it, other.inputIndex) }
            }
            totalAvailable += max(0.0, prodRate - otherDemand)
        }
        return totalAvailable
    }

    /** Saves the settings as one undo step: name, supply, rates, buffer, Balance target and the wires' limits, priorities and weights. */
    fun applyChanges() {
        val graph = parent.graph
        val before = CoreHistory.SetNodes.save(listOf(targetNode))
        val edgesBefore = ArrayList(graph.connections)
        targetNode.supplyMode = selectedMode
        targetNode.junctionSplitMode = splitMode
        val entered = nameEditBox.value.trim()
        if (entered.isEmpty()) {
            targetNode.naming = Naming.AUTO
            targetNode.setName(targetNode.junctionIngredient?.getDisplayName() ?: "Junction")
        } else if (entered != targetNode.name) {
            targetNode.setName(entered)
            targetNode.naming = Naming.CUSTOM
        }
        when (selectedMode) {
            Supply.FIXED_RATE -> targetNode.externalSupplyRate = parseRateInput()
            Supply.FIXED_DRAIN -> targetNode.externalDrainRate = parseRateInput()
            Supply.LINKED_JUNCTION -> {
                targetNode.asJunction().setLinkedSource(linkedSourcePageId, linkedSourceNodeId)
                syncBoundIngredientFromLinkedSource()
            }
            else -> {
                targetNode.asJunction().setLinkedSource("", "")
                targetNode.asJunction().setAllocatedInputRate(0.0)
            }
        }
        targetNode.setJunctionBuffer(buffering)
        targetNode.junctionBufferSize = max(0.0, num(bufferSizeEditBox))
        if (isAnchor == Toggle.ON && isRateMode(selectedMode)) { graph.setBaseNode(targetNode) }
        else if (targetNode.anchoring == Anchoring.ANCHOR) { graph.setBaseNode(null) }
        val targets = ArrayList<CoreModelTypes.Ports.CrossPageTarget>()
        for (row in rows) {
            val priority = clamp(num(row.priority).toInt(), 0, 99)
            val cap = max(0.0, num(row.limit))
            val e = row.edge
            if (e == null) { targets.add(CoreModelTypes.Ports.CrossPageTarget(row.pageId, priority, cap)) }
            else { graph.setConnectionProperties(e.fromNodeId, e.outputIndex, e.toNodeId, e.inputIndex, cap, priority, if (row.weight.value.isBlank()) e.weight else max(0.0, num(row.weight))) }
        }
        targetNode.asJunction().setExportTargets(targets)
        parent.recordCommand(CoreHistory.SetNodes.since(graph, before, edgesBefore, "Junction settings"))
        MinecraftForge.EVENT_BUS.post(CoreModelTypes.Events.Graph.JunctionConfigured(graph, targetNode, selectedMode))
        CoreSolverWorkspace.coordinate(CoreStorage.getInstance().pageManager.pages)
        parent.markSummaryDirty()
        parent.rebuildWidgets()
        close()
    }

    /** The typed rate per second: a rate with its own unit, or a plain number in the unit shown on screen. */
    fun parseRateInput(): Double {
        val parsed = ClientGui.RateParser.parseRate(rateEditBox.value, if (targetNode.junctionIngredient?.isFluid == true) Toggle.ON else Toggle.OFF, ClientGuiFormat.activeTimeUnit)
        return max(0.0, if (parsed.isPresent) parsed.asDouble else num(rateEditBox) / timeFactor())
    }

    fun focusedBox() = shown.firstOrNull { it.isFocused }

    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) close()
        else if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) applyChanges()
        else focusedBox()?.keyPressed(keyCode, scanCode, modifiers)
        return true
    }

    override fun charTyped(codePoint: Char, modifiers: Int) = focusedBox()?.charTyped(codePoint, modifiers) == true
}
