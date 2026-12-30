package com.gregsheet.compat
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.client.ClientRender
import com.gregsheet.core.*
import com.gregtechceu.gtceu.api.block.*
import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper
import com.gregtechceu.gtceu.api.data.chemical.material.properties.PropertyKey
import com.gregtechceu.gtceu.api.machine.*
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine
import com.gregtechceu.gtceu.common.blockentity.*
import com.gregtechceu.gtceu.common.machine.electric.BatteryBufferMachine
import com.gregtechceu.gtceu.common.machine.storage.DrumMachine
import com.gregtechceu.gtceu.common.pipelike.cable.Insulation
import com.gregtechceu.gtceu.common.pipelike.fluidpipe.FluidPipeType
import com.gregtechceu.gtceu.common.pipelike.item.ItemPipeType
import com.mojang.blaze3d.vertex.PoseStack
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.block.model.*
import net.minecraft.client.renderer.texture.*
import net.minecraft.client.resources.model.*
import net.minecraft.core.*
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.server.MinecraftServer
import net.minecraft.util.*
import net.minecraft.world.inventory.InventoryMenu
import net.minecraft.world.item.*
import net.minecraft.world.level.*
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.material.*
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions
import net.minecraftforge.client.model.*
import net.minecraftforge.client.model.data.*
import net.minecraftforge.fluids.FluidStack
import org.joml.Vector3f
typealias Span = ClosedFloatingPointRange<Float>
/**
 * GregTech's pipes, cables and wires as the resource pack Greg Pictures draws them. GregTech gives fluid and item pipes one picture for all sizes, and a pipe the
 * same picture on every block. Here each kind and size has its own, a straight run goes on without a seam, and a coloured ring sits only where a pipe ends, turns,
 * branches or meets something else. Without the pack's pictures GregTech's own stay (`MixinPipes`, `MixinPipeIcons`).
 */
object CompatGregtechPipes {
    val properties = Reflect.cls("com.gregtechceu.gtceu.client.model.GTModelProperties")
    @Suppress("UNCHECKED_CAST") fun <T> property(name: String) = Reflect.getStatic(properties, name) as ModelProperty<T>
    val LEVEL by lazy { property<BlockAndTintGetter>("LEVEL") }
    val POS by lazy { property<BlockPos>("POS") }
    val CONNECTIONS by lazy { property<Int>("PIPE_CONNECTION_MASK") }

    /** Emptied when the pictures are loaded again. */
    val looks = ConcurrentHashMap<Block, Optional<Look>>()
    val icons = ConcurrentHashMap<Item, BakedModel>()
    fun reload() { looks.clear(); icons.clear(); FluidLights.known.clear() }

    /** Null for other pipes (laser, optical, duct), and without the pack. */
    fun look(block: Block): Look? = looks.computeIfAbsent(block) { Optional.ofNullable(make(it)?.takeIf { look -> look.side != null }) }.orElse(null)

    fun make(block: Block): Look? {
        if (block !is MaterialPipeBlock<*, *, *>) return null
        val wood = if (block.material.hasProperty(PropertyKey.WOOD)) "_wood" else ""
        return when (val type = block.pipeType) {
            is FluidPipeType -> Look(if (type.channels > 1) "fluid${type.channels}" else "fluid$wood", type.thickness, "fluid", Mark.RING)
            is ItemPipeType -> Look("item$wood", type.thickness, if (type.isRestrictive) "restrictive" else "item", Mark.RING)
            is Insulation -> if (type.isCable) Look("cable", type.thickness, "metal", Mark.LINE) else Look("wire", type.thickness, "metal", Mark.NONE)
            else -> null
        }
    }

    /** A ring where a pipe ends, or a line along a cable in the colour of its metal. */
    enum class Mark { RING, LINE, NONE }
    const val YELLOW = 0xFFFFD040.toInt()
    /** The rings and lights of an empty fluid pipe. */
    const val DRY = 0xFF2A2E36.toInt()
    /** The edge around a nearly black fluid. */
    const val PALE = 0xFFD8DEE8.toInt()
    /** Of the pack's pictures, in sixteenths of a block. */
    const val PIXEL = .5f
    fun picture(name: String): TextureAtlasSprite? = blockPicture("gregsheet:block/pipe/$name")
    fun blockPicture(name: String): TextureAtlasSprite? = Minecraft.getInstance().modelManager.getAtlas(InventoryMenu.BLOCK_ATLAS)
        .getSprite(id(name)!!).takeIf { it.contents().name() != MissingTextureAtlasSprite.getLocation() }

