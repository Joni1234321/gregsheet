package com.gregsheet
import com.gregsheet.client.*
import com.gregsheet.compat.*
import com.gregsheet.core.*
import com.gregsheet.viewer.*
import com.mojang.blaze3d.platform.InputConstants
import com.mojang.logging.LogUtils
import java.lang.reflect.Method
import net.minecraft.ChatFormatting
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.*
import net.minecraft.client.gui.components.events.*
import net.minecraft.client.gui.screens.*
import net.minecraft.client.gui.screens.controls.KeyBindsScreen
import net.minecraft.network.chat.*
import net.minecraft.server.packs.resources.ResourceManagerReloadListener
import net.minecraftforge.api.distmarker.Dist
import net.minecraftforge.client.event.*
import net.minecraftforge.client.settings.*
import net.minecraftforge.common.*
import net.minecraftforge.event.TickEvent
import net.minecraftforge.event.server.ServerStoppedEvent
import net.minecraftforge.eventbus.api.*
import net.minecraftforge.fml.IExtensionPoint
import net.minecraftforge.fml.common.Mod
import net.minecraftforge.fml.config.ModConfig
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext
import org.lwjgl.glfw.GLFW
import org.slf4j.Logger
@Mod(GregsheetMod.MOD_ID)
class GregsheetMod(context: FMLJavaModLoadingContext) {
    init {
        // The mod is optional on both client and server.
        context.registerExtensionPoint(IExtensionPoint.DisplayTest::class.java) {
            IExtensionPoint.DisplayTest({ IExtensionPoint.DisplayTest.IGNORESERVERONLY }, { _, _ -> true })
        }
        ViewerEmiMenu.Types.MENUS.register(context.modEventBus)
        context.registerConfig(ModConfig.Type.CLIENT, Config.SPEC, "gregsheet-client.toml")
    }

    object Config {
        val SPEC: ForgeConfigSpec
        val SHOW_WELCOME_CHAT_MESSAGE: ForgeConfigSpec.BooleanValue
        val ENABLE_LOCAL_WEB_SERVER: ForgeConfigSpec.BooleanValue
        val LOCAL_WEB_SERVER_PORT: ForgeConfigSpec.IntValue

        init {
            val builder = ForgeConfigSpec.Builder()
            builder.comment("Client-side configurations for Gregsheet").push("general")
            SHOW_WELCOME_CHAT_MESSAGE = builder.comment("Whether to show a one-time welcome chat message upon first joining a world/server.",
                "If false, the welcome message will never be shown.").define("showWelcomeChatMessage", true)
            ENABLE_LOCAL_WEB_SERVER = builder.comment("Whether to enable the local embedded web server daemon for the live board viewer dashboard.",
                "Disabled by default to save system resources and prevent background port binding.").define("enableLocalWebServer", false)
            LOCAL_WEB_SERVER_PORT = builder.comment("Default port for the local embedded web server.",
                "If port is already occupied, the daemon automatically searches for available ports in 8080-8089.").defineInRange("localWebServerPort", 8080, 1024, 65535)
            builder.pop()
            SPEC = builder.build()
        }
    }

    object Keys {
        const val CATEGORY = "key.categories.gregsheet"
        val OPEN_BOARD = KeyMapping("key.gregsheet.open_board", KeyConflictContext.UNIVERSAL, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, CATEGORY)
        /** Opens the page of an AE2 pattern. Keeps its old name: a renamed static field is null after a live push. */
        val ADD_RECIPE_TO_BOARD = KeyMapping("key.gregsheet.ae2_pattern_page", KeyConflictContext.GUI, KeyModifier.SHIFT, InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_A, CATEGORY)
    }

    /** Forge finds the handlers of a subscriber class by their static methods, hence . */
    @Mod.EventBusSubscriber(modid = MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = [Dist.CLIENT])
    object Setup {
        @SubscribeEvent @JvmStatic
        fun onClientSetup(event: FMLClientSetupEvent) {
            event.enqueueWork {
                CoreStorage.SaveFile.provider = ClientGui.Saves::getClientSaveFile
                CoreCatalog.Crawler.levelRecipeProvider = ClientSearch.LevelRecipes
                if (ModCompat.isAe2Loaded()) {
                    CoreStorage.SaveFile.extra = CompatAe2.Patterns
                    MinecraftForge.EVENT_BUS.register(CompatAe2Gui.CraftConfirm::class.java)
                }
                CoreModelProps.Badges.loopScaledListener = java.util.function.Consumer { ClientTutorial.onLoopScaled() }
                ClientWeb.start()
            }
        }

        @SubscribeEvent @JvmStatic
        fun onRegisterKeys(event: RegisterKeyMappingsEvent) {
            event.register(Keys.OPEN_BOARD)
            event.register(Keys.ADD_RECIPE_TO_BOARD)
        }

