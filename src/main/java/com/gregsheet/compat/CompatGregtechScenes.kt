package com.gregsheet.compat
import com.gregsheet.client.ClientRender
import com.gregsheet.compat.CompatGregtechMultiblocks.Assembled
import com.gregsheet.core.*
import com.gregtechceu.gtceu.api.capability.IEnergyInfoProvider
import com.gregtechceu.gtceu.api.capability.recipe.*
import com.gregtechceu.gtceu.api.machine.*
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IRotorHolderMachine
import com.gregtechceu.gtceu.api.recipe.GTRecipe
import com.gregtechceu.gtceu.api.recipe.content.Content
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient
import com.gregtechceu.gtceu.common.block.BatteryBlock
import com.mojang.blaze3d.vertex.*
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.*
import kotlin.random.Random
import net.minecraft.Util
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.*
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.core.*
import net.minecraft.util.FastColor.ARGB32
import net.minecraft.world.item.crafting.Ingredient
import net.minecraft.world.level.Level
import net.minecraft.world.phys.*
import net.minecraftforge.client.event.RenderLevelStageEvent
import org.joml.*

/**
 * Big machines that show their work from outside, drawn in the world over their blocks: an assembly line that builds something step by step behind its glass,
 * a power substation whose batteries are one tank of power, a vacuum freezer that freezes over, a distillation tower with a sight glass, a cleanroom with light
 * and air from its filters, a chemical reactor with a round window, an implosion compressor that counts down, and turbines whose rotors wear out. The user
 * picked each of them from pictures. Which blocks belong to a machine is known only in a world of your own (`Assembled`), so there is nothing of this on a
 * server.
 */
object CompatGregtechScenes {
    const val FAR = 64.0
    const val WHITE = -1
    const val BLACK = 0xFF000000.toInt()
    const val STEEL = 0xFF969CA8.toInt()
    const val ROUND = 2 * PI.toFloat()
    val SOLID: RenderType = RenderType.entityCutoutNoCull(id("textures/misc/white.png")!!)
    val FROST = id("gregsheet:textures/scene/frost.png")!!
    val ICE: RenderType = RenderType.entityTranslucentCull(FROST)
    val HAZE: RenderType get() = RenderType.entityTranslucentCull(id("textures/misc/white.png")!!)
    /** Adds its colour to what is behind it, so black is nothing. */
    val GLOW: RenderType = RenderType.eyes(id("textures/misc/white.png")!!)

    /** A picture of `scenes.py` in the resource pack: so many beside and below each other, each this big, for a side of three by three blocks. */
    enum class Cells(val across: Int, val down: Int, val size: Int) {
        MIXER(5, 1, 288), ROTOR(6, 2, 192);
        val picture = id("gregsheet:textures/scene/${lower(name)}.png")!!
        val type: RenderType = RenderType.entityTranslucentCull(picture)
        fun missing() = Minecraft.getInstance().resourceManager.getResource(picture).isEmpty
    }

    /** Another world has other machines at the same places. */
    fun forget() { for (all in listOf(Substation.charge, Cleanroom.clean, Turbine.left, CompatGregtechStructure.found)) { all.known.clear(); all.asked.clear() } }

    /** What only the machine on the server knows, asked again once a second; null until the first answer. */
    class Asked<T : Any>(val answer: (MetaMachine) -> T?) {
        val known = ConcurrentHashMap<GlobalPos, T>()
        val asked = ConcurrentHashMap<GlobalPos, Long>()

        fun of(at: GlobalPos): T? {
            val now = Util.getMillis()
            if (now - (asked[at] ?: 0) > 1000) Minecraft.getInstance().singleplayerServer?.let { server ->
                asked[at] = now
                server.execute {
                    val level = server.getLevel(at.dimension())?.takeIf { it.isLoaded(at.pos()) }
                    (level?.getBlockEntity(at.pos()) as? IMachineBlockEntity)?.metaMachine?.let(answer)?.let { known[at] = it }
                }
            }
            return known[at]
        }
    }

    /** One machine, and when its blocks were last looked at. */
    class Seen {
        var blocks: Set<BlockPos>? = null
        var scene: Scene? = null
        var looked = Long.MIN_VALUE
        /** Turns of what repeats, which stops with the machine, and how far a slow change has come, from 0 to 1. */
        var clock = 0f
        var grown = 0f
        /** How much is left of a flash. */
        var flash = 0f
    }
    val seen = HashMap<GlobalPos, Seen>()

    /** What a machine is doing: its speed is 0 when the game is paused. */
    class Work(val at: GlobalPos, val machine: MetaMachine, val works: Toggle, val seconds: Float)

    abstract class Scene(blocks: Collection<BlockPos>) {
        val bounds = blocks.map { AABB(it) }.reduce { all, next -> all.minmax(next) }
        abstract fun draw(brush: Brush, seen: Seen, work: Work)
    }

    fun draw(event: RenderLevelStageEvent) {
        if (event.stage != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || Assembled.blocks.isEmpty()) return
        val game = Minecraft.getInstance()
        val level = game.level ?: return
        val camera = event.camera.position
        val buffers = game.renderBuffers().bufferSource()
        val brush = Brush(event.poseStack.last().pose(), camera, { LevelRenderer.getLightColor(level, it) }, buffers::getBuffer)
        seen.keys.retainAll(Assembled.blocks.keys)
        for ((at, blocks) in Assembled.blocks) {
            if (at.dimension() != level.dimension() || !at.pos().closerToCenterThan(camera, FAR)) continue
            val machine = (level.getBlockEntity(at.pos()) as? IMachineBlockEntity)?.metaMachine ?: continue
            val now = seen.getOrPut(at) { Seen() }
            // Now and then again: its far end may not have been loaded yet, or a hatch was put in.
            if (now.blocks !== blocks || level.gameTime - 100 > now.looked) {
                now.blocks = blocks
                now.looked = level.gameTime
                now.scene = scene(machine, level, blocks)
            }
            val scene = now.scene?.takeIf { event.frustum.isVisible(it.bounds) } ?: continue
            val works = toggle((machine as? IRecipeLogicMachine)?.recipeLogic?.isWorking == true)
            scene.draw(brush, now, Work(at, machine, works, if (game.isPaused) 0f else game.deltaFrameTime / 20))
        }
        brush.glow()
        for (type in listOf(SOLID, ICE, HAZE, Cells.MIXER.type, Cells.ROTOR.type, GLOW)) { buffers.endBatch(type) }
    }

