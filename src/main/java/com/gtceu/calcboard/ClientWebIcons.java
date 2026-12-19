package com.gtceu.calcboard;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Lighting;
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
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javax.imageio.ImageIO;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

/** Item and fluid icons for the web dashboard, as 32x32 PNGs. */
public final class ClientWebIcons {
    private ClientWebIcons() {}

    /** Icon PNGs kept in memory and in a folder on disk. */
    public static final class DiskCache {

        private static final DiskCache INSTANCE = new DiskCache();

        private final Map<String, byte[]> memoryCache = new ConcurrentHashMap<>();
        private Path diskCacheDir = defaultCacheDir();

        private DiskCache() {}

        public static DiskCache getInstance() {
            return INSTANCE;
        }

        public record IconResult(byte[] data, boolean isPlaceholder) {}

        /** Before the game is ready the folder is a stand-in under "build"; switch once the game folder is known. */
        private Path cacheDir() {
            if (diskCacheDir.startsWith("build")) {
                Path realDir = defaultCacheDir();
                if (!realDir.startsWith("build")) diskCacheDir = realDir;
            }
            return diskCacheDir;
        }

        private static Path defaultCacheDir() {
            try {
                Minecraft mc = Minecraft.getInstance();
                if (mc != null && mc.gameDirectory != null) {
                    return mc.gameDirectory.toPath().resolve("calcboard_cache").resolve("icons_v2");
                }
            } catch (Throwable ignored) {}
            return Path.of("build", "calcboard_cache", "icons_v2");
        }

        private static boolean isPng(byte[] data) {
            return data != null && data.length >= 4 && data[0] == (byte) 0x89 && data[1] == 0x50 && data[2] == 0x4E && data[3] == 0x47;
        }

        static String itemKey(String itemId, String nbt) {
            return "item:" + (itemId != null ? itemId : "unknown") + (nbt != null && !nbt.isEmpty() ? ":" + nbt : "");
        }

        static String itemFile(String itemId, String nbt) {
            return fileName("item", itemId, nbt != null ? Integer.toHexString(nbt.hashCode()) : null);
        }

        static String fluidKey(String fluidId, Integer tint) {
            return "fluid:" + (fluidId != null ? fluidId : "unknown") + (tint != null ? ":" + tint : "");
        }

        static String fluidFile(String fluidId, Integer tint) {
            return fileName("fluid", fluidId, tint != null ? Integer.toHexString(tint) : null);
        }

        private static String fileName(String prefix, String id, String extra) {
            String sanitizedId = id != null ? id.replaceAll("[^a-zA-Z0-9._-]", "_") : "unknown";
            String extraPart = extra != null && !extra.isEmpty() ? "_" + extra.replaceAll("[^a-zA-Z0-9._-]", "_") : "";
            return prefix + "_" + sanitizedId + extraPart + ".png";
        }

        void save(String key, String fileName, byte[] data) {
            if (data == null || data.length == 0) return;
            memoryCache.put(key, data);
            writeToDisk(fileName, data);
        }

        /** True if the icon is in memory or a valid PNG is on disk. A broken file is deleted. */
        boolean isCached(String key, String fileName) {
            if (memoryCache.containsKey(key)) return true;
            Path file = cacheDir().resolve(fileName);
            if (!Files.isRegularFile(file)) return false;
            try (var is = Files.newInputStream(file)) {
                if (isPng(is.readNBytes(4))) return true;
                Files.deleteIfExists(file);
            } catch (Throwable ignored) {}
            return false;
        }

        public IconResult getOrRenderItemIconResult(String itemId, String nbt) {
            return getOrRender(itemKey(itemId, nbt), itemFile(itemId, nbt), () -> Renderer.renderItem(itemId, nbt),
                    () -> placeholderIcon(initials(itemId), 0xFF1E293B, 0xFF38BDF8));
        }

        public IconResult getOrRenderFluidIconResult(String fluidId, Integer tint) {
            return getOrRender(fluidKey(fluidId, tint), fluidFile(fluidId, tint), () -> Renderer.renderFluid(fluidId, tint),
                    () -> placeholderIcon("~", tint != null && tint != 0 ? tint | 0xFF000000 : 0xFF06B6D4, 0xFFFFFFFF));
        }

