package com.gtceu.calcboard;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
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
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

public final class ClientRender {
    private ClientRender() {}

    /**
     * Handles canvas space transformation, viewport culling, and layered Z-offset rendering of graph elements.
     */
    public static class Canvas {
        public void renderCanvasScene(
                GuiGraphics graphics,
                ClientGuiScreen screen,
                ApiModelGraph graph,
                List<ClientGuiNode> nodeWidgets,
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

            boolean showDebug = com.gtceu.calcboard.ApiStorage.getInstance().isShowDebugInfo();
            com.gtceu.calcboard.ClientGui.Profiler profiler = com.gtceu.calcboard.ClientGui.Profiler.getInstance();

            if (showDebug) profiler.startSection("Frames");
            ClientRenderBox.renderFrames(graphics, graph, canvasMouseX, canvasMouseY, null, screen.getSelectedFrameIds(), screenLeft, screenRight, screenTop, screenBottom);
            Notes.renderNotes(graphics, graph, canvasMouseX, canvasMouseY, screen.getSelectedNoteIds(), screenLeft, screenRight, screenTop, screenBottom);

            if (showDebug) profiler.startSection("Wires");
            if (wireRenderer != null) {
                wireRenderer.renderWires(graphics, screen, graph, canvasMouseX, canvasMouseY, screenLeft, screenRight, screenTop, screenBottom, zoom);
            }

            if (showDebug) profiler.startSection("Nodes");
            float topZ = renderNodeWidgets(graphics, screen, nodeWidgets, canvasMouseX, canvasMouseY, screenLeft, screenRight, screenTop, screenBottom, partialTicks);
            graphics.flush();
            RenderSystem.disableDepthTest();

            renderQuickActionAndMarquee(graphics, canvasHandler, graph, canvasMouseX, canvasMouseY, topZ + 20.0f);

            graphics.pose().popPose();
            graphics.flush();
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            RenderSystem.disableDepthTest();
        }

        private float renderNodeWidgets(
                GuiGraphics graphics,
                ClientGuiScreen screen,
                List<ClientGuiNode> nodeWidgets,
                double canvasMouseX,
                double canvasMouseY,
                double screenLeft,
                double screenRight,
                double screenTop,
                double screenBottom,
                float partialTicks
        ) {
            if (nodeWidgets == null || nodeWidgets.isEmpty()) return 1.0f;

            List<ClientGuiNode> deferredSelected = null;
            for (int i = 0; i < nodeWidgets.size(); i++) {
                ClientGuiNode widget = nodeWidgets.get(i);
                if (screen.getGraph() != null && (screen.getGraph().isNodeInFoldedFrame(widget.getNode().getId()) || screen.getGraph().isNodeInEmbeddedPanel(widget.getNode().getId()))) {
                    continue;
                }
                if (screen.isNodeSelected(widget.getNode().getId())) {
                    if (deferredSelected == null) deferredSelected = new ArrayList<>(4);
                    deferredSelected.add(widget);
                    continue;
                }
                if (isWithinViewport(widget, screenLeft, screenRight, screenTop, screenBottom)) {
                    renderSingleNode(graphics, widget, (float) (i * 0.5f + 1.0f), canvasMouseX, canvasMouseY, partialTicks);
                }
            }

            float topZ = (float) (nodeWidgets.size() * 0.5f + 1.0f);
            if (deferredSelected != null) {
                float selectedBaseZ = topZ + 50.0f;
                for (int i = 0; i < deferredSelected.size(); i++) {
                    ClientGuiNode widget = deferredSelected.get(i);
                    if (isWithinViewport(widget, screenLeft, screenRight, screenTop, screenBottom)) {
                        renderSingleNode(graphics, widget, selectedBaseZ + (float) (i * 0.5f), canvasMouseX, canvasMouseY, partialTicks);
                    }
                }
                topZ = selectedBaseZ + (float) (deferredSelected.size() * 0.5f);
            }
            return topZ;
        }

        private boolean isWithinViewport(ClientGuiNode widget, double left, double right, double top, double bottom) {
            double nx = widget.getNode().getPosX();
            double ny = widget.getNode().getPosY();
            int nw = widget.getWidth();
            int nh = widget.getHeight();
            return nx + nw >= left && nx <= right && ny + nh >= top && ny <= bottom;
        }

        private void renderSingleNode(GuiGraphics graphics, ClientGuiNode widget, float zOffset, double mouseX, double mouseY, float partialTicks) {
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            graphics.pose().pushPose();
            graphics.pose().translate(0.0f, 0.0f, zOffset);
            widget.render(graphics, (int) mouseX, (int) mouseY, partialTicks);
            graphics.pose().popPose();
        }