    /**
     * How much of its amps a cable or wire carries, or how full a fluid pipe is, as its line, rings and lights show: brighter with more, glowing from about
     * half, and red for a cable or wire that is nearly full. Each starts at that share.
     */
    enum class Load(val from: Double, val color: Int, val glow: Int) {
        IDLE(0.0, 0x555555, 0), LOW(Double.MIN_VALUE, 0x999999, 0), HALF(.4, 0xCCCCCC, 7), HIGH(.7, 0xFFFFFF, 15), FULL(.9, 0xEB3830, 15);
        /** Null for the plain look, which a wire at rest has. */
        fun shine(mark: Mark, fluid: Int): Shine? {
            val strong = 255 shl 24 or color
            return when {
                mark == Mark.RING && this == IDLE -> Shine(DRY, 0, OFF, DRY)
                // The edge stands out from the fluid, so that it can be told from a pipe of the same colour. A black fluid cannot get brighter, its edge does.
                mark == Mark.RING && FluidLights.isDark(fluid) -> Shine(fluid, 2 * (ordinal - 1), OFF, FastColor.ARGB32.lerp(.2f + .125f * ordinal, DRY, PALE))
                // Full ones are far from the brightest there is: pipes are full most of the time, and white steam lit up every block of them.
                mark == Mark.RING -> Shine(FastColor.ARGB32.lerp(.2f + .125f * ordinal, DRY, fluid), 2 * (ordinal - 1), OFF, DRY)
                this == FULL -> Shine(strong, glow, OFF)
                // A cable's line keeps the metal's colour. On a bare wire that would hardly show; it is yellow, half as dark, as dark yellow is a muddy green.
                mark == Mark.LINE -> Shine(strong, glow, ON)
                this == IDLE -> null
                else -> Shine(FastColor.ARGB32.multiply(FastColor.ARGB32.lerp(.5f, strong, -1), YELLOW), glow, OFF)
            }
        }
    }

    /** What a line, ring or light looks like, in its own colour or as a shade of the metal. A ring or light of a pipe has an edge. */
    data class Shine(val color: Int, val glow: Int, val metal: Toggle, val edge: Int = 0) {
        fun on(quad: BakedQuad, color: Int = this.color) = BakedQuad(quad.vertices.clone(), if (metal == ON) quad.tintIndex else -1, quad.direction, quad.sprite,
            quad.isShade).also {
            QuadTransformers.applyingColor(color).andThen(QuadTransformers.settingEmissivity(glow)).processInPlace(it)
        }
    }

    object FluidLights {
        val known = ConcurrentHashMap<Fluid, Int>()
        fun brightest(color: Int) = maxOf(FastColor.ARGB32.red(color), FastColor.ARGB32.green(color), FastColor.ARGB32.blue(color))
        fun isDark(color: Int) = brightest(color) < 100

        /** A light is brighter than the fluid in a tank, but oil stays black. */
        fun of(fluid: Fluid): Int = known.getOrPut(fluid) {
            val color = ClientRender.Ingredients.color(Stack.fluid(keyOf(fluid), null, 1000.0)) ?: return Theme.WIRE_FLUID
            val times = minOf(1.6f, 255f / maxOf(1, brightest(color)))
            val strong = FastColor.ARGB32.color(255, (FastColor.ARGB32.red(color) * times).toInt(), (FastColor.ARGB32.green(color) * times).toInt(),
                (FastColor.ARGB32.blue(color) * times).toInt())
            if (isDark(strong)) strong else FastColor.ARGB32.lerp(.2f, strong, -1)
        }
    }

    /**
     * GregTech tells the client nothing about amps and what is in a pipe, so it comes from the world's server, which runs in the same game: once a second, for
     * what is around the player. Only the parts of the world where a load changed are drawn again. On someone else's server they have their plain look.
     */
    object Loads {
        /** In chunks. */
        const val AROUND = 6
        /** With the colour of a pipe's fluid, and for how many looks in a row it has carried less than that, or something else. */
        class Seen(val load: Load, val less: Int, val fluid: Int)
        /** The cables and pipes that carry something. */
        val seen = ConcurrentHashMap<BlockPos, Seen>()
        var world: ClientLevel? = null
        var ticks = 0
        /** What this costs, for `dev/check.ps1 cables`: looks, time spent looking, and parts of the world drawn again. */
        var looks = 0
        var nanos = 0L
        var redrawn = 0