    fun scene(machine: MetaMachine, level: Level, blocks: Set<BlockPos>): Scene? = when (machine.definition.id.path) {
        "assembly_line" -> AssemblyLine.of(machine.pos, level, blocks)
        "power_substation" -> Substation.of(level, blocks)
        "vacuum_freezer" -> Freezer.of(level, blocks)
        "distillation_tower" -> Tower.of(machine.pos, level, blocks)
        "cleanroom" -> Cleanroom.of(level, blocks)
        "large_chemical_reactor" -> Reactor.of(machine, level, blocks)
        "implosion_compressor", "implosion_collider" -> Implosion.of(machine, blocks)
        else -> if (machine.definition.id.path.contains("turbine")) Turbine.of(level, blocks) else null
    }

    fun along(side: Direction) = if (side.axis == Direction.Axis.Y) Direction.EAST else side.counterClockWise
    fun down(side: Direction) = when (side) { Direction.UP -> Direction.SOUTH; Direction.DOWN -> Direction.NORTH; else -> Direction.DOWN }
    /** How far this way a block lies. */
    fun far(at: BlockPos, way: Direction) = at.x * way.stepX + at.y * way.stepY + at.z * way.stepZ
    /** Three by three blocks around this one, row by row from the top left, as seen from this side. */
    fun around(middle: BlockPos, side: Direction) = List(9) { middle.relative(along(side), it % 3 - 1).relative(down(side), it / 3 - 1) }

    fun mix(a: Int, b: Int, part: Float) = ARGB32.lerp(part.coerceIn(0f, 1f), a, b)
    fun lit(color: Int, by: Float) = if (by > 0) mix(color, WHITE, by) else mix(color, BLACK, -by)
    fun smooth(part: Float) = part.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    fun wave(turns: Float) = sin(ROUND * turns)

    /** A side of a machine as a sheet to draw on: from its top left corner, x along it, y down it and z out of it, all in 64ths of a block. */
    class Sheet(val corner: Vec3, val along: Vector3f, val down: Vector3f, val out: Vector3f, val lightAt: BlockPos) {
        companion object {
            /** The side of these blocks that looks this way, of which `first` is the one at its top left. */
            fun of(first: BlockPos, side: Direction, along: Direction = along(side)): Sheet {
                val down = down(side)
                val corner = Vec3.atCenterOf(first).add(Vec3(side.step().sub(along.step()).sub(down.step()).mul(.5f)))
                return Sheet(corner, along.step(), down.step(), side.step(), first.relative(side))
            }
        }
    }

    class Brush(val matrix: Matrix4f, val camera: Vec3, val lightAt: (BlockPos) -> Int, val to: (RenderType) -> VertexConsumer) {
        lateinit var sheet: Sheet
        var light = LightTexture.FULL_BRIGHT
        /** The corner of the sheet as the camera sees it. From far away flat pieces stand further off the blocks, or the two would flicker. */
        val corner = Vector3f()
        var off = 1f
        val at = Vector3f()
        val normal = Vector3f()
        /** Glow is drawn last, over everything that is solid. */
        val glows = ArrayList<(VertexConsumer) -> Unit>()

        /** Draws on this sheet when it looks at the player, at least as bright as this many lamps make it. */
        inline fun on(sheet: Sheet, atLeast: Int = 0, draw: () -> Unit) {
            if (camera.subtract(sheet.corner).dot(Vec3(sheet.out)) < 0) return
            open(sheet)
            shine(sheet.lightAt, atLeast)
            draw()
        }

        fun open(sheet: Sheet) {
            this.sheet = sheet
            sheet.corner.subtract(camera).let { corner.set(it.x, it.y, it.z) }
            off = 1 + corner.length() / 12
        }

        fun shine(from: BlockPos, atLeast: Int = 0) {
            light = lightAt(from).let { LightTexture.pack(LightTexture.block(it).coerceAtLeast(atLeast), LightTexture.sky(it)) }
        }

        fun point(to: VertexConsumer, x: Float, y: Float, z: Float, color: Int, glow: Toggle, u: Float = 0f, v: Float = 0f) {
            corner.fma(x / 64, sheet.along, at).fma(y / 64, sheet.down).fma(z / 64, sheet.out)
            to.vertex(matrix, at.x, at.y, at.z).color(color).uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(if (glow == ON) LightTexture.FULL_BRIGHT else light)
            // Something that shines is as bright from every side.
            if (glow == ON) to.normal(0f, 1f, 0f).endVertex() else to.normal(normal.x, normal.y, normal.z).endVertex()
        }

        /** A flat piece that looks out of the sheet. */
        fun flat(x: Float, y: Float, right: Float, bottom: Float, z: Float, color: Int, glow: Toggle = OFF, below: Int = color, to: RenderType = SOLID) {
            if (right <= x || bottom <= y) return
            val to = to(to)
            normal.set(sheet.out)
            point(to, x, y, z * off, color, glow)
            point(to, x, bottom, z * off, below, glow)
            point(to, right, bottom, z * off, below, glow)
            point(to, right, y, z * off, color, glow)
        }

        /** A picture over three by three blocks, or the part of it over some of them, turned around its middle by so much of a circle. */
        fun picture(cells: Cells, number: Int, z: Float, color: Int = WHITE, turn: Float = 0f, glow: Toggle = OFF, x: Float = 0f, y: Float = 0f,
            wide: Float = 192f) {
            val to = to(cells.type)
            val (cos, sin) = cos(ROUND * turn) to sin(ROUND * turn)
            val half = cells.size / 2f
            fun corner(x: Float, y: Float) = point(to, x, y, z * off, color, glow,
                (number % cells.across * cells.size + half + (x - 96) * cos + (y - 96) * sin) / (cells.across * cells.size),
                (number / cells.across * cells.size + half + (y - 96) * cos - (x - 96) * sin) / (cells.down * cells.size))
            normal.set(sheet.out)
            corner(x, y)
            corner(x, y + wide)
            corner(x + wide, y + wide)
            corner(x + wide, y)
        }

        /** A bar between two points with a flat front, this thick to each side, or a box when it is upright. */
        fun bar(ax: Float, ay: Float, bx: Float, by: Float, half: Float, z: Float, front: Float, color: Int, glow: Toggle = OFF) {
            val to = to(SOLID)
            val part = half / hypot(bx - ax, by - ay).coerceAtLeast(.01f)
            val (sx, sy) = (by - ay) * part to (ax - bx) * part
            /** The corners around it: which end, and which side of its middle. */
            fun corner(n: Int, z: Float) {
                val side = if (n % 4 < 2) 1 else -1
                if (n % 4 in 1..2) point(to, bx + sx * side, by + sy * side, z, color, glow) else point(to, ax + sx * side, ay + sy * side, z, color, glow)
            }
            normal.set(sheet.out)
            for (n in 0..3) { corner(n, front) }
            for (n in 0..3) {
                val (nx, ny) = when (n) { 0 -> sx to sy; 1 -> bx - ax to by - ay; 2 -> -sx to -sy; else -> ax - bx to ay - by }
                sheet.along.mul(nx, normal).fma(ny, sheet.down).normalize()
                corner(n, z)
                corner(n + 1, z)
                corner(n + 1, front)
                corner(n, front)
            }
        }