        @SubscribeEvent @JvmStatic
        fun onRegisterTooltips(event: RegisterClientTooltipComponentFactoriesEvent) { event.register(ClientRenderTooltips.Outside::class.java) { it } }

        @SubscribeEvent @JvmStatic
        fun onRegisterReloadListeners(event: RegisterClientReloadListenersEvent) {
            event.registerReloadListener(ResourceManagerReloadListener {
                CoreCatalogAddon.Catalog.markDirty()
                CoreCatalogParts.Structures.invalidateTextCaches()
                CoreMods.ViewerBridges.invalidateAllTextCaches()
                ClientSearch.Cache.clearGlobalCache()
                /** The game throws the old pictures away, and reading one of those crashes. */
                ClientRender.Ingredients.ITEM_RENDER_CACHE.clear()
                ClientRender.Ingredients.FLUID_RENDER_CACHE.clear()
                ClientRenderBelts.icons.clear()
                ClientRenderBelts.tints.clear()
                /** Another resource pack gives machines another look. */
                ClientItemMarks.pictures.clear()
                if (ModCompat.isGTLoaded()) {
                    CompatGregtechGui.Working.models.clear()
                    CompatGregtechGui.Metals.paint()
                    CompatGregtechGui.Windows.dress()
                    CompatGregtechPipes.reload()
                }
            })
        }
    }

    @Mod.EventBusSubscriber(modid = MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = [Dist.CLIENT])
    object Events {
        var welcomeMessageDelayTicks = -1
        @SubscribeEvent @JvmStatic fun onTooltip(event: RenderTooltipEvent.GatherComponents) { ClientRenderTooltips.Outside.onTooltip(event) }
        @SubscribeEvent @JvmStatic fun onRegisterClientCommands(event: RegisterClientCommandsEvent) { ClientGui.ChatCommands.register(event.dispatcher) }

        /** With the chat open: ticks off a machine of a pinned task, or opens the board from the welcome message link without sending a command to the server. */
        @SubscribeEvent @JvmStatic
        fun onScreenMouseClicked(event: ScreenEvent.MouseButtonPressed.Pre) {
            if (event.screen !is ChatScreen) return
            if (event.button == 0 && ClientPinned.click()) {
                event.isCanceled = true
                return
            }
            val value = Minecraft.getInstance().gui.chat.getClickedComponentStyleAt(event.mouseX, event.mouseY)?.clickEvent?.value ?: return
            if (value == "/gregsheet open" || value == "gregsheet open" || value == "/gregsheet") {
                event.isCanceled = true
                openBoardLater()
            }
        }

        @SubscribeEvent @JvmStatic
        fun onClientChat(event: ClientChatEvent) {
            val msg = event.message.trim()
            if (msg.equals("/gregsheet open", ignoreCase = true) || msg.equals("/gregsheet", ignoreCase = true)) {
                event.isCanceled = true
                openBoardLater()
            }
        }

        @SubscribeEvent @JvmStatic fun onDrawWorld(event: RenderLevelStageEvent) {
            if (!ModCompat.isGTLoaded()) return
            CompatGregtechScenes.draw(event)
            CompatGregtechStructure.drawLights(event)
        }

        fun openBoardLater() {
            Minecraft.getInstance().tell {
                ClientGui.Prefs.markWelcomeMessageSeen()
                ClientGuiScreen.openScreen(null)
            }
        }

        fun openBoard(parent: Screen?) {
            welcomeMessageDelayTicks = -1
            ClientGui.Prefs.markWelcomeMessageSeen()
            ClientGuiScreen.openScreen(parent)
        }

        @SubscribeEvent @JvmStatic
        fun onPlayerLoggedIn(event: ClientPlayerNetworkEvent.LoggingIn) {
            LOGGER.info("[Gregsheet] [Lifecycle] Client logged in to world/server. Reloading board data and preloading catalogs...")
            CoreStorage.worldFile = null
            CoreStorage.reloadForCurrentContext()
            CoreStorage.worldFile = CoreStorage.defaultSaveFile
            attempt { ClientWeb.SyncBus.publishCurrentBoard() }
            ClientGui.Prefs.ensureLoaded()
            ClientGui.Prefs.applyPreferences()
            welcomeMessageDelayTicks = if (Config.SHOW_WELCOME_CHAT_MESSAGE.get() && !ClientGui.Prefs.isWelcomeMessageSeen) 50 else -1 // ~2.5 s after logging in
            CoreCatalogAddon.Catalog.ensureFastLoaded()
            // Index multiblocks, structures and recipes in the background so the board opens instantly.
            CoreCatalogMultiblocks.initializeAsync()
            CoreCatalogParts.Structures.initializeAsync()
            cacheRecipesWhenViewerReady()
        }