        fun shine(pos: BlockPos, mark: Mark) =
            if (Minecraft.getInstance().hasSingleplayerServer()) seen[pos].let { (it?.load ?: Load.IDLE).shine(mark, it?.fluid ?: 0) } else null

        fun tick() {
            val game = Minecraft.getInstance()
            if (world !== game.level) {
                world = game.level
                seen.clear()
            }
            val level = world ?: return
            val server = game.singleplayerServer ?: return
            if (++ticks % 20 != 0 || picture("light_metal") == null) { return }
            val middle = game.player?.chunkPosition() ?: return
            server.execute {
                val from = System.nanoTime()
                val chunks = server.getLevel(level.dimension())?.chunkSource ?: return@execute
                val near = ChunkPos.rangeClosed(middle, AROUND).toList().mapNotNull { chunks.getChunkNow(it.x, it.z) }.associateBy { it.pos }
                val used = HashMap<BlockPos, Pair<Double, Fluid?>>()
                for (chunk in near.values) {
                    for (pipe in chunk.blockEntities.values) {
                        if (pipe is CableBlockEntity && pipe.averageAmperage > 0) { used[pipe.blockPos] = pipe.averageAmperage / pipe.maxAmperage to null }
                        // Of a pipe with several fluids the one it has most of.
                        val fluid = (pipe as? FluidPipeBlockEntity)?.containedFluids?.maxByOrNull { it.amount } ?: continue
                        if (!fluid.isEmpty) { used[pipe.blockPos] = fluid.amount.toDouble() / pipe.capacityPerTank to fluid.fluid }
                    }
                }
                nanos += System.nanoTime() - from
                looks++
                game.execute { if (world === level) { show(used, seen.keys.filter { ChunkPos(it) in near }) } }
            }
        }

        fun show(used: Map<BlockPos, Pair<Double, Fluid?>>, before: List<BlockPos>) {
            val changed = HashSet<SectionPos>()
            for (pos in used.keys + before) {
                val old = seen[pos]
                val now = next(old, used[pos]?.first ?: 0.0, used[pos]?.second?.let(FluidLights::of) ?: 0)
                if (now == null) { seen.remove(pos) }
                else { seen[pos] = now }
                if (now?.load != old?.load || now?.fluid != old?.fluid) { changed.add(SectionPos.of(pos)) }
            }
            changed.forEach { Minecraft.getInstance().levelRenderer.setSectionDirty(it.x, it.y, it.z) }
            redrawn += changed.size
        }

        /**
         * More shows at once, less or another fluid only after five looks in a row: machines take their power in bursts, two fluids in one pipe take turns at
         * being the most, and each change has a part of the world drawn again.
         */
        fun next(old: Seen?, used: Double, fluid: Int): Seen? {
            val load = Load.entries.last { used >= it.from }
            return when {
                old != null && old.less < 4 && (load < old.load || fluid != old.fluid) -> Seen(old.load, old.less + 1, old.fluid)
                load == Load.IDLE -> null
                else -> Seen(load, 0, fluid)
            }
        }
    }

    /** One kind of pipe in one size, in units of 1/16 block. The pictures are as wide as the pipe, in the middle of 32 by 32 pixels. */
    class Look(kind: String, thickness: Float, light: String, val mark: Mark, picture: (String) -> TextureAtlasSprite? = ::picture) {
        val pixels = Math.round(thickness * 32)
        val low = 8 - pixels / 4f
        val high = 8 + pixels / 4f
        val side = picture("${kind}_$pixels")
        val joint = picture("${kind}_${pixels}_joint")
        val end = picture("${kind}_${pixels}_end")
        val light = picture("light_$light")
        /** The light on a joint and the line on a cable have the metal's colour, the rings of pipes their own. */
        val lightTint = when (mark) { Mark.RING -> -1; Mark.LINE -> 1; Mark.NONE -> 0 }
        /** The line lies on the first of a cable's cords, which pipes.py draws. */
        val line = (low + if (pixels == 12 || pixels == 20) 1f else 1.5f).let { it..it + if (pixels < 20) 1f else 1.5f }
        val ring = if (pixels < 14) .5f else 1f
        val middles = ConcurrentHashMap<Pair<Int, Shine?>, List<BakedQuad>>()
        val arms = ConcurrentHashMap<Triple<Direction, Toggle, Shine?>, List<BakedQuad>>()
        val ends = ConcurrentHashMap<Direction, List<BakedQuad>>()

