package com.gtceu.calcboard;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.ChatFormatting;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.components.events.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.commands.*;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.*;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.client.settings.*;
import net.minecraftforge.common.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.IExtensionPoint;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.lwjgl.glfw.GLFW;

import java.io.File;
import java.lang.reflect.Method;
import java.util.*;
import java.util.function.Consumer;

@Mod(CalcBoard.MOD_ID)
public class CalcBoard {
    public static final String MOD_ID = "gtcalcboard";
    public static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    public CalcBoard(FMLJavaModLoadingContext context) {
        // The mod is optional on both client and server.
        context.registerExtensionPoint(IExtensionPoint.DisplayTest.class,
                () -> new IExtensionPoint.DisplayTest(() -> IExtensionPoint.DisplayTest.IGNORESERVERONLY, (remoteVersion, isServer) -> true));
        ViewerEmiMenu.Types.MENUS.register(context.getModEventBus());
        context.registerConfig(ModConfig.Type.CLIENT, Config.SPEC, "gtcalcboard-client.toml");
    }

    public static final class Config {
        public static final ForgeConfigSpec SPEC;
        public static final ForgeConfigSpec.BooleanValue SHOW_WELCOME_CHAT_MESSAGE;
        public static final ForgeConfigSpec.BooleanValue ENABLE_LOCAL_WEB_SERVER;
        public static final ForgeConfigSpec.IntValue LOCAL_WEB_SERVER_PORT;

        static {
            ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
            builder.comment("Client-side configurations for GregTech Calculator Board").push("general");
            SHOW_WELCOME_CHAT_MESSAGE = builder
                    .comment("Whether to show a one-time welcome chat message upon first joining a world/server.",
                            "If false, the welcome message will never be shown.")
                    .define("showWelcomeChatMessage", true);
            ENABLE_LOCAL_WEB_SERVER = builder
                    .comment("Whether to enable the local embedded web server daemon for the live board viewer dashboard.",
                            "Disabled by default to save system resources and prevent background port binding.")
                    .define("enableLocalWebServer", false);
            LOCAL_WEB_SERVER_PORT = builder
                    .comment("Default port for the local embedded web server.",
                            "If port is already occupied, the daemon automatically searches for available ports in 8080-8089.")
                    .defineInRange("localWebServerPort", 8080, 1024, 65535);
            builder.pop();
            SPEC = builder.build();
        }
    }

    public static class Keys {
        public static final String CATEGORY = "key.categories.gtcalcboard";
        public static final KeyMapping OPEN_BOARD = new KeyMapping("key.gtcalcboard.open_board",
                KeyConflictContext.UNIVERSAL, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, CATEGORY);
        public static final KeyMapping ADD_RECIPE_TO_BOARD = new KeyMapping("key.gtcalcboard.add_recipe_to_board",
                KeyConflictContext.GUI, KeyModifier.SHIFT, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_A, CATEGORY);
    }

    public static final class ChatCommands {
        public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
            dispatcher.register(Commands.literal("gtcalcboard")
                    .then(Commands.literal("open").executes(ctx -> {
                        ClientGui.Prefs.INSTANCE.markWelcomeMessageSeen();
                        Minecraft mc = Minecraft.getInstance();
                        mc.tell(() -> ClientGuiScreen.openScreen(mc.screen));
                        return 1;
                    }))
                    .then(Commands.literal("web").executes(ctx -> openWeb())));
        }

        private static int openWeb() {
            Minecraft mc = Minecraft.getInstance();
            if (!Config.ENABLE_LOCAL_WEB_SERVER.get()) {
                tell(mc, Component.literal("§e⚠ ").append(Component.translatable("gui.gtcalcboard.web.disabled_hint")));
                return 0;
            }
            var daemon = ClientWeb.INSTANCE;
            if (!daemon.running) daemon.start();
            if (!daemon.running) {
                tell(mc, Component.literal("§c⚠ ").append(Component.translatable("gui.gtcalcboard.web.bind_failed")));
                return 0;
            }
            ClientWeb.SyncBus.publishCurrentBoard();
            String url = daemon.getUrl();
            mc.tell(() -> {
                try {
                    net.minecraft.Util.getPlatform().openUri(java.net.URI.create(url));
                } catch (Throwable ignored) {}
                mc.keyboardHandler.setClipboard(url);
                tell(mc, Component.translatable("gui.gtcalcboard.web.opened", url));
            });
            return 1;
        }