        fun box(x: Float, y: Float, right: Float, bottom: Float, z: Float, front: Float, color: Int, glow: Toggle = OFF) =
            bar((x + right) / 2, y, (x + right) / 2, bottom, (right - x) / 2, z, front, color, glow)

        /** Light around a point, fading outward. */
        fun halo(x: Float, y: Float, z: Float, radius: Float, color: Int, strong: Float, corners: Int = 12) {
            val here = sheet
            glows += { to ->
                open(here)
                fun rim(n: Int) = point(to, x + radius * cos(ROUND * n / corners), y + radius * sin(ROUND * n / corners), z, BLACK, ON)
                for (n in 0 until corners) for (turn in 0..1) {
                    // Only one of the two can be seen, from the front or from the back.
                    repeat(2) { point(to, x, y, z, mix(BLACK, color, strong), ON) }
                    rim(n + turn)
                    rim(n + 1 - turn)
                }
            }
        }

        /** A beam of light from the top of this sheet to so far below: strongest along its middle, fading to its sides and downward. */
        fun beam(top: Float, bottom: Float, long: Float, color: Int, strong: Float) {
            val here = sheet
            glows += { to ->
                open(here)
                val (from, end) = mix(BLACK, color, strong) to mix(BLACK, color, strong * .3f)
                for (side in listOf(-1, 1)) {
                    for (n in if (side == 1) 0..3 else 3 downTo 0) when (n) {
                        0 -> point(to, 0f, 0f, 0f, from, ON)
                        1 -> point(to, 0f, long, 0f, end, ON)
                        2 -> point(to, side * bottom, long, 0f, BLACK, ON)
                        else -> point(to, side * top, 0f, 0f, BLACK, ON)
                    }
                }
            }
        }

        /** An upright sheet at this point that looks at the player, whichever way that is. */
        fun toPlayer(at: Vec3): Sheet {
            val out = Vector3f((camera.x - at.x).toFloat(), 0f, (camera.z - at.z).toFloat()).normalize()
            return Sheet(at, Vector3f(out.z, 0f, -out.x), Vector3f(0f, -1f, 0f), out, BlockPos.containing(at))
        }

        fun glow() { if (glows.isNotEmpty()) { to(GLOW).let { to -> glows.forEach { it(to) } } } }
    }

    /**
     * Parts ride the belt behind the glass, and every arm adds a piece, so that a bare plate goes in at the controller and a finished machine comes out at the
     * other end. A short line does more at each arm, a long one has arms that only look on.
     */
    class AssemblyLine(blocks: Collection<BlockPos>, val count: Int, val sheets: List<Sheet>) : Scene(blocks) {
        companion object {
            const val PIECES = 8
            const val SECONDS = 4f
            /** Of what is built so far: how high it is. */
            val TOP = listOf(45f, 42f, 38f, 31f, 28f, 25f, 25f, 22f, 22f)
            val TOOLS = listOf(0x4CD66E, 0xFFD65A, 0xFF8C3C, 0xBEC8D6, 0x78AAFF, 0xC86EFF, 0xFF5A50, 0x78FFAA).map { it or BLACK }
            val HALL = 0xFF262A34.toInt()
            val VIOLET = 0xFFBE6EFF.toInt()
            val GREEN = 0xFF5AF08C.toInt()

            fun of(controller: BlockPos, level: Level, blocks: Set<BlockPos>): Scene? {
                val line = blocks.filter { keyOf(level.getBlockState(it).block)?.path == "assembly_line_unit" }.sortedBy { it.distManhattan(controller) }
                if (line.size < 2) return null
                val along = Direction.fromDelta(line[1].x - line[0].x, 0, line[1].z - line[0].z) ?: return null
                val sides = listOf(along.clockWise, along.counterClockWise).filter { side -> !level.getBlockState(line[0].relative(side)).canOcclude() }
                val glass = line.flatMap { listOf(it.relative(along.clockWise), it.relative(along.counterClockWise)) }
                return if (sides.isEmpty()) null else AssemblyLine(glass, line.size, sides.map { Sheet.of(line[0], it, along) })
            }

            /** How far an arm is down: quickly there, a moment of work, and back up. */
            fun press(t: Float) = when { t < .2f -> (t / .2f).pow(2); t < .42f -> 1f; t < .7f -> 1 - (t - .42f) / .28f; else -> 0f }
        }

        override fun draw(brush: Brush, seen: Seen, work: Work) {
            // When the work stops, the arms finish what they are at.
            val before = seen.clock
            if (work.works == ON || before % 1 > .01f) seen.clock += work.seconds / SECONDS
            if (work.works == OFF && floor(seen.clock) > floor(before)) seen.clock = floor(seen.clock)
            for (sheet in sheets) brush.on(sheet, if (work.works == ON) 11 else 0) { side(brush, seen.clock) }
        }

        fun side(brush: Brush, clock: Float) {
            val t = clock % 1
            val moved = smooth(t / .38f)
            val worked = ((t - .42f) / .5f).coerceIn(0f, 1f)
            val down = press(worked * .7f)
            val wide = count * 64f
            brush.flat(0f, 0f, wide, 58f, .4f, lit(HALL, .06f), below = lit(HALL, -.2f))
            brush.flat(0f, 58f, wide, 64f, .4f, 0xFF3A3F4A.toInt())
            brush.box(0f, 48f, wide, 54f, 16f, 48f, 0xFF22252C.toInt())
            for (z in listOf(13f, 48f)) { brush.box(0f, 46.5f, wide, 54.5f, z, z + 3, 0xFF80869A.toInt()) }
            for (n in 0 until count * 8) {
                val x = (n * 8 + moved * 64) % wide
                brush.box(x, 47.4f, min(x + 2, wide), 48f, 16f, 48f, 0xFF464C58.toInt())
            }
            for (n in 0 until count * 2) {
                val x = n * 32f + 16
                for (z in listOf(17f, 44f)) { brush.box(x - 1.5f, 54.5f, x + 1.5f, 64f, z, z + 3, 0xFF4A505E.toInt()) }
                if (n % 2 == 0) brush.box(x - 18, 0f, x - 14, 58f, 0f, 3f, lit(HALL, .14f))
            }
            for (n in 0..count) {
                val size = when (n) { 0 -> moved; count -> 1 - moved; else -> 1f }
                val x = when (n) { 0 -> 8 + 24 * moved; count -> wide - 32 + 24 * moved; else -> 64 * n - 32 + 64 * moved }
                if (size > .05f) product(brush, x, pieces(if (worked > .4f) n + 1 else n), size, clock)
            }
            for (n in 0 until count) {
                val built = pieces(n)
                val press = if (pieces(n + 1) > built) down else 0f
                arm(brush, 64f * n + 32, 9 * (1 - press), 22 + (TOP[built] - 22) * press, TOOLS[built % PIECES], toggle(press > .93f),
                    Random((clock * 60).toInt() * 31 + n))
            }
        }

