package com.gtceu.calcboard.client
import com.gtceu.calcboard.client.ClientDialog.*
import com.gtceu.calcboard.compat.CompatGuideMe
import com.gtceu.calcboard.core.*
import java.nio.file.*
import net.minecraft.client.gui.components.events.GuiEventListener
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraftforge.fml.loading.FMLPaths
import org.lwjgl.glfw.GLFW
/**
 * The player's own notes: a Markdown file each, which any text editor can change too. They are read beside our own pages in AE2's manual reader
 * ([CompatGuideMe]).
 */
object ClientNotes {
    val folder: Path by lazy { Files.createDirectories(FMLPaths.GAMEDIR.get().resolve("gtcalcboard").resolve("notes")) }
    /** What the reader lists a page by, between two lines of ---. */
    val HEAD = Regex("\\A---\\n(.*?)\\n---\\n", RegexOption.DOT_MATCHES_ALL)
    val TITLE = Regex("(?m)^( +title: *).*$")

    class Note(val head: String, val title: String, val body: String)

    /** Opens one of our pages ("power"), or the page read last. */
    fun open(page: String? = null) { show(page?.let { id("gtcalcboard:$it.md") }) }
    fun openMine(name: String) { show(ResourceLocation(CompatGuideMe.MINE, name)) }

    fun show(page: ResourceLocation?) {
        if (!ModCompat.isGuideMeLoaded()) return ClientGuiWidgets.Notice.problem(label("notes.needs_guideme"))
        adoptFiles()
        CompatGuideMe.open(page)
    }

    /** Files put in the folder by hand get the name and the head the reader needs. */
    fun adoptFiles() {
        val files = Files.walk(folder).use { all -> all.filter { it.toString().endsWith(".md") }.toList() }
        for (file in files) {
            val text = Files.readString(file)
            if (HEAD.containsMatchIn(text.replace("\r\n", "\n"))) continue
            val name = file.fileName.toString().removeSuffix(".md")
            write(null, "", name, text)
            Files.delete(file)
        }
    }

    fun read(name: String): Note {
        val text = Files.readString(folder.resolve(name)).replace("\r\n", "\n")
        val head = HEAD.find(text)?.groupValues?.get(1).orEmpty()
        val title = TITLE.find(head)?.value?.substringAfter(':')?.trim()?.trim('"') ?: name.removeSuffix(".md")
        val body = text.replaceFirst(HEAD, "").replace("\\<", "<").replace("\\{", "{").trim()
        return Note(head, title, body.removePrefix("# $title").trim())
    }

    /** Writes a note and returns its file name: a new one made from the title when there was none. A lone < or { would be read as the start of a tag. */
    fun write(name: String?, head: String, title: String, body: String): String {
        val file = name ?: freeName(title)
        val shown = title.replace("\"", "'").replace("\\", "/").trim()
        val newHead = head.ifEmpty { "navigation:\n  title: x\n  parent: gtcalcboard:my-notes.md" }.replace(TITLE) { it.groupValues[1] + "\"$shown\"" }
        val text = "# $shown\n\n${body.trim()}\n".replace(Regex("(?<!\\\\)<(?![/A-Za-z])|(?<![\\\\=])\\{")) { "\\" + it.value }
        Files.writeString(folder.resolve(file), "---\n$newHead\n---\n\n$text")
        return file
    }

