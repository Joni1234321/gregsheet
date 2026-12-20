package com.gtceu.calcboard.client;
import com.gtceu.calcboard.compat.CompatPipes;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.viewer.ViewerEmi;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreSolver.Wiring;
import com.gtceu.calcboard.core.CoreModelNode.Facing;
import com.gtceu.calcboard.core.CoreModelTypes.Side;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.*;
import net.minecraft.world.level.material.*;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import com.gtceu.calcboard.client.ClientGui.Theme;
import static com.gtceu.calcboard.core.CoreUtil.Numbers.EPS;
import static com.gtceu.calcboard.core.CoreUtil.*;
public final class ClientRender {
    private ClientRender() {}

    /** Starts a batch of coloured quads drawn straight to the tesselator. */
    private static BufferBuilder beginQuads(GuiGraphics graphics) {
        graphics.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.disableDepthTest();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buffer = Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        return buffer;
    }

    private static void endQuads() {
        Tesselator.getInstance().end();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    private static void quad(BufferBuilder buffer, Matrix4f pose, float x0, float y0, float x1, float y1, float r, float g, float b, float a) {
        buffer.vertex(pose, x0, y0, 0.0f).color(r, g, b, a).endVertex();
        buffer.vertex(pose, x1, y0, 0.0f).color(r, g, b, a).endVertex();
        buffer.vertex(pose, x1, y1, 0.0f).color(r, g, b, a).endVertex();
        buffer.vertex(pose, x0, y1, 0.0f).color(r, g, b, a).endVertex();
    }

    /** Draws the board: Boxes, notes, wires, then cards with selected cards on top. */
    public static class Canvas {
        public void renderCanvasScene(GuiGraphics graphics, ClientGuiScreen screen, CoreModelGraph graph, List<ClientGuiCard> nodeWidgets, Wires wireRenderer, ClientGuiInput canvasHandler, double panX, double panY, double zoom, int width, int height, double mouseX, double mouseY, float partialTicks) {
            if (graph == null) return;
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            graphics.pose().pushPose();
            graphics.pose().translate((float) panX, (float) panY, 0.0f);
            graphics.pose().scale((float) zoom, (float) zoom, 1.0f);
            double canvasMouseX = screen.toCanvasX(mouseX);
            double canvasMouseY = screen.toCanvasY(mouseY);
            double screenLeft = -panX / zoom - 100;
            double screenRight = (-panX + width) / zoom + 100;
            double screenTop = -panY / zoom - 100;
            double screenBottom = (-panY + height) / zoom + 100;
            boolean showDebug = CoreStorage.getInstance().isShowDebugInfo();
            ClientGui.Profiler profiler = ClientGui.Profiler.INSTANCE;
            if (showDebug) profiler.startSection("Frames");
            ClientRenderBox.renderBoxes(graphics, graph, canvasMouseX, canvasMouseY, null, screen.selectionModel.selectedBoxIds, screenLeft, screenRight, screenTop, screenBottom);
            Notes.renderNotes(graphics, graph, canvasMouseX, canvasMouseY, screen.selectionModel.selectedNoteIds, screenLeft, screenRight, screenTop, screenBottom);
            if (showDebug) profiler.startSection("Wires");
            wireRenderer.renderWires(graphics, screen, graph, canvasMouseX, canvasMouseY, screenLeft, screenRight, screenTop, screenBottom, zoom, screen::findWidgetForNode);
            if (showDebug) profiler.startSection("Nodes");
            float topZ = renderNodeWidgets(graphics, screen, nodeWidgets, canvasMouseX, canvasMouseY, screenLeft, screenRight, screenTop, screenBottom, partialTicks);
            graphics.flush();
            RenderSystem.disableDepthTest();
            if (canvasHandler != null) {
                canvasHandler.ctx.quickAdd.checkMarkerCursorDistance(canvasMouseX, canvasMouseY);
                if (canvasHandler.ctx.quickAdd.hasQuickAddMarker()) { Hud.renderQuickAddMarker(graphics, Minecraft.getInstance().font, canvasHandler.ctx.quickAdd.quickAddMarkerCanvasX, canvasHandler.ctx.quickAdd.quickAddMarkerCanvasY, canvasMouseX, canvasMouseY, canvasHandler.ctx.quickAdd, graph); }
                graphics.pose().pushPose();
                graphics.pose().translate(0.0f, 0.0f, topZ + 20.0f);
                renderTakers(graphics, canvasHandler.ctx.wires, canvasMouseX, canvasMouseY, screenLeft, screenRight, screenTop, screenBottom);
                canvasHandler.renderMarquee(graphics);
                graphics.pose().popPose();
            }
            graphics.pose().popPose();
            graphics.flush();
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            RenderSystem.disableDepthTest();
        }

        /** While a wire is held: a soft breathing outline round every card that takes it and round each slot that does; the slot it would go to now is steady and brighter. */
        private static void renderTakers(GuiGraphics graphics, ClientGuiWires.Interaction wires, double canvasMouseX, double canvasMouseY, double left, double right, double top, double bottom) {
            if (wires.wireStartNode == null || wires.takers.isEmpty()) return;
            float breath = 0.65f + 0.35f * (float) Math.sin(System.currentTimeMillis() / 1000.0 * Math.PI * 1.4);
            ClientGuiWires.Interaction.Taker target = wires.target(canvasMouseX, canvasMouseY);
            for (ClientGuiCard card : wires.takerCards) {
                var b = card.getLayoutBounds().cardBounds;
                if (b.x() + b.width() >= left && b.x() <= right && b.y() + b.height() >= top && b.y() <= bottom) { glow(graphics, b.x() - 1, b.y() - 1, b.width() + 2, b.height() + 2, 0.55f * breath, 0); }
            }
            for (ClientGuiWires.Interaction.Taker t : wires.takers) {
                var p = t.card().getLayoutBounds().findPort(wires.targetSide(), t.index());
                if (p == null || p.slotBounds().x() > right || p.slotBounds().x() + p.slotBounds().width() < left || p.slotBounds().y() > bottom || p.slotBounds().y() + p.slotBounds().height() < top) continue;
                boolean there = t.equals(target);
                glow(graphics, p.slotBounds().x(), p.slotBounds().y(), p.slotBounds().width(), p.slotBounds().height(), there ? 1.0f : breath, there ? 70 : 30);
            }
        }

        /** An outline in the accept colour with three fading rings outside it, and a fill when fillAlpha is above 0. */
        private static void glow(GuiGraphics graphics, int x, int y, int w, int h, float strength, int fillAlpha) {
            if (fillAlpha > 0) graphics.fill(x, y, x + w, y + h, Theme.alpha(Theme.POWER, (int) (fillAlpha * strength)));
            graphics.renderOutline(x, y, w, h, Theme.alpha(Theme.POWER, (int) (230 * strength)));
            for (int i = 1; i <= 3; i++) graphics.renderOutline(x - i, y - i, w + 2 * i, h + 2 * i, Theme.alpha(Theme.POWER, (int) (90 * strength * (4 - i) / 4)));
        }

        private float renderNodeWidgets(GuiGraphics graphics, ClientGuiScreen screen, List<ClientGuiCard> nodeWidgets, double canvasMouseX, double canvasMouseY, double screenLeft, double screenRight, double screenTop, double screenBottom, float partialTicks) {
            if (blank(nodeWidgets)) return 1.0f;
            CoreModelGraph graph = screen.getGraph();
            var deferredSelected = new ArrayList<ClientGuiCard>();
            for (int i = 0; i < nodeWidgets.size(); i++) {
                ClientGuiCard widget = nodeWidgets.get(i);
                String id = widget.node.id;
                if (screen.selectionModel.isSelected(id)) { deferredSelected.add(widget); }
                else if (isWithinViewport(widget, screenLeft, screenRight, screenTop, screenBottom)) { renderSingleNode(graphics, widget, (float) (i * 0.5f + 1.0f), canvasMouseX, canvasMouseY, partialTicks); }
            }
            float topZ = (float) (nodeWidgets.size() * 0.5f + 1.0f);
            if (!deferredSelected.isEmpty()) {
                float selectedBaseZ = topZ + 50.0f;
                for (int i = 0; i < deferredSelected.size(); i++) {
                    ClientGuiCard widget = deferredSelected.get(i);
                    if (isWithinViewport(widget, screenLeft, screenRight, screenTop, screenBottom)) { renderSingleNode(graphics, widget, selectedBaseZ + (float) (i * 0.5f), canvasMouseX, canvasMouseY, partialTicks); }
                }
                topZ = selectedBaseZ + (float) (deferredSelected.size() * 0.5f);
            }
            return topZ;
        }

        private boolean isWithinViewport(ClientGuiCard widget, double left, double right, double top, double bottom) {
            double nx = widget.node.posX;
            double ny = widget.node.posY;
            return nx + widget.node.getCardWidth() >= left && nx <= right && ny + widget.getHeight() >= top && ny <= bottom;
        }

        private void renderSingleNode(GuiGraphics graphics, ClientGuiCard widget, float zOffset, double mouseX, double mouseY, float partialTicks) {
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            graphics.pose().pushPose();
            graphics.pose().translate(0.0f, 0.0f, zOffset);
            widget.render(graphics, (int) mouseX, (int) mouseY, partialTicks);
            graphics.pose().popPose();
        }
    }

    /** Render-thread-local presentation override; never changes the live board or its selection. */
    public static final class ExportScope implements AutoCloseable {
        private static final ThreadLocal<Boolean> ACTIVE = ThreadLocal.withInitial(() -> false);
        private final Toggle previous = ACTIVE.get() ? Toggle.ON : Toggle.OFF;
        public ExportScope() { ACTIVE.set(true); }
        public static boolean isActive() { return ACTIVE.get(); }

        @Override public void close() {
            if (previous == Toggle.ON) ACTIVE.set(true);
            else ACTIVE.remove();
        }
    }

    /** Pulse timing: fast recipes are batched into one dot, buffers charge, and slow machines slow their dots. */
    private static final class Particles {
        static final double BASE_TRAVEL_PERIOD_MS = 1600.0;
        private static final Map<String, Integer> BATCH_MULTIPLIER_CACHE = new ConcurrentHashMap<>();
        static void clearCache() { BATCH_MULTIPLIER_CACHE.clear(); }

        static int getBatchMultiplier(CoreModelNode node) {
            return BATCH_MULTIPLIER_CACHE.computeIfAbsent(node.id, id -> {
                double cycleSec = node.role.getEffectiveDurationSeconds();
                return cycleSec <= EPS || cycleSec >= 1.0 ? 1 : (int) Math.ceil(1.0 / cycleSec);
            });
        }

        static float computeBufferAnimationPeriodMs(double chargeDurationSec) {
            if (chargeDurationSec <= EPS) return (float) BASE_TRAVEL_PERIOD_MS;
            return (float) Math.max(1000.0, chargeDurationSec * 1000.0);
        }

        static float computeDeratedTravelPeriodMs(float machineEfficiency) {
            float eff = clamp(machineEfficiency, 0.05f, 1.0f);
            return (float) (BASE_TRAVEL_PERIOD_MS / eff);
        }
    }

    /** Uniform grid over the wires so hover tests only check nearby ones. */
    public static final class WireIndex {
        private static final int CELL_SIZE = 128;
        private final Map<Long, List<Wires.Wire>> grid = new HashMap<>();
        private static long key(int cx, int cy) { return (((long) cx) << 32) | (cy & 0xFFFFFFFFL); }
        private static int cell(double v) { return (int) Math.floor(v / CELL_SIZE); }
        void clear() { grid.clear(); }

        void insert(Wires.Wire wire) {
            float[] box = wire.box();
            for (int cx = cell(box[0]); cx <= cell(box[2]); cx++) {
                for (int cy = cell(box[1]); cy <= cell(box[3]); cy++) { grid.computeIfAbsent(key(cx, cy), k -> new ArrayList<>()).add(wire); }
            }
        }

        Collection<Wires.Wire> queryCandidates(double mouseX, double mouseY, double radius) {
            var candidates = new LinkedHashSet<Wires.Wire>();
            for (int cx = cell(mouseX - radius); cx <= cell(mouseX + radius); cx++) {
                for (int cy = cell(mouseY - radius); cy <= cell(mouseY + radius); cy++) {
                    var list = grid.get(key(cx, cy));
                    if (list != null) { candidates.addAll(list); }
                }
            }
            return candidates;
        }
    }

    /** Draws item and fluid icons, caching the sprite lookups. */
    public static final class Ingredients {
        private record CachedFluid(net.minecraft.client.renderer.texture.TextureAtlasSprite sprite, float r, float g, float b, float a) {}
        private record CachedItem(ItemStack itemStack, net.minecraft.client.renderer.texture.TextureAtlasSprite sprite, float r, float g, float b, float a) {}
        private static final Map<Fluid, net.minecraftforge.fluids.FluidStack> FLUID_STACK_CACHE = new ConcurrentHashMap<>();
        private static final Map<ResourceLocation, CachedFluid> FLUID_RENDER_CACHE = new ConcurrentHashMap<>();
        private static final Map<ResourceLocation, CachedItem> ITEM_RENDER_CACHE = new ConcurrentHashMap<>();
        private static final Map<Integer, ItemStack> PROGRAMMED_CIRCUIT_STACK_CACHE = new ConcurrentHashMap<>();
        private static final java.lang.reflect.Method INT_CIRCUIT_STACK_METHOD;

        static {
            java.lang.reflect.Method m = null;
            try {
                m = Class.forName("com.gregtechceu.gtceu.common.item.IntCircuitBehaviour").getMethod("stack", int.class);
                m.setAccessible(true);
            } catch (Throwable ignored) {}
            INT_CIRCUIT_STACK_METHOD = m;
        }

        private Ingredients() {}

        public static ItemStack getProgrammedCircuitStack(int circuit) {
            if (circuit < 0) return ItemStack.EMPTY;
            return PROGRAMMED_CIRCUIT_STACK_CACHE.computeIfAbsent(circuit, c -> {
                if (INT_CIRCUIT_STACK_METHOD != null) {
                    try {
                        if (INT_CIRCUIT_STACK_METHOD.invoke(null, (int) c) instanceof ItemStack is && !is.isEmpty()) { return is; }
                    } catch (Throwable ignored) {}
                }
                var item = item(id("gtceu:programmed_circuit"));
                if (item == null || item == Items.AIR) { item = Items.REPEATER; }
                ItemStack stack = new ItemStack(item);
                stack.getOrCreateTag().putInt("Configuration", c);
                return stack;
            });
        }

        public static void render(GuiGraphics graphics, CoreModelRecipe.Stack stack, int x, int y) {
            if (stack == null) return;
            try {
                // A fluid is a solid square, so it sits 1px in to leave the slot frame showing, as an item's transparent edge does.
                if (stack.isFluid() ? renderFluid(graphics, stack.id, x + 1, y + 1, 14) : renderItem(graphics, stack.id, x, y)) { return; }
                if (CoreUtil.ModCompat.isEmiLoaded()) {
                    try {
                        if (EmiRenderHelper.renderEmi(graphics, stack, x, y)) { return; }
                    } catch (Throwable ignored) {}
                }
                if (stack.isFluid()) graphics.fill(x + 1, y + 1, x + 15, y + 15, Theme.WIRE_FLUID);
                else graphics.fill(x, y, x + 16, y + 16, Theme.WIRE_ITEM);
            } catch (Throwable ignored) {}
        }

        private static boolean renderItem(GuiGraphics graphics, ResourceLocation id, int x, int y) {
            if (id == null) return false;
            CachedItem cached = ITEM_RENDER_CACHE.computeIfAbsent(id, Ingredients::computeItem);
            if (cached == null) return false;
            if (cached.sprite() != null) { graphics.blit(x, y, 0, 16, 16, cached.sprite(), cached.r(), cached.g(), cached.b(), cached.a()); }
            else { graphics.renderItem(cached.itemStack(), x, y); }
            return true;
        }

        public static boolean renderItemStack(GuiGraphics graphics, ItemStack stack, int x, int y) {
            if (blank(stack)) return false;
            if (!stack.hasTag()) {
                ResourceLocation id = keyOf(stack.getItem());
                if (id != null) { return renderItem(graphics, id, x, y); }
            }
            graphics.renderItem(stack, x, y);
            return true;
        }

        /** Flat single-layer items are drawn as a tinted sprite, which is much cheaper than a full item render. */
        private static CachedItem computeItem(ResourceLocation id) {
            try {
                var item = item(id);
                if (item == null || item == Items.AIR) {
                    var block = block(id);
                    if (block != null && block.asItem() != Items.AIR) { item = block.asItem(); }
                }
                if (item == null || item == Items.AIR) return null;
                ItemStack stack = new ItemStack(item);
                var mc = Minecraft.getInstance();
                var model = mc.getItemRenderer().getModel(stack, null, null, 0);
                var sprite = model == null || model.isGui3d() || model.isCustomRenderer() ? null : model.getParticleIcon(net.minecraftforge.client.model.data.ModelData.EMPTY);
                if (sprite == null || hasMultipleTintLayers(model.getQuads(null, null, net.minecraft.util.RandomSource.create(42), net.minecraftforge.client.model.data.ModelData.EMPTY, null))) { return new CachedItem(stack, null, 1.0f, 1.0f, 1.0f, 1.0f); }
                int tint = mc.getItemColors().getColor(stack, 0);
                if (tint == -1) { return new CachedItem(stack, sprite, 1.0f, 1.0f, 1.0f, 1.0f); }
                return new CachedItem(stack, sprite, ((tint >> 16) & 0xFF) / 255.0f, ((tint >> 8) & 0xFF) / 255.0f, (tint & 0xFF) / 255.0f, Math.max(0.01f, ((tint >> 24) & 0xFF) / 255.0f));
            } catch (Throwable ignored) { return null; }
        }

        private static boolean hasMultipleTintLayers(List<net.minecraft.client.renderer.block.model.BakedQuad> quads) {
            if (quads == null) return false;
            for (var quad : quads) {
                if (quad.isTinted() && quad.getTintIndex() > 0) { return true; }
            }
            return false;
        }

        public static boolean renderFluid(GuiGraphics graphics, ResourceLocation id, int x, int y, int size) {
            if (id == null) return false;
            CachedFluid cached = FLUID_RENDER_CACHE.computeIfAbsent(id, Ingredients::computeFluid);
            if (cached == null) return false;
            graphics.blit(x, y, 0, size, size, cached.sprite(), cached.r(), cached.g(), cached.b(), cached.a());
            return true;
        }

        private static Fluid resolveFluid(ResourceLocation id) {
            var fluid = fluid(id);
            if (fluid != null && fluid != Fluids.EMPTY) { return fluid; }
            for (String ns : new String[]{"gtceu", "start_core", "gtceu_start"}) {
                var alt = fluid(id(ns + ":" + id.getPath()));
                if (alt != null && alt != Fluids.EMPTY) { return alt; }
            }
            return null;
        }

        private static CachedFluid computeFluid(ResourceLocation id) {
            try {
                var fluid = resolveFluid(id);
                if (fluid == null) return null;
                var ext = net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions.of(fluid);
                var fs = FLUID_STACK_CACHE.computeIfAbsent(fluid, f -> new net.minecraftforge.fluids.FluidStack(f, 1000));
                ResourceLocation stillTexture = ext.getStillTexture(fs);
                if (stillTexture == null) { stillTexture = ext.getStillTexture(); }
                if (stillTexture == null) return null;
                var sprite = Minecraft.getInstance().getTextureAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS).apply(stillTexture);
                if (sprite == null) return null;
                int tint = ext.getTintColor(fs);
                if ((tint == 0xFFFFFFFF || tint == 0) && ext.getTintColor() != 0) { tint = ext.getTintColor(); }
                return new CachedFluid(sprite, ((tint >> 16) & 0xFF) / 255.0f, ((tint >> 8) & 0xFF) / 255.0f, (tint & 0xFF) / 255.0f, Math.max(0.01f, ((tint >> 24) & 0xFF) / 255.0f));
            } catch (Throwable ignored) { return null; }
        }

        private static class EmiRenderHelper {
            private static boolean renderEmi(GuiGraphics graphics, CoreModelRecipe.Stack stack, int x, int y) {
                dev.emi.emi.api.stack.EmiStack emiStack = ViewerEmi.Stacks.toEmiStack(stack);
                if (emiStack.isEmpty()) return false;
                emiStack.render(graphics, x, y, 0, dev.emi.emi.api.stack.EmiIngredient.RENDER_ICON);
                return true;
            }
        }
    }