        fun pieces(arms: Int) = (PIECES * arms / count).coerceAtMost(PIECES)

        fun product(brush: Brush, x: Float, pieces: Int, size: Float, clock: Float) {
            /** From the middle of the part, and from the belt up. */
            fun box(left: Float, top: Float, right: Float, bottom: Float, deep: Float, color: Int, glow: Toggle = OFF, front: Float = -deep) =
                brush.box(x + left * size, 47.4f - (48 - top) * size, x + right * size, 47.4f - (48 - bottom) * size,
                    32 + min(front, deep) * size, 32 + max(front, deep) * size, color, glow)
            box(-14f, 45f, 14f, 48f, 13f, 0xFF788092.toInt())
            if (pieces > 0) {
                box(-12f, 42f, 12f, 45f, 11f, 0xFF2E9454.toInt())
                for (u in -10..10 step 5) { box(u - .8f, 41.8f, u + .8f, 45f, 11.4f, 0xFFE8C454.toInt()) }
            }
            if (pieces > 1) for (u in listOf(-9f, 5f)) for (z in listOf(-8f, 4f)) {
                box(u, 38.5f, u + 4, 42f, z + 4, 0xFF282C36.toInt(), front = z)
                box(u + 1, 38f, u + 3, 39f, z + 3, 0xFFF0D66E.toInt(), front = z + 1)
            }
            if (pieces in 3..5) {
                box(-3f, 31f, 3f, 42f, 3f, lit(0xFFD6703E.toInt(), -.3f))
                for (y in listOf(32f, 35.5f, 39f)) { box(-4f, y, 4f, y + 2, 4f, 0xFFD6703E.toInt()) }
            }
            if (pieces > 3) for (u in listOf(-13f, 11f)) for (z in listOf(-11f, 9f)) { box(u, 28f, u + 2, 45f, z + 2, STEEL, front = z) }
            if (pieces > 4) box(-14f, 25f, 14f, 28f, 13f, lit(STEEL, .15f))
            if (pieces > 5) {
                box(-4f, 28f, 4f, 42f, 4f, lit(VIOLET, .25f), ON)
                brush.halo(x, 47.4f - 12 * size, 38f, 15 * size, VIOLET, .30f + .08f * wave(clock * 4))
            }
            if (pieces > 6) for (u in listOf(-9f, 6f)) {
                box(u, 22f, u + 3, 25f, 2f, GREEN, ON)
                brush.halo(x + (u + 1.5f) * size, 47.4f - 24.5f * size, 32f, 7 * size, GREEN, .30f)
            }
        }

        /** An arm over the middle of its block, whose hand is this far to the right of it and this high. */
        fun arm(brush: Brush, x: Float, aside: Float, y: Float, tool: Int, touches: Toggle, random: Random) {
            val (fromX, fromY, handX, handY) = floatArrayOf(x - 17, 10f, x + aside, y - 5).toList()
            val far = hypot(handX - fromX, handY - fromY)
            // Both halves are as long as they need to be, so the elbow is always bent up a little.
            val turn = atan2(handY - fromY, handX - fromX) - acos(1 / 1.12f)
            val (elbowX, elbowY) = fromX + far * .56f * cos(turn) to (fromY + far * .56f * sin(turn)).coerceAtLeast(6f)
            val metal = 0xFFDEE2EA.toInt()
            val joint = 0xFF464C5A.toInt()
            brush.box(fromX - 6, 0f, fromX + 6, 5f, 24f, 40f, 0xFF5C6270.toInt())
            brush.bar(fromX, fromY, elbowX, elbowY, 3f, 29f, 35f, metal)
            brush.bar(elbowX, elbowY, handX, handY, 2.2f, 30f, 34f, lit(metal, -.12f))
            brush.box(fromX - 3.6f, 5f, fromX + 3.6f, 13f, 27f, 37f, joint)
            brush.box(elbowX - 3, elbowY - 3, elbowX + 3, elbowY + 3, 28f, 36f, joint)
            brush.box(handX - 3, handY - 1, handX + 3, handY + 1.6f, 29f, 35f, joint)
            for ((u, z) in listOf(-2.4f to 30f, 1f to 30f, -.7f to 33f)) { brush.box(handX + u, handY + 1.6f, handX + u + 1.4f, y, z, z + 1.4f, tool, ON) }
            if (touches == OFF) return
            brush.halo(handX, y, 36f, 11f, tool, .55f)
            repeat(6) {
                val (u, v) = random.nextFloat() * 18 - 9 to random.nextFloat() * 8 - 1
                val z = 26 + random.nextFloat() * 14
                brush.box(handX + u, y - v, handX + u + 1, y - v + 1, z, z + 1, lit(tool, .5f), ON)
            }
        }
    }

    /** The batteries behind the glass are one tank: the power rises in them like something liquid. How much there is only the server knows. */
    class Substation(blocks: Collection<BlockPos>, val tanks: List<Tank>) : Scene(blocks) {
        /** Batteries on top of each other, seen from one side, each in the colour of its tier from the top down. */
        class Tank(val sheet: Sheet, val colors: List<Int>, val number: Int)

        companion object {
            val COLORS = mapOf(
                Voltage.EV to 0xCC88EC, Voltage.IV to 0x6EA0FF, Voltage.LuV to 0xFF5CF0, Voltage.ZPM to 0x58E2D8, Voltage.UV to 0x54DE60, Voltage.UHV to 0xFF5440
            )
            const val LEFT = 12f
            const val RIGHT = 52f
            val EMPTY = 0xFF12151E.toInt()
            val charge = Asked { machine ->
                (machine as? IEnergyInfoProvider)?.energyInfo?.let {
                    if (it.capacity.signum() > 0) (it.stored.toDouble() / it.capacity.toDouble()).toFloat().coerceIn(0f, 1f) else 0f
                }
            }

            fun of(level: Level, blocks: Set<BlockPos>): Scene? {
                val batteries = blocks.mapNotNull { at ->
                    (level.getBlockState(at).block as? BatteryBlock)?.data?.takeIf { it.capacity > 0 }?.let { at to it.tier }
                }.toMap()
                val tanks = batteries.keys.flatMap { at -> Direction.Plane.HORIZONTAL.map { at to it } }
                    .filter { (at, side) -> at.above() !in batteries && at.relative(side) !in batteries && !level.getBlockState(at.relative(side)).canOcclude() }
                    .mapIndexed { i, (top, side) ->
                        val tiers = generateSequence(top) { it.below() }.map { batteries[it] }.takeWhile { it != null }.filterNotNull().toList()
                        Tank(Sheet.of(top, side), tiers.map { (COLORS[Voltage.getByIndex(it)] ?: 0x6EA0FF) or BLACK }, i)
                    }
                return if (tanks.isEmpty()) null else Substation(batteries.keys, tanks)
            }
        }

