package com.gtceu.calcboard.client
import com.gtceu.calcboard.client.ClientDialog.Companion.line
import com.gtceu.calcboard.client.ClientDialog.Companion.tr
import com.gtceu.calcboard.client.ClientDialog.Kit
import com.gtceu.calcboard.client.ClientGui.Safety.playSound
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.compat.*
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreCatalogParts.Summary.BOMItemEntry
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.lower
import com.gtceu.calcboard.core.CoreUtil.text
import com.gtceu.calcboard.viewer.Viewer
import java.util.function.BiConsumer
import kotlin.math.min
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.sounds.SoundEvents
import org.lwjgl.glfw.GLFW
/** "All Pages": pages to tick, with Totals (what they make and use) and Parts (blocks to build their multiblocks). */
class ClientDialogAllPages(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 580, 320) {
    enum class Tab {
        TOTALS, PARTS;
        companion object {
            /** B is Totals; M and Shift+B are Parts. */
            fun forKey(keyCode: Int, shift: Toggle) = if (keyCode == GLFW.GLFW_KEY_M || shift == Toggle.ON) PARTS else TOTALS
        }
    }

    enum class Status { DEFICIT, SURPLUS, BALANCED }
    class TotalsRow(val stack: CoreModelRecipe.Stack, val net: Double, val made: Double, val used: Double, val status: Status)

    companion object {
        const val PAGE_ROW_H = 17
        const val ROW_H = 20
        val PART_FILTERS = listOf("all", "casings", "coils", "hatches", "controllers")
        /** The category behind each of those filters; null means all. */
        val PART_CATEGORIES = listOf(null, CoreCatalogParts.Category.CASING, CoreCatalogParts.Category.COIL, CoreCatalogParts.Category.HATCH_BUS, CoreCatalogParts.Category.CONTROLLER)
        /** Pages ticked by the user, kept while the game runs. Null until then: Totals counts every page, Parts the open one. */
        var chosen: Set<String>? = null
        fun pages() = CoreStorage.getInstance().pageManager.pages.filter { !it.isModuleSubPage }
        fun rateOf(rates: Map<CoreModelRecipe.Stack, Double>, stack: CoreModelRecipe.Stack) = rates.entries.firstOrNull { it.key == stack || it.key.matchesOrAlternative(stack) || stack.matchesOrAlternative(it.key) }?.value ?: 0.0

        fun listAsMarkdown(all: CoreCatalogParts.Summary, preparedIds: Set<ResourceLocation>): String {
            val remaining = all.filterPrepared(preparedIds)
            val done = all.getPreparedItems(preparedIds)
            val sb = StringBuilder("# Multiblock Parts List\n")
            sb.append(fmt("Multiblocks: %d | Block types: %d", all.totalMultiblockCount, all.totalUniqueItemTypes))
            if (done.isNotEmpty()) sb.append(fmt(" (Remaining: %d, Prepared: %d)", remaining.totalUniqueItemTypes, done.size))
            sb.append("\n\n")
            if (done.isNotEmpty()) sb.append("### Remaining\n")
            appendTable(sb, remaining.aggregatedItems)
            if (done.isNotEmpty()) {
                sb.append("\n### Prepared\n")
                appendTable(sb, done)
            }
            return sb.toString()
        }

        fun appendTable(sb: StringBuilder, items: List<BOMItemEntry>) {
            sb.append("| Block Name | Amount | Stacks | Used In |\n| :--- | :--- | :--- | :--- |\n")
            for (item in items) { sb.append(fmt("| %s | %d | %s | %s |\n", item.displayName, item.totalAmount, item.formatStackCount(), item.usedByMachines.joinToString(", "))) }
        }
    }

    var tab = Tab.TOTALS
    var included: Set<String> = setOf()
    var dirty = Toggle.ON
    var filter = 0
    val searchBox: EditBox = ClientGuiDock.newField(Component.translatable("gui.gtcalcboard.search.placeholder"), 256)
    val pageScroll = ClientDialog.Scroll()
    val rowScroll = ClientDialog.Scroll()
    lateinit var totals: CoreSolverSummary.GlobalSummary
    val contributions = ClientGuiWidgets.ContributionPopup()
    lateinit var parts: CoreCatalogParts.Summary
    val prepared = HashSet<ResourceLocation>()
    var dualLowerTierEnergyHatches = Toggle.OFF
    var hatchTierMode = CoreCatalogParts.HatchTierMode.MATCH_MACHINE
    init { searchBox.setResponder { rowScroll.toTop() } }

    fun open(t: Tab) {
        if (t == Tab.PARTS && !CoreUtil.ModCompat.isBoMSupported()) return
        chosen?.let { c -> if (pages().none { c.contains(it.id) }) chosen = null }
        visible = Toggle.ON
        pageScroll.toTop()
        contributions.close()
        searchBox.value = ""
        searchBox.isFocused = false
        showTab(t)
    }

