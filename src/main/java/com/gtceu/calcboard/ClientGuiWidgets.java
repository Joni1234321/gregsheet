package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

public final class ClientGuiWidgets {
    private ClientGuiWidgets() {}

    private static boolean hit(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private static void playClickSound() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F));
    }

    private static void renderTooltip(GuiGraphics graphics, Font font, ClientGui.ScreenContext screen, Component text, int mouseX, int mouseY) {
        ClientRenderTooltips.Board.renderTooltip(graphics, font, text, mouseX, mouseY, screen.getScreenWidth(), screen.getScreenHeight());
    }

    /** Grows the bounds {minX, minY, maxX, maxY} to hold the rectangle. */
    private static void grow(double[] b, double x, double y, double w, double h) {
        b[0] = Math.min(b[0], x);
        b[1] = Math.min(b[1], y);
        b[2] = Math.max(b[2], x + w);
        b[3] = Math.max(b[3], y + h);
    }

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
            int y = screen.getScreenHeight() - BAR_HEIGHT;

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 320.0f);
            graphics.fill(0, y, width, y + BAR_HEIGHT, ClientGui.Theme.BAR);
            graphics.fill(0, y, width, y + 1, ClientGui.Theme.LINE);

            Font font = Minecraft.getInstance().font;
            int selectedCount = screen.getSelectedNodeIds().size();
            String text = selectedCount > 0
                    ? Component.translatable("gui.gtcalcboard.statusbar.selected_nodes", selectedCount).getString()
                    : Component.translatable("gui.gtcalcboard.statusbar.total_nodes", screen.getGraph().getNodes().size(), screen.getGraph().getConnections().size()).getString();
            graphics.drawString(font, "● " + text, 8, y + 6, 0xFF94A3B8, false);

            if (width >= 520) {
                String hint = Component.translatable("gui.gtcalcboard.statusbar.hint_shortcuts").getString();
                graphics.drawString(font, hint, (width - font.width(hint)) / 2, y + 6, 0xFF64748B, false);
            }

            // Pause toggle, only in single player
            if (Minecraft.getInstance().hasSingleplayerServer()) {
                boolean isPaused = CoreStorage.getInstance().isPauseGameInSingleplayer();
                pauseChipW = 20;
                pauseChipX = width - 8 - pauseChipW;
                int chipX = pauseChipX;
                boolean hovered = hit(mouseX, mouseY, chipX, y + 2, pauseChipW, BAR_HEIGHT - 4);
                graphics.fill(chipX, y + 2, chipX + pauseChipW, y + BAR_HEIGHT - 2, hovered ? 0xFF334155 : (isPaused ? 0xFF1E293B : 0xFF0F172A));
                graphics.renderOutline(chipX, y + 2, pauseChipW, BAR_HEIGHT - 4, isPaused ? 0xFF38BDF8 : 0xFF334155);
                graphics.drawCenteredString(font, isPaused ? "⏸" : "▶", chipX + pauseChipW / 2, y + 6, isPaused ? 0xFF38BDF8 : 0xFF94A3B8);
            } else {
                pauseChipW = 0;
            }

            graphics.pose().popPose();
        }

        public void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            int y = screen.getScreenHeight() - BAR_HEIGHT;
            if (mouseY < y + 2 || mouseY > y + BAR_HEIGHT - 2 || !overPauseChip(mouseX)) return;
            renderTooltip(graphics, font, screen, Component.translatable("gui.gtcalcboard.tooltip.btn_pause_toggle"), mouseX, mouseY);
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (mouseY < screen.getScreenHeight() - BAR_HEIGHT || mouseY > screen.getScreenHeight() || button != 0) return false;
            if (overPauseChip(mouseX)) {
                boolean nextVal = !CoreStorage.getInstance().isPauseGameInSingleplayer();
                CoreStorage.getInstance().setPauseGameInSingleplayer(nextVal);
                screen.rebuildBoardWidgets();
                screen.markSummaryDirty();
                Notice.show(Component.literal("§e⚙ ").append(Component.translatable("gui.gtcalcboard.toast.pause_toggle_hint", nextVal ? "ON" : "OFF")));
            }
            return true;
        }

        private boolean overPauseChip(double x) {
            return pauseChipW > 0 && x >= pauseChipX && x <= pauseChipX + pauseChipW;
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

    /** Toast message at the bottom center of the board, fading in and out. */
    public static final class Notice {

        private static Component currentMessage = null;
        private static long showTimestamp = 0;
        private static final long DURATION_MS = 2200;
        private static final long FADE_MS = 250;

        private Notice() {}

        public static void show(Component message) {
            if (message == null) return;
            currentMessage = message;
            showTimestamp = System.currentTimeMillis();
            // With no screen open, show it above the hotbar instead
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && mc.screen == null) {
                mc.player.displayClientMessage(message, true);
            }
        }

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

            int boxW = font.width(currentMessage) + 28;
            int boxH = 22;
            int boxX = (screenWidth - boxW) / 2;
            int boxY = screenHeight - 48; // bottom center, clear of the top bar and side panels

            graphics.pose().pushPose();
            int bgColor = (Math.min(0xF2, (int) (0xF2 * alpha)) << 24) | 0x181C26;
            int shadowColor = Math.min(0x80, (int) (0x80 * alpha)) << 24;
            graphics.fill(boxX + 2, boxY + 2, boxX + boxW + 2, boxY + boxH + 2, shadowColor);
            graphics.fill(boxX, boxY, boxX + boxW, boxY + boxH, bgColor);
            graphics.renderOutline(boxX, boxY, boxW, boxH, (alphaInt << 24) | 0x4E5D7A);
            graphics.drawCenteredString(font, currentMessage, boxX + boxW / 2, boxY + (boxH - 8) / 2, (alphaInt << 24) | 0xFFFFFF);
            graphics.pose().popPose();
        }
    }

    /**
     * Favorites dock at the top left of the board. The EMI part lives behind {@link FavoritesDockHandler},
     * so this class loads without EMI.
     */
    public static class FavoritesDock {

        private final ClientGui.ScreenContext screen;
        private boolean expanded;
        /** Only set when EMI is loaded. */
        private final FavoritesDockHandler handler;

        public FavoritesDock(ClientGui.ScreenContext screen) {
            this.screen = screen;
            this.expanded = CoreStorage.getInstance().isFavoritesDockExpanded();
            this.handler = CoreUtil.ModCompat.isEmiLoaded() ? createEmiHandler(screen) : null;
        }

        private FavoritesDockHandler createEmiHandler(ClientGui.ScreenContext screen) {
            return new ViewerEmiFavorites(this, screen);
        }

        public boolean isExpanded() {
            return expanded;
        }

        public void setExpanded(boolean expanded) {
            this.expanded = expanded;
            CoreStorage.getInstance().setFavoritesDockExpanded(expanded);
            if (expanded && isDrawerOpen()) {
                screen.getPageBrowserDrawer().setOpen(false);
            }
            if (!expanded && handler != null) {
                handler.closeFlyout();
                handler.resetScrollBarDrag();
            }
        }

        public void closeFlyout() {
            if (handler != null) handler.closeFlyout();
        }

        public void toggle() {
            setExpanded(!this.expanded);
        }

        public boolean isEmiLoading() {
            return handler != null && handler.isEmiLoading();
        }

        public static void clearCache() {
            if (CoreUtil.ModCompat.isEmiLoaded()) {
                ViewerEmiFavorites.clearCache();
            }
        }

        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (handler != null) handler.render(graphics, mouseX, mouseY, partialTick);
        }

        /** Input and tooltips go to the dock only while the page browser is closed. */
        private boolean takesInput() {
            return handler != null && !isDrawerOpen();
        }

        public void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            if (takesInput()) handler.renderTooltips(graphics, font, mouseX, mouseY);
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            return takesInput() && handler.keyPressed(keyCode, scanCode, modifiers);
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            return takesInput() && handler.mouseClicked(mouseX, mouseY, button);
        }

        public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
            return takesInput() && handler.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        }

        public boolean mouseReleased(double mouseX, double mouseY, int button) {
            return takesInput() && handler.mouseReleased(mouseX, mouseY, button);
        }

        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            return takesInput() && handler.mouseScrolled(mouseX, mouseY, delta);
        }

        private boolean isDrawerOpen() {
            return screen.getPageBrowserDrawer() != null && screen.getPageBrowserDrawer().isOpen();
        }
    }

    /** The favorites dock's recipe-viewer side (EMI). */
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

    /** Dropdown under a machine card listing its hidden slots; clicking one shows it again. */
    public static class HiddenPortsPopup {

        private record HiddenPortEntry(boolean isInput, int portIndex, CoreModelRecipe.Stack stack) {}

        private static final int WIDTH = 170;
        private final ClientGuiCard widget;
        private boolean visible = false;

        public HiddenPortsPopup(ClientGuiCard widget) {
            this.widget = widget;
        }

        public boolean isVisible() {
            return visible;
        }

        public void toggle() {
            this.visible = !this.visible;
        }

        public void close() {
            this.visible = false;
        }

        public boolean isPointInside(double mouseX, double mouseY) {
            return visible && hit(mouseX, mouseY, popupX(), popupY(), WIDTH, popupHeight(hiddenPorts().size()));
        }

        private List<HiddenPortEntry> hiddenPorts() {
            List<HiddenPortEntry> list = new ArrayList<>();
            CoreModelNode node = widget.getNode();
            for (int idx : node.getHiddenInputIndices()) {
                if (idx >= 0 && idx < node.getInputs().size()) list.add(new HiddenPortEntry(true, idx, node.getInputs().get(idx)));
            }
            for (int idx : node.getHiddenOutputIndices()) {
                if (idx >= 0 && idx < node.getOutputs().size()) list.add(new HiddenPortEntry(false, idx, node.getOutputs().get(idx)));
            }
            return list;
        }

        private static int popupHeight(int portCount) {
            return 22 + Math.max(1, portCount) * 20 + 4;
        }

        private int popupX() {
            return (int) widget.getNode().getPosX() + widget.getWidth() - WIDTH - 4;
        }

        private int popupY() {
            return (int) widget.getNode().getPosY() + widget.getHeight() + 2;
        }

        public void render(GuiGraphics graphics, int mouseX, int mouseY) {
            if (!visible) return;
            List<HiddenPortEntry> ports = hiddenPorts();
            if (ports.isEmpty()) {
                visible = false;
                return;
            }

            int px = popupX();
            int py = popupY();
            int ph = popupHeight(ports.size());
            graphics.fill(px, py, px + WIDTH, py + ph, 0xF0101726);
            graphics.renderOutline(px, py, WIDTH, ph, 0xFF4A90E2);

            Font font = Minecraft.getInstance().font;
            String title = Component.translatable("gui.gtcalcboard.hidden_port_popup_title").getString() + " (" + ports.size() + ")";
            graphics.drawString(font, title, px + 6, py + 6, 0xFF55FFFF, false);

            for (int i = 0; i < ports.size(); i++) {
                HiddenPortEntry entry = ports.get(i);
                int rowY = py + 20 + i * 20;
                boolean isHover = hit(mouseX, mouseY, px + 2, rowY, WIDTH - 4, 18);
                if (isHover) {
                    graphics.fill(px + 3, rowY, px + WIDTH - 3, rowY + 18, 0x553388FF);
                    graphics.renderOutline(px + 3, rowY, WIDTH - 6, 18, 0xFF66BBFF);
                }
                graphics.drawString(font, entry.isInput ? "§9[IN]" : "§a[OUT]", px + 6, rowY + 5, 0xFFFFFFFF, false);
                ClientRender.Ingredients.render(graphics, entry.stack, px + 40, rowY + 1);
                String name = entry.stack.getDisplayName();
                if (name.length() > 14) name = name.substring(0, 13) + "…";
                graphics.drawString(font, name, px + 60, rowY + 5, isHover ? 0xFFFFFF55 : 0xFFE0E0E0, false);
                graphics.drawString(font, "§a●", px + WIDTH - 14, rowY + 5, 0xFF55FF55, false);
            }
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!visible || button != 0) return false;
            List<HiddenPortEntry> ports = hiddenPorts();
            int px = popupX();
            int py = popupY();
            if (ports.isEmpty() || !hit(mouseX, mouseY, px, py, WIDTH, popupHeight(ports.size()))) {
                visible = false;
                return false;
            }

            for (int i = 0; i < ports.size(); i++) {
                if (!hit(mouseX, mouseY, px + 2, py + 20 + i * 20, WIDTH - 4, 18)) continue;
                HiddenPortEntry entry = ports.get(i);
                CoreModelNode node = widget.getNode();
                if (entry.isInput) {
                    node.unhideInputPort(entry.portIndex);
                } else {
                    node.unhideOutputPort(entry.portIndex);
                }
                widget.invalidateCache();
                if (widget.getParent() != null) widget.getParent().markSummaryDirty();
                if (node.getTotalHiddenCount() <= 0) visible = false;
                return true;
            }
            return true;
        }
    }

    /** Keyboard shortcut cheat sheet at the bottom left of the board. */
    public static class HotkeyHud {
        private static final int EXPANDED_WIDTH = 195;
        private static final int EXPANDED_HEIGHT = 244;
        private int panelX() {
            return screen.getCanvasLeft() + 4;
        }
        private static final int BOTTOM_OFFSET = StatusBar.BAR_HEIGHT + 6;
        private static final int LINE_HEIGHT = 12;

        /** Key, then the lang key of what it does. */
        private static final String[][] KEYS = {
                {"Tab", "gui.gtcalcboard.hotkey_hud.browser"},
                {"Ctrl + K / P", "gui.gtcalcboard.hotkey_hud.quick_jump"},
                {"B", "gui.gtcalcboard.hotkey_hud.balance"},
                {"Shift+B / M", "gui.gtcalcboard.hotkey_hud.bom"},
                {"T", "gui.gtcalcboard.hotkey_hud.time_unit"},
                {"Shift + T", "gui.gtcalcboard.hotkey_hud.fluid_unit"},
                {"G", "gui.gtcalcboard.hotkey_hud.grid_snap"},
                {"Alt + R", "gui.gtcalcboard.auto_ratio"},
                {"Shift + C", "gui.gtcalcboard.auto_connect"},
                {"J", "gui.gtcalcboard.hotkey_hud.junction"},
                {"N", "gui.gtcalcboard.hotkey_hud.note"},
                {"Space / Dbl-Click", "gui.gtcalcboard.hotkey_hud.add"},
                {"Shift + Drag", "gui.gtcalcboard.hotkey_hud.shift_wire"},
                {"Ctrl + G", "gui.gtcalcboard.hotkey_hud.frame"},
                {"Ctrl + Shift + S", "gui.gtcalcboard.hotkey_hud.shared_machine"},
                {"Ctrl + Shift + G", "gui.gtcalcboard.hotkey_hud.group"},
                {"Ctrl + Z / Y", "gui.gtcalcboard.hotkey_hud.undo_redo"},
                {"Ctrl + C / V / X", "gui.gtcalcboard.hotkey_hud.clipboard"},
                {"Home / F", "gui.gtcalcboard.hotkey_hud.fit_view"},
                {"Right-Click Wire", "gui.gtcalcboard.hotkey_hud.sever"},
                {"Delete", "gui.gtcalcboard.hotkey_hud.delete"},
        };

        private final ClientGui.ScreenContext screen;
        private boolean expanded;
        private double scrollY = 0;

        public HotkeyHud(ClientGui.ScreenContext screen) {
            this.screen = screen;
            this.expanded = CoreStorage.getInstance().isHotkeyHudExpanded();
        }

        public boolean isExpanded() {
            return expanded;
        }

        public void setExpanded(boolean expanded) {
            this.expanded = expanded;
            CoreStorage.getInstance().setHotkeyHudExpanded(expanded);
        }

        public void toggle() {
            setExpanded(!this.expanded);
        }

        private int panelHeight() {
            return Math.min(EXPANDED_HEIGHT, screen.getScreenHeight() - BOTTOM_OFFSET - 16);
        }

        private int panelY() {
            return screen.getScreenHeight() - panelHeight() - BOTTOM_OFFSET;
        }

        private int maxScroll() {
            return Math.max(0, KEYS.length * LINE_HEIGHT + 4 - (panelHeight() - 20));
        }

        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (!expanded) return;
            Font font = Minecraft.getInstance().font;
            int panelH = panelHeight();
            int panelY = panelY();

            graphics.fill(panelX(), panelY, panelX() + EXPANDED_WIDTH, panelY + panelH, 0xEE0B1120);
            graphics.renderOutline(panelX(), panelY, EXPANDED_WIDTH, panelH, 0xFF1E293B);
            graphics.fill(panelX(), panelY, panelX() + EXPANDED_WIDTH, panelY + 16, 0xFF1E293B);
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.hotkey_hud.title").getString(), panelX() + 6, panelY + 4, 0xFF38BDF8, false);

            int minBtnX = panelX() + EXPANDED_WIDTH - 14;
            int tutBtnX = minBtnX - 14;
            boolean minHovered = hit(mouseX, mouseY, minBtnX, panelY + 2, 12, 12);
            boolean tutHovered = hit(mouseX, mouseY, tutBtnX, panelY + 2, 12, 12);
            graphics.drawString(font, "x", minBtnX + 2, panelY + 4, minHovered ? 0xFFFF5555 : 0xFF64748B, false);
            graphics.drawString(font, "▶", tutBtnX + 2, panelY + 4, tutHovered ? 0xFF00FF88 : 0xFF10B981, false);

            scrollY = Math.max(0, Math.min(maxScroll(), scrollY));
            ClientGui.Scissor.enableScissor(graphics, panelX() + 1, panelY + 18, panelX() + EXPANDED_WIDTH - 1, panelY + panelH - 2);
            int curY = panelY + 20 - (int) scrollY;
            for (String[] line : KEYS) {
                graphics.drawString(font, line[0], panelX() + 6, curY, 0xFFE2E8F0, false);
                String desc = Component.translatable(line[1]).getString();
                graphics.drawString(font, desc, panelX() + 6 + EXPANDED_WIDTH - 12 - font.width(desc), curY, 0xFF94A3B8, false);
                curY += LINE_HEIGHT;
            }
            ClientGui.Scissor.disableScissor(graphics);

            if (tutHovered) {
                renderTooltip(graphics, font, screen, Component.translatable("gui.gtcalcboard.tutorial_btn"), mouseX, mouseY);
            }
        }

        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (!expanded) return false;
            int maxScrollY = maxScroll();
            if (maxScrollY > 0 && hit(mouseX, mouseY, panelX(), panelY(), EXPANDED_WIDTH, panelHeight())) {
                scrollY = Math.max(0, Math.min(maxScrollY, scrollY - delta * LINE_HEIGHT));
                return true;
            }
            return false;
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            int panelY = panelY();
            if (!expanded || !hit(mouseX, mouseY, panelX(), panelY, EXPANDED_WIDTH, panelHeight())) return false;
            int minBtnX = panelX() + EXPANDED_WIDTH - 14;
            if (hit(mouseX, mouseY, minBtnX, panelY + 2, 12, 12)) {
                setExpanded(false);
            } else if (hit(mouseX, mouseY, minBtnX - 14, panelY + 2, 12, 12)) {
                setExpanded(false);
                ClientTutorial.getInstance().startTutorial(screen);
            }
            return true;
        }
    }

    /** Popup from All-Page Totals: how much each page makes and uses of one item or fluid. */
    public static class ContributionPopup {
        private boolean visible = false;
        private CoreModelRecipe.Stack targetStack = null;
        private List<CoreSolverSummary.GlobalSummary.PageContribution> contributions = null;
        private double netRate = 0.0;
        private double scrollY = 0;
        private double maxScrollY = 0;

        private static final int POPUP_WIDTH = 280;
        private static final int POPUP_HEIGHT = 200;
        private static final int ROW_HEIGHT = 22;

        public boolean isVisible() {
            return visible;
        }

        public void open(CoreModelRecipe.Stack stack, List<CoreSolverSummary.GlobalSummary.PageContribution> contributions, double netRate) {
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
            graphics.fill(0, 0, screenWidth, screenHeight, 0x77000000);
            graphics.fill(px, py, px + POPUP_WIDTH, py + POPUP_HEIGHT, 0xF5131822);
            graphics.renderOutline(px, py, POPUP_WIDTH, POPUP_HEIGHT, 0xFF00E5FF);

            // Header: icon, name, close button
            graphics.fill(px, py, px + POPUP_WIDTH, py + 26, 0xFF1C2433);
            graphics.renderOutline(px, py, POPUP_WIDTH, 26, 0xFF2D3B55);
            ClientRender.Ingredients.render(graphics, targetStack, px + 6, py + 4);
            String title = targetStack.getDisplayName();
            if (font.width(title) > POPUP_WIDTH - 52) title = font.plainSubstrByWidth(title, POPUP_WIDTH - 56) + "..";
            graphics.drawString(font, "§f" + title, px + 26, py + 8, 0xFFFFFFFF, false);

            int closeX = px + POPUP_WIDTH - 20;
            int closeY = py + 5;
            boolean closeHover = hit(mouseX, mouseY, closeX, closeY, 16, 16);
            graphics.fill(closeX, closeY, closeX + 16, closeY + 16, closeHover ? 0xFF992222 : 0xFF2A3345);
            graphics.renderOutline(closeX, closeY, 16, 16, closeHover ? 0xFFFF4444 : 0xFF4A5A78);
            graphics.drawCenteredString(font, "✕", closeX + 8, closeY + 4, closeHover ? 0xFFFFFFFF : 0xFFAAAAAA);

            int contentY = py + 30;
            graphics.drawString(font, "§7" + Component.translatable("gui.gtcalcboard.global_balance.breakdown_header").getString(), px + 8, contentY, 0xFFAAAAAA, false);

            int listY = contentY + 12;
            int listH = POPUP_HEIGHT - 64 - 12;
            maxScrollY = Math.max(0, (contributions != null ? contributions.size() : 0) * ROW_HEIGHT - listH);
            scrollY = Math.max(0, Math.min(maxScrollY, scrollY));

            ClientGui.Scissor.enableScissor(graphics, px + 4, listY, px + POPUP_WIDTH - 4, listY + listH);
            int curY = listY - (int) scrollY;
            if (contributions == null || contributions.isEmpty()) {
                graphics.drawString(font, "  §8" + Component.translatable("gui.gtcalcboard.none").getString(), px + 8, curY + 6, 0xFF888888, false);
            } else {
                for (CoreSolverSummary.GlobalSummary.PageContribution contrib : contributions) {
                    if (curY >= listY - ROW_HEIGHT && curY <= listY + listH) renderContributionRow(graphics, font, px, curY, contrib);
                    curY += ROW_HEIGHT;
                }
            }
            ClientGui.Scissor.disableScissor(graphics);

            // Footer: net rate
            int footerY = py + POPUP_HEIGHT - 30;
            graphics.fill(px + 6, footerY, px + POPUP_WIDTH - 6, footerY + 1, 0xFF2D3B55);
            String netLabel = Component.translatable("gui.gtcalcboard.global_balance.net_total").getString();
            String rateFormatted = (netRate > 0.0001 ? "+" : "") + ClientRenderCard.formatRate(netRate, targetStack.isFluid());
            graphics.drawString(font, "§e" + netLabel, px + 8, footerY + 8, 0xFFFFFFFF, false);
            graphics.drawString(font, rateFormatted, px + POPUP_WIDTH - 8 - font.width(rateFormatted), footerY + 8, netRate < -0.0001 ? 0xFFFF5555 : 0xFF55FF55, false);

            graphics.pose().popPose();
        }

        private void renderContributionRow(GuiGraphics graphics, Font font, int px, int y, CoreSolverSummary.GlobalSummary.PageContribution contrib) {
            graphics.fill(px + 6, y, px + POPUP_WIDTH - 6, y + 20, 0x6618202E);
            graphics.renderOutline(px + 6, y, POPUP_WIDTH - 12, 20, 0x442D3B55);

            String pageName = contrib.pageName();
            if (font.width(pageName) > 110) pageName = font.plainSubstrByWidth(pageName, 105) + "..";
            graphics.drawString(font, "§6▪ " + pageName, px + 10, y + 6, 0xFFFFFFFF, false);

            List<String> parts = new ArrayList<>();
            if (contrib.hasProduction()) parts.add("§a+" + ClientRenderCard.formatRate(contrib.producedRate(), targetStack.isFluid()));
            if (contrib.hasConsumption()) parts.add("§c-" + ClientRenderCard.formatRate(contrib.consumedRate(), targetStack.isFluid()));
            String rateStr = String.join(" ", parts);
            graphics.drawString(font, rateStr, px + POPUP_WIDTH - 12 - font.width(rateStr), y + 6, 0xFFFFFFFF, false);
        }

        /** Swallows every click while open; the close button or a click outside closes it. */
        public boolean mouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
            if (!visible) return false;
            int px = (screenWidth - POPUP_WIDTH) / 2;
            int py = (screenHeight - POPUP_HEIGHT) / 2;
            if ((button == 0 && hit(mouseX, mouseY, px + POPUP_WIDTH - 20, py + 5, 16, 16)) || !hit(mouseX, mouseY, px, py, POPUP_WIDTH, POPUP_HEIGHT)) {
                close();
            }
            return true;
        }

        public boolean mouseScrolled(double mouseX, double mouseY, double delta, int screenWidth, int screenHeight) {
            if (!visible || maxScrollY <= 0) return false;
            if (!hit(mouseX, mouseY, (screenWidth - POPUP_WIDTH) / 2, (screenHeight - POPUP_HEIGHT) / 2, POPUP_WIDTH, POPUP_HEIGHT)) return false;
            scrollY = Math.max(0, Math.min(maxScrollY, scrollY - delta * 16.0));
            return true;
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) close();
            return true;
        }
    }

    /** The icon column on the left: pages, favorites, blueprints, parts list, All-Page Totals and settings. */
    public static class ActivityBar {

        public static final int BAR_WIDTH = 22;
        private static final int BTN_SIZE = 18;
        private static final int BTN_SPACING = 3;
        private static final int PAGES = 0;
        private static final int BOM = 3;
        private static final int SETTINGS = 5;

        private record Button(String icon, int iconColor, String tooltipKey, BooleanSupplier active, Runnable action) {}

        private final ClientGui.ScreenContext screen;
        private final List<Button> buttons;
        private final int[] buttonY = new int[6];

        public ActivityBar(ClientGui.ScreenContext screen) {
            this.screen = screen;
            this.buttons = List.of(
                    new Button("📁", 0xFFFCD34D, "gui.gtcalcboard.activity_bar.pages",
                            () -> screen.getPageBrowserDrawer() != null && screen.getPageBrowserDrawer().isOpen(), this::togglePageBrowser),
                    new Button("⭐", 0xFF38BDF8, "gui.gtcalcboard.activity_bar.favorites",
                            () -> screen.getFavoritesDockWidget() != null && screen.getFavoritesDockWidget().isExpanded(), () -> {
                                if (screen.getFavoritesDockWidget() != null) screen.getFavoritesDockWidget().toggle();
                            }),
                    new Button("📋", 0xFFF97316, "gui.gtcalcboard.activity_bar.blueprints", () -> false, () -> {
                        if (screen.getDiskBlueprintsDialog() != null) screen.getDiskBlueprintsDialog().open();
                    }),
                    new Button("▦", 0xFFFBBF24, "gui.gtcalcboard.activity_bar.bom",
                            () -> screen.getMultiblockBOMDialog() != null && screen.getMultiblockBOMDialog().isVisible(), () -> {
                                ClientDialogParts bom = screen.getMultiblockBOMDialog();
                                if (bom == null) return;
                                if (bom.isVisible()) bom.close(); else bom.open();
                            }),
                    new Button("📊", 0xFF38BDF8, "gui.gtcalcboard.activity_bar.balance",
                            () -> screen.getGlobalBalanceDialog() != null && screen.getGlobalBalanceDialog().isVisible(), () -> {
                                ClientDialogTotals totals = screen.getGlobalBalanceDialog();
                                if (totals == null) return;
                                if (totals.isVisible()) totals.close(); else totals.open();
                            }),
                    new Button("⚙", 0xFFF59E0B, "gui.gtcalcboard.activity_bar.settings", () -> false, screen::openSettingsDialog));
        }

        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
            int topY = screen.getHeaderBottomY();
            int bottomY = screen.getScreenHeight() - StatusBar.BAR_HEIGHT;
            if (bottomY - topY <= 40) return;

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 340.0f);
            graphics.fill(0, topY, BAR_WIDTH, bottomY, ClientGui.Theme.BAR);
            graphics.fill(BAR_WIDTH - 1, topY, BAR_WIDTH, bottomY, ClientGui.Theme.LINE);

            // Stacked from the top; the parts list only with a recipe viewer; settings at the bottom
            int curY = topY + 4;
            for (int i = 0; i < SETTINGS; i++) {
                if (i == BOM && !CoreUtil.ModCompat.isBoMSupported()) {
                    buttonY[i] = -100;
                    continue;
                }
                buttonY[i] = curY;
                curY += BTN_SIZE + BTN_SPACING;
            }
            buttonY[SETTINGS] = bottomY - BTN_SIZE - 4;

            Font font = Minecraft.getInstance().font;
            for (int i = 0; i < buttons.size(); i++) {
                if (buttonY[i] == -100) continue;
                Button b = buttons.get(i);
                int y = buttonY[i];
                boolean active = b.active().getAsBoolean();
                boolean hovered = isHovered(mouseX, mouseY, i);
                graphics.fill(2, y, 2 + BTN_SIZE, y + BTN_SIZE, active ? 0xEE0C4A6E : (hovered ? 0xFF1E293B : 0xFF0F172A));
                graphics.renderOutline(2, y, BTN_SIZE, BTN_SIZE, active ? 0xFF38BDF8 : (hovered ? 0xFF64748B : 0xFF1E293B));
                graphics.drawString(font, b.icon(), 2 + (BTN_SIZE - font.width(b.icon())) / 2, y + 5, active ? 0xFFFFFFFF : b.iconColor(), false);
            }
            graphics.pose().popPose();
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (button != 0 || mouseX < 0 || mouseX > BAR_WIDTH) return false;
            if (isHovered(mouseX, mouseY, PAGES)) {
                playClickSound();
                togglePageBrowser();
                return true;
            }
            // Any other click on the bar closes the page browser
            if (screen.getPageBrowserDrawer() != null && screen.getPageBrowserDrawer().isOpen()) {
                screen.getPageBrowserDrawer().setOpen(false);
            }
            for (int i = PAGES + 1; i < buttons.size(); i++) {
                if (isHovered(mouseX, mouseY, i)) {
                    playClickSound();
                    buttons.get(i).action().run();
                    return true;
                }
            }
            return mouseY >= screen.getHeaderBottomY() && mouseY <= screen.getScreenHeight() - StatusBar.BAR_HEIGHT;
        }

        private void togglePageBrowser() {
            if (screen.getPageBrowserDrawer() == null) return;
            if (!screen.getPageBrowserDrawer().isOpen() && screen.getFavoritesDockWidget() != null) {
                screen.getFavoritesDockWidget().setExpanded(false);
            }
            screen.getPageBrowserDrawer().toggle();
        }

        public void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            if (mouseX < 0 || mouseX > BAR_WIDTH) return;
            for (int i = 0; i < buttons.size(); i++) {
                if (isHovered(mouseX, mouseY, i)) {
                    renderTooltip(graphics, font, screen, Component.translatable(buttons.get(i).tooltipKey()), mouseX, mouseY);
                    return;
                }
            }
        }

        private boolean isHovered(double mouseX, double mouseY, int index) {
            return hit(mouseX, mouseY, 2, buttonY[index], BTN_SIZE, BTN_SIZE);
        }
    }

    /** Floating bar above a multi-selection: wire, box, module, shared box, Balance and delete. */
    public static class SelectionBar {

        public static final int BAR_HEIGHT = 22;
        private static final int BTN_HEIGHT = 16;
        private static final int BTN_SPACING = 3;

        private record ToolbarAction(String icon, Component label, Component tooltip, Runnable action, boolean isDanger, BooleanSupplier available) {}

        private record ButtonSlot(ToolbarAction action, String text, int x, int y, int width) {
            boolean isHovered(double mouseX, double mouseY) {
                return hit(mouseX, mouseY, x, y, width, BTN_HEIGHT);
            }
        }

        private final ClientGui.ScreenContext screen;
        private final List<ToolbarAction> actions;
        private final List<ButtonSlot> buttonSlots = new ArrayList<>();

        private int barX = 0;
        private int barY = 0;
        private int barWidth = 0;
        private int badgeWidth = 0;
        private boolean visible = false;

        public SelectionBar(ClientGui.ScreenContext screen) {
            this.screen = screen;
            BooleanSupplier always = () -> true;
            this.actions = List.of(
                    new ToolbarAction("↔", Component.translatable("gui.gtcalcboard.floating_bar.auto_connect"),
                            Component.translatable("gui.gtcalcboard.floating_bar.tooltip.auto_connect"), screen::performAutoConnectForSelection, false,
                            () -> screen.getEffectiveSelectedNodeIds().size() >= 2),
                    new ToolbarAction("▤", Component.translatable("gui.gtcalcboard.floating_bar.frame"),
                            Component.translatable("gui.gtcalcboard.floating_bar.tooltip.frame"), screen::createFrameFromSelection, false, always),
                    new ToolbarAction("📦", Component.translatable("gui.gtcalcboard.floating_bar.module"),
                            Component.translatable("gui.gtcalcboard.floating_bar.tooltip.module"), screen::performGroupIntoModule, false, always),
                    new ToolbarAction("⧉", Component.translatable("gui.gtcalcboard.floating_bar.shared_frame"),
                            Component.translatable("gui.gtcalcboard.floating_bar.tooltip.shared_frame"), screen::createSharedMachineFrameFromSelection, false, always),
                    new ToolbarAction("⚖", Component.translatable("gui.gtcalcboard.floating_bar.auto_ratio"),
                            Component.translatable("gui.gtcalcboard.floating_bar.tooltip.auto_ratio"), screen::performAutoRatio, false, always),
                    new ToolbarAction("✕", Component.translatable("gui.gtcalcboard.floating_bar.delete"),
                            Component.translatable("gui.gtcalcboard.floating_bar.tooltip.delete"), screen::deleteSelection, true, always));
        }

        public void render(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            visible = layout(font);
            if (!visible) return;

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 310.0f);
            graphics.fill(barX, barY, barX + barWidth, barY + BAR_HEIGHT, 0xF20F172A);
            graphics.renderOutline(barX, barY, barWidth, BAR_HEIGHT, 0xFF38BDF8);
            graphics.renderOutline(barX + 1, barY + 1, barWidth - 2, BAR_HEIGHT - 2, 0x3338BDF8);

            // Selection count, then a divider
            graphics.drawString(font, badgeText(), barX + 6, barY + 7, 0xFF38BDF8, false);
            int dividerX = barX + badgeWidth + 2;
            graphics.fill(dividerX, barY + 4, dividerX + 1, barY + BAR_HEIGHT - 4, 0xFF334155);

            for (ButtonSlot slot : buttonSlots) {
                boolean hovered = slot.isHovered(mouseX, mouseY);
                boolean danger = slot.action().isDanger();
                int bg = hovered ? (danger ? 0x66EF4444 : 0xFF334155) : 0x221E293B;
                int border = hovered ? (danger ? 0xFFEF4444 : 0xFF38BDF8) : 0xFF334155;
                int textCol = danger ? (hovered ? 0xFFFFAAAA : 0xFFF87171) : (hovered ? 0xFFFFFFFF : 0xFFE2E8F0);
                graphics.fill(slot.x(), slot.y(), slot.x() + slot.width(), slot.y() + BTN_HEIGHT, bg);
                graphics.renderOutline(slot.x(), slot.y(), slot.width(), BTN_HEIGHT, border);
                graphics.drawString(font, slot.text(), slot.x() + (slot.width() - font.width(slot.text())) / 2, slot.y() + 4, textCol, false);
            }
            graphics.pose().popPose();
        }

        /** Places the bar above the selection (below it if there is no room); false when it should not show. */
        private boolean layout(Font font) {
            if (screen.isAnyModalOpen() || (screen.getSelectedNodeIds().size() < 2 && selectedTotal() < 2) || screen.isBoxSelecting()) return false;
            double[] b = selectionBounds();
            if (b == null) return false;

            boolean compact = screen.getScreenWidth() < 540;
            badgeWidth = font.width(badgeText()) + 12;
            List<ToolbarAction> shown = actions.stream().filter(a -> a.available().getAsBoolean()).toList();
            List<String> texts = shown.stream().map(a -> compact ? a.icon() : a.icon() + " " + a.label().getString()).toList();
            int relX = badgeWidth + 7;
            for (String text : texts) relX += font.width(text) + 10 + BTN_SPACING;
            barWidth = relX + 3;

            int targetX = (int) Math.round(screen.toScreenX((b[0] + b[2]) / 2.0) - barWidth / 2.0);
            int targetY = (int) Math.round(screen.toScreenY(b[1]) - BAR_HEIGHT - 8);
            int minAllowedY = screen.getHeaderBottomY() + 6;
            int maxAllowedY = screen.getScreenHeight() - StatusBar.BAR_HEIGHT - BAR_HEIGHT - 6;
            if (targetY < minAllowedY) targetY = (int) Math.round(screen.toScreenY(b[3]) + 8);
            barY = Math.max(minAllowedY, Math.min(maxAllowedY, targetY));
            int maxAllowedX = screen.getScreenWidth() - barWidth - screen.getSummaryRightOffset() - 6;
            barX = Math.max(screen.getCanvasLeft() + 6, Math.min(maxAllowedX, targetX));

            buttonSlots.clear();
            int x = barX + badgeWidth + 7;
            for (int i = 0; i < shown.size(); i++) {
                int width = font.width(texts.get(i)) + 10;
                buttonSlots.add(new ButtonSlot(shown.get(i), texts.get(i), x, barY + (BAR_HEIGHT - BTN_HEIGHT) / 2, width));
                x += width + BTN_SPACING;
            }
            return true;
        }

        private int selectedTotal() {
            return screen.getSelectedNodeIds().size() + screen.getSelectedFrameIds().size() + screen.getSelectedNoteIds().size();
        }

        private String badgeText() {
            return Component.translatable("gui.gtcalcboard.floating_bar.count", selectedTotal()).getString();
        }

        /** Canvas bounds {minX, minY, maxX, maxY} of the selected machines, boxes and notes, or null. */
        private double[] selectionBounds() {
            Set<String> selNodes = screen.getSelectedNodeIds();
            Set<String> selFrames = screen.getSelectedFrameIds();
            Set<String> selNotes = screen.getSelectedNoteIds();
            double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
            for (ClientGuiCard nw : screen.getNodeWidgets()) {
                CoreModelNode n = nw.getNode();
                if (selNodes.contains(n.getId())) grow(b, n.getPosX(), n.getPosY(), nw.getWidth(), nw.getHeight());
            }
            if (screen.getGraph() != null) {
                for (CoreModelBox f : screen.getGraph().getFrames()) {
                    if (selFrames.contains(f.getId())) grow(b, f.getPosX(), f.getPosY(), f.getWidth(), f.getHeight());
                }
                for (CoreModelBox.Note note : screen.getGraph().getStickyNotes()) {
                    if (selNotes.contains(note.getId())) grow(b, note.getPosX(), note.getPosY(), note.getWidth(), note.getHeight());
                }
            }
            return b[0] == Double.MAX_VALUE ? null : b;
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!visible || !hit(mouseX, mouseY, barX, barY, barWidth, BAR_HEIGHT)) return false;
            if (button == 0) {
                for (ButtonSlot slot : buttonSlots) {
                    if (slot.isHovered(mouseX, mouseY)) {
                        playClickSound();
                        slot.action().action().run();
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
                    renderTooltip(graphics, font, screen, slot.action().tooltip(), mouseX, mouseY);
                    return;
                }
            }
        }
    }

    /** The Details panel on the right: machine, junction, module slot or page settings. */
    public static class DetailsPanel {

        public static final int PANEL_WIDTH = 195;

        private final ClientGui.ScreenContext screen;
        private ClientGuiCard targetWidget = null;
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

        /** Visible, and its machine is still on the page. */
        public boolean isVisible() {
            if (pageSettingsMode) return visible;
            if (!visible || targetWidget == null) return false;
            return screen.getGraph() == null || screen.getGraph().findNodeById(targetWidget.getNode().getId()) != null;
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
            if (!wasVisible) screen.onNodeInspectorOpened();
        }

        public void setTargetWidget(ClientGuiCard widget) {
            boolean wasVisible = this.visible;
            this.targetWidget = widget;
            this.pageSettingsMode = false;
            this.visible = widget != null;
            if (visible) {
                ClientDialogDetails.SubInspector active = getActiveInspector();
                if (active != null) active.bind(widget);
                if (!wasVisible) screen.onNodeInspectorOpened();
            } else {
                unbindAllSubInspectors();
                if (wasVisible) screen.onNodeInspectorClosed();
            }
        }

        public void close() {
            if (!visible) return;
            this.visible = false;
            this.targetWidget = null;
            this.pageSettingsMode = false;
            this.pendingTooltip = null;
            unbindAllSubInspectors();
            screen.onNodeInspectorClosed();
        }

        private void unbindAllSubInspectors() {
            machineInspector.bind(null);
            junctionInspector.bind(null);
            boundaryPinInspector.bind(null);
            pageSettingsInspector.bind(null);
        }

        public ClientGuiCard getTargetWidget() {
            return targetWidget;
        }

        public int getPanelWidth() {
            return isVisible() ? PANEL_WIDTH : 0;
        }

        private int panelX() {
            return screen.getScreenWidth() - PANEL_WIDTH - 6;
        }

        private int panelY() {
            return screen.getToolbarY() + 22;
        }

        private boolean isMouseOver(double mouseX, double mouseY) {
            return isVisible() && hit(mouseX, mouseY, panelX(), panelY(), PANEL_WIDTH, getPanelHeight());
        }

        /** Swallows scrolling over the panel. */
        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            return isMouseOver(mouseX, mouseY);
        }

        private int getPanelHeight() {
            int minH = Math.max(160, screen.getScreenHeight() - panelY() - 32);
            if (pageSettingsMode) return Math.max(pageSettingsInspector.getContentHeight(), Math.min(250, minH));
            if (targetWidget == null) return minH;
            CoreModelNode node = targetWidget.getNode();
            if (node.isJunction() || node.isBoundaryPin()) return Math.max(minH, getActiveInspector().getContentHeight());
            return Math.max(minH, machineInspector.calculateContentHeight(node));
        }

        private ClientDialogDetails.SubInspector getActiveInspector() {
            if (pageSettingsMode) return pageSettingsInspector;
            if (targetWidget == null) return null;
            CoreModelNode node = targetWidget.getNode();
            if (node.isJunction()) return junctionInspector;
            if (node.isBoundaryPin()) return boundaryPinInspector;
            return machineInspector;
        }

        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
            if (!isVisible()) return;
            this.pendingTooltip = null;
            int px = panelX();
            int py = panelY();
            int ph = getPanelHeight();

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 350.0f);
            graphics.fill(px, py, px + PANEL_WIDTH, py + ph, 0xF5101522);
            graphics.renderOutline(px, py, PANEL_WIDTH, ph, 0xFF334155);
            ClientDialogDetails.SubInspector active = getActiveInspector();
            if (active != null) {
                active.bind(targetWidget);
                active.render(graphics, Minecraft.getInstance().font, px, py, ph, mouseX, mouseY);
                this.pendingTooltip = active.getPendingTooltip();
            }
            graphics.pose().popPose();
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!isMouseOver(mouseX, mouseY)) return false;
            int px = panelX();
            int py = panelY();
            if (button == 0) {
                if (hit(mouseX, mouseY, px + PANEL_WIDTH - 16, py + 5, 12, 12)) {
                    close();
                    return true;
                }
                ClientDialogDetails.SubInspector active = getActiveInspector();
                if (active != null) {
                    active.bind(targetWidget);
                    active.mouseClicked(px, py, mouseX, mouseY, button);
                }
            }
            return true;
        }

        public void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            if (!isVisible() || pendingTooltip == null) return;
            renderTooltip(graphics, font, screen, pendingTooltip, mouseX, mouseY);
            pendingTooltip = null;
        }
    }
}