        private IconResult getOrRender(String key, String fileName, Supplier<byte[]> render, Supplier<byte[]> placeholder) {
            byte[] data = memoryCache.get(key);
            if (data == null) {
                data = readFromDisk(fileName);
                if (data != null) {
                    memoryCache.put(key, data);
                } else {
                    data = render.get();
                    if (data == null) return new IconResult(placeholder.get(), true);
                    memoryCache.put(key, data);
                    writeToDisk(fileName, data);
                }
            }
            return new IconResult(data, false);
        }

        private static byte[] placeholderIcon(String label, int bgColor, int fgColor) {
            BufferedImage image = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2d = image.createGraphics();
            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2d.setColor(new Color(bgColor, true));
            g2d.fillRoundRect(2, 2, 28, 28, 6, 6);
            g2d.setColor(new Color(fgColor, true));
            g2d.drawRoundRect(2, 2, 28, 28, 6, 6);
            g2d.setFont(new Font(Font.SANS_SERIF, Font.BOLD, label.length() > 2 ? 10 : 13));
            FontMetrics fm = g2d.getFontMetrics();
            g2d.drawString(label, (32 - fm.stringWidth(label)) / 2, (32 - fm.getHeight()) / 2 + fm.getAscent());
            g2d.dispose();

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            try {
                ImageIO.write(image, "PNG", baos);
            } catch (IOException e) {
                return new byte[0];
            }
            return baos.toByteArray();
        }

        private byte[] readFromDisk(String fileName) {
            try {
                Path file = cacheDir().resolve(fileName);
                if (Files.isRegularFile(file)) {
                    byte[] bytes = Files.readAllBytes(file);
                    if (bytes.length >= 8 && isPng(bytes)) return bytes;
                    Files.deleteIfExists(file);
                }
            } catch (Throwable ignored) {}
            return null;
        }

        private void writeToDisk(String fileName, byte[] data) {
            if (data.length == 0) return;
            try {
                Path dir = cacheDir();
                Files.createDirectories(dir);
                Files.write(dir.resolve(fileName), data);
            } catch (Throwable ignored) {}
        }

        private static String initials(String id) {
            if (id == null || id.isEmpty()) return "?";
            String name = id.substring(id.indexOf(':') + 1);
            String[] words = name.split("_");
            if (words.length >= 2) return (words[0].substring(0, 1) + words[1].substring(0, 1)).toUpperCase();
            return (name.length() >= 2 ? name.substring(0, 2) : name).toUpperCase();
        }
    }

    /** Renders icons the web page will need a few per tick, so the game does not stall. */
    public static final class Prewarmer {

        private record Request(String id, Integer tint, boolean fluid) {
            String key() {
                return fluid ? DiskCache.fluidKey(id, tint) : DiskCache.itemKey(id, null);
            }

            String file() {
                return fluid ? DiskCache.fluidFile(id, tint) : DiskCache.itemFile(id, null);
            }
        }

        private static final Prewarmer INSTANCE = new Prewarmer();

        private final Queue<Request> queue = new ConcurrentLinkedQueue<>();
        private final Set<String> queuedKeys = ConcurrentHashMap.newKeySet();
        private final Set<String> failedKeys = ConcurrentHashMap.newKeySet();

        private Prewarmer() {}

        public static Prewarmer getInstance() {
            return INSTANCE;
        }

        public void enqueue(CoreModelGraph graph) {
            if (graph == null || !ClientWeb.getInstance().isRunning()) return;
            for (CoreModelNode node : graph.getNodes()) enqueue(node);
        }

        public void enqueue(CoreModelNode node) {
            if (node == null || !ClientWeb.getInstance().isRunning()) return;
            enqueue(ClientWebJson.machineId(node), false);
            for (CoreModelRecipe.Stack stack : node.getInputs()) enqueue(stack);
            for (CoreModelRecipe.Stack stack : node.getOutputs()) enqueue(stack);
        }