    fun showTab(t: Tab) {
        tab = t
        filter = 0
        rowScroll.toTop()
        dirty = Toggle.ON
        if (t == Tab.TOTALS) ClientTutorial.onGlobalBalanceOpened()
        else ClientTutorial.onBOMOpened()
    }

    fun markDirty() { dirty = Toggle.ON }

    fun includedPages(): Set<String> {
        chosen?.let { return it }
        if (tab == Tab.TOTALS) return pages().mapTo(HashSet()) { it.id }
        var page = CoreStorage.getInstance().pageManager.activePage
        while (page.isModuleSubPage) page = CoreStorage.PageRegistry.resolvePage(page.parentPageId)!!
        return setOf(page.id)
    }

    fun choose(pageIds: Collection<String>) {
        chosen = HashSet(pageIds)
        dirty = Toggle.ON
    }

    fun update() {
        dirty = Toggle.OFF
        included = includedPages()
        val shown = pages().filter { included.contains(it.id) }
        if (tab == Tab.TOTALS) { totals = CoreSolverSummary.Global.compute(shown) }
        else { parts = CoreCatalogParts.Summary.merge(shown.filter { it.graph.nodes.isNotEmpty() }.map { CoreCatalogParts.calculateBOM(it.graph, dualLowerTierEnergyHatches, hatchTierMode) }) }
    }

    // ---------------------------------------------------------------- drawing
    override fun renderModal(context: ClientDialog.ModalContext) {
        fitSize(580, 320)
        if (dirty == Toggle.ON) update()
        val covered = contributions.visible == Toggle.ON
        super.renderModal(if (covered) ClientDialog.ModalContext(context.graphics, context.screenWidth, context.screenHeight, -1000, -1000, context.partialTicks) else context)
        if (covered) contributions.render(context.graphics, context.screenWidth, context.screenHeight, context.mouseX, context.mouseY)
    }

    override fun draw(k: Kit, x: Int, y: Int) {
        frame(k, x, y, tr("all_pages.title"))
        k.tab(tr("all_pages.tab_totals"), x + 8, y + 24, 60, 16, if (tab == Tab.TOTALS) Toggle.ON else Toggle.OFF) { showTab(Tab.TOTALS) }
        if (CoreUtil.ModCompat.isBoMSupported()) k.tab(tr("all_pages.tab_parts"), x + 72, y + 24, 60, 16, if (tab == Tab.PARTS) Toggle.ON else Toggle.OFF) { showTab(Tab.PARTS) }
        val top = y + 44
        val bodyH = h - 60
        val sideW = min(130, w / 4)
        drawPages(k, x + 8, top, sideW, bodyH)
        val mainX = x + sideW + 14
        val mainW = w - sideW - 22
        if (tab == Tab.TOTALS) drawTotals(k, mainX, top, mainW, bodyH)
        else drawParts(k, mainX, top, mainW, bodyH)
        hint(k, tr(if (tab == Tab.TOTALS) "all_pages.hint_totals" else "all_pages.hint_parts"))
    }

    /** The pages to include, with All and None under them. */
    fun drawPages(k: Kit, x: Int, y: Int, w: Int, h: Int) {
        val pages = pages()
        k.text(k.fit(tr("all_pages.pages", pages.count { included.contains(it.id) }, pages.size), w), x + 2, y + 2, Theme.MUTED)
        k.list(pageScroll, pages, x, y + 14, w, h - 32, PAGE_ROW_H) { page, _, rx, ry, rw ->
            if (k.checkbox(k.fit(page.name, rw - 26), rx, ry, rw, PAGE_ROW_H, if (included.contains(page.id)) Toggle.ON else Toggle.OFF) { choose(HashSet(included).apply { if (!remove(page.id)) add(page.id) }) }) k.tooltip = mutableListOf<Component>(Component.literal(page.name))
        }
        val half = (w - 4) / 2
        k.button(tr("global_balance.select_all"), x, y + h - 14, half, 14) { choose(pages.map { it.id }) }
        k.button(tr("global_balance.deselect_all"), x + w - half, y + h - 14, half, 14) { choose(setOf()) }
    }

    /** Filter buttons from the left and the search box in the space that is left. */
    fun drawFilters(k: Kit, x: Int, y: Int, w: Int, labels: List<String>) {
        var fx = x
        labels.forEachIndexed { i, label ->
            val fw = k.font.width(label) + 8
            k.tab(label, fx, y, fw, 14, if (filter == i) Toggle.ON else Toggle.OFF) {
                filter = i
                rowScroll.toTop()
            }
            fx += fw + 2
        }
        val searchW = min(130, x + w - fx - 4)
        if (searchW > 30) k.input(searchBox, x + w - searchW, y, searchW, 14)
    }

    fun searchMatches(name: String) = lower(name).contains(lower(searchBox.value.trim()))

