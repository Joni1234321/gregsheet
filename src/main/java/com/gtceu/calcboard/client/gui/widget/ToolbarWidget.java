package com.gtceu.calcboard.client.gui.widget;

import com.gtceu.calcboard.GregTechCalcBoard;
import com.gtceu.calcboard.api.storage.BoardPage;
import com.gtceu.calcboard.api.type.FluidUnitMode;
import com.gtceu.calcboard.api.type.RateTimeUnit;
import com.gtceu.calcboard.api.util.ModCompatHelper;
import com.gtceu.calcboard.client.gui.action.ToolbarActionHandler;
import com.gtceu.calcboard.client.gui.api.IBoardScreenContext;
import com.gtceu.calcboard.client.gui.render.BoardTooltipRenderer;
import com.gtceu.calcboard.client.gui.tutorial.TutorialManager;
import com.gtceu.calcboard.client.gui.util.ConfirmLinkHelper;
import com.gtceu.calcboard.client.gui.util.FormatUtil;
import com.gtceu.calcboard.client.team.ClientWorkspaceState;

import com.gtceu.calcboard.api.storage.BoardManager;
import com.gtceu.calcboard.api.model.FlowGraph;
import com.gtceu.calcboard.api.type.ToolbarDisplayMode;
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
public class ToolbarWidget {
    private final IBoardScreenContext screen;
    private final ToolbarActionHandler actionHandler;

    public enum DropdownMenu {
        NONE, OPTIMIZE, VIEW, IO, HELP
    }

    public record DropdownItem(String label, String shortcut, String tooltipKey, Runnable action, boolean keepOpen) {
        public DropdownItem(String label, String shortcut, String tooltipKey, Runnable action) {
            this(label, shortcut, tooltipKey, action, false);
        }
    }

    private DropdownMenu activeDropdown = DropdownMenu.NONE;
    private int dropdownX = 0;
    private int dropdownY = 0;
    private int dropdownW = 160;
    private final List<DropdownItem> currentDropdownItems = new ArrayList<>();

    private int pageBtnX, pageBtnW;
    private int searchBtnX, searchBtnW;
    private int optimizeBtnX, optimizeBtnW;
    private int viewBtnX, viewBtnW;
    private int ioBtnX, ioBtnW;
    private int guideBtnX, guideBtnW;

    private int undoBtnX, undoBtnW = 18;
    private int redoBtnX, redoBtnW = 18;
    private int closeBtnX, closeBtnW = 18;
    private int tbX, tbY, tbW, tbH = 18;

    public ToolbarWidget(IBoardScreenContext screen) {
        this.screen = screen;
        this.actionHandler = new ToolbarActionHandler(screen);
    }

    public boolean isOverflowMenuOpen() {
        return activeDropdown != DropdownMenu.NONE;
    }

    public void closeDropdown() {
        this.activeDropdown = DropdownMenu.NONE;
    }

    public void render(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 300.0f);
        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();

        Font font = Minecraft.getInstance().font;
        int width = screen.getScreenWidth();

        this.tbX = screen.getDynamicLeftMargin();
        this.tbY = screen.getToolbarY();
        this.tbW = Math.max(200, width - tbX - 8);

        renderBarBackground(graphics, tbX, tbY, tbW, tbH);
        renderLeftHeaderGroup(graphics, font, mouseX, mouseY);
        renderRightHeaderGroup(graphics, font, mouseX, mouseY);
        updateHoverDropdown(mouseX, mouseY);
        renderActiveDropdownPopup(graphics, font, mouseX, mouseY);

