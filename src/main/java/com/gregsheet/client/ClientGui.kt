package com.gregsheet.client
import com.google.gson.*
import com.gregsheet.GregsheetMod
import com.gregsheet.compat.*
import com.gregsheet.core.*
import com.mojang.blaze3d.font.GlyphInfo
import com.mojang.blaze3d.font.SheetGlyphInfo
import com.mojang.blaze3d.pipeline.TextureTarget
import com.mojang.blaze3d.platform.*
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.*
import com.mojang.brigadier.CommandDispatcher
import java.awt.RenderingHints
import java.awt.font.FontRenderContext
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage
import java.io.*
import java.lang.reflect.Method
import java.net.URI
import java.nio.charset.StandardCharsets
import java.nio.file.*
import java.util.OptionalDouble
import java.util.concurrent.*
import kotlin.math.*
import net.minecraft.ChatFormatting
import net.minecraft.Util
import net.minecraft.client.*
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.events.GuiEventListener
import net.minecraft.client.gui.font.FontManager
import net.minecraft.client.gui.font.FontSet
import net.minecraft.client.gui.font.GlyphRenderTypes
import net.minecraft.client.gui.font.glyphs.BakedGlyph
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.renderer.*
import net.minecraft.client.renderer.texture.AbstractTexture
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.commands.*
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.packs.resources.ResourceManager
import net.minecraft.sounds.*
import net.minecraft.util.FormattedCharSink
import net.minecraft.util.Mth
import net.minecraft.world.level.storage.LevelResource
import net.minecraftforge.fml.util.ObfuscationReflectionHelper
import org.joml.Matrix4f
import org.lwjgl.glfw.GLFW
import org.lwjgl.opengl.*
/** The font of all the planner's text; the rest of the game keeps Minecraft's. */
val font: Font get() = ClientGui.BoardFont.font

/** What the mouse did and where: in GUI pixels, or in board units after [ClientGuiScreen.onBoard]. */
class Mouse(val x: Double, val y: Double, val button: Int = 0, val dragX: Double = 0.0, val dragY: Double = 0.0, val scroll: Double = 0.0) {
    /** The same action at another point. */
    fun at(x: Double, y: Double) = Mouse(x, y, button, dragX, dragY, scroll)
}

/** A key press; [ctrl], [shift] and [alt] are what was held with it. */
class Key(val code: Int, val scan: Int = 0, val modifiers: Int = 0) {
    val isEnter get() = code == GLFW.GLFW_KEY_ENTER || code == GLFW.GLFW_KEY_KP_ENTER
    val isEscape get() = code == GLFW.GLFW_KEY_ESCAPE
    val ctrl get() = modifiers and GLFW.GLFW_MOD_CONTROL != 0
    val shift get() = modifiers and GLFW.GLFW_MOD_SHIFT != 0
    val alt get() = modifiers and GLFW.GLFW_MOD_ALT != 0
}

/** Minecraft's own parts, such as text boxes, take the numbers one by one. */
fun GuiEventListener.mouseClicked(mouse: Mouse) = mouseClicked(mouse.x, mouse.y, mouse.button)
fun GuiEventListener.mouseReleased(mouse: Mouse) = mouseReleased(mouse.x, mouse.y, mouse.button)
fun GuiEventListener.mouseDragged(mouse: Mouse) = mouseDragged(mouse.x, mouse.y, mouse.button, mouse.dragX, mouse.dragY)
fun GuiEventListener.mouseScrolled(mouse: Mouse) = mouseScrolled(mouse.x, mouse.y, mouse.scroll)
fun GuiEventListener.isMouseOver(mouse: Mouse) = isMouseOver(mouse.x, mouse.y)
fun GuiEventListener.keyPressed(key: Key) = keyPressed(key.code, key.scan, key.modifiers)
fun GuiEventListener.charTyped(char: Char) = charTyped(char, 0)

/** A place on the screen or board. */
data class Box(val x: Int, val y: Int, val width: Int, val height: Int) {
    fun contains(px: Double, py: Double) = !isEmpty && px >= x && px <= x + width && py >= y && py <= y + height
    fun contains(px: Int, py: Int) = contains(px.toDouble(), py.toDouble())
    fun contains(mouse: Mouse) = contains(mouse.x, mouse.y)
    fun grow(by: Int) = Box(x - by, y - by, width + 2 * by, height + 2 * by)
    fun overlaps(b: Box) = x < b.x + b.width && b.x < x + width && y < b.y + b.height && b.y < y + height

    /** The smallest box that holds both. */
    fun around(b: Box): Box {
        val left = min(x, b.x)
        val top = min(y, b.y)
        return Box(left, top, max(x + width, b.x + b.width) - left, max(y + height, b.y + b.height) - top)
    }

    val isEmpty get() = width <= 0 || height <= 0
    companion object { val EMPTY = Box(0, 0, 0, 0) }
}

fun GuiGraphics.fill(b: Box, color: Int) = fill(b.x, b.y, b.x + b.width, b.y + b.height, color)
fun GuiGraphics.outline(b: Box, color: Int) = renderOutline(b.x, b.y, b.width, b.height, color)
/** Draws a whole texture through the text drawing, in white: the Dark Mode Everywhere mod recolours plain textures, but not that. */
fun GuiGraphics.picture(texture: ResourceLocation, x: Int, y: Int, w: Int, h: Int) {
    drawManaged { picture(bufferSource(), pose(), texture, x.toFloat(), y.toFloat(), w.toFloat(), h.toFloat()) }
}
fun picture(buffer: MultiBufferSource, pose: PoseStack, texture: ResourceLocation, x: Float, y: Float, w: Float, h: Float) {
    val quad = buffer.getBuffer(RenderType.text(texture))
    for ((u, v) in listOf(0f to 0f, 0f to 1f, 1f to 1f, 1f to 0f)) {
        quad.vertex(pose.last().pose(), x + u * w, y + v * h, 0f).color(-1).uv(u, v).uv2(LightTexture.FULL_BRIGHT).endVertex()
    }
}