        private void renderQuickActionAndMarquee(GuiGraphics graphics, ClientGuiInput canvasHandler, ApiModelGraph graph, double mouseX, double mouseY, float marqueeZ) {
            if (canvasHandler == null) return;
            canvasHandler.checkMarkerCursorDistance(mouseX, mouseY);
            if (canvasHandler.hasQuickAddMarker()) {
                Font font = Minecraft.getInstance().font;
                Hud.renderQuickAddMarker(
                        graphics,
                        font,
                        canvasHandler.getQuickAddMarkerCanvasX(),
                        canvasHandler.getQuickAddMarkerCanvasY(),
                        mouseX,
                        mouseY,
                        canvasHandler.getQuickAddMarkerHandler(),
                        graph
                );
            }
            graphics.pose().pushPose();
            graphics.pose().translate(0.0f, 0.0f, marqueeZ);
            canvasHandler.renderMarquee(graphics);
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

    /**
     * Calculates deterministic animation batching multipliers, visual cycle durations,
     * incoming deficit warning pulse frequencies, and outgoing derated flow speeds (RFC-020).
     */
    public static final class Particles {

        public static final double ANIMATION_THRESHOLD_SEC = 1.0;
        public static final double BASE_TRAVEL_PERIOD_MS = 1600.0;

        private static final Map<String, Integer> BATCH_MULTIPLIER_CACHE = new ConcurrentHashMap<>();

        private Particles() {}

        public static void clearCache() {
            BATCH_MULTIPLIER_CACHE.clear();
        }

        public static int computeBatchMultiplier(double cycleDurationSec) {
            if (cycleDurationSec <= 0.0001 || cycleDurationSec >= ANIMATION_THRESHOLD_SEC) {
                return 1;
            }
            return (int) Math.ceil(ANIMATION_THRESHOLD_SEC / cycleDurationSec);
        }

        public static int getBatchMultiplier(ApiModelNode node) {
            if (node == null || node.isReroute()) return 1;
            return BATCH_MULTIPLIER_CACHE.computeIfAbsent(node.getId(), id -> {
                double cycleSec = node.getEffectiveDurationSeconds();
                return computeBatchMultiplier(cycleSec);
            });
        }

        public static void invalidateNode(String nodeId) {
            if (nodeId != null) {
                BATCH_MULTIPLIER_CACHE.remove(nodeId);
            }
        }

        public static double computeBatchAnimationDuration(double cycleDurationSec) {
            int m = computeBatchMultiplier(cycleDurationSec);
            return m * Math.max(0.0001, cycleDurationSec);
        }

        public static double computeBufferChargeDuration(double bufferSize, double inflowRate) {
            if (bufferSize <= 0.0001 || inflowRate <= 0.0001) return 0.0;
            return bufferSize / inflowRate;
        }

        public static float computeBufferAnimationPeriodMs(double chargeDurationSec) {
            if (chargeDurationSec <= 0.0001) return (float) BASE_TRAVEL_PERIOD_MS;
            return (float) Math.max(1000.0, chargeDurationSec * 1000.0);
        }

        public static float computePulseFrequency(float saturationRatio) {
            float phi = Math.max(0.0f, Math.min(1.0f, saturationRatio));
            return 1.0f + 3.0f * (1.0f - phi);
        }

        public static float computePulseAlpha(float saturationRatio, float timeSec) {
            if (saturationRatio >= 0.9999f) return 1.0f;
            float freq = computePulseFrequency(saturationRatio);
            return 0.4f + 0.6f * (float) Math.abs(Math.sin(2.0 * Math.PI * freq * timeSec));
        }

        public static float computeDeratedSpeed(float baseSpeed, float machineEfficiency) {
            float eff = Math.max(0.0f, Math.min(1.0f, machineEfficiency));
            return baseSpeed * eff;
        }

        public static float computeDeratedTravelPeriodMs(float machineEfficiency) {
            float eff = Math.max(0.05f, Math.min(1.0f, machineEfficiency));
            return (float) (BASE_TRAVEL_PERIOD_MS / eff);
        }

        public static String getBadgeLabel(int multiplier, boolean isBuffer) {
            if (isBuffer) return "Bx";
            return multiplier > 1 ? multiplier + "x" : null;
        }
    }

    /**
     * 2D Uniform Grid Spatial Index for canvas bezier wires.
     * Accelerates mouse hover and click hit-testing from O(E) to O(1 ~ candidates).
     */
    public static final class WireIndex {

        public static final int CELL_SIZE = 128;

        public record IndexedWire(
                ApiModelGraph.ConnectionEdge edge,
                float x1,
                float y1,
                float x2,
                float y2,
                float fromDirX,
                float toDirX
        ) {}

        private final Map<Long, List<IndexedWire>> grid = new HashMap<>();
        private final float[] scratchCp = new float[4];

        public void clear() {
            grid.clear();
        }

        public void insert(ApiModelGraph.ConnectionEdge edge, float x1, float y1, float x2, float y2, float fromDirX, float toDirX) {
            if (edge == null) return;

            Connections.computeControlPoints(x1, y1, x2, y2, fromDirX, toDirX, scratchCp);
            float c1x = scratchCp[0];
            float c1y = scratchCp[1];
            float c2x = scratchCp[2];
            float c2y = scratchCp[3];

            float minX = Math.min(Math.min(x1, x2), Math.min(c1x, c2x)) - 8.0f;
            float maxX = Math.max(Math.max(x1, x2), Math.max(c1x, c2x)) + 8.0f;
            float minY = Math.min(Math.min(y1, y2), Math.min(c1y, c2y)) - 8.0f;
            float maxY = Math.max(Math.max(y1, y2), Math.max(c1y, c2y)) + 8.0f;

            int startCellX = (int) Math.floor(minX / CELL_SIZE);
            int endCellX = (int) Math.floor(maxX / CELL_SIZE);
            int startCellY = (int) Math.floor(minY / CELL_SIZE);
            int endCellY = (int) Math.floor(maxY / CELL_SIZE);

            IndexedWire indexed = new IndexedWire(edge, x1, y1, x2, y2, fromDirX, toDirX);

            for (int cx = startCellX; cx <= endCellX; cx++) {
                for (int cy = startCellY; cy <= endCellY; cy++) {
                    long key = (((long) cx) << 32) | (cy & 0xFFFFFFFFL);
                    grid.computeIfAbsent(key, k -> new ArrayList<>()).add(indexed);
                }
            }
        }

        public List<IndexedWire> queryCandidates(double mouseX, double mouseY, double radius) {
            int minCellX = (int) Math.floor((mouseX - radius) / CELL_SIZE);
            int maxCellX = (int) Math.floor((mouseX + radius) / CELL_SIZE);
            int minCellY = (int) Math.floor((mouseY - radius) / CELL_SIZE);
            int maxCellY = (int) Math.floor((mouseY + radius) / CELL_SIZE);

            Set<IndexedWire> uniqueCandidates = new LinkedHashSet<>();

            for (int cx = minCellX; cx <= maxCellX; cx++) {
                for (int cy = minCellY; cy <= maxCellY; cy++) {
                    long key = (((long) cx) << 32) | (cy & 0xFFFFFFFFL);
                    List<IndexedWire> list = grid.get(key);
                    if (list != null) {
                        uniqueCandidates.addAll(list);
                    }
                }
            }

            return new ArrayList<>(uniqueCandidates);
        }
    }

    /**
     * Client-side visual renderer for ApiModelRecipe.Stack components.
     * Isolates Minecraft GuiGraphics and EMI rendering from domain models.
     */
    public static final class Ingredients {

        public record CachedFluid(net.minecraft.client.renderer.texture.TextureAtlasSprite sprite, float r, float g, float b, float a) {}
        public record CachedItem(ItemStack itemStack, net.minecraft.client.renderer.texture.TextureAtlasSprite sprite, float r, float g, float b, float a, boolean isFastSprite) {}

        private static final java.util.Map<net.minecraft.world.item.Item, ItemStack> ITEM_STACK_CACHE = new java.util.concurrent.ConcurrentHashMap<>();
        private static final java.util.Map<net.minecraft.world.level.material.Fluid, net.minecraftforge.fluids.FluidStack> FLUID_STACK_CACHE = new java.util.concurrent.ConcurrentHashMap<>();
        private static final java.util.Map<ResourceLocation, CachedFluid> FLUID_RENDER_CACHE = new java.util.concurrent.ConcurrentHashMap<>();
        private static final java.util.Map<ResourceLocation, CachedItem> ITEM_RENDER_CACHE = new java.util.concurrent.ConcurrentHashMap<>();
        private static final java.util.Map<Integer, ItemStack> PROGRAMMED_CIRCUIT_STACK_CACHE = new java.util.concurrent.ConcurrentHashMap<>();
        private static final java.lang.reflect.Method INT_CIRCUIT_STACK_METHOD;

        static {
            java.lang.reflect.Method m = null;
            try {
                Class<?> behaviourCls = Class.forName("com.gregtechceu.gtceu.common.item.IntCircuitBehaviour");
                m = behaviourCls.getMethod("stack", int.class);
                m.setAccessible(true);
            } catch (Throwable ignored) {}
            INT_CIRCUIT_STACK_METHOD = m;
        }

        private Ingredients() {}

        public static void clearCache() {
            FLUID_RENDER_CACHE.clear();
            ITEM_STACK_CACHE.clear();
            FLUID_STACK_CACHE.clear();
            ITEM_RENDER_CACHE.clear();
            PROGRAMMED_CIRCUIT_STACK_CACHE.clear();
        }

        public static ItemStack getProgrammedCircuitStack(int circuit) {
            if (circuit < 0) return ItemStack.EMPTY;
            return PROGRAMMED_CIRCUIT_STACK_CACHE.computeIfAbsent(circuit, c -> {
                if (INT_CIRCUIT_STACK_METHOD != null) {
                    try {
                        Object res = INT_CIRCUIT_STACK_METHOD.invoke(null, (int) c);
                        if (res instanceof ItemStack is && !is.isEmpty()) {
                            return is;
                        }
                    } catch (Throwable ignored) {}
                }
                ResourceLocation id = ResourceLocation.tryParse("gtceu:programmed_circuit");
                var item = ForgeRegistries.ITEMS.getValue(id);
                if (item == null || item == Items.AIR) {
                    item = Items.REPEATER;
                }
                ItemStack stack = new ItemStack(item);
                net.minecraft.nbt.CompoundTag tag = stack.getOrCreateTag();
                tag.putInt("Configuration", c);
                return stack;
            });
        }

        /**
         * Renders the item or fluid icon onto the GuiGraphics canvas.
         */
        public static void render(GuiGraphics graphics, ApiModelRecipe.Stack stack, int x, int y) {
            if (stack == null) return;
            try {
                if (stack.isFluid()) {
                    if (renderFluid(graphics, stack.getId(), x, y)) {
                        return;
                    }
                } else {
                    if (renderItem(graphics, stack.getId(), x, y)) {
                        return;
                    }
                }
                if (ApiUtil.ModCompat.isEmiLoaded()) {
                    try {
                        if (EmiRenderHelper.renderEmi(graphics, stack, x, y)) {
                            return;
                        }
                    } catch (Throwable ignored) {}
                }
                renderFallback(graphics, stack, x, y);
            } catch (Throwable ignored) {}
        }

        public static boolean renderItem(GuiGraphics graphics, ResourceLocation id, int x, int y) {
            if (id == null) return false;
            CachedItem cached = ITEM_RENDER_CACHE.computeIfAbsent(id, Ingredients::computeItem);
            if (cached == null) return false;
            if (cached.isFastSprite() && cached.sprite() != null) {
                graphics.blit(x, y, 0, 16, 16, cached.sprite(), cached.r(), cached.g(), cached.b(), cached.a());
                return true;
            }
            graphics.renderItem(cached.itemStack(), x, y);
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

        private static CachedItem computeItem(ResourceLocation id) {
            try {
                var item = ForgeRegistries.ITEMS.getValue(id);
                if ((item == null || item == Items.AIR) && ForgeRegistries.BLOCKS != null) {
                    var block = ForgeRegistries.BLOCKS.getValue(id);
                    if (block != null && block.asItem() != Items.AIR) {
                        item = block.asItem();
                    }
                }
                if (item == null || item == Items.AIR) return null;
                ItemStack stack = new ItemStack(item);
                var mc = net.minecraft.client.Minecraft.getInstance();
                if (mc == null || mc.getItemRenderer() == null) {
                    return new CachedItem(stack, null, 1.0f, 1.0f, 1.0f, 1.0f, false);
                }
                var itemRenderer = mc.getItemRenderer();
                var model = itemRenderer.getModel(stack, null, null, 0);
                if (model == null || model.isGui3d() || model.isCustomRenderer()) {
                    return new CachedItem(stack, null, 1.0f, 1.0f, 1.0f, 1.0f, false);
                }
                var sprite = model.getParticleIcon(net.minecraftforge.client.model.data.ModelData.EMPTY);
                if (sprite == null) {
                    return new CachedItem(stack, null, 1.0f, 1.0f, 1.0f, 1.0f, false);
                }
                var quads = model.getQuads(null, null, net.minecraft.util.RandomSource.create(42), net.minecraftforge.client.model.data.ModelData.EMPTY, null);
                if (hasMultipleTintLayers(quads)) {
                    return new CachedItem(stack, null, 1.0f, 1.0f, 1.0f, 1.0f, false);
                }
                int tint = -1;
                if (mc.getItemColors() != null) {
                    tint = mc.getItemColors().getColor(stack, 0);
                }
                float r = 1.0f, g = 1.0f, b = 1.0f, a = 1.0f;
                if (tint != -1) {
                    a = Math.max(0.01f, ((tint >> 24) & 0xFF) / 255.0f);
                    r = ((tint >> 16) & 0xFF) / 255.0f;
                    g = ((tint >> 8) & 0xFF) / 255.0f;
                    b = (tint & 0xFF) / 255.0f;
                }
                return new CachedItem(stack, sprite, r, g, b, a, true);
            } catch (Throwable ignored) {
                return null;
            }
        }

        private static boolean hasMultipleTintLayers(java.util.List<net.minecraft.client.renderer.block.model.BakedQuad> quads) {
            if (quads == null || quads.isEmpty()) return false;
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
            if (cached != null && cached.sprite() != null) {
                graphics.blit(x, y, 0, 16, 16, cached.sprite(), cached.r(), cached.g(), cached.b(), cached.a());
                return true;
            }
            return false;
        }

        private static net.minecraft.world.level.material.Fluid resolveFluid(ResourceLocation id) {
            var fluid = ForgeRegistries.FLUIDS.getValue(id);
            if (fluid != null && fluid != net.minecraft.world.level.material.Fluids.EMPTY) {
                return fluid;
            }
            String path = id.getPath();
            for (String ns : new String[]{"gtceu", "start_core", "gtceu_start"}) {
                var alt = ForgeRegistries.FLUIDS.getValue(ResourceLocation.tryParse(ns + ":" + path));
                if (alt != null && alt != net.minecraft.world.level.material.Fluids.EMPTY) {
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
                net.minecraftforge.fluids.FluidStack fs = FLUID_STACK_CACHE.computeIfAbsent(fluid, f -> new net.minecraftforge.fluids.FluidStack(f, 1000));
                ResourceLocation stillTexture = ext.getStillTexture(fs);
                if (stillTexture == null) {
                    stillTexture = ext.getStillTexture();
                }
                if (stillTexture == null) return null;

                var mc = net.minecraft.client.Minecraft.getInstance();
                if (mc == null || mc.getModelManager() == null) return null;

                var atlas = mc.getTextureAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS);
                var sprite = atlas.apply(stillTexture);
                if (sprite == null) return null;

                int tint = ext.getTintColor(fs);
                if (tint == 0xFFFFFFFF || tint == 0) {
                    int baseTint = ext.getTintColor();
                    tint = (baseTint != 0) ? baseTint : tint;
                }
                float a = Math.max(0.01f, ((tint >> 24) & 0xFF) / 255.0f);
                float r = ((tint >> 16) & 0xFF) / 255.0f;
                float g = ((tint >> 8) & 0xFF) / 255.0f;
                float b = (tint & 0xFF) / 255.0f;
                return new CachedFluid(sprite, r, g, b, a);
            } catch (Throwable ignored) {
                return null;
            }
        }

        private static void renderFallback(GuiGraphics graphics, ApiModelRecipe.Stack stack, int x, int y) {
            if (stack != null && stack.isFluid()) {
                graphics.fill(x, y, x + 16, y + 16, 0xFF3366CC);
            } else {
                graphics.fill(x, y, x + 16, y + 16, 0xFF888888);
            }
        }

        private static class EmiRenderHelper {
            private static boolean renderEmi(GuiGraphics graphics, ApiModelRecipe.Stack stack, int x, int y) {
                dev.emi.emi.api.stack.EmiStack emiStack = com.gtceu.calcboard.IntegrationEmi.Stacks.toEmiStack(stack);
                if (!emiStack.isEmpty()) {
                    emiStack.render(graphics, x, y, 0, dev.emi.emi.api.stack.EmiIngredient.RENDER_ICON);
                    return true;
                }
                return false;
            }
        }
    }

    /**
     * Renders independent, standalone sticky notes and comment cards on the canvas.
     */
    public static class Notes {

        public enum NoteAction {
            NONE, COLOR, DELETE, RESIZE
        }

        public static final int BTN_SIZE = 14;
        public static final int BTN_SPACING = 2;

        public static void renderNotes(GuiGraphics graphics, ApiModelGraph graph, double canvasMouseX, double canvasMouseY, java.util.Set<String> selectedNoteIds) {
            renderNotes(graphics, graph, canvasMouseX, canvasMouseY, selectedNoteIds, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY);
        }

        public static void renderNotes(GuiGraphics graphics, ApiModelGraph graph, double canvasMouseX, double canvasMouseY, java.util.Set<String> selectedNoteIds,
                                       double screenLeft, double screenRight, double screenTop, double screenBottom) {
            if (graph == null || graph.getStickyNotes().isEmpty()) return;

            Font font = Minecraft.getInstance().font;
            for (ApiModelBox.Note note : graph.getStickyNotes()) {
                if (note == null) continue;
                double nx = note.getPosX();
                double ny = note.getPosY();
                double nw = note.getWidth();
                double nh = note.getHeight();
                if (nx + nw < screenLeft || nx > screenRight || ny + nh < screenTop || ny > screenBottom) {
                    continue;
                }
                boolean isSelected = selectedNoteIds != null && selectedNoteIds.contains(note.getId());
                renderSingleNote(graphics, font, note, canvasMouseX, canvasMouseY, isSelected);
            }
        }

        private static void renderSingleNote(GuiGraphics graphics, Font font, ApiModelBox.Note note, double mouseX, double mouseY, boolean selected) {
            int x = (int) note.getPosX();
            int y = (int) note.getPosY();
            int w = (int) note.getWidth();
            int h = (int) note.getHeight();
            int color = note.getColor();

            // Selection highlight glow
            if (selected) {
                graphics.renderOutline(x - 2, y - 2, w + 4, h + 4, 0xFF00E5FF);
                graphics.renderOutline(x - 1, y - 1, w + 2, h + 2, 0x8800E5FF);
            }

            // 1. Semi-transparent dark paper background
            int bodyBg = 0xEE1E2430;
            int borderCol = (color & 0x00FFFFFF) | 0xEE000000;
            graphics.fill(x, y, x + w, y + h, bodyBg);
            graphics.renderOutline(x, y, w, h, borderCol);

            // 2. Header bar
            int headerH = (int) ApiModelBox.Note.HEADER_HEIGHT;
            int headerBg = (color & 0x00FFFFFF) | 0x99000000;
            graphics.fill(x, y, x + w, y + headerH, headerBg);
            graphics.fill(x, y + headerH - 1, x + w, y + headerH, borderCol);

            // 3. Header Title
            graphics.drawString(font, "★ " + note.getTitle(), x + 4, y + 5, 0xFFFFFFFF, true);

            // 4. Action buttons on header
            int btnY = y + 2;
            int curBtnX = x + w - BTN_SIZE - 3;

            // [✕ Delete]
            boolean delHover = isMouseOver(mouseX, mouseY, curBtnX, btnY, BTN_SIZE, BTN_SIZE);
            drawIconButton(graphics, font, "✕", curBtnX, btnY, BTN_SIZE, BTN_SIZE, delHover, 0xFFFF5555, 0x55FF0000);
            curBtnX -= (BTN_SIZE + BTN_SPACING);

            // [✦ Color]
            boolean colorHover = isMouseOver(mouseX, mouseY, curBtnX, btnY, BTN_SIZE, BTN_SIZE);
            ClientRenderBox.drawColorCycleButton(graphics, curBtnX, btnY, BTN_SIZE, BTN_SIZE, colorHover, color);

            // 5. Multi-line note content
            if (note.getContent() != null && !note.getContent().isEmpty()) {
                List<FormattedCharSequence> lines = font.split(FormattedText.of(note.getContent()), w - 12);
                int textY = y + headerH + 5;
                for (FormattedCharSequence line : lines) {
                    if (textY + 9 > y + h - 4) break; // Clip if overflowing height
                    graphics.drawString(font, line, x + 6, textY, 0xFFE2E8F0, false);
                    textY += 10;
                }
            }

            // 6. Resize Grip
            if (!ExportScope.isActive()) drawResizeGrip(graphics, x + w - 10, y + h - 10, borderCol);
        }

        public static void renderNoteTooltips(GuiGraphics graphics, Font font, ApiModelGraph graph, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
            if (graph == null || graph.getStickyNotes().isEmpty()) return;

            for (ApiModelBox.Note note : graph.getStickyNotes()) {
                int x = (int) note.getPosX();
                int y = (int) note.getPosY();
                int w = (int) note.getWidth();

                int headerH = (int) ApiModelBox.Note.HEADER_HEIGHT;
                if (canvasMouseY >= y && canvasMouseY <= y + headerH && canvasMouseX >= x && canvasMouseX <= x + w) {
                    int btnY = y + 2;
                    int curBtnX = x + w - BTN_SIZE - 3;

                    // [✕ Delete]
                    if (isMouseOver(canvasMouseX, canvasMouseY, curBtnX, btnY, BTN_SIZE, BTN_SIZE)) {
                        ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.literal("§c✕ ").append(Component.translatable("gui.gtcalcboard.note.tooltip_delete")), mouseX, mouseY);
                        return;
                    }
                    curBtnX -= (BTN_SIZE + BTN_SPACING);

                    // [✦ Color]
                    if (isMouseOver(canvasMouseX, canvasMouseY, curBtnX, btnY, BTN_SIZE, BTN_SIZE)) {
                        ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.literal("§e✦ ").append(Component.translatable("gui.gtcalcboard.frame.tooltip_color")), mouseX, mouseY);
                        return;
                    }
                }
            }
        }

        static void drawIconButton(GuiGraphics graphics, Font font, String icon, int bx, int by, int bw, int bh, boolean hover, int textCol, int hoverBg) {
            int bg = hover ? (hoverBg != 0 ? hoverBg : 0x66FFFFFF) : 0x33000000;
            int border = hover ? 0xFFFFFFFF : 0x55FFFFFF;
            graphics.fill(bx, by, bx + bw, by + bh, bg);
            graphics.renderOutline(bx, by, bw, bh, border);
            int textW = font.width(icon);
            graphics.drawString(font, icon, bx + (bw - textW) / 2, by + (bh - 8) / 2, textCol, false);
        }

        private static void drawResizeGrip(GuiGraphics graphics, int gx, int gy, int col) {
            graphics.fill(gx + 6, gy + 6, gx + 8, gy + 8, col);
            graphics.fill(gx + 3, gy + 6, gx + 5, gy + 8, col);
            graphics.fill(gx + 6, gy + 3, gx + 8, gy + 5, col);
        }

        private static boolean isMouseOver(double mx, double my, int x, int y, int w, int h) {
            return mx >= x && mx <= x + w && my >= y && my <= y + h;
        }

        public static NoteAction getClickedAction(ApiModelBox.Note note, double mouseX, double mouseY) {
            if (note == null) return NoteAction.NONE;

            int x = (int) note.getPosX();
            int y = (int) note.getPosY();
            int w = (int) note.getWidth();
            int h = (int) note.getHeight();

            // 1. Resize Grip
            if (mouseX >= x + w - 12 && mouseX <= x + w && mouseY >= y + h - 12 && mouseY <= y + h) {
                return NoteAction.RESIZE;
            }

            // 2. Header Bar Actions
            int headerH = (int) ApiModelBox.Note.HEADER_HEIGHT;
            if (mouseY >= y && mouseY <= y + headerH && mouseX >= x && mouseX <= x + w) {
                int btnY = y + 2;
                int curBtnX = x + w - BTN_SIZE - 3;

                // [✕ Delete]
                if (isMouseOver(mouseX, mouseY, curBtnX, btnY, BTN_SIZE, BTN_SIZE)) {
                    return NoteAction.DELETE;
                }
                curBtnX -= (BTN_SIZE + BTN_SPACING);

                // [✦ Color]
                if (isMouseOver(mouseX, mouseY, curBtnX, btnY, BTN_SIZE, BTN_SIZE)) {
                    return NoteAction.COLOR;
                }

                return NoteAction.NONE;
            }

            return NoteAction.NONE;
        }
    }

