package com.gregsheet.client
import com.gregsheet.client.ClientGui.BoardFont.Formula
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.compat.*
import com.gregsheet.core.*
import com.gregsheet.core.CoreSolver.Wiring
import com.gregsheet.core.Numbers.formatCompactNumber
import com.gregsheet.viewer.Viewer
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.datafixers.util.Either
import com.mojang.math.Axis
import kotlin.math.ceil
import net.minecraft.ChatFormatting
import net.minecraft.Util
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.*
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.inventory.tooltip.TooltipComponent
import net.minecraft.world.item.ItemStack
import net.minecraftforge.client.event.RenderTooltipEvent
import net.minecraftforge.common.MinecraftForge
import net.minecraftforge.event.entity.player.ItemTooltipEvent
import net.minecraftforge.eventbus.api.*
import net.minecraftforge.fluids.FluidUtil
import org.lwjgl.opengl.GL11
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Graphics2D
import java.awt.geom.*
import java.awt.image.BufferedImage
object ClientRenderTooltips {
    fun percent(value: Double) = fmt("%.1f%%", value)

    /** Tooltip lines: the first bright, the rest grey. Give a colour only when it means something. */
    class Tip : ArrayList<Component>() {
        /** Under a divider, for flavour: its molecule, atom or crystal, beside it rows of a label and a value, as chemistry sites have them, and a text below. */
        var molecule: Molecules.Drawing? = null
        var model: Elements.Model? = null
        /** An element's tile and crystal, side by side above the rows. */
        var atom: Elements.Atom? = null
        var crystal: Crystals.Piece? = null
        /** Where it melts or boils, at the right. */
        var thermometer: Thermometers.Thermometer? = null
        /** Solid, liquid or gas, where no crystal says that it is solid. */
        var state: States.State? = null
        /** When it was discovered or first made, under the rows. */
        var timeline: Timelines.Timeline? = null
        val facts = ArrayList<Pair<String, Component>>()
        var story = ""

        /** What a chemist would want to know. How hot a fluid is also decides which pipes can carry it. */
        fun about(stack: Stack): Tip = apply {
            fun fact(label: String, value: String) { facts.add(label to Component.literal(value)) }
            CompatPipes.cable(item(stack.id))?.let { facts.addAll(Cables.cells(it)) }
            molecule = Molecules.of(stack)
            val flavour = Flavours.of(stack)
            story = flavour?.story ?: ""
            val alloy = Alloys.of(stack)
            val salt = Crystals.of(stack)
            // GregTech writes steel as Fe, coal as C and ruby with a third of chromium.
            val untrue = alloy != null || flavour != null && flavour.madeOf != "-"
            atom = if (untrue) null else Elements.of(stack)
            // What is molten has no crystal.
            crystal = if (stack.isFluid) null else atom?.let { Crystals.one(it, salt) }
            val mix = if (untrue || molecule != null) null else Elements.mix(ClientFormulas.of(stack))
            model = when {
                stack.isFluid && atom == null -> (alloy ?: salt)?.let { table -> Elements.Mix(table.lit.map { it to 0f }, null) } ?: mix
                else -> alloy ?: atom ?: salt ?: mix
            }
            molecule?.let {
                val known = CompatPipes.formula(stack)
                // The formula after the name says the same, unless it is in pieces ("C₆H₄(CH₃)₂") or only an element ("O")
                if ("(" in known || ClientFormulas.Formula(known, 0).atoms.toSet() != ClientFormulas.Formula(it.formula, 0).atoms.toSet()) {
                    facts.add(tr("tooltip.fact_formula") to ClientFormulas.letters(it.formula, Theme.FORMULA))
                }
            }
            listOfNotNull(molecule?.also, flavour?.also).firstOrNull { it != "-" }?.let { fact(tr("tooltip.fact_also_called"), it) }
            if (flavour != null && flavour.madeOf != "-") { fact(tr("tooltip.fact_made_of"), flavour.madeOf) }
            (alloy?.parts ?: mix?.parts)?.chunked(4)?.forEachIndexed { i, parts ->
                facts.add((if (i == 0) tr("tooltip.fact_made_of") else "") to Elements.shares(parts))
            }
            (alloy?.density ?: salt?.density)?.let { if (it != "-") { fact(tr("tooltip.fact_density"), "$it g/cm³") } }
            if (atom == null) { (molecule?.mass ?: mix?.mass)?.let { fact(tr("tooltip.fact_molar_mass"), "$it g/mol") } }
            timeline = atom?.let { found ->
                Timelines.Timeline(tr("tooltip.fact_discovered") + " " + (if (found.year == "-") tr("tooltip.discovered_ancient") else found.year), found.since,
                    found.color, Elements.all().values.map { it.since to it.color })
            } ?: alloy?.takeIf { it.year != "-" }?.let { made ->
                // One is only "found in nature".
                val text = if (made.since == Timelines.ANCIENT) made.year.replaceFirstChar { it.uppercase() } else tr("tooltip.fact_first_made") + " " + made.year
                Timelines.Timeline(text, made.since, made.lit[0].color, Alloys.list!!.values.filter { it.year != "-" }.map { it.since to it.lit[0].color })
            }
            val heat = atom?.heat ?: listOf("melts", alloy?.melts ?: salt?.melts ?: "-")
            if (heat.last() != "-") { thermometer = Thermometers.Thermometer(tr("tooltip.fact_" + heat[0]), heat[1].toInt()) }
            if (!stack.isFluid && molecule == null && flavour == null && model == null) return@apply
            if (!stack.isFluid && (crystal != null || model is Alloys.Alloy || model is Crystals.Crystal)) return@apply
            // Percent by weight, over what an atom weighs: how many of each there are.
            state = States.State(if (stack.isFluid) CompatPipes.matter(stack) else null, CompatPipes.temperature(stack),
                (alloy?.parts ?: mix?.parts)?.map { (atom, weight) -> atom.ball to weight / atom.mass.toFloat() } ?: atom?.let { listOf((it.color and 0xFFFFFF) to 1f) }
                    ?: salt?.balls?.map { it.color to 1f } ?: listOf(States.color(stack) to 1f))
        }

        fun line(text: String): Tip = apply { add(Component.literal(text)) }
        fun line(color: Int, text: String): Tip = apply { add(colored(color, text)) }
        /** "Label: value", with the value brighter than its label. */
        fun value(label: String, shown: String): Tip = value(label, Theme.TEXT, shown, "")
        fun value(label: String, color: Int, shown: String, after: String): Tip =
            apply { add(Component.literal(label + (if (label.endsWith(":")) " " else ": ")).append(colored(color, shown)).append(after)) }
        fun hint(text: String): Tip = line(Theme.FAINT, text)

        /** Why a dead loop stands still, and what it needs from outside when it uses more than it gives back. */
        fun deadLoop(n: CoreModelNode, reason: CoreSolver.Reason): Tip {
            if (reason.back >= 1.0) { return line(tr("reason.dead_loop_desc")) }
            line(tr("reason.loop_back", reason.backPercent())).line(tr("reason.loop_back_counts"))
            val stack = n.inputs[reason.port]
            return line(Theme.TEXT, tr("reason.loop_outside", ClientGuiFormat.formatRate(reason.outside, stack), stack.displayName)).hint(tr("reason.loop_fix"))
        }
        /** A key or click and what it does. */
        fun keys(keys: String, does: String): Tip = hint("$keys: $does")
        fun debug(label: String, value: Any?): Tip = hint("[Debug] $label: $value")

        /** Why a machine can't run. */
        fun problems(warnings: List<Component>): Tip = apply {
            line(Theme.PROBLEM, "⚠ " + tr("node_warning.inactive"))
            for (w in warnings) { line(Theme.PROBLEM, w.string) }
        }

        companion object { fun colored(color: Int, text: String): Component = Component.literal(text).withStyle { it.withColor(color) } }
    }

    /**
     * Small drawings of molecules, flat and in 3D, in the ways picked in Settings. Where their lines, letters and balls go stands in `gregsheet_notes/molecules.txt` and
     * `molecule-models.txt`, written by `dev/molecules.mjs`.
     */
    object Molecules {
        /** Picture pixels per GUI pixel. */
        const val RES = 8
        /** By material name; read when the first one is asked for, and again after a push. */
        var list: Map<String, Drawing>? = null

        val all: Map<String, Drawing> get() = list ?: run {
            val models = Flavours.read("molecule-models.txt") { it }
            Flavours.read("molecules.txt") { parts ->
                val name = parts[0].substringBefore(",")
                val model = models[name]!!
                Drawing(parts[2], parts[3], parts[4], flat(name, parts, model), listOf(SolidLook.STICKS, SolidLook.BALLS).associateWith {
                    solid("$name/${lower(it.name)}", many(model[5]), many(model[6]), it)
                })
            }
        }.also { list = it }

        fun of(stack: Stack): Drawing? = all[Flavours.name(stack)]

        fun many(part: String) = part.split(", ").filter { it.isNotEmpty() }

        fun flat(name: String, parts: List<String>, model: List<String>): Map<FlatLook, Picture> {
            fun MutableMap<FlatLook, Picture>.add(look: FlatLook, size: String, lines: List<String>, letters: String, circles: List<String>, wide: Int, high: Int) =
                put(look, Flat("$name/${lower(look.name)}", size.split(" ").map { it.toFloat() }, lines, many(letters), circles, wide, high))
            val lines = many(parts[6])
            val circles = many(parts[8])
            return buildMap {
                add(FlatLook.LINES, parts[5], lines, parts[7], listOf(), 120, 64)
                if (circles.isNotEmpty()) { add(FlatLook.CIRCLES, parts[5], lines.filter { !it.endsWith("r") }, parts[7], circles, 120, 64) }
                if (model[2] != "-") { add(FlatLook.ATOMS, model[2], many(model[3]), model[4], listOf(), 160, 90) }
            }
        }

        /** One molecule: [also] is another name it has, or "-", [formula] its atoms added up, [mass] grams per mole. */
        class Drawing(val also: String, val formula: String, val mass: String, val flat: Map<FlatLook, Picture>, val solid: Map<SolidLook, Picture>) {
            /** The flat one and the one in 3D. Only lines where another way would look the same, without a ring for a circle, or is too crowded. */
            val shown get() = listOfNotNull(if (CoreStorage.molecules == FlatLook.NONE) null else flat[CoreStorage.molecules] ?: flat[FlatLook.LINES],
                solid[CoreStorage.molecules3d])
        }

        /** [size] is its width and height, drawn [most] times as large, or smaller where a large one would not fit. */
        abstract class Picture(val name: String, val size: List<Float>, most: Float, wide: Int, high: Int) {
            val scale = minOf(most, wide / size[0], high / size[1])
            val width = Math.ceil(size[0] * scale.toDouble()).toInt()
            val height = Math.ceil(size[1] * scale.toDouble()).toInt()
            val texture by lazy { id("gregsheet:molecule/$name")!!.also { ClientGui.SmoothTexture(picture(), it, 3) } }

            fun picture() = BufferedImage(width * RES, height * RES, BufferedImage.TYPE_INT_ARGB).also { paint(it) }
            abstract fun paint(image: BufferedImage)
        }

        /**
         * In teal, its letters as tall as the tooltip's text: a line is "x y x y", with a d behind it when dashed, a letter "x y letter hydrogens side",
         * a circle "x y radius".
         */
        class Flat(name: String, size: List<Float>, val lines: List<String>, val letters: List<String>, val circles: List<String>, wide: Int, high: Int) :
            Picture(name, size, 1.4f, wide, high) {
            override fun paint(image: BufferedImage) {
                val g = ClientTierLabels.smooth(image)
                g.scale((RES * scale).toDouble(), (RES * scale).toDouble())
                g.color = Color(Theme.FORMULA)
                val solid = BasicStroke(0.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                val dashed = BasicStroke(0.8f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1f, floatArrayOf(1.5f, 1.1f), 0f)
                for (line in lines) {
                    val (ax, ay, bx, by) = line.split(" ").take(4).map { it.toDouble() }
                    g.stroke = if (line.endsWith("d")) dashed else solid
                    g.draw(Line2D.Double(ax, ay, bx, by))
                }
                g.stroke = solid
                for (circle in circles) { circle.split(" ").map { it.toDouble() }.let { (x, y, r) -> g.draw(Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r)) } }
                for (letter in letters) {
                    val (x, y, text, hydrogens, side) = letter.split(" ")
                    val name = text.trim('⁺', '⁻')
                    val half = write(g, name, 0f, 0f, OFF) / 2
                    val left = x.toFloat() - half
                    val base = y.toFloat() + 2.6f
                    write(g, text, left - write(g, text.substringBefore(name), 0f, 0f, OFF), base)
                    if (hydrogens == "-") continue
                    when (side) {
                        "L" -> write(g, hydrogens, left - write(g, hydrogens, 0f, 0f, OFF) - 0.2f, base)
                        "R" -> write(g, hydrogens, left + 2 * half + 0.2f, base)
                        else -> write(g, hydrogens, left, base + (if (side == "U") -6.6f else 6.6f))
                    }
                }
                g.dispose()
            }

            /** Writes with low digits and high charges, or only measures. Returns how wide it is. */
            fun write(g: Graphics2D, text: String, x: Float, base: Float, draw: Toggle = ON): Float {
                var at = x
                for (c in text) {
                    val low = c.code in Formula.LOW_DIGITS
                    val high = c in "⁺⁻"
                    val shown = when { low -> '0' + (c.code - Formula.LOW_DIGITS.first); c == '⁺' -> '+'; c == '⁻' -> '–'; else -> c }.toString()
                    g.font = Formula.LETTERS.deriveFont(if (low || high) 5f else 7.4f)
                    if (draw == ON) { g.drawString(shown, at, base + (if (low) 1.2f else if (high) -3f else 0f)) }
                    at += g.font.getStringBounds(shown, g.fontRenderContext).width.toFloat()
                }
                return at - x
            }
        }

