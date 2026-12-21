package com.gregsheet.client
import com.gregsheet.client.ClientDialog.*
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.core.*
import com.gregsheet.viewer.Viewer
import java.net.URI
import java.nio.file.*
import net.minecraft.Util
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.events.GuiEventListener
import net.minecraft.network.chat.Component
import net.minecraftforge.fml.loading.FMLPaths
import org.lwjgl.glfw.GLFW
/**
 * The Notes pop-up: every page in a list on the left, and beside it the open one, or its text with a live preview while it is edited. Our own pages are the
 * Markdown files in assets/gregsheet/gregsheet_notes; the player's are files in [Shelf.folder], which any text editor can change too.
 */
class ClientNotebook(parent: ClientGuiScreen) : Popup(parent, 900, 560) {
    /** One page. The file is null for ours. It is listed under its parent. */
    class Page(val key: String, val title: String, val parent: String, val position: Int, val text: String, val file: Path?)

    /** Reads and writes the pages. */
    object Shelf {
        const val OURS = "gregsheet_notes"
        /** The key of the page that lists the player's own, and the start of theirs. */
        const val MINE = "my-notes"
        val folder: Path by lazy { Files.createDirectories(FMLPaths.GAMEDIR.get().resolve("gregsheet").resolve("notes")) }
        val HEAD = Regex("\\A---\\n(.*?)\\n---\\n", RegexOption.DOT_MATCHES_ALL)

        fun read(): List<Page> {
            val ours = Minecraft.getInstance().resourceManager.listResources(OURS) { it.namespace == "gregsheet" && it.path.endsWith(".md") }.map { (at, file) ->
                page(at.path.removePrefix("$OURS/").removeSuffix(".md"), file.open().use { String(it.readAllBytes()) }, null)
            }
            val files = Files.walk(folder).use { all -> all.filter { it.toString().endsWith(".md") }.toList() }
            return (ours + files.map { page(keyOf(it), String(Files.readAllBytes(it)), it) }).sortedWith(compareBy({ it.position }, { lower(it.title) }))
        }

        fun keyOf(file: Path) = MINE + "/" + folder.relativize(file).toString().replace('\\', '/').removeSuffix(".md")

        /** The title is the first line when that is a # heading, else the file's name. */
        fun page(key: String, raw: String, file: Path?): Page {
            val text = raw.replace("\r\n", "\n")
            val head = HEAD.find(text)
            fun field(name: String) = Regex("(?m)^$name: *(.*)$").find(head?.groupValues?.get(1).orEmpty())?.groupValues?.get(1).orEmpty()
            val body = text.substring(head?.value?.length ?: 0).trim()
            val title = if (body.startsWith("# ")) body.substringBefore('\n').substring(2).trim() else null
            return Page(key, title ?: key.substringAfterLast('/'), if (file == null) field("parent") else MINE, field("position").toIntOrNull() ?: 0,
                if (title == null) body else body.substringAfter('\n', "").trim(), file)
        }

        /** Writes a note, in a new file named after the title when it has none. */
        fun write(file: Path?, title: String, text: String): Path {
            val base = lower(title).replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-').ifEmpty { "note" }
            val to = file ?: (1..999).asSequence().map { folder.resolve(if (it == 1) "$base.md" else "$base-$it.md") }.first { !Files.exists(it) }
            Files.writeString(to, "# $title\n\n${text.trim()}\n")
            return to
        }

        /** Changes when any file in the folder does, also from outside the game. */
        fun stamp() = Files.walk(folder).use { all -> all.toList() }.sumOf { it.hashCode() + Files.getLastModifiedTime(it).toMillis() }
    }

    companion object {
        const val LIST_W = 170
        const val ROW_H = 16
        /** The buttons over the text; what each types is in the lang key with .text after it. */
        val PIECES = listOf("notes.piece_heading", "notes.piece_bold", "notes.piece_list", "notes.piece_ticks", "notes.piece_table", "notes.piece_quote",
            "notes.piece_color")
        /** What a page with a filtered table has. */
        val FILTERED = Regex("(?m)^filter: .+\\n *\\|")
        /** The page read last, until the game closes. */
        var lastRead = "power"
    }