        private static void tell(Minecraft mc, Component msg) {
            if (mc.player != null) mc.player.sendSystemMessage(msg);
        }
    }

    @Mod.EventBusSubscriber(modid = MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static class Setup {

        @SubscribeEvent
        public static void onClientSetup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> {
                CoreStorage.setCustomSaveDirectoryProvider(Saves::getClientSaveFile);
                CoreCatalogCrawler.setLevelRecipeProvider(LevelRecipes.INSTANCE);
                if (CoreUtil.ModCompat.isAe2Loaded()) {
                    CompatAe2.Patterns.getInstance();
                    MinecraftForge.EVENT_BUS.register(CompatAe2Gui.CraftConfirm.class);
                }
                CoreModelProps.Badges.loopScaledListener = node -> ClientTutorial.INSTANCE.onLoopScaled();
                ClientWeb.INSTANCE.start();
            });
        }

        @SubscribeEvent
        public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
            event.register(Keys.OPEN_BOARD);
            event.register(Keys.ADD_RECIPE_TO_BOARD);
        }

        @SubscribeEvent
        public static void onRegisterReloadListeners(RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((ResourceManagerReloadListener) resourceManager -> {
                CoreCatalogAddon.Catalog.getInstance().markDirty();
                CoreCatalogParts.Structures.invalidateTextCaches();
                CoreMods.ViewerBridges.invalidateAllTextCaches();
                ClientSearch.Cache.clearGlobalCache();
            });
        }
    }

    @Mod.EventBusSubscriber(modid = MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
    public static class Events {

        private static int welcomeMessageDelayTicks = -1;

        @SubscribeEvent
        public static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
            ChatCommands.register(event.getDispatcher());
        }

        /** Opens the board from the welcome message link without sending a command to the server. */
        @SubscribeEvent
        public static void onScreenMouseClicked(ScreenEvent.MouseButtonPressed.Pre event) {
            if (!(event.getScreen() instanceof net.minecraft.client.gui.screens.ChatScreen)) return;
            var style = Minecraft.getInstance().gui.getChat().getClickedComponentStyleAt(event.getMouseX(), event.getMouseY());
            if (style == null || style.getClickEvent() == null) return;
            String val = style.getClickEvent().getValue();
            if ("/gtcalcboard open".equals(val) || "gtcalcboard open".equals(val) || "/gtcalcboard".equals(val)) {
                event.setCanceled(true);
                openBoardLater();
            }
        }

        @SubscribeEvent
        public static void onClientChat(ClientChatEvent event) {
            String msg = event.getMessage().trim();
            if (msg.equalsIgnoreCase("/gtcalcboard open") || msg.equalsIgnoreCase("/gtcalcboard")) {
                event.setCanceled(true);
                openBoardLater();
            }
        }

        private static void openBoardLater() {
            Minecraft.getInstance().tell(() -> {
                ClientGui.Prefs.INSTANCE.markWelcomeMessageSeen();
                ClientGuiScreen.openScreen(null);
            });
        }

        private static void openBoard(Screen parent) {
            welcomeMessageDelayTicks = -1;
            ClientGui.Prefs.INSTANCE.markWelcomeMessageSeen();
            ClientGuiScreen.openScreen(parent);
        }

        @SubscribeEvent
        public static void onPlayerLoggedIn(ClientPlayerNetworkEvent.LoggingIn event) {
            LOGGER.info("[GTCalcBoard] [Lifecycle] Client logged in to world/server. Reloading board data and preloading catalogs...");
            CoreStorage.getInstance().reloadForCurrentContext();
            try { ClientWeb.SyncBus.publishCurrentBoard(); } catch (Throwable ignored) {}

            ClientGui.Prefs.INSTANCE.ensureLoaded();
            ClientGui.Prefs.INSTANCE.applyPreferencesTo(CoreStorage.getInstance());
            welcomeMessageDelayTicks = Config.SHOW_WELCOME_CHAT_MESSAGE.get() && !ClientGui.Prefs.INSTANCE.isWelcomeMessageSeen()
                    ? 50 // ~2.5 s after logging in
                    : -1;

            CoreCatalogAddon.Catalog.getInstance().ensureFastLoaded();
            // Index multiblocks, structures and recipes in the background so the board opens instantly.
            CoreCatalogMultiblocks.initializeAsync();
            CoreCatalogParts.Structures.initializeAsync();
            cacheRecipesWhenViewerReady();
        }

        private static void cacheRecipesWhenViewerReady() {
            if (CoreUtil.ModCompat.isEmiLoaded()) {
                ViewerEmi.Lifecycle.runWhenEmiReady(() -> ClientSearch.Cache.ensureGlobalRecipesCachedAsync(null));
            } else {
                ClientSearch.Cache.ensureGlobalRecipesCachedAsync(null);
            }
        }

        @SubscribeEvent
        public static void onPlayerLoggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
            welcomeMessageDelayTicks = -1;
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen instanceof ClientGuiScreen) mc.setScreen(null);
            LOGGER.info("[GTCalcBoard] [Lifecycle] Client logged out. Saving local context and retaining catalogs.");
            try { CoreStorage.getInstance().saveForCurrentContext(); } catch (Throwable t) { LOGGER.warn("[GTCalcBoard] Error saving board on logout: {}", t.getMessage()); }
            try { CoreStorage.getInstance().resetToDefault(); } catch (Throwable ignored) {}
            if (CoreUtil.ModCompat.isEmiLoaded()) ViewerEmi.Lifecycle.reset();
            try { ClientWeb.SyncBus.reset(); } catch (Throwable ignored) {}
        }

        @SubscribeEvent
        public static void onRecipesUpdated(RecipesUpdatedEvent event) {
            LOGGER.info("[GTCalcBoard] [Lifecycle] RecipesUpdatedEvent received. Verifying recipe fingerprint in background...");
            rescanCatalogs();
            cacheRecipesWhenViewerReady();
        }

        @SubscribeEvent
        public static void onRecipesReady(CoreModelTypes.Events.CatalogLifecycle.RecipesReady event) {
            LOGGER.info("[GTCalcBoard] [Lifecycle] RecipesReady event received ({} recipes in {}ms). Triggering multiblock & addon deep scan...",
                    event.recipeCount, event.elapsedMs);
            rescanCatalogs();
        }

        private static void rescanCatalogs() {
            CoreCatalogMultiblocks.initializeAsync();
            CoreCatalogParts.Structures.initializeAsync();
            CoreCatalogAddon.Catalog.getInstance().ensureFastLoadedAsync();
        }

        @SubscribeEvent
        public static void onScreenOpening(ScreenEvent.Opening event) {
            if (event.getNewScreen() instanceof ClientGuiScreen) {
                welcomeMessageDelayTicks = -1;
                ClientGui.Prefs.INSTANCE.markWelcomeMessageSeen();
                ClientSearch.Cache.notifyFavoritesChanged();
                ClientSearch.Cache.ensureGlobalRecipesCachedAsync(null);
                CompatGui.InventoryProfiles.ensureIntegrationHintInstalled();
            }
        }

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public static void onScreenInitPost(ScreenEvent.Init.Post event) {
            if (event.getScreen() instanceof ClientGuiScreen boardScreen) boardScreen.clearForeignWidgets();
        }

        @SubscribeEvent
        public static void onScreenKeyPressed(ScreenEvent.KeyPressed.Post event) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen == null || mc.player == null || mc.level == null) return;

            Screen screen = event.getScreen();
            // Leave pause, options, keybind, death and config screens alone, and any screen where the player is typing.
            if (screen instanceof net.minecraft.client.gui.screens.PauseScreen
                    || screen instanceof net.minecraft.client.gui.screens.OptionsScreen
                    || screen instanceof net.minecraft.client.gui.screens.controls.KeyBindsScreen
                    || screen instanceof net.minecraft.client.gui.screens.DeathScreen
                    || screen.getClass().getName().toLowerCase().contains("config")
                    || isTyping(screen.getFocused(), 0)
                    || screen.children().stream().anyMatch(child -> isTyping(child, 0))
                    || Viewer.isAnySearchFocused()
                    || mc.screen instanceof ClientGuiScreen) { // the board handles its own keys
                return;
            }

            var key = InputConstants.getKey(event.getKeyCode(), event.getScanCode());
            // Shift+A adds the recipe hovered in EMI/JEI, or handles an AE2 pattern terminal shortcut.
            if (Keys.ADD_RECIPE_TO_BOARD.isActiveAndMatches(key)
                    || (Screen.hasShiftDown() && event.getKeyCode() == GLFW.GLFW_KEY_A)) {
                double mouseX = mc.mouseHandler.xpos() * (double) mc.getWindow().getGuiScaledWidth() / (double) Math.max(1, mc.getWindow().getScreenWidth());
                double mouseY = mc.mouseHandler.ypos() * (double) mc.getWindow().getGuiScaledHeight() / (double) Math.max(1, mc.getWindow().getScreenHeight());
                if (Viewer.tryAddHoveredRecipeToBoard(screen, mouseX, mouseY)
                        || CompatAe2Gui.PatternTerm.tryHandlePatternShortcut(screen, mouseX, mouseY)) {
                    event.setCanceled(true);
                    return;
                }
            }

            if (Keys.OPEN_BOARD.isActiveAndMatches(key)) {
                openBoard(screen);
                event.setCanceled(true);
            }
        }

        private static boolean isTyping(GuiEventListener listener, int depth) {
            if (listener == null || depth > 4) return false;
            if (listener instanceof EditBox editBox) return editBox.canConsumeInput() || editBox.isFocused();
            if (listener instanceof ContainerEventHandler container) {
                return isTyping(container.getFocused(), depth + 1)
                        || container.children().stream().anyMatch(child -> child != container && child.isFocused() && isTyping(child, depth + 1));
            }
            if (!listener.isFocused() || listener instanceof AbstractButton) return false;
            // Other mods' text fields: anything with canConsumeInput(), or named like a search/text box.
            Class<?> cls = listener.getClass();
            Optional<Method> canConsume = CAN_CONSUME_INPUT.get(cls);
            if (canConsume.isPresent()) {
                try {
                    if (Boolean.TRUE.equals(canConsume.get().invoke(listener))) return true;
                } catch (Throwable ignored) {}
            }
            return TYPING_CLASS_NAME.get(cls);
        }

        private static final ClassValue<Optional<Method>> CAN_CONSUME_INPUT = new ClassValue<>() {
            @Override
            protected Optional<Method> computeValue(Class<?> type) {
                try {
                    Method m = type.getMethod("canConsumeInput");
                    m.setAccessible(true);
                    return Optional.of(m);
                } catch (Throwable ignored) {
                    return Optional.empty();
                }
            }
        };

        private static final ClassValue<Boolean> TYPING_CLASS_NAME = new ClassValue<>() {
            @Override
            protected Boolean computeValue(Class<?> type) {
                String name = type.getSimpleName().toLowerCase(Locale.ROOT);
                return name.endsWith("editbox") || name.endsWith("textfield") || name.endsWith("searchbox") || name.endsWith("inputbox")
                        || name.contains("search") || name.contains("filter");
            }
        };

        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) return;
            ClientWebIcons.Prewarmer.INSTANCE.tick();
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null) {
                while (Keys.OPEN_BOARD.consumeClick()) {} // drop presses made outside a world
                return;
            }
            if (welcomeMessageDelayTicks > 0 && --welcomeMessageDelayTicks == 0) sendWelcomeChatMessage(mc);
            while (Keys.OPEN_BOARD.consumeClick()) {
                if (mc.screen == null) openBoard(null);
            }
        }

        private static void sendWelcomeChatMessage(Minecraft mc) {
            if (mc.player == null || !Config.SHOW_WELCOME_CHAT_MESSAGE.get() || ClientGui.Prefs.INSTANCE.isWelcomeMessageSeen()) return;
            ClientGui.Prefs.INSTANCE.markWelcomeMessageSeen();

            var prefix = Component.translatable("gtcalcboard.chat.welcome.prefix").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD);
            var keyComponent = Component.keybind("key.gtcalcboard.open_board").withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD);
            var text = Component.translatable("gtcalcboard.chat.welcome.text", keyComponent).withStyle(ChatFormatting.GRAY);
            var openBtn = Component.translatable("gtcalcboard.chat.welcome.open_button").withStyle(style -> style
                    .withColor(ChatFormatting.GREEN)
                    .withUnderlined(true)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/gtcalcboard open"))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("gtcalcboard.chat.welcome.open_button.tooltip"))));
            mc.player.sendSystemMessage(Component.empty().append(prefix).append(" ").append(text).append(" ").append(openBtn));
        }
    }

    /** Client-only access to the level's recipes and the language. */
    public static final class LevelRecipes implements CoreCatalog.LevelRecipes {

        public static final LevelRecipes INSTANCE = new LevelRecipes();

        private LevelRecipes() {}

        @Override
        public boolean isRecipeBakingComplete() {
            return Minecraft.getInstance().level != null && Viewer.getActiveAdapter().isRecipeBakingComplete();
        }

        @Override
        public void collectClientRecipes(Consumer<ItemStack> collector) {
            var level = Minecraft.getInstance().level;
            if (level == null) return;
            RegistryAccess access = level.registryAccess();
            for (Recipe<?> r : level.getRecipeManager().getRecipes()) {
                try {
                    List<ItemStack> outputs = new ArrayList<>();
                    CoreCatalogCrawler.extractRecipeOutputs(r, outputs);
                    if (outputs.isEmpty()) outputs.add(r.getResultItem(access));
                    for (ItemStack is : outputs) {
                        if (is != null && !is.isEmpty()) collector.accept(is);
                    }
                } catch (Throwable ignored) {}
            }
        }

        @Override
        public ItemStack getRecipeResultItem(Recipe<?> r) {
            var level = Minecraft.getInstance().level;
            try {
                return r.getResultItem(level != null ? level.registryAccess() : RegistryAccess.EMPTY);
            } catch (Throwable ignored) {
                try {
                    return r.getResultItem(RegistryAccess.EMPTY);
                } catch (Throwable ignored2) {
                    return ItemStack.EMPTY;
                }
            }
        }

        @Override
        public String getSelectedLanguage() {
            return Minecraft.getInstance().getLanguageManager().getSelected();
        }

        @Override
        public RegistryAccess getRegistryAccess() {
            var level = Minecraft.getInstance().level;
            return level != null ? level.registryAccess() : null;
        }
    }

    public static final class Saves {
        public static File getClientSaveFile(File defaultSaveDir) {
            Minecraft mc = Minecraft.getInstance();
            var server = mc.getSingleplayerServer();
            if (server != null) {
                try {
                    return boardFile(new File(server.getWorldPath(LevelResource.ROOT).toFile(), "gtcalcboard"));
                } catch (Throwable ignored) {}
            }
            var current = mc.getCurrentServer();
            if (current != null && current.ip != null && !current.ip.isEmpty()) {
                return boardFile(new File(defaultSaveDir, "servers/" + current.ip.replaceAll("[^a-zA-Z0-9.-]", "_")));
            }
            return null;
        }

        private static File boardFile(File dir) {
            if (!dir.exists()) dir.mkdirs();
            return new File(dir, "personal_board.nbt");
        }
    }

    /** Key and sound helpers that stay quiet when there is no game window (tests). */
    public static final class Safety {
        public static boolean isShiftDown() {
            try {
                return Screen.hasShiftDown();
            } catch (Throwable ignored) {
                return false;
            }
        }

        public static boolean isControlDown() {
            try {
                return Screen.hasControlDown();
            } catch (Throwable ignored) {
                return false;
            }
        }

        public static long getWindowHandleSafely() {
            try {
                return Minecraft.getInstance().getWindow().getWindow();
            } catch (Throwable ignored) {
                return 0L;
            }
        }

        public static void playSoundSafely(SoundInstance sound) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) mc.getSoundManager().play(sound);
        }
    }
}
