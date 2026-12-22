package com.gregsheet.client
import com.google.gson.*
import com.gregsheet.client.ClientGui.BoardFont.Formula as Letters
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.client.ClientTierLabels.bright
import com.gregsheet.client.ClientTierLabels.light
import com.gregsheet.client.ClientTierLabels.mix
import com.gregsheet.client.ClientWeb.obj
import com.gregsheet.compat.CompatPipes
import com.gregsheet.core.*
import com.gregsheet.core.FormulaDesign.*
import java.awt.Color
import kotlin.math.ceil
import kotlin.math.max
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
/**
 * The chemical formula on a tile, in the design picked in Settings (Formulas). The web board draws the same designs in draw.js, from what [json] tells it.
 * The letters have their colour in their style: the Dark Mode Everywhere mod makes dark text light, but not that.
 */
object ClientFormulas {
    /** Text sizes, as a part of the font's: in a box, and without one. */
    const val BOXED = 0.62f
    const val PLAIN_SIZE = 0.695f
    val known = HashMap<Pair<StackType, ResourceLocation?>, Formula>()
    val texts = HashMap<Pair<String, Int>, Component>()

    fun of(stack: Stack) = known.getOrPut(stack.type to stack.id) {
        Formula(CompatPipes.formula(stack), ClientRender.Ingredients.color(stack) ?: CompatPipes.materialColor(stack) ?: Theme.FORMULA)
    }
    fun letters(text: String, color: Int) = texts.getOrPut(text to color) { Component.literal(text).withStyle { it.withFont(Letters.NAME).withColor(color) } }

    /** As light text on the dark board can be told apart; the colours of the letters most often seen are close to those of molecule models. */
    val ELEMENT_COLORS = ("H E8E8EC C A2A5B0 N 7F9BFF O FF7068 F B4E07A Cl 7FDB6E Br C9705A I B07AE0 S EBD350 P FFA24D Si E0C09A B F0B0A8 Na B48CF0 K A07AE8 " +
        "Li D09AF5 Ca 8FD9A0 Mg A8E05A Al BFC4CF Ti B7BEC9 V 9FB0C0 Cr 9FB2E0 Mn B79AD6 Fe E8935A Co F090A0 Ni 78D08A Cu E09A5A Zn 9AA0D0 As C79AE8 Ag D5D8DE " +
        "Sn 8FAFB5 Sb B58ACB Ba 6FCB7A W 6FB2E0 Pt D5D5E8 Au FFD24D Hg C3C3DC Pb 8E94A3 U 6FB0FF Ar 6FD8E8 He CFF5F5").split(" ").chunked(2)
        .associate { (element, color) -> element to color.toInt(16) }
    /** Rare and made-up elements get a colour from their letters, always the same one. */
    fun elementColor(element: String) = element.substringBefore('-').let { ELEMENT_COLORS[it] ?: Color.HSBtoRGB(it.hashCode() * 0.618f, 0.45f, 0.9f) }

    /** A formula as GregTech writes it, "C₆H₄(CH₃)₂", and the colour of what it stands for. */
    class Formula(val text: String, val color: Int) {
        /** Each element with its digits, in its own colour; brackets and signs are grey. */
        val parts = PART.findAll(text).map { it.value to if (it.value[0].isUpperCase()) elementColor(it.groupValues[1]) else Theme.MUTED }.toList()
        /** What stays together where a line breaks: C₆, H₄ and (CH₃)₂. */
        val groups = ArrayList<String>()
        /** How many of each element it holds: 8 C and 10 H. */
        val atoms: List<Pair<String, Long>>
        /** Its colour as a letter, light enough for a dark tile, and what can be read on a square of the colour itself. */
        val ownColor = bright(mix(Color(color), 0.7f, Color.WHITE)).rgb
        val inkColor = if (light(Color(color)) >= 140) 0x1C1206 else 0xFFFFFF