        fun cacheRecipesWhenViewerReady() {
            if (ModCompat.isEmiLoaded()) { ViewerEmi.Lifecycle.runWhenEmiReady { ClientSearch.Cache.ensureGlobalRecipesCachedAsync(null) } }
            else { ClientSearch.Cache.ensureGlobalRecipesCachedAsync(null) }
        }

        @SubscribeEvent @JvmStatic
        fun onPlayerLoggedOut(event: ClientPlayerNetworkEvent.LoggingOut) {
            welcomeMessageDelayTicks = -1
            val mc = Minecraft.getInstance()
            if (mc.screen is ClientGuiScreen) mc.setScreen(null)
            LOGGER.info("[Gregsheet] [Lifecycle] Client logged out. Saving local context and retaining catalogs.")
            // This event comes again on the next join, and twice after a crash: the board is saved and cleared by then, and must not be saved over a file
            if (CoreStorage.unread == null) {
                try { CoreStorage.saveForCurrentContext() } catch (t: Throwable) { LOGGER.warn("[Gregsheet] Error saving board on logout: {}", t.message) }
            }
            attempt { CoreStorage.resetToDefault() }
            CoreStorage.worldFile = null
            CoreStorage.unread = CoreStorage.defaultSaveFile
            if (ModCompat.isEmiLoaded()) ViewerEmi.Lifecycle.reset()
            attempt { ClientWeb.SyncBus.reset() }
        }

        @SubscribeEvent @JvmStatic
        fun onServerStopped(event: ServerStoppedEvent) {
            if (!ModCompat.isGTLoaded()) { return }
            CompatGregtechMultiblocks.Assembled.blocks.clear()
            CompatGregtechMultiblocks.Reports.apart.clear()
            CompatGregtechMultiblocks.Reports.latest.clear()
            CompatGregtechWatch.all.forEach { it.answers.clear() }
            CompatGregtechGenerators.ran.clear()
            CompatGregtechScenes.forget()
            CompatGregtechStructure.shown = null
        }

        @SubscribeEvent @JvmStatic
        fun onServerTick(event: TickEvent.ServerTickEvent) {
            if (event.phase != TickEvent.Phase.END || !ModCompat.isGTLoaded()) return
            CompatGregtechWatch.all.forEach { it.tick(event.server) }
            CompatGregtechGenerators.tick(event.server)
        }

        @SubscribeEvent @JvmStatic
        fun onRecipesUpdated(event: RecipesUpdatedEvent) {
            LOGGER.info("[Gregsheet] [Lifecycle] RecipesUpdatedEvent received. Verifying recipe fingerprint in background...")
            rescanCatalogs()
            cacheRecipesWhenViewerReady()
        }

        /** Also run once the recipes are read ([com.gregsheet.client.ClientSearch.Cache]). */
        fun rescanCatalogs() {
            CoreCatalogMultiblocks.initializeAsync()
            CoreCatalogParts.Structures.initializeAsync()
            CoreCatalogAddon.Catalog.ensureFastLoadedAsync()
        }

        @SubscribeEvent @JvmStatic
        fun onScreenOpening(event: ScreenEvent.Opening) {
            Compat.NotEnoughCrashes.onScreenOpening(event.newScreen)
            if (ModCompat.isGTLoaded()) {
                CompatGregtechGui.Windows.paint(event.newScreen)
                CompatGregtechStructure.signUp()
            }
            ClientFormulas.InInventories.signUp()
            ClientRenderTooltips.Cables.signUp()
            ClientRenderTooltips.Names.signUp()
            if (event.newScreen !is ClientGuiScreen) return
            welcomeMessageDelayTicks = -1
            ClientGui.Prefs.markWelcomeMessageSeen()
            ClientSearch.Cache.notifyFavoritesChanged()
            ClientSearch.Cache.ensureGlobalRecipesCachedAsync(null)
            CompatGui.InventoryProfiles.ensureIntegrationHintInstalled()
        }

        @SubscribeEvent(priority = EventPriority.LOWEST) @JvmStatic fun onScreenInitPost(event: ScreenEvent.Init.Post) {
            (event.screen as? ClientGuiScreen)?.clearForeignWidgets()
        }