    var pages = listOf<Page>()
    var openKey = lastRead
    /** The pages read before this one, for the back button. */
    val before = ArrayDeque<String>()
    val folded = hashSetOf("manual")
    val listScroll = Scroll()
    val pageScroll = Scroll()
    val symbolScroll = Scroll()
    val searchBox = ClientGuiDock.newField(label("notes.search"), 60)
    val titleBox = ClientGuiDock.newField(label("notes.title_hint"), 60)
    /** Narrows down the page's filtered table; what is typed and picked is kept per page. */
    val filterBox = ClientGuiDock.newField(label("notes.filter"), 60)
    val filters = HashMap<String, ClientNoteText.Filter>()
    val filter get() = filters[page.key] ?: ClientNoteText.Filter()
    val symbolBox = ClientGuiDock.newField(label("notes.symbol_hint"), 60)
    var editing = Toggle.OFF
    /** Whether the symbols to pick from show in place of the preview. */
    var picking = Toggle.OFF
    var text: ClientGuiWidgets.BoardEditBox? = null
    var laidOut: ClientNoteText? = null
    var stamp = 0L
    var nextLook = 0L
    /** The symbols that match the words typed, worked out when those change. */
    var found = listOf<Pair<String, ClientNoteText.Word>>()
    var foundFor: String? = null
    val page: Page get() = pages.firstOrNull { it.key == openKey } ?: pages.first { it.parent.isEmpty() }

    /** Opens on that page, or the one read last. */
    fun open(key: String?) {
        visible = Toggle.ON
        load()
        if (key != null) { go(key) }
    }

    fun load() {
        pages = Shelf.read()
        stamp = Shelf.stamp()
    }

    fun go(key: String) {
        stopEditing()
        if (key == openKey) return
        before.addLast(openKey)
        turnTo(key)
    }

    fun back() {
        stopEditing()
        before.removeLastOrNull()?.let(::turnTo)
    }

    fun turnTo(key: String) {
        openKey = key
        lastRead = key
        filterBox.value = filter.typed
        folded.remove(page.parent)
        pageScroll.toTop()
    }

    /** A web address, a tick box, an item, a filter, or a page: beside this one, under it, or by its full name. */
    fun follow(link: String) {
        if (link.startsWith("http://") || link.startsWith("https://")) { return Util.getPlatform().openUri(URI.create(link)) }
        val here = page
        if (link.startsWith(ClientNoteText.TICK)) { return tick(here, link.removePrefix(ClientNoteText.TICK).toInt()) }
        if (link.startsWith(ClientNoteText.PICK)) {
            filters[here.key] = filter.pick(link)
            filterBox.value = filter.typed
            return
        }
        if (link.startsWith(ClientNoteText.ITEM_LINK)) {
            ClientNoteText.Symbols.stack(link.removePrefix(ClientNoteText.ITEM_LINK))?.let(Viewer.activeAdapter::displayRecipes)
            return
        }
        val name = link.removeSuffix(".md").removePrefix("/")
        listOf(here.key.substringBeforeLast('/', "") + "/" + name, here.key + "/" + name, name).map { it.removePrefix("/") }
            .firstOrNull { key -> pages.any { it.key == key } }?.let(::go)
    }

    /** Ticks a box in a note of the player's, or clears it. */
    fun tick(page: Page, line: Int) {
        val lines = page.text.split("\n").toMutableList()
        lines[line] = if ("[ ]" in lines[line]) lines[line].replaceFirst("[ ]", "[x]") else lines[line].replaceFirst(Regex("\\[[xX]]"), "[ ]")
        Shelf.write(page.file ?: return, page.title, lines.joinToString("\n"))
        load()
    }

