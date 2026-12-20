package com.gtceu.calcboard.client
import com.gtceu.calcboard.CalcBoardMod
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.block
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.item
import com.mojang.blaze3d.pipeline.TextureTarget
import com.mojang.blaze3d.platform.*
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.VertexSorting
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.file.*
import java.util.concurrent.*
import javax.imageio.ImageIO
import net.minecraft.Util
import net.minecraft.client.Minecraft
import net.minecraft.client.Screenshot
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.nbt.TagParser
import net.minecraft.world.item.*
import org.joml.Matrix4f
import org.lwjgl.opengl.*
/** Item and fluid icons for the web dashboard, as 32x32 PNGs. */
object ClientWebIcons {
    /** Icon PNGs kept in memory and in a folder on disk. */
    object DiskCache {
        class IconResult(val data: ByteArray, val isPlaceholder: Toggle)
        val memoryCache = ConcurrentHashMap<String, ByteArray>()
        var diskCacheDir = defaultCacheDir()

        /** Before the game is ready the folder is a stand-in under "build"; switch once the game folder is known. */
        fun cacheDir(): Path {
            if (diskCacheDir.startsWith("build")) { defaultCacheDir().takeIf { !it.startsWith("build") }?.let { diskCacheDir = it } }
            return diskCacheDir
        }

        fun defaultCacheDir(): Path = Minecraft.getInstance()?.gameDirectory?.toPath()?.resolve("calcboard_cache")?.resolve("icons_v2") ?: Path.of("build", "calcboard_cache", "icons_v2")
        fun isPng(data: ByteArray?) = data != null && data.size >= 4 && data[0] == 0x89.toByte() && data[1] == 0x50.toByte() && data[2] == 0x4E.toByte() && data[3] == 0x47.toByte()
        fun itemKey(itemId: String?, nbt: String?) = "item:" + (itemId ?: "unknown") + (if (nbt.isNullOrEmpty()) "" else ":$nbt")
        fun itemFile(itemId: String?, nbt: String?) = fileName("item", itemId, nbt?.let { Integer.toHexString(it.hashCode()) })
        fun fluidKey(fluidId: String?, tint: Int?) = "fluid:" + (fluidId ?: "unknown") + (if (tint != null) ":$tint" else "")
        fun fluidFile(fluidId: String?, tint: Int?) = fileName("fluid", fluidId, tint?.let { Integer.toHexString(it) })
        fun fileName(prefix: String, id: String?, extra: String?) = prefix + "_" + (id?.let(::safe) ?: "unknown") + (if (extra.isNullOrEmpty()) "" else "_" + safe(extra)) + ".png"
        fun safe(text: String) = text.replace(Regex("[^a-zA-Z0-9._-]"), "_")

        fun save(key: String, fileName: String, data: ByteArray?) {
            if (data == null || data.isEmpty()) return
            memoryCache[key] = data
            writeToDisk(fileName, data)
        }

        /** True if the icon is in memory or a valid PNG is on disk. A broken file is deleted. */
        fun isCached(key: String, fileName: String): Boolean {
            if (memoryCache.containsKey(key)) return true
            val file = cacheDir().resolve(fileName)
            if (!Files.isRegularFile(file)) return false
            try {
                Files.newInputStream(file).use {
                    if (isPng(it.readNBytes(4))) return true
                    Files.deleteIfExists(file)
                }
            } catch (ignored: Throwable) {}
            return false
        }

        fun getOrRenderItemIconResult(itemId: String?, nbt: String?) = getOrRender(itemKey(itemId, nbt), itemFile(itemId, nbt), { Renderer.renderItem(itemId, nbt) }) { placeholderIcon(initials(itemId), 0xFF1E293B.toInt(), 0xFF38BDF8.toInt()) }
        fun getOrRenderFluidIconResult(fluidId: String?, tint: Int?) = getOrRender(fluidKey(fluidId, tint), fluidFile(fluidId, tint), { Renderer.renderFluid(fluidId) }) { placeholderIcon("~", if (tint != null && tint != 0) tint or 0xFF000000.toInt() else 0xFF06B6D4.toInt(), 0xFFFFFFFF.toInt()) }

