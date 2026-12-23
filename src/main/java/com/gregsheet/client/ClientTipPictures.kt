package com.gregsheet.client
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.client.ClientRenderTooltips.Elements
import com.gregsheet.client.ClientRenderTooltips.Molecules
import com.gregsheet.client.ClientRenderTooltips.Tip
import com.gregsheet.compat.CompatPipes
import com.gregsheet.core.*
import com.mojang.math.Axis
import net.minecraft.Util
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.RenderType
import net.minecraft.resources.ResourceLocation
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Graphics2D
import java.awt.geom.*
import java.awt.image.BufferedImage
// The small pictures of a slot's tooltip that stand in for a row of text: what it is made of, how heavy and how hot, its state and its year.

/** Small grey text up the right side of a picture, its middle at y and no longer than [most]. */
fun writeUp(graphics: GuiGraphics, text: String, x: Float, y: Float, most: Float) {
    val size = Math.min(0.75f, most / font.width(text))
    graphics.at(x, y + font.width(text) * size / 2, size) {
        graphics.pose().mulPose(Axis.ZP.rotationDegrees(-90f))
        graphics.drawString(font, text, 0, 0, Theme.MUTED, false)
    }
}
/** Small text under a picture, its middle at x. */
fun writeUnder(graphics: GuiGraphics, text: String, x: Float, y: Float) =
    graphics.at(x - font.width(text) * 0.375f, y, 0.75f) { graphics.drawString(font, text, 0, 0, Theme.TEXT, false) }

/** How hot something melts or boils, as a thermometer from absolute zero to 4,000 °C with a line for every 1,000 and a longer one at 0. */
object Thermometers {
    const val W = 14
    const val H = 52
    /** Room for one with its texts, and the space before it. */
    const val WIDTH = 42

    /** Blue below 0 °C, then as hot metal glows: red, orange, yellow, nearly white. */
    val COLORS = listOf(-273 to 0x4F7DF0, -1 to 0x8CC4F5, 0 to 0xC8463C, 1000 to 0xEA7036, 2000 to 0xF4B843, 4000 to 0xFFF6D8)
    fun color(degrees: Int): Color {
        val (from, to) = COLORS.zipWithNext().first { degrees <= it.second.first }
        val part = (degrees - from.first) / (to.first - from.first).toFloat()
        fun mix(shift: Int) = ((from.second shr shift and 0xFF) * (1 - part) + (to.second shr shift and 0xFF) * part).toInt()
        return Color(mix(16), mix(8), mix(0))
    }
    fun level(degrees: Int) = 41 - (degrees + 273) / 4273f * 37

    fun paint(g: Graphics2D, degrees: Int) {
        fun shape(top: Float, half: Float, bulb: Float) = Area(RoundRectangle2D.Float(9 - half, top, 2 * half, 46 - top, 2 * half, 2 * half)).apply {
            add(Area(Ellipse2D.Float(9 - bulb, 46.5f - bulb, 2 * bulb, 2 * bulb)))
        }
        val glass = shape(1f, 2.6f, 4.8f)
        g.color = Color(255, 255, 255, 0x18)
        g.fill(glass)
        g.color = color(degrees)
        g.fill(shape(level(degrees), 1.4f, 3.6f))
        g.color = Color(255, 255, 255, 0x70)
        g.fill(Ellipse2D.Float(6.8f, 44.2f, 1.7f, 1.7f))
        g.stroke = BasicStroke(0.5f)
        g.color = Color(Theme.MUTED)
        g.draw(glass)
        for (mark in 0..4000 step 1000) { level(mark).let { g.draw(Line2D.Float(if (mark == 0) 1f else 3f, it, 5f, it)) } }
    }

    class Thermometer(val label: String, val degrees: Int) {
        /** With its left upper corner at x, y; as tall as an element's tile with the text under it. */
        fun draw(graphics: GuiGraphics, x: Int, y: Int) {
            graphics.picture(Painted.texture("thermometer/$degrees", W, H) { paint(it, degrees) }, x + 8, y, W, H)
            writeUp(graphics, label, x + 23f, y + H / 2f, H.toFloat())
            writeUnder(graphics, fmt("%,d °C", degrees), x + 17f, y + H + 2f)
        }
    }
}

