package com.gregsheet.client
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.compat.*
import com.gregsheet.core.*
import com.gregsheet.viewer.*
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.*
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.*
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.renderer.*
import net.minecraft.client.renderer.texture.*
import net.minecraft.network.chat.*
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.*
import net.minecraft.world.level.material.*
import org.joml.Matrix4f
import org.lwjgl.opengl.GL11
/**
 * One drawing of the board: what it is drawn on, the mouse in GUI pixels and (cx, cy) in board units, and the part of the board in view. The values from zoom
 * on are the screen's own, except in an image export.
 */
open class BoardFrame(val graphics: GuiGraphics, val screen: ClientGuiScreen, val mouseX: Int, val mouseY: Int, val zoom: Double = screen.zoom,
    val left: Double = -screen.panX / zoom - 100, val top: Double = -screen.panY / zoom - 100, val right: Double = (screen.width - screen.panX) / zoom + 100,
    val bottom: Double = (screen.height - screen.panY) / zoom + 100, val graph: CoreModelGraph = screen.graph,
    val cardOf: (CoreModelNode) -> ClientGuiCard? = screen::findWidgetForNode) {
    val cx = screen.toCanvasX(mouseX.toDouble())
    val cy = screen.toCanvasY(mouseY.toDouble())
    fun shows(b: Box) = b.x + b.width >= left && b.x <= right && b.y + b.height >= top && b.y <= bottom
    fun shows(card: ClientGuiCard) = card.node.let { it.posX + it.cardWidth >= left && it.posX <= right && it.posY + card.height >= top && it.posY <= bottom }
}

object ClientRender {
    /** Starts a batch of coloured quads drawn straight to the tesselator. */
    fun beginQuads(graphics: GuiGraphics) = begin(graphics, DefaultVertexFormat.POSITION_COLOR, GameRenderer::getPositionColorShader)

    /** The same for pieces of the game's one big picture of all blocks and items. */
    fun beginSprites(graphics: GuiGraphics): BufferBuilder {
        RenderSystem.setShaderTexture(0, net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS)
        return begin(graphics, DefaultVertexFormat.POSITION_COLOR_TEX, GameRenderer::getPositionColorTexShader)
    }

    fun begin(graphics: GuiGraphics, format: VertexFormat, shader: () -> ShaderInstance?): BufferBuilder {
        graphics.flush()
        RenderSystem.enableBlend()
        RenderSystem.defaultBlendFunc()
        RenderSystem.disableCull()
        RenderSystem.disableDepthTest()
        RenderSystem.setShader(shader)
        return Tesselator.getInstance().builder.also { it.begin(VertexFormat.Mode.QUADS, format) }
    }

    fun endQuads() {
        Tesselator.getInstance().end()
        RenderSystem.enableCull()
        RenderSystem.disableBlend()
    }

    fun quad(buffer: BufferBuilder, pose: Matrix4f, x0: Float, y0: Float, x1: Float, y1: Float, r: Float, g: Float, b: Float, a: Float) {
        buffer.vertex(pose, x0, y0, 0.0f).color(r, g, b, a).endVertex()
        buffer.vertex(pose, x1, y0, 0.0f).color(r, g, b, a).endVertex()
        buffer.vertex(pose, x1, y1, 0.0f).color(r, g, b, a).endVertex()
        buffer.vertex(pose, x0, y1, 0.0f).color(r, g, b, a).endVertex()
    }

    /**
     * Draws the cards, each over the ones before it. A picture and its formula stand up to 200 in front of their card, so before a card that lies on one
     * already drawn the depth is cleared, or they would show through it. 12: the shared tag and a junction's time hang that far under a card.
     */
    fun renderCards(graphics: GuiGraphics, cards: List<ClientGuiCard>, mouseX: Int, mouseY: Int) {
        val drawn = ArrayList<Box>()
        for (card in cards) {
            val box = card.layoutBounds.cardBounds
            val reach = box.grow(12)
            if (drawn.any(reach::overlaps)) {
                graphics.clearDepth()
                drawn.clear()
            }
            drawn.add(box)
            RenderSystem.enableDepthTest()
            RenderSystem.depthFunc(GL11.GL_LEQUAL)
            graphics.layer(1f) { card.render(graphics, mouseX, mouseY) }
        }
    }

    /** Draws the board: wires, then cards with selected cards on top. */
    class Canvas {
        fun renderCanvasScene(f: BoardFrame) {
            val graphics = f.graphics
            val screen = f.screen
            RenderSystem.enableDepthTest()
            RenderSystem.depthFunc(GL11.GL_LEQUAL)
            graphics.pose().pushPose()
            val px = ClientGui.pixels(graphics)
            graphics.pose().translate((Math.round(screen.panX * px) / px).toFloat(), (Math.round(screen.panY * px) / px).toFloat(), 0.0f)
            graphics.pose().scale(f.zoom.toFloat(), f.zoom.toFloat(), 1.0f)
            val showDebug = CoreStorage.isShowDebugInfo
            if (showDebug) { ClientGui.Profiler.startSection("Wires") }
            screen.wireRenderer.renderWires(f)
            if (showDebug) { ClientGui.Profiler.startSection("Nodes") }
            val (selected, others) = screen.nodeWidgets.filter { f.shows(it) }.partition { screen.selectionModel.isSelected(it.node.id) }
            renderCards(graphics, others + selected, f.cx.toInt(), f.cy.toInt())
            graphics.flush()
            RenderSystem.disableDepthTest()
            val quickAdd = screen.canvasHandler.ctx.quickAdd
            quickAdd.checkMarkerCursorDistance(f.cx, f.cy)
            if (quickAdd.hasQuickAddMarker()) { Hud.renderQuickAddMarker(f, quickAdd) }
            graphics.layer(20f) {
                renderTakers(f)
                screen.canvasHandler.renderMarquee(graphics)
            }
            graphics.pose().popPose()
            graphics.clearDepth()
        }

        /**
         * While a wire is held: a soft breathing outline round every card that takes it and round each slot that does; the slot it would go to now is steady
         * and brighter.
         */
        fun renderTakers(f: BoardFrame) {
            val wires = f.screen.canvasHandler.ctx.wires
            if (wires.wireStartNode == null || wires.takers.isEmpty()) return
            val breath = 0.65f + 0.35f * Math.sin(System.currentTimeMillis() / 1000.0 * Math.PI * 1.4).toFloat()
            val target = wires.target(f.cx, f.cy)
            for (card in wires.takerCards) {
                val b = card.layoutBounds.cardBounds
                if (f.shows(b)) { glow(f.graphics, b.grow(1), 0.55f * breath, 0) }
            }
            for (t in wires.takers) {
                val s = t.card.layoutBounds.findPort(wires.targetSide(), t.index)?.slotBounds ?: continue
                if (!f.shows(s)) continue
                val there = t == target
                glow(f.graphics, s, if (there) 1.0f else breath, if (there) 70 else 30)
            }
        }

        /** An outline in the accept colour with three fading rings outside it, and a fill when fillAlpha is above 0. */
        fun glow(graphics: GuiGraphics, b: Box, strength: Float, fillAlpha: Int) {
            if (fillAlpha > 0) { graphics.fill(b, Theme.alpha(Theme.POWER, (fillAlpha * strength).toInt())) }
            graphics.outline(b, Theme.alpha(Theme.POWER, (230 * strength).toInt()))
            for (i in 1..3) { graphics.outline(b.grow(i), Theme.alpha(Theme.POWER, (90 * strength * (4 - i) / 4).toInt())) }
        }
    }

    /** Render-thread-local presentation override; never changes the live board or its selection. */
    class ExportScope : AutoCloseable {
        val previous = toggle(ACTIVE.get())
        init { ACTIVE.set(true) }

        override fun close() {
            if (previous == ON) { ACTIVE.set(true) }
            else { ACTIVE.remove() }
        }

        companion object {
            val ACTIVE: ThreadLocal<Boolean> = ThreadLocal.withInitial { false }
            val isActive: Boolean get() = ACTIVE.get()
        }
    }

    /** Pulse timing: fast recipes are batched into one dot, buffers charge, and slow machines slow their dots. */
    object Particles {
        const val BASE_TRAVEL_PERIOD_MS = 1600.0
        val BATCH_MULTIPLIER_CACHE = ConcurrentHashMap<String, Int>()
        fun clearCache() { BATCH_MULTIPLIER_CACHE.clear() }
        fun getBatchMultiplier(node: CoreModelNode): Int = BATCH_MULTIPLIER_CACHE.computeIfAbsent(node.id) {
            node.role.effectiveDurationSeconds.let { if (it <= EPS || it >= 1.0) 1 else Math.ceil(1.0 / it).toInt() }
        }
        fun computeBufferAnimationPeriodMs(chargeDurationSec: Double) = if (chargeDurationSec <= EPS) BASE_TRAVEL_PERIOD_MS.toFloat()
            else Math.max(1000.0, chargeDurationSec * 1000.0).toFloat()
        fun computeDeratedTravelPeriodMs(machineEfficiency: Float) = (BASE_TRAVEL_PERIOD_MS / clamp(machineEfficiency, 0.05f, 1.0f)).toFloat()
    }

    /** Uniform grid over the wires so hover tests only check nearby ones. */
    class WireIndex {
        val grid = HashMap<Long, MutableList<Wires.Wire>>()
        fun clear() { grid.clear() }