        init {
            var depth = 0
            for ((part, _) in parts) {
                if (depth == 0) { groups.add(part) }
                else { groups[groups.lastIndex] += part }
                if (part[0] in "([") { depth++ }
                else if (part[0] in ")]" && depth > 0) { depth-- }
            }
            // A bracket's number stands after it, so this goes from the end; the last of [times] is what the open brackets multiply by.
            val times = arrayListOf(1L)
            val counts = LinkedHashMap<String, Long>()
            for (part in PART.findAll(text).toList().asReversed()) {
                val n = times.last() * (part.groupValues[2].takeIf { it.isNotEmpty() }?.fold(0L) { n, digit -> n * 10 + (digit - '₀') } ?: 1L)
                when {
                    part.value[0] in ")]" -> times.add(n)
                    part.value[0] in "([" -> if (times.size > 1) times.removeAt(times.lastIndex)
                    part.value[0].isUpperCase() -> counts.merge(part.groupValues[1], n, Long::plus)
                }
            }
            atoms = counts.toList().asReversed()
        }

        val boxes get() = atoms.map { (element, n) -> element + if (n == 1L) "" else n.toString().map { '₀' + (it - '0') }.joinToString("") }

        /** Its text in the colours of the design. */
        fun shown(design: FormulaDesign): Component = when (design) {
            OWN_COLOR -> letters(text, ownColor)
            ELEMENTS, SHARES -> Component.empty().also { for ((part, color) in parts) it.append(letters(part, color)) }
            else -> letters(text, Theme.FORMULA)
        }

        companion object { val PART = Regex("([)\\]]|[A-Z][a-z]*(?:-\\d+)?)([₀-₉]*)|.") }
    }

    fun width(graphics: GuiGraphics, text: Component, size: Float) = font.width(text) * ClientGui.crisp(graphics, size)
    /** Letters that stand on the line [base]. */
    fun write(graphics: GuiGraphics, text: Component, x: Float, base: Float, size: Float) {
        val scale = ClientGui.crisp(graphics, size)
        graphics.at(x, base - 7 * scale, scale) { graphics.drawString(font, text, 0, 0, -1, false) }
    }

    /** How wide its chip is; 0 without a formula. */
    fun chipW(graphics: GuiGraphics, text: Component) = if (font.width(text) == 0) 0 else ceil(width(graphics, text, BOXED)).toInt() + 5
    /** Draws it as a small chip in its own colour, 9 high, with its corner pixels cut like a tile's. */
    fun chip(graphics: GuiGraphics, text: Component, x: Int, y: Int) {
        val right = x + chipW(graphics, text)
        val fill = text.style.color!!.value.let { Theme.alpha(it, if (it == Theme.FORMULA and 0xFFFFFF) 0x26 else 0x40) }
        graphics.fill(x + 1, y, right - 1, y + 9, fill)
        graphics.fill(x, y + 1, x + 1, y + 8, fill)
        graphics.fill(right - 1, y + 1, right, y + 8, fill)
        write(graphics, text, x + 2.5f, y + 6.6f, BOXED)
    }

    /** A tooltip's formula, in the design's colours, has a chip only where the tiles have a box too. */
    val inChip get() = CoreStorage.formulas !in setOf(PLAIN, NAME, ELEMENTS, SHARES)
    fun tipW(graphics: GuiGraphics, part: Component) = if (inChip) chipW(graphics, part) else ceil(width(graphics, part, PLAIN_SIZE)).toInt()
    fun drawTip(graphics: GuiGraphics, part: Component, x: Int, y: Int) {
        if (inChip) { chip(graphics, part, x, y) }
        else { write(graphics, part, x.toFloat(), y + 7f, PLAIN_SIZE) }
    }

