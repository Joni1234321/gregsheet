package com.gregsheet.compat
import com.gregsheet.core.*
import com.gregtechceu.gtceu.api.block.*
import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper
import com.gregtechceu.gtceu.api.data.chemical.material.properties.PropertyKey
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity
import com.gregtechceu.gtceu.common.blockentity.CableBlockEntity
import com.gregtechceu.gtceu.common.machine.electric.BatteryBufferMachine
import com.gregtechceu.gtceu.common.pipelike.cable.Insulation
import com.gregtechceu.gtceu.common.pipelike.fluidpipe.FluidPipeType
import com.gregtechceu.gtceu.common.pipelike.item.ItemPipeType
import com.mojang.blaze3d.vertex.PoseStack
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.block.model.*
import net.minecraft.client.renderer.texture.*
import net.minecraft.client.resources.model.*
import net.minecraft.core.*
import net.minecraft.server.MinecraftServer
import net.minecraft.util.*
import net.minecraft.world.inventory.InventoryMenu
import net.minecraft.world.item.*
import net.minecraft.world.level.*
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState
import net.minecraftforge.client.model.*
import net.minecraftforge.client.model.data.*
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
    fun reload() { looks.clear(); icons.clear() }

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
    fun picture(name: String): TextureAtlasSprite? = blockPicture("gregsheet:block/pipe/$name")
    fun blockPicture(name: String): TextureAtlasSprite? = Minecraft.getInstance().modelManager.getAtlas(InventoryMenu.BLOCK_ATLAS)
        .getSprite(id(name)!!).takeIf { it.contents().name() != MissingTextureAtlasSprite.getLocation() }

    /**
     * How much of its amps a cable or wire carries, as the line along it shows: brighter with more, glowing from about half, red when it is nearly full. At rest
     * a cable's line is dark and a wire has none. Each starts at that share of the amps.
     */
    enum class Load(val from: Double, val color: Int, val glow: Int) {
        IDLE(0.0, 0x555555, 0), LOW(Double.MIN_VALUE, 0x999999, 0), HALF(.4, 0xCCCCCC, 7), HIGH(.7, 0xFFFFFF, 15), FULL(.9, 0xEB3830, 15);
        /** A cable's line keeps the metal's colour, only darker or brighter. On a bare wire that would hardly show, so there it is yellow. Red is red on both. */
        fun on(line: BakedQuad, mark: Mark): BakedQuad {
            val metal = mark == Mark.LINE && this != FULL
            val strong = 255 shl 24 or color
            // Half as dark as on a cable: dark yellow is a muddy green.
            val shown = if (metal || this == FULL) strong else FastColor.ARGB32.multiply(FastColor.ARGB32.lerp(.5f, strong, -1), YELLOW)
            return BakedQuad(line.vertices.clone(), if (metal) line.tintIndex else -1, line.direction, line.sprite, line.isShade).also {
                QuadTransformers.applyingColor(shown).andThen(QuadTransformers.settingEmissivity(glow)).processInPlace(it)
            }
        }
    }

    /**
     * GregTech tells the client nothing about amps, so they come from the world's server, which runs in the same game: once a second, for the cables and wires
     * around the player. Only the parts of the world where a load changed are drawn again. On someone else's server they have their plain look.
     */
    object Loads {
        /** In chunks. */
        const val AROUND = 6
        /** For how many looks in a row it has carried less than its load says. */
        class Seen(val load: Load, val less: Int)
        /** The cables that carry something. */
        val seen = ConcurrentHashMap<BlockPos, Seen>()
        var world: ClientLevel? = null
        var ticks = 0
        /** What this costs, for `dev/check.ps1 cables`: looks, time spent looking, and parts of the world drawn again. */
        var looks = 0
        var nanos = 0L
        var redrawn = 0

        fun of(pos: BlockPos) = if (Minecraft.getInstance().hasSingleplayerServer()) seen[pos]?.load ?: Load.IDLE else null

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
                val used = HashMap<BlockPos, Double>()
                for (chunk in near.values) {
                    for (cable in chunk.blockEntities.values) {
                        if (cable is CableBlockEntity && cable.averageAmperage > 0) { used[cable.blockPos] = cable.averageAmperage / cable.maxAmperage }
                    }
                }
                nanos += System.nanoTime() - from
                looks++
                game.execute { if (world === level) { show(used, seen.keys.filter { ChunkPos(it) in near }) } }
            }
        }

        fun show(used: Map<BlockPos, Double>, before: List<BlockPos>) {
            val changed = HashSet<SectionPos>()
            for (pos in used.keys + before) {
                val old = seen[pos]
                val now = next(old, used[pos] ?: 0.0)
                if (now == null) { seen.remove(pos) }
                else { seen[pos] = now }
                if (now?.load != old?.load) { changed.add(SectionPos.of(pos)) }
            }
            changed.forEach { Minecraft.getInstance().levelRenderer.setSectionDirty(it.x, it.y, it.z) }
            redrawn += changed.size
        }

        /** More shows at once, less only after five looks in a row: machines take their power in bursts, and each change has a part of the world drawn again. */
        fun next(old: Seen?, used: Double): Seen? {
            val load = Load.entries.last { used >= it.from }
            return when {
                old != null && load < old.load && old.less < 4 -> Seen(old.load, old.less + 1)
                load == Load.IDLE -> null
                else -> Seen(load, 0)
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
        /** The line lies on the first of a cable's cords, which pack.py draws. */
        val line = (low + if (pixels == 12 || pixels == 20) 1f else 1.5f).let { it..it + if (pixels < 20) 1f else 1.5f }
        val ring = if (pixels < 14) .5f else 1f
        val middles = ConcurrentHashMap<Pair<Int, Load?>, List<BakedQuad>>()
        val arms = ConcurrentHashMap<Triple<Direction, Toggle, Load?>, List<BakedQuad>>()
        val ends = ConcurrentHashMap<Direction, List<BakedQuad>>()

        /** The middle of a block: goes on like the pipe when it is straight, and is a joint with a small light where it turns, branches or stops. */
        fun middle(connections: Int, load: Load?) = middles.computeIfAbsent(connections to load) {
            val axis = straight(connections)
            Direction.values().filter { face -> connections shr face.ordinal and 1 == 0 }
                .flatMap { face -> if (axis == null || face.axis == axis) joint(face, load) else run(face, axis, low..high, load) }
        }

        fun arm(to: Direction, ringed: Toggle, load: Load?) =
            arms.computeIfAbsent(Triple(to, ringed, load)) { sides(to.axis).flatMap { face -> arm(face, to, ringed, load) } }

        fun arm(face: Direction, to: Direction, ringed: Toggle, load: Load?): List<BakedQuad> {
            val up = to.axisDirection == Direction.AxisDirection.POSITIVE
            if (ringed == OFF) return run(face, to.axis, if (up) high..16f else 0f..low, load)
            return run(face, to.axis, if (up) high..16 - ring else ring..low) + ring(face, to.axis, if (up) 16 - ring..16f else 0f..ring)
        }

        fun end(to: Direction) = ends.computeIfAbsent(to) { val (a, b) = across(to); listOf(tile(to, a, low..high, b, low..high, edge(to, 0f), end!!, 1)) }

        /** The picture in an inventory: a whole block of straight pipe. */
        val icon by lazy {
            sides(Direction.Axis.Z).flatMap {
                if (mark != Mark.RING) run(it, Direction.Axis.Z, 0f..16f)
                else run(it, Direction.Axis.Z, ring..16 - ring) + ring(it, Direction.Axis.Z, 0f..ring) + ring(it, Direction.Axis.Z, 16 - ring..16f)
            } + end(Direction.NORTH) + end(Direction.SOUTH)
        }

        fun run(face: Direction, axis: Direction.Axis, along: Span, load: Load? = null): List<BakedQuad> {
            // The arm of the thickest pipes is only as long as its ring.
            if (along.start >= along.endInclusive) return listOf()
            val across = Direction.Axis.values().first { it != axis && it != face.axis }
            fun strip(over: Span, picture: TextureAtlasSprite?, tint: Int) = tile(face, across, over, axis, along, edge(face, low), picture!!, tint)
            val lit = when {
                mark == Mark.LINE -> line
                load != null -> if (pixels < 18) 7.5f..8.5f else 7.25f..8.75f
                else -> return listOf(strip(low..high, side, 0))
            }
            return listOf(strip(low..lit.start, side, 0), strip(lit, light, 1).let { load?.on(it, mark) ?: it }, strip(lit.endInclusive..high, side, 0))
        }

        fun ring(face: Direction, axis: Direction.Axis, along: Span) =
            tile(face, Direction.Axis.values().first { it != axis && it != face.axis }, low..high, axis, along, edge(face, low), light!!, -1, 0f..16f, 7f..9f)

        /** The light lies a little deeper, behind a hole in the joint's picture. */
        fun joint(face: Direction, load: Load?): List<BakedQuad> {
            val (a, b) = across(face)
            val hole = 8 - pixels * .13f..8 + pixels * .13f
            return listOf(tile(face, a, low..high, b, low..high, edge(face, low), joint!!, 0),
                tile(face, a, hole, b, hole, edge(face, low + .2f), light!!, lightTint, 7f..9f, 7f..9f).let { load?.on(it, mark) ?: it })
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
            val load = if (look.mark == Mark.RING) null else data.get(POS)?.let(Loads::of)?.takeIf { look.mark == Mark.LINE || it != Load.IDLE }
            if (to == null) return if (cull == null) look.middle(connections, load) else listOf()
            if (cull != null && cull != to) return listOf()
            val goesOn = data.get(POS)?.let { data.get(LEVEL)?.getBlockState(it.relative(to))?.block } == state.block
            return when {
                cull == null -> look.arm(to, toggle(look.mark == Mark.RING && (!goesOn || straight(connections) == null)), load)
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
 * The window of a battery buffer in Greg Pictures shows the batteries that are really in it and how full each is. Only the machine on the server knows, which
 * runs in the same game: every buffer that is drawn is looked at once a second, and drawn again only when a battery went in, out or to another level
 * (`MixinBatteryBuffers`). On someone else's server the batteries light up in turn, as the pack draws them.
 */
object CompatGregtechBatteries {
    const val NONE = -1
    /** By slot: NONE, 0 for an empty battery, or 1 to 4 for each quarter it holds. No slots until the first look. */
    val levels = ConcurrentHashMap<GlobalPos, List<Int>>()

    fun level(charge: Double, most: Double) = if (charge <= 0) 0 else 1 + (charge * 4 / most).toInt().coerceAtMost(3)
    fun level(stack: ItemStack): Int {
        if (stack.isEmpty) return NONE
        GTCapabilityHelper.getElectricItem(stack)?.let { return level(it.charge.toDouble(), it.maxCharge.toDouble()) }
        return GTCapabilityHelper.getForgeEnergyItem(stack)?.let { level(it.energyStored.toDouble(), it.maxEnergyStored.toDouble()) } ?: 0
    }

    fun tick(server: MinecraftServer) {
        for ((at, old) in levels) {
            if (old.isNotEmpty() && server.tickCount % 20 != 0) continue
            val level = server.getLevel(at.dimension())?.takeIf { it.isLoaded(at.pos()) } ?: continue
            val buffer = (level.getBlockEntity(at.pos()) as? IMachineBlockEntity)?.metaMachine as? BatteryBufferMachine
            val now = buffer?.let { List(it.inventorySize) { slot -> level(it.batteryInventory.getStackInSlot(slot)) } }
            when (now) {
                old -> {}
                null -> levels.remove(at)
                else -> {
                    levels[at] = now
                    CompatGregtechMultiblocks.Assembled.redraw(setOf(at.pos()))
                }
            }
        }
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
        if (faces.none { it.sprite.contents().name().path.startsWith(PICTURE) }) return
        val game = Minecraft.getInstance()
        val level = data.get(CompatGregtechPipes.LEVEL)
        // A level that is not the player's is a preview.
        if (!game.hasSingleplayerServer() || level is Level && level !== game.level) return
        val at = GlobalPos.of(game.level?.dimension() ?: return, data.get(CompatGregtechPipes.POS)?.immutable() ?: return)
        val seen = levels.getOrPut(at) { listOf() }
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
