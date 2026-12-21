package com.gtceu.calcboard
import com.gtceu.calcboard.client.*
import com.gtceu.calcboard.compat.*
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.viewer.*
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
import net.minecraftforge.eventbus.api.*
import net.minecraftforge.fml.IExtensionPoint
import net.minecraftforge.fml.common.Mod
import net.minecraftforge.fml.config.ModConfig
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext
import net.minecraftforge.fml.loading.FMLEnvironment
import org.lwjgl.glfw.GLFW
import org.slf4j.Logger
@Mod(CalcBoardMod.MOD_ID)
class CalcBoardMod(context: FMLJavaModLoadingContext) {
    init {
        // The mod is optional on both client and server.
        context.registerExtensionPoint(IExtensionPoint.DisplayTest::class.java) {
            IExtensionPoint.DisplayTest({ IExtensionPoint.DisplayTest.IGNORESERVERONLY }, { _, _ -> true })
        }
        ViewerEmiMenu.Types.MENUS.register(context.modEventBus)
        context.registerConfig(ModConfig.Type.CLIENT, Config.SPEC, "gtcalcboard-client.toml")
        if (FMLEnvironment.dist.isClient && ModCompat.isGuideMeLoaded()) { CompatGuideMe.register() }
    }

    object Config {
        val SPEC: ForgeConfigSpec
        val SHOW_WELCOME_CHAT_MESSAGE: ForgeConfigSpec.BooleanValue
        val ENABLE_LOCAL_WEB_SERVER: ForgeConfigSpec.BooleanValue
        val LOCAL_WEB_SERVER_PORT: ForgeConfigSpec.IntValue

        init {
            val builder = ForgeConfigSpec.Builder()
            builder.comment("Client-side configurations for GregTech Calculator Board").push("general")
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
        const val CATEGORY = "key.categories.gtcalcboard"
        val OPEN_BOARD = KeyMapping("key.gtcalcboard.open_board", KeyConflictContext.UNIVERSAL, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, CATEGORY)
        /** Opens the page of an AE2 pattern. Keeps its old name: a renamed static field is null after a live push. */
        val ADD_RECIPE_TO_BOARD = KeyMapping("key.gtcalcboard.ae2_pattern_page", KeyConflictContext.GUI, KeyModifier.SHIFT, InputConstants.Type.KEYSYM,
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
                    CompatAe2.Patterns.start()
                    MinecraftForge.EVENT_BUS.register(CompatAe2Gui.CraftConfirm::class.java)
                }
                if (ModCompat.isGuideMeLoaded()) { MinecraftForge.EVENT_BUS.register(CompatGuideMe.Buttons::class.java) }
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
        fun onRegisterReloadListeners(event: RegisterClientReloadListenersEvent) {
            event.registerReloadListener(ResourceManagerReloadListener {
                CoreCatalogAddon.Catalog.markDirty()
                CoreCatalogParts.Structures.invalidateTextCaches()
                CoreMods.ViewerBridges.invalidateAllTextCaches()
                ClientSearch.Cache.clearGlobalCache()
            })
        }
    }

    @Mod.EventBusSubscriber(modid = MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = [Dist.CLIENT])
    object Events {
        var welcomeMessageDelayTicks = -1
        @SubscribeEvent @JvmStatic fun onRegisterClientCommands(event: RegisterClientCommandsEvent) { ClientGui.ChatCommands.register(event.dispatcher) }

        /** Opens the board from the welcome message link without sending a command to the server. */
        @SubscribeEvent @JvmStatic
        fun onScreenMouseClicked(event: ScreenEvent.MouseButtonPressed.Pre) {
            if (event.screen !is ChatScreen) return
            val value = Minecraft.getInstance().gui.chat.getClickedComponentStyleAt(event.mouseX, event.mouseY)?.clickEvent?.value ?: return
            if (value == "/gtcalcboard open" || value == "gtcalcboard open" || value == "/gtcalcboard") {
                event.isCanceled = true
                openBoardLater()
            }
        }