    /** Sticky notes on the canvas. */
    public static class Notes {
        public enum NoteAction {
            NONE, COLOR, DELETE, RESIZE
        }

        private static final int BTN_SIZE = 14;

        public static void renderNotes(GuiGraphics graphics, CoreModelGraph graph, double canvasMouseX, double canvasMouseY, Set<String> selectedNoteIds, double screenLeft, double screenRight, double screenTop, double screenBottom) {
            if (graph == null) return;
            Font font = Minecraft.getInstance().font;
            for (CoreModelBox.Note note : graph.getStickyNotes()) {
                if (note == null) continue;
                double nx = note.posX;
                double ny = note.posY;
                if (nx + note.width < screenLeft || nx > screenRight || ny + note.height < screenTop || ny > screenBottom) { continue; }
                renderSingleNote(graphics, font, note, canvasMouseX, canvasMouseY, selectedNoteIds != null && selectedNoteIds.contains(note.id) ? Toggle.ON : Toggle.OFF);
            }
        }

        /** Header buttons: 0 = delete, 1 = colour. */
        private static int buttonX(CoreModelBox.Note note, int i) { return (int) note.posX + (int) note.width - BTN_SIZE - 3 - i * (BTN_SIZE + 2); }
        private static boolean overButton(CoreModelBox.Note note, int i, double mx, double my) { return ClientDialog.inside(mx, my, buttonX(note, i), (int) note.posY + 2, BTN_SIZE, BTN_SIZE); }

