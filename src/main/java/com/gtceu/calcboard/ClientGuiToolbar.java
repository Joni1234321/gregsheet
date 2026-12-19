package com.gtceu.calcboard;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;

import java.util.*;

/**
 * Top horizontal toolbar widget managing quick access buttons, layout modes, tools, and dropdown menus.
 */
public class ClientGuiToolbar {
    private final ClientGui.ScreenContext screen;
    private final ClientGuiActions.Toolbar actionHandler;

    /** A button on the bar. Positions are worked out each frame. */
    private record Button(String label, String tooltipKey, int color, Runnable action, int x, int w) {}

    /** A row in the More menu. A null label draws a dividing line. */
    private record MenuItem(String label, String shortcut, String tooltipKey, Runnable action, boolean keepOpen) {
        static MenuItem divider() { return new MenuItem(null, null, null, null, false); }

        int height() { return label == null ? 5 : ROW_H; }
    }

    private static final int ROW_H = 14;
    private static final int GAP = 3;

    private final List<Button> buttons = new ArrayList<>();
    private final List<MenuItem> menuItems = new ArrayList<>();
    private boolean menuOpen = false;
    private boolean fitInMenu = false;
    private boolean rateInMenu = false;
    private int moreBtnX, moreBtnW;
    private int menuX, menuW, menuH, menuScroll;
    private int tbX, tbY, tbW, tbH = 18;

    public ClientGuiToolbar(ClientGui.ScreenContext screen) {
        this.screen = screen;
        this.actionHandler = new ClientGuiActions.Toolbar(screen);
    }

    public boolean isOverflowMenuOpen() {
        return menuOpen;
    }

    public void closeDropdown() {
        this.menuOpen = false;
    }

    public void render(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 300.0f);
        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();

        Font font = Minecraft.getInstance().font;
        this.tbX = screen.getDynamicLeftMargin();
        this.tbY = screen.getToolbarY();
        this.tbW = Math.max(200, screen.getScreenWidth() - tbX - 8);

        graphics.fill(tbX, tbY, tbX + tbW, tbY + tbH, 0xF50F172A);
        graphics.renderOutline(tbX, tbY, tbW, tbH, 0xFF1E293B);
        layoutButtons(font);
        for (Button b : buttons) drawButton(graphics, font, b, mouseX, mouseY);
        if (menuOpen) renderMenu(graphics, font, mouseX, mouseY);