        fun getOrRender(key: String, fileName: String, render: () -> ByteArray?, placeholder: () -> ByteArray): IconResult {
            val data = memoryCache[key] ?: readFromDisk(fileName)?.also { memoryCache[key] = it } ?: (render() ?: return IconResult(placeholder(), Toggle.ON)).also {
                memoryCache[key] = it
                writeToDisk(fileName, it)
            }
            return IconResult(data, Toggle.OFF)
        }

        fun placeholderIcon(label: String, bgColor: Int, fgColor: Int): ByteArray {
            val image = BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB)
            image.createGraphics().apply {
                setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                color = Color(bgColor, true)
                fillRoundRect(2, 2, 28, 28, 6, 6)
                color = Color(fgColor, true)
                drawRoundRect(2, 2, 28, 28, 6, 6)
                font = Font(Font.SANS_SERIF, Font.BOLD, if (label.length > 2) 10 else 13)
                val fm = fontMetrics
                drawString(label, (32 - fm.stringWidth(label)) / 2, (32 - fm.height) / 2 + fm.ascent)
                dispose()
            }
            return try { ByteArrayOutputStream().also { ImageIO.write(image, "PNG", it) }.toByteArray() } catch (e: IOException) { ByteArray(0) }
        }

        fun readFromDisk(fileName: String): ByteArray? {
            try {
                val file = cacheDir().resolve(fileName)
                if (Files.isRegularFile(file)) {
                    val bytes = Files.readAllBytes(file)
                    if (bytes.size >= 8 && isPng(bytes)) return bytes
                    Files.deleteIfExists(file)
                }
            } catch (ignored: Throwable) {}
            return null
        }

        fun writeToDisk(fileName: String, data: ByteArray) {
            if (data.isEmpty()) return
            try { Files.write(cacheDir().also { Files.createDirectories(it) }.resolve(fileName), data) } catch (ignored: Throwable) {}
        }