        private static void renderSingleNote(GuiGraphics graphics, Font font, CoreModelBox.Note note, double mouseX, double mouseY, Toggle selected) {
            int x = (int) note.posX;
            int y = (int) note.posY;
            int w = (int) note.width;
            int h = (int) note.height;
            int color = note.color;
            if (selected == Toggle.ON) {
                graphics.renderOutline(x - 2, y - 2, w + 4, h + 4, Theme.alpha(Theme.SELECTED, 0x88));
                graphics.renderOutline(x - 1, y - 1, w + 2, h + 2, Theme.SELECTED);
            }
            int borderCol = Theme.alpha(color, 0xEE);
            graphics.fill(x, y, x + w, y + h, Theme.PANEL);
            graphics.renderOutline(x, y, w, h, borderCol);
            int headerH = (int) CoreModelBox.Note.HEADER_HEIGHT;
            graphics.fill(x, y, x + w, y + headerH, Theme.alpha(color, 0x99));
            graphics.fill(x, y + headerH - 1, x + w, y + headerH, borderCol);
            graphics.drawString(font, note.title, x + 4, y + 5, Theme.TEXT, true);
            ClientRenderBox.drawBtn(graphics, font, "✕", buttonX(note, 0), y + 2, BTN_SIZE, BTN_SIZE, mouseX, mouseY, Theme.MUTED, Theme.PROBLEM);
            ClientRenderBox.drawColorCycleButton(graphics, buttonX(note, 1), y + 2, BTN_SIZE, BTN_SIZE, overButton(note, 1, mouseX, mouseY) ? Toggle.ON : Toggle.OFF, color);
            if (!blank(note.content)) {
                int textY = y + headerH + 5;
                for (FormattedCharSequence line : font.split(FormattedText.of(note.content), w - 12)) {
                    if (textY + 9 > y + h - 4) break;
                    graphics.drawString(font, line, x + 6, textY, Theme.TEXT, false);
                    textY += 10;
                }
            }
            if (!ExportScope.isActive()) {
                int gx = x + w - 10;
                int gy = y + h - 10;
                graphics.fill(gx + 6, gy + 6, gx + 8, gy + 8, borderCol);
                graphics.fill(gx + 3, gy + 6, gx + 5, gy + 8, borderCol);
                graphics.fill(gx + 6, gy + 3, gx + 8, gy + 5, borderCol);
            }
        }

        private static boolean onHeader(CoreModelBox.Note note, double mx, double my) {
            int x = (int) note.posX;
            int y = (int) note.posY;
            return my >= y && my <= y + (int) CoreModelBox.Note.HEADER_HEIGHT && mx >= x && mx <= x + (int) note.width;
        }