    // ---------------------------------------------------------------- Totals
    fun drawTotals(k: Kit, x: Int, y: Int, w: Int, h: Int) {
        val gen = totals.totalGeneratedEUt
        val drain = totals.totalConsumedEUt
        val net = gen - drain
        val even = Math.abs(net) < 0.001
        val power = tr(if (even) "global_balance.power_balanced" else if (net > 0) "global_balance.power_surplus" else "global_balance.power_deficit") + (if (even) "" else ": " + (if (net > 0) "+" else "") + CoreUtil.Numbers.formatEUt(net))
        val end = k.text(power, x + 2, y + 2, if (even) Theme.INPUT else if (net > 0) Theme.POWER else Theme.PROBLEM)
        k.text("+" + CoreUtil.Numbers.formatCompactNumber(gen) + " -" + CoreUtil.Numbers.formatCompactNumber(drain), end + 8, y + 2, Theme.FAINT)
        if (k.hover(x + 2, y, end - x, 12)) {
            val tier = totals.highestVoltageTier
            k.tooltip = mutableListOf<Component>(line(tr("global_balance.power_made"), fmt("%,.2f EU/t", gen), Theme.POWER), line(tr("global_balance.power_used"), fmt("%,.2f EU/t", drain), Theme.PROBLEM), line(tr("global_balance.power_net"), fmt("%,.2f EU/t (%,.2fA %s)", net, Math.abs(net) / tier.voltage, tier.name), Theme.TEXT))
        }
        val machinesX = k.textRight(tr("summary.machines") + ": " + fmt("%,d", totals.totalMachineCount), x + w - 2, y + 2, Theme.MUTED)
        if (k.hover(machinesX, y, x + w - machinesX, 12) && totals.machineBreakdown.isNotEmpty()) { k.tooltip = mutableListOf<Component>(line(tr("total_machines_breakdown"), Theme.TEXT)).apply { totals.machineBreakdown.forEach { (name, count) -> add(line(name, count.toString(), Theme.TEXT)) } } }
        val deficits = totals.rawInputs.size
        val surplus = totals.netOutputs.size
        val balanced = totals.fullyBalanced.size
        drawFilters(k, x, y + 14, w, listOf("${tr("addon_cat.all")} (${deficits + surplus + balanced})", "${tr("global_balance.tab_deficits")} ($deficits)", "${tr("global_balance.tab_surplus")} ($surplus)", "${tr("global_balance.tab_balanced")} ($balanced)"))
        val rows = totalsRows()
        k.list(rowScroll, rows, x, y + 32, w, h - 32, ROW_H) { row, _, rx, ry, rw -> drawTotalsRow(k, row, rx, ry, rw) }
        if (rows.isEmpty()) k.text(tr("none"), x + 8, y + 40, Theme.FAINT)
    }

    fun totalsRows(): List<TotalsRow> {
        val rows = ArrayList<TotalsRow>()
        totals.rawInputs.forEach { (stack, rate) -> rows.add(TotalsRow(stack, -rate, rateOf(totals.totalProduction, stack), rateOf(totals.totalConsumption, stack), Status.DEFICIT)) }
        totals.netOutputs.forEach { (stack, rate) -> rows.add(TotalsRow(stack, rate, rateOf(totals.totalProduction, stack), rateOf(totals.totalConsumption, stack), Status.SURPLUS)) }
        totals.fullyBalanced.forEach { (stack, rate) -> rows.add(TotalsRow(stack, 0.0, rate, rate, Status.BALANCED)) }
        rows.removeIf { (filter != 0 && filter != it.status.ordinal + 1) || !searchMatches(it.stack.displayName) }
        return rows
    }

    /** Name, then what is made and used, then the net rate in red, green or blue. */
    fun drawTotalsRow(k: Kit, row: TotalsRow, x: Int, y: Int, w: Int) {
        val stack = row.stack
        val hov = k.row(x, y, w, ROW_H, Toggle.OFF) { contributions.open(stack, totals.getContributionsFor(stack), row.net) }
        ClientRender.Ingredients.render(k.g, stack, x + 4, y + 2)
        val color = when (row.status) {
            Status.DEFICIT -> Theme.PROBLEM
            Status.SURPLUS -> Theme.POWER
            Status.BALANCED -> Theme.INPUT
        }
        val netX = k.textRight((if (row.net > 0) "+" else "") + ClientGuiFormat.formatRate(row.net, stack), x + w - 6, y + 6, color)
        val flowX = k.textRight("(" + ClientGuiFormat.formatFlow(row.made, row.used, stack) + ")", min(netX - 8, x + w - 80), y + 6, Theme.FAINT)
        k.text(k.fit(stack.displayName, flowX - x - 32), x + 24, y + 6, Theme.TEXT)
        if (!hov) return
        k.tooltip = mutableListOf<Component>(Component.literal(stack.displayName), line(tr("global_balance.net_rate"), (if (row.net > 0) "+" else "") + ClientGuiFormat.formatExactRate(row.net, stack), color)).also { addRecirculation(it, stack) }
    }