    /**
     * Handles canvas background grid dots, loading card status, modal dialog rendering, and quick-add marker HUD.
     */
    public static class Hud {

        public static void renderGridBackground(GuiGraphics graphics, int width, int height, double panX, double panY, double zoom) {
            int baseGridSize = com.gtceu.calcboard.ApiStorage.getInstance().getGridSnapSize();
            if (baseGridSize <= 0) baseGridSize = 16;

            int visualStep = baseGridSize;
            while (visualStep * zoom < 36.0) {
                visualStep *= 2;
            }

            double minCanvasX = -panX / zoom;
            double minCanvasY = -panY / zoom;
            double maxCanvasX = (width - panX) / zoom;
            double maxCanvasY = (height - panY) / zoom;

            long startX = (long) Math.floor(minCanvasX / visualStep) * visualStep;
            long endX = (long) Math.ceil(maxCanvasX / visualStep) * visualStep;
            long startY = (long) Math.floor(minCanvasY / visualStep) * visualStep;
            long endY = (long) Math.ceil(maxCanvasY / visualStep) * visualStep;

            Matrix4f pose = graphics.pose().last().pose();
            graphics.flush();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.disableDepthTest();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);

            Tesselator tesselator = Tesselator.getInstance();
            BufferBuilder buffer = tesselator.getBuilder();
            buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