/** Small pictures drawn once each, by name. */
object Painted {
    /** Picture pixels per GUI pixel. */
    const val RES = 8
    val textures = HashMap<String, ResourceLocation>()

    fun texture(name: String, wide: Int, high: Int, paint: (Graphics2D) -> Unit) = textures.getOrPut(name) {
        val image = BufferedImage(wide * RES, high * RES, BufferedImage.TYPE_INT_ARGB)
        val g = ClientTierLabels.smooth(image)
        g.scale(RES.toDouble(), RES.toDouble())
        paint(g)
        g.dispose()
        id("gregsheet:$name")!!.also { ClientGui.SmoothTexture(image, it, 3) }
    }
}

/** Draws balls of these colours, and lines, in one go. */
fun GuiGraphics.balls(colors: List<Int>, draw: Balls.() -> Unit) = drawManaged { Balls(this, colors).draw() }

/** One picture holds a ball of each colour beside each other and a white strip for the lines, so that the graphics card gets all of them at once. */
class Balls(val graphics: GuiGraphics, colors: List<Int>) {
    companion object {
        /** From one ball in the picture to the next, how large each is, and the strip behind the last. */
        const val STEP = 24
        const val SIZE = 20
        const val STRIP = 4
    }

    val colors = colors.distinct().sorted()
    val wide = this.colors.size * STEP + STRIP
    val quads = graphics.bufferSource().getBuffer(RenderType.text(Painted.texture("balls/" + this.colors.joinToString("_") { it.toString(16) }, wide, STEP) { g ->
        this.colors.forEachIndexed { i, color ->
            g.drawImage(Molecules.Solid("ball", listOf(2f, 2f), listOf(Molecules.Ball(1f, 1f, 0f, 1f, color)), SIZE / 2f).picture(), i * STEP + 2, 2, SIZE, SIZE, null)
        }
        g.color = Color.WHITE
        g.fillRect(wide - STRIP, 0, STRIP, STEP)
    }))

    fun corner(x: Float, y: Float, u: Float, v: Float, color: Int) =
        quads.vertex(graphics.pose().last().pose(), x, y, 0f).color(color).uv(u / wide, v / STEP).uv2(LightTexture.FULL_BRIGHT).endVertex()

    fun ball(color: Int, x: Float, y: Float, r: Float) {
        val left = colors.indexOf(color) * STEP + 2f
        corner(x - r, y - r, left, 2f, -1)
        corner(x - r, y + r, left, 2f + SIZE, -1)
        corner(x + r, y + r, left + SIZE, 2f + SIZE, -1)
        corner(x + r, y - r, left + SIZE, 2f, -1)
    }

    /** Half a pixel thick. */
    fun line(x: Float, y: Float, toX: Float, toY: Float, color: Int) {
        val twice = 2 * Math.max(EPS.toFloat(), Math.hypot((toX - x).toDouble(), (toY - y).toDouble()).toFloat())
        val sideX = (y - toY) / twice
        val sideY = (toX - x) / twice
        fun end(x: Float, y: Float) = corner(x, y, wide - STRIP / 2f, STEP / 2f, color)
        end(x, y)
        end(x + sideX, y + sideY)
        end(toX + sideX, toY + sideY)
        end(toX, toY)
    }
}

/** What something is made of: a test tube for each element, filled as high as its percent by weight, the symbol and the number under it. */
object Tubes {
    const val W = 10
    const val TUBE_H = 22
    /** With the texts, and the space under them. */
    const val H = 42
    /** From one tube to the next. */
    const val STEP = 24
    fun width(parts: List<Pair<Elements.Atom, Float>>) = if (parts.isEmpty()) 0 else parts.size * STEP + 7

