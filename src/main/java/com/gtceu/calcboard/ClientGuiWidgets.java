package com.gtceu.calcboard;

import java.util.*;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import com.gtceu.calcboard.ClientDialog.Kit;
import com.gtceu.calcboard.ClientGui.Theme;
import static com.gtceu.calcboard.ClientDialog.*;

public final class ClientGuiWidgets {
    private ClientGuiWidgets() {}

    private static void renderTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, Component text, int mouseX, int mouseY) {
        ClientRenderTooltips.Board.renderTooltip(graphics, font, text, mouseX, mouseY, screen.width, screen.height);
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
        private final ClientGuiScreen screen;

        private final Kit kit = new Kit();
        private boolean pauseHovered = false;

        public StatusBar(ClientGuiScreen screen) {
            this.screen = screen;
        }

        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
            int width = screen.width;
            int y = screen.height - BAR_HEIGHT;
            Kit k = kit.begin(graphics, mouseX, mouseY);

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 320.0f);
            graphics.fill(0, y, width, y + BAR_HEIGHT, Theme.BAR);
            graphics.fill(0, y, width, y + 1, Theme.LINE);

            int selectedCount = screen.selectionModel.selectedNodeIds.size();
            k.text(selectedCount > 0
                    ? text("gui.gtcalcboard.statusbar.selected_nodes", selectedCount)
                    : text("gui.gtcalcboard.statusbar.total_nodes", screen.getGraph().getNodes().size(), screen.getGraph().getConnections().size()),
                    8, y + 6, Theme.MUTED);
            if (width >= 520) k.textCenter(text("gui.gtcalcboard.statusbar.hint_shortcuts"), width / 2, y + 6, Theme.FAINT);

            // Pause toggle, only in single player
            pauseHovered = false;
            if (Minecraft.getInstance().hasSingleplayerServer()) {
                boolean on = CoreStorage.getInstance().isPauseGameInSingleplayer();
                String label = text(on ? "gui.gtcalcboard.statusbar.pause_on" : "gui.gtcalcboard.statusbar.pause_off");
                int w = k.font.width(label) + 12;
                pauseHovered = k.tab(label, width - 8 - w, y + 2, w, BAR_HEIGHT - 4, on, this::togglePause);
            }
            graphics.pose().popPose();
        }

        private void togglePause() {
            boolean on = !CoreStorage.getInstance().isPauseGameInSingleplayer();
            CoreStorage.getInstance().setPauseGameInSingleplayer(on);
            screen.rebuildWidgets();
            screen.markSummaryDirty();
            Notice.show(Component.translatable("gui.gtcalcboard.toast.pause_toggle_hint", on ? "ON" : "OFF"));
        }

        public void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            if (pauseHovered) renderTooltip(graphics, font, screen, Component.translatable("gui.gtcalcboard.tooltip.btn_pause_toggle"), mouseX, mouseY);
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (mouseY < screen.height - BAR_HEIGHT || mouseY > screen.height || button != 0) return false;
            kit.click(mouseX, mouseY);
            return true;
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
            graphics.disableScissor();
            this.renderDecorations(graphics);
        }
    }

    /** Toast message at the bottom center of the board, fading in and out. */
    public static final class Notice {

        private static Component currentMessage = null;
        private static int currentColor = Theme.TEXT;
        private static long showTimestamp = 0;
        private static final long DURATION_MS = 2200;
        private static final long FADE_MS = 250;

        private Notice() {}

        public static void show(Component message) {
            show(message, Theme.TEXT);
        }

        /** For something that did not work, or worked out badly. */
        public static void problem(Component message) {
            show(Component.literal("⚠ ").append(message), Theme.PROBLEM);
        }

        private static void show(Component message, int color) {
            currentMessage = message;
            currentColor = color;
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
            graphics.fill(boxX, boxY, boxX + boxW, boxY + boxH, Theme.alpha(Theme.PANEL, alphaInt));
            graphics.renderOutline(boxX, boxY, boxW, boxH, Theme.alpha(Theme.CARD_LINE, alphaInt));
            graphics.drawString(font, currentMessage, boxX + 14, boxY + 7, Theme.alpha(currentColor, alphaInt), false);
        }
    }

    /**
     * The Favorites tab of the left dock ({@link ClientGuiDock}). The EMI part lives behind {@link FavoritesDockHandler},
     * so this class loads without EMI; without EMI the tab is not shown.
     */
    public static class FavoritesDock {

        /** Only set when EMI is loaded. */
        private final FavoritesDockHandler handler;

        public FavoritesDock(ClientGuiScreen screen) {
            this.handler = CoreUtil.ModCompat.isEmiLoaded() ? createEmiHandler(screen) : null;
        }

        private static FavoritesDockHandler createEmiHandler(ClientGuiScreen screen) {
            return new ViewerEmiFavorites(screen);
        }

        public boolean available() {
            return handler != null;
        }

        /** The dock switched to another tab or folded. */
        public void onHidden() {
            if (handler != null) handler.onHidden();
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

        public boolean renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            return handler != null && handler.renderTooltips(graphics, font, mouseX, mouseY);
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            return handler != null && handler.keyPressed(keyCode, scanCode, modifiers);
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            return handler != null && handler.mouseClicked(mouseX, mouseY, button);
        }

        public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
            return handler != null && handler.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        }

        public boolean mouseReleased(double mouseX, double mouseY, int button) {
            return handler != null && handler.mouseReleased(mouseX, mouseY, button);
        }

        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            return handler != null && handler.mouseScrolled(mouseX, mouseY, delta);
        }
    }

    /** The Favorites tab's recipe-viewer side (EMI). It draws in the dock's content area and may open a flyout right of it. */
    public interface FavoritesDockHandler {

        void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick);

        /** Returns true when it drew one, or the mouse is on the flyout, so the board shows none. */
        boolean renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY);

        boolean keyPressed(int keyCode, int scanCode, int modifiers);

        boolean mouseClicked(double mouseX, double mouseY, int button);

        boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY);

        boolean mouseReleased(double mouseX, double mouseY, int button);

        boolean mouseScrolled(double mouseX, double mouseY, double delta);

        void onHidden();

        boolean isEmiLoading();
    }

    /** Dropdown under a machine card listing its hidden slots; clicking one shows it again. */
    public static class HiddenPortsPopup {

        private record HiddenPortEntry(boolean isInput, int portIndex, CoreModelRecipe.Stack stack) {}

        private static final int WIDTH = 170;
        private final ClientGuiCard widget;
        private final Kit kit = new Kit();
        public boolean visible = false;

        public HiddenPortsPopup(ClientGuiCard widget) {
            this.widget = widget;
        }

        public void toggle() {
            this.visible = !this.visible;
        }

        public void close() {
            this.visible = false;
        }

        public boolean isPointInside(double mouseX, double mouseY) {
            return visible && inside(mouseX, mouseY, popupX(), popupY(), WIDTH, popupHeight(hiddenPorts().size()));
        }

        private List<HiddenPortEntry> hiddenPorts() {
            List<HiddenPortEntry> list = new ArrayList<>();
            CoreModelNode node = widget.node;
            for (int idx : node.portVisibility.getHiddenInputIndices()) {
                if (idx >= 0 && idx < node.inputs.size()) list.add(new HiddenPortEntry(true, idx, node.inputs.get(idx)));
            }
            for (int idx : node.portVisibility.getHiddenOutputIndices()) {
                if (idx >= 0 && idx < node.outputs.size()) list.add(new HiddenPortEntry(false, idx, node.outputs.get(idx)));
            }
            return list;
        }

        private static int popupHeight(int portCount) {
            return 22 + Math.max(1, portCount) * 20 + 4;
        }

        private int popupX() {
            return (int) widget.node.posX + widget.node.getCardWidth() - WIDTH - 4;
        }

        private int popupY() {
            return (int) widget.node.posY + widget.getHeight() + 2;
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
            Kit k = kit.begin(graphics, mouseX, mouseY);
            k.panel(px, py, WIDTH, popupHeight(ports.size()));
            k.text(text("gui.gtcalcboard.hidden_port_popup_title") + " (" + ports.size() + ")", px + 6, py + 6, Theme.TEXT);

            int rowY = py + 20;
            for (HiddenPortEntry entry : ports) {
                if (k.hit(px + 3, rowY, WIDTH - 6, 18, () -> unhide(entry))) Theme.hoverBox(graphics, px + 3, rowY, WIDTH - 6, 18);
                k.text(text(entry.isInput ? "gui.gtcalcboard.input" : "gui.gtcalcboard.output"), px + 6, rowY + 5, entry.isInput ? Theme.INPUT : Theme.OUTPUT);
                ClientRender.Ingredients.render(graphics, entry.stack, px + 44, rowY + 1);
                k.text(k.font.plainSubstrByWidth(entry.stack.getDisplayName(), WIDTH - 70), px + 64, rowY + 5, Theme.TEXT);
                rowY += 20;
            }
        }

        private void unhide(HiddenPortEntry entry) {
            CoreModelNode node = widget.node;
            if (entry.isInput) {
                node.portVisibility.unhideInputPort(entry.portIndex);
            } else {
                node.portVisibility.unhideOutputPort(entry.portIndex);
            }
            widget.invalidateCache();
            if (widget.parent != null) widget.parent.markSummaryDirty();
            if (node.portVisibility.getTotalHiddenCount() <= 0) visible = false;
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!visible || button != 0) return false;
            if (!isPointInside(mouseX, mouseY)) {
                visible = false;
                return false;
            }
            kit.click(mouseX, mouseY);
            return true;
        }
    }

    /** Keyboard shortcut cheat sheet at the bottom left of the board. */
    public static class HotkeyHud {
        private static final int WIDTH = 195;
        private static final int HEADER_HEIGHT = 18;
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

        private final ClientGuiScreen screen;
        private final Kit kit = new Kit();
        public boolean expanded;
        private double scrollY = 0;

        public HotkeyHud(ClientGuiScreen screen) {
            this.screen = screen;
        }

        public void toggle() {
            expanded = !expanded;
        }

        private int panelX() {
            return screen.getCanvasLeft() + 4;
        }

        private int panelHeight() {
            return Math.min(HEADER_HEIGHT + KEYS.length * LINE_HEIGHT + 6, screen.height - BOTTOM_OFFSET - 16);
        }

        private int panelY() {
            return screen.height - panelHeight() - BOTTOM_OFFSET;
        }

        private int maxScroll() {
            return HEADER_HEIGHT + KEYS.length * LINE_HEIGHT + 6 - panelHeight();
        }

        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (!expanded) return;
            int x = panelX(), y = panelY(), h = panelHeight();
            Kit k = kit.begin(graphics, mouseX, mouseY);
            k.panel(x, y, WIDTH, h);
            k.box(x, y, WIDTH, HEADER_HEIGHT, Theme.BAR, Theme.LINE);
            k.text(text("gui.gtcalcboard.hotkey_hud.title"), x + 6, y + 5, Theme.TEXT);
            k.closeBox(x + WIDTH - 16, y + 2, this::toggle);
            String tutorial = text("gui.gtcalcboard.tutorial_btn");
            int tutW = k.font.width(tutorial) + 10;
            k.button(tutorial, x + WIDTH - 20 - tutW, y + 2, tutW, 14, () -> {
                expanded = false;
                ClientTutorial.INSTANCE.startTutorial(screen);
            });

            scrollY = Math.min(maxScroll(), scrollY);
            ClientGui.Scissor.enableScissor(graphics, x + 1, y + HEADER_HEIGHT, x + WIDTH - 1, y + h - 1);
            int curY = y + HEADER_HEIGHT + 4 - (int) scrollY;
            for (String[] line : KEYS) {
                k.text(line[0], x + 6, curY, Theme.TEXT);
                k.textRight(text(line[1]), x + WIDTH - 6, curY, Theme.MUTED);
                curY += LINE_HEIGHT;
            }
            graphics.disableScissor();
        }

        private boolean isMouseOver(double mouseX, double mouseY) {
            return expanded && inside(mouseX, mouseY, panelX(), panelY(), WIDTH, panelHeight());
        }

        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (!isMouseOver(mouseX, mouseY) || maxScroll() == 0) return false;
            scrollY = Math.max(0, Math.min(maxScroll(), scrollY - delta * LINE_HEIGHT));
            return true;
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!isMouseOver(mouseX, mouseY)) return false;
            kit.click(mouseX, mouseY);
            return true;
        }
    }

    /** Popup from All-Page Totals: how much each page makes and uses of one item or fluid. */
    public static class ContributionPopup {
        private final Kit kit = new Kit();
        public boolean visible = false;
        private CoreModelRecipe.Stack targetStack = null;
        private List<CoreSolverSummary.GlobalSummary.PageContribution> contributions = null;
        private double netRate = 0.0;
        private double scrollY = 0;
        private double maxScrollY = 0;

        private static final int POPUP_WIDTH = 280;
        private static final int POPUP_HEIGHT = 200;
        private static final int ROW_HEIGHT = 22;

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
            int px = (screenWidth - POPUP_WIDTH) / 2;
            int py = (screenHeight - POPUP_HEIGHT) / 2;
            int right = px + POPUP_WIDTH;
            Kit k = kit.begin(graphics, mouseX, mouseY);

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 750.0f);
            k.frame(px, py, POPUP_WIDTH, POPUP_HEIGHT, "");
            ClientRender.Ingredients.render(graphics, targetStack, px + 6, py + 2);
            k.text(k.font.plainSubstrByWidth(targetStack.getDisplayName(), POPUP_WIDTH - 52), px + 26, py + 6, Theme.TEXT);
            k.closeBox(right - 18, py + 3, this::close);
            k.text(text("gui.gtcalcboard.global_balance.breakdown_header"), px + 8, py + 27, Theme.MUTED);

            int listY = py + 40;
            int footerY = py + POPUP_HEIGHT - 26;
            int listH = footerY - listY - 2;
            maxScrollY = Math.max(0, contributions.size() * ROW_HEIGHT - listH);
            scrollY = Math.min(maxScrollY, scrollY);
            ClientGui.Scissor.enableScissor(graphics, px + 4, listY, right - 4, listY + listH);
            int curY = listY - (int) scrollY;
            if (contributions.isEmpty()) k.text(text("gui.gtcalcboard.none"), px + 10, curY + 6, Theme.FAINT);
            for (CoreSolverSummary.GlobalSummary.PageContribution contrib : contributions) {
                if (curY >= listY - ROW_HEIGHT && curY <= listY + listH) renderContributionRow(k, px, curY, contrib);
                curY += ROW_HEIGHT;
            }
            graphics.disableScissor();

            graphics.fill(px + 6, footerY, right - 6, footerY + 1, Theme.LINE);
            k.text(text("gui.gtcalcboard.global_balance.net_total"), px + 8, footerY + 9, Theme.MUTED);
            k.textRight((netRate > 0.0001 ? "+" : "") + ClientGuiFormat.formatRate(netRate, targetStack.isFluid()), right - 8, footerY + 9,
                    netRate < -0.0001 ? Theme.PROBLEM : Theme.POWER);
            graphics.pose().popPose();
        }

        /** The page's name, with what it makes and uses on the right. */
        private void renderContributionRow(Kit k, int px, int y, CoreSolverSummary.GlobalSummary.PageContribution contrib) {
            k.box(px + 6, y, POPUP_WIDTH - 12, 20, Theme.CARD, Theme.CARD_LINE);
            k.text(k.font.plainSubstrByWidth(contrib.pageName(), 110), px + 10, y + 6, Theme.TEXT);
            int right = px + POPUP_WIDTH - 12;
            if (contrib.hasConsumption()) {
                String used = "-" + ClientGuiFormat.formatRate(contrib.consumedRate(), targetStack.isFluid());
                k.textRight(used, right, y + 6, Theme.INPUT);
                right -= k.font.width(used) + 6;
            }
            if (contrib.hasProduction()) {
                k.textRight("+" + ClientGuiFormat.formatRate(contrib.producedRate(), targetStack.isFluid()), right, y + 6, Theme.OUTPUT);
            }
        }

        /** Swallows every click while open; the close button or a click outside closes it. */
        public boolean mouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
            if (!visible) return false;
            if (!inside(mouseX, mouseY, (screenWidth - POPUP_WIDTH) / 2, (screenHeight - POPUP_HEIGHT) / 2, POPUP_WIDTH, POPUP_HEIGHT)) {
                close();
            } else if (button == 0) {
                kit.click(mouseX, mouseY);
            }
            return true;
        }

        public boolean mouseScrolled(double mouseX, double mouseY, double delta, int screenWidth, int screenHeight) {
            if (!visible || maxScrollY <= 0) return false;
            if (!inside(mouseX, mouseY, (screenWidth - POPUP_WIDTH) / 2, (screenHeight - POPUP_HEIGHT) / 2, POPUP_WIDTH, POPUP_HEIGHT)) return false;
            scrollY = Math.max(0, Math.min(maxScrollY, scrollY - delta * 16.0));
            return true;
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) close();
            return true;
        }
    }

    /** Floating bar above a multi-selection: wire, box, module, shared box, Balance and delete. */
    public static class SelectionBar {

        public static final int BAR_HEIGHT = 22;
        private static final int BTN_SPACING = 3;

        private record BarAction(String label, String tooltipKey, Runnable action, Kit.Style style, BooleanSupplier available) {}

        private final ClientGuiScreen screen;
        private final Kit kit = new Kit();
        private final List<BarAction> actions;

        private int barX, barY, barWidth;
        private boolean visible = false;
        private BarAction hovered = null;

        public SelectionBar(ClientGuiScreen screen) {
            this.screen = screen;
            this.actions = List.of(
                    action("auto_connect", Kit.Style.NORMAL, screen::performAutoConnectForSelection, () -> screen.getEffectiveSelectedNodeIds().size() >= 2),
                    action("frame", Kit.Style.NORMAL, () -> screen.actionHandler.createFrameFromSelection(), () -> true),
                    action("module", Kit.Style.NORMAL, () -> screen.toolbarWidget.actionHandler.performGroupIntoModule(), () -> true),
                    action("shared_frame", Kit.Style.NORMAL, () -> screen.actionHandler.createSharedMachineFrameFromSelection(), () -> true),
                    action("auto_ratio", Kit.Style.NORMAL, () -> screen.toolbarWidget.actionHandler.performAutoRatio(), () -> true),
                    action("delete", Kit.Style.DANGER, screen::deleteSelection, () -> true));
        }

        private static BarAction action(String key, Kit.Style style, Runnable action, BooleanSupplier available) {
            return new BarAction(text("gui.gtcalcboard.floating_bar." + key), "gui.gtcalcboard.floating_bar.tooltip." + key, action, style, available);
        }

        public void render(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            hovered = null;
            visible = !screen.dialogManager.isAnyModalOpen() && selectedTotal() >= 2 && !screen.canvasHandler.ctx.selection.isBoxSelecting;
            double[] bounds = visible ? selectionBounds() : null;
            visible = bounds != null;
            if (!visible) return;
            List<BarAction> shown = actions.stream().filter(a -> a.available().getAsBoolean()).toList();
            String count = text("gui.gtcalcboard.floating_bar.count", selectedTotal());
            int buttonsX = font.width(count) + 19;
            barWidth = buttonsX + 3;
            for (BarAction a : shown) barWidth += font.width(a.label()) + 10 + BTN_SPACING;
            place(bounds);

            Kit k = kit.begin(graphics, mouseX, mouseY);
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 310.0f);
            k.box(barX, barY, barWidth, BAR_HEIGHT, Theme.PANEL, Theme.CARD_LINE);
            k.text(count, barX + 6, barY + 7, Theme.SELECTED);
            graphics.fill(barX + buttonsX - 5, barY + 4, barX + buttonsX - 4, barY + BAR_HEIGHT - 4, Theme.CARD_LINE);
            int x = barX + buttonsX;
            for (BarAction a : shown) {
                int w = font.width(a.label()) + 10;
                if (k.button(a.label(), x, barY + 3, w, 16, a.style(), a.action())) hovered = a;
                x += w + BTN_SPACING;
            }
            graphics.pose().popPose();
        }

        /** Places the bar above the selection, or below it if there is no room. */
        private void place(double[] b) {
            int targetX = (int) Math.round(screen.toScreenX((b[0] + b[2]) / 2.0) - barWidth / 2.0);
            int targetY = (int) Math.round(screen.toScreenY(b[1]) - BAR_HEIGHT - 8);
            int minAllowedY = screen.getHeaderBottomY() + 6;
            int maxAllowedY = screen.height - StatusBar.BAR_HEIGHT - BAR_HEIGHT - 6;
            if (targetY < minAllowedY) targetY = (int) Math.round(screen.toScreenY(b[3]) + 8);
            barY = Math.max(minAllowedY, Math.min(maxAllowedY, targetY));
            int maxAllowedX = screen.width - barWidth - screen.getSummaryRightOffset() - 6;
            barX = Math.max(screen.getCanvasLeft() + 6, Math.min(maxAllowedX, targetX));
        }

        private int selectedTotal() {
            return screen.selectionModel.selectedNodeIds.size() + screen.selectionModel.selectedFrameIds.size() + screen.selectionModel.selectedNoteIds.size();
        }

        /** Canvas bounds {minX, minY, maxX, maxY} of the selected machines, boxes and notes, or null. */
        private double[] selectionBounds() {
            Set<String> selNodes = screen.selectionModel.selectedNodeIds;
            Set<String> selFrames = screen.selectionModel.selectedFrameIds;
            Set<String> selNotes = screen.selectionModel.selectedNoteIds;
            double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
            for (ClientGuiCard nw : screen.nodeWidgets) {
                CoreModelNode n = nw.node;
                if (selNodes.contains(n.id)) grow(b, n.posX, n.posY, nw.node.getCardWidth(), nw.getHeight());
            }
            if (screen.getGraph() != null) {
                for (CoreModelBox f : screen.getGraph().getFrames()) {
                    if (selFrames.contains(f.id)) grow(b, f.posX, f.posY, f.width, f.height);
                }
                for (CoreModelBox.Note note : screen.getGraph().getStickyNotes()) {
                    if (selNotes.contains(note.id)) grow(b, note.posX, note.posY, note.width, note.height);
                }
            }
            return b[0] == Double.MAX_VALUE ? null : b;
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!visible || !inside(mouseX, mouseY, barX, barY, barWidth, BAR_HEIGHT)) return false;
            if (button == 0) kit.click(mouseX, mouseY);
            return true;
        }

        public void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            if (hovered != null) renderTooltip(graphics, font, screen, Component.translatable(hovered.tooltipKey()), mouseX, mouseY);
        }
    }

    /** The Details panel on the right: machine, junction, module slot or page settings. */
    public static class DetailsPanel {

        public static final int PANEL_WIDTH = 195;

        private final ClientGuiScreen screen;
        public ClientGuiCard targetWidget = null;
        private boolean visible = false;
        private boolean pageSettingsMode = false;
        private Component pendingTooltip = null;

        private final ClientDialogDetails.Machine machineInspector;
        private final ClientDialogDetails.Junction junctionInspector;
        private final ClientDialogDetails.BoundaryPin boundaryPinInspector;
        private final ClientDialogDetails.PageSettings pageSettingsInspector;

        public DetailsPanel(ClientGuiScreen screen) {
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
            return screen.getGraph() == null || screen.getGraph().findNodeById(targetWidget.node.id) != null;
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

        public int getPanelWidth() {
            return isVisible() ? PANEL_WIDTH : 0;
        }

        private int panelX() {
            return screen.width - PANEL_WIDTH - 6;
        }

        private int panelY() {
            return screen.getToolbarY() + 22;
        }

        private boolean isMouseOver(double mouseX, double mouseY) {
            return isVisible() && inside(mouseX, mouseY, panelX(), panelY(), PANEL_WIDTH, getPanelHeight());
        }

        /** Swallows scrolling over the panel. */
        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            return isMouseOver(mouseX, mouseY);
        }

        private int getPanelHeight() {
            int minH = Math.max(160, screen.height - panelY() - 32);
            if (pageSettingsMode) return Math.max(pageSettingsInspector.getContentHeight(), Math.min(250, minH));
            if (targetWidget == null) return minH;
            CoreModelNode node = targetWidget.node;
            if (node.isJunction() || node.isBoundaryPin()) return Math.max(minH, getActiveInspector().getContentHeight());
            return Math.max(minH, machineInspector.calculateContentHeight(node));
        }

        private ClientDialogDetails.SubInspector getActiveInspector() {
            if (pageSettingsMode) return pageSettingsInspector;
            if (targetWidget == null) return null;
            CoreModelNode node = targetWidget.node;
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
            graphics.fill(px, py, px + PANEL_WIDTH, py + ph, Theme.PANEL);
            graphics.renderOutline(px, py, PANEL_WIDTH, ph, Theme.LINE);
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
                if (inside(mouseX, mouseY, px + PANEL_WIDTH - 16, py + 5, 12, 12)) {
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