            float a = 0x2E / 255.0f;
            float r = 0.85f, g = 0.90f, b = 1.0f;

            for (long cx = startX; cx <= endX; cx += visualStep) {
                float sx = (float) (cx * zoom + panX);
                if (sx < -2 || sx > width + 2) continue;

                boolean isMajorX = (cx % (baseGridSize * 4) == 0);

                for (long cy = startY; cy <= endY; cy += visualStep) {
                    float sy = (float) (cy * zoom + panY);
                    if (sy < -2 || sy > height + 2) continue;

                    boolean majorDot = isMajorX && (cy % (baseGridSize * 4) == 0);
                    float dotAlpha = majorDot ? (0x55 / 255.0f) : a;
                    float dotSize = majorDot ? 1.5f : 1.0f;

                    buffer.vertex(pose, sx, sy, 0.0f).color(r, g, b, dotAlpha).endVertex();
                    buffer.vertex(pose, sx + dotSize, sy, 0.0f).color(r, g, b, dotAlpha).endVertex();
                    buffer.vertex(pose, sx + dotSize, sy + dotSize, 0.0f).color(r, g, b, dotAlpha).endVertex();
                    buffer.vertex(pose, sx, sy + dotSize, 0.0f).color(r, g, b, dotAlpha).endVertex();
                }
            }

            tesselator.end();
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
        }

        public static void renderEmptyCanvasWatermark(GuiGraphics graphics, Font font, int width, int height, int nodeCount) {
            if (nodeCount > 0) return;
            String title = "GREGTECH CALCULATOR BOARD";
            String hint = Component.translatable("gui.gtcalcboard.canvas.empty_watermark_hint").getString();

            int cx = width / 2;
            int cy = height / 2 - 10;

            int titleW = font.width(title);
            int hintW = font.width(hint);

            graphics.drawString(font, title, cx - titleW / 2, cy - 8, 0x4494A3B8, false);
            graphics.drawString(font, hint, cx - hintW / 2, cy + 6, 0x4464748B, false);
        }

        public static void renderQuickAddMarker(GuiGraphics graphics, Font font, double qx, double qy, double canvasMouseX, double canvasMouseY) {
            renderQuickAddMarker(graphics, font, qx, qy, canvasMouseX, canvasMouseY, null, null);
        }

        public static void renderQuickAddMarker(
                GuiGraphics graphics,
                Font font,
                double qx,
                double qy,
                double canvasMouseX,
                double canvasMouseY,
                ClientGuiCanvas.QuickAdd markerHandler,
                ApiModelGraph graph
        ) {
            renderQuickAddBaseCapsule(graphics, font, qx, qy, canvasMouseX, canvasMouseY);
            renderQuickAddFlyout(graphics, font, qx, qy, canvasMouseX, canvasMouseY, markerHandler, graph);
        }

        private static void renderQuickAddBaseCapsule(GuiGraphics graphics, Font font, double qx, double qy, double canvasMouseX, double canvasMouseY) {
            boolean searchHovered = canvasMouseX >= qx - 44 && canvasMouseX <= qx - 24 && canvasMouseY >= qy - 10 && canvasMouseY <= qy + 10;
            boolean junctionHovered = canvasMouseX >= qx - 21 && canvasMouseX <= qx - 1 && canvasMouseY >= qy - 10 && canvasMouseY <= qy + 10;
            boolean frameHovered = canvasMouseX >= qx + 2 && canvasMouseX <= qx + 22 && canvasMouseY >= qy - 10 && canvasMouseY <= qy + 10;
            boolean noteHovered = canvasMouseX >= qx + 25 && canvasMouseX <= qx + 45 && canvasMouseY >= qy - 10 && canvasMouseY <= qy + 10;

            graphics.fill((int)(qx - 47), (int)(qy - 13), (int)(qx + 48), (int)(qy + 13), 0xDD0F172A);
            graphics.renderOutline((int)(qx - 47), (int)(qy - 13), 95, 26, 0x88334155);

            renderButton(graphics, font, (int)(qx - 44), (int)(qy - 10), searchHovered, "?", 0xEE10B981, 0xBB059669, 0xFF6EE7B7, 0xCC10B981);
            renderButton(graphics, font, (int)(qx - 21), (int)(qy - 10), junctionHovered, "↔", 0xEE0284C7, 0xBB0369A1, 0xFF7DD3FC, 0xCC0284C7);
            renderButton(graphics, font, (int)(qx + 2), (int)(qy - 10), frameHovered, "▦", 0xEE8B5CF6, 0xBB6D28D9, 0xFFC4B5FD, 0xCC7C3AED);
            renderButton(graphics, font, (int)(qx + 25), (int)(qy - 10), noteHovered, "▪", 0xEEF59E0B, 0xBBB45309, 0xFFFDE68A, 0xCCD97706);
        }

        private static void renderButton(GuiGraphics graphics, Font font, int bx, int by, boolean hover, String icon, int hoverBg, int baseBg, int hoverBorder, int baseBorder) {
            int bg = hover ? hoverBg : baseBg;
            int border = hover ? hoverBorder : baseBorder;
            graphics.fill(bx, by, bx + 20, by + 20, bg);
            graphics.renderOutline(bx, by, 20, 20, border);
            graphics.drawString(font, icon, (int)(bx + 10 - font.width(icon) / 2.0f), by + 6, 0xFFFFFFFF, false);
        }

        private static void renderQuickAddFlyout(
                GuiGraphics graphics,
                Font font,
                double qx,
                double qy,
                double canvasMouseX,
                double canvasMouseY,
                ClientGuiCanvas.QuickAdd markerHandler,
                ApiModelGraph graph
        ) {
            if (markerHandler == null || !markerHandler.hasQuickAddWireContext()) return;
            boolean isHoverArea = canvasMouseX >= qx - 23 && canvasMouseX <= qx + 1 && canvasMouseY >= qy - 62 && canvasMouseY <= qy + 12;
            if (!isHoverArea) return;

            ApiModelNode srcNode = markerHandler.getQuickAddWireSourceNode();
            int portIdx = markerHandler.getQuickAddWirePortIdx();
            boolean isInput = markerHandler.isQuickAddWireInput();

            if (isInput) {
                renderInputWireFlyout(graphics, font, qx, qy, canvasMouseX, canvasMouseY, srcNode, portIdx, graph);
            } else {
                renderOutputWireFlyout(graphics, font, qx, qy, canvasMouseX, canvasMouseY, srcNode, portIdx, graph);
            }
        }

        private static void renderOutputWireFlyout(
                GuiGraphics graphics,
                Font font,
                double qx,
                double qy,
                double canvasMouseX,
                double canvasMouseY,
                ApiModelNode srcNode,
                int portIdx,
                ApiModelGraph graph
        ) {
            ApiSolver.PortFlowStats stats = (graph != null && srcNode != null) ? graph.getOutputPortStats(srcNode, portIdx) : null;
            double surplus = stats != null ? Math.max(0.0, stats.requiredOrProducedRate() - stats.connectedRate()) : 0.0;

            if (surplus > 0.0001) {
                graphics.fill((int)(qx - 23), (int)(qy - 60), (int)(qx + 1), (int)(qy - 11), 0xDD0F172A);
                graphics.renderOutline((int)(qx - 23), (int)(qy - 60), 24, 49, 0x88334155);

                boolean drainHover = canvasMouseX >= qx - 21 && canvasMouseX <= qx - 1 && canvasMouseY >= qy - 34 && canvasMouseY <= qy - 14;
                renderButton(graphics, font, (int)(qx - 21), (int)(qy - 34), drainHover, "↓", 0xEEEA580C, 0xBBF97316, 0xFFFDBA74, 0xCCF97316);

                boolean voidHover = canvasMouseX >= qx - 21 && canvasMouseX <= qx - 1 && canvasMouseY >= qy - 58 && canvasMouseY <= qy - 38;
                renderButton(graphics, font, (int)(qx - 21), (int)(qy - 58), voidHover, "✕", 0xEE9333EA, 0xBBA855F7, 0xFFD8B4FE, 0xCCA855F7);
            } else {
                graphics.fill((int)(qx - 23), (int)(qy - 36), (int)(qx + 1), (int)(qy - 11), 0xDD0F172A);
                graphics.renderOutline((int)(qx - 23), (int)(qy - 36), 24, 25, 0x88334155);

                boolean voidHover = canvasMouseX >= qx - 21 && canvasMouseX <= qx - 1 && canvasMouseY >= qy - 34 && canvasMouseY <= qy - 14;
                renderButton(graphics, font, (int)(qx - 21), (int)(qy - 34), voidHover, "✕", 0xEE9333EA, 0xBBA855F7, 0xFFD8B4FE, 0xCCA855F7);
            }
        }