        /** The middle of a block: goes on like the pipe when it is straight, and is a joint with a small light where it turns, branches or stops. */
        fun middle(connections: Int, shine: Shine?) = middles.computeIfAbsent(connections to shine) {
            val axis = straight(connections)
            Direction.values().filter { face -> connections shr face.ordinal and 1 == 0 }
                .flatMap { face -> if (axis == null || face.axis == axis) joint(face, shine) else run(face, axis, low..high, shine) }
        }

        fun arm(to: Direction, ringed: Toggle, shine: Shine?) =
            arms.computeIfAbsent(Triple(to, ringed, shine)) { sides(to.axis).flatMap { face -> arm(face, to, ringed, shine) } }

        fun arm(face: Direction, to: Direction, ringed: Toggle, shine: Shine?): List<BakedQuad> {
            /** So far from the end of the block. */
            fun at(near: Float, far: Float) = if (to.axisDirection == Direction.AxisDirection.POSITIVE) 16 - far..16 - near else near..far
            if (ringed == OFF) return run(face, to.axis, at(0f, low), shine)
            if (shine == null) return run(face, to.axis, at(ring, low)) + ring(face, to.axis, at(0f, ring))
            // The thickest pipes have no room for an edge beside the ring, so there it takes a part of the ring.
            val all = if (ring + PIXEL <= low) ring + PIXEL else ring
            /** A piece of the pipe itself, which has its round shading, in a colour. */
            fun band(along: Span, color: Int) =
                shine.on(tile(face, Direction.Axis.values().first { it != to.axis && it != face.axis }, low..high, to.axis, along, edge(face, low), side!!, -1), color)
            return run(face, to.axis, at(all, low)) + band(at(0f, all - PIXEL), shine.color) + band(at(all - PIXEL, all), shine.edge)
        }

        fun end(to: Direction) = ends.computeIfAbsent(to) { val (a, b) = across(to); listOf(tile(to, a, low..high, b, low..high, edge(to, 0f), end!!, 1)) }

        /** The picture in an inventory: a whole block of straight pipe. */
        val icon by lazy {
            sides(Direction.Axis.Z).flatMap {
                if (mark != Mark.RING) run(it, Direction.Axis.Z, 0f..16f)
                else run(it, Direction.Axis.Z, ring..16 - ring) + ring(it, Direction.Axis.Z, 0f..ring) + ring(it, Direction.Axis.Z, 16 - ring..16f)
            } + end(Direction.NORTH) + end(Direction.SOUTH)
        }

        fun run(face: Direction, axis: Direction.Axis, along: Span, shine: Shine? = null): List<BakedQuad> {
            // The arm of the thickest pipes is only as long as its ring.
            if (along.start >= along.endInclusive) return listOf()
            val across = Direction.Axis.values().first { it != axis && it != face.axis }
            fun strip(over: Span, picture: TextureAtlasSprite?, tint: Int) = tile(face, across, over, axis, along, edge(face, low), picture!!, tint)
            val lit = when {
                mark == Mark.LINE -> line
                shine != null -> if (pixels < 18) 7.5f..8.5f else 7.25f..8.75f
                else -> return listOf(strip(low..high, side, 0))
            }
            return listOf(strip(low..lit.start, side, 0), strip(lit, light, 1).let { shine?.on(it) ?: it }, strip(lit.endInclusive..high, side, 0))
        }

        fun ring(face: Direction, axis: Direction.Axis, along: Span) =
            tile(face, Direction.Axis.values().first { it != axis && it != face.axis }, low..high, axis, along, edge(face, low), light!!, -1, 0f..16f, 7f..9f)

        /** The light lies a little deeper, behind a hole in the joint's picture. */
        fun joint(face: Direction, shine: Shine?): List<BakedQuad> {
            val (a, b) = across(face)
            val plate = tile(face, a, low..high, b, low..high, edge(face, low), joint!!, 0)
            /** So far from the middle along a and b, behind the plate. */
            fun lamp(x: Float, y: Float, depth: Float, picture: TextureAtlasSprite?, tint: Int) =
                tile(face, a, 8 - x..8 + x, b, 8 - y..8 + y, edge(face, low + depth), picture!!, tint, 7f..9f, 7f..9f)
            val hole = pixels * .13f
            if (mark != Mark.RING || shine == null) return listOf(plate, lamp(hole, hole, .2f, light, lightTint).let { shine?.on(it) ?: it })
            // One pixel smaller than the hole, which pipes.py cuts, and without its corners.
            val wide = (Math.round(15 + pixels * .2f) - 16) * PIXEL
            val less = if (wide > PIXEL) wide - PIXEL else wide
            val white = picture("light_metal")
            return listOf(plate, shine.on(lamp(hole, hole, .2f, white, -1), shine.edge), shine.on(lamp(wide, less, .1f, white, -1)),
                shine.on(lamp(less, wide, .1f, white, -1)))
        }
    }

