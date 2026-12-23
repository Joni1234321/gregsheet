package com.gregsheet.client
import com.gregsheet.client.ClientDialog.Kit
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.core.*
import com.gregsheet.viewer.Viewer
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
/**
 * Ready-made modules: production lines written down as recipe ids in gregsheet_notes/templates.txt, by tier, each with what it makes and a note. One whose
 * recipes are not all in the pack is not shown, so no pack gets a broken line. Those that make a fuel [Template.from] one thing are what Power Options compares.
 */
class Templates(val source: ClientSearch.Source) {
    class Template(val name: String, val tier: Voltage, val makes: ResourceLocation, val recipes: List<ResourceLocation>, val buys: Set<ResourceLocation>,
        val from: ResourceLocation?, val note: String) {
        val icon = ClientNoteText.Symbols.itemOf(makes) ?: ClientNoteText.Symbols.fluidOf(makes)
        val search = lower("$name ${tier.name} ${icon?.displayName}")
    }

    val byId = source.recipes.toList().filter { it.recipeId != null }.associateBy { it.recipeId!! }
    val all = read()
    val works = all.filter { t -> t.icon != null && missing(t).isEmpty() }
    /** One machine is no module: it is there for Power Options. */
    val shown = works.filter { it.recipes.size > 1 }
    fun missing(t: Template) = t.recipes.filter { byId[it]?.isSupported != ON }

    /**
     * The line wired, at its tier or a lower one, and sized for 1 a second (1 B for a fluid) of what it makes; null when a recipe can't be made into a card.
     * A machine is never under its recipe's own tier.
     */
    fun build(t: Template, tier: Voltage = t.tier): Page? {
        val graph = CoreModelGraph()
        for (recipe in t.recipes) graph.addNode(source.build(byId[recipe]!!) ?: return null)
        graph.nodes.flatMap { it.inputs }.forEach { it.selectAlternative(t.from) }
        ClientGuiActions.applyTier(graph, tier)
        ClientGuiActions.Toolbar.autoConnect(graph, ArrayList(), null, null)
        // A Microminer comes back from every mission: each machine keeps its own, instead of all of them being wired in a ring.
        fun keeps(node: CoreModelNode, stack: Stack) = node.inputs.any { it.id == stack.id && it.amount == stack.amount }
        graph.removeConnectionIf { wire ->
            val (from, to) = listOf(wire.fromNodeId, wire.toNodeId).map { graph.findNodeById(it)!! }
            val out = from.outputs[wire.outputIndex]
            keeps(from, out) && to.outputs.any { it.id == out.id && keeps(to, it) }
        }
        val page = Page(null, t.name, graph)
        page.pageType = CoreStorage.PageType.MODULE
        page.note = t.note
        page.mainOutput = t.makes
        page.perSecond = ON
        if (!CoreSolverBalance.sizeLine(graph, t.makes, if (t.icon!!.isFluid) 1000.0 else 1.0, t.buys)) return null
        CoreLayout.arrange(graph, CoreLayout::savedSize, 16)
        // Clear of the toolbar when the module is opened, with room for the wires that go round over the cards.
        page.panX -= graph.nodes.minOf { it.posX }
        page.panY += 60 - graph.nodes.minOf { it.posY }
        return page
    }

    companion object {
        var last: Templates? = null
        var lastFrom = -1L

        /** The templates for the recipes as they are now, kept until those change; null while they are still being read. */
        fun current(): Templates? {
            if (ClientSearch.Cache.GLOBAL_CACHED == OFF) return null
            if (last == null || lastFrom != ClientSearch.Cache.GLOBAL_VERSION) {
                last = Templates(ClientSearch.Source())
                lastFrom = ClientSearch.Cache.GLOBAL_VERSION
            }
            return last
        }

        /** How much of a line for 1 a second goes on the board: as much as one of its busiest machine makes. */
        fun start(line: CoreModelGraph) = 1 / line.nodes.filter { !it.isJunction }.maxOf { it.machineCount }

        /**
         * "# HV" starts a tier, "## Name" a line. "makes:", "recipes:", "buys:" (what it makes too little of for itself, like an acid that only partly comes
         * back) and "power:" (what a fuel for Power Options is made from) are its facts, where gtceu: can be left out, and the rest is its note.
         */
        fun read(): List<Template> {
            val text = Minecraft.getInstance().resourceManager.getResource(id("gregsheet:${ClientNotebook.Shelf.OURS}/templates.txt")!!).get().open().use { String(it.readAllBytes()) }
            fun full(name: String) = id(if (':' in name) name else "gtceu:$name")!!
            return text.replace("\r", "").split(Regex("(?m)^# ")).drop(1).flatMap { part ->
                val tier = Voltage.entries.first { lower(it.name) == lower(part.substringBefore('\n').trim()) }
                part.split(Regex("(?m)^## ")).drop(1).map { line ->
                    val lines = line.trim().split("\n")
                    fun fact(name: String) = lines.firstOrNull { it.startsWith("$name:") }?.substringAfter(": ").orEmpty().split(" ").filter { it.isNotEmpty() }.map(::full)
                    Template(lines[0].trim(), tier, fact("makes")[0], fact("recipes"), fact("buys").toSet(), fact("power").firstOrNull(),
                        lines.drop(1).filter { line -> listOf("makes:", "recipes:", "buys:", "power:").none { line.startsWith(it) } }.joinToString("\n"))
                }
            }
        }
    }
}