        override fun draw(brush: Brush, seen: Seen, work: Work) {
            val full = charge.of(work.at) ?: return
            val before = seen.clock
            seen.clock += work.seconds / 4
            // The first time it is there at once, later it follows slowly.
            seen.grown = if (before == 0f) full else seen.grown + (full - seen.grown) * min(1f, work.seconds * 2)
            for (tank in tanks) brush.on(tank.sheet) { tank(brush, tank, seen.grown, seen.clock) }
        }

        fun tank(brush: Brush, tank: Tank, full: Float, clock: Float) {
            val bottom = tank.colors.size * 64f - 8
            val surface = bottom - full * (bottom - 10)
            brush.flat(LEFT - 2, 10f, LEFT, bottom, .3f, 0xFF242C48.toInt())
            brush.flat(RIGHT, 10f, RIGHT + 2, bottom, .3f, 0xFF7E8AC0.toInt())
            brush.flat(LEFT, 10f, RIGHT, bottom, .3f, EMPTY)
            brush.flat(LEFT + 4, 10f, LEFT + 8, bottom, .4f, 0xFF282E3C.toInt())
            if (full < .002f) return
            for (n in 0 until 10) {
                val x = LEFT + n * 4
                val top = (surface + 1.8f * sin(ROUND * 2 * clock + (tank.number * 40 + n * 4) * .175f) * min(1f, full * 20)).coerceAtMost(bottom)
                val shade = -.045f * abs(n - 4.5f)
                tank.colors.forEachIndexed { row, color ->
                    val (from, to) = max(top, row * 64f) to min(bottom, row * 64f + 64)
                    fun at(y: Float) = lit(color, .24f - .55f * (y - top) / (bottom - 10) + shade)
                    brush.flat(x, from, x + 4, to, .5f, at(from), ON, at(to))
                }
                val color = tank.colors[(top / 64).toInt().coerceIn(tank.colors.indices)]
                brush.flat(x, top, x + 4, min(top + 2, bottom), .6f, lit(color, .7f), ON)
                brush.flat(x, top + 2, x + 4, min(top + 4.4f, bottom), .6f, lit(color, .38f), ON)
            }
            val random = Random(tank.number)
            repeat(tank.colors.size * 4) {
                val x = LEFT + 3 + random.nextInt(17) * 2
                val y = bottom - 2 - (clock * (1 + random.nextInt(2)) + random.nextFloat()) % 1 * (bottom - 10)
                if (y > surface + 5) brush.flat(x, y, x + 2, y + 2, .7f, lit(tank.colors[(y / 64).toInt().coerceIn(tank.colors.indices)], .75f), ON)
            }
        }
    }

    /** Frost grows in from the edges of every side while it freezes, and melts when it stops. Hatches and the window stay clear but for their rim. */
    class Freezer(blocks: Collection<BlockPos>, val sheets: Map<Sheet, List<Piece>>) : Scene(blocks) {
        /** One block of a side: which column and row it is in, what is in front of it, and whether something is in its middle. */
        class Piece(val column: Int, val row: Int, val front: BlockPos, val busy: Toggle)

        companion object {
            /** The picture has this many moments of a side of three by three blocks, eight beside each other. */
            const val MOMENTS = 32
            const val RIM = 9f

            fun of(level: Level, blocks: Set<BlockPos>): Scene? {
                if (Minecraft.getInstance().resourceManager.getResource(FROST).isEmpty) return null
                return Freezer(blocks, Direction.entries.filter { it != Direction.DOWN }.associate { side ->
                    val (along, down) = along(side) to down(side)
                    val face = blocks.filter { at -> far(at, side) == blocks.maxOf { far(it, side) } }
                    val first = face.minBy { far(it, along) + far(it, down) }
                    val open = face.filter { !level.getBlockState(it.relative(side)).isSolidRender(level, it.relative(side)) }
                    Sheet.of(first, side) to open.map {
                        Piece(far(it, along) - far(first, along), far(it, down) - far(first, down), it.relative(side),
                            toggle(level.getBlockEntity(it) is IMachineBlockEntity))
                    }
                })
            }
        }

        override fun draw(brush: Brush, seen: Seen, work: Work) {
            seen.clock += work.seconds / 4
            seen.grown = (seen.grown + work.seconds / if (work.works == ON) 7f else -6f).coerceIn(0f, 1f)
            if (seen.grown <= 0) return
            sheets.entries.forEachIndexed { number, (sheet, pieces) ->
                brush.on(sheet) {
                    for (piece in pieces) { piece(brush, piece, (seen.grown * (MOMENTS - 1)).toInt(), number) }
                    if (seen.grown > .8f) sparkle(brush, number, seen.clock)
                }
            }
        }

        fun piece(brush: Brush, piece: Piece, moment: Int, number: Int) {
            brush.shine(piece.front)
            val to = brush.to(ICE)
            val (left, top) = piece.column % 3 * 64f to piece.row % 3 * 64f
            fun part(x: Float, y: Float, right: Float, bottom: Float) {
                brush.normal.set(brush.sheet.out)
                for ((u, v) in listOf(x to y, x to bottom, right to bottom, right to y)) {
                    // Every other side is the picture mirrored, so that they do not look the same.
                    val across = if (number % 2 == 0) left + u else 192 - left - u
                    brush.point(to, piece.column * 64 + u, piece.row * 64 + v, .3f * brush.off, WHITE, OFF,
                        (moment % 8 * 192 + across) / 1536, (moment / 8 * 192 + top + v) / 768)
                }
            }
            if (piece.busy == OFF) return part(0f, 0f, 64f, 64f)
            part(0f, 0f, 64f, RIM)
            part(0f, 64 - RIM, 64f, 64f)
            part(0f, RIM, RIM, 64 - RIM)
            part(64 - RIM, RIM, 64f, 64 - RIM)
        }

        fun sparkle(brush: Brush, number: Int, clock: Float) {
            val random = Random(number)
            repeat(22) {
                val (x, y) = 6 + random.nextInt(180) to 6 + random.nextInt(180)
                if (wave(clock * 3 + random.nextFloat()) > .6f && !(x in 60..130 && y in 60..130)) {
                    brush.flat(x - 1f, y.toFloat(), x + 2f, y + 1f, .5f, WHITE, ON)
                    brush.flat(x.toFloat(), y - 1f, x + 1f, y + 2f, .5f, WHITE, ON)
                }
            }
        }
    }

    /**
     * A glass in the middle of every side, where no hatch is in the way, else left or right of it: on every level the fluid that comes out there boils on a
     * tray and runs down to the next one.
     */
    class Tower(blocks: Collection<BlockPos>, val sheets: List<Sheet>, val levels: Int) : Scene(blocks) {
        var colors = listOf<Int>()
        var recipe: Any? = null