    fun sides(axis: Direction.Axis) = Direction.values().filter { it.axis != axis }
    fun across(face: Direction) = Direction.Axis.values().filter { it != face.axis }
    /** Where this side of the pipe lies, so deep under the side of the block. */
    fun edge(face: Direction, depth: Float) = if (face.axisDirection == Direction.AxisDirection.POSITIVE) 16 - depth else depth
    /** The axis of a pipe that is joined only along one. */
    fun straight(connections: Int) = Direction.Axis.values()
        .find { axis -> connections != 0 && Direction.values().none { it.axis != axis && connections shr it.ordinal and 1 == 1 } }

    /** A flat piece of one side, so far along the axes a and b. It shows the part u, v of the picture, which is where it lies in the block unless told otherwise. */
    fun tile(face: Direction, a: Direction.Axis, aSpan: Span, b: Direction.Axis, bSpan: Span, at: Float, picture: TextureAtlasSprite, tint: Int,
        u: Span = aSpan, v: Span = bSpan): BakedQuad {
        fun corner(x: Float, y: Float) = Vector3f().setComponent(face.axis.ordinal, at).setComponent(a.ordinal, x).setComponent(b.ordinal, y)
        val quad = FaceBakery().bakeQuad(corner(aSpan.start, bSpan.start), corner(aSpan.endInclusive, bSpan.endInclusive),
            BlockElementFace(null, tint, "", BlockFaceUV(floatArrayOf(0f, 0f, 16f, 16f), 0)), picture, face, BlockModelRotation.X0_Y0, null, true,
            id("gregsheet:pipe")!!)
        val corners = quad.vertices.clone()
        for (i in corners.indices step IQuadTransformer.STRIDE) {
            fun on(axis: Direction.Axis, span: Span, to: Span): Double {
                val part = (Float.fromBits(corners[i + axis.ordinal]) * 16 - span.start) / (span.endInclusive - span.start)
                return (to.start + part * (to.endInclusive - to.start)).coerceIn(.02f, 15.98f).toDouble()
            }
            corners[i + IQuadTransformer.UV0] = picture.getU(on(a, aSpan, u)).toRawBits()
            corners[i + IQuadTransformer.UV0 + 1] = picture.getV(on(b, bSpan, v)).toRawBits()
        }
        return BakedQuad(corners, tint, face, picture, true)
    }

    /** One of the pieces GregTech puts a pipe together from: the middle (no side), or the arm to one side. */
    class Piece(original: BakedModel, val to: Direction?) : BakedModelWrapper<BakedModel>(original) {
        override fun getQuads(state: BlockState?, cull: Direction?, random: RandomSource, data: ModelData, layer: RenderType?): List<BakedQuad> {
            val connections = data.get(CONNECTIONS)
            val look = state?.let { look(it.block) }
            if (look == null || connections == null) return super.getQuads(state, cull, random, data, layer)
            val shine = if ((state.block as PipeBlock<*, *, *>).pipeType is ItemPipeType) null else data.get(POS)?.let { Loads.shine(it, look.mark) }
            if (to == null) return if (cull == null) look.middle(connections, shine) else listOf()
            if (cull != null && cull != to) return listOf()
            val goesOn = data.get(POS)?.let { data.get(LEVEL)?.getBlockState(it.relative(to))?.block } == state.block
            return when {
                cull == null -> look.arm(to, toggle(look.mark == Mark.RING && (!goesOn || straight(connections) == null)), shine)
                goesOn -> listOf()
                else -> look.end(to)
            }
        }
    }

    /** `MixinPipeIcons` calls it for every item drawn. */
    fun icon(item: Item, original: BakedModel): BakedModel? =
        if (item !is BlockItem || item.block !is MaterialPipeBlock<*, *, *>) null else icons.getOrPut(item) { look(item.block)?.let { Icon(original, it) } ?: original }

    class Icon(original: BakedModel, val look: Look) : BakedModelWrapper<BakedModel>(original) {
        override fun getQuads(state: BlockState?, side: Direction?, random: RandomSource) = if (side == null) look.icon else listOf()
        override fun getQuads(state: BlockState?, side: Direction?, random: RandomSource, data: ModelData, layer: RenderType?) = getQuads(state, side, random)
        override fun getRenderPasses(stack: ItemStack, fabulous: Boolean) = listOf<BakedModel>(this)
        override fun applyTransform(place: ItemDisplayContext, pose: PoseStack, leftHand: Boolean) = also { super.applyTransform(place, pose, leftHand) }
    }
}

