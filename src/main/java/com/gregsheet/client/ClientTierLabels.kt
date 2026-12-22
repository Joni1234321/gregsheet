package com.gregsheet.client
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.core.*
import java.awt.*
import java.awt.geom.*
import java.awt.image.BufferedImage
import kotlin.math.roundToInt
/** The drawings of the tier labels, one function a design (Tier Labels in Settings). Plain Java 2D, so the web board can ask for them too (/api/tier). */
object ClientTierLabels {
    val DARK = Color(0x17181B)

    /** To draw on a picture with smooth lines and letters. */
    fun smooth(image: BufferedImage) = image.createGraphics().apply {
        setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
    }!!

    fun picture(design: TierDesign, tier: Voltage?): BufferedImage {
        val u = ClientGui.TierLabel.RES
        val image = BufferedImage(design.width * u, ClientGui.TierLabel.HEIGHT * u, BufferedImage.TYPE_INT_ARGB)
        val g = smooth(image)
        val name = tier?.name ?: "Auto"
        when (design) {
            TierDesign.WIKI -> drawWiki(g, tier, name, image.width, image.height)
            TierDesign.CHINESE -> drawChinese(g, tier, name, image.width, image.height)
            else -> {
                // Our own are drawn in GUI pixels, 10 high.
                g.scale(u.toDouble(), u.toDouble())
                drawOwn(g, design, if (tier == null) Color(0xC8C8C8) else Color(Theme.tier(tier)), if (tier == null) 1f
                    else (tier.ordinal + 1) / Voltage.entries.size.toFloat(), name, design.width.toFloat())
            }
        }
        g.dispose()
        return image
    }

    /** part of a colour and the rest of the other. */
    fun mix(a: Color, part: Float, b: Color) =
        Color((a.red * part + b.red * (1 - part)).toInt(), (a.green * part + b.green * (1 - part)).toInt(), (a.blue * part + b.blue * (1 - part)).toInt())
    fun light(c: Color) = 0.299 * c.red + 0.587 * c.green + 0.114 * c.blue
    /** The colour with just enough white to be read on a dark card. */
    fun bright(c: Color) = generateSequence(1f) { it - 0.05f }.map { mix(c, it, Color.WHITE) }.first { light(it) >= 140 }

    /** The name with the middle of its capitals at x, y. */
    fun write(g: Graphics2D, name: String, font: Font, color: Color, x: Float, y: Float) {
        g.font = font
        g.color = color
        g.drawString(name, x - font.getStringBounds(name, g.fontRenderContext).width.toFloat() / 2,
            y + font.createGlyphVector(g.fontRenderContext, "H").visualBounds.height.toFloat() / 2)
    }

    fun font(family: String, style: Int, size: Float) = Font(family, style, 1).deriveFont(size)
    fun shape(vararg points: Float) = Path2D.Float().apply {
        moveTo(points[0], points[1])
        for (i in 2 until points.size step 2) lineTo(points[i], points[i + 1])
        closePath()
    }

    fun outline(g: Graphics2D, shape: Shape, color: Color, width: Float) {
        g.color = color
        g.stroke = BasicStroke(width)
        g.draw(shape)
    }

