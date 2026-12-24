package com.gregsheet.client
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.client.ClientRender.Connections
import com.gregsheet.core.*
import com.mojang.blaze3d.vertex.*
import kotlin.math.*
import net.minecraft.Util
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.core.Direction
import net.minecraft.resources.ResourceLocation
import net.minecraft.util.FastColor.ARGB32
import net.minecraft.util.RandomSource
import net.minecraft.world.item.*
import net.minecraftforge.client.model.data.ModelData
import org.joml.Vector3f

/**
 * Wires as belts and pipes, which the user picked from pictures: items ride a belt, closer together the more of them flow, and a fluid runs through a pipe that
 * gets wider. Where too little comes in, the arrows of the belt or the rim of the pipe are orange.
 */
object ClientRenderBelts {
    const val BELT = 9f
    const val ICON = 13f
    /**
     * What moves stands on a grid that moves along the wire, 12 steps for one round, so that wires that leave a slot together show the same items in the same
     * places until they part.
     */
    const val GRID = 22f
    const val ROUND = 12
    const val SPEED = 14.0
    /** By how much flows, from the least on the page to the most: an item on every third step of the grid, or on each. */
    val EVERY = intArrayOf(3, 3, 2, 2, 1)
    const val RIM = 0xFF5E6470.toInt()
    const val RUBBER = 0xFF2C2F36.toInt()
    const val ARROW = 0xFF4C515C.toInt()
    const val EDGE = 0xFF30343C.toInt()
    const val STEEL = 0xFF868E9C.toInt()
    const val EMPTY = 0xFF17191D.toInt()

    fun width(stack: Stack?, step: Int) = if (stack?.isFluid == true) 5.5f + step else BELT
    fun mix(a: Int, b: Int, part: Float) = ARGB32.lerp(part, a, b)
    fun moved() = if (ClientRender.ExportScope.isActive || CoreStorage.settings.wireAnimationMode == WireAnimation.DISABLED) 0f
        else (Util.getMillis() / 1000.0 * SPEED % (GRID * ROUND)).toFloat()

    /** The belt or pipe of a wire along a part of its path, with a light around it for the mouse or the tutorial. */
    fun piece(w: ClientRender.Wires.Wire, path: FloatArray, light: Int?) {
        val wide = w.thickness
        light?.let { ribbon(path, it, wide + 2.5f) }
        if (w.stack?.isFluid != true) {
            ribbon(path, RIM, wide)
            return ribbon(path, RUBBER, wide - 1.6f)
        }
        ribbon(path, EDGE, wide)
        ribbon(path, if (w.short) mix(STEEL, Theme.OUTPUT, .6f) else STEEL, wide - 1f)
        val fluid = if (w.rate > EPS) w.tint else EMPTY
        ribbon(path, mix(fluid, Theme.CANVAS, .45f), wide - 2.2f)
        if (w.rate <= EPS) return
        ribbon(path, fluid, wide - 3.4f)
        if (wide > 6) ribbon(path, mix(fluid, Theme.TEXT, .3f), wide - 5.2f)
    }

    /** A strip along a path, whose corners are sharp. */
    fun ribbon(p: FloatArray, color: Int, width: Float) {
        val batch = Connections.activeBatch ?: return
        val pose = Connections.activePose ?: return
        val n = p.size / 2
        var lx = 0f; var ly = 0f; var rx = 0f; var ry = 0f
        for (i in 0 until n) {
            // Across the middle of the way in and the way out, and longer the sharper it turns.
            val a = max(i, 1)
            val b = min(i + 1, n - 1)
            val la = Connections.pieceLength(p, a)
            val lb = Connections.pieceLength(p, b)
            val dx = (p[2 * a] - p[2 * a - 2]) / la + (p[2 * b] - p[2 * b - 2]) / lb
            val dy = (p[2 * a + 1] - p[2 * a - 1]) / la + (p[2 * b + 1] - p[2 * b - 1]) / lb
            val out = width / max(.6f, dx * dx + dy * dy)
            val x = p[2 * i]
            val y = p[2 * i + 1]
            val (nx, ny) = -dy * out to dx * out
            if (i > 0) {
                batch.vertex(pose, lx, ly, 0f).color(color).endVertex()
                batch.vertex(pose, x + nx, y + ny, 0f).color(color).endVertex()
                batch.vertex(pose, x - nx, y - ny, 0f).color(color).endVertex()
                batch.vertex(pose, rx, ry, 0f).color(color).endVertex()
            }
            lx = x + nx; ly = y + ny; rx = x - nx; ry = y - ny
        }
    }

