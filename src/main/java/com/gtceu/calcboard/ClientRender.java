package com.gtceu.calcboard;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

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

    /** Point at t on the cubic Bezier a, c1, c2, b (one axis). */
    private static float bezier(float t, float a, float c1, float c2, float b) {
        float it = 1.0f - t;
        return it * it * it * a + 3 * it * it * t * c1 + 3 * it * t * t * c2 + t * t * t * b;
    }

    /** Draws the board: frames, notes, wires, then cards with selected cards on top. */
    public static class Canvas {
        public void renderCanvasScene(
                GuiGraphics graphics,
                ClientGuiScreen screen,
                CoreModelGraph graph,
                List<ClientGuiCard> nodeWidgets,
                Wires wireRenderer,
                ClientGuiInput canvasHandler,
                double panX, double panY, double zoom,
                int width, int height,
                double mouseX, double mouseY,
                float partialTicks
        ) {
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
            ClientRenderBox.renderFrames(graphics, graph, canvasMouseX, canvasMouseY, null, screen.selectionModel.selectedFrameIds, screenLeft, screenRight, screenTop, screenBottom);
            Notes.renderNotes(graphics, graph, canvasMouseX, canvasMouseY, screen.selectionModel.selectedNoteIds, screenLeft, screenRight, screenTop, screenBottom);

            if (showDebug) profiler.startSection("Wires");
            wireRenderer.renderWires(graphics, screen, graph, canvasMouseX, canvasMouseY, screenLeft, screenRight, screenTop, screenBottom, zoom, screen::findWidgetForNode);

            if (showDebug) profiler.startSection("Nodes");
            float topZ = renderNodeWidgets(graphics, screen, nodeWidgets, canvasMouseX, canvasMouseY, screenLeft, screenRight, screenTop, screenBottom, partialTicks);
            graphics.flush();
            RenderSystem.disableDepthTest();

            if (canvasHandler != null) {
                canvasHandler.ctx.quickAdd.checkMarkerCursorDistance(canvasMouseX, canvasMouseY);
                if (canvasHandler.ctx.quickAdd.hasQuickAddMarker()) {
                    Hud.renderQuickAddMarker(graphics, Minecraft.getInstance().font,
                            canvasHandler.ctx.quickAdd.quickAddMarkerCanvasX, canvasHandler.ctx.quickAdd.quickAddMarkerCanvasY,
                            canvasMouseX, canvasMouseY, canvasHandler.ctx.quickAdd, graph);
                }
                graphics.pose().pushPose();
                graphics.pose().translate(0.0f, 0.0f, topZ + 20.0f);
                canvasHandler.renderMarquee(graphics);
                graphics.pose().popPose();
            }

            graphics.pose().popPose();
            graphics.flush();
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            RenderSystem.disableDepthTest();
        }

        private float renderNodeWidgets(GuiGraphics graphics, ClientGuiScreen screen, List<ClientGuiCard> nodeWidgets,
                                        double canvasMouseX, double canvasMouseY,
                                        double screenLeft, double screenRight, double screenTop, double screenBottom, float partialTicks) {
            if (nodeWidgets == null || nodeWidgets.isEmpty()) return 1.0f;

            CoreModelGraph graph = screen.getGraph();
            List<ClientGuiCard> deferredSelected = new ArrayList<>();
            for (int i = 0; i < nodeWidgets.size(); i++) {
                ClientGuiCard widget = nodeWidgets.get(i);
                String id = widget.node.id;
                if (graph != null && (graph.isNodeInFoldedFrame(id) || graph.isNodeInEmbeddedPanel(id))) {
                    continue;
                }
                if (screen.selectionModel.isSelected(id)) {
                    deferredSelected.add(widget);
                } else if (isWithinViewport(widget, screenLeft, screenRight, screenTop, screenBottom)) {
                    renderSingleNode(graphics, widget, (float) (i * 0.5f + 1.0f), canvasMouseX, canvasMouseY, partialTicks);
                }
            }

            float topZ = (float) (nodeWidgets.size() * 0.5f + 1.0f);
            if (!deferredSelected.isEmpty()) {
                float selectedBaseZ = topZ + 50.0f;
                for (int i = 0; i < deferredSelected.size(); i++) {
                    ClientGuiCard widget = deferredSelected.get(i);
                    if (isWithinViewport(widget, screenLeft, screenRight, screenTop, screenBottom)) {
                        renderSingleNode(graphics, widget, selectedBaseZ + (float) (i * 0.5f), canvasMouseX, canvasMouseY, partialTicks);
                    }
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
        private final boolean previous = ACTIVE.get();

        public ExportScope() { ACTIVE.set(true); }
        public static boolean isActive() { return ACTIVE.get(); }
        @Override public void close() {
            if (previous) ACTIVE.set(true);
            else ACTIVE.remove();
        }
    }

    /** Pulse timing: fast recipes are batched into one dot, buffers charge, and slow machines slow their dots. */
    private static final class Particles {
        static final double BASE_TRAVEL_PERIOD_MS = 1600.0;
        private static final Map<String, Integer> BATCH_MULTIPLIER_CACHE = new ConcurrentHashMap<>();

        static void clearCache() {
            BATCH_MULTIPLIER_CACHE.clear();
        }

        static int getBatchMultiplier(CoreModelNode node) {
            return BATCH_MULTIPLIER_CACHE.computeIfAbsent(node.id, id -> {
                double cycleSec = node.role.getEffectiveDurationSeconds();
                return cycleSec <= 0.0001 || cycleSec >= 1.0 ? 1 : (int) Math.ceil(1.0 / cycleSec);
            });
        }

        static float computeBufferAnimationPeriodMs(double chargeDurationSec) {
            if (chargeDurationSec <= 0.0001) return (float) BASE_TRAVEL_PERIOD_MS;
            return (float) Math.max(1000.0, chargeDurationSec * 1000.0);
        }

        static float computeDeratedTravelPeriodMs(float machineEfficiency) {
            float eff = Math.max(0.05f, Math.min(1.0f, machineEfficiency));
            return (float) (BASE_TRAVEL_PERIOD_MS / eff);
        }
    }

    /** Uniform grid over the wires so hover tests only check nearby ones. */
    public static final class WireIndex {

        private static final int CELL_SIZE = 128;

        record IndexedWire(CoreModelGraph.ConnectionEdge edge, float x1, float y1, float x2, float y2, float fromDirX, float toDirX) {}

        private final Map<Long, List<IndexedWire>> grid = new HashMap<>();
        private final float[] scratchCp = new float[4];

        private static long key(int cx, int cy) {
            return (((long) cx) << 32) | (cy & 0xFFFFFFFFL);
        }

        private static int cell(double v) {
            return (int) Math.floor(v / CELL_SIZE);
        }

        void clear() {
            grid.clear();
        }

        void insert(CoreModelGraph.ConnectionEdge edge, float x1, float y1, float x2, float y2, float fromDirX, float toDirX) {
            Connections.computeControlPoints(x1, y1, x2, y2, fromDirX, toDirX, scratchCp);
            float minX = Math.min(Math.min(x1, x2), Math.min(scratchCp[0], scratchCp[2])) - 8.0f;
            float maxX = Math.max(Math.max(x1, x2), Math.max(scratchCp[0], scratchCp[2])) + 8.0f;
            float minY = Math.min(Math.min(y1, y2), Math.min(scratchCp[1], scratchCp[3])) - 8.0f;
            float maxY = Math.max(Math.max(y1, y2), Math.max(scratchCp[1], scratchCp[3])) + 8.0f;

            IndexedWire indexed = new IndexedWire(edge, x1, y1, x2, y2, fromDirX, toDirX);
            for (int cx = cell(minX); cx <= cell(maxX); cx++) {
                for (int cy = cell(minY); cy <= cell(maxY); cy++) {
                    grid.computeIfAbsent(key(cx, cy), k -> new ArrayList<>()).add(indexed);
                }
            }
        }

        Collection<IndexedWire> queryCandidates(double mouseX, double mouseY, double radius) {
            Set<IndexedWire> candidates = new LinkedHashSet<>();
            for (int cx = cell(mouseX - radius); cx <= cell(mouseX + radius); cx++) {
                for (int cy = cell(mouseY - radius); cy <= cell(mouseY + radius); cy++) {
                    List<IndexedWire> list = grid.get(key(cx, cy));
                    if (list != null) {
                        candidates.addAll(list);
                    }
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
                        if (INT_CIRCUIT_STACK_METHOD.invoke(null, (int) c) instanceof ItemStack is && !is.isEmpty()) {
                            return is;
                        }
                    } catch (Throwable ignored) {}
                }
                var item = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("gtceu:programmed_circuit"));
                if (item == null || item == Items.AIR) {
                    item = Items.REPEATER;
                }
                ItemStack stack = new ItemStack(item);
                stack.getOrCreateTag().putInt("Configuration", c);
                return stack;
            });
        }

        public static void render(GuiGraphics graphics, CoreModelRecipe.Stack stack, int x, int y) {
            if (stack == null) return;
            try {
                if (stack.isFluid() ? renderFluid(graphics, stack.id, x, y) : renderItem(graphics, stack.id, x, y)) {
                    return;
                }
                if (CoreUtil.ModCompat.isEmiLoaded()) {
                    try {
                        if (EmiRenderHelper.renderEmi(graphics, stack, x, y)) {
                            return;
                        }
                    } catch (Throwable ignored) {}
                }
                graphics.fill(x, y, x + 16, y + 16, stack.isFluid() ? 0xFF3366CC : 0xFF888888);
            } catch (Throwable ignored) {}
        }

        private static boolean renderItem(GuiGraphics graphics, ResourceLocation id, int x, int y) {
            if (id == null) return false;
            CachedItem cached = ITEM_RENDER_CACHE.computeIfAbsent(id, Ingredients::computeItem);
            if (cached == null) return false;
            if (cached.sprite() != null) {
                graphics.blit(x, y, 0, 16, 16, cached.sprite(), cached.r(), cached.g(), cached.b(), cached.a());
            } else {
                graphics.renderItem(cached.itemStack(), x, y);
            }
            return true;
        }

        public static boolean renderItemStack(GuiGraphics graphics, ItemStack stack, int x, int y) {
            if (stack == null || stack.isEmpty()) return false;
            if (!stack.hasTag()) {
                ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
                if (id != null) {
                    return renderItem(graphics, id, x, y);
                }
            }
            graphics.renderItem(stack, x, y);
            return true;
        }

        /** Flat single-layer items are drawn as a tinted sprite, which is much cheaper than a full item render. */
        private static CachedItem computeItem(ResourceLocation id) {
            try {
                var item = ForgeRegistries.ITEMS.getValue(id);
                if (item == null || item == Items.AIR) {
                    var block = ForgeRegistries.BLOCKS.getValue(id);
                    if (block != null && block.asItem() != Items.AIR) {
                        item = block.asItem();
                    }
                }
                if (item == null || item == Items.AIR) return null;
                ItemStack stack = new ItemStack(item);
                var mc = Minecraft.getInstance();
                var model = mc.getItemRenderer().getModel(stack, null, null, 0);
                var sprite = model == null || model.isGui3d() || model.isCustomRenderer()
                        ? null : model.getParticleIcon(net.minecraftforge.client.model.data.ModelData.EMPTY);
                if (sprite == null || hasMultipleTintLayers(model.getQuads(null, null, net.minecraft.util.RandomSource.create(42), net.minecraftforge.client.model.data.ModelData.EMPTY, null))) {
                    return new CachedItem(stack, null, 1.0f, 1.0f, 1.0f, 1.0f);
                }
                int tint = mc.getItemColors().getColor(stack, 0);
                if (tint == -1) {
                    return new CachedItem(stack, sprite, 1.0f, 1.0f, 1.0f, 1.0f);
                }
                return new CachedItem(stack, sprite, ((tint >> 16) & 0xFF) / 255.0f, ((tint >> 8) & 0xFF) / 255.0f, (tint & 0xFF) / 255.0f,
                        Math.max(0.01f, ((tint >> 24) & 0xFF) / 255.0f));
            } catch (Throwable ignored) {
                return null;
            }
        }

        private static boolean hasMultipleTintLayers(List<net.minecraft.client.renderer.block.model.BakedQuad> quads) {
            if (quads == null) return false;
            for (var quad : quads) {
                if (quad.isTinted() && quad.getTintIndex() > 0) {
                    return true;
                }
            }
            return false;
        }

        public static boolean renderFluid(GuiGraphics graphics, ResourceLocation id, int x, int y) {
            if (id == null) return false;
            CachedFluid cached = FLUID_RENDER_CACHE.computeIfAbsent(id, Ingredients::computeFluid);
            if (cached == null) return false;
            graphics.blit(x, y, 0, 16, 16, cached.sprite(), cached.r(), cached.g(), cached.b(), cached.a());
            return true;
        }

        private static Fluid resolveFluid(ResourceLocation id) {
            var fluid = ForgeRegistries.FLUIDS.getValue(id);
            if (fluid != null && fluid != Fluids.EMPTY) {
                return fluid;
            }
            for (String ns : new String[]{"gtceu", "start_core", "gtceu_start"}) {
                var alt = ForgeRegistries.FLUIDS.getValue(ResourceLocation.tryParse(ns + ":" + id.getPath()));
                if (alt != null && alt != Fluids.EMPTY) {
                    return alt;
                }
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
                if (stillTexture == null) {
                    stillTexture = ext.getStillTexture();
                }
                if (stillTexture == null) return null;

                var sprite = Minecraft.getInstance().getTextureAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS).apply(stillTexture);
                if (sprite == null) return null;

                int tint = ext.getTintColor(fs);
                if ((tint == 0xFFFFFFFF || tint == 0) && ext.getTintColor() != 0) {
                    tint = ext.getTintColor();
                }
                return new CachedFluid(sprite, ((tint >> 16) & 0xFF) / 255.0f, ((tint >> 8) & 0xFF) / 255.0f, (tint & 0xFF) / 255.0f,
                        Math.max(0.01f, ((tint >> 24) & 0xFF) / 255.0f));
            } catch (Throwable ignored) {
                return null;
            }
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

        public static void renderNotes(GuiGraphics graphics, CoreModelGraph graph, double canvasMouseX, double canvasMouseY, Set<String> selectedNoteIds,
                                       double screenLeft, double screenRight, double screenTop, double screenBottom) {
            if (graph == null) return;
            Font font = Minecraft.getInstance().font;
            for (CoreModelBox.Note note : graph.getStickyNotes()) {
                if (note == null) continue;
                double nx = note.posX;
                double ny = note.posY;
                if (nx + note.width < screenLeft || nx > screenRight || ny + note.height < screenTop || ny > screenBottom) {
                    continue;
                }
                renderSingleNote(graphics, font, note, canvasMouseX, canvasMouseY, selectedNoteIds != null && selectedNoteIds.contains(note.id));
            }
        }

        /** Header buttons: 0 = delete, 1 = colour. */
        private static int buttonX(CoreModelBox.Note note, int i) {
            return (int) note.posX + (int) note.width - BTN_SIZE - 3 - i * (BTN_SIZE + 2);
        }

        private static boolean overButton(CoreModelBox.Note note, int i, double mx, double my) {
            return isMouseOver(mx, my, buttonX(note, i), (int) note.posY + 2, BTN_SIZE, BTN_SIZE);
        }

        private static void renderSingleNote(GuiGraphics graphics, Font font, CoreModelBox.Note note, double mouseX, double mouseY, boolean selected) {
            int x = (int) note.posX;
            int y = (int) note.posY;
            int w = (int) note.width;
            int h = (int) note.height;
            int color = note.color;

            if (selected) {
                graphics.renderOutline(x - 2, y - 2, w + 4, h + 4, 0xFF00E5FF);
                graphics.renderOutline(x - 1, y - 1, w + 2, h + 2, 0x8800E5FF);
            }

            int borderCol = (color & 0x00FFFFFF) | 0xEE000000;
            graphics.fill(x, y, x + w, y + h, 0xEE1E2430);
            graphics.renderOutline(x, y, w, h, borderCol);

            int headerH = (int) CoreModelBox.Note.HEADER_HEIGHT;
            graphics.fill(x, y, x + w, y + headerH, (color & 0x00FFFFFF) | 0x99000000);
            graphics.fill(x, y + headerH - 1, x + w, y + headerH, borderCol);
            graphics.drawString(font, "★ " + note.title, x + 4, y + 5, 0xFFFFFFFF, true);

            drawIconButton(graphics, font, "✕", buttonX(note, 0), y + 2, BTN_SIZE, BTN_SIZE, overButton(note, 0, mouseX, mouseY), 0xFFFF5555, 0x55FF0000);
            ClientRenderBox.drawColorCycleButton(graphics, buttonX(note, 1), y + 2, BTN_SIZE, BTN_SIZE, overButton(note, 1, mouseX, mouseY), color);

            if (note.content != null && !note.content.isEmpty()) {
                int textY = y + headerH + 5;
                for (FormattedCharSequence line : font.split(FormattedText.of(note.content), w - 12)) {
                    if (textY + 9 > y + h - 4) break;
                    graphics.drawString(font, line, x + 6, textY, 0xFFE2E8F0, false);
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
                    ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.literal("§c✕ ").append(Component.translatable("gui.gtcalcboard.note.tooltip_delete")), mouseX, mouseY);
                    return;
                }
                if (overButton(note, 1, canvasMouseX, canvasMouseY)) {
                    ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.literal("§e✦ ").append(Component.translatable("gui.gtcalcboard.frame.tooltip_color")), mouseX, mouseY);
                    return;
                }
            }
        }

        static void drawIconButton(GuiGraphics graphics, Font font, String icon, int bx, int by, int bw, int bh, boolean hover, int textCol, int hoverBg) {
            graphics.fill(bx, by, bx + bw, by + bh, hover ? (hoverBg != 0 ? hoverBg : 0x66FFFFFF) : 0x33000000);
            graphics.renderOutline(bx, by, bw, bh, hover ? 0xFFFFFFFF : 0x55FFFFFF);
            graphics.drawString(font, icon, bx + (bw - font.width(icon)) / 2, by + (bh - 8) / 2, textCol, false);
        }

        private static boolean isMouseOver(double mx, double my, int x, int y, int w, int h) {
            return mx >= x && mx <= x + w && my >= y && my <= y + h;
        }

        public static NoteAction getClickedAction(CoreModelBox.Note note, double mouseX, double mouseY) {
            if (note == null) return NoteAction.NONE;
            int x = (int) note.posX;
            int y = (int) note.posY;
            int w = (int) note.width;
            int h = (int) note.height;

            if (mouseX >= x + w - 12 && mouseX <= x + w && mouseY >= y + h - 12 && mouseY <= y + h) {
                return NoteAction.RESIZE;
            }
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
            while (visualStep * zoom < 36.0) {
                visualStep *= 2;
            }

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

        private static final String[] EMPTY_START_KEYS = {"gui.gtcalcboard.empty.search", "gui.gtcalcboard.empty.import", "gui.gtcalcboard.empty.tutorial"};
        private static final int EMPTY_ROW_H = 18;

        private static int emptyStartWidth(Font font) {
            int w = 150;
            for (String key : EMPTY_START_KEYS) w = Math.max(w, font.width(Component.translatable(key)) + 20);
            return w;
        }

        /** Which start row of an empty page is under the mouse, or -1. */
        public static int emptyStartRowAt(Font font, int canvasLeft, int width, int height, double mouseX, double mouseY) {
            int w = emptyStartWidth(font);
            int x = (canvasLeft + width - w) / 2;
            int row = (int) Math.floor((mouseY - height / 2.0) / EMPTY_ROW_H);
            return mouseX >= x && mouseX <= x + w && row >= 0 && row < EMPTY_START_KEYS.length ? row : -1;
        }

        /** An empty page shows three ways to start instead of a blank board. */
        public static void renderEmptyStart(GuiGraphics graphics, Font font, int canvasLeft, int width, int height, int mouseX, int mouseY) {
            int w = emptyStartWidth(font);
            int x = (canvasLeft + width - w) / 2;
            int y = height / 2;
            String title = Component.translatable("gui.gtcalcboard.empty.title").getString();
            graphics.drawString(font, title, x + (w - font.width(title)) / 2, y - 16, ClientGui.Theme.MUTED, false);
            int hovered = emptyStartRowAt(font, canvasLeft, width, height, mouseX, mouseY);
            for (int i = 0; i < EMPTY_START_KEYS.length; i++) {
                int rowY = y + i * EMPTY_ROW_H;
                graphics.fill(x, rowY, x + w, rowY + EMPTY_ROW_H - 2, i == hovered ? ClientGui.Theme.ROW_HOVER : ClientGui.Theme.PANEL);
                graphics.renderOutline(x, rowY, w, EMPTY_ROW_H - 2, i == hovered ? ClientGui.Theme.HOVER_LINE : ClientGui.Theme.LINE);
                graphics.drawString(font, Component.translatable(EMPTY_START_KEYS[i]), x + 10, rowY + 4,
                        i == hovered ? ClientGui.Theme.TEXT : ClientGui.Theme.MUTED, false);
            }
        }

        static void renderQuickAddMarker(GuiGraphics graphics, Font font, double qx, double qy, double canvasMouseX, double canvasMouseY,
                                         ClientGuiCanvas.QuickAdd markerHandler, CoreModelGraph graph) {
            graphics.fill((int) (qx - 47), (int) (qy - 13), (int) (qx + 48), (int) (qy + 13), 0xDD0F172A);
            graphics.renderOutline((int) (qx - 47), (int) (qy - 13), 95, 26, 0x88334155);
            hudButton(graphics, font, qx - 44, qy - 10, canvasMouseX, canvasMouseY, "?", 0xEE10B981, 0xBB059669, 0xFF6EE7B7, 0xCC10B981);
            hudButton(graphics, font, qx - 21, qy - 10, canvasMouseX, canvasMouseY, "↔", 0xEE0284C7, 0xBB0369A1, 0xFF7DD3FC, 0xCC0284C7);
            hudButton(graphics, font, qx + 2, qy - 10, canvasMouseX, canvasMouseY, "▦", 0xEE8B5CF6, 0xBB6D28D9, 0xFFC4B5FD, 0xCC7C3AED);
            hudButton(graphics, font, qx + 25, qy - 10, canvasMouseX, canvasMouseY, "▪", 0xEEF59E0B, 0xBBB45309, 0xFFFDE68A, 0xCCD97706);

            // Flyout above the ↔ button when the marker came from a dragged wire.
            if (markerHandler == null || !markerHandler.hasQuickAddWireContext()) return;
            if (!(canvasMouseX >= qx - 23 && canvasMouseX <= qx + 1 && canvasMouseY >= qy - 62 && canvasMouseY <= qy + 12)) return;

            CoreModelNode srcNode = markerHandler.quickAddWireSourceNode;
            int portIdx = markerHandler.quickAddWirePortIdx;
            boolean isInput = markerHandler.quickAddWireIsInput;
            CoreSolver.PortFlowStats stats = (graph != null && srcNode != null)
                    ? (isInput ? graph.getInputPortStats(srcNode, portIdx) : graph.getOutputPortStats(srcNode, portIdx)) : null;
            // A missing (input) or spare (output) amount adds a supply or drain button below.
            boolean twoButtons = stats != null && Math.max(0.0, stats.requiredOrProducedRate() - stats.connectedRate()) > 0.0001;

            int top = twoButtons ? 60 : 36;
            graphics.fill((int) (qx - 23), (int) (qy - top), (int) (qx + 1), (int) (qy - 11), 0xDD0F172A);
            graphics.renderOutline((int) (qx - 23), (int) (qy - top), 24, top - 11, 0x88334155);
            double lowerY = qy - 34;
            double mainY = twoButtons ? qy - 58 : lowerY;
            if (twoButtons) {
                if (isInput) {
                    hudButton(graphics, font, qx - 21, lowerY, canvasMouseX, canvasMouseY, "↑", 0xEE059669, 0xBB10B981, 0xFF6EE7B7, 0xCC10B981);
                } else {
                    hudButton(graphics, font, qx - 21, lowerY, canvasMouseX, canvasMouseY, "↓", 0xEEEA580C, 0xBBF97316, 0xFFFDBA74, 0xCCF97316);
                }
            }
            if (isInput) {
                hudButton(graphics, font, qx - 21, mainY, canvasMouseX, canvasMouseY, "∞", 0xEE0369A1, 0xBB0284C7, 0xFF7DD3FC, 0xCC0284C7);
            } else {
                hudButton(graphics, font, qx - 21, mainY, canvasMouseX, canvasMouseY, "✕", 0xEE9333EA, 0xBBA855F7, 0xFFD8B4FE, 0xCCA855F7);
            }
        }

        private static void hudButton(GuiGraphics graphics, Font font, double bx, double by, double mx, double my, String icon, int hoverBg, int baseBg, int hoverBorder, int baseBorder) {
            boolean hover = mx >= bx && mx <= bx + 20 && my >= by && my <= by + 20;
            int x = (int) bx;
            int y = (int) by;
            graphics.fill(x, y, x + 20, y + 20, hover ? hoverBg : baseBg);
            graphics.renderOutline(x, y, 20, 20, hover ? hoverBorder : baseBorder);
            graphics.drawString(font, icon, (int) (x + 10 - font.width(icon) / 2.0f), y + 6, 0xFFFFFFFF, false);
        }

        private record LoadingTask(String title, int percent, boolean indeterminate, String statusText, String subtitle) {}

        public static void renderCentralLoadingCard(GuiGraphics graphics, Font font, int screenWidth, int screenHeight, boolean anyModalOpen, ClientGuiWidgets.FavoritesDock favoritesDockWidget) {
            if (anyModalOpen) return;

            List<LoadingTask> tasks = new ArrayList<>();
            String recipesTitle = Component.translatable("gui.gtcalcboard.status.task_recipes").getString();
            String inProgress = Component.translatable("gui.gtcalcboard.status.in_progress").getString();
            if (ClientSearch.Cache.IS_CACHING) {
                var prog = ClientSearch.Cache.CACHING_PROGRESS;
                int pct = (prog != null && prog.totalPhases() > 0) ? (int) (prog.currentPhase() * 100.0 / prog.totalPhases()) : 0;
                String sub = (prog != null && prog.phaseKey() != null) ? Component.translatable(prog.phaseKey()).getString() : "";
                tasks.add(new LoadingTask(recipesTitle, pct, false, pct + "%", sub));
            } else if (favoritesDockWidget != null && favoritesDockWidget.isEmiLoading()) {
                tasks.add(new LoadingTask(recipesTitle, 30, true, inProgress, Component.translatable("gui.gtcalcboard.favorites_dock.loading_emi").getString()));
            }

            if (CoreCatalogAddon.Catalog.getInstance().isExhaustiveScanRunning) {
                int pct = (int) Math.round(CoreCatalogAddon.Catalog.getInstance().exhaustiveProgress * 100.0);
                tasks.add(new LoadingTask(Component.translatable("gui.gtcalcboard.status.task_addons").getString(), pct, false, pct + "%",
                        Component.translatable("gui.gtcalcboard.status.indexing_addons", pct).getString()));
            }

            if (!CoreCatalogParts.Structures.initialized) {
                tasks.add(new LoadingTask(Component.translatable("gui.gtcalcboard.status.task_multiblocks").getString(), 50, true, inProgress,
                        Component.translatable("gui.gtcalcboard.status.indexing_multiblocks").getString()));
            }

            if (tasks.isEmpty()) return;

            int cardW = 340;
            int rowH = 34;
            int cardH = 26 + tasks.size() * rowH + 4;
            int cardX = (screenWidth - cardW) / 2;
            int cardY = screenHeight - cardH - 24;

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 450);

            graphics.fill(cardX, cardY, cardX + cardW, cardY + cardH, 0xF0101520);
            graphics.renderOutline(cardX, cardY, cardW, cardH, 0xFF35445E);
            graphics.fill(cardX, cardY, cardX + cardW, cardY + 20, 0xEE182232);
            graphics.fill(cardX, cardY + 19, cardX + cardW, cardY + 20, 0xFF2A364D);
            graphics.drawString(font, "§e⏳ " + Component.translatable("gui.gtcalcboard.status.loading_header").getString(), cardX + 8, cardY + 6, 0xFFFFFFFF, false);

            int curY = cardY + 24;
            int barX = cardX + 10;
            int barW = cardW - 20;
            for (LoadingTask task : tasks) {
                graphics.drawString(font, "§f" + task.title, cardX + 10, curY, 0xFFE0E0E0, false);
                String status = "§7" + task.statusText;
                graphics.drawString(font, status, cardX + cardW - 10 - font.width(status), curY, 0xFFAAAAAA, false);
                if (task.subtitle != null && !task.subtitle.isEmpty()) {
                    graphics.drawString(font, font.plainSubstrByWidth("§8" + task.subtitle, cardW - 20), cardX + 10, curY + 10, 0xFF888888, false);
                }

                int barY = curY + 22;
                graphics.fill(barX, barY, barX + barW, barY + 3, 0xFF222733);
                graphics.renderOutline(barX, barY, barW, 3, 0xFF3D4659);
                if (task.indeterminate) {
                    float pos = (System.currentTimeMillis() % 1500) / 1500.0f;
                    int segX = barX + (int) (pos * (barW - 45));
                    graphics.fill(segX, barY, segX + 45, barY + 3, 0xFF4A90E2);
                } else {
                    int fillW = (int) (barW * Math.max(0.05f, Math.min(1.0f, task.percent / 100.0f)));
                    graphics.fill(barX, barY, barX + fillW, barY + 3, 0xFF4A90E2);
                }
                curY += rowH;
            }

            graphics.pose().popPose();
        }
    }

    /** Draws the wires with their priority badges and pulse dots, and keeps the hover index. */
    public static class Wires {

        private record WireLabel(float x, float y, String text, boolean hovered) {}

        private record WirePriorityBadge(float x, float y, int priority) {}

        public final WireIndex wireSpatialIndex = new WireIndex();
        private final FloatArrayList visibleWiresBuffer = new FloatArrayList();
        private final float[] scratchCp = new float[4];
        private boolean spatialDirty = true;

        public void markDirty() {
            this.spatialDirty = true;
            Particles.clearCache();
        }

        public CoreModelGraph.ConnectionEdge findHoveredWire(double canvasMouseX, double canvasMouseY, double maxDist) {
            for (WireIndex.IndexedWire iw : wireSpatialIndex.queryCandidates(canvasMouseX, canvasMouseY, maxDist)) {
                if (Connections.isPointNearBezier(iw.x1(), iw.y1(), iw.x2(), iw.y2(), iw.fromDirX(), iw.toDirX(), canvasMouseX, canvasMouseY, maxDist)) {
                    return iw.edge();
                }
            }
            return null;
        }

        public record ResolvedWireEndpoints(
                float x1, float y1, float x2, float y2,
                float fromDirX, float toDirX,
                boolean isInternalCull
        ) {}

        private record PortAnchor(float x, float y, float dirX) {}

        private static PortAnchor resolvePortAnchor(CoreModelGraph graph, Function<CoreModelNode, ClientGuiCard> widgets,
                                                    CoreModelNode node, int portIndex, boolean isInput) {
            if (node == null) {
                return new PortAnchor(0, 0, isInput ? -1.0f : 1.0f);
            }

            CoreModelBox folded = graph.getFoldedFrameForNode(node.id);
            if (folded != null) {
                CoreSolverTopology.FoldedPortSummary summary = CoreSolverTopology.aggregateFoldedPorts(graph, folded);
                int idx = Math.max(0, isInput
                        ? summary.findInputIndexForOrigin(node.id, portIndex)
                        : summary.findOutputIndexForOrigin(node.id, portIndex));
                boolean left = isInput != folded.isFlipped;
                float x = (float) (left ? folded.posX + 5.0 : folded.posX + folded.width - 5.0);
                float y = (float) (folded.posY + 64.0 + idx * 18.0 + 8.0);
                return new PortAnchor(x, y, left ? -1.0f : 1.0f);
            }

            CoreModelBox emb = graph.getEmbeddedFrameForNode(node.id);
            if (emb != null) {
                double[] pt = ClientRenderPanel.getEmbeddedPortAnchor(emb, node, portIndex, isInput);
                return new PortAnchor((float) pt[0], (float) pt[1], isInput == emb.isFlipped ? 1.0f : -1.0f);
            }

            // Inputs point left and outputs right, mirrored when the card is flipped.
            float dir = isInput == node.isFlipped ? 1.0f : -1.0f;
            ClientGuiCard widget = widgets.apply(node);
            if (widget != null) {
                return isInput
                        ? new PortAnchor(widget.portX(true, portIndex), widget.portY(true, portIndex), dir)
                        : new PortAnchor(widget.portX(false, portIndex), widget.portY(false, portIndex), dir);
            }
            if (node.isJunction() || node.isBoundaryPin()) {
                return new PortAnchor((float) (node.posX + (dir > 0 ? 32 : 0)), (float) (node.posY + 16.0), dir);
            }
            float x = isInput ? (float) node.posX : (float) (node.posX + node.getCardWidth());
            return new PortAnchor(x, (float) (node.posY + 20.0), dir);
        }

        public static ResolvedWireEndpoints resolveWireEndpointsForWidgets(CoreModelGraph graph,
                Function<CoreModelNode, ClientGuiCard> widgets, CoreModelGraph.ConnectionEdge edge) {
            CoreModelNode fromNode = graph.findNodeById(edge.fromNodeId());
            CoreModelNode toNode = graph.findNodeById(edge.toNodeId());
            if (fromNode == null || toNode == null) return null;

            CoreModelBox fromFolded = graph.getFoldedFrameForNode(fromNode.id);
            if (fromFolded != null && fromFolded.equals(graph.getFoldedFrameForNode(toNode.id))) {
                return new ResolvedWireEndpoints(0, 0, 0, 0, 0, 0, true);
            }

            PortAnchor from = resolvePortAnchor(graph, widgets, fromNode, edge.outputIndex(), false);
            PortAnchor to = resolvePortAnchor(graph, widgets, toNode, edge.inputIndex(), true);
            return new ResolvedWireEndpoints(from.x(), from.y(), to.x(), to.y(), from.dirX(), to.dirX(), false);
        }

        private void updateSpatialIndex(ClientGuiScreen screen, CoreModelGraph graph) {
            if (!spatialDirty) return;
            wireSpatialIndex.clear();
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                ResolvedWireEndpoints pts = resolveWireEndpointsForWidgets(graph, screen::findWidgetForNode, edge);
                if (pts == null || pts.isInternalCull()) continue;
                wireSpatialIndex.insert(edge, pts.x1(), pts.y1(), pts.x2(), pts.y2(), pts.fromDirX(), pts.toDirX());
            }
            spatialDirty = false;
        }

        public void renderWires(GuiGraphics graphics, ClientGuiScreen screen, CoreModelGraph graph,
                                double canvasMouseX, double canvasMouseY,
                                double screenLeft, double screenRight, double screenTop, double screenBottom,
                                double zoom, Function<CoreModelNode, ClientGuiCard> widgets) {
            boolean exporting = ExportScope.isActive();
            if (!exporting) updateSpatialIndex(screen, graph);
            CoreModelGraph.ConnectionEdge hoveredEdge = exporting ? null : findHoveredWire(canvasMouseX, canvasMouseY, 6.0);
            boolean showRates = !exporting && zoom >= 0.6;
            List<WireLabel> labels = new ArrayList<>();

            Connections.beginBatch(graphics);
            visibleWiresBuffer.clear();
            List<WirePriorityBadge> priorityBadges = new ArrayList<>();
            // Priority only means something where one output feeds several wires.
            Map<String, Integer> wiresPerOutput = new HashMap<>();
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                wiresPerOutput.merge(edge.fromNodeId() + "#" + edge.outputIndex(), 1, Integer::sum);
            }
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                boolean showPriority = edge.priority() > 0 && wiresPerOutput.get(edge.fromNodeId() + "#" + edge.outputIndex()) > 1;
                ResolvedWireEndpoints pts = resolveWireEndpointsForWidgets(graph, widgets, edge);
                if (pts == null || pts.isInternalCull()) continue;

                float x1 = pts.x1();
                float y1 = pts.y1();
                float x2 = pts.x2();
                float y2 = pts.y2();
                CoreModelNode fromNode = graph.findNodeById(edge.fromNodeId());
                CoreModelNode toNode = graph.findNodeById(edge.toNodeId());

                Connections.computeControlPoints(x1, y1, x2, y2, pts.fromDirX(), pts.toDirX(), scratchCp);
                float minX = Math.min(Math.min(x1, x2), Math.min(scratchCp[0], scratchCp[2])) - 16.0f;
                float maxX = Math.max(Math.max(x1, x2), Math.max(scratchCp[0], scratchCp[2])) + 16.0f;
                float minY = Math.min(Math.min(y1, y2), Math.min(scratchCp[1], scratchCp[3])) - 16.0f;
                float maxY = Math.max(Math.max(y1, y2), Math.max(scratchCp[1], scratchCp[3])) + 16.0f;
                if (maxX < screenLeft || minX > screenRight || maxY < screenTop || minY > screenBottom) {
                    continue;
                }

                if (showPriority) {
                    // Midpoint of the curve (t = 0.5).
                    float mx = (x1 + 3 * scratchCp[0] + 3 * scratchCp[2] + x2) * 0.125f;
                    float my = (y1 + 3 * scratchCp[1] + 3 * scratchCp[3] + y2) * 0.125f;
                    priorityBadges.add(new WirePriorityBadge(mx, my, edge.priority()));
                }

                float satRatio = calculateSaturationRatio(graph, toNode, edge.inputIndex());
                CoreModelRecipe.Stack carried = edge.outputIndex() >= 0 && edge.outputIndex() < fromNode.outputs.size()
                        ? fromNode.outputs.get(edge.outputIndex()) : null;
                int base = carried != null && carried.isFluid() ? ClientGui.Theme.WIRE_FLUID : ClientGui.Theme.WIRE_ITEM;
                boolean hovered = edge.equals(hoveredEdge);
                int color;
                float thickness = 1.5f;
                if (hovered) {
                    color = ClientGui.Theme.TEXT;
                    thickness = 2.0f;
                } else if (!exporting && ClientTutorial.INSTANCE.isWireGlowing(fromNode.id, toNode.id)) {
                    color = ClientTutorial.getGlowBorderColor(ClientGui.Theme.POWER);
                    thickness = 3.0f;
                } else {
                    // Under-supplied wires shade towards red.
                    color = ClientGui.Colors.getInterpolatedWireColor(ClientGui.Theme.PROBLEM, base, satRatio);
                }
                Connections.addBezierToBatch(x1, y1, x2, y2, pts.fromDirX(), pts.toDirX(), color, thickness);
                if ((showRates || hovered) && carried != null) {
                    float mx = (x1 + 3 * scratchCp[0] + 3 * scratchCp[2] + x2) * 0.125f;
                    float my = (y1 + 3 * scratchCp[1] + 3 * scratchCp[3] + y2) * 0.125f;
                    String rate = ClientGuiFormat.formatRate(ClientWebJson.flowRate(graph, edge, fromNode), carried);
                    // With a priority badge at the midpoint, the rate sits just right of it.
                    float lx = showPriority ? mx + 9 + Minecraft.getInstance().font.width(rate) / 2.0f : mx;
                    labels.add(new WireLabel(lx, my, rate, hovered));
                }

                // Pulse data per wire: ends, directions, saturation, source speed, badge code (-1 buffer, n>1 batch).
                float fromEff;
                float badgeCode = 1.0f;
                if (fromNode.isJunctionBuffer()) {
                    fromEff = (float) fromNode.getJunctionChargeDuration(graph);
                    badgeCode = -1.0f;
                } else if (fromNode.isJunction()) {
                    fromEff = 1.0f;
                } else {
                    fromEff = (float) fromNode.getEfficiency();
                    int mult = Particles.getBatchMultiplier(fromNode);
                    if (mult > 1) badgeCode = mult;
                }
                visibleWiresBuffer.addElements(visibleWiresBuffer.size(), new float[] {x1, y1, x2, y2, pts.fromDirX(), pts.toDirX(), satRatio, fromEff, badgeCode});
            }

            ClientGuiCard wireStart = exporting ? null : screen.canvasHandler.ctx.wires.wireStartNode;
            if (wireStart != null) {
                renderActiveWireDragging(screen, graph, wireStart, canvasMouseX, canvasMouseY);
            }
            Connections.endBatch();

            var animMode = CoreStorage.getInstance().getWireAnimationMode();
            if (!exporting && zoom >= 0.28 && animMode != CoreModelTypes.WireAnimation.DISABLED) {
                Connections.renderPulseDotsBatch(graphics, visibleWiresBuffer, animMode);
            }

            if (!labels.isEmpty()) {
                Font font = Minecraft.getInstance().font;
                for (WireLabel label : labels) {
                    int tw = font.width(label.text());
                    int lx = Math.round(label.x() - tw / 2.0f);
                    int ly = Math.round(label.y() - 4);
                    graphics.fill(lx - 3, ly - 2, lx + tw + 3, ly + 10, ClientGui.Theme.CANVAS);
                    graphics.drawString(font, label.text(), lx, ly, label.hovered() ? ClientGui.Theme.TEXT : ClientGui.Theme.MUTED, false);
                }
            }

            if (!priorityBadges.isEmpty() && zoom >= 0.28) {
                Font font = Minecraft.getInstance().font;
                for (WirePriorityBadge b : priorityBadges) {
                    graphics.pose().pushPose();
                    graphics.pose().translate(b.x(), b.y(), 0.0f);
                    graphics.pose().scale(0.65f, 0.65f, 1.0f);
                    String text = "P" + b.priority();
                    int tw = font.width(text);
                    int halfW = tw / 2;
                    graphics.fill(-halfW - 3, -6, halfW + 3, 6, ClientGui.Theme.CANVAS);
                    graphics.renderOutline(-halfW - 3, -6, tw + 6, 12, ClientGui.Theme.SELECTED);
                    graphics.drawString(font, text, -halfW, -4, ClientGui.Theme.SELECTED, false);
                    graphics.pose().popPose();
                }
            }
        }

        static float calculateSaturationRatio(CoreModelGraph graph, CoreModelNode toNode, int inputIndex) {
            var stats = graph.getInputPortStats(toNode, inputIndex);
            if (stats == null || !stats.isConnected()) return 1.0f;
            double targetReq = stats.effectiveRate() > 0.0001 ? stats.effectiveRate() : stats.requiredOrProducedRate();
            if (targetReq <= 0.0001) return 1.0f;
            if (stats.connectedRate() <= 0.0001) return 0.0f;
            return (float) Math.min(1.0, stats.connectedRate() / targetReq);
        }

        /** Wire(s) following the mouse while dragging from a slot; all selected slots drag together. */
        private static void renderActiveWireDragging(ClientGuiScreen screen, CoreModelGraph graph, ClientGuiCard wireStart, double canvasMouseX, double canvasMouseY) {
            var canvasHandler = screen.canvasHandler;
            boolean isInput = canvasHandler.ctx.wires.wireStartIsInput;
            int portIdx = canvasHandler.ctx.wires.wireStartPortIdx;
            if (screen.selectionModel.isPortSelected(wireStart.node.id, isInput, portIdx) && screen.selectionModel.selectedPorts.size() > 1) {
                for (ClientGui.PortRef p : screen.selectionModel.selectedPorts) {
                    CoreModelNode pNode = graph.findNodeById(p.nodeId());
                    if (pNode != null) {
                        addDragWire(screen, graph, pNode, p.portIndex(), p.isInput(), canvasMouseX, canvasMouseY, 0xFF38BDF8, 2.5f);
                    }
                }
                return;
            }
            int color = Screen.hasShiftDown() ? 0xFFFFD700 : ClientGui.Theme.SELECTED;
            addDragWire(screen, graph, wireStart.node, portIdx, isInput, canvasMouseX, canvasMouseY, color, 3.0f);
        }

        private static void addDragWire(ClientGuiScreen screen, CoreModelGraph graph, CoreModelNode node, int portIdx, boolean isInput,
                                        double canvasMouseX, double canvasMouseY, int color, float thickness) {
            PortAnchor anchor = resolvePortAnchor(graph, screen::findWidgetForNode, node, portIdx, isInput);
            float mx = (float) canvasMouseX;
            float my = (float) canvasMouseY;
            if (isInput) {
                Connections.addBezierToBatch(mx, my, anchor.x(), anchor.y(), 1.0f, anchor.dirX(), color, thickness);
            } else {
                Connections.addBezierToBatch(anchor.x(), anchor.y(), mx, my, anchor.dirX(), -1.0f, color, thickness);
            }
        }
    }

    public static class Connections {

        private static BufferBuilder activeBatch = null;
        private static Matrix4f activePose = null;

        private static final float[] SCRATCH_CP = new float[4];
        private static final float[] SCRATCH_RGB = new float[3];

        public static void beginBatch(GuiGraphics graphics) {
            activePose = graphics.pose().last().pose();
            activeBatch = beginQuads(graphics);
        }

        /** How far a control point sits from its end: half the span, or a short loop when the wire runs backwards. */
        private static float controlOffset(float proj) {
            return proj >= 0.0f
                    ? Math.max(30.0f, proj * 0.5f)
                    : Math.min(65.0f, Math.max(30.0f, 20.0f + (float) Math.sqrt(-proj) * 2.2f));
        }

        public static void computeControlPoints(float x1, float y1, float x2, float y2, float dir1X, float dir2X, float[] out4) {
            out4[0] = x1 + controlOffset((x2 - x1) * dir1X) * dir1X;
            out4[1] = y1;
            out4[2] = x2 + controlOffset((x1 - x2) * dir2X) * dir2X;
            out4[3] = y2;
        }

        /** Rough curve length: the average of the chord and the control polygon. */
        private static float arcLength(float x1, float y1, float x2, float y2, float[] cp) {
            float chord = (float) Math.hypot(x2 - x1, y2 - y1);
            float net = (float) (Math.hypot(cp[0] - x1, cp[1] - y1) + Math.hypot(cp[2] - cp[0], cp[3] - cp[1]) + Math.hypot(x2 - cp[2], y2 - cp[3]));
            return (chord + net) * 0.5f;
        }

        public static void addBezierToBatch(float x1, float y1, float x2, float y2, float dir1X, float dir2X, int color, float thickness) {
            if (activeBatch == null || activePose == null) return;

            computeControlPoints(x1, y1, x2, y2, dir1X, dir2X, SCRATCH_CP);
            float cx1 = SCRATCH_CP[0], cy1 = SCRATCH_CP[1], cx2 = SCRATCH_CP[2], cy2 = SCRATCH_CP[3];
            int numPoints = Math.max(16, Math.min(32, (int) (arcLength(x1, y1, x2, y2, SCRATCH_CP) / 16.0f)));
            float halfThick = thickness * 0.5f;
            float a = ((color >> 24) & 0xFF) / 255.0f;
            float r = ((color >> 16) & 0xFF) / 255.0f;
            float g = ((color >> 8) & 0xFF) / 255.0f;
            float b = (color & 0xFF) / 255.0f;

            float prevX = x1;
            float prevY = y1;
            for (int i = 1; i <= numPoints; i++) {
                float t = (float) i / numPoints;
                float currX = bezier(t, x1, cx1, cx2, x2);
                float currY = bezier(t, y1, cy1, cy2, y2);

                float segDx = currX - prevX;
                float segDy = currY - prevY;
                float len = (float) Math.hypot(segDx, segDy);
                if (len < 0.001f) len = 1.0f;
                float nx = -segDy / len * halfThick;
                float ny = segDx / len * halfThick;

                activeBatch.vertex(activePose, prevX + nx, prevY + ny, 0.0f).color(r, g, b, a).endVertex();
                activeBatch.vertex(activePose, currX + nx, currY + ny, 0.0f).color(r, g, b, a).endVertex();
                activeBatch.vertex(activePose, currX - nx, currY - ny, 0.0f).color(r, g, b, a).endVertex();
                activeBatch.vertex(activePose, prevX - nx, prevY - ny, 0.0f).color(r, g, b, a).endVertex();

                prevX = currX;
                prevY = currY;
            }
        }

        public static void endBatch() {
            if (activeBatch != null) {
                endQuads();
                activeBatch = null;
                activePose = null;
            }
        }

        public static void renderBezier(GuiGraphics graphics, float x1, float y1, float x2, float y2, int color, float thickness) {
            beginBatch(graphics);
            addBezierToBatch(x1, y1, x2, y2, 1.0f, -1.0f, color, thickness);
            endBatch();
        }

        /** Pulse dots for up to 80 wires; wires holds 9 floats per wire as written by Wires.renderWires. */
        static void renderPulseDotsBatch(GuiGraphics graphics, it.unimi.dsi.fastutil.floats.FloatList wires, CoreModelTypes.WireAnimation mode) {
            if (wires.isEmpty() || mode == CoreModelTypes.WireAnimation.DISABLED) return;

            Matrix4f pose = graphics.pose().last().pose();
            BufferBuilder buffer = beginQuads(graphics);

            long now = System.currentTimeMillis();
            int count = Math.min(wires.size() / 9, 80);
            List<float[]> badgePositions = new ArrayList<>();
            List<String> badgeTexts = new ArrayList<>();

            for (int w = 0; w < count; w++) {
                int o = w * 9;
                float x1 = wires.getFloat(o);
                float y1 = wires.getFloat(o + 1);
                float x2 = wires.getFloat(o + 2);
                float y2 = wires.getFloat(o + 3);
                float ratio = wires.getFloat(o + 6);
                float fromEff = wires.getFloat(o + 7);
                float badgeCode = wires.getFloat(o + 8);

                float periodMs;
                if (badgeCode == -1.0f) {
                    periodMs = Particles.computeBufferAnimationPeriodMs(fromEff);
                } else if (fromEff < 0.999f && fromEff > 0.0f) {
                    periodMs = Particles.computeDeratedTravelPeriodMs(fromEff);
                } else {
                    periodMs = (float) Particles.BASE_TRAVEL_PERIOD_MS;
                }
                float wirePulseTime = (now % (long) periodMs) / periodMs;

                float pulseTime = computeEffectivePulseTime(wirePulseTime, ratio, mode);
                if (pulseTime < 0.0f) continue;

                computeControlPoints(x1, y1, x2, y2, wires.getFloat(o + 4), wires.getFloat(o + 5), SCRATCH_CP);
                float dotX = bezier(pulseTime, x1, SCRATCH_CP[0], SCRATCH_CP[2], x2);
                float dotY = bezier(pulseTime, y1, SCRATCH_CP[1], SCRATCH_CP[3], y2);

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
                graphics.drawString(font, badgeTexts.get(i), 0, 0, 0xFFFFD700, true);
                graphics.pose().popPose();
            }
        }

        /** In rate-modulated mode a half-fed wire runs its dot over half the period and then waits. */
        private static float computeEffectivePulseTime(float baseTime, float ratio, CoreModelTypes.WireAnimation mode) {
            if (mode != CoreModelTypes.WireAnimation.RATE_MODULATED) return baseTime;
            if (ratio <= 0.001f) return -1.0f;
            return baseTime < ratio ? baseTime / ratio : 1.0f;
        }

        /** White, or red to amber to blue as the wire gets fully fed. */
        private static void computePulseRgb(float ratio, CoreModelTypes.WireAnimation mode, float[] outRgb) {
            if (mode != CoreModelTypes.WireAnimation.RATE_MODULATED) {
                outRgb[0] = 1.0f;
                outRgb[1] = 1.0f;
                outRgb[2] = 1.0f;
            } else if (ratio >= 1.0f) {
                outRgb[0] = 0.22f;
                outRgb[1] = 0.74f;
                outRgb[2] = 0.97f;
            } else if (ratio >= 0.5f) {
                float t = (ratio - 0.5f) / 0.5f;
                outRgb[0] = 0.96f + t * (0.22f - 0.96f);
                outRgb[1] = 0.62f + t * (0.74f - 0.62f);
                outRgb[2] = 0.04f + t * (0.97f - 0.04f);
            } else {
                float t = Math.max(0.0f, ratio / 0.5f);
                outRgb[0] = 0.94f + t * (0.96f - 0.94f);
                outRgb[1] = 0.27f + t * (0.62f - 0.27f);
                outRgb[2] = 0.27f + t * (0.04f - 0.27f);
            }
        }

        public static boolean isPointNearBezier(float x1, float y1, float x2, float y2, float dir1X, float dir2X, double px, double py, double maxDist) {
            computeControlPoints(x1, y1, x2, y2, dir1X, dir2X, SCRATCH_CP);
            float cx1 = SCRATCH_CP[0], cy1 = SCRATCH_CP[1], cx2 = SCRATCH_CP[2], cy2 = SCRATCH_CP[3];

            float minX = Math.min(Math.min(x1, x2), Math.min(cx1, cx2)) - (float) maxDist - 8f;
            float maxX = Math.max(Math.max(x1, x2), Math.max(cx1, cx2)) + (float) maxDist + 8f;
            float minY = Math.min(Math.min(y1, y2), Math.min(cy1, cy2)) - (float) maxDist - 8f;
            float maxY = Math.max(Math.max(y1, y2), Math.max(cy1, cy2)) + (float) maxDist + 8f;
            if (px < minX || px > maxX || py < minY || py > maxY) {
                return false;
            }

            int steps = Math.max(20, Math.min(64, (int) (arcLength(x1, y1, x2, y2, SCRATCH_CP) / 10.0f)));
            double maxDistSq = maxDist * maxDist;
            float prevX = x1;
            float prevY = y1;
            for (int i = 1; i <= steps; i++) {
                float t = (float) i / steps;
                float bx = bezier(t, x1, cx1, cx2, x2);
                float by = bezier(t, y1, cy1, cy2, y2);
                if (distanceToSegmentSquared(px, py, prevX, prevY, bx, by) <= maxDistSq) {
                    return true;
                }
                prevX = bx;
                prevY = by;
            }
            return false;
        }

        private static double distanceToSegmentSquared(double px, double py, double x1, double y1, double x2, double y2) {
            double segDx = x2 - x1;
            double segDy = y2 - y1;
            double l2 = segDx * segDx + segDy * segDy;
            double t = l2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((px - x1) * segDx + (py - y1) * segDy) / l2));
            double dx = px - (x1 + t * segDx);
            double dy = py - (y1 + t * segDy);
            return dx * dx + dy * dy;
        }
    }
}