        /** How large an atom is, in ångström, and the colour it has in every chemistry set. */
        enum class Element(val size: Float, val color: Int) {
            H(1.1f, 0xF4F4F4), B(1.92f, 0xFFB5B5), C(1.7f, 0x6A6A6E), N(1.55f, 0x4468F0), O(1.52f, 0xF03030), F(1.47f, 0x8FE04F), Si(2.1f, 0xE8C49A),
            P(1.8f, 0xFF8A1E), S(1.8f, 0xF2DC3A), Cl(1.75f, 0x33D633), Ti(2.15f, 0xBFC2C7), Ru(2.05f, 0x3C9AA0), Sb(2.06f, 0xA070BC), W(2.1f, 0x4FA3D8),
            Os(2.0f, 0x4C7FA8), Pb(2.02f, 0x7A7F8C), U(1.86f, 0x2FA8F0)
        }
        /** Those of a stick know which way it goes ([ax], [ay], [az], 1 long): they are lit as one round rod. */
        class Ball(val x: Float, val y: Float, val z: Float, val r: Float, val color: Int, val ax: Float = 0f, val ay: Float = 0f, val az: Float = 0f)

        /** An atom is "element x y z" in hundredths of an ångström, "-" where a plastic goes on, a stick "atom atom order". Sticks are rows of small balls. */
        fun solid(name: String, atoms: List<String>, sticks: List<String>, look: SolidLook): Picture {
            val spots = atoms.map { atom -> atom.split(" ").let { it[0] to it.drop(1).map { v -> v.toFloat() / 100 } } }
            fun element(i: Int) = attempt { Element.valueOf(spots[i].first) }
            val balls = ArrayList<Ball>()
            for ((i, spot) in spots.withIndex()) {
                val (x, y, z) = spot.second
                element(i)?.let { balls.add(Ball(x, y, z, it.size * (if (look == SolidLook.BALLS) 1f else 0.26f), it.color)) }
            }
            for (stick in if (look == SolidLook.STICKS) sticks else listOf()) {
                val (a, b, order) = stick.split(" ").map { it.toInt() }
                val (ax, ay, az) = spots[a].second
                val (bx, by, bz) = spots[b].second
                val length = Math.hypot((bx - ax).toDouble(), (by - ay).toDouble()).toFloat()
                val whole = Math.hypot(length.toDouble(), (bz - az).toDouble()).toFloat()
                val r = if (order == 1) 0.14f else 0.1f
                for (n in 0 until order) {
                    val off = if (length < 0.01f) 0f else (n - (order - 1) / 2f) * 0.3f / length
                    for (k in 0..80) {
                        val t = k / 80f
                        val color = (if (t < 0.5f) element(a) ?: element(b) else element(b) ?: element(a))!!.color
                        balls.add(Ball(ax + (bx - ax) * t - (by - ay) * off, ay + (by - ay) * t + (bx - ax) * off, az + (bz - az) * t, r, color,
                            (bx - ax) / whole, (by - ay) / whole, (bz - az) / whole))
                    }
                }
            }
            val left = balls.minOf { it.x - it.r }
            val top = balls.minOf { it.y - it.r }
            return Solid(name, listOf(balls.maxOf { it.x + it.r } - left, balls.maxOf { it.y + it.r } - top),
                balls.map { Ball(it.x - left, it.y - top, it.z, it.r, it.color, it.ax, it.ay, it.az) }, if (look == SolidLook.STICKS) 14f else 11f)
        }

        /** Balls in the light, each pixel showing the one in front. */
        class Solid(name: String, size: List<Float>, val balls: List<Ball>, most: Float) : Picture(name, size, most, 120, 64) {
            override fun paint(image: BufferedImage) {
                val front = FloatArray(image.width * image.height) { -1e9f }
                val s = scale * RES
                for (ball in balls) {
                    for (py in Math.max(0, ((ball.y - ball.r) * s).toInt())..Math.min(image.height - 1, ((ball.y + ball.r) * s).toInt())) {
                        for (px in Math.max(0, ((ball.x - ball.r) * s).toInt())..Math.min(image.width - 1, ((ball.x + ball.r) * s).toInt())) {
                            val nx = ((px + 0.5f) / s - ball.x) / ball.r
                            val ny = ((py + 0.5f) / s - ball.y) / ball.r
                            val inside = 1 - nx * nx - ny * ny
                            if (inside <= 0) continue
                            val nz = Math.sqrt(inside.toDouble()).toFloat()
                            val z = ball.z + nz * ball.r
                            if (z <= front[py * image.width + px]) continue
                            front[py * image.width + px] = z
                            // The light comes from the upper left, over the viewer's shoulder.
                            val along = nx * ball.ax + ny * ball.ay + nz * ball.az
                            val straight = Math.sqrt(Math.max(0.1, 1.0 - along * along)).toFloat()
                            fun lit(x: Float, y: Float, z: Float) =
                                Math.max(0f, (x * (nx - along * ball.ax) + y * (ny - along * ball.ay) + z * (nz - along * ball.az)) / straight)
                            val light = lit(-0.45f, -0.55f, 0.7f)
                            val shine = Math.pow(lit(-0.25f, -0.31f, 0.92f).toDouble(), 40.0).toFloat() * 0.55f
                            fun part(shift: Int) = clamp((ball.color shr shift and 0xFF) * (0.4f + 0.62f * light) + 255 * shine, 0f, 255f).toInt() shl shift
                            image.setRGB(px, py, 0xFF000000.toInt() or part(16) or part(8) or part(0))
                        }
                    }
                }
            }
        }
    }

    /** What mixtures are made of, and a text about the real thing, written by hand in `gregsheet_notes/flavour.txt`. */
    object Flavours {
        /** By material name; read when the first one is asked for, and again after a push. */
        var list: Map<String, Flavour>? = null

        class Flavour(val also: String, val madeOf: String, val story: String)

        fun of(stack: Stack): Flavour? = (list ?: read("flavour.txt") { Flavour(it[1], it[2], it[3]) }.also { list = it })[name(stack)]

        fun name(stack: Stack) = if (CompatPipes.matter(stack) == CompatPipes.Matter.PLASMA) null else Reflect.call(CompatPipes.material(stack), "getName")

        /** One of our lists in `gregsheet_notes`: a line has parts between bars, the first of them the materials it is about. */
        fun <T> read(file: String, make: (List<String>) -> T): Map<String, T> =
            (Minecraft.getInstance().resourceManager.getResource(id("gregsheet:${ClientNotebook.Shelf.OURS}/$file")!!).orElse(null)
                ?.open()?.use { String(it.readAllBytes()) } ?: "").lines().filter { it.isNotBlank() && !it.startsWith("#") }.flatMap { line ->
                val parts = line.split("|").map { it.trim() }
                val made = make(parts)
                parts[0].split(", ").map { it to made }
            }.toMap()
    }

    /** The elements by the formula GregTech gives them ("Ni", "U-235", and "C" for diamond too), from `gregsheet_notes/elements.txt`. */
    object Elements {
        /** By formula; read when the first one is asked for, and again after a push. */
        var list: Map<String, Atom>? = null
        /** Picture pixels per GUI pixel. */
        const val RES = 5
        /** The small periodic table: a cell with its gap, and the size of all. */
        const val CELL = 4
        const val TABLE_W = 18 * CELL
        const val TABLE_H = 9 * CELL + 2
        const val TILE_W = 72
        const val TILE_H = 52
        val COLORS = mapOf("alkali metal" to 0xE3AE4B, "alkaline earth metal" to 0xD6D96A, "transition metal" to 0xE89A88, "post-transition metal" to 0x86C0DB,
            "metalloid" to 0x74CDA2, "nonmetal" to 0x8EDB7C, "halogen" to 0x5FD3C8, "noble gas" to 0xC79AE3, "lanthanide" to 0xCDAA6C, "actinide" to 0xEA98BE)

        /** What turns above the table, [size] wide and high (0 for only the table), and which cells it lights up. */
        interface Model {
            val size: Int
            val lit: List<Atom>
            /** With its middle at x, y. */
            fun draw(graphics: GuiGraphics, x: Float, y: Float)
        }

        /** The periodic table with these elements lit up. */
        fun drawTable(graphics: GuiGraphics, x: Int, y: Int, lit: List<Atom>) = graphics.drawManaged {
            fun cell(e: Atom, grow: Int, color: Int) = Box(x + (e.column - 1) * CELL - grow, y + (e.row - 1) * CELL + (if (e.row > 7) 2 else 0) - grow,
                CELL - 1 + 2 * grow, CELL - 1 + 2 * grow).let { graphics.fill(it, color) }
            for (e in all().values) if ('-' !in e.formula) { cell(e, 0, Theme.alpha(e.color, 0x58)) }
            for (e in lit) cell(e, 1, Theme.TEXT)
            for (e in lit) cell(e, 0, e.color)
        }

        /** What a formula says: its elements with their percent by weight, and what a mole of it weighs, or null for a mixture ("(HCl)(H₂O)"). */
        class Mix(val parts: List<Pair<Atom, Float>>, val mass: String?) : Model {
            override val size get() = 0
            override val lit get() = parts.map { it.first }
            override fun draw(graphics: GuiGraphics, x: Float, y: Float) {}
        }

        /** Null for one element alone, and with made-up elements in it. */
        fun mix(formula: ClientFormulas.Formula): Mix? {
            val weights = formula.atoms.map { (symbol, n) -> (all()[symbol] ?: return null).let { it to n * it.mass.toDouble() } }
            if (weights.size < 2) return null
            val whole = weights.sumOf { it.second }
            return Mix(weights.sortedByDescending { it.second }.map { (atom, weight) ->
                atom to (weight / whole * 100).let { if (it >= 10) Math.round(it).toFloat() else Math.max(1, Math.round(it * 10)) / 10f }
            }, if (formula.groups.size > 1 && formula.groups.all { it[0] == '(' }) null else fmt("%.2f", whole))
        }

        /** "Fe 71%  Cr 18%", the letters in the colour of their atoms. */
        fun shares(parts: List<Pair<Atom, Float>>): Component = Component.empty().apply {
            parts.forEachIndexed { i, (atom, share) ->
                append(Tip.colored(ClientTierLabels.bright(Color(atom.ball)).rgb and 0xFFFFFF, (if (i == 0) "" else "  ") + atom.formula))
                append(" " + share.toString().removeSuffix(".0") + "%")
            }
        }

        fun of(stack: Stack): Atom? = all()[ClientFormulas.of(stack).text]
        fun all() = list ?: Flavours.read("elements.txt") { p ->
            val (column, row) = p[7].split(" ").map { it.toInt() }
            Atom(p[0], p[1].toInt(), p[2], p[3], p[4].split(" ").map { it.toInt() }, p[5].split(" "), p[6], column, row, p[8].toInt(16), p[9], p[10], p[11])
        }.also { list = it }

        /**
         * One element: [shells] is how many electrons go round in each ring, [heat] "melts" or "boils" and at how many °C, or only "-", [year] "-" when known of
         * old, [ball] its colour in an alloy or salt, [structure] its own crystal and [hardness] on the Mohs scale, "-" where there is none.
         */
        class Atom(val formula: String, val number: Int, val mass: String, val group: String, val shells: List<Int>, val heat: List<String>, val year: String,
            val column: Int, val row: Int, val ball: Int, val name: String, val structure: String, val hardness: String) : Model {
            val color = COLORS[group]!! or 0xFF000000.toInt()
            val since = Timelines.year(year)
            val gap = Math.min(5.5f, 22f / shells.size)
            fun radius(shell: Int) = 8 + gap * (shell + 1)
            override val size = Math.ceil(2.0 * radius(shells.lastIndex) + 3).toInt()
            val rings by lazy { shells.indices.map { i -> id("gregsheet:atom/${number}_$i")!!.also { ClientGui.SmoothTexture(ring(i), it, 3) } } }

            /** One ring with its electrons, the innermost with the nucleus too. It fills the picture but for 2 at each side. */
            fun ring(shell: Int): BufferedImage {
                val r = radius(shell).toDouble()
                val image = BufferedImage(Math.ceil((r + 2) * 2 * RES).toInt(), Math.ceil((r + 2) * 2 * RES).toInt(), BufferedImage.TYPE_INT_ARGB)
                val g = ClientTierLabels.smooth(image)
                g.scale(RES.toDouble(), RES.toDouble())
                g.translate(r + 2, r + 2)
                fun disc(x: Double, y: Double, r: Double) = Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r)
                g.color = Color(Theme.alpha(color, 0x38), true)
                if (shell == 0) { g.fill(disc(0.0, 0.0, 7.5)) }
                g.color = Color(Theme.alpha(color, 0x60), true)
                g.stroke = BasicStroke(0.4f)
                g.draw(disc(0.0, 0.0, r))
                g.color = Color(color)
                for (n in 0 until shells[shell]) { (2 * Math.PI * n / shells[shell]).let { g.fill(disc(r * Math.cos(it), r * Math.sin(it), if (gap > 4) 1.4 else 1.1)) } }
                g.dispose()
                return image
            }

            override val lit get() = listOf(this)

            /** Its box of the periodic table: number, symbol, name and mass, the electrons of each ring at the right, and its group under it. */
            fun drawTile(graphics: GuiGraphics, x: Int, y: Int) {
                fun write(text: String, left: Float, top: Float, scale: Float, ink: Int = 0x1B1B1D) =
                    graphics.at(left, top, scale) { graphics.drawString(font, Tip.colored(ink, text), 0, 0, Theme.TEXT, false) }
                graphics.fill(x, y, x + TILE_W, y + TILE_H, Color(color).darker().rgb)
                graphics.fill(x + 1, y + 1, x + TILE_W - 1, y + TILE_H - 1, color)
                write("$number", x + 4f, y + 4f, 1f)
                write(formula.substringBefore('-'), x + 4f, y + 12.5f, 2f)
                write(name, x + 4f, y + 31f, Math.min(1f, 53f / font.width(name)))
                write(mass, x + 4f, y + 41f, 1f)
                shells.forEachIndexed { i, n -> write("$n", x + TILE_W - 4 - font.width("$n") * 0.7f, y + 4 + i * 6.4f, 0.7f) }
                write(group, x + 1f, y + TILE_H + 2.5f, 0.75f, color and 0xFFFFFF)
            }