        @SubscribeEvent @JvmStatic
        fun onClientChat(event: ClientChatEvent) {
            val msg = event.message.trim()
            if (msg.equals("/gtcalcboard open", ignoreCase = true) || msg.equals("/gtcalcboard", ignoreCase = true)) {
                event.isCanceled = true
                openBoardLater()
            }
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
            LOGGER.info("[GTCalcBoard] [Lifecycle] Client logged in to world/server. Reloading board data and preloading catalogs...")
            CoreStorage.worldFile = null
            CoreStorage.reloadForCurrentContext()
            CoreStorage.worldFile = CoreStorage.defaultSaveFile
            try { ClientWeb.SyncBus.publishCurrentBoard() } catch (ignored: Throwable) {}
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
            LOGGER.info("[GTCalcBoard] [Lifecycle] Client logged out. Saving local context and retaining catalogs.")
            try { CoreStorage.saveForCurrentContext() } catch (t: Throwable) { LOGGER.warn("[GTCalcBoard] Error saving board on logout: {}", t.message) }
            try { CoreStorage.resetToDefault() } catch (ignored: Throwable) {}
            // This event comes again on the next join, and twice after a crash: the cleared board must not be saved over a file then
            CoreStorage.worldFile = null
            CoreStorage.unread = CoreStorage.defaultSaveFile
            if (ModCompat.isEmiLoaded()) ViewerEmi.Lifecycle.reset()
            try { ClientWeb.SyncBus.reset() } catch (ignored: Throwable) {}
        }

        @SubscribeEvent @JvmStatic
        fun onRecipesUpdated(event: RecipesUpdatedEvent) {
            LOGGER.info("[GTCalcBoard] [Lifecycle] RecipesUpdatedEvent received. Verifying recipe fingerprint in background...")
            rescanCatalogs()
            cacheRecipesWhenViewerReady()
        }

        @SubscribeEvent @JvmStatic
        fun onRecipesReady(event: Events.CatalogLifecycle.RecipesReady) {
            LOGGER.info("[GTCalcBoard] [Lifecycle] RecipesReady event received ({} recipes in {}ms). Triggering multiblock & addon deep scan...",
                event.recipeCount, event.elapsedMs)
            rescanCatalogs()
        }

        fun rescanCatalogs() {
            CoreCatalogMultiblocks.initializeAsync()
            CoreCatalogParts.Structures.initializeAsync()
            CoreCatalogAddon.Catalog.ensureFastLoadedAsync()
        }

        @SubscribeEvent @JvmStatic
        fun onScreenOpening(event: ScreenEvent.Opening) {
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
            if (canConsume != null) {
                try { if (canConsume.invoke(listener) == true) return true } catch (ignored: Throwable) {}
            }
            return TYPING_CLASS_NAME.get(listener.javaClass)
        }

        val CAN_CONSUME_INPUT = object : ClassValue<Method?>() {
            override fun computeValue(type: Class<*>): Method? =
                try { type.getMethod("canConsumeInput").apply { isAccessible = true } } catch (ignored: Throwable) { null }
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
            val mc = Minecraft.getInstance()
            if (mc.player == null || mc.level == null) {
                while (Keys.OPEN_BOARD.consumeClick()) {} // drop presses made outside a world
                return
            }
            if (welcomeMessageDelayTicks > 0 && --welcomeMessageDelayTicks == 0) sendWelcomeChatMessage(mc)
            while (Keys.OPEN_BOARD.consumeClick()) { if (mc.screen == null) openBoard(null) }
        }

        fun sendWelcomeChatMessage(mc: Minecraft) {
            val player = mc.player ?: return
            if (!Config.SHOW_WELCOME_CHAT_MESSAGE.get() || ClientGui.Prefs.isWelcomeMessageSeen) return
            ClientGui.Prefs.markWelcomeMessageSeen()
            val prefix = Component.translatable("gtcalcboard.chat.welcome.prefix").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)
            val keyComponent = Component.keybind("key.gtcalcboard.open_board").withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD)
            val text = Component.translatable("gtcalcboard.chat.welcome.text", keyComponent).withStyle(ChatFormatting.GRAY)
            val openBtn = Component.translatable("gtcalcboard.chat.welcome.open_button").withStyle {
                it.withColor(ChatFormatting.GREEN).withUnderlined(true).withClickEvent(ClickEvent(ClickEvent.Action.RUN_COMMAND, "/gtcalcboard open"))
                    .withHoverEvent(HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("gtcalcboard.chat.welcome.open_button.tooltip")))
            }
            player.sendSystemMessage(Component.empty().append(prefix).append(" ").append(text).append(" ").append(openBtn))
        }
    }

    companion object {
        const val MOD_ID = "gtcalcboard"
        val LOGGER: Logger = LogUtils.getLogger()
    }
}
