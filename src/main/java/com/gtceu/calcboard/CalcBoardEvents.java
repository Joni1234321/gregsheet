package com.gtceu.calcboard;

import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RecipesUpdatedEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.Optional;
import net.minecraftforge.fml.common.Mod;

import net.minecraftforge.client.event.RegisterClientCommandsEvent;

@Mod.EventBusSubscriber(modid = CalcBoard.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public class CalcBoardEvents {

    private static int welcomeMessageDelayTicks = -1;

    @SubscribeEvent
    public static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        CalcBoard.ChatCommands.register(event.getDispatcher());
    }

    @SubscribeEvent
    public static void onScreenMouseClicked(ScreenEvent.MouseButtonPressed.Pre event) {
        if (!(event.getScreen() instanceof net.minecraft.client.gui.screens.ChatScreen)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui == null || mc.gui.getChat() == null) return;

        net.minecraft.network.chat.Style style = mc.gui.getChat().getClickedComponentStyleAt(event.getMouseX(), event.getMouseY());
        if (style == null || style.getClickEvent() == null) return;

        String val = style.getClickEvent().getValue();
        if (isCalcBoardOpenCommand(val)) {
            event.setCanceled(true);
            mc.tell(() -> {
                ClientPrefs.getInstance().markWelcomeMessageSeen();
                ClientGuiScreen.openScreen(null);
            });
        }
    }

    private static boolean isCalcBoardOpenCommand(String val) {
        return "/gtcalcboard open".equals(val) || "gtcalcboard open".equals(val) || "/gtcalcboard".equals(val);
    }

    @SubscribeEvent
    public static void onClientChat(net.minecraftforge.client.event.ClientChatEvent event) {
        String msg = event.getMessage().trim();
        if (msg.equalsIgnoreCase("/gtcalcboard open") || msg.equalsIgnoreCase("/gtcalcboard")) {
            event.setCanceled(true);
            Minecraft mc = Minecraft.getInstance();
            mc.tell(() -> {
                ClientPrefs.getInstance().markWelcomeMessageSeen();
                ClientGuiScreen.openScreen(null);
            });
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(ClientPlayerNetworkEvent.LoggingIn event) {
        CalcBoard.LOGGER.info("[GTCalcBoard] [Lifecycle] Client logged in to world/server. Reloading board data and preloading catalogs...");
        // Load personal boards scoped to this world / server
        ApiStorage.getInstance().reloadForCurrentContext();
        try { com.gtceu.calcboard.ClientWeb.SyncBus.publishCurrentBoard(); } catch (Throwable ignored) {}

        // Load client-wide preferences & determine welcome chat delay
        ClientPrefs.getInstance().ensureLoaded();
        ClientPrefs.getInstance().applyPreferencesTo(ApiStorage.getInstance());
        if (CalcBoard.Config.SHOW_WELCOME_CHAT_MESSAGE.get() && !ClientPrefs.getInstance().isWelcomeMessageSeen()) {
            welcomeMessageDelayTicks = 50; // ~2.5 seconds delay after logging in
        } else {
            welcomeMessageDelayTicks = -1;
        }

        // Fast load registry-backed addons immediately (<5ms, zero memory overhead)
        ApiCatalogAddon.Catalog.getInstance().ensureFastLoaded();

        // Eagerly pre-index multiblock capabilities and 3D structures in the background so board opens instantly
        com.gtceu.calcboard.ApiCatalogMultiblocks.initializeAsync();
        ApiCatalogParts.Structures.initializeAsync();

        // Eagerly pre-index recipes as soon as recipe viewer is ready
        if (com.gtceu.calcboard.ApiUtil.ModCompat.isEmiLoaded()) {
            com.gtceu.calcboard.IntegrationEmi.Lifecycle.runWhenEmiReady(() -> {
                ClientSearchDialog.ensureGlobalRecipesCachedAsync(null);
            });
        } else {
            ClientSearchDialog.ensureGlobalRecipesCachedAsync(null);
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        welcomeMessageDelayTicks = -1;
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.screen instanceof ClientGuiScreen) {
            mc.setScreen(null);
        }
        CalcBoard.LOGGER.info("[GTCalcBoard] [Lifecycle] Client logged out. Saving local context and retaining catalogs.");
        try { ApiStorage.getInstance().saveForCurrentContext(); } catch (Throwable t) { CalcBoard.LOGGER.warn("[GTCalcBoard] Error saving board on logout: {}", t.getMessage()); }
        try { ApiStorage.getInstance().resetToDefault(); } catch (Throwable ignored) {}
        if (com.gtceu.calcboard.ApiUtil.ModCompat.isEmiLoaded()) {
            try { com.gtceu.calcboard.IntegrationEmi.Lifecycle.reset(); } catch (Throwable ignored) {}
        }
        try { com.gtceu.calcboard.ClientWeb.SyncBus.reset(); } catch (Throwable ignored) {}
    }

    @SubscribeEvent
    public static void onRecipesUpdated(RecipesUpdatedEvent event) {
        CalcBoard.LOGGER.info("[GTCalcBoard] [Lifecycle] RecipesUpdatedEvent received. Verifying recipe fingerprint in background...");
        com.gtceu.calcboard.ApiCatalogMultiblocks.initializeAsync();
        ApiCatalogParts.Structures.initializeAsync();
        ApiCatalogAddon.Catalog.getInstance().ensureFastLoadedAsync();
        if (com.gtceu.calcboard.ApiUtil.ModCompat.isEmiLoaded()) {
            com.gtceu.calcboard.IntegrationEmi.Lifecycle.runWhenEmiReady(() -> {
                ClientSearchDialog.ensureGlobalRecipesCachedAsync(null);
            });
        } else {
            ClientSearchDialog.ensureGlobalRecipesCachedAsync(null);
        }
    }

    @SubscribeEvent
    public static void onRecipesReady(ApiModelEvents.CatalogLifecycle.RecipesReady event) {
        CalcBoard.LOGGER.info(
            "[GTCalcBoard] [Lifecycle] RecipesReady event received ({} recipes in {}ms). Triggering multiblock & addon deep scan...",
            event.getRecipeCount(), event.getElapsedMs()
        );
        com.gtceu.calcboard.ApiCatalogMultiblocks.initializeAsync();
        ApiCatalogParts.Structures.initializeAsync();
        ApiCatalogAddon.Catalog.getInstance().ensureFastLoadedAsync();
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

    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void onScreenInitPost(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof ClientGuiScreen boardScreen) {
            boardScreen.clearForeignWidgets();
        }
    }

    @SubscribeEvent
    public static void onScreenKeyPressed(ScreenEvent.KeyPressed.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.screen == null || mc.player == null || mc.level == null) return;

        net.minecraft.client.gui.screens.Screen screen = event.getScreen();
        // Do not intercept if in pause, options, controls/keybinds, death, or configuration screens
        if (screen instanceof net.minecraft.client.gui.screens.PauseScreen
                || screen instanceof net.minecraft.client.gui.screens.OptionsScreen
                || screen instanceof net.minecraft.client.gui.screens.controls.KeyBindsScreen
                || screen instanceof net.minecraft.client.gui.screens.DeathScreen
                || screen.getClass().getName().toLowerCase().contains("config")) {
            return;
        }

        // Do not intercept if player is actively typing inside a text box or external recipe viewer search bar
        if (isScreenTypingActive(screen) || com.gtceu.calcboard.Integration.isAnySearchFocused()) {
            return;
        }

        // If player is already on ClientGuiScreen, let ClientGuiScreen / ClientGuiHotkeys handle keys
        if (mc.screen instanceof ClientGuiScreen) {
            return;
        }

        // Allow adding hovered recipe directly from external recipe viewers (EMI, JEI) via hotkey (Shift + A)
        boolean matchesAddRecipe = CalcBoard.Keys.ADD_RECIPE_TO_BOARD.isActiveAndMatches(com.mojang.blaze3d.platform.InputConstants.getKey(event.getKeyCode(), event.getScanCode()))
                || (net.minecraft.client.gui.screens.Screen.hasShiftDown() && event.getKeyCode() == org.lwjgl.glfw.GLFW.GLFW_KEY_A);
        if (matchesAddRecipe) {
            double mouseX = mc.mouseHandler.xpos() * (double) mc.getWindow().getGuiScaledWidth() / (double) Math.max(1, mc.getWindow().getScreenWidth());
            double mouseY = mc.mouseHandler.ypos() * (double) mc.getWindow().getGuiScaledHeight() / (double) Math.max(1, mc.getWindow().getScreenHeight());
            if (com.gtceu.calcboard.Integration.tryAddHoveredRecipeToBoard(screen, mouseX, mouseY)) {
                event.setCanceled(true);
                return;
            }
            if (com.gtceu.calcboard.IntegrationAe2Gui.PatternTerm.tryHandlePatternShortcut(screen, mouseX, mouseY)) {
                event.setCanceled(true);
                return;
            }
        }

        // Allow opening Calculator Board directly from inventory, chests, crafting tables, etc.
        if (CalcBoard.Keys.OPEN_BOARD.isActiveAndMatches(com.mojang.blaze3d.platform.InputConstants.getKey(event.getKeyCode(), event.getScanCode()))) {
            welcomeMessageDelayTicks = -1;
            ClientPrefs.getInstance().markWelcomeMessageSeen();
            ClientGuiScreen.openScreen(screen);
            event.setCanceled(true);
        }
    }

    private static boolean isScreenTypingActive(net.minecraft.client.gui.screens.Screen screen) {
        if (screen == null) return false;
        if (isWidgetFocusedAndTyping(screen.getFocused(), 0)) {
            return true;
        }
        for (var child : screen.children()) {
            if (isWidgetFocusedAndTyping(child, 0)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isWidgetFocusedAndTyping(net.minecraft.client.gui.components.events.GuiEventListener listener, int depth) {
        if (listener == null || depth > 4) return false;
        if (listener instanceof net.minecraft.client.gui.components.EditBox editBox) {
            return editBox.canConsumeInput() || editBox.isFocused();
        }
        if (listener instanceof net.minecraft.client.gui.components.events.ContainerEventHandler container) {
            return isContainerFocusedAndTyping(container, depth);
        }
        if (!listener.isFocused()) return false;
        if (listener instanceof net.minecraft.client.gui.components.AbstractButton) return false;
        return isCustomTypingWidget(listener);
    }

    private static boolean isContainerFocusedAndTyping(net.minecraft.client.gui.components.events.ContainerEventHandler container, int depth) {
        if (isWidgetFocusedAndTyping(container.getFocused(), depth + 1)) {
            return true;
        }
        for (var child : container.children()) {
            if (child != container && child.isFocused() && isWidgetFocusedAndTyping(child, depth + 1)) {
                return true;
            }
        }
        return false;
    }

    private static final ClassValue<Optional<Method>> CAN_CONSUME_INPUT_CACHE = new ClassValue<>() {
        @Override
        protected Optional<Method> computeValue(Class<?> type) {
            try {
                Method m = type.getMethod("canConsumeInput");
                m.setAccessible(true);
                return Optional.of(m);
            } catch (NoSuchMethodException ignored) {
                return Optional.empty();
            } catch (Throwable ignored) {
                return Optional.empty();
            }
        }
    };

    private static final ClassValue<Boolean> TYPING_CLASS_NAME_CACHE = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            String name = type.getSimpleName().toLowerCase(Locale.ROOT);
            return name.endsWith("editbox") || name.endsWith("textfield") || name.endsWith("searchbox") || name.endsWith("inputbox")
                    || name.contains("search") || name.contains("filter");
        }
    };

    private static boolean isCustomTypingWidget(net.minecraft.client.gui.components.events.GuiEventListener listener) {
        if (listener == null) return false;
        Class<?> cls = listener.getClass();
        Optional<Method> opt = CAN_CONSUME_INPUT_CACHE.get(cls);
        if (opt.isPresent()) {
            try {
                if (Boolean.TRUE.equals(opt.get().invoke(listener))) return true;
            } catch (Throwable ignored) {}
        }
        return TYPING_CLASS_NAME_CACHE.get(cls);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            ClientWebIcons.Prewarmer.getInstance().tick();
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.player == null || mc.level == null) {
                while (CalcBoard.Keys.OPEN_BOARD.consumeClick()) {
                    // Drain clicks while outside world
                }
                return;
            }

            if (welcomeMessageDelayTicks > 0) {
                welcomeMessageDelayTicks--;
                if (welcomeMessageDelayTicks == 0) {
                    sendWelcomeChatMessage(mc);
                }
            }

            while (CalcBoard.Keys.OPEN_BOARD.consumeClick()) {
                if (mc.screen == null) {
                    welcomeMessageDelayTicks = -1;
                    ClientPrefs.getInstance().markWelcomeMessageSeen();
                    ClientGuiScreen.openScreen(null);
                }
            }
        }
    }

    private static void sendWelcomeChatMessage(Minecraft mc) {
        if (mc.player == null) return;
        if (!CalcBoard.Config.SHOW_WELCOME_CHAT_MESSAGE.get()) return;
        if (ClientPrefs.getInstance().isWelcomeMessageSeen()) return;

        ClientPrefs.getInstance().markWelcomeMessageSeen();

        var prefix = net.minecraft.network.chat.Component.translatable("gtcalcboard.chat.welcome.prefix")
                .withStyle(net.minecraft.ChatFormatting.AQUA, net.minecraft.ChatFormatting.BOLD);

        var keyComponent = net.minecraft.network.chat.Component.keybind("key.gtcalcboard.open_board")
                .withStyle(net.minecraft.ChatFormatting.YELLOW, net.minecraft.ChatFormatting.BOLD);

        var text = net.minecraft.network.chat.Component.translatable("gtcalcboard.chat.welcome.text", keyComponent)
                .withStyle(net.minecraft.ChatFormatting.GRAY);

        var openBtn = net.minecraft.network.chat.Component.translatable("gtcalcboard.chat.welcome.open_button")
                .withStyle(style -> style
                        .withColor(net.minecraft.ChatFormatting.GREEN)
                        .withUnderlined(true)
                        .withClickEvent(new net.minecraft.network.chat.ClickEvent(
                                net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND,
                                "/gtcalcboard open"
                        ))
                        .withHoverEvent(new net.minecraft.network.chat.HoverEvent(
                                net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT,
                                net.minecraft.network.chat.Component.translatable("gtcalcboard.chat.welcome.open_button.tooltip")
                        ))
                );

        var fullMessage = net.minecraft.network.chat.Component.empty()
                .append(prefix)
                .append(net.minecraft.network.chat.Component.literal(" "))
                .append(text)
                .append(net.minecraft.network.chat.Component.literal(" "))
                .append(openBtn);

        mc.player.sendSystemMessage(fullMessage);
    }
}