/** Module Templates: a list of ready-made lines by tier, and beside it what the picked one takes, gives and needs, its note, and the button that adds it. */
class ClientDialogTemplates(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 0, 0) {
    val searchBox = ClientGuiDock.newField(label("templates.search"), 40)
    val listScroll = ClientDialog.Scroll()
    val pageScroll = ClientDialog.Scroll()
    /** Null until the recipes are read. */
    var templates: Templates? = null
    var from = -1L
    var picked: Templates.Template? = null
    /** The picked one, built to show its numbers; it goes on the board as it is. */
    var built: Page? = null
    var summary = CoreSolverSummary.Balance.EMPTY
    /** What all numbers are multiplied by: the line is built for 1 a second. */
    var share = 1.0
    var note: ClientNoteText? = null

    fun open() {
        fitSize(620, 360)
        visible = ON
        searchBox.isFocused = true
        ClientSearch.Cache.ensureGlobalRecipesCachedAsync(null)
        load()
    }

    fun load() {
        if (ClientSearch.Cache.GLOBAL_CACHED == OFF || from == ClientSearch.Cache.GLOBAL_VERSION) return
        from = ClientSearch.Cache.GLOBAL_VERSION
        templates = Templates.current()
        pick(templates!!.shown.firstOrNull { it.name == picked?.name } ?: templates!!.shown.firstOrNull())
    }

    fun pick(t: Templates.Template?) {
        picked = t
        built = t?.let { templates!!.build(it) }
        summary = built?.let { CoreSolverSummary.computeSummary(it.graph) } ?: CoreSolverSummary.Balance.EMPTY
        share = built?.let { Templates.start(it.graph) } ?: 1.0
        note = null
        pageScroll.toTop()
    }

    fun shown() = lower(searchBox.value.trim()).let { typed -> templates?.shown.orEmpty().filter { typed in it.search } }

    override fun draw(k: Kit, x: Int, y: Int) {
        load()
        frame(k, x, y, tr("templates.title"))
        val leftW = minOf(210, w * 2 / 5)
        k.input(searchBox, x + 8, y + 26, leftW, 16)
        k.list(listScroll, shown(), x + 8, y + 46, leftW, h - 64, ROW_H) { t, _, rx, ry, rw ->
            k.row(rx, ry, rw, ROW_H, toggle(t === picked)) { pick(t) }
            ClientRender.Ingredients.render(k.g, t.icon!!, rx + 4, ry + 2)
            ClientGui.TierLabel.draw(k.g, t.tier, rx + rw - ClientGui.TierLabel.WIDTH - 5, ry + 5)
            k.text(k.fit(t.name, rw - ClientGui.TierLabel.WIDTH - 36), rx + 25, ry + 6, if (t === picked) Theme.SELECTED else Theme.TEXT)
        }
        val px = x + leftW + 18
        val pw = w - leftW - 28
        val t = picked
        if (t == null) { k.textCenter(tr(if (templates == null) "swap_ore.loading" else "templates.none"), px + pw / 2, y + h / 2, Theme.MUTED) }
        else {
            k.g.at(px, y + 27, 1.5f) { k.text(k.fit(t.name, pw * 2 / 3), 0, 0, Theme.TEXT) }
            k.button(tr("modules.add_here"), px + pw - 120, y + h - 34, 120, 18, Kit.Style.PRIMARY, ::enter)
            k.area(pageScroll, px, y + 46, pw, h - 86, 12) { top -> drawLine(k, px, top, pw - 8) }
        }
        hint(k, tr("templates.hint"))
    }