    /** A path without points that lie on each other, which have no direction. */
    fun tidy(p: FloatArray): FloatArray {
        val kept = (0 until p.size / 2).filter { it == 0 || Connections.pieceLength(p, it) > .01f }
        return FloatArray(2 * kept.size) { p[2 * kept[it / 2] + it % 2] }
    }

    /** Where a wire splits: a box on the belt or pipe. */
    fun split(w: ClientRender.Wires.Wire, x: Float, y: Float) {
        Connections.addDotToBatch(x, y, w.thickness / 2 + 2, EDGE)
        Connections.addDotToBatch(x, y, w.thickness / 2 + 1, if (w.stack?.isFluid == true) STEEL else RIM)
        Connections.addDotToBatch(x, y, w.thickness / 2 - 1.2f, EDGE)
    }

    /** Stops on the path at [from] and then every [step], away from where another wire crosses over it. */
    inline fun walk(w: ClientRender.Wires.Wire, from: Float, step: Float, stop: (Int, Float, Float, Float, Float) -> Unit) {
        val p = w.path
        var next = from
        var done = 0f
        var k = 0
        for (i in 1 until w.n) {
            val long = Connections.pieceLength(p, i)
            val ux = (p[2 * i] - p[2 * i - 2]) / long
            val uy = (p[2 * i + 1] - p[2 * i - 1]) / long
            while (next <= done + long) {
                val x = p[2 * i - 2] + ux * (next - done)
                val y = p[2 * i - 1] + uy * (next - done)
                if (w.under.none { abs(it[0] - x) < it[2] && abs(it[1] - y) < it[2] }) stop(k, x, y, ux, uy)
                k++
                next += step
            }
            done += long
        }
    }

    /** Whether an item rides on this step of the grid. */
    fun rides(w: ClientRender.Wires.Wire, step: Int, moved: Float) = w.rate > EPS && Math.floorMod(step - (moved / GRID).toInt(), EVERY[w.step]) == 0

    /** The arrows of the belts, and the light on what runs through the pipes, with a collar at both ends. */
    fun marks(w: ClientRender.Wires.Wire) {
        val moved = moved()
        if (w.stack?.isFluid != true) {
            val color = if (w.short) mix(RUBBER, Theme.OUTPUT, .75f) else ARROW
            walk(w, moved % (GRID / 2), GRID / 2) { k, x, y, ux, uy ->
                // Between the items: the grid of the arrows is twice as fine.
                val fine = k - (moved % GRID / (GRID / 2)).toInt()
                if (fine % 2 != 0 || !rides(w, fine / 2, moved)) for (side in -1..1 step 2) {
                    ribbon(floatArrayOf(x - 1.3f * ux - 2.4f * side * uy, y - 1.3f * uy + 2.4f * side * ux, x + 1.3f * ux, y + 1.3f * uy), color, 1f)
                }
            }
            return
        }
        if (w.rate > EPS) walk(w, moved % (GRID / 2), GRID / 2) { k, x, y, ux, uy ->
            val aside = (Math.floorMod((k - (moved / (GRID / 2)).toInt()) * 5, 3) - 1) * (w.thickness - 4) * .3f
            ribbon(floatArrayOf(x - uy * aside, y + ux * aside, x - uy * aside + 3 * ux, y + ux * aside + 3 * uy), mix(w.tint, Theme.TEXT, .6f), 1f)
        }
        val p = w.path
        for ((end, next) in listOf(0 to 1, w.n - 1 to w.n - 2)) {
            val long = hypot(p[2 * next] - p[2 * end], p[2 * next + 1] - p[2 * end + 1])
            val (x, y) = p[2 * end] to p[2 * end + 1]
            val collar = floatArrayOf(x, y, x + (p[2 * next] - x) / long * 4.5f, y + (p[2 * next + 1] - y) / long * 4.5f)
            ribbon(collar, EDGE, w.thickness + 3)
            ribbon(collar, STEEL, w.thickness + 1.6f)
        }
    }