            /** Its electrons go round, the inner ones faster. */
            override fun draw(graphics: GuiGraphics, x: Float, y: Float) {
                for (i in shells.indices) {
                    graphics.at(x, y, (radius(i) + 2) / 32) {
                        graphics.pose().mulPose(Axis.ZP.rotationDegrees(Util.getMillis() % 3_600_000 * 0.05f / (i + 1)))
                        graphics.picture(rings[i], -32, -32, 64, 64)
                    }
                }
                formula.substringBefore('-').let { graphics.at(x - font.width(it) / 2f, y - 4, 1f) { graphics.drawString(font, it, 0, 0, Theme.TEXT, false) } }
            }
        }
    }

    /** How the atoms of metals are stacked, for alloys and most elements. */
    object Lattices {
        /** A place in the crystal, its edges at -1 and 1, y up and z towards the viewer. */
        class Spot(val x: Float, val y: Float, val z: Float) {
            fun to(o: Spot) = Math.sqrt(((x - o.x) * (x - o.x) + (y - o.y) * (y - o.y) + (z - o.z) * (z - o.z)).toDouble())
        }

        /** Where its metals sit ([frame] is what lines run between), and the gaps between them, where carbon and nitrogen go. */
        class Lattice(val frame: List<Spot>, inner: List<Spot>, val gaps: List<Spot>) {
            val metals = frame + inner
            val lines = frame.flatMapIndexed { i, a -> frame.drop(i + 1).filter { a.to(it) < 2.05 }.map { Crystals.Line(a, it, Theme.HOVER_LINE) } }
        }

        /** The 27 places on a 3 x 3 x 3 cube, by how many of their three numbers are 0: 0 its corners, 1 the middles of its edges, 2 of its faces, 3 its own. */
        val CUBE = (0..26).map { Spot(it % 3 - 1f, it / 3 % 3 - 1f, it / 9 - 1f) }.groupBy { s -> listOf(s.x, s.y, s.z).count { it == 0f } }
        fun ring(count: Int, radius: Float, y: Float) = (0 until count).map { 2 * Math.PI * (it + 0.25) / count }
            .map { Spot(radius * Math.cos(it).toFloat(), y, radius * Math.sin(it).toFloat()) }
        val HEXAGONS = ring(6, 1.2f, -0.95f) + ring(6, 1.2f, 0.95f)
        val CAPS = listOf(Spot(0f, -0.95f, 0f), Spot(0f, 0.95f, 0f))
        val ALL = mapOf("BC cubic" to Lattice(CUBE[0]!!, CUBE[3]!!, CUBE[1]!!), "FC cubic" to Lattice(CUBE[0]!!, CUBE[2]!!, CUBE[1]!!),
            "rock salt" to Lattice(CUBE[0]!!, CUBE[2]!!, CUBE[1]!! + CUBE[3]!!),
            "tetragonal" to Lattice(CUBE[0]!!.map { Spot(it.x, it.y * 0.65f, it.z) }, CUBE[3]!!, listOf()),
            "hexagonal" to Lattice(HEXAGONS, CAPS + ring(3, 0.69f, 0f), listOf()), "hexagonal/WC" to Lattice(HEXAGONS, CAPS, ring(3, 0.69f, 0f)))
    }

    /** Alloys and hard carbides by material name, from `gregsheet_notes/alloys.txt`: a crystal that turns, its atoms mixed as in the real thing. */
    object Alloys {
        /** By material name; read when the first one is asked for, and again after a push. */
        var list: Map<String, Alloy>? = null

        fun of(stack: Stack): Alloy? = (list ?: Flavours.read("alloys.txt") { p ->
            Alloy(p[1], p[2].split(" ").chunked(2).map { (symbol, share) -> Elements.all()[symbol]!! to share.toFloat() }, p[3], p[4], p[5])
        }.also { list = it })[Flavours.name(stack)]

        /** [parts] are its elements with their percent by weight; [melts] in °C, [density] and [year] are "-" where that is not known. */
        class Alloy(val lattice: String, val parts: List<Pair<Elements.Atom, Float>>, val melts: String, val density: String, val year: String) : Elements.Model {
            override val size get() = 66
            override val lit get() = parts.map { it.first }
            val since = Timelines.year(year)

            /** Which atom sits where. A share of the atoms becomes a share of the places, one at least; the light ones go in the gaps, if there are any. */
            val balls: List<Crystals.Ball> by lazy {
                val at = Lattices.ALL[lattice]!!
                val (small, large) = parts.map { (atom, share) -> atom to share / atom.mass.toFloat() }
                    .partition { at.gaps.isNotEmpty() && it.first.formula in listOf("C", "N") }
                val metals = large.sumOf { it.second.toDouble() }
                val counts = large.drop(1).map { (atom, share) -> atom to Math.max(1, Math.round(share / metals * at.metals.size).toInt()) }
                // Every fifth place, so that the same ones do not end up side by side.
                val mixed = counts.flatMap { (atom, n) -> List(n) { atom } }
                at.metals.indices.map { i -> Crystals.Ball(at.metals[i * 5 % at.metals.size], 5.2f, (mixed.getOrNull(i) ?: large[0].first).ball) } + small.flatMap { (atom, share) ->
                    (if (share > 0.5 * metals) at.gaps else at.gaps.take(1)).map { Crystals.Ball(it, if (atom.formula in listOf("C", "N")) 3.2f else 5.2f, atom.ball) }
                }
            }

            override fun draw(graphics: GuiGraphics, x: Float, y: Float) =
                Crystals.Piece(lattice, "-", Lattices.ALL[lattice]!!.lines, balls).draw(graphics, x - 3, y, 1f)
        }

        val textures = HashMap<Int, ResourceLocation>()
        fun ball(color: Int) = textures.getOrPut(color) {
            Molecules.Solid("ball/" + fmt("%06x", color), listOf(2f, 2f), listOf(Molecules.Ball(1f, 1f, 0f, 1f, color)), 10f).texture
        }
    }

    /** Salts and minerals by material name, from `gregsheet_notes/crystals.txt`: a piece of their real crystal, turning. */
    object Crystals {
        /** By material name; read when the first one is asked for, and again after a push. */
        var list: Map<String, Crystal>? = null
        var shapes: Map<String, Shape>? = null
        fun shape(structure: String) = (shapes ?: Flavours.read("crystal-shapes.txt") { Shape(it) }.also { shapes = it })[structure]!!

        class Ball(val at: Lattices.Spot, val r: Float, val color: Int)
        class Line(val from: Lattices.Spot, val to: Lattices.Spot, val color: Int)

        /** A line of `crystal-shapes.txt`: a box (none round one molecule), the kind of place and the spot of each atom, and the lines round it and between atoms. */
        class Shape(parts: List<String>) {
            fun spot(at: String) = at.split(" ").map { it.toInt() / 1000f }.let { (x, y, z) -> Lattices.Spot(x, y, z) }
            val corners = if (parts[1] == "-") listOf() else parts[1].split(", ").map { spot(it) }
            val atoms = parts[2].split(", ").map { it[0] - 'A' to spot(it.drop(2)) }
            val lines = corners.indices.flatMap { a -> listOf(1, 2, 4).filter { a and it == 0 }.map { Line(corners[a], corners[a + it], Theme.LINE) } } +
                parts[3].split(", ").map { it.split(" ").map { i -> atoms[i.toInt()].second }.let { (a, b) -> Line(a, b, Theme.HOVER_LINE) } }
        }

        fun of(stack: Stack): Crystal? = (list ?: Flavours.read("crystals.txt") { p ->
            Crystal(p[1], shape(p[1]), p[2].split(" ").map { it.split("/").map { e -> Elements.all()[e]!! } }, p[3], p[4], p[5])
        }.also { list = it })[Flavours.name(stack)]

        /** The crystal of one element in the colour of its group: its usual one, or [own] of a material that has another (diamond). */
        fun one(atom: Elements.Atom, own: Crystal?): Piece? {
            val structure = own?.structure ?: atom.structure
            if (structure == "-") return null
            val lattice = Lattices.ALL[structure]
            val spots = lattice?.metals ?: shape(structure).atoms.map { it.second }
            return Piece(structure, own?.hardness ?: atom.hardness, lattice?.lines ?: shape(structure).lines,
                spots.map { Ball(it, if (lattice != null) 5.2f else 4f * smaller(spots.size), atom.color and 0xFFFFFF) })
        }

        /** Balls are smaller where there are many. */
        fun smaller(count: Int) = Math.min(1f, Math.cbrt(26.0 / count).toFloat())

        /** [places] are the elements on each kind of place, taking turns; [melts] in °C, [density] and [hardness] are "-" where there is none. */
        class Crystal(val structure: String, val shape: Shape, val places: List<List<Elements.Atom>>, val melts: String, val density: String, val hardness: String) :
            Elements.Model {
            override val size get() = if (hardness == "-") 72 else 80
            override val lit = places.flatten().distinct()

            /** Metals are the large balls. */
            val balls = shape.atoms.groupBy({ it.first }, { it.second }).flatMap { (kind, spots) ->
                spots.mapIndexed { i, spot ->
                    val atom = places[kind][i % places[kind].size]
                    Ball(spot, when {
                        atom.formula == "H" -> 1.9f
                        atom.group in listOf("nonmetal", "halogen") -> 2.9f
                        else -> 4f
                    } * smaller(shape.atoms.size), atom.ball)
                }
            }

            override fun draw(graphics: GuiGraphics, x: Float, y: Float) =
                Piece(structure, hardness, shape.lines, balls).draw(graphics, x - 3, y - (size - 72) / 2f, 1f)
        }

        /**
         * A crystal as it is drawn: [structure] stands along its right side, without what follows a slash ("hexagonal/La"), and [hardness] on the Mohs scale under
         * it, but for "-".
         */
        class Piece(val structure: String, val hardness: String, val lines: List<Line>, val balls: List<Ball>) {
            /** With its middle at x, y. Turns once in 15 seconds, seen from a little above, the far atoms behind the near ones. */
            fun draw(graphics: GuiGraphics, x: Float, y: Float, scale: Float) {
                val turn = Util.getMillis() % 15_000 / 15_000.0 * 2 * Math.PI
                val sin = Math.sin(turn).toFloat()
                val cos = Math.cos(turn).toFloat()
                val half = 19 * scale
                fun seen(s: Lattices.Spot): Lattices.Spot {
                    val near = s.z * cos - s.x * sin
                    return Lattices.Spot((s.x * cos + s.z * sin) * half, (near * 0.36f - s.y * 0.93f) * half, near * 0.93f + s.y * 0.36f)
                }
                val things = ArrayList<Pair<Float, () -> Unit>>()
                for (line in lines) {
                    val from = seen(line.from)
                    val to = seen(line.to)
                    things.add((from.z + to.z) / 2 to {
                        graphics.at(x + from.x, y + from.y, 0.5f) {
                            graphics.pose().mulPose(Axis.ZP.rotation(Math.atan2((to.y - from.y).toDouble(), (to.x - from.x).toDouble()).toFloat()))
                            val length = 2 * Math.hypot((to.x - from.x).toDouble(), (to.y - from.y).toDouble())
                            graphics.fill(0, 0, Math.round(length).toInt(), 1, line.color)
                        }
                    })
                }
                for (ball in balls) seen(ball.at).let { s ->
                    things.add(s.z to {
                        graphics.at(x + s.x, y + s.y, ball.r * scale * (1 + s.z * 0.08f) / 10) { graphics.picture(Alloys.ball(ball.color), -10, -10, 20, 20) }
                    })
                }
                for ((_, draw) in things.sortedBy { it.first }) draw()
                writeUp(graphics, structure.substringBefore('/'), x + 33 * scale + 1, y, 66 * scale)
                if (hardness != "-") { writeUnder(graphics, tr("tooltip.mohs", hardness), x, y + 35 * scale) }
            }
        }
    }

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
        const val RES = 8
        const val W = 14
        const val H = 52
        /** Room for one with its texts, and the space before it. */
        const val WIDTH = 42
        val textures = HashMap<Int, ResourceLocation>()

        /** Blue below 0 °C, then as hot metal glows: red, orange, yellow, nearly white. */
        val COLORS = listOf(-273 to 0x4F7DF0, -1 to 0x8CC4F5, 0 to 0xC8463C, 1000 to 0xEA7036, 2000 to 0xF4B843, 4000 to 0xFFF6D8)
        fun color(degrees: Int): Color {
            val (from, to) = COLORS.zipWithNext().first { degrees <= it.second.first }
            val part = (degrees - from.first) / (to.first - from.first).toFloat()
            fun mix(shift: Int) = ((from.second shr shift and 0xFF) * (1 - part) + (to.second shr shift and 0xFF) * part).toInt()
            return Color(mix(16), mix(8), mix(0))
        }
        fun level(degrees: Int) = 41 - (degrees + 273) / 4273f * 37

        fun paint(degrees: Int): BufferedImage {
            val image = BufferedImage(W * RES, H * RES, BufferedImage.TYPE_INT_ARGB)
            val g = ClientTierLabels.smooth(image)
            g.scale(RES.toDouble(), RES.toDouble())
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
            g.dispose()
            return image
        }

        class Thermometer(val label: String, val degrees: Int) {
            /** With its left upper corner at x, y; as tall as an element's tile with the text under it. */
            fun draw(graphics: GuiGraphics, x: Int, y: Int) {
                val texture = textures.getOrPut(degrees) { id("gregsheet:thermometer/$degrees")!!.also { ClientGui.SmoothTexture(paint(degrees), it, 3) } }
                graphics.picture(texture, x + 8, y, W, H)
                writeUp(graphics, label, x + 23f, y + H / 2f, H.toFloat())
                writeUnder(graphics, fmt("%,d °C", degrees), x + 17f, y + H + 2f)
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
                fun ball(color: Int, left: Double, top: Double, r: Double) =
                    graphics.at((x + left).toFloat(), (y + top).toFloat(), (r / 10).toFloat()) { graphics.picture(Alloys.ball(color), -10, -10, 20, 20) }
                /** The colours of so many balls: one at least of each, the rest of the most common. Every fifth, so that the same ones do not end up side by side. */
                fun balls(count: Int): List<Int> {
                    val whole = shares.sumOf { it.second.toDouble() }
                    val rarer = shares.drop(1).flatMap { (color, share) -> List(Math.max(1, Math.round(share / whole * count).toInt())) { color } }
                    return List(count) { rarer.getOrNull(it * 5 % count) ?: shares[0].first }
                }
                /** To and fro between the walls. */
                fun flying(colors: List<Int>, r: Double, speed: Double) {
                    fun bounce(way: Double, room: Double) = r + 1 + Math.abs(way % (2 * room) - room)
                    for ((i, color) in colors.withIndex()) {
                        val left = bounce(t * speed * (7 + i % 4 * 2.3) + i * 13.7, W - 2 * r - 2)
                        ball(color, left, bounce(t * speed * (9 - i % 3 * 2.1) + i * 23.3, H - 2 * r - 2), r)
                    }
                }
                val tint = Theme.alpha(shares[0].first, if (matter == CompatPipes.Matter.LIQUID) 0x40 else 0x18)
                graphics.fill(x, y + (if (matter == CompatPipes.Matter.LIQUID) 17 else 0), x + W, y + H, tint)
                graphics.renderOutline(x, y, W, H, Theme.HOVER_LINE)
                when {
                    matter == null -> for ((i, color) in balls(16).withIndex()) {
                        val left = 5.6 + i % 4 * 8.27 + 0.4 * Math.sin(t * (9 + i % 5) + i * 2.1)
                        ball(color, left, 34.8 - i / 4 * 8.27 + 0.4 * Math.cos(t * (8 + i % 3) + i), 4.1)
                    }
                    matter == CompatPipes.Matter.LIQUID -> for ((i, color) in balls(12).withIndex()) {
                        val turn = if (i < 9) t * 0.5 + i * Math.PI / 4.5 else i * Math.PI / 1.5 - t * 0.6
                        val sway = 0.6 * Math.sin(t * (1.3 + i % 4 * 0.3) + i * 2)
                        ball(color, 18 + (if (i < 9) 13.0 else 5.0) * Math.cos(turn) + sway, 28 + (if (i < 9) 6.8 else 1.5) * Math.sin(turn) - sway, 3.9)
                    }
                    matter == CompatPipes.Matter.GAS -> flying(balls(7), 3.0, 1.0)
                    else -> {
                        flying(balls(6), 3.0, 2.5)
                        flying(List(11) { ELECTRON }, 1.1, 6.0)
                    }
                }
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
                bar(0f, 16f, old, 0.75f, Theme.LINE)
                bar(old, 16f, w - old, 0.75f, Theme.HOVER_LINE)
                for ((other, itsColor) in others) { bar(at(other), 11.5f, 0.75f, 4.5f, Theme.alpha(itsColor, 0x60)) }
                for (mark in listOf(-3000, 1700, 1800, 1900, 2000)) {
                    val name = if (mark < 0) "${-mark} BC" else "$mark"
                    bar(at(mark), 16f, 0.75f, 2.5f, Theme.HOVER_LINE)
                    graphics.at(x + inside(name, at(mark), 0.6f) - font.width(name) * 0.3f, y + 19.5f, 0.6f) {
                        graphics.drawString(font, name, 0, 0, Theme.FAINT, false)
                    }
                }
                bar(at(year) - 0.25f, 9f, 1.25f, 7f, color)
                graphics.at(x + at(year) + 0.4f, y + 16.4f, 0.25f) { graphics.picture(Alloys.ball(color and 0xFFFFFF), -10, -10, 20, 20) }
                writeUnder(graphics, text, x + inside(text, at(year), 0.75f), y.toFloat())
            }
        }
    }

    /** In a GregTech cable's tooltip in inventories, EMI and ME terminals, a small table instead of GregTech's lines about voltage, amperage and loss. */
    object Cables {
        /** Signs up at the first screen, like [ClientFormulas.InInventories]: a live push can bring it, and it comes after the other mods. */
        init { MinecraftForge.EVENT_BUS.register(this) }
        fun signUp() {}

        fun cells(cable: CompatPipes.Cable): List<Pair<String, Component>> = listOf(
            tr("tooltip.cable_tier") to Tip.colored(ClientTierLabels.bright(Color(cable.tier.color)).rgb, cable.tier.name),
            tr("tooltip.cable_amps") to Tip.colored(Theme.TEXT, cable.amps.toString()),
            tr("tooltip.cable_loss") to Tip.colored(Theme.TEXT, cable.loss.toString()))

        /** EMI reads every tooltip for its search on another thread, and keeps finding the old words. */
        @SubscribeEvent(priority = EventPriority.LOWEST)
        fun show(event: ItemTooltipEvent) {
            if (!RenderSystem.isOnRenderThread()) return
            val cells = cells(CompatPipes.cable(event.itemStack.item) ?: return)
            val old = event.toolTip.filter { (it.contents as? TranslatableContents)?.key?.startsWith("gtceu.cable.") == true }
            val font = Minecraft.getInstance().font
            /** Spaces this wide: a bold one is a pixel wider than a plain one. */
            fun gap(pixels: Int): Component {
                val count = pixels / font.width(" ")
                val bold = Math.min(pixels % font.width(" "), count)
                return Component.literal(" ".repeat(count - bold)).append(Component.literal(" ".repeat(bold)).withStyle(ChatFormatting.BOLD))
            }
            val labels = Component.empty()
            val values = Component.empty()
            cells.forEachIndexed { i, (label, value) ->
                labels.append(Tip.colored(Theme.MUTED, label))
                values.append(value)
                if (i == cells.lastIndex) return@forEachIndexed
                val w = Math.max(font.width(label), font.width(value)) + 12
                labels.append(gap(w - font.width(label)))
                values.append(gap(w - font.width(value)))
            }
            event.toolTip.addAll(event.toolTip.indexOf(old.firstOrNull() ?: return), listOf(labels, values))
            event.toolTip.removeAll(old)
        }
    }

    /**
     * What stands under the lines of a tooltip, measured: pictures and rows of facts, and a text below them. [least] is how wide those lines are.
     * [w] has 5 px of room at the left and right, and [h] is 0 where there is nothing to show.
     */
    class Card(measure: GuiGraphics, tip: Tip, least: Int) {
        val molecule = tip.molecule?.shown.orEmpty()
        /** Flat and 3D stand side by side, or below each other where that gets too wide. */
        val beside = molecule.sumOf { it.width } <= 150
        val moleculeW = if (beside) molecule.sumOf { it.width + 10 } - 10 else molecule.maxOf { it.width }
        val moleculeH = if (beside) molecule.maxOfOrNull { it.height } else molecule.sumOf { it.height + 6 } - 6
        val facts = tip.facts
        val model = tip.model
        val picW = maxOf(0, moleculeW, if (model == null) 0 else Elements.TABLE_W)
        val picH = listOfNotNull(moleculeH, model?.size?.takeIf { it > 0 }, model?.let { Elements.TABLE_H }).let { it.sum() + 6 * Math.max(0, it.size - 1) }
        val aside = if (picW == 0) 0 else picW + 10
        val labelW = facts.maxOfOrNull { font.width(it.first) + 8 } ?: 0
        val atom = tip.atom
        val crystal = tip.crystal
        val thermometer = tip.thermometer
        val state = tip.state
        val timeline = tip.timeline
        val tileH = if (atom == null) 0 else Elements.TILE_H + 14
        /** State and thermometer stand above the rows beside an element's tile and crystal, else at the right of the rows. */
        val heatW = if (thermometer == null) 0 else Thermometers.WIDTH
        val stateW = if (state == null) 0 else States.WIDTH
        val sideW = if (atom == null) stateW + heatW else 0
        val sideH = Math.max(if (thermometer == null) 0 else Thermometers.H + 10, state?.height ?: 0)
        val tilesW = if (atom == null) 0 else Elements.TILE_W + stateW + (if (crystal == null) 0 else 74)
        val rowsH = tileH + facts.size * 12 + (if (timeline == null) 0 else Timelines.H)
        val factsH = maxOf(rowsH, picH, sideH)
        val inner = maxOf(least, aside + tilesW + heatW, aside + sideW + maxOf(if (timeline == null) 0 else Timelines.LEAST_W,
            labelW + (facts.maxOfOrNull { (_, value) -> value.toFlatList().sumOf { Board.partW(measure, it) } } ?: 0)))
        val story = font.split(Component.literal(tip.story), Math.max(inner, Board.STORY_W))
        val w = Math.max(inner, story.maxOfOrNull { font.width(it) } ?: 0) + 10
        val h = if (facts.isEmpty() && model == null && state == null) 0 else factsH + 8 + (if (story.isEmpty()) 0 else story.size * 10 + 4)

        /** Below y, with a line above it to divide it from the text there. */
        fun draw(graphics: GuiGraphics, x: Int, y: Int) {
            if (h == 0) return
            val top = y + 4
            graphics.fill(x + 1, y - 1, x + w - 1, y, Theme.CARD_LINE)
            val picY = top + (factsH - picH) / 2
            var at = 0
            for (it in molecule) {
                if (beside) { graphics.picture(it.texture, x + 5 + (picW - moleculeW) / 2 + at, picY + (moleculeH!! - it.height) / 2, it.width, it.height) }
                else { graphics.picture(it.texture, x + 5 + (picW - it.width) / 2, picY + at, it.width, it.height) }
                at += if (beside) it.width + 10 else it.height + 6
            }
            model?.draw(graphics, x + 5 + picW / 2f, picY + picH - Elements.TABLE_H - 6 - model.size / 2f)
            model?.let { Elements.drawTable(graphics, x + 5 + (picW - Elements.TABLE_W) / 2, picY + picH - Elements.TABLE_H, it.lit) }
            val rowsY = top + (factsH - rowsH) / 2 + tileH
            atom?.drawTile(graphics, x + 5 + aside, rowsY - tileH)
            crystal?.draw(graphics, x + aside + Elements.TILE_W + 41f, rowsY - tileH + 26f, 0.8f)
            if (atom == null) {
                state?.draw(graphics, x + w - heatW - States.WIDTH, top + (factsH - sideH) / 2)
                thermometer?.draw(graphics, x + w - heatW, top + (factsH - sideH) / 2)
            }
            else {
                state?.draw(graphics, x + aside + Elements.TILE_W + 10, rowsY - tileH)
                thermometer?.draw(graphics, x + aside + tilesW + 10, rowsY - tileH)
            }
            timeline?.draw(graphics, x + 5 + aside, rowsY + facts.size * 12 + 2, w - 10 - aside - sideW)
            facts.forEachIndexed { i, (label, value) ->
                val rowY = rowsY + i * 12
                if (i > 0 && label.isNotEmpty()) { graphics.fill(x + 5 + aside, rowY - 1, x + w - 5 - sideW, rowY, Theme.LINE) }
                graphics.drawString(font, label, x + 5 + aside, rowY + 1, Theme.MUTED, false)
                Board.drawLine(graphics, value, x + 5 + aside + labelW, rowY + 1, Theme.TEXT)
            }
            if (story.isNotEmpty()) { graphics.fill(x + 1, top + factsH + 1, x + w - 1, top + factsH + 2, Theme.CARD_LINE) }
            story.forEachIndexed { i, line -> graphics.drawString(font, line, x + 5, top + factsH + 6 + i * 10, Theme.MUTED, false) }
        }
    }

    /**
     * The card in tooltips that are not ours (the inventory, chests, ME terminals, machine windows, EMI): while Alt is held, or always (Chemistry Card Outside the
     * Board in Settings). Smaller where it would take more than about half of the screen.
     */
    class Outside(tip: Tip) : TooltipComponent, ClientTooltipComponent {
        val card = Minecraft.getInstance().let { Card(GuiGraphics(it, it.renderBuffers().bufferSource()), tip, 0) }
        val scale = Minecraft.getInstance().window.let { minOf(1f, 0.6f * it.guiScaledWidth / card.w, 0.55f * it.guiScaledHeight / card.h) }

        override fun getWidth(font: Font) = ceil((card.w - 6) * scale).toInt()
        override fun getHeight() = ceil(card.h * scale).toInt() + 3
        override fun renderImage(font: Font, x: Int, y: Int, graphics: GuiGraphics) = graphics.at(x - 3 * scale, y + 2f, scale, 1f) { card.draw(graphics, 0, 0) }

        companion object {
            /** Gives [card] the card of a thing, or [hint] a line that says there is one. A fluid's state alone is not worth it. */
            fun add(stack: Stack, hint: (Component) -> Unit, card: (Outside) -> Unit) {
                if (CoreStorage.outsideCard == OutsideCard.OFF) return
                val tip = Tip().about(stack)
                when {
                    tip.molecule == null && tip.model == null && tip.story.isEmpty() -> {}
                    CoreStorage.outsideCard == OutsideCard.ALWAYS || Screen.hasAltDown() -> card(Outside(tip))
                    else -> hint(Component.literal(tr("tooltip.outside_card")).withStyle(ChatFormatting.DARK_GRAY))
                }
            }

            /** EMI makes the tooltips of its fluids itself; its items come by [onTooltip]. */
            fun onEmiFluid(lines: MutableList<ClientTooltipComponent>, fluid: ResourceLocation) =
                add(Stack(StackType.FLUID, fluid, null, 1.0, 1.0), { lines.add(ClientTooltipComponent.create(it.visualOrderText)) }, { lines.add(it) })

            /** A bucket or cell shows what is in it. The fluids of an ME terminal and of GregTech's tanks come without an item, so those are what the mouse is on. */
            fun onTooltip(event: RenderTooltipEvent.GatherComponents) {
                val screen = Minecraft.getInstance().screen
                val item = if (event.itemStack.isEmpty) (screen as? AbstractContainerScreen<*>)?.slotUnderMouse?.item ?: ItemStack.EMPTY else event.itemStack
                val fluid = (if (ModCompat.isAe2Loaded()) CompatAe2.fluidIn(item) else null)
                    ?: FluidUtil.getFluidContained(item).map { keyOf(it.fluid) }.orElse(null)
                    ?: if (item.isEmpty) CompatGregtechGui.Formulas.tankAt(screen, mouseX(), mouseY()) else null
                if (item.isEmpty && fluid == null) return
                add(Stack(if (fluid == null) StackType.ITEM else StackType.FLUID, fluid ?: keyOf(item.item), null, 1.0, 1.0),
                    { event.tooltipElements.add(Either.left(it)) }, { event.tooltipElements.add(Either.right(it)) })
            }
            fun mouseX() = Minecraft.getInstance().let { it.mouseHandler.xpos() * it.window.guiScaledWidth / it.window.screenWidth }
            fun mouseY() = Minecraft.getInstance().let { it.mouseHandler.ypos() * it.window.guiScaledHeight / it.window.screenHeight }
        }
    }

    object Board {
        /** How wide the text at the bottom of a slot's tooltip may get, where nothing above it is wider. */
        const val STORY_W = 230
        /** About the most a slot's tooltip takes up: a card finds the place for its tooltips with this, not with the size of the one shown. */
        const val MOST_W = 280
        const val MOST_H = 186

        /** Draws a tooltip beside the mouse, kept inside the (possibly scaled) board area. */
        fun renderComponentTooltip(graphics: GuiGraphics, lines: List<Component>, mouseX: Int, mouseY: Int, screenWidth: Int, screenHeight: Int) =
            draw(graphics, lines) { w, h -> byMouse(mouseX, mouseY, w, h, screenWidth, screenHeight) }

        fun byMouse(mouseX: Int, mouseY: Int, w: Int, h: Int, screenWidth: Int, screenHeight: Int) =
            (if (mouseX + 10 + w > screenWidth) Math.max(4, mouseX - 10 - w) else mouseX + 10) to clamp(mouseY - 14, 4, screenHeight - h)

        /** How wide a part of a line is; a formula looks as on the tiles. */
        fun partW(graphics: GuiGraphics, part: Component) = if (part.style.font == Formula.NAME) ClientFormulas.tipW(graphics, part) else font.width(part)

        /** A line of text; returns how wide it is. */
        fun drawLine(graphics: GuiGraphics, line: Component, x: Int, y: Int, color: Int): Int {
            var left = x
            for (part in line.toFlatList()) {
                if (part.style.font == Formula.NAME) { ClientFormulas.drawTip(graphics, part, left, y) }
                else { graphics.drawString(font, part, left, y, color, false) }
                left += partW(graphics, part)
            }
            return left - x
        }

        /** Draws a tooltip where [place] puts a box of its width and height. */
        fun draw(graphics: GuiGraphics, lines: List<Component>, place: (Int, Int) -> Pair<Int, Int>) {
            if (lines.isEmpty()) return
            // Text with line breaks becomes several lines.
            val shown = ArrayList<Component>(lines.size)
            for (line in lines) {
                val text = line.string
                if (text.contains("\n")) {
                    for (part in text.split("\n").dropLastWhile { it.isEmpty() }) shown.add(Component.literal(part).withStyle(line.style))
                }
                else { shown.add(line) }
            }
            var textW = 0
            for (line in shown) { textW = Math.max(textW, line.toFlatList().sumOf { partW(graphics, it) }) }
            val card = (lines as? Tip)?.let { Card(graphics, it, textW) }
            val w = card?.w ?: (textW + 10)
            val textH = shown.size * 10 + (if (shown.size > 1) 9 else 7)
            val h = textH + (card?.h ?: 0)
            val (x, y) = place(w, h)
            graphics.flush()
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX)
            RenderSystem.disableDepthTest()
            graphics.layer(1400.0f) {
                graphics.fill(x, y, x + w, y + h, Theme.PANEL)
                graphics.renderOutline(x, y, w, h, Theme.LINE)
                for (i in shown.indices) { drawLine(graphics, shown[i], x + 5, y + 4 + i * 10 + (if (i > 0) 2 else 0), if (i == 0) Theme.TEXT else Theme.MUTED) }
                card?.draw(graphics, x, y + textH)
            }
            graphics.flush()
            RenderSystem.enableDepthTest()
        }

        fun renderComponentTooltip(graphics: GuiGraphics, lines: List<Component>, mouseX: Int, mouseY: Int) {
            val scaled = ClientGuiScreen.currentTransform?.takeIf { it.isScaled }
            renderComponentTooltip(graphics, lines, mouseX, mouseY, scaled?.virtualWidth ?: graphics.guiWidth(), scaled?.virtualHeight ?: graphics.guiHeight())
        }

        fun renderTooltip(graphics: GuiGraphics, component: Component, mouseX: Int, mouseY: Int, screenWidth: Int, screenHeight: Int) {
            renderComponentTooltip(graphics, listOf(component), mouseX, mouseY, screenWidth, screenHeight)
        }
        fun renderTooltip(graphics: GuiGraphics, component: Component, mouseX: Int, mouseY: Int) {
            renderComponentTooltip(graphics, listOf(component), mouseX, mouseY)
        }
        fun formatWeight(weight: Double) = when {
            !weight.isFinite() || weight < 0.0 -> "1"
            weight == Math.floor(weight) -> weight.toLong().toString()
            else -> fmt("%.2f", weight).replace(ClientGuiFormat.TRAILING_ZEROS, "")
        }
    }

    /** The mouse over the board, in GUI pixels and (cx, cy) in board units, with the board's tooltip for whatever is under it. */
    class Hover(graphics: GuiGraphics, screen: ClientGuiScreen, mouseX: Int, mouseY: Int) : BoardFrame(graphics, screen, mouseX, mouseY) {
        fun show(text: String): Boolean {
            Board.renderTooltip(graphics, Component.literal(text), mouseX, mouseY, screen.width, screen.height)
            return true
        }

        fun showBy(widget: ClientGuiCard, text: String) = showBy(widget, listOf(Component.literal(text)))

        /**
         * Beside the card, so the card itself stays readable. All tooltips of a card stand in one place, wherever the mouse is on it and however big they are:
         * under it where the biggest one fits, else over it, right of it or left of it, else on the side with more room, over a part of the card.
         */
        fun showBy(widget: ClientGuiCard, lines: List<Component>): Boolean {
            val card = onScreen(widget)
            val left = screen.canvasLeft + 4
            val right = screen.width - screen.summaryRightOffset - 4
            val top = screen.headerBottomY + 2
            val bottom = screen.height - 4
            val under = card.y + card.height + 5
            val over = card.y - 5
            val after = card.x + card.width + 5
            val before = card.x - 5
            Board.draw(graphics, lines) { w, h ->
                val x = if (card.x + Board.MOST_W <= right) card.x else card.x + card.width - w
                val spot = when {
                    under + Board.MOST_H <= bottom -> x to under
                    over - Board.MOST_H >= top -> x to over - h
                    after + Board.MOST_W <= right -> after to card.y
                    before - Board.MOST_W >= left -> before - w to card.y
                    bottom - under >= over - top -> x to under
                    else -> x to over - h
                }
                clamp(spot.first, left, right - w) to clamp(spot.second, top, bottom - h)
            }
            return true
        }

        /** A wire's: by the mouse, or over or under the cards at its ends that it would cover there. */
        fun showByWire(ends: List<ClientGuiCard>, lines: List<Component>) = Board.draw(graphics, lines) { w, h ->
            val spot = Board.byMouse(mouseX, mouseY, w, h, screen.width, screen.height)
            val covered = ends.map { onScreen(it) }
                .filter { it.x < spot.first + w && it.x + it.width > spot.first && it.y < spot.second + h && it.y + it.height > spot.second }
            if (covered.isEmpty()) spot else overOrUnder(covered.reduce(Box::around), mouseX - w / 2, w, h)
        }

        /** A card in GUI pixels, with its shared tag. */
        fun onScreen(widget: ClientGuiCard): Box {
            val card = widget.layoutBounds.cardBounds
            val x = screen.toScreenX(card.x.toDouble()).toInt()
            val y = screen.toScreenY(card.y.toDouble()).toInt()
            val bottom = ClientRenderCard.sharedTagBounds(widget)?.let { it.y + it.height } ?: (card.y + card.height)
            return Box(x, y, (card.width * zoom).toInt(), screen.toScreenY(bottom.toDouble()).toInt() - y)
        }

        /** Where a tooltip goes to leave [box] free: whichever side is nearer the mouse and has room, or by the mouse when neither has. */
        fun overOrUnder(box: Box, x: Int, w: Int, h: Int): Pair<Int, Int> {
            val over = box.y - 5
            val under = box.y + box.height + 5
            val fitsOver = over - h >= screen.headerBottomY + 2
            val fitsUnder = under + h <= screen.height - 4
            if (!fitsOver && !fitsUnder) return Board.byMouse(mouseX, mouseY, w, h, screen.width, screen.height)
            return clamp(x, screen.canvasLeft + 4, screen.width - screen.summaryRightOffset - w - 4) to
                (if (fitsOver && (!fitsUnder || mouseY - over < under - mouseY)) over - h else under)
        }

        /** The board's tooltip for whatever is under the mouse: a card part, the drag hint, or a wire. */
        fun renderTooltips() {
            val graph = screen.graph
            val nodeWidgets = screen.nodeWidgets
            ClientRenderCard.hoveredSharedGroup = ""
            for (i in nodeWidgets.indices.reversed()) { if (renderSharedTagTooltip(nodeWidgets[i], graph)) return }
            for (i in nodeWidgets.indices.reversed()) {
                val widget = nodeWidgets[i]
                if (widget.isPointInside(cx, cy) && renderWidgetHoverAction(widget, graph)) { return }
            }
            if (!renderCanvasHandlerTooltips()) { renderWireTooltip() }
        }

        /** The tag under a shared card: every recipe's share of the machine, how busy it is and how many to build. */
        fun renderSharedTagTooltip(widget: ClientGuiCard, graph: CoreModelGraph): Boolean {
            val b = ClientRenderCard.sharedTagBounds(widget)
            if (b == null || !b.contains(cx, cy)) return false
            ClientRenderCard.hoveredSharedGroup = widget.node.properties.get(CoreModelProps.SHARED_GROUP)
            val group = graph.sharedGroup(widget.node)
            val busy = graph.sharedBusy(group)
            val tip = Tip().line(tr("shared.title", widget.node.machineDisplayName))
            for (n in group) { tip.value(n.name?.takeIf { it.isNotBlank() } ?: n.machineDisplayName, "×" + ClientGuiFormat.formatExactNumber(n.machineCount)) }
            tip.line(tr("shared.busy", CoreModelGraph.machinesToBuild(busy), fmt("%.0f%%", CoreModelGraph.sharedLoad(busy) * 100.0)))
            tip.hint(tr("shared.hint"))
            return showBy(widget, tip)
        }

        fun renderWidgetHoverAction(widget: ClientGuiCard, graph: CoreModelGraph): Boolean {
            val b = widget.layoutBounds
            val node = widget.node
            fun tierTip(key: String, tier: Voltage?, hint: String) =
                if (node.isModule) Tip().line(tr("tooltip.module_tier", node.targetTier!!.name)).hint(tr("tooltip.module_tier_hint"))
                else Tip().line(tr(key, tier!!.name)).hint(tr(hint))
            return b.menuBtnBounds.contains(cx, cy) && showBy(widget, tr("tooltip.card_menu"))
                || b.noteBtnBounds.contains(cx, cy) && showBy(widget, tr("tooltip.module_note"))
                || b.powerTierBounds.contains(cx, cy) && showBy(widget, tierTip("tooltip.power_tier", node.powerTier,
                    if (node.powerTiers().isNotEmpty()) "tooltip.power_tier_hint" else "tooltip.machine_tier_hint"))
                || b.tierBounds.contains(cx, cy) && showBy(widget, tierTip("tooltip.machine_tier", node.targetTier, "tooltip.machine_tier_hint"))
                || renderInsideTooltip(widget)
                || renderDeadLoopTooltip(widget, graph)
                || renderJunctionTooltip(widget, graph)
                || renderPortTooltip(widget, widget.getHoveredInputPortIndex(cx, cy), Side.INPUT)
                || renderPortTooltip(widget, widget.getHoveredOutputPortIndex(cx, cy), Side.OUTPUT)
                || renderMachineIconTooltip(widget)
                || renderCountBoxTooltip(widget)
                || renderCircuitBadgeTooltip(widget)
                || b.isHeaderHovered(cx, cy) && !node.role.isOperational(graph) && showBy(widget, Tip().problems(node.getOperationalWarnings(graph)))
        }

        /** The bar at the foot of a card in a dead loop. */
        fun renderDeadLoopTooltip(widget: ClientGuiCard, graph: CoreModelGraph): Boolean {
            if (!widget.layoutBounds.reasonBarBounds.contains(cx, cy)) return false
            val reason = CoreSolver.reason(graph, widget.node)?.takeIf { it.kind == CoreSolver.Reason.Kind.DEAD_LOOP } ?: return false
            return showBy(widget, Tip().line(reason.text(widget.node)).deadLoop(widget.node, reason))
        }

        /** A row of a module's list of machines: its full name, and what a click does. */
        fun renderInsideTooltip(widget: ClientGuiCard): Boolean {
            val row = widget.layoutBounds.insideBounds.indexOfFirst { it.contains(cx, cy) }
            if (row < 0) return false
            return showBy(widget, Tip().line(CoreSolverModules.inside(widget.node)[row].name).hint(tr(
                if (widget.layoutBounds.insideCount(row).contains(cx, cy)) "tooltip.inside_count_hint" else "tooltip.inside_hint")))
        }

        /** The machine in the middle of the card, or its name in the head row: its name, power, time and notes. */
        fun renderMachineIconTooltip(widget: ClientGuiCard): Boolean {
            if (!widget.layoutBounds.machineIconBounds.contains(cx, cy) && !widget.layoutBounds.nameBtnBounds.contains(cx, cy)) { return false }
            val n = widget.node
            val graph = screen.graph
            val adapter = n.adapter
            val tip = Tip().line(n.machineDisplayName)
            CoreSolverOres.cardName(graph, n)?.takeIf { it != n.machineDisplayName }?.let { tip.line(it) }
            if (n.isMultiblock) { n.machineIcon?.let { Viewer.activeAdapter.buildTier(it) }?.let { tip.line(tr("tooltip.build_tier", it.name)) } }
            if (!n.role.isOperational(graph)) { tip.problems(n.getOperationalWarnings(graph)) }
            tip.addAll(adapter.buildEnergyTooltip(n))
            for (badge in CoreModelProps.Badges.getBadgesForNode(n, graph)) { tip.line(badge.text) }
            if (CoreStorage.isShowDebugInfo) {
                tip.debug("Node ID", n.id)
                n.recipeCategoryId?.let { tip.debug("Category", it) }
                tip.debug("Adapter", adapter.javaClass.simpleName + " (Priority " + adapter.priority + ")")
                n.machineIcon?.let { tip.debug("Machine Icon", it) }
            }
            return showBy(widget, tip)
        }

        fun renderCanvasHandlerTooltips(): Boolean {
            val canvasHandler = screen.canvasHandler
            if (canvasHandler.ctx.wires.wireStartNode != null) {
                return show(tr(if (Screen.hasShiftDown()) "tooltip.wire_mode_shift" else "tooltip.wire_mode_normal"))
            }
            if (mouseY >= screen.headerBottomY) {
                val quickAdd = canvasHandler.ctx.quickAdd
                if (quickAdd.hasQuickAddMarker()
                    && renderQuickAddMarkerTooltips(canvasHandler, quickAdd.quickAddMarkerCanvasX, quickAdd.quickAddMarkerCanvasY)) { return true }
            }
            return false
        }

        fun renderWireTooltip() {
            if (mouseY < screen.headerBottomY) return
            val graph = screen.graph
            val edge = screen.wireRenderer.findHoveredWire(cx, cy, 8.0) ?: return
            val fromNode = graph.findNodeById(edge.fromNodeId) ?: return
            val toNode = graph.findNodeById(edge.toNodeId) ?: return
            val tip = Tip().line(fromNode.machineDisplayName + " → " + toNode.machineDisplayName)
            // The junction's ingredient, else the wire's output slot, else its input slot.
            val stack = (if (fromNode.isJunction) fromNode.junctionIngredient else null) ?: fromNode.outputs.getOrNull(edge.outputIndex)
                ?: toNode.inputs.getOrNull(edge.inputIndex)
            val flow = CoreSolver.edgeFlow(graph, edge)
            val demand = if (!toNode.isVoidSink) CoreSolver.demand(graph, toNode, edge.inputIndex) else 0.0
            // Not red when short: other wires may feed the rest of the slot.
            tip.add(Component.literal(stack?.let { it.displayName + "  " } ?: "")
                .append(Tip.colored(if (demand > EPS && flow >= demand * CoreSolver.FULL_SPEED) Theme.POWER else Theme.TEXT, ClientGuiFormat.formatRate(flow, stack)))
                .append(if (flow < demand * CoreSolver.FULL_SPEED) " " + tr("tooltip.wire_of", ClientGuiFormat.formatRate(demand, stack)) else "")
                .append(stack?.let { ClientGuiFormat.otherSlowForm(flow, it) }?.let { " · $it" } ?: ""))
            // Priority only means something where one output feeds several wires.
            if (edge.priority > 0 || graph.connections.count { it.fromNodeId == edge.fromNodeId && it.outputIndex == edge.outputIndex } > 1) {
                tip.line(tr("tooltip.wire_priority", edge.priority))
            }
            if ((fromNode.isJunction && fromNode.junctionSplitMode == SplitMode.WEIGHTED) || Math.abs(edge.weight - 1.0) > EPS) {
                tip.line(tr("tooltip.wire_weight", Board.formatWeight(edge.weight)))
            }
            if (edge.hasFixedLimit()) { tip.value(tr("junction.fixed_limit"), ClientGuiFormat.formatRate(edge.fixedFlowLimit, stack)) }
            CompatPipes.fit(stack, flow)?.let { tip.value(CoreStorage.settings.pipeMod.displayName, it.text) }
            showByWire(listOfNotNull(screen.findWidgetForNode(fromNode), screen.findWidgetForNode(toNode)), tip)
        }

        fun renderCircuitBadgeTooltip(widget: ClientGuiCard): Boolean {
            val circuit = widget.node.circuitNumber
            if (!widget.layoutBounds.circuitIconBounds.contains(cx, cy) || circuit < 0) return false
            return showBy(widget, Tip().line(tr("circuit_required", circuit)).line(tr("circuit_required_desc", circuit)))
        }

        /** The exact count, only when the big "x7.53" on the card is rounded. */
        fun renderCountBoxTooltip(widget: ClientGuiCard): Boolean {
            val count = widget.node.machineCount
            val rated = CoreSolverModules.ratedBy(widget.node)
            if (rated != null) {
                return widget.layoutBounds.countBoxBounds.contains(cx, cy)
                    && showBy(widget, Tip().line(tr("tooltip.card_rate", rated.displayName)).hint(tr("tooltip.card_rate_hint")))
            }
            val exact = ClientGuiFormat.formatExactNumber(count)
            if (!widget.layoutBounds.countBoxBounds.contains(cx, cy) || exact.replace(",", "") == Numbers.formatCount(count)) return false
            return showBy(widget, Tip().value(tr("count"), exact))
        }

        /** Formats a slot's rates: short, or short with the exact rate after it while Shift is held. */
        class Rates(val stack: Stack) {
            val showExact = toggle(Screen.hasShiftDown())

            fun of(rate: Double): String {
                val compact = ClientGuiFormat.formatRate(rate, stack)
                val exact = ClientGuiFormat.formatExactRate(rate, stack)
                return if (compact == exact || showExact == OFF) compact else "$compact ($exact)"
            }
        }

        /** Tooltip for a recipe card slot: its name and rate, then only what the tile does not show: what is missing or left over, chance, and the controls. */
        fun renderPortTooltip(widget: ClientGuiCard, idx: Int, side: Side): Boolean {
            val node = widget.node
            val stack = node.slots(side).getOrNull(idx) ?: return false
            val graph = screen.graph
            val isBatch = ClientGuiFormat.activeTimeUnit.isRecipeBatchMode
            val stats = when {
                side == Side.INPUT -> if (isBatch) graph.getBatchInputPortStats(node, idx) else graph.getInputPortStats(node, idx)
                isBatch -> graph.getBatchOutputPortStats(node, idx)
                else -> graph.getOutputPortStats(node, idx)
            }
            val rates = Rates(stack)
            val rate = stats.requiredOrProducedRate
            val voided = toggle(side == Side.OUTPUT && idx in node.voidedOutputs)
            val tip = Tip()
            val formula = ClientFormulas.of(stack).shown(CoreStorage.formulas)
            tip.add(Component.literal(stack.displayName + "  ").append(formula).append(if (formula.string.isEmpty()) "" else "  ")
                .append(Tip.colored(if (voided == ON) Theme.VOIDED else Theme.of(side),
                rates.of(rate) + (ClientGuiFormat.otherSlowForm(rate, stack)?.let { " · $it" } ?: ""))))
            tip.about(stack)
            if (node.isAuxiliaryPort(side, idx)) {
                val part = node.projected(side).getOrNull(idx)?.sourceAddonId
                tip.line(tr(if (side == Side.INPUT) "port.auxiliary_input" else "port.auxiliary_output") + (if (blank(part)) "" else " ($part)"))
            }
            if (side == Side.INPUT) { appendInputPortStats(tip, stats, rates, graph, node, idx) }
            else { appendOutputPortStats(tip, stats, rates, voided) }
            appendChanceInfo(tip, node, stack, idx, side)
            if (CoreStorage.isShowDebugInfo) {
                tip.debug("Port", (if (side == Side.INPUT) "Input #" else "Output #") + idx)
                stack.id?.let { tip.debug("ID", it) }
            }
            if (side == Side.INPUT && stack.hasAlternatives()) {
                tip.hint(tr("tooltip.tag_alts", (stack.alternatives.indexOf(stack.id) + 1).toString(), stack.alternatives.size.toString()))
            }
            // The exact numbers and the controls show only while Shift is held (it is in the Hotkeys list), so the tooltip stays short.
            if (rates.showExact == OFF) { return showBy(widget, tip) }
            if (ClientGuiWires.Interaction.swapsRecipe(node, side, idx)) { tip.keys("Click", tr(if (side == Side.INPUT) "tooltip.click_input" else "tooltip.click_output")) }
            tip.keys("Drag", tr("tooltip.drag_connect"))
            tip.keys("Shift+Drag", tr("tooltip.shift_auto_ratio"))
            if (side == Side.OUTPUT) { tip.keys("Ctrl+Click", tr("tooltip.port_target_rate")) }
            tip.keys("Right-Click", tr("tooltip.slot_menu"))
            if (side == Side.OUTPUT) { tip.keys("Ctrl/Alt+Right-Click", tr("tooltip.alt_right_click_void")) }
            tip.hint(tr("tooltip.recipes_uses"))
            return showBy(widget, tip)
        }

        /** Chance line, shown only for chanced slots; per-tier boosts show the base and boosted chance. */
        fun appendChanceInfo(tip: Tip, node: CoreModelNode, stack: Stack, idx: Int, side: Side) {
            val effChance = if (side == Side.INPUT) node.getEffectiveInputChance(idx) else node.getEffectiveOutputChance(idx)
            val boosted = Math.abs(stack.tierChanceBoost) > 0.00001
            if (effChance >= 1.0 && stack.chance >= 1.0 && !boosted) { return }
            if (effChance <= 0.0) {
                val reason = if (side == Side.OUTPUT && node.steamMode.isSteam) " (Steam Mode: No Byproducts)"
                    else if (side == Side.OUTPUT && CompatGregtechPower.isMaceratorNode(node)) " (Requires " + (if (node.recipeTier.ordinal > Voltage.HV.ordinal) node.recipeTier else Voltage.HV).name + "+)"
                    else ""
                tip.line(Theme.PROBLEM, "⚠ " + tr("chance", "0") + reason)
                return
            }
            var line = tr("chance", fmt("%.1f", (if (boosted) stack.chance else effChance) * 100.0))
            if (boosted) {
                line += fmt(" (%+.1f%%/Tier", stack.tierChanceBoost * 100.0)
                if (node.tierDelta > 0 && Math.abs(effChance - stack.chance) > EPS) { line += " → " + percent(effChance * 100.0) }
                line += ")"
            }
            tip.line(line)
        }

        /** Nothing when the slot gets what it needs, or is not wired: the tile's colour says that. */
        fun appendInputPortStats(tip: Tip, stats: CoreSolver.PortFlowStats, rates: Rates, graph: CoreModelGraph, node: CoreModelNode, inIdx: Int) {
            if (stats.wiring == Wiring.UNWIRED || stats.isBalanced) return
            val got = rates.of(stats.connectedRate)
            if (stats.recirculating == ON) { return appendLoopStats(tip, stats, rates, node) }
            if (!stats.isInputDeficit) {
                val needs = if (stats.upstreamThrottled == ON) stats.effectiveRate else stats.requiredOrProducedRate
                if (stats.upstreamThrottled == ON) { tip.line(tr("tooltip.upstream_throttled", rates.of(needs))) }
                if (stats.connectedRate > needs + stats.slack) { tip.line(tr("tooltip.slot_extra", got, rates.of(stats.connectedRate - needs))) }
                return
            }
            if (stats.unfedDampedLoop == ON) { tip.line(Theme.PROBLEM, "⚠ " + tr("tooltip.loop_dry")).line(Theme.TEXT, tr("tooltip.loop_dry_fix")) }
            val bufferNode = CoreSolver.findConnectedBufferNode(graph, node, inIdx)
            if (bufferNode == null) {
                tip.line(Theme.PROBLEM, tr("tooltip.slot_short", got, rates.of(stats.requiredOrProducedRate - stats.connectedRate), "${Math.round(stats.percent)}%"))
                return
            }
            // A buffer junction feeds in bursts, so the machine runs part of the time.
            tip.line(Theme.CAUTION, tr("tooltip.intermittent_duty_cycle", got, "${Math.round(stats.percent)}%"))
            tip.line(tr("tooltip.buffer_charge_info", fmt("%.2fs", bufferNode.getJunctionChargeDuration(graph)),
                formatCompactNumber(bufferNode.junctionBufferSize)))
        }

        /** A loop that feeds itself: what comes from outside, what goes round, and the count that matches it. */
        fun appendLoopStats(tip: Tip, stats: CoreSolver.PortFlowStats, rates: Rates, node: CoreModelNode) {
            tip.line(Theme.TEXT, tr("tooltip.loop_fed", rates.of(stats.externalSupplyRate), rates.of(stats.loopSupplyRate)))
            tip.line(tr("tooltip.loop_speed", percent(node.efficiency * 100.0)))
            val targetCount =
                if (stats.requiredOrProducedRate > EPS) Math.round(node.machineCount * (stats.connectedRate / stats.requiredOrProducedRate) * 1000.0) / 1000.0
                else 1.0
            tip.hint(tr("tooltip.scale_to_steady_state", formatCompactNumber(targetCount)))
        }

        /** Nothing when all of it is used, or it is not wired: the tile's colour says that. */
        fun appendOutputPortStats(tip: Tip, stats: CoreSolver.PortFlowStats, rates: Rates, voided: Toggle) {
            if (stats.wiring == Wiring.UNWIRED || stats.isBalanced) return
            val used = rates.of(stats.connectedRate)
            val rest = rates.of(Math.abs(stats.requiredOrProducedRate - stats.connectedRate))
            when {
                !stats.isOutputSurplus -> tip.line(Theme.PROBLEM, tr("tooltip.slot_overdrawn", used, rest))
                voided == ON -> tip.line(tr("tooltip.slot_voided", used, rest))
                else -> tip.line(tr("tooltip.slot_spare", used, rest))
            }
        }

        /** The quick-add marker's buttons, and the extra flyout buttons when it came from a dragged wire. */
        fun renderQuickAddMarkerTooltips(canvasHandler: ClientGuiInput, qx: Double, qy: Double): Boolean {
            val markerHandler = canvasHandler.ctx.quickAdd
            val inJunctionCol = cx >= qx - 21 && cx <= qx - 1
            if (inJunctionCol && markerHandler.wire != null) {
                val inSub1 = cy >= qy - 34 && cy <= qy - 14
                val inSub2 = cy >= qy - 58 && cy <= qy - 38
                if (inSub1 || inSub2) {
                    renderFlyoutTooltip(markerHandler, toggle(inSub1), toggle(inSub2))
                    return true
                }
            }
            if (cy < qy - 10 || cy > qy + 10) return false
            val key = when {
                cx >= qx - 44 && cx <= qx - 24 -> "gui.gregsheet.tooltip.quick_search"
                inJunctionCol -> "gui.gregsheet.tooltip.quick_junction"
                else -> null
            }
            return key != null && show(text(key))
        }

        /** Short or spare: supply/drain below, infinite/void above. Otherwise only infinite/void. */
        fun renderFlyoutTooltip(markerHandler: ClientGuiCanvas.QuickAdd, inSub1: Toggle, inSub2: Toggle) {
            val port = markerHandler.wire?.port ?: return
            val side = port.side
            val stack = port.stack
            val stackName = stack?.displayName ?: "Ingredient"
            val missing = screen.graph.missingRate(port)
            val twoButtons = missing > EPS
            if (twoButtons && inSub1 == ON) {
                show(tr(if (side == Side.INPUT) "tooltip.quick_supply" else "tooltip.quick_drain", stackName, ClientGuiFormat.formatRate(missing, stack)))
            }
            else if (if (twoButtons) inSub2 == ON else inSub1 == ON) {
                show(tr(if (side == Side.INPUT) "tooltip.quick_infinite" else "tooltip.quick_void_sink", stackName))
            }
        }

        /** Junction tooltip: flows in and out, buffer, target amount and time, and cross-page links. */
        fun renderJunctionTooltip(widget: ClientGuiCard, graph: CoreModelGraph): Boolean {
            val rNode = widget.node
            if (!rNode.isJunction) { return false }
            val rStack = rNode.inputs.firstOrNull()
                ?: return showBy(widget, if (rNode.naming == Naming.CUSTOM) rNode.name ?: "" else tr("tooltip.reroute_junction"))
            val hasIncoming = graph.connections.any { it.toNodeId == rNode.id && it.inputIndex == 0 }
            val upstreamSupply = CoreSolverWorkspace.calculateJunctionProduction(rNode, graph)
            var downstreamDemand = CoreSolver.portDemand(graph, rNode, 0, RateBasis.NOMINAL)
            var downstreamEffDemand = CoreSolver.portDemand(graph, rNode, 0, RateBasis.EFFECTIVE)
            if (rNode.isFixedDrain) {
                downstreamDemand += rNode.externalDrainRate
                downstreamEffDemand += rNode.externalDrainRate
            }
            if (rNode.allocatedExportRate > 0.0) {
                downstreamDemand += rNode.allocatedExportRate
                downstreamEffDemand += rNode.allocatedExportRate
            }
            val hasSupply = hasIncoming || rNode.isExternalSupply || rNode.isInfiniteSupply
            val isInputSource = toggle(!hasSupply && !rNode.isVoidSink && !rNode.isFixedDrain && downstreamDemand > EPS)
            val tip = Tip().line(if (rNode.naming == Naming.CUSTOM) rNode.name ?: "" else rStack.displayName)
            if (rNode.naming == Naming.CUSTOM) { tip.line(rStack.displayName) }
            tip.about(rStack)
            if (rNode.hasTargetBatch()) { tip.line(tr(if (isInputSource == ON) "dt.tooltip.title" else "eta.tooltip.title")) }
            else if (rNode.naming == Naming.AUTO) { tip.line(tr("tooltip.reroute_junction")) }
            if (rNode.isJunctionBuffer) {
                val chargeSec = rNode.getJunctionChargeDuration(graph)
                tip.value(tr("junction.mode_buffer"), ClientGuiFormat.formatBatchAmount(rNode.junctionBufferSize, rStack.type))
                if (chargeSec > 0.0) { tip.line(tr("junction.charge_duration", fmt("%.2fs", chargeSec))) }
            }
            appendJunctionFlowRates(tip, rNode, rStack, graph, upstreamSupply, downstreamDemand, downstreamEffDemand, toggle(hasSupply), isInputSource)
            if (rNode.hasTargetBatch()) { appendJunctionTargetBatch(tip, rNode, rStack, graph, upstreamSupply, downstreamDemand, isInputSource) }
            if (rNode.isLinkedJunction) { appendLinkedSourceDetails(tip, rNode, graph) }
            if (rNode.exportTargets.isNotEmpty()) {
                tip.line(Theme.TEXT, tr("junction.export_targets_header"))
                for (target in rNode.exportTargets) {
                    tip.line("→ " + (CoreStorage.PageRegistry.resolvePage(target.targetPageId)?.name ?: target.targetPageId) + " [P" + target.priority + "]" + (if (target.fixedLimit > 0) fmt(" (Cap: %.1f)",
                        target.fixedLimit) else ""))
                }
            }
            if (rNode.hasTargetBatch()) { tip.hint(tr("eta.tooltip.click_edit")).hint(tr("eta.tooltip.shift_reset")) }
            else { tip.hint(tr("eta.tooltip.click_set")) }
            return showBy(widget, tip)
        }

        fun appendJunctionFlowRates(tip: Tip, rNode: CoreModelNode, rStack: Stack, graph: CoreModelGraph, upstreamSupply: Double,
            downstreamDemand: Double, downstreamEffDemand: Double, hasSupply: Toggle, isInputSource: Toggle) {
            val supply = tr("tooltip.supply")
            val demand = tr("tooltip.demand")
            val surplus = " (" + tr("tooltip.surplus") + ")"
            val net = tr("eta.tooltip.rate")
            if (rNode.isFixedDrain) { tip.value(tr("junction.supply_mode.fixed_drain"), "-" + ClientGuiFormat.formatRate(rNode.externalDrainRate, rStack)) }
            if (rNode.allocatedExportRate > 0.0) {
                tip.value(tr("junction.tooltip.cross_page_export"), "-" + ClientGuiFormat.formatRate(rNode.allocatedExportRate, rStack))
            }
            val supStr = if (upstreamSupply.isInfinite()) "∞" else "+" + ClientGuiFormat.formatRate(upstreamSupply, rStack)
            if (hasSupply == ON) { tip.value(supply, supStr) }
            if (downstreamDemand > EPS && !rNode.isFixedDrain) { tip.value(demand, "-" + ClientGuiFormat.formatRate(downstreamDemand, rStack)) }
            if (downstreamEffDemand < downstreamDemand - 0.001 && !rNode.isFixedDrain) {
                tip.line(tr("tooltip.upstream_throttled", ClientGuiFormat.formatRate(downstreamEffDemand, rStack)))
            }
            if (hasSupply == ON && downstreamDemand > EPS) {
                val netSurplus = upstreamSupply - downstreamEffDemand
                if (upstreamSupply.isInfinite()) { tip.value(net, Theme.TEXT, "+∞", surplus) }
                else if (Math.abs(netSurplus) < EPS) { tip.value(net, Theme.POWER, "$supply = $demand", "") }
                else if (netSurplus > 0) { tip.value(net, Theme.TEXT, "+" + ClientGuiFormat.formatRate(netSurplus, rStack), surplus) }
                else { tip.value(net, Theme.PROBLEM, "-" + ClientGuiFormat.formatRate(-netSurplus, rStack), " (" + tr("tooltip.deficit") + ")") }
            } else if (isInputSource == ON) {
                val actualDrainRate = CoreSolverSummary.Eta.calculateNetOutflowRate(graph, rNode)
                tip.value(tr("dt.tooltip.rate"), Theme.TEXT,
                    "-" + ClientGuiFormat.formatRate(if (actualDrainRate > EPS) actualDrainRate else downstreamDemand, rStack),
                    " (" + tr("tooltip.unconnected_raw") + ")")
            }
            else { tip.value(net, if (hasSupply == ON) supStr else "0/s") }
        }

        fun appendJunctionTargetBatch(tip: Tip, rNode: CoreModelNode, rStack: Stack, graph: CoreModelGraph, upstreamSupply: Double,
            downstreamDemand: Double, isInputSource: Toggle) {
            val targetAmount = rNode.targetBatchAmount
            tip.value(tr(if (isInputSource == ON) "dt.tooltip.target" else "eta.tooltip.target"), ClientGuiFormat.formatBatchAmount(targetAmount, rStack.type))
            if (isInputSource == ON) {
                // How long the stored amount lasts.
                tip.value(tr("dt.tooltip.duration"),
                    ClientGuiFormat.formatETA(CoreSolverSummary.Eta.calculateDepletionTime(graph, rNode, targetAmount, CoreSolverSummary.Eta.calculateNetOutflowRate(graph, rNode))))
            } else {
                // How long until the target amount is collected.
                val netSurplus = upstreamSupply - downstreamDemand
                val effectiveRate = if (upstreamSupply > EPS) (if (netSurplus > EPS) netSurplus else upstreamSupply) else 0.0
                tip.value(tr("eta.tooltip.duration"), ClientGuiFormat.formatETA(CoreSolverSummary.Eta.calculateETA(graph, rNode, targetAmount, effectiveRate)))
                val totalEU = CoreSolverSummary.Eta.calculateTotalEnergyForBatch(graph, rNode, targetAmount)
                if (totalEU > 0) { tip.value(tr("eta.tooltip.total_energy"), formatCompactNumber(totalEU) + " EU") }
            }
        }

        fun appendLinkedSourceDetails(tip: Tip, rNode: CoreModelNode, graph: CoreModelGraph) {
            val srcPageId = rNode.linkedSourcePageId
            val srcNodeId = rNode.linkedSourceNodeId
            val srcPage = if (!blank(srcPageId)) CoreStorage.PageRegistry.resolvePage(srcPageId) else null
            val srcNode = srcPage?.graph?.findNodeById(srcNodeId)
            if (srcPage == null || srcNode == null) { tip.line(Theme.PROBLEM, "⚠ " + tr("junction.badge_broken_link")) }
            else {
                tip.value(tr("junction.source_page_label"), if (!blank(srcPage.name)) srcPage.name else srcPageId)
                tip.value(tr("junction.source_junction_label"), if (!blank(srcNode.name)) srcNode.name!! else srcNodeId)
                val reqPri = CoreSolverWorkspace.getOutgoingMaxPriority(graph, rNode)
                if (reqPri > 0) { tip.value(tr("junction.priority_label"), "P$reqPri") }
                val metrics = CoreSolverWorkspace.calculateSourceJunctionMetrics(srcPage, srcNode)
                val rStack = srcNode.junctionIngredient ?: rNode.junctionIngredient
                val surplus = metrics.availableSurplus
                tip.line(tr("junction.source_total_production", if (metrics.totalProduction.isInfinite()) "∞"
                    else "+" + ClientGuiFormat.formatRate(metrics.totalProduction, rStack)))
                tip.line(tr("junction.source_total_usage", "-" + ClientGuiFormat.formatRate(metrics.totalUsage, rStack)))
                tip.line(tr("junction.source_available_surplus", if (surplus.isInfinite()) "+∞"
                    else if (surplus > EPS) "+" + ClientGuiFormat.formatRate(surplus, rStack) else "0/s"))
                tip.hint(tr("junction.click_to_jump"))
            }
            if (CoreSolverWorkspace.lastResult.isCircular(rNode.id)) { tip.line(Theme.PROBLEM, "⚠ " + tr("junction.badge_circular_loop")) }
        }
    }
}

