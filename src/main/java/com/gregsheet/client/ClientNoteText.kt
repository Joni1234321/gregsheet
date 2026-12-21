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
import net.minecraft.client.renderer.RenderType
import net.minecraft.network.chat.*
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.phys.Vec2
import net.minecraftforge.registries.ForgeRegistries
/**
 * A page of notes laid out for one width. The text is Markdown: # headings, - lists, 1. lists, - [ ] tick boxes, > quotes, | tables |, --- lines, ``` code,
 * **bold**, *italic*, ~~struck~~, `code`, [links](page), ![pictures](file.png), and eight things of our own: {red coloured} text, :symbols:, a line
 * "filter: Stage, Kind" over a table, which shows the rows as pictures to narrow the table down with ("pick: Where+, Kind" has only buttons: several can
 * be picked in a column with a +, which leaves fewer of the others, and rows show once one without is picked), "chart:" over one, which frames its items,
 * "graph: line", "graph: grid" or "graph: bars", which draws it as a [Graph], "buttons:", which makes its texts buttons, "flow:", which joins its cells with arrows,
 * and "map:", a flowchart whose rows are boxes with a place and arrows to others. A plain [Table] has bars in the columns ruled with ===.
 */
class ClientNoteText(val text: String, val width: Int, val filter: Filter = Filter()) {
    /** What the filtered tables of a page are narrowed down to: the words typed, and the cells' texts picked per column. */
    data class Filter(val typed: String = "", val picks: Map<String, Set<String>> = mapOf()) {
        /** Whether that row stays, whatever is picked in the column [but]. */
        fun keeps(row: List<String>, heads: List<String>, but: String = "") = picks.all { (head, values) -> head == but || row.getOrNull(heads.indexOf(head)) in values } &&
            (typed.isBlank() || lower(MARKS.replace(row.joinToString(" "), "")).let { shown -> lower(typed).split(' ').all { it in shown } })

        /** Picks what a [PICK] link says, or lets go of it; a column with a + keeps what was picked before, and a link that names no column clears everything. */
        fun pick(link: String): Filter {
            val (head, value) = link.removePrefix(PICK).split("=", limit = 2)
            val column = head.removeSuffix("+")
            val before = picks[column].orEmpty()
            val now = when { value in before -> before - value; column == head -> setOf(value); else -> before + value }
            return if (head.isEmpty()) Filter() else copy(picks = if (now.isEmpty()) picks - column else picks + (column to now))
        }
    }