/** Draws in a layer this far in front. */
inline fun GuiGraphics.layer(z: Float, draw: () -> Unit) = at(0f, 0f, 1f, z, draw)
/** Draws with this point as the origin, scaled. */
inline fun GuiGraphics.at(x: Int, y: Int, scale: Float, z: Float = 0f, draw: () -> Unit) = at(x.toFloat(), y.toFloat(), scale, z, draw)
inline fun GuiGraphics.at(x: Float, y: Float, scale: Float, z: Float = 0f, draw: () -> Unit) {
    pose().pushPose()
    pose().translate(x, y, z)
    pose().scale(scale, scale, 1f)
    draw()
    pose().popPose()
}

/** Draws what follows on top of everything already drawn this frame. */
fun GuiGraphics.clearDepth() {
    flush()
    RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX)
    RenderSystem.disableDepthTest()
}

object ClientGui {
    /** How far, in GUI pixels, a press must move before it drags instead of clicking: cards, the marquee, right-click panning, wires and page rows. */
    const val DRAG_SLOP = 6
    /** Whether the mouse has gone [DRAG_SLOP] GUI pixels from where it was pressed. */
    fun pastSlop(startX: Double, startY: Double, x: Double, y: Double) = max(abs(x - startX), abs(y - startY)) >= DRAG_SLOP
    /** Screen pixels per GUI unit where the pose stands now. */
    fun pixels(graphics: GuiGraphics) = Minecraft.getInstance().window.guiScale * graphics.pose().last().pose().m00()
    /**
     * The text scale nearest s at which each pixel of Minecraft's font covers whole screen pixels, so it stays sharp; s itself when that is under one pixel, or
     * for a smooth font.
     */
    fun crisp(graphics: GuiGraphics, s: Float) =
        pixels(graphics).let { px -> if (px * s < 1 || CoreStorage.typeface != Typeface.PIXEL) s else (Math.round(px * s) / px).toFloat() }

    /** A picture drawn with Java 2D as a texture that is smooth at every zoom: it holds smaller copies of itself, whatever the drawing asks for. */
    class SmoothTexture(image: BufferedImage, name: ResourceLocation, smallerCopies: Int) : AbstractTexture() {
        init {
            TextureUtil.prepareImage(getId(), smallerCopies, image.width, image.height)
            NativeImage(image.width, image.height, false).use { pixels ->
                // Minecraft wants red and blue the other way round.
                for (y in 0 until image.height) {
                    for (x in 0 until image.width) image.getRGB(x, y).let {
                        pixels.setPixelRGBA(x, y, (it and 0xFF00FF00.toInt()) or (it shr 16 and 0xFF) or (it and 0xFF shl 16))
                    }
                }
                pixels.upload(0, 0, 0, false)
            }
            GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D)
            // Leans to the larger copy, which is sharper.
            GL11.glTexParameterf(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_LOD_BIAS, -0.6f)
            Minecraft.getInstance().textureManager.register(name, this)
        }