        fun insert(wire: Wires.Wire) {
            val box = wire.box
            for (cx in cell(box[0].toDouble())..cell(box[2].toDouble())) {
                for (cy in cell(box[1].toDouble())..cell(box[3].toDouble())) { grid.computeIfAbsent(key(cx, cy)) { ArrayList() }.add(wire) }
            }
        }

        fun queryCandidates(mouseX: Double, mouseY: Double, radius: Double): Collection<Wires.Wire> {
            val candidates = LinkedHashSet<Wires.Wire>()
            for (cx in cell(mouseX - radius)..cell(mouseX + radius)) {
                for (cy in cell(mouseY - radius)..cell(mouseY + radius)) { grid[key(cx, cy)]?.let { candidates.addAll(it) } }
            }
            return candidates
        }

        companion object {
            const val CELL_SIZE = 128
            fun key(cx: Int, cy: Int) = (cx.toLong() shl 32) or (cy.toLong() and 0xFFFFFFFFL)
            fun cell(v: Double) = Math.floor(v / CELL_SIZE).toInt()
        }
    }

    /** Draws item and fluid icons, caching the sprite lookups. */
    object Ingredients {
        data class CachedFluid(val sprite: TextureAtlasSprite, val r: Float, val g: Float, val b: Float, val a: Float)
        data class CachedItem(val itemStack: ItemStack, val sprite: TextureAtlasSprite?, val r: Float, val g: Float, val b: Float, val a: Float)
        val FLUID_STACK_CACHE = ConcurrentHashMap<Fluid, net.minecraftforge.fluids.FluidStack>()
        val FLUID_RENDER_CACHE = ConcurrentHashMap<ResourceLocation, CachedFluid?>()
        val ITEM_RENDER_CACHE = ConcurrentHashMap<ResourceLocation, CachedItem?>()
        val PROGRAMMED_CIRCUIT_STACK_CACHE = ConcurrentHashMap<Int, ItemStack>()
        val INT_CIRCUIT_STACK_METHOD: Method? = attempt { Class.forName("com.gregtechceu.gtceu.common.item.IntCircuitBehaviour").getMethod("stack",
            Int::class.javaPrimitiveType).also { it.isAccessible = true } }

        fun getProgrammedCircuitStack(circuit: Int): ItemStack {
            if (circuit < 0) return ItemStack.EMPTY
            return PROGRAMMED_CIRCUIT_STACK_CACHE.computeIfAbsent(circuit) { c ->
                attempt {
                    (INT_CIRCUIT_STACK_METHOD?.invoke(null, c) as? ItemStack)?.takeIf { !it.isEmpty }?.let { return@computeIfAbsent it }
                }
                ItemStack(item(id("gtceu:programmed_circuit"))?.takeIf { it !== Items.AIR } ?: Items.REPEATER).also {
                    it.orCreateTag.putInt("Configuration", c)
                }
            }
        }

        /** With its chemical formula on it (Formulas under Inventory in Settings), for pop-ups and lists. An amount under it leaves the top [high] pixels. */
        fun render(graphics: GuiGraphics, stack: Stack, x: Int, y: Int, high: Float = 16f) {
            plain(graphics, stack, x, y)
            ClientFormulas.onScreen(graphics, stack, x, y, if (stack.isFluid || ITEM_RENDER_CACHE[stack.id ?: return]?.sprite != null) 1f else 200f, high)
        }

        /** Without a formula: the board's cards write theirs themselves, and the icon of a page or module is only a sign. */
        fun plain(graphics: GuiGraphics, stack: Stack, x: Int, y: Int) {
            attempt {
                // A fluid is a solid square, so it sits 1px in to leave the slot frame showing, as an item's transparent edge does.
                if (if (stack.isFluid) renderFluid(graphics, stack.id, x + 1, y + 1, 14) else renderItem(graphics, stack.id, x, y)) { return }
                if (ModCompat.isEmiLoaded()) { attempt { if (EmiRenderHelper.renderEmi(graphics, stack, x, y)) { return } } }
                if (stack.isFluid) { graphics.fill(x + 1, y + 1, x + 15, y + 15, Theme.WIRE_FLUID) }
                else { graphics.fill(x, y, x + 16, y + 16, Theme.WIRE_ITEM) }
            }
        }

        fun renderItem(graphics: GuiGraphics, id: ResourceLocation?, x: Int, y: Int): Boolean {
            val cached = ITEM_RENDER_CACHE.computeIfAbsent(id ?: return false) { computeItem(it) } ?: return false
            if (cached.sprite != null) { graphics.blit(x, y, 0, 16, 16, cached.sprite, cached.r, cached.g, cached.b, cached.a) }
            else { graphics.renderItem(cached.itemStack, x, y) }
            return true
        }

        /** The colour its picture looks like: the middle of all its pixels. Null when it is no flat picture in one tint. */
        fun color(stack: Stack): Int? {
            val id = stack.id ?: return null
            val (sprite, tint) = (if (stack.isFluid) FLUID_RENDER_CACHE.computeIfAbsent(id) { computeFluid(it) }?.let { it.sprite to floatArrayOf(it.r, it.g, it.b) }
                else ITEM_RENDER_CACHE.computeIfAbsent(id) { computeItem(it) }?.let { it.sprite to floatArrayOf(it.r, it.g, it.b) }) ?: return null
            val size = sprite?.contents() ?: return null
            // Minecraft keeps a pixel as alpha, blue, green, red. The pixels can already be thrown away ("Image is not allocated", which crashed an inventory).
            val all = attempt { (0 until size.width() * size.height()).map { sprite.getPixelRGBA(0, it % size.width(), it / size.width()) } } ?: return null
            val pixels = all.filter { it ushr 24 > 127 }
            return if (pixels.isEmpty()) null
                else (0..2).fold(0) { color, i -> (color shl 8) or (pixels.sumOf { it shr (i * 8) and 0xFF } / pixels.size * tint[i]).toInt() }
        }

        fun renderItemStack(graphics: GuiGraphics, stack: ItemStack?, x: Int, y: Int): Boolean {
            if (stack == null || stack.isEmpty) return false
            if (!stack.hasTag()) { keyOf(stack.item)?.let { return renderItem(graphics, it, x, y) } }
            graphics.renderItem(stack, x, y)
            return true
        }

        /** A card's machine. While it works its picture moves and glows; one that has stopped stands still. */
        fun renderMachine(graphics: GuiGraphics, stack: ItemStack, x: Int, y: Int, working: Toggle) {
            val model = (if (working == ON && ModCompat.isGTLoaded()) CompatGregtechGui.Working.of(stack) else null)
                ?: return renderItemStack(graphics, stack, x, y).let {}
            // As the game draws an item in a slot, which takes no other model.
            graphics.at(x + 8, y + 8, 1f, 150f) {
                graphics.pose().mulPoseMatrix(Matrix4f().scaling(16f, -16f, 16f))
                Minecraft.getInstance().itemRenderer.render(stack, ItemDisplayContext.GUI, false, graphics.pose(), graphics.bufferSource(), LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, model)
                graphics.flush()
            }
        }

        /** Flat single-layer items are drawn as a tinted sprite, which is much cheaper than a full item render. */
        fun computeItem(id: ResourceLocation): CachedItem? {
            try {
                val item = item(id)?.takeIf { it !== Items.AIR } ?: block(id)?.asItem()?.takeIf { it !== Items.AIR } ?: return null
                val stack = ItemStack(item)
                val mc = Minecraft.getInstance()
                val model = mc.itemRenderer.getModel(stack, null, null, 0)
                val sprite = if (model == null || model.isGui3d || model.isCustomRenderer) null
                    else model.getParticleIcon(net.minecraftforge.client.model.data.ModelData.EMPTY)
                if (sprite == null
                    || hasMultipleTintLayers(model.getQuads(null, null, net.minecraft.util.RandomSource.create(42), net.minecraftforge.client.model.data.ModelData.EMPTY, null))) {
                    return CachedItem(stack, null, 1.0f, 1.0f, 1.0f, 1.0f)
                }
                val tint = mc.itemColors.getColor(stack, 0)
                if (tint == -1) { return CachedItem(stack, sprite, 1.0f, 1.0f, 1.0f, 1.0f) }
                return CachedItem(stack, sprite, ((tint shr 16) and 0xFF) / 255.0f, ((tint shr 8) and 0xFF) / 255.0f, (tint and 0xFF) / 255.0f,
                    Math.max(0.01f, ((tint shr 24) and 0xFF) / 255.0f))
            } catch (ignored: Throwable) { return null }
        }

        fun hasMultipleTintLayers(quads: List<net.minecraft.client.renderer.block.model.BakedQuad>?) =
            quads != null && quads.any { it.isTinted && it.tintIndex > 0 }

        fun renderFluid(graphics: GuiGraphics, id: ResourceLocation?, x: Int, y: Int, size: Int): Boolean {
            val cached = FLUID_RENDER_CACHE.computeIfAbsent(id ?: return false) { computeFluid(it) } ?: return false
            graphics.blit(x, y, 0, size, size, cached.sprite, cached.r, cached.g, cached.b, cached.a)
            return true
        }

        fun resolveFluid(id: ResourceLocation): Fluid? {
            fluid(id)?.takeIf { it !== Fluids.EMPTY }?.let { return it }
            for (ns in arrayOf("gtceu", "start_core", "gtceu_start")) { fluid(id(ns + ":" + id.path))?.takeIf { it !== Fluids.EMPTY }?.let { return it } }
            return null
        }

