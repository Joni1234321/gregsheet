package com.gregsheet.compat
import com.gregsheet.core.*
import com.gregtechceu.gtceu.api.block.*
import com.gregtechceu.gtceu.api.data.chemical.material.properties.PropertyKey
import com.gregtechceu.gtceu.common.pipelike.cable.Insulation
import com.gregtechceu.gtceu.common.pipelike.fluidpipe.FluidPipeType
import com.gregtechceu.gtceu.common.pipelike.item.ItemPipeType
import com.mojang.blaze3d.vertex.PoseStack
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.block.model.*
import net.minecraft.client.renderer.texture.*
import net.minecraft.client.resources.model.*
import net.minecraft.core.*
import net.minecraft.util.RandomSource
import net.minecraft.world.inventory.InventoryMenu
import net.minecraft.world.item.*
import net.minecraft.world.level.BlockAndTintGetter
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
    fun picture(name: String): TextureAtlasSprite? = Minecraft.getInstance().modelManager.getAtlas(InventoryMenu.BLOCK_ATLAS)
        .getSprite(id("gregsheet:block/pipe/$name")!!).takeIf { it.contents().name() != MissingTextureAtlasSprite.getLocation() }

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
        val middles = ConcurrentHashMap<Int, List<BakedQuad>>()
        val arms = ConcurrentHashMap<Pair<Direction, Toggle>, List<BakedQuad>>()
        val ends = ConcurrentHashMap<Direction, List<BakedQuad>>()

        /** The middle of a block: goes on like the pipe when it is straight, and is a joint with a small light where it turns, branches or stops. */
        fun middle(connections: Int) = middles.computeIfAbsent(connections) {
            val axis = straight(it)
            Direction.values().filter { face -> it shr face.ordinal and 1 == 0 }
                .flatMap { face -> if (axis == null || face.axis == axis) joint(face) else run(face, axis, low..high) }
        }

        fun arm(to: Direction, ringed: Toggle) = arms.computeIfAbsent(to to ringed) { sides(to.axis).flatMap { face -> arm(face, to, ringed) } }

        fun arm(face: Direction, to: Direction, ringed: Toggle): List<BakedQuad> {
            val up = to.axisDirection == Direction.AxisDirection.POSITIVE
            if (ringed == OFF) return run(face, to.axis, if (up) high..16f else 0f..low)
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

        fun run(face: Direction, axis: Direction.Axis, along: Span): List<BakedQuad> {
            // The arm of the thickest pipes is only as long as its ring.
            if (along.start >= along.endInclusive) return listOf()
            val across = Direction.Axis.values().first { it != axis && it != face.axis }
            fun strip(over: Span, picture: TextureAtlasSprite?, tint: Int) = tile(face, across, over, axis, along, edge(face, low), picture!!, tint)
            return if (mark != Mark.LINE) listOf(strip(low..high, side, 0))
            else listOf(strip(low..line.start, side, 0), strip(line, light, 1), strip(line.endInclusive..high, side, 0))
        }

        fun ring(face: Direction, axis: Direction.Axis, along: Span) =
            tile(face, Direction.Axis.values().first { it != axis && it != face.axis }, low..high, axis, along, edge(face, low), light!!, -1, 0f..16f, 7f..9f)

        /** The light lies a little deeper, behind a hole in the joint's picture. */
        fun joint(face: Direction): List<BakedQuad> {
            val (a, b) = across(face)
            val hole = 8 - pixels * .13f..8 + pixels * .13f
            return listOf(tile(face, a, low..high, b, low..high, edge(face, low), joint!!, 0),
                tile(face, a, hole, b, hole, edge(face, low + .2f), light!!, lightTint, 7f..9f, 7f..9f))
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
            if (to == null) return if (cull == null) look.middle(connections) else listOf()
            if (cull != null && cull != to) return listOf()
            val goesOn = data.get(POS)?.let { data.get(LEVEL)?.getBlockState(it.relative(to))?.block } == state.block
            return when {
                cull == null -> look.arm(to, toggle(look.mark == Mark.RING && (!goesOn || straight(connections) == null)))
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
