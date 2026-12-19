package com.gtceu.calcboard;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.client.settings.KeyModifier;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.IExtensionPoint;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.lwjgl.glfw.GLFW;

@Mod(CalcBoard.MOD_ID)
public class CalcBoard {
    public static final String MOD_ID = "gtcalcboard";
    public static final String GITHUB_ISSUES_URL = "https://github.com/Amvermain/GregTechCalculatorBoard/issues";
    public static final String DISCORD_INVITE_URL = "https://discord.gg/NaJWk3UjJN";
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
                        ClientPrefs.getInstance().markWelcomeMessageSeen();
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
            var daemon = ClientWeb.getInstance();
            if (!daemon.isRunning()) daemon.start();
            if (!daemon.isRunning()) {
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
}