        companion object {
            const val LEFT = 16f
            const val RIGHT = 48f
            val INSIDE = 0xFF1A1E26.toInt()

            fun of(controller: BlockPos, level: Level, blocks: Set<BlockPos>): Scene? {
                val top = blocks.maxOf { it.y }
                val levels = top - controller.y
                if (levels < 1) return null
                val sheets = Direction.Plane.HORIZONTAL.mapNotNull { side ->
                    fun across(at: BlockPos) = far(at, along(side))
                    val face = blocks.filter { it.y == top && it.relative(side) !in blocks }.sortedBy(::across)
                    // From the middle outwards.
                    face.sortedBy { abs(across(it) - across(face[face.size / 2])) }.firstOrNull { at ->
                        (0 until levels).all { at.below(it) in blocks && level.getBlockEntity(at.below(it)) == null }
                    }?.let { Sheet.of(it, side) }
                }
                return if (sheets.isEmpty()) null else Tower(blocks, sheets, levels)
            }
        }

        override fun draw(brush: Brush, seen: Seen, work: Work) {
            seen.clock += work.seconds / 4
            seen.grown = (seen.grown + work.seconds / if (work.works == ON) 2f else -3f).coerceIn(0f, 1f)
            val now = (work.machine as? IRecipeLogicMachine)?.recipeLogic?.lastRecipe
            // At rest it keeps the colours of the last one.
            if (now != null && now !== recipe) {
                recipe = now
                colors = now.getOutputContents(FluidRecipeCapability.CAP).mapNotNull { content ->
                    (content.content as? FluidIngredient)?.stacks?.firstOrNull()
                        ?.let { ClientRender.Ingredients.color(Stack.fluid(keyOf(it.fluid), null, 1.0)) ?: 0xB0B8C4 }?.or(BLACK)
                }
            }
            for (sheet in sheets) brush.on(sheet) { glass(brush, seen.grown, seen.clock) }
        }

        fun glass(brush: Brush, boils: Float, clock: Float) {
            val glow = toggle(boils > .5f)
            for (row in 0 until levels) {
                val top = row * 64f
                brush.shine(brush.sheet.lightAt.below(row))
                for ((x, tone) in listOf(LEFT - 4 to .12f, RIGHT to -.12f)) { brush.box(x, top, x + 4, top + 64, 0f, 4f, lit(STEEL, tone)) }
                val heat = (row + .5f) / levels
                val color = colors.getOrNull(levels - 1 - row)
                val inside = mix(lit(INSIDE, .06f), mix(color ?: INSIDE, 0xFFFF7828.toInt(), heat * .5f), (.08f + .10f * heat) * boils)
                brush.flat(LEFT, top, RIGHT, top + 64, .3f, inside)
                brush.flat(LEFT + 4, top, LEFT + 6, top + 64, .4f, lit(inside, .22f))
                brush.box(LEFT, top + 58, RIGHT, top + 61, 0f, 3f, lit(STEEL, .05f))
                if (color == null) continue
                val low = top + 58
                val surface = low - 8 - 9 * boils
                for (n in 0 until 16) {
                    val x = LEFT + n * 2
                    val y = surface + boils * (1.2f * sin(x * .55f + ROUND * (clock * 2 + row * .3f)) + .8f * sin(x * 1.1f - ROUND * clock * 3))
                    val shade = -.012f * abs(n - 7.5f)
                    brush.flat(x, y, x + 2, low, 1f, lit(color, .16f + shade), glow, lit(color, -.28f + shade))
                    brush.flat(x, y, x + 2, y + 1, 1.2f, lit(color, .55f), glow)
                    brush.flat(x, y + 1, x + 2, y + 2.6f, 1.2f, lit(color, .3f), glow)
                }
                if (boils < .5f) continue
                val random = Random(row)
                repeat(7) {
                    val x = LEFT + 3 + random.nextInt(26)
                    val y = low - (clock * 2 + random.nextFloat()) % 1 * 17
                    if (y > surface + 3) brush.flat(x, y - 2, x + 2, y, 1.4f, lit(color, .7f), ON)
                }
                repeat(8) {
                    val part = (clock + random.nextFloat()) % 1
                    val x = LEFT + 4 + random.nextInt(22) + 2.5f * wave(part + random.nextFloat())
                    val y = surface - 3 - part * (surface - top - 6)
                    brush.flat(x, y, x + 3, y + 2, .6f, mix(inside, lit(color, .6f), .6f * (1 - part)))
                }
                if (row == levels - 1) continue
                val x = if (row % 2 == 0) RIGHT - 5 else LEFT + 2
                for (n in 0..4) {
                    val y = low + 3 + (n * 10 + clock * 80) % 47
                    brush.flat(x, y, x + 2, min(y + 6, low + 50), .8f, lit(color, .3f), ON)
                }
            }
            for (y in listOf(0f, levels * 64f - 5)) { brush.box(LEFT - 6, y, RIGHT + 6, y + 5, 0f, 5f, STEEL) }
        }
    }

    /**
     * Light and air come down from the filters of a clean room. The dirtier it is, the darker are the filters and walls and the more dust drifts around; the
     * last of it is gone when machines can work in it (95%). How clean it is only the server knows.
     */
    class Cleanroom(blocks: Collection<BlockPos>, val filters: List<Vec3>, val walls: List<Strip>) : Scene(blocks) {
        /** Blocks beside each other in a wall, the floor or the ceiling, seen from inside. */
        class Strip(val sheet: Sheet, val count: Int)
        val room: AABB = bounds.deflate(1.0)
        /** The more filters stand behind each other, the less each one shines, or they would add up to plain white. */
        val strong = .5f / (1 + .15f * (max(room.xsize, room.zsize).toFloat() - 1))

        companion object {
            val AIR = 0xFFC4E2FF.toInt()
            val DUST = listOf(0xFF967C58, 0xFF7E6848, 0xFFAA9068).map { it.toInt() }
            val clean = Asked { machine -> (Reflect.get(machine, "cleanAmount") as? Int)?.let { it / 100f } }

            fun of(level: Level, blocks: Set<BlockPos>): Scene {
                fun solid(at: BlockPos) = level.getBlockState(at).isSolidRender(level, at)
                val walls = Direction.entries.flatMap { side ->
                    val back = blocks.minOf { far(it, side) }
                    val edges = listOf(along(side), along(side).opposite, down(side), down(side).opposite).map { way -> way to blocks.maxOf { far(it, way) } }
                    val wall = blocks.filter { at -> far(at, side) == back && edges.none { (way, most) -> far(at, way) == most } && solid(at) }.toSet()
                    wall.filter { it.relative(along(side), -1) !in wall }.map { first ->
                        Strip(Sheet.of(first, side), generateSequence(first) { it.relative(along(side)) }.takeWhile { it in wall }.count())
                    }
                }
                val top = blocks.maxOf { it.y }
                val filters = blocks.filter { it.y == top && keyOf(level.getBlockState(it).block)?.path?.contains("filter") == true }
                return Cleanroom(blocks, filters.map { Vec3.atBottomCenterOf(it) }, walls)
            }
        }