        private void enqueue(CoreModelRecipe.Stack stack) {
            if (stack != null && stack.getId() != null) enqueue(stack.getId().toString(), stack.isFluid());
        }

        private void enqueue(String id, boolean fluid) {
            if (id.isBlank()) return;
            Request req = new Request(id, null, fluid);
            String key = req.key();
            if (failedKeys.contains(key) || DiskCache.getInstance().isCached(key, req.file())) return;
            if (queuedKeys.add(key)) queue.offer(req);
        }

        public void tick() {
            if (!ClientWeb.getInstance().isRunning()) {
                if (!queue.isEmpty()) clear();
                return;
            }
            if (queue.isEmpty() || !Renderer.isClientRenderAvailable()) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null) return;

            int processed = 0;
            for (int checked = 0; processed < 2 && checked < 50; checked++) {
                Request req = queue.poll();
                if (req == null) break;
                String key = req.key();
                queuedKeys.remove(key);
                if (DiskCache.getInstance().isCached(key, req.file())) continue;

                processed++;
                NativeImage image = req.fluid() ? Renderer.renderFluidImageDirect(mc, req.id(), req.tint())
                        : Renderer.renderItemImageDirect(mc, req.id(), null);
                if (image == null) {
                    CalcBoard.LOGGER.warn("[Prewarmer] Render failed (null image) for {}", key);
                    failedKeys.add(key);
                    continue;
                }
                try {
                    // PNG compression is slow, so it runs off the game thread.
                    Util.ioPool().execute(() -> {
                        try (image) {
                            DiskCache.getInstance().save(key, req.file(), image.asByteArray());
                        } catch (Throwable ignored) {}
                    });
                } catch (Throwable t) {
                    image.close();
                }
            }
        }