/**
 * Something the picture of a machine shows that only the server knows, which runs in the same game: every machine that is drawn and needs it is asked at once,
 * then once a second, and drawn again when the answer changes. On someone else's server there are no answers.
 */
class CompatGregtechWatch<T : Any>(val first: T, val ask: (MetaMachine) -> T?) {
    val answers = ConcurrentHashMap<GlobalPos, T>()
    val added = ConcurrentHashMap.newKeySet<GlobalPos>()

    /** For the block that is being drawn. Null also in a preview, whose level is not the player's. */
    fun at(data: ModelData): T? = place(data)?.let { at -> answers.getOrPut(at) { first.also { added.add(at) } } }

    fun tick(server: MinecraftServer) {
        for ((at, old) in answers) {
            if (!added.remove(at) && server.tickCount % 20 != 0) continue
            val level = server.getLevel(at.dimension())?.takeIf { it.isLoaded(at.pos()) } ?: continue
            when (val now = (level.getBlockEntity(at.pos()) as? IMachineBlockEntity)?.metaMachine?.let(ask)) {
                old -> {}
                null -> answers.remove(at)
                else -> {
                    answers[at] = now
                    CompatGregtechMultiblocks.Assembled.redraw(setOf(at.pos()))
                }
            }
        }
    }

    companion object {
        /** Where the block that is being drawn stands. Null where the server cannot be asked. */
        fun place(data: ModelData): GlobalPos? {
            val game = Minecraft.getInstance()
            val level = data.get(CompatGregtechPipes.LEVEL)
            if (!game.hasSingleplayerServer() || level is Level && level !== game.level) return null
            return GlobalPos.of(game.level?.dimension() ?: return null, data.get(CompatGregtechPipes.POS)?.immutable() ?: return null)
        }

        /** By slot: NONE, 0 for an empty battery, or 1 to 4 for each quarter it holds. No slots until the first look. */
        val batteries = CompatGregtechWatch(listOf<Int>()) { buffer ->
            (buffer as? BatteryBufferMachine)?.let { List(it.inventorySize) { slot -> CompatGregtechBatteries.level(it.batteryInventory.getStackInSlot(slot)) } }
        }
        /** Whether an idle machine has room for what it makes. */
        val room = CompatGregtechWatch(ON) { machine ->
            (machine as? IRecipeLogicMachine)?.recipeLogic?.takeIf { it.isIdle }?.let { logic ->
                toggle(logic.fancyTooltip.none { (it.contents as? TranslatableContents)?.key == "gtceu.recipe_logic.insufficient_out" })
            }
        }
        val drums = CompatGregtechWatch(Held(Fluids.EMPTY, 0)) { drum -> (drum as? DrumMachine)?.let { Held(it.stored.fluid, CompatGregtechDrums.height(it)) } }
        val all = listOf(batteries, room, drums)
    }

    /** What a drum shows, and how high it stands in the glass, in pixels. */
    data class Held(val fluid: Fluid, val height: Int)
}

/**
 * The window of a battery buffer in Greg Pictures shows the batteries that are really in it and how full each is (`MixinBatteryBuffers`). On someone else's
 * server the batteries light up in turn, as the pack draws them.
 */
object CompatGregtechBatteries {
    const val NONE = -1
    fun level(charge: Double, most: Double) = if (charge <= 0) 0 else 1 + (charge * 4 / most).toInt().coerceAtMost(3)
    fun level(stack: ItemStack): Int {
        if (stack.isEmpty) return NONE
        GTCapabilityHelper.getElectricItem(stack)?.let { return level(it.charge.toDouble(), it.maxCharge.toDouble()) }
        return GTCapabilityHelper.getForgeEnergyItem(stack)?.let { level(it.energyStored.toDouble(), it.maxEnergyStored.toDouble()) } ?: 0
    }

    /** Where to cut the picture of a buffer (64 by 64) into its batteries, as `battery_buffer` in insides.py draws them; what is below them is one piece. */
    enum class Cut(val columns: Int, val rows: Int, val left: Int, val wide: Int) {
        X4(4, 1, 14, 9), X8(4, 2, 14, 9), X16(8, 2, 16, 4);