        graphics.pose().popPose();
    }

    private void renderBarBackground(GuiGraphics graphics, int x, int y, int w, int h) {
        graphics.fill(x, y, x + w, y + h, 0xF50F172A);
        graphics.renderOutline(x, y, w, h, 0xFF1E293B);
    }

    private void renderLeftHeaderGroup(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        int curX = tbX + 2;

        curX = renderPageTitleButton(graphics, font, curX, mouseX, mouseY);
        curX = renderSeparator(graphics, curX);
        curX = renderSearchButton(graphics, font, curX, mouseX, mouseY);
        curX = renderOptimizeButton(graphics, font, curX, mouseX, mouseY);
        curX = renderViewButton(graphics, font, curX, mouseX, mouseY);
        curX = renderIoButton(graphics, font, curX, mouseX, mouseY);
        renderGuideButton(graphics, font, curX, mouseX, mouseY);
    }

    private BoardPage getActivePage() {
        return screen != null ? screen.getActiveBoardPage() : (ClientWorkspaceState.getInstance().isTeamMode() ? ClientWorkspaceState.getInstance().getTeamPageAsBoardPage(ClientWorkspaceState.getInstance().getActiveTeamPageId()) : BoardManager.getInstance().getActivePage());
    }

    private int renderPageTitleButton(GuiGraphics graphics, Font font, int x, int mouseX, int mouseY) {
        BoardPage activePage = getActivePage();
        String title = (activePage != null && activePage.getName() != null && !activePage.getName().isEmpty())
                ? activePage.getName() : "Untitled Page";
        String pageTxt = font.plainSubstrByWidth(title, 120) + " ▼";

        this.pageBtnX = x;
        this.pageBtnW = font.width(pageTxt) + 10;
        boolean hovered = isHovered(mouseX, mouseY, pageBtnX, pageBtnW);

        if (hovered) {
            graphics.fill(pageBtnX, tbY + 1, pageBtnX + pageBtnW, tbY + tbH - 1, 0xFF1E293B);
            graphics.renderOutline(pageBtnX, tbY + 1, pageBtnW, tbH - 2, 0xFF38BDF8);
        }
        graphics.drawString(font, pageTxt, pageBtnX + 5, tbY + 5, hovered ? 0xFFFFFFFF : 0xFFE2E8F0, false);

        return pageBtnX + pageBtnW + 4;
    }

    private int renderSeparator(GuiGraphics graphics, int x) {
        graphics.fill(x, tbY + 3, x + 1, tbY + tbH - 3, 0xFF334155);
        return x + 5;
    }

    private int renderSearchButton(GuiGraphics graphics, Font font, int x, int mouseX, int mouseY) {
        String label = "🔍 " + Component.translatable("gui.gtcalcboard.search").getString();
        this.searchBtnX = x;
        this.searchBtnW = font.width(label) + 10;
        boolean hovered = isHovered(mouseX, mouseY, searchBtnX, searchBtnW);

        graphics.fill(searchBtnX, tbY + 1, searchBtnX + searchBtnW, tbY + tbH - 1, hovered ? 0xFF0C4A6E : 0xFF0F172A);
        graphics.renderOutline(searchBtnX, tbY + 1, searchBtnW, tbH - 2, hovered ? 0xFF38BDF8 : 0xFF1E293B);
        graphics.drawString(font, label, searchBtnX + 5, tbY + 5, hovered ? 0xFFFFFFFF : 0xFF38BDF8, false);

        return searchBtnX + searchBtnW + 3;
    }

    private int renderOptimizeButton(GuiGraphics graphics, Font font, int x, int mouseX, int mouseY) {
        String label = Component.translatable("gui.gtcalcboard.toolbar.group_optimize").getString() + " ▼";
        this.optimizeBtnX = x;
        this.optimizeBtnW = font.width(label) + 10;
        boolean hovered = isHovered(mouseX, mouseY, optimizeBtnX, optimizeBtnW) || activeDropdown == DropdownMenu.OPTIMIZE;

        graphics.fill(optimizeBtnX, tbY + 1, optimizeBtnX + optimizeBtnW, tbY + tbH - 1, hovered ? 0xFF1E293B : 0xFF0F172A);
        graphics.renderOutline(optimizeBtnX, tbY + 1, optimizeBtnW, tbH - 2, hovered ? 0xFF38BDF8 : 0xFF1E293B);
        graphics.drawString(font, label, optimizeBtnX + 5, tbY + 5, hovered ? 0xFFFFFFFF : 0xFFCBD5E1, false);

        return optimizeBtnX + optimizeBtnW + 3;
    }

    private int renderViewButton(GuiGraphics graphics, Font font, int x, int mouseX, int mouseY) {
        String label = Component.translatable("gui.gtcalcboard.toolbar.group_view").getString() + " ▼";
        this.viewBtnX = x;
        this.viewBtnW = font.width(label) + 10;
        boolean hovered = isHovered(mouseX, mouseY, viewBtnX, viewBtnW) || activeDropdown == DropdownMenu.VIEW;

        graphics.fill(viewBtnX, tbY + 1, viewBtnX + viewBtnW, tbY + tbH - 1, hovered ? 0xFF1E293B : 0xFF0F172A);
        graphics.renderOutline(viewBtnX, tbY + 1, viewBtnW, tbH - 2, hovered ? 0xFF38BDF8 : 0xFF1E293B);
        graphics.drawString(font, label, viewBtnX + 5, tbY + 5, hovered ? 0xFFFFFFFF : 0xFFCBD5E1, false);

        return viewBtnX + viewBtnW + 3;
    }

    private int renderIoButton(GuiGraphics graphics, Font font, int x, int mouseX, int mouseY) {
        String label = Component.translatable("gui.gtcalcboard.toolbar.group_share").getString() + " ▼";
        this.ioBtnX = x;
        this.ioBtnW = font.width(label) + 10;
        boolean hovered = isHovered(mouseX, mouseY, ioBtnX, ioBtnW) || activeDropdown == DropdownMenu.IO;

        graphics.fill(ioBtnX, tbY + 1, ioBtnX + ioBtnW, tbY + tbH - 1, hovered ? 0xFF1E293B : 0xFF0F172A);
        graphics.renderOutline(ioBtnX, tbY + 1, ioBtnW, tbH - 2, hovered ? 0xFF38BDF8 : 0xFF1E293B);
        graphics.drawString(font, label, ioBtnX + 5, tbY + 5, hovered ? 0xFFFFFFFF : 0xFFCBD5E1, false);

        return ioBtnX + ioBtnW + 3;
    }

    private void renderGuideButton(GuiGraphics graphics, Font font, int x, int mouseX, int mouseY) {
        String label = "? " + Component.translatable("gui.gtcalcboard.guide_btn").getString() + " ▼";
        this.guideBtnX = x;
        this.guideBtnW = font.width(label) + 10;
        boolean hovered = isHovered(mouseX, mouseY, guideBtnX, guideBtnW) || activeDropdown == DropdownMenu.HELP;

        graphics.fill(guideBtnX, tbY + 1, guideBtnX + guideBtnW, tbY + tbH - 1, hovered ? 0xFF1E293B : 0xFF0F172A);
        graphics.renderOutline(guideBtnX, tbY + 1, guideBtnW, tbH - 2, hovered ? 0xFF38BDF8 : 0xFF1E293B);
        graphics.drawString(font, label, guideBtnX + 5, tbY + 5, hovered ? 0xFFFFFFFF : 0xFFCBD5E1, false);
    }

    private void renderRightHeaderGroup(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        int rightEdge = tbX + tbW - 2;

        this.closeBtnX = rightEdge - 18;
        this.closeBtnW = 18;
        boolean closeHover = isHovered(mouseX, mouseY, closeBtnX, closeBtnW);
        graphics.fill(closeBtnX, tbY + 1, closeBtnX + closeBtnW, tbY + tbH - 1, closeHover ? 0xFF7F1D1D : 0xFF1E293B);
        graphics.renderOutline(closeBtnX, tbY + 1, closeBtnW, tbH - 2, closeHover ? 0xFFEF4444 : 0xFF334155);
        graphics.drawCenteredString(font, "✕", closeBtnX + closeBtnW / 2, tbY + 5, closeHover ? 0xFFFFFFFF : 0xFF94A3B8);

        int sepX = closeBtnX - 5;
        graphics.fill(sepX, tbY + 3, sepX + 1, tbY + tbH - 3, 0xFF334155);

        this.redoBtnX = sepX - 20;
        this.redoBtnW = 18;
        boolean redoHover = isHovered(mouseX, mouseY, redoBtnX, redoBtnW);
        graphics.fill(redoBtnX, tbY + 1, redoBtnX + redoBtnW, tbY + tbH - 1, redoHover ? 0xFF334155 : 0xFF1E293B);
        graphics.renderOutline(redoBtnX, tbY + 1, redoBtnW, tbH - 2, redoHover ? 0xFF38BDF8 : 0xFF334155);
        graphics.drawCenteredString(font, "↷", redoBtnX + redoBtnW / 2, tbY + 5, redoHover ? 0xFFFFFFFF : 0xFF94A3B8);

        this.undoBtnX = redoBtnX - 20;
        this.undoBtnW = 18;
        boolean undoHover = isHovered(mouseX, mouseY, undoBtnX, undoBtnW);
        graphics.fill(undoBtnX, tbY + 1, undoBtnX + undoBtnW, tbY + tbH - 1, undoHover ? 0xFF334155 : 0xFF1E293B);
        graphics.renderOutline(undoBtnX, tbY + 1, undoBtnW, tbH - 2, undoHover ? 0xFF38BDF8 : 0xFF334155);
        graphics.drawCenteredString(font, "↶", undoBtnX + undoBtnW / 2, tbY + 5, undoHover ? 0xFFFFFFFF : 0xFF94A3B8);
    }

    private void renderActiveDropdownPopup(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        if (activeDropdown == DropdownMenu.NONE || currentDropdownItems.isEmpty()) return;

        buildCurrentDropdownItems();
        int popupH = currentDropdownItems.size() * 18 + 4;
        int px = getDropdownX();
        int py = tbY + tbH + 2;

        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 420.0f);

        graphics.fill(px, py, px + dropdownW, py + popupH, 0xF80F172A);
        graphics.renderOutline(px, py, dropdownW, popupH, 0xFF334155);

        for (int i = 0; i < currentDropdownItems.size(); i++) {
            DropdownItem it = currentDropdownItems.get(i);
            int rowY = py + 2 + i * 18;
            boolean hovered = mouseX >= px + 2 && mouseX <= px + dropdownW - 2 && mouseY >= rowY && mouseY <= rowY + 18;

            if (hovered) {
                graphics.fill(px + 2, rowY, px + dropdownW - 2, rowY + 18, 0xFF1E293B);
            }
            graphics.drawString(font, it.label(), px + 6, rowY + 5, hovered ? 0xFFFFFFFF : 0xFFCBD5E1, false);

            if (it.shortcut() != null) {
                int scW = font.width(it.shortcut());
                graphics.drawString(font, it.shortcut(), px + dropdownW - scW - 6, rowY + 5, 0xFF64748B, false);
            }
        }

        graphics.pose().popPose();
    }

    private void buildCurrentDropdownItems() {
        currentDropdownItems.clear();
        if (activeDropdown == DropdownMenu.OPTIMIZE) {
            populateOptimizeDropdown();
        } else if (activeDropdown == DropdownMenu.VIEW) {
            populateViewDropdown();
        } else if (activeDropdown == DropdownMenu.IO) {
            populateIoDropdown();
        } else if (activeDropdown == DropdownMenu.HELP) {
            populateHelpDropdown();
        }
        adjustDropdownWidth();
    }

    private void adjustDropdownWidth() {
        Font font = Minecraft.getInstance().font;
        int maxW = 160;
        for (DropdownItem it : currentDropdownItems) {
            int labelW = font.width(it.label());
            int scW = (it.shortcut() != null) ? font.width(it.shortcut()) + 16 : 0;
            maxW = Math.max(maxW, labelW + scW + 20);
        }
        this.dropdownW = maxW;
    }

    private void populateOptimizeDropdown() {
        currentDropdownItems.add(new DropdownItem("↔ " + Component.translatable("gui.gtcalcboard.auto_connect").getString(), "Shift+C", "gui.gtcalcboard.tooltip.btn_auto_connect", this::performAutoConnect));
        currentDropdownItems.add(new DropdownItem("⚖ " + Component.translatable("gui.gtcalcboard.auto_ratio").getString(), "Alt+R", "gui.gtcalcboard.tooltip.btn_auto_ratio", this::performDefaultAutoRatio));
        currentDropdownItems.add(new DropdownItem("⚡ " + Component.translatable("gui.gtcalcboard.auto_ratio_fractional").getString(), "Shift+Alt+R", "gui.gtcalcboard.tooltip.btn_auto_ratio_exact", () -> performAutoRatio(false, true)));
        currentDropdownItems.add(new DropdownItem("▲ " + Component.translatable("gui.gtcalcboard.max_flow").getString(), null, "gui.gtcalcboard.tooltip.btn_max_flow", this::performMaxThroughputOptimization));
        currentDropdownItems.add(new DropdownItem("⏱ " + Component.translatable("gui.gtcalcboard.dialog.batch_run.title").getString(), null, "gui.gtcalcboard.tooltip.btn_batch_run", () -> screen.openBatchRunCalculator(null, true)));
    }

    private void populateViewDropdown() {
        currentDropdownItems.add(new DropdownItem("⌖ " + Component.translatable("gui.gtcalcboard.fit_view").getString(), "Home", "gui.gtcalcboard.tooltip.btn_fit_view", screen::fitToView));

        var timeUnit = FormatUtil.getActiveTimeUnit();
        String timeLabel = "⏱ " + Component.translatable("gui.gtcalcboard.toolbar.time_unit").getString() + ": " + timeUnit.getSuffix();
        currentDropdownItems.add(new DropdownItem(timeLabel, null, "gui.gtcalcboard.tooltip.btn_time_unit", () -> {
            var next = timeUnit.next();
            FormatUtil.setActiveTimeUnit(next);
            BoardManager.getInstance().setTimeUnit(next);
            BoardManager.getInstance().saveForCurrentContext();
            screen.markSummaryDirty();
        }, true));

        var fluidMode = FormatUtil.getActiveFluidUnitMode();
        String fluidLabel = "~ " + Component.translatable("gui.gtcalcboard.toolbar.fluid_unit").getString() + ": " + fluidMode.getLabel();
        currentDropdownItems.add(new DropdownItem(fluidLabel, null, "gui.gtcalcboard.tooltip.btn_fluid_unit", () -> {
            var next = fluidMode.next();
            FormatUtil.setActiveFluidUnitMode(next);
            BoardManager.getInstance().setFluidUnitMode(next);
            BoardManager.getInstance().saveForCurrentContext();
            screen.markSummaryDirty();
        }, true));

        String snapStatus = BoardManager.getInstance().isGridSnapEnabled() ? "ON" : "OFF";
        String snapLabel = "▦ " + Component.translatable("gui.gtcalcboard.toolbar.grid_snap").getString() + ": " + snapStatus;
        currentDropdownItems.add(new DropdownItem(snapLabel, null, "gui.gtcalcboard.tooltip.btn_grid_snap", () -> {
            BoardManager.getInstance().setGridSnapEnabled(!BoardManager.getInstance().isGridSnapEnabled());
            BoardManager.getInstance().saveForCurrentContext();
        }, true));

        String slimStatus = BoardManager.getInstance().isSlimCardMode() ? "ON" : "OFF";
        String slimLabel = "□ " + Component.translatable("gui.gtcalcboard.toolbar.slim_card_mode").getString() + ": " + slimStatus;
        currentDropdownItems.add(new DropdownItem(slimLabel, null, "gui.gtcalcboard.tooltip.btn_slim_cards", () -> {
            BoardManager.getInstance().setSlimCardMode(!BoardManager.getInstance().isSlimCardMode());
            BoardManager.getInstance().saveForCurrentContext();
            screen.rebuildBoardWidgets();
            screen.markSummaryDirty();
        }, true));
    }

    private void populateIoDropdown() {
        currentDropdownItems.add(new DropdownItem(Component.translatable("gui.gtcalcboard.png.copy").getString(), null, "gui.gtcalcboard.tooltip.btn_png", screen::copyFlowAsPng));
        currentDropdownItems.add(new DropdownItem("» " + Component.translatable("gui.gtcalcboard.export").getString(), "Ctrl+C", "gui.gtcalcboard.tooltip.btn_export", this::copyBlueprintToClipboard));
        currentDropdownItems.add(new DropdownItem("« " + Component.translatable("gui.gtcalcboard.import").getString(), "Ctrl+V", "gui.gtcalcboard.tooltip.btn_import", this::importBlueprintFromClipboard));
        currentDropdownItems.add(new DropdownItem("🌐 " + Component.translatable("gui.gtcalcboard.web.open").getString(), null, "gui.gtcalcboard.web.open.tooltip", screen::openWebDashboard));

        if (ModCompatHelper.isAe2Loaded()) {
            BoardPage activePage = getActivePage();
            String ae2Label = "⚡ " + Component.translatable("gui.gtcalcboard.ae2.btn_bind").getString();
            currentDropdownItems.add(new DropdownItem(ae2Label, null, "gui.gtcalcboard.tooltip.btn_ae2_bind", () -> {
                if (screen.getPatternBindingDialog() != null) {
                    screen.getPatternBindingDialog().open(activePage);
                }
            }));
        }

        var state = com.gtceu.calcboard.client.team.ClientWorkspaceState.getInstance();
        if (state.isCollaborationEnabled()) {
            String teamLabel = "👥 " + Component.translatable("gui.gtcalcboard.btn_export_to_team").getString();
            currentDropdownItems.add(new DropdownItem(teamLabel, null, "gui.gtcalcboard.tooltip.btn_export_to_team", () -> {
                if (screen.getExportToTeamDialog() != null) {
                    screen.getExportToTeamDialog().open();
                }
            }));
        }
    }

    private void populateHelpDropdown() {
        currentDropdownItems.add(new DropdownItem("📖 " + Component.translatable("gui.gtcalcboard.guide.modal_title").getString(), null, "gui.gtcalcboard.tooltip.btn_guide", () -> {
            if (screen.getGuideDialog() != null) {
                screen.getGuideDialog().open();
            }
        }));
        currentDropdownItems.add(new DropdownItem("▶ " + Component.translatable("gui.gtcalcboard.tutorial_btn").getString(), null, "gui.gtcalcboard.tooltip.btn_tutorial", () -> {
            screen.openTutorialLauncher();
        }));
        currentDropdownItems.add(new DropdownItem("⌨ " + Component.translatable("gui.gtcalcboard.activity_bar.help").getString(), "H", "gui.gtcalcboard.tooltip.btn_hotkeys", () -> {
            if (screen.getHotkeyHudWidget() != null) {
                screen.getHotkeyHudWidget().toggle();
            }
        }));
        currentDropdownItems.add(new DropdownItem("🐛 " + Component.translatable("gui.gtcalcboard.community.github_issues").getString(), null, "gui.gtcalcboard.tooltip.btn_report_bug", () -> {
            Screen parentScreen = screen instanceof Screen s ? s : null;
            ConfirmLinkHelper.openExternalLink(parentScreen, GregTechCalcBoard.GITHUB_ISSUES_URL);
        }));
        currentDropdownItems.add(new DropdownItem("💬 " + Component.translatable("gui.gtcalcboard.community.discord").getString(), null, "gui.gtcalcboard.tooltip.btn_discord", () -> {
            Screen parentScreen = screen instanceof Screen s ? s : null;
            ConfirmLinkHelper.openExternalLink(parentScreen, GregTechCalcBoard.DISCORD_INVITE_URL);
        }));
    }

    public void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        if (activeDropdown != DropdownMenu.NONE) {
            renderDropdownTooltip(graphics, font, mouseX, mouseY);
            return;
        }
        String key = getHoveredButtonTooltipKey(mouseX, mouseY);
        if (key != null) {
            BoardTooltipRenderer.renderTooltip(graphics, font, Component.translatable(key), mouseX, mouseY, screen.getScreenWidth(), screen.getScreenHeight());
        }
    }

    private void renderDropdownTooltip(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        int px = getDropdownX();
        int rowsY = tbY + tbH + 4;
        if (mouseX < px || mouseX > px + dropdownW || mouseY < rowsY) return;
        int idx = (mouseY - rowsY) / 18;
        if (idx >= currentDropdownItems.size()) return;
        // Beside the menu rather than at the cursor, so it does not cover the other items.
        Component tooltip = Component.translatable(currentDropdownItems.get(idx).tooltipKey());
        BoardTooltipRenderer.renderTooltip(graphics, font, tooltip, px + dropdownW - 6, rowsY + idx * 18 + 17, screen.getScreenWidth(), screen.getScreenHeight());
    }

    private String getHoveredButtonTooltipKey(int mouseX, int mouseY) {
        if (isHovered(mouseX, mouseY, pageBtnX, pageBtnW)) return "gui.gtcalcboard.tooltip.btn_switch_page";
        if (isHovered(mouseX, mouseY, searchBtnX, searchBtnW)) return "gui.gtcalcboard.tooltip.btn_search_recipes";
        if (isHovered(mouseX, mouseY, undoBtnX, undoBtnW)) return "gui.gtcalcboard.tooltip.btn_undo";
        if (isHovered(mouseX, mouseY, redoBtnX, redoBtnW)) return "gui.gtcalcboard.tooltip.btn_redo";
        if (isHovered(mouseX, mouseY, closeBtnX, closeBtnW)) return "gui.gtcalcboard.tooltip.btn_close";
        return null;
    }

    private int getDropdownX() {
        return Math.min(dropdownX, screen.getScreenWidth() - dropdownW - 8);
    }

    private boolean isHovered(double mouseX, double mouseY, int x, int width) {
        return mouseX >= x && mouseX <= x + width && mouseY >= tbY + 1 && mouseY <= tbY + tbH - 1;
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) return false;

        if (handleDropdownPopupClick(mouseX, mouseY)) {
            return true;
        }

        if (handleLeftGroupClick(mouseX, mouseY)) {
            return true;
        }

        if (handleRightGroupClick(mouseX, mouseY)) {
            return true;
        }

        return isClickInsideBar(mouseX, mouseY);
    }

    private boolean handleDropdownPopupClick(double mouseX, double mouseY) {
        if (activeDropdown == DropdownMenu.NONE || currentDropdownItems.isEmpty()) {
            return false;
        }

        int popupH = currentDropdownItems.size() * 18 + 4;
        int px = getDropdownX();
        int py = tbY + tbH + 2;

        if (mouseX < px || mouseX > px + dropdownW || mouseY < py || mouseY > py + popupH) {
            activeDropdown = DropdownMenu.NONE;
            return false;
        }

        int idx = (int) ((mouseY - py - 2) / 18);
        if (idx < 0 || idx >= currentDropdownItems.size()) {
            return true;
        }

        DropdownItem it = currentDropdownItems.get(idx);
        if (!it.keepOpen()) {
            activeDropdown = DropdownMenu.NONE;
        }
        playClickSound();
        if (it.action() != null) {
            it.action().run();
        }
        if (it.keepOpen()) {
            buildCurrentDropdownItems();
        }
        return true;
    }

    private boolean handleLeftGroupClick(double mouseX, double mouseY) {
        if (isHovered(mouseX, mouseY, pageBtnX, pageBtnW)) {
            playClickSound();
            screen.openQuickPageSwitcher();
            return true;
        }
        if (isHovered(mouseX, mouseY, searchBtnX, searchBtnW)) {
            playClickSound();
            if (screen.getSearchDialog() != null) {
                double[] center = screen.getScreenCenterCanvasPosition();
                screen.getSearchDialog().openAt(center[0], center[1]);
            }
            return true;
        }
        if (isHovered(mouseX, mouseY, optimizeBtnX, optimizeBtnW)) {
            openDropdown(DropdownMenu.OPTIMIZE, optimizeBtnX, 170);
            return true;
        }
        if (isHovered(mouseX, mouseY, viewBtnX, viewBtnW)) {
            openDropdown(DropdownMenu.VIEW, viewBtnX, 185);
            return true;
        }
        if (isHovered(mouseX, mouseY, ioBtnX, ioBtnW)) {
            openDropdown(DropdownMenu.IO, ioBtnX, 175);
            return true;
        }
        if (isHovered(mouseX, mouseY, guideBtnX, guideBtnW)) {
            openDropdown(DropdownMenu.HELP, guideBtnX, 195);
            return true;
        }
        return false;
    }

    private boolean handleRightGroupClick(double mouseX, double mouseY) {
        if (isHovered(mouseX, mouseY, closeBtnX, closeBtnW)) {
            playClickSound();
            screen.closeScreen();
            return true;
        }
        if (isHovered(mouseX, mouseY, redoBtnX, redoBtnW)) {
            playClickSound();
            screen.redo();
            return true;
        }
        if (isHovered(mouseX, mouseY, undoBtnX, undoBtnW)) {
            playClickSound();
            screen.undo();
            return true;
        }
        return false;
    }

    private boolean isClickInsideBar(double mouseX, double mouseY) {
        return mouseX >= tbX && mouseX <= tbX + tbW && mouseY >= tbY && mouseY <= tbY + tbH;
    }

    private void updateHoverDropdown(int mouseX, int mouseY) {
        if (isHovered(mouseX, mouseY, optimizeBtnX, optimizeBtnW)) {
            openDropdown(DropdownMenu.OPTIMIZE, optimizeBtnX, 170);
            return;
        }
        if (isHovered(mouseX, mouseY, viewBtnX, viewBtnW)) {
            openDropdown(DropdownMenu.VIEW, viewBtnX, 185);
            return;
        }
        if (isHovered(mouseX, mouseY, ioBtnX, ioBtnW)) {
            openDropdown(DropdownMenu.IO, ioBtnX, 175);
            return;
        }
        if (isHovered(mouseX, mouseY, guideBtnX, guideBtnW)) {
            openDropdown(DropdownMenu.HELP, guideBtnX, 195);
            return;
        }

        if (activeDropdown != DropdownMenu.NONE) {
            int curBtnX = getActiveDropdownButtonX();
            int curBtnW = getActiveDropdownButtonW();
            boolean overBtn = mouseX >= curBtnX - 2 && mouseX <= curBtnX + curBtnW + 2 && mouseY >= tbY - 2 && mouseY <= tbY + tbH + 3;

            int px = getDropdownX();
            int py = tbY + tbH + 2;
            int popupH = currentDropdownItems.size() * 18 + 4;
            boolean overPopup = mouseX >= px - 4 && mouseX <= px + dropdownW + 4 && mouseY >= py - 4 && mouseY <= py + popupH + 4;

            if (!overBtn && !overPopup) {
                activeDropdown = DropdownMenu.NONE;
            }
        }
    }

    private void openDropdown(DropdownMenu menu, int btnX, int popupW) {
        if (activeDropdown != menu) {
            activeDropdown = menu;
            dropdownX = btnX;
            dropdownW = popupW;
            buildCurrentDropdownItems();
        }
    }

    private int getActiveDropdownButtonX() {
        return switch (activeDropdown) {
            case OPTIMIZE -> optimizeBtnX;
            case VIEW -> viewBtnX;
            case IO -> ioBtnX;
            case HELP -> guideBtnX;
            default -> 0;
        };
    }

    private int getActiveDropdownButtonW() {
        return switch (activeDropdown) {
            case OPTIMIZE -> optimizeBtnW;
            case VIEW -> viewBtnW;
            case IO -> ioBtnW;
            case HELP -> guideBtnW;
            default -> 0;
        };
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
        return false;
    }

    public ToolbarActionHandler getActionHandler() {
        return actionHandler;
    }

    public void performAutoConnect() {
        actionHandler.performAutoConnect();
    }

    public void performAutoConnectForSelection(Set<String> targetNodeIds) {
        actionHandler.performAutoConnectForSelection(targetNodeIds);
    }

    public static void performAutoConnectWithFilter(IBoardScreenContext screen, Set<ResourceLocation> allowedItemIds) {
        ToolbarActionHandler.performAutoConnectWithFilter(screen, allowedItemIds);
    }

    public static void performAutoConnectForSelection(IBoardScreenContext screen, Set<String> targetNodeIds) {
        ToolbarActionHandler.performAutoConnectForSelection(screen, targetNodeIds);
    }

    public static List<FlowGraph.ConnectionEdge> autoConnect(FlowGraph graph, List<com.gtceu.calcboard.api.history.BoardCommand> subCommands) {
        return ToolbarActionHandler.autoConnect(graph, subCommands);
    }

    public static List<FlowGraph.ConnectionEdge> autoConnect(FlowGraph graph, List<com.gtceu.calcboard.api.history.BoardCommand> subCommands, Set<ResourceLocation> allowedItemIds) {
        return ToolbarActionHandler.autoConnect(graph, subCommands, allowedItemIds);
    }

    public static List<FlowGraph.ConnectionEdge> autoConnect(FlowGraph graph, List<com.gtceu.calcboard.api.history.BoardCommand> subCommands, Set<ResourceLocation> allowedItemIds, Set<String> targetNodeIds) {
        return ToolbarActionHandler.autoConnect(graph, subCommands, allowedItemIds, targetNodeIds);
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