        private static void renderInputWireFlyout(
                GuiGraphics graphics,
                Font font,
                double qx,
                double qy,
                double canvasMouseX,
                double canvasMouseY,
                ApiModelNode srcNode,
                int portIdx,
                ApiModelGraph graph
        ) {
            ApiSolver.PortFlowStats stats = (graph != null && srcNode != null) ? graph.getInputPortStats(srcNode, portIdx) : null;
            double deficit = stats != null ? Math.max(0.0, stats.requiredOrProducedRate() - stats.connectedRate()) : 0.0;

            if (deficit > 0.0001) {
                graphics.fill((int)(qx - 23), (int)(qy - 60), (int)(qx + 1), (int)(qy - 11), 0xDD0F172A);
                graphics.renderOutline((int)(qx - 23), (int)(qy - 60), 24, 49, 0x88334155);

                boolean supplyHover = canvasMouseX >= qx - 21 && canvasMouseX <= qx - 1 && canvasMouseY >= qy - 34 && canvasMouseY <= qy - 14;
                renderButton(graphics, font, (int)(qx - 21), (int)(qy - 34), supplyHover, "↑", 0xEE059669, 0xBB10B981, 0xFF6EE7B7, 0xCC10B981);

                boolean infHover = canvasMouseX >= qx - 21 && canvasMouseX <= qx - 1 && canvasMouseY >= qy - 58 && canvasMouseY <= qy - 38;
                renderButton(graphics, font, (int)(qx - 21), (int)(qy - 58), infHover, "∞", 0xEE0369A1, 0xBB0284C7, 0xFF7DD3FC, 0xCC0284C7);
            } else {
                graphics.fill((int)(qx - 23), (int)(qy - 36), (int)(qx + 1), (int)(qy - 11), 0xDD0F172A);
                graphics.renderOutline((int)(qx - 23), (int)(qy - 36), 24, 25, 0x88334155);

                boolean infHover = canvasMouseX >= qx - 21 && canvasMouseX <= qx - 1 && canvasMouseY >= qy - 34 && canvasMouseY <= qy - 14;
                renderButton(graphics, font, (int)(qx - 21), (int)(qy - 34), infHover, "∞", 0xEE0369A1, 0xBB0284C7, 0xFF7DD3FC, 0xCC0284C7);
            }
        }

        public record BackgroundLoadingTask(String title, int percent, boolean indeterminate, String statusText, String subtitle) {}

        public static void renderCentralLoadingCard(GuiGraphics graphics, Font font, int screenWidth, int screenHeight, boolean anyModalOpen, ClientGuiWidgets.FavoritesDock favoritesDockWidget) {
            if (anyModalOpen) return;

            List<BackgroundLoadingTask> tasks = new ArrayList<>();

            if (ClientSearchDialog.isCaching()) {
                var prog = ClientSearchDialog.getCachingProgress();
                int pct = (prog != null && prog.totalPhases() > 0) ? (int) (prog.currentPhase() * 100.0 / prog.totalPhases()) : 0;
                String sub = (prog != null && prog.phaseKey() != null) ? Component.translatable(prog.phaseKey()).getString() : "";
                tasks.add(new BackgroundLoadingTask(
                        Component.translatable("gui.gtcalcboard.status.task_recipes").getString(),
                        pct,
                        false,
                        pct + "%",
                        sub
                ));
            } else if (favoritesDockWidget != null && favoritesDockWidget.isEmiLoading()) {
                tasks.add(new BackgroundLoadingTask(
                        Component.translatable("gui.gtcalcboard.status.task_recipes").getString(),
                        30,
                        true,
                        Component.translatable("gui.gtcalcboard.status.in_progress").getString(),
                        Component.translatable("gui.gtcalcboard.favorites_dock.loading_emi").getString()
                ));
            }

            if (com.gtceu.calcboard.ApiCatalogAddon.Catalog.getInstance().isExhaustiveScanRunning()) {
                double prog = com.gtceu.calcboard.ApiCatalogAddon.Catalog.getInstance().getExhaustiveProgress();
                int pct = (int) Math.round(prog * 100.0);
                tasks.add(new BackgroundLoadingTask(
                        Component.translatable("gui.gtcalcboard.status.task_addons").getString(),
                        pct,
                        false,
                        pct + "%",
                        Component.translatable("gui.gtcalcboard.status.indexing_addons", pct).getString()
                ));
            }

            if (!com.gtceu.calcboard.ApiCatalogParts.Structures.isInitialized()) {
                tasks.add(new BackgroundLoadingTask(
                        Component.translatable("gui.gtcalcboard.status.task_multiblocks").getString(),
                        50,
                        true,
                        Component.translatable("gui.gtcalcboard.status.in_progress").getString(),
                        Component.translatable("gui.gtcalcboard.status.indexing_multiblocks").getString()
                ));
            }

            if (tasks.isEmpty()) return;

            int cardW = 340;
            int rowH = 34;
            int cardH = 26 + (tasks.size() * rowH) + 4;
            int cardX = (screenWidth - cardW) / 2;
            int cardY = screenHeight - cardH - 24;

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 450);

            graphics.fill(cardX, cardY, cardX + cardW, cardY + cardH, 0xF0101520);
            graphics.renderOutline(cardX, cardY, cardW, cardH, 0xFF35445E);

            graphics.fill(cardX, cardY, cardX + cardW, cardY + 20, 0xEE182232);
            graphics.fill(cardX, cardY + 19, cardX + cardW, cardY + 20, 0xFF2A364D);
            String headerTitle = "§e⏳ " + Component.translatable("gui.gtcalcboard.status.loading_header").getString();
            graphics.drawString(font, headerTitle, cardX + 8, cardY + 6, 0xFFFFFFFF, false);

            int curY = cardY + 24;
            for (BackgroundLoadingTask task : tasks) {
                graphics.drawString(font, "§f" + task.title, cardX + 10, curY, 0xFFE0E0E0, false);
                String status = "§7" + task.statusText;
                int statusW = font.width(status);
                graphics.drawString(font, status, cardX + cardW - 10 - statusW, curY, 0xFFAAAAAA, false);

                if (task.subtitle != null && !task.subtitle.isEmpty()) {
                    String sub = font.plainSubstrByWidth("§8" + task.subtitle, cardW - 20);
                    graphics.drawString(font, sub, cardX + 10, curY + 10, 0xFF888888, false);
                }

                int barX = cardX + 10;
                int barY = curY + 22;
                int barW = cardW - 20;
                int barH = 3;

                graphics.fill(barX, barY, barX + barW, barY + barH, 0xFF222733);
                graphics.renderOutline(barX, barY, barW, barH, 0xFF3D4659);

                if (task.indeterminate) {
                    long time = System.currentTimeMillis() % 1500;
                    float pos = (time / 1500.0f);
                    int segW = 45;
                    int segX = barX + (int) (pos * (barW - segW));
                    graphics.fill(segX, barY, segX + segW, barY + barH, 0xFF4A90E2);
                } else {
                    float fillRatio = Math.max(0.05f, Math.min(1.0f, task.percent / 100.0f));
                    int fillW = (int) (barW * fillRatio);
                    graphics.fill(barX, barY, barX + fillW, barY + barH, 0xFF4A90E2);
                }

                curY += rowH;
            }

