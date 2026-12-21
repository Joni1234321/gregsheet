package com.gregsheet.client
import com.gregsheet.client.ClientDialog.Kit
import com.gregsheet.client.ClientGui.SmoothTexture
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.client.ClientGui.TierLabel
import com.gregsheet.core.*
import com.gregsheet.core.CoreModelRecipe.Stack
import java.io.InputStream
import java.nio.file.*
import javax.imageio.ImageIO
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.*
import net.minecraft.resources.ResourceLocation
import net.minecraftforge.registries.ForgeRegistries
/**
 * A page of notes laid out for one width. The text is Markdown: # headings, - lists, 1. lists, - [ ] tick boxes, > quotes, | tables |, --- lines, ``` code,
 * **bold**, *italic*, ~~struck~~, `code`, [links](page), ![pictures](file.png), and four things of our own: {red coloured} text, :symbols:, a line
 * "filter: Stage, Kind" over a table, which shows the rows as pictures to narrow the table down with, and "chart:" over one, which frames its items.
 */
class ClientNoteText(val text: String, val width: Int, val filter: Filter = Filter()) {
    /** What the filtered tables of a page are narrowed down to: the words typed, and a cell's text per column picked. */
    data class Filter(val typed: String = "", val picks: Map<String, String> = mapOf()) {
        /** Whether that row stays, whatever is picked in the column [but]. */
        fun keeps(row: List<String>, heads: List<String>, but: String = "") = picks.all { (head, value) -> head == but || row.getOrNull(heads.indexOf(head)) == value } &&
            lower(MARKS.replace(row.joinToString(" "), "")).let { shown -> lower(typed).split(' ').all { it in shown } }

        /** Picks what a [PICK] link says, or lets go of it; one that names no column clears everything. */
        fun pick(link: String): Filter {
            val (head, value) = link.removePrefix(PICK).split("=", limit = 2)
            return if (head.isEmpty()) Filter() else copy(picks = if (picks[head] == value) picks - head else picks + (head to value))
        }
    }

    /** A piece that is never broken, drawn at 0, 0. With a space of 0 after it the next one stays on its line. */
    class Word(val width: Int, val space: Int, val link: String? = null, val tip: String? = null, val height: Int = 9, val draw: (GuiGraphics) -> Unit)
    class Placed(val word: Word, val x: Int, val y: Int, val scale: Float)
    data class Look(val style: Style = Style.EMPTY, val color: Int = Theme.TEXT, val link: String? = null)

    /** A heading, and how far down the page it stands. */
    class Section(val title: String, val level: Int, val y: Int)

    val placed = ArrayList<Placed>()
    val sections = ArrayList<Section>()
    val height = layOut()