    fun newNote() {
        stopEditing()
        val file = Shelf.write(null, tr("notes.untitled"), "")
        load()
        go(Shelf.keyOf(file))
        edit()
        titleBox.isFocused = true
        titleBox.moveCursorToEnd()
        titleBox.setHighlightPos(0)
    }

    fun edit() {
        titleBox.value = page.title
        titleBox.isFocused = false
        text = null
        picking = Toggle.OFF
        editing = Toggle.ON
    }

    /** Saves the note being edited and goes back to reading it. */
    fun stopEditing() {
        if (editing == Toggle.OFF) return
        editing = Toggle.OFF
        val now = page
        val title = titleBox.value.trim().ifEmpty { now.title }
        val written = text?.value ?: now.text
        if (title == now.title && written.trim() == now.text) return
        Shelf.write(now.file, title, written)
        load()
    }

    fun delete() {
        val gone = page
        parent.dialogManager.openConfirm(tr("notes.delete"), tr("notes.delete_ask", gone.title), tr("notes.delete")) {
            Files.deleteIfExists(gone.file!!)
            before.removeAll { it == gone.key }
            load()
            turnTo(Shelf.MINE)
        }
    }

    override fun close() {
        if (isVisible) { stopEditing() }
        super.close()
    }

    /** Types a piece of text at the cursor. */
    fun type(piece: String) {
        val box = text!!
        titleBox.isFocused = false
        symbolBox.isFocused = false
        box.isFocused = true
        for (c in piece) {
            if (c == '\n') { box.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0) }
            else { box.charTyped(c, 0) }
        }
    }

    // ---------------------------------------------------------------- drawing
    override fun renderModal(context: ModalContext) {
        fitSize(parent.width - 40, parent.height - 40)
        super.renderModal(context)
    }

    override fun draw(k: Kit, x: Int, y: Int) {
        if (editing == Toggle.OFF && System.currentTimeMillis() > nextLook) {
            nextLook = System.currentTimeMillis() + 1000
            if (Shelf.stamp() != stamp) load()
        }
        frame(k, x, y, tr("toolbar.notes"))
        drawList(k, x + 10, y + 28, LIST_W, h - 38)
        val px = x + LIST_W + 24
        val pw = w - LIST_W - 36
        if (editing == Toggle.ON) { drawEditor(k, px, y + 28, pw, h - 38) }
        else { drawPage(k, px, y + 28, pw, h - 38) }
    }

    /** The pages as a tree with their depth, or those that have the words typed over it. */
    fun rows(): List<Pair<Page, Int>> {
        val typed = lower(searchBox.value).trim()
        if (typed.isNotEmpty()) { return pages.filter { typed in lower(it.title) || typed in lower(it.text) }.map { it to 0 } }
        fun under(parent: String, depth: Int): List<Pair<Page, Int>> = pages.filter { it.parent == parent }.flatMap {
            listOf(it to depth) + (if (it.key in folded) listOf() else under(it.key, depth + 1))
        }
        return under("", 0)
    }

    fun drawList(k: Kit, x: Int, y: Int, w: Int, h: Int) {
        k.input(searchBox, x, y, w, 16)
        k.list(listScroll, rows(), x, y + 20, w, h - 44, ROW_H) { (p, depth), _, rx, ry, rw ->
            val open = p.key == page.key
            k.row(rx, ry, rw, ROW_H, toggle(open)) { go(p.key) }
            val textX = rx + 16 + depth * 10
            if (searchBox.value.isBlank() && pages.any { it.parent == p.key }) {
                val hov = k.hit(rx, ry, textX - rx, ROW_H) { if (!folded.remove(p.key)) folded.add(p.key) }
                k.text(if (p.key in folded) "▶" else "▼", textX - 11, ry + 4, if (hov) Theme.TEXT else Theme.FAINT)
            }
            ClientNoteText.title(k, p.title, textX, ry + 4, rx + rw - textX - 4, when { open -> Theme.SELECTED; depth == 0 -> Theme.TEXT; else -> Theme.MUTED })
        }
        k.button(tr("notes.new"), x, y + h - 18, w, 18, Kit.Style.PRIMARY, ::newNote)
    }

    fun drawPage(k: Kit, x: Int, y: Int, w: Int, h: Int) {
        val p = page
        k.button("←", x, y, 18, 16, if (before.isEmpty()) null else Runnable(::back))
        var right = x + w
        if (p.file != null) {
            val editW = font.width(tr("notes.edit")) + 14
            val deleteW = font.width(tr("notes.delete")) + 14
            right -= editW + deleteW + 4
            k.button(tr("notes.delete"), right, y, deleteW, 16, Kit.Style.DANGER, ::delete)
            k.button(tr("notes.edit"), x + w - editW, y, editW, 16, Kit.Style.PRIMARY, ::edit)
        }
        if (FILTERED in p.text) {
            right -= 160
            k.input(filterBox, right, y, 154, 16)
            if (filterBox.value != filter.typed) filters[p.key] = filter.copy(typed = filterBox.value)
        }
        k.g.at(x + 26, y + 2, 1.5f) { ClientNoteText.title(k, p.title, 0, 0, (right - x - 34) * 2 / 3, Theme.TEXT) }
        k.g.fill(x, y + 21, x + w, y + 22, Theme.LINE)
        // A page with pages under it ends in a list of them.
        val under = pages.filter { it.parent == p.key }.joinToString("") { "\n- [${it.title}](/${it.key})" }
        drawText(k, p.text + (if (under.isEmpty()) "" else "\n$under"), x, y + 24, w, h - 24, ::follow)
    }

    /** Lines get no longer than is easy to read. */
    fun drawText(k: Kit, s: String, x: Int, y: Int, w: Int, h: Int, follow: (String) -> Unit) {
        val wide = Math.min(w - 14, 640)
        val shown = laidOut?.takeIf { it.text == s && it.width == wide && it.filter == filter } ?: ClientNoteText(s, wide, filter).also { laidOut = it }
        k.area(pageScroll, x, y, w, h, 24) { top ->
            shown.draw(k, x + 2, top + 6, y, y + h, follow)
            top + shown.height + 14
        }
    }

    fun drawEditor(k: Kit, x: Int, y: Int, w: Int, h: Int) {
        val doneW = font.width(tr("notes.done")) + 20
        k.input(titleBox, x, y, w - doneW - 6, 18)
        k.button(tr("notes.done"), x + w - doneW, y, doneW, 18, Kit.Style.PRIMARY, ::stopEditing)
        var bx = x
        for (piece in PIECES) {
            val bw = font.width(tr(piece)) + 12
            k.button(tr(piece), bx, y + 24, bw, 15) { type(tr("$piece.text")) }
            bx += bw + 4
        }
        k.tab(tr("notes.symbol"), bx, y + 24, font.width(tr("notes.symbol")) + 12, 15, picking) { picking = picking.other() }
        val boxW = w / 2 - 5
        val boxH = h - 60
        val box = text?.takeIf { it.width == boxW && it.height == boxH } ?: ClientGuiWidgets.BoardEditBox(font, x, y + 45, boxW, boxH, label("notes.text_hint"),
            Component.empty()).also {
            it.value = text?.value ?: page.text
            it.isFocused = text?.isFocused ?: !titleBox.isFocused
            text = it
        }
        box.x = x
        box.y = y + 45
        box.render(k.g, k.mouseX, k.mouseY, 0f)
        val px = x + boxW + 10
        val pw = w - boxW - 10
        k.panel(px, y + 45, pw, boxH)
        if (picking == Toggle.ON) { drawSymbols(k, px + 6, y + 51, pw - 12, boxH - 12) }
        else { drawText(k, box.value, px + 6, y + 47, pw - 8, boxH - 4) {} }
        k.hint(tr("notes.hint"), x, y + h - 10, w)
    }

    /** Everything a :name: can show; a click types it. */
    fun drawSymbols(k: Kit, x: Int, y: Int, w: Int, h: Int) {
        k.input(symbolBox, x, y, w, 16)
        if (symbolBox.value != foundFor) {
            foundFor = symbolBox.value
            found = ClientNoteText.Symbols.find(symbolBox.value).mapNotNull { name -> ClientNoteText.symbol(name)?.let { name to it } }
            symbolScroll.toTop()
        }
        k.area(symbolScroll, x, y + 22, w, h - 36, 22) { top ->
            var cx = x
            var cy = top
            for ((name, word) in found) {
                val cw = Math.round(word.width * 1.5f) + 8
                if (cx + cw > x + w - 8) {
                    cx = x
                    cy += 22
                }
                if (cy > y - 22 && cy < y + h) {
                    if (k.hit(cx, cy, cw, 20) { type(":$name:") }) {
                        Theme.hoverBox(k.g, cx, cy, cw, 20)
                        k.tooltip = listOf(Component.literal(word.tip ?: name), Component.literal(":$name:"))
                    }
                    k.g.at(cx + 4, cy + 4, 1.5f) { word.draw(k.g) }
                }
                cx += cw + 2
            }
            cy + 24
        }
        k.hint(tr("notes.symbol_own"), x, y + h - 9, w)
    }

    // ---------------------------------------------------------------- mouse and keys
    /** The text box while it has the keyboard. */
    val writing: ClientGuiWidgets.BoardEditBox? get() = text?.takeIf { editing == Toggle.ON && it.isFocused }
    override val focusedWidget: GuiEventListener? get() = writing ?: super.focusedWidget

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        val box = text
        if (editing == Toggle.ON && box != null) {
            box.isFocused = box.isMouseOver(mouseX, mouseY)
            if (box.isFocused) {
                for (other in listOf(titleBox, symbolBox, searchBox)) other.isFocused = false
                box.mouseClicked(mouseX, mouseY, button)
                return true
            }
        }
        return super.mouseClicked(mouseX, mouseY, button)
    }

    override fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, dragX: Double, dragY: Double, screenWidth: Int, screenHeight: Int) =
        writing?.mouseDragged(mouseX, mouseY, button, dragX, dragY) ?: super.mouseDragged(mouseX, mouseY, button, dragX, dragY, screenWidth, screenHeight)

    override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int): Boolean {
        text?.mouseReleased(mouseX, mouseY, button)
        return super.mouseReleased(mouseX, mouseY, button)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, delta: Double) = text?.takeIf { editing == Toggle.ON && it.isMouseOver(mouseX, mouseY) }
        ?.mouseScrolled(mouseX, mouseY, delta) ?: super.mouseScrolled(mouseX, mouseY, delta)

    /** Esc and Ctrl+S stop editing, which saves; Esc then closes. N closes, as it opens. */
    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        val typing = writing != null || kit.focused() != null
        val done = keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_S && modifiers and GLFW.GLFW_MOD_CONTROL != 0
        when {
            editing == Toggle.ON && done -> stopEditing()
            writing != null -> writing!!.keyPressed(keyCode, scanCode, modifiers)
            editing == Toggle.ON && titleBox.isFocused && (keyCode == GLFW.GLFW_KEY_TAB || ClientDialogEdit.isEnter(keyCode)) -> {
                titleBox.isFocused = false
                text?.isFocused = true
            }
            !typing && keyCode == GLFW.GLFW_KEY_N -> close()
            !typing && keyCode == GLFW.GLFW_KEY_BACKSPACE -> back()
            else -> return super.keyPressed(keyCode, scanCode, modifiers)
        }
        return true
    }

    override fun charTyped(codePoint: Char, modifiers: Int) = writing?.charTyped(codePoint, modifiers) ?: super.charTyped(codePoint, modifiers)
}