    /** How much of the item goes round inside loops, if any. */
    fun addRecirculation(tooltip: MutableList<Component>, stack: CoreModelRecipe.Stack) {
        var internal = 0.0
        var total = 0.0
        for (page in totals.selectedPages) {
            val c = CoreSolver.circulation(page.graph, stack)
            internal += c[0]
            total += c[1]
        }
        if (internal <= EPS) return
        tooltip.add(line(tr("tooltip.internal_recirculation"), ClientGuiFormat.formatExactRate(internal, stack), Theme.INPUT))
        tooltip.add(line(tr("tooltip.total_recirculation_throughput"), ClientGuiFormat.formatExactRate(total, stack), Theme.POWER))
    }

    // ---------------------------------------------------------------- Parts
    fun drawParts(k: Kit, x: Int, y: Int, w: Int, h: Int) {
        drawPartsButtons(k, x + w, y - 20)
        val dual = tr(if (dualLowerTierEnergyHatches == Toggle.ON) "bom.dual_hatch_2x" else "bom.dual_hatch_1x")
        val dualW = k.font.width(dual) + 8
        val dualX = x + w - dualW
        k.tab(dual, dualX, y - 1, dualW, 14, dualLowerTierEnergyHatches) {
            dualLowerTierEnergyHatches = dualLowerTierEnergyHatches.other()
            dirty = Toggle.ON
        }
        val mode = "bom.hatch_tier." + lower(hatchTierMode.name)
        val modeW = k.font.width(tr(mode)) + 8
        val modeX = dualX - modeW - 2
        k.rightHit(modeX, y - 1, modeW, 14) { switchHatchTierMode(hatchTierMode.previous()) }
        if (k.tab(tr(mode), modeX, y - 1, modeW, 14, if (hatchTierMode != CoreCatalogParts.HatchTierMode.MATCH_MACHINE) Toggle.ON else Toggle.OFF) { switchHatchTierMode(hatchTierMode.next()) }) { k.tooltip = mutableListOf<Component>(line(tr("bom.hatch_tier.title"), tr(mode), Theme.SELECTED), line(tr("bom.hatch_tier.desc." + lower(hatchTierMode.name)), Theme.MUTED), line(tr("bom.hatch_tier.cycle_hint"), Theme.FAINT)) }
        val total = parts.totalUniqueItemTypes
        val done = parts.getPreparedItems(prepared).size
        k.text(k.fit(tr("bom.total_multiblocks", parts.totalMultiblockCount) + ", " + (if (done > 0) tr("bom.unique_blocks_remaining", total - done, total) else tr("bom.total_unique_blocks", total)), modeX - x - 8), x + 2, y + 2, Theme.MUTED)
        drawFilters(k, x, y + 16, w, PART_FILTERS.map { tr("bom.filter.$it") })
        val amountRight = x + w * 52 / 100
        val stacksX = amountRight + 10
        val usedX = stacksX + 72
        val headerY = y + 34
        k.text(tr("bom.col.item"), x + 38, headerY, Theme.FAINT)
        k.textRight(tr("bom.col.required"), amountRight, headerY, Theme.FAINT)
        k.text(tr("bom.col.stacks"), stacksX, headerY, Theme.FAINT)
        k.text(tr("bom.col.used_in"), usedX, headerY, Theme.FAINT)
        val rows = parts.aggregatedItems.filter { (filter == 0 || it.category == PART_CATEGORIES[filter]) && (searchMatches(it.displayName) || searchMatches(it.itemId.toString())) }
        k.list(rowScroll, rows, x, y + 44, w, h - 44, ROW_H) { entry, _, rx, ry, rw -> drawPartsRow(k, entry, rx, ry, rw, amountRight, stacksX, usedX) }
        if (rows.isEmpty()) k.text(tr("none"), x + 8, y + 52, Theme.FAINT)
    }

    fun switchHatchTierMode(mode: CoreCatalogParts.HatchTierMode) {
        hatchTierMode = mode
        dirty = Toggle.ON
    }

    /** Copy List, Register in EMI/JEI and Export to AE2, from the right. */
    fun drawPartsButtons(k: Kit, right: Int, y: Int) {
        val viewer = Viewer.getActiveAdapter()
        var bx = right
        if (viewer.isBoMGoalRegistrationSupported) {
            val label = tr(if ("emi" == viewer.viewerId) "bom.register_emi" else "bom.register_jei")
            bx -= k.font.width(label) + 12
            k.button(label, bx, y, k.font.width(label) + 12, 16, Kit.Style.PRIMARY, this::registerGoal)
            bx -= 4
        }
        val copy = tr("bom.copy_clipboard")
        bx -= k.font.width(copy) + 12
        k.button(copy, bx, y, k.font.width(copy) + 12, 16, this::copyList)
        if (CoreUtil.ModCompat.isAe2Loaded() && CompatAe2Gui.PatternTerm.isPatternEncodingScreen(parent.previousScreen)) {
            val label = tr("bom.export_ae2")
            bx -= k.font.width(label) + 16
            if (k.button(label, bx, y, k.font.width(label) + 12, 16, this::exportToAe2)) k.tooltip = mutableListOf<Component>(Component.translatable("gui.gtcalcboard.bom.export_ae2.desc"))
        }
    }