        public static void renderNoteTooltips(GuiGraphics graphics, Font font, CoreModelGraph graph, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
            if (graph == null) return;
            for (CoreModelBox.Note note : graph.getStickyNotes()) {
                if (!onHeader(note, canvasMouseX, canvasMouseY)) continue;
                if (overButton(note, 0, canvasMouseX, canvasMouseY)) {
                    ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable("gui.gtcalcboard.note.tooltip_delete"), mouseX, mouseY);
                    return;
                }
                if (overButton(note, 1, canvasMouseX, canvasMouseY)) {
                    ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable("gui.gtcalcboard.frame.tooltip_color"), mouseX, mouseY);
                    return;
                }
            }
        }

        public static NoteAction getClickedAction(CoreModelBox.Note note, double mouseX, double mouseY) {
            if (note == null) return NoteAction.NONE;
            int x = (int) note.posX;
            int y = (int) note.posY;
            int w = (int) note.width;
            int h = (int) note.height;
            if (mouseX >= x + w - 12 && mouseX <= x + w && mouseY >= y + h - 12 && mouseY <= y + h) { return NoteAction.RESIZE; }
            if (onHeader(note, mouseX, mouseY)) {
                if (overButton(note, 0, mouseX, mouseY)) return NoteAction.DELETE;
                if (overButton(note, 1, mouseX, mouseY)) return NoteAction.COLOR;
            }
            return NoteAction.NONE;
        }
    }

    /** Grid dots, empty-board watermark, the quick-add marker and the loading card. */
    public static class Hud {
        public static void renderGridBackground(GuiGraphics graphics, int width, int height, double panX, double panY, double zoom) {
            int baseGridSize = CoreStorage.getInstance().getGridSnapSize();
            if (baseGridSize <= 0) baseGridSize = 16;
            int visualStep = baseGridSize;
            while (visualStep * zoom < 36.0) { visualStep *= 2; }
            long startX = (long) Math.floor((-panX / zoom) / visualStep) * visualStep;
            long endX = (long) Math.ceil(((width - panX) / zoom) / visualStep) * visualStep;
            long startY = (long) Math.floor((-panY / zoom) / visualStep) * visualStep;
            long endY = (long) Math.ceil(((height - panY) / zoom) / visualStep) * visualStep;
            Matrix4f pose = graphics.pose().last().pose();
            BufferBuilder buffer = beginQuads(graphics);
            int major = baseGridSize * 4;
            for (long cx = startX; cx <= endX; cx += visualStep) {
                float sx = (float) (cx * zoom + panX);
                if (sx < -2 || sx > width + 2) continue;
                for (long cy = startY; cy <= endY; cy += visualStep) {
                    float sy = (float) (cy * zoom + panY);
                    if (sy < -2 || sy > height + 2) continue;
                    boolean majorDot = cx % major == 0 && cy % major == 0;
                    float size = majorDot ? 1.5f : 1.0f;
                    quad(buffer, pose, sx, sy, sx + size, sy + size, 0.85f, 0.85f, 0.92f, (majorDot ? 0x22 : 0x14) / 255.0f);
                }
            }
            endQuads();
        }

        /** The three ways to start on an empty page. */
        public enum StartRow {
            SEARCH("gui.gtcalcboard.empty.search"), IMPORT("gui.gtcalcboard.empty.import"), TUTORIAL("gui.gtcalcboard.empty.tutorial");
            final String key;
            StartRow(String key) { this.key = key; }
        }
        private static final int EMPTY_ROW_H = 18;

        private static int emptyStartWidth(Font font) {
            int w = 150;
            for (StartRow row : StartRow.values()) w = Math.max(w, font.width(Component.translatable(row.key)) + 20);
            return w;
        }

        /** Which start row of an empty page is under the mouse, or null. */
        public static StartRow emptyStartRowAt(Font font, int canvasLeft, int width, int height, double mouseX, double mouseY) {
            int w = emptyStartWidth(font);
            int x = (canvasLeft + width - w) / 2;
            int row = (int) Math.floor((mouseY - height / 2.0) / EMPTY_ROW_H);
            return mouseX >= x && mouseX <= x + w && row >= 0 && row < StartRow.values().length ? StartRow.values()[row] : null;
        }

        /** An empty page shows three ways to start instead of a blank board. */
        public static void renderEmptyStart(GuiGraphics graphics, Font font, int canvasLeft, int width, int height, int mouseX, int mouseY) {
            int w = emptyStartWidth(font);
            int x = (canvasLeft + width - w) / 2;
            int y = height / 2;
            String title = text("gui.gtcalcboard.empty.title");
            graphics.drawString(font, title, x + (w - font.width(title)) / 2, y - 16, Theme.MUTED, false);
            StartRow hovered = emptyStartRowAt(font, canvasLeft, width, height, mouseX, mouseY);
            for (StartRow row : StartRow.values()) {
                int rowY = y + row.ordinal() * EMPTY_ROW_H;
                graphics.fill(x, rowY, x + w, rowY + EMPTY_ROW_H - 2, row == hovered ? Theme.ROW_HOVER : Theme.PANEL);
                graphics.renderOutline(x, rowY, w, EMPTY_ROW_H - 2, row == hovered ? Theme.HOVER_LINE : Theme.LINE);
                graphics.drawString(font, Component.translatable(row.key), x + 10, rowY + 4, row == hovered ? Theme.TEXT : Theme.MUTED, false);
            }
        }

        static void renderQuickAddMarker(GuiGraphics graphics, Font font, double qx, double qy, double canvasMouseX, double canvasMouseY, ClientGuiCanvas.QuickAdd markerHandler, CoreModelGraph graph) {
            graphics.fill((int) (qx - 47), (int) (qy - 13), (int) (qx + 48), (int) (qy + 13), Theme.PANEL);
            graphics.renderOutline((int) (qx - 47), (int) (qy - 13), 95, 26, Theme.LINE);
            hudButton(graphics, font, qx - 44, qy - 10, canvasMouseX, canvasMouseY, "?", Theme.TEXT);
            hudButton(graphics, font, qx - 21, qy - 10, canvasMouseX, canvasMouseY, "↔", Theme.TEXT);
            hudButton(graphics, font, qx + 2, qy - 10, canvasMouseX, canvasMouseY, "▦", Theme.TEXT);
            hudButton(graphics, font, qx + 25, qy - 10, canvasMouseX, canvasMouseY, "▪", Theme.TEXT);
            // Flyout above the ↔ button when the marker came from a dragged wire.
            if (markerHandler == null || !markerHandler.hasQuickAddWireContext()) return;
            if (!(canvasMouseX >= qx - 23 && canvasMouseX <= qx + 1 && canvasMouseY >= qy - 62 && canvasMouseY <= qy + 12)) return;
            CoreModelNode srcNode = markerHandler.quickAddWireSourceNode;
            int portIdx = markerHandler.quickAddWirePortIdx;
            Side side = markerHandler.quickAddWireSide;
            CoreSolver.PortFlowStats stats = (graph != null && srcNode != null) ? (side == Side.INPUT ? graph.getInputPortStats(srcNode, portIdx) : graph.getOutputPortStats(srcNode, portIdx)) : null;
            // A missing (input) or spare (output) amount adds a supply or drain button below.
            boolean twoButtons = stats != null && Math.max(0.0, stats.requiredOrProducedRate() - stats.connectedRate()) > EPS;
            int top = twoButtons ? 60 : 36;
            graphics.fill((int) (qx - 23), (int) (qy - top), (int) (qx + 1), (int) (qy - 11), Theme.PANEL);
            graphics.renderOutline((int) (qx - 23), (int) (qy - top), 24, top - 11, Theme.LINE);
            double lowerY = qy - 34;
            if (twoButtons) { hudButton(graphics, font, qx - 21, lowerY, canvasMouseX, canvasMouseY, side == Side.INPUT ? "↑" : "↓", side == Side.INPUT ? Theme.INPUT : Theme.OUTPUT); }
            hudButton(graphics, font, qx - 21, twoButtons ? qy - 58 : lowerY, canvasMouseX, canvasMouseY, side == Side.INPUT ? "∞" : "✕", side == Side.INPUT ? Theme.INPUT : Theme.VOIDED);
        }

        private static void hudButton(GuiGraphics graphics, Font font, double bx, double by, double mx, double my, String icon, int color) { ClientRenderBox.drawBtn(graphics, font, icon, (int) bx, (int) by, 20, 20, mx, my, color, color); }
        private record LoadingTask(String title, int percent, Toggle indeterminate, String statusText, String subtitle) {}

        public static void renderCentralLoadingCard(GuiGraphics graphics, Font font, int screenWidth, int screenHeight, Toggle anyModalOpen, ClientGuiWidgets.FavoritesDock favoritesDockWidget) {
            if (anyModalOpen == Toggle.ON) return;
            var tasks = new ArrayList<LoadingTask>();
            String recipesTitle = text("gui.gtcalcboard.status.task_recipes");
            String inProgress = text("gui.gtcalcboard.status.in_progress");
            if (ClientSearch.Cache.IS_CACHING == Toggle.ON) {
                var prog = ClientSearch.Cache.CACHING_PROGRESS;
                int pct = prog.phase().number() * 100 / ClientSearch.Cache.LoadPhase.values().length;
                tasks.add(new LoadingTask(recipesTitle, pct, Toggle.OFF, pct + "%", Component.translatable(prog.phase().key()).getString()));
            }
            else if (favoritesDockWidget != null && favoritesDockWidget.isEmiLoading()) { tasks.add(new LoadingTask(recipesTitle, 30, Toggle.ON, inProgress, text("gui.gtcalcboard.favorites_dock.loading_emi"))); }
            if (CoreCatalogAddon.Catalog.getInstance().scan == CoreCatalogAddon.Catalog.Scan.RUNNING) {
                int pct = (int) Math.round(CoreCatalogAddon.Catalog.getInstance().exhaustiveProgress * 100.0);
                tasks.add(new LoadingTask(text("gui.gtcalcboard.status.task_addons"), pct, Toggle.OFF, pct + "%", text("gui.gtcalcboard.status.indexing_addons", pct)));
            }
            if (CoreCatalogParts.Structures.getLoad().state != CoreUtil.Load.DONE) { tasks.add(new LoadingTask(text("gui.gtcalcboard.status.task_multiblocks"), 50, Toggle.ON, inProgress, text("gui.gtcalcboard.status.indexing_multiblocks"))); }
            if (tasks.isEmpty()) return;
            int cardW = 340;
            int rowH = 34;
            int cardH = 26 + tasks.size() * rowH + 4;
            int cardX = (screenWidth - cardW) / 2;
            int cardY = screenHeight - cardH - 24;
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 450);
            graphics.fill(cardX, cardY, cardX + cardW, cardY + cardH, Theme.PANEL);
            graphics.fill(cardX, cardY, cardX + cardW, cardY + 20, Theme.BAR);
            graphics.fill(cardX, cardY + 19, cardX + cardW, cardY + 20, Theme.LINE);
            graphics.renderOutline(cardX, cardY, cardW, cardH, Theme.LINE);
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.status.loading_header"), cardX + 8, cardY + 6, Theme.TEXT, false);
            int curY = cardY + 24;
            int barX = cardX + 10;
            int barW = cardW - 20;
            for (LoadingTask task : tasks) {
                graphics.drawString(font, task.title, cardX + 10, curY, Theme.TEXT, false);
                graphics.drawString(font, task.statusText, cardX + cardW - 10 - font.width(task.statusText), curY, Theme.MUTED, false);
                graphics.drawString(font, font.plainSubstrByWidth(task.subtitle, cardW - 20), cardX + 10, curY + 10, Theme.FAINT, false);
                int barY = curY + 22;
                graphics.fill(barX, barY, barX + barW, barY + 3, Theme.CARD_LINE);
                int fillX = barX;
                int fillW = (int) (barW * clamp(task.percent / 100.0f, 0.05f, 1.0f));
                if (task.indeterminate == Toggle.ON) {
                    fillW = 45;
                    fillX += (int) ((System.currentTimeMillis() % 1500) / 1500.0f * (barW - fillW));
                }
                graphics.fill(fillX, barY, fillX + fillW, barY + 3, Theme.POWER);
                curY += rowH;
            }
            graphics.pose().popPose();
        }
    }

    /** Draws wires with priority badges and pulse dots, and keeps the hover index. Wires are worked out only on change. */
    public static class Wires {
        /** One wire as worked out: ends, path, the rate text, and its colour and thickness when not hovered. */
        record Wire(CoreModelGraph.ConnectionEdge edge, ResolvedWireEndpoints pts, CoreModelNode from, CoreModelNode to, String source, float[] path, int n, float[] box, float[] mid, int color, float thickness, float sat, float fromEff, float badgeCode, Toggle showPriority, Toggle hoverOnly, String label, float labelX) {}
        /** A wire crossing: a gap cut from the under wire, the over wire redrawn across it. By index in the wire list. */
        record Gap(int over, int under, float[] overPiece, float[] underPiece) {}
        /** A dot where wires p and q from one output part ways. */
        record Dot(int p, int q, float x, float y) {}
        /** What the wires were worked out with, besides their ends. Flow is new after every change to the board; cards is a hash of where the cards are, which routes go round. */
        private record Stamp(CoreModelGraph graph, CoreSolver.Flow flow, CoreModelTypes.WireStyle style, CoreModelTypes.PipeMod pipes, CoreModelTypes.RateUnit unit, CoreModelTypes.FluidUnit fluids, int cards) {}
        public final WireIndex wireSpatialIndex = new WireIndex();
        List<Wire> wires = List.of();
        private final List<Gap> gaps = new ArrayList<>();
        private final List<Dot> dots = new ArrayList<>();
        private final List<Wire> visible = new ArrayList<>();
        private int[] colors = new int[0];
        private float[] thick = new float[0];
        private Stamp stamp;
        private Toggle dirty = Toggle.ON;

        public void markDirty() {
            this.dirty = Toggle.ON;
            Particles.clearCache();
        }

        public CoreModelGraph.ConnectionEdge findHoveredWire(double canvasMouseX, double canvasMouseY, double maxDist) {
            for (Wire w : wireSpatialIndex.queryCandidates(canvasMouseX, canvasMouseY, maxDist)) { if (Connections.isPointNearWire(w.path(), w.n(), canvasMouseX, canvasMouseY, maxDist)) return w.edge(); }
            return null;
        }

        public record ResolvedWireEndpoints(
                float x1, float y1, float x2, float y2,
                float fromDirX, float toDirX
        ) {}
        private record PortAnchor(float x, float y, float dirX) {}

        private static PortAnchor resolvePortAnchor(CoreModelGraph graph, Function<CoreModelNode, ClientGuiCard> widgets, CoreModelNode node, int portIndex, Side side) {
            if (node == null) { return new PortAnchor(0, 0, side == Side.INPUT ? -1.0f : 1.0f); }
            // Inputs point left and outputs right, mirrored when the card is flipped.
            float dir = (side == Side.INPUT) == (node.facing == Facing.FLIPPED) ? 1.0f : -1.0f;
            ClientGuiCard widget = widgets.apply(node);
            if (widget != null) { return new PortAnchor(widget.portX(side, portIndex), widget.portY(side, portIndex), dir); }
            if (node.isJunction()) { return new PortAnchor((float) (node.posX + (dir > 0 ? 32 : 0)), (float) (node.posY + 16.0), dir); }
            float x = side == Side.INPUT ? (float) node.posX : (float) (node.posX + node.getCardWidth());
            return new PortAnchor(x, (float) (node.posY + 20.0), dir);
        }

        public static ResolvedWireEndpoints resolveWireEndpointsForWidgets(CoreModelGraph graph, Function<CoreModelNode, ClientGuiCard> widgets, CoreModelGraph.ConnectionEdge edge) {
            CoreModelNode fromNode = graph.findNodeById(edge.fromNodeId());
            CoreModelNode toNode = graph.findNodeById(edge.toNodeId());
            if (fromNode == null || toNode == null) return null;
            PortAnchor from = resolvePortAnchor(graph, widgets, fromNode, edge.outputIndex(), Side.OUTPUT);
            PortAnchor to = resolvePortAnchor(graph, widgets, toNode, edge.inputIndex(), Side.INPUT);
            return new ResolvedWireEndpoints(from.x(), from.y(), to.x(), to.y(), from.dirX(), to.dirX());
        }

        /** Works the wires out again after markDirty, a flow or wire setting change, or a moved wire end. */
        private void update(CoreModelGraph graph, Function<CoreModelNode, ClientGuiCard> widgets) {
            CoreStorage storage = CoreStorage.getInstance();
            int cards = 0;
            for (CoreModelNode node : graph.getNodes()) { if (widgets.apply(node) != null) cards = 31 * cards + Arrays.hashCode(new double[]{node.posX, node.posY, node.getCardWidth(), widgets.apply(node).getHeight()}); }
            Stamp now = new Stamp(graph, CoreSolver.flow(graph), storage.getWireStyle(), storage.getPipeMod(), ClientGuiFormat.getActiveTimeUnit(), ClientGuiFormat.getActiveFluidUnitMode(), cards);
            boolean same = dirty == Toggle.OFF && now.equals(stamp);
            int i = 0;
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                if (!same) break;
                ResolvedWireEndpoints pts = resolveWireEndpointsForWidgets(graph, widgets, edge);
                if (pts == null) continue;
                same = i < wires.size() && wires.get(i).edge().equals(edge) && wires.get(i).pts().equals(pts);
                i++;
            }
            if (same && i == wires.size()) return;
            stamp = now;
            dirty = Toggle.OFF;
            rebuild(graph, widgets);
        }

        /** One wire before its path: its ends, what it carries, and from where. Wires from the same output share a source. */
        private record Resolved(CoreModelGraph.ConnectionEdge edge, ResolvedWireEndpoints pts, CoreModelNode from, CoreModelNode to, CoreModelRecipe.Stack carried, String source, double rate) {}
        /** Five thickness steps, like GregTech's tiny to huge pipes, against the page's biggest flow of that kind. */
        private static float thicknessFor(double rate, double max) { return max <= 0 ? 1.5f : 1.0f + 0.5f * Math.round(4 * Math.sqrt(Math.min(1.0, Math.max(0.0, rate) / max))); }

        private void rebuild(CoreModelGraph graph, Function<CoreModelNode, ClientGuiCard> widgets) {
            var all = new ArrayList<Resolved>();
            var wiresPerOutput = new HashMap<String, Integer>();
            double maxItem = 0, maxFluid = 0;
            // Power wires share a rail per output: its top taker's card top (turbines only count when nothing else takes it) and its total flow.
            var railTop = new LinkedHashMap<String, Float>();
            var turbineTop = new LinkedHashMap<String, Float>();
            var railFlow = new HashMap<String, Double>();
            var power = new HashSet<CoreModelGraph.ConnectionEdge>();
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                ResolvedWireEndpoints pts = resolveWireEndpointsForWidgets(graph, widgets, edge);
                if (pts == null) continue;
                CoreModelNode fromNode = graph.findNodeById(edge.fromNodeId());
                CoreModelRecipe.Stack carried = edge.outputIndex() >= 0 && edge.outputIndex() < fromNode.outputs.size() ? fromNode.outputs.get(edge.outputIndex()) : null;
                double rate = carried == null ? 0 : ClientWebJson.flowRate(graph, edge);
                String source = edge.fromNodeId() + "#" + edge.outputIndex();
                wiresPerOutput.merge(source, 1, Integer::sum);
                all.add(new Resolved(edge, pts, fromNode, graph.findNodeById(edge.toNodeId()), carried, source, rate));
                if (graph.isPowerWire(edge)) {
                    power.add(edge);
                    (all.get(all.size() - 1).to().isGenerator() ? turbineTop : railTop).merge(source, (float) all.get(all.size() - 1).to().posY, Math::min);
                    railFlow.merge(source, rate, Double::sum);
                    continue;
                }
                // An endless supply would make every other wire thin.
                if (fromNode.isInfiniteSupply()) continue;
                if (carried != null && carried.isFluid()) { maxFluid = Math.max(maxFluid, rate); }
                else { maxItem = Math.max(maxItem, rate); }
            }
            turbineTop.forEach(railTop::putIfAbsent);
            // Each rail runs 20 above its top taker, and 8 above the rail before it.
            int railCount = 0;
            for (var rail : railTop.entrySet()) rail.setValue(rail.getValue() - 20 - 8 * railCount++);
            double maxPower = railFlow.values().stream().mapToDouble(Double::doubleValue).max().orElse(0);
            float[] laneOf = Connections.lanes(all.stream().map(Resolved::pts).toList(), all.stream().map(Resolved::source).toList(), all.stream().map(r -> power.contains(r.edge()) ? Toggle.ON : Toggle.OFF).toList());
            float[][] shapes = shapes(graph, widgets, all, power, railTop, laneOf);
            Font font = Minecraft.getInstance().font;
            List<Wire> built = new ArrayList<>();
            for (int w = 0; w < all.size(); w++) {
                Resolved wire = all.get(w);
                CoreModelGraph.ConnectionEdge edge = wire.edge();
                ResolvedWireEndpoints pts = wire.pts();
                CoreModelNode fromNode = wire.from();
                boolean rail = power.contains(edge);
                float[] path = shapes[w];
                int n = path.length / 2;
                float[] box = new float[4], mid = new float[2];
                Connections.bounds(path, n, 16.0f, box);
                Connections.pointAt(path, n, 0.5f, mid);
                float sat = calculateSaturationRatio(graph, wire.to(), edge.inputIndex());
                CoreModelRecipe.Stack carried = wire.carried();
                boolean fluid = carried != null && carried.isFluid();
                CompatPipes.Fit pipe = CompatPipes.fit(carried, wire.rate());
                // With Pipes on, the pipe size the flow needs; else the flow against the biggest of its kind on the page.
                // A power wire is as thick as its whole rail, so the rail reads as one bar.
                float thickness = pipe != null ? 1.0f + 0.5f * pipe.step() : rail ? thicknessFor(railFlow.get(wire.source()), maxPower) : thicknessFor(wire.rate(), fluid ? maxFluid : maxItem);
                // Under-supplied wires shade towards red.
                int color = ClientGui.Colors.interpolateOklab(Theme.PROBLEM, rail ? Theme.WIRE_POWER : fluid ? Theme.WIRE_FLUID : Theme.WIRE_ITEM, sat);
                // Priority only means something where one output feeds several wires.
                boolean showPriority = edge.priority() > 0 && wiresPerOutput.get(wire.source()) > 1;
                String label = carried == null ? null : ClientGuiFormat.formatRate(wire.rate(), carried) + (pipe != null && pipe.tag() != null ? " " + pipe.tag() : "");
                // With a priority badge at the midpoint, the rate sits just right of it.
                float labelX = showPriority && label != null ? mid[0] + 9 + font.width(label) / 2.0f : mid[0];
                if (rail) {
                    // Left of the tap that comes down to the taker. The card's power row has the number, so it shows on hover only, unless Pipes is on.
                    float tapX = path[2 * n - 4], railY = path[2 * n - 5], reach = pts.y2() - railY;
                    mid[0] = tapX;
                    mid[1] = Math.abs(reach) > 40 ? pts.y2() - Math.signum(reach) * 20 : railY + reach * 0.5f;
                    labelX = label == null ? tapX : tapX - 5 - font.width(label) / 2.0f - (showPriority ? 9 : 0);
                }
                // Pulse speed: a buffer's charge time (badge -1), or the source's speed with its batch size as the badge.
                float fromEff = 1.0f, badgeCode = 1.0f;
                if (fromNode.isJunctionBuffer()) {
                    fromEff = (float) fromNode.getJunctionChargeDuration(graph);
                    badgeCode = -1.0f;
                } else if (!fromNode.isJunction()) {
                    fromEff = (float) fromNode.getEfficiency();
                    int mult = Particles.getBatchMultiplier(fromNode);
                    if (mult > 1) badgeCode = mult;
                }
                built.add(new Wire(edge, pts, fromNode, wire.to(), wire.source(), path, n, box, mid, color, thickness, sat, fromEff, badgeCode, showPriority ? Toggle.ON : Toggle.OFF, rail && pipe == null ? Toggle.ON : Toggle.OFF, label, labelX));
            }
            wires = built;
            colors = new int[built.size()];
            thick = new float[built.size()];
            gaps.clear();
            dots.clear();
            if (CoreStorage.getInstance().getWireStyle() != CoreModelTypes.WireStyle.CURVED) { Connections.addCrossingGaps(built, gaps); }
            Connections.addSplitDots(built, dots);
            wireSpatialIndex.clear();
            for (Wire w : built) wireSpatialIndex.insert(w);
        }

        /** A route kept from an earlier frame: what it was worked out for (its ends, the Wire Style and the cards near it) and its points, null where no way was found. */
        private record Route(float[] key, float[] path) {}
        private final Map<CoreModelGraph.ConnectionEdge, Route> routes = new HashMap<>();

        /**
         * Every wire's points: power wires on their rail, the rest in the Wire Style's plain shape, or round the cards when that shape runs through one.
         * A route is kept until its wire's ends or the cards near it change. When a frame's searching runs out, the rest follow on the next frames.
         */
        private float[][] shapes(CoreModelGraph graph, Function<CoreModelNode, ClientGuiCard> widgets, List<Resolved> all, Set<CoreModelGraph.ConnectionEdge> power, Map<String, Float> railTop, float[] laneOf) {
            var style = CoreStorage.getInstance().getWireStyle();
            var cards = new ArrayList<float[]>();
            for (CoreModelNode node : graph.getNodes()) {
                ClientGuiCard card = widgets.apply(node);
                if (card != null) cards.add(new float[]{(float) node.posX, (float) node.posY, (float) node.getCardWidth(), card.getHeight()});
            }
            float[][] shapes = new float[all.size()][], keys = new float[all.size()][];
            var taken = new HashMap<Long, String>();
            float[] path = new float[Connections.PATH_SIZE];
            for (int w = 0; w < all.size(); w++) {
                Resolved wire = all.get(w);
                ResolvedWireEndpoints e = wire.pts();
                int n = power.contains(wire.edge()) ? Connections.rail(e.x1(), e.y1(), e.x2(), e.y2(), e.fromDirX(), e.toDirX(), railTop.get(wire.source()), path) : Connections.path(e.x1(), e.y1(), e.x2(), e.y2(), e.fromDirX(), e.toDirX(), laneOf[w], path);
                shapes[w] = Arrays.copyOf(path, 2 * n);
                List<float[]> near = CoreLayout.Router.near(e.x1(), e.y1(), e.x2(), e.y2(), cards);
                if (power.contains(wire.edge()) || !CoreLayout.Router.hits(shapes[w], n, near)) {
                    CoreLayout.Router.mark(shapes[w], wire.source(), taken);
                    continue;
                }
                keys[w] = new float[7 + 4 * near.size()];
                System.arraycopy(new float[]{e.x1(), e.y1(), e.x2(), e.y2(), e.fromDirX(), e.toDirX(), style.ordinal()}, 0, keys[w], 0, 7);
                for (int k = 0; k < near.size(); k++) System.arraycopy(near.get(k), 0, keys[w], 7 + 4 * k, 4);
            }
            var router = new CoreLayout.Router(style);
            for (int w = 0; w < all.size(); w++) {
                if (keys[w] == null) continue;
                Resolved wire = all.get(w);
                ResolvedWireEndpoints e = wire.pts();
                Route kept = routes.get(wire.edge());
                if (kept == null || !Arrays.equals(kept.key(), keys[w])) {
                    if (router.tired()) {
                        kept = null;
                        dirty = Toggle.ON;
                    } else {
                        float[] found = router.route(e.x1(), e.y1(), e.fromDirX(), e.x2(), e.y2(), e.toDirX(), Connections.STUB, CoreLayout.Router.near(e.x1(), e.y1(), e.x2(), e.y2(), cards), taken, wire.source());
                        routes.put(wire.edge(), kept = new Route(keys[w], found != null && style == CoreModelTypes.WireStyle.CURVED ? CoreLayout.Router.smooth(found) : found));
                    }
                }
                if (kept != null && kept.path() != null) shapes[w] = kept.path();
                CoreLayout.Router.mark(shapes[w], wire.source(), taken);
            }
            routes.keySet().retainAll(new HashSet<>(all.stream().map(Resolved::edge).toList()));
            return shapes;
        }

        public void renderWires(GuiGraphics graphics, ClientGuiScreen screen, CoreModelGraph graph, double canvasMouseX, double canvasMouseY, double screenLeft, double screenRight, double screenTop, double screenBottom, double zoom, Function<CoreModelNode, ClientGuiCard> widgets) {
            boolean exporting = ExportScope.isActive();
            update(graph, widgets);
            CoreModelGraph.ConnectionEdge hoveredEdge = exporting ? null : findHoveredWire(canvasMouseX, canvasMouseY, 6.0);
            Connections.beginBatch(graphics);
            visible.clear();
            for (int i = 0; i < wires.size(); i++) {
                Wire w = wires.get(i);
                boolean hovered = w.edge().equals(hoveredEdge);
                boolean glow = !hovered && !exporting && ClientTutorial.INSTANCE.isWireGlowing(w.from().id, w.to().id);
                colors[i] = hovered ? Theme.TEXT : glow ? ClientTutorial.getGlowBorderColor(Theme.POWER) : w.color();
                thick[i] = hovered ? Math.max(2.0f, w.thickness() + 0.5f) : glow ? 3.0f : w.thickness();
                float[] box = w.box();
                if (box[2] < screenLeft || box[0] > screenRight || box[3] < screenTop || box[1] > screenBottom) continue;
                Connections.addPathToBatch(w.path(), w.n(), colors[i], thick[i]);
                visible.add(w);
            }
            for (Gap g : gaps) {
                Connections.addPathToBatch(g.underPiece(), 2, Theme.CANVAS, thick[g.under()] + 1.5f);
                Connections.addPathToBatch(g.overPiece(), 2, colors[g.over()], thick[g.over()]);
            }
            for (Dot d : dots) Connections.addDotToBatch(d.x(), d.y(), Math.max(thick[d.p()], thick[d.q()]) * 0.5f + 1.5f, colors[d.p()]);
            ClientGuiCard wireStart = exporting ? null : screen.canvasHandler.ctx.wires.wireStartNode;
            if (wireStart != null) { renderActiveWireDragging(screen, graph, wireStart, canvasMouseX, canvasMouseY); }
            Connections.endBatch();
            var animMode = CoreStorage.getInstance().getWireAnimationMode();
            if (!exporting && zoom >= 0.28 && animMode != CoreModelTypes.WireAnimation.DISABLED) { Connections.renderPulseDotsBatch(graphics, visible, animMode); }
            Font font = Minecraft.getInstance().font;
            boolean showRates = !exporting && zoom >= 0.6;
            for (Wire w : visible) {
                boolean hovered = w.edge().equals(hoveredEdge);
                if (w.label() == null || !(showRates && w.hoverOnly() == Toggle.OFF || hovered)) continue;
                int tw = font.width(w.label());
                int lx = Math.round(w.labelX() - tw / 2.0f);
                int ly = Math.round(w.mid()[1] - 4);
                graphics.fill(lx - 3, ly - 2, lx + tw + 3, ly + 10, Theme.CANVAS);
                graphics.drawString(font, w.label(), lx, ly, hovered ? Theme.TEXT : Theme.MUTED, false);
            }
            if (zoom < 0.28) return;
            for (Wire w : visible) {
                if (w.showPriority() == Toggle.OFF) continue;
                graphics.pose().pushPose();
                graphics.pose().translate(w.mid()[0], w.mid()[1], 0.0f);
                graphics.pose().scale(0.65f, 0.65f, 1.0f);
                String text = "P" + w.edge().priority();
                int tw = font.width(text);
                int halfW = tw / 2;
                graphics.fill(-halfW - 3, -6, halfW + 3, 6, Theme.CANVAS);
                graphics.renderOutline(-halfW - 3, -6, tw + 6, 12, Theme.SELECTED);
                graphics.drawString(font, text, -halfW, -4, Theme.SELECTED, false);
                graphics.pose().popPose();
            }
        }

        static float calculateSaturationRatio(CoreModelGraph graph, CoreModelNode toNode, int inputIndex) {
            var stats = graph.getInputPortStats(toNode, inputIndex);
            if (stats == null || stats.wiring() == Wiring.UNWIRED) return 1.0f;
            double targetReq = stats.effectiveRate() > EPS ? stats.effectiveRate() : stats.requiredOrProducedRate();
            if (targetReq <= EPS) return 1.0f;
            if (stats.connectedRate() <= EPS) return 0.0f;
            return (float) Math.min(1.0, stats.connectedRate() / targetReq);
        }

        /** Wire(s) following the mouse while dragging from a slot; all selected slots drag together. A single wire snaps onto the slot it would be wired to. */
        private static void renderActiveWireDragging(ClientGuiScreen screen, CoreModelGraph graph, ClientGuiCard wireStart, double canvasMouseX, double canvasMouseY) {
            var wires = screen.canvasHandler.ctx.wires;
            Side side = wires.wireStartSide;
            int portIdx = wires.wireStartPortIdx;
            float mx = (float) canvasMouseX, my = (float) canvasMouseY;
            if (screen.selectionModel.isPortSelected(wireStart.node.id, side, portIdx) && screen.selectionModel.selectedPorts.size() > 1) {
                for (ClientGui.PortRef p : screen.selectionModel.selectedPorts) {
                    CoreModelNode pNode = graph.findNodeById(p.nodeId());
                    if (pNode != null) { addDragWire(screen, graph, pNode, p.portIndex(), p.side(), mx, my, p.side() == Side.INPUT ? 1.0f : -1.0f, Theme.SELECTED, 2.5f); }
                }
                return;
            }
            int color = Screen.hasShiftDown() ? Theme.POWER : Theme.SELECTED;
            ClientGuiWires.Interaction.Taker target = wires.target(canvasMouseX, canvasMouseY);
            PortAnchor end = target != null ? resolvePortAnchor(graph, screen::findWidgetForNode, target.card().node, target.index(), wires.targetSide()) : new PortAnchor(mx, my, side == Side.INPUT ? 1.0f : -1.0f);
            addDragWire(screen, graph, wireStart.node, portIdx, side, end.x(), end.y(), end.dirX(), color, 3.0f);
        }

        /** A wire from a slot to (endX, endY), whose end faces endDir. */
        private static void addDragWire(ClientGuiScreen screen, CoreModelGraph graph, CoreModelNode node, int portIdx, Side side, float endX, float endY, float endDir, int color, float thickness) {
            PortAnchor anchor = resolvePortAnchor(graph, screen::findWidgetForNode, node, portIdx, side);
            if (side == Side.INPUT) { Connections.addWireToBatch(endX, endY, anchor.x(), anchor.y(), endDir, anchor.dirX(), color, thickness); }
            else { Connections.addWireToBatch(anchor.x(), anchor.y(), endX, endY, anchor.dirX(), endDir, color, thickness); }
        }
    }

    public static class Connections {
        private static BufferBuilder activeBatch = null;
        private static Matrix4f activePose = null;
        private static final float[] SCRATCH_RGB = new float[3];

        public static void beginBatch(GuiGraphics graphics) {
            activePose = graphics.pose().last().pose();
            activeBatch = beginQuads(graphics);
        }

        /** Room for the longest path: a curve sampled in up to 32 pieces. */
        public static final int PATH_SIZE = 2 * 33;
        /** How far a wire runs straight out of its slot before it turns, in Right Angles and Circuit. */
        private static final float STUB = 12.0f;
        private static final float[] SCRATCH_PATH = new float[PATH_SIZE];
        private static final float[] SCRATCH_POINT = new float[2];
        /** How far a control point sits from its end: half the span, or a short loop when the wire runs backwards. */
        private static float controlOffset(float proj) { return proj >= 0.0f ? Math.max(30.0f, proj * 0.5f) : Math.min(65.0f, Math.max(30.0f, 20.0f + (float) Math.sqrt(-proj) * 2.2f)); }

        /**
         * Writes the wire from (x1, y1) to (x2, y2) into out as x, y pairs, in the Wire Style setting, and returns the number of points.
         * dir1X and dir2X are the sides the two slots face: 1 right, -1 left. lane is where the wire runs up or down (from lanes), NaN for halfway.
         */
        public static int path(float x1, float y1, float x2, float y2, float dir1X, float dir2X, float lane, float[] out) {
            var style = CoreStorage.getInstance().getWireStyle();
            if (style != CoreModelTypes.WireStyle.CURVED) { return corners(x1, y1, x2, y2, dir1X, dir2X, lane, style == CoreModelTypes.WireStyle.CIRCUIT ? Toggle.ON : Toggle.OFF, out); }
            float cx1 = x1 + controlOffset((x2 - x1) * dir1X) * dir1X;
            float cx2 = x2 + controlOffset((x1 - x2) * dir2X) * dir2X;
            // Rough length: the average of the chord and the control polygon.
            float length = (float) (Math.hypot(x2 - x1, y2 - y1) + Math.abs(cx1 - x1) + Math.hypot(cx2 - cx1, y2 - y1) + Math.abs(x2 - cx2)) * 0.5f;
            int pieces = clamp((int) (length / 16.0f), 16, 32);
            for (int i = 0; i <= pieces; i++) {
                float t = (float) i / pieces, it = 1.0f - t;
                float a = it * it * it, b = 3 * it * it * t, c = 3 * it * t * t, d = t * t * t;
                out[2 * i] = a * x1 + b * cx1 + c * cx2 + d * x2;
                out[2 * i + 1] = (a + b) * y1 + (c + d) * y2;
            }
            return pieces + 1;
        }

        /** Straight pieces: across, then up or down at 90 degrees (Right Angles) or 45 (Circuit), then across into the slot. */
        private static int corners(float x1, float y1, float x2, float y2, float d1, float d2, float lane, Toggle circuit, float[] o) {
            float a = x1 + STUB * d1, b = x2 + STUB * d2;
            int n = put(o, 0, x1, y1);
            if (forward(a, b, d1, d2)) {
                // The input lies ahead of the output: across, up or down at the lane, across.
                float m = Float.isNaN(lane) ? (x1 + x2) * 0.5f : lane;
                if (circuit == Toggle.OFF) {
                    n = put(o, n, m, y1);
                    n = put(o, n, m, y2);
                } else {
                    // 45 degree slants in and out of the lane where there is room; straight between them.
                    float sy = Math.signum(y2 - y1), h = Math.min(Math.abs(y2 - y1) * 0.5f, Math.min((m - a) * d1, (b - m) * d1));
                    n = put(o, n, m - d1 * h, y1);
                    n = put(o, n, m, y1 + sy * h);
                    n = put(o, n, m, y2 - sy * h);
                    n = put(o, n, m + d1 * h, y2);
                }
            } else if (d1 == d2) {
                // Both slots face the same way: go round the outer one.
                float x = d1 > 0 ? Math.max(a, b) : Math.min(a, b);
                n = put(o, n, x, y1);
                n = put(o, n, x, y2);
            } else {
                // The input lies behind: out, halfway up or down, back across, and in.
                float ym = (y1 + y2) * 0.5f;
                n = put(o, n, a, y1);
                n = put(o, n, a, ym);
                n = put(o, n, b, ym);
                n = put(o, n, b, y2);
            }
            return put(o, n, x2, y2) / 2;
        }

        /** A power wire: out of the slot, up or down to the rail at railY, along it, and down beside the taker into its slot. Straight pieces in every Wire Style. */
        static int rail(float x1, float y1, float x2, float y2, float d1, float d2, float railY, float[] o) {
            int n = put(o, 0, x1, y1);
            n = put(o, n, x1 + STUB * d1, y1);
            n = put(o, n, x1 + STUB * d1, railY);
            n = put(o, n, x2 + STUB * d2, railY);
            n = put(o, n, x2 + STUB * d2, y2);
            return put(o, n, x2, y2) / 2;
        }

        private static boolean forward(float a, float b, float d1, float d2) { return d1 == -d2 && (b - a) * d1 >= 0; }
        /** Space between two wires from different outputs that run up or down side by side. */
        private static final float LANE_GAP = 6.0f;

        /**
         * For each wire, the x where it runs up or down, so wires from different outputs never share a line: halfway if that is free,
         * else the nearest free spot a few pixels to either side, within the straight stubs. NaN where there is no such run (curves, backwards wires).
         */
        static float[] lanes(List<Wires.ResolvedWireEndpoints> ends, List<String> sources, List<Toggle> onRail) {
            float[] lane = new float[ends.size()];
            Arrays.fill(lane, Float.NaN);
            if (CoreStorage.getInstance().getWireStyle() == CoreModelTypes.WireStyle.CURVED) return lane;
            Integer[] order = new Integer[ends.size()];
            for (int i = 0; i < order.length; i++) order[i] = i;
            Arrays.sort(order, Comparator.comparingDouble(i -> ends.get(i).x1() + ends.get(i).x2()));
            var placed = new ArrayList<Integer>();
            for (int i : order) {
                var e = ends.get(i);
                float a = e.x1() + STUB * e.fromDirX(), b = e.x2() + STUB * e.toDirX();
                if (onRail.get(i) == Toggle.ON || !forward(a, b, e.fromDirX(), e.toDirX()) || Math.abs(e.y2() - e.y1()) < 0.5f) continue;
                float m = (e.x1() + e.x2()) * 0.5f, lo = Math.min(a, b), hi = Math.max(a, b);
                float yLo = Math.min(e.y1(), e.y2()) - 2, yHi = Math.max(e.y1(), e.y2()) + 2;
                lane[i] = m;
                for (int k = 0; k <= 16; k++) {
                    float x = m + (k + 1) / 2 * LANE_GAP * (k % 2 == 1 ? 1 : -1);
                    if (x < lo || x > hi) continue;
                    boolean free = true;
                    for (int p : placed) {
                        var q = ends.get(p);
                        if (sources.get(p).equals(sources.get(i)) || Math.abs(lane[p] - x) >= LANE_GAP) continue;
                        if (Math.min(q.y1(), q.y2()) < yHi && Math.max(q.y1(), q.y2()) > yLo) { free = false; break; }
                    }
                    if (free) { lane[i] = x; break; }
                }
                placed.add(i);
            }
            return lane;
        }

        /** Where wires from different outputs cross, the more upright one bridges the other. */
        static void addCrossingGaps(List<Wires.Wire> wires, List<Wires.Gap> out) {
            float[] hit = new float[2];
            for (int i = 0; i < wires.size(); i++) {
                for (int j = i + 1; j < wires.size(); j++) {
                    Wires.Wire p = wires.get(i), q = wires.get(j);
                    if (p.source().equals(q.source()) || p.box()[0] > q.box()[2] || q.box()[0] > p.box()[2] || p.box()[1] > q.box()[3] || q.box()[1] > p.box()[3]) continue;
                    for (int a = 1; a < p.n(); a++) {
                        for (int b = 1; b < q.n(); b++) {
                            float[] pp = p.path(), qp = q.path();
                            if (!crossing(pp[2 * a - 2], pp[2 * a - 1], pp[2 * a], pp[2 * a + 1], qp[2 * b - 2], qp[2 * b - 1], qp[2 * b], qp[2 * b + 1], hit)) continue;
                            boolean pOver = Math.abs(pp[2 * a + 1] - pp[2 * a - 1]) * pieceLength(qp, b) > Math.abs(qp[2 * b + 1] - qp[2 * b - 1]) * pieceLength(pp, a);
                            float gap = (pOver ? p : q).thickness() * 0.5f + 2.5f;
                            out.add(pOver ? new Wires.Gap(i, j, segment(hit, pp, a, gap + 1.0f), segment(hit, qp, b, gap)) : new Wires.Gap(j, i, segment(hit, qp, b, gap + 1.0f), segment(hit, pp, a, gap)));
                        }
                    }
                }
            }
        }

        /** A short piece along a path's piece i, centred on c, reaching half each way. */
        private static float[] segment(float[] c, float[] p, int i, float half) {
            float len = pieceLength(p, i), ux = (p[2 * i] - p[2 * i - 2]) / len * half, uy = (p[2 * i + 1] - p[2 * i - 1]) / len * half;
            return new float[] {c[0] - ux, c[1] - uy, c[0] + ux, c[1] + uy};
        }

        /** Whether pieces a-b and c-d cross away from their ends, with the point into out. */
        private static boolean crossing(float ax, float ay, float bx, float by, float cx, float cy, float dx, float dy, float[] out) {
            float rx = bx - ax, ry = by - ay, sx = dx - cx, sy = dy - cy, den = rx * sy - ry * sx;
            if (Math.abs(den) < 1e-4f) return false;
            float t = ((cx - ax) * sy - (cy - ay) * sx) / den, u = ((cx - ax) * ry - (cy - ay) * rx) / den;
            float lr = (float) Math.hypot(rx, ry), ls = (float) Math.hypot(sx, sy);
            if (t * lr < 3 || (1 - t) * lr < 3 || u * ls < 3 || (1 - u) * ls < 3) return false;
            out[0] = ax + rx * t;
            out[1] = ay + ry * t;
            return true;
        }

        /** A dot where wires from the same output part ways, so a split never looks like a crossing. */
        static void addSplitDots(List<Wires.Wire> wires, List<Wires.Dot> out) {
            float[] at = new float[2];
            for (int i = 0; i < wires.size(); i++) {
                for (int j = i + 1; j < wires.size(); j++) {
                    Wires.Wire p = wires.get(i), q = wires.get(j);
                    if (!p.source().equals(q.source())) continue;
                    partWays(p.path(), p.n(), q.path(), q.n(), at);
                    float[] pp = p.path();
                    if (Math.hypot(at[0] - pp[0], at[1] - pp[1]) < 1 || Math.hypot(at[0] - pp[2 * p.n() - 2], at[1] - pp[2 * p.n() - 1]) < 1) continue;
                    if (out.stream().anyMatch(d -> Math.abs(d.x() - at[0]) < 1 && Math.abs(d.y() - at[1]) < 1)) continue;
                    out.add(new Wires.Dot(i, j, at[0], at[1]));
                }
            }
        }

        static void addDotToBatch(float x, float y, float r, int color) { if (activeBatch != null) quad(activeBatch, activePose, x - r, y - r, x + r, y + r, ((color >> 16) & 0xFF) / 255.0f, ((color >> 8) & 0xFF) / 255.0f, (color & 0xFF) / 255.0f, ((color >> 24) & 0xFF) / 255.0f); }

        /** Walks two paths that leave the same slot together, and writes where they stop running along the same line into out. */
        private static void partWays(float[] p, int pn, float[] q, int qn, float[] out) {
            float cx = p[0], cy = p[1];
            int i = 1, j = 1;
            while (i < pn && j < qn) {
                float pdx = p[2 * i] - cx, pdy = p[2 * i + 1] - cy, qdx = q[2 * j] - cx, qdy = q[2 * j + 1] - cy;
                float pl = (float) Math.hypot(pdx, pdy), ql = (float) Math.hypot(qdx, qdy);
                if (pl < 0.01f) { i++; continue; }
                if (ql < 0.01f) { j++; continue; }
                if (Math.abs(pdx / pl - qdx / ql) > 0.01f || Math.abs(pdy / pl - qdy / ql) > 0.01f) break;
                float step = Math.min(pl, ql);
                cx += pdx / pl * step;
                cy += pdy / pl * step;
                if (pl - step < 0.01f) i++;
                if (ql - step < 0.01f) j++;
            }
            out[0] = cx;
            out[1] = cy;
        }

        private static int put(float[] o, int n, float x, float y) {
            o[n] = x;
            o[n + 1] = y;
            return n + 2;
        }

        private static float pieceLength(float[] p, int i) { return (float) Math.hypot(p[2 * i] - p[2 * i - 2], p[2 * i + 1] - p[2 * i - 1]); }

        /** The point a fraction f of the way along the path, into out[0] and out[1]. */
        public static void pointAt(float[] p, int n, float f, float[] out) {
            float total = 0.0f;
            for (int i = 1; i < n; i++) total += pieceLength(p, i);
            float left = f * total;
            int i = 1;
            for (; i < n - 1 && left > pieceLength(p, i); i++) left -= pieceLength(p, i);
            float len = pieceLength(p, i), t = len > 0.0f ? Math.min(1.0f, left / len) : 0.0f;
            out[0] = p[2 * i - 2] + (p[2 * i] - p[2 * i - 2]) * t;
            out[1] = p[2 * i - 1] + (p[2 * i + 1] - p[2 * i - 1]) * t;
        }

        /** The path's box grown by pad: min x, min y, max x, max y. */
        public static void bounds(float[] p, int n, float pad, float[] out4) {
            out4[0] = out4[2] = p[0];
            out4[1] = out4[3] = p[1];
            for (int i = 1; i < n; i++) {
                out4[0] = Math.min(out4[0], p[2 * i]);
                out4[1] = Math.min(out4[1], p[2 * i + 1]);
                out4[2] = Math.max(out4[2], p[2 * i]);
                out4[3] = Math.max(out4[3], p[2 * i + 1]);
            }
            out4[0] -= pad;
            out4[1] -= pad;
            out4[2] += pad;
            out4[3] += pad;
        }

        public static void addWireToBatch(float x1, float y1, float x2, float y2, float dir1X, float dir2X, int color, float thickness) { addPathToBatch(SCRATCH_PATH, path(x1, y1, x2, y2, dir1X, dir2X, Float.NaN, SCRATCH_PATH), color, thickness); }

        /** One quad per piece, each stretched by half the thickness at both ends so corners close. */
        public static void addPathToBatch(float[] p, int n, int color, float thickness) {
            if (activeBatch == null || activePose == null) return;
            float half = thickness * 0.5f;
            float a = ((color >> 24) & 0xFF) / 255.0f;
            float r = ((color >> 16) & 0xFF) / 255.0f;
            float g = ((color >> 8) & 0xFF) / 255.0f;
            float b = (color & 0xFF) / 255.0f;
            for (int i = 1; i < n; i++) {
                float x0 = p[2 * i - 2], y0 = p[2 * i - 1], x1 = p[2 * i], y1 = p[2 * i + 1];
                float len = pieceLength(p, i);
                if (len < 0.001f) continue;
                float ux = (x1 - x0) / len * half, uy = (y1 - y0) / len * half;
                activeBatch.vertex(activePose, x0 - ux - uy, y0 - uy + ux, 0.0f).color(r, g, b, a).endVertex();
                activeBatch.vertex(activePose, x1 + ux - uy, y1 + uy + ux, 0.0f).color(r, g, b, a).endVertex();
                activeBatch.vertex(activePose, x1 + ux + uy, y1 + uy - ux, 0.0f).color(r, g, b, a).endVertex();
                activeBatch.vertex(activePose, x0 - ux + uy, y0 - uy - ux, 0.0f).color(r, g, b, a).endVertex();
            }
        }

        public static void endBatch() {
            if (activeBatch != null) {
                endQuads();
                activeBatch = null;
                activePose = null;
            }
        }

        /** Pulse dots for up to 80 of the wires on screen. */
        static void renderPulseDotsBatch(GuiGraphics graphics, List<Wires.Wire> wires, CoreModelTypes.WireAnimation mode) {
            if (wires.isEmpty() || mode == CoreModelTypes.WireAnimation.DISABLED) return;
            Matrix4f pose = graphics.pose().last().pose();
            BufferBuilder buffer = beginQuads(graphics);
            long now = System.currentTimeMillis();
            int count = Math.min(wires.size(), 80);
            var badgePositions = new ArrayList<float[]>();
            var badgeTexts = new ArrayList<String>();
            for (int w = 0; w < count; w++) {
                Wires.Wire wire = wires.get(w);
                float ratio = wire.sat(), fromEff = wire.fromEff(), badgeCode = wire.badgeCode();
                float periodMs;
                if (badgeCode == -1.0f) { periodMs = Particles.computeBufferAnimationPeriodMs(fromEff); }
                else if (fromEff < 0.999f && fromEff > 0.0f) { periodMs = Particles.computeDeratedTravelPeriodMs(fromEff); }
                else { periodMs = (float) Particles.BASE_TRAVEL_PERIOD_MS; }
                float wirePulseTime = (now % (long) periodMs) / periodMs;
                float pulseTime = computeEffectivePulseTime(wirePulseTime, ratio, mode);
                if (pulseTime < 0.0f) continue;
                pointAt(wire.path(), wire.n(), pulseTime, SCRATCH_POINT);
                float dotX = SCRATCH_POINT[0];
                float dotY = SCRATCH_POINT[1];
                computePulseRgb(ratio, mode, SCRATCH_RGB);
                float r = SCRATCH_RGB[0], g = SCRATCH_RGB[1], b = SCRATCH_RGB[2];
                quad(buffer, pose, dotX - 3.5f, dotY - 3.5f, dotX + 3.5f, dotY + 3.5f, r, g, b, 0.53f);
                quad(buffer, pose, dotX - 2.0f, dotY - 2.0f, dotX + 2.0f, dotY + 2.0f, Math.min(1.0f, r + 0.3f), Math.min(1.0f, g + 0.3f), Math.min(1.0f, b + 0.3f), 1.0f);
                if (badgeCode > 1.0f || badgeCode == -1.0f) {
                    badgePositions.add(new float[]{dotX, dotY});
                    badgeTexts.add(badgeCode > 1.0f ? ((int) badgeCode) + "x" : "Bx");
                }
            }
            endQuads();
            Font font = Minecraft.getInstance().font;
            for (int i = 0; i < badgePositions.size(); i++) {
                float[] pos = badgePositions.get(i);
                graphics.pose().pushPose();
                graphics.pose().translate(pos[0] + 5.0f, pos[1] - 4.0f, 0.0f);
                graphics.pose().scale(0.6f, 0.6f, 1.0f);
                graphics.drawString(font, badgeTexts.get(i), 0, 0, Theme.TEXT, true);
                graphics.pose().popPose();
            }
        }

        /** In rate-modulated mode a half-fed wire runs its dot over half the period and then waits. */
        private static float computeEffectivePulseTime(float baseTime, float ratio, CoreModelTypes.WireAnimation mode) {
            if (mode != CoreModelTypes.WireAnimation.RATE_MODULATED) return baseTime;
            if (ratio <= 0.001f) return -1.0f;
            return baseTime < ratio ? baseTime / ratio : 1.0f;
        }

        /** TEXT, or from PROBLEM to POWER as the wire gets fully fed. */
        private static void computePulseRgb(float ratio, CoreModelTypes.WireAnimation mode, float[] outRgb) {
            float t = mode == CoreModelTypes.WireAnimation.RATE_MODULATED ? clamp(ratio, 0.0f, 1.0f) : 1.0f;
            int full = mode == CoreModelTypes.WireAnimation.RATE_MODULATED ? Theme.POWER : Theme.TEXT;
            for (int i = 0; i < 3; i++) {
                int shift = 16 - 8 * i;
                outRgb[i] = (((Theme.PROBLEM >> shift) & 0xFF) * (1.0f - t) + ((full >> shift) & 0xFF) * t) / 255.0f;
            }
        }

        static boolean isPointNearWire(float[] p, int n, double px, double py, double maxDist) {
            for (int i = 1; i < n; i++) { if (distanceToSegmentSquared(px, py, p[2 * i - 2], p[2 * i - 1], p[2 * i], p[2 * i + 1]) <= maxDist * maxDist) return true; }
            return false;
        }

        private static double distanceToSegmentSquared(double px, double py, double x1, double y1, double x2, double y2) {
            double segDx = x2 - x1;
            double segDy = y2 - y1;
            double l2 = segDx * segDx + segDy * segDy;
            double t = l2 == 0.0 ? 0.0 : clamp(((px - x1) * segDx + (py - y1) * segDy) / l2, 0.0, 1.0);
            double dx = px - (x1 + t * segDx);
            double dy = py - (y1 + t * segDy);
            return dx * dx + dy * dy;
        }
    }
}
