package com.gtceu.calcboard.client
import com.gtceu.calcboard.compat.CompatPipes
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.FluidUnit
import com.gtceu.calcboard.core.CoreModelTypes.PipeMod
import com.gtceu.calcboard.core.CoreModelTypes.RateUnit
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.WireAnimation
import com.gtceu.calcboard.core.CoreModelTypes.WireStyle
import com.gtceu.calcboard.core.CoreModelGraph.ConnectionEdge
import com.gtceu.calcboard.core.CoreSolver.Wiring
import com.gtceu.calcboard.core.CoreModelNode.Facing
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.clamp
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.text
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.viewer.ViewerEmi
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.*
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.*
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.renderer.GameRenderer
import net.minecraft.client.renderer.texture.TextureAtlasSprite
import net.minecraft.network.chat.*
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.*
import net.minecraft.world.level.material.*
import org.joml.Matrix4f
import org.lwjgl.opengl.GL11
object ClientRender {
    /** Starts a batch of coloured quads drawn straight to the tesselator. */
    fun beginQuads(graphics: GuiGraphics): BufferBuilder {
        graphics.flush()
        RenderSystem.enableBlend()
        RenderSystem.defaultBlendFunc()
        RenderSystem.disableCull()
        RenderSystem.disableDepthTest()
        RenderSystem.setShader(GameRenderer::getPositionColorShader)
        return Tesselator.getInstance().builder.also { it.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR) }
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

    /** Draws the board: Boxes, notes, wires, then cards with selected cards on top. */
    class Canvas {
        fun renderCanvasScene(graphics: GuiGraphics, screen: ClientGuiScreen, graph: CoreModelGraph?, nodeWidgets: List<ClientGuiCard>, wireRenderer: Wires, canvasHandler: ClientGuiInput?, panX: Double, panY: Double, zoom: Double, width: Int, height: Int, mouseX: Double, mouseY: Double, partialTicks: Float) {
            if (graph == null) return
            RenderSystem.enableDepthTest()
            RenderSystem.depthFunc(GL11.GL_LEQUAL)
            graphics.pose().pushPose()
            val px = ClientGui.pixels(graphics)
            graphics.pose().translate((Math.round(panX * px) / px).toFloat(), (Math.round(panY * px) / px).toFloat(), 0.0f)
            graphics.pose().scale(zoom.toFloat(), zoom.toFloat(), 1.0f)
            val canvasMouseX = screen.toCanvasX(mouseX)
            val canvasMouseY = screen.toCanvasY(mouseY)
            val screenLeft = -panX / zoom - 100
            val screenRight = (-panX + width) / zoom + 100
            val screenTop = -panY / zoom - 100
            val screenBottom = (-panY + height) / zoom + 100
            val showDebug = CoreStorage.getInstance().isShowDebugInfo
            if (showDebug) { ClientGui.Profiler.startSection("Frames") }
            ClientRenderBox.renderBoxes(graphics, graph, canvasMouseX, canvasMouseY, null, screen.selectionModel.selectedBoxIds, screenLeft, screenRight, screenTop, screenBottom)
            Notes.renderNotes(graphics, graph, canvasMouseX, canvasMouseY, screen.selectionModel.selectedNoteIds, screenLeft, screenRight, screenTop, screenBottom)
            if (showDebug) { ClientGui.Profiler.startSection("Wires") }
            wireRenderer.renderWires(graphics, screen, graph, canvasMouseX, canvasMouseY, screenLeft, screenRight, screenTop, screenBottom, zoom, screen::findWidgetForNode)
            if (showDebug) { ClientGui.Profiler.startSection("Nodes") }
            val topZ = renderNodeWidgets(graphics, screen, nodeWidgets, canvasMouseX, canvasMouseY, screenLeft, screenRight, screenTop, screenBottom, partialTicks)
            graphics.flush()
            RenderSystem.disableDepthTest()
            if (canvasHandler != null) {
                val quickAdd = canvasHandler.ctx.quickAdd
                quickAdd.checkMarkerCursorDistance(canvasMouseX, canvasMouseY)
                if (quickAdd.hasQuickAddMarker()) { Hud.renderQuickAddMarker(graphics, Minecraft.getInstance().font, quickAdd.quickAddMarkerCanvasX, quickAdd.quickAddMarkerCanvasY, canvasMouseX, canvasMouseY, quickAdd, graph) }
                graphics.pose().pushPose()
                graphics.pose().translate(0.0f, 0.0f, topZ + 20.0f)
                renderTakers(graphics, canvasHandler.ctx.wires, canvasMouseX, canvasMouseY, screenLeft, screenRight, screenTop, screenBottom)
                canvasHandler.renderMarquee(graphics)
                graphics.pose().popPose()
            }
            graphics.pose().popPose()
            graphics.flush()
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX)
            RenderSystem.disableDepthTest()
        }

        /** While a wire is held: a soft breathing outline round every card that takes it and round each slot that does; the slot it would go to now is steady and brighter. */
        fun renderTakers(graphics: GuiGraphics, wires: ClientGuiWires.Interaction, canvasMouseX: Double, canvasMouseY: Double, left: Double, right: Double, top: Double, bottom: Double) {
            if (wires.wireStartNode == null || wires.takers.isEmpty()) return
            val breath = 0.65f + 0.35f * Math.sin(System.currentTimeMillis() / 1000.0 * Math.PI * 1.4).toFloat()
            val target = wires.target(canvasMouseX, canvasMouseY)
            for (card in wires.takerCards) {
                val b = card.getLayoutBounds().cardBounds
                if (b.x + b.width >= left && b.x <= right && b.y + b.height >= top && b.y <= bottom) { glow(graphics, b.x - 1, b.y - 1, b.width + 2, b.height + 2, 0.55f * breath, 0) }
            }
            for (t in wires.takers) {
                val s = t.card.getLayoutBounds().findPort(wires.targetSide(), t.index)?.slotBounds ?: continue
                if (s.x > right || s.x + s.width < left || s.y > bottom || s.y + s.height < top) continue
                val there = t == target
                glow(graphics, s.x, s.y, s.width, s.height, if (there) 1.0f else breath, if (there) 70 else 30)
            }
        }

        /** An outline in the accept colour with three fading rings outside it, and a fill when fillAlpha is above 0. */
        fun glow(graphics: GuiGraphics, x: Int, y: Int, w: Int, h: Int, strength: Float, fillAlpha: Int) {
            if (fillAlpha > 0) { graphics.fill(x, y, x + w, y + h, Theme.alpha(Theme.POWER, (fillAlpha * strength).toInt())) }
            graphics.renderOutline(x, y, w, h, Theme.alpha(Theme.POWER, (230 * strength).toInt()))
            for (i in 1..3) { graphics.renderOutline(x - i, y - i, w + 2 * i, h + 2 * i, Theme.alpha(Theme.POWER, (90 * strength * (4 - i) / 4).toInt())) }
        }

        fun renderNodeWidgets(graphics: GuiGraphics, screen: ClientGuiScreen, nodeWidgets: List<ClientGuiCard>, canvasMouseX: Double, canvasMouseY: Double, screenLeft: Double, screenRight: Double, screenTop: Double, screenBottom: Double, partialTicks: Float): Float {
            if (nodeWidgets.isEmpty()) return 1.0f
            val deferredSelected = ArrayList<ClientGuiCard>()
            for (i in nodeWidgets.indices) {
                val widget = nodeWidgets[i]
                if (screen.selectionModel.isSelected(widget.node.id)) { deferredSelected.add(widget) }
                else if (isWithinViewport(widget, screenLeft, screenRight, screenTop, screenBottom)) { renderSingleNode(graphics, widget, i * 0.5f + 1.0f, canvasMouseX, canvasMouseY, partialTicks) }
            }
            var topZ = nodeWidgets.size * 0.5f + 1.0f
            if (deferredSelected.isNotEmpty()) {
                val selectedBaseZ = topZ + 50.0f
                for (i in deferredSelected.indices) { if (isWithinViewport(deferredSelected[i], screenLeft, screenRight, screenTop, screenBottom)) renderSingleNode(graphics, deferredSelected[i], selectedBaseZ + i * 0.5f, canvasMouseX, canvasMouseY, partialTicks) }
                topZ = selectedBaseZ + deferredSelected.size * 0.5f
            }
            return topZ
        }