    fun paint(g: Graphics2D, color: Color, share: Float) {
        fun tube(top: Float, side: Float) = Area(RoundRectangle2D.Float(side, -W.toFloat(), W - 2 * side, TUBE_H + W - side, W - 2 * side, W - 2 * side))
            .apply { intersect(Area(Rectangle2D.Float(0f, top, W.toFloat(), TUBE_H.toFloat()))) }
        g.color = Color(255, 255, 255, 0x18)
        g.fill(tube(1f, 1.3f))
        g.color = color
        // One percent still shows.
        g.fill(tube(TUBE_H - 2f - Math.max(1f, share / 100 * (TUBE_H - 4)), 2f))
        g.color = Color(255, 255, 255, 0x50)
        g.fill(RoundRectangle2D.Float(3f, 4f, 0.9f, 13f, 0.9f, 0.9f))
        g.stroke = BasicStroke(0.5f)
        g.color = Color(Theme.MUTED)
        val glass = Path2D.Float()
        glass.moveTo(0.4f, 1f)
        glass.lineTo(1.3f, 1f)
        glass.lineTo(1.3f, TUBE_H - 5f)
        glass.curveTo(1.3f, TUBE_H - 0.2f, W - 1.3f, TUBE_H - 0.2f, W - 1.3f, TUBE_H - 5f)
        glass.lineTo(W - 1.3f, 1f)
        glass.lineTo(W - 0.4f, 1f)
        g.draw(glass)
    }

    fun draw(graphics: GuiGraphics, parts: List<Pair<Elements.Atom, Float>>, x: Int, y: Int) {
        parts.forEachIndexed { i, (atom, share) ->
            val middle = x + i * STEP + 10
            val color = ClientTierLabels.bright(Color(atom.ball))
            val name = "tube/" + fmt("%06x", atom.ball) + "_$share"
            graphics.picture(Painted.texture(name, W, TUBE_H) { paint(it, color, share) }, middle - W / 2, y, W, TUBE_H)
            val symbol = Tip.colored(color.rgb and 0xFFFFFF, atom.formula)
            graphics.at(middle - font.width(symbol) / 2f, y + TUBE_H + 1.5f, 1f) { graphics.drawString(font, symbol, 0, 0, Theme.TEXT, false) }
            writeUnder(graphics, share.toString().removeSuffix(".0") + "%", middle.toFloat(), y + TUBE_H + 11f)
        }
        writeUp(graphics, tr("tooltip.fact_made_of"), x + parts.size * STEP - 1f, y + TUBE_H / 2f, TUBE_H + 8f)
    }
}

/** How heavy something is: a cube of 1 cm³ in its colour on a kitchen scale, whose dial goes up to 24 grams. */
object Scales {
    const val W = 34
    const val H = 52
    const val WIDTH = 52
    const val MOST = 24

    fun paint(g: Graphics2D, grams: Float, color: Color) {
        fun shade(part: Float) = Color((color.red * part).toInt(), (color.green * part).toInt(), (color.blue * part).toInt())
        fun side(shade: Color, vararg at: Float) {
            g.color = shade
            g.fill(Path2D.Float().apply {
                moveTo(at[0], at[1])
                for (i in 2 until at.size step 2) lineTo(at[i], at[i + 1])
                closePath()
            })
        }
        side(color, 17f, 0.5f, 23.5f, 3.7f, 17f, 6.9f, 10.5f, 3.7f)
        side(shade(0.75f), 10.5f, 3.7f, 17f, 6.9f, 17f, 14.4f, 10.5f, 11.2f)
        side(shade(0.55f), 23.5f, 3.7f, 17f, 6.9f, 17f, 14.4f, 23.5f, 11.2f)
        g.color = Color(Theme.MUTED)
        g.fill(RoundRectangle2D.Float(5f, 14.6f, 24f, 1.5f, 1.5f, 1.5f))
        g.fill(Rectangle2D.Float(15.5f, 15.5f, 3f, 3.5f))
        val body = RoundRectangle2D.Float(2f, 18.5f, 30f, 32f, 8f, 8f)
        g.color = Color(255, 255, 255, 0x18)
        g.fill(body)
        g.stroke = BasicStroke(0.5f)
        g.color = Color(Theme.MUTED)
        g.draw(body)
        /** On the dial, from its lower left round to its lower right. */
        fun hand(grams: Float, from: Float, to: Float) = Math.toRadians(225 - grams / MOST * 270.0).let {
            Line2D.Double(17 + Math.cos(it) * from, 34.5 - Math.sin(it) * from, 17 + Math.cos(it) * to, 34.5 - Math.sin(it) * to)
        }
        for (mark in 0..MOST step 2) g.draw(hand(mark.toFloat(), if (mark % 4 == 0) 10f else 11.5f, 13f))
        g.stroke = BasicStroke(1.1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.color = Color(0xEA7036)
        g.draw(hand(grams, -2f, 9.5f))
        g.fill(Ellipse2D.Float(15.4f, 32.9f, 3.2f, 3.2f))
    }

    /** [density] in grams per cm³, [color] what the cube looks like. */
    class Scale(val density: String, val color: Int) {
        /** With its left upper corner at x, y; as tall as a thermometer. */
        fun draw(graphics: GuiGraphics, x: Int, y: Int) {
            val name = "scale/" + density + "_" + fmt("%06x", color)
            graphics.picture(Painted.texture(name, W, H) { paint(it, density.toFloat(), ClientTierLabels.bright(Color(color))) }, x + 6, y, W, H)
            writeUp(graphics, tr("tooltip.fact_density"), x + W + 7f, y + H / 2f, H.toFloat())
            writeUnder(graphics, "$density g/cm³", x + 23f, y + H + 2f)
        }
    }
}

/** Solid, liquid, gas or plasma as balls in a small box: packed and trembling, rolling about, flying, or flying fast with electrons between them. */
object States {
    const val W = 36
    const val H = 40
    /** Room for one with its name up the side, and the space before it. */
    const val WIDTH = 48
    const val ELECTRON = 0xCFE3FF
    val colors = HashMap<String, Int>()

