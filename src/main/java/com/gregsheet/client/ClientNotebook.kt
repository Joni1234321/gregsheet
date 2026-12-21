package com.gregsheet.client
import com.gregsheet.client.ClientDialog.*
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.core.*
import com.gregsheet.viewer.Viewer
import java.io.IOException
import java.net.URI
import java.nio.file.*
import java.util.Locale
import net.minecraft.Util
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraftforge.fml.loading.FMLPaths
import org.lwjgl.glfw.GLFW
/**
 * The Notes pop-up: the pages in their folders in a list on the left, and beside it the open one, or its text with a live preview while it is edited. Our
 * own pages are the Markdown files in assets/gregsheet/gregsheet_notes, where one with only a title is a folder; the player's are files in [Shelf.folder],
 * which any text editor can change too, and their folders are the folders in it.
 */
class ClientNotebook(parent: ClientGuiScreen) : Popup(parent, 900, 560) {
    /** A folder only holds pages: it folds and has nothing to read. */
    enum class PageKind { PAGE, FOLDER }

    /** One page or folder, listed under its parent. The file (a folder's folder) is null for ours. */
    class Page(val key: String, val title: String, val parent: String, val position: Int, val text: String, val file: Path?, val kind: PageKind = PageKind.PAGE)

    /** Reads and writes the pages. */
    object Shelf {
        const val OURS = "gregsheet_notes"
        /** The key of the folder for the player's notes that are in no other, and the start of their keys. */
        const val MINE = "my-notes"
        val folder: Path by lazy { Files.createDirectories(FMLPaths.GAMEDIR.get().resolve("gregsheet").resolve("notes")) }
        val HEAD = Regex("\\A---\\n(.*?)\\n---\\n", RegexOption.DOT_MATCHES_ALL)

        fun read(): List<Page> {
            val ours = Minecraft.getInstance().resourceManager.listResources(OURS) { it.namespace == "gregsheet" && it.path.endsWith(".md") }.map { (at, file) ->
                page(at.path.removePrefix("$OURS/").removeSuffix(".md"), file.open().use { String(it.readAllBytes()) }, null)
            }
            val all = Files.walk(folder).use { all -> all.filter { path -> folder.relativize(path).none { it.toString().startsWith(".") } }.toList() }
            val folders = all.filter { it != folder && Files.isDirectory(it) }.map {
                Page(folderKey(it), it.fileName.toString(), if (it.parent == folder) "" else folderKey(it.parent), FOLDER_AT, "", it, PageKind.FOLDER)
            }
            val notes = all.filter { it.toString().endsWith(".md") && !Files.isDirectory(it) }.map { page(keyOf(it), String(Files.readAllBytes(it)), it) }
            return (ours + folders + notes).sortedWith(compareBy({ it.position }, { lower(it.title) }))
        }

        fun keyOf(file: Path) = MINE + "/" + folder.relativize(file).toString().replace('\\', '/').removeSuffix(".md")
        /** Ends in a slash, so it is never the key of a note with the same name. */
        fun folderKey(dir: Path) = if (dir == folder) MINE else keyOf(dir) + "/"
        /** The first of name, name-2, name-3... that is not taken. */
        fun free(dir: Path, name: String, end: String = ""): Path =
            generateSequence(1) { it + 1 }.map { dir.resolve(if (it == 1) "$name$end" else "$name-$it$end") }.first { !Files.exists(it) }

        /** The typed name without what a folder can't be called, or null when nothing is left. */
        fun folderName(typed: String) = typed.replace(Regex("[\\\\/:*?\"<>|\\s\\p{Cntrl}]+"), " ").trim(' ', '.').ifEmpty { null }

        fun move(file: Path, dir: Path): Path {
            val end = if (Files.isDirectory(file)) "" else "." + file.fileName.toString().substringAfterLast('.')
            return Files.move(file, free(dir, file.fileName.toString().removeSuffix(end), end))
        }

        /** The title is the first line when that is a # heading, else the file's name. */
        fun page(key: String, raw: String, file: Path?): Page {
            val text = raw.replace("\r\n", "\n")
            val head = HEAD.find(text)
            fun field(name: String) = Regex("(?m)^$name: *(.*)$").find(head?.groupValues?.get(1).orEmpty())?.groupValues?.get(1).orEmpty()
            val body = text.substring(head?.value?.length ?: 0).trim()
            val title = if (body.startsWith("# ")) body.substringBefore('\n').substring(2).trim() else null
            val rest = if (title == null) body else body.substringAfter('\n', "").trim()
            return Page(key, title ?: key.substringAfterLast('/'), if (file == null) field("parent") else folderKey(file.parent),
                field("position").toIntOrNull() ?: 0, rest, file, if (file == null && rest.isEmpty()) PageKind.FOLDER else PageKind.PAGE)
        }

