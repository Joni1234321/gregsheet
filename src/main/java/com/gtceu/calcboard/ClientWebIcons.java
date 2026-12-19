package com.gtceu.calcboard;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;

public final class ClientWebIcons {
    private ClientWebIcons() {}

    /**
     * Two-tier in-memory and on-disk persistent cache for rendered icon PNGs
     * used by the local web dashboard.
     */
    public static final class DiskCache {

        private static final DiskCache INSTANCE = new DiskCache();

        private final Map<String, byte[]> memoryCache = new ConcurrentHashMap<>();
        private Path diskCacheDir;

        private DiskCache() {
            this.diskCacheDir = resolveDefaultCacheDir();
        }

        public static DiskCache getInstance() {
            return INSTANCE;
        }

        public void setCustomCacheDir(Path dir) {
            this.diskCacheDir = dir;
        }

        public Path getDiskCacheDir() {
            if (diskCacheDir == null || diskCacheDir.startsWith("build")) {
                Path realDir = resolveDefaultCacheDir();
                if (realDir != null && !realDir.startsWith("build")) {
                    this.diskCacheDir = realDir;
                }
            }
            return diskCacheDir;
        }

        public record IconResult(byte[] data, boolean isPlaceholder) {}

        public void saveRenderedIcon(String prefix, String id, String extra, byte[] data) {
            if (data == null || data.length == 0) return;
            String fileName = resolveFileName(prefix, id, extra);
            String key = prefix + ":" + (id != null ? id : "unknown") + (extra != null && !extra.isEmpty() ? ":" + extra : "");
            memoryCache.put(key, data);
            writeToDisk(fileName, data);
        }

        public void saveRenderedItemIcon(String itemId, String nbt, byte[] data) {
            if (data == null || data.length == 0) return;
            String key = resolveItemKey(itemId, nbt);
            String fileName = resolveItemFileName(itemId, nbt);
            memoryCache.put(key, data);
            writeToDisk(fileName, data);
        }

        public void saveRenderedFluidIcon(String fluidId, Integer tint, byte[] data) {
            if (data == null || data.length == 0) return;
            String key = resolveFluidKey(fluidId, tint);
            String fileName = resolveFluidFileName(fluidId, tint);
            memoryCache.put(key, data);
            writeToDisk(fileName, data);
        }

        public static boolean isValidPng(byte[] data) {
            if (data == null || data.length < 8) return false;
            return data[0] == (byte) 0x89 &&
                   data[1] == (byte) 0x50 &&
                   data[2] == (byte) 0x4E &&
                   data[3] == (byte) 0x47;
        }

        public static String resolveItemKey(String itemId, String nbt) {
            return "item:" + (itemId != null ? itemId : "unknown") + (nbt != null && !nbt.isEmpty() ? ":" + nbt : "");
        }

        public static String resolveItemFileName(String itemId, String nbt) {
            return resolveFileName("item", itemId, nbt != null ? Integer.toHexString(nbt.hashCode()) : null);
        }

        public static String resolveFluidKey(String fluidId, Integer tint) {
            return "fluid:" + (fluidId != null ? fluidId : "unknown") + (tint != null ? ":" + tint : "");
        }

        public static String resolveFluidFileName(String fluidId, Integer tint) {
            return resolveFileName("fluid", fluidId, tint != null ? Integer.toHexString(tint) : null);
        }

        public boolean isItemCached(String itemId, String nbt) {
            String key = resolveItemKey(itemId, nbt);
            if (memoryCache.containsKey(key)) return true;
            return hasDiskFile(resolveItemFileName(itemId, nbt));
        }

        public boolean isFluidCached(String fluidId, Integer tint) {
            String key = resolveFluidKey(fluidId, tint);
            if (memoryCache.containsKey(key)) return true;
            return hasDiskFile(resolveFluidFileName(fluidId, tint));
        }