        graphics.pose().popPose();
    }

    private ApiStoragePages.Page getActivePage() {
        return screen != null ? screen.getActiveBoardPage() : ApiStorage.getInstance().getActivePage();
    }

    private static String text(String key) {
        return Component.translatable(key).getString();
    }

    /** Lays out the bar. On a narrow window the rate unit, then Fit View, move into More. */
    private void layoutButtons(Font font) {
        ApiStoragePages.Page page = getActivePage();
        String title = page != null && page.getName() != null && !page.getName().isEmpty() ? page.getName() : "Untitled Page";
        String rate = ClientGuiFormat.getActiveTimeUnit().getSuffix();
        String more = text("gui.gtcalcboard.toolbar.more") + " ▼";
        int rightStart = tbX + tbW - 70;

        for (int hide = 0; hide <= 2; hide++) {
            buttons.clear();
            rateInMenu = hide >= 1;
            fitInMenu = hide >= 2;
            int x = tbX + 2;
            x = add(font, x, font.plainSubstrByWidth(title, 120) + " ▼", "gui.gtcalcboard.tooltip.btn_switch_page", 0xFFE2E8F0, screen::openQuickPageSwitcher) + 2;
            x = add(font, x, "🔍 " + text("gui.gtcalcboard.search"), "gui.gtcalcboard.tooltip.btn_search_recipes", 0xFF38BDF8, this::openSearch);
            x = add(font, x, "▤ " + text("gui.gtcalcboard.arrange"), "gui.gtcalcboard.tooltip.btn_arrange", 0xFFCBD5E1, screen::arrangeBoard);
            x = add(font, x, "⚖ " + text("gui.gtcalcboard.auto_ratio"), "gui.gtcalcboard.tooltip.btn_auto_ratio", 0xFFCBD5E1, this::performDefaultAutoRatio);
            if (!fitInMenu) x = add(font, x, "⌖ " + text("gui.gtcalcboard.fit_view"), "gui.gtcalcboard.tooltip.btn_fit_view", 0xFFCBD5E1, screen::fitToView);
            if (!rateInMenu) x = add(font, x, rate, "gui.gtcalcboard.tooltip.btn_time_unit", 0xFFFDE68A, this::cycleTimeUnit);
            moreBtnX = x;
            x = add(font, x, more, "gui.gtcalcboard.toolbar.more_tooltip", menuOpen ? 0xFFFFFFFF : 0xFFCBD5E1, this::toggleMenu);
            moreBtnW = x - GAP - moreBtnX;
            if (x <= rightStart) break;
        }

        int x = rightStart + 6;
        x = add(font, x, "↶", "gui.gtcalcboard.tooltip.btn_undo", 0xFF94A3B8, screen::undo) - GAP + 2;
        x = add(font, x, "↷", "gui.gtcalcboard.tooltip.btn_redo", 0xFF94A3B8, screen::redo) - GAP + 6;
        add(font, x, "✕", "gui.gtcalcboard.tooltip.btn_close", 0xFF94A3B8, screen::closeScreen);
    }

    private int add(Font font, int x, String label, String tooltipKey, int color, Runnable action) {
        int w = Math.max(18, font.width(label) + 10);
        buttons.add(new Button(label, tooltipKey, color, action, x, w));
        return x + w + GAP;
    }

    private void drawButton(GuiGraphics graphics, Font font, Button b, int mouseX, int mouseY) {
        boolean hovered = isHovered(mouseX, mouseY, b.x(), b.w()) || (b.x() == moreBtnX && menuOpen);
        boolean close = "✕".equals(b.label());
        graphics.fill(b.x(), tbY + 1, b.x() + b.w(), tbY + tbH - 1, hovered ? (close ? 0xFF7F1D1D : 0xFF1E293B) : 0xFF0F172A);
        graphics.renderOutline(b.x(), tbY + 1, b.w(), tbH - 2, hovered ? (close ? 0xFFEF4444 : 0xFF38BDF8) : 0xFF1E293B);
        graphics.drawCenteredString(font, b.label(), b.x() + b.w() / 2, tbY + 5, hovered ? 0xFFFFFFFF : b.color());
    }

    private void openSearch() {
        if (screen.getSearchDialog() != null) {
            double[] center = screen.getScreenCenterCanvasPosition();
            screen.getSearchDialog().openAt(center[0], center[1]);
        }
    }

    private void cycleTimeUnit() {
        var next = ClientGuiFormat.getActiveTimeUnit().next();
        ClientGuiFormat.setActiveTimeUnit(next);
        ApiStorage.getInstance().setTimeUnit(next);
        ApiStorage.getInstance().saveForCurrentContext();
        screen.markSummaryDirty();
    }

    private void toggleMenu() {
        menuOpen = !menuOpen;
        menuScroll = 0;
        if (menuOpen) buildMenu();
    }

    // ---------------------------------------------------------------- the More menu

    private void buildMenu() {
        menuItems.clear();
        ApiStorage storage = ApiStorage.getInstance();
        menuItems.add(new MenuItem("↔ " + text("gui.gtcalcboard.auto_connect"), "Shift+C", "gui.gtcalcboard.tooltip.btn_auto_connect", this::performAutoConnect, false));
        menuItems.add(new MenuItem("⚡ " + text("gui.gtcalcboard.auto_ratio_fractional"), "Shift+Alt+R", "gui.gtcalcboard.tooltip.btn_auto_ratio_exact", () -> performAutoRatio(false, true), false));
        menuItems.add(new MenuItem("▲ " + text("gui.gtcalcboard.max_flow"), null, "gui.gtcalcboard.tooltip.btn_max_flow", this::performMaxThroughputOptimization, false));
        menuItems.add(new MenuItem("⏱ " + text("gui.gtcalcboard.dialog.batch_run.title"), null, "gui.gtcalcboard.tooltip.btn_batch_run", () -> screen.openBatchRunCalculator(null, true), false));
        menuItems.add(MenuItem.divider());
        if (fitInMenu) {
            menuItems.add(new MenuItem("⌖ " + text("gui.gtcalcboard.fit_view"), "Home", "gui.gtcalcboard.tooltip.btn_fit_view", screen::fitToView, false));
        }
        if (rateInMenu) {
            menuItems.add(new MenuItem("⏱ " + text("gui.gtcalcboard.toolbar.time_unit") + ": " + ClientGuiFormat.getActiveTimeUnit().getSuffix(), "T", "gui.gtcalcboard.tooltip.btn_time_unit", this::cycleTimeUnit, true));
        }
        var fluidMode = ClientGuiFormat.getActiveFluidUnitMode();
        menuItems.add(new MenuItem("~ " + text("gui.gtcalcboard.toolbar.fluid_unit") + ": " + fluidMode.getLabel(), "Shift+T", "gui.gtcalcboard.tooltip.btn_fluid_unit", () -> {
            var next = fluidMode.next();
            ClientGuiFormat.setActiveFluidUnitMode(next);
            storage.setFluidUnitMode(next);
            storage.saveForCurrentContext();
            screen.markSummaryDirty();
        }, true));
        menuItems.add(new MenuItem("▦ " + text("gui.gtcalcboard.toolbar.grid_snap") + ": " + (storage.isGridSnapEnabled() ? "ON" : "OFF"), "G", "gui.gtcalcboard.tooltip.btn_grid_snap", () -> {
            storage.setGridSnapEnabled(!storage.isGridSnapEnabled());
            storage.saveForCurrentContext();
        }, true));
        menuItems.add(new MenuItem("□ " + text("gui.gtcalcboard.toolbar.slim_card_mode") + ": " + (storage.isSlimCardMode() ? "ON" : "OFF"), null, "gui.gtcalcboard.tooltip.btn_slim_cards", () -> {
            storage.setSlimCardMode(!storage.isSlimCardMode());
            storage.saveForCurrentContext();
            screen.rebuildBoardWidgets();
            screen.markSummaryDirty();
        }, true));
        menuItems.add(MenuItem.divider());
        menuItems.add(new MenuItem("🖼 " + text("gui.gtcalcboard.png.copy"), null, "gui.gtcalcboard.tooltip.btn_png", screen::copyFlowAsPng, false));
        menuItems.add(new MenuItem("» " + text("gui.gtcalcboard.export"), null, "gui.gtcalcboard.tooltip.btn_export", this::copyBlueprintToClipboard, false));
        menuItems.add(new MenuItem("« " + text("gui.gtcalcboard.import"), null, "gui.gtcalcboard.tooltip.btn_import", this::importBlueprintFromClipboard, false));
        menuItems.add(new MenuItem("🌐 " + text("gui.gtcalcboard.web.open"), null, "gui.gtcalcboard.web.open.tooltip", screen::openWebDashboard, false));
        if (ApiUtil.ModCompat.isAe2Loaded()) {
            ApiStoragePages.Page activePage = getActivePage();
            menuItems.add(new MenuItem("⚡ " + text("gui.gtcalcboard.ae2.btn_bind"), null, "gui.gtcalcboard.tooltip.btn_ae2_bind", () -> {
                if (screen.getPatternBindingDialog() != null) screen.getPatternBindingDialog().open(activePage);
            }, false));
        }
        menuItems.add(MenuItem.divider());
        menuItems.add(new MenuItem("📖 " + text("gui.gtcalcboard.guide.modal_title"), null, "gui.gtcalcboard.tooltip.btn_guide", () -> {
            if (screen.getGuideDialog() != null) screen.getGuideDialog().open();
        }, false));
        menuItems.add(new MenuItem("▶ " + text("gui.gtcalcboard.tutorial_btn"), null, "gui.gtcalcboard.tooltip.btn_tutorial", screen::openTutorialLauncher, false));
        menuItems.add(new MenuItem("⌨ " + text("gui.gtcalcboard.activity_bar.help"), "H", "gui.gtcalcboard.tooltip.btn_hotkeys", () -> {
            if (screen.getHotkeyHudWidget() != null) screen.getHotkeyHudWidget().toggle();
        }, false));
        menuItems.add(new MenuItem("🐛 " + text("gui.gtcalcboard.community.github_issues"), null, "gui.gtcalcboard.tooltip.btn_report_bug",
                () -> ClientGui.ConfirmLink.openExternalLink(screen instanceof Screen s ? s : null, CalcBoard.GITHUB_ISSUES_URL), false));
        menuItems.add(new MenuItem("💬 " + text("gui.gtcalcboard.community.discord"), null, "gui.gtcalcboard.tooltip.btn_discord",
                () -> ClientGui.ConfirmLink.openExternalLink(screen instanceof Screen s ? s : null, CalcBoard.DISCORD_INVITE_URL), false));

        Font font = Minecraft.getInstance().font;
        menuW = 160;
        int contentH = 4;
        for (MenuItem it : menuItems) {
            contentH += it.height();
            if (it.label() != null) {
                menuW = Math.max(menuW, font.width(it.label()) + (it.shortcut() != null ? font.width(it.shortcut()) + 16 : 0) + 20);
            }
        }
        menuH = Math.min(contentH, Math.max(60, screen.getScreenHeight() - menuTop() - 24));
        menuX = Math.max(tbX, Math.min(moreBtnX, screen.getScreenWidth() - menuW - 8));
        menuScroll = Math.max(0, Math.min(menuScroll, contentH - menuH));
    }

    private int menuTop() {
        return tbY + tbH + 2;
    }

    private int contentHeight() {
        int h = 4;
        for (MenuItem it : menuItems) h += it.height();
        return h;
    }

    /** The menu row under the mouse, or -1. */
    private int rowAt(double mouseX, double mouseY) {
        int top = menuTop();
        if (!menuOpen || mouseX < menuX || mouseX > menuX + menuW || mouseY < top || mouseY > top + menuH) return -1;
        int y = top + 2 - menuScroll;
        for (int i = 0; i < menuItems.size(); i++) {
            int h = menuItems.get(i).height();
            if (mouseY >= y && mouseY < y + h) return menuItems.get(i).label() != null ? i : -1;
            y += h;
        }
        return -1;
    }

    private void renderMenu(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        int top = menuTop();
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 420.0f);
        graphics.fill(menuX, top, menuX + menuW, top + menuH, 0xF80F172A);
        graphics.renderOutline(menuX, top, menuW, menuH, 0xFF334155);
        ClientGui.Scissor.enableScissor(graphics, menuX + 1, top + 1, menuX + menuW - 1, top + menuH - 1);

        int hoveredRow = rowAt(mouseX, mouseY);
        int y = top + 2 - menuScroll;
        for (int i = 0; i < menuItems.size(); i++) {
            MenuItem it = menuItems.get(i);
            if (it.label() == null) {
                graphics.fill(menuX + 4, y + 2, menuX + menuW - 4, y + 3, 0xFF1F2937);
            } else {
                if (i == hoveredRow) graphics.fill(menuX + 2, y, menuX + menuW - 2, y + ROW_H, 0xFF1E293B);
                graphics.drawString(font, it.label(), menuX + 6, y + 3, i == hoveredRow ? 0xFFFFFFFF : 0xFFCBD5E1, false);
                if (it.shortcut() != null) {
                    graphics.drawString(font, it.shortcut(), menuX + menuW - font.width(it.shortcut()) - 6, y + 3, 0xFF64748B, false);
                }
            }
            y += it.height();
        }

        ClientGui.Scissor.disableScissor(graphics);
        int contentH = contentHeight();
        if (contentH > menuH) {
            int barH = Math.max(12, menuH * menuH / contentH);
            int barY = top + (menuH - barH) * menuScroll / Math.max(1, contentH - menuH);
            graphics.fill(menuX + menuW - 3, barY, menuX + menuW - 1, barY + barH, 0xFF64748B);
        }
        graphics.pose().popPose();
    }

    public void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        if (menuOpen) {
            int row = rowAt(mouseX, mouseY);
            if (row < 0) return;
            // Beside the menu rather than at the cursor, so it does not cover the other rows.
            ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable(menuItems.get(row).tooltipKey()),
                    menuX + menuW - 6, mouseY + 8, screen.getScreenWidth(), screen.getScreenHeight());
            return;
        }
        for (Button b : buttons) {
            if (isHovered(mouseX, mouseY, b.x(), b.w())) {
                ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable(b.tooltipKey()), mouseX, mouseY, screen.getScreenWidth(), screen.getScreenHeight());
                return;
            }
        }
    }

    private boolean isHovered(double mouseX, double mouseY, int x, int width) {
        return mouseX >= x && mouseX <= x + width && mouseY >= tbY + 1 && mouseY <= tbY + tbH - 1;
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) return false;
        if (menuOpen) {
            int row = rowAt(mouseX, mouseY);
            boolean overMenu = mouseX >= menuX && mouseX <= menuX + menuW && mouseY >= menuTop() && mouseY <= menuTop() + menuH;
            if (row >= 0) {
                MenuItem it = menuItems.get(row);
                playClickSound();
                if (!it.keepOpen()) menuOpen = false;
                it.action().run();
                if (menuOpen) buildMenu();
                return true;
            }
            if (overMenu) return true;
            if (!isHovered(mouseX, mouseY, moreBtnX, moreBtnW)) menuOpen = false;
        }
        for (Button b : buttons) {
            if (isHovered(mouseX, mouseY, b.x(), b.w())) {
                playClickSound();
                b.action().run();
                return true;
            }
        }
        return mouseX >= tbX && mouseX <= tbX + tbW && mouseY >= tbY && mouseY <= tbY + tbH;
    }

    private void playClickSound() {
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F)
        );
    }

    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return false;
    }

    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return false;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!menuOpen || mouseX < menuX || mouseX > menuX + menuW || mouseY < menuTop() || mouseY > menuTop() + menuH) return false;
        menuScroll = Math.max(0, Math.min(contentHeight() - menuH, menuScroll - (int) Math.signum(delta) * ROW_H * 2));
        return true;
    }

    public ClientGuiActions.Toolbar getActionHandler() {
        return actionHandler;
    }

    public void performAutoConnect() {
        actionHandler.performAutoConnect();
    }

    public void performAutoConnectForSelection(Set<String> targetNodeIds) {
        actionHandler.performAutoConnectForSelection(targetNodeIds);
    }

    public static void performAutoConnectWithFilter(ClientGui.ScreenContext screen, Set<ResourceLocation> allowedItemIds) {
        ClientGuiActions.Toolbar.performAutoConnectWithFilter(screen, allowedItemIds);
    }

    public static void performAutoConnectForSelection(ClientGui.ScreenContext screen, Set<String> targetNodeIds) {
        ClientGuiActions.Toolbar.performAutoConnectForSelection(screen, targetNodeIds);
    }

    public static List<ApiModelGraph.ConnectionEdge> autoConnect(ApiModelGraph graph, List<com.gtceu.calcboard.ApiHistory.Command> subCommands) {
        return ClientGuiActions.Toolbar.autoConnect(graph, subCommands);
    }

    public static List<ApiModelGraph.ConnectionEdge> autoConnect(ApiModelGraph graph, List<com.gtceu.calcboard.ApiHistory.Command> subCommands, Set<ResourceLocation> allowedItemIds) {
        return ClientGuiActions.Toolbar.autoConnect(graph, subCommands, allowedItemIds);
    }

    public static List<ApiModelGraph.ConnectionEdge> autoConnect(ApiModelGraph graph, List<com.gtceu.calcboard.ApiHistory.Command> subCommands, Set<ResourceLocation> allowedItemIds, Set<String> targetNodeIds) {
        return ClientGuiActions.Toolbar.autoConnect(graph, subCommands, allowedItemIds, targetNodeIds);
    }

    public void performDefaultAutoRatio() {
        actionHandler.performDefaultAutoRatio();
    }

    public void performAutoRatio() {
        actionHandler.performAutoRatio();
    }

    public void performAutoRatio(boolean harmonized) {
        actionHandler.performAutoRatio(harmonized);
    }

    public void performAutoRatio(boolean harmonized, boolean fractional) {
        actionHandler.performAutoRatio(harmonized, fractional);
    }

    public void performMaxThroughputOptimization() {
        actionHandler.performMaxThroughputOptimization();
    }

    public void performGroupIntoModule() {
        actionHandler.performGroupIntoModule();
    }

    public void copyBlueprintToClipboard() {
        actionHandler.copyBlueprintToClipboard();
    }

    public void importBlueprintFromClipboard() {
        actionHandler.importBlueprintFromClipboard();
    }
}