    fun freeName(title: String): String {
        val base = lower(title).replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "note" }
        return (1..999).asSequence().map { if (it == 1) "$base.md" else "$base-$it.md" }.first { !Files.exists(folder.resolve(it)) }
    }

    /** Writes a note: its title, buttons that put in a heading, list, table and so on, and a big box for the text. Closing it keeps what was typed. */
    class Editor(parent: ClientGuiScreen) : ClientTutorialUi.Fitted(parent, 760, 480) {
        val titleBox = ClientGuiDock.newField(label("notes.title_hint"), 60)
        var text: ClientGuiWidgets.BoardEditBox? = null
        /** The file being edited, or null for a note that has none yet. */
        var name: String? = null
        var saved = Note("", "", "")

        fun open(name: String?) {
            this.name = name
            saved = name?.let { read(it) } ?: Note("", "", "")
            text = null
            titleBox.value = saved.title
            titleBox.isFocused = name == null
            visible = Toggle.ON
        }

        fun save() {
            val title = titleBox.value.trim()
            val body = text?.value ?: return
            if (title.isEmpty() && body.isBlank() || title == saved.title && body == saved.body) return
            val shown = title.ifEmpty { tr("notes.untitled") }
            name = write(name, saved.head, shown, body)
            saved = read(name!!)
        }

        override fun close() {
            if (isVisible) { save() }
            super.close()
        }

        fun saveAndRead() {
            close()
            name?.let { openMine(it) }
        }

        fun delete() {
            parent.dialogManager.openConfirm(tr("notes.delete"), tr("notes.delete_ask", saved.title), tr("notes.delete")) {
                Files.deleteIfExists(folder.resolve(name!!))
                visible = Toggle.OFF
                ClientNotes.open("my-notes")
            }
        }

        /** Types a piece of text at the cursor, on a line of its own. */
        fun insert(piece: String) {
            val box = text!!
            titleBox.isFocused = false
            box.isFocused = true
            for (c in piece) {
                if (c == '\n') { box.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0) }
                else { box.charTyped(c, 0) }
            }
        }

        override fun draw(k: Kit, x: Int, y: Int) {
            frame(k, x, y, tr(if (name == null) "notes.new" else "notes.edit_title"))
            k.input(titleBox, x + 12, y + 28, w - 24, 18)
            var bx = x + 12
            for (piece in PIECES) {
                val bw = font.width(tr(piece)) + 12
                k.button(tr(piece), bx, y + 51, bw, 15) { insert(tr("$piece.text")) }
                bx += bw + 4
            }
            val boxW = w - 24
            val boxH = h - 116
            val box = text?.takeIf { it.width == boxW && it.height == boxH } ?: ClientGuiWidgets.BoardEditBox(font, x + 12, y + 71, boxW, boxH,
                label("notes.text_hint"), Component.empty()).also {
                it.value = text?.value ?: saved.body
                it.isFocused = text?.isFocused ?: (name != null)
                text = it
            }
            box.x = x + 12
            box.y = y + 71
            box.render(k.g, k.mouseX, k.mouseY, 0f)
            k.hint(tr("notes.hint"), x + 12, y + h - 40, w - 24)
            if (name != null) k.button(tr("notes.delete"), x + 12, y + h - 26, 80, 18, Kit.Style.DANGER, ::delete)
            k.button(tr("notes.save"), x + w - 132, y + h - 26, 120, 18, Kit.Style.PRIMARY, ::saveAndRead)
        }

        override val focusedWidget: GuiEventListener? get() = text?.takeIf { it.isFocused } ?: super.focusedWidget

        override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
            val box = text ?: return true
            box.isFocused = box.isMouseOver(mouseX, mouseY)
            if (box.isFocused) {
                titleBox.isFocused = false
                return box.mouseClicked(mouseX, mouseY, button) || true
            }
            return super.mouseClicked(mouseX, mouseY, button)
        }

        override fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, dragX: Double, dragY: Double, screenWidth: Int, screenHeight: Int) =
            text?.takeIf { it.isFocused }?.mouseDragged(mouseX, mouseY, button, dragX, dragY) ?: false

        override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int): Boolean {
            text?.mouseReleased(mouseX, mouseY, button)
            return super.mouseReleased(mouseX, mouseY, button)
        }

        override fun mouseScrolled(mouseX: Double, mouseY: Double, delta: Double) = text?.mouseScrolled(mouseX, mouseY, delta) != null

        override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) { close() }
            else if (keyCode == GLFW.GLFW_KEY_S && modifiers and GLFW.GLFW_MOD_CONTROL != 0) { saveAndRead() }
            else if (titleBox.isFocused && (keyCode == GLFW.GLFW_KEY_TAB || ClientDialogEdit.isEnter(keyCode))) {
                titleBox.isFocused = false
                text?.isFocused = true
            }
            else { (text?.takeIf { it.isFocused } ?: titleBox).keyPressed(keyCode, scanCode, modifiers) }
            return true
        }

        override fun charTyped(codePoint: Char, modifiers: Int) =
            text?.takeIf { it.isFocused }?.charTyped(codePoint, modifiers) ?: super.charTyped(codePoint, modifiers)
    }

    /** The editor's buttons; what each types is in the lang key with .text after it. */
    val PIECES = listOf("notes.piece_heading", "notes.piece_bold", "notes.piece_list", "notes.piece_table", "notes.piece_quote", "notes.piece_item")
}