        fun across(column: Int) = when (column) { 0 -> 0; columns -> 64; else -> left + column * wide }
        fun down(row: Int) = when (row) { 0 -> 0; rows -> BELOW; else -> 30 }
    }
    const val BELOW = 43
    const val PICTURE = "block/machines/power/battery_buffer_"

    /** `MixinBatteryBuffers` calls it with the faces of every machine. */
    fun draw(faces: MutableList<BakedQuad>, data: ModelData) {
        CompatGregtechGenerators.draw(faces, data)
        CompatGregtechFull.draw(faces, data)
        CompatGregtechDrums.draw(faces, data)
        if (faces.none { it.sprite.contents().name().path.startsWith(PICTURE) }) return
        val seen = CompatGregtechWatch.batteries.at(data) ?: return
        val pieces = faces.flatMap { pieces(it, seen, CompatGregtechPipes::blockPicture) }
        faces.clear()
        faces.addAll(pieces)
    }

    /**
     * One layer of the front: the wall with its frame stays, the lit window (`4_emissive`) gets the level of each battery, and the cases in the colour of the
     * tier (`4_mv`) lie only over slots with one.
     */
    fun pieces(face: BakedQuad, levels: List<Int>, picture: (String) -> TextureAtlasSprite?): List<BakedQuad> {
        val name = face.sprite.contents().name()
        val layer = name.path.substringAfter(PICTURE, "").split('_')
        val buffer = "${name.namespace}:$PICTURE${layer[0]}"
        // An older Greg Pictures has no such picture.
        val none = if (layer.size == 2) picture("${buffer}_none") else null
        if (none == null) return listOf(face)
        val cut = Cut.valueOf("X" + layer[0])
        fun slots(look: (Int) -> TextureAtlasSprite?) = List(cut.columns * cut.rows) {
            val (row, column) = it / cut.columns to it % cut.columns
            look(levels.getOrElse(it) { NONE })?.let { shown -> part(face, shown, cut.across(column), cut.down(row), cut.across(column + 1), cut.down(row + 1)) }
        }.filterNotNull()
        if (layer[1] != "emissive") return slots { if (it == NONE) null else face.sprite }
        // Charge only runs along the copper bar when there is some.
        return slots { if (it == NONE) none else picture("${buffer}_$it") } + part(face, if (levels.any { it > 0 }) face.sprite else none, 0, BELOW, 64, 64)
    }

    /** What lies between these pixels of a face that shows a whole picture, with the same part of another picture. */
    fun part(face: BakedQuad, picture: TextureAtlasSprite, left: Int, top: Int, right: Int, bottom: Int): BakedQuad {
        val old = face.vertices
        val corners = old.clone()
        fun number(i: Int) = Float.fromBits(old[i])
        fun isRight(i: Int) = face.sprite.getUOffset(number(i + IQuadTransformer.UV0)) > 8
        fun isLow(i: Int) = face.sprite.getVOffset(number(i + IQuadTransformer.UV0 + 1)) > 8
        val all = old.indices step IQuadTransformer.STRIDE
        for (i in all) {
            val u = if (isRight(i)) right else left
            val v = if (isLow(i)) bottom else top
            for (axis in 0..2) corners[i + axis] = all.map {
                number(it + axis) * (if (isRight(it)) u / 64f else 1 - u / 64f) * (if (isLow(it)) v / 64f else 1 - v / 64f)
            }.sum().toRawBits()
            corners[i + IQuadTransformer.UV0] = picture.getU((u / 4.0).coerceIn(.02, 15.98)).toRawBits()
            corners[i + IQuadTransformer.UV0 + 1] = picture.getV((v / 4.0).coerceIn(.02, 15.98)).toRawBits()
        }
        return BakedQuad(corners, face.tintIndex, face.direction, picture, face.isShade, face.hasAmbientOcclusion())
    }
}

/** A machine without room for what it makes shows boxes in its window (`stuck()` in machines.py of Greg Pictures). To GregTech it is only idle. */
object CompatGregtechFull {
    val IDLE = Regex("(block/.*/(?:overlay_(?:front|side|top)|projectors/[a-z]+))(_emissive)?")
    /** As bright as a running machine. */
    const val LIGHT = 11

    fun draw(faces: MutableList<BakedQuad>, data: ModelData) {
        if (faces.none { IDLE.matches(it.sprite.contents().name().path) } || CompatGregtechWatch.room.at(data) != OFF) return
        faces.replaceAll { face ->
            val name = face.sprite.contents().name()
            val (window, glow) = IDLE.matchEntire(name.path)?.destructured ?: return@replaceAll face
            // A single generator throws away everything but its power, so only that can be too much.
            val why = if (window.startsWith("block/generators/")) "waiting" else "full"
            show(face, "${name.namespace}:${window}_$why$glow")
        }
    }