/** Numbers, rates and amounts in the chosen time unit and fluid unit. */
object ClientGuiFormat {
    val BATCH_AMOUNT_PATTERN = Regex("^([0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)\\s*([a-zA-Z]+)?$")
    val TRAILING_ZEROS = Regex("\\.?0+$")

    var activeTimeUnit: RateUnit
        get() = CoreStorage.settings.timeUnit
        set(unit) {
            CoreStorage.settings.timeUnit = unit
            ClientGui.Prefs.onTimeUnitChanged(unit)
        }

    var activeFluidUnitMode: FluidUnit
        get() = CoreStorage.settings.fluidUnitMode
        set(mode) {
            CoreStorage.settings.fluidUnitMode = mode
            ClientGui.Prefs.onFluidUnitModeChanged(mode)
        }

    fun formatRate(rate: Double, stack: Stack?): String {
        if (stack != null && stack.isStressUnit) { return formatCompactNumber(rate) + " SU" }
        if (activeTimeUnit.isRecipeBatchMode) { return formatRecipeBatchAmount(rate, stack) }
        return formatRate(rate, stack?.type ?: StackType.ITEM)
    }

    fun formatRate(rate: Double, type: StackType) =
        (if (CoreStorage.settings.slowRatesAsTime == ON) formatSlowRate(rate, type, "/") else null) ?: formatPlainRate(rate, type)

