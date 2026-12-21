package com.gtceu.calcboard.client
import com.google.gson.*
import com.gtceu.calcboard.CalcBoardMod
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.FluidUnit
import com.gtceu.calcboard.core.CoreModelTypes.RateUnit
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.lower
import com.gtceu.calcboard.core.CoreUtil.text
import com.gtceu.calcboard.core.CoreUtil.toggle
import com.mojang.blaze3d.font.GlyphInfo
import com.mojang.blaze3d.font.SheetGlyphInfo
import com.mojang.blaze3d.pipeline.TextureTarget
import com.mojang.blaze3d.platform.*
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.*
import com.mojang.brigadier.CommandDispatcher
import java.awt.LinearGradientPaint
import java.awt.RenderingHints
import java.awt.font.FontRenderContext
import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import java.io.*
import java.lang.reflect.Method
import java.net.URI
import java.nio.charset.StandardCharsets
import java.nio.file.*
import java.util.OptionalDouble
import java.util.concurrent.*
import kotlin.math.*
import net.minecraft.Util
import net.minecraft.client.*
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.font.FontSet
import net.minecraft.client.gui.font.GlyphRenderTypes
import net.minecraft.client.gui.font.glyphs.BakedGlyph
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.renderer.texture.AbstractTexture
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.commands.*
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.packs.resources.ResourceManager
import net.minecraft.sounds.*
import net.minecraft.util.Mth
import net.minecraft.world.level.storage.LevelResource
import net.minecraftforge.fml.util.ObfuscationReflectionHelper
import org.joml.Matrix4f
import org.lwjgl.opengl.*
object ClientGui {
    /** How far, in GUI pixels, a press must move before it drags instead of clicking: cards, Boxes, notes, the marquee, right-click panning, wires and page rows. */
    const val DRAG_SLOP = 6
    /** Whether the mouse has gone [DRAG_SLOP] GUI pixels from where it was pressed. */
    fun pastSlop(startX: Double, startY: Double, x: Double, y: Double) = max(abs(x - startX), abs(y - startY)) >= DRAG_SLOP
    /** Screen pixels per GUI unit where the pose stands now. */
    fun pixels(graphics: GuiGraphics) = Minecraft.getInstance().window.guiScale * graphics.pose().last().pose().m00()
    /** The font of all the planner's text; the rest of the game keeps Minecraft's. */
    val font get() = BoardFont.font
    /** The text scale nearest s at which each pixel of Minecraft's font covers whole screen pixels, so it stays sharp; s itself when that is under one pixel, or for a smooth font. */
    fun crisp(graphics: GuiGraphics, s: Float) = pixels(graphics).let { px -> if (px * s < 1 || CoreStorage.typeface != CoreModelTypes.Typeface.PIXEL) s else (Math.round(px * s) / px).toFloat() }

    /**
     * One font object that asks the setting for each letter, so a change shows at once. A PC font's letters are drawn once with Java's 2D drawing
     * into one texture with smaller copies of itself, which keeps them smooth at every zoom. Symbols it leaves out come from Minecraft's font.
     */
    object BoardFont {
        /** Texture pixels per GUI pixel. */
        const val RES = 8
        /** Room round each letter in the texture, one GUI pixel. */
        const val PAD = RES
        const val SHEET_W = 2048
        val getFontSet: Method = ObfuscationReflectionHelper.findMethod(Font::class.java, "m_92863_", ResourceLocation::class.java)
        val smooth = HashMap<CoreModelTypes.Typeface, SmoothFont>()
        val font = Font({ name -> if (name != Style.DEFAULT_FONT || CoreStorage.typeface == CoreModelTypes.Typeface.PIXEL) minecrafts(name) else smooth.getOrPut(CoreStorage.typeface) { SmoothFont(CoreStorage.typeface) } }, false)
        fun minecrafts(name: ResourceLocation) = getFontSet.invoke(Minecraft.getInstance().font, name) as FontSet

        class Letter(val sheetX: Int, val sheetY: Int, val width: Int, val wide: Float) : GlyphInfo {
            var drawn: BakedGlyph? = null
            override fun getAdvance() = wide
            override fun bake(stitch: java.util.function.Function<SheetGlyphInfo, BakedGlyph>) = drawn!!
        }

        /** Always smoothed, whatever the text drawing asks for. */
        class Sheet : AbstractTexture() {
            override fun load(resources: ResourceManager) {}
            override fun setFilter(blur: Boolean, mipmap: Boolean) = super.setFilter(true, true)
        }

        class SmoothFont(face: CoreModelTypes.Typeface) : FontSet(Minecraft.getInstance().textureManager, id("gtcalcboard:font/" + lower(face.name))!!) {
            val texture = id("gtcalcboard:font/" + lower(face.name))!!
            val awt = java.awt.Font(face.family, java.awt.Font.PLAIN, (face.size * RES).toInt())
            val context = FontRenderContext(null, true, true)
            val ascent = ceil(awt.getLineMetrics("Ag", context).ascent).toInt()
            val rowH = ascent + ceil(awt.getLineMetrics("Ag", context).descent).toInt() + 2 * PAD
            val letters = HashMap<Int, Letter>()
            var sheetH = 0

            init {
                var x = 0
                var y = 0
                for (c in (0x20..0x17F) + (0x2010..0x2044)) {
                    if (c in 0x7F..0x9F || !awt.canDisplay(c)) continue
                    val wide = awt.getStringBounds(String(Character.toChars(c)), context).width.toFloat()
                    val w = ceil(wide).toInt() + 2 * PAD
                    if (x + w > SHEET_W) {
                        x = 0
                        y += rowH
                    }
                    letters[c] = Letter(x, y, w, wide / RES)
                    x += w
                }
                sheetH = Mth.smallestEncompassingPowerOfTwo(y + rowH)
            }

            /** Draws every letter into the texture, the first time one is shown. */
            fun draw() {
                val image = BufferedImage(SHEET_W, sheetH, BufferedImage.TYPE_INT_ARGB)
                val g = image.createGraphics()
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
                g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
                g.font = awt
                val types = GlyphRenderTypes.createForColorTexture(texture)
                // Minecraft writes on a line 7 below the text's top, and counts a letter's top from 3 above it.
                val top = 10 - (ascent + PAD) / RES.toFloat()
                for ((c, l) in letters) {
                    g.drawString(String(Character.toChars(c)), l.sheetX + PAD, l.sheetY + PAD + ascent)
                    l.drawn = BakedGlyph(types, l.sheetX / SHEET_W.toFloat(), (l.sheetX + l.width) / SHEET_W.toFloat(), l.sheetY / sheetH.toFloat(), (l.sheetY + rowH) / sheetH.toFloat(), -PAD / RES.toFloat(), (l.width - PAD) / RES.toFloat(), top, top + rowH / RES.toFloat())
                }
                g.dispose()
                val sheet = Sheet()
                TextureUtil.prepareImage(sheet.id, 3, SHEET_W, sheetH)
                NativeImage(SHEET_W, sheetH, false).use { pixels ->
                    // White everywhere, so smoothing does not darken the edges.
                    for (py in 0 until sheetH) { for (px in 0 until SHEET_W) pixels.setPixelRGBA(px, py, image.getRGB(px, py) or 0xFFFFFF) }
                    pixels.upload(0, 0, 0, false)
                }
                GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D)
                Minecraft.getInstance().textureManager.register(texture, sheet)
            }