    /** Clicking a row ticks the block off as prepared. */
    fun drawPartsRow(k: Kit, entry: BOMItemEntry, x: Int, y: Int, w: Int, amountRight: Int, stacksX: Int, usedX: Int) {
        val done = prepared.contains(entry.itemId)
        val hov = k.row(x, y, w, ROW_H, Toggle.OFF) { if (!prepared.remove(entry.itemId)) prepared.add(entry.itemId) }
        k.checkbox("", x - 2, y, 16, ROW_H, if (done) Toggle.ON else Toggle.OFF, null)
        val item = entry.resolveItemStack()
        if (!item.isEmpty) k.g.renderItem(item, x + 17, y + 2)
        val amount = fmt("%,d", entry.totalAmount)
        val amountX = k.textRight(amount, amountRight, y + 6, if (done) Theme.FAINT else Theme.TEXT)
        val nameEnd = k.text(k.fit(entry.displayName, amountX - x - 45), x + 37, y + 6, if (done) Theme.FAINT else Theme.TEXT)
        if (done) k.g.fill(x + 37, y + 9, nameEnd, y + 10, Theme.FAINT)
        if (entry.stackCount > 0) { k.text(entry.stackCount.toString() + "×64" + (if (entry.remainder > 0) " + " + entry.remainder else ""), stacksX, y + 6, if (done) Theme.FAINT else Theme.MUTED) }
        k.text(k.fit(entry.usedByMachines.joinToString(", "), x + w - usedX - 4), usedX, y + 6, if (done) Theme.FAINT else Theme.MUTED)
        if (!hov) return
        val tip = mutableListOf<Component>(Component.literal(entry.displayName), line(tr("bom.col.required"), amount, Theme.SELECTED))
        if (entry.stackCount > 0) tip.add(line(tr("bom.col.stacks"), entry.stackCount.toString() + "×64 + " + entry.remainder, Theme.TEXT))
        val category = PART_CATEGORIES.indexOf(entry.category)
        if (category > 0) tip.add(line(tr("bom.category"), tr("bom.filter." + PART_FILTERS[category]), Theme.TEXT))
        tip.add(line(tr("bom.col.used_in") + ":", Theme.MUTED))
        for (machine in entry.usedByMachines) tip.add(line("  $machine", Theme.TEXT))
        if (done) tip.add(line(tr("bom.status_prepared"), Theme.POWER))
        k.tooltip = tip
    }

    fun copyList() {
        Minecraft.getInstance().keyboardHandler.clipboard = listAsMarkdown(parts, prepared)
        ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.bom_copied"))
    }

    fun registerGoal() {
        val remaining = parts.filterPrepared(prepared)
        if (remaining.totalUniqueItemTypes > 0) Viewer.getActiveAdapter().registerBoMGoal(remaining)
        else ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.bom_all_prepared"))
    }

    fun exportToAe2() {
        if (!CompatAe2Gui.Transfer.transferBoMToPatternTerminal(parent.previousScreen, parts, prepared)) {
            ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.bom.export_ae2_empty"))
            return
        }
        Minecraft.getInstance().player?.displayClientMessage(Component.translatable("gui.gtcalcboard.bom.export_ae2_success"), true)
        close()
        parent.onClose()
    }

    // ---------------------------------------------------------------- input
    override fun closesOnOutsideClick() = true
    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int) = if (contributions.visible == Toggle.ON) contributions.mouseClicked(mouseX, mouseY, button, parent.width, parent.height) else super.mouseClicked(mouseX, mouseY, button)

    override fun mouseScrolled(mouseX: Double, mouseY: Double, delta: Double): Boolean {
        if (contributions.visible == Toggle.OFF) return super.mouseScrolled(mouseX, mouseY, delta)
        contributions.kit.scroll(mouseX, mouseY, delta)
        return true
    }

    override fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, dragX: Double, dragY: Double, screenWidth: Int, screenHeight: Int) = contributions.kit.drag(mouseY) || super.mouseDragged(mouseX, mouseY, button, dragX, dragY, screenWidth, screenHeight)
    override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int) = contributions.kit.release() || super.mouseReleased(mouseX, mouseY, button)

    /** The key of the open tab closes the pop-up; the other tab's key switches to it. */
    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (contributions.visible == Toggle.ON) return contributions.keyPressed(keyCode, scanCode, modifiers)
        if (!((keyCode == GLFW.GLFW_KEY_B || keyCode == GLFW.GLFW_KEY_M) && (modifiers and GLFW.GLFW_MOD_CONTROL) == 0) || kit.focused() != null) return super.keyPressed(keyCode, scanCode, modifiers)
        val t = Tab.forKey(keyCode, if ((modifiers and GLFW.GLFW_MOD_SHIFT) != 0) Toggle.ON else Toggle.OFF)
        if (t == tab) close()
        else if (t == Tab.TOTALS || CoreUtil.ModCompat.isBoMSupported()) showTab(t)
        return true
    }
}