    /** How long one item, mB or bucket takes: "1/15s", "1 mB/2min". Null when the time unit in use gives at least one, or nothing moves. */
    fun formatSlowRate(rate: Double, type: StackType, between: String): String? {
        val unit = when { type == StackType.ITEM -> ""; activeFluidUnitMode == FluidUnit.ALWAYS_B -> " B"; else -> " mB" }
        val perSecond = Math.abs(rate) / (if (unit == " B") 1000.0 else 1.0)
        if (activeTimeUnit.isRecipeBatchMode || perSecond < 1e-9 || perSecond * activeTimeUnit.factor > 0.995) return null
        val seconds = 1.0 / perSecond
        val (time, name) = when {
            seconds < 1.0 -> seconds * TICKS_PER_SECOND to "t"
            seconds < 120.0 -> seconds to "s"
            seconds < 7200.0 -> seconds / 60.0 to "min"
            seconds < 172_800.0 -> seconds / 3600.0 to "h"
            else -> seconds / 86_400.0 to "d"
        }
        return (if (rate < 0) "-1" else "1") + unit + between + formatWithTrimmedZeros(time, if (time < 10.0) 2 else 1, name, "")
    }

    /**
     * For a tooltip: a slow rate written the other way than the board shows it, "1 every 15s" or "0.067/s"; null when it is not slow. How long one mB takes,
     * or an item that comes more than once a second, says nothing.
     */
    fun otherSlowForm(rate: Double, stack: Stack): String? {
        if (stack.isStressUnit) return null
        val slow = formatSlowRate(rate, stack.type, " " + tr("tooltip.every") + " ") ?: return null
        return when {
            CoreStorage.settings.slowRatesAsTime == ON -> formatPlainRate(rate, stack.type)
            stack.isFluid || Math.abs(rate) > 1.0 -> null
            else -> slow
        }
    }

