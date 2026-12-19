package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

public final class ClientGuiWidgets {
    private ClientGuiWidgets() {}

    public static class StatusBar {

        public static final int BAR_HEIGHT = 20;
        private final ClientGui.ScreenContext screen;

        private int pauseChipX = 0;
        private int pauseChipW = 0;

        public StatusBar(ClientGui.ScreenContext screen) {
            this.screen = screen;
        }

        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
            int width = screen.getScreenWidth();
            int height = screen.getScreenHeight();
            int y = height - BAR_HEIGHT;

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 320.0f);

            renderBackground(graphics, width, y);

            Font font = Minecraft.getInstance().font;
            renderLeftStatus(graphics, font, y);
            renderCenterShortcuts(graphics, font, width, y);
            renderRightChips(graphics, font, width, y, mouseX, mouseY);

            graphics.pose().popPose();
        }

        private void renderBackground(GuiGraphics graphics, int width, int y) {
            graphics.fill(0, y, width, y + BAR_HEIGHT, 0xF50B1120);
            graphics.fill(0, y, width, y + 1, 0xFF1E293B);
        }

        private void renderLeftStatus(GuiGraphics graphics, Font font, int y) {
            int selectedCount = screen.getSelectedNodeIds().size();
            String text;
            if (selectedCount > 0) {
                text = Component.translatable("gui.gtcalcboard.statusbar.selected_nodes", selectedCount).getString();
            } else {
                int nodeCount = screen.getGraph().getNodes().size();
                int wireCount = screen.getGraph().getConnections().size();
                text = Component.translatable("gui.gtcalcboard.statusbar.total_nodes", nodeCount, wireCount).getString();
            }
            graphics.drawString(font, "● " + text, 8, y + 6, 0xFF94A3B8, false);
        }

        private void renderCenterShortcuts(GuiGraphics graphics, Font font, int width, int y) {
            if (width < 520) {
                return;
            }
            String hint = Component.translatable("gui.gtcalcboard.statusbar.hint_shortcuts").getString();
            int hintW = font.width(hint);
            int hintX = (width - hintW) / 2;
            graphics.drawString(font, hint, hintX, y + 6, 0xFF64748B, false);
        }

        private void renderRightChips(GuiGraphics graphics, Font font, int width, int y, int mouseX, int mouseY) {
            renderPauseChip(graphics, font, y, width - 8, mouseX, mouseY);
        }

        private int renderPauseChip(GuiGraphics graphics, Font font, int y, int rightEdge, int mouseX, int mouseY) {
            Minecraft mc = Minecraft.getInstance();
            if (!mc.hasSingleplayerServer()) {
                this.pauseChipW = 0;
                return rightEdge;
            }

            boolean isPaused = ApiStorage.getInstance().isPauseGameInSingleplayer();
            String pauseIcon = isPaused ? "⏸" : "▶";
            int chipW = 20;
            int chipX = rightEdge - chipW;

            this.pauseChipX = chipX;
            this.pauseChipW = chipW;

            boolean hovered = mouseX >= chipX && mouseX <= chipX + chipW && mouseY >= y + 2 && mouseY <= y + BAR_HEIGHT - 2;
            int bg = hovered ? 0xFF334155 : (isPaused ? 0xFF1E293B : 0xFF0F172A);
            int border = isPaused ? 0xFF38BDF8 : 0xFF334155;

            graphics.fill(chipX, y + 2, chipX + chipW, y + BAR_HEIGHT - 2, bg);
            graphics.renderOutline(chipX, y + 2, chipW, BAR_HEIGHT - 4, border);
            graphics.drawCenteredString(font, pauseIcon, chipX + chipW / 2, y + 6, isPaused ? 0xFF38BDF8 : 0xFF94A3B8);

            return chipX - 6;
        }

        public void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            int y = screen.getScreenHeight() - BAR_HEIGHT;
            if (mouseY < y + 2 || mouseY > y + BAR_HEIGHT - 2 || !isInside(mouseX, pauseChipX, pauseChipW)) return;
            ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable("gui.gtcalcboard.tooltip.btn_pause_toggle"), mouseX, mouseY, screen.getScreenWidth(), screen.getScreenHeight());
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            int y = screen.getScreenHeight() - BAR_HEIGHT;
            if (mouseY < y || mouseY > screen.getScreenHeight() || button != 0) {
                return false;
            }

            if (isInside(mouseX, pauseChipX, pauseChipW)) {
                boolean nextVal = !ApiStorage.getInstance().isPauseGameInSingleplayer();
                ApiStorage.getInstance().setPauseGameInSingleplayer(nextVal);
                screen.rebuildBoardWidgets();
                screen.markSummaryDirty();
                String statusStr = nextVal ? "ON" : "OFF";
                Notice.show(Component.literal("§e⚙ ").append(Component.translatable("gui.gtcalcboard.toast.pause_toggle_hint", statusStr)));
                return true;
            }

            return true;
        }

        private boolean isInside(double x, int startX, int width) {
            return width > 0 && x >= startX && x <= startX + width;
        }
    }

    public static class BoardEditBox extends MultiLineEditBox {

        public BoardEditBox(Font font, int x, int y, int width, int height, Component placeholder, Component narration) {
            super(font, x, y, width, height, placeholder, narration);
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
            if (!this.visible) return;

            this.renderBackground(graphics);
            ClientGui.Scissor.enableScissor(graphics, this.getX() + 1, this.getY() + 1, this.getX() + this.width - 1, this.getY() + this.height - 1);
            graphics.pose().pushPose();
            graphics.pose().translate(0.0D, -this.scrollAmount(), 0.0D);
            this.renderContents(graphics, mouseX, mouseY, partialTicks);
            graphics.pose().popPose();
            ClientGui.Scissor.disableScissor(graphics);
            this.renderDecorations(graphics);
        }
    }

    /**
     * Global on-screen toast notification renderer for calculator board actions.
     * Renders brightly and clearly on top of all UI layers with smooth fade animation.
     */
    public static final class Notice {

        private static Component currentMessage = null;
        private static long showTimestamp = 0;
        private static final long DURATION_MS = 2200;
        private static final long FADE_MS = 250;

        private Notice() {}

        /**
         * Shows a toast message on the calculator board HUD.
         */
        public static void show(Component message) {
            if (message == null) return;
            currentMessage = message;
            showTimestamp = System.currentTimeMillis();

            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.player != null && mc.screen == null) {
                mc.player.displayClientMessage(message, true);
            }
        }

        public static void show(String translationKey, Object... args) {
            show(Component.translatable(translationKey, args));
        }

        /**
         * Renders the active toast at the top-center of the screen.
         */
        public static void render(GuiGraphics graphics, Font font, int screenWidth, int screenHeight) {
            if (currentMessage == null) return;

            long elapsed = System.currentTimeMillis() - showTimestamp;
            if (elapsed >= DURATION_MS) {
                currentMessage = null;
                return;
            }

            float alpha = 1.0f;
            if (elapsed < FADE_MS) {
                alpha = (float) elapsed / FADE_MS;
            } else if (elapsed > DURATION_MS - FADE_MS) {
                alpha = (float) (DURATION_MS - elapsed) / FADE_MS;
            }
            alpha = Math.max(0.0f, Math.min(1.0f, alpha));
            int alphaInt = (int) (alpha * 255);
            if (alphaInt <= 4) return;

            int msgW = font.width(currentMessage);
            int padX = 14;
            int boxW = msgW + padX * 2;
            int boxH = 22;
            int boxX = (screenWidth - boxW) / 2;
            int boxY = screenHeight - 48; // Bottom-center: avoids top menu bar & side overlays

            graphics.pose().pushPose();

            // 1. Drop shadow & background card
            int bgAlpha = Math.min(0xF2, (int) (0xF2 * alpha));
            int bgColor = (bgAlpha << 24) | 0x181C26;
            int borderColor = (alphaInt << 24) | 0x4E5D7A;
            int shadowColor = (Math.min(0x80, (int) (0x80 * alpha)) << 24);

            graphics.fill(boxX + 2, boxY + 2, boxX + boxW + 2, boxY + boxH + 2, shadowColor);
            graphics.fill(boxX, boxY, boxX + boxW, boxY + boxH, bgColor);
            graphics.renderOutline(boxX, boxY, boxW, boxH, borderColor);

            // 2. High-contrast text
            int textColor = (alphaInt << 24) | 0xFFFFFF;
            graphics.drawCenteredString(font, currentMessage, boxX + boxW / 2, boxY + (boxH - 8) / 2, textColor);

            graphics.pose().popPose();
        }
    }

    /**
     * Collapsible Favorites Dock Widget located at the Top-Left of ClientGuiScreen.
     * Safely isolated from EMI bytecode via {@link FavoritesDockHandler} to prevent NoClassDefFoundError when EMI is absent.
     */
    public static class FavoritesDock {

        private final ClientGui.ScreenContext screen;
        private boolean expanded;
        private final FavoritesDockHandler handler;

        public FavoritesDock(ClientGui.ScreenContext screen) {
            this.screen = screen;
            this.expanded = ApiStorage.getInstance().isFavoritesDockExpanded();
            this.handler = ApiUtil.ModCompat.isEmiLoaded() ? createEmiHandler(screen) : null;
        }

        private FavoritesDockHandler createEmiHandler(ClientGui.ScreenContext screen) {
            return new com.gtceu.calcboard.IntegrationEmiFavorites(this, screen);
        }

        public boolean isExpanded() {
            return expanded;
        }

        public void setExpanded(boolean expanded) {
            this.expanded = expanded;
            ApiStorage.getInstance().setFavoritesDockExpanded(expanded);
            if (expanded && screen != null && screen.getPageBrowserDrawer() != null && screen.getPageBrowserDrawer().isOpen()) {
                screen.getPageBrowserDrawer().setOpen(false);
            }
            if (!expanded && handler != null) {
                handler.closeFlyout();
                handler.resetScrollBarDrag();
            }
        }

        public void closeFlyout() {
            if (handler != null) {
                handler.closeFlyout();
            }
        }

        public void toggle() {
            setExpanded(!this.expanded);
        }

        public boolean isEmiLoading() {
            if (!ApiUtil.ModCompat.isEmiLoaded() || handler == null) {
                return false;
            }
            return handler.isEmiLoading();
        }

        public static void clearCache() {
            if (ApiUtil.ModCompat.isEmiLoaded()) {
                com.gtceu.calcboard.IntegrationEmiFavorites.clearCache();
            }
        }

        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (!ApiUtil.ModCompat.isEmiLoaded() || handler == null) {
                return;
            }
            handler.render(graphics, mouseX, mouseY, partialTick);
        }

        public void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            if (!ApiUtil.ModCompat.isEmiLoaded() || handler == null) {
                return;
            }
            if (isDrawerOpen()) {
                return;
            }
            handler.renderTooltips(graphics, font, mouseX, mouseY);
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!ApiUtil.ModCompat.isEmiLoaded() || handler == null) {
                return false;
            }
            if (isDrawerOpen()) {
                return false;
            }
            return handler.keyPressed(keyCode, scanCode, modifiers);
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!ApiUtil.ModCompat.isEmiLoaded() || handler == null) {
                return false;
            }
            if (isDrawerOpen()) {
                return false;
            }
            return handler.mouseClicked(mouseX, mouseY, button);
        }

        public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
            if (!ApiUtil.ModCompat.isEmiLoaded() || handler == null) {
                return false;
            }
            if (isDrawerOpen()) {
                return false;
            }
            return handler.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        }

        public boolean mouseReleased(double mouseX, double mouseY, int button) {
            if (!ApiUtil.ModCompat.isEmiLoaded() || handler == null) {
                return false;
            }
            if (isDrawerOpen()) {
                return false;
            }
            return handler.mouseReleased(mouseX, mouseY, button);
        }

        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (!ApiUtil.ModCompat.isEmiLoaded() || handler == null) {
                return false;
            }
            if (isDrawerOpen()) {
                return false;
            }
            return handler.mouseScrolled(mouseX, mouseY, delta);
        }

        private boolean isDrawerOpen() {
            return screen.getPageBrowserDrawer() != null && screen.getPageBrowserDrawer().isOpen();
        }
    }

    /**
     * Interface representing favorites dock implementation actions.
     * Decouples client widget logic from mod-specific recipe viewer APIs like EMI.
     */
    public interface FavoritesDockHandler {

        void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick);

        void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY);

        boolean keyPressed(int keyCode, int scanCode, int modifiers);

        boolean mouseClicked(double mouseX, double mouseY, int button);

        boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY);

        boolean mouseReleased(double mouseX, double mouseY, int button);

        boolean mouseScrolled(double mouseX, double mouseY, double delta);

        void closeFlyout();

        void resetScrollBarDrag();

        boolean isEmiLoading();
    }

    /**
     * Dropdown popup modal displaying hidden input/output ports for a ApiModelNode,
     * allowing selective unhiding upon clicking.
     */
    public static class HiddenPortsPopup {

        public record HiddenPortEntry(boolean isInput, int portIndex, ApiModelRecipe.Stack stack) {}

        private final ClientGuiNode widget;
        private boolean visible = false;

        public HiddenPortsPopup(ClientGuiNode widget) {
            this.widget = widget;
        }

        public boolean isVisible() {
            return visible;
        }

        public void setVisible(boolean visible) {
            this.visible = visible;
        }

        public void toggle() {
            this.visible = !this.visible;
        }

        public void close() {
            this.visible = false;
        }

        public boolean isPointInside(double mouseX, double mouseY) {
            if (!visible) return false;
            int px = getPopupX();
            int py = getPopupY();
            int pw = getPopupWidth();
            int ph = getPopupHeight();
            return mouseX >= px && mouseX <= px + pw && mouseY >= py && mouseY <= py + ph;
        }

        public List<HiddenPortEntry> getHiddenPorts() {
            List<HiddenPortEntry> list = new ArrayList<>();
            ApiModelNode node = widget.getNode();
            for (int idx : node.getHiddenInputIndices()) {
                if (idx >= 0 && idx < node.getInputs().size()) {
                    list.add(new HiddenPortEntry(true, idx, node.getInputs().get(idx)));
                }
            }
            for (int idx : node.getHiddenOutputIndices()) {
                if (idx >= 0 && idx < node.getOutputs().size()) {
                    list.add(new HiddenPortEntry(false, idx, node.getOutputs().get(idx)));
                }
            }
            return list;
        }

        public int getPopupWidth() {
            return 170;
        }

        public int getPopupHeight() {
            List<HiddenPortEntry> list = getHiddenPorts();
            return 22 + Math.max(1, list.size()) * 20 + 4;
        }

        public int getPopupX() {
            int x = (int) widget.getNode().getPosX();
            int w = widget.getWidth();
            return x + w - getPopupWidth() - 4;
        }

        public int getPopupY() {
            int y = (int) widget.getNode().getPosY();
            int h = widget.getHeight();
            return y + h + 2;
        }

        public void render(GuiGraphics graphics, int mouseX, int mouseY) {
            if (!visible) return;
            List<HiddenPortEntry> ports = getHiddenPorts();
            if (ports.isEmpty()) {
                visible = false;
                return;
            }

            int px = getPopupX();
            int py = getPopupY();
            int pw = getPopupWidth();
            int ph = getPopupHeight();

            // Background
            graphics.fill(px, py, px + pw, py + ph, 0xF0101726);
            graphics.renderOutline(px, py, pw, ph, 0xFF4A90E2);

            Font font = Minecraft.getInstance().font;
            String title = Component.translatable("gui.gtcalcboard.hidden_port_popup_title").getString() + " (" + ports.size() + ")";
            graphics.drawString(font, title, px + 6, py + 6, 0xFF55FFFF, false);

            int rowY = py + 20;
            for (int i = 0; i < ports.size(); i++) {
                HiddenPortEntry entry = ports.get(i);
                boolean isHover = mouseX >= px + 2 && mouseX <= px + pw - 2 && mouseY >= rowY && mouseY <= rowY + 18;

                if (isHover) {
                    graphics.fill(px + 3, rowY, px + pw - 3, rowY + 18, 0x553388FF);
                    graphics.renderOutline(px + 3, rowY, pw - 6, 18, 0xFF66BBFF);
                }

                // [IN] or [OUT] badge
                String ioTag = entry.isInput ? "§9[IN]" : "§a[OUT]";
                graphics.drawString(font, ioTag, px + 6, rowY + 5, 0xFFFFFFFF, false);

                // Icon
                ClientRender.Ingredients.render(graphics, entry.stack, px + 40, rowY + 1);

                // Item/Fluid name
                String name = entry.stack.getDisplayName();
                int maxChars = 14;
                if (name.length() > maxChars) {
                    name = name.substring(0, maxChars - 1) + "…";
                }
                graphics.drawString(font, name, px + 60, rowY + 5, isHover ? 0xFFFFFF55 : 0xFFE0E0E0, false);

                // Unhide button / icon [+]
                graphics.drawString(font, "§a●", px + pw - 14, rowY + 5, 0xFF55FF55, false);

                rowY += 20;
            }
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!visible) return false;
            if (button != 0) return false;

            List<HiddenPortEntry> ports = getHiddenPorts();
            if (ports.isEmpty()) {
                visible = false;
                return false;
            }

            int px = getPopupX();
            int py = getPopupY();
            int pw = getPopupWidth();
            int ph = getPopupHeight();

            if (mouseX < px || mouseX > px + pw || mouseY < py || mouseY > py + ph) {
                visible = false;
                return false;
            }

            int rowY = py + 20;
            for (int i = 0; i < ports.size(); i++) {
                HiddenPortEntry entry = ports.get(i);
                if (mouseX >= px + 2 && mouseX <= px + pw - 2 && mouseY >= rowY && mouseY <= rowY + 18) {
                    ApiModelNode node = widget.getNode();
                    if (entry.isInput) {
                        node.unhideInputPort(entry.portIndex);
                    } else {
                        node.unhideOutputPort(entry.portIndex);
                    }
                    widget.invalidateCache();
                    if (widget.getParent() != null) {
                        widget.getParent().markSummaryDirty();
                    }
                    if (node.getTotalHiddenCount() <= 0) {
                        visible = false;
                    }
                    return true;
                }
                rowY += 20;
            }

            return true;
        }
    }

    /**
     * HUD overlay widget for rendering keyboard shortcut cheatsheet and quick action guides on the canvas.
     */
    public static class HotkeyHud {
        private final ClientGui.ScreenContext screen;
        private boolean expanded;

        private static final int EXPANDED_WIDTH = 195;
        private static final int EXPANDED_HEIGHT = 244;

        private double scrollY = 0;

        public HotkeyHud(ClientGui.ScreenContext screen) {
            this.screen = screen;
            this.expanded = ApiStorage.getInstance().isHotkeyHudExpanded();
        }

        public boolean isExpanded() {
            return expanded;
        }

        public void setExpanded(boolean expanded) {
            this.expanded = expanded;
            ApiStorage.getInstance().setHotkeyHudExpanded(expanded);
        }

        public void toggle() {
            setExpanded(!this.expanded);
        }

        private int getPanelX() {
            return ActivityBar.BAR_WIDTH + 4;
        }

        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (!expanded) {
                return;
            }

            Font font = Minecraft.getInstance().font;
            int screenW = screen.getScreenWidth();
            int screenH = screen.getScreenHeight();

            int bottomOffset = getBottomOffset();
            int panelX = getPanelX();
            int panelH = Math.min(EXPANDED_HEIGHT, screenH - bottomOffset - 16);
            int panelY = screenH - panelH - bottomOffset;

            graphics.fill(panelX, panelY, panelX + EXPANDED_WIDTH, panelY + panelH, 0xEE0B1120);
            graphics.renderOutline(panelX, panelY, EXPANDED_WIDTH, panelH, 0xFF1E293B);

            graphics.fill(panelX, panelY, panelX + EXPANDED_WIDTH, panelY + 16, 0xFF1E293B);
            String title = Component.translatable("gui.gtcalcboard.hotkey_hud.title").getString();
            graphics.drawString(font, title, panelX + 6, panelY + 4, 0xFF38BDF8, false);

            int minBtnX = panelX + EXPANDED_WIDTH - 14;
            int minBtnY = panelY + 2;
            boolean minHovered = mouseX >= minBtnX && mouseX <= minBtnX + 12 && mouseY >= minBtnY && mouseY <= minBtnY + 12;
            graphics.drawString(font, "x", minBtnX + 2, minBtnY + 2, minHovered ? 0xFFFF5555 : 0xFF64748B, false);

            int tutBtnX = minBtnX - 14;
            int tutBtnY = panelY + 2;
            boolean tutHovered = mouseX >= tutBtnX && mouseX <= tutBtnX + 12 && mouseY >= tutBtnY && mouseY <= tutBtnY + 12;
            graphics.drawString(font, "▶", tutBtnX + 2, tutBtnY + 2, tutHovered ? 0xFF00FF88 : 0xFF10B981, false);

            int contentH = panelH - 20;
            int totalContentH = 21 * 12 + 4;
            int maxScrollY = Math.max(0, totalContentH - contentH);
            scrollY = Math.max(0, Math.min(maxScrollY, scrollY));

            ClientGui.Scissor.enableScissor(graphics, panelX + 1, panelY + 18, panelX + EXPANDED_WIDTH - 1, panelY + panelH - 2);

            int curY = panelY + 20 - (int) scrollY;
            renderKeyLine(graphics, font, panelX + 6, curY, "Tab", "gui.gtcalcboard.hotkey_hud.browser");
            curY += 12;
            renderKeyLine(graphics, font, panelX + 6, curY, "Ctrl + K / P", "gui.gtcalcboard.hotkey_hud.quick_jump");
            curY += 12;
            renderKeyLine(graphics, font, panelX + 6, curY, "B", "gui.gtcalcboard.hotkey_hud.balance");
            curY += 12;
            renderKeyLine(graphics, font, panelX + 6, curY, "Shift+B / M", "gui.gtcalcboard.hotkey_hud.bom");
            curY += 12;
            renderKeyLine(graphics, font, panelX + 6, curY, "T", "gui.gtcalcboard.hotkey_hud.time_unit");
            curY += 12;
            renderKeyLine(graphics, font, panelX + 6, curY, "Shift + T", "gui.gtcalcboard.hotkey_hud.fluid_unit");
            curY += 12;
            renderKeyLine(graphics, font, panelX + 6, curY, "G", "gui.gtcalcboard.hotkey_hud.grid_snap");
            curY += 12;
            renderKeyLine(graphics, font, panelX + 6, curY, "Alt + R", "gui.gtcalcboard.auto_ratio");
            curY += 12;
            renderKeyLine(graphics, font, panelX + 6, curY, "Shift + C", "gui.gtcalcboard.auto_connect");
            curY += 12;
            renderKeyLine(graphics, font, panelX + 6, curY, "J", "gui.gtcalcboard.hotkey_hud.junction");
            curY += 12;
            renderKeyLine(graphics, font, panelX + 6, curY, "N", "gui.gtcalcboard.hotkey_hud.note");
            curY += 12;
            renderKeyLine(graphics, font, panelX + 6, curY, "Space / Dbl-Click", "gui.gtcalcboard.hotkey_hud.add");
            curY += 12;
            renderKeyLine(graphics, font, panelX + 6, curY, "Shift + Drag", "gui.gtcalcboard.hotkey_hud.shift_wire");
            curY += 12;
            renderKeyLine(graphics, font, panelX + 6, curY, "Ctrl + G", "gui.gtcalcboard.hotkey_hud.frame");
            curY += 12;
            renderKeyLine(graphics, font, panelX + 6, curY, "Ctrl + Shift + S", "gui.gtcalcboard.hotkey_hud.shared_machine");
            curY += 12;
            renderKeyLine(graphics, font, panelX + 6, curY, "Ctrl + Shift + G", "gui.gtcalcboard.hotkey_hud.group");
            curY += 12;
            renderKeyLine(graphics, font, panelX + 6, curY, "Ctrl + Z / Y", "gui.gtcalcboard.hotkey_hud.undo_redo");
            curY += 12;
            renderKeyLine(graphics, font, panelX + 6, curY, "Ctrl + C / V / X", "gui.gtcalcboard.hotkey_hud.clipboard");
            curY += 12;
            renderKeyLine(graphics, font, panelX + 6, curY, "Home / F", "gui.gtcalcboard.hotkey_hud.fit_view");
            curY += 12;
            renderKeyLine(graphics, font, panelX + 6, curY, "Right-Click Wire", "gui.gtcalcboard.hotkey_hud.sever");
            curY += 12;
            renderKeyLine(graphics, font, panelX + 6, curY, "Delete", "gui.gtcalcboard.hotkey_hud.delete");

            ClientGui.Scissor.disableScissor(graphics);

            if (tutHovered) {
                com.gtceu.calcboard.ClientRenderTooltips.Board.renderTooltip(
                    graphics, font, Component.translatable("gui.gtcalcboard.tutorial_btn"), mouseX, mouseY, screenW, screenH
                );
            }
        }

        private void renderKeyLine(GuiGraphics graphics, Font font, int x, int y, String key, String langKey) {
            graphics.drawString(font, key, x, y, 0xFFE2E8F0, false);
            String desc = Component.translatable(langKey).getString();
            int descW = font.width(desc);
            int targetX = x + EXPANDED_WIDTH - 12 - descW;
            graphics.drawString(font, desc, targetX, y, 0xFF94A3B8, false);
        }

        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (!expanded) return false;
            int screenH = screen.getScreenHeight();
            int bottomOffset = getBottomOffset();
            int panelX = getPanelX();
            int panelH = Math.min(EXPANDED_HEIGHT, screenH - bottomOffset - 16);
            int panelY = screenH - panelH - bottomOffset;
            int contentH = panelH - 20;
            int totalContentH = 21 * 12 + 4;
            int maxScrollY = Math.max(0, totalContentH - contentH);
            if (maxScrollY > 0 && mouseX >= panelX && mouseX <= panelX + EXPANDED_WIDTH && mouseY >= panelY && mouseY <= panelY + panelH) {
                scrollY = Math.max(0, Math.min(maxScrollY, scrollY - delta * 12.0));
                return true;
            }
            return false;
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!expanded) {
                return false;
            }

            int screenW = screen.getScreenWidth();
            int screenH = screen.getScreenHeight();
            int bottomOffset = getBottomOffset();
            int panelX = getPanelX();
            int panelH = Math.min(EXPANDED_HEIGHT, screenH - bottomOffset - 16);
            int panelY = screenH - panelH - bottomOffset;

            if (mouseX >= panelX && mouseX <= panelX + EXPANDED_WIDTH && mouseY >= panelY && mouseY <= panelY + panelH) {
                int minBtnX = panelX + EXPANDED_WIDTH - 14;
                int minBtnY = panelY + 2;
                if (mouseX >= minBtnX && mouseX <= minBtnX + 12 && mouseY >= minBtnY && mouseY <= minBtnY + 12) {
                    setExpanded(false);
                    return true;
                }

                int tutBtnX = minBtnX - 14;
                int tutBtnY = panelY + 2;
                if (mouseX >= tutBtnX && mouseX <= tutBtnX + 12 && mouseY >= tutBtnY && mouseY <= tutBtnY + 12) {
                    setExpanded(false);
                    com.gtceu.calcboard.ClientTutorial.getInstance().startTutorial(screen);
                    return true;
                }
                return true;
            }

            return false;
        }

        private int getBottomOffset() {
            return StatusBar.BAR_HEIGHT + 6;
        }
    }

    /**
     * Drill-down popup dialog displaying per-page production and consumption contributions for a specific item/fluid.
     */
    public static class ContributionPopup {
        private boolean visible = false;
        private ApiModelRecipe.Stack targetStack = null;
        private List<ApiSolverSummary.GlobalSummary.PageContribution> contributions = null;
        private double netRate = 0.0;
        private double scrollY = 0;
        private double maxScrollY = 0;

        private static final int POPUP_WIDTH = 280;
        private static final int POPUP_HEIGHT = 200;

        public boolean isVisible() {
            return visible;
        }

        public void open(ApiModelRecipe.Stack stack, List<ApiSolverSummary.GlobalSummary.PageContribution> contributions, double netRate) {
            this.targetStack = stack;
            this.contributions = contributions;
            this.netRate = netRate;
            this.scrollY = 0;
            this.visible = true;
        }

        public void close() {
            this.visible = false;
            this.targetStack = null;
            this.contributions = null;
        }

        public void render(GuiGraphics graphics, int screenWidth, int screenHeight, int mouseX, int mouseY) {
            if (!visible || targetStack == null) return;

            Font font = Minecraft.getInstance().font;
            int px = (screenWidth - POPUP_WIDTH) / 2;
            int py = (screenHeight - POPUP_HEIGHT) / 2;

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 750.0f);

            // Dim background overlay
            graphics.fill(0, 0, screenWidth, screenHeight, 0x77000000);

            // Main Container Background & Border
            graphics.fill(px, py, px + POPUP_WIDTH, py + POPUP_HEIGHT, 0xF5131822);
            graphics.renderOutline(px, py, POPUP_WIDTH, POPUP_HEIGHT, 0xFF00E5FF);

            // Header Bar
            graphics.fill(px, py, px + POPUP_WIDTH, py + 26, 0xFF1C2433);
            graphics.renderOutline(px, py, POPUP_WIDTH, 26, 0xFF2D3B55);

            // Stack Icon & Title
            ClientRender.Ingredients.render(graphics, targetStack, px + 6, py + 4);
            String title = targetStack.getDisplayName();
            if (font.width(title) > POPUP_WIDTH - 52) {
                title = font.plainSubstrByWidth(title, POPUP_WIDTH - 56) + "..";
            }
            graphics.drawString(font, "§f" + title, px + 26, py + 8, 0xFFFFFFFF, false);

            // Close Button [✕]
            int closeX = px + POPUP_WIDTH - 20;
            int closeY = py + 5;
            boolean closeHover = mouseX >= closeX && mouseX <= closeX + 16 && mouseY >= closeY && mouseY <= closeY + 16;
            graphics.fill(closeX, closeY, closeX + 16, closeY + 16, closeHover ? 0xFF992222 : 0xFF2A3345);
            graphics.renderOutline(closeX, closeY, 16, 16, closeHover ? 0xFFFF4444 : 0xFF4A5A78);
            graphics.drawCenteredString(font, "✕", closeX + 8, closeY + 4, closeHover ? 0xFFFFFFFF : 0xFFAAAAAA);

            // Sub-header label: Page Contribution Breakdown
            int contentY = py + 30;
            int contentH = POPUP_HEIGHT - 64;
            graphics.drawString(font, "§7" + Component.translatable("gui.gtcalcboard.global_balance.breakdown_header").getString(), px + 8, contentY, 0xFFAAAAAA, false);

            int listY = contentY + 12;
            int listH = contentH - 12;

            int rowHeight = 22;
            int totalListHeight = (contributions != null ? contributions.size() : 0) * rowHeight;
            maxScrollY = Math.max(0, totalListHeight - listH);
            scrollY = Math.max(0, Math.min(maxScrollY, scrollY));

            ClientGui.Scissor.enableScissor(graphics, px + 4, listY, px + POPUP_WIDTH - 4, listY + listH);

            int curY = listY - (int) scrollY;
            if (contributions == null || contributions.isEmpty()) {
                graphics.drawString(font, "  §8" + Component.translatable("gui.gtcalcboard.none").getString(), px + 8, curY + 6, 0xFF888888, false);
            } else {
                for (ApiSolverSummary.GlobalSummary.PageContribution contrib : contributions) {
                    if (curY >= listY - rowHeight && curY <= listY + listH) {
                        renderContributionRow(graphics, font, px, curY, contrib);
                    }
                    curY += rowHeight;
                }
            }

            ClientGui.Scissor.disableScissor(graphics);

            // Footer Separator & Net Rate Summary
            int footerY = py + POPUP_HEIGHT - 30;
            graphics.fill(px + 6, footerY, px + POPUP_WIDTH - 6, footerY + 1, 0xFF2D3B55);

            String netLabel = Component.translatable("gui.gtcalcboard.global_balance.net_total").getString();
            String sign = netRate > 0.0001 ? "+" : "";
            String rateFormatted = sign + ClientRenderCard.formatRate(netRate, targetStack.isFluid());
            int rateColor = Math.abs(netRate) <= 0.0001 ? 0xFF55FF55 : (netRate > 0 ? 0xFF55FF55 : 0xFFFF5555);

            graphics.drawString(font, "§e" + netLabel, px + 8, footerY + 8, 0xFFFFFFFF, false);
            int rateW = font.width(rateFormatted);
            graphics.drawString(font, rateFormatted, px + POPUP_WIDTH - 8 - rateW, footerY + 8, rateColor, false);

            graphics.pose().popPose();
        }

        private void renderContributionRow(GuiGraphics graphics, Font font, int px, int y, ApiSolverSummary.GlobalSummary.PageContribution contrib) {
            // Row background
            graphics.fill(px + 6, y, px + POPUP_WIDTH - 6, y + 20, 0x6618202E);
            graphics.renderOutline(px + 6, y, POPUP_WIDTH - 12, 20, 0x442D3B55);

            // Page Name
            String pageName = contrib.pageName();
            if (font.width(pageName) > 110) {
                pageName = font.plainSubstrByWidth(pageName, 105) + "..";
            }
            graphics.drawString(font, "§6▪ " + pageName, px + 10, y + 6, 0xFFFFFFFF, false);

            // Produced / Consumed details
            StringBuilder sb = new StringBuilder();
            if (contrib.hasProduction()) {
                sb.append("§a+").append(ClientRenderCard.formatRate(contrib.producedRate(), targetStack.isFluid()));
            }
            if (contrib.hasConsumption()) {
                if (sb.length() > 0) sb.append(" ");
                sb.append("§c-").append(ClientRenderCard.formatRate(contrib.consumedRate(), targetStack.isFluid()));
            }

            String rateStr = sb.toString();
            int rateW = font.width(rateStr);
            graphics.drawString(font, rateStr, px + POPUP_WIDTH - 12 - rateW, y + 6, 0xFFFFFFFF, false);
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
            if (!visible) return false;

            int px = (screenWidth - POPUP_WIDTH) / 2;
            int py = (screenHeight - POPUP_HEIGHT) / 2;

            // Close button click
            int closeX = px + POPUP_WIDTH - 20;
            int closeY = py + 5;
            if (mouseX >= closeX && mouseX <= closeX + 16 && mouseY >= closeY && mouseY <= closeY + 16 && button == 0) {
                close();
                return true;
            }

            // Click outside popup dismisses it
            if (mouseX < px || mouseX > px + POPUP_WIDTH || mouseY < py || mouseY > py + POPUP_HEIGHT) {
                close();
                return true;
            }

            return true;
        }

        public boolean mouseScrolled(double mouseX, double mouseY, double delta, int screenWidth, int screenHeight) {
            if (!visible) return false;

            int px = (screenWidth - POPUP_WIDTH) / 2;
            int py = (screenHeight - POPUP_HEIGHT) / 2;

            if (mouseX >= px && mouseX <= px + POPUP_WIDTH && mouseY >= py && mouseY <= py + POPUP_HEIGHT) {
                if (maxScrollY > 0) {
                    scrollY = Math.max(0, Math.min(maxScrollY, scrollY - (delta * 16.0)));
                    return true;
                }
            }
            return false;
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }
            return true;
        }
    }

    public static class ActivityBar {

        public static final int BAR_WIDTH = 22;
        private static final int BTN_SIZE = 18;
        private static final int BTN_SPACING = 3;

        private final ClientGui.ScreenContext screen;

        private int pagesBtnY;
        private int favoritesBtnY;
        private int blueprintsBtnY;
        private int bomBtnY;
        private int balanceBtnY;
        private int settingsBtnY;

        public ActivityBar(ClientGui.ScreenContext screen) {
            this.screen = screen;
        }

        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
            int topY = screen.getHeaderBottomY();
            int bottomY = screen.getScreenHeight() - StatusBar.BAR_HEIGHT;
            int barHeight = bottomY - topY;
            if (barHeight <= 40) return;

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 340.0f);

            renderBackground(graphics, topY, barHeight);

            Font font = Minecraft.getInstance().font;
            renderIconButtons(graphics, font, topY, bottomY, mouseX, mouseY);

            graphics.pose().popPose();
        }

        private void renderBackground(GuiGraphics graphics, int topY, int barHeight) {
            graphics.fill(0, topY, BAR_WIDTH, topY + barHeight, 0xF50A0F1D);
            graphics.fill(BAR_WIDTH - 1, topY, BAR_WIDTH, topY + barHeight, 0xFF1E293B);
        }

        private void renderIconButtons(GuiGraphics graphics, Font font, int topY, int bottomY, int mouseX, int mouseY) {
            int curY = topY + 4;

            this.pagesBtnY = curY;
            boolean pagesActive = screen.getPageBrowserDrawer() != null && screen.getPageBrowserDrawer().isOpen();
            renderButton(graphics, font, 2, pagesBtnY, "📁", pagesActive, mouseX, mouseY, 0xFFFCD34D);
            curY += BTN_SIZE + BTN_SPACING;

            this.favoritesBtnY = curY;
            boolean favActive = screen.getFavoritesDockWidget() != null && screen.getFavoritesDockWidget().isExpanded();
            renderButton(graphics, font, 2, favoritesBtnY, "⭐", favActive, mouseX, mouseY, 0xFF38BDF8);
            curY += BTN_SIZE + BTN_SPACING;

            this.blueprintsBtnY = curY;
            renderButton(graphics, font, 2, blueprintsBtnY, "📋", false, mouseX, mouseY, 0xFFF97316);
            curY += BTN_SIZE + BTN_SPACING;

            if (com.gtceu.calcboard.ApiUtil.ModCompat.isBoMSupported()) {
                this.bomBtnY = curY;
                boolean bomActive = screen.getMultiblockBOMDialog() != null && screen.getMultiblockBOMDialog().isVisible();
                renderButton(graphics, font, 2, bomBtnY, "▦", bomActive, mouseX, mouseY, 0xFFFBBF24);
                curY += BTN_SIZE + BTN_SPACING;
            } else {
                this.bomBtnY = -100;
            }

            this.balanceBtnY = curY;
            boolean balanceActive = screen.getGlobalBalanceDialog() != null && screen.getGlobalBalanceDialog().isVisible();
            renderButton(graphics, font, 2, balanceBtnY, "📊", balanceActive, mouseX, mouseY, 0xFF38BDF8);

            this.settingsBtnY = bottomY - BTN_SIZE - 4;
            renderButton(graphics, font, 2, settingsBtnY, "⚙", false, mouseX, mouseY, 0xFFF59E0B);
        }

        private void renderButton(GuiGraphics graphics, Font font, int x, int y, String icon, boolean active, int mouseX, int mouseY, int iconColor) {
            boolean hovered = isHovered(mouseX, mouseY, x, y);

            int bgColor = active ? 0xEE0C4A6E : (hovered ? 0xFF1E293B : 0xFF0F172A);
            int borderColor = active ? 0xFF38BDF8 : (hovered ? 0xFF64748B : 0xFF1E293B);

            graphics.fill(x, y, x + BTN_SIZE, y + BTN_SIZE, bgColor);
            graphics.renderOutline(x, y, BTN_SIZE, BTN_SIZE, borderColor);

            int textW = font.width(icon);
            int textX = x + (BTN_SIZE - textW) / 2;
            int textY = y + 5;
            graphics.drawString(font, icon, textX, textY, active ? 0xFFFFFFFF : iconColor, false);
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (button != 0) return false;

            if (mouseX < 0 || mouseX > BAR_WIDTH) {
                return false;
            }

            if (isHovered(mouseX, mouseY, 2, pagesBtnY)) {
                playClickSound();
                togglePageBrowser();
                return true;
            }

            closePageBrowserIfOpen();

            if (isHovered(mouseX, mouseY, 2, favoritesBtnY)) {
                playClickSound();
                toggleFavoritesDock();
                return true;
            }
            if (isHovered(mouseX, mouseY, 2, blueprintsBtnY)) {
                playClickSound();
                openBlueprintsDialog();
                return true;
            }
            if (com.gtceu.calcboard.ApiUtil.ModCompat.isBoMSupported() && isHovered(mouseX, mouseY, 2, bomBtnY)) {
                playClickSound();
                toggleMultiblockBOM();
                return true;
            }
            if (isHovered(mouseX, mouseY, 2, balanceBtnY)) {
                playClickSound();
                toggleGlobalBalance();
                return true;
            }
            if (isHovered(mouseX, mouseY, 2, settingsBtnY)) {
                playClickSound();
                screen.openSettingsDialog();
                return true;
            }

            return isInsideBar(mouseY);
        }

        private void closePageBrowserIfOpen() {
            if (screen.getPageBrowserDrawer() != null && screen.getPageBrowserDrawer().isOpen()) {
                screen.getPageBrowserDrawer().setOpen(false);
            }
        }

        private void togglePageBrowser() {
            if (screen.getPageBrowserDrawer() != null) {
                boolean willOpen = !screen.getPageBrowserDrawer().isOpen();
                if (willOpen && screen.getFavoritesDockWidget() != null) {
                    screen.getFavoritesDockWidget().setExpanded(false);
                }
                screen.getPageBrowserDrawer().toggle();
            }
        }

        private void toggleFavoritesDock() {
            if (screen.getFavoritesDockWidget() != null) {
                screen.getFavoritesDockWidget().toggle();
            }
        }

        private void openBlueprintsDialog() {
            if (screen.getDiskBlueprintsDialog() != null) {
                screen.getDiskBlueprintsDialog().open();
            }
        }

        private void toggleMultiblockBOM() {
            if (screen.getMultiblockBOMDialog() != null) {
                if (screen.getMultiblockBOMDialog().isVisible()) {
                    screen.getMultiblockBOMDialog().close();
                } else {
                    screen.getMultiblockBOMDialog().open();
                }
            }
        }

        private void toggleGlobalBalance() {
            if (screen.getGlobalBalanceDialog() != null) {
                if (screen.getGlobalBalanceDialog().isVisible()) {
                    screen.getGlobalBalanceDialog().close();
                } else {
                    screen.getGlobalBalanceDialog().open();
                }
            }
        }

        public void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            if (mouseX < 0 || mouseX > BAR_WIDTH) return;

            if (isHovered(mouseX, mouseY, 2, pagesBtnY)) {
                ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable("gui.gtcalcboard.activity_bar.pages"), mouseX, mouseY, screen.getScreenWidth(), screen.getScreenHeight());
                return;
            }
            if (isHovered(mouseX, mouseY, 2, favoritesBtnY)) {
                ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable("gui.gtcalcboard.activity_bar.favorites"), mouseX, mouseY, screen.getScreenWidth(), screen.getScreenHeight());
                return;
            }
            if (isHovered(mouseX, mouseY, 2, blueprintsBtnY)) {
                ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable("gui.gtcalcboard.activity_bar.blueprints"), mouseX, mouseY, screen.getScreenWidth(), screen.getScreenHeight());
                return;
            }
            if (com.gtceu.calcboard.ApiUtil.ModCompat.isBoMSupported() && isHovered(mouseX, mouseY, 2, bomBtnY)) {
                ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable("gui.gtcalcboard.activity_bar.bom"), mouseX, mouseY, screen.getScreenWidth(), screen.getScreenHeight());
                return;
            }
            if (isHovered(mouseX, mouseY, 2, balanceBtnY)) {
                ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable("gui.gtcalcboard.activity_bar.balance"), mouseX, mouseY, screen.getScreenWidth(), screen.getScreenHeight());
                return;
            }
            if (isHovered(mouseX, mouseY, 2, settingsBtnY)) {
                ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable("gui.gtcalcboard.activity_bar.settings"), mouseX, mouseY, screen.getScreenWidth(), screen.getScreenHeight());
            }
        }

        private boolean isHovered(double mouseX, double mouseY, int x, int y, int w, int h) {
            return mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h;
        }

        private boolean isHovered(double mouseX, double mouseY, int x, int y) {
            return isHovered(mouseX, mouseY, x, y, BTN_SIZE, BTN_SIZE);
        }

        private boolean isInsideBar(double mouseY) {
            int topY = screen.getHeaderBottomY();
            int bottomY = screen.getScreenHeight() - StatusBar.BAR_HEIGHT;
            return mouseY >= topY && mouseY <= bottomY;
        }

        private void playClickSound() {
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F)
            );
        }
    }

    /**
     * Floating contextual action toolbar that appears above multi-selected nodes on the canvas.
     * Provides quick actions for framing, grouping into modules, auto ratio scaling, and copying.
     */
    public static class SelectionBar {

        public static final int BAR_HEIGHT = 22;
        private static final int BTN_HEIGHT = 16;
        private static final int BTN_SPACING = 3;

        private final ClientGui.ScreenContext screen;
        private final List<ToolbarAction> actions = new ArrayList<>();
        private final List<ButtonSlot> buttonSlots = new ArrayList<>();

        private int barX = 0;
        private int barY = 0;
        private int barWidth = 0;
        private int badgeWidth = 0;
        private boolean visible = false;

        public record ToolbarAction(String icon, Component label, Component tooltip, Runnable action, boolean isDanger, BooleanSupplier available) {
            public ToolbarAction(String icon, Component label, Component tooltip, Runnable action, boolean isDanger) {
                this(icon, label, tooltip, action, isDanger, () -> true);
            }
        }

        private static class ButtonSlot {
            final ToolbarAction action;
            int x;
            int y;
            int width;
            int height;

            ButtonSlot(ToolbarAction action) {
                this.action = action;
            }

            boolean isHovered(double mouseX, double mouseY) {
                return mouseX >= x && mouseX <= x + width && mouseY >= y && mouseY <= y + height;
            }
        }

        public SelectionBar(ClientGui.ScreenContext screen) {
            this.screen = screen;
            initActions();
        }

        private void initActions() {
            Runnable onConnect = screen != null ? screen::performAutoConnectForSelection : () -> {};
            Runnable onFrame = screen != null ? screen::createFrameFromSelection : () -> {};
            Runnable onModule = screen != null ? screen::performGroupIntoModule : () -> {};
            Runnable onShared = screen != null ? screen::createSharedMachineFrameFromSelection : () -> {};
            Runnable onRatio = screen != null ? screen::performAutoRatio : () -> {};
            Runnable onDelete = screen != null ? screen::deleteSelection : () -> {};

            actions.add(new ToolbarAction("↔", Component.translatable("gui.gtcalcboard.floating_bar.auto_connect"),
                    Component.translatable("gui.gtcalcboard.floating_bar.tooltip.auto_connect"), onConnect, false,
                    () -> screen != null && screen.getEffectiveSelectedNodeIds().size() >= 2));
            actions.add(new ToolbarAction("▤", Component.translatable("gui.gtcalcboard.floating_bar.frame"),
                    Component.translatable("gui.gtcalcboard.floating_bar.tooltip.frame"), onFrame, false));
            actions.add(new ToolbarAction("📦", Component.translatable("gui.gtcalcboard.floating_bar.module"),
                    Component.translatable("gui.gtcalcboard.floating_bar.tooltip.module"), onModule, false));
            actions.add(new ToolbarAction("⧉", Component.translatable("gui.gtcalcboard.floating_bar.shared_frame"),
                    Component.translatable("gui.gtcalcboard.floating_bar.tooltip.shared_frame"), onShared, false));
            actions.add(new ToolbarAction("⚖", Component.translatable("gui.gtcalcboard.floating_bar.auto_ratio"),
                    Component.translatable("gui.gtcalcboard.floating_bar.tooltip.auto_ratio"), onRatio, false));
            actions.add(new ToolbarAction("✕", Component.translatable("gui.gtcalcboard.floating_bar.delete"),
                    Component.translatable("gui.gtcalcboard.floating_bar.tooltip.delete"), onDelete, true));
        }

        List<ToolbarAction> getActions() {
            return Collections.unmodifiableList(actions);
        }

        public boolean isVisible() {
            return visible;
        }

        public int getBarHeight() {
            return BAR_HEIGHT;
        }

        public void render(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            if (!updateStateAndLayout(font)) {
                this.visible = false;
                return;
            }
            this.visible = true;

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 310.0f);

            renderBackground(graphics);
            renderBadge(graphics, font);
            renderButtons(graphics, font, mouseX, mouseY);

            graphics.pose().popPose();
        }

        private boolean updateStateAndLayout(Font font) {
            if (isSuppressed()) return false;

            double[] bounds = computeSelectionCanvasBounds();
            if (bounds == null) return false;

            boolean compact = screen.getScreenWidth() < 540;
            calculateButtonPositions(font, compact);
            positionToolbar(bounds);
            return true;
        }

        private boolean isSuppressed() {
            if (screen == null || screen.isAnyModalOpen()) return true;
            if (screen.getSelectedNodeIds().size() < 2 && getSelectedEntityTotal() < 2) return true;
            return screen.isBoxSelecting();
        }

        private int getSelectedEntityTotal() {
            return screen.getSelectedNodeIds().size() + screen.getSelectedFrameIds().size() + screen.getSelectedNoteIds().size();
        }

        private double[] computeSelectionCanvasBounds() {
            Set<String> selNodes = screen.getSelectedNodeIds();
            Set<String> selFrames = screen.getSelectedFrameIds();
            Set<String> selNotes = screen.getSelectedNoteIds();

            double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
            boolean found = false;

            for (ClientGuiNode nw : screen.getNodeWidgets()) {
                ApiModelNode n = nw.getNode();
                if (!selNodes.contains(n.getId())) continue;
                found = true;
                minX = Math.min(minX, n.getPosX());
                minY = Math.min(minY, n.getPosY());
                maxX = Math.max(maxX, n.getPosX() + nw.getWidth());
                maxY = Math.max(maxY, n.getPosY() + nw.getHeight());
            }

            if (screen.getGraph() != null) {
                for (ApiModelBox f : screen.getGraph().getFrames()) {
                    if (!selFrames.contains(f.getId())) continue;
                    found = true;
                    minX = Math.min(minX, f.getPosX());
                    minY = Math.min(minY, f.getPosY());
                    maxX = Math.max(maxX, f.getPosX() + f.getWidth());
                    maxY = Math.max(maxY, f.getPosY() + f.getHeight());
                }
                for (ApiModelBox.Note note : screen.getGraph().getStickyNotes()) {
                    if (!selNotes.contains(note.getId())) continue;
                    found = true;
                    minX = Math.min(minX, note.getPosX());
                    minY = Math.min(minY, note.getPosY());
                    maxX = Math.max(maxX, note.getPosX() + note.getWidth());
                    maxY = Math.max(maxY, note.getPosY() + note.getHeight());
                }
            }

            return found ? new double[]{minX, minY, maxX, maxY} : null;
        }

        private void calculateButtonPositions(Font font, boolean compact) {
            buttonSlots.clear();
            String badgeText = getBadgeText();
            this.badgeWidth = font.width(badgeText) + 12;

            int curRelX = badgeWidth + 7;
            for (ToolbarAction action : actions) {
                if (!action.available().getAsBoolean()) continue;
                ButtonSlot slot = new ButtonSlot(action);
                String btnText = compact ? action.icon() : action.icon() + " " + action.label().getString();
                slot.width = font.width(btnText) + 10;
                slot.height = BTN_HEIGHT;
                slot.x = curRelX;
                slot.y = (BAR_HEIGHT - BTN_HEIGHT) / 2;
                buttonSlots.add(slot);
                curRelX += slot.width + BTN_SPACING;
            }
            this.barWidth = curRelX + 3;
        }

        private void positionToolbar(double[] canvasBounds) {
            double canvasCenterX = (canvasBounds[0] + canvasBounds[2]) / 2.0;
            double canvasTopY = canvasBounds[1];
            double canvasBottomY = canvasBounds[3];

            double screenCenterX = screen.toScreenX(canvasCenterX);
            double screenTopY = screen.toScreenY(canvasTopY);
            double screenBottomY = screen.toScreenY(canvasBottomY);

            int targetX = (int) Math.round(screenCenterX - barWidth / 2.0);
            int targetY = (int) Math.round(screenTopY - BAR_HEIGHT - 8);

            int minAllowedY = screen.getHeaderBottomY() + 6;
            int maxAllowedY = screen.getScreenHeight() - StatusBar.BAR_HEIGHT - BAR_HEIGHT - 6;

            if (targetY < minAllowedY) {
                targetY = (int) Math.round(screenBottomY + 8);
            }
            targetY = Math.max(minAllowedY, Math.min(maxAllowedY, targetY));

            int minAllowedX = ActivityBar.BAR_WIDTH + 6;
            int maxAllowedX = screen.getScreenWidth() - barWidth - screen.getSummaryRightOffset() - 6;
            targetX = Math.max(minAllowedX, Math.min(maxAllowedX, targetX));

            this.barX = targetX;
            this.barY = targetY;

            for (ButtonSlot slot : buttonSlots) {
                slot.x += barX;
                slot.y += barY;
            }
        }

        private void renderBackground(GuiGraphics graphics) {
            graphics.fill(barX, barY, barX + barWidth, barY + BAR_HEIGHT, 0xF20F172A);
            graphics.renderOutline(barX, barY, barWidth, BAR_HEIGHT, 0xFF38BDF8);
            graphics.renderOutline(barX + 1, barY + 1, barWidth - 2, BAR_HEIGHT - 2, 0x3338BDF8);
        }

        private void renderBadge(GuiGraphics graphics, Font font) {
            String badgeText = getBadgeText();
            int textY = barY + 7;
            graphics.drawString(font, badgeText, barX + 6, textY, 0xFF38BDF8, false);

            int dividerX = barX + badgeWidth + 2;
            graphics.fill(dividerX, barY + 4, dividerX + 1, barY + BAR_HEIGHT - 4, 0xFF334155);
        }

        private String getBadgeText() {
            int count = getSelectedEntityTotal();
            return Component.translatable("gui.gtcalcboard.floating_bar.count", count).getString();
        }

        private void renderButtons(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            boolean compact = screen.getScreenWidth() < 540;
            for (ButtonSlot slot : buttonSlots) {
                boolean hovered = slot.isHovered(mouseX, mouseY);
                renderSingleButton(graphics, font, slot, hovered, compact);
            }
        }

        private void renderSingleButton(GuiGraphics graphics, Font font, ButtonSlot slot, boolean hovered, boolean compact) {
            int bg = hovered ? (slot.action.isDanger() ? 0x66EF4444 : 0xFF334155) : 0x221E293B;
            int border = hovered ? (slot.action.isDanger() ? 0xFFEF4444 : 0xFF38BDF8) : 0xFF334155;
            int textCol = slot.action.isDanger() ? (hovered ? 0xFFFFAAAA : 0xFFF87171) : (hovered ? 0xFFFFFFFF : 0xFFE2E8F0);

            graphics.fill(slot.x, slot.y, slot.x + slot.width, slot.y + slot.height, bg);
            graphics.renderOutline(slot.x, slot.y, slot.width, slot.height, border);

            String text = compact ? slot.action.icon() : slot.action.icon() + " " + slot.action.label().getString();
            int tw = font.width(text);
            int tx = slot.x + (slot.width - tw) / 2;
            int ty = slot.y + 4;
            graphics.drawString(font, text, tx, ty, textCol, false);
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!visible) return false;
            if (mouseX < barX || mouseX > barX + barWidth || mouseY < barY || mouseY > barY + BAR_HEIGHT) {
                return false;
            }

            if (button == 0) {
                for (ButtonSlot slot : buttonSlots) {
                    if (slot.isHovered(mouseX, mouseY)) {
                        playClickSound();
                        slot.action.action().run();
                        return true;
                    }
                }
            }
            return true;
        }

        public void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            if (!visible) return;
            for (ButtonSlot slot : buttonSlots) {
                if (slot.isHovered(mouseX, mouseY)) {
                    ClientRenderTooltips.Board.renderTooltip(graphics, font, slot.action.tooltip(), mouseX, mouseY, screen.getScreenWidth(), screen.getScreenHeight());
                    return;
                }
            }
        }

        private void playClickSound() {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getSoundManager() != null) {
                SoundEvent sound = SoundEvents.UI_BUTTON_CLICK.get();
                if (sound != null) {
                    mc.getSoundManager().play(SimpleSoundInstance.forUI(sound, 1.0F));
                }
            }
        }
    }

    public static class DetailsPanel {

        public static final int PANEL_WIDTH = 195;

        private final ClientGui.ScreenContext screen;
        private ClientGuiNode targetWidget = null;
        private boolean visible = false;
        private boolean pageSettingsMode = false;
        private Component pendingTooltip = null;

        private final ClientDialogDetails.Machine machineInspector;
        private final ClientDialogDetails.Junction junctionInspector;
        private final ClientDialogDetails.BoundaryPin boundaryPinInspector;
        private final ClientDialogDetails.PageSettings pageSettingsInspector;

        public DetailsPanel(ClientGui.ScreenContext screen) {
            this.screen = screen;
            this.machineInspector = new ClientDialogDetails.Machine(screen);
            this.junctionInspector = new ClientDialogDetails.Junction(screen);
            this.boundaryPinInspector = new ClientDialogDetails.BoundaryPin(screen);
            this.pageSettingsInspector = new ClientDialogDetails.PageSettings(screen, this::close);
        }

        public boolean isVisible() {
            if (pageSettingsMode) {
                return visible;
            }
            if (!visible || targetWidget == null) {
                return false;
            }
            if (screen == null || screen.getGraph() == null) {
                return true;
            }
            return screen.getGraph().findNodeById(targetWidget.getNode().getId()) != null;
        }

        public boolean isPageSettingsMode() {
            return pageSettingsMode && visible;
        }

        public void openPageSettings() {
            boolean wasVisible = this.visible;
            unbindAllSubInspectors();
            this.targetWidget = null;
            this.pageSettingsMode = true;
            this.visible = true;
            pageSettingsInspector.bind(null);
            if (!wasVisible && screen != null) {
                screen.onNodeInspectorOpened();
            }
        }

        public void setTargetWidget(ClientGuiNode widget) {
            boolean wasVisible = this.visible;
            this.targetWidget = widget;
            this.pageSettingsMode = false;
            this.visible = (widget != null);
            if (this.visible) {
                ClientDialogDetails.SubInspector active = getActiveInspector();
                if (active != null) {
                    active.bind(widget);
                }
            } else {
                unbindAllSubInspectors();
            }
            if (this.visible && !wasVisible && screen != null) {
                screen.onNodeInspectorOpened();
            } else if (!this.visible && wasVisible && screen != null) {
                screen.onNodeInspectorClosed();
            }
        }

        public void close() {
            if (this.visible) {
                this.visible = false;
                this.targetWidget = null;
                this.pageSettingsMode = false;
                this.pendingTooltip = null;
                unbindAllSubInspectors();
                if (screen != null) {
                    screen.onNodeInspectorClosed();
                }
            }
        }

        private void unbindAllSubInspectors() {
            machineInspector.bind(null);
            junctionInspector.bind(null);
            boundaryPinInspector.bind(null);
            pageSettingsInspector.bind(null);
        }

        public ClientGuiNode getTargetWidget() {
            return targetWidget;
        }

        public int getPanelWidth() {
            return isVisible() ? PANEL_WIDTH : 0;
        }

        public boolean isMouseOver(double mouseX, double mouseY) {
            if (!isVisible() || screen == null) return false;
            int px = screen.getScreenWidth() - PANEL_WIDTH - 6;
            int py = screen.getToolbarY() + 22;
            int ph = getPanelHeight();
            return mouseX >= px && mouseX <= px + PANEL_WIDTH && mouseY >= py && mouseY <= py + ph;
        }

        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            return isMouseOver(mouseX, mouseY);
        }

        public int getPanelHeight() {
            if (screen == null) {
                ClientDialogDetails.SubInspector active = getActiveInspector();
                return active != null ? Math.max(160, active.getContentHeight()) : 160;
            }
            int screenH = screen.getScreenHeight();
            int py = screen.getToolbarY() + 22;
            int minH = Math.max(160, screenH - py - 32);
            if (pageSettingsMode) {
                int neededH = pageSettingsInspector.getContentHeight();
                return Math.max(neededH, Math.min(250, minH));
            }
            if (targetWidget == null || targetWidget.getNode() == null) {
                return minH;
            }
            ApiModelNode node = targetWidget.getNode();
            if (node.isJunction() || node.isBoundaryPin()) {
                ClientDialogDetails.SubInspector active = getActiveInspector();
                int neededH = active != null ? active.getContentHeight() : 240;
                return Math.max(minH, neededH);
            }
            int contentH = machineInspector.calculateContentHeight(node);
            return Math.max(minH, contentH);
        }

        public ClientDialogDetails.SubInspector getActiveInspector() {
            if (pageSettingsMode) {
                return pageSettingsInspector;
            }
            if (targetWidget == null || targetWidget.getNode() == null) {
                return null;
            }
            ApiModelNode node = targetWidget.getNode();
            if (node.isJunction()) {
                return junctionInspector;
            }
            if (node.isBoundaryPin()) {
                return boundaryPinInspector;
            }
            return machineInspector;
        }

        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
            if (!isVisible() || screen == null) return;
            this.pendingTooltip = null;

            Font font = Minecraft.getInstance().font;
            int screenW = screen.getScreenWidth();
            int px = screenW - PANEL_WIDTH - 6;
            int py = screen.getToolbarY() + 22;
            int ph = getPanelHeight();

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 350.0f);

            graphics.fill(px, py, px + PANEL_WIDTH, py + ph, 0xF5101522);
            graphics.renderOutline(px, py, PANEL_WIDTH, ph, 0xFF334155);

            ClientDialogDetails.SubInspector active = getActiveInspector();
            if (active != null) {
                active.bind(targetWidget);
                active.render(graphics, font, px, py, ph, mouseX, mouseY);
                this.pendingTooltip = active.getPendingTooltip();
            }

            graphics.pose().popPose();
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!isMouseOver(mouseX, mouseY) || screen == null) return false;

            int screenW = screen.getScreenWidth();
            int px = screenW - PANEL_WIDTH - 6;
            int py = screen.getToolbarY() + 22;

            if (button == 0) {
                int closeX = px + PANEL_WIDTH - 16;
                int closeY = py + 5;
                if (mouseX >= closeX && mouseX <= closeX + 12 && mouseY >= closeY && mouseY <= closeY + 12) {
                    close();
                    return true;
                }

                ClientDialogDetails.SubInspector active = getActiveInspector();
                if (active != null) {
                    active.bind(targetWidget);
                    active.mouseClicked(px, py, mouseX, mouseY, button);
                    return true;
                }
            }
            return true;
        }

        public void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            if (!isVisible() || pendingTooltip == null || screen == null) return;
            ClientRenderTooltips.Board.renderTooltip(
                    graphics, font, pendingTooltip, mouseX, mouseY, screen.getScreenWidth(), screen.getScreenHeight()
            );
            pendingTooltip = null;
        }

        public List<ApiModelTypes.Voltage> getInspectorTiers(ApiModelNode node) {
            return machineInspector.getInspectorTiers(node);
        }

        public int getTierControlsHeight(ApiModelNode node) {
            return machineInspector.getTierControlsHeight(node);
        }

        public ClientDialogDetails.Machine getMachineInspector() {
            return machineInspector;
        }

        public ClientDialogDetails.Junction getJunctionInspector() {
            return junctionInspector;
        }

        public ClientDialogDetails.BoundaryPin getBoundaryPinInspector() {
            return boundaryPinInspector;
        }

        public ClientDialogDetails.PageSettings getPageSettingsInspector() {
            return pageSettingsInspector;
        }
    }
}