            graphics.pose().popPose();
        }
    }

    /**
     * Handles spatial indexing, Bezier wire batch rendering, viewport culling, and animated pulse dots on the canvas.
     */
    public static class Wires {

        public record WirePriorityBadge(float x, float y, int priority) {}

        private final WireIndex wireSpatialIndex = new WireIndex();
        private final FloatArrayList visibleWiresBuffer = new FloatArrayList();
        private final float[] scratchCp = new float[4];
        private boolean spatialDirty = true;

        public void markDirty() {
            this.spatialDirty = true;
            Particles.clearCache();
        }

        public WireIndex getWireSpatialIndex() {
            return wireSpatialIndex;
        }

        public ApiModelGraph.ConnectionEdge findHoveredWire(double canvasMouseX, double canvasMouseY, double maxDist) {
            List<WireIndex.IndexedWire> candidates = wireSpatialIndex.queryCandidates(canvasMouseX, canvasMouseY, maxDist);
            for (WireIndex.IndexedWire iw : candidates) {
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

        public static ResolvedWireEndpoints resolveWireEndpoints(ApiModelGraph graph, ClientGuiScreen screen, ApiModelGraph.ConnectionEdge edge) {
            return resolveWireEndpointsForWidgets(graph, n -> screen != null ? screen.findWidgetForNode(n) : null, edge);
        }

        public record PortAnchor(float x, float y, float dirX) {}

        public static PortAnchor resolvePortAnchor(
                ApiModelGraph graph,
                java.util.function.Function<ApiModelNode, ClientGuiNode> widgets,
                ApiModelNode node,
                int portIndex,
                boolean isInput
        ) {
            if (node == null) {
                return new PortAnchor(0, 0, isInput ? -1.0f : 1.0f);
            }
            if (graph != null) {
                ApiModelBox folded = graph.getFoldedFrameForNode(node.getId());
                if (folded != null) {
                    return resolveFoldedPortAnchor(graph, folded, node, portIndex, isInput);
                }

                ApiModelBox emb = graph.getEmbeddedFrameForNode(node.getId());
                if (emb != null) {
                    double[] pt = ClientRenderPanel.getEmbeddedPortAnchor(emb, node, portIndex, isInput);
                    boolean flipped = emb.isFlipped();
                    float dirX = isInput ? (flipped ? 1.0f : -1.0f) : (flipped ? -1.0f : 1.0f);
                    return new PortAnchor((float) pt[0], (float) pt[1], dirX);
                }
            }

            ClientGuiNode widget = widgets != null ? widgets.apply(node) : null;
            return resolveWidgetPortAnchor(widget, node, portIndex, isInput);
        }

        private static PortAnchor resolveFoldedPortAnchor(
                ApiModelGraph graph,
                ApiModelBox folded,
                ApiModelNode node,
                int portIndex,
                boolean isInput
        ) {
            ApiSolverTopology.FoldedPortSummary summary = ApiSolverTopology.aggregateFoldedPorts(graph, folded);
            boolean flipped = folded.isFlipped();
            if (isInput) {
                int inIdx = summary.findInputIndexForOrigin(node.getId(), portIndex);
                if (inIdx < 0) inIdx = 0;
                float x = (float) (flipped ? (folded.getPosX() + folded.getWidth() - 5.0) : (folded.getPosX() + 5.0));
                float y = (float) (folded.getPosY() + 64.0 + inIdx * 18.0 + 8.0);
                return new PortAnchor(x, y, flipped ? 1.0f : -1.0f);
            }
            int outIdx = summary.findOutputIndexForOrigin(node.getId(), portIndex);
            if (outIdx < 0) outIdx = 0;
            float x = (float) (flipped ? (folded.getPosX() + 5.0) : (folded.getPosX() + folded.getWidth() - 5.0));
            float y = (float) (folded.getPosY() + 64.0 + outIdx * 18.0 + 8.0);
            return new PortAnchor(x, y, flipped ? -1.0f : 1.0f);
        }

        private static PortAnchor resolveWidgetPortAnchor(
                ClientGuiNode widget,
                ApiModelNode node,
                int portIndex,
                boolean isInput
        ) {
            if (isInput) {
                return resolveInputWidgetPortAnchor(widget, node, portIndex);
            }
            return resolveOutputWidgetPortAnchor(widget, node, portIndex);
        }

        private static PortAnchor resolveInputWidgetPortAnchor(ClientGuiNode widget, ApiModelNode node, int portIndex) {
            if (widget != null) {
                return new PortAnchor(widget.getInputPortX(portIndex), widget.getInputPortY(portIndex), node.isFlipped() ? 1.0f : -1.0f);
            }
            if (node.isReroute() || node.isBoundaryPin()) {
                float x = (float) (node.getPosX() + (node.isFlipped() ? 32 : 0));
                float y = (float) (node.getPosY() + 16.0);
                return new PortAnchor(x, y, node.isFlipped() ? 1.0f : -1.0f);
            }
            float x = (float) node.getPosX();
            float y = (float) (node.getPosY() + 20.0);
            return new PortAnchor(x, y, node.isFlipped() ? 1.0f : -1.0f);
        }

        private static PortAnchor resolveOutputWidgetPortAnchor(ClientGuiNode widget, ApiModelNode node, int portIndex) {
            if (widget != null) {
                return new PortAnchor(widget.getOutputPortX(portIndex), widget.getOutputPortY(portIndex), node.isFlipped() ? -1.0f : 1.0f);
            }
            if (node.isReroute() || node.isBoundaryPin()) {
                float x = (float) (node.getPosX() + (node.isFlipped() ? 0 : 32));
                float y = (float) (node.getPosY() + 16.0);
                return new PortAnchor(x, y, node.isFlipped() ? -1.0f : 1.0f);
            }
            float x = (float) (node.getPosX() + node.getCardWidth());
            float y = (float) (node.getPosY() + 20.0);
            return new PortAnchor(x, y, node.isFlipped() ? -1.0f : 1.0f);
        }

        public static ResolvedWireEndpoints resolveWireEndpointsForWidgets(ApiModelGraph graph,
                java.util.function.Function<ApiModelNode, ClientGuiNode> widgets, ApiModelGraph.ConnectionEdge edge) {
            ApiModelNode fromNode = graph.findNodeById(edge.fromNodeId());
            ApiModelNode toNode = graph.findNodeById(edge.toNodeId());
            if (fromNode == null || toNode == null) return null;

            ApiModelBox fromFolded = graph.getFoldedFrameForNode(fromNode.getId());
            ApiModelBox toFolded = graph.getFoldedFrameForNode(toNode.getId());

            if (fromFolded != null && toFolded != null && fromFolded.equals(toFolded)) {
                return new ResolvedWireEndpoints(0, 0, 0, 0, 0, 0, true);
            }

            PortAnchor fromAnchor = resolvePortAnchor(graph, widgets, fromNode, edge.outputIndex(), false);
            PortAnchor toAnchor = resolvePortAnchor(graph, widgets, toNode, edge.inputIndex(), true);

            return new ResolvedWireEndpoints(fromAnchor.x(), fromAnchor.y(), toAnchor.x(), toAnchor.y(), fromAnchor.dirX(), toAnchor.dirX(), false);
        }

        public void updateSpatialIndex(ClientGuiScreen screen, ApiModelGraph graph) {
            if (!spatialDirty) return;
            wireSpatialIndex.clear();
            for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
                ResolvedWireEndpoints pts = resolveWireEndpoints(graph, screen, edge);
                if (pts == null || pts.isInternalCull()) continue;
                wireSpatialIndex.insert(edge, pts.x1(), pts.y1(), pts.x2(), pts.y2(), pts.fromDirX(), pts.toDirX());
            }
            spatialDirty = false;
        }

        public void renderWires(GuiGraphics graphics, ClientGuiScreen screen, ApiModelGraph graph,
                                double canvasMouseX, double canvasMouseY,
                                double screenLeft, double screenRight, double screenTop, double screenBottom,
                                double zoom) {
            renderWires(graphics, screen, graph, canvasMouseX, canvasMouseY, screenLeft, screenRight,
                    screenTop, screenBottom, zoom, screen::findWidgetForNode);
        }

        public void renderWires(GuiGraphics graphics, ClientGuiScreen screen, ApiModelGraph graph,
                                double canvasMouseX, double canvasMouseY,
                                double screenLeft, double screenRight, double screenTop, double screenBottom,
                                double zoom, java.util.function.Function<ApiModelNode, ClientGuiNode> widgets) {
            boolean exporting = ExportScope.isActive();
            if (!exporting) updateSpatialIndex(screen, graph);
            ApiModelGraph.ConnectionEdge hoveredEdge = exporting ? null : findHoveredWire(canvasMouseX, canvasMouseY, 6.0);

            Connections.beginBatch(graphics);
            visibleWiresBuffer.clear();
            List<WirePriorityBadge> priorityBadges = new ArrayList<>();
            for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
                ResolvedWireEndpoints pts = resolveWireEndpointsForWidgets(graph, widgets, edge);
                if (pts == null || pts.isInternalCull()) continue;

                float x1 = pts.x1();
                float y1 = pts.y1();
                float x2 = pts.x2();
                float y2 = pts.y2();
                float fromDirX = pts.fromDirX();
                float toDirX = pts.toDirX();
                ApiModelNode fromNode = graph.findNodeById(edge.fromNodeId());
                ApiModelNode toNode = graph.findNodeById(edge.toNodeId());
                if (fromNode == null || toNode == null) continue;

                Connections.computeControlPoints(x1, y1, x2, y2, fromDirX, toDirX, scratchCp);

                float minX = Math.min(Math.min(x1, x2), Math.min(scratchCp[0], scratchCp[2])) - 16.0f;
                float maxX = Math.max(Math.max(x1, x2), Math.max(scratchCp[0], scratchCp[2])) + 16.0f;
                float minY = Math.min(Math.min(y1, y2), Math.min(scratchCp[1], scratchCp[3])) - 16.0f;
                float maxY = Math.max(Math.max(y1, y2), Math.max(scratchCp[1], scratchCp[3])) + 16.0f;
                if (maxX < screenLeft || minX > screenRight || maxY < screenTop || minY > screenBottom) {
                    continue;
                }

                if (edge.priority() > 0) {
                    float mx = (x1 + 3 * scratchCp[0] + 3 * scratchCp[2] + x2) * 0.125f;
                    float my = (y1 + 3 * scratchCp[1] + 3 * scratchCp[3] + y2) * 0.125f;
                    priorityBadges.add(new WirePriorityBadge(mx, my, edge.priority()));
                }

                float satRatio = calculateSaturationRatio(graph, toNode, edge.inputIndex());
                boolean isHovered = edge.equals(hoveredEdge);
                boolean isWireGlowing = !exporting && ClientTutorial.getInstance().isWireGlowing(fromNode.getId(), toNode.getId());
                int defWireColor = ApiStorage.getInstance().getWireColor();
                int matchedWireColor = ApiStorage.getInstance().getMatchedWireColor();
                WireStyle wireStyle = resolveWireStyle(isHovered, isWireGlowing, satRatio, defWireColor, matchedWireColor);
                Connections.addBezierToBatch(x1, y1, x2, y2, fromDirX, toDirX, wireStyle.color(), wireStyle.thickness());

                float fromEff = resolveFromEfficiency(graph, fromNode);
                float badgeCode = resolveBadgeCode(fromNode);

                visibleWiresBuffer.add(x1);
                visibleWiresBuffer.add(y1);
                visibleWiresBuffer.add(x2);
                visibleWiresBuffer.add(y2);
                visibleWiresBuffer.add(fromDirX);
                visibleWiresBuffer.add(toDirX);
                visibleWiresBuffer.add(satRatio);
                visibleWiresBuffer.add(fromEff);
                visibleWiresBuffer.add(badgeCode);
            }

            ClientGuiNode wireStart = exporting ? null : screen.getCanvasHandler().getWireStartNode();
            if (wireStart != null) {
                renderActiveWireDragging(screen, graph, wireStart, canvasMouseX, canvasMouseY);
            }
            Connections.endBatch();

            var animMode = ApiStorage.getInstance().getWireAnimationMode();
            if (!exporting && zoom >= 0.28 && animMode != com.gtceu.calcboard.ApiModelTypes.WireAnimation.DISABLED) {
                Connections.renderPulseDotsBatch(graphics, visibleWiresBuffer, animMode);
            }

            if (!priorityBadges.isEmpty() && zoom >= 0.28) {
                renderPriorityBadges(graphics, priorityBadges);
            }
        }

        private static void renderPriorityBadges(GuiGraphics graphics, List<WirePriorityBadge> badges) {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.font == null) return;
            Font font = mc.font;

            for (WirePriorityBadge b : badges) {
                graphics.pose().pushPose();
                graphics.pose().translate(b.x(), b.y(), 0.0f);
                graphics.pose().scale(0.65f, 0.65f, 1.0f);
                String text = "P" + b.priority();
                int tw = font.width(text);
                int halfW = tw / 2;
                graphics.fill(-halfW - 3, -6, halfW + 3, 6, 0xEE181A22);
                graphics.renderOutline(-halfW - 3, -6, tw + 6, 12, 0xFFEAB308);
                graphics.drawString(font, text, -halfW, -4, 0xFFFACC15, false);
                graphics.pose().popPose();
            }
        }

        private static float calculateSaturationRatio(ApiModelGraph graph, ApiModelNode toNode, int inputIndex) {
            if (graph == null || toNode == null) return 1.0f;
            var stats = graph.getInputPortStats(toNode, inputIndex);
            if (stats == null || !stats.isConnected()) return 1.0f;
            double targetReq = stats.effectiveRate() > 0.0001 ? stats.effectiveRate() : stats.requiredOrProducedRate();
            if (targetReq <= 0.0001) return 1.0f;
            if (stats.connectedRate() <= 0.0001) return 0.0f;
            return (float) Math.min(1.0, stats.connectedRate() / targetReq);
        }

        private record WireStyle(int color, float thickness) {}

        private static WireStyle resolveWireStyle(
                boolean isHovered,
                boolean isWireGlowing,
                float satRatio,
                int defWireColor,
                int matchedWireColor
        ) {
            if (isHovered) {
                return new WireStyle(0xFFFF3366, 2.0f);
            }
            if (isWireGlowing) {
                return new WireStyle(ClientTutorial.getGlowBorderColor(0xFF55FF88), 3.5f);
            }
            int color = ClientGui.Colors.getInterpolatedWireColor(defWireColor, matchedWireColor, satRatio);
            return new WireStyle(color, 2.0f);
        }

        private static float resolveFromEfficiency(ApiModelGraph graph, ApiModelNode fromNode) {
            if (fromNode.isJunctionBuffer()) {
                return (float) fromNode.getJunctionChargeDuration(graph);
            }
            if (fromNode.isReroute()) {
                return 1.0f;
            }
            return (float) fromNode.getEfficiency();
        }

        private static float resolveBadgeCode(ApiModelNode fromNode) {
            if (fromNode == null) return 1.0f;
            if (fromNode.isJunctionBuffer()) {
                return -1.0f;
            }
            if (!fromNode.isReroute()) {
                int mult = Particles.getBatchMultiplier(fromNode);
                if (mult > 1) {
                    return (float) mult;
                }
            }
            return 1.0f;
        }

        private static void renderActiveWireDragging(ClientGuiScreen screen, ApiModelGraph graph, ClientGuiNode wireStart, double canvasMouseX, double canvasMouseY) {
            var canvasHandler = screen.getCanvasHandler();
            int matchedColor = ApiStorage.getInstance().getMatchedWireColor();
            int dragWireColor = Screen.hasShiftDown() ? 0xFFFFD700 : matchedColor;

            boolean isCurrentPortSelected = screen.isPortSelected(wireStart.getNode().getId(), canvasHandler.isWireStartInput(), canvasHandler.getWireStartPortIdx());
            java.util.Set<com.gtceu.calcboard.ClientGui.PortRef> selectedPorts = (isCurrentPortSelected && screen.getSelectedPorts().size() > 1) ? screen.getSelectedPorts() : null;

            if (selectedPorts != null) {
                renderMultiPortDragging(screen, graph, selectedPorts, canvasMouseX, canvasMouseY);
                return;
            }

            renderSinglePortDragging(screen, graph, wireStart, canvasHandler, canvasMouseX, canvasMouseY, dragWireColor);
        }

        private static void renderMultiPortDragging(ClientGuiScreen screen, ApiModelGraph graph, java.util.Set<com.gtceu.calcboard.ClientGui.PortRef> selectedPorts, double canvasMouseX, double canvasMouseY) {
            for (com.gtceu.calcboard.ClientGui.PortRef p : selectedPorts) {
                renderSelectedPortDragWire(screen, graph, p, canvasMouseX, canvasMouseY);
            }
        }

        private static void renderSelectedPortDragWire(ClientGuiScreen screen, ApiModelGraph graph, com.gtceu.calcboard.ClientGui.PortRef p, double canvasMouseX, double canvasMouseY) {
            ApiModelNode pNode = graph.findNodeById(p.nodeId());
            if (pNode == null) return;
            PortAnchor anchor = resolvePortAnchor(graph, screen::findWidgetForNode, pNode, p.portIndex(), p.isInput());
            if (p.isInput()) {
                Connections.addBezierToBatch((float) canvasMouseX, (float) canvasMouseY, anchor.x(), anchor.y(), 1.0f, anchor.dirX(), 0xFF38BDF8, 2.5f);
                return;
            }
            Connections.addBezierToBatch(anchor.x(), anchor.y(), (float) canvasMouseX, (float) canvasMouseY, anchor.dirX(), -1.0f, 0xFF38BDF8, 2.5f);
        }

        private static void renderSinglePortDragging(
                ClientGuiScreen screen,
                ApiModelGraph graph,
                ClientGuiNode wireStart,
                com.gtceu.calcboard.ClientGuiInput canvasHandler,
                double canvasMouseX,
                double canvasMouseY,
                int dragWireColor
        ) {
            ApiModelNode node = wireStart.getNode();
            boolean isInput = canvasHandler.isWireStartInput();
            int portIdx = canvasHandler.getWireStartPortIdx();
            PortAnchor anchor = resolvePortAnchor(graph, screen::findWidgetForNode, node, portIdx, isInput);

            if (isInput) {
                Connections.addBezierToBatch((float) canvasMouseX, (float) canvasMouseY, anchor.x(), anchor.y(), 1.0f, anchor.dirX(), dragWireColor, 3.0f);
                return;
            }
            Connections.addBezierToBatch(anchor.x(), anchor.y(), (float) canvasMouseX, (float) canvasMouseY, anchor.dirX(), -1.0f, dragWireColor, 3.0f);
        }
    }

    public static class Connections {

        private static BufferBuilder ACTIVE_BATCH_BUFFER = null;
        private static Matrix4f ACTIVE_BATCH_POSE = null;

        private static final float[] SCRATCH_CP = new float[4];
        private static final float[] SCRATCH_RGB = new float[3];

        public static void beginBatch(GuiGraphics graphics) {
            ACTIVE_BATCH_POSE = graphics.pose().last().pose();
            graphics.flush();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.disableDepthTest();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);

            Tesselator tesselator = Tesselator.getInstance();
            ACTIVE_BATCH_BUFFER = tesselator.getBuilder();
            ACTIVE_BATCH_BUFFER.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        }

        public static void computeControlPoints(float x1, float y1, float x2, float y2, float dir1X, float dir2X, float[] out4) {
            float proj1 = (x2 - x1) * dir1X;
            float offset1;
            if (proj1 >= 0.0f) {
                offset1 = Math.max(30.0f, proj1 * 0.5f);
            } else {
                offset1 = Math.min(65.0f, Math.max(30.0f, 20.0f + (float) Math.sqrt(-proj1) * 2.2f));
            }

            float proj2 = (x1 - x2) * dir2X;
            float offset2;
            if (proj2 >= 0.0f) {
                offset2 = Math.max(30.0f, proj2 * 0.5f);
            } else {
                offset2 = Math.min(65.0f, Math.max(30.0f, 20.0f + (float) Math.sqrt(-proj2) * 2.2f));
            }

            out4[0] = x1 + offset1 * dir1X;
            out4[1] = y1;
            out4[2] = x2 + offset2 * dir2X;
            out4[3] = y2;
        }

        public static void addBezierToBatch(float x1, float y1, float x2, float y2, int color, float thickness) {
            addBezierToBatch(x1, y1, x2, y2, 1.0f, -1.0f, color, thickness);
        }

        public static void addBezierToBatch(float x1, float y1, float x2, float y2, float dir1X, float dir2X, int color, float thickness) {
            if (ACTIVE_BATCH_BUFFER == null || ACTIVE_BATCH_POSE == null) return;

            computeControlPoints(x1, y1, x2, y2, dir1X, dir2X, SCRATCH_CP);
            float cx1 = SCRATCH_CP[0], cy1 = SCRATCH_CP[1], cx2 = SCRATCH_CP[2], cy2 = SCRATCH_CP[3];

            float chord = (float) Math.hypot(x2 - x1, y2 - y1);
            float net = (float) (Math.hypot(cx1 - x1, cy1 - y1) + Math.hypot(cx2 - cx1, cy2 - cy1) + Math.hypot(x2 - cx2, y2 - cy2));
            float arcLen = (chord + net) * 0.5f;

            int numPoints = Math.max(16, Math.min(32, (int) (arcLen / 16.0f)));
            float halfThick = thickness * 0.5f;
            float a = ((color >> 24) & 0xFF) / 255.0f;
            float r = ((color >> 16) & 0xFF) / 255.0f;
            float g = ((color >> 8) & 0xFF) / 255.0f;
            float b = (color & 0xFF) / 255.0f;

            float prevX = x1;
            float prevY = y1;

            for (int i = 1; i <= numPoints; i++) {
                float t = (float) i / numPoints;
                float it = 1.0f - t;
                float currX = it * it * it * x1 + 3 * it * it * t * cx1 + 3 * it * t * t * cx2 + t * t * t * x2;
                float currY = it * it * it * y1 + 3 * it * it * t * cy1 + 3 * it * t * t * cy2 + t * t * t * y2;

                float segDx = currX - prevX;
                float segDy = currY - prevY;
                float len = (float) Math.hypot(segDx, segDy);
                if (len < 0.001f) len = 1.0f;
                float nx = -segDy / len * halfThick;
                float ny = segDx / len * halfThick;

                ACTIVE_BATCH_BUFFER.vertex(ACTIVE_BATCH_POSE, prevX + nx, prevY + ny, 0.0f).color(r, g, b, a).endVertex();
                ACTIVE_BATCH_BUFFER.vertex(ACTIVE_BATCH_POSE, currX + nx, currY + ny, 0.0f).color(r, g, b, a).endVertex();
                ACTIVE_BATCH_BUFFER.vertex(ACTIVE_BATCH_POSE, currX - nx, currY - ny, 0.0f).color(r, g, b, a).endVertex();
                ACTIVE_BATCH_BUFFER.vertex(ACTIVE_BATCH_POSE, prevX - nx, prevY - ny, 0.0f).color(r, g, b, a).endVertex();

                prevX = currX;
                prevY = currY;
            }
        }

        public static void endBatch() {
            if (ACTIVE_BATCH_BUFFER != null) {
                Tesselator.getInstance().end();
                RenderSystem.enableCull();
                RenderSystem.disableBlend();
                ACTIVE_BATCH_BUFFER = null;
                ACTIVE_BATCH_POSE = null;
            }
        }

        public static void renderBezier(GuiGraphics graphics, float x1, float y1, float x2, float y2, int color, float thickness) {
            beginBatch(graphics);
            addBezierToBatch(x1, y1, x2, y2, color, thickness);
            endBatch();
        }

        public static void renderPulseDotsBatch(GuiGraphics graphics, it.unimi.dsi.fastutil.floats.FloatList wires) {
            renderPulseDotsBatch(graphics, wires, ApiModelTypes.WireAnimation.RATE_MODULATED);
        }

        public static void renderPulseDotsBatch(GuiGraphics graphics, it.unimi.dsi.fastutil.floats.FloatList wires, ApiModelTypes.WireAnimation mode) {
            if (wires == null || wires.isEmpty() || mode == ApiModelTypes.WireAnimation.DISABLED) return;

            Matrix4f pose = graphics.pose().last().pose();
            graphics.flush();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.disableDepthTest();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);

            Tesselator tesselator = Tesselator.getInstance();
            BufferBuilder buffer = tesselator.getBuilder();
            buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

            long now = System.currentTimeMillis();
            int stride = (wires.size() % 9 == 0) ? 9 : ((wires.size() % 7 == 0) ? 7 : 6);
            int totalWires = wires.size() / stride;
            int count = Math.min(totalWires, 80);

            List<float[]> badgePositions = new ArrayList<>();
            List<String> badgeTexts = new ArrayList<>();

            for (int w = 0; w < count; w++) {
                int offset = w * stride;
                float x1 = wires.getFloat(offset);
                float y1 = wires.getFloat(offset + 1);
                float x2 = wires.getFloat(offset + 2);
                float y2 = wires.getFloat(offset + 3);
                float dir1X = wires.getFloat(offset + 4);
                float dir2X = wires.getFloat(offset + 5);
                float ratio = stride >= 7 ? wires.getFloat(offset + 6) : 1.0f;
                float fromEff = stride >= 9 ? wires.getFloat(offset + 7) : 1.0f;
                float badgeCode = stride >= 9 ? wires.getFloat(offset + 8) : 1.0f;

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

                computeControlPoints(x1, y1, x2, y2, dir1X, dir2X, SCRATCH_CP);
                float cx1 = SCRATCH_CP[0], cy1 = SCRATCH_CP[1], cx2 = SCRATCH_CP[2], cy2 = SCRATCH_CP[3];

                float it = 1.0f - pulseTime;
                float dotX = it * it * it * x1 + 3 * it * it * pulseTime * cx1 + 3 * it * pulseTime * pulseTime * cx2 + pulseTime * pulseTime * pulseTime * x2;
                float dotY = it * it * it * y1 + 3 * it * it * pulseTime * cy1 + 3 * it * pulseTime * pulseTime * cy2 + pulseTime * pulseTime * pulseTime * y2;

                computePulseRgb(ratio, mode, SCRATCH_RGB);
                renderPulseQuad(buffer, pose, dotX, dotY, 3.5f, SCRATCH_RGB[0], SCRATCH_RGB[1], SCRATCH_RGB[2], 0.53f);
                renderPulseQuad(buffer, pose, dotX, dotY, 2.0f, Math.min(1.0f, SCRATCH_RGB[0] + 0.3f), Math.min(1.0f, SCRATCH_RGB[1] + 0.3f), Math.min(1.0f, SCRATCH_RGB[2] + 0.3f), 1.0f);

                if (badgeCode > 1.0f) {
                    badgePositions.add(new float[]{dotX, dotY});
                    badgeTexts.add(((int) badgeCode) + "x");
                } else if (badgeCode == -1.0f) {
                    badgePositions.add(new float[]{dotX, dotY});
                    badgeTexts.add("Bx");
                }
            }

            tesselator.end();
            RenderSystem.enableCull();
            RenderSystem.disableBlend();

            renderBadges(graphics, badgePositions, badgeTexts);
        }

        public static void renderPulseDotsBatch(GuiGraphics graphics, java.util.List<float[]> wires) {
            renderPulseDotsBatch(graphics, wires, ApiModelTypes.WireAnimation.RATE_MODULATED);
        }

        public static void renderPulseDotsBatch(GuiGraphics graphics, java.util.List<float[]> wires, ApiModelTypes.WireAnimation mode) {
            if (wires == null || wires.isEmpty() || mode == ApiModelTypes.WireAnimation.DISABLED) return;

            Matrix4f pose = graphics.pose().last().pose();
            graphics.flush();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.disableDepthTest();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);

            Tesselator tesselator = Tesselator.getInstance();
            BufferBuilder buffer = tesselator.getBuilder();
            buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

            long now = System.currentTimeMillis();
            int count = Math.min(wires.size(), 80);

            List<float[]> badgePositions = new ArrayList<>();
            List<String> badgeTexts = new ArrayList<>();

            for (int w = 0; w < count; w++) {
                float[] wire = wires.get(w);
                float x1 = wire[0], y1 = wire[1], x2 = wire[2], y2 = wire[3];
                float dir1X = wire.length >= 6 ? wire[4] : 1.0f;
                float dir2X = wire.length >= 6 ? wire[5] : -1.0f;
                float ratio = wire.length >= 7 ? wire[6] : 1.0f;
                float fromEff = wire.length >= 8 ? wire[7] : 1.0f;
                float badgeCode = wire.length >= 9 ? wire[8] : 1.0f;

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

                computeControlPoints(x1, y1, x2, y2, dir1X, dir2X, SCRATCH_CP);
                float cx1 = SCRATCH_CP[0], cy1 = SCRATCH_CP[1], cx2 = SCRATCH_CP[2], cy2 = SCRATCH_CP[3];

                float it = 1.0f - pulseTime;
                float dotX = it * it * it * x1 + 3 * it * it * pulseTime * cx1 + 3 * it * pulseTime * pulseTime * cx2 + pulseTime * pulseTime * pulseTime * x2;
                float dotY = it * it * it * y1 + 3 * it * it * pulseTime * cy1 + 3 * it * pulseTime * pulseTime * cy2 + pulseTime * pulseTime * pulseTime * y2;

                computePulseRgb(ratio, mode, SCRATCH_RGB);
                renderPulseQuad(buffer, pose, dotX, dotY, 3.5f, SCRATCH_RGB[0], SCRATCH_RGB[1], SCRATCH_RGB[2], 0.53f);
                renderPulseQuad(buffer, pose, dotX, dotY, 2.0f, Math.min(1.0f, SCRATCH_RGB[0] + 0.3f), Math.min(1.0f, SCRATCH_RGB[1] + 0.3f), Math.min(1.0f, SCRATCH_RGB[2] + 0.3f), 1.0f);

                if (badgeCode > 1.0f) {
                    badgePositions.add(new float[]{dotX, dotY});
                    badgeTexts.add(((int) badgeCode) + "x");
                } else if (badgeCode == -1.0f) {
                    badgePositions.add(new float[]{dotX, dotY});
                    badgeTexts.add("Bx");
                }
            }

            tesselator.end();
            RenderSystem.enableCull();
            RenderSystem.disableBlend();

            renderBadges(graphics, badgePositions, badgeTexts);
        }

        private static void renderBadges(GuiGraphics graphics, List<float[]> positions, List<String> texts) {
            if (positions.isEmpty()) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.font == null) return;
            Font font = mc.font;
            for (int i = 0; i < positions.size(); i++) {
                float[] pos = positions.get(i);
                graphics.pose().pushPose();
                graphics.pose().translate(pos[0] + 5.0f, pos[1] - 4.0f, 0.0f);
                graphics.pose().scale(0.6f, 0.6f, 1.0f);
                graphics.drawString(font, texts.get(i), 0, 0, 0xFFFFD700, true);
                graphics.pose().popPose();
            }
        }

        public static float computeEffectivePulseTime(float baseTime, float ratio, ApiModelTypes.WireAnimation mode) {
            if (mode != ApiModelTypes.WireAnimation.RATE_MODULATED) {
                return baseTime;
            }
            if (ratio <= 0.001f) {
                return -1.0f;
            }
            if (baseTime < ratio) {
                return baseTime / ratio;
            }
            return 1.0f;
        }

        public static void computePulseRgb(float ratio, ApiModelTypes.WireAnimation mode, float[] outRgb) {
            if (mode != ApiModelTypes.WireAnimation.RATE_MODULATED) {
                outRgb[0] = 1.0f;
                outRgb[1] = 1.0f;
                outRgb[2] = 1.0f;
                return;
            }
            if (ratio >= 1.0f) {
                outRgb[0] = 0.22f;
                outRgb[1] = 0.74f;
                outRgb[2] = 0.97f;
                return;
            }
            if (ratio >= 0.5f) {
                float t = (ratio - 0.5f) / 0.5f;
                outRgb[0] = 0.96f + t * (0.22f - 0.96f);
                outRgb[1] = 0.62f + t * (0.74f - 0.62f);
                outRgb[2] = 0.04f + t * (0.97f - 0.04f);
                return;
            }
            float t = Math.max(0.0f, ratio / 0.5f);
            outRgb[0] = 0.94f + t * (0.96f - 0.94f);
            outRgb[1] = 0.27f + t * (0.62f - 0.27f);
            outRgb[2] = 0.27f + t * (0.04f - 0.27f);
        }

        private static void renderPulseQuad(BufferBuilder buffer, Matrix4f pose, float cx, float cy, float radius, float r, float g, float b, float a) {
            buffer.vertex(pose, cx - radius, cy - radius, 0.0f).color(r, g, b, a).endVertex();
            buffer.vertex(pose, cx + radius, cy - radius, 0.0f).color(r, g, b, a).endVertex();
            buffer.vertex(pose, cx + radius, cy + radius, 0.0f).color(r, g, b, a).endVertex();
            buffer.vertex(pose, cx - radius, cy + radius, 0.0f).color(r, g, b, a).endVertex();
        }

        public static boolean isPointNearBezier(float x1, float y1, float x2, float y2, double px, double py, double maxDist) {
            return isPointNearBezier(x1, y1, x2, y2, 1.0f, -1.0f, px, py, maxDist);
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

            float chord = (float) Math.hypot(x2 - x1, y2 - y1);
            float net = (float) (Math.hypot(cx1 - x1, cy1 - y1) + Math.hypot(cx2 - cx1, cy2 - cy1) + Math.hypot(x2 - cx2, y2 - cy2));
            float arcLen = (chord + net) * 0.5f;
            int steps = Math.max(20, Math.min(64, (int) (arcLen / 10.0f)));

            double maxDistSq = maxDist * maxDist;
            float prevX = x1;
            float prevY = y1;

            for (int i = 1; i <= steps; i++) {
                float t = (float) i / steps;
                float it = 1.0f - t;
                float bx = it * it * it * x1 + 3 * it * it * t * cx1 + 3 * it * t * t * cx2 + t * t * t * x2;
                float by = it * it * it * y1 + 3 * it * it * t * cy1 + 3 * it * t * t * cy2 + t * t * t * y2;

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
            if (l2 == 0.0) {
                double dx = px - x1;
                double dy = py - y1;
                return dx * dx + dy * dy;
            }
            double t = ((px - x1) * segDx + (py - y1) * segDy) / l2;
            t = Math.max(0.0, Math.min(1.0, t));
            double projX = x1 + t * segDx;
            double projY = y1 + t * segDy;
            double dx = px - projX;
            double dy = py - projY;
            return dx * dx + dy * dy;
        }
    }
}