    /** "0.067/s", however slow. */
    fun formatPlainRate(rate: Double, type: StackType): String {
        val timeUnit = activeTimeUnit
        if (timeUnit.isRecipeBatchMode) { return formatRecipeBatchAmount(rate, type) }
        val scaled = rate * timeUnit.factor
        val suffix = timeUnit.suffix
        val fluidMode = activeFluidUnitMode
        if (scaled == 0.0) { return zeroAmount(type) + suffix }
        if (type == StackType.ITEM) { return formatScaled(scaled, "", suffix, ON) }
        if (fluidMode == FluidUnit.ALWAYS_MB) { return formatScaled(scaled, " mB", suffix, ON) }
        if (fluidMode == FluidUnit.ALWAYS_B) { return formatScaled(scaled / 1000.0, " B", suffix, ON) }
        val abs = Math.abs(scaled)
        return when {
            abs >= 1000.0 -> formatCompactNumber(scaled / 1000.0) + " B" + suffix
            abs >= 10.0 -> fmt("%.0f mB%s", scaled, suffix)
            abs >= 1.0 -> formatWithTrimmedZeros(scaled, 1, " mB", suffix)
            else -> formatScaled(scaled, " mB", suffix, ON)
        }
    }

    /** Compact above 10k, otherwise fewer decimals the bigger the value. A rate is also compact below 1, two digits: 0.8, not 0.801; an amount keeps its 0.125. */
    fun formatScaled(value: Double, unit: String, suffix: String, isRate: Toggle): String {
        val abs = Math.abs(value)
        if (abs >= 10_000.0 || (isRate == ON && abs < 1.0)) { return formatCompactNumber(value) + unit + suffix }
        return formatWithTrimmedZeros(value, selectBatchDecimals(abs), unit, suffix)
    }