        public boolean hasDiskFile(String fileName) {
            Path dir = getDiskCacheDir();
            if (dir == null) return false;
            Path file = dir.resolve(fileName);
            if (!Files.isRegularFile(file)) return false;
            try (var is = Files.newInputStream(file)) {
                byte[] header = is.readNBytes(4);
                if (header.length == 4 &&
                    header[0] == (byte) 0x89 &&
                    header[1] == (byte) 0x50 &&
                    header[2] == (byte) 0x4E &&
                    header[3] == (byte) 0x47) {
                    return true;
                }
                Files.deleteIfExists(file);
                return false;
            } catch (Throwable ignored) {
                return false;
            }
        }

        public IconResult getOrRenderItemIconResult(String itemId, String nbt) {
            String key = resolveItemKey(itemId, nbt);
            byte[] cached = memoryCache.get(key);
            if (cached != null) return new IconResult(cached, false);

            String fileName = resolveItemFileName(itemId, nbt);
            byte[] fromDisk = readFromDisk(fileName);
            if (fromDisk != null) {
                memoryCache.put(key, fromDisk);
                return new IconResult(fromDisk, false);
            }

            byte[] rendered = Renderer.renderItem(itemId, nbt);
            if (rendered != null) {
                memoryCache.put(key, rendered);
                writeToDisk(fileName, rendered);
                return new IconResult(rendered, false);
            }

            byte[] placeholder = generatePlaceholderIcon(extractInitials(itemId), 0xFF1E293B, 0xFF38BDF8);
            return new IconResult(placeholder, true);
        }

        public byte[] getOrRenderItemIcon(String itemId, String nbt) {
            return getOrRenderItemIconResult(itemId, nbt).data();
        }

        public IconResult getOrRenderFluidIconResult(String fluidId, Integer tint) {
            String key = resolveFluidKey(fluidId, tint);
            byte[] cached = memoryCache.get(key);
            if (cached != null) return new IconResult(cached, false);

            String fileName = resolveFluidFileName(fluidId, tint);
            byte[] fromDisk = readFromDisk(fileName);
            if (fromDisk != null) {
                memoryCache.put(key, fromDisk);
                return new IconResult(fromDisk, false);
            }

            byte[] rendered = Renderer.renderFluid(fluidId, tint);
            if (rendered != null) {
                memoryCache.put(key, rendered);
                writeToDisk(fileName, rendered);
                return new IconResult(rendered, false);
            }

            int bg = (tint != null && tint != 0) ? (tint | 0xFF000000) : 0xFF06B6D4;
            byte[] placeholder = generatePlaceholderIcon("~", bg, 0xFFFFFFFF);
            return new IconResult(placeholder, true);
        }

        public byte[] generatePlaceholderIcon(String label, int bgColor, int fgColor) {
            BufferedImage image = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2d = image.createGraphics();
            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            g2d.setColor(new Color(bgColor, true));
            g2d.fillRoundRect(2, 2, 28, 28, 6, 6);

            g2d.setColor(new Color(fgColor, true));
            g2d.drawRoundRect(2, 2, 28, 28, 6, 6);

            Font font = new Font(Font.SANS_SERIF, Font.BOLD, label.length() > 2 ? 10 : 13);
            g2d.setFont(font);
            FontMetrics fm = g2d.getFontMetrics();
            int tx = (32 - fm.stringWidth(label)) / 2;
            int ty = (32 - fm.getHeight()) / 2 + fm.getAscent();
            g2d.drawString(label, tx, ty);
            g2d.dispose();

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            try {
                ImageIO.write(image, "PNG", baos);
            } catch (IOException e) {
                return new byte[0];
            }
            return baos.toByteArray();
        }

        private Path resolveDefaultCacheDir() {
            try {
                Minecraft mc = Minecraft.getInstance();
                if (mc != null && mc.gameDirectory != null) {
                    return mc.gameDirectory.toPath().resolve("calcboard_cache").resolve("icons_v2");
                }
            } catch (Throwable ignored) {}
            return Path.of("build", "calcboard_cache", "icons_v2");
        }