    /** The formula of one tile. [top] and [bottom] are how much of its two lines is taken, from the icon on. */
    class Tile(val graphics: GuiGraphics, val stack: Stack, val t: Box, val iconLeft: Toggle, val top: Int, val bottom: Int,
        val design: FormulaDesign = CoreStorage.formulas) {
        val formula = of(stack)
        /** Where its lines are counted from: a source's tile is higher than a slot's. */
        val textY = t.y + (t.height - 24) / 2

        fun draw() {
            if (formula.text.isEmpty()) return
            if (design == SHARES) shares()
            when (design) {
                PICTURE -> if (!onPicture()) place(PLAIN)
                BOXES -> if (formula.atoms.isEmpty() || !place(BOXES)) place(CHIP)
                else -> place(design)
            }
        }

        /** Puts it at the far end of the first line with room for it: the rate's, for Beside the Name the name's. With no room it is only in the tooltip. */
        fun place(look: FormulaDesign): Boolean {
            val text = formula.shown(look)
            val boxes = if (look == BOXES) formula.boxes.map { letters(it, Theme.FORMULA) } else listOf()
            val w = when (look) {
                CHIP, OWN_COLOR -> chipW(graphics, text)
                TAB -> chipW(graphics, text) + 1
                BOXES -> ceil(boxes.sumOf { width(graphics, it, BOXED) + 3.25 }).toInt()
                else -> ceil(width(graphics, text, PLAIN_SIZE)).toInt()
            }
            val margin = if (look == TAB) 0 else 3
            val lines = listOf(Side.INPUT to top, Side.OUTPUT to bottom)
            val upper = (if (look == NAME) lines.asReversed() else lines).firstOrNull { it.second + 1 + w + margin <= t.width - 24 }?.first ?: return false
            val x = if (iconLeft == ON) t.x + t.width - margin - w else t.x + margin
            val y = textY + if (upper == Side.INPUT) 3 else 13
            when (look) {
                CHIP, OWN_COLOR -> chip(graphics, text, x, y)
                TAB -> tab(text, x, w, upper)
                BOXES -> boxes.fold(x.toFloat()) { left, box ->
                    val wide = width(graphics, box, BOXED) + 2.5f
                    graphics.at(left, y - 0.25f, 0.25f) {
                        graphics.fill(0, 0, (wide * 4).toInt(), 38, Theme.alpha(Theme.FORMULA, 0x1C))
                        graphics.renderOutline(0, 0, (wide * 4).toInt(), 38, Theme.alpha(Theme.FORMULA, 0x80))
                    }
                    write(graphics, box, left + 1.25f, y + 6.6f, BOXED)
                    left + wide + 0.75f
                }
                else -> write(graphics, text, x.toFloat(), textY + if (upper == Side.INPUT) 10f else 19.25f, PLAIN_SIZE)
            }
            return true
        }

        /** A piece of the tile's edge, grown wide enough to write on: its top corner, or the bottom one beside the name. */
        fun tab(text: Component, x: Int, w: Int, line: Side) {
            val y = if (line == Side.INPUT) t.y else t.y + t.height - 9
            val outer = if (iconLeft == ON) x + w - 1 else x
            val from = if (iconLeft == ON) x else x + 1
            graphics.fill(from, y + 1, from + w - 1, y + 8, TAB_FILL)
            graphics.fill(outer, y + 1, outer + 1, y + 8, TAB_FILL)
            /** The row on the tile's edge is one pixel short at the tile's corner, the one inside at both ends. */
            graphics.fill(from, if (line == Side.INPUT) y else y + 8, from + w - 1, if (line == Side.INPUT) y + 1 else y + 9, TAB_FILL)
            graphics.fill(x + 1, if (line == Side.INPUT) y + 8 else y, x + w - 1, if (line == Side.INPUT) y + 9 else y + 1, TAB_FILL)
            write(graphics, text, x + 3f, y + 6.75f, BOXED)
        }

        /** A bar along the tile's foot: how much of it each element is, by atoms. */
        fun shares() {
            val wide = (t.width - 2) * 4L
            val all = formula.atoms.sumOf { it.second }
            var before = 0L
            graphics.at(t.x + 1f, t.y + t.height - 2.5f, 0.25f) {
                for ((element, n) in formula.atoms) {
                    val left = (wide * before / all).toInt()
                    before += n
                    graphics.fill(left, 0, max(left + 1, (wide * before / all).toInt() - if (before < all) 2 else 0), 6, Theme.alpha(elementColor(element), 0xD9))
                }
            }
        }

        /** On a fluid's plain square, or small in the corner of an item's picture; false where it can't be read there. */
        fun onPicture(): Boolean {
            if (stack.hasAlternatives()) return false
            val x = if (iconLeft == ON) t.x + 4 else t.x + t.width - 20
            if (!stack.isFluid) {
                val text = letters(formula.text, 0xFFFFFF)
                val w = width(graphics, text, PLAIN_SIZE)
                if (w > 16) return false
                graphics.layer(200f) {
                    write(graphics, letters(formula.text, 0x1A1A1C), x + 16.6f - w, textY + 20.6f, PLAIN_SIZE)
                    write(graphics, text, x + 16f - w, textY + 20f, PLAIN_SIZE)
                }
                return true
            }
            for (size in SIZES) {
                // Broken from the end, so that H₂SO₄ is H₂ over SO₄.
                val lines = ArrayList<String>()
                for (group in formula.groups.asReversed()) {
                    if (lines.isNotEmpty() && lineW(group + lines[0], size) <= 14) { lines[0] = group + lines[0] }
                    else { lines.add(0, group) }
                }
                val high = 7.7f * size
                if (lines.size * high > 15.5f || lines.any { lineW(it, size) > 14 }) continue
                var base = textY + 12 - (lines.size - 1) * high / 2 + 3.1f * size
                for (line in lines) {
                    write(graphics, letters(line, formula.inkColor), x + 8 - lineW(line, size) / 2, base, size)
                    base += high
                }
                return true
            }
            return false
        }
        fun lineW(line: String, size: Float) = width(graphics, letters(line, formula.inkColor), size)

        companion object {
            const val TAB_FILL = 0xFF30443F.toInt()
            val SIZES = listOf(0.78f, 0.7f, 0.62f, 0.54f)
        }
    }

