package com.gtceu.calcboard.client.gui.dialog.settings;

import com.gtceu.calcboard.client.gui.BoardScreen;
import com.gtceu.calcboard.client.gui.dialog.BoardSettingsDialog;
import com.gtceu.calcboard.client.web.LocalWebServerDaemon;
import com.gtceu.calcboard.client.web.WebSyncEventBus;
import com.gtceu.calcboard.config.CalcBoardClientConfig;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * Settings tab that turns the local web dashboard on and off.
 */
public class WebSettingsTab extends AbstractSettingsTab {

    private static final int ROW_OFFSET = 12;
    private static final int ROW_HEIGHT = 20;

    public WebSettingsTab(BoardSettingsDialog dialog, BoardScreen parent) {
        super(dialog, parent);
    }

    @Override
    public void render(GuiGraphics graphics, Font font, int x, int y, int w, int h, int mouseX, int mouseY) {
        graphics.drawString(font, "§b" + Component.translatable("gui.gtcalcboard.settings.web_server_section").getString(), x, y, 0xFFFFFFFF, false);
        drawCheckbox(graphics, font, x, y + ROW_OFFSET, w, ROW_HEIGHT, mouseX, mouseY,
                Component.translatable("gui.gtcalcboard.settings.enable_web_server").getString(),
                CalcBoardClientConfig.ENABLE_LOCAL_WEB_SERVER.get());
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int x, int y, int w, int h, int button) {
        if (isInsideRow(mouseX, mouseY, x, y + ROW_OFFSET, w, ROW_HEIGHT)) {
            toggleWebServer();
            return true;
        }
        return false;
    }

    private void toggleWebServer() {
        boolean wasEnabled = CalcBoardClientConfig.ENABLE_LOCAL_WEB_SERVER.get();
        CalcBoardClientConfig.ENABLE_LOCAL_WEB_SERVER.set(!wasEnabled);
        CalcBoardClientConfig.SPEC.save();
        playClickSound();

        if (wasEnabled) {
            LocalWebServerDaemon.getInstance().stop();
        } else {
            LocalWebServerDaemon.getInstance().start();
            WebSyncEventBus.publishCurrentBoard();
        }
    }
}