        public static String resolveFileName(String prefix, String id, String extra) {
            String sanitizedId = id != null ? id.replaceAll("[^a-zA-Z0-9._-]", "_") : "unknown";
            String extraPart = (extra != null && !extra.isEmpty()) ? "_" + extra.replaceAll("[^a-zA-Z0-9._-]", "_") : "";
            return prefix + "_" + sanitizedId + extraPart + ".png";
        }

        private byte[] readFromDisk(String fileName) {
            Path dir = getDiskCacheDir();
            if (dir == null) return null;
            try {
                Path file = dir.resolve(fileName);
                if (Files.isRegularFile(file)) {
                    byte[] bytes = Files.readAllBytes(file);
                    if (!isValidPng(bytes)) {
                        Files.deleteIfExists(file);
                        return null;
                    }
                    return bytes;
                }
            } catch (Throwable ignored) {}
            return null;
        }

        private void writeToDisk(String fileName, byte[] data) {
            Path dir = getDiskCacheDir();
            if (dir == null || data == null || data.length == 0) return;
            try {
                Files.createDirectories(dir);
                Path file = dir.resolve(fileName);
                Files.write(file, data);
            } catch (Throwable ignored) {}
        }

        private String extractInitials(String id) {
            if (id == null || id.isEmpty()) return "?";
            String name = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
            String[] words = name.split("_");
            if (words.length >= 2) {
                return (words[0].substring(0, 1) + words[1].substring(0, 1)).toUpperCase();
            }
            return name.length() >= 2 ? name.substring(0, 2).toUpperCase() : name.toUpperCase();
        }

        public void clear() {
            memoryCache.clear();
            clearDiskFiles();
        }

        private void clearDiskFiles() {
            Path dir = getDiskCacheDir();
            if (dir == null || !Files.exists(dir)) return;
            try (var stream = Files.list(dir)) {
                for (Path path : stream.toList()) {
                    if (Files.isRegularFile(path)) {
                        Files.deleteIfExists(path);
                    }
                }
            } catch (Throwable ignored) {}
        }
    }

    /**
     * Background queue and processor that prewarms and caches item, fluid, and machine
     * icons into disk cache without stalling the main client render thread.
     */
    public static final class Prewarmer {

        public record PrewarmRequest(String type, String id, String extra, Integer tint) {
            public static PrewarmRequest item(String id, String nbt) {
                return new PrewarmRequest("item", id, nbt, null);
            }

            public static PrewarmRequest fluid(String id, Integer tint) {
                return new PrewarmRequest("fluid", id, null, tint);
            }

            public String deduplicationKey() {
                return type + ":" + (id != null ? id : "") + ":" + (extra != null ? extra : "") + ":" + (tint != null ? tint : "");
            }
        }

        private static final Prewarmer INSTANCE = new Prewarmer();
        private static final int MAX_PER_TICK = 2;
        private static volatile boolean forceEnabledForTesting = false;

        private final Queue<PrewarmRequest> queue = new ConcurrentLinkedQueue<>();
        private final Set<String> queuedKeys = ConcurrentHashMap.newKeySet();
        private final Set<String> failedKeys = ConcurrentHashMap.newKeySet();

        private Prewarmer() {}

        public static Prewarmer getInstance() {
            return INSTANCE;
        }

        public static void setForceEnabledForTesting(boolean enabled) {
            forceEnabledForTesting = enabled;
        }

        private static boolean isEnabled() {
            return forceEnabledForTesting || ClientWeb.getInstance().isRunning();
        }

        public void enqueue(ApiModelGraph graph) {
            if (graph == null || !isEnabled()) return;
            com.gtceu.calcboard.CalcBoard.LOGGER.info("[Prewarmer] Enqueueing graph with {} nodes", graph.getNodes().size());
            for (ApiModelNode node : graph.getNodes()) {
                enqueue(node);
            }
        }