    /** c is the tier's colour, power how far up the tiers it is (0 to 1), w the width; the height is 10. */
    fun drawOwn(g: Graphics2D, design: TierDesign, c: Color, power: Float, name: String, w: Float) {
        val mid = w / 2
        val lit = bright(c)
        val ink = if (light(c) > 140) Color(0x141416) else Color.WHITE
        when (design) {
            // A dark box tinted with the colour, like the tiles on a card
            TierDesign.CHIP -> {
                val box = RoundRectangle2D.Float(0.45f, 0.45f, w - 0.9f, 9.1f, 2.4f, 2.4f)
                g.color = mix(c, 0.28f, DARK)
                g.fill(box)
                outline(g, box, lit, 0.8f)
                write(g, name, font("Consolas", Font.BOLD, 7.6f), lit, mid, 5f)
            }
            // Filled with the colour, round ends
            TierDesign.PILL -> {
                val box = RoundRectangle2D.Float(0.2f, 0.2f, w - 0.4f, 9.6f, 9.6f, 9.6f)
                g.paint = LinearGradientPaint(0f, 0f, 0f, 10f, floatArrayOf(0f, 0.5f, 1f), arrayOf(mix(c, 0.75f, Color.WHITE), c, mix(c, 0.7f, Color.BLACK)))
                g.fill(box)
                write(g, name, font("Arial", Font.BOLD, 6.8f), ink, mid, 5f)
            }
            // A glowing tube round a dark sign
            TierDesign.NEON -> {
                val box = RoundRectangle2D.Float(1.7f, 1.7f, w - 3.4f, 6.6f, 2f, 2f)
                g.color = Color(0x0E0F11)
                g.fill(box)
                val glow = Color(lit.red, lit.green, lit.blue, 38)
                for (i in 6 downTo 1) outline(g, box, glow, 0.55f * i)
                val letters = font("Consolas", Font.BOLD, 6.4f)
                val shape = letters.createGlyphVector(g.fontRenderContext, name).getOutline(mid - letters.getStringBounds(name, g.fontRenderContext).width.toFloat() / 2,
                    5f + letters.createGlyphVector(g.fontRenderContext, "H").visualBounds.height.toFloat() / 2)
                for (i in 3 downTo 1) outline(g, shape, glow, 0.6f * i)
                outline(g, box, mix(lit, 0.75f, Color.WHITE), 0.5f)
                g.color = mix(lit, 0.35f, Color.WHITE)
                g.fill(shape)
            }
            // Machine metal with a lit lamp
            TierDesign.PLATE -> {
                val box = RoundRectangle2D.Float(0.25f, 0.25f, w - 0.5f, 9.5f, 2f, 2f)
                g.paint = LinearGradientPaint(0f, 0f, 0f, 10f, floatArrayOf(0f, 0.12f, 0.55f, 1f),
                    arrayOf(Color(0x9A9DA6), Color(0x62656E), Color(0x3E4047), Color(0x2C2E33)))
                g.fill(box)
                outline(g, box, Color(0x101113), 0.5f)
                g.paint = RadialGradientPaint(4.1f, 5f, 3.2f, floatArrayOf(0.4f, 1f),
                    arrayOf(Color(lit.red, lit.green, lit.blue, 150), Color(lit.red, lit.green, lit.blue, 0)))
                g.fill(Ellipse2D.Float(0.9f, 1.8f, 6.4f, 6.4f))
                g.paint = RadialGradientPaint(Point2D.Float(4.1f, 5f), 1.7f, Point2D.Float(3.6f, 4.4f), floatArrayOf(0f, 0.45f, 1f),
                    arrayOf(Color.WHITE, lit, c), MultipleGradientPaint.CycleMethod.NO_CYCLE)
                g.fill(Ellipse2D.Float(2.4f, 3.3f, 3.4f, 3.4f))
                write(g, name, font("Arial", Font.BOLD, 6.2f), Color.WHITE, (w + 5.6f) / 2, 5f)
            }
            // A slanted flag with the colour fading across
            TierDesign.TAG -> {
                g.paint = LinearGradientPaint(0f, 0f, w, 0f, floatArrayOf(0f, 0.45f, 1f), arrayOf(mix(c, 0.65f, Color.BLACK), c, mix(c, 0.7f, Color.WHITE)))
                g.fill(shape(3f, 0.3f, w - 0.2f, 0.3f, w - 3f, 9.7f, 0.2f, 9.7f))
                write(g, name, font("Arial", Font.BOLD or Font.ITALIC, 6.8f), ink, mid, 5f)
            }
            // A six-sided rank badge
            TierDesign.HEX -> {
                val box = shape(3.6f, 0.5f, w - 3.6f, 0.5f, w - 0.6f, 5f, w - 3.6f, 9.5f, 3.6f, 9.5f, 0.6f, 5f)
                g.paint = LinearGradientPaint(0f, 0f, 0f, 10f, floatArrayOf(0f, 1f), arrayOf(mix(c, 0.6f, DARK), DARK))
                g.fill(box)
                outline(g, box, lit, 0.85f)
                write(g, name, font("Arial", Font.BOLD, 6.4f), Color.WHITE, mid, 5f)
            }
            // A bar that is fuller the higher the tier
            TierDesign.BAR -> {
                val box = RoundRectangle2D.Float(0.25f, 0.25f, w - 0.5f, 9.5f, 1.4f, 1.4f)
                g.color = DARK
                g.fill(box)
                outline(g, box, Color(0x55565E), 0.5f)
                write(g, name, font("Consolas", Font.BOLD, 6.6f), Color.WHITE, mid, 3.8f)
                g.color = Color(0x3A3B40)
                g.fill(Rectangle2D.Float(1.5f, 7f, w - 3f, 1.6f))
                g.color = lit
                g.fill(Rectangle2D.Float(1.5f, 7f, (w - 3f) * power, 1.6f))
            }
            // Just the letters, underlined
            else -> {
                write(g, name, font("Consolas", Font.BOLD, 8.6f), lit, mid, 4.2f)
                g.color = c
                g.fill(Rectangle2D.Float(2f, 8.6f, w - 4f, 0.9f))
            }
        }
    }