            override fun getGlyphInfo(c: Int, notFishy: Boolean): GlyphInfo = letters[c] ?: minecrafts(Style.DEFAULT_FONT).getGlyphInfo(c, notFishy)
            override fun getGlyph(c: Int): BakedGlyph {
                val letter = letters[c] ?: return minecrafts(Style.DEFAULT_FONT).getGlyph(c)
                if (letter.drawn == null) draw()
                return letter.drawn!!
            }
            override fun getRandomGlyph(info: GlyphInfo): BakedGlyph = minecrafts(Style.DEFAULT_FONT).getRandomGlyph(info)
            override fun whiteGlyph(): BakedGlyph = minecrafts(Style.DEFAULT_FONT).whiteGlyph()
        }
    }

    object Scissor {
        fun enableScissor(graphics: GuiGraphics, minX: Int, minY: Int, maxX: Int, maxY: Int) {
            val transform = ClientGuiScreen.currentTransform
            if (transform != null && transform.isScaled) {
                val gx1 = floor(transform.toGameX(minX.toDouble())).toInt()
                val gy1 = floor(transform.toGameY(minY.toDouble())).toInt()
                graphics.enableScissor(gx1, gy1, max(gx1, ceil(transform.toGameX(maxX.toDouble())).toInt()), max(gy1, ceil(transform.toGameY(maxY.toDouble())).toInt()))
            }
            else { graphics.enableScissor(minX, minY, max(minX, maxX), max(minY, maxY)) }
        }
    }

    /** Viewport transformation engine decoupling the Calculator Board coordinate space from Minecraft's global GUI scale. */
    class ViewportTransform {
        var scaleRatio = 1.0
        var virtualWidth = 0
        var virtualHeight = 0

        fun update(mc: Minecraft?) {
            val window = mc?.window ?: return
            val gameGuiScale = max(1, Math.round(window.guiScale).toInt())
            val boardScale = CoreStorage.settings.boardGuiScale.resolveEffectiveScale(gameGuiScale)
            scaleRatio = boardScale.toDouble() / gameGuiScale
            virtualWidth = max(320, window.width / boardScale)
            virtualHeight = max(240, window.height / boardScale)
        }

        /** Screen pixels per board GUI unit: the board's whole-number UI scale. */
        fun pixels() = Minecraft.getInstance().window.guiScale * scaleRatio
        val isScaled get() = abs(scaleRatio - 1.0) > EPS
        fun toVirtualX(rawX: Double) = rawX / scaleRatio
        fun toVirtualY(rawY: Double) = rawY / scaleRatio
        fun toGameX(virtualX: Double) = virtualX * scaleRatio
        fun toGameY(virtualY: Double) = virtualY * scaleRatio
        fun applyPose(pose: PoseStack) { if (isScaled) pose.scale(scaleRatio.toFloat(), scaleRatio.toFloat(), 1.0f) }
    }

    object RateParser {
        val FRACTION_PATTERN = Regex("^([0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)\\s*/\\s*([0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)\\s*([a-zA-Z]+)?$")
        val STANDARD_PATTERN = Regex("^([0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)\\s*(mb|b|su)?\\s*(?:/\\s*([a-zA-Z]+))?$")

        fun parseRate(input: String?, defaultUnit: RateUnit): OptionalDouble {
            val trimmed = lower((input ?: return OptionalDouble.empty()).trim { it <= ' ' })
            if (trimmed.isEmpty()) return OptionalDouble.empty()
            FRACTION_PATTERN.matchEntire(trimmed)?.groupValues?.let { g ->
                val numerator = g[1].toDouble()
                val denominator = g[2].toDouble()
                if (denominator > 0.00001 && numerator > 0.0) { return OptionalDouble.of(max(EPS, numerator / (denominator * resolveTimeFactor(g[3], defaultUnit)))) }
            }
            val standard = STANDARD_PATTERN.matchEntire(trimmed)?.groupValues ?: return OptionalDouble.empty()
            val value = standard[1].toDouble()
            if (value <= 0.0) return OptionalDouble.empty()
            return OptionalDouble.of(max(EPS, value * (if (standard[2] == "b") 1000.0 else 1.0) / resolveTimeFactor(standard[3], defaultUnit)))
        }

        fun resolveTimeFactor(unit: String, defaultUnit: RateUnit) = when (unit) {
            "" -> if (defaultUnit.isRecipeBatchMode) 1.0 else defaultUnit.factor
            "min", "m", "minute" -> 60.0
            "h", "hr", "hour" -> 3600.0
            "d", "day" -> 86400.0
            "t", "tick" -> 0.05
            else -> 1.0
        }
    }

    /** The board's colours, matching the web board's (web/style.css and C in web/js/draw.js). */
    object Theme {
        const val CANVAS = 0xFF1C1C1E.toInt()
        const val DOT = 0xFF2C2C31.toInt()
        const val PANEL = 0xFF202023.toInt()
        const val BAR = 0xFF18181A.toInt()
        const val LINE = 0xFF2E2E33.toInt()
        const val ROW_HOVER = 0xFF333339.toInt()
        const val CARD = 0xFF26272B.toInt()
        const val CARD_LINE = 0xFF3A3B41.toInt()
        const val HOVER_LINE = 0xFF5A5C64.toInt()
        const val SELECTED = 0xFFE0A84A.toInt()
        const val SLOT = 0xFF1D1D20.toInt()
        const val SLOT_LINE = 0xFF34353A.toInt()
        const val TEXT = 0xFFE6E6E9.toInt()
        const val MUTED = 0xFF9B9BA3.toInt()
        const val FAINT = 0xFF6C6C74.toInt()
        const val INPUT = 0xFF7AA7FF.toInt()
        const val OUTPUT = 0xFFF2A65A.toInt()
        const val POWER = 0xFF7FCF6A.toInt()
        const val PROBLEM = 0xFFE5534B.toInt()
        const val MODULE = 0xFFA58BD8.toInt()
        const val VOIDED = 0xFFC084FC.toInt()
        const val WIRE_ITEM = 0xFF8A8F99.toInt()
        const val WIRE_FLUID = 0xFF5FA8C8.toInt()
        /** Power wires and their rail: steam to steam machines and turbines. */
        const val WIRE_POWER = 0xFFF2D03B.toInt()
        /** Dims what is behind a pop-up. */
        const val SHADE = 0x77000000
        const val FUSION = 0xFFD07CE6.toInt()
        /** Runs, but not at full speed all the time. */
        const val CAUTION = 0xFFE6D05A.toInt()
        /** Card and box fill of a machine that can't run. */
        const val PROBLEM_FILL = 0xFF2E2426.toInt()

        /** Hover look for anything clickable: a lighter fill with a light outline. Draw it before the thing's text or icon. */
        fun hoverBox(g: GuiGraphics, x: Int, y: Int, w: Int, h: Int) {
            g.fill(x, y, x + w, y + h, ROW_HOVER)
            g.renderOutline(x, y, w, h, HOVER_LINE)
        }

        /** The same colour with a new alpha, 0 to 255. */
        fun alpha(color: Int, alpha: Int) = (alpha shl 24) or (color and 0x00FFFFFF)

        /** Tier colours as on the GTNH wiki's tier labels. */
        fun tier(tier: Voltage) = when (tier) {
            null -> MUTED
            Voltage.ULV -> 0xFFFF5555.toInt()
            Voltage.LV -> 0xFF778899.toInt()
            Voltage.MV -> 0xFFFF8C00.toInt()
            Voltage.HV -> 0xFFFFD700.toInt()
            Voltage.EV -> 0xFF696969.toInt()
            Voltage.IV -> 0xFF4169E1.toInt()
            Voltage.LuV -> 0xFFFF00FF.toInt()
            Voltage.ZPM -> 0xFF48D1CC.toInt()
            Voltage.UV -> 0xFF008000.toInt()
            Voltage.UHV -> 0xFF8B0000.toInt()
            Voltage.UEV -> 0xFF8B008B.toInt()
            Voltage.UIV -> 0xFF0000CD.toInt()
            Voltage.UXV -> 0xFFFF4500.toInt()
            Voltage.OpV -> 0xFFDC143C.toInt()
            Voltage.MAX -> 0xFFBDB76B.toInt()
        }
    }

    /**
     * Tier labels as on the GTNH wiki, from its CSS: every label is 3 em wide, with a thick stripe of the tier colour as its left border, a thin
     * grey border on the other sides, and the top right and bottom left corners rounded; the name in Arial Black. Each tier's label is drawn once
     * as a picture with Java's own 2D drawing, then shown as plain coloured blocks. Not as text or a texture: the Dark Mode Everywhere mod
     * recolours both, which turned the dark name white. A null tier is "Auto", striped with every tier's colour.
     */
    object TierLabel {
        const val WIDTH = 24
        const val HEIGHT = 10
        /** Picture pixels per board pixel, so the label stays sharp when the board is zoomed or scaled up. */
        const val RES = 4
        class Run(val y: Int, val x0: Int, val x1: Int, val argb: Int)
        class Picture(val runs: List<Run>)
        val CACHE = ConcurrentHashMap<String, Picture>()
        fun picture(tier: Voltage?): Picture = CACHE.computeIfAbsent(tier?.name ?: "Auto") { make(tier) }

        /** Draws the label with its top left at x, y. Returns its width. */
        fun draw(graphics: GuiGraphics, tier: Voltage?, x: Int, y: Int): Int {
            val picture = picture(tier)
            graphics.pose().pushPose()
            graphics.pose().translate(x.toFloat(), y.toFloat(), 0f)
            graphics.pose().scale(1.0f / RES, 1.0f / RES, 1.0f)
            graphics.drawManaged { for (run in picture.runs) graphics.fill(run.x0, run.y, run.x1, run.y + 1, run.argb) }
            graphics.pose().popPose()
            return WIDTH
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

        fun make(tier: Voltage?): Picture {
            val name = tier?.name ?: "Auto"
            val w = WIDTH * RES
            val h = HEIGHT * RES
            // The wiki's sizes: 0.4 em stripe, 0.08 em border, 0.5 em corners
            val em = 7.0 * RES
            val stripe = 0.4 * em
            val border = 0.08 * em
            val image = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
            val g = image.createGraphics()
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
            val outer = box(0.0, 0.0, w.toDouble(), h.toDouble(), 0.5 * em, 0.5 * em)
            g.color = java.awt.Color(0x696969)
            g.fill(outer)
            // The stripe meets the thin borders on a slant. Auto runs LV to UV top to bottom.
            g.clip = outer
            if (tier == null) { g.paint = LinearGradientPaint(0f, 0f, 0f, h.toFloat(), FloatArray(8) { it / 7f }, Array(8) { java.awt.Color(Theme.tier(Voltage.entries[it + 1]) and 0xFFFFFF) }) }
            else { g.color = java.awt.Color(Theme.tier(tier) and 0xFFFFFF) }
            g.fill(Path2D.Double().apply {
                moveTo(0.0, 0.0)
                lineTo(stripe * 1.25, border * 1.25)
                lineTo(stripe * 1.25, h - border * 1.25)
                lineTo(0.0, h.toDouble())
                closePath()
            })
            g.clip = null
            g.color = java.awt.Color(0xEAECF0)
            g.fill(box(stripe, border, w - border, h - border, 0.1 * em, 0.42 * em))
            g.font = java.awt.Font("Arial Black", java.awt.Font.PLAIN, em.toInt())
            g.color = java.awt.Color(0x202122)
            g.drawString(name, ((stripe + w - border - g.fontMetrics.getStringBounds(name, g).width) / 2).toFloat(), 0.8f * h)
            g.dispose()
            // Row by row, one block for each stretch of the same colour.
            val runs = ArrayList<Run>()
            for (py in 0 until h) {
                var start = 0
                var current = image.getRGB(0, py)
                for (px in 1..w) {
                    val argb = if (px < w) image.getRGB(px, py) else 0
                    if (px < w && argb == current) continue
                    if ((current ushr 24) != 0) runs.add(Run(py, start, px, current))
                    start = px
                    current = argb
                }
            }
            return Picture(runs.toList())
        }
    }

    object Colors {
        class Oklab(val L: Float, val a: Float, val b: Float)

        fun interpolateOklab(colorA: Int, colorB: Int, t: Float): Int {
            if (t <= 0.0f) return colorA
            if (t >= 1.0f) return colorB
            if (colorA == colorB) return colorA
            val alpha = min(255, max(0, Math.round((1.0f - t) * ((colorA shr 24) and 0xFF) + t * ((colorB shr 24) and 0xFF))))
            val lab1 = sRgbToOklab(colorA)
            val lab2 = sRgbToOklab(colorB)
            return oklabToSRgb(alpha, (1.0f - t) * lab1.L + t * lab2.L, (1.0f - t) * lab1.a + t * lab2.a, (1.0f - t) * lab1.b + t * lab2.b)
        }

        fun sRgbToOklab(argb: Int): Oklab {
            val rLin = sRgbToLinear(((argb shr 16) and 0xFF) / 255.0f)
            val gLin = sRgbToLinear(((argb shr 8) and 0xFF) / 255.0f)
            val bLin = sRgbToLinear((argb and 0xFF) / 255.0f)
            val lRoot = Math.cbrt((0.4122214708f * rLin + 0.5363325363f * gLin + 0.0514459929f * bLin).toDouble()).toFloat()
            val mRoot = Math.cbrt((0.2119034982f * rLin + 0.6806995451f * gLin + 0.1073969566f * bLin).toDouble()).toFloat()
            val sRoot = Math.cbrt((0.0883024619f * rLin + 0.2817188376f * gLin + 0.6299787005f * bLin).toDouble()).toFloat()
            return Oklab(0.2104542553f * lRoot + 0.7936177850f * mRoot - 0.0040720468f * sRoot, 1.9779984951f * lRoot - 2.4285922050f * mRoot + 0.4505937099f * sRoot, 0.0259040371f * lRoot + 0.7827717662f * mRoot - 0.8086757660f * sRoot)
        }

        fun oklabToSRgb(alpha: Int, L: Float, a: Float, b: Float): Int {
            val lRoot = L + 0.3963377774f * a + 0.2158037573f * b
            val mRoot = L - 0.1055613458f * a - 0.0638541728f * b
            val sRoot = L - 0.0894841775f * a - 1.2914855480f * b
            val l = lRoot * lRoot * lRoot
            val m = mRoot * mRoot * mRoot
            val s = sRoot * sRoot * sRoot
            val r = clampChannel(linearToSRgb(+4.0767439362f * l - 3.3077115913f * m + 0.2309699292f * s))
            val g = clampChannel(linearToSRgb(-1.2684380046f * l + 2.6097574011f * m - 0.3413193965f * s))
            val bChannel = clampChannel(linearToSRgb(-0.0041960863f * l - 0.7034186147f * m + 1.7076147010f * s))
            return (alpha shl 24) or (r shl 16) or (g shl 8) or bChannel
        }

        fun sRgbToLinear(c: Float) = if (c <= 0.04045f) c / 12.92f else Math.pow(((c + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
        fun linearToSRgb(c: Float) = if (c <= 0.0031308f) 12.92f * c else 1.055f * Math.pow(c.toDouble(), (1.0f / 2.4f).toDouble()).toFloat() - 0.055f
        fun clampChannel(c: Float) = min(255, max(0, Math.round(c * 255.0f)))
    }

    /** Render Profiler (debug setting): smoothed time per part of the board. */
    object Profiler {
        val timers = LinkedHashMap<String, SubsystemTimer>()
        var frameStartNano = 0L
        var currentSectionStartNano = 0L
        var currentSectionName: String? = null
        var totalFrameTimeMs = 0.0
        var lastBoardMs = 0.0
        var restOfGameMs = 0.0
        var slowestMs = 0.0
        var slowestThisSecondMs = 0.0
        var fps = 60
        var frameCounter = 0
        var lastFpsUpdateNano = 0L
        class SubsystemTimer { var emaDurationMs = 0.0 }

        fun startFrame() {
            val now = System.nanoTime()
            if (frameStartNano != 0L) {
                // Whole game frame since the last board frame; what the board did not use went to the world and the rest of the game.
                val gameFrameMs = (now - frameStartNano) / 1_000_000.0
                if (gameFrameMs < 1000.0) {
                    restOfGameMs = restOfGameMs * 0.85 + max(0.0, gameFrameMs - lastBoardMs) * 0.15
                    slowestThisSecondMs = max(slowestThisSecondMs, gameFrameMs)
                }
            }
            frameStartNano = now
            currentSectionStartNano = now
            currentSectionName = null
            frameCounter++
            if (now - lastFpsUpdateNano >= 1_000_000_000L) {
                fps = frameCounter
                frameCounter = 0
                lastFpsUpdateNano = now
                slowestMs = slowestThisSecondMs
                slowestThisSecondMs = 0.0
            }
        }

        fun startSection(sectionName: String) {
            endSection()
            currentSectionName = sectionName
        }

        fun endSection() {
            val now = System.nanoTime()
            currentSectionName?.let { name ->
                val ms = (now - currentSectionStartNano) / 1_000_000.0
                val timer = timers.computeIfAbsent(name) { SubsystemTimer() }
                timer.emaDurationMs = if (timer.emaDurationMs == 0.0) ms else timer.emaDurationMs * 0.85 + ms * 0.15
            }
            currentSectionName = null
            currentSectionStartNano = now
        }

        fun endFrame() {
            endSection()
            lastBoardMs = (System.nanoTime() - frameStartNano) / 1_000_000.0
            totalFrameTimeMs = if (totalFrameTimeMs == 0.0) lastBoardMs else totalFrameTimeMs * 0.85 + lastBoardMs * 0.15
        }

        fun render(graphics: GuiGraphics, font: Font, screenWidth: Int, screenHeight: Int, bottomOffset: Int) {
            val panelW = 184
            val rowH = 11
            val panelH = 16 + (timers.size + 3) * rowH + 6
            val x = screenWidth - panelW - 8
            val y = screenHeight - bottomOffset - panelH - 4
            graphics.fill(x, y, x + panelW, y + panelH, Theme.PANEL)
            graphics.fill(x, y, x + panelW, y + 15, Theme.BAR)
            graphics.renderOutline(x, y, panelW, panelH, Theme.LINE)
            // The game's Max Framerate (260 means unlimited); at the cap, Rest of Game is mostly waiting.
            val maxFps = Minecraft.getInstance().options.framerateLimit().get()
            val fpsStr = "$fps" + (if (maxFps < 260) " / $maxFps" else "") + " FPS"
            graphics.drawString(font, text("gui.gtcalcboard.debug.profiler_title"), x + 6, y + 4, Theme.TEXT, false)
            graphics.drawString(font, fpsStr, x + panelW - font.width(fpsStr) - 6, y + 4, Theme.MUTED, false)
            var curY = y + 18
            for ((name, timer) in timers) {
                renderMetricRow(graphics, font, x, curY, panelW, name, timer.emaDurationMs, 1.0, 4.0)
                curY += rowH
            }
            graphics.fill(x + 4, curY + 1, x + panelW - 4, curY + 2, Theme.LINE)
            renderMetricRow(graphics, font, x, curY + 3, panelW, text("gui.gtcalcboard.debug.total_frame"), totalFrameTimeMs, 8.0, 16.0)
            renderMetricRow(graphics, font, x, curY + 3 + rowH, panelW, text("gui.gtcalcboard.debug.rest_of_game"), restOfGameMs, 8.0, 16.0)
            renderMetricRow(graphics, font, x, curY + 3 + 2 * rowH, panelW, text("gui.gtcalcboard.debug.slowest_frame"), slowestMs, 8.0, 16.0)
        }

        /** Green below greenMs, yellow below yellowMs, red above. Whole frames are judged against 60 FPS. */
        fun renderMetricRow(graphics: GuiGraphics, font: Font, x: Int, y: Int, w: Int, label: String, ms: Double, greenMs: Double, yellowMs: Double) {
            val valStr = fmt("%.2f ms", ms)
            graphics.drawString(font, label, x + 6, y, Theme.MUTED, false)
            graphics.drawString(font, valStr, x + w - font.width(valStr) - 6, y, if (ms < greenMs) Theme.POWER else if (ms < yellowMs) Theme.CAUTION else Theme.PROBLEM, false)
        }
    }

    /** Identifies one slot of a machine. */
    data class PortRef(val nodeId: String, val side: Side, val portIndex: Int)

    /** Pure geometry and allocation policy, independent of the window's GUI scale. */
    class ImageBounds {
        var left = Double.POSITIVE_INFINITY
        var top = Double.POSITIVE_INFINITY
        var right = Double.NEGATIVE_INFINITY
        var bottom = Double.NEGATIVE_INFINITY

        fun include(x: Double, y: Double, width: Double, height: Double) {
            if (!x.isFinite() || !y.isFinite() || !width.isFinite() || !height.isFinite() || width < 0 || height < 0 || !(x + width).isFinite() || !(y + height).isFinite()) { throw IllegalArgumentException("Invalid flow geometry") }
            left = min(left, x)
            top = min(top, y)
            right = max(right, x + width)
            bottom = max(bottom, y + height)
        }

        fun plan(maxTextureSize: Int): Plan {
            if (left == Double.POSITIVE_INFINITY) throw IllegalArgumentException("empty")
            val x = floor(left) - PADDING
            val y = floor(top) - PADDING
            val w = (ceil(right) + PADDING - x) * SCALE
            val h = (ceil(bottom) + PADDING - y) * SCALE
            // Never silently shrink labels to fit an allocation limit.
            if (w > maxTextureSize || h > maxTextureSize || w * h > MAX_PIXELS || w < 1 || h < 1) throw IllegalArgumentException("too_large")
            return Plan(x, y, w.toInt(), h.toInt())
        }

        class Plan(val left: Double, val top: Double, val width: Int, val height: Int)

        companion object {
            const val SCALE = 2
            const val PADDING = 24
            const val MAX_PIXELS = 16_777_216L
        }
    }

    /** Isolates desktop AWT from Minecraft's forced headless JVM, without external utilities. */
    object PngClipboard {
        @Volatile var owner: Process? = null
        var helper: Path? = null

        init { Runtime.getRuntime().addShutdownHook(Thread({ owner?.destroy() }, "gtcalcboard-clipboard-shutdown")) }

        @Synchronized fun copy(png: ByteArray) {
            val jar = helper ?: Files.createTempDirectory("gtcalcboard-clipboard-").let { directory ->
                directory.toFile().deleteOnExit()
                directory.resolve("clipboard.jar").also { jar ->
                    jar.toFile().deleteOnExit()
                    (PngClipboard::class.java.getResourceAsStream("/gtcalcboard-clipboard.jar") ?: throw IOException("Clipboard helper missing from mod JAR")).use { Files.copy(it, jar) }
                    helper = jar
                }
            }
            val java = Path.of(System.getProperty("java.home"), "bin", if (System.getProperty("os.name", "").startsWith("Windows")) "java.exe" else "java")
            val next = ProcessBuilder(java.toString(), "-Xmx256m", "-Djava.awt.headless=false", "-jar", jar.toString(), ProcessHandle.current().pid().toString()).redirectError(ProcessBuilder.Redirect.DISCARD).start()
            var ready = false
            try {
                next.outputStream.use { it.write(png) }
                val output = BufferedReader(InputStreamReader(next.inputStream, StandardCharsets.UTF_8))
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
                while (System.nanoTime() < deadline && next.isAlive) {
                    if (output.ready() && output.readLine() == "READY") {
                        ready = true
                        break
                    }
                    Thread.sleep(25)
                }
                if (!ready) throw IOException("Desktop image clipboard helper failed or timed out")
                val previous = owner
                owner = next
                previous?.destroy()
            } finally { if (!ready) next.destroyForcibly() }
        }
    }

    /** Draws into a picture instead of the screen, in its own pixels, then puts every bit of graphics state back as it was. */
    object OffScreen {
        /** open makes or picks the picture and done lets go of it; both run while the old state is kept. */
        fun <T> draw(open: () -> TextureTarget, done: (TextureTarget) -> Unit, draw: (GuiGraphics, TextureTarget) -> T): T {
            val viewport = IntArray(4)
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport)
            val drawTarget = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)
            val readTarget = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING)
            val blend = GL11.glIsEnabled(GL11.GL_BLEND)
            val blendFunction = intArrayOf(GL14.GL_BLEND_SRC_RGB, GL14.GL_BLEND_DST_RGB, GL14.GL_BLEND_SRC_ALPHA, GL14.GL_BLEND_DST_ALPHA).map { GL11.glGetInteger(it) }
            val shaderColor = RenderSystem.getShaderColor().clone()
            val depthFunction = GL11.glGetInteger(GL11.GL_DEPTH_FUNC)
            val depthWrite = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK)
            val depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST)
            val scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)
            val scissorBox = IntArray(4)
            GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, scissorBox)
            val projection = Matrix4f(RenderSystem.getProjectionMatrix())
            val sorting = RenderSystem.getVertexSorting()
            val modelView = RenderSystem.getModelViewStack()
            var target: TextureTarget? = null
            var graphics: GuiGraphics? = null
            modelView.pushPose()
            try {
                RenderSystem.disableScissor()
                val picture = open().also { target = it }
                picture.clear(Minecraft.ON_OSX)
                picture.bindWrite(true)
                modelView.setIdentity()
                modelView.translate(0f, 0f, -11000f)
                RenderSystem.applyModelViewMatrix()
                RenderSystem.setProjectionMatrix(Matrix4f().setOrtho(0f, picture.width.toFloat(), picture.height.toFloat(), 0f, 1000f, 21000f), VertexSorting.ORTHOGRAPHIC_Z)
                RenderSystem.setShaderColor(1f, 1f, 1f, 1f)
                RenderSystem.depthMask(true)
                RenderSystem.enableDepthTest()
                RenderSystem.depthFunc(GL11.GL_LEQUAL)
                return draw(GuiGraphics(Minecraft.getInstance(), Minecraft.getInstance().renderBuffers().bufferSource()).also { graphics = it }, picture)
            } finally {
                // Do not leave half-drawn batches to be drawn into the next on-screen frame.
                try { graphics?.flush() } finally {
                    target?.let(done)
                    GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawTarget)
                    GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readTarget)
                    RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3])
                    modelView.popPose()
                    RenderSystem.applyModelViewMatrix()
                    RenderSystem.setProjectionMatrix(projection, sorting)
                    RenderSystem.setShaderColor(shaderColor[0], shaderColor[1], shaderColor[2], shaderColor[3])
                    RenderSystem.depthFunc(depthFunction)
                    RenderSystem.depthMask(depthWrite)
                    RenderSystem.blendFuncSeparate(blendFunction[0], blendFunction[1], blendFunction[2], blendFunction[3])
                    if (blend) RenderSystem.enableBlend() else RenderSystem.disableBlend()
                    if (depth) RenderSystem.enableDepthTest() else RenderSystem.disableDepthTest()
                    if (scissor) RenderSystem.enableScissor(scissorBox[0], scissorBox[1], scissorBox[2], scissorBox[3]) else RenderSystem.disableScissor()
                }
            }
        }
    }

    /** Off-screen full-page export. The live screen is never panned, resized, or deselected. */
    object PngExporter {
        /** Accessed only on the Minecraft thread; also prevents queued captures retaining large images. */
        var busy = Toggle.OFF

        fun request(screen: ClientGuiScreen) {
            if (busy == Toggle.ON) {
                toast("gui.gtcalcboard.png.busy")
                return
            }
            // Run at the start of a subsequent frame, outside the toolbar's active render batch.
            screen.requestPngCapture()
            toast("gui.gtcalcboard.png.working")
        }

        fun capture(screen: ClientGuiScreen) {
            if (busy == Toggle.ON) return
            busy = Toggle.ON
            try {
                RenderSystem.assertOnRenderThread()
                val (image, plan) = draw(screen)
                CompletableFuture.runAsync { finish(image, plan) }
            } catch (e: IllegalArgumentException) {
                busy = Toggle.OFF
                if (e.message == "empty" || e.message == "too_large") { toast(if (e.message == "empty") "gui.gtcalcboard.png.empty" else "gui.gtcalcboard.png.too_large") }
                else {
                    CalcBoardMod.LOGGER.error("Invalid flow geometry during PNG capture", e)
                    toast("gui.gtcalcboard.png.failed")
                }
            } catch (e: Throwable) {
                if (e !is Exception && e !is OutOfMemoryError) throw e
                busy = Toggle.OFF
                CalcBoardMod.LOGGER.error("Flow PNG capture failed", e)
                toast("gui.gtcalcboard.png.failed")
            }
        }

        /** The whole page as a picture. Throws IllegalArgumentException "empty" or "too_large". */
        fun draw(screen: ClientGuiScreen): Pair<NativeImage, ImageBounds.Plan> {
            val graph = screen.graph
            val nodes = graph.nodes.map { ClientGuiCard(it, screen) }
            val widgets = nodes.associateBy { it.node.id }
            val bounds = ImageBounds()
            for (card in nodes) { bounds.include(card.node.posX, card.node.posY, card.node.cardWidth.toDouble(), card.height.toDouble()) }
            for (box in graph.boxes) { bounds.include(box.posX, box.posY, box.width, box.height) }
            for (note in graph.stickyNotes) { bounds.include(note.posX, note.posY, note.width, note.height) }
            val path = FloatArray(ClientRender.Connections.PATH_SIZE)
            for (edge in graph.connections) {
                val p = ClientRender.Wires.resolveWireEndpointsForWidgets(graph, { widgets[it.id] }, edge) ?: continue
                val points = ClientRender.Connections.path(p.x1, p.y1, p.x2, p.y2, p.fromDirX, p.toDirX, Float.NaN, path)
                for (i in 0 until points) bounds.include(path[2 * i].toDouble(), path[2 * i + 1].toDouble(), 0.0, 0.0)
            }
            val plan = bounds.plan(RenderSystem.maxSupportedTextureSize())
            return render(screen, nodes, widgets, plan) to plan
        }

        fun render(screen: ClientGuiScreen, nodes: List<ClientGuiCard>, widgets: Map<String, ClientGuiCard>, plan: ImageBounds.Plan): NativeImage = ClientRender.ExportScope().use {
            OffScreen.draw({ TextureTarget(plan.width, plan.height, true, Minecraft.ON_OSX).also { it.setClearColor(0.055f, 0.065f, 0.085f, 1.0f) } }, { it.destroyBuffers() }) { g, target ->
                g.pose().scale(ImageBounds.SCALE.toFloat(), ImageBounds.SCALE.toFloat(), 1f)
                g.pose().translate(-plan.left, -plan.top, 0.0)
                val graph = screen.graph
                val right = plan.left + plan.width / ImageBounds.SCALE.toDouble()
                val bottom = plan.top + plan.height / ImageBounds.SCALE.toDouble()
                // Coordinates outside the content avoid hover effects, including negative-position boards.
                val mouse = -Double.MAX_VALUE
                ClientRenderBox.renderBoxes(g, graph, mouse, mouse, null, emptySet(), plan.left, right, plan.top, bottom)
                ClientRender.Notes.renderNotes(g, graph, mouse, mouse, emptySet(), plan.left, right, plan.top, bottom)
                ClientRender.Wires().renderWires(g, screen, graph, mouse, mouse, plan.left, right, plan.top, bottom, ImageBounds.SCALE.toDouble(), { widgets[it.id] })
                for (i in nodes.indices) {
                    g.pose().pushPose()
                    g.pose().translate(0f, 0f, 1 + i * min(0.5f, 1000.0f / nodes.size))
                    nodes[i].render(g, Int.MIN_VALUE, Int.MIN_VALUE, 0f)
                    g.pose().popPose()
                }
                g.flush()
                Screenshot.takeScreenshot(target)
            }
        }

        /** Saves the picture in screenshots/gtcalcboard, then copies it. */
        fun finish(image: NativeImage, plan: ImageBounds.Plan) {
            try {
                image.use {
                    val png = image.asByteArray()
                    val directory = File(CoreStorage.saveDirectory.parentFile, "screenshots/gtcalcboard").toPath()
                    Files.createDirectories(directory)
                    val file = Files.createTempFile(directory, "flow-", ".png")
                    Files.write(file, png)
                    try {
                        PngClipboard.copy(png)
                        notifyResult("gui.gtcalcboard.png.copied", plan.width, plan.height)
                    } catch (e: Throwable) {
                        if (e !is Exception && e !is LinkageError) throw e
                        // Headless launchers, clipboard ownership, and unsupported desktop backends can fail.
                        CalcBoardMod.LOGGER.warn("Image clipboard unavailable; saved flow to {}", file, e)
                        notifyResult("gui.gtcalcboard.png.saved", file.toAbsolutePath().toString())
                    }
                }
            } catch (e: Throwable) {
                if (e !is Exception && e !is OutOfMemoryError) throw e
                CalcBoardMod.LOGGER.error("Flow PNG encoding/copy failed", e)
                notifyResult("gui.gtcalcboard.png.failed")
            } finally { Minecraft.getInstance().execute { busy = Toggle.OFF } }
        }

        fun toast(key: String, vararg args: Any?) { ClientGuiWidgets.Notice.show(Component.translatable(key, *args)) }
        fun notifyResult(key: String, vararg args: Any?) { Minecraft.getInstance().execute { toast(key, *args) } }
    }

    /** Manages persistent client-wide preferences and one-time state flags across worlds and servers. */
    object Prefs {
        val GSON: Gson = GsonBuilder().setPrettyPrinting().create()
        var hasSeenWelcomeMessage = Toggle.OFF
        var preserveUnits = Toggle.ON
        var preferredTimeUnit = RateUnit.PER_SECOND
        var preferredFluidUnitMode = FluidUnit.AUTO
        var loaded = Toggle.OFF
        /** getSaveDirectory() creates the folder, so save() needs no mkdirs. */
        val preferencesFile get() = File(CoreStorage.saveDirectory, "client_preferences.json")
        @Synchronized fun ensureLoaded() { if (loaded == Toggle.OFF) load() }

        val isWelcomeMessageSeen: Boolean
            @Synchronized get() {
                ensureLoaded()
                return hasSeenWelcomeMessage == Toggle.ON
            }

        @Synchronized fun markWelcomeMessageSeen() {
            ensureLoaded()
            if (hasSeenWelcomeMessage == Toggle.OFF) {
                hasSeenWelcomeMessage = Toggle.ON
                save()
            }
        }

        val isPreserveUnitPreferences: Boolean
            @Synchronized get() {
                ensureLoaded()
                return preserveUnits == Toggle.ON
            }

        @Synchronized fun setPreserveUnitPreferences(preserve: Toggle) {
            ensureLoaded()
            preserveUnits = preserve
            save()
        }

        @Synchronized fun onTimeUnitChanged(unit: RateUnit) {
            ensureLoaded()
            if (preserveUnits == Toggle.ON) {
                preferredTimeUnit = unit
                save()
            }
        }

        @Synchronized fun onFluidUnitModeChanged(mode: FluidUnit?) {
            ensureLoaded()
            if (preserveUnits == Toggle.ON && mode != null) {
                preferredFluidUnitMode = mode
                save()
            }
        }

        @Synchronized fun applyPreferences() {
            ensureLoaded()
            if (preserveUnits == Toggle.ON) {
                CoreStorage.settings.timeUnit = preferredTimeUnit
                CoreStorage.settings.fluidUnitMode = preferredFluidUnitMode
            }
            ClientGuiFormat.activeTimeUnit = CoreStorage.settings.timeUnit
            ClientGuiFormat.activeFluidUnitMode = CoreStorage.settings.fluidUnitMode
        }

        fun load() {
            loaded = Toggle.ON
            val file = preferencesFile
            if (!file.exists()) return
            try {
                FileReader(file, StandardCharsets.UTF_8).use { reader ->
                    val json = JsonParser.parseReader(reader).asJsonObject
                    if (json.has("hasSeenWelcomeMessage")) { hasSeenWelcomeMessage = toggle(json.get("hasSeenWelcomeMessage").asBoolean) }
                    if (json.has("preserveUnitPreferences")) { preserveUnits = toggle(json.get("preserveUnitPreferences").asBoolean) }
                    try { preferredTimeUnit = RateUnit.valueOf(json.get("preferredTimeUnit").asString) } catch (ignored: Exception) {}
                    try { preferredFluidUnitMode = FluidUnit.valueOf(json.get("preferredFluidUnitMode").asString) } catch (ignored: Exception) {}
                }
            } catch (t: Throwable) { CalcBoardMod.LOGGER.warn("[GTCalcBoard] Failed to load client preferences: {}", t.message) }
        }

        fun save() {
            val json = JsonObject()
            json.addProperty("hasSeenWelcomeMessage", hasSeenWelcomeMessage == Toggle.ON)
            json.addProperty("preserveUnitPreferences", preserveUnits == Toggle.ON)
            json.addProperty("preferredTimeUnit", preferredTimeUnit.name)
            json.addProperty("preferredFluidUnitMode", preferredFluidUnitMode.name)
            try { FileWriter(preferencesFile, StandardCharsets.UTF_8).use { GSON.toJson(json, it) } } catch (t: Throwable) { CalcBoardMod.LOGGER.warn("[GTCalcBoard] Failed to save client preferences: {}", t.message) }
        }
    }

    /** Selection, marquee selection, and delete / copy / cut / paste / duplicate. */
    class Selection {
        val selectedNodeIds = HashSet<String>()
        val selectedNoteIds = HashSet<String>()
        val selectedBoxIds = HashSet<String>()
        val selectedPorts = HashSet<PortRef>()
        var lastSelectedPort: PortRef? = null
        fun isSelected(id: String?) = id != null && (id in selectedNodeIds || id in selectedNoteIds || id in selectedBoxIds)
        fun isNodeSelected(id: String?) = id != null && id in selectedNodeIds
        fun isNoteSelected(id: String?) = id != null && id in selectedNoteIds
        fun isBoxSelected(id: String?) = id != null && id in selectedBoxIds
        fun isPortSelected(nodeId: String?, side: Side, portIndex: Int) = nodeId != null && PortRef(nodeId, side, portIndex) in selectedPorts
        fun isPortSelected(port: PortRef?) = port != null && port in selectedPorts
        fun hasSelectedPorts() = selectedPorts.isNotEmpty()
        val isEmpty get() = selectedNodeIds.isEmpty() && selectedNoteIds.isEmpty() && selectedBoxIds.isEmpty() && selectedPorts.isEmpty()
        fun size() = selectedNodeIds.size + selectedNoteIds.size + selectedBoxIds.size + selectedPorts.size
        fun select(id: String?, multi: Toggle) { addAfterClear(selectedNodeIds, id, multi) }
        fun selectNote(id: String?, multi: Toggle) { addAfterClear(selectedNoteIds, id, multi) }
        fun selectBox(id: String?, multi: Toggle) { addAfterClear(selectedBoxIds, id, multi) }

        fun addAfterClear(set: MutableSet<String>, id: String?, multi: Toggle) {
            if (multi == Toggle.OFF) clear()
            if (id != null) set.add(id)
        }

        fun deselectNode(id: String?) {
            if (id == null) return
            selectedNodeIds.remove(id)
            selectedPorts.removeIf { it.nodeId == id }
        }

        fun toggle(id: String?) { flip(selectedNodeIds, id) }
        fun toggleNote(id: String?) { flip(selectedNoteIds, id) }
        fun toggleBox(id: String?) { flip(selectedBoxIds, id) }
        fun flip(set: MutableSet<String>, id: String?) { if (id != null && !set.remove(id)) set.add(id) }

        fun selectPort(nodeId: String?, side: Side, portIndex: Int, multi: Toggle) {
            if (multi == Toggle.OFF) clear()
            if (nodeId == null) return
            val ref = PortRef(nodeId, side, portIndex)
            lastSelectedPort = ref
            selectedPorts.add(ref)
        }

        fun togglePort(nodeId: String?, side: Side, portIndex: Int) {
            if (nodeId == null) return
            val ref = PortRef(nodeId, side, portIndex)
            if (selectedPorts.remove(ref)) { if (ref == lastSelectedPort) lastSelectedPort = null }
            else {
                selectedPorts.add(ref)
                lastSelectedPort = ref
            }
        }

        fun selectPortRange(nodeId: String?, side: Side, targetPortIndex: Int) {
            if (nodeId == null) return
            val last = lastSelectedPort
            if (last != null && last.nodeId == nodeId && last.side == side) { for (i in min(last.portIndex, targetPortIndex)..max(last.portIndex, targetPortIndex)) selectedPorts.add(PortRef(nodeId, side, i)) }
            else { selectPort(nodeId, side, targetPortIndex, Toggle.ON) }
        }

        fun clearPorts() {
            selectedPorts.clear()
            lastSelectedPort = null
        }

        fun clear() {
            selectedNodeIds.clear()
            selectedNoteIds.clear()
            selectedBoxIds.clear()
            clearPorts()
        }

        fun selectAll(screen: ClientGuiScreen) {
            clear()
            val graph = screen.graph
            graph.nodes.forEach { selectedNodeIds.add(it.id) }
            graph.stickyNotes.forEach { selectedNoteIds.add(it.id) }
            graph.boxes.forEach { selectedBoxIds.add(it.id) }
            ClientTutorial.onSelectAll()
        }

        fun deleteSelection(screen: ClientGuiScreen) {
            if (isEmpty) return
            val count = size()
            val result = CoreHistory.Deleter.delete(screen.graph, selectedNodeIds, selectedNoteIds, selectedBoxIds)
            screen.recordCommand(result.command)
            clear()
            screen.rebuildWidgets()
            screen.markSummaryDirty()
            result.removedNodes.forEach { ClientTutorial.onNodeRemoved(it) }
            ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.deleted_components", count.toString()))
        }

        fun copySelection(screen: ClientGuiScreen) {
            if (isEmpty) return
            CoreStorageNodes.Clipboard.copy(screen.graph, selectedNodeIds, selectedNoteIds, selectedBoxIds)
            ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.copied_components", size().toString()))
        }

        fun pasteSelection(screen: ClientGuiScreen, canvasX: Double, canvasY: Double) {
            if (!CoreStorageNodes.Clipboard.hasContent()) return
            val res = CoreStorageNodes.Clipboard.paste(screen.graph, canvasX, canvasY)
            if (res.isEmpty) return
            val commands = ArrayList<CoreHistory.Command>()
            if (res.nodes.isNotEmpty() || res.edges.isNotEmpty()) { commands.add(CoreHistory.AddNodes(res.nodes, res.edges, "Paste nodes")) }
            if (res.notes.isNotEmpty()) { commands.add(CoreHistory.AddNotes(res.notes, "Paste sticky notes")) }
            if (res.boxes.isNotEmpty()) { commands.add(CoreHistory.AddBoxes(res.boxes, "Paste frames")) }
            recordAll(screen, commands, "Paste ${res.size()} components")
            clear()
            res.nodes.forEach { selectedNodeIds.add(it.id) }
            res.notes.forEach { selectedNoteIds.add(it.id) }
            res.boxes.forEach { selectedBoxIds.add(it.id) }
            screen.rebuildWidgets()
            screen.markSummaryDirty()
            ClientTutorial.onPasted()
            ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.pasted_components", res.size().toString()))
        }

        fun cutSelection(screen: ClientGuiScreen) {
            if (isEmpty) return
            val graph = screen.graph
            val count = size()
            CoreStorageNodes.Clipboard.copy(graph, selectedNodeIds, selectedNoteIds, selectedBoxIds)
            val removedNodes = graph.nodes.filter { it.id in selectedNodeIds }
            val removedEdges = graph.connections.filter { it.fromNodeId in selectedNodeIds || it.toNodeId in selectedNodeIds }
            val removedNotes = graph.stickyNotes.filter { it.id in selectedNoteIds }
            val removedBoxes = graph.boxes.filter { it.id in selectedBoxIds }
            for (n in removedNodes) {
                graph.removeNode(n.id)
                if (n.isModule) { CoreSolverModules.removeModuleSubPageSafely(n.subPageId) }
            }
            removedEdges.forEach { graph.removeConnection(it) }
            removedNotes.forEach { graph.removeStickyNote(it) }
            removedBoxes.forEach { graph.removeBox(it) }
            val commands = ArrayList<CoreHistory.Command>()
            if (removedNodes.isNotEmpty() || removedEdges.isNotEmpty()) { commands.add(CoreHistory.RemoveNodes(removedNodes, removedEdges, "Cut nodes")) }
            if (removedNotes.isNotEmpty()) { commands.add(CoreHistory.RemoveNotes(removedNotes, "Cut sticky notes")) }
            if (removedBoxes.isNotEmpty()) { commands.add(CoreHistory.RemoveBoxes(removedBoxes, "Cut frames")) }
            recordAll(screen, commands, "Cut $count components")
            clear()
            screen.rebuildWidgets()
            screen.markSummaryDirty()
            ClientTutorial.onCut()
            ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.cut_components", count.toString()))
        }

        fun duplicateSelection(screen: ClientGuiScreen, mouseX: Double, mouseY: Double) {
            if (isEmpty) return
            CoreStorageNodes.Clipboard.copy(screen.graph, selectedNodeIds, selectedNoteIds, selectedBoxIds)
            pasteSelection(screen, screen.toCanvasX(mouseX) + 30.0, screen.toCanvasY(mouseY) + 30.0)
        }

        fun recordAll(screen: ClientGuiScreen, commands: List<CoreHistory.Command>, label: String) { if (commands.isNotEmpty()) screen.recordCommand(commands.singleOrNull() ?: CoreHistory.Compound(commands, label)) }
    }

    object ChatCommands {
        fun register(dispatcher: CommandDispatcher<CommandSourceStack>) {
            dispatcher.register(Commands.literal("gtcalcboard").then(Commands.literal("open").executes {
                Prefs.markWelcomeMessageSeen()
                val mc = Minecraft.getInstance()
                mc.tell { ClientGuiScreen.openScreen(mc.screen) }
                1
            }).then(Commands.literal("web").executes { openWeb() }))
        }

        fun openWeb(): Int {
            val mc = Minecraft.getInstance()
            if (!CalcBoardMod.Config.ENABLE_LOCAL_WEB_SERVER.get()) {
                tell(mc, Component.literal("§e⚠ ").append(Component.translatable("gui.gtcalcboard.web.disabled_hint")))
                return 0
            }
            if (ClientWeb.running == Toggle.OFF) ClientWeb.start()
            if (ClientWeb.running == Toggle.OFF) {
                tell(mc, Component.literal("§c⚠ ").append(Component.translatable("gui.gtcalcboard.web.bind_failed")))
                return 0
            }
            val url = ClientWeb.url
            mc.tell {
                try { Util.getPlatform().openUri(URI.create(url)) } catch (ignored: Throwable) {}
                mc.keyboardHandler.clipboard = url
                tell(mc, Component.translatable("gui.gtcalcboard.web.opened", url))
            }
            return 1
        }

        fun tell(mc: Minecraft, msg: Component) { mc.player?.sendSystemMessage(msg) }
    }

    object Saves {
        fun getClientSaveFile(defaultSaveDir: File): File? {
            val mc = Minecraft.getInstance()
            mc.singleplayerServer?.let { server -> try { return boardFile(File(server.getWorldPath(LevelResource.ROOT).toFile(), "gtcalcboard")) } catch (ignored: Throwable) {} }
            val current = mc.currentServer
            if (current != null && !blank(current.ip)) { return boardFile(File(defaultSaveDir, "servers/" + current.ip.replace(Regex("[^a-zA-Z0-9.-]"), "_"))) }
            return null
        }

        fun boardFile(dir: File): File {
            if (!dir.exists()) dir.mkdirs()
            return File(dir, "personal_board.nbt")
        }
    }

    /** Key, window and sound helpers. */
    object Safety {
        val isShiftDown get() = Screen.hasShiftDown()
        val isControlDown get() = Screen.hasControlDown()
        val windowHandleSafely get() = Minecraft.getInstance().window.window
        fun playSound(sound: SoundEvent, pitch: Float) { Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(sound, pitch)) }
        fun clickSound(pitch: Float = 1.0f) { playSound(SoundEvents.UI_BUTTON_CLICK.get(), pitch) }
    }
}
