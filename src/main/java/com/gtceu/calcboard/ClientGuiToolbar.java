package com.gtceu.calcboard;

import com.gtceu.calcboard.ClientGui.Theme;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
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
    private final ClientGuiScreen screen;
    public final ClientGuiActions.Toolbar actionHandler;

    /** A button on the bar. Positions are worked out each frame. */
    private record Button(String label, String tooltipKey, int color, Runnable action, int x, int w) {}

    /** A row in a menu. A null label draws a dividing line. A selected row is lit up. */
    private record MenuItem(String label, String shortcut, String tooltipKey, Runnable action, boolean keepOpen, boolean selected) {
        MenuItem(String label, String shortcut, String tooltipKey, Runnable action, boolean keepOpen) {
            this(label, shortcut, tooltipKey, action, keepOpen, false);
        }

        static MenuItem divider() { return new MenuItem(null, null, null, null, false); }

        int height() { return label == null ? 5 : ROW_H; }
    }

    private static final int ROW_H = 14;
    private static final int GAP = 3;

    private final List<Button> buttons = new ArrayList<>();
    private final List<MenuItem> menuItems = new ArrayList<>();
    public boolean menuOpen = false;
    /** Which menu is open: the rate units, or More. */
    private boolean rateMenu = false;
    private boolean fitInMenu = false;
    private int moreBtnX, moreBtnW, rateBtnX, rateBtnW;
    private int menuX, menuW, menuH, menuScroll;
    private int tbX, tbY, tbW, tbH = 18;

    public ClientGuiToolbar(ClientGuiScreen screen) {
        this.screen = screen;
        this.actionHandler = new ClientGuiActions.Toolbar(screen);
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
        this.tbW = Math.max(200, screen.width - tbX - 8);

        graphics.fill(tbX, tbY, tbX + tbW, tbY + tbH, Theme.BAR);
        graphics.renderOutline(tbX, tbY, tbW, tbH, Theme.LINE);
        layoutButtons(font);
        for (Button b : buttons) drawButton(graphics, font, b, mouseX, mouseY);
        if (menuOpen) renderMenu(graphics, font, mouseX, mouseY);

        graphics.pose().popPose();
    }

    private static String text(String key) {
        return Component.translatable(key).getString();
    }

    /** Lays out the bar. On a narrow window Fit View moves into More. */
    private void layoutButtons(Font font) {
        CoreStoragePages.Page page = CoreStorage.getInstance().pageManager.getActivePage();
        String title = page != null && page.name != null && !page.name.isEmpty() ? page.name : "Untitled Page";
        String more = text("gui.gtcalcboard.toolbar.more") + " ▼";
        int rightStart = tbX + tbW - 70;

        for (int hide = 0; hide <= 1; hide++) {
            buttons.clear();
            fitInMenu = hide >= 1;
            int x = tbX + 2;
            x = add(font, x, font.plainSubstrByWidth(title, 120) + " ▼", "gui.gtcalcboard.tooltip.btn_switch_page", Theme.TEXT, screen.dialogManager::openQuickPageSwitcher) + 2;
            x = add(font, x, text("gui.gtcalcboard.search"), "gui.gtcalcboard.tooltip.btn_search_recipes", Theme.TEXT, this::openSearch);
            x = add(font, x, text("gui.gtcalcboard.arrange"), "gui.gtcalcboard.tooltip.btn_arrange", Theme.TEXT, screen.actionHandler::arrangeBoard);
            x = add(font, x, text("gui.gtcalcboard.auto_ratio"), "gui.gtcalcboard.tooltip.btn_auto_ratio", Theme.TEXT, this.actionHandler::performDefaultAutoRatio);
            if (!fitInMenu) x = add(font, x, text("gui.gtcalcboard.fit_view"), "gui.gtcalcboard.tooltip.btn_fit_view", Theme.TEXT, screen.actionHandler::fitToView);
            rateBtnX = x;
            x = add(font, x, ClientGuiFormat.getActiveTimeUnit().suffix + " ▼", "gui.gtcalcboard.tooltip.btn_time_unit",
                    menuOpen && rateMenu ? Theme.SELECTED : Theme.TEXT, () -> toggleMenu(true));
            rateBtnW = x - GAP - rateBtnX;
            moreBtnX = x;
            x = add(font, x, more, "gui.gtcalcboard.toolbar.more_tooltip", menuOpen && !rateMenu ? Theme.SELECTED : Theme.TEXT, () -> toggleMenu(false));
            moreBtnW = x - GAP - moreBtnX;
            if (x <= rightStart) break;
        }

        int x = rightStart + 6;
        x = add(font, x, "↶", "gui.gtcalcboard.tooltip.btn_undo", Theme.MUTED, screen.actionHandler::undo) - GAP + 2;
        x = add(font, x, "↷", "gui.gtcalcboard.tooltip.btn_redo", Theme.MUTED, screen.actionHandler::redo) - GAP + 6;
        add(font, x, "✕", "gui.gtcalcboard.tooltip.btn_close", Theme.MUTED, screen::onClose);
    }

    private int add(Font font, int x, String label, String tooltipKey, int color, Runnable action) {
        int w = Math.max(18, font.width(label) + 10);
        buttons.add(new Button(label, tooltipKey, color, action, x, w));
        return x + w + GAP;
    }

    private void drawButton(GuiGraphics graphics, Font font, Button b, int mouseX, int mouseY) {
        boolean hovered = isHovered(mouseX, mouseY, b.x(), b.w()) || (menuOpen && b.x() == anchorX());
        boolean close = "✕".equals(b.label());
        int fill = hovered ? (close ? 0xFF4A2224 : 0xFF29292D) : Theme.PANEL;
        int outline = hovered ? (close ? Theme.PROBLEM : Theme.HOVER_LINE) : Theme.LINE;
        graphics.fill(b.x(), tbY + 1, b.x() + b.w(), tbY + tbH - 1, fill);
        graphics.renderOutline(b.x(), tbY + 1, b.w(), tbH - 2, outline);
        graphics.drawCenteredString(font, b.label(), b.x() + b.w() / 2, tbY + 5, hovered ? Theme.TEXT : b.color());
    }

    private void openSearch() {
        if (screen.dialogManager.searchDialog != null) {
            double[] center = screen.getScreenCenterCanvasPosition();
            screen.dialogManager.searchDialog.openAt(center[0], center[1]);
        }
    }

    private void setTimeUnit(CoreModelTypes.RateUnit unit) {
        ClientGuiFormat.setActiveTimeUnit(unit);
        CoreStorage.getInstance().setTimeUnit(unit);
        CoreStorage.getInstance().saveForCurrentContext();
        screen.markSummaryDirty();
        hintIfTiny(unit);
    }

    /** Whether most of these rates (per second) would show as less than 0.1 in this unit. */
    private static boolean mostlyTiny(List<Double> rates, CoreModelTypes.RateUnit unit) {
        long tiny = rates.stream().filter(r -> Math.abs(r) * unit.factor < 0.1).count();
        return tiny * 2 > rates.size();
    }

    private void hintIfTiny(CoreModelTypes.RateUnit unit) {
        CoreSolverSummary.Balance summary = screen.cachedSummary;
        if (summary == null || unit == CoreModelTypes.RateUnit.PER_RECIPE) return;
        List<Double> rates = new ArrayList<>(summary.rawInputs().values());
        rates.addAll(summary.netOutputs().values());
        if (rates.isEmpty() || !mostlyTiny(rates, unit)) return;
        for (CoreModelTypes.RateUnit bigger : CoreModelTypes.RateUnit.values()) {
            if (bigger != CoreModelTypes.RateUnit.PER_RECIPE && bigger.factor > unit.factor && !mostlyTiny(rates, bigger)) {
                ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.small_numbers", unit.suffix, bigger.suffix));
                return;
            }
        }
    }

    /** Opens the rate menu or More, or closes it when it is already open. */
    private void toggleMenu(boolean rate) {
        menuOpen = !(menuOpen && rateMenu == rate);
        rateMenu = rate;
        menuScroll = 0;
        if (menuOpen) buildMenu();
    }

    private int anchorX() {
        return rateMenu ? rateBtnX : moreBtnX;
    }

    // ---------------------------------------------------------------- the menus

    private void buildMenu() {
        menuItems.clear();
        if (rateMenu) {
            CoreModelTypes.RateUnit active = ClientGuiFormat.getActiveTimeUnit();
            for (CoreModelTypes.RateUnit unit : CoreModelTypes.RateUnit.values()) {
                menuItems.add(new MenuItem(text(unit.translationKey), unit.suffix, null, () -> setTimeUnit(unit), false, unit == active));
            }
        } else {
            buildMoreMenu();
        }
        Font font = Minecraft.getInstance().font;
        menuW = rateMenu ? 0 : 160;
        for (MenuItem it : menuItems) {
            if (it.label() != null) {
                menuW = Math.max(menuW, font.width(it.label()) + (it.shortcut() != null ? font.width(it.shortcut()) + 16 : 0) + 20);
            }
        }
        int contentH = contentHeight();
        menuH = Math.min(contentH, Math.max(60, screen.height - menuTop() - 24));
        menuX = Math.max(tbX, Math.min(anchorX(), screen.width - menuW - 8));
        menuScroll = Math.max(0, Math.min(menuScroll, contentH - menuH));
    }

    private void buildMoreMenu() {
        CoreStorage storage = CoreStorage.getInstance();
        menuItems.add(new MenuItem(text("gui.gtcalcboard.auto_connect"), "Shift+C", "gui.gtcalcboard.tooltip.btn_auto_connect", this.actionHandler::performAutoConnect, false));
        menuItems.add(new MenuItem(text("gui.gtcalcboard.auto_ratio_fractional"), "Shift+Alt+R", "gui.gtcalcboard.tooltip.btn_auto_ratio_exact", () -> actionHandler.performAutoRatio(false, true), false));
        menuItems.add(new MenuItem(text("gui.gtcalcboard.max_flow"), null, "gui.gtcalcboard.tooltip.btn_max_flow", actionHandler::performMaxThroughputOptimization, false));
        menuItems.add(new MenuItem(text("gui.gtcalcboard.dialog.batch_run.title"), null, "gui.gtcalcboard.tooltip.btn_batch_run", () -> screen.dialogManager.openBatchRunCalculator(null, true), false));
        menuItems.add(MenuItem.divider());
        if (fitInMenu) {
            menuItems.add(new MenuItem(text("gui.gtcalcboard.fit_view"), "Home", "gui.gtcalcboard.tooltip.btn_fit_view", screen.actionHandler::fitToView, false));
        }
        var fluidMode = ClientGuiFormat.getActiveFluidUnitMode();
        menuItems.add(new MenuItem(text("gui.gtcalcboard.toolbar.fluid_unit") + ": " + fluidMode.label, "Shift+T", "gui.gtcalcboard.tooltip.btn_fluid_unit", () -> {
            var next = fluidMode.next();
            ClientGuiFormat.setActiveFluidUnitMode(next);
            storage.setFluidUnitMode(next);
            storage.saveForCurrentContext();
            screen.markSummaryDirty();
        }, true));
        menuItems.add(new MenuItem(text("gui.gtcalcboard.toolbar.grid_snap") + ": " + (storage.isGridSnapEnabled() ? "ON" : "OFF"), "G", "gui.gtcalcboard.tooltip.btn_grid_snap", () -> {
            storage.setGridSnapEnabled(!storage.isGridSnapEnabled());
            storage.saveForCurrentContext();
        }, true));
        menuItems.add(MenuItem.divider());
        menuItems.add(new MenuItem(text("gui.gtcalcboard.png.copy"), null, "gui.gtcalcboard.tooltip.btn_png", screen::copyFlowAsPng, false));
        menuItems.add(new MenuItem(text("gui.gtcalcboard.export"), null, "gui.gtcalcboard.tooltip.btn_export", this.actionHandler::copyBlueprintToClipboard, false));
        menuItems.add(new MenuItem(text("gui.gtcalcboard.import"), null, "gui.gtcalcboard.tooltip.btn_import", this.actionHandler::importBlueprintFromClipboard, false));
        menuItems.add(new MenuItem(text("gui.gtcalcboard.web.open"), null, "gui.gtcalcboard.web.open.tooltip", screen::openWebDashboard, false));
        if (CoreUtil.ModCompat.isAe2Loaded()) {
            CoreStoragePages.Page activePage = CoreStorage.getInstance().pageManager.getActivePage();
            menuItems.add(new MenuItem(text("gui.gtcalcboard.ae2.btn_bind"), null, "gui.gtcalcboard.tooltip.btn_ae2_bind", () -> {
                if (screen.dialogManager.patternBindingDialog != null) screen.dialogManager.patternBindingDialog.open(activePage);
            }, false));
        }
        menuItems.add(MenuItem.divider());
        menuItems.add(new MenuItem(text("gui.gtcalcboard.toolbar.blueprints"), null, "gui.gtcalcboard.tooltip.btn_blueprints", () -> {
            if (screen.dialogManager.diskBlueprintsDialog != null) screen.dialogManager.diskBlueprintsDialog.open();
        }, false));
        if (CoreUtil.ModCompat.isBoMSupported() && screen.dialogManager.multiblockBOMDialog != null) {
            menuItems.add(new MenuItem(text("gui.gtcalcboard.toolbar.parts_list"), "M", "gui.gtcalcboard.tooltip.btn_parts_list", screen.dialogManager.multiblockBOMDialog::open, false));
        }
        if (screen.dialogManager.globalBalanceDialog != null) {
            menuItems.add(new MenuItem(text("gui.gtcalcboard.toolbar.totals"), "B", "gui.gtcalcboard.tooltip.btn_totals", screen.dialogManager.globalBalanceDialog::open, false));
        }
        menuItems.add(new MenuItem(text("gui.gtcalcboard.settings.title"), null, null, screen.dialogManager::openSettingsDialog, false));
        menuItems.add(MenuItem.divider());
        menuItems.add(new MenuItem(text("gui.gtcalcboard.guide.modal_title"), null, "gui.gtcalcboard.tooltip.btn_guide", () -> {
            if (screen.dialogManager.guideDialog != null) screen.dialogManager.guideDialog.open();
        }, false));
        menuItems.add(new MenuItem(text("gui.gtcalcboard.tutorial_btn"), null, "gui.gtcalcboard.tooltip.btn_tutorial", screen.dialogManager::openTutorialLauncher, false));
        menuItems.add(new MenuItem(text("gui.gtcalcboard.toolbar.hotkeys"), "H", "gui.gtcalcboard.tooltip.btn_hotkeys", screen.hotkeyHudWidget::toggle, false));
    }

    private int menuTop() {
        return tbY + tbH + 2;
    }

    private int contentHeight() {
        int h = 4;
        for (MenuItem it : menuItems) h += it.height();
        return h;
    }

    private boolean overMenu(double mouseX, double mouseY) {
        return mouseX >= menuX && mouseX <= menuX + menuW && mouseY >= menuTop() && mouseY <= menuTop() + menuH;
    }

    /** The menu row under the mouse, or -1. */
    private int rowAt(double mouseX, double mouseY) {
        if (!menuOpen || !overMenu(mouseX, mouseY)) return -1;
        int y = menuTop() + 2 - menuScroll;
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
        graphics.fill(menuX, top, menuX + menuW, top + menuH, Theme.PANEL);
        graphics.renderOutline(menuX, top, menuW, menuH, Theme.CARD_LINE);
        ClientGui.Scissor.enableScissor(graphics, menuX + 1, top + 1, menuX + menuW - 1, top + menuH - 1);

        int hoveredRow = rowAt(mouseX, mouseY);
        int y = top + 2 - menuScroll;
        for (int i = 0; i < menuItems.size(); i++) {
            MenuItem it = menuItems.get(i);
            if (it.label() == null) {
                graphics.fill(menuX + 4, y + 2, menuX + menuW - 4, y + 3, Theme.LINE);
            } else {
                if (i == hoveredRow) Theme.hoverBox(graphics, menuX + 2, y, menuW - 4, ROW_H);
                graphics.drawString(font, it.label(), menuX + 6, y + 3, it.selected() ? Theme.SELECTED : i == hoveredRow ? Theme.TEXT : Theme.MUTED, false);
                if (it.shortcut() != null) {
                    graphics.drawString(font, it.shortcut(), menuX + menuW - font.width(it.shortcut()) - 6, y + 3, Theme.FAINT, false);
                }
            }
            y += it.height();
        }

        graphics.disableScissor();
        int contentH = contentHeight();
        if (contentH > menuH) {
            int barH = Math.max(12, menuH * menuH / contentH);
            int barY = top + (menuH - barH) * menuScroll / Math.max(1, contentH - menuH);
            graphics.fill(menuX + menuW - 3, barY, menuX + menuW - 1, barY + barH, Theme.HOVER_LINE);
        }
        graphics.pose().popPose();
    }

    public void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        if (menuOpen) {
            int row = rowAt(mouseX, mouseY);
            if (row < 0 || menuItems.get(row).tooltipKey() == null) return;
            // Beside the menu rather than at the cursor, so it does not cover the other rows.
            ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable(menuItems.get(row).tooltipKey()),
                    menuX + menuW - 6, mouseY + 8, screen.width, screen.height);
            return;
        }
        for (Button b : buttons) {
            if (isHovered(mouseX, mouseY, b.x(), b.w())) {
                ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable(b.tooltipKey()), mouseX, mouseY, screen.width, screen.height);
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
            if (row >= 0) {
                MenuItem it = menuItems.get(row);
                playClickSound();
                if (!it.keepOpen()) menuOpen = false;
                it.action().run();
                if (menuOpen) buildMenu();
                return true;
            }
            if (overMenu(mouseX, mouseY)) return true;
            if (!isHovered(mouseX, mouseY, anchorX(), rateMenu ? rateBtnW : moreBtnW)) menuOpen = false;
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
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return false;
    }

    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return false;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!menuOpen || !overMenu(mouseX, mouseY)) return false;
        menuScroll = Math.max(0, Math.min(contentHeight() - menuH, menuScroll - (int) Math.signum(delta) * ROW_H * 2));
        return true;
    }
}