    fun formatWithTrimmedZeros(value: Double, decimals: Int, unit: String, suffix: String) =
        fmt("%.${decimals}f", value).replace(TRAILING_ZEROS, "") + unit + suffix
    fun selectBatchDecimals(abs: Double) = when {
        abs >= 100.0 -> 1
        abs >= 1.0 -> 2
        abs >= 0.01 -> 3
        else -> 4
    }
    fun isWhole(value: Double) = Math.abs(value - Math.round(value)) < 0.0001

    /** "+made -used" in the chosen units, both in the same one. */
    fun formatFlow(made: Double, used: Double, stack: Stack): String {
        if (stack.isStressUnit || activeTimeUnit.isRecipeBatchMode) {
            return "+" + formatRecipeBatchAmount(made, stack) + " -" + formatRecipeBatchAmount(used, stack)
        }
        val timeUnit = activeTimeUnit
        val sa = made * timeUnit.factor
        val sb = used * timeUnit.factor
        if (!stack.isFluid) { return "+${formatCompactNumber(sa)} -${formatCompactNumber(sb)}${timeUnit.suffix}" }
        val fluidMode = activeFluidUnitMode
        if (fluidMode == FluidUnit.ALWAYS_B || (fluidMode != FluidUnit.ALWAYS_MB && (Math.abs(sa) >= 1000.0 || Math.abs(sb) >= 1000.0))) {
            return "+${formatCompactNumber(sa / 1000.0)} -${formatCompactNumber(sb / 1000.0)} B${timeUnit.suffix}"
        }
        return "+${formatCompactNumber(sa)} -${formatCompactNumber(sb)} mB${timeUnit.suffix}"
    }