    /** A slot tile of sulfuric acid in this design, for the list in Settings. */
    fun sample(graphics: GuiGraphics, design: FormulaDesign, x: Int, y: Int) {
        val acid = Stack.fluid(id("gtceu:sulfuric_acid")!!, null, 1000.0)
        graphics.fill(x, y, x + CoreModelNode.TILE_W, y + CoreModelNode.TILE_H, Theme.SLOT)
        graphics.renderOutline(x, y, CoreModelNode.TILE_W, CoreModelNode.TILE_H, Theme.SLOT_LINE)
        ClientRender.Ingredients.render(graphics, acid, x + 4, y + 4)
        graphics.drawString(font, "8 mB/t", x + 23, y + 3, Theme.TEXT, false)
        graphics.at(x + 23, y + 14, ClientGui.crisp(graphics, 0.75f)) { graphics.drawString(font, acid.displayName, 0, 0, Theme.MUTED, false) }
        Tile(graphics, acid, Box(x, y, CoreModelNode.TILE_W, CoreModelNode.TILE_H), ON, font.width("8 mB/t"), font.width(acid.displayName) * 3 / 4, design).draw()
    }

    fun json(stack: Stack): JsonObject? {
        val f = of(stack)
        fun hex(color: Int) = fmt("#%06x", color and 0xFFFFFF)
        fun <T> list(items: List<T>, json: (T) -> JsonElement) = JsonArray().apply { items.forEach { add(json(it)) } }
        return if (f.text.isEmpty()) null else obj("text" to f.text, "color" to hex(f.ownColor), "ink" to hex(f.inkColor),
            "onPicture" to when { stack.hasAlternatives() -> null; stack.isFluid -> "SQUARE"; else -> "CORNER" },
            "groups" to list(f.groups) { JsonPrimitive(it) }, "parts" to list(f.parts) { (text, color) -> obj("text" to text, "color" to hex(color)) },
            "atoms" to list(f.atoms.zip(f.boxes)) { (atom, box) -> obj("text" to box, "count" to atom.second, "color" to hex(elementColor(atom.first))) })
    }
}