object ClientDialogPages {
    fun contains(text: String?, query: String) = text != null && lower(text).contains(query)

    /** A list pop-up that filters as you type; arrows move, Enter or a click picks. Lang keys share the prefix. */
    abstract class PickList<T>(parent: ClientGuiScreen, val keyPrefix: String, val fullW: Int) : ClientDialog.Popup(parent, fullW, 220) {
        companion object { const val ROW_H = 20 }
        val scroll = ClientDialog.Scroll()
        var selectedIndex = 0
        val results = ArrayList<T>()
        val searchBox: EditBox = ClientGuiDock.newField(Component.translatable(keyPrefix + "hint"), 64).apply { setResponder { updateSearchResults() } }
        /** Fills `results` for the lowercase query. */
        abstract fun fillResults(query: String)
        abstract fun drawRow(k: Kit, item: T, x: Int, y: Int, w: Int)
        abstract fun onPick(item: T)

        fun open() {
            fitSize(fullW, 220)
            visible = Toggle.ON
            scroll.toTop()
            searchBox.value = ""
        }

        fun updateSearchResults() {
            results.clear()
            fillResults(lower(searchBox.value.trim()))
            selectedIndex = 0
        }

        fun pick(item: T) {
            onPick(item)
            close()
        }

        /** The name and a fainter note on the same line, up to the given right edge. */
        fun drawName(k: Kit, name: String, nameColor: Int, note: String, x: Int, y: Int, right: Int) {
            val end = k.text(k.fit(name, right - x), x, y, nameColor)
            if (right - end > 24) k.text(k.fit(note, right - end - 8), end + 8, y, Theme.FAINT)
        }

        override fun draw(k: Kit, x: Int, y: Int) {
            frame(k, x, y, text(keyPrefix + "title"))
            searchBox.isFocused = true
            k.input(searchBox, x + 10, y + 26, w - 20, 16)
            val listY = y + 46
            val listH = h - 64
            k.list(scroll, results, x + 10, listY, w - 20, listH, ROW_H) { item, i, rx, ry, rw ->
                k.row(rx, ry, rw, ROW_H, if (i == selectedIndex) Toggle.ON else Toggle.OFF) { pick(item) }
                drawRow(k, item, rx, ry, rw)
            }
            if (results.isEmpty()) k.textCenter(text(keyPrefix + "no_results"), x + w / 2, listY + listH / 2 - 4, Theme.MUTED)
            hint(k, text(keyPrefix + "keys"))
        }

        override fun closesOnOutsideClick() = true
        override fun enter() { if (results.isNotEmpty()) pick(results[selectedIndex]) }