        public void enqueue(ApiModelNode node) {
            if (node == null || !isEnabled()) return;
            String machineId = resolveMachineId(node);
            if (!machineId.isEmpty()) {
                enqueueItem(machineId, null);
            }
            if (node.getMachineIcon() != null) {
                enqueueItem(node.getMachineIcon().toString(), null);
            }
            for (ApiModelRecipe.Stack in : node.getInputs()) {
                enqueueIngredient(in);
            }
            for (ApiModelRecipe.Stack out : node.getOutputs()) {
                enqueueIngredient(out);
            }
        }

        private static String resolveMachineId(ApiModelNode node) {
            if (node.getMachineIcon() != null) return node.getMachineIcon().toString();
            if (node.getAvailableWorkstations() != null && !node.getAvailableWorkstations().isEmpty()) {
                return node.getAvailableWorkstations().get(0).toString();
            }
            if (node.getRecipeCategoryId() != null) return node.getRecipeCategoryId().toString();
            return "";
        }

        public void enqueueIngredient(ApiModelRecipe.Stack stack) {
            if (stack == null || stack.getId() == null) return;
            String idStr = stack.getId().toString();
            if (stack.isFluid()) {
                enqueueFluid(idStr, null);
            } else {
                enqueueItem(idStr, null);
            }
        }

        public void enqueueItem(String itemId, String nbt) {
            if (itemId == null || itemId.isBlank() || !isEnabled()) return;
            PrewarmRequest req = PrewarmRequest.item(itemId, nbt);
            if (failedKeys.contains(req.deduplicationKey())) return;
            if (DiskCache.getInstance().isItemCached(itemId, nbt)) return;

            if (queuedKeys.add(req.deduplicationKey())) {
                queue.offer(req);
            }
        }

        public void enqueueFluid(String fluidId, Integer tint) {
            if (fluidId == null || fluidId.isBlank() || !isEnabled()) return;
            PrewarmRequest req = PrewarmRequest.fluid(fluidId, tint);
            if (failedKeys.contains(req.deduplicationKey())) return;
            if (DiskCache.getInstance().isFluidCached(fluidId, tint)) return;

            if (queuedKeys.add(req.deduplicationKey())) {
                queue.offer(req);
            }
        }

        public void tick() {
            if (!ClientWeb.getInstance().isRunning()) {
                if (!queue.isEmpty()) {
                    clear();
                }
                return;
            }
            if (queue.isEmpty() || !Renderer.isClientRenderAvailable()) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.level == null || mc.player == null) return;

            int processed = 0;
            int checked = 0;
            while (processed < MAX_PER_TICK && !queue.isEmpty() && checked < 50) {
                PrewarmRequest req = queue.poll();
                if (req == null) break;
                queuedKeys.remove(req.deduplicationKey());
                checked++;

                if (isAlreadyCached(req)) continue;

                processed++;
                NativeImage image = renderRequest(mc, req);
                if (image != null) {
                    com.gtceu.calcboard.CalcBoard.LOGGER.info("[Prewarmer] Rendered {}, dispatching async compression", req.deduplicationKey());
                    dispatchAsyncCompression(req, image);
                } else {
                    com.gtceu.calcboard.CalcBoard.LOGGER.warn("[Prewarmer] Render failed (null image) for {}", req.deduplicationKey());
                    failedKeys.add(req.deduplicationKey());
                }
            }
        }

        private boolean isAlreadyCached(PrewarmRequest req) {
            if ("item".equals(req.type())) {
                return DiskCache.getInstance().isItemCached(req.id(), req.extra());
            }
            return DiskCache.getInstance().isFluidCached(req.id(), req.tint());
        }