        override fun load(resources: ResourceManager) {}
        override fun setFilter(blur: Boolean, mipmap: Boolean) = super.setFilter(true, true)
    }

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
        val smooth = HashMap<String, SmoothFont>()
        val font = Font({ name ->
            val face = CoreStorage.typeface
            when {
                face == Typeface.PIXEL -> minecrafts(if (name == Formula.NAME) Style.DEFAULT_FONT else name)
                name == Formula.NAME -> smooth("formula", Formula.LETTERS)
                name == Style.DEFAULT_FONT -> smooth(lower(face.name), java.awt.Font(face.family, java.awt.Font.PLAIN, (face.size * RES).toInt()))
                else -> minecrafts(name)
            }
        }, false)
        fun smooth(name: String, letters: java.awt.Font) = smooth.getOrPut(name) { SmoothFont(name, letters) }
        fun minecrafts(name: ResourceLocation) = getFontSet.invoke(Minecraft.getInstance().font, name) as FontSet

        /** Chemical formulas ([ClientFormulas]) have a narrow font of their own beside a PC font: in Consolas every small digit is as wide as a letter. */
        object Formula {
            val NAME = id("gregsheet:formula")!!
            val LETTERS = java.awt.Font("Bahnschrift", java.awt.Font.PLAIN, (9.5 * RES).toInt()).deriveFont(AffineTransform.getScaleInstance(0.85, 1.0))!!
            /** ₀ to ₉. */
            val LOW_DIGITS = 0x2080..0x2089
        }

        class Letter(val sheetX: Int, val sheetY: Int, val width: Int, val wide: Float) : GlyphInfo {
            var drawn: BakedGlyph? = null
            override fun getAdvance() = wide
            /** Bold text is each letter twice, this far apart; the usual whole pixel is a smear in a smooth font. */
            override fun getBoldOffset() = 0.35f
            override fun bake(stitch: java.util.function.Function<SheetGlyphInfo, BakedGlyph>) = drawn!!
        }

        class SmoothFont(name: String, val awt: java.awt.Font) : FontSet(Minecraft.getInstance().textureManager, id("gregsheet:font/$name")!!) {
            val texture = id("gregsheet:font/$name")!!
            /** The low digits of a formula (₂) are the font's own digits, smaller and set lower: not every font has them, and Consolas has wide ones. */
            val low = awt.deriveFont(awt.size2D * 0.68f)!!
            val context = FontRenderContext(null, true, true)
            val ascent = ceil(awt.getLineMetrics("Ag", context).ascent).toInt()
            val rowH = ascent + ceil(awt.getLineMetrics("Ag", context).descent).toInt() + 2 * PAD
            val letters = HashMap<Int, Letter>()
            var sheetH = 0

            init {
                var x = 0
                var y = 0
                for (c in (0x20..0x17F) + (0x2010..0x2044) + Formula.LOW_DIGITS) {
                    if (c in 0x7F..0x9F || c !in Formula.LOW_DIGITS && !awt.canDisplay(c)) continue
                    val wide = (if (c in Formula.LOW_DIGITS) low else awt).getStringBounds(written(c), context).width.toFloat()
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

            fun written(c: Int) = (if (c in Formula.LOW_DIGITS) '0' + (c - Formula.LOW_DIGITS.first) else c.toChar()).toString()

            /** Draws every letter into the texture, the first time one is shown. */
            fun draw() {
                val image = BufferedImage(SHEET_W, sheetH, BufferedImage.TYPE_INT_ARGB)
                val g = image.createGraphics()
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
                g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
                val types = GlyphRenderTypes.createForColorTexture(texture)
                // Minecraft writes on a line 7 below the text's top, and counts a letter's top from 3 above it.
                val top = 10 - (ascent + PAD) / RES.toFloat()
                for ((c, l) in letters) {
                    g.font = if (c in Formula.LOW_DIGITS) low else awt
                    g.drawString(written(c), l.sheetX + PAD, l.sheetY + PAD + ascent + (if (c in Formula.LOW_DIGITS) awt.size * 4 / 25 else 0))
                    l.drawn = BakedGlyph(types, l.sheetX / SHEET_W.toFloat(), (l.sheetX + l.width) / SHEET_W.toFloat(), l.sheetY / sheetH.toFloat(),
                        (l.sheetY + rowH) / sheetH.toFloat(), -PAD / RES.toFloat(), (l.width - PAD) / RES.toFloat(), top, top + rowH / RES.toFloat())
                }
                g.dispose()
                // White everywhere, so smoothing does not darken the edges.
                for (py in 0 until sheetH) { for (px in 0 until SHEET_W) image.setRGB(px, py, image.getRGB(px, py) or 0xFFFFFF) }
                SmoothTexture(image, texture, 3)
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
                graphics.enableScissor(gx1, gy1, max(gx1, ceil(transform.toGameX(maxX.toDouble())).toInt()),
                    max(gy1, ceil(transform.toGameY(maxY.toDouble())).toInt()))
            }
            else { graphics.enableScissor(minX, minY, max(minX, maxX), max(minY, maxY)) }
        }
    }

    /** Viewport transformation engine decoupling the board coordinate space from Minecraft's global GUI scale. */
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
                if (denominator > 0.00001 && numerator > 0.0) {
                    return OptionalDouble.of(max(EPS, numerator / (denominator * resolveTimeFactor(g[3], defaultUnit))))
                }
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
        fun of(side: Side) = if (side == Side.INPUT) INPUT else OUTPUT
        const val CANVAS = 0xFF1C1C1E.toInt()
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
        /** Chemical formulas, a colour nothing else has. */
        const val FORMULA = 0xFF7FD1C2.toInt()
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
        fun hoverBox(g: GuiGraphics, b: Box) { hoverBox(g, b.x, b.y, b.width, b.height) }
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
     * Tier labels in the design picked in Settings (Tier Labels). Each is drawn once as a picture ([ClientTierLabels]) and shown the way text is,
     * in white: the Dark Mode Everywhere mod recolours plain textures and dark text colours, but not that. A null tier is "Auto".
     */
    object TierLabel {
        val WIDTH get() = CoreStorage.tierLabels.width
        const val HEIGHT = 10
        /** Picture pixels per board pixel, so the label stays sharp when the board is zoomed or scaled up. */
        const val RES = 16
        object Textures { val names = HashMap<String, ResourceLocation>() }

        /** Draws the label with its top left at x, y. Returns its width. */
        fun draw(graphics: GuiGraphics, tier: Voltage?, x: Int, y: Int, design: TierDesign = CoreStorage.tierLabels): Int {
            graphics.picture(texture(tier, design), x, y, design.width, HEIGHT)
            return design.width
        }
        fun texture(tier: Voltage?, design: TierDesign) = Textures.names.getOrPut(design.name + tier) {
            id("gregsheet:tier/" + lower(design.name + "_" + tier))!!.also { SmoothTexture(ClientTierLabels.picture(design, tier), it, 4) }
        }

        /** The labels as the letters of a font, so that one can stand in any text of the game, like another mod's tooltip. */
        object Letters : FontSet(Minecraft.getInstance().textureManager, id("gregsheet:tiers")!!) {
            val NAME = id("gregsheet:tiers")!!
            /** The first tier's; Unicode leaves these free. */
            const val FIRST = 0xF7A0
            val STYLE = Style.EMPTY.withFont(NAME).withColor(0xFFFFFF)!!
            val drawn = HashMap<ResourceLocation, BakedGlyph>()
            val gameFonts: MutableMap<ResourceLocation, FontSet> = ObfuscationReflectionHelper.getPrivateValue(FontManager::class.java,
                ObfuscationReflectionHelper.getPrivateValue<FontManager, Minecraft>(Minecraft::class.java, Minecraft.getInstance(), "f_91045_")!!, "f_94999_")!!

            /** Again for each text, as the game drops all fonts when it reloads its resources. */
            fun signUp() { gameFonts[NAME] = this }
            fun of(tier: Voltage): Component {
                signUp()
                return Component.literal((FIRST + tier.ordinal).toChar().toString()).withStyle(STYLE)
            }

            object Info : GlyphInfo {
                override fun getAdvance() = WIDTH.toFloat()
                /** The shadow of a tooltip's text would be a second label. */
                override fun getShadowOffset() = 0f
                override fun bake(stitch: java.util.function.Function<SheetGlyphInfo, BakedGlyph>) = throw UnsupportedOperationException()
            }
            /**
             * Other letters come from the game's font: the mod Iceberg, which takes the lines of a tooltip apart, gives plain text the style of what follows it,
             * so the "Min: " in front of a label asks for this font too.
             */
            override fun getGlyphInfo(c: Int, notFishy: Boolean): GlyphInfo =
                if (tier(c) != null) Info else BoardFont.minecrafts(Style.DEFAULT_FONT).getGlyphInfo(c, notFishy)
            /** A label stands as far over the capitals beside it as under them. A letter's top counts from 3 above the text's. */
            override fun getGlyph(c: Int): BakedGlyph {
                val label = texture(tier(c) ?: return BoardFont.minecrafts(Style.DEFAULT_FONT).getGlyph(c), CoreStorage.tierLabels)
                return drawn.getOrPut(label) {
                    BakedGlyph(GlyphRenderTypes.createForColorTexture(label), 0f, 1f, 0f, 1f, 0f, WIDTH.toFloat(), 1.5f, 1.5f + HEIGHT)
                }
            }
            fun tier(c: Int) = Voltage.entries.getOrNull(c - FIRST)
        }

        /** The labels in place of the tiers GregTech writes in its texts, names and lang file. Only what is drawn changes, so searching still finds "LV". */
        object InText {
            /** Fills a label up to the length of the name it stands for, as the game breaks lines by counting letters. Not drawn. */
            const val FILLER = '\uF7BF'
            /** GregTech's own list, "§7LV" to "§c§lMAX", and what is drawn for each. Not read before a world is open: this object is there from the first text on. */
            val letters by lazy { (Reflect.getStatic(Reflect.cls("com.gregtechceu.gtceu.api.GTValues"), "VNF") as? Array<*>).orEmpty().take(Voltage.entries.size)
                .withIndex().associate { (i, it) ->
                    val name = ChatFormatting.stripFormatting(it as String)!!
                    it to it.removeSuffix(name) + (Letters.FIRST + i).toChar() + FILLER.toString().repeat(name.length - 1)
                }
            }
            val written by lazy { Regex(letters.keys.joinToString("|", "(?:", ")(?![A-Za-z])") { Regex.escape(it) }) }

            /** The same text object when it has no tier. Every text of the game comes by, also on the loading screen, when our settings can't be read yet. */
            fun shown(text: String): String {
                if ('§' !in text || !RenderSystem.isOnRenderThread() || Minecraft.getInstance()?.level == null) return text
                if (CoreStorage.outsideLabels != OutsideLabels.EVERYWHERE || letters.isEmpty()) return text
                return labelled(text).also { if (it !== text) Letters.signUp() }
            }
            fun labelled(text: String) = written.replace(text) { letters[it.value]!! }

            /** As GregTech writes it, "§7LV". */
            fun coloured(tier: Voltage) = letters.keys.elementAt(tier.ordinal)
            /** What the id in a name's lang key says, "block.gtceu.lv_macerator". */
            fun tier(name: Component) = Voltage.fromName((name.contents as? TranslatableContents)?.key?.substringAfterLast('.')?.substringBefore('_'))

            /**
             * The name of a machine or tool with its tier as a label: where it stands in the name, "§5EV Input Hatch" or "Steel Drill (LV)", else in front of
             * a machine's, "Basic Macerator". The id has the tier. [name] is what the game calls it, [title] the same as it is shown.
             */
            fun named(name: Component, title: Component): Component {
                val tier = tier(name) ?: return title
                if (CoreStorage.outsideLabels != OutsideLabels.EVERYWHERE || letters.isEmpty()) return title
                val key = (name.contents as TranslatableContents).key.split('.')
                val coloured = coloured(tier)
                val out = Component.empty()
                var found = OFF
                for (part in title.toFlatList()) part.string.split(coloured, "(${tier.name})").forEachIndexed { i, piece ->
                    if (i > 0) {
                        out.append(Letters.of(tier))
                        found = ON
                    }
                    // What follows the tier has its colour.
                    out.append(Component.literal(if (i > 0) coloured.removeSuffix(tier.name) + piece else piece).withStyle(part.style))
                }
                return when {
                    found == ON -> out
                    key.size == 3 && ClientItemMarks.isMachine(block(id(key[1] + ":" + key[2]))) -> Component.empty().append(Letters.of(tier)).append(" ").append(title)
                    else -> title
                }
            }

            /** The tier that stands as a label in the name on top of Jade's box, "§7LV"; null for none. The name is always written first. */
            var jadeTier: String? = null
            fun jadeName(name: Component): Component {
                val shown = named(name, name)
                // The name of a multiblock's controller says no tier: it gets the one the multiblock runs at.
                val running = if (tier(name) == null && ModCompat.isGTLoaded() && CoreStorage.outsideLabels == OutsideLabels.EVERYWHERE && letters.isNotEmpty())
                    CompatGregtechMultiblocks.Reports.lookedAt() else null
                jadeTier = (running ?: if (shown === name) null else tier(name))?.let(::coloured)
                return if (running == null) shown else Component.empty().append(Letters.of(running)).append(" ").append(name)
            }
            /** "Using 2 A @ LV (64 EU/t)" without "@ LV" when that is the tier in the name, and "Using 64 EU/t" when the name has another: two LV hatches make MV. */
            fun jadeLine(line: Component) = line.also {
                for ((i, amps) in line.siblings.withIndex()) {
                    val parts = amps.siblings
                    val at = parts.indexOfFirst { (it.contents as? TranslatableContents)?.key == "gtceu.jade.at" }
                    when {
                        at < 0 || jadeTier == null -> {}
                        parts[at + 1].string == jadeTier -> parts.subList(at, at + 2).clear()
                        // The last part is " (64 EU/t) ", in white; what stands between its brackets is a text of its own.
                        else -> line.siblings[i] = ((parts.last().contents as TranslatableContents).args[0] as Component).copy().withStyle(parts.last().style)
                    }
                }
            }

            fun sink(to: FormattedCharSink) = FormattedCharSink { i, style, c ->
                when (c) {
                    FILLER.code -> true
                    in Letters.FIRST until FILLER.code -> to.accept(i, Letters.STYLE, c)
                    else -> to.accept(i, style, c)
                }
            }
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
            return Oklab(0.2104542553f * lRoot + 0.7936177850f * mRoot - 0.0040720468f * sRoot,
                1.9779984951f * lRoot - 2.4285922050f * mRoot + 0.4505937099f * sRoot, 0.0259040371f * lRoot + 0.7827717662f * mRoot - 0.8086757660f * sRoot)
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

        fun render(graphics: GuiGraphics, screenWidth: Int, screenHeight: Int) {
            val panelW = 184
            val rowH = 11
            val panelH = 16 + (timers.size + 3) * rowH + 6
            val x = screenWidth - panelW - 8
            val y = screenHeight - panelH - 4
            graphics.fill(x, y, x + panelW, y + panelH, Theme.PANEL)
            graphics.fill(x, y, x + panelW, y + 15, Theme.BAR)
            graphics.renderOutline(x, y, panelW, panelH, Theme.LINE)
            // The game's Max Framerate (260 means unlimited); at the cap, Rest of Game is mostly waiting.
            val maxFps = Minecraft.getInstance().options.framerateLimit().get()
            val fpsStr = "$fps" + (if (maxFps < 260) " / $maxFps" else "") + " FPS"
            graphics.drawString(font, tr("debug.profiler_title"), x + 6, y + 4, Theme.TEXT, false)
            graphics.drawString(font, fpsStr, x + panelW - font.width(fpsStr) - 6, y + 4, Theme.MUTED, false)
            var curY = y + 18
            for ((name, timer) in timers) {
                renderMetricRow(graphics, x, curY, panelW, name, timer.emaDurationMs, 1.0, 4.0)
                curY += rowH
            }
            graphics.fill(x + 4, curY + 1, x + panelW - 4, curY + 2, Theme.LINE)
            renderMetricRow(graphics, x, curY + 3, panelW, tr("debug.total_frame"), totalFrameTimeMs, 8.0, 16.0)
            renderMetricRow(graphics, x, curY + 3 + rowH, panelW, tr("debug.rest_of_game"), restOfGameMs, 8.0, 16.0)
            renderMetricRow(graphics, x, curY + 3 + 2 * rowH, panelW, tr("debug.slowest_frame"), slowestMs, 8.0, 16.0)
        }

        /** Green below greenMs, yellow below yellowMs, red above. Whole frames are judged against 60 FPS. */
        fun renderMetricRow(graphics: GuiGraphics, x: Int, y: Int, w: Int, label: String, ms: Double, greenMs: Double, yellowMs: Double) {
            val valStr = fmt("%.2f ms", ms)
            graphics.drawString(font, label, x + 6, y, Theme.MUTED, false)
            graphics.drawString(font, valStr, x + w - font.width(valStr) - 6, y, if (ms < greenMs) Theme.POWER
                else if (ms < yellowMs) Theme.CAUTION else Theme.PROBLEM, false)
        }
    }

    /** Identifies one slot of a machine. */

    /** Pure geometry and allocation policy, independent of the window's GUI scale. */
    class ImageBounds {
        var left = Double.POSITIVE_INFINITY
        var top = Double.POSITIVE_INFINITY
        var right = Double.NEGATIVE_INFINITY
        var bottom = Double.NEGATIVE_INFINITY

        fun include(x: Double, y: Double, width: Double, height: Double) {
            if (!x.isFinite() || !y.isFinite() || !width.isFinite() || !height.isFinite() || width < 0 || height < 0 || !(x + width).isFinite()
                || !(y + height).isFinite()) {
                throw IllegalArgumentException("Invalid flow geometry")
            }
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

        init { Runtime.getRuntime().addShutdownHook(Thread({ owner?.destroy() }, "gregsheet-clipboard-shutdown")) }

        @Synchronized fun copy(png: ByteArray) {
            val jar = helper ?: Files.createTempDirectory("gregsheet-clipboard-").let { directory ->
                directory.toFile().deleteOnExit()
                directory.resolve("clipboard.jar").also { jar ->
                    jar.toFile().deleteOnExit()
                    (PngClipboard::class.java.getResourceAsStream("/gregsheet-clipboard.jar") ?: throw IOException("Clipboard helper missing from mod JAR")).use { Files.copy(it,
                        jar) }
                    helper = jar
                }
            }
            val java = Path.of(System.getProperty("java.home"), "bin", if (System.getProperty("os.name", "").startsWith("Windows")) "java.exe" else "java")
            val next = ProcessBuilder(java.toString(), "-Xmx256m", "-Djava.awt.headless=false", "-jar", jar.toString(),
                ProcessHandle.current().pid().toString())
                .redirectError(ProcessBuilder.Redirect.DISCARD).start()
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
            val blendFunction = intArrayOf(GL14.GL_BLEND_SRC_RGB, GL14.GL_BLEND_DST_RGB, GL14.GL_BLEND_SRC_ALPHA, GL14.GL_BLEND_DST_ALPHA).map {
                GL11.glGetInteger(it)
            }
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
                RenderSystem.setProjectionMatrix(Matrix4f().setOrtho(0f, picture.width.toFloat(), picture.height.toFloat(), 0f, 1000f, 21000f),
                    VertexSorting.ORTHOGRAPHIC_Z)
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
        var busy = OFF

        fun request(screen: ClientGuiScreen) {
            if (busy == ON) {
                notice("gui.gregsheet.png.busy")
                return
            }
            // Run at the start of a subsequent frame, outside the toolbar's active render batch.
            screen.requestPngCapture()
            notice("gui.gregsheet.png.working")
        }

        fun capture(screen: ClientGuiScreen) {
            if (busy == ON) return
            busy = ON
            try {
                RenderSystem.assertOnRenderThread()
                val (image, plan) = draw(screen)
                CompletableFuture.runAsync { finish(image, plan) }
            } catch (e: IllegalArgumentException) {
                busy = OFF
                if (e.message == "empty" || e.message == "too_large") {
                    notice(if (e.message == "empty") "gui.gregsheet.png.empty" else "gui.gregsheet.png.too_large")
                }
                else {
                    GregsheetMod.LOGGER.error("Invalid flow geometry during PNG capture", e)
                    notice("gui.gregsheet.png.failed")
                }
            } catch (e: Throwable) {
                if (e !is Exception && e !is OutOfMemoryError) throw e
                busy = OFF
                GregsheetMod.LOGGER.error("Flow PNG capture failed", e)
                notice("gui.gregsheet.png.failed")
            }
        }

        /** The whole page as a picture. Throws IllegalArgumentException "empty" or "too_large". */
        fun draw(screen: ClientGuiScreen): Pair<NativeImage, ImageBounds.Plan> {
            val graph = screen.graph
            val nodes = graph.nodes.map { ClientGuiCard(it, screen) }
            val widgets = nodes.associateBy { it.node.id }
            val bounds = ImageBounds()
            for (card in nodes) { bounds.include(card.node.posX, card.node.posY, card.node.cardWidth.toDouble(), card.height.toDouble()) }
            val path = FloatArray(ClientRender.Connections.PATH_SIZE)
            for (edge in graph.connections) {
                val p = ClientRender.Wires.resolveWireEndpointsForWidgets(graph, { widgets[it.id] }, edge) ?: continue
                val points = ClientRender.Connections.path(p.x1, p.y1, p.x2, p.y2, p.fromDirX, p.toDirX, Float.NaN, path)
                for (i in 0 until points) bounds.include(path[2 * i].toDouble(), path[2 * i + 1].toDouble(), 0.0, 0.0)
            }
            val plan = bounds.plan(RenderSystem.maxSupportedTextureSize())
            return render(screen, nodes, widgets, plan) to plan
        }

        fun render(screen: ClientGuiScreen, nodes: List<ClientGuiCard>, widgets: Map<String, ClientGuiCard>,
            plan: ImageBounds.Plan): NativeImage = ClientRender.ExportScope().use {
            OffScreen.draw({ TextureTarget(plan.width, plan.height, true, Minecraft.ON_OSX).also { it.setClearColor(0.055f, 0.065f, 0.085f, 1.0f) } },
                { it.destroyBuffers() }) { g, target ->
                g.pose().scale(ImageBounds.SCALE.toFloat(), ImageBounds.SCALE.toFloat(), 1f)
                g.pose().translate(-plan.left, -plan.top, 0.0)
                val right = plan.left + plan.width / ImageBounds.SCALE.toDouble()
                val bottom = plan.top + plan.height / ImageBounds.SCALE.toDouble()
                // A mouse outside the content avoids hover effects, including negative-position boards.
                ClientRender.Wires().renderWires(BoardFrame(g, screen, Int.MIN_VALUE, Int.MIN_VALUE, ImageBounds.SCALE.toDouble(), plan.left, plan.top, right, bottom)
                    { widgets[it.id] })
                ClientRender.renderCards(g, nodes, Int.MIN_VALUE, Int.MIN_VALUE)
                g.flush()
                Screenshot.takeScreenshot(target)
            }
        }

        /** Saves the picture in screenshots/gregsheet, then copies it. */
        fun finish(image: NativeImage, plan: ImageBounds.Plan) {
            try {
                image.use {
                    val png = image.asByteArray()
                    val directory = File(CoreStorage.saveDirectory.parentFile, "screenshots/gregsheet").toPath()
                    Files.createDirectories(directory)
                    val file = Files.createTempFile(directory, "flow-", ".png")
                    Files.write(file, png)
                    try {
                        PngClipboard.copy(png)
                        notifyResult("gui.gregsheet.png.copied", plan.width, plan.height)
                    } catch (e: Throwable) {
                        if (e !is Exception && e !is LinkageError) throw e
                        // Headless launchers, clipboard ownership, and unsupported desktop backends can fail.
                        GregsheetMod.LOGGER.warn("Image clipboard unavailable; saved flow to {}", file, e)
                        notifyResult("gui.gregsheet.png.saved", file.toAbsolutePath().toString())
                    }
                }
            } catch (e: Throwable) {
                if (e !is Exception && e !is OutOfMemoryError) throw e
                GregsheetMod.LOGGER.error("Flow PNG encoding/copy failed", e)
                notifyResult("gui.gregsheet.png.failed")
            } finally { Minecraft.getInstance().execute { busy = OFF } }
        }

        fun notifyResult(key: String, vararg args: Any?) { Minecraft.getInstance().execute { notice(key, *args) } }
    }

    /** Manages persistent client-wide preferences and one-time state flags across worlds and servers. */
    object Prefs {
        val GSON: Gson = GsonBuilder().setPrettyPrinting().create()
        var hasSeenWelcomeMessage = OFF
        var preserveUnits = ON
        var preferredTimeUnit = RateUnit.PER_SECOND
        var preferredFluidUnitMode = FluidUnit.AUTO
        var loaded = OFF
        /** getSaveDirectory() creates the folder, so save() needs no mkdirs. */
        val preferencesFile get() = File(CoreStorage.saveDirectory, "client_preferences.json")
        @Synchronized fun ensureLoaded() { if (loaded == OFF) load() }

        val isWelcomeMessageSeen: Boolean
            @Synchronized get() {
                ensureLoaded()
                return hasSeenWelcomeMessage == ON
            }

        @Synchronized fun markWelcomeMessageSeen() {
            ensureLoaded()
            if (hasSeenWelcomeMessage == OFF) {
                hasSeenWelcomeMessage = ON
                save()
            }
        }

        val isPreserveUnitPreferences: Boolean
            @Synchronized get() {
                ensureLoaded()
                return preserveUnits == ON
            }

        /** On keeps the units in use now for every world. */
        @Synchronized fun setPreserveUnitPreferences(preserve: Toggle) {
            ensureLoaded()
            preserveUnits = preserve
            preferredTimeUnit = CoreStorage.settings.timeUnit
            preferredFluidUnitMode = CoreStorage.settings.fluidUnitMode
            save()
        }

        @Synchronized fun onTimeUnitChanged(unit: RateUnit) {
            ensureLoaded()
            if (preserveUnits == ON) {
                preferredTimeUnit = unit
                save()
            }
        }

        @Synchronized fun onFluidUnitModeChanged(mode: FluidUnit?) {
            ensureLoaded()
            if (preserveUnits == ON && mode != null) {
                preferredFluidUnitMode = mode
                save()
            }
        }

        @Synchronized fun applyPreferences() {
            ensureLoaded()
            if (preserveUnits == ON) {
                CoreStorage.settings.timeUnit = preferredTimeUnit
                CoreStorage.settings.fluidUnitMode = preferredFluidUnitMode
            }
            ClientGuiFormat.activeTimeUnit = CoreStorage.settings.timeUnit
            ClientGuiFormat.activeFluidUnitMode = CoreStorage.settings.fluidUnitMode
        }

        fun load() {
            loaded = ON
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
            } catch (t: Throwable) { GregsheetMod.LOGGER.warn("[Gregsheet] Failed to load client preferences: {}", t.message) }
        }

        fun save() {
            val json = JsonObject()
            json.addProperty("hasSeenWelcomeMessage", hasSeenWelcomeMessage == ON)
            json.addProperty("preserveUnitPreferences", preserveUnits == ON)
            json.addProperty("preferredTimeUnit", preferredTimeUnit.name)
            json.addProperty("preferredFluidUnitMode", preferredFluidUnitMode.name)
            try {
                FileWriter(preferencesFile, StandardCharsets.UTF_8).use { GSON.toJson(json, it) }
            } catch (t: Throwable) { GregsheetMod.LOGGER.warn("[Gregsheet] Failed to save client preferences: {}", t.message) }
        }
    }

    /** Selection, marquee selection, and delete / copy / cut / paste / duplicate. */
    class Selection {
        val selectedNodeIds = HashSet<String>()
        val selectedPorts = HashSet<PortKey>()
        var lastSelectedPort: PortKey? = null
        fun isSelected(id: String?) = id != null && id in selectedNodeIds
        fun isNodeSelected(id: String?) = id != null && id in selectedNodeIds
        fun isPortSelected(nodeId: String?, side: Side, portIndex: Int) = nodeId != null && PortKey(nodeId, side, portIndex) in selectedPorts
        fun isPortSelected(port: PortKey?) = port != null && port in selectedPorts
        fun hasSelectedPorts() = selectedPorts.isNotEmpty()
        val isEmpty get() = selectedNodeIds.isEmpty() && selectedPorts.isEmpty()
        fun size() = selectedNodeIds.size + selectedPorts.size

        fun select(id: String?, multi: Toggle) {
            if (multi == OFF) clear()
            if (id != null) selectedNodeIds.add(id)
        }

        fun deselectNode(id: String?) {
            if (id == null) return
            selectedNodeIds.remove(id)
            selectedPorts.removeIf { it.nodeId == id }
        }

        fun toggle(id: String?) { if (id != null && !selectedNodeIds.remove(id)) selectedNodeIds.add(id) }

        fun selectPort(nodeId: String?, side: Side, portIndex: Int, multi: Toggle) {
            if (multi == OFF) clear()
            if (nodeId == null) return
            val ref = PortKey(nodeId, side, portIndex)
            lastSelectedPort = ref
            selectedPorts.add(ref)
        }

        fun togglePort(nodeId: String?, side: Side, portIndex: Int) {
            if (nodeId == null) return
            val ref = PortKey(nodeId, side, portIndex)
            if (selectedPorts.remove(ref)) { if (ref == lastSelectedPort) lastSelectedPort = null }
            else {
                selectedPorts.add(ref)
                lastSelectedPort = ref
            }
        }

        fun selectPortRange(nodeId: String?, side: Side, targetPortIndex: Int) {
            if (nodeId == null) return
            val last = lastSelectedPort
            if (last != null && last.nodeId == nodeId && last.side == side) {
                for (i in min(last.portIndex, targetPortIndex)..max(last.portIndex, targetPortIndex)) selectedPorts.add(PortKey(nodeId, side, i))
            }
            else { selectPort(nodeId, side, targetPortIndex, ON) }
        }

        fun clearPorts() {
            selectedPorts.clear()
            lastSelectedPort = null
        }

        fun clear() {
            selectedNodeIds.clear()
            clearPorts()
        }

        fun selectAll(screen: ClientGuiScreen) {
            clear()
            val graph = screen.graph
            graph.nodes.forEach { selectedNodeIds.add(it.id) }
        }

        fun deleteSelection(screen: ClientGuiScreen) {
            if (isEmpty) return
            val count = size()
            val result = CoreHistory.Deleter.delete(screen.graph, selectedNodeIds)
            clear()
            screen.edit(result.command)
            notice("message.gregsheet.deleted_components", count.toString())
        }

        fun copySelection(screen: ClientGuiScreen) {
            if (isEmpty) return
            CoreStorageNodes.Clipboard.copy(screen.graph, selectedNodeIds)
            notice("message.gregsheet.copied_components", size().toString())
        }

        fun pasteSelection(screen: ClientGuiScreen, canvasX: Double, canvasY: Double) {
            val res = CoreStorageNodes.Clipboard.paste(screen.graph, canvasX, canvasY) ?: return
            val here = CoreStorage.pageManager.activePage
            val looping = res.nodes.firstOrNull { n -> n.isModule && n.dedicatedSubPage?.let { CoreSolverModules.holds(it, here) } == true }
            if (looping != null) {
                CoreHistory.AddNodes(res.nodes, res.edges, "").undo(screen.graph)
                return problem("message.gregsheet.module_inside_itself", looping.name)
            }
            clear()
            res.nodes.forEach { selectedNodeIds.add(it.id) }
            screen.edit(CoreHistory.AddNodes(res.nodes, res.edges, "Paste ${res.nodes.size} machines"))
            notice("message.gregsheet.pasted_components", res.nodes.size.toString())
        }

        fun cutSelection(screen: ClientGuiScreen) {
            if (isEmpty) return
            val count = size()
            CoreStorageNodes.Clipboard.copy(screen.graph, selectedNodeIds)
            val step = CoreHistory.Deleter.delete(screen.graph, selectedNodeIds).command
            clear()
            screen.edit(step)
            notice("message.gregsheet.cut_components", count.toString())
        }

        fun duplicateSelection(screen: ClientGuiScreen, mouseX: Double, mouseY: Double) {
            if (isEmpty) return
            CoreStorageNodes.Clipboard.copy(screen.graph, selectedNodeIds)
            pasteSelection(screen, screen.toCanvasX(mouseX) + 30.0, screen.toCanvasY(mouseY) + 30.0)
        }
    }

    object ChatCommands {
        fun register(dispatcher: CommandDispatcher<CommandSourceStack>) {
            dispatcher.register(Commands.literal("gregsheet").then(Commands.literal("open").executes {
                Prefs.markWelcomeMessageSeen()
                val mc = Minecraft.getInstance()
                mc.tell { ClientGuiScreen.openScreen(mc.screen) }
                1
            }).then(Commands.literal("web").executes { openWeb() }))
        }

        fun openWeb(): Int {
            val mc = Minecraft.getInstance()
            if (!GregsheetMod.Config.ENABLE_LOCAL_WEB_SERVER.get()) {
                tell(mc, Component.literal("§e⚠ ").append(label("web.disabled_hint")))
                return 0
            }
            if (ClientWeb.running == OFF) ClientWeb.start()
            if (ClientWeb.running == OFF) {
                tell(mc, Component.literal("§c⚠ ").append(label("web.bind_failed")))
                return 0
            }
            val url = ClientWeb.url
            mc.tell {
                attempt { Util.getPlatform().openUri(URI.create(url)) }
                mc.keyboardHandler.clipboard = url
                tell(mc, label("web.opened", url))
            }
            return 1
        }

        fun tell(mc: Minecraft, msg: Component) { mc.player?.sendSystemMessage(msg) }
    }

    object Saves {
        fun getClientSaveFile(defaultSaveDir: File): File? {
            val mc = Minecraft.getInstance()
            mc.singleplayerServer?.let { server ->
                attempt { return boardFile(File(server.getWorldPath(LevelResource.ROOT).toFile(), "gregsheet")) }
            }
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