    /** A piece that is never broken, drawn at 0, 0. With a space of 0 after it the next one stays on its line. */
    class Word(val width: Int, val space: Int, val link: String? = null, val tip: String? = null, val height: Int = 9, val draw: (GuiGraphics) -> Unit)
    class Placed(val word: Word, val x: Int, val y: Int, val scale: Float) {
        /** How far it may go down to stay in view, once the page is scrolled past [from]. */
        var slide = 0
        var from = 0
        /** How far in front it is drawn. Item pictures reach 165 forward, and what stays in view covers the ones that pass below it. */
        var front = 0f
    }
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
                    val (rules, typed) = lines.subList(i, end).map { it.trim() }.partition(Table.RULE::matches)
                    val rows = typed.map(Table::cells)
                    val rule = Table.cells(rules.firstOrNull().orEmpty())
                    val over = lines.getOrNull(i - 1).orEmpty().trim()
                    val picking = over.startsWith(PICKER)
                    val by = if (picking || over.startsWith(FILTERS)) over.substringAfter(':').split(",").map { it.trim() }
                        .filter { it.removeSuffix("+") in rows.firstOrNull().orEmpty() } else listOf()
                    val graph = if (over.startsWith(GRAPH)) over.removePrefix(GRAPH).trim() else null
                    if (graph != null && rows.size > 2 && rows[0].size > 1) { y = Graph(this, rows).let { when (graph) { "grid" -> it.grid(y); "bars" -> it.bars(y); else -> it.line(y) } } }
                    else if (over == CHART) { y = chart(rows, y) }
                    else if (over == ENTRIES) { y = entries(rows, y) }
                    else if (over == FLOW) { y = steps(rows, y) }
                    else if (over == MAP) { y = map(rows, y) }
                    else if (by.isEmpty() || rows.size < 2) { if (rows.isNotEmpty()) y = Table(this, rows, rule).draw(rows, y) }
                    else {
                        y = filters(by, rows[0], rows.drop(1), y, if (picking) null else by[0])
                        if (!picking || filter.typed.isNotBlank() || by.any { it in filter.picks }) {
                            val shown = rows.filterIndexed { r, row -> r == 0 || filter.keeps(row, rows[0]) }
                            y = Table(this, if (picking) shown else rows, rule).draw(shown, y)
                        }
                    }
                    i = end - 1
                }
                (line.startsWith(FILTERS) || line.startsWith(PICKER) || line.trim() == CHART || line.trim() == ENTRIES || line.trim() == FLOW ||
                    line.trim() == MAP || line.startsWith(GRAPH)) &&
                    lines.getOrNull(i + 1)?.trimStart()?.startsWith("|") == true -> {}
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

    /** The words in lines that fit the room. */
    fun broken(words: List<Word>, room: Int): List<List<Word>> {
        val lines = arrayListOf(ArrayList<Word>())
        for (run in runs(words)) {
            if (lines.last().isNotEmpty() && lines.last().sumOf { it.width + it.space } + run.sumOf { it.width } > room) { lines.add(ArrayList()) }
            lines.last().addAll(run)
        }
        return lines
    }

    /** Sets words from x, y on, breaking lines at the width. Returns the y under the last line. */
    fun flow(words: List<Word>, x: Int, y: Int, w: Int, scale: Float = 1f): Int {
        var cy = y
        for (line in broken(words, (w / scale).toInt())) {
            var cx = 0
            for (word in line) {
                put(word, x + Math.round(cx * scale), cy, scale)
                cx += word.width + word.space
            }
            cy += Math.round(LINE_H * scale)
        }
        return cy
    }

    /**
     * What narrows the table under it down. The values of the column [tiled] are tiles with a picture per row, in the colour of its text in the last of the columns;
     * the other columns' values are buttons. All count the rows left by what else is picked; without tiles, the buttons of a column without a + are in the order of
     * the alphabet and those with nothing left are not shown. Returns the y under them.
     */
    fun filters(by: List<String>, heads: List<String>, rows: List<List<String>>, top: Int, tiled: String?): Int {
        fun cell(row: List<String>, head: String) = row.getOrNull(heads.indexOf(head)).orEmpty()
        fun color(row: List<String>) = COLOR.find(cell(row, by.last()))?.let { color(it.groupValues[1]) } ?: Theme.MUTED
        fun button(head: String, value: String, x: Int, y: Int, w: Int, h: Int) = put(Word(w, 0, "$PICK$head=$value", height = h) {
            val on = value in filter.picks[head.removeSuffix("+")].orEmpty()
            it.fill(0, 0, w, h, if (on) Theme.ROW_HOVER else Theme.CARD)
            it.renderOutline(0, 0, w, h, if (on) Theme.SELECTED else Theme.CARD_LINE)
        }, x, y)
        fun number(n: Int) = plain(n.toString(), Look(color = if (n > 0) Theme.TEXT else Theme.FAINT), 0)
        var x = 0
        var y = top
        if (tiled != null) {
            val tiles = rows.groupBy { cell(it, tiled) }.toList()
            val across = Math.min(tiles.size, (width + GAP) / (TILE_W + GAP))
            val tileW = (width + GAP) / across - GAP
            val icons = (tileW - 6) / ICON
            val tileH = 21 + tiles.maxOf { (it.second.size + icons - 1) / icons } * ICON
            tiles.forEachIndexed { n, (value, inside) ->
                val tileX = n % across * (tileW + GAP)
                val tileY = top + n / across * (tileH + GAP)
                button(tiled, value, tileX, tileY, tileW, tileH)
                flow(words(value), tileX + 4, tileY + 5, width)
                number(inside.count { filter.keeps(it, heads, tiled) }).let { put(it, tileX + tileW - 4 - it.width, tileY + 5) }
                inside.forEachIndexed { i, row ->
                    val left = filter.keeps(row, heads, tiled)
                    val at = Math.max(0, row.indexOfFirst { cell -> words(cell).any { it.tip != null } })
                    val picture = words(row[at]).firstOrNull { it.tip != null }
                    val name = MARKS.replace((listOf(row[at]) + row.filterIndexed { c, _ -> c != at }).joinToString("\n"), "").lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
                    put(Word(ICON - 1, 0, tip = if (left) name else null, height = ICON - 1) {
                        it.fill(0, 0, ICON - 1, ICON - 1, if (left) Theme.alpha(color(row), 0x38) else Theme.SLOT)
                        if (left) {
                            it.fill(0, ICON - 2, ICON - 1, ICON - 1, color(row))
                            if (picture != null) it.at(1, 1, 1f) { picture.draw(it) }
                        }
                    }, tileX + 4 + i % icons * ICON, tileY + 18 + i / icons * ICON)
                }
            }
            y += ((tiles.size + across - 1) / across) * (tileH + GAP) + 2
        }
        for (link in by) if (link != tiled) {
            val head = link.removeSuffix("+")
            val values = rows.groupBy { cell(it, head) }.mapValues { (_, inside) -> inside.count { filter.keeps(it, heads, head) } }.toList()
            val sorted = if (tiled != null || link != head) values
                else values.filter { (value, left) -> left > 0 || value in filter.picks[head].orEmpty() }.sortedBy { MARKS.replace(it.first, "").trim() }
            for ((value, left) in sorted) {
                // Without their links: a click on the picture picks too.
                val shown = (words(value) + plain("", Look(), 6) + number(left)).map { Word(it.width, it.space, draw = it.draw) }
                val w = shown.sumOf { it.width + it.space } + 12
                if (x > 0 && x + w > width) {
                    x = 0
                    y += 20
                }
                button(link, value, x, y, w, 16)
                flow(shown, x + 6, y + 4, width)
                x += w + GAP
            }
            x = 0
            y += 21
        }
        val left = rows.count { filter.keeps(it, heads) }
        return if (left == rows.size) y else flow(words(tr("notes.filtered", left, rows.size) + " · ", Look(color = Theme.MUTED)) +
            words(tr(if (tiled == null) "notes.pick_none" else "notes.show_all"), Look(color = Theme.INPUT, link = "$PICK=")), 0, y + 1, width) + 3
    }

    /** A table with all columns but the first equally wide: an item in a frame of its text's colour, with the text small under it, like a page of achievements. */
    fun chart(rows: List<List<String>>, top: Int): Int {
        val headW = rows.maxOf { row -> words(row[0]).sumOf { it.width + it.space } } + 2 * CELL
        val colW = (width - headW) / (rows.maxOf { it.size } - 1)
        var y = top
        for ((r, row) in rows.withIndex()) {
            val pieces = row.drop(1).flatMap { cell -> words(cell).filter { it.width > 0 } }
            val framed = pieces.any { it.tip != null }
            val h = when { !framed -> 16; pieces.all { it.tip != null } -> FRAME + 4; else -> FRAME + 14 }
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

    /**
     * A table of buttons: a row's first cell, a name for a group of them when it has three cells, and the buttons, "name (step → step)" with a ; between two. A row
     * whose first cell is empty belongs to the one above. A button goes where its text links to, else to the recipes of its item.
     */
    fun entries(rows: List<List<String>>, top: Int): Int {
        fun wide(cell: String) = words(cell).sumOf { it.width + it.space } + 2 * CELL
        val headW = rows.maxOf { wide(it[0]) }
        val groupW = rows.filter { it.size > 2 }.maxOfOrNull { wide(it[1]) } ?: 0
        var y = top
        var head = ""
        var headY = top
        rows.forEachIndexed { r, row ->
            if (row[0].isNotEmpty()) head = row[0]
            val at = placed.size
            val left = headW + (if (row.size > 2) groupW else 0) + GAP
            var x = left
            var bottom = y + GAP
            for (entry in row.last().split(";").map { it.trim() }.filter { it.isNotEmpty() }) {
                val name = entry.substringBefore(" (")
                val steps = entry.substringAfter(" (", "").removeSuffix(")")
                val shown = words(name)
                val w = shown.sumOf { it.width + it.space } + 8
                if (x > left && x + w + GAP > width) {
                    x = left
                    bottom += ENTRY_H + GAP
                }
                val link = shown.lastOrNull { it.link != null }?.link
                val tip = if (link == null && steps.isEmpty()) null else MARKS.replace(name, "").trim() + (if (steps.isEmpty()) "" else "\n" + steps.replace(" → ", "\n→ "))
                put(Word(w, 0, link, tip, ENTRY_H) {
                    it.fill(0, 0, w, ENTRY_H, Theme.CARD)
                    it.renderOutline(0, 0, w, ENTRY_H, Theme.CARD_LINE)
                }, x, bottom)
                flow(shown.map { Word(it.width, it.space, draw = it.draw) }, x + 4, bottom + 4, width)
                x += w + GAP
            }
            bottom += ENTRY_H + GAP
            box(at, headW, y, width - headW, bottom - y, Theme.SLOT)
            if (row.size > 2) {
                box(at + 1, headW, y, groupW, bottom - y, Theme.CARD)
                flow(words(row[1], Look(color = Theme.INPUT)), headW + CELL, y + (bottom - y - 8) / 2, width)
            }
            y = bottom
            if (rows.getOrNull(r + 1)?.get(0)?.isEmpty() == true) { fill(headW, y, width - headW, 1, Theme.SLOT_LINE) }
            else {
                fill(0, headY, headW, y - headY, Theme.BAR)
                flow(words(head), (headW - wide(head)) / 2 + CELL, headY + (y - headY - 8) / 2, width)
                fill(0, y, width, 1, Theme.HOVER_LINE)
                headY = y + 1
            }
            y++
        }
        return y + 4
    }

    /**
     * A flowchart: every row is a way from left to right, a cell is a box and arrows join it to the next one. A ^ makes the box above reach down to this row, so
     * ways split and meet; an empty cell lets the arrow pass; a <br> starts a new line. A box takes the colour of its text, and a link in it makes the whole
     * box the link.
     */
    fun steps(rows: List<List<String>>, top: Int): Int {
        class Step(val c: Int, val from: Int, val to: Int, val lines: List<List<Word>>, val color: Int?)
        val columns = rows.maxOf { it.size }
        val steps = (0 until columns).flatMap { c ->
            rows.indices.filter { rows[it].getOrElse(c) { "" }.let { cell -> cell.isNotEmpty() && cell != "^" } }.map { r ->
                val to = (r + 1 until rows.size).firstOrNull { rows[it].getOrNull(c) != "^" } ?: rows.size
                Step(c, r, to - 1, rows[r][c].split("<br>").map { words(it.trim()) }, COLOR.find(rows[r][c])?.let { color(it.groupValues[1]) })
            }
        }
        val wanted = (0 until columns).map { c -> steps.filter { it.c == c }.flatMap { it.lines }.maxOfOrNull { line -> line.sumOf { it.width + it.space } } ?: 0 }
        val widths = share(wanted, width - columns * 2 * CELL - (columns - 1) * ARROW)
        val gap = Math.min(2 * ARROW, (width - widths.sum() - columns * 2 * CELL) / Math.max(1, columns - 1))
        val lefts = (0 until columns).map { c -> widths.take(c).sum() + c * (2 * CELL + gap) }
        /** The height of a box's text, by setting it and taking it away again. */
        val heights = steps.associateWith { step ->
            val at = placed.size
            step.lines.fold(0) { y, line -> flow(line, 0, y, widths[step.c]) }.also { placed.subList(at, placed.size).clear() }
        }
        val bottoms = IntArray(rows.size)
        fun topOf(r: Int) = if (r == 0) top else bottoms[r - 1] + GAP
        for (r in rows.indices) {
            bottoms[r] = Math.max(topOf(r) + 18, steps.filter { it.to == r }.maxOfOrNull { topOf(it.from) + heights[it]!! + 6 } ?: 0)
        }
        val arrows = rows.indices.flatMap { r -> steps.filter { r in it.from..it.to }.zipWithNext { a, b -> (a to b) to r } }.groupBy({ it.first }, { it.second })
        for ((ends, at) in arrows) {
            val x = lefts[ends.first.c] + widths[ends.first.c] + 2 * CELL
            val w = lefts[ends.second.c] - x
            put(Word(w, 0, height = 7) {
                it.fill(0, 3, w - 2, 4, Theme.MUTED)
                for (n in 0..3) it.fill(w - 5 + n, n, w - 4 + n, 7 - n, Theme.MUTED)
            }, x, (topOf(at.first()) + bottoms[at.last()]) / 2 - 3)
        }
        for (step in steps) {
            val y = topOf(step.from)
            val w = widths[step.c] + 2 * CELL
            val h = bottoms[step.to] - y
            val link = step.lines.flatten().firstNotNullOfOrNull { word -> word.link?.takeIf { !it.startsWith(ITEM_LINK) } }
            put(Word(w, 0, link, height = h) {
                it.fill(0, 0, w, h, if (step.color != null) Theme.alpha(step.color, 0x28) else Theme.CARD)
                it.renderOutline(0, 0, w, h, step.color ?: Theme.CARD_LINE)
            }, lefts[step.c], y)
            step.lines.fold(y + (h - heights[step]!!) / 2 + 2) { at, line ->
                flow(if (link == null) line else line.map { Word(it.width, it.space, tip = it.tip, height = it.height, draw = it.draw) },
                    lefts[step.c] + CELL, at, widths[step.c])
            }
        }
        return bottoms.last() + 6
    }

    /**
     * A flowchart with arrows in every direction. A row is a box: its place "x,y" (y goes up), its text, the places its arrows go to, and its tooltip. A * in front
     * of an arrow's place makes it part of the main way, a ? one that can be left out, and ~0.3 behind it bends it. A box takes the colour of its text, and a
     * link or an item in it makes the whole box the link. A chart too wide for the page is drawn smaller.
     */
    fun map(rows: List<List<String>>, top: Int): Int {
        class Spot(val row: List<String>) {
            val x = row[0].substringBefore(',').toFloat()
            val y = -row[0].substringAfter(',').toFloat()
            val texts = row[1].split("<br>").map { words(it.trim()) }
            val color = COLOR.find(row[1])?.let { color(it.groupValues[1]) }
        }
        val spots = rows.map(::Spot)
        val boxW = spots.maxOf { spot -> spot.texts.maxOf { text -> runs(text).maxOf { run -> run.sumOf { it.width } } } }.coerceAtLeast(SPOT_W) + 2 * GAP
        val lines = spots.associateWith { spot -> spot.texts.flatMap { broken(it, boxW - 2 * GAP) } }
        fun high(spot: Spot) = lines[spot]!!.size * LINE_H + 4
        val pairs = spots.flatMapIndexed { i, a -> spots.drop(i + 1).map { a to it } }
        /** How far apart two places are, so that no two boxes touch and an arrow fits between them. */
        val side = pairs.filter { (a, b) -> Math.abs(a.y - b.y) < 0.5f && a.x != b.x }.minOfOrNull { (a, b) -> Math.abs(a.x - b.x) }?.coerceIn(0.5f, 1f) ?: 1f
        val span = spots.maxOf { it.x } - spots.minOf { it.x }
        val least = (boxW + 2 * ARROW) / side
        val dx = if (span > 0) ((width - boxW) / span).coerceIn(least, least * 1.3f) else least
        val dy = pairs.filter { (a, b) -> Math.abs(a.x - b.x) * dx < boxW && a.y != b.y }
            .maxOfOrNull { (a, b) -> ((high(a) + high(b)) / 2 + 2 * ARROW) / Math.abs(a.y - b.y) } ?: (4f * LINE_H)
        val first = spots.minOf { it.x }
        val rise = spots.minOf { it.y * dy - high(it) / 2 }
        fun middle(spot: Spot) = Vec2((spot.x - first) * dx + boxW / 2, spot.y * dy - rise)
        fun covers(spot: Spot, at: Vec2) = Math.abs(at.x - middle(spot).x) <= boxW / 2 + 1 && Math.abs(at.y - middle(spot).y) <= high(spot) / 2 + 1
        val arrows = spots.flatMap { from ->
            from.row.getOrElse(2) { "" }.split(' ').filter { it.isNotEmpty() }.mapNotNull { way ->
                val to = spots.firstOrNull { it.row[0] == way.trimStart('*', '?').substringBefore('~') } ?: return@mapNotNull null
                val a = middle(from)
                val b = middle(to)
                val bend = way.substringAfter('~', "0").toFloat()
                val over = Vec2((a.x + b.x) / 2 + (b.y - a.y) * bend, (a.y + b.y) / 2 - (b.x - a.x) * bend)
                val pieces = Math.max(8, (Math.hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()) / 2).toInt())
                val line = (0..pieces).map { it / pieces.toFloat() }.map { t ->
                    Vec2((1 - t) * (1 - t) * a.x + 2 * t * (1 - t) * over.x + t * t * b.x, (1 - t) * (1 - t) * a.y + 2 * t * (1 - t) * over.y + t * t * b.y)
                }.filter { !covers(from, it) && !covers(to, it) }
                if (line.size < 2) null else way to (if (bend == 0f && way[0] != '?') listOf(line.first(), line.last()) else line)
            }
        }
        /** Bent arrows reach out past the boxes. */
        val ends = arrows.flatMap { it.second }
        val left = Math.min(0f, ends.minOfOrNull { it.x } ?: 0f)
        val over = Math.min(0f, ends.minOfOrNull { it.y } ?: 0f)
        val scale = Math.min(1f, width / (Math.max(span * dx + boxW, ends.maxOfOrNull { it.x } ?: 0f) - left))
        val deep = Math.round(Math.max(spots.maxOf { middle(it).y + high(it) / 2 }, ends.maxOfOrNull { it.y } ?: 0f) - over)
        put(Word(0, 0, height = deep) { g ->
            g.pose().translate(-left, -over, 0f)
            for ((way, line) in arrows) {
                val color = if (way[0] == '*') Theme.TEXT else Theme.HOVER_LINE
                val half = if (way[0] == '*') 1f else 0.6f
                if (way[0] == '?') { line.chunked(4).forEach { stroke(g, it.take(3), half, color) } }
                else { stroke(g, line, half, color) }
                head(g, line[line.size - 2], line.last(), color)
            }
        }, 0, top, scale)
        for (spot in spots) {
            val h = high(spot)
            val at = middle(spot)
            val words = lines[spot]!!.flatten()
            val linked = words.firstOrNull { it.link != null }
            val x = Math.round((at.x - left - boxW / 2) * scale)
            val y = top + Math.round((at.y - over - h / 2) * scale)
            put(Word(boxW, 0, linked?.link, spot.row.getOrNull(3)?.ifEmpty { null }?.replace("<br>", "\n") ?: linked?.tip, h) { g ->
                g.fill(0, 0, boxW, h, Theme.CARD)
                if (spot.color != null) g.fill(0, 0, boxW, h, Theme.alpha(spot.color, 0x28))
                g.renderOutline(0, 0, boxW, h, spot.color ?: Theme.CARD_LINE)
                lines[spot]!!.forEachIndexed { n, line ->
                    var from = (boxW - line.sumOf { it.width + it.space } + line.last().space) / 2
                    for (word in line) {
                        g.at(from, 4 + n * LINE_H, 1f) { word.draw(g) }
                        from += word.width + word.space
                    }
                }
            }, x, y, scale)
        }
        return top + Math.round(deep * scale) + 8
    }

    /** What columns that want those widths get: when it is too much for the room, the narrow ones get theirs and the others share the rest. */
    fun share(wanted: List<Int>, room: Int): IntArray {
        val widths = IntArray(wanted.size)
        var left = room
        wanted.withIndex().sortedBy { it.value }.forEachIndexed { n, (c, want) ->
            widths[c] = Math.min(want, left / (wanted.size - n))
            left -= widths[c]
        }
        return widths
    }

    /** Draws the part of the page between top and bottom. A click on a link, a tick box, an item or a filter goes to [follow]. */
    fun draw(k: Kit, x: Int, y: Int, top: Int, bottom: Int, follow: (String) -> Unit) {
        for (p in placed) {
            val px = x + p.x
            val py = y + p.y + (top - y - p.from).coerceIn(0, p.slide)
            val w = Math.round(p.word.width * p.scale)
            val h = Math.round(p.word.height * p.scale)
            if (py + h < top || py > bottom) continue
            val link = p.word.link
            k.g.layer(p.front) {
                k.g.at(px, py, p.scale) { p.word.draw(k.g) }
                if (link != null && k.hit(px, py - 1, w, h + 2) { follow(link) }) {
                    if (p.word.height == FRAME) { k.g.renderOutline(px, py, w, h, Theme.TEXT) }
                    else if (p.word.height > 9) { Theme.hoverBox(k.g, px, py, w, h) }
                    else { k.g.fill(px, py + h, px + w, py + h + 1, Theme.INPUT) }
                }
            }
            if (p.word.tip != null && k.hover(px, py, w, h)) {
                k.tooltip = listOf(Component.literal(p.word.tip + (if (link?.startsWith(ITEM_LINK) == true) "\n" + tr("notes.item_click") else "")))
            }
        }
    }

    /**
     * A plain table. Cells that say the same as the row above, from the first column on, and a first cell left empty join up with it, so a group is named once; its
     * name and the headings stay in view while the page scrolls. A <br> starts a new line, and a {green} in front of the first cell colours the whole row.
     * The [rule] under the headings says how a column is drawn: ---, ---: with its text to the right, or === with a bar after it.
     */
    class Table(val page: ClientNoteText, val all: List<List<String>>, val rule: List<String>) {
        val tints = all.map { row -> COLORS.keys.firstOrNull { row[0].startsWith("{$it} ") } }
        val texts = all.mapIndexed { r, row -> row.map { it.removePrefix("{${tints[r]}} ") } }
        val columns = all.maxOf { it.size }

        fun barred(c: Int) = "=" in rule.getOrElse(c) { "" }
        fun wide(line: List<Word>) = line.sumOf { it.width + it.space }

        /** The numbers of a cell: one, or the two ends of a range. */
        fun numbers(cell: String) = NUMBER.findAll(MARKS.replace(cell, "").replace(",", "")).map { it.value.toDouble() }.take(2).toList()

        fun draw(shown: List<List<String>>, top: Int): Int {
            val rows = shown.map { all.indexOf(it) }
            val words = texts.map { row -> row.map { cell -> cell.split("<br>").map { words(it.trim()) } } }
            val textW = (0 until columns).map { c -> (words.drop(1).maxOfOrNull { row -> row.getOrNull(c)?.maxOf(::wide) ?: 0 }) ?: 0 }
            val widths = page.share((0 until columns).map { c -> Math.max(words[0].getOrNull(c)?.maxOf(::wide) ?: 0, textW[c] + (if (barred(c)) CELL + BAR_W else 0)) },
                page.width - columns * 2 * CELL)
            val left = widths.runningFold(0) { x, w -> x + w + 2 * CELL }
            val most = (0 until columns).map { c -> texts.drop(1).flatMap { numbers(it.getOrElse(c) { "" }) } }
            // How many cells of each row join up with the row above.
            val joined = rows.indices.map { r ->
                val row = texts[rows[r]]
                val above = texts[rows[Math.max(0, r - 1)]]
                if (r < 2 || columns < 2 || row[0].isNotEmpty() && row[0] != above[0]) 0
                    else 1 + (1 until row.size - 1).takeWhile { row[it].isNotEmpty() && row[it] == above.getOrNull(it) && rule.getOrElse(it) { "" }.all { mark -> mark == '-' } }.size
            }
            val fills = IntArray(columns)
            val tops = ArrayList<Int>()
            var y = top
            for ((r, n) in rows.withIndex()) {
                val at = page.placed.size
                var bottom = y + LINE_H
                tops.add(y)
                for (c in joined[r] until words[n].size) {
                    val first = page.placed.size
                    val x = left[c] + CELL
                    bottom = Math.max(bottom, words[n][c].fold(y + 4) { lineY, line ->
                        val room = when { barred(c) && r > 0 -> textW[c]; rule.getOrElse(c) { "" }.endsWith(":") -> widths[c]; else -> 0 }
                        page.flow(line, x + Math.max(0, Math.min(room, widths[c]) - wide(line)), lineY, widths[c])
                    })
                    val ends = numbers(texts[n][c])
                    val barW = widths[c] - textW[c] - CELL
                    if (r > 0 && barred(c) && ends.isNotEmpty() && barW > 0) {
                        val low = Math.min(0.0, most[c].min())
                        fun across(value: Double) = Math.round(barW * (value - low) / Math.max(EPS, most[c].max() - low)).toInt()
                        val from = if (ends.size > 1) across(ends[0]) else across(0.0)
                        val to = Math.max(from + 1, across(ends.last()))
                        val color = COLOR.find(texts[n][c])?.let { color(it.groupValues[1]) } ?: Theme.INPUT
                        page.put(Word(barW, 0) {
                            it.fill(0, 0, barW, 9, Theme.alpha(Theme.MUTED, 0x18))
                            it.fill(from, 0, to, 9, Theme.alpha(color, 0x60))
                            it.fill(from, 7, to, 9, color)
                        }, x + textW[c] + CELL, y + 3)
                    }
                    for (word in page.placed.drop(first)) word.from = y
                }
                bottom += 2
                val fill = when { r == 0 -> Theme.BAR; r % 2 == 0 -> Theme.CARD; else -> Theme.SLOT }
                fills.fill(fill, joined[r])
                COLORS[tints[n]]?.let { page.box(at, left[joined[r]], y, left.last() - left[joined[r]], bottom - y, Theme.alpha(it, 0x38)) }
                page.box(at, left[joined[r]], y, left.last() - left[joined[r]], bottom - y, fill)
                for (c in 0 until joined[r]) page.box(at, left[c], y, left[c + 1] - left[c], bottom - y, fills[c])
                val under = joined.getOrElse(r + 1) { 0 }
                page.fill(left[under], bottom - 1, left.last() - left[under], 1, if (under == 0 && r > 0 && joined.any { it > 0 }) Theme.HOVER_LINE else Theme.SLOT_LINE)
                y = bottom
            }
            tops.add(y)
            stay(top, tops, joined, left)
            return y + 4
        }

        /** Lets the headings and the names of groups follow the page down, as far as the table and the group go. */
        fun stay(top: Int, tops: List<Int>, joined: List<Int>, left: List<Int>) {
            val inside = page.placed.filter { it.y >= top }
            val head = inside.filter { it.y < tops[1] }
            for (p in inside - head.toSet()) {
                val c = left.indexOfLast { it <= p.x }
                val r = tops.indexOf(p.from)
                if (r < 1 || c >= columns) continue
                p.slide = tops[r + 1 + (r + 1 until joined.size).takeWhile { joined[it] > c }.size] - tops[r + 1]
                p.from -= tops[1] - top
                p.front = 170f
            }
            for (p in head) {
                p.from = top
                p.slide = tops.last() - tops[1]
                p.front = 340f
            }
            // Drawn last, so over the rows they pass.
            val over = inside.filter { it.slide > 0 && it !in head } + head
            page.placed.removeAll(over.toSet())
            page.placed.addAll(over)
        }

        companion object {
            /** The longest bar in a cell. */
            const val BAR_W = 60
            val RULE = Regex("[|: =-]*[-=][|: =-]*")
            val NUMBER = Regex("-?\\d+(\\.\\d+)?")

            fun cells(row: String) = row.removePrefix("|").removeSuffix("|").split("|").map { it.trim() }
        }
    }

    /** A table drawn as a graph. */
    class Graph(val page: ClientNoteText, val rows: List<List<String>>) {
        val heads = rows[0]

        /** The colour typed in a column's heading, else its tier's, else one of its own. */
        fun color(c: Int) = COLOR.find(heads[c])?.let { color(it.groupValues[1]) } ?: Symbols.tier(heads[c].trim(':'))?.let(Theme::tier)
            ?: listOf(Theme.INPUT, Theme.OUTPUT, Theme.POWER, Theme.MODULE)[(c - 1) % 4]

        fun wide(words: List<Word>) = words.sumOf { it.width + it.space }

        /** The cell's text for a tooltip, with a tier's name in place of its label. */
        fun shown(cell: String) = MARKS.replace(Regex(":([a-z]+):").replace(cell) { m -> Symbols.tier(m.groupValues[1])?.name ?: "" }, "").trim()

        /** Sets words with their middle at x, smaller when they are wider than the room. */
        fun centred(words: List<Word>, x: Int, y: Int, room: Int) {
            if (words.isEmpty()) return
            val scale = Math.min(1f, room.toFloat() / wide(words))
            page.flow(words, x - Math.round(wide(words) * scale / 2), y + Math.round(4.5f * (1 - scale)), page.width, scale)
        }

        /** A row per thing and a column per stage: a cell with an x is filled, one with other text is filled with that in it, and filled neighbours join up. */
        fun grid(top: Int): Int {
            val names = rows.map { words(it[0]) }
            val left = names.maxOf(::wide) + 2 * CELL
            val w = Math.max(12, (page.width - left) / (heads.size - 1))
            rows.forEachIndexed { r, row ->
                val y = top + r * ROW_H
                page.fill(0, y, left + w * (heads.size - 1), ROW_H, when { r == 0 -> Theme.BAR; r % 2 == 0 -> Theme.CARD; else -> Theme.SLOT })
                page.flow(names[r], CELL, y + 4, page.width)
                for (c in 1 until Math.min(row.size, heads.size)) {
                    if (row[c].isEmpty()) continue
                    val x = left + (c - 1) * w
                    if (r > 0) {
                        val to = if (row.getOrNull(c + 1).isNullOrEmpty()) w - 1 else w
                        val tip = shown(row[0]) + "\n" + shown(heads[c]) + (if (row[c] == "x") "" else ": " + shown(row[c]))
                        page.put(Word(to, 0, tip = tip, height = ROW_H - 4) {
                            it.fill(0, 0, to, ROW_H - 4, Theme.alpha(color(c), 0x60))
                            it.fill(0, ROW_H - 6, to, ROW_H - 4, color(c))
                        }, x, y + 2)
                    }
                    if (row[c] != "x") centred(words(row[c]), x + w / 2, y + (if (r == 0) 4 else 3), w - 4)
                }
            }
            return top + rows.size * ROW_H + 4
        }

        /**
         * A row per thing: a bar as long as its number against the biggest, in the colour of the row's text, then the number and the heading.
         * What further columns add goes on the end of the bar and of the text, in the column's colour.
         */
        fun bars(top: Int): Int {
            val things = rows.drop(1)
            val names = things.map { words(it[0]) }
            val values = things.map { row -> (1 until heads.size).map { NUMBER.find(row.getOrElse(it) { "" }.replace(",", ""))?.value?.toDouble() ?: 0.0 } }
            val texts = things.map { row ->
                listOf(plain(shown(row.getOrElse(1) { "" }) + " " + shown(heads[1]), Look(color = Theme.MUTED), CELL)) +
                    (2 until heads.size).filter { !row.getOrNull(it).isNullOrEmpty() }.flatMap { c -> words(row[c] + " " + heads[c], Look(color = color(c))) + plain("", Look(), CELL) }
            }
            val left = names.maxOf(::wide) + 2 * CELL
            val room = Math.min(BARS_W, page.width - left - texts.maxOf(::wide) - CELL)
            things.forEachIndexed { r, row ->
                val y = top + r * ROW_H
                val tip = shown(row[0]) + (1 until Math.min(row.size, heads.size)).joinToString("") { "\n" + shown(row[it]) + " " + shown(heads[it]) }
                page.fill(0, y, left + room + texts.maxOf(::wide) + CELL, ROW_H, if (r % 2 == 0) Theme.CARD else Theme.SLOT)
                page.flow(names[r], CELL, y + 4, page.width)
                var x = left
                values[r].forEachIndexed { i, value ->
                    val w = Math.round(room * value / Math.max(EPS, values.maxOf { it.sum() })).toInt().coerceAtLeast(if (i == 0) 2 else 0)
                    val color = if (i > 0) color(i + 1) else COLOR.find(row[0])?.let { color(it.groupValues[1]) } ?: Theme.INPUT
                    page.put(Word(w, 0, tip = tip, height = ROW_H - 6) {
                        it.fill(0, 0, w, ROW_H - 6, Theme.alpha(color, 0x60))
                        it.fill(0, ROW_H - 8, w, ROW_H - 6, color)
                    }, x, y + 3)
                    x += w
                }
                page.flow(texts[r], x + CELL, y + 4, page.width)
            }
            return top + things.size * ROW_H + 4
        }

        /** A row per point along the bottom and a column per line. A row without a name is a point between two others. */
        fun line(top: Int): Int {
            val points = rows.drop(1)
            val values = (1 until heads.size).map { c -> points.map { NUMBER.find(it.getOrElse(c) { "" })?.value?.toDouble() ?: 0.0 } }
            val unit = NUMBER.replace(points[0].getOrElse(1) { "" }, "")
            val high = values.maxOf { it.max() }.let { if (it > 0) it else 1.0 }
            val step = step(high)
            val marks = (0..Math.ceil(high / step - EPS).toInt()).map {
                plain(fmt("%.6f", it * step).trimEnd('0').trimEnd('.') + unit, Look(color = Theme.MUTED), 0)
            }
            var y = top
            if (heads.size > 2) {
                val key = (1 until heads.size).flatMap { c -> listOf(Word(9, 5) { it.fill(0, 3, 9, 5, color(c)) }) + words(heads[c]) + plain("", Look(), 14) }
                y = page.flow(key, 0, y, page.width) + 4
            }
            y += 4
            marks.forEachIndexed { i, mark ->
                val at = y + PLOT_H - PLOT_H * i / (marks.size - 1)
                page.put(mark, marks.maxOf { it.width } - mark.width, at - 4)
                page.fill(marks.maxOf { it.width } + 6, at, page.width - marks.maxOf { it.width } - 6, 1, Theme.LINE)
            }
            val left = marks.maxOf { it.width } + 24
            val gap = (page.width - left - 24).toFloat() / (points.size - 1)
            val named = points.indices.filter { points[it][0].isNotEmpty() }
            val room = (named.zipWithNext { a, b -> b - a }.minOrNull() ?: 1) * gap
            values.forEachIndexed { c, line ->
                val curve = curve(line).mapIndexed { i, v -> Vec2(i * gap / STEPS, (PLOT_H * (1 - v / (step * (marks.size - 1)))).toFloat()) }
                page.put(Word(page.width - left, 0, height = PLOT_H) { stroke(it, curve, 0.8f, color(c + 1)) }, left, y)
            }
            for (i in named) {
                val x = left + Math.round(i * gap)
                val tip = shown(points[i][0]) + (1 until heads.size).joinToString("") { "\n" + shown(heads[it]) + ": " + shown(points[i].getOrElse(it) { "" }) }
                page.fill(x, y + PLOT_H, 1, 3, Theme.HOVER_LINE)
                centred(words(points[i][0]), x, y + PLOT_H + 7, room.toInt() - 4)
                page.put(Word(room.toInt(), 0, tip = tip, height = PLOT_H) {}, x - room.toInt() / 2, y)
            }
            return y + PLOT_H + 24
        }

        /** [STEPS] values from each point to the next, on a smooth line that never swings past a point. */
        fun curve(v: List<Double>): List<Double> {
            val d = v.zipWithNext { a, b -> b - a }
            val slope = v.indices.map { i ->
                when {
                    i == 0 -> d.first()
                    i == d.size -> d.last()
                    d[i - 1] * d[i] <= 0 -> 0.0
                    else -> 2 * d[i - 1] * d[i] / (d[i - 1] + d[i])
                }
            }
            return d.indices.flatMap { i ->
                (0 until STEPS).map { s ->
                    val t = s / STEPS.toDouble()
                    v[i] + t * (slope[i] + t * (3 * d[i] - 2 * slope[i] - slope[i + 1] + t * (slope[i] + slope[i + 1] - 2 * d[i])))
                }
            } + v.last()
        }

        companion object {
            const val ROW_H = 16
            const val PLOT_H = 130
            /** The longest bar. */
            const val BARS_W = 360
            /** Pieces of a smooth line from one point to the next. */
            const val STEPS = 12
            val NUMBER = Regex("\\d+(\\.\\d+)?")
            /** A round number that goes into [high] five times at most, for the lines across a graph. */
            fun step(high: Double) = Math.pow(10.0, Math.floor(Math.log10(high))).let { ten -> listOf(0.2, 0.5, 1.0, 2.0).map { it * ten }.first { high / it <= 5 + EPS } }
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
        /** A link that opens a tool: "open:veins", "open:ores:iron", "open:power:hv:nitrobenzene" (the ore, and the tier and fuel, can be left out). */
        const val OPEN = "open:"
        const val VEINS = "open:veins"
        /** A filter's tiles: the least width, the room between two, and a picture's box with the room after it. */
        const val TILE_W = 66
        const val GAP = 4
        const val ICON = 14
        /** The frame round an item of a chart. */
        const val FRAME = 22
        const val CHART = "chart:"
        /** The line over a table of buttons, a button's height, and its text: "name (step → step)", the steps for its tooltip. */
        const val ENTRIES = "buttons:"
        const val ENTRY_H = 16
        /** The line over a flowchart, and the least length of its arrows. */
        const val FLOW = "flow:"
        /** The line over a flowchart of placed boxes, and the least room for a box's text. */
        const val MAP = "map:"
        const val SPOT_W = 64
        /** The line over a graph: this and grid, bars or line. */
        const val GRAPH = "graph:"
        const val ARROW = 12
        /** The line over a table with a filter, and over one with buttons that shows no rows until one is picked. */
        const val FILTERS = "filter:"
        const val PICKER = "pick:"
        val COLOR = Regex("\\{(#[0-9A-Fa-f]{6}|[a-z]+) ")
        /** What is typed but not shown as text: :symbols:, and the marks for bold and colour. */
        val MARKS = Regex(":[a-z0-9_./-]+(:[a-z0-9_./-]+)?:|\\*\\*|\\{(#[0-9A-Fa-f]{6}|[a-z]+) |}")
        val HEADING = Regex("(#{1,4}) +(.*)")
        val ITEM = Regex("( *)([-*]|\\d+\\.) +(\\[[ xX]] )?(.*)")
        val RULE = Regex("-{3,}\\s*")
        val PICTURE = Regex("!\\[[^\\]]*]\\(([^)\\s]+)\\)")
        val WORD = Regex("(\\S*)(\\s*)")
        /** In order: \escaped, `code`, **bold**, ~~struck~~, *italic*, ![picture](file), [text](link), {colour text}, :symbol:, a web address. */
        val INLINE = Regex("\\\\([\\\\*_`\\[{:~|])|`([^`]+)`|\\*\\*(.+?)\\*\\*|~~(.+?)~~|(?<![\\w*])\\*(?![ *])(.+?)\\*(?![\\w*])|!\\[[^\\]]*]\\(([^)\\s]+)\\)" +
            "|\\[([^\\]]+)]\\(([^)\\s]+)\\)|\\{(#[0-9A-Fa-f]{6}|[a-z]+) ([^{}]+)}|:([a-z0-9_./-]+(?::[a-z0-9_./-]+)?):|https?://[^\\s)]+")
        val COLORS = mapOf("red" to Theme.PROBLEM, "orange" to Theme.OUTPUT, "yellow" to Theme.WIRE_POWER, "green" to Theme.POWER, "blue" to Theme.INPUT,
            "purple" to Theme.VOIDED, "grey" to Theme.MUTED)
        fun color(name: String): Int? = if (name.startsWith("#")) name.substring(1).toInt(16) or 0xFF000000.toInt() else COLORS[name]

        /** A line through those points, as thick as twice [half]. */
        fun stroke(g: GuiGraphics, points: List<Vec2>, half: Float, color: Int) {
            for ((a, b) in points.zipWithNext()) {
                val long = Math.hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()).toFloat()
                val nx = (b.y - a.y) / long * half
                val ny = (b.x - a.x) / long * half
                quad(g, color, a.x + nx, a.y - ny, a.x - nx, a.y + ny, b.x - nx, b.y + ny, b.x + nx, b.y - ny)
            }
        }

        /** The head of an arrow that comes from [from] and ends at [to]. */
        fun head(g: GuiGraphics, from: Vec2, to: Vec2, color: Int) {
            val long = Math.hypot((to.x - from.x).toDouble(), (to.y - from.y).toDouble()).toFloat()
            val dx = (to.x - from.x) / long
            val dy = (to.y - from.y) / long
            val x = to.x - dx * 6
            val y = to.y - dy * 6
            quad(g, color, x + dy * 3.5f, y - dx * 3.5f, x - dy * 3.5f, y + dx * 3.5f, to.x, to.y, to.x, to.y)
        }

        fun quad(g: GuiGraphics, color: Int, vararg at: Float) {
            val to = g.bufferSource().getBuffer(RenderType.gui())
            for (i in at.indices step 2) to.vertex(g.pose().last().pose(), at[i], at[i + 1], 0f).color(color).endVertex()
        }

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