    /** What the picked line takes and gives side by side, its machines, and its note. */
    fun drawLine(k: Kit, x: Int, top: Int, w: Int): Int {
        fun column(title: String, stacks: Map<Stack, Double>, color: Int, at: Int): Int {
            k.text(title, at, top + 2, Theme.MUTED)
            var y = top + 14
            for ((stack, rate) in stacks.entries.sortedByDescending { it.key.id == picked!!.makes }) {
                val text = ClientGuiFormat.formatRate(rate * share, stack)
                ClientRender.Ingredients.render(k.g, stack, at, y)
                k.text(k.fit(stack.displayName, w / 2 - 34 - font.width(text)), at + 20, y + 4, Theme.TEXT)
                k.textRight(text, at + w / 2 - 8, y + 4, color)
                y += 18
            }
            return y
        }
        var y = maxOf(column(tr("templates.takes"), summary.rawInputs, Theme.INPUT, x), column(tr("templates.gives"), summary.netOutputs, Theme.OUTPUT, x + w / 2)) + 6
        k.text(tr("templates.machines"), x, y, Theme.MUTED)
        k.textRight(fmt("%,.0f EU/t", summary.totalEUt * share), x + w - 8, y, Theme.MUTED)
        y += 12
        for (node in built?.graph?.nodes.orEmpty().filter { !it.isJunction }) {
            k.g.renderItem(ClientRenderCard.getOrCreateMachineIcon(node.machineIcon), x, y)
            val count = k.textRight("×" + ClientGuiFormat.formatExactNumber(round4(node.machineCount * share)), x + w - 8, y + 4, Theme.TEXT)
            k.text(k.fit(node.machineDisplayName + " · " + node.outputs.firstOrNull()?.displayName.orEmpty(), count - x - 26), x + 20, y + 4, Theme.MUTED)
            y += 18
        }
        y += 6
        val text = note?.takeIf { it.width == w } ?: ClientNoteText(picked!!.note, w).also { note = it }
        text.draw(k, x, y, pageScroll.y, pageScroll.y + pageScroll.h) { ClientDialogModuleNote.follow(parent, it) }
        return y + text.height + 6
    }

    override fun enter() {
        val page = built ?: return
        close()
        parent.actionHandler.placeTemplate(page, share)
        built = null
        from = -1
    }

    override fun closesOnOutsideClick() = true
    companion object { const val ROW_H = 20 }
}

/** A module's note, opened from the button on its card: Markdown like in Notes, shown until Edit is pressed. An empty one opens to be written. */
class ClientDialogModuleNote(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 0, 0) {
    var page: Page? = null
    /** The text while it is edited, else null. */
    var box: ClientGuiWidgets.BoardEditBox? = null
    var shown: ClientNoteText? = null
    val scroll = ClientDialog.Scroll()
    override val textArea get() = box

    fun open(page: Page) {
        fitSize(380, 240)
        visible = ON
        this.page = page
        box = null
        shown = null
        scroll.toTop()
        if (page.note.isBlank()) edit()
    }

    fun edit() {
        box = ClientGuiWidgets.BoardEditBox(font, x() + 10, y() + 26, w - 20, h - 62, label("module_note.empty"), Component.empty()).also {
            it.setCharacterLimit(5000)
            it.value = page!!.note
            it.isFocused = true
        }
    }

    /** Keeps what was typed. */
    fun done() {
        val typed = box?.value ?: return
        box = null
        shown = null
        if (typed == page!!.note) return
        page!!.note = typed.trim()
        parent.markSummaryDirty()
    }

    override fun close() {
        done()
        super.close()
    }

    override fun tick() { box?.tick() }
    override fun draw(k: Kit, x: Int, y: Int) {
        val page = page!!
        frame(k, x, y, k.fit(page.name, w - 40))
        val box = box
        if (box != null) {
            box.render(k.g, k.mouseX, k.mouseY, 0f)
            k.button(tr("module_note.done"), x + w - 90, y + h - 28, 80, 18, Kit.Style.PRIMARY, ::done)
        } else {
            val text = shown ?: ClientNoteText(page.note, w - 28).also { shown = it }
            k.area(scroll, x + 8, y + 24, w - 16, h - 58, 12) { top ->
                text.draw(k, x + 12, top + 4, y + 24, y + h - 34) { follow(parent, it) }
                top + text.height + 8
            }
            k.button(tr("notes.edit"), x + w - 90, y + h - 28, 80, 18, ::edit)
        }
    }

    override fun closesOnOutsideClick() = true
    companion object {
        /** An item in a note opens its recipes, any other link its page in Notes. */
        fun follow(parent: ClientGuiScreen, link: String) {
            if (link.startsWith(ClientNoteText.ITEM_LINK)) { ClientNoteText.Symbols.stack(link.removePrefix(ClientNoteText.ITEM_LINK))?.let(Viewer.activeAdapter::displayRecipes) }
            else {
                parent.dialogManager.openNotes()
                parent.dialogManager.notesDialog!!.follow(link)
            }
        }
    }
}