        fun isWithinViewport(widget: ClientGuiCard, left: Double, right: Double, top: Double, bottom: Double) = widget.node.posX + widget.node.getCardWidth() >= left && widget.node.posX <= right && widget.node.posY + widget.height >= top && widget.node.posY <= bottom

        fun renderSingleNode(graphics: GuiGraphics, widget: ClientGuiCard, zOffset: Float, mouseX: Double, mouseY: Double, partialTicks: Float) {
            RenderSystem.enableDepthTest()
            RenderSystem.depthFunc(GL11.GL_LEQUAL)
            graphics.pose().pushPose()
            graphics.pose().translate(0.0f, 0.0f, zOffset)
            widget.render(graphics, mouseX.toInt(), mouseY.toInt(), partialTicks)
            graphics.pose().popPose()
        }
    }

    /** Render-thread-local presentation override; never changes the live board or its selection. */
    class ExportScope : AutoCloseable {
        val previous = if (ACTIVE.get()) Toggle.ON else Toggle.OFF
        init { ACTIVE.set(true) }

        override fun close() {
            if (previous == Toggle.ON) { ACTIVE.set(true) }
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
        fun getBatchMultiplier(node: CoreModelNode): Int = BATCH_MULTIPLIER_CACHE.computeIfAbsent(node.id) { node.role.effectiveDurationSeconds.let { if (it <= EPS || it >= 1.0) 1 else Math.ceil(1.0 / it).toInt() } }
        fun computeBufferAnimationPeriodMs(chargeDurationSec: Double) = if (chargeDurationSec <= EPS) BASE_TRAVEL_PERIOD_MS.toFloat() else Math.max(1000.0, chargeDurationSec * 1000.0).toFloat()
        fun computeDeratedTravelPeriodMs(machineEfficiency: Float) = (BASE_TRAVEL_PERIOD_MS / clamp(machineEfficiency, 0.05f, 1.0f)).toFloat()
    }

    /** Uniform grid over the wires so hover tests only check nearby ones. */
    class WireIndex {
        val grid = HashMap<Long, MutableList<Wires.Wire>>()
        fun clear() { grid.clear() }

        fun insert(wire: Wires.Wire) {
            val box = wire.box
            for (cx in cell(box[0].toDouble())..cell(box[2].toDouble())) { for (cy in cell(box[1].toDouble())..cell(box[3].toDouble())) { grid.computeIfAbsent(key(cx, cy)) { ArrayList() }.add(wire) } }
        }

        fun queryCandidates(mouseX: Double, mouseY: Double, radius: Double): Collection<Wires.Wire> {
            val candidates = LinkedHashSet<Wires.Wire>()
            for (cx in cell(mouseX - radius)..cell(mouseX + radius)) { for (cy in cell(mouseY - radius)..cell(mouseY + radius)) { grid[key(cx, cy)]?.let { candidates.addAll(it) } } }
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
        val INT_CIRCUIT_STACK_METHOD: Method? = try { Class.forName("com.gregtechceu.gtceu.common.item.IntCircuitBehaviour").getMethod("stack", Int::class.javaPrimitiveType).also { it.isAccessible = true } } catch (ignored: Throwable) { null }

        fun getProgrammedCircuitStack(circuit: Int): ItemStack {
            if (circuit < 0) return ItemStack.EMPTY
            return PROGRAMMED_CIRCUIT_STACK_CACHE.computeIfAbsent(circuit) { c ->
                try { (INT_CIRCUIT_STACK_METHOD?.invoke(null, c) as? ItemStack)?.takeIf { !it.isEmpty }?.let { return@computeIfAbsent it } } catch (ignored: Throwable) {}
                ItemStack(CoreUtil.item(id("gtceu:programmed_circuit"))?.takeIf { it !== Items.AIR } ?: Items.REPEATER).also { it.orCreateTag.putInt("Configuration", c) }
            }
        }

        fun render(graphics: GuiGraphics, stack: CoreModelRecipe.Stack?, x: Int, y: Int) {
            if (stack == null) return
            try {
                // A fluid is a solid square, so it sits 1px in to leave the slot frame showing, as an item's transparent edge does.
                if (if (stack.isFluid) renderFluid(graphics, stack.id, x + 1, y + 1, 14) else renderItem(graphics, stack.id, x, y)) { return }
                if (CoreUtil.ModCompat.isEmiLoaded()) {
                    try { if (EmiRenderHelper.renderEmi(graphics, stack, x, y)) { return } } catch (ignored: Throwable) {}
                }
                if (stack.isFluid) { graphics.fill(x + 1, y + 1, x + 15, y + 15, Theme.WIRE_FLUID) }
                else { graphics.fill(x, y, x + 16, y + 16, Theme.WIRE_ITEM) }
            } catch (ignored: Throwable) {}
        }

        fun renderItem(graphics: GuiGraphics, id: ResourceLocation?, x: Int, y: Int): Boolean {
            val cached = ITEM_RENDER_CACHE.computeIfAbsent(id ?: return false) { computeItem(it) } ?: return false
            if (cached.sprite != null) { graphics.blit(x, y, 0, 16, 16, cached.sprite, cached.r, cached.g, cached.b, cached.a) }
            else { graphics.renderItem(cached.itemStack, x, y) }
            return true
        }

        fun renderItemStack(graphics: GuiGraphics, stack: ItemStack?, x: Int, y: Int): Boolean {
            if (stack == null || stack.isEmpty) return false
            if (!stack.hasTag()) { CoreUtil.keyOf(stack.item)?.let { return renderItem(graphics, it, x, y) } }
            graphics.renderItem(stack, x, y)
            return true
        }

        /** Flat single-layer items are drawn as a tinted sprite, which is much cheaper than a full item render. */
        fun computeItem(id: ResourceLocation): CachedItem? {
            try {
                val item = CoreUtil.item(id)?.takeIf { it !== Items.AIR } ?: CoreUtil.block(id)?.asItem()?.takeIf { it !== Items.AIR } ?: return null
                val stack = ItemStack(item)
                val mc = Minecraft.getInstance()
                val model = mc.itemRenderer.getModel(stack, null, null, 0)
                val sprite = if (model == null || model.isGui3d || model.isCustomRenderer) null else model.getParticleIcon(net.minecraftforge.client.model.data.ModelData.EMPTY)
                if (sprite == null || hasMultipleTintLayers(model.getQuads(null, null, net.minecraft.util.RandomSource.create(42), net.minecraftforge.client.model.data.ModelData.EMPTY, null))) { return CachedItem(stack, null, 1.0f, 1.0f, 1.0f, 1.0f) }
                val tint = mc.itemColors.getColor(stack, 0)
                if (tint == -1) { return CachedItem(stack, sprite, 1.0f, 1.0f, 1.0f, 1.0f) }
                return CachedItem(stack, sprite, ((tint shr 16) and 0xFF) / 255.0f, ((tint shr 8) and 0xFF) / 255.0f, (tint and 0xFF) / 255.0f, Math.max(0.01f, ((tint shr 24) and 0xFF) / 255.0f))
            } catch (ignored: Throwable) { return null }
        }

        fun hasMultipleTintLayers(quads: List<net.minecraft.client.renderer.block.model.BakedQuad>?) = quads != null && quads.any { it.isTinted && it.tintIndex > 0 }

        fun renderFluid(graphics: GuiGraphics, id: ResourceLocation?, x: Int, y: Int, size: Int): Boolean {
            val cached = FLUID_RENDER_CACHE.computeIfAbsent(id ?: return false) { computeFluid(it) } ?: return false
            graphics.blit(x, y, 0, size, size, cached.sprite, cached.r, cached.g, cached.b, cached.a)
            return true
        }

        fun resolveFluid(id: ResourceLocation): Fluid? {
            CoreUtil.fluid(id)?.takeIf { it !== Fluids.EMPTY }?.let { return it }
            for (ns in arrayOf("gtceu", "start_core", "gtceu_start")) { CoreUtil.fluid(id(ns + ":" + id.path))?.takeIf { it !== Fluids.EMPTY }?.let { return it } }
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
                return CachedFluid(sprite, ((tint shr 16) and 0xFF) / 255.0f, ((tint shr 8) and 0xFF) / 255.0f, (tint and 0xFF) / 255.0f, Math.max(0.01f, ((tint shr 24) and 0xFF) / 255.0f))
            } catch (ignored: Throwable) { return null }
        }

        object EmiRenderHelper {
            fun renderEmi(graphics: GuiGraphics, stack: CoreModelRecipe.Stack, x: Int, y: Int): Boolean {
                val emiStack = ViewerEmi.Stacks.toEmiStack(stack)
                if (emiStack.isEmpty) return false
                emiStack.render(graphics, x, y, 0f, dev.emi.emi.api.stack.EmiIngredient.RENDER_ICON)
                return true
            }
        }
    }

    /** Sticky notes on the canvas. */
    object Notes {
        enum class NoteAction { NONE, COLOR, DELETE, RESIZE }
        const val BTN_SIZE = 14

        fun renderNotes(graphics: GuiGraphics, graph: CoreModelGraph?, canvasMouseX: Double, canvasMouseY: Double, selectedNoteIds: Set<String>?, screenLeft: Double, screenRight: Double, screenTop: Double, screenBottom: Double) {
            if (graph == null) return
            val font = Minecraft.getInstance().font
            for (note in graph.stickyNotes) {
                if (note.posX + note.width < screenLeft || note.posX > screenRight || note.posY + note.height < screenTop || note.posY > screenBottom) { continue }
                renderSingleNote(graphics, font, note, canvasMouseX, canvasMouseY, if (selectedNoteIds != null && note.id in selectedNoteIds) Toggle.ON else Toggle.OFF)
            }
        }

        /** Header buttons: 0 = delete, 1 = colour. */
        fun buttonX(note: CoreModelBox.Note, i: Int) = note.posX.toInt() + note.width.toInt() - BTN_SIZE - 3 - i * (BTN_SIZE + 2)
        fun overButton(note: CoreModelBox.Note, i: Int, mx: Double, my: Double) = ClientDialog.inside(mx, my, buttonX(note, i), note.posY.toInt() + 2, BTN_SIZE, BTN_SIZE)

        fun renderSingleNote(graphics: GuiGraphics, font: Font, note: CoreModelBox.Note, mouseX: Double, mouseY: Double, selected: Toggle) {
            val x = note.posX.toInt()
            val y = note.posY.toInt()
            val w = note.width.toInt()
            val h = note.height.toInt()
            val color = note.color
            if (selected == Toggle.ON) {
                graphics.renderOutline(x - 2, y - 2, w + 4, h + 4, Theme.alpha(Theme.SELECTED, 0x88))
                graphics.renderOutline(x - 1, y - 1, w + 2, h + 2, Theme.SELECTED)
            }
            val borderCol = Theme.alpha(color, 0xEE)
            graphics.fill(x, y, x + w, y + h, Theme.PANEL)
            graphics.renderOutline(x, y, w, h, borderCol)
            val headerH = CoreModelBox.Note.HEADER_HEIGHT.toInt()
            graphics.fill(x, y, x + w, y + headerH, Theme.alpha(color, 0x99))
            graphics.fill(x, y + headerH - 1, x + w, y + headerH, borderCol)
            graphics.drawString(font, note.title, x + 4, y + 5, Theme.TEXT, true)
            ClientRenderBox.drawBtn(graphics, font, "✕", buttonX(note, 0), y + 2, BTN_SIZE, BTN_SIZE, mouseX, mouseY, Theme.MUTED, Theme.PROBLEM)
            ClientRenderBox.drawColorCycleButton(graphics, buttonX(note, 1), y + 2, BTN_SIZE, BTN_SIZE, if (overButton(note, 1, mouseX, mouseY)) Toggle.ON else Toggle.OFF, color)
            if (note.content.isNotEmpty()) {
                var textY = y + headerH + 5
                for (line in font.split(FormattedText.of(note.content), w - 12)) {
                    if (textY + 9 > y + h - 4) break
                    graphics.drawString(font, line, x + 6, textY, Theme.TEXT, false)
                    textY += 10
                }
            }
            if (!ExportScope.isActive) {
                val gx = x + w - 10
                val gy = y + h - 10
                graphics.fill(gx + 6, gy + 6, gx + 8, gy + 8, borderCol)
                graphics.fill(gx + 3, gy + 6, gx + 5, gy + 8, borderCol)
                graphics.fill(gx + 6, gy + 3, gx + 8, gy + 5, borderCol)
            }
        }

        fun onHeader(note: CoreModelBox.Note, mx: Double, my: Double) = my >= note.posY.toInt() && my <= note.posY.toInt() + CoreModelBox.Note.HEADER_HEIGHT.toInt() && mx >= note.posX.toInt() && mx <= note.posX.toInt() + note.width.toInt()

        fun renderNoteTooltips(graphics: GuiGraphics, font: Font, graph: CoreModelGraph?, canvasMouseX: Double, canvasMouseY: Double, mouseX: Int, mouseY: Int) {
            if (graph == null) return
            for (note in graph.stickyNotes) {
                if (!onHeader(note, canvasMouseX, canvasMouseY)) continue
                if (overButton(note, 0, canvasMouseX, canvasMouseY)) {
                    ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable("gui.gtcalcboard.note.tooltip_delete"), mouseX, mouseY)
                    return
                }
                if (overButton(note, 1, canvasMouseX, canvasMouseY)) {
                    ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable("gui.gtcalcboard.frame.tooltip_color"), mouseX, mouseY)
                    return
                }
            }
        }

        fun getClickedAction(note: CoreModelBox.Note?, mouseX: Double, mouseY: Double): NoteAction {
            if (note == null) return NoteAction.NONE
            val x = note.posX.toInt()
            val y = note.posY.toInt()
            val w = note.width.toInt()
            val h = note.height.toInt()
            if (mouseX >= x + w - 12 && mouseX <= x + w && mouseY >= y + h - 12 && mouseY <= y + h) { return NoteAction.RESIZE }
            if (onHeader(note, mouseX, mouseY)) {
                if (overButton(note, 0, mouseX, mouseY)) return NoteAction.DELETE
                if (overButton(note, 1, mouseX, mouseY)) return NoteAction.COLOR
            }
            return NoteAction.NONE
        }
    }

    /** Grid dots, empty-board watermark, the quick-add marker and the loading card. */
    object Hud {
        /** The three ways to start on an empty page. */
        enum class StartRow(val key: String) { SEARCH("gui.gtcalcboard.empty.search"), IMPORT("gui.gtcalcboard.empty.import"), TUTORIAL("gui.gtcalcboard.empty.tutorial") }
        const val EMPTY_ROW_H = 18
        data class LoadingTask(val title: String, val percent: Int, val indeterminate: Toggle, val statusText: String, val subtitle: String)

        fun renderGridBackground(graphics: GuiGraphics, width: Int, height: Int, panX: Double, panY: Double, zoom: Double) {
            val baseGridSize = CoreStorage.getInstance().gridSnapSize.let { if (it <= 0) 16 else it }
            var visualStep = baseGridSize
            while (visualStep * zoom < 36.0) { visualStep *= 2 }
            val startX = Math.floor((-panX / zoom) / visualStep).toLong() * visualStep
            val endX = Math.ceil(((width - panX) / zoom) / visualStep).toLong() * visualStep
            val startY = Math.floor((-panY / zoom) / visualStep).toLong() * visualStep
            val endY = Math.ceil(((height - panY) / zoom) / visualStep).toLong() * visualStep
            val pose = graphics.pose().last().pose()
            val buffer = beginQuads(graphics)
            val major = baseGridSize * 4
            for (cx in startX..endX step visualStep.toLong()) {
                val sx = (cx * zoom + panX).toFloat()
                if (sx < -2 || sx > width + 2) continue
                for (cy in startY..endY step visualStep.toLong()) {
                    val sy = (cy * zoom + panY).toFloat()
                    if (sy < -2 || sy > height + 2) continue
                    val majorDot = cx % major == 0L && cy % major == 0L
                    val size = if (majorDot) 1.5f else 1.0f
                    quad(buffer, pose, sx, sy, sx + size, sy + size, 0.85f, 0.85f, 0.92f, (if (majorDot) 0x22 else 0x14) / 255.0f)
                }
            }
            endQuads()
        }

        fun emptyStartWidth(font: Font): Int {
            var w = 150
            for (row in StartRow.entries) { w = Math.max(w, font.width(Component.translatable(row.key)) + 20) }
            return w
        }

        /** Which start row of an empty page is under the mouse, or null. */
        fun emptyStartRowAt(font: Font, canvasLeft: Int, width: Int, height: Int, mouseX: Double, mouseY: Double): StartRow? {
            val w = emptyStartWidth(font)
            val x = (canvasLeft + width - w) / 2
            val row = Math.floor((mouseY - height / 2.0) / EMPTY_ROW_H).toInt()
            return if (mouseX >= x && mouseX <= x + w && row >= 0 && row < StartRow.entries.size) StartRow.entries[row] else null
        }

        /** An empty page shows three ways to start instead of a blank board. */
        fun renderEmptyStart(graphics: GuiGraphics, font: Font, canvasLeft: Int, width: Int, height: Int, mouseX: Int, mouseY: Int) {
            val w = emptyStartWidth(font)
            val x = (canvasLeft + width - w) / 2
            val y = height / 2
            val title = text("gui.gtcalcboard.empty.title")
            graphics.drawString(font, title, x + (w - font.width(title)) / 2, y - 16, Theme.MUTED, false)
            val hovered = emptyStartRowAt(font, canvasLeft, width, height, mouseX.toDouble(), mouseY.toDouble())
            for (row in StartRow.entries) {
                val rowY = y + row.ordinal * EMPTY_ROW_H
                graphics.fill(x, rowY, x + w, rowY + EMPTY_ROW_H - 2, if (row == hovered) Theme.ROW_HOVER else Theme.PANEL)
                graphics.renderOutline(x, rowY, w, EMPTY_ROW_H - 2, if (row == hovered) Theme.HOVER_LINE else Theme.LINE)
                graphics.drawString(font, Component.translatable(row.key), x + 10, rowY + 4, if (row == hovered) Theme.TEXT else Theme.MUTED, false)
            }
        }

        fun renderQuickAddMarker(graphics: GuiGraphics, font: Font, qx: Double, qy: Double, canvasMouseX: Double, canvasMouseY: Double, markerHandler: ClientGuiCanvas.QuickAdd?, graph: CoreModelGraph?) {
            graphics.fill((qx - 47).toInt(), (qy - 13).toInt(), (qx + 48).toInt(), (qy + 13).toInt(), Theme.PANEL)
            graphics.renderOutline((qx - 47).toInt(), (qy - 13).toInt(), 95, 26, Theme.LINE)
            hudButton(graphics, font, qx - 44, qy - 10, canvasMouseX, canvasMouseY, "?", Theme.TEXT)
            hudButton(graphics, font, qx - 21, qy - 10, canvasMouseX, canvasMouseY, "↔", Theme.TEXT)
            hudButton(graphics, font, qx + 2, qy - 10, canvasMouseX, canvasMouseY, "▦", Theme.TEXT)
            hudButton(graphics, font, qx + 25, qy - 10, canvasMouseX, canvasMouseY, "▪", Theme.TEXT)
            // Flyout above the ↔ button when the marker came from a dragged wire.
            if (markerHandler == null || !markerHandler.hasQuickAddWireContext()) return
            if (!(canvasMouseX >= qx - 23 && canvasMouseX <= qx + 1 && canvasMouseY >= qy - 62 && canvasMouseY <= qy + 12)) return
            val srcNode = markerHandler.quickAddWireSourceNode
            val portIdx = markerHandler.quickAddWirePortIdx
            val side = markerHandler.quickAddWireSide
            val stats = if (graph != null && srcNode != null) (if (side == Side.INPUT) graph.getInputPortStats(srcNode, portIdx) else graph.getOutputPortStats(srcNode, portIdx)) else null
            // A missing (input) or spare (output) amount adds a supply or drain button below.
            val twoButtons = stats != null && Math.max(0.0, stats.requiredOrProducedRate - stats.connectedRate) > EPS
            val top = if (twoButtons) 60 else 36
            graphics.fill((qx - 23).toInt(), (qy - top).toInt(), (qx + 1).toInt(), (qy - 11).toInt(), Theme.PANEL)
            graphics.renderOutline((qx - 23).toInt(), (qy - top).toInt(), 24, top - 11, Theme.LINE)
            val lowerY = qy - 34
            if (twoButtons) { hudButton(graphics, font, qx - 21, lowerY, canvasMouseX, canvasMouseY, if (side == Side.INPUT) "↑" else "↓", if (side == Side.INPUT) Theme.INPUT else Theme.OUTPUT) }
            hudButton(graphics, font, qx - 21, if (twoButtons) qy - 58 else lowerY, canvasMouseX, canvasMouseY, if (side == Side.INPUT) "∞" else "✕", if (side == Side.INPUT) Theme.INPUT else Theme.VOIDED)
        }

        fun hudButton(graphics: GuiGraphics, font: Font, bx: Double, by: Double, mx: Double, my: Double, icon: String, color: Int) { ClientRenderBox.drawBtn(graphics, font, icon, bx.toInt(), by.toInt(), 20, 20, mx, my, color, color) }

        fun renderCentralLoadingCard(graphics: GuiGraphics, font: Font, screenWidth: Int, screenHeight: Int, anyModalOpen: Toggle, favoritesDockWidget: ClientGuiWidgets.FavoritesDock?) {
            if (anyModalOpen == Toggle.ON) return
            val tasks = ArrayList<LoadingTask>()
            val recipesTitle = text("gui.gtcalcboard.status.task_recipes")
            val inProgress = text("gui.gtcalcboard.status.in_progress")
            if (ClientSearch.Cache.IS_CACHING == Toggle.ON) {
                val phase = ClientSearch.Cache.CACHING_PROGRESS.phase
                val pct = phase.number() * 100 / ClientSearch.Cache.LoadPhase.entries.size
                tasks.add(LoadingTask(recipesTitle, pct, Toggle.OFF, "$pct%", Component.translatable(phase.key()).string))
            }
            else if (favoritesDockWidget != null && favoritesDockWidget.isEmiLoading) { tasks.add(LoadingTask(recipesTitle, 30, Toggle.ON, inProgress, text("gui.gtcalcboard.favorites_dock.loading_emi"))) }
            if (CoreCatalogAddon.Catalog.getInstance().scan == CoreCatalogAddon.Catalog.Scan.RUNNING) {
                val pct = Math.round(CoreCatalogAddon.Catalog.getInstance().exhaustiveProgress * 100.0).toInt()
                tasks.add(LoadingTask(text("gui.gtcalcboard.status.task_addons"), pct, Toggle.OFF, "$pct%", text("gui.gtcalcboard.status.indexing_addons", pct)))
            }
            if (CoreCatalogParts.Structures.load.state != CoreUtil.Load.DONE) { tasks.add(LoadingTask(text("gui.gtcalcboard.status.task_multiblocks"), 50, Toggle.ON, inProgress, text("gui.gtcalcboard.status.indexing_multiblocks"))) }
            if (tasks.isEmpty()) return
            val cardW = 340
            val rowH = 34
            val cardH = 26 + tasks.size * rowH + 4
            val cardX = (screenWidth - cardW) / 2
            val cardY = screenHeight - cardH - 24
            graphics.pose().pushPose()
            graphics.pose().translate(0f, 0f, 450f)
            graphics.fill(cardX, cardY, cardX + cardW, cardY + cardH, Theme.PANEL)
            graphics.fill(cardX, cardY, cardX + cardW, cardY + 20, Theme.BAR)
            graphics.fill(cardX, cardY + 19, cardX + cardW, cardY + 20, Theme.LINE)
            graphics.renderOutline(cardX, cardY, cardW, cardH, Theme.LINE)
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.status.loading_header"), cardX + 8, cardY + 6, Theme.TEXT, false)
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
                if (task.indeterminate == Toggle.ON) {
                    fillW = 45
                    fillX += ((System.currentTimeMillis() % 1500) / 1500.0f * (barW - fillW)).toInt()
                }
                graphics.fill(fillX, barY, fillX + fillW, barY + 3, Theme.POWER)
                curY += rowH
            }
            graphics.pose().popPose()
        }
    }

    /** Draws wires with priority badges and pulse dots, and keeps the hover index. Wires are worked out only on change. */
    class Wires {
        /** One wire as worked out: ends, path, the rate text, and its colour and thickness when not hovered. */
        data class Wire(val edge: ConnectionEdge, val pts: ResolvedWireEndpoints, val from: CoreModelNode, val to: CoreModelNode, val source: String, val path: FloatArray, val n: Int, val box: FloatArray, val mid: FloatArray, val color: Int, val thickness: Float, val sat: Float, val fromEff: Float, val badgeCode: Float, val showPriority: Toggle, val hoverOnly: Toggle, val label: String?, val labelX: Float)
        /** A wire crossing: a gap cut from the under wire, the over wire redrawn across it. By index in the wire list. */
        data class Gap(val over: Int, val under: Int, val overPiece: FloatArray, val underPiece: FloatArray)
        /** A dot where wires p and q from one output part ways. */
        data class Dot(val p: Int, val q: Int, val x: Float, val y: Float)
        /** What the wires were worked out with, besides their ends. Flow is new after every change to the board; cards is a hash of where the cards are, which routes go round. */
        data class Stamp(val graph: CoreModelGraph, val flow: CoreSolver.Flow, val style: WireStyle, val pipes: PipeMod, val unit: RateUnit, val fluids: FluidUnit, val cards: Int)
        data class ResolvedWireEndpoints(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val fromDirX: Float, val toDirX: Float)
        data class PortAnchor(val x: Float, val y: Float, val dirX: Float)
        /** One wire before its path: its ends, what it carries, and from where. Wires from the same output share a source. */
        data class Resolved(val edge: ConnectionEdge, val pts: ResolvedWireEndpoints, val from: CoreModelNode, val to: CoreModelNode, val carried: CoreModelRecipe.Stack?, val source: String, val rate: Double)
        /** A route kept from an earlier frame: what it was worked out for (its ends, the Wire Style and the cards near it) and its points, null where no way was found. */
        data class Route(val key: FloatArray, val path: FloatArray?)
        val wireSpatialIndex = WireIndex()
        var wires: List<Wire> = listOf()
        val gaps = ArrayList<Gap>()
        val dots = ArrayList<Dot>()
        val visible = ArrayList<Wire>()
        var colors = IntArray(0)
        var thick = FloatArray(0)
        var stamp: Stamp? = null
        var dirty = Toggle.ON
        val routes = HashMap<ConnectionEdge, Route>()

        fun markDirty() {
            dirty = Toggle.ON
            Particles.clearCache()
        }

        fun findHoveredWire(canvasMouseX: Double, canvasMouseY: Double, maxDist: Double): ConnectionEdge? {
            for (w in wireSpatialIndex.queryCandidates(canvasMouseX, canvasMouseY, maxDist)) { if (Connections.isPointNearWire(w.path, w.n, canvasMouseX, canvasMouseY, maxDist)) return w.edge }
            return null
        }

        /** Works the wires out again after markDirty, a flow or wire setting change, or a moved wire end. */
        fun update(graph: CoreModelGraph, widgets: (CoreModelNode) -> ClientGuiCard?) {
            val storage = CoreStorage.getInstance()
            var cards = 0
            for (node in graph.nodes) { widgets(node)?.let { cards = 31 * cards + doubleArrayOf(node.posX, node.posY, node.getCardWidth().toDouble(), it.height.toDouble()).contentHashCode() } }
            val now = Stamp(graph, CoreSolver.flow(graph), storage.wireStyle, storage.pipeMod, ClientGuiFormat.activeTimeUnit, ClientGuiFormat.activeFluidUnitMode, cards)
            var same = dirty == Toggle.OFF && now == stamp
            var i = 0
            for (edge in graph.connections) {
                if (!same) break
                val pts = resolveWireEndpointsForWidgets(graph, widgets, edge) ?: continue
                same = i < wires.size && wires[i].edge == edge && wires[i].pts == pts
                i++
            }
            if (same && i == wires.size) return
            stamp = now
            dirty = Toggle.OFF
            rebuild(graph, widgets)
        }

        fun rebuild(graph: CoreModelGraph, widgets: (CoreModelNode) -> ClientGuiCard?) {
            val all = ArrayList<Resolved>()
            val wiresPerOutput = HashMap<String, Int>()
            var maxItem = 0.0
            var maxFluid = 0.0
            // Power wires share a rail per output: its top taker's card top (turbines only count when nothing else takes it) and its total flow.
            val railTop = LinkedHashMap<String, Float>()
            val turbineTop = LinkedHashMap<String, Float>()
            val railFlow = HashMap<String, Double>()
            val power = HashSet<ConnectionEdge>()
            for (edge in graph.connections) {
                val pts = resolveWireEndpointsForWidgets(graph, widgets, edge) ?: continue
                val fromNode = graph.findNodeById(edge.fromNodeId)!!
                val toNode = graph.findNodeById(edge.toNodeId)!!
                val carried = fromNode.outputs.getOrNull(edge.outputIndex)
                val rate = if (carried == null) 0.0 else ClientWebJson.flowRate(graph, edge)
                val source = edge.fromNodeId + "#" + edge.outputIndex
                wiresPerOutput.merge(source, 1) { a, b -> a + b }
                all.add(Resolved(edge, pts, fromNode, toNode, carried, source, rate))
                if (graph.isPowerWire(edge)) {
                    power.add(edge)
                    (if (toNode.isGenerator) turbineTop else railTop).merge(source, toNode.posY.toFloat()) { a, b -> Math.min(a, b) }
                    railFlow.merge(source, rate) { a, b -> a + b }
                    continue
                }
                // An endless supply would make every other wire thin.
                if (fromNode.isInfiniteSupply) continue
                if (carried != null && carried.isFluid) { maxFluid = Math.max(maxFluid, rate) }
                else { maxItem = Math.max(maxItem, rate) }
            }
            turbineTop.forEach { (k, v) -> railTop.putIfAbsent(k, v) }
            // Each rail runs 20 above its top taker, and 8 above the rail before it.
            var railCount = 0
            for (rail in railTop.entries) { rail.setValue(rail.value - 20 - 8 * railCount++) }
            val maxPower = railFlow.values.maxOrNull() ?: 0.0
            val laneOf = Connections.lanes(all.map { it.pts }, all.map { it.source }, all.map { if (it.edge in power) Toggle.ON else Toggle.OFF })
            val paths = shapes(graph, widgets, all, power, railTop, laneOf)
            val font = Minecraft.getInstance().font
            val built = ArrayList<Wire>()
            for (w in all.indices) {
                val wire = all[w]
                val edge = wire.edge
                val rail = edge in power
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
                // A power wire is as thick as its whole rail, so the rail reads as one bar.
                val thickness = if (pipe != null) 1.0f + 0.5f * pipe.step else if (rail) thicknessFor(railFlow.getValue(wire.source), maxPower) else thicknessFor(wire.rate, if (fluid) maxFluid else maxItem)
                // Under-supplied wires shade towards red.
                val color = ClientGui.Colors.interpolateOklab(Theme.PROBLEM, if (rail) Theme.WIRE_POWER else if (fluid) Theme.WIRE_FLUID else Theme.WIRE_ITEM, sat)
                // Priority only means something where one output feeds several wires.
                val showPriority = edge.priority > 0 && wiresPerOutput.getValue(wire.source) > 1
                val label = if (carried == null) null else ClientGuiFormat.formatRate(wire.rate, carried) + (pipe?.tag?.let { " $it" } ?: "")
                // With a priority badge at the midpoint, the rate sits just right of it.
                var labelX = if (showPriority && label != null) mid[0] + 9 + font.width(label) / 2.0f else mid[0]
                if (rail) {
                    // Left of the tap that comes down to the taker. The card's power tile has the number, so it shows on hover only, unless Pipes is on.
                    val tapX = path[2 * n - 4]
                    val railY = path[2 * n - 5]
                    val reach = wire.pts.y2 - railY
                    mid[0] = tapX
                    mid[1] = if (Math.abs(reach) > 40) wire.pts.y2 - Math.signum(reach) * 20 else railY + reach * 0.5f
                    labelX = if (label == null) tapX else tapX - 5 - font.width(label) / 2.0f - (if (showPriority) 9 else 0)
                }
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
                built.add(Wire(edge, wire.pts, wire.from, wire.to, wire.source, path, n, box, mid, color, thickness, sat, fromEff, badgeCode, if (showPriority) Toggle.ON else Toggle.OFF, if (rail && pipe == null) Toggle.ON else Toggle.OFF, label, labelX))
            }
            wires = built
            colors = IntArray(built.size)
            thick = FloatArray(built.size)
            gaps.clear()
            dots.clear()
            if (CoreStorage.getInstance().wireStyle != WireStyle.CURVED) { Connections.addCrossingGaps(built, gaps) }
            Connections.addSplitDots(built, dots)
            wireSpatialIndex.clear()
            for (w in built) { wireSpatialIndex.insert(w) }
        }

        /**
         * Every wire's points: power wires on their rail, the rest in the Wire Style's plain shape, or round the cards when that shape runs through one.
         * A route is kept until its wire's ends or the cards near it change. When a frame's searching runs out, the rest follow on the next frames.
         */
        fun shapes(graph: CoreModelGraph, widgets: (CoreModelNode) -> ClientGuiCard?, all: List<Resolved>, power: Set<ConnectionEdge>, railTop: Map<String, Float>, laneOf: FloatArray): Array<FloatArray> {
            val style = CoreStorage.getInstance().wireStyle
            val cards = ArrayList<FloatArray>()
            for (node in graph.nodes) { widgets(node)?.let { cards.add(floatArrayOf(node.posX.toFloat(), node.posY.toFloat(), node.getCardWidth().toFloat(), it.height.toFloat())) } }
            val shapes = arrayOfNulls<FloatArray>(all.size)
            val keys = arrayOfNulls<FloatArray>(all.size)
            val taken = HashMap<Long, String>()
            val path = FloatArray(Connections.PATH_SIZE)
            for (w in all.indices) {
                val wire = all[w]
                val e = wire.pts
                val n = if (wire.edge in power) Connections.rail(e.x1, e.y1, e.x2, e.y2, e.fromDirX, e.toDirX, railTop.getValue(wire.source), path) else Connections.path(e.x1, e.y1, e.x2, e.y2, e.fromDirX, e.toDirX, laneOf[w], path)
                val shape = path.copyOf(2 * n)
                shapes[w] = shape
                val near = CoreLayout.Router.near(e.x1, e.y1, e.x2, e.y2, cards)
                if (wire.edge in power || !CoreLayout.Router.hits(shape, n, near)) {
                    CoreLayout.Router.mark(shape, wire.source, taken)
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
                        dirty = Toggle.ON
                    } else {
                        val found = router.route(e.x1, e.y1, e.fromDirX, e.x2, e.y2, e.toDirX, Connections.STUB, CoreLayout.Router.near(e.x1, e.y1, e.x2, e.y2, cards), taken, wire.source)
                        kept = Route(key, if (found != null && style == WireStyle.CURVED) CoreLayout.Router.smooth(found) else found)
                        routes[wire.edge] = kept
                    }
                }
                kept?.path?.let { shapes[w] = it }
                CoreLayout.Router.mark(shapes[w]!!, wire.source, taken)
            }
            routes.keys.retainAll(all.mapTo(HashSet()) { it.edge })
            return shapes.requireNoNulls()
        }

        fun renderWires(graphics: GuiGraphics, screen: ClientGuiScreen, graph: CoreModelGraph, canvasMouseX: Double, canvasMouseY: Double, screenLeft: Double, screenRight: Double, screenTop: Double, screenBottom: Double, zoom: Double, widgets: (CoreModelNode) -> ClientGuiCard?) {
            val exporting = ExportScope.isActive
            update(graph, widgets)
            val hoveredEdge = if (exporting) null else findHoveredWire(canvasMouseX, canvasMouseY, 6.0)
            Connections.beginBatch(graphics)
            visible.clear()
            for (i in wires.indices) {
                val w = wires[i]
                val hovered = w.edge == hoveredEdge
                val glow = !hovered && !exporting && ClientTutorial.isWireGlowing(w.from.id, w.to.id)
                colors[i] = if (hovered) Theme.TEXT else if (glow) ClientTutorial.getGlowBorderColor(Theme.POWER) else w.color
                thick[i] = if (hovered) Math.max(2.0f, w.thickness + 0.5f) else if (glow) 3.0f else w.thickness
                val box = w.box
                if (box[2] < screenLeft || box[0] > screenRight || box[3] < screenTop || box[1] > screenBottom) continue
                Connections.addPathToBatch(w.path, w.n, colors[i], thick[i])
                visible.add(w)
            }
            for (g in gaps) {
                Connections.addPathToBatch(g.underPiece, 2, Theme.CANVAS, thick[g.under] + 1.5f)
                Connections.addPathToBatch(g.overPiece, 2, colors[g.over], thick[g.over])
            }
            for (d in dots) { Connections.addDotToBatch(d.x, d.y, Math.max(thick[d.p], thick[d.q]) * 0.5f + 1.5f, colors[d.p]) }
            val wireStart = if (exporting) null else screen.canvasHandler.ctx.wires.wireStartNode
            if (wireStart != null) { renderActiveWireDragging(screen, graph, wireStart, canvasMouseX, canvasMouseY) }
            Connections.endBatch()
            val animMode = CoreStorage.getInstance().wireAnimationMode
            if (!exporting && zoom >= 0.28 && animMode != WireAnimation.DISABLED) { Connections.renderPulseDotsBatch(graphics, visible, animMode) }
            val font = Minecraft.getInstance().font
            val showRates = !exporting && zoom >= 0.6
            for (w in visible) {
                val hovered = w.edge == hoveredEdge
                val label = w.label
                if (label == null || !(showRates && w.hoverOnly == Toggle.OFF || hovered)) continue
                val tw = font.width(label)
                val lx = Math.round(w.labelX - tw / 2.0f)
                val ly = Math.round(w.mid[1] - 4)
                graphics.fill(lx - 3, ly - 2, lx + tw + 3, ly + 10, Theme.CANVAS)
                graphics.drawString(font, label, lx, ly, if (hovered) Theme.TEXT else Theme.MUTED, false)
            }
            if (zoom < 0.28) return
            for (w in visible) {
                if (w.showPriority == Toggle.OFF) continue
                graphics.pose().pushPose()
                graphics.pose().translate(w.mid[0], w.mid[1], 0.0f)
                val scale = ClientGui.crisp(graphics, 0.65f)
                graphics.pose().scale(scale, scale, 1.0f)
                val badge = "P" + w.edge.priority
                val tw = font.width(badge)
                val halfW = tw / 2
                graphics.fill(-halfW - 3, -6, halfW + 3, 6, Theme.CANVAS)
                graphics.renderOutline(-halfW - 3, -6, tw + 6, 12, Theme.SELECTED)
                graphics.drawString(font, badge, -halfW, -4, Theme.SELECTED, false)
                graphics.pose().popPose()
            }
        }

        companion object {
            fun resolvePortAnchor(widgets: (CoreModelNode) -> ClientGuiCard?, node: CoreModelNode?, portIndex: Int, side: Side): PortAnchor {
                if (node == null) { return PortAnchor(0f, 0f, if (side == Side.INPUT) -1.0f else 1.0f) }
                val widget = widgets(node) ?: ClientGuiCard(node, null)
                // Inputs point left and outputs right, mirrored when the card is flipped.
                return PortAnchor(widget.portX(side, portIndex), widget.portY(side, portIndex), if ((side == Side.INPUT) == (node.facing == Facing.FLIPPED)) 1.0f else -1.0f)
            }

            fun resolveWireEndpointsForWidgets(graph: CoreModelGraph, widgets: (CoreModelNode) -> ClientGuiCard?, edge: ConnectionEdge): ResolvedWireEndpoints? {
                val fromNode = graph.findNodeById(edge.fromNodeId) ?: return null
                val toNode = graph.findNodeById(edge.toNodeId) ?: return null
                val from = resolvePortAnchor(widgets, fromNode, edge.outputIndex, Side.OUTPUT)
                val to = resolvePortAnchor(widgets, toNode, edge.inputIndex, Side.INPUT)
                return ResolvedWireEndpoints(from.x, from.y, to.x, to.y, from.dirX, to.dirX)
            }

            /** Five thickness steps, like GregTech's tiny to huge pipes, against the page's biggest flow of that kind. */
            fun thicknessFor(rate: Double, max: Double) = if (max <= 0) 1.5f else 1.0f + 0.5f * Math.round(4 * Math.sqrt(Math.min(1.0, Math.max(0.0, rate) / max)))

            fun calculateSaturationRatio(graph: CoreModelGraph, toNode: CoreModelNode, inputIndex: Int): Float {
                val stats = graph.getInputPortStats(toNode, inputIndex)
                if (stats.wiring == Wiring.UNWIRED) return 1.0f
                val targetReq = if (stats.effectiveRate > EPS) stats.effectiveRate else stats.requiredOrProducedRate
                if (targetReq <= EPS) return 1.0f
                if (stats.connectedRate <= EPS) return 0.0f
                return Math.min(1.0, stats.connectedRate / targetReq).toFloat()
            }

            /** Wire(s) following the mouse while dragging from a slot; all selected slots drag together. A single wire snaps onto the slot it would be wired to. */
            fun renderActiveWireDragging(screen: ClientGuiScreen, graph: CoreModelGraph, wireStart: ClientGuiCard, canvasMouseX: Double, canvasMouseY: Double) {
                val wires = screen.canvasHandler.ctx.wires
                val side = wires.wireStartSide
                val portIdx = wires.wireStartPortIdx
                val mx = canvasMouseX.toFloat()
                val my = canvasMouseY.toFloat()
                if (screen.selectionModel.isPortSelected(wireStart.node.id, side, portIdx) && screen.selectionModel.selectedPorts.size > 1) {
                    for (p in screen.selectionModel.selectedPorts) { graph.findNodeById(p.nodeId)?.let { addDragWire(screen, it, p.portIndex, p.side, mx, my, if (p.side == Side.INPUT) 1.0f else -1.0f, Theme.SELECTED, 2.5f) } }
                    return
                }
                val target = wires.target(canvasMouseX, canvasMouseY)
                val end = if (target != null) resolvePortAnchor(screen::findWidgetForNode, target.card.node, target.index, wires.targetSide()) else PortAnchor(mx, my, if (side == Side.INPUT) 1.0f else -1.0f)
                addDragWire(screen, wireStart.node, portIdx, side, end.x, end.y, end.dirX, if (Screen.hasShiftDown()) Theme.POWER else Theme.SELECTED, 3.0f)
            }

            /** A wire from a slot to (endX, endY), whose end faces endDir. */
            fun addDragWire(screen: ClientGuiScreen, node: CoreModelNode, portIdx: Int, side: Side, endX: Float, endY: Float, endDir: Float, color: Int, thickness: Float) {
                val anchor = resolvePortAnchor(screen::findWidgetForNode, node, portIdx, side)
                if (side == Side.INPUT) { Connections.addWireToBatch(endX, endY, anchor.x, anchor.y, endDir, anchor.dirX, color, thickness) }
                else { Connections.addWireToBatch(anchor.x, anchor.y, endX, endY, anchor.dirX, endDir, color, thickness) }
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
        const val LANE_GAP = 6.0f
        val SCRATCH_PATH = FloatArray(PATH_SIZE)
        val SCRATCH_POINT = FloatArray(2)

        fun beginBatch(graphics: GuiGraphics) {
            activePose = graphics.pose().last().pose()
            activeBatch = beginQuads(graphics)
        }

        /** How far a control point sits from its end: half the span, or a short loop when the wire runs backwards. */
        fun controlOffset(proj: Float) = if (proj >= 0.0f) Math.max(30.0f, proj * 0.5f) else Math.min(65.0f, Math.max(30.0f, 20.0f + Math.sqrt(-proj.toDouble()).toFloat() * 2.2f))

        /**
         * Writes the wire from (x1, y1) to (x2, y2) into out as x, y pairs, in the Wire Style setting, and returns the number of points.
         * dir1X and dir2X are the sides the two slots face: 1 right, -1 left. lane is where the wire runs up or down (from lanes), NaN for halfway.
         */
        fun path(x1: Float, y1: Float, x2: Float, y2: Float, dir1X: Float, dir2X: Float, lane: Float, out: FloatArray): Int {
            val style = CoreStorage.getInstance().wireStyle
            if (style != WireStyle.CURVED) { return corners(x1, y1, x2, y2, dir1X, dir2X, lane, if (style == WireStyle.CIRCUIT) Toggle.ON else Toggle.OFF, out) }
            val cx1 = x1 + controlOffset((x2 - x1) * dir1X) * dir1X
            val cx2 = x2 + controlOffset((x1 - x2) * dir2X) * dir2X
            // Rough length: the average of the chord and the control polygon.
            val length = (Math.hypot((x2 - x1).toDouble(), (y2 - y1).toDouble()) + Math.abs(cx1 - x1) + Math.hypot((cx2 - cx1).toDouble(), (y2 - y1).toDouble()) + Math.abs(x2 - cx2)).toFloat() * 0.5f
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
                if (circuit == Toggle.OFF) {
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

        /** A power wire: out of the slot, up or down to the rail at railY, along it, and down beside the taker into its slot. Straight pieces in every Wire Style. */
        fun rail(x1: Float, y1: Float, x2: Float, y2: Float, d1: Float, d2: Float, railY: Float, o: FloatArray): Int {
            var n = put(o, 0, x1, y1)
            n = put(o, n, x1 + STUB * d1, y1)
            n = put(o, n, x1 + STUB * d1, railY)
            n = put(o, n, x2 + STUB * d2, railY)
            n = put(o, n, x2 + STUB * d2, y2)
            return put(o, n, x2, y2) / 2
        }

        fun forward(a: Float, b: Float, d1: Float, d2: Float) = d1 == -d2 && (b - a) * d1 >= 0

        /**
         * For each wire, the x where it runs up or down, so wires from different outputs never share a line: halfway if that is free,
         * else the nearest free spot a few pixels to either side, within the straight stubs. NaN where there is no such run (curves, backwards wires).
         */
        fun lanes(ends: List<Wires.ResolvedWireEndpoints>, sources: List<String>, onRail: List<Toggle>): FloatArray {
            val lane = FloatArray(ends.size) { Float.NaN }
            if (CoreStorage.getInstance().wireStyle == WireStyle.CURVED) return lane
            val placed = ArrayList<Int>()
            for (i in ends.indices.sortedBy { (ends[it].x1 + ends[it].x2).toDouble() }) {
                val e = ends[i]
                val a = e.x1 + STUB * e.fromDirX
                val b = e.x2 + STUB * e.toDirX
                if (onRail[i] == Toggle.ON || !forward(a, b, e.fromDirX, e.toDirX) || Math.abs(e.y2 - e.y1) < 0.5f) continue
                val m = (e.x1 + e.x2) * 0.5f
                val lo = Math.min(a, b)
                val hi = Math.max(a, b)
                val yLo = Math.min(e.y1, e.y2) - 2
                val yHi = Math.max(e.y1, e.y2) + 2
                lane[i] = m
                for (k in 0..16) {
                    val x = m + (k + 1) / 2 * LANE_GAP * (if (k % 2 == 1) 1 else -1)
                    if (x < lo || x > hi) continue
                    var free = true
                    for (p in placed) {
                        val q = ends[p]
                        if (sources[p] == sources[i] || Math.abs(lane[p] - x) >= LANE_GAP) continue
                        if (Math.min(q.y1, q.y2) < yHi && Math.max(q.y1, q.y2) > yLo) {
                            free = false
                            break
                        }
                    }
                    if (free) {
                        lane[i] = x
                        break
                    }
                }
                placed.add(i)
            }
            return lane
        }

        /** Where wires from different outputs cross, the more upright one bridges the other. */
        fun addCrossingGaps(wires: List<Wires.Wire>, out: MutableList<Wires.Gap>) {
            val hit = FloatArray(2)
            for (i in wires.indices) {
                for (j in i + 1 until wires.size) {
                    val p = wires[i]
                    val q = wires[j]
                    if (p.source == q.source || p.box[0] > q.box[2] || q.box[0] > p.box[2] || p.box[1] > q.box[3] || q.box[1] > p.box[3]) continue
                    val pp = p.path
                    val qp = q.path
                    for (a in 1 until p.n) {
                        for (b in 1 until q.n) {
                            if (!crossing(pp[2 * a - 2], pp[2 * a - 1], pp[2 * a], pp[2 * a + 1], qp[2 * b - 2], qp[2 * b - 1], qp[2 * b], qp[2 * b + 1], hit)) continue
                            val pOver = Math.abs(pp[2 * a + 1] - pp[2 * a - 1]) * pieceLength(qp, b) > Math.abs(qp[2 * b + 1] - qp[2 * b - 1]) * pieceLength(pp, a)
                            val gap = (if (pOver) p else q).thickness * 0.5f + 2.5f
                            out.add(if (pOver) Wires.Gap(i, j, segment(hit, pp, a, gap + 1.0f), segment(hit, qp, b, gap)) else Wires.Gap(j, i, segment(hit, qp, b, gap + 1.0f), segment(hit, pp, a, gap)))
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

        /** Whether pieces a-b and c-d cross away from their ends, with the point into out. */
        fun crossing(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float, dx: Float, dy: Float, out: FloatArray): Boolean {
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
            if (t * lr < 3 || (1 - t) * lr < 3 || u * ls < 3 || (1 - u) * ls < 3) return false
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
                    if (Math.hypot((at[0] - pp[0]).toDouble(), (at[1] - pp[1]).toDouble()) < 1 || Math.hypot((at[0] - pp[2 * p.n - 2]).toDouble(), (at[1] - pp[2 * p.n - 1]).toDouble()) < 1) continue
                    if (out.any { Math.abs(it.x - at[0]) < 1 && Math.abs(it.y - at[1]) < 1 }) continue
                    out.add(Wires.Dot(i, j, at[0], at[1]))
                }
            }
        }

        fun addDotToBatch(x: Float, y: Float, r: Float, color: Int) {
            val batch = activeBatch ?: return
            quad(batch, activePose!!, x - r, y - r, x + r, y + r, ((color shr 16) and 0xFF) / 255.0f, ((color shr 8) and 0xFF) / 255.0f, (color and 0xFF) / 255.0f, ((color shr 24) and 0xFF) / 255.0f)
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

        fun addWireToBatch(x1: Float, y1: Float, x2: Float, y2: Float, dir1X: Float, dir2X: Float, color: Int, thickness: Float) { addPathToBatch(SCRATCH_PATH, path(x1, y1, x2, y2, dir1X, dir2X, Float.NaN, SCRATCH_PATH), color, thickness) }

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
                val periodMs = if (badgeCode == -1.0f) Particles.computeBufferAnimationPeriodMs(fromEff.toDouble()) else if (fromEff < 0.999f && fromEff > 0.0f) Particles.computeDeratedTravelPeriodMs(fromEff) else Particles.BASE_TRAVEL_PERIOD_MS.toFloat()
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
                quad(buffer, pose, dotX - 2.0f, dotY - 2.0f, dotX + 2.0f, dotY + 2.0f, Math.min(1.0f, r + 0.3f), Math.min(1.0f, g + 0.3f), Math.min(1.0f, b + 0.3f), 1.0f)
                if (badgeCode > 1.0f || badgeCode == -1.0f) {
                    badgePositions.add(floatArrayOf(dotX, dotY))
                    badgeTexts.add(if (badgeCode > 1.0f) "${badgeCode.toInt()}x" else "Bx")
                }
            }
            endQuads()
            val font = Minecraft.getInstance().font
            for (i in badgePositions.indices) {
                graphics.pose().pushPose()
                graphics.pose().translate(badgePositions[i][0] + 5.0f, badgePositions[i][1] - 4.0f, 0.0f)
                val scale = ClientGui.crisp(graphics, 0.6f)
                graphics.pose().scale(scale, scale, 1.0f)
                graphics.drawString(font, badgeTexts[i], 0, 0, Theme.TEXT, true)
                graphics.pose().popPose()
            }
        }

        /** In rate-modulated mode a half-fed wire runs its dot over half the period and then waits. */
        fun computeEffectivePulseTime(baseTime: Float, ratio: Float, mode: WireAnimation) = if (mode != WireAnimation.RATE_MODULATED) baseTime else if (ratio <= 0.001f) -1.0f else if (baseTime < ratio) baseTime / ratio else 1.0f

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
            for (i in 1 until n) { if (distanceToSegmentSquared(px, py, p[2 * i - 2].toDouble(), p[2 * i - 1].toDouble(), p[2 * i].toDouble(), p[2 * i + 1].toDouble()) <= maxDist * maxDist) return true }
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