    /** A box with its top right and bottom left corners rounded. */
    fun box(x: Double, y: Double, right: Double, bottom: Double, rx: Double, ry: Double) = Path2D.Double().apply {
        moveTo(x, y)
        lineTo(right - ry, y)
        quadTo(right, y, right, y + ry)
        lineTo(right, bottom)
        lineTo(x + rx, bottom)
        quadTo(x, bottom, x, bottom - ry)
        closePath()
    }

    /**
     * The English wiki's: 3 em wide, a 0.4 em stripe of the tier colour as its left border, a 0.08 em grey border on the other sides, and the
     * top right and bottom left corners rounded by 0.5 em; the name in Arial Black.
     */
    fun drawWiki(g: Graphics2D, tier: Voltage?, name: String, w: Int, h: Int) {
        val em = 7.0 * ClientGui.TierLabel.RES
        val stripe = 0.4 * em
        val border = 0.08 * em
        val outer = box(0.0, 0.0, w.toDouble(), h.toDouble(), 0.5 * em, 0.5 * em)
        g.color = Color(0x696969)
        g.fill(outer)
        // The stripe meets the thin borders on a slant. Auto runs LV to UV top to bottom.
        g.clip = outer
        if (tier == null) {
            g.paint = LinearGradientPaint(0f, 0f, 0f, h.toFloat(), FloatArray(8) { it / 7f },
                Array(8) { Color(Theme.tier(Voltage.entries[it + 1]) and 0xFFFFFF) })
        }
        else { g.color = Color(Theme.tier(tier) and 0xFFFFFF) }
        g.fill(Path2D.Double().apply {
            moveTo(0.0, 0.0)
            lineTo(stripe * 1.25, border * 1.25)
            lineTo(stripe * 1.25, h - border * 1.25)
            lineTo(0.0, h.toDouble())
            closePath()
        })
        g.clip = null
        g.color = Color(0xEAECF0)
        g.fill(box(stripe, border, w - border, h - border, 0.1 * em, 0.42 * em))
        g.font = Font("Arial Black", Font.PLAIN, em.toInt())
        g.color = Color(0x202122)
        g.drawString(name, ((stripe + w - border - g.fontMetrics.getStringBounds(name, g).width) / 2).toFloat(), 0.8f * h)
    }

    /**
     * The Chinese wiki's: a border of the tier colour darkened, a pale edge of it inside that, a stripe of it on white, and a dark line under
     * the label; the name in bold Arial. MAX and Auto run through Minecraft's bright text colours.
     */
    fun drawChinese(g: Graphics2D, tier: Voltage?, name: String, w: Int, h: Int) {
        val colors = when (tier) {
            null, Voltage.MAX -> listOf(0xFF5555, 0xFFAA00, 0xFFFF55, 0x55FF55, 0x55FFFF, 0x5555FF, 0xAA00AA, 0xFF55FF)
            Voltage.ZPM -> listOf(0x00CED1)
            Voltage.UXV -> listOf(0xAA0000)
            Voltage.OpV -> listOf(0xFF5555)
            else -> listOf(Theme.tier(tier) and 0xFFFFFF)
        }.map { Color(it) }
        /** The wiki's pixels, of which a label is 24.3 high with the line under it. */
        fun px(css: Double) = (css * h / 24.3).roundToInt()
        /** Fills a box with the colours, each times part plus base; several run from its top left corner to its bottom right. */
        fun fill(x: Int, y: Int, width: Int, height: Int, part: Double, base: Int) {
            val shades = colors.map { c -> Color((c.red * part + base).toInt(), (c.green * part + base).toInt(), (c.blue * part + base).toInt()) }
            if (shades.size == 1) { g.color = shades[0] }
            else {
                val t = width * height / (width * width + height * height).toFloat()
                val cx = x + width / 2f
                val cy = y + height / 2f
                g.paint = LinearGradientPaint(cx - height * t, cy - width * t, cx + height * t, cy + width * t,
                    FloatArray(shades.size) { it / (shades.size - 1f) }, shades.toTypedArray())
            }
            g.fillRect(x, y, width, height)
        }
        val line = px(1.0)
        val edge = px(2.0)
        val inner = px(4.0)
        g.color = Color(0x1E1E1F)
        g.fillRect(0, h - line, w, line)
        fill(0, 0, w, h - line, 0.5, 37)
        fill(edge, edge, w - 2 * edge, h - line - 2 * edge, 0.1, 211)
        g.color = java.awt.Color.WHITE
        g.fillRect(inner, inner, w - 2 * inner, h - line - 2 * inner)
        fill(inner, inner, px(6.0), h - line - 2 * inner, 1.0, 0)
        g.font = Font("Arial", Font.BOLD, px(14.4))
        g.color = java.awt.Color.BLACK
        g.drawString(name, ((w + px(7.0) - g.fontMetrics.getStringBounds(name, g).width) / 2).toFloat(), px(16.8).toFloat())
    }
}