    fun layOut(): Int {
        val lines = text.split("\n")
        var y = 0
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val heading = HEADING.matchEntire(line)
            val item = ITEM.matchEntire(line)
            val picture = PICTURE.matchEntire(line.trim())?.let { Symbols.picture(it.groupValues[1]) }
            when {
                line.isBlank() -> y += 6
                heading != null -> {
                    val level = heading.groupValues[1].length
                    sections.add(Section(heading.groupValues[2], level, y))
                    val scale = when (level) { 1 -> 1.6f; 2 -> 1.3f; else -> 1.1f }
                    y = flow(words(heading.groupValues[2], Look(color = Theme.SELECTED)), 0, y + 4, width, scale) + 2
                    if (level <= 2) y = fill(0, y - 1, width, 1, Theme.LINE) + 4
                }
                line.startsWith("```") -> {
                    val end = (i + 1 until lines.size).firstOrNull { lines[it].startsWith("```") } ?: lines.size
                    fill(0, y, width, (end - i - 1) * LINE_H + 8, Theme.SLOT)
                    y += 5
                    for (n in i + 1 until end) y = flow(listOf(plain(lines[n], Look(color = Theme.POWER), 0)), 6, y, width - 12)
                    y += 5
                    i = end
                }
                RULE.matches(line) -> y = fill(0, y + 5, width, 1, Theme.LINE) + 5
                line.startsWith(">") -> {
                    val at = placed.size
                    val top = y
                    y += 5
                    while (i < lines.size && lines[i].startsWith(">")) y = flow(words(lines[i++].substring(1).trim()), 10, y, width - 16)
                    i--
                    y += 3
                    box(at, 0, top, width, y - top, Theme.CARD)
                    box(at + 1, 0, top, 2, y - top, Theme.POWER)
                    y += 3
                }
                line.trimStart().startsWith("|") -> {
                    val end = (i until lines.size).firstOrNull { !lines[it].trimStart().startsWith("|") } ?: lines.size
                    val rows = lines.subList(i, end).map { it.trim() }.filter { !DIVIDER.matches(it) }
                        .map { row -> row.removePrefix("|").removeSuffix("|").split("|").map { it.trim() } }
                    val by = lines.getOrNull(i - 1)?.let(FILTER::matchEntire)?.let { m -> m.groupValues[1].split(",").map { it.trim() }.filter { it in rows.firstOrNull().orEmpty() } }
                    if (lines.getOrNull(i - 1)?.trim() == CHART) { y = chart(rows, y) }
                    else if (by.isNullOrEmpty() || rows.size < 2) { if (rows.isNotEmpty()) y = table(rows, rows, y) }
                    else { y = table(rows, rows.filterIndexed { r, row -> r == 0 || filter.keeps(row, rows[0]) }, filters(by, rows[0], rows.drop(1), y)) }
                    i = end - 1
                }
                (FILTER.matches(line) || line.trim() == CHART) && lines.getOrNull(i + 1)?.trimStart()?.startsWith("|") == true -> {}
                item != null -> {
                    val (indent, mark, tick, rest) = item.destructured
                    val x = indent.length / 2 * 12 + 2
                    if (tick.isEmpty()) { put(plain(if (mark.length > 1) mark else "•", Look(color = Theme.MUTED), 0), x, y) }
                    else { put(tickBox(toggle(tick != "[ ] "), i), x, y) }
                    val textX = x + (if (mark.length > 1) font.width(mark) + 5 else if (tick.isEmpty()) 10 else 14)
                    y = flow(words(rest, if (tick.isEmpty() || tick == "[ ] ") Look() else Look(color = Theme.FAINT)), textX, y, width - textX)
                }
                picture != null -> {
                    val w = Math.min(width, picture.width / 2)
                    val h = w * picture.height / picture.width
                    put(Word(w, 0, height = h) { it.picture(picture.name, 0, 0, w, h) }, 0, y)
                    y += h + 4
                }
                else -> y = flow(words(line), 0, y, width)
            }
            i++
        }
        return y
    }

    fun put(word: Word, x: Int, y: Int, scale: Float = 1f) { placed.add(Placed(word, x, y, scale)) }

    /** Returns the y under it. */
    fun fill(x: Int, y: Int, w: Int, h: Int, color: Int): Int {
        box(placed.size, x, y, w, h, color)
        return y + h
    }

    /** A filled box behind everything placed from that index on. */
    fun box(at: Int, x: Int, y: Int, w: Int, h: Int, color: Int) { placed.add(at, Placed(Word(w, 0, height = h) { it.fill(0, 0, w, h, color) }, x, y, 1f)) }

    fun tickBox(ticked: Toggle, line: Int) = Word(9, 0, TICK + line) {
        it.fill(0, 0, 9, 9, Theme.SLOT)
        it.renderOutline(0, 0, 9, 9, if (ticked == Toggle.ON) Theme.POWER else Theme.HOVER_LINE)
        if (ticked == Toggle.ON) it.drawString(font, "✔", 1, 0, Theme.POWER, false)
    }

    /** The words in runs that must stay together: up to one with a space after it. */
    fun runs(words: List<Word>): List<List<Word>> {
        val runs = ArrayList<MutableList<Word>>()
        for (w in words) {
            if (runs.isEmpty() || runs.last().last().space > 0) { runs.add(arrayListOf(w)) }
            else { runs.last().add(w) }
        }
        return runs
    }

    /** Sets words from x, y on, breaking lines at the width. Returns the y under the last line. */
    fun flow(words: List<Word>, x: Int, y: Int, w: Int, scale: Float = 1f): Int {
        val lineH = Math.round(LINE_H * scale)
        val room = (w / scale).toInt()
        var cx = 0
        var cy = y
        for (run in runs(words)) {
            if (cx > 0 && cx + run.sumOf { it.width } > room) {
                cx = 0
                cy += lineH
            }
            for (word in run) {
                put(word, x + Math.round(cx * scale), cy, scale)
                cx += word.width + word.space
            }
        }
        return cy + lineH
    }

    /**
     * What narrows the table under it down. The first column's values are tiles with a picture per row, in the colour of its text in the last of the columns; the
     * other columns' values are buttons. All count the rows left by what else is picked. Returns the y under them.
     */
    fun filters(by: List<String>, heads: List<String>, rows: List<List<String>>, top: Int): Int {
        fun cell(row: List<String>, head: String) = row.getOrNull(heads.indexOf(head)).orEmpty()
        fun color(row: List<String>) = COLOR.find(cell(row, by.last()))?.let { color(it.groupValues[1]) } ?: Theme.MUTED
        fun button(head: String, value: String, x: Int, y: Int, w: Int, h: Int) = put(Word(w, 0, "$PICK$head=$value", height = h) {
            val on = filter.picks[head] == value
            it.fill(0, 0, w, h, if (on) Theme.ROW_HOVER else Theme.CARD)
            it.renderOutline(0, 0, w, h, if (on) Theme.SELECTED else Theme.CARD_LINE)
        }, x, y)
        fun number(n: Int) = plain(n.toString(), Look(color = if (n > 0) Theme.TEXT else Theme.FAINT), 0)
        val tiles = rows.groupBy { cell(it, by[0]) }.toList()
        val across = Math.min(tiles.size, (width + GAP) / (TILE_W + GAP))
        val tileW = (width + GAP) / across - GAP
        val icons = (tileW - 6) / ICON
        val tileH = 21 + tiles.maxOf { (it.second.size + icons - 1) / icons } * ICON
        tiles.forEachIndexed { n, (value, inside) ->
            val x = n % across * (tileW + GAP)
            val y = top + n / across * (tileH + GAP)
            button(by[0], value, x, y, tileW, tileH)
            flow(words(value), x + 4, y + 5, width)
            number(inside.count { filter.keeps(it, heads, by[0]) }).let { put(it, x + tileW - 4 - it.width, y + 5) }
            inside.forEachIndexed { i, row ->
                val left = filter.keeps(row, heads, by[0])
                val picture = words(row[0]).firstOrNull { it.tip != null }
                val name = MARKS.replace(row.joinToString("\n"), "").lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
                put(Word(ICON - 1, 0, tip = if (left) name else null, height = ICON - 1) {
                    it.fill(0, 0, ICON - 1, ICON - 1, if (left) Theme.alpha(color(row), 0x38) else Theme.SLOT)
                    if (left) {
                        it.fill(0, ICON - 2, ICON - 1, ICON - 1, color(row))
                        if (picture != null) it.at(1, 1, 1f) { picture.draw(it) }
                    }
                }, x + 4 + i % icons * ICON, y + 18 + i / icons * ICON)
            }
        }
        var x = 0
        var y = top + ((tiles.size + across - 1) / across) * (tileH + GAP) + 2
        for (head in by.drop(1)) {
            for ((value, inside) in rows.groupBy { cell(it, head) }) {
                val shown = words(value) + plain("", Look(), 6) + number(inside.count { filter.keeps(it, heads, head) })
                val w = shown.sumOf { it.width + it.space } + 12
                if (x > 0 && x + w > width) {
                    x = 0
                    y += 20
                }
                button(head, value, x, y, w, 16)
                flow(shown, x + 6, y + 4, width)
                x += w + GAP
            }
            x = 0
            y += 21
        }
        val left = rows.count { filter.keeps(it, heads) }
        return if (left == rows.size) y else flow(words(tr("notes.filtered", left, rows.size) + " · ", Look(color = Theme.MUTED)) +
            words(tr("notes.show_all"), Look(color = Theme.INPUT, link = "$PICK=")), 0, y + 1, width) + 3
    }

    /** A table with all columns but the first equally wide: an item in a frame of its text's colour, with the text small under it, like a page of achievements. */
    fun chart(rows: List<List<String>>, top: Int): Int {
        val headW = rows.maxOf { row -> words(row[0]).sumOf { it.width + it.space } } + 2 * CELL
        val colW = (width - headW) / (rows.maxOf { it.size } - 1)
        var y = top
        for ((r, row) in rows.withIndex()) {
            val framed = row.drop(1).any { cell -> words(cell).any { it.tip != null } }
            val h = if (framed) FRAME + 14 else 16
            fill(0, y, width, h, when { r == 0 -> Theme.BAR; r % 2 == 0 -> Theme.CARD; else -> Theme.SLOT })
            flow(words(row[0]), CELL, y + (h - 8) / 2, headW)
            for ((c, cell) in row.drop(1).withIndex()) {
                val middle = headW + c * colW + colW / 2
                val color = COLOR.find(cell)?.let { color(it.groupValues[1]) }
                val (items, texts) = words(cell).filter { it.width > 0 }.partition { it.tip != null }
                items.forEachIndexed { i, item -> put(Word(FRAME, 0, item.link, item.tip, FRAME) {
                    it.fill(0, 0, FRAME, FRAME, if (color != null) Theme.alpha(color, 0x38) else Theme.ROW_HOVER)
                    it.renderOutline(0, 0, FRAME, FRAME, color ?: Theme.HOVER_LINE)
                    it.at(3, 5, 1.54f) { item.draw(it) }
                }, middle + i * (FRAME + 2) - (items.size * (FRAME + 2) - 2) / 2, y + 2) }
                val need = Math.max(1, texts.sumOf { it.width + it.space } - (texts.lastOrNull()?.space ?: 0))
                val scale = Math.min(if (framed) 0.85f else 1f, (colW - 4f) / need)
                flow(texts, middle - Math.round(need * scale / 2), y + (if (framed) FRAME + 4 else 4), width, scale)
            }
            y += h
        }
        for (c in 0 until rows.maxOf { it.size } - 1) fill(headW + c * colW, top, 1, y - top, Theme.SLOT_LINE)
        return y + 4
    }

    /** The [shown] ones of the rows. Columns get the width all rows need; when that is too much, the narrow ones do and the others share the rest. */
    fun table(all: List<List<String>>, shown: List<List<String>>, top: Int): Int {
        val rows = all.map { row -> row.map { words(it) } }
        val columns = rows.maxOf { it.size }
        val widths = IntArray(columns)
        var room = width - columns * 2 * CELL
        val need = (0 until columns).map { c -> c to rows.maxOf { row -> row.getOrNull(c)?.sumOf { it.width + it.space } ?: 0 } }.sortedBy { it.second }
        need.forEachIndexed { n, (c, wanted) ->
            widths[c] = Math.min(wanted, room / (columns - n))
            room -= widths[c]
        }
        val total = widths.sum() + columns * 2 * CELL
        var y = top
        for ((r, row) in shown.map { rows[all.indexOf(it)] }.withIndex()) {
            val at = placed.size
            var x = 0
            var bottom = y + LINE_H
            for ((c, cell) in row.withIndex()) {
                bottom = Math.max(bottom, flow(cell, x + CELL, y + 4, widths[c]))
                x += widths[c] + 2 * CELL
            }
            bottom += 2
            box(at, 0, y, total, bottom - y, when { r == 0 -> Theme.BAR; r % 2 == 0 -> Theme.CARD; else -> Theme.SLOT })
            fill(0, bottom - 1, total, 1, Theme.SLOT_LINE)
            y = bottom
        }
        return y + 4
    }

    /** Draws the part of the page between top and bottom. A click on a link, a tick box, an item or a filter goes to [follow]. */
    fun draw(k: Kit, x: Int, y: Int, top: Int, bottom: Int, follow: (String) -> Unit) {
        for (p in placed) {
            val px = x + p.x
            val py = y + p.y
            val w = Math.round(p.word.width * p.scale)
            val h = Math.round(p.word.height * p.scale)
            if (py + h < top || py > bottom) continue
            k.g.at(px, py, p.scale) { p.word.draw(k.g) }
            val link = p.word.link
            if (link != null && k.hit(px, py - 1, w, h + 2) { follow(link) }) {
                if (p.word.height == FRAME) { k.g.renderOutline(px, py, w, h, Theme.TEXT) }
                else if (p.word.height > 9) { Theme.hoverBox(k.g, px, py, w, h) }
                else { k.g.fill(px, py + h, px + w, py + h + 1, Theme.INPUT) }
            }
            if (p.word.tip != null && k.hover(px, py, w, h)) {
                k.tooltip = listOf(Component.literal(p.word.tip + (if (link?.startsWith(ITEM_LINK) == true) "\n" + tr("notes.item_click") else "")))
            }
        }
    }

    companion object {
        const val LINE_H = 12
        /** Room left and right of a table cell's text. */
        const val CELL = 6
        /** The link of a tick box: this and its line. */
        const val TICK = "tick:"
        /** The link of an item or fluid: this and its :name:. */
        const val ITEM_LINK = "item:"
        /** The link of a filter: this, its column, = and the cell's text. */
        const val PICK = "pick:"
        /** A filter's tiles: the least width, the room between two, and a picture's box with the room after it. */
        const val TILE_W = 66
        const val GAP = 4
        const val ICON = 14
        /** The frame round an item of a chart. */
        const val FRAME = 22
        const val CHART = "chart:"
        val FILTER = Regex("filter: *(.+)")
        val COLOR = Regex("\\{(#[0-9A-Fa-f]{6}|[a-z]+) ")
        /** What is typed but not shown as text: :symbols:, and the marks for bold and colour. */
        val MARKS = Regex(":[a-z0-9_./-]+(:[a-z0-9_./-]+)?:|\\*\\*|\\{(#[0-9A-Fa-f]{6}|[a-z]+) |}")
        val HEADING = Regex("(#{1,4}) +(.*)")
        val ITEM = Regex("( *)([-*]|\\d+\\.) +(\\[[ xX]] )?(.*)")
        val RULE = Regex("-{3,}\\s*")
        val DIVIDER = Regex("[|: -]*-[|: -]*")
        val PICTURE = Regex("!\\[[^\\]]*]\\(([^)\\s]+)\\)")
        val WORD = Regex("(\\S*)(\\s*)")
        /** In order: \escaped, `code`, **bold**, ~~struck~~, *italic*, ![picture](file), [text](link), {colour text}, :symbol:, a web address. */
        val INLINE = Regex("\\\\([\\\\*_`\\[{:~|])|`([^`]+)`|\\*\\*(.+?)\\*\\*|~~(.+?)~~|(?<![\\w*])\\*(?![ *])(.+?)\\*(?![\\w*])|!\\[[^\\]]*]\\(([^)\\s]+)\\)" +
            "|\\[([^\\]]+)]\\(([^)\\s]+)\\)|\\{(#[0-9A-Fa-f]{6}|[a-z]+) ([^{}]+)}|:([a-z0-9_./-]+(?::[a-z0-9_./-]+)?):|https?://[^\\s)]+")
        val COLORS = mapOf("red" to Theme.PROBLEM, "orange" to Theme.OUTPUT, "yellow" to Theme.WIRE_POWER, "green" to Theme.POWER, "blue" to Theme.INPUT,
            "purple" to Theme.VOIDED, "grey" to Theme.MUTED)
        fun color(name: String): Int? = if (name.startsWith("#")) name.substring(1).toInt(16) or 0xFF000000.toInt() else COLORS[name]

        fun plain(s: String, look: Look, space: Int): Word {
            val shown = Component.literal(s).withStyle(look.style)
            return Word(font.width(shown), space, look.link) { it.drawString(font, shown, 0, 0, look.color, false) }
        }

        fun words(s: String, look: Look = Look()): List<Word> {
            val out = ArrayList<Word>()
            fun text(part: String) {
                for (m in WORD.findAll(part)) {
                    if (m.value.isNotEmpty()) out.add(plain(m.groupValues[1], look, if (m.groupValues[2].isEmpty()) 0 else font.width(" ")))
                }
            }
            var from = 0
            for (m in INLINE.findAll(s)) {
                val g = m.groupValues
                val inside = when {
                    g[1].isNotEmpty() -> listOf(plain(g[1], look, 0))
                    g[2].isNotEmpty() -> listOf(plain(g[2], look.copy(color = Theme.POWER), 0))
                    g[3].isNotEmpty() -> words(g[3], look.copy(style = look.style.withBold(true)))
                    g[4].isNotEmpty() -> words(g[4], look.copy(style = look.style.withStrikethrough(true)))
                    g[5].isNotEmpty() -> words(g[5], look.copy(style = look.style.withItalic(true)))
                    g[6].isNotEmpty() -> Symbols.picture(g[6])?.let { listOf(small(it)) }
                    g[7].isNotEmpty() -> words(g[7], look.copy(color = Theme.INPUT, link = g[8]))
                    g[9].isNotEmpty() -> color(g[9])?.let { words(g[10], look.copy(color = it)) }
                    g[11].isNotEmpty() -> symbol(g[11], look.link)?.let { listOf(it) }
                    else -> listOf(plain(m.value, look.copy(color = Theme.INPUT, link = m.value), 0))
                } ?: continue
                text(s.substring(from, m.range.first))
                out.addAll(inside)
                from = m.range.last + 1
            }
            text(s.substring(from))
            return out
        }

        /** A page's title on one line, :symbols: too; what does not fit is cut with "..". */
        fun title(k: Kit, s: String, x: Int, y: Int, w: Int, color: Int) {
            var at = x
            for (word in if (':' in s) words(s, Look(color = color)) else listOf(plain(k.fit(s, w), Look(color = color), 0))) {
                if (at + word.width > x + w) {
                    k.text("..", at, y, color)
                    break
                }
                k.g.at(at, y, 1f) { word.draw(k.g) }
                at += word.width + word.space
            }
        }

        /** A picture as high as a line of text. */
        fun small(p: Symbols.Picture) = (p.width * 10 / p.height).let { w -> Word(w, 0) { it.picture(p.name, 0, -1, w, 10) } }

        /** A tier's label, a picture of the player's, or an item or fluid; null when nothing has that name, so 10:30:15 stays text. */
        fun symbol(name: String, link: String? = null): Word? {
            Symbols.tier(name)?.let { tier -> return Word(TierLabel.WIDTH, 0, link) { TierLabel.draw(it, tier, 0, -1) } }
            Symbols.picture("$name.png")?.let { return small(it) }
            val stack = Symbols.stack(name) ?: return null
            return Word(11, 0, link ?: (ITEM_LINK + name), stack.displayName) { g -> g.at(0, -1, 0.65f) { ClientRender.Ingredients.render(g, stack, 0, 0) } }
        }
    }

    /** What a :name: can stand for. */
    object Symbols {
        class Picture(val name: ResourceLocation, val width: Int, val height: Int)
        /** By file name and time, so a changed file is read again. */
        val pictures = HashMap<String, Picture?>()
        fun tier(name: String) = Voltage.entries.firstOrNull { lower(it.name) == name }

        /** A picture in the notes folder, else one beside our own pages; null when there is none or it can't be read. */
        fun picture(file: String): Picture? {
            val path = try { ClientNotebook.Shelf.folder.resolve(file).takeIf { Files.isRegularFile(it) } } catch (ignored: InvalidPathException) { null }
            return pictures.getOrPut(file + (path?.let { Files.getLastModifiedTime(it) } ?: "")) {
                val bytes: InputStream? = path?.let { Files.newInputStream(it) } ?: ResourceLocation.tryParse("gregsheet:${ClientNotebook.Shelf.OURS}/$file")
                    ?.let { Minecraft.getInstance().resourceManager.getResource(it).orElse(null)?.open() }
                val image = try { bytes?.use { ImageIO.read(it) } } catch (ignored: java.io.IOException) { null }
                image?.let { Picture(id("gregsheet:note/${pictures.size}")!!.also { name -> SmoothTexture(it, name, 3) }, it.width, it.height) }
            }
        }

        /** "benzene" is looked for as a fluid, then as an item, GregTech's before Minecraft's; "gtceu:pyrolyse_oven" is taken as it is. */
        fun stack(name: String): Stack? {
            if (name.contains(':')) return itemOf(ResourceLocation.tryParse(name)) ?: fluidOf(ResourceLocation.tryParse(name))
            val ids = listOf("gtceu", "minecraft").map { ResourceLocation.tryParse("$it:$name") }
            return ids.firstNotNullOfOrNull(::fluidOf) ?: ids.firstNotNullOfOrNull(::itemOf)
        }

        fun itemOf(id: ResourceLocation?) = if (id != null && ForgeRegistries.ITEMS.containsKey(id)) Stack.item(id, null, 1.0) else null
        fun fluidOf(id: ResourceLocation?) = if (id != null && ForgeRegistries.FLUIDS.containsKey(id)) Stack.fluid(id, null, 1.0) else null

        /** Names to pick from: tiers, the player's pictures and what is on the open page; with words typed, all items and fluids whose id has them. */
        fun find(typed: String): List<String> {
            val words = lower(typed).split(' ', '_').filter { it.isNotEmpty() }
            val files = Files.list(ClientNotebook.Shelf.folder).use { all -> all.map { it.fileName.toString() }.filter { it.endsWith(".png") }.toList() }
            val own = Voltage.entries.map { lower(it.name) } + files.map { it.removeSuffix(".png") }
            if (words.isEmpty()) {
                val used = CoreStorage.pageManager.activePage.graph.nodes.flatMap { n -> listOfNotNull(n.machineIcon) + (n.outputs + n.inputs).mapNotNull { it.id } }
                return (own + used.map(::shortName)).distinct()
            }
            val ids = (ForgeRegistries.FLUIDS.keys + ForgeRegistries.ITEMS.keys)
                .filter { id -> words.all { it in id.path } && !id.path.startsWith("flowing_") }
            return own.filter { name -> words.all { it in name } } + ids.sortedBy { it.path.length }.take(200).map(::shortName).distinct()
        }

        fun shortName(id: ResourceLocation) = if (stack(id.path)?.id == id) id.path else id.toString()
    }
}
