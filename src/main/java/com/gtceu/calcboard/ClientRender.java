package com.gtceu.calcboard;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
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
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import com.gtceu.calcboard.ClientGui.Theme;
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
                if (screen.selectionModel.isSelected(id)) { deferredSelected.add(widget); } else if (isWithinViewport(widget, screenLeft, screenRight, screenTop, screenBottom)) {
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
        static void clearCache() { BATCH_MULTIPLIER_CACHE.clear(); }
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
        record IndexedWire(CoreModelGraph.ConnectionEdge edge, float x1, float y1, float x2, float y2, float fromDirX, float toDirX, float lane) {}
        private final Map<Long, List<IndexedWire>> grid = new HashMap<>();
        private final float[] path = new float[Connections.PATH_SIZE];
        private final float[] box = new float[4];
        private static long key(int cx, int cy) { return (((long) cx) << 32) | (cy & 0xFFFFFFFFL); }
        private static int cell(double v) { return (int) Math.floor(v / CELL_SIZE); }
        void clear() { grid.clear(); }
        void insert(CoreModelGraph.ConnectionEdge edge, float x1, float y1, float x2, float y2, float fromDirX, float toDirX, float lane) {
            Connections.bounds(path, Connections.path(x1, y1, x2, y2, fromDirX, toDirX, lane, path), 8.0f, box);
            IndexedWire indexed = new IndexedWire(edge, x1, y1, x2, y2, fromDirX, toDirX, lane);
            for (int cx = cell(box[0]); cx <= cell(box[2]); cx++) {
                for (int cy = cell(box[1]); cy <= cell(box[3]); cy++) { grid.computeIfAbsent(key(cx, cy), k -> new ArrayList<>()).add(indexed); }
            }
        }
        Collection<IndexedWire> queryCandidates(double mouseX, double mouseY, double radius) {
            Set<IndexedWire> candidates = new LinkedHashSet<>();
            for (int cx = cell(mouseX - radius); cx <= cell(mouseX + radius); cx++) {
                for (int cy = cell(mouseY - radius); cy <= cell(mouseY + radius); cy++) {
                    List<IndexedWire> list = grid.get(key(cx, cy));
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
                var item = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("gtceu:programmed_circuit"));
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
            if (cached.sprite() != null) { graphics.blit(x, y, 0, 16, 16, cached.sprite(), cached.r(), cached.g(), cached.b(), cached.a()); } else { graphics.renderItem(cached.itemStack(), x, y); }
            return true;
        }
        public static boolean renderItemStack(GuiGraphics graphics, ItemStack stack, int x, int y) {
            if (stack == null || stack.isEmpty()) return false;
            if (!stack.hasTag()) {
                ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
                if (id != null) { return renderItem(graphics, id, x, y); }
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
                    if (block != null && block.asItem() != Items.AIR) { item = block.asItem(); }
                }
                if (item == null || item == Items.AIR) return null;
                ItemStack stack = new ItemStack(item);
                var mc = Minecraft.getInstance();
                var model = mc.getItemRenderer().getModel(stack, null, null, 0);
                var sprite = model == null || model.isGui3d() || model.isCustomRenderer() ? null : model.getParticleIcon(net.minecraftforge.client.model.data.ModelData.EMPTY);
                if (sprite == null || hasMultipleTintLayers(model.getQuads(null, null, net.minecraft.util.RandomSource.create(42), net.minecraftforge.client.model.data.ModelData.EMPTY, null))) {
                    return new CachedItem(stack, null, 1.0f, 1.0f, 1.0f, 1.0f);
                }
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
            var fluid = ForgeRegistries.FLUIDS.getValue(id);
            if (fluid != null && fluid != Fluids.EMPTY) { return fluid; }
            for (String ns : new String[]{"gtceu", "start_core", "gtceu_start"}) {
                var alt = ForgeRegistries.FLUIDS.getValue(ResourceLocation.tryParse(ns + ":" + id.getPath()));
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
        public static void renderNotes(GuiGraphics graphics, CoreModelGraph graph, double canvasMouseX, double canvasMouseY, Set<String> selectedNoteIds,
                                       double screenLeft, double screenRight, double screenTop, double screenBottom) {
            if (graph == null) return;
            Font font = Minecraft.getInstance().font;
            for (CoreModelBox.Note note : graph.getStickyNotes()) {
                if (note == null) continue;
                double nx = note.posX;
                double ny = note.posY;
                if (nx + note.width < screenLeft || nx > screenRight || ny + note.height < screenTop || ny > screenBottom) { continue; }
                renderSingleNote(graphics, font, note, canvasMouseX, canvasMouseY, selectedNoteIds != null && selectedNoteIds.contains(note.id));
            }
        }
        /** Header buttons: 0 = delete, 1 = colour. */
        private static int buttonX(CoreModelBox.Note note, int i) { return (int) note.posX + (int) note.width - BTN_SIZE - 3 - i * (BTN_SIZE + 2); }
        private static boolean overButton(CoreModelBox.Note note, int i, double mx, double my) {
            return ClientRenderBox.isMouseOver(mx, my, buttonX(note, i), (int) note.posY + 2, BTN_SIZE, BTN_SIZE);
        }
        private static void renderSingleNote(GuiGraphics graphics, Font font, CoreModelBox.Note note, double mouseX, double mouseY, boolean selected) {
            int x = (int) note.posX;
            int y = (int) note.posY;
            int w = (int) note.width;
            int h = (int) note.height;
            int color = note.color;
            if (selected) {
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
            ClientRenderBox.drawColorCycleButton(graphics, buttonX(note, 1), y + 2, BTN_SIZE, BTN_SIZE, overButton(note, 1, mouseX, mouseY), color);
            if (note.content != null && !note.content.isEmpty()) {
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
            graphics.drawString(font, title, x + (w - font.width(title)) / 2, y - 16, Theme.MUTED, false);
            int hovered = emptyStartRowAt(font, canvasLeft, width, height, mouseX, mouseY);
            for (int i = 0; i < EMPTY_START_KEYS.length; i++) {
                int rowY = y + i * EMPTY_ROW_H;
                graphics.fill(x, rowY, x + w, rowY + EMPTY_ROW_H - 2, i == hovered ? Theme.ROW_HOVER : Theme.PANEL);
                graphics.renderOutline(x, rowY, w, EMPTY_ROW_H - 2, i == hovered ? Theme.HOVER_LINE : Theme.LINE);
                graphics.drawString(font, Component.translatable(EMPTY_START_KEYS[i]), x + 10, rowY + 4, i == hovered ? Theme.TEXT : Theme.MUTED, false);
            }
        }
        static void renderQuickAddMarker(GuiGraphics graphics, Font font, double qx, double qy, double canvasMouseX, double canvasMouseY,
                                         ClientGuiCanvas.QuickAdd markerHandler, CoreModelGraph graph) {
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
            boolean isInput = markerHandler.quickAddWireIsInput;
            CoreSolver.PortFlowStats stats = (graph != null && srcNode != null) ? (isInput ? graph.getInputPortStats(srcNode, portIdx) : graph.getOutputPortStats(srcNode, portIdx)) : null;
            // A missing (input) or spare (output) amount adds a supply or drain button below.
            boolean twoButtons = stats != null && Math.max(0.0, stats.requiredOrProducedRate() - stats.connectedRate()) > 0.0001;
            int top = twoButtons ? 60 : 36;
            graphics.fill((int) (qx - 23), (int) (qy - top), (int) (qx + 1), (int) (qy - 11), Theme.PANEL);
            graphics.renderOutline((int) (qx - 23), (int) (qy - top), 24, top - 11, Theme.LINE);
            double lowerY = qy - 34;
            if (twoButtons) { hudButton(graphics, font, qx - 21, lowerY, canvasMouseX, canvasMouseY, isInput ? "↑" : "↓", isInput ? Theme.INPUT : Theme.OUTPUT); }
            hudButton(graphics, font, qx - 21, twoButtons ? qy - 58 : lowerY, canvasMouseX, canvasMouseY, isInput ? "∞" : "✕", isInput ? Theme.INPUT : Theme.VOIDED);
        }
        private static void hudButton(GuiGraphics graphics, Font font, double bx, double by, double mx, double my, String icon, int color) {
            ClientRenderBox.drawBtn(graphics, font, icon, (int) bx, (int) by, 20, 20, mx, my, color, color);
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
                int fillW = (int) (barW * Math.max(0.05f, Math.min(1.0f, task.percent / 100.0f)));
                if (task.indeterminate) {
                    fillW = 45;
                    fillX += (int) ((System.currentTimeMillis() % 1500) / 1500.0f * (barW - fillW));
                }
                graphics.fill(fillX, barY, fillX + fillW, barY + 3, Theme.POWER);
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
        private final float[] path = new float[Connections.PATH_SIZE];
        private final float[] box = new float[4];
        private final float[] mid = new float[2];
        private boolean spatialDirty = true;
        public void markDirty() {
            this.spatialDirty = true;
            Particles.clearCache();
        }
        public CoreModelGraph.ConnectionEdge findHoveredWire(double canvasMouseX, double canvasMouseY, double maxDist) {
            for (WireIndex.IndexedWire iw : wireSpatialIndex.queryCandidates(canvasMouseX, canvasMouseY, maxDist)) {
                if (Connections.isPointNearWire(iw.x1(), iw.y1(), iw.x2(), iw.y2(), iw.fromDirX(), iw.toDirX(), iw.lane(), canvasMouseX, canvasMouseY, maxDist)) { return iw.edge(); }
            }
            return null;
        }
        public record ResolvedWireEndpoints(
                float x1, float y1, float x2, float y2,
                float fromDirX, float toDirX
        ) {}
        private record PortAnchor(float x, float y, float dirX) {}
        private static PortAnchor resolvePortAnchor(CoreModelGraph graph, Function<CoreModelNode, ClientGuiCard> widgets, CoreModelNode node, int portIndex, boolean isInput) {
            if (node == null) { return new PortAnchor(0, 0, isInput ? -1.0f : 1.0f); }
            // Inputs point left and outputs right, mirrored when the card is flipped.
            float dir = isInput == node.isFlipped ? 1.0f : -1.0f;
            ClientGuiCard widget = widgets.apply(node);
            if (widget != null) {
                return isInput
                        ? new PortAnchor(widget.portX(true, portIndex), widget.portY(true, portIndex), dir) : new PortAnchor(widget.portX(false, portIndex), widget.portY(false, portIndex), dir);
            }
            if (node.isJunction()) { return new PortAnchor((float) (node.posX + (dir > 0 ? 32 : 0)), (float) (node.posY + 16.0), dir); }
            float x = isInput ? (float) node.posX : (float) (node.posX + node.getCardWidth());
            return new PortAnchor(x, (float) (node.posY + 20.0), dir);
        }
        public static ResolvedWireEndpoints resolveWireEndpointsForWidgets(CoreModelGraph graph, Function<CoreModelNode, ClientGuiCard> widgets, CoreModelGraph.ConnectionEdge edge) {
            CoreModelNode fromNode = graph.findNodeById(edge.fromNodeId());
            CoreModelNode toNode = graph.findNodeById(edge.toNodeId());
            if (fromNode == null || toNode == null) return null;
            PortAnchor from = resolvePortAnchor(graph, widgets, fromNode, edge.outputIndex(), false);
            PortAnchor to = resolvePortAnchor(graph, widgets, toNode, edge.inputIndex(), true);
            return new ResolvedWireEndpoints(from.x(), from.y(), to.x(), to.y(), from.dirX(), to.dirX());
        }
        private void updateSpatialIndex(ClientGuiScreen screen, CoreModelGraph graph, Map<CoreModelGraph.ConnectionEdge, Float> lanes) {
            if (!spatialDirty) return;
            wireSpatialIndex.clear();
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                ResolvedWireEndpoints pts = resolveWireEndpointsForWidgets(graph, screen::findWidgetForNode, edge);
                if (pts == null) continue;
                wireSpatialIndex.insert(edge, pts.x1(), pts.y1(), pts.x2(), pts.y2(), pts.fromDirX(), pts.toDirX(), lanes.getOrDefault(edge, Float.NaN));
            }
            spatialDirty = false;
        }
        /** One wire for this frame: its ends, what it carries, and from where. Wires from the same output share a source. */
        private record Resolved(CoreModelGraph.ConnectionEdge edge, ResolvedWireEndpoints pts, CoreModelNode from, CoreModelNode to, CoreModelRecipe.Stack carried, String source, double rate) {}
        /** A wire as drawn, for the gaps where wires cross and the dots where an output splits. */
        private record Drawn(float[] path, int n, float[] box, int color, float thickness, String source) {}
        /** Thicker with more flow, in five steps like GregTech's tiny to huge pipes, against the biggest flow of the same kind on the page. */
        private static float thicknessFor(double rate, double max) { return max <= 0 ? 1.5f : 1.0f + 0.5f * Math.round(4 * Math.sqrt(Math.min(1.0, Math.max(0.0, rate) / max))); }
        public void renderWires(GuiGraphics graphics, ClientGuiScreen screen, CoreModelGraph graph,
                                double canvasMouseX, double canvasMouseY,
                                double screenLeft, double screenRight, double screenTop, double screenBottom,
                                double zoom, Function<CoreModelNode, ClientGuiCard> widgets) {
            boolean exporting = ExportScope.isActive();
            List<Resolved> all = new ArrayList<>();
            Map<String, Integer> wiresPerOutput = new HashMap<>();
            double maxItem = 0, maxFluid = 0;
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                ResolvedWireEndpoints pts = resolveWireEndpointsForWidgets(graph, widgets, edge);
                if (pts == null) continue;
                CoreModelNode fromNode = graph.findNodeById(edge.fromNodeId());
                CoreModelRecipe.Stack carried = edge.outputIndex() >= 0 && edge.outputIndex() < fromNode.outputs.size() ? fromNode.outputs.get(edge.outputIndex()) : null;
                double rate = carried == null ? 0 : ClientWebJson.flowRate(graph, edge, fromNode);
                String source = edge.fromNodeId() + "#" + edge.outputIndex();
                wiresPerOutput.merge(source, 1, Integer::sum);
                all.add(new Resolved(edge, pts, fromNode, graph.findNodeById(edge.toNodeId()), carried, source, rate));
                // An endless supply would make every other wire thin.
                if (fromNode.isInfiniteSupply()) continue;
                if (carried != null && carried.isFluid()) { maxFluid = Math.max(maxFluid, rate); } else { maxItem = Math.max(maxItem, rate); }
            }
            float[] laneOf = Connections.lanes(all.stream().map(Resolved::pts).toList(), all.stream().map(Resolved::source).toList());
            Map<CoreModelGraph.ConnectionEdge, Float> lanes = new HashMap<>();
            for (int i = 0; i < all.size(); i++) lanes.put(all.get(i).edge(), laneOf[i]);
            if (!exporting) updateSpatialIndex(screen, graph, lanes);
            CoreModelGraph.ConnectionEdge hoveredEdge = exporting ? null : findHoveredWire(canvasMouseX, canvasMouseY, 6.0);
            boolean showRates = !exporting && zoom >= 0.6;
            List<WireLabel> labels = new ArrayList<>();
            Connections.beginBatch(graphics);
            visibleWiresBuffer.clear();
            List<WirePriorityBadge> priorityBadges = new ArrayList<>();
            List<Drawn> drawn = new ArrayList<>();
            for (int w = 0; w < all.size(); w++) {
                Resolved wire = all.get(w);
                CoreModelGraph.ConnectionEdge edge = wire.edge();
                ResolvedWireEndpoints pts = wire.pts();
                // Priority only means something where one output feeds several wires.
                boolean showPriority = edge.priority() > 0 && wiresPerOutput.get(wire.source()) > 1;
                float lane = laneOf[w];
                float x1 = pts.x1();
                float y1 = pts.y1();
                float x2 = pts.x2();
                float y2 = pts.y2();
                CoreModelNode fromNode = wire.from();
                CoreModelNode toNode = wire.to();
                int n = Connections.path(x1, y1, x2, y2, pts.fromDirX(), pts.toDirX(), lane, path);
                Connections.bounds(path, n, 16.0f, box);
                if (box[2] < screenLeft || box[0] > screenRight || box[3] < screenTop || box[1] > screenBottom) { continue; }
                Connections.pointAt(path, n, 0.5f, mid);
                if (showPriority) { priorityBadges.add(new WirePriorityBadge(mid[0], mid[1], edge.priority())); }
                float satRatio = calculateSaturationRatio(graph, toNode, edge.inputIndex());
                CoreModelRecipe.Stack carried = wire.carried();
                int base = carried != null && carried.isFluid() ? Theme.WIRE_FLUID : Theme.WIRE_ITEM;
                boolean hovered = edge.equals(hoveredEdge);
                int color;
                CompatPipes.Fit pipe = CompatPipes.fit(carried, wire.rate());
                // With Pipes on, the pipe size the flow needs; else the flow against the biggest of its kind on the page.
                float thickness = pipe != null ? 1.0f + 0.5f * pipe.step() : thicknessFor(wire.rate(), carried != null && carried.isFluid() ? maxFluid : maxItem);
                if (hovered) {
                    color = Theme.TEXT;
                    thickness = Math.max(2.0f, thickness + 0.5f);
                } else if (!exporting && ClientTutorial.INSTANCE.isWireGlowing(fromNode.id, toNode.id)) {
                    color = ClientTutorial.getGlowBorderColor(Theme.POWER);
                    thickness = 3.0f;
                } else {
                    // Under-supplied wires shade towards red.
                    color = ClientGui.Colors.getInterpolatedWireColor(Theme.PROBLEM, base, satRatio);
                }
                Connections.addPathToBatch(path, n, color, thickness);
                drawn.add(new Drawn(Arrays.copyOf(path, 2 * n), n, box.clone(), color, thickness, wire.source()));
                if ((showRates || hovered) && carried != null) {
                    float mx = mid[0], my = mid[1];
                    String rate = ClientGuiFormat.formatRate(wire.rate(), carried) + (pipe != null && pipe.count() > 1 ? " ×" + pipe.count() : "");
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
                } else if (fromNode.isJunction()) { fromEff = 1.0f; } else {
                    fromEff = (float) fromNode.getEfficiency();
                    int mult = Particles.getBatchMultiplier(fromNode);
                    if (mult > 1) badgeCode = mult;
                }
                visibleWiresBuffer.addElements(visibleWiresBuffer.size(), new float[] {x1, y1, x2, y2, pts.fromDirX(), pts.toDirX(), satRatio, fromEff, badgeCode, lane});
            }
            if (CoreStorage.getInstance().getWireStyle() != CoreModelTypes.WireStyle.CURVED) { Connections.addCrossingGaps(drawn); }
            Connections.addSplitDots(drawn);
            ClientGuiCard wireStart = exporting ? null : screen.canvasHandler.ctx.wires.wireStartNode;
            if (wireStart != null) { renderActiveWireDragging(screen, graph, wireStart, canvasMouseX, canvasMouseY); }
            Connections.endBatch();
            var animMode = CoreStorage.getInstance().getWireAnimationMode();
            if (!exporting && zoom >= 0.28 && animMode != CoreModelTypes.WireAnimation.DISABLED) { Connections.renderPulseDotsBatch(graphics, visibleWiresBuffer, animMode); }
            if (!labels.isEmpty()) {
                Font font = Minecraft.getInstance().font;
                for (WireLabel label : labels) {
                    int tw = font.width(label.text());
                    int lx = Math.round(label.x() - tw / 2.0f);
                    int ly = Math.round(label.y() - 4);
                    graphics.fill(lx - 3, ly - 2, lx + tw + 3, ly + 10, Theme.CANVAS);
                    graphics.drawString(font, label.text(), lx, ly, label.hovered() ? Theme.TEXT : Theme.MUTED, false);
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
                    graphics.fill(-halfW - 3, -6, halfW + 3, 6, Theme.CANVAS);
                    graphics.renderOutline(-halfW - 3, -6, tw + 6, 12, Theme.SELECTED);
                    graphics.drawString(font, text, -halfW, -4, Theme.SELECTED, false);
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
                    if (pNode != null) { addDragWire(screen, graph, pNode, p.portIndex(), p.isInput(), canvasMouseX, canvasMouseY, Theme.SELECTED, 2.5f); }
                }
                return;
            }
            int color = Screen.hasShiftDown() ? Theme.POWER : Theme.SELECTED;
            addDragWire(screen, graph, wireStart.node, portIdx, isInput, canvasMouseX, canvasMouseY, color, 3.0f);
        }
        private static void addDragWire(ClientGuiScreen screen, CoreModelGraph graph, CoreModelNode node, int portIdx, boolean isInput,
                                        double canvasMouseX, double canvasMouseY, int color, float thickness) {
            PortAnchor anchor = resolvePortAnchor(graph, screen::findWidgetForNode, node, portIdx, isInput);
            float mx = (float) canvasMouseX;
            float my = (float) canvasMouseY;
            if (isInput) { Connections.addWireToBatch(mx, my, anchor.x(), anchor.y(), 1.0f, anchor.dirX(), color, thickness); } else {
                Connections.addWireToBatch(anchor.x(), anchor.y(), mx, my, anchor.dirX(), -1.0f, color, thickness);
            }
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
            if (style != CoreModelTypes.WireStyle.CURVED) { return corners(x1, y1, x2, y2, dir1X, dir2X, lane, style == CoreModelTypes.WireStyle.CIRCUIT, out); }
            float cx1 = x1 + controlOffset((x2 - x1) * dir1X) * dir1X;
            float cx2 = x2 + controlOffset((x1 - x2) * dir2X) * dir2X;
            // Rough length: the average of the chord and the control polygon.
            float length = (float) (Math.hypot(x2 - x1, y2 - y1) + Math.abs(cx1 - x1) + Math.hypot(cx2 - cx1, y2 - y1) + Math.abs(x2 - cx2)) * 0.5f;
            int pieces = Math.max(16, Math.min(32, (int) (length / 16.0f)));
            for (int i = 0; i <= pieces; i++) {
                float t = (float) i / pieces, it = 1.0f - t;
                float a = it * it * it, b = 3 * it * it * t, c = 3 * it * t * t, d = t * t * t;
                out[2 * i] = a * x1 + b * cx1 + c * cx2 + d * x2;
                out[2 * i + 1] = (a + b) * y1 + (c + d) * y2;
            }
            return pieces + 1;
        }
        /** Straight pieces: across, then up or down at 90 degrees (Right Angles) or 45 (Circuit), then across into the slot. */
        private static int corners(float x1, float y1, float x2, float y2, float d1, float d2, float lane, boolean circuit, float[] o) {
            float a = x1 + STUB * d1, b = x2 + STUB * d2;
            int n = put(o, 0, x1, y1);
            if (forward(a, b, d1, d2)) {
                // The input lies ahead of the output: across, up or down at the lane, across.
                float m = Float.isNaN(lane) ? (x1 + x2) * 0.5f : lane;
                if (!circuit) {
                    n = put(o, n, m, y1);
                    n = put(o, n, m, y2);
                } else {
                    // 45 degree slants into and out of the lane, as long as there is room before the stubs; straight up or down between them.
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
        private static boolean forward(float a, float b, float d1, float d2) { return d1 == -d2 && (b - a) * d1 >= 0; }
        /** Space between two wires from different outputs that run up or down side by side. */
        private static final float LANE_GAP = 6.0f;
        /**
         * For each wire, the x where it runs up or down, so wires from different outputs never share a line: halfway if that is free,
         * else the nearest free spot a few pixels to either side, within the straight stubs. NaN where there is no such run (curves, backwards wires).
         */
        static float[] lanes(List<Wires.ResolvedWireEndpoints> ends, List<String> sources) {
            float[] lane = new float[ends.size()];
            Arrays.fill(lane, Float.NaN);
            if (CoreStorage.getInstance().getWireStyle() == CoreModelTypes.WireStyle.CURVED) return lane;
            Integer[] order = new Integer[ends.size()];
            for (int i = 0; i < order.length; i++) order[i] = i;
            Arrays.sort(order, Comparator.comparingDouble(i -> ends.get(i).x1() + ends.get(i).x2()));
            List<Integer> placed = new ArrayList<>();
            for (int i : order) {
                var e = ends.get(i);
                float a = e.x1() + STUB * e.fromDirX(), b = e.x2() + STUB * e.toDirX();
                if (!forward(a, b, e.fromDirX(), e.toDirX()) || Math.abs(e.y2() - e.y1()) < 0.5f) continue;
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
        /** Where two wires from different outputs cross, the more upright one bridges a gap in the other, as on a wiring diagram. */
        static void addCrossingGaps(List<Wires.Drawn> drawn) {
            float[] hit = new float[2];
            for (int i = 0; i < drawn.size(); i++) {
                for (int j = i + 1; j < drawn.size(); j++) {
                    Wires.Drawn p = drawn.get(i), q = drawn.get(j);
                    if (p.source().equals(q.source()) || p.box()[0] > q.box()[2] || q.box()[0] > p.box()[2] || p.box()[1] > q.box()[3] || q.box()[1] > p.box()[3]) continue;
                    for (int a = 1; a < p.n(); a++) {
                        for (int b = 1; b < q.n(); b++) {
                            float[] pp = p.path(), qp = q.path();
                            if (!crossing(pp[2 * a - 2], pp[2 * a - 1], pp[2 * a], pp[2 * a + 1], qp[2 * b - 2], qp[2 * b - 1], qp[2 * b], qp[2 * b + 1], hit)) continue;
                            boolean pOver = Math.abs(pp[2 * a + 1] - pp[2 * a - 1]) * pieceLength(qp, b) > Math.abs(qp[2 * b + 1] - qp[2 * b - 1]) * pieceLength(pp, a);
                            Wires.Drawn over = pOver ? p : q, under = pOver ? q : p;
                            float[] op = pOver ? pp : qp, up = pOver ? qp : pp;
                            int oi = pOver ? a : b, ui = pOver ? b : a;
                            float gap = over.thickness() * 0.5f + 2.5f;
                            segment(hit, up, ui, gap, Theme.CANVAS, under.thickness() + 1.5f);
                            segment(hit, op, oi, gap + 1.0f, over.color(), over.thickness());
                        }
                    }
                }
            }
        }
        /** A short piece of a wire's piece i, centred on c, reaching half each way. */
        private static void segment(float[] c, float[] p, int i, float half, int color, float thickness) {
            float len = pieceLength(p, i), ux = (p[2 * i] - p[2 * i - 2]) / len * half, uy = (p[2 * i + 1] - p[2 * i - 1]) / len * half;
            addPathToBatch(new float[] {c[0] - ux, c[1] - uy, c[0] + ux, c[1] + uy}, 2, color, thickness);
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
        static void addSplitDots(List<Wires.Drawn> drawn) {
            float[] at = new float[2];
            List<float[]> dots = new ArrayList<>();
            for (int i = 0; i < drawn.size(); i++) {
                for (int j = i + 1; j < drawn.size(); j++) {
                    Wires.Drawn p = drawn.get(i), q = drawn.get(j);
                    if (!p.source().equals(q.source())) continue;
                    partWays(p.path(), p.n(), q.path(), q.n(), at);
                    float[] pp = p.path();
                    if (Math.hypot(at[0] - pp[0], at[1] - pp[1]) < 1 || Math.hypot(at[0] - pp[2 * p.n() - 2], at[1] - pp[2 * p.n() - 1]) < 1) continue;
                    if (dots.stream().anyMatch(d -> Math.abs(d[0] - at[0]) < 1 && Math.abs(d[1] - at[1]) < 1)) continue;
                    dots.add(at.clone());
                    float r = Math.max(p.thickness(), q.thickness()) * 0.5f + 1.5f, a = ((p.color() >> 24) & 0xFF) / 255.0f;
                    quad(activeBatch, activePose, at[0] - r, at[1] - r, at[0] + r, at[1] + r, ((p.color() >> 16) & 0xFF) / 255.0f, ((p.color() >> 8) & 0xFF) / 255.0f, (p.color() & 0xFF) / 255.0f, a);
                }
            }
        }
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
        public static void addWireToBatch(float x1, float y1, float x2, float y2, float dir1X, float dir2X, int color, float thickness) {
            addPathToBatch(SCRATCH_PATH, path(x1, y1, x2, y2, dir1X, dir2X, Float.NaN, SCRATCH_PATH), color, thickness);
        }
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
        /** Pulse dots for up to 80 wires; wires holds 10 floats per wire as written by Wires.renderWires. */
        static void renderPulseDotsBatch(GuiGraphics graphics, it.unimi.dsi.fastutil.floats.FloatList wires, CoreModelTypes.WireAnimation mode) {
            if (wires.isEmpty() || mode == CoreModelTypes.WireAnimation.DISABLED) return;
            Matrix4f pose = graphics.pose().last().pose();
            BufferBuilder buffer = beginQuads(graphics);
            long now = System.currentTimeMillis();
            int count = Math.min(wires.size() / 10, 80);
            List<float[]> badgePositions = new ArrayList<>();
            List<String> badgeTexts = new ArrayList<>();
            for (int w = 0; w < count; w++) {
                int o = w * 10;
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
                } else if (fromEff < 0.999f && fromEff > 0.0f) { periodMs = Particles.computeDeratedTravelPeriodMs(fromEff); } else { periodMs = (float) Particles.BASE_TRAVEL_PERIOD_MS; }
                float wirePulseTime = (now % (long) periodMs) / periodMs;
                float pulseTime = computeEffectivePulseTime(wirePulseTime, ratio, mode);
                if (pulseTime < 0.0f) continue;
                pointAt(SCRATCH_PATH, path(x1, y1, x2, y2, wires.getFloat(o + 4), wires.getFloat(o + 5), wires.getFloat(o + 9), SCRATCH_PATH), pulseTime, SCRATCH_POINT);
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
            boolean byRate = mode == CoreModelTypes.WireAnimation.RATE_MODULATED;
            float t = byRate ? Math.max(0.0f, Math.min(1.0f, ratio)) : 1.0f;
            int full = byRate ? Theme.POWER : Theme.TEXT;
            for (int i = 0; i < 3; i++) {
                int shift = 16 - 8 * i;
                outRgb[i] = (((Theme.PROBLEM >> shift) & 0xFF) * (1.0f - t) + ((full >> shift) & 0xFF) * t) / 255.0f;
            }
        }
        public static boolean isPointNearWire(float x1, float y1, float x2, float y2, float dir1X, float dir2X, float lane, double px, double py, double maxDist) {
            int n = path(x1, y1, x2, y2, dir1X, dir2X, lane, SCRATCH_PATH);
            float[] p = SCRATCH_PATH;
            for (int i = 1; i < n; i++) { if (distanceToSegmentSquared(px, py, p[2 * i - 2], p[2 * i - 1], p[2 * i], p[2 * i + 1]) <= maxDist * maxDist) return true; }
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