    /** What a thing without known atoms looks like. */
    fun color(stack: Stack) = colors.getOrPut(stack.id.toString()) { ClientRender.Ingredients.color(stack) ?: Theme.MUTED } and 0xFFFFFF

    /** [matter] is null for a solid, [atoms] are the colours of its atoms and how many there are of each. */
    class State(val matter: CompatPipes.Matter?, val kelvin: Int, atoms: List<Pair<Int, Float>>) {
        val shares = atoms.groupBy({ it.first }, { it.second }).map { (color, counts) -> color to counts.sum() }.sortedByDescending { it.second }
        val height get() = if (matter == null) H else H + 18

        fun draw(graphics: GuiGraphics, x: Int, y: Int) {
            val t = Util.getMillis() % 3_600_000 / 1000.0
            /** The colours of so many balls: one at least of each, the rest of the most common. Every fifth, so that the same ones do not end up side by side. */
            fun mixed(count: Int): List<Int> {
                val whole = shares.sumOf { it.second.toDouble() }
                val rarer = shares.drop(1).flatMap { (color, share) -> List(Math.max(1, Math.round(share / whole * count).toInt())) { color } }
                return List(count) { rarer.getOrNull(it * 5 % count) ?: shares[0].first }
            }
            fun Balls.at(color: Int, left: Double, top: Double, r: Double) = ball(color, (x + left).toFloat(), (y + top).toFloat(), r.toFloat())
            /** To and fro between the walls. */
            fun Balls.flying(colors: List<Int>, r: Double, speed: Double) {
                fun bounce(way: Double, room: Double) = r + 1 + Math.abs(way % (2 * room) - room)
                for ((i, color) in colors.withIndex()) {
                    val left = bounce(t * speed * (7 + i % 4 * 2.3) + i * 13.7, W - 2 * r - 2)
                    at(color, left, bounce(t * speed * (9 - i % 3 * 2.1) + i * 23.3, H - 2 * r - 2), r)
                }
            }
            val tint = Theme.alpha(shares[0].first, if (matter == CompatPipes.Matter.LIQUID) 0x40 else 0x18)
            graphics.drawManaged {
                graphics.fill(x, y + (if (matter == CompatPipes.Matter.LIQUID) 17 else 0), x + W, y + H, tint)
                graphics.renderOutline(x, y, W, H, Theme.HOVER_LINE)
            }
            graphics.balls(shares.map { it.first } + listOfNotNull(ELECTRON.takeIf { matter == CompatPipes.Matter.PLASMA })) { when {
                matter == null -> for ((i, color) in mixed(16).withIndex()) {
                    val left = 5.6 + i % 4 * 8.27 + 0.4 * Math.sin(t * (9 + i % 5) + i * 2.1)
                    at(color, left, 34.8 - i / 4 * 8.27 + 0.4 * Math.cos(t * (8 + i % 3) + i), 4.1)
                }
                matter == CompatPipes.Matter.LIQUID -> for ((i, color) in mixed(12).withIndex()) {
                    val turn = if (i < 9) t * 0.5 + i * Math.PI / 4.5 else i * Math.PI / 1.5 - t * 0.6
                    val sway = 0.6 * Math.sin(t * (1.3 + i % 4 * 0.3) + i * 2)
                    at(color, 18 + (if (i < 9) 13.0 else 5.0) * Math.cos(turn) + sway, 28 + (if (i < 9) 6.8 else 1.5) * Math.sin(turn) - sway, 3.9)
                }
                matter == CompatPipes.Matter.GAS -> flying(mixed(7), 3.0, 0.5)
                else -> {
                    flying(mixed(6), 3.0, 1.2)
                    flying(List(11) { ELECTRON }, 1.1, 3.0)
                }
            } }
            writeUp(graphics, tr("tooltip.matter_" + (matter?.let { lower(it.name) } ?: "solid")), x + W + 1f, y + H / 2f, H.toFloat())
            if (matter != null) {
                writeUnder(graphics, fmt("%,d K", kelvin), x + W / 2f, y + H + 2f)
                writeUnder(graphics, fmt("%,d °C", Math.round(kelvin - 273.15)), x + W / 2f, y + H + 10f)
            }
        }
    }
}

/** When things were discovered or first made, on a line: the first quarter of it up to 1600, the rest up to today. */
object Timelines {
    const val H = 26
    const val LEAST_W = 140
    /** Where the line begins, and with it what is older than anybody wrote down. */
    const val ANCIENT = -3500
    const val MODERN = 1600
    const val END = 2030
    val NUMBER = Regex("\\d+")