        /** Writes a note, in a new file in that folder named after the title when it has none. */
        fun write(file: Path?, title: String, text: String, dir: Path = folder): Path {
            val base = lower(title).replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-').ifEmpty { "note" }
            val to = file ?: free(dir, base, ".md")
            Files.writeString(to, "# $title\n\n${text.trim()}\n")
            return to
        }

        /** Changes when any file in the folder does, also from outside the game. */
        fun stamp() = Files.walk(folder).use { all -> all.toList() }.sumOf { it.hashCode() + Files.getLastModifiedTime(it).toMillis() }
    }

    companion object {
        const val LIST_W = 170
        const val ROW_H = 16
        /** Where the player's folders stand among ours: after My Notes, before the manual. */
        const val FOLDER_AT = 17
        /** The buttons over the text; what each types is in the lang key with .text after it. */
        val PIECES = listOf("notes.piece_heading", "notes.piece_bold", "notes.piece_list", "notes.piece_ticks", "notes.piece_table", "notes.piece_quote",
            "notes.piece_color")
        /** The page read last, until the game closes. */
        var lastRead = "power"
    }

    /** What is picked in the filtered tables, per page, until the game closes. */
    object Kept {
        val filters = HashMap<String, ClientNoteText.Filter>()
    }

    var pages = listOf<Page>()
    var openKey = lastRead
    /** The pages read before this one, for the back button. */
    val before = ArrayDeque<String>()
    val folded = hashSetOf("manual")
    val listScroll = Scroll()
    val pageScroll = Scroll()
    val symbolScroll = Scroll()
    val sectionScroll = Scroll()
    /** The section clicked last, lit until the page is scrolled away from where the click put it. */
    var jumped: ClientNoteText.Section? = null
    var jumpedTo = 0
    val searchBox = ClientGuiDock.newField(label("notes.search"), 60)
    val titleBox = ClientGuiDock.newField(label("notes.title_hint"), 60)
    /** Narrows down the page's filtered table; what is typed and picked is kept per page. */
    val filterBox = ClientGuiDock.newField(label("notes.filter"), 60)
    val filter get() = Kept.filters[page.key] ?: ClientNoteText.Filter()
    /** The folder being named, and the box its new name is typed in. */
    var renaming: Page? = null
    val renameBox = ClientGuiDock.newField(label("notes.folder_hint"), 60)
    /** The player's note under a held mouse button; it is dragged once the mouse goes past DRAG_SLOP, and dropped in [dropOn]. */
    var pressed: Page? = null
    var pressX = 0.0
    var pressY = 0.0
    var dragX = 0.0
    var dragY = 0.0
    var dragging = Toggle.OFF
    var dropOn: Page? = null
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
    val page: Page get() = pages.firstOrNull { it.key == openKey } ?: pages.first { it.key == "power" }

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

    /** Opens a page; for a folder, unfolds it and opens its first one. */
    fun go(key: String) {
        stopEditing()
        if (pages.any { it.key == key && it.kind == PageKind.FOLDER }) {
            folded.remove(key)
            return pages.firstOrNull { it.parent == key }?.let { go(it.key) } ?: Unit
        }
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
        generateSequence(page) { p -> pages.firstOrNull { it.key == p.parent } }.drop(1).forEach { folded.remove(it.key) }
        pageScroll.toTop()
    }