        @SubscribeEvent @JvmStatic
        fun onScreenKeyPressed(event: ScreenEvent.KeyPressed.Post) {
            val mc = Minecraft.getInstance()
            if (mc.screen == null || mc.player == null || mc.level == null) return
            val screen = event.screen
            // Leave pause, options, keybind, death and config screens alone, and any screen where the player is typing; the board handles its own keys.
            if (screen is PauseScreen || screen is OptionsScreen || screen is KeyBindsScreen || screen is DeathScreen
                || screen.javaClass.name.lowercase().contains("config") || isTyping(screen.focused, 0) || screen.children().any { isTyping(it, 0) }
                || Viewer.isAnySearchFocused() || mc.screen is ClientGuiScreen) {
                return
            }
            val key = InputConstants.getKey(event.keyCode, event.scanCode)
            // Shift+A makes or opens the board page of an AE2 pattern.
            if (Keys.ADD_RECIPE_TO_BOARD.isActiveAndMatches(key) || (Screen.hasShiftDown() && event.keyCode == GLFW.GLFW_KEY_A)) {
                val mouseX = mc.mouseHandler.xpos() * mc.window.guiScaledWidth.toDouble() / Math.max(1, mc.window.screenWidth).toDouble()
                val mouseY = mc.mouseHandler.ypos() * mc.window.guiScaledHeight.toDouble() / Math.max(1, mc.window.screenHeight).toDouble()
                if (CompatAe2Gui.PatternTerm.tryHandlePatternShortcut(screen, mouseX, mouseY)) {
                    event.isCanceled = true
                    return
                }
            }
            if (Keys.OPEN_BOARD.isActiveAndMatches(key)) {
                openBoard(screen)
                event.isCanceled = true
            }
        }

        fun isTyping(listener: GuiEventListener?, depth: Int): Boolean {
            if (listener == null || depth > 4) return false
            if (listener is EditBox) return listener.canConsumeInput() || listener.isFocused
            if (listener is ContainerEventHandler) return isTyping(listener.focused, depth + 1) || listener.children().any {
                it !== listener && it.isFocused && isTyping(it, depth + 1)
            }
            if (!listener.isFocused || listener is AbstractButton) return false
            // Other mods' text fields: anything with canConsumeInput(), or named like a search/text box.
            val canConsume = CAN_CONSUME_INPUT.get(listener.javaClass)
            if (canConsume != null) { attempt { if (canConsume.invoke(listener) == true) return true } }
            return TYPING_CLASS_NAME.get(listener.javaClass)
        }

        val CAN_CONSUME_INPUT = object : ClassValue<Method?>() {
            override fun computeValue(type: Class<*>): Method? = attempt { type.getMethod("canConsumeInput").apply { isAccessible = true } }
        }

        val TYPING_CLASS_NAME = object : ClassValue<Boolean>() {
            override fun computeValue(type: Class<*>): Boolean {
                val name = lower(type.simpleName)
                return name.endsWith("editbox") || name.endsWith("textfield") || name.endsWith("searchbox") || name.endsWith("inputbox")
                    || has(name, "search", "filter")
            }
        }

        @SubscribeEvent @JvmStatic
        fun onClientTick(event: TickEvent.ClientTickEvent) {
            if (event.phase != TickEvent.Phase.END) return
            ClientWebIcons.Prewarmer.tick()
            if (ModCompat.isGTLoaded()) { CompatGregtechPipes.Loads.tick() }
            val mc = Minecraft.getInstance()
            if (mc.player == null || mc.level == null) {
                while (Keys.OPEN_BOARD.consumeClick()) {} // drop presses made outside a world
                return
            }
            ClientPinned.tick()
            if (welcomeMessageDelayTicks > 0 && --welcomeMessageDelayTicks == 0) sendWelcomeChatMessage(mc)
            while (Keys.OPEN_BOARD.consumeClick()) { if (mc.screen == null) openBoard(null) }
        }

        fun sendWelcomeChatMessage(mc: Minecraft) {
            val player = mc.player ?: return
            if (!Config.SHOW_WELCOME_CHAT_MESSAGE.get() || ClientGui.Prefs.isWelcomeMessageSeen) return
            ClientGui.Prefs.markWelcomeMessageSeen()
            val prefix = Component.translatable("gregsheet.chat.welcome.prefix").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)
            val keyComponent = Component.keybind("key.gregsheet.open_board").withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD)
            val text = Component.translatable("gregsheet.chat.welcome.text", keyComponent).withStyle(ChatFormatting.GRAY)
            val openBtn = Component.translatable("gregsheet.chat.welcome.open_button").withStyle {
                it.withColor(ChatFormatting.GREEN).withUnderlined(true).withClickEvent(ClickEvent(ClickEvent.Action.RUN_COMMAND, "/gregsheet open"))
            }
            player.sendSystemMessage(Component.empty().append(prefix).append(" ").append(text).append(" ").append(openBtn))
        }
    }

    companion object {
        const val MOD_ID = "gregsheet"
        val LOGGER: Logger = LogUtils.getLogger()
    }
}