    /** The year in "1751", "about 1800 BC"; [ANCIENT] without one. */
    fun year(text: String) = NUMBER.find(text)?.value?.toInt()?.let { if ("BC" in text) -it else it } ?: ANCIENT

    /** [text] stands over the mark at [year], in [color]; [others] are the years and colours of its kind, as faint marks. */
    class Timeline(val text: String, val year: Int, val color: Int, val others: List<Pair<Int, Int>>) {
        fun draw(graphics: GuiGraphics, x: Int, y: Int, w: Int) {
            val old = w / 4f
            fun at(year: Int) = if (year < MODERN) old * (year - ANCIENT) / (MODERN - ANCIENT) else old + (w - old) * (year - MODERN) / (END - MODERN)
            fun bar(left: Float, top: Float, wide: Float, high: Float, color: Int) =
                graphics.at(x + left, y + top, 0.25f) { graphics.fill(0, 0, Math.round(wide * 4), Math.round(high * 4), color) }
            fun inside(text: String, middle: Float, scale: Float) = clamp(middle, font.width(text) * scale / 2, w - font.width(text) * scale / 2)
            val marks = listOf(-3000, 1700, 1800, 1900, 2000)
            // All bars in one go, then all texts: one by one they took longer than the rest of the tooltip.
            graphics.drawManaged {
                bar(0f, 16f, old, 0.75f, Theme.LINE)
                bar(old, 16f, w - old, 0.75f, Theme.HOVER_LINE)
                for ((other, itsColor) in others) { bar(at(other), 11.5f, 0.75f, 4.5f, Theme.alpha(itsColor, 0x60)) }
                for (mark in marks) bar(at(mark), 16f, 0.75f, 2.5f, Theme.HOVER_LINE)
                bar(at(year) - 0.25f, 9f, 1.25f, 7f, color)
                for (mark in marks) {
                    val name = if (mark < 0) "${-mark} BC" else "$mark"
                    graphics.at(x + inside(name, at(mark), 0.6f) - font.width(name) * 0.3f, y + 19.5f, 0.6f) {
                        graphics.drawString(font, name, 0, 0, Theme.FAINT, false)
                    }
                }
                writeUnder(graphics, text, x + inside(text, at(year), 0.75f), y.toFloat())
            }
            graphics.balls(listOf(color and 0xFFFFFF)) { ball(color and 0xFFFFFF, x + at(year) + 0.4f, y + 16.4f, 2.5f) }
        }
    }
}