    /** A web address, a tool, a tick box, an item, a filter, or a page: beside this one, under it, by its full name, or by its own name in any folder. */
    fun follow(link: String) {
        if (link.startsWith("http://") || link.startsWith("https://")) { return Util.getPlatform().openUri(URI.create(link)) }
        if (link.startsWith(ClientNoteText.OPEN)) {
            val parts = link.removePrefix(ClientNoteText.OPEN).split(':')
            return when (parts[0]) {
                "veins" -> parent.dialogManager.openFluidVeins()
                "ores" -> parent.dialogManager.openOreRoutes(parts.getOrNull(1))
                else -> parent.dialogManager.openPowerOptions(ClientNoteText.Symbols.tier(parts.getOrElse(1) { "" }), parts.getOrElse(2) { "" }.replace('_', ' '))
            }
        }
        val here = page
        if (link.startsWith(ClientNoteText.TICK)) { return tick(here, link.removePrefix(ClientNoteText.TICK).toInt()) }
        if (link.startsWith(ClientNoteText.PICK)) {
            Kept.filters[here.key] = filter.pick(link)
            filterBox.value = filter.typed
            return
        }
        if (link.startsWith(ClientNoteText.ITEM_LINK)) {
            ClientNoteText.Symbols.stack(link.removePrefix(ClientNoteText.ITEM_LINK))?.let(Viewer.activeAdapter::displayRecipes)
            return
        }
        val name = link.removeSuffix(".md").removePrefix("/")
        listOf(here.key.substringBeforeLast('/', "") + "/" + name, here.key + "/" + name, name).map { it.removePrefix("/") }
            .firstOrNull { key -> pages.any { it.key == key } }.let { it ?: pages.firstOrNull { p -> p.key.endsWith("/$name") }?.key }?.let(::go)
    }

    /** Ticks a box in a note of the player's, or clears it. */
    fun tick(page: Page, line: Int) {
        val lines = page.text.split("\n").toMutableList()
        lines[line] = if ("[ ]" in lines[line]) lines[line].replaceFirst("[ ]", "[x]") else lines[line].replaceFirst(Regex("\\[[xX]]"), "[ ]")
        Shelf.write(page.file ?: return, page.title, lines.joinToString("\n"))
        load()
    }

    /** The folder with that key when it is one of the player's. */
    fun ownFolder(key: String) = pages.firstOrNull { it.key == key && it.kind == PageKind.FOLDER && (it.file != null || key == Shelf.MINE) }

    /** In the folder of the open note, else in My Notes. */
    fun newNote(folder: Page? = ownFolder(page.parent)) {
        stopEditing()
        val file = Shelf.write(null, tr("notes.untitled"), "", folder?.file ?: Shelf.folder)
        load()
        go(Shelf.keyOf(file))
        edit()
        titleBox.isFocused = true
        titleBox.moveCursorToEnd()
        titleBox.setHighlightPos(0)
    }

    fun newFolder() {
        searchBox.value = ""
        val key = Shelf.folderKey(Files.createDirectory(Shelf.free(Shelf.folder, tr("notes.untitled_folder"))))
        load()
        rename(pages.first { it.key == key })
        listScroll.total = rows().size * ROW_H
        listScroll.show(rows().indexOfFirst { it.first.key == key })
    }

    fun rename(folder: Page) {
        renaming = folder
        renameBox.value = folder.title
        renameBox.isFocused = true
        renameBox.moveCursorToEnd()
        renameBox.setHighlightPos(0)
    }

    /** Gives the folder the name typed. */
    fun finishRename() {
        val folder = renaming ?: return
        renaming = null
        renameBox.isFocused = false
        val name = Shelf.folderName(renameBox.value) ?: return
        if (name != folder.title) moveFiles { rekey(folder.key, Shelf.folderKey(Files.move(folder.file!!, Shelf.free(folder.file.parent, name)))) }
    }

    /** Puts a note in another folder. */
    fun moveNote(note: Page, folder: Page) { moveFiles { rekey(note.key, Shelf.keyOf(Shelf.move(note.file!!, folder.file ?: Shelf.folder))) } }

    /** What is in the folder goes to My Notes. */
    fun deleteFolder(folder: Page) {
        fun delete() = moveFiles {
            for (file in Files.list(folder.file!!).use { it.toList() }) {
                val key = if (Files.isDirectory(file)) Shelf.folderKey(file) else Shelf.keyOf(file)
                val to = Shelf.move(file, Shelf.folder)
                rekey(key, if (Files.isDirectory(to)) Shelf.folderKey(to) else Shelf.keyOf(to))
            }
            Files.delete(folder.file)
        }
        if (pages.none { it.parent == folder.key }) return delete()
        parent.dialogManager.openConfirm(tr("notes.delete_folder"), tr("notes.delete_folder_ask", folder.title), tr("notes.delete_folder"), ::delete)
    }