    /** This face with another picture, which shines when it is a glowing one; the same face when the pack has no such picture. */
    fun show(face: BakedQuad, picture: String): BakedQuad {
        val shown = CompatGregtechPipes.blockPicture(picture) ?: return face
        return CompatGregtechBatteries.part(face, shown, 0, 0, 64, 64)
            .also { if (picture.endsWith("_emissive")) { QuadTransformers.settingEmissivity(LIGHT).processInPlace(it) } }
    }
}

/**
 * A generator stops whenever its own store is full and goes on as soon as a little of its power is taken, up to ten times a second, and each stop has a picture
 * of its own: the battery, the machine at rest, or boxes. So one that made power a moment ago looks as if it still runs, unless it is switched off.
 */
object CompatGregtechGenerators {
    val STOPPED = Regex("(block/(?:generators|multiblock/generator)/.+/overlay_(?:front|side|top))(_active|_waiting|)(_emissive)?")
    /** The fans on the roof of the higher tiers. */
    val ROOF = Regex("(block/casings/voltage/[a-z]+/top_machine)()()")
    /** How long it still looks as if it runs, in ticks. */
    const val AFTER = 60
    /** The server's tick in which each that is drawn last made power. */
    val ran = ConcurrentHashMap<GlobalPos, Int>()

    fun draw(faces: MutableList<BakedQuad>, data: ModelData) {
        if (faces.none { STOPPED.matches(it.sprite.contents().name().path) }) return
        val now = Minecraft.getInstance().singleplayerServer?.tickCount ?: return
        if (now - ran.getOrPut(CompatGregtechWatch.place(data) ?: return) { now - AFTER - 1 } >= AFTER) return
        faces.replaceAll { face ->
            val name = face.sprite.contents().name()
            val (window, state, glow) = (STOPPED.matchEntire(name.path) ?: ROOF.matchEntire(name.path))?.destructured ?: return@replaceAll face
            if (state == "_active") face else CompatGregtechFull.show(face, "${name.namespace}:${window}_active$glow")
        }
    }

    fun tick(server: MinecraftServer) {
        for ((at, last) in ran) {
            val level = server.getLevel(at.dimension())?.takeIf { it.isLoaded(at.pos()) } ?: continue
            val logic = ((level.getBlockEntity(at.pos()) as? IMachineBlockEntity)?.metaMachine as? IRecipeLogicMachine)?.recipeLogic
            when {
                logic == null -> ran.remove(at)
                logic.isWorking -> ran[at] = server.tickCount
                server.tickCount - last == AFTER -> CompatGregtechMultiblocks.Assembled.redraw(setOf(at.pos()))
            }
        }
    }
}

/** The glass in the side of a drum shows the fluid that is in it, as high as the drum is full. In the inventory it is the drum's size, as the pack draws it. */
object CompatGregtechDrums {
    /** The inside of the glass, as `drum` in tiers.py draws it, 64 by 64. */
    const val LEFT = 28
    const val RIGHT = 34
    const val BOTTOM = 42
    const val FULL = 21

    fun height(drum: DrumMachine) = if (drum.stored.isEmpty) 0 else (drum.stored.amount * FULL.toDouble() / drum.maxStoredFluids).roundToInt().coerceAtLeast(1)

    fun draw(faces: MutableList<BakedQuad>, data: ModelData) {
        val glass = faces.filter { it.sprite.contents().name().path.run { startsWith("block/storage/drums/") && endsWith("/side_glass") } }.ifEmpty { return }
        val (fluid, height) = CompatGregtechWatch.drums.at(data)?.takeIf { it.height > 0 } ?: return
        val stack = FluidStack(fluid, 1000)
        val look = IClientFluidTypeExtensions.of(fluid)
        val picture = CompatGregtechPipes.blockPicture(look.getStillTexture(stack)?.toString() ?: return) ?: return
        for (side in glass) {
            val face = CompatGregtechBatteries.part(side, picture, LEFT, BOTTOM - height, RIGHT, BOTTOM)
            QuadTransformers.applyingColor(look.getTintColor(stack) or (255 shl 24)).andThen(QuadTransformers.settingEmissivity(fluid.fluidType.lightLevel)).processInPlace(face)
            faces.add(BakedQuad(face.vertices, -1, face.direction, picture, face.isShade, face.hasAmbientOcclusion()))
        }
    }
}
