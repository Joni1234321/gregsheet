package com.gtceu.calcboard;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RecipesUpdatedEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.Optional;

@Mod.EventBusSubscriber(modid = CalcBoard.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public class CalcBoardEvents {

    private static int welcomeMessageDelayTicks = -1;

    @SubscribeEvent
    public static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        CalcBoard.ChatCommands.register(event.getDispatcher());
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
            ClientPrefs.getInstance().markWelcomeMessageSeen();
            ClientGuiScreen.openScreen(null);
        });
    }

    private static void openBoard(Screen parent) {
        welcomeMessageDelayTicks = -1;
        ClientPrefs.getInstance().markWelcomeMessageSeen();
        ClientGuiScreen.openScreen(parent);
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(ClientPlayerNetworkEvent.LoggingIn event) {
        CalcBoard.LOGGER.info("[GTCalcBoard] [Lifecycle] Client logged in to world/server. Reloading board data and preloading catalogs...");
        CoreStorage.getInstance().reloadForCurrentContext();
        try { ClientWeb.SyncBus.publishCurrentBoard(); } catch (Throwable ignored) {}

        ClientPrefs.getInstance().ensureLoaded();
        ClientPrefs.getInstance().applyPreferencesTo(CoreStorage.getInstance());
        welcomeMessageDelayTicks = CalcBoard.Config.SHOW_WELCOME_CHAT_MESSAGE.get() && !ClientPrefs.getInstance().isWelcomeMessageSeen()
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
            ViewerEmi.Lifecycle.runWhenEmiReady(() -> ClientSearchDialog.ensureGlobalRecipesCachedAsync(null));
        } else {
            ClientSearchDialog.ensureGlobalRecipesCachedAsync(null);
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        welcomeMessageDelayTicks = -1;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof ClientGuiScreen) mc.setScreen(null);
        CalcBoard.LOGGER.info("[GTCalcBoard] [Lifecycle] Client logged out. Saving local context and retaining catalogs.");
        try { CoreStorage.getInstance().saveForCurrentContext(); } catch (Throwable t) { CalcBoard.LOGGER.warn("[GTCalcBoard] Error saving board on logout: {}", t.getMessage()); }
        try { CoreStorage.getInstance().resetToDefault(); } catch (Throwable ignored) {}
        if (CoreUtil.ModCompat.isEmiLoaded()) ViewerEmi.Lifecycle.reset();
        try { ClientWeb.SyncBus.reset(); } catch (Throwable ignored) {}
    }

    @SubscribeEvent
    public static void onRecipesUpdated(RecipesUpdatedEvent event) {
        CalcBoard.LOGGER.info("[GTCalcBoard] [Lifecycle] RecipesUpdatedEvent received. Verifying recipe fingerprint in background...");
        rescanCatalogs();
        cacheRecipesWhenViewerReady();
    }

    @SubscribeEvent
    public static void onRecipesReady(CoreModelEvents.CatalogLifecycle.RecipesReady event) {
        CalcBoard.LOGGER.info("[GTCalcBoard] [Lifecycle] RecipesReady event received ({} recipes in {}ms). Triggering multiblock & addon deep scan...",
                event.getRecipeCount(), event.getElapsedMs());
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
            ClientPrefs.getInstance().markWelcomeMessageSeen();
            ClientSearchDialog.notifyFavoritesChanged();
            ClientSearchDialog.ensureGlobalRecipesCachedAsync(null);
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
        if (CalcBoard.Keys.ADD_RECIPE_TO_BOARD.isActiveAndMatches(key)
                || (Screen.hasShiftDown() && event.getKeyCode() == GLFW.GLFW_KEY_A)) {
            double mouseX = mc.mouseHandler.xpos() * (double) mc.getWindow().getGuiScaledWidth() / (double) Math.max(1, mc.getWindow().getScreenWidth());
            double mouseY = mc.mouseHandler.ypos() * (double) mc.getWindow().getGuiScaledHeight() / (double) Math.max(1, mc.getWindow().getScreenHeight());
            if (Viewer.tryAddHoveredRecipeToBoard(screen, mouseX, mouseY)
                    || CompatAe2Gui.PatternTerm.tryHandlePatternShortcut(screen, mouseX, mouseY)) {
                event.setCanceled(true);
                return;
            }
        }

        if (CalcBoard.Keys.OPEN_BOARD.isActiveAndMatches(key)) {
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
        ClientWebIcons.Prewarmer.getInstance().tick();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            while (CalcBoard.Keys.OPEN_BOARD.consumeClick()) {} // drop presses made outside a world
            return;
        }
        if (welcomeMessageDelayTicks > 0 && --welcomeMessageDelayTicks == 0) sendWelcomeChatMessage(mc);
        while (CalcBoard.Keys.OPEN_BOARD.consumeClick()) {
            if (mc.screen == null) openBoard(null);
        }
    }

    private static void sendWelcomeChatMessage(Minecraft mc) {
        if (mc.player == null || !CalcBoard.Config.SHOW_WELCOME_CHAT_MESSAGE.get() || ClientPrefs.getInstance().isWelcomeMessageSeen()) return;
        ClientPrefs.getInstance().markWelcomeMessageSeen();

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