        public void clear() {
            queue.clear();
            queuedKeys.clear();
            failedKeys.clear();
        }
    }

    /** Draws an item or fluid into a small off-screen buffer and reads it back as an image. */
    public static final class Renderer {

        private static TextureTarget sharedTarget;

        private Renderer() {}

        public static boolean isClientRenderAvailable() {
            try {
                Minecraft mc = Minecraft.getInstance();
                return mc != null && mc.level != null && mc.getItemRenderer() != null;
            } catch (Throwable t) {
                return false;
            }
        }

        public static byte[] renderItem(String itemId, String nbt) {
            return renderOnGameThread(mc -> toPng(renderItemImageDirect(mc, itemId, nbt), "item: " + itemId), "item: " + itemId);
        }

        public static byte[] renderFluid(String fluidId, Integer tint) {
            return renderOnGameThread(mc -> toPng(renderFluidImageDirect(mc, fluidId, tint), "fluid: " + fluidId), "fluid: " + fluidId);
        }

        private static byte[] renderOnGameThread(Function<Minecraft, byte[]> render, String what) {
            if (!isClientRenderAvailable()) return null;
            Minecraft mc = Minecraft.getInstance();
            if (RenderSystem.isOnRenderThread()) return render.apply(mc);
            CompletableFuture<byte[]> future = new CompletableFuture<>();
            mc.execute(() -> {
                try {
                    future.complete(render.apply(mc));
                } catch (Throwable t) {
                    CalcBoard.LOGGER.error("[IconRenderer] mc.execute failed for " + what, t);
                    future.complete(null);
                }
            });
            try {
                return future.get(5000, TimeUnit.MILLISECONDS);
            } catch (Throwable t) {
                CalcBoard.LOGGER.error("[IconRenderer] future.get timed out or failed for " + what, t);
                return null;
            }
        }

        private static byte[] toPng(NativeImage image, String what) {
            if (image == null) {
                CalcBoard.LOGGER.warn("[IconRenderer] image is null for " + what);
                return null;
            }
            try (image) {
                return image.asByteArray();
            } catch (Throwable t) {
                CalcBoard.LOGGER.error("[IconRenderer] image.asByteArray failed for " + what, t);
                return null;
            }
        }

        public static void releaseSharedTarget() {
            if (RenderSystem.isOnRenderThread()) {
                destroySharedTargetNow();
            } else {
                Minecraft mc = Minecraft.getInstance();
                if (mc != null) mc.execute(Renderer::destroySharedTargetNow);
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
                    CalcBoard.LOGGER.warn("[IconRenderer] resolveItemStack returned empty/null for: " + itemId);
                    return null;
                }
                return renderOffscreen(mc, "item: " + itemId, true, g -> {
                    ClientRender.Ingredients.renderItemStack(g, stack, 0, 0);
                    return true;
                });
            } catch (Throwable t) {
                CalcBoard.LOGGER.error("[IconRenderer] renderItemImageDirect exception for: " + itemId, t);
                return null;
            }
        }

        public static NativeImage renderFluidImageDirect(Minecraft mc, String fluidId, Integer tint) {
            if (fluidId == null || fluidId.isBlank()) return null;
            ResourceLocation id = ResourceLocation.tryParse(fluidId);
            if (id == null) return null;
            return renderOffscreen(mc, "fluid: " + fluidId, false, g -> ClientRender.Ingredients.renderFluid(g, id, 0, 0));
        }

        /** Draws at 2x into the shared 32x32 buffer, then puts every bit of GL state back as it was. */
        private static NativeImage renderOffscreen(Minecraft mc, String what, boolean itemLighting, Predicate<GuiGraphics> draw) {
            int[] viewport = new int[4];
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
            int drawTarget = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            int readTarget = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
            int srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
            int dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
            int srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
            int dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
            boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
            int[] scissorBox = new int[4];
            if (scissor) GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, scissorBox);
            boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
            int depthFunction = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
            boolean depthWrite = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
            float[] shaderColor = RenderSystem.getShaderColor().clone();
            Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
            VertexSorting sorting = RenderSystem.getVertexSorting();
            var modelView = RenderSystem.getModelViewStack();

            RenderSystem.disableScissor();

            if (sharedTarget == null) sharedTarget = new TextureTarget(32, 32, true, Minecraft.ON_OSX);
            TextureTarget target = sharedTarget;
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
                RenderSystem.depthFunc(GL11.GL_LEQUAL);
                if (itemLighting) Lighting.setupFor3DItems();

                graphics = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
                graphics.pose().scale(2.0f, 2.0f, 1.0f);
                boolean drawn = draw.test(graphics);
                graphics.flush();
                return drawn ? net.minecraft.client.Screenshot.takeScreenshot(target) : null;
            } catch (Throwable t) {
                CalcBoard.LOGGER.error("Renderer failed to render " + what, t);
                return null;
            } finally {
                try {
                    if (graphics != null) graphics.flush();
                } finally {
                    GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawTarget);
                    GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readTarget);
                    RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
                    modelView.popPose();
                    RenderSystem.applyModelViewMatrix();
                    RenderSystem.setProjectionMatrix(projection, sorting);
                    RenderSystem.setShaderColor(shaderColor[0], shaderColor[1], shaderColor[2], shaderColor[3]);
                    RenderSystem.depthFunc(depthFunction);
                    RenderSystem.depthMask(depthWrite);
                    RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
                    if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
                    if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
                    if (scissor) RenderSystem.enableScissor(scissorBox[0], scissorBox[1], scissorBox[2], scissorBox[3]);
                    else RenderSystem.disableScissor();
                    if (itemLighting) Lighting.setupForFlatItems();
                }
            }
        }

        private static ItemStack resolveItemStack(String itemId, String nbt) {
            if (itemId == null || itemId.isBlank()) return null;
            if ("create:stress_units".equals(itemId) || "create:stress".equals(itemId)) {
                var cogItem = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("create:cogwheel"));
                if (cogItem != null && cogItem != Items.AIR) return new ItemStack(cogItem);
            }
            ResourceLocation id = ResourceLocation.tryParse(itemId);
            if (id == null) return null;
            var item = ForgeRegistries.ITEMS.getValue(id);
            if (item == null || item == Items.AIR) {
                var block = ForgeRegistries.BLOCKS.getValue(id);
                if (block != null && block.asItem() != Items.AIR) item = block.asItem();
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