        override fun draw(brush: Brush, seen: Seen, work: Work) {
            val now = smooth(((clean.of(work.at) ?: return) - .6f) / .35f)
            seen.grown = if (seen.clock == 0f) now else seen.grown + (now - seen.grown) * min(1f, work.seconds)
            seen.clock += work.seconds / 4
            draw(brush, seen.grown, seen.clock)
        }

        fun draw(brush: Brush, clean: Float, clock: Float) {
            // Through a wall of glass only the beams are seen.
            val inside = bounds.contains(brush.camera)
            if (inside && clean < .99f) dirt(brush, 1 - clean, clock)
            if (clean < .01f) return
            val long = room.ysize.toFloat() * 64
            filters.forEachIndexed { n, at ->
                if (inside) brush.on(Sheet.of(BlockPos.containing(at.add(0.0, .5, 0.0)), Direction.DOWN)) {
                    brush.halo(32f, 32f, .6f * brush.off, 40f, AIR, .4f * clean, 8)
                }
                // From every other one, or they would run together.
                if (floor(at.x + at.z).toInt() % 2 != 0) return@forEachIndexed
                brush.open(brush.toPlayer(at))
                // Right in front of the player's eyes a beam would fill the screen.
                val near = smooth((hypot(brush.corner.x, brush.corner.z) - .4f) / 1.2f)
                brush.beam(20f, 30f, long, AIR, strong * clean * near * (.88f + .12f * wave(clock * 2 + n * .17f)))
                val random = Random(n)
                repeat(2) {
                    val y = (clock * 1.4f + random.nextFloat()) % 1 * long
                    val x = random.nextInt(-18, 18) + 0f
                    if (near > .5f && random.nextFloat() < clean) brush.flat(x, y, x + .8f, y + 3, 0f, lit(AIR, .4f), ON)
                }
            }
        }

        fun dirt(brush: Brush, dirt: Float, clock: Float) {
            val haze = mix(0x3C3020, 0xFF3C3020.toInt(), .42f * dirt)
            for (wall in walls) brush.on(wall.sheet) { brush.flat(0f, 0f, wall.count * 64f, 64f, .3f, haze, to = HAZE) }
            val random = Random(1)
            repeat((room.xsize * room.ysize * room.zsize * 1.5).toInt().coerceIn(40, 160)) { n ->
                val (turn, half) = random.nextFloat() to random.nextInt(2, 4) * .5f
                /** A place that drifts to and fro. */
                fun drift(speed: Float) = (random.nextFloat() + .06 * wave(clock * speed + turn * speed * 40) + 1) % 1
                val at = Vec3(room.minX + drift(.2f) * room.xsize, room.minY + drift(.13f) * room.ysize, room.minZ + drift(.17f) * room.zsize)
                // As it gets cleaner there is less of it.
                if (random.nextFloat() > dirt || at.closerThan(brush.camera, 1.2)) return@repeat
                brush.open(brush.toPlayer(at))
                brush.shine(brush.sheet.lightAt)
                brush.flat(-half, -half, half, half, 0f, DUST[n % DUST.size])
            }
        }
    }

    /**
     * A round window in the front of a chemical reactor, and in every other side without a hatch in the way: the first two things that go in swirl around each
     * other and turn into what comes out where they meet. A hatch in the front stays as it is, in a frame that cuts the window. `mixer()` in the pack draws it.
     */
    class Reactor(blocks: Collection<BlockPos>, val windows: List<Window>) : Scene(blocks) {
        /** Which of its nine blocks are a hatch, row by row. */
        class Window(val sheet: Sheet, val busy: Set<Int>)
        /** Of what goes in, twice, and of what comes out. None before the first recipe. */
        var colors = listOf<Int>()
        var recipe: Any? = null

        companion object {
            fun of(machine: MetaMachine, level: Level, blocks: Set<BlockPos>): Scene? {
                if (Cells.MIXER.missing()) return null
                val middle = machine.pos.relative(machine.frontFacing, -1)
                return Reactor(blocks, (Direction.Plane.HORIZONTAL + machine.frontFacing).distinct().mapNotNull { side ->
                    val face = around(middle.relative(side), side)
                    // One in the middle is not in the way.
                    val busy = (face.indices - 4).filter { level.getBlockEntity(face[it]) != null }.toSet()
                    if (face.any { it !in blocks } || busy.size > (if (side == machine.frontFacing) 4 else 0)) null else Window(Sheet.of(face[0], side), busy)
                })
            }

            /** Its fluids before its items. */
            fun colors(recipe: GTRecipe): List<Int> {
                val kinds = listOf(FluidRecipeCapability.CAP, ItemRecipeCapability.CAP)
                fun of(contents: (RecipeCapability<*>) -> List<Content>) = kinds.flatMap(contents).mapNotNull {
                    val first = when (val thing = it.content) {
                        is FluidIngredient -> thing.stacks.firstOrNull()?.let { fluid -> Stack.fluid(keyOf(fluid.fluid), null, 1.0) }
                        is Ingredient -> thing.items.firstOrNull()?.let { item -> Stack.item(keyOf(item.item), null, 1.0) }
                        else -> null
                    }
                    first?.let { stack -> (ClientRender.Ingredients.color(stack) ?: 0xB0B8C4) or BLACK }
                }
                val into = of(recipe::getInputContents)
                val first = into.firstOrNull() ?: STEEL
                return listOf(first, into.firstOrNull { it != first } ?: lit(first, .35f), of(recipe::getOutputContents).firstOrNull() ?: lit(first, .6f))
            }
        }

        override fun draw(brush: Brush, seen: Seen, work: Work) {
            seen.grown = (seen.grown + work.seconds / if (work.works == ON) 1.5f else -3f).coerceIn(0f, 1f)
            seen.clock += work.seconds / 4 * seen.grown
            val now = (work.machine as? IRecipeLogicMachine)?.recipeLogic?.lastRecipe
            // At rest it keeps the colours of the last one.
            if (now != null && now.id != recipe) {
                recipe = now.id
                colors = colors(now)
            }
            for (window in windows) brush.on(window.sheet, if (work.works == ON) 12 else 0) { window(brush, window.busy, seen.grown, seen.clock) }
        }