        fun computeFluid(id: ResourceLocation): CachedFluid? {
            try {
                val fluid = resolveFluid(id) ?: return null
                val ext = net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions.of(fluid)
                val fs = FLUID_STACK_CACHE.computeIfAbsent(fluid) { net.minecraftforge.fluids.FluidStack(it, 1000) }
                val stillTexture = ext.getStillTexture(fs) ?: ext.stillTexture ?: return null
                val sprite = Minecraft.getInstance().getTextureAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS).apply(stillTexture) ?: return null
                var tint = ext.getTintColor(fs)
                if ((tint == -1 || tint == 0) && ext.tintColor != 0) { tint = ext.tintColor }
                return CachedFluid(sprite, ((tint shr 16) and 0xFF) / 255.0f, ((tint shr 8) and 0xFF) / 255.0f, (tint and 0xFF) / 255.0f,
                    Math.max(0.01f, ((tint shr 24) and 0xFF) / 255.0f))
            } catch (ignored: Throwable) { return null }
        }

        object EmiRenderHelper {
            fun renderEmi(graphics: GuiGraphics, stack: Stack, x: Int, y: Int): Boolean {
                val emiStack = ViewerEmi.Stacks.toEmiStack(stack)
                if (emiStack.isEmpty) return false
                emiStack.render(graphics, x, y, 0f, dev.emi.emi.api.stack.EmiIngredient.RENDER_ICON)
                return true
            }
        }
    }

    /** Grid dots, empty-board watermark, the quick-add marker and the loading card. */
    object Hud {
        /** The ways to start on an empty page. */
        enum class EmptyRow(val key: String) { SEARCH("gui.gregsheet.empty.search"), TUTORIAL("gui.gregsheet.empty.tutorial") }
        const val EMPTY_ROW_H = 18
        data class LoadingTask(val title: String, val percent: Int, val indeterminate: Toggle, val statusText: String, val subtitle: String)

        fun renderGridBackground(graphics: GuiGraphics, screen: ClientGuiScreen) {
            val zoom = screen.zoom
            val baseGridSize = CoreStorage.settings.gridSnapSize.let { if (it <= 0) 16 else it }
            var visualStep = baseGridSize
            while (visualStep * zoom < 36.0) { visualStep *= 2 }
            val startX = Math.floor(screen.toCanvasX(0.0) / visualStep).toLong() * visualStep
            val endX = Math.ceil(screen.toCanvasX(screen.width.toDouble()) / visualStep).toLong() * visualStep
            val startY = Math.floor(screen.toCanvasY(0.0) / visualStep).toLong() * visualStep
            val endY = Math.ceil(screen.toCanvasY(screen.height.toDouble()) / visualStep).toLong() * visualStep
            val pose = graphics.pose().last().pose()
            val buffer = beginQuads(graphics)
            val major = baseGridSize * 4
            for (cx in startX..endX step visualStep.toLong()) {
                val sx = (cx * zoom + screen.panX).toFloat()
                if (sx < -2 || sx > screen.width + 2) continue
                for (cy in startY..endY step visualStep.toLong()) {
                    val sy = (cy * zoom + screen.panY).toFloat()
                    if (sy < -2 || sy > screen.height + 2) continue
                    val majorDot = cx % major == 0L && cy % major == 0L
                    val size = if (majorDot) 1.5f else 1.0f
                    quad(buffer, pose, sx, sy, sx + size, sy + size, 0.85f, 0.85f, 0.92f, (if (majorDot) 0x22 else 0x14) / 255.0f)
                }
            }
            endQuads()
        }

        /** The board of a module's page has a frame in the module colour, so it never looks like an ordinary page. */
        fun renderModuleFrame(graphics: GuiGraphics, board: Box) {
            graphics.layer(290.0f) { for (i in 0..1) { graphics.outline(board.grow(-i), Theme.MODULE) } }
        }

        fun emptyStartWidth(): Int {
            var w = 150
            for (row in EmptyRow.entries) { w = Math.max(w, font.width(Component.translatable(row.key)) + 20) }
            return w
        }

        /** Which start row of an empty page is under the mouse, or null. */
        fun emptyStartRowAt(canvasLeft: Int, width: Int, height: Int, mouseX: Double, mouseY: Double): EmptyRow? {
            val w = emptyStartWidth()
            val x = (canvasLeft + width - w) / 2
            val row = Math.floor((mouseY - height / 2.0) / EMPTY_ROW_H).toInt()
            return if (mouseX >= x && mouseX <= x + w && row >= 0 && row < EmptyRow.entries.size) EmptyRow.entries[row] else null
        }

        /** An empty page shows two ways to start instead of a blank board. */
        fun renderEmptyStart(graphics: GuiGraphics, canvasLeft: Int, width: Int, height: Int, mouseX: Int, mouseY: Int) {
            val w = emptyStartWidth()
            val x = (canvasLeft + width - w) / 2
            val y = height / 2
            val title = tr("empty.title")
            graphics.drawString(font, title, x + (w - font.width(title)) / 2, y - 16, Theme.MUTED, false)
            val hovered = emptyStartRowAt(canvasLeft, width, height, mouseX.toDouble(), mouseY.toDouble())
            for (row in EmptyRow.entries) {
                val rowY = y + row.ordinal * EMPTY_ROW_H
                graphics.fill(x, rowY, x + w, rowY + EMPTY_ROW_H - 2, if (row == hovered) Theme.ROW_HOVER else Theme.PANEL)
                graphics.renderOutline(x, rowY, w, EMPTY_ROW_H - 2, if (row == hovered) Theme.HOVER_LINE else Theme.LINE)
                graphics.drawString(font, Component.translatable(row.key), x + 10, rowY + 4, if (row == hovered) Theme.TEXT else Theme.MUTED, false)
            }
            val hint = tr("empty.hint")
            graphics.drawString(font, hint, x + (w - font.width(hint)) / 2, y + EmptyRow.entries.size * EMPTY_ROW_H + 6, Theme.FAINT, false)
        }

        fun renderQuickAddMarker(f: BoardFrame, marker: ClientGuiCanvas.QuickAdd) {
            val graphics = f.graphics
            val qx = marker.quickAddMarkerCanvasX
            val qy = marker.quickAddMarkerCanvasY
            graphics.fill((qx - 47).toInt(), (qy - 13).toInt(), (qx + 2).toInt(), (qy + 13).toInt(), Theme.PANEL)
            graphics.renderOutline((qx - 47).toInt(), (qy - 13).toInt(), 49, 26, Theme.LINE)
            hudButton(f, qx - 44, qy - 10, "?", Theme.TEXT)
            hudButton(f, qx - 21, qy - 10, "↔", Theme.TEXT)
            // Flyout above the ↔ button when the marker came from a dragged wire.
            val port = marker.wire?.port ?: return
            if (!(f.cx >= qx - 23 && f.cx <= qx + 1 && f.cy >= qy - 62 && f.cy <= qy + 12)) return
            val side = port.side
            // A missing (input) or spare (output) amount adds a supply or drain button below.
            val twoButtons = f.graph.missingRate(port) > EPS
            val top = if (twoButtons) 60 else 36
            graphics.fill((qx - 23).toInt(), (qy - top).toInt(), (qx + 1).toInt(), (qy - 11).toInt(), Theme.PANEL)
            graphics.renderOutline((qx - 23).toInt(), (qy - top).toInt(), 24, top - 11, Theme.LINE)
            val lowerY = qy - 34
            if (twoButtons) { hudButton(f, qx - 21, lowerY, if (side == Side.INPUT) "↑" else "↓", Theme.of(side)) }
            hudButton(f, qx - 21, if (twoButtons) qy - 58 else lowerY, if (side == Side.INPUT) "∞" else "✕",
                if (side == Side.INPUT) Theme.INPUT else Theme.VOIDED)
        }

        /** A 20x20 button that lights up under the mouse. */
        fun hudButton(f: BoardFrame, bx: Double, by: Double, icon: String, color: Int) {
            val graphics = f.graphics
            val x = bx.toInt()
            val y = by.toInt()
            if (ClientDialog.inside(f.cx, f.cy, x, y, 20, 20)) { Theme.hoverBox(graphics, x, y, 20, 20) }
            else {
                graphics.fill(x, y, x + 20, y + 20, Theme.CARD)
                graphics.renderOutline(x, y, 20, 20, Theme.CARD_LINE)
            }
            graphics.drawString(font, icon, x + (20 - font.width(icon)) / 2, y + 6, color, false)
        }

        fun renderCentralLoadingCard(graphics: GuiGraphics, screenWidth: Int, screenHeight: Int, anyModalOpen: Toggle) {
            if (anyModalOpen == ON) return
            val tasks = ArrayList<LoadingTask>()
            val recipesTitle = tr("status.task_recipes")
            val inProgress = tr("status.in_progress")
            if (ClientSearch.Cache.IS_CACHING == ON) {
                val phase = ClientSearch.Cache.CACHING_PROGRESS.phase
                val pct = phase.number() * 100 / ClientSearch.Cache.LoadPhase.entries.size
                tasks.add(LoadingTask(recipesTitle, pct, OFF, "$pct%", Component.translatable(phase.key()).string))
            }
            else if (!Viewer.activeAdapter.isRecipeBakingComplete) { tasks.add(LoadingTask(recipesTitle, 30, ON, inProgress, tr("status.loading_recipes"))) }
            if (CoreCatalogAddon.Catalog.scan == CoreCatalogAddon.Catalog.Scan.RUNNING) {
                val pct = Math.round(CoreCatalogAddon.Catalog.exhaustiveProgress * 100.0).toInt()
                tasks.add(LoadingTask(tr("status.task_addons"), pct, OFF, "$pct%", tr("status.indexing_addons", pct)))
            }
            if (CoreCatalogParts.Structures.load.state != Load.DONE) {
                tasks.add(LoadingTask(tr("status.task_multiblocks"), 50, ON, inProgress, tr("status.indexing_multiblocks")))
            }
            if (tasks.isEmpty()) return
            val cardW = 340
            val rowH = 34
            val cardH = 26 + tasks.size * rowH + 4
            val cardX = (screenWidth - cardW) / 2
            val cardY = screenHeight - cardH - 24
            graphics.layer(450f) {
                graphics.fill(cardX, cardY, cardX + cardW, cardY + cardH, Theme.PANEL)
                graphics.fill(cardX, cardY, cardX + cardW, cardY + 20, Theme.BAR)
                graphics.fill(cardX, cardY + 19, cardX + cardW, cardY + 20, Theme.LINE)
                graphics.renderOutline(cardX, cardY, cardW, cardH, Theme.LINE)
                graphics.drawString(font, label("status.loading_header"), cardX + 8, cardY + 6, Theme.TEXT, false)
                var curY = cardY + 24
                val barX = cardX + 10
                val barW = cardW - 20
                for (task in tasks) {
                    graphics.drawString(font, task.title, cardX + 10, curY, Theme.TEXT, false)
                    graphics.drawString(font, task.statusText, cardX + cardW - 10 - font.width(task.statusText), curY, Theme.MUTED, false)
                    graphics.drawString(font, font.plainSubstrByWidth(task.subtitle, cardW - 20), cardX + 10, curY + 10, Theme.FAINT, false)
                    val barY = curY + 22
                    graphics.fill(barX, barY, barX + barW, barY + 3, Theme.CARD_LINE)
                    var fillX = barX
                    var fillW = (barW * clamp(task.percent / 100.0f, 0.05f, 1.0f)).toInt()
                    if (task.indeterminate == ON) {
                        fillW = 45
                        fillX += ((System.currentTimeMillis() % 1500) / 1500.0f * (barW - fillW)).toInt()
                    }
                    graphics.fill(fillX, barY, fillX + fillW, barY + 3, Theme.POWER)
                    curY += rowH
                }
            }
        }
    }

    /** Draws wires with priority badges and pulse dots, and keeps the hover index. Wires are worked out only on change. */
    class Wires {
        /** One wire as worked out: ends, path, the rate text, and its colour and thickness when not hovered. */
        data class Wire(val edge: ConnectionEdge, val pts: ResolvedWireEndpoints, val from: CoreModelNode, val to: CoreModelNode, val source: String,
            val path: FloatArray, val n: Int, val box: FloatArray, val mid: FloatArray, val color: Int, val thickness: Float, val sat: Float,
            val fromEff: Float, val badgeCode: Float, val showPriority: Toggle, val label: String?, val labelX: Float, val labelY: Float,
            val stack: Stack?, val rate: Double, val step: Int, val tint: Int) {
            /** Where other wires cross over it: the point, and how far from it nothing is drawn. */
            val under = ArrayList<FloatArray>()
            val short get() = sat < CoreSolver.FULL_SPEED
        }
        /** A wire crossing: a gap cut from the under wire, the over wire redrawn across it. By index in the wire list. */
        data class Gap(val over: Int, val under: Int, val overPiece: FloatArray, val underPiece: FloatArray)
        /** A dot where wires p and q from one output part ways. */
        data class Dot(val p: Int, val q: Int, val x: Float, val y: Float)
        /**
         * What the wires were worked out with, besides their ends. Flow is new after every change to the board; cards is a hash of where the cards are, which
         * routes go round.
         */
        data class Stamp(val graph: CoreModelGraph, val flow: CoreSolver.Flow, val style: WireStyle, val pipes: PipeMod, val unit: RateUnit,
            val fluids: FluidUnit, val belts: Toggle, val cards: Int)
        data class ResolvedWireEndpoints(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val fromDirX: Float, val toDirX: Float)
        data class PortAnchor(val x: Float, val y: Float, val dirX: Float)
        /** One wire before its path: its ends, what it carries, and from where. Wires from the same output share a source. */
        data class Resolved(val edge: ConnectionEdge, val pts: ResolvedWireEndpoints, val from: CoreModelNode, val to: CoreModelNode,
            val carried: Stack?, val source: String, val rate: Double)
        /**
         * A route kept from an earlier frame: what it was worked out for (its ends, the Wire Style and the cards near it) and its points, null where no way was
         * found.
         */
        data class Route(val key: FloatArray, val path: FloatArray?)
        val wireSpatialIndex = WireIndex()
        var wires: List<Wire> = listOf()
        val gaps = ArrayList<Gap>()
        val dots = ArrayList<Dot>()
        val visible = ArrayList<Wire>()
        var colors = IntArray(0)
        var thick = FloatArray(0)
        var stamp: Stamp? = null
        var dirty = ON
        val routes = HashMap<ConnectionEdge, Route>()

        fun markDirty() {
            dirty = ON
            Particles.clearCache()
        }

        fun findHoveredWire(canvasMouseX: Double, canvasMouseY: Double, maxDist: Double): ConnectionEdge? {
            for (w in wireSpatialIndex.queryCandidates(canvasMouseX, canvasMouseY, maxDist)) {
                if (Connections.isPointNearWire(w.path, w.n, canvasMouseX, canvasMouseY, maxDist)) return w.edge
            }
            return null
        }

        /** Works the wires out again after markDirty, a flow or wire setting change, or a moved wire end. */
        fun update(graph: CoreModelGraph, widgets: (CoreModelNode) -> ClientGuiCard?) {
            var cards = 0
            for (node in graph.nodes) {
                widgets(node)?.let {
                    cards = 31 * cards + doubleArrayOf(node.posX, node.posY, node.cardWidth.toDouble(), it.height.toDouble()).contentHashCode()
                }
            }
            val now = Stamp(graph, CoreSolver.flow(graph), CoreStorage.settings.wireStyle, CoreStorage.settings.pipeMod, ClientGuiFormat.activeTimeUnit,
                ClientGuiFormat.activeFluidUnitMode, CoreStorage.settings.belts, cards)
            var same = dirty == OFF && now == stamp
            var i = 0
            for (edge in graph.connections) {
                if (!same) break
                val pts = resolveWireEndpointsForWidgets(graph, widgets, edge) ?: continue
                same = i < wires.size && wires[i].edge == edge && wires[i].pts == pts
                i++
            }
            if (same && i == wires.size) return
            stamp = now
            dirty = OFF
            rebuild(graph, widgets)
        }

        fun rebuild(graph: CoreModelGraph, widgets: (CoreModelNode) -> ClientGuiCard?) {
            val all = ArrayList<Resolved>()
            val wiresPerOutput = HashMap<String, Int>()
            var maxItem = 0.0
            var maxFluid = 0.0
            for (edge in graph.connections) {
                val pts = resolveWireEndpointsForWidgets(graph, widgets, edge) ?: continue
                val fromNode = graph.findNodeById(edge.fromNodeId)!!
                val toNode = graph.findNodeById(edge.toNodeId)!!
                val carried = fromNode.outputs.getOrNull(edge.outputIndex)
                val rate = if (carried == null) 0.0 else ClientWebJson.flowRate(graph, edge)
                val source = edge.fromNodeId + "#" + edge.outputIndex
                wiresPerOutput.merge(source, 1) { a, b -> a + b }
                all.add(Resolved(edge, pts, fromNode, toNode, carried, source, rate))
                // An endless supply would make every other wire thin.
                if (fromNode.isInfiniteSupply) continue
                if (carried != null && carried.isFluid) { maxFluid = Math.max(maxFluid, rate) }
                else { maxItem = Math.max(maxItem, rate) }
            }
            val laneOf = Connections.lanes(all.map { it.pts }, all.map { it.source })
            val cards = ArrayList<FloatArray>()
            for (node in graph.nodes) {
                widgets(node)?.let { cards.add(floatArrayOf(node.posX.toFloat(), node.posY.toFloat(), node.cardWidth.toFloat(), it.height.toFloat())) }
            }
            val belts = CoreStorage.settings.belts == ON
            val paths = shapes(cards, all, laneOf)
            if (belts) { for (i in paths.indices) { paths[i] = ClientRenderBelts.tidy(paths[i]) } }
            // Where a rate can't go: the cards, and the rates already placed.
            val blocked = ArrayList(cards)
            val built = ArrayList<Wire>()
            for (w in all.indices) {
                val wire = all[w]
                val edge = wire.edge
                val path = paths[w]
                val n = path.size / 2
                val box = FloatArray(4)
                val mid = FloatArray(2)
                Connections.bounds(path, n, 16.0f, box)
                Connections.pointAt(path, n, 0.5f, mid)
                val sat = calculateSaturationRatio(graph, wire.to, edge.inputIndex)
                val carried = wire.carried
                val fluid = carried != null && carried.isFluid
                val pipe = CompatPipes.fit(carried, wire.rate)
                // With Pipes on, the pipe size the flow needs; else the flow against the biggest of its kind on the page.
                val step = pipe?.step ?: stepFor(wire.rate, if (fluid) maxFluid else maxItem)
                val thickness = if (belts) ClientRenderBelts.width(carried, step) else 1.0f + 0.5f * step
                // Under-supplied wires shade towards red.
                val color = ClientGui.Colors.interpolateOklab(Theme.PROBLEM, if (fluid) Theme.WIRE_FLUID else Theme.WIRE_ITEM, sat)
                // Priority only means something where one output feeds several wires.
                val showPriority = edge.priority > 0 && wiresPerOutput.getValue(wire.source) > 1
                var label = if (carried == null) null else ClientGuiFormat.formatRate(wire.rate, carried) + (pipe?.tag?.let { " $it" } ?: "")
                // What it should be, when no other wire helps and there is room between the cards.
                if (belts && label != null && sat < CoreSolver.FULL_SPEED
                    && graph.connections.count { it.toNodeId == edge.toNodeId && it.inputIndex == edge.inputIndex } == 1) {
                    val full = label + " " + tr("wire_of", ClientGuiFormat.formatRate(graph.getInputPortStats(wire.to, edge.inputIndex).requiredOrProducedRate, carried))
                    if (font.width(full) + 10 < Math.abs(wire.pts.x2 - wire.pts.x1)) { label = full }
                }
                val half = if (label == null) 0.0f else font.width(label) / 2.0f
                val lift = Math.max(if (belts && !fluid) ClientRenderBelts.ICON / 2 + 0.5f else thickness / 2.0f + 0.5f, if (showPriority) 4.0f else 0.0f)
                val spot = Connections.labelSpot(path, n, half + 3, lift, if (showPriority) 9.0f + half else 0.0f, blocked)
                if (label != null) blocked.add(spot)
                // Pulse speed: a buffer's charge time (badge -1), or the source's speed with its batch size as the badge.
                var fromEff = 1.0f
                var badgeCode = 1.0f
                if (wire.from.isJunctionBuffer) {
                    fromEff = wire.from.getJunctionChargeDuration(graph).toFloat()
                    badgeCode = -1.0f
                } else if (!wire.from.isJunction) {
                    fromEff = wire.from.efficiency.toFloat()
                    val mult = Particles.getBatchMultiplier(wire.from)
                    if (mult > 1) { badgeCode = mult.toFloat() }
                }
                built.add(Wire(edge, wire.pts, wire.from, wire.to, wire.source, path, n, box, mid, color, thickness, sat, fromEff, badgeCode,
                    toggle(showPriority), label, spot[0] + half + 3, spot[1] + 2, carried, wire.rate, step,
                    if (belts && fluid) ClientRenderBelts.tint(carried!!) else 0))
            }
            wires = built
            colors = IntArray(built.size)
            thick = FloatArray(built.size)
            gaps.clear()
            dots.clear()
            if (belts || CoreStorage.settings.wireStyle != WireStyle.CURVED) { Connections.addCrossingGaps(built, gaps) }
            for (g in gaps) {
                val p = g.underPiece
                built[g.under].under.add(floatArrayOf((p[0] + p[2]) / 2, (p[1] + p[3]) / 2, built[g.over].thickness / 2 + 7))
            }
            Connections.addSplitDots(built, dots)
            wireSpatialIndex.clear()
            for (w in built) { wireSpatialIndex.insert(w) }
        }

        /**
         * Every wire's points: the Wire Style's plain shape, or round the cards when that shape runs through one.
         * A route is kept until its wire's ends or the cards near it change. When a frame's searching runs out, the rest follow on the next frames.
         */
        fun shapes(cards: List<FloatArray>, all: List<Resolved>, laneOf: FloatArray): Array<FloatArray> {
            val style = CoreStorage.settings.wireStyle
            val shapes = arrayOfNulls<FloatArray>(all.size)
            val keys = arrayOfNulls<FloatArray>(all.size)
            val taken = HashMap<Long, String>()
            // Belts and pipes are as wide as a cell, so one between two cells takes both.
            val reach = if (CoreStorage.settings.belts == ON) 4.9f else 0f
            val path = FloatArray(Connections.PATH_SIZE)
            for (w in all.indices) {
                val wire = all[w]
                val e = wire.pts
                val n = Connections.path(e.x1, e.y1, e.x2, e.y2, e.fromDirX, e.toDirX, laneOf[w], path)
                val shape = path.copyOf(2 * n)
                shapes[w] = shape
                val near = CoreLayout.Router.near(e.x1, e.y1, e.x2, e.y2, cards)
                if (!CoreLayout.Router.hits(shape, n, near)) {
                    CoreLayout.Router.mark(shape, wire.source, taken, reach)
                    continue
                }
                val key = FloatArray(7 + 4 * near.size)
                floatArrayOf(e.x1, e.y1, e.x2, e.y2, e.fromDirX, e.toDirX, style.ordinal.toFloat()).copyInto(key)
                for (k in near.indices) { near[k].copyInto(key, 7 + 4 * k, 0, 4) }
                keys[w] = key
            }
            val router = CoreLayout.Router(style)
            for (w in all.indices) {
                val key = keys[w] ?: continue
                val wire = all[w]
                val e = wire.pts
                var kept = routes[wire.edge]
                if (kept == null || !kept.key.contentEquals(key)) {
                    if (router.tired()) {
                        kept = null
                        dirty = ON
                    } else {
                        val found = router.route(e.x1, e.y1, e.fromDirX, e.x2, e.y2, e.toDirX, Connections.STUB,
                            CoreLayout.Router.near(e.x1, e.y1, e.x2, e.y2, cards), taken, wire.source)
                        kept = Route(key, if (found != null && style == WireStyle.CURVED) CoreLayout.Router.smooth(found) else found)
                        routes[wire.edge] = kept
                    }
                }
                kept?.path?.let { shapes[w] = it }
                CoreLayout.Router.mark(shapes[w]!!, wire.source, taken, reach)
            }
            routes.keys.retainAll(all.mapTo(HashSet()) { it.edge })
            return shapes.requireNoNulls()
        }

        fun renderWires(f: BoardFrame) {
            val graphics = f.graphics
            val zoom = f.zoom
            val belts = CoreStorage.settings.belts == ON
            val exporting = ExportScope.isActive
            update(f.graph, f.cardOf)
            val hoveredEdge = if (exporting) null else findHoveredWire(f.cx, f.cy, 6.0)
            Connections.beginBatch(graphics)
            visible.clear()
            for (i in wires.indices) {
                val w = wires[i]
                val hovered = w.edge == hoveredEdge
                val glow = !hovered && !exporting && ClientTutorial.isWireGlowing(w.from.id, w.to.id)
                colors[i] = when {
                    hovered -> Theme.TEXT
                    glow -> ClientTutorial.getGlowBorderColor(Theme.POWER)
                    else -> w.color
                }
                thick[i] = when {
                    hovered -> Math.max(2.0f, w.thickness + 0.5f)
                    glow -> 3.0f
                    else -> w.thickness
                }
                val box = w.box
                if (box[2] < f.left || box[0] > f.right || box[3] < f.top || box[1] > f.bottom) continue
                if (belts) { ClientRenderBelts.piece(w, w.path, colors[i].takeIf { hovered || glow }) }
                else { Connections.addPathToBatch(w.path, w.n, colors[i], thick[i]) }
                visible.add(w)
            }
            for (g in gaps) {
                Connections.addPathToBatch(g.underPiece, 2, Theme.CANVAS, thick[g.under] + 1.5f)
                if (belts) { ClientRenderBelts.piece(wires[g.over], g.overPiece, colors[g.over].takeIf { it != wires[g.over].color }) }
                else { Connections.addPathToBatch(g.overPiece, 2, colors[g.over], thick[g.over]) }
            }
            if (belts && zoom >= 0.35) { visible.forEach(ClientRenderBelts::marks) }
            for (d in dots) {
                if (belts) { ClientRenderBelts.split(wires[d.p], d.x, d.y) }
                else { Connections.addDotToBatch(d.x, d.y, Math.max(thick[d.p], thick[d.q]) * 0.5f + 1.5f, colors[d.p]) }
            }
            val wireStart = if (exporting) null else f.screen.canvasHandler.ctx.wires.wireStartNode
            if (wireStart != null) { renderActiveWireDragging(f, wireStart) }
            Connections.endBatch()
            val animMode = CoreStorage.settings.wireAnimationMode
            if (belts) { if (zoom >= 0.28) { ClientRenderBelts.items(graphics, visible, f.left, f.right) } }
            else if (!exporting && zoom >= 0.28 && animMode != WireAnimation.DISABLED) { Connections.renderPulseDotsBatch(graphics, visible, animMode) }
            val showRates = !exporting && zoom >= 0.6
            for (w in visible) {
                val hovered = w.edge == hoveredEdge
                val label = w.label
                if (label == null || !(showRates || hovered)) continue
                val tw = font.width(label)
                val lx = Math.round(w.labelX - tw / 2.0f)
                val ly = Math.floor(w.labelY.toDouble()).toInt()
                graphics.fill(lx - 3, ly - 2, lx + tw + 3, ly + 10, Theme.CANVAS)
                graphics.drawString(font, label, lx, ly, when { hovered -> Theme.TEXT; belts && w.short -> Theme.OUTPUT; else -> Theme.MUTED }, false)
            }
            if (zoom < 0.28) return
            for (w in visible) {
                if (w.showPriority == OFF) continue
                graphics.at(w.mid[0], w.mid[1], ClientGui.crisp(graphics, 0.65f)) {
                    val badge = "P" + w.edge.priority
                    val tw = font.width(badge)
                    val halfW = tw / 2
                    graphics.fill(-halfW - 3, -6, halfW + 3, 6, Theme.CANVAS)
                    graphics.renderOutline(-halfW - 3, -6, tw + 6, 12, Theme.SELECTED)
                    graphics.drawString(font, badge, -halfW, -4, Theme.SELECTED, false)
                }
            }
        }

        companion object {
            fun resolvePortAnchor(widgets: (CoreModelNode) -> ClientGuiCard?, port: Port): PortAnchor {
                val widget = widgets(port.node) ?: ClientGuiCard(port.node, null)
                // Inputs point left and outputs right, mirrored when the card is flipped.
                return PortAnchor(widget.portX(port.side, port.index), widget.portY(port.side, port.index),
                    if ((port.side == Side.INPUT) == (port.node.facing == Facing.FLIPPED)) 1.0f else -1.0f)
            }

            fun resolveWireEndpointsForWidgets(graph: CoreModelGraph, widgets: (CoreModelNode) -> ClientGuiCard?,
                edge: ConnectionEdge): ResolvedWireEndpoints? {
                val fromNode = graph.findNodeById(edge.fromNodeId) ?: return null
                val toNode = graph.findNodeById(edge.toNodeId) ?: return null
                val from = resolvePortAnchor(widgets, Port(fromNode, Side.OUTPUT, edge.outputIndex))
                val to = resolvePortAnchor(widgets, Port(toNode, Side.INPUT, edge.inputIndex))
                return ResolvedWireEndpoints(from.x, from.y, to.x, to.y, from.dirX, to.dirX)
            }

            /** Five steps, 0 to 4, like GregTech's tiny to huge pipes, against the page's biggest flow of that kind. */
            fun stepFor(rate: Double, max: Double) = if (max <= 0) 1 else Math.round(4 * Math.sqrt(Math.min(1.0, Math.max(0.0, rate) / max))).toInt()

            fun calculateSaturationRatio(graph: CoreModelGraph, toNode: CoreModelNode, inputIndex: Int): Float {
                val stats = graph.getInputPortStats(toNode, inputIndex)
                return if (stats.isInputDeficit) stats.ratio.toFloat() else 1.0f
            }

            /**
             * Wire(s) following the mouse while dragging from a slot; all selected slots drag together. A single wire snaps onto the slot it would be wired to.
             */
            fun renderActiveWireDragging(f: BoardFrame, wireStart: ClientGuiCard) {
                val screen = f.screen
                val wires = screen.canvasHandler.ctx.wires
                val side = wires.wireStartSide
                val portIdx = wires.wireStartPortIdx
                val mouse = { s: Side -> PortAnchor(f.cx.toFloat(), f.cy.toFloat(), if (s == Side.INPUT) 1.0f else -1.0f) }
                if (screen.selectionModel.isPortSelected(wireStart.node.id, side, portIdx) && screen.selectionModel.selectedPorts.size > 1) {
                    for (p in screen.selectionModel.selectedPorts) {
                        f.graph.findNodeById(p.nodeId)?.let { addDragWire(f, Port(it, p.side, p.portIndex), mouse(p.side), Theme.SELECTED, 2.5f) }
                    }
                    return
                }
                val target = wires.target(f.cx, f.cy)
                val end = if (target != null) resolvePortAnchor(f.cardOf, Port(target.card.node, wires.targetSide(), target.index)) else mouse(side)
                addDragWire(f, Port(wireStart.node, side, portIdx), end, if (Screen.hasShiftDown()) Theme.POWER else Theme.SELECTED, 3.0f)
            }

            /** A wire from a slot to where its other end is now. */
            fun addDragWire(f: BoardFrame, port: Port, end: PortAnchor, color: Int, thickness: Float) {
                val slot = resolvePortAnchor(f.cardOf, port)
                if (port.side == Side.INPUT) { Connections.addWireToBatch(end, slot, color, thickness) }
                else { Connections.addWireToBatch(slot, end, color, thickness) }
            }
        }
    }

    object Connections {
        var activeBatch: BufferBuilder? = null
        var activePose: Matrix4f? = null
        val SCRATCH_RGB = FloatArray(3)
        /** Room for the longest path: a curve sampled in up to 32 pieces. */
        const val PATH_SIZE = 2 * 33
        /** How far a wire runs straight out of its slot before it turns, in Right Angles and Circuit. */
        const val STUB = 12.0f
        /** Space between two wires from different outputs that run up or down side by side. */
        const val NARROW_GAP = 6.0f
        val LANE_GAP get() = if (CoreStorage.settings.belts == ON) 12.0f else NARROW_GAP
        val SCRATCH_PATH = FloatArray(PATH_SIZE)
        val SCRATCH_POINT = FloatArray(2)

        fun beginBatch(graphics: GuiGraphics) {
            activePose = graphics.pose().last().pose()
            activeBatch = beginQuads(graphics)
        }

        /** How far a control point sits from its end: half the span, or a short loop when the wire runs backwards. */
        fun controlOffset(proj: Float) = if (proj >= 0.0f) Math.max(30.0f, proj * 0.5f)
            else Math.min(65.0f, Math.max(30.0f, 20.0f + Math.sqrt(-proj.toDouble()).toFloat() * 2.2f))

        /**
         * Writes the wire from (x1, y1) to (x2, y2) into out as x, y pairs, in the [style] given, and returns the number of points.
         * dir1X and dir2X are the sides the two slots face: 1 right, -1 left. lane is where the wire runs up or down (from lanes), NaN for halfway.
         */
        fun path(x1: Float, y1: Float, x2: Float, y2: Float, dir1X: Float, dir2X: Float, lane: Float, out: FloatArray,
            style: WireStyle = CoreStorage.settings.wireStyle): Int {
            if (style != WireStyle.CURVED) { return corners(x1, y1, x2, y2, dir1X, dir2X, lane, toggle(style == WireStyle.CIRCUIT), out) }
            val cx1 = x1 + controlOffset((x2 - x1) * dir1X) * dir1X
            val cx2 = x2 + controlOffset((x1 - x2) * dir2X) * dir2X
            // Rough length: the average of the chord and the control polygon.
            val length = (Math.hypot((x2 - x1).toDouble(), (y2 - y1).toDouble()) + Math.abs(cx1 - x1) + Math.hypot((cx2 - cx1).toDouble(),
                (y2 - y1).toDouble()) + Math.abs(x2 - cx2)).toFloat() * 0.5f
            val pieces = clamp((length / 16.0f).toInt(), 16, 32)
            for (i in 0..pieces) {
                val t = i.toFloat() / pieces
                val u = 1.0f - t
                val a = u * u * u
                val b = 3 * u * u * t
                val c = 3 * u * t * t
                val d = t * t * t
                out[2 * i] = a * x1 + b * cx1 + c * cx2 + d * x2
                out[2 * i + 1] = (a + b) * y1 + (c + d) * y2
            }
            return pieces + 1
        }

        /** Straight pieces: across, then up or down at 90 degrees (Right Angles) or 45 (Circuit), then across into the slot. */
        fun corners(x1: Float, y1: Float, x2: Float, y2: Float, d1: Float, d2: Float, lane: Float, circuit: Toggle, o: FloatArray): Int {
            val a = x1 + STUB * d1
            val b = x2 + STUB * d2
            var n = put(o, 0, x1, y1)
            if (forward(a, b, d1, d2)) {
                // The input lies ahead of the output: across, up or down at the lane, across.
                val m = if (lane.isNaN()) (x1 + x2) * 0.5f else lane
                if (circuit == OFF) {
                    n = put(o, n, m, y1)
                    n = put(o, n, m, y2)
                } else {
                    // 45 degree slants in and out of the lane where there is room; straight between them.
                    val sy = Math.signum(y2 - y1)
                    val h = Math.min(Math.abs(y2 - y1) * 0.5f, Math.min((m - a) * d1, (b - m) * d1))
                    n = put(o, n, m - d1 * h, y1)
                    n = put(o, n, m, y1 + sy * h)
                    n = put(o, n, m, y2 - sy * h)
                    n = put(o, n, m + d1 * h, y2)
                }
            } else if (d1 == d2) {
                // Both slots face the same way: go round the outer one.
                val x = if (d1 > 0) Math.max(a, b) else Math.min(a, b)
                n = put(o, n, x, y1)
                n = put(o, n, x, y2)
            } else {
                // The input lies behind: out, halfway up or down, back across, and in.
                val ym = (y1 + y2) * 0.5f
                n = put(o, n, a, y1)
                n = put(o, n, a, ym)
                n = put(o, n, b, ym)
                n = put(o, n, b, y2)
            }
            return put(o, n, x2, y2) / 2
        }

        fun forward(a: Float, b: Float, d1: Float, d2: Float) = d1 == -d2 && (b - a) * d1 >= 0

        /**
         * For each wire, the x where it runs up or down, so wires from different outputs never share a line: halfway if that is free,
         * else the nearest free spot a few pixels to either side, within the straight stubs. NaN where there is no such run (curves, backwards wires).
         */
        fun lanes(ends: List<Wires.ResolvedWireEndpoints>, sources: List<String>): FloatArray {
            val lane = FloatArray(ends.size) { Float.NaN }
            if (CoreStorage.settings.wireStyle == WireStyle.CURVED) return lane
            val placed = ArrayList<Int>()
            for (i in ends.indices.sortedBy { (ends[it].x1 + ends[it].x2).toDouble() }) {
                val e = ends[i]
                val a = e.x1 + STUB * e.fromDirX
                val b = e.x2 + STUB * e.toDirX
                if (!forward(a, b, e.fromDirX, e.toDirX) || Math.abs(e.y2 - e.y1) < 0.5f) continue
                val m = (e.x1 + e.x2) * 0.5f
                val lo = Math.min(a, b)
                val hi = Math.max(a, b)
                val yLo = Math.min(e.y1, e.y2) - 2
                val yHi = Math.max(e.y1, e.y2) + 2
                lane[i] = m
                // Where many wires share a gap, belts lie closer together than they are wide.
                search@ for (gap in floatArrayOf(LANE_GAP, NARROW_GAP)) for (k in 0..16) {
                    val x = m + (k + 1) / 2 * gap * (if (k % 2 == 1) 1 else -1)
                    if (x < lo || x > hi) continue
                    var free = true
                    for (p in placed) {
                        val q = ends[p]
                        if (sources[p] == sources[i] || Math.abs(lane[p] - x) >= gap) continue
                        if (Math.min(q.y1, q.y2) < yHi && Math.max(q.y1, q.y2) > yLo) {
                            free = false
                            break
                        }
                    }
                    if (free) {
                        lane[i] = x
                        break@search
                    }
                }
                placed.add(i)
            }
            return lane
        }

        /** Where wires from different outputs cross, the more upright one bridges the other. */
        fun addCrossingGaps(wires: List<Wires.Wire>, out: MutableList<Wires.Gap>) {
            val hit = FloatArray(2)
            // The pieces of a curve are short, and a crossing may lie anywhere on them.
            val clear = if (CoreStorage.settings.wireStyle == WireStyle.CURVED) 0f else 3f
            for (i in wires.indices) {
                for (j in i + 1 until wires.size) {
                    val p = wires[i]
                    val q = wires[j]
                    if (p.source == q.source || p.box[0] > q.box[2] || q.box[0] > p.box[2] || p.box[1] > q.box[3] || q.box[1] > p.box[3]) continue
                    val pp = p.path
                    val qp = q.path
                    for (a in 1 until p.n) {
                        for (b in 1 until q.n) {
                            if (!crossing(pp[2 * a - 2], pp[2 * a - 1], pp[2 * a], pp[2 * a + 1], qp[2 * b - 2], qp[2 * b - 1], qp[2 * b], qp[2 * b + 1],
                                hit, clear)) {
                                continue
                            }
                            val pOver = Math.abs(pp[2 * a + 1] - pp[2 * a - 1]) * pieceLength(qp,
                                b) > Math.abs(qp[2 * b + 1] - qp[2 * b - 1]) * pieceLength(pp, a)
                            val gap = (if (pOver) p else q).thickness * 0.5f + 2.5f
                            out.add(if (pOver) Wires.Gap(i, j, segment(hit, pp, a, gap + 1.0f), segment(hit, qp, b, gap))
                                else Wires.Gap(j, i, segment(hit, qp, b, gap + 1.0f), segment(hit, pp, a, gap)))
                        }
                    }
                }
            }
        }

        /** A short piece along a path's piece i, centred on c, reaching half each way. */
        fun segment(c: FloatArray, p: FloatArray, i: Int, half: Float): FloatArray {
            val len = pieceLength(p, i)
            val ux = (p[2 * i] - p[2 * i - 2]) / len * half
            val uy = (p[2 * i + 1] - p[2 * i - 1]) / len * half
            return floatArrayOf(c[0] - ux, c[1] - uy, c[0] + ux, c[1] + uy)
        }

        /** Whether pieces a-b and c-d cross, this far from their ends, with the point into out. */
        fun crossing(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float, dx: Float, dy: Float, out: FloatArray, clear: Float): Boolean {
            if (Math.max(ax, bx) < Math.min(cx, dx) || Math.max(cx, dx) < Math.min(ax, bx)
                || Math.max(ay, by) < Math.min(cy, dy) || Math.max(cy, dy) < Math.min(ay, by)) {
                return false
            }
            val rx = bx - ax
            val ry = by - ay
            val sx = dx - cx
            val sy = dy - cy
            val den = rx * sy - ry * sx
            if (Math.abs(den) < 1e-4f) return false
            val t = ((cx - ax) * sy - (cy - ay) * sx) / den
            val u = ((cx - ax) * ry - (cy - ay) * rx) / den
            val lr = Math.hypot(rx.toDouble(), ry.toDouble()).toFloat()
            val ls = Math.hypot(sx.toDouble(), sy.toDouble()).toFloat()
            if (t * lr < clear || (1 - t) * lr < clear || u * ls < clear || (1 - u) * ls < clear) return false
            out[0] = ax + rx * t
            out[1] = ay + ry * t
            return true
        }

        /** A dot where wires from the same output part ways, so a split never looks like a crossing. */
        fun addSplitDots(wires: List<Wires.Wire>, out: MutableList<Wires.Dot>) {
            val at = FloatArray(2)
            for (i in wires.indices) {
                for (j in i + 1 until wires.size) {
                    val p = wires[i]
                    val q = wires[j]
                    if (p.source != q.source) continue
                    partWays(p.path, p.n, q.path, q.n, at)
                    val pp = p.path
                    if (Math.hypot((at[0] - pp[0]).toDouble(), (at[1] - pp[1]).toDouble()) < 1
                        || Math.hypot((at[0] - pp[2 * p.n - 2]).toDouble(), (at[1] - pp[2 * p.n - 1]).toDouble()) < 1) {
                        continue
                    }
                    if (out.any { Math.abs(it.x - at[0]) < 1 && Math.abs(it.y - at[1]) < 1 }) continue
                    out.add(Wires.Dot(i, j, at[0], at[1]))
                }
            }
        }

        fun addDotToBatch(x: Float, y: Float, r: Float, color: Int) {
            val batch = activeBatch ?: return
            quad(batch, activePose!!, x - r, y - r, x + r, y + r, ((color shr 16) and 0xFF) / 255.0f, ((color shr 8) and 0xFF) / 255.0f,
                (color and 0xFF) / 255.0f, ((color shr 24) and 0xFF) / 255.0f)
        }

        /** Walks two paths that leave the same slot together, and writes where they stop running along the same line into out. */
        fun partWays(p: FloatArray, pn: Int, q: FloatArray, qn: Int, out: FloatArray) {
            var cx = p[0]
            var cy = p[1]
            var i = 1
            var j = 1
            while (i < pn && j < qn) {
                val pdx = p[2 * i] - cx
                val pdy = p[2 * i + 1] - cy
                val qdx = q[2 * j] - cx
                val qdy = q[2 * j + 1] - cy
                val pl = Math.hypot(pdx.toDouble(), pdy.toDouble()).toFloat()
                val ql = Math.hypot(qdx.toDouble(), qdy.toDouble()).toFloat()
                if (pl < 0.01f) {
                    i++
                    continue
                }
                if (ql < 0.01f) {
                    j++
                    continue
                }
                if (Math.abs(pdx / pl - qdx / ql) > 0.01f || Math.abs(pdy / pl - qdy / ql) > 0.01f) break
                val step = Math.min(pl, ql)
                cx += pdx / pl * step
                cy += pdy / pl * step
                if (pl - step < 0.01f) { i++ }
                if (ql - step < 0.01f) { j++ }
            }
            out[0] = cx
            out[1] = cy
        }

        fun put(o: FloatArray, n: Int, x: Float, y: Float): Int {
            o[n] = x
            o[n + 1] = y
            return n + 2
        }

        fun pieceLength(p: FloatArray, i: Int) = Math.hypot((p[2 * i] - p[2 * i - 2]).toDouble(), (p[2 * i + 1] - p[2 * i - 1]).toDouble()).toFloat()

        /** The point a fraction f of the way along the path, into out[0] and out[1]. */
        fun pointAt(p: FloatArray, n: Int, f: Float, out: FloatArray) {
            var total = 0.0f
            for (k in 1 until n) { total += pieceLength(p, k) }
            var left = f * total
            var i = 1
            while (i < n - 1 && left > pieceLength(p, i)) {
                left -= pieceLength(p, i)
                i++
            }
            val len = pieceLength(p, i)
            val t = if (len > 0.0f) Math.min(1.0f, left / len) else 0.0f
            out[0] = p[2 * i - 2] + (p[2 * i] - p[2 * i - 2]) * t
            out[1] = p[2 * i - 1] + (p[2 * i + 1] - p[2 * i - 1]) * t
        }

        /**
         * The box (x, y, width, height) of a wire's rate, half a box wide to each side: on top of the wire's middle, else under it, else farther along, the
         * first spot clear of the blocked boxes; on top of the middle when none is. On a steep piece it sits in a gap of the wire, moved right by aside
         * in the middle, where a priority badge is. lift is the room between the wire's centre line and the box.
         */
        fun labelSpot(p: FloatArray, n: Int, half: Float, lift: Float, aside: Float, blocked: List<FloatArray>): FloatArray {
            val at = FloatArray(2)
            var first: FloatArray? = null
            for (f in floatArrayOf(0.5f, 0.4f, 0.6f, 0.3f, 0.7f, 0.2f, 0.8f)) {
                pointAt(p, n, f, at)
                val level = levelSpan(p, n, at, half)
                val x = at[0] - half + (if (level == null && f == 0.5f) aside else 0.0f)
                for (y in if (level == null) floatArrayOf(at[1] - 6) else floatArrayOf(level[0] - lift - 12, level[1] + lift)) {
                    val box = floatArrayOf(x, y, 2 * half, 12.0f)
                    if (blocked.none { it[0] < x + box[2] && it[0] + it[2] > x && it[1] < y + box[3] && it[1] + it[3] > y }) return box
                    first = first ?: box
                }
            }
            return first!!
        }

        /** The path's highest and lowest point within half of mid's x, or null where the path climbs too much there for a label on top of it. */
        fun levelSpan(p: FloatArray, n: Int, mid: FloatArray, half: Float): FloatArray? {
            var top = mid[1]
            var bottom = mid[1]
            for (k in 1 until n) {
                val x = p[2 * k - 2]
                val y = p[2 * k - 1]
                val dx = p[2 * k] - x
                if (Math.max(x, x + dx) < mid[0] - half || Math.min(x, x + dx) > mid[0] + half) continue
                for (side in -1..1 step 2) {
                    val t = if (dx == 0.0f) (side + 1) / 2.0f else Math.max(0.0f, Math.min(1.0f, (mid[0] + side * half - x) / dx))
                    top = Math.min(top, y + (p[2 * k + 1] - y) * t)
                    bottom = Math.max(bottom, y + (p[2 * k + 1] - y) * t)
                }
            }
            return if (bottom - top > 28) null else floatArrayOf(top, bottom)
        }

        /** The path's box grown by pad: min x, min y, max x, max y. */
        fun bounds(p: FloatArray, n: Int, pad: Float, out4: FloatArray) {
            out4[0] = p[0]
            out4[2] = p[0]
            out4[1] = p[1]
            out4[3] = p[1]
            for (i in 1 until n) {
                out4[0] = Math.min(out4[0], p[2 * i])
                out4[1] = Math.min(out4[1], p[2 * i + 1])
                out4[2] = Math.max(out4[2], p[2 * i])
                out4[3] = Math.max(out4[3], p[2 * i + 1])
            }
            out4[0] -= pad
            out4[1] -= pad
            out4[2] += pad
            out4[3] += pad
        }

        fun addWireToBatch(a: Wires.PortAnchor, b: Wires.PortAnchor, color: Int, thickness: Float) {
            addPathToBatch(SCRATCH_PATH, path(a.x, a.y, b.x, b.y, a.dirX, b.dirX, Float.NaN, SCRATCH_PATH), color, thickness)
        }

        /** One quad per piece, each stretched by half the thickness at both ends so corners close. */
        fun addPathToBatch(p: FloatArray, n: Int, color: Int, thickness: Float) {
            val batch = activeBatch ?: return
            val pose = activePose ?: return
            val half = thickness * 0.5f
            val a = ((color shr 24) and 0xFF) / 255.0f
            val r = ((color shr 16) and 0xFF) / 255.0f
            val g = ((color shr 8) and 0xFF) / 255.0f
            val b = (color and 0xFF) / 255.0f
            for (i in 1 until n) {
                val x0 = p[2 * i - 2]
                val y0 = p[2 * i - 1]
                val x1 = p[2 * i]
                val y1 = p[2 * i + 1]
                val len = pieceLength(p, i)
                if (len < 0.001f) continue
                val ux = (x1 - x0) / len * half
                val uy = (y1 - y0) / len * half
                batch.vertex(pose, x0 - ux - uy, y0 - uy + ux, 0.0f).color(r, g, b, a).endVertex()
                batch.vertex(pose, x1 + ux - uy, y1 + uy + ux, 0.0f).color(r, g, b, a).endVertex()
                batch.vertex(pose, x1 + ux + uy, y1 + uy - ux, 0.0f).color(r, g, b, a).endVertex()
                batch.vertex(pose, x0 - ux + uy, y0 - uy - ux, 0.0f).color(r, g, b, a).endVertex()
            }
        }

        fun endBatch() {
            if (activeBatch != null) {
                endQuads()
                activeBatch = null
                activePose = null
            }
        }

        /** Pulse dots for up to 80 of the wires on screen. */
        fun renderPulseDotsBatch(graphics: GuiGraphics, wires: List<Wires.Wire>, mode: WireAnimation) {
            if (wires.isEmpty() || mode == WireAnimation.DISABLED) return
            val pose = graphics.pose().last().pose()
            val buffer = beginQuads(graphics)
            val now = System.currentTimeMillis()
            val count = Math.min(wires.size, 80)
            val badgePositions = ArrayList<FloatArray>()
            val badgeTexts = ArrayList<String>()
            for (w in 0 until count) {
                val wire = wires[w]
                val ratio = wire.sat
                val fromEff = wire.fromEff
                val badgeCode = wire.badgeCode
                val periodMs = when {
                    badgeCode == -1.0f -> Particles.computeBufferAnimationPeriodMs(fromEff.toDouble())
                    fromEff < 0.999f && fromEff > 0.0f -> Particles.computeDeratedTravelPeriodMs(fromEff)
                    else -> Particles.BASE_TRAVEL_PERIOD_MS.toFloat()
                }
                val pulseTime = computeEffectivePulseTime((now % periodMs.toLong()) / periodMs, ratio, mode)
                if (pulseTime < 0.0f) continue
                pointAt(wire.path, wire.n, pulseTime, SCRATCH_POINT)
                val dotX = SCRATCH_POINT[0]
                val dotY = SCRATCH_POINT[1]
                computePulseRgb(ratio, mode, SCRATCH_RGB)
                val r = SCRATCH_RGB[0]
                val g = SCRATCH_RGB[1]
                val b = SCRATCH_RGB[2]
                quad(buffer, pose, dotX - 3.5f, dotY - 3.5f, dotX + 3.5f, dotY + 3.5f, r, g, b, 0.53f)
                quad(buffer, pose, dotX - 2.0f, dotY - 2.0f, dotX + 2.0f, dotY + 2.0f, Math.min(1.0f, r + 0.3f), Math.min(1.0f, g + 0.3f),
                    Math.min(1.0f, b + 0.3f), 1.0f)
                if (badgeCode > 1.0f || badgeCode == -1.0f) {
                    badgePositions.add(floatArrayOf(dotX, dotY))
                    badgeTexts.add(if (badgeCode > 1.0f) "${badgeCode.toInt()}x" else "Bx")
                }
            }
            endQuads()
            for (i in badgePositions.indices) {
                graphics.at(badgePositions[i][0] + 5.0f, badgePositions[i][1] - 4.0f, ClientGui.crisp(graphics, 0.6f)) {
                    graphics.drawString(font, badgeTexts[i], 0, 0, Theme.TEXT, true)
                }
            }
        }

        /** In rate-modulated mode a half-fed wire runs its dot over half the period and then waits. */
        fun computeEffectivePulseTime(baseTime: Float, ratio: Float, mode: WireAnimation) = when {
            mode != WireAnimation.RATE_MODULATED -> baseTime
            ratio <= 0.001f -> -1.0f
            baseTime < ratio -> baseTime / ratio
            else -> 1.0f
        }

        /** TEXT, or from PROBLEM to POWER as the wire gets fully fed. */
        fun computePulseRgb(ratio: Float, mode: WireAnimation, outRgb: FloatArray) {
            val t = if (mode == WireAnimation.RATE_MODULATED) clamp(ratio, 0.0f, 1.0f) else 1.0f
            val full = if (mode == WireAnimation.RATE_MODULATED) Theme.POWER else Theme.TEXT
            for (i in 0 until 3) {
                val shift = 16 - 8 * i
                outRgb[i] = (((Theme.PROBLEM shr shift) and 0xFF) * (1.0f - t) + ((full shr shift) and 0xFF) * t) / 255.0f
            }
        }

        fun isPointNearWire(p: FloatArray, n: Int, px: Double, py: Double, maxDist: Double): Boolean {
            for (i in 1 until n) {
                if (distanceToSegmentSquared(px, py, p[2 * i - 2].toDouble(), p[2 * i - 1].toDouble(), p[2 * i].toDouble(),
                    p[2 * i + 1].toDouble()) <= maxDist * maxDist) {
                    return true
                }
            }
            return false
        }

        fun distanceToSegmentSquared(px: Double, py: Double, x1: Double, y1: Double, x2: Double, y2: Double): Double {
            val segDx = x2 - x1
            val segDy = y2 - y1
            val l2 = segDx * segDx + segDy * segDy
            val t = if (l2 == 0.0) 0.0 else clamp(((px - x1) * segDx + (py - y1) * segDy) / l2, 0.0, 1.0)
            val dx = px - (x1 + t * segDx)
            val dy = py - (y1 + t * segDy)
            return dx * dx + dy * dy
        }
    }
}