        private NativeImage renderRequest(Minecraft mc, PrewarmRequest req) {
            if ("item".equals(req.type())) {
                return Renderer.renderItemImageDirect(mc, req.id(), req.extra());
            } else if ("fluid".equals(req.type())) {
                return Renderer.renderFluidImageDirect(mc, req.id(), req.tint());
            }
            return null;
        }

        private void dispatchAsyncCompression(PrewarmRequest req, NativeImage image) {
            try {
                Util.ioPool().execute(() -> {
                    try (image) {
                        byte[] bytes = image.asByteArray();
                        if (bytes != null && bytes.length > 0) {
                            if ("item".equals(req.type())) {
                                DiskCache.getInstance().saveRenderedItemIcon(req.id(), req.extra(), bytes);
                            } else {
                                DiskCache.getInstance().saveRenderedFluidIcon(req.id(), req.tint(), bytes);
                            }
                        }
                    } catch (Throwable ignored) {}
                });
            } catch (Throwable t) {
                try {
                    image.close();
                } catch (Throwable ignored) {}
            }
        }

        public int getQueueSize() {
            return queue.size();
        }

        public void clear() {
            queue.clear();
            queuedKeys.clear();
            failedKeys.clear();
        }
    }

    /**
     * Off-screen framebuffer renderer that renders item, fluid, and machine textures
     * into 32x32 PNG byte streams for the web dashboard.
     */
    public static final class Renderer {

        private Renderer() {}

        public static boolean isClientRenderAvailable() {
            try {
                Minecraft mc = Minecraft.getInstance();
                if (mc == null) {
                    return false;
                }
                if (mc.level == null) {
                    return false;
                }
                if (mc.getItemRenderer() == null) {
                    return false;
                }
                return true;
            } catch (Throwable t) {
                return false;
            }
        }

        public static byte[] renderItem(String itemId, String nbt) {
            if (!isClientRenderAvailable()) return null;
            Minecraft mc = Minecraft.getInstance();
            if (RenderSystem.isOnRenderThread()) {
                return renderItemDirect(mc, itemId, nbt);
            }
            CompletableFuture<byte[]> future = new CompletableFuture<>();
            mc.execute(() -> {
                try {
                    future.complete(renderItemDirect(mc, itemId, nbt));
                } catch (Throwable t) {
                    com.gtceu.calcboard.CalcBoard.LOGGER.error("[IconRenderer] mc.execute failed for item: " + itemId, t);
                    future.complete(null);
                }
            });
            try {
                return future.get(5000, TimeUnit.MILLISECONDS);
            } catch (Throwable t) {
                com.gtceu.calcboard.CalcBoard.LOGGER.error("[IconRenderer] future.get timed out or failed for item: " + itemId, t);
                return null;
            }
        }

        public static byte[] renderFluid(String fluidId, Integer tint) {
            if (!isClientRenderAvailable()) return null;
            Minecraft mc = Minecraft.getInstance();
            if (RenderSystem.isOnRenderThread()) {
                return renderFluidDirect(mc, fluidId, tint);
            }
            CompletableFuture<byte[]> future = new CompletableFuture<>();
            mc.execute(() -> {
                try {
                    future.complete(renderFluidDirect(mc, fluidId, tint));
                } catch (Throwable t) {
                    future.complete(null);
                }
            });
            try {
                return future.get(5000, TimeUnit.MILLISECONDS);
            } catch (Throwable t) {
                return null;
            }
        }

        private static TextureTarget sharedTarget;

        private static TextureTarget getOrCreateSharedTarget() {
            if (sharedTarget == null) {
                sharedTarget = new TextureTarget(32, 32, true, Minecraft.ON_OSX);
            }
            return sharedTarget;
        }

        public static void releaseSharedTarget() {
            if (RenderSystem.isOnRenderThread()) {
                destroySharedTargetNow();
            } else {
                Minecraft mc = Minecraft.getInstance();
                if (mc != null) {
                    mc.execute(Renderer::destroySharedTargetNow);
                }
            }
        }

        private static void destroySharedTargetNow() {
            if (sharedTarget != null) {
                sharedTarget.destroyBuffers();
                sharedTarget = null;
            }
        }

        public static NativeImage renderItemImageDirect(Minecraft mc, String itemId, String nbt) {
            try {
                ItemStack stack = resolveItemStack(itemId, nbt);
                if (stack == null || stack.isEmpty()) {
                    com.gtceu.calcboard.CalcBoard.LOGGER.warn("[IconRenderer] resolveItemStack returned empty/null for: " + itemId);
                    return null;
                }
                return renderItemImageInternal(mc, itemId, stack);
            } catch (Throwable t) {
                com.gtceu.calcboard.CalcBoard.LOGGER.error("[IconRenderer] renderItemImageDirect exception for: " + itemId, t);
                return null;
            }
        }

        private static NativeImage renderItemImageInternal(Minecraft mc, String itemId, ItemStack stack) {

            int[] viewport = new int[4];
            org.lwjgl.opengl.GL11.glGetIntegerv(org.lwjgl.opengl.GL11.GL_VIEWPORT, viewport);
            int drawTarget = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            int readTarget = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER_BINDING);
            boolean blend = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_BLEND);
            int srcRgb = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL14.GL_BLEND_SRC_RGB);
            int dstRgb = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL14.GL_BLEND_DST_RGB);
            int srcAlpha = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL14.GL_BLEND_SRC_ALPHA);
            int dstAlpha = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL14.GL_BLEND_DST_ALPHA);
            boolean scissor = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_SCISSOR_TEST);
            int[] scissorBox = new int[4];
            if (scissor) {
                org.lwjgl.opengl.GL11.glGetIntegerv(org.lwjgl.opengl.GL11.GL_SCISSOR_BOX, scissorBox);
            }
            boolean depth = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_DEPTH_TEST);
            int depthFunction = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11.GL_DEPTH_FUNC);
            boolean depthWrite = org.lwjgl.opengl.GL11.glGetBoolean(org.lwjgl.opengl.GL11.GL_DEPTH_WRITEMASK);
            float[] shaderColor = RenderSystem.getShaderColor().clone();
            Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
            VertexSorting sorting = RenderSystem.getVertexSorting();
            var modelView = RenderSystem.getModelViewStack();

            RenderSystem.disableScissor();

            TextureTarget target = getOrCreateSharedTarget();
            target.setClearColor(0.0f, 0.0f, 0.0f, 0.0f);
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);

            GuiGraphics graphics = null;
            modelView.pushPose();
            try {
                RenderSystem.viewport(0, 0, 32, 32);
                modelView.setIdentity();
                modelView.translate(0, 0, -11000);
                RenderSystem.applyModelViewMatrix();
                RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, 32, 32, 0, 1000, 21000), VertexSorting.ORTHOGRAPHIC_Z);
                RenderSystem.setShaderColor(1, 1, 1, 1);
                RenderSystem.depthMask(true);
                RenderSystem.enableDepthTest();
                RenderSystem.depthFunc(org.lwjgl.opengl.GL11.GL_LEQUAL);
                com.mojang.blaze3d.platform.Lighting.setupFor3DItems();

                graphics = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
                graphics.pose().scale(2.0f, 2.0f, 1.0f);
                ClientRender.Ingredients.renderItemStack(graphics, stack, 0, 0);
                graphics.flush();

                return net.minecraft.client.Screenshot.takeScreenshot(target);
            } catch (Throwable t) {
                com.gtceu.calcboard.CalcBoard.LOGGER.error("Renderer failed to render item: " + itemId, t);
                return null;
            } finally {
                try {
                    if (graphics != null) {
                        graphics.flush();
                    }
                } finally {
                    com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER, drawTarget);
                    com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER, readTarget);
                    RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
                    modelView.popPose();
                    RenderSystem.applyModelViewMatrix();
                    RenderSystem.setProjectionMatrix(projection, sorting);
                    RenderSystem.setShaderColor(shaderColor[0], shaderColor[1], shaderColor[2], shaderColor[3]);
                    RenderSystem.depthFunc(depthFunction);
                    RenderSystem.depthMask(depthWrite);
                    RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
                    if (blend) {
                        RenderSystem.enableBlend();
                    } else {
                        RenderSystem.disableBlend();
                    }
                    if (depth) {
                        RenderSystem.enableDepthTest();
                    } else {
                        RenderSystem.disableDepthTest();
                    }
                    if (scissor) {
                        RenderSystem.enableScissor(scissorBox[0], scissorBox[1], scissorBox[2], scissorBox[3]);
                    } else {
                        RenderSystem.disableScissor();
                    }
                    com.mojang.blaze3d.platform.Lighting.setupForFlatItems();
                }
            }
        }

        public static NativeImage renderFluidImageDirect(Minecraft mc, String fluidId, Integer tint) {
            if (fluidId == null || fluidId.isBlank()) return null;
            ResourceLocation id = ResourceLocation.tryParse(fluidId);
            if (id == null) return null;

            int[] viewport = new int[4];
            org.lwjgl.opengl.GL11.glGetIntegerv(org.lwjgl.opengl.GL11.GL_VIEWPORT, viewport);
            int drawTarget = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            int readTarget = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER_BINDING);
            boolean blend = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_BLEND);
            int srcRgb = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL14.GL_BLEND_SRC_RGB);
            int dstRgb = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL14.GL_BLEND_DST_RGB);
            int srcAlpha = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL14.GL_BLEND_SRC_ALPHA);
            int dstAlpha = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL14.GL_BLEND_DST_ALPHA);
            boolean scissor = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_SCISSOR_TEST);
            int[] scissorBox = new int[4];
            if (scissor) {
                org.lwjgl.opengl.GL11.glGetIntegerv(org.lwjgl.opengl.GL11.GL_SCISSOR_BOX, scissorBox);
            }
            boolean depth = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_DEPTH_TEST);
            int depthFunction = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11.GL_DEPTH_FUNC);
            boolean depthWrite = org.lwjgl.opengl.GL11.glGetBoolean(org.lwjgl.opengl.GL11.GL_DEPTH_WRITEMASK);
            float[] shaderColor = RenderSystem.getShaderColor().clone();
            Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
            VertexSorting sorting = RenderSystem.getVertexSorting();
            var modelView = RenderSystem.getModelViewStack();

            RenderSystem.disableScissor();

            TextureTarget target = getOrCreateSharedTarget();
            target.setClearColor(0.0f, 0.0f, 0.0f, 0.0f);
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);

            GuiGraphics graphics = null;
            modelView.pushPose();
            try {
                RenderSystem.viewport(0, 0, 32, 32);
                modelView.setIdentity();
                modelView.translate(0, 0, -11000);
                RenderSystem.applyModelViewMatrix();
                RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, 32, 32, 0, 1000, 21000), VertexSorting.ORTHOGRAPHIC_Z);
                RenderSystem.setShaderColor(1, 1, 1, 1);
                RenderSystem.depthMask(true);
                RenderSystem.enableDepthTest();
                RenderSystem.depthFunc(org.lwjgl.opengl.GL11.GL_LEQUAL);

                graphics = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
                graphics.pose().scale(2.0f, 2.0f, 1.0f);
                boolean rendered = ClientRender.Ingredients.renderFluid(graphics, id, 0, 0);
                graphics.flush();

                if (rendered) {
                    return net.minecraft.client.Screenshot.takeScreenshot(target);
                }
                return null;
            } catch (Throwable t) {
                com.gtceu.calcboard.CalcBoard.LOGGER.error("Renderer failed to render fluid: " + fluidId, t);
                return null;
            } finally {
                try {
                    if (graphics != null) {
                        graphics.flush();
                    }
                } finally {
                    com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER, drawTarget);
                    com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER, readTarget);
                    RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
                    modelView.popPose();
                    RenderSystem.applyModelViewMatrix();
                    RenderSystem.setProjectionMatrix(projection, sorting);
                    RenderSystem.setShaderColor(shaderColor[0], shaderColor[1], shaderColor[2], shaderColor[3]);
                    RenderSystem.depthFunc(depthFunction);
                    RenderSystem.depthMask(depthWrite);
                    RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
                    if (blend) {
                        RenderSystem.enableBlend();
                    } else {
                        RenderSystem.disableBlend();
                    }
                    if (depth) {
                        RenderSystem.enableDepthTest();
                    } else {
                        RenderSystem.disableDepthTest();
                    }
                    if (scissor) {
                        RenderSystem.enableScissor(scissorBox[0], scissorBox[1], scissorBox[2], scissorBox[3]);
                    } else {
                        RenderSystem.disableScissor();
                    }
                }
            }
        }

        private static byte[] renderItemDirect(Minecraft mc, String itemId, String nbt) {
            NativeImage image = renderItemImageDirect(mc, itemId, nbt);
            if (image == null) {
                com.gtceu.calcboard.CalcBoard.LOGGER.warn("[IconRenderer] renderItemDirect: image is null for: " + itemId);
                return null;
            }
            try (image) {
                byte[] bytes = image.asByteArray();
                com.gtceu.calcboard.CalcBoard.LOGGER.info("[IconRenderer] Successfully rendered item: " + itemId + " (" + bytes.length + " bytes)");
                return bytes;
            } catch (Throwable t) {
                com.gtceu.calcboard.CalcBoard.LOGGER.error("[IconRenderer] image.asByteArray failed for item: " + itemId, t);
                return null;
            }
        }

        private static byte[] renderFluidDirect(Minecraft mc, String fluidId, Integer tint) {
            NativeImage image = renderFluidImageDirect(mc, fluidId, tint);
            if (image == null) {
                com.gtceu.calcboard.CalcBoard.LOGGER.warn("[IconRenderer] renderFluidDirect: image is null for: " + fluidId);
                return null;
            }
            try (image) {
                byte[] bytes = image.asByteArray();
                com.gtceu.calcboard.CalcBoard.LOGGER.info("[IconRenderer] Successfully rendered fluid: " + fluidId + " (" + bytes.length + " bytes)");
                return bytes;
            } catch (Throwable t) {
                com.gtceu.calcboard.CalcBoard.LOGGER.error("[IconRenderer] image.asByteArray failed for fluid: " + fluidId, t);
                return null;
            }
        }

        private static ItemStack resolveItemStack(String itemId, String nbt) {
            if (itemId == null || itemId.isBlank()) return null;
            if ("create:stress_units".equals(itemId) || "create:stress".equals(itemId)) {
                var cogItem = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("create:cogwheel"));
                if (cogItem != null && cogItem != Items.AIR) {
                    return new ItemStack(cogItem);
                }
            }
            ResourceLocation id = ResourceLocation.tryParse(itemId);
            if (id == null) return null;
            var item = ForgeRegistries.ITEMS.getValue(id);
            if ((item == null || item == Items.AIR) && ForgeRegistries.BLOCKS != null) {
                var block = ForgeRegistries.BLOCKS.getValue(id);
                if (block != null && block.asItem() != Items.AIR) {
                    item = block.asItem();
                }
            }
            if (item == null || item == Items.AIR) return null;
            ItemStack stack = new ItemStack(item);
            if (nbt != null && !nbt.isEmpty()) {
                try {
                    stack.setTag(net.minecraft.nbt.TagParser.parseTag(nbt));
                } catch (Throwable ignored) {}
            }
            return stack;
        }
    }
}