        fun window(brush: Brush, busy: Set<Int>, works: Float, clock: Float) {
            for (n in 0..8) {
                if (n in busy) continue
                fun part(cell: Int, color: Int, turn: Float = clock) =
                    brush.picture(Cells.MIXER, cell, .3f + .08f * cell, color, turn, x = n % 3 * 64f, y = n / 3 * 64f, wide = 64f)
                if (colors.isEmpty()) part(0, 0xFF1C2028.toInt()) else colors.forEachIndexed { cell, color -> part(cell, lit(color, -.3f + .3f * works)) }
                if (works > 0) part(3, mix(0x00FFFFFF, WHITE, works), clock * 2)
                part(4, WHITE, 0f)
            }
            for (n in busy) {
                val (x, y) = n % 3 * 64f to n / 3 * 64f
                if (n % 3 > 0) brush.box(x - 3, y, x, y + 64, 0f, 2f, STEEL)
                if (n % 3 < 2) brush.box(x + 64, y, x + 67, y + 64, 0f, 2f, STEEL)
                if (n / 3 > 0) brush.box(x, y - 3, x + 64, y, 0f, 2f, STEEL)
                if (n / 3 < 2) brush.box(x, y + 64, x + 64, y + 67, 0f, 2f, STEEL)
            }
        }
    }

    /** Lamps around the sides of an implosion compressor fill up from green to red while the recipe runs. When it goes off they turn white and it flashes. */
    class Implosion(blocks: Collection<BlockPos>, val sheets: List<Sheet>) : Scene(blocks) {
        companion object {
            /** From the top left around the side, in 64ths of a block. */
            val LAMPS = List(4) { 10 + it * 57f to 8f } + List(3) { 184f to 65 + it * 57f } + List(3) { 127 - it * 57f to 184f } +
                List(2) { 8f to 127 - it * 57f }
            val FIRST = 0xFF5AE682.toInt()
            val LAST = 0xFFFF463C.toInt()

            fun of(machine: MetaMachine, blocks: Set<BlockPos>): Scene {
                val middle = machine.pos.relative(machine.frontFacing, -1)
                return Implosion(blocks, (Direction.Plane.HORIZONTAL + machine.frontFacing).distinct().map { it to around(middle.relative(it), it) }
                    .filter { (side, face) -> face.all { it in blocks && it.relative(side) !in blocks } }.map { (side, face) -> Sheet.of(face[0], side) })
            }
        }

        override fun draw(brush: Brush, seen: Seen, work: Work) {
            val before = seen.grown
            seen.grown = if (work.works == ON) (work.machine as IRecipeLogicMachine).recipeLogic.progressPercent.toFloat() else 0f
            seen.flash = if (before > .7f && seen.grown < before) 1f else max(0f, seen.flash - work.seconds / .8f)
            for (sheet in sheets) brush.on(sheet) { side(brush, seen.grown, seen.flash) }
        }

        fun side(brush: Brush, done: Float, flash: Float) {
            LAMPS.forEachIndexed { n, (x, y) ->
                val on = max(flash, (done * 1.04f * LAMPS.size - n).coerceIn(0f, 1f))
                val color = mix(mix(FIRST, LAST, n / (LAMPS.size - 1f)), 0xFFFFFAEC.toInt(), flash * 1.5f)
                brush.flat(x - 5, y - 5, x + 5, y + 5, .3f, 0xFF14161A.toInt())
                brush.flat(x - 3, y - 3, x + 3, y + 3, .4f, mix(0xFF383C44.toInt(), lit(color, .25f), on), toggle(on > .3f))
                if (on > .05f) brush.halo(x, y, .6f * brush.off, 17f, color, on * .7f, 8)
            }
            if (flash > 0) for (radius in listOf(70f, 130f)) { brush.halo(96f, 96f, .8f * brush.off, radius, 0xFFFFF0D6.toInt(), flash * .75f) }
        }
    }

    /**
     * The rotors of a large turbine: real blades in the colour of their metal that get faster with the rotor, then rust and lose pieces as it wears out, with a
     * ring of lamps for how much is left of it, green, then orange below half and red from a fifth. `rotor()` in the pack draws it, over GregTech's own rotor.
     */
    class Turbine(blocks: Collection<BlockPos>, val rotors: Map<GlobalPos, Sheet>) : Scene(blocks) {
        companion object {
            const val LAMPS = 24
            val left = Asked { machine -> (machine as? IRotorHolderMachine)?.rotorDurabilityPercent?.let { it / 100f } }

            fun of(level: Level, blocks: Set<BlockPos>): Scene? {
                val rotors = blocks.mapNotNull { at -> (level.getBlockEntity(at) as? IMachineBlockEntity)?.metaMachine?.takeIf { it is IRotorHolderMachine } }
                if (rotors.isEmpty() || Cells.ROTOR.missing()) return null
                return Turbine(blocks, rotors.associate {
                    GlobalPos.of(level.dimension(), it.pos) to Sheet.of(around(it.pos, it.frontFacing)[0], it.frontFacing)
                })
            }
        }

        override fun draw(brush: Brush, seen: Seen, work: Work) {
            seen.clock += work.seconds / 4
            rotors.entries.forEachIndexed { n, (at, sheet) ->
                val machine = (work.machine.level?.getBlockEntity(at.pos()) as? IMachineBlockEntity)?.metaMachine ?: return@forEachIndexed
                val holder = machine as? IRotorHolderMachine ?: return@forEachIndexed
                val left = left.of(at)?.takeIf { it >= 0 && !holder.rotorMaterial.isNull } ?: return@forEachIndexed
                if (n == 0) seen.grown = (seen.grown + work.seconds * holder.rotorSpeed / holder.maxRotorHolderSpeed.coerceAtLeast(1)) % 1
                brush.on(sheet) { rotor(brush, machine.tintColor(2) or BLACK, seen.grown, left, seen.clock) }
            }
        }

        fun rotor(brush: Brush, color: Int, turn: Float, left: Float, clock: Float) {
            val worn = (4 - ceil(left * 4).toInt()).coerceIn(0, 3)
            brush.picture(Cells.ROTOR, 0, .3f)
            brush.picture(Cells.ROTOR, 1 + worn, .38f, color, turn)
            brush.picture(Cells.ROTOR, 7 + worn, .46f, WHITE, turn)
            brush.picture(Cells.ROTOR, 5, .54f, WHITE, turn)
            val light = when { left > .5f -> 0xFF60EC8C; left > .2f -> 0xFFFFB03C; else -> 0xFFFF5438 }.toInt()
            // The last ones blink.
            val strong = if (left > .2f) 1f else .55f + .45f * wave(clock * 4)
            for (n in 0 until ceil(left * LAMPS).toInt()) {
                val (x, y) = ROUND * (n + .5f) / LAMPS to 89.5f
                val (across, down) = 96 + y * sin(x) to 96 - y * cos(x)
                brush.flat(across - 2.4f, down - 2.4f, across + 2.4f, down + 2.4f, .6f, lit(light, .35f * strong), ON)
                brush.halo(across, down, .7f * brush.off, 11f, light, .55f * strong, 6)
            }
        }
    }
}