    fun formatRecipeBatchAmount(rawAmount: Double, stack: Stack?): String {
        if (stack != null && stack.isStressUnit) { return formatCompactNumber(rawAmount) + " SU" }
        return formatRecipeBatchAmount(rawAmount, stack?.type ?: StackType.ITEM)
    }

    fun zeroAmount(type: StackType) = if (type == StackType.FLUID) (if (activeFluidUnitMode == FluidUnit.ALWAYS_B) "0 B" else "0 mB") else "0"

    fun formatRecipeBatchAmount(rawAmount: Double, type: StackType): String {
        if (rawAmount == 0.0) { return zeroAmount(type) }
        val abs = Math.abs(rawAmount)
        if (type == StackType.ITEM) {
            if (abs >= 10_000.0) { return formatCompactNumber(rawAmount) }
            return if (isWhole(rawAmount)) fmt("%.0f", rawAmount) else formatWithTrimmedZeros(rawAmount, selectBatchDecimals(abs), "", "")
        }
        val fluidMode = activeFluidUnitMode
        if (fluidMode == FluidUnit.ALWAYS_MB) { return formatScaled(rawAmount, " mB", "", OFF) }
        if (fluidMode == FluidUnit.ALWAYS_B) { return formatScaled(rawAmount / 1000.0, " B", "", OFF) }
        if (abs >= 1000.0) {
            return if (isWhole(rawAmount / 1000.0)) fmt("%.0f B", rawAmount / 1000.0) else formatWithTrimmedZeros(rawAmount / 1000.0, 2, " B", "")
        }
        return if (isWhole(rawAmount)) fmt("%.0f mB", rawAmount) else formatWithTrimmedZeros(rawAmount, selectBatchDecimals(abs), " mB", "")
    }

    fun formatExactRate(rate: Double, stack: Stack): String {
        if (stack.isStressUnit) { return formatExactStress(rate) }
        return formatExactRate(rate, stack.type)
    }

    fun formatExactStress(rate: Double) = if (isWhole(rate)) fmt("%,.0f SU", rate) else fmt("%,.2f SU", rate).replace(Regex("\\.?0+ SU"), " SU")

    /** Exact rate with thousand separators, e.g. "1,080,000.00 B/s" or "3,200,000/s". */
    fun formatExactRate(rate: Double, type: StackType): String {
        val timeUnit = activeTimeUnit
        if (timeUnit.isRecipeBatchMode) { return formatExactBatchAmount(rate, type) }
        val scaled = rate * timeUnit.factor
        val suffix = timeUnit.suffix
        val fluidMode = activeFluidUnitMode
        if (type == StackType.ITEM) { return fmt("%,.4f%s", scaled, suffix).replace(Regex("\\.?0+$suffix"), suffix) }
        val abs = Math.abs(scaled)
        if (fluidMode == FluidUnit.ALWAYS_B || (fluidMode != FluidUnit.ALWAYS_MB && abs >= 1000.0)) {
            return fmt("%,.4f B%s", scaled / 1000.0, suffix).replace(Regex("\\.?0+ B$suffix"), " B$suffix")
        }
        if (fluidMode != FluidUnit.ALWAYS_MB && abs < 1.0) { return fmt("%,.4f mB%s", scaled, suffix).replace(Regex("\\.?0+ mB$suffix"), " mB$suffix") }
        return fmt("%,.2f mB%s", scaled, suffix)
    }

    fun formatExactBatchAmount(rawAmount: Double, type: StackType): String {
        if (rawAmount == 0.0) { return zeroAmount(type) }
        if (type == StackType.ITEM) { return if (isWhole(rawAmount)) fmt("%,.0f", rawAmount) else formatWithTrimmedZeros(rawAmount, 4, "", "") }
        val fluidMode = activeFluidUnitMode
        if (fluidMode == FluidUnit.ALWAYS_MB) { return fmt(if (isWhole(rawAmount)) "%,.0f mB" else "%,.2f mB", rawAmount) }
        val bVal = rawAmount / 1000.0
        if (fluidMode == FluidUnit.ALWAYS_B) { return if (isWhole(bVal)) fmt("%,.0f B", bVal) else fmt("%,.4f B", bVal).replace(Regex("\\.?0+ B"), " B") }
        if (Math.abs(rawAmount) >= 1000.0) { return if (isWhole(bVal)) fmt("%,.0f B", bVal) else formatWithTrimmedZeros(bVal, 4, " B", "") }
        return if (isWhole(rawAmount)) fmt("%,.0f mB", rawAmount) else formatWithTrimmedZeros(rawAmount, 4, " mB", "")
    }

    /** Exact number with thousand separators, e.g. "18,186,905,076,480". */
    fun formatExactNumber(v: Double) = if (v == v.toLong().toDouble()) fmt("%,d", v.toLong()) else fmt("%,.4f", v).replace(TRAILING_ZEROS, "")

    /** Duration like "< 1s", "24.5s", "24m 52s", "1h 30m", "2d 14h" or "∞". */
    fun formatETA(seconds: Double) = when {
        seconds.isNaN() || seconds.isInfinite() || seconds <= 0.0 -> "∞"
        seconds < 1.0 -> "< 1s"
        seconds < 60.0 -> fmt("%.1fs", seconds).replace(Regex("\\.0s$"), "s")
        seconds < 3600.0 -> twoPart(seconds, 60.0, 1.0, 60, "m", "s")
        seconds < 86400.0 -> twoPart(seconds, 3600.0, 60.0, 60, "h", "m")
        else -> twoPart(seconds, 86400.0, 3600.0, 24, "d", "h")
    }

    fun twoPart(seconds: Double, big: Double, small: Double, perBig: Long, bigUnit: String, smallUnit: String): String {
        var a = (seconds / big).toLong()
        var b = Math.round((seconds % big) / small)
        if (b >= perBig) {
            a += 1
            b = 0
        }
        return if (b > 0) "$a$bigUnit $b$smallUnit" else "$a$bigUnit"
    }

    /** Batch goal amount for cards, e.g. "100x", "1k x", "10 B", "500 mB". */
    fun formatBatchAmount(amount: Double, type: StackType): String {
        if (amount <= 0.0) { return "0" }
        if (type == StackType.FLUID) { return if (usesBuckets(amount)) formatCompactNumber(amount / 1000.0) + " B" else formatCompactNumber(amount) + " mB" }
        if (amount < 1_000_000.0 && amount == amount.toLong().toDouble()) { return formatExactNumber(amount) + "x" }
        return formatCompactNumber(amount) + "x"
    }

    fun usesBuckets(amount: Double) = activeFluidUnitMode.let { it == FluidUnit.ALWAYS_B || (it != FluidUnit.ALWAYS_MB && amount >= 1000.0) }

    /**
     * Parses a typed batch amount with an optional unit ("100.1B", "500mB", "10k", "2st", "64x").
     * Returns mB for fluids and a count for items. "MB" means megabuckets, any other case of "mb" means mB,
     * and "m" means mB for fluids but million for items.
     */
    fun parseBatchAmount(input: String?, type: StackType): Double {
        val match = BATCH_AMOUNT_PATTERN.matchEntire(input?.trim()?.replace(",", "") ?: return 0.0) ?: return 0.0
        val value = match.groupValues[1].toDouble()
        val unit = match.groups[2]?.value ?: return value
        if (unit == "MB") { return value * 1_000_000_000.0 }
        if (unit == "m") { return if (type == StackType.FLUID) value else value * 1_000_000.0 }
        return value * when (unit.lowercase()) {
            "st", "stack", "stacks", "stk" -> 64.0
            "megabucket", "megabuckets", "g" -> 1_000_000_000.0
            "b", "bucket", "buckets" -> if (type == StackType.FLUID) 1000.0 else 1.0
            "kb", "m" -> 1_000_000.0
            "gb", "gigabucket", "gigabuckets", "t" -> 1_000_000_000_000.0
            "k" -> 1_000.0
            else -> 1.0
        }
    }

    /** An amount as editable text for input fields. */
    fun formatEditAmount(amount: Double, type: StackType): String {
        if (amount <= 0.0) { return if (type == StackType.FLUID) (if (activeFluidUnitMode == FluidUnit.ALWAYS_MB) "10000mB" else "10B") else "100" }
        if (type == StackType.ITEM) { return formatCleanNumber(amount) }
        return if (usesBuckets(amount)) formatCleanNumber(amount / 1000.0) + "B" else formatCleanNumber(amount) + "mB"
    }

    fun formatCleanNumber(v: Double) = if (v == v.toLong().toDouble()) v.toLong().toString() else fmt("%.4f", v).replace(TRAILING_ZEROS, "")
}