        fun initials(id: String?): String {
            if (id.isNullOrEmpty()) return "?"
            val name = id.substring(id.indexOf(':') + 1)
            /** Java's split: trailing empty parts are dropped. */
            val words = name.split("_").dropLastWhile { it.isEmpty() }
            if (words.size >= 2) return (words[0].substring(0, 1) + words[1].substring(0, 1)).uppercase()
            return (if (name.length >= 2) name.substring(0, 2) else name).uppercase()
        }
    }

    /** Renders icons the web page will need a few per tick, so the game does not stall. */
    object Prewarmer {
        class Request(val id: String, val fluid: Toggle) {
            val key = if (fluid == Toggle.ON) DiskCache.fluidKey(id, null) else DiskCache.itemKey(id, null)
            val file = if (fluid == Toggle.ON) DiskCache.fluidFile(id, null) else DiskCache.itemFile(id, null)
        }

        val queue = ConcurrentLinkedQueue<Request>()
        val queuedKeys: MutableSet<String> = ConcurrentHashMap.newKeySet()
        val failedKeys: MutableSet<String> = ConcurrentHashMap.newKeySet()

        fun enqueue(graph: CoreModelGraph?) {
            if (graph == null || ClientWeb.running == Toggle.OFF) return
            for (node in graph.nodes) enqueue(node)
        }

        fun enqueue(node: CoreModelNode?) {
            if (node == null || ClientWeb.running == Toggle.OFF) return
            enqueue(ClientWebJson.machineId(node), Toggle.OFF)
            for (stack in node.inputs + node.outputs) enqueue(stack)
        }

        fun enqueue(stack: CoreModelRecipe.Stack?) { if (stack?.id != null) enqueue(stack.id.toString(), if (stack.isFluid) Toggle.ON else Toggle.OFF) }

        fun enqueue(id: String, fluid: Toggle) {
            if (id.isBlank()) return
            val req = Request(id, fluid)
            if (failedKeys.contains(req.key) || DiskCache.isCached(req.key, req.file)) return
            if (queuedKeys.add(req.key)) queue.offer(req)
        }

        fun tick() {
            if (ClientWeb.running == Toggle.OFF) {
                if (!queue.isEmpty()) clear()
                return
            }
            if (queue.isEmpty() || !Renderer.isClientRenderAvailable) return
            val mc = Minecraft.getInstance()
            if (mc.level == null || mc.player == null) return
            var processed = 0
            var checked = 0
            while (processed < 2 && checked++ < 50) {
                val req = queue.poll() ?: break
                queuedKeys.remove(req.key)
                if (DiskCache.isCached(req.key, req.file)) continue
                processed++
                val image = if (req.fluid == Toggle.ON) Renderer.renderFluidImageDirect(mc, req.id) else Renderer.renderItemImageDirect(mc, req.id, null)
                if (image == null) {
                    CalcBoardMod.LOGGER.warn("[Prewarmer] Render failed (null image) for {}", req.key)
                    failedKeys.add(req.key)
                    continue
                }
                try {
                    // PNG compression is slow, so it runs off the game thread.
                    Util.ioPool().execute { try { image.use { DiskCache.save(req.key, req.file, it.asByteArray()) } } catch (ignored: Throwable) {} }
                } catch (t: Throwable) { image.close() }
            }
        }

        fun clear() {
            queue.clear()
            queuedKeys.clear()
            failedKeys.clear()
        }
    }

    /** Draws an item or fluid into a small off-screen buffer and reads it back as an image. */
    object Renderer {
        var sharedTarget: TextureTarget? = null
        val isClientRenderAvailable: Boolean get() = Minecraft.getInstance()?.let { it.level != null && it.itemRenderer != null } ?: false
        fun renderItem(itemId: String?, nbt: String?) = renderOnGameThread("item: $itemId") { renderItemImageDirect(it, itemId, nbt) }
        fun renderFluid(fluidId: String?) = renderOnGameThread("fluid: $fluidId") { renderFluidImageDirect(it, fluidId) }

        fun renderOnGameThread(what: String, render: (Minecraft) -> NativeImage?): ByteArray? {
            if (!isClientRenderAvailable) return null
            val mc = Minecraft.getInstance()
            if (RenderSystem.isOnRenderThread()) return toPng(render(mc), what)
            val future = CompletableFuture<ByteArray?>()
            mc.execute {
                try { future.complete(toPng(render(mc), what)) } catch (t: Throwable) {
                    CalcBoardMod.LOGGER.error("[IconRenderer] mc.execute failed for $what", t)
                    future.complete(null)
                }
            }
            return try { future.get(5000, TimeUnit.MILLISECONDS) } catch (t: Throwable) {
                CalcBoardMod.LOGGER.error("[IconRenderer] future.get timed out or failed for $what", t)
                null
            }
        }

        fun toPng(image: NativeImage?, what: String): ByteArray? {
            if (image == null) {
                CalcBoardMod.LOGGER.warn("[IconRenderer] image is null for $what")
                return null
            }
            return try { image.use { it.asByteArray() } } catch (t: Throwable) {
                CalcBoardMod.LOGGER.error("[IconRenderer] image.asByteArray failed for $what", t)
                null
            }
        }

        fun releaseSharedTarget() {
            if (RenderSystem.isOnRenderThread()) { destroySharedTargetNow() }
            else { Minecraft.getInstance()?.execute { destroySharedTargetNow() } }
        }

        fun destroySharedTargetNow() {
            sharedTarget?.destroyBuffers()
            sharedTarget = null
        }

        fun renderItemImageDirect(mc: Minecraft, itemId: String?, nbt: String?): NativeImage? {
            try {
                val stack = resolveItemStack(itemId, nbt)
                if (stack == null || stack.isEmpty) {
                    CalcBoardMod.LOGGER.warn("[IconRenderer] resolveItemStack returned empty/null for: $itemId")
                    return null
                }
                return renderOffscreen(mc, "item: $itemId", Toggle.ON) {
                    ClientRender.Ingredients.renderItemStack(it, stack, 0, 0)
                    true
                }
            } catch (t: Throwable) {
                CalcBoardMod.LOGGER.error("[IconRenderer] renderItemImageDirect exception for: $itemId", t)
                return null
            }
        }

        fun renderFluidImageDirect(mc: Minecraft, fluidId: String?): NativeImage? {
            if (fluidId.isNullOrBlank()) return null
            return id(fluidId)?.let { location -> renderOffscreen(mc, "fluid: $fluidId", Toggle.OFF) { ClientRender.Ingredients.renderFluid(it, location, 0, 0, 16) } }
        }

        /** Draws at 2x into the shared 32x32 buffer, then puts every bit of GL state back as it was. */
        fun renderOffscreen(mc: Minecraft, what: String, itemLighting: Toggle, draw: (GuiGraphics) -> Boolean): NativeImage? {
            val viewport = IntArray(4)
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport)
            val drawTarget = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)
            val readTarget = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING)
            val blend = GL11.glIsEnabled(GL11.GL_BLEND)
            val srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB)
            val dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB)
            val srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA)
            val dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA)
            val scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)
            val scissorBox = IntArray(4)
            if (scissor) GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, scissorBox)
            val depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST)
            val depthFunction = GL11.glGetInteger(GL11.GL_DEPTH_FUNC)
            val depthWrite = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK)
            val shaderColor = RenderSystem.getShaderColor().clone()
            val projection = Matrix4f(RenderSystem.getProjectionMatrix())
            val sorting = RenderSystem.getVertexSorting()
            val modelView = RenderSystem.getModelViewStack()
            RenderSystem.disableScissor()
            val target = sharedTarget ?: TextureTarget(32, 32, true, Minecraft.ON_OSX).also { sharedTarget = it }
            target.setClearColor(0.0f, 0.0f, 0.0f, 0.0f)
            target.clear(Minecraft.ON_OSX)
            target.bindWrite(true)
            var graphics: GuiGraphics? = null
            modelView.pushPose()
            try {
                RenderSystem.viewport(0, 0, 32, 32)
                modelView.setIdentity()
                modelView.translate(0f, 0f, -11000f)
                RenderSystem.applyModelViewMatrix()
                RenderSystem.setProjectionMatrix(Matrix4f().setOrtho(0f, 32f, 32f, 0f, 1000f, 21000f), VertexSorting.ORTHOGRAPHIC_Z)
                RenderSystem.setShaderColor(1f, 1f, 1f, 1f)
                RenderSystem.depthMask(true)
                RenderSystem.enableDepthTest()
                RenderSystem.depthFunc(GL11.GL_LEQUAL)
                if (itemLighting == Toggle.ON) Lighting.setupFor3DItems()
                graphics = GuiGraphics(mc, mc.renderBuffers().bufferSource())
                graphics.pose().scale(2.0f, 2.0f, 1.0f)
                val drawn = draw(graphics)
                graphics.flush()
                return if (drawn) Screenshot.takeScreenshot(target) else null
            } catch (t: Throwable) {
                CalcBoardMod.LOGGER.error("Renderer failed to render $what", t)
                return null
            } finally {
                try { graphics?.flush() } finally {
                    GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawTarget)
                    GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readTarget)
                    RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3])
                    modelView.popPose()
                    RenderSystem.applyModelViewMatrix()
                    RenderSystem.setProjectionMatrix(projection, sorting)
                    RenderSystem.setShaderColor(shaderColor[0], shaderColor[1], shaderColor[2], shaderColor[3])
                    RenderSystem.depthFunc(depthFunction)
                    RenderSystem.depthMask(depthWrite)
                    RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha)
                    if (blend) RenderSystem.enableBlend() else RenderSystem.disableBlend()
                    if (depth) RenderSystem.enableDepthTest() else RenderSystem.disableDepthTest()
                    if (scissor) RenderSystem.enableScissor(scissorBox[0], scissorBox[1], scissorBox[2], scissorBox[3])
                    else RenderSystem.disableScissor()
                    if (itemLighting == Toggle.ON) Lighting.setupForFlatItems()
                }
            }
        }

        fun resolveItemStack(itemId: String?, nbt: String?): ItemStack? {
            if (itemId.isNullOrBlank()) return null
            if ("create:stress_units" == itemId || "create:stress" == itemId) { item(id("create:cogwheel"))?.takeIf { it !== Items.AIR }?.let { return ItemStack(it) } }
            val location = id(itemId) ?: return null
            val item = item(location)?.takeIf { it !== Items.AIR } ?: block(location)?.asItem()?.takeIf { it !== Items.AIR } ?: return null
            val stack = ItemStack(item)
            if (!nbt.isNullOrEmpty()) { try { stack.tag = TagParser.parseTag(nbt) } catch (ignored: Throwable) {} }
            return stack
        }
    }
}