    /** The items on all belts in one go, and after them the few that can only be drawn one by one. */
    fun items(graphics: GuiGraphics, wires: List<ClientRender.Wires.Wire>, left: Double, right: Double) {
        val moved = moved()
        val alone = ArrayList<() -> Unit>()
        val batch = ClientRender.beginSprites(graphics)
        val pose = graphics.pose().last().pose()
        for (w in wires) {
            val stack = w.stack?.takeIf { !it.isFluid && w.rate > EPS } ?: continue
            val icon = icon(stack)
            walk(w, moved % GRID, GRID) { k, x, y, _, _ ->
                if (rides(w, k, moved) && x > left - ICON && x < right + ICON) {
                    if (icon == null) {
                        alone += { graphics.at(x - ICON / 2, y - ICON / 2, ICON / 16) { ClientRender.Ingredients.plain(graphics, stack, 0, 0) } }
                    } else {
                        for ((o, at) in icon.corners.withIndex()) {
                            if (o % 4 == 0) batch.vertex(pose, x + at, y + icon.corners[o + 1], 0f).color(icon.colors[o / 16]).uv(icon.corners[o + 2], icon.corners[o + 3]).endVertex()
                        }
                    }
                }
            }
        }
        ClientRender.endQuads()
        if (alone.isEmpty()) return
        alone.forEach { it() }
        // They stand in front of the board, and would show through the cards.
        graphics.clearDepth()
    }

    /** How an item looks in a slot, as pieces of the game's one big picture: x, y, u and v of their corners. */
    class Icon(val corners: FloatArray, val colors: IntArray)
    val icons = HashMap<ResourceLocation, Icon?>()
    val tints = HashMap<ResourceLocation, Int>()

    /** Null for what the game draws in its own way, such as a chest. */
    fun icon(stack: Stack) = stack.id?.let { icons.getOrPut(it) { attempt { flatten(ItemStack(item(it) ?: return@attempt null)) } } }

    /** The colour of a fluid in a pipe, never so dark that it looks empty. */
    fun tint(stack: Stack): Int = tints.getOrPut(stack.id!!) {
        val color = ClientRender.Ingredients.color(stack)?.let { it or 0xFF000000.toInt() } ?: Theme.WIRE_FLUID
        mix(color, Theme.TEXT, (.3f - (ARGB32.red(color) + ARGB32.green(color) + ARGB32.blue(color)) / 765f).coerceAtLeast(0f))
    }

    fun flatten(stack: ItemStack): Icon? {
        val game = Minecraft.getInstance()
        val pose = PoseStack()
        val model = game.itemRenderer.getModel(stack, null, null, 0).applyTransform(ItemDisplayContext.GUI, pose, false)
        if (model.isCustomRenderer) return null
        pose.translate(-.5f, -.5f, -.5f)
        class Face(val color: Int, val depth: Float, val corners: FloatArray)
        val faces = model.getRenderPasses(stack, true).flatMap { pass ->
            (Direction.entries + null).flatMap { pass.getQuads(null, it, RandomSource.create(42), ModelData.EMPTY, null) }
        }.mapNotNull { quad ->
            /** Of a corner: where it is, its colour, and where it is in the picture. */
            fun number(corner: Int, i: Int) = Float.fromBits(quad.vertices[corner * quad.vertices.size / 4 + i])
            val at = (0..3).map { pose.last().pose().transformPosition(Vector3f(number(it, 0), number(it, 1), number(it, 2))) }
            // What looks away, or is seen from its edge, is left out.
            if ((0..3).sumOf { (at[it].x * at[(it + 1) % 4].y - at[(it + 1) % 4].x * at[it].y).toDouble() } < .001) return@mapNotNull null
            val shade = if (!model.usesBlockLight()) 1f else when (quad.direction.axis) { Direction.Axis.Y -> 1f; Direction.Axis.X -> .8f; else -> .62f }
            val color = if (quad.isTinted) game.itemColors.getColor(stack, quad.tintIndex) or 0xFF000000.toInt() else -1
            Face(mix(0xFF000000.toInt(), color, shade), at.map { it.z }.average().toFloat(),
                FloatArray(16) { i -> when (i % 4) { 0 -> at[i / 4].x * ICON; 1 -> -at[i / 4].y * ICON; else -> number(i / 4, i % 4 + 2) } })
        }.sortedBy { it.depth }
        if (faces.isEmpty() || faces.size > 200) return null
        return Icon(faces.flatMap { it.corners.asList() }.toFloatArray(), faces.map { it.color }.toIntArray())
    }
}