    /** Another program can hold a file, and Windows refuses some names. */
    fun moveFiles(work: () -> Unit) {
        stopEditing()
        try { work() } catch (e: IOException) { ClientGuiWidgets.Notice.problem(label("notes.move_failed", or(e.message, ""))) }
        load()
    }

    /** A note, or everything in a folder, has a new key: what is open, folded and gone back to follows. */
    fun rekey(from: String, to: String) {
        fun now(key: String) = if (key == from || from.endsWith("/") && key.startsWith(from)) to + key.removePrefix(from) else key
        openKey = now(openKey)
        lastRead = now(lastRead)
        before.replaceAll(::now)
        val foldedNow = folded.map(::now)
        folded.clear()
        folded.addAll(foldedNow)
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

    fun delete(gone: Page = page) {
        parent.dialogManager.openConfirm(tr("notes.delete"), tr("notes.delete_ask", gone.title), tr("notes.delete")) {
            Files.deleteIfExists(gone.file!!)
            before.removeAll { it == gone.key }
            load()
            if (openKey == gone.key) {
                editing = Toggle.OFF
                turnTo(pages.firstOrNull { it.parent == gone.parent && it.kind == PageKind.PAGE }?.key ?: "power")
            }
        }
    }

    override fun close() {
        letGo()
        if (isVisible) {
            finishRename()
            stopEditing()
        }
        super.close()
    }

    /** Types a piece of text at the cursor. */
    fun type(piece: String) {
        val box = text!!
        titleBox.isFocused = false
        symbolBox.isFocused = false
        box.isFocused = true
        for (c in piece) {
            if (c == '\n') { box.keyPressed(Key(GLFW.GLFW_KEY_ENTER)) }
            else { box.charTyped(c) }
        }
    }

    // ---------------------------------------------------------------- drawing
    override fun renderModal(context: ModalContext) {
        fitSize(parent.width - 40, parent.height - 40)
        super.renderModal(context)
    }

    override fun draw(k: Kit, x: Int, y: Int) {
        if (!renameBox.isFocused) finishRename()
        if (editing == Toggle.OFF && renaming == null && System.currentTimeMillis() > nextLook) {
            nextLook = System.currentTimeMillis() + 1000
            if (Shelf.stamp() != stamp) load()
        }
        frame(k, x, y, tr("toolbar.notes"))
        val px = x + LIST_W + 24
        val pw = w - LIST_W - 36
        if (editing == Toggle.ON) { drawEditor(k, px, y + 28, pw, h - 38) }
        else { drawPage(k, px, y + 28, pw, h - 38) }
        // After the page, which knows its sections once it is laid out.
        val sectionsH = (h - 38) * 2 / 5
        drawList(k, x + 10, y + 28, LIST_W, h - 46 - sectionsH)
        drawSections(k, x + 10, y + h - 10 - sectionsH, LIST_W, sectionsH)
        if (dragging == Toggle.ON) {
            k.g.layer(300f) {
                k.box(dragX.toInt() + 8, dragY.toInt() - 4, 120, ROW_H, Theme.CARD, Theme.SELECTED)
                ClientNoteText.title(k, pressed!!.title, dragX.toInt() + 13, dragY.toInt(), 110, Theme.TEXT)
            }
        }
    }

    /** The pages and folders as a tree with their depth, or the pages that have the words typed over it. */
    fun rows(): List<Pair<Page, Int>> {
        val typed = lower(searchBox.value).trim()
        if (typed.isNotEmpty()) { return pages.filter { it.kind == PageKind.PAGE && (typed in lower(it.title) || typed in lower(it.text)) }.map { it to 0 } }
        fun under(parent: String, depth: Int): List<Pair<Page, Int>> = pages.filter { it.parent == parent }.flatMap {
            listOf(it to depth) + (if (it.key in folded) listOf() else under(it.key, depth + 1))
        }
        return under("", 0)
    }

    fun drawList(k: Kit, x: Int, y: Int, w: Int, h: Int) {
        k.input(searchBox, x, y, w, 16)
        k.list(listScroll, rows(), x, y + 20, w, h - 44, ROW_H) { (p, depth), _, rx, ry, rw ->
            if (p.kind == PageKind.FOLDER) return@list drawFolder(k, p, rx, ry, rw, depth)
            val open = p.key == page.key
            k.row(rx, ry, rw, ROW_H, toggle(open)) {
                pressed = p.takeIf { it.file != null }
                go(p.key)
            }
            if (p.file != null) k.rightHit(rx, ry, rw, ROW_H) { openNoteMenu(p) }
            val textX = rx + 16 + depth * 10
            if (searchBox.value.isBlank() && pages.any { it.parent == p.key }) {
                val hov = k.hit(rx, ry, textX - rx, ROW_H) { if (!folded.remove(p.key)) folded.add(p.key) }
                k.text(if (p.key in folded) "▶" else "▼", textX - 11, ry + 4, if (hov) Theme.TEXT else Theme.FAINT)
            }
            ClientNoteText.title(k, p.title, textX, ry + 4, rx + rw - textX - 4, when { open -> Theme.SELECTED; depth == 0 -> Theme.TEXT; else -> Theme.MUTED })
        }
        k.button(tr("notes.new"), x, y + h - 18, w / 2 - 2, 18, Kit.Style.PRIMARY) { newNote() }
        k.button(tr("notes.new_folder"), x + w / 2 + 2, y + h - 18, w / 2 - 2, 18, ::newFolder)
    }

    /** The headings of the open page, or of the preview: a click scrolls to one, and the one being read is lit. */
    fun drawSections(k: Kit, x: Int, y: Int, w: Int, h: Int) {
        val sections = laidOut?.sections.orEmpty()
        k.text(tr("notes.sections"), x + 2, y + 2, Theme.MUTED)
        val open = jumped?.takeIf { it in sections && pageScroll.offset == jumpedTo }
            ?: sections.lastOrNull { it.y <= pageScroll.offset + 12 } ?: sections.firstOrNull()
        k.list(sectionScroll, sections, x, y + 14, w, h - 14, ROW_H) { s, _, rx, ry, rw ->
            k.row(rx, ry, rw, ROW_H, toggle(s === open)) {
                pageScroll.moveTo(s.y)
                jumped = s
                jumpedTo = pageScroll.offset
            }
            val textX = rx + 7 + Math.max(0, s.level - 2) * 10
            ClientNoteText.title(k, s.title, textX, ry + 4, rx + rw - textX - 4, if (s === open) Theme.SELECTED else Theme.MUTED)
        }
        if (sections.isEmpty()) k.text(k.fit(tr("notes.no_sections"), w - 14), x + 8, y + 19, Theme.FAINT)
    }

    /** A heading in the list: a click folds it, and a folded one says how many pages it holds. */
    fun drawFolder(k: Kit, p: Page, x: Int, y: Int, w: Int, depth: Int) {
        val textX = x + 16 + depth * 10
        k.g.fill(x, y, x + w, y + ROW_H, Theme.BAR)
        if (renaming?.key == p.key) return k.input(renameBox, textX - 3, y, x + w - textX + 3, ROW_H)
        val target = dragging == Toggle.ON && dropOn?.key == p.key && pressed!!.parent != p.key
        val hov = k.row(x, y, w, ROW_H, Toggle.OFF) { if (!folded.remove(p.key)) folded.add(p.key) }
        if (target) k.g.renderOutline(x, y, w, ROW_H, Theme.SELECTED)
        if (ownFolder(p.key) != null) k.rightHit(x, y, w, ROW_H) { openFolderMenu(p) }
        k.text(if (p.key in folded) "▶" else "▼", textX - 11, y + 4, if (hov) Theme.TEXT else Theme.FAINT)
        val held = pages.count { it.parent == p.key }
        val right = if (p.key in folded || held == 0) k.textRight("$held", x + w - 5, y + 4, Theme.FAINT) else x + w
        k.text(k.fit(p.title.uppercase(Locale.ROOT), right - textX - 4), textX, y + 4, if (target) Theme.SELECTED else Theme.OUTPUT)
    }

    fun openFolderMenu(folder: Page) {
        openMenu { menu ->
            menu.add(tr("notes.new")) { newNote(folder) }
            if (folder.file != null) menu.add(tr("notes.rename_folder")) { rename(folder) }.addDanger(tr("notes.delete_folder")) { deleteFolder(folder) }
        }
    }

    fun openNoteMenu(note: Page) {
        openMenu { menu ->
            menu.add(tr("notes.edit")) {
                go(note.key)
                edit()
            }
            for (s in pages) if (s.key != note.parent && ownFolder(s.key) != null) menu.add(tr("notes.move_to", s.title)) { moveNote(note, s) }
            menu.addDanger(tr("notes.delete")) { delete(note) }
        }
    }

    fun drawPage(k: Kit, x: Int, y: Int, w: Int, h: Int) {
        val p = page
        k.button("←", x, y, 18, 16, if (before.isEmpty()) null else Runnable(::back))
        var right = x + w
        if (p.file != null) {
            val editW = font.width(tr("notes.edit")) + 14
            val deleteW = font.width(tr("notes.delete")) + 14
            right -= editW + deleteW + 4
            k.button(tr("notes.delete"), right, y, deleteW, 16, Kit.Style.DANGER) { delete() }
            k.button(tr("notes.edit"), x + w - editW, y, editW, 16, Kit.Style.PRIMARY, ::edit)
        }
        if (listOf(ClientNoteText.FILTERS, ClientNoteText.PICKER).any { "\n$it" in p.text }) {
            right -= 160
            k.input(filterBox, right, y, 154, 16)
            if (filterBox.value != filter.typed) Kept.filters[p.key] = filter.copy(typed = filterBox.value)
        }
        k.g.at(x + 26, y + 2, 1.5f) { ClientNoteText.title(k, p.title, 0, 0, (right - x - 34) * 2 / 3, Theme.TEXT) }
        k.g.fill(x, y + 21, x + w, y + 22, Theme.LINE)
        // A page with pages under it ends in a list of them.
        val under = pages.filter { it.parent == p.key }.joinToString("") { "\n- [${it.title}](/${it.key})" }
        drawText(k, p.text + (if (under.isEmpty()) "" else "\n$under"), x, y + 24, w, h - 24, ::follow)
    }

    /** Lines get no longer than is easy to read, but a table with a filter, a chart, a table of buttons or a flowchart takes all the room. */
    fun drawText(k: Kit, s: String, x: Int, y: Int, w: Int, h: Int, follow: (String) -> Unit) {
        val wide = if (listOf(ClientNoteText.FILTERS, ClientNoteText.PICKER, "chart:", "buttons:", "flow:", "map:").any { "\n$it" in "\n$s" }) w - 14 else Math.min(w - 14, 640)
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
    override val textArea get() = text?.takeIf { editing == Toggle.ON }

    override fun mouseClicked(mouse: Mouse): Boolean {
        letGo()
        pressX = mouse.x
        pressY = mouse.y
        return super.mouseClicked(mouse)
    }

    override fun mouseDragged(mouse: Mouse): Boolean {
        if (pressed == null) return super.mouseDragged(mouse)
        dragX = mouse.x
        dragY = mouse.y
        if (ClientGui.pastSlop(pressX, pressY, mouse.x, mouse.y)) dragging = Toggle.ON
        val s = listScroll
        dropOn = if (ClientDialog.inside(mouse, s.x, s.y, s.w, s.h)) rows().getOrNull((mouse.y.toInt() - s.y + s.offset) / ROW_H)?.first
            ?.let { ownFolder(if (it.kind == PageKind.FOLDER) it.key else it.parent) } else null
        return true
    }

    /** Ends a drag: also on a new click and when Notes closes, since the release can go missing. */
    fun letGo() {
        pressed = null
        dropOn = null
        dragging = Toggle.OFF
    }

    /** A note dragged onto a folder, or onto a note in it, goes there. */
    override fun mouseReleased(mouse: Mouse): Boolean {
        val note = pressed
        val folder = dropOn
        if (dragging == Toggle.ON && note != null && folder != null && folder.key != note.parent) moveNote(note, folder)
        letGo()
        return super.mouseReleased(mouse)
    }

    /** Esc and Ctrl+S stop editing, which saves; Esc then closes. N closes, as it opens. */
    override fun keyPressed(key: Key): Boolean {
        when {
            renaming != null && key.isEscape -> renaming = null
            renaming != null && key.isEnter -> finishRename()
            editing == Toggle.ON && (key.isEscape || key.code == GLFW.GLFW_KEY_S && key.ctrl) -> stopEditing()
            editing == Toggle.ON && titleBox.isFocused && (key.code == GLFW.GLFW_KEY_TAB || key.isEnter) -> {
                titleBox.isFocused = false
                text?.isFocused = true
            }
            focusedWidget == null && key.code == GLFW.GLFW_KEY_N -> close()
            focusedWidget == null && key.code == GLFW.GLFW_KEY_BACKSPACE -> back()
            else -> return super.keyPressed(key)
        }
        return true
    }
}