        override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
            if (keyCode != GLFW.GLFW_KEY_UP && keyCode != GLFW.GLFW_KEY_DOWN) return super.keyPressed(keyCode, scanCode, modifiers)
            if (results.isNotEmpty()) {
                selectedIndex = Math.floorMod(selectedIndex + (if (keyCode == GLFW.GLFW_KEY_UP) -1 else 1), results.size)
                scroll.show(selectedIndex)
            }
            return true
        }
    }

    /** Picks a source junction on another page; filters by page, folder, junction or resource name. */
    class SourceSearch(parent: ClientGuiScreen) : PickList<SourceSearch.SourceCandidate>(parent, "gui.gtcalcboard.cross_page_search.", 400) {
        class SourceCandidate(val page: CoreStoragePages.Page, val junctionNode: CoreModelNode, val resource: CoreModelRecipe.Stack?, val surplus: Double, val matchesTargetResource: Toggle)
        var target: CoreModelRecipe.Stack? = null
        var selectedPageId: String? = null
        var selectedNodeId: String? = null
        var onSelect: BiConsumer<String, String>? = null
        val allCandidates = ArrayList<SourceCandidate>()

        fun open(consumerNode: CoreModelNode?, initialPageId: String?, initialNodeId: String?, onSelect: BiConsumer<String, String>?) {
            target = consumerNode?.junctionIngredient
            selectedPageId = initialPageId
            selectedNodeId = initialNodeId
            this.onSelect = onSelect
            allCandidates.clear()
            val active = CoreStorage.getInstance().pageManager.activePage
            for (page in CoreStorage.getInstance().pageManager.pages) {
                if (page === active) continue
                for (node in page.graph.nodes) {
                    if (!node.isJunction) continue
                    val stack = node.junctionIngredient
                    allCandidates.add(SourceCandidate(page, node, stack, CoreSolverWorkspace.calculateSourceJunctionMetrics(page, node).availableSurplus, if (target?.matches(stack) == true) Toggle.ON else Toggle.OFF))
                }
            }
            open()
        }

        override fun fillResults(query: String) {
            for (c in allCandidates) {
                if (target != null && query.isEmpty() && c.matchesTargetResource == Toggle.OFF) continue
                if (query.isEmpty() || contains(c.page.name, query) || contains(c.page.folderPath, query) || contains(c.junctionNode.name, query) || c.resource?.let { contains(it.displayName, query) } == true) { results.add(c) }
            }
            // Candidates carrying the wanted resource come first; the sort keeps the order otherwise.
            results.sortBy { it.matchesTargetResource == Toggle.OFF }
        }

        override fun drawRow(k: Kit, item: SourceCandidate, x: Int, y: Int, w: Int) {
            val resource = item.resource
            if (resource != null) ClientRender.Ingredients.render(k.g, resource, x + 5, y + 2)
            val hasSurplus = item.surplus > EPS
            val rateX = k.textRight((if (hasSurplus) "+" else "") + ClientGuiFormat.formatRate(if (hasSurplus) item.surplus else 0.0, resource), x + w - 6, y + 6, if (hasSurplus) Theme.POWER else Theme.FAINT)
            val current = item.page.id == selectedPageId && item.junctionNode.id == selectedNodeId
            drawName(k, resource?.displayName ?: text("gui.gtcalcboard.cross_page_search.any_resource"), if (current) Theme.POWER else Theme.TEXT, item.page.name + " > " + (item.junctionNode.name ?: item.junctionNode.id), x + 26, y + 6, rateX - 8)
        }

        override fun onPick(item: SourceCandidate) { onSelect?.accept(item.page.id, item.junctionNode.id) }
    }

    /** Jumps to a page by typing part of its name or folder. */
    class QuickSwitcher(parent: ClientGuiScreen) : PickList<CoreStoragePages.Page>(parent, "gui.gtcalcboard.quick_switcher.", 340) {
        override fun fillResults(query: String) { CoreStorage.getInstance().pageManager.pages.filterTo(results) { contains(it.name, query) || contains(it.folderPath, query) } }

        override fun drawRow(k: Kit, item: CoreStoragePages.Page, x: Int, y: Int, w: Int) {
            val icon = item.effectiveRepresentativeIcon
            if (!icon.isEmpty) k.g.renderItem(icon, x + 5, y + 2)
            val ae2 = CompatAe2.Patterns.isPageBound(item.id) && !item.name.startsWith("[AE2]")
            drawName(k, (if (ae2) "[AE2] " else "") + item.name, if (item === CoreStorage.getInstance().pageManager.activePage) Theme.POWER else Theme.TEXT, item.folderPath, x + 26, y + 6, x + w - 6)
        }

        override fun onPick(item: CoreStoragePages.Page) {
            parent.openPage(item.id)
            ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.switched_to_page", item.name))
        }
    }

    /** Moves pages to the Archive, or deletes them for good, and shows the page that is open after it. */
    fun delete(screen: ClientGuiScreen, pageIds: List<String>, forGood: Toggle) {
        val pages = CoreStorage.getInstance().pageManager
        if (forGood == Toggle.ON) pageIds.forEach { pages.removePage(it) }
        else pages.archive(pageIds)
        // These also update the view remembered for when the board reopens.
        val active = pages.activePage
        screen.setPanX(active.panX)
        screen.setPanY(active.panY)
        screen.setZoom(active.zoom)
        screen.pageBrowserDrawer.onPagesDeleted(pageIds)
        screen.rebuildWidgets()
        playSound(SoundEvents.ITEM_BREAK, 1.0F)
    }

    /** Page settings: target voltage tier, energy hatch auto-provisioning, and applying the tier to existing machines. */
    class Settings(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 320, 230) {
        companion object {
            const val CHIP_COLS = 4
            const val CHIP_GAP = 6
            const val CHIP_H = 16
        }

        lateinit var targetPage: CoreStoragePages.Page

        fun open(page: CoreStoragePages.Page) {
            targetPage = page
            visible = Toggle.ON
        }

        fun changed() {
            CoreStorage.getInstance().saveForCurrentContext()
            ClientTutorial.onPageSettingsConfigured()
        }

        override fun draw(k: Kit, x: Int, y: Int) {
            frame(k, x, y, text("gui.gtcalcboard.page_settings.title"))
            val innerX = x + 16
            val innerW = w - 32
            k.box(innerX, y + 28, innerW, 26, Theme.CARD, Theme.CARD_LINE)
            k.text(k.fit(targetPage.name, innerW - 12), innerX + 6, y + 32, Theme.TEXT)
            k.text(k.fit(targetPage.folderPath.ifEmpty { "/" }, innerW - 12), innerX + 6, y + 43, Theme.FAINT)
            // Chip 0 is Auto; chip i is voltage tier i - 1.
            k.text(text("gui.gtcalcboard.page_settings.target_voltage"), innerX, y + 57, Theme.MUTED)
            val chipW = (innerW - CHIP_GAP * (CHIP_COLS - 1)) / CHIP_COLS
            for (i in 0 until 16) {
                val tier = if (i == 0) null else CoreModelTypes.Voltage.getByIndex(i - 1)
                val cx = innerX + (i % CHIP_COLS) * (chipW + CHIP_GAP)
                val cy = y + 68 + (i / CHIP_COLS) * (CHIP_H + 4)
                val hov = k.hit(cx, cy, chipW, CHIP_H) {
                    targetPage.defaultVoltageTier = tier
                    parent.rebuildWidgets()
                    changed()
                }
                ClientDialogDetails.Sections.tierChip(k.g, k.font, tier, cx, cy, chipW, CHIP_H, if (targetPage.defaultVoltageTier == tier) Toggle.ON else Toggle.OFF, if (hov) Toggle.ON else Toggle.OFF, Toggle.OFF)
                if (hov) { k.tooltip = mutableListOf<Component>(if (tier == null) Component.translatable("gui.gtcalcboard.page_settings.target_voltage_auto") else ClientDialog.line(tier.name, fmt("%,d EU/t", tier.voltage), Theme.TEXT)) }
            }
            if (k.checkbox(text("gui.gtcalcboard.page_settings.autohatch_toggle"), innerX, y + 158, innerW, 16, targetPage.autoEquipEnergyHatches) {
                targetPage.autoEquipEnergyHatches = targetPage.autoEquipEnergyHatches.other()
                changed()
            }) { k.tooltip = mutableListOf<Component>(Component.translatable("gui.gtcalcboard.page_settings.autohatch_tooltip")) }
            val applicable = ClientGuiActions.countBatchApplicableNodes(parent.graph, targetPage.defaultVoltageTier)
            k.button(text("gui.gtcalcboard.page_settings.apply_to_existing", applicable), innerX, y + 188, innerW, 22, Kit.Style.PRIMARY, if (targetPage.defaultVoltageTier == null || applicable == 0) null else Runnable {
                parent.actionHandler.batchApplyPageTargetVoltage()
                ClientTutorial.onPageSettingsConfigured()
            })
            if (k.hover(innerX, y + 188, innerW, 22)) k.tooltip = mutableListOf<Component>(Component.translatable("gui.gtcalcboard.page_settings.apply_to_existing_tooltip"))
        }

        override fun closesOnOutsideClick() = true
    }

    /** Shows and removes the link between a page and an AE2 autocrafting pattern. */
    class PatternBinding(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 280, 130) {
        companion object { const val BTN_W = 80 }
        lateinit var targetPage: CoreStoragePages.Page

        fun open(page: CoreStoragePages.Page) {
            targetPage = page
            w = min(280, parent.width - 24)
            visible = Toggle.ON
        }

        override fun draw(k: Kit, x: Int, y: Int) {
            frame(k, x, y, text("gui.gtcalcboard.ae2.pattern.bind_title"))
            k.text(k.fit(text("gui.gtcalcboard.ae2.pattern.page", targetPage.name), w - 24), x + 12, y + 28, Theme.TEXT)
            val entry: CompatAe2.Binding? = CompatAe2.Patterns.getBindingForPage(targetPage.id).orElse(null)
            val btnY = y + h - 30
            if (entry != null) {
                k.text(text("gui.gtcalcboard.ae2.pattern.bound_to", entry.patternId.displayName), x + 12, y + 46, Theme.POWER)
                k.text(k.fit(entry.patternId.key, w - 54), x + 12, y + 62, Theme.FAINT)
                if (!entry.patternId.outputIcon.isEmpty) { k.g.renderItem(entry.patternId.outputIcon, x + w - 32, y + 42) }
                k.button(text("gui.gtcalcboard.ae2.pattern.unbind"), x + 12, btnY, BTN_W, 20, Kit.Style.DANGER) {
                    CompatAe2.Patterns.unbindPage(targetPage.id)
                    close()
                }
            } else {
                k.text(text("gui.gtcalcboard.ae2.pattern.no_page"), x + 12, y + 46, Theme.TEXT)
                k.text(text("gui.gtcalcboard.ae2.pattern.how_to_1"), x + 12, y + 62, Theme.MUTED)
                k.text(text("gui.gtcalcboard.ae2.pattern.how_to_2"), x + 12, y + 74, Theme.MUTED)
            }
            // With a binding, Unbind sits left and Close right; without one, Close is centred.
            k.button(text("gui.gtcalcboard.dialog.btn_close"), if (entry != null) x + w - BTN_W - 12 else x + (w - BTN_W) / 2, btnY, BTN_W, 20, this::close)
        }
    }
}
