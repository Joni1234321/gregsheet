package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

/**
 * Settings dialog: a sidebar of tabs for HUD, units, auto-ratio, wire colors, presets and the web dashboard.
 */
public class ClientDialogSettings implements ClientDialog.Modal {

    private static final int DIALOG_WIDTH = 510;
    private static final int DIALOG_HEIGHT = 275;
    private static final int SIDEBAR_WIDTH = 125;
    private static final int HEADER_H = 26;
    private static final int TAB_BTN_H = 24;
    private static final int[] SCALE_PRESETS = {4, 8, 16, 32, 64, 128};

    private final ClientGuiScreen parent;
    private boolean visible = false;
    private int activeTab = 0;
    private final Tab[] tabHandlers;

    public enum SettingsTab {
        HUD("gui.gtcalcboard.settings.tab_hud"),
        UNITS("gui.gtcalcboard.settings.tab_units"),
        RATIO("gui.gtcalcboard.settings.tab_ratio"),
        WIRES("gui.gtcalcboard.settings.tab_wires"),
        PRESETS("gui.gtcalcboard.settings.tab_presets"),
        WEB("gui.gtcalcboard.settings.tab_web");

        private final String nameKey;

        SettingsTab(String nameKey) {
            this.nameKey = nameKey;
        }

        public String getDisplayName() {
            return Component.translatable(nameKey).getString();
        }
    }

    public ClientDialogSettings(ClientGuiScreen parent) {
        this.parent = parent;
        this.tabHandlers = new Tab[] {new Hud(), new Units(), new Ratio(), new Wires(), new Presets(), new Web()};
    }

    @Override
    public boolean isVisible() {
        return visible;
    }

    public void openTab(SettingsTab tab) {
        if (tab != null) activeTab = tab.ordinal();
        visible = true;
        for (Tab t : tabHandlers) t.onOpen();
    }

    @Override
    public void close() {
        visible = false;
        for (Tab t : tabHandlers) t.onClose();
    }

    /** {x, y, w, h} of the dialog on a screen of the given size. */
    private static int[] bounds(int screenWidth, int screenHeight) {
        int w = Math.min(DIALOG_WIDTH, screenWidth - 24);
        int h = Math.min(DIALOG_HEIGHT, screenHeight - 24);
        return new int[] {(screenWidth - w) / 2, (screenHeight - h) / 2, w, h};
    }

    private static int tabY(int dialogY, int index) {
        return dialogY + HEADER_H + 6 + index * (TAB_BTN_H + 4);
    }

    @Override
    public void renderModal(ClientDialog.ModalContext ctx) {
        if (!visible) return;
        GuiGraphics g = ctx.graphics();
        int mouseX = ctx.mouseX(), mouseY = ctx.mouseY();
        int[] d = bounds(ctx.screenWidth(), ctx.screenHeight());
        int dx = d[0], dy = d[1], dw = d[2], dh = d[3];
        Font font = Minecraft.getInstance().font;

        g.pose().pushPose();
        g.pose().translate(0, 0, 600);

        g.fill(0, 0, ctx.screenWidth(), ctx.screenHeight(), 0x88000000);
        g.fill(dx, dy, dx + dw, dy + dh, 0xF0151821);
        g.renderOutline(dx, dy, dw, dh, 0xFF35445E);

        g.fill(dx, dy, dx + dw, dy + HEADER_H, 0xEE1C2433);
        g.fill(dx, dy + HEADER_H - 1, dx + dw, dy + HEADER_H, 0xFF2F3C54);
        g.drawString(font, "⚙ " + tr("gui.gtcalcboard.settings.title"), dx + 10, dy + 8, 0xFFFFFFFF, false);
        int closeX = dx + dw - 20, closeY = dy + 5;
        boolean closeHover = in(mouseX, mouseY, closeX, closeY, 16, 16);
        g.fill(closeX, closeY, closeX + 16, closeY + 16, closeHover ? 0xFFFF4444 : 0x33FF4444);
        g.renderOutline(closeX, closeY, 16, 16, closeHover ? 0xFFFF8888 : 0x66FF4444);
        g.drawCenteredString(font, "✕", closeX + 8, closeY + 4, 0xFFFFFFFF);

        g.fill(dx, dy + HEADER_H, dx + SIDEBAR_WIDTH, dy + dh, 0xDD12141C);
        g.fill(dx + SIDEBAR_WIDTH - 1, dy + HEADER_H, dx + SIDEBAR_WIDTH, dy + dh, 0xFF2A364D);
        SettingsTab[] tabs = SettingsTab.values();
        for (int i = 0; i < tabs.length; i++) {
            int ty = tabY(dy, i);
            boolean sel = i == activeTab;
            boolean hover = in(mouseX, mouseY, dx + 4, ty, SIDEBAR_WIDTH - 8, TAB_BTN_H);
            if (sel || hover) {
                g.fill(dx + 4, ty, dx + SIDEBAR_WIDTH - 4, ty + TAB_BTN_H, sel ? 0xFF253347 : 0xFF1C2536);
                g.renderOutline(dx + 4, ty, SIDEBAR_WIDTH - 8, TAB_BTN_H, sel ? 0xFF5B9BD5 : 0xFF3D4B66);
            }
            g.drawString(font, tabs[i].getDisplayName(), dx + 8, ty + 8, sel ? 0xFFFFFFFF : (hover ? 0xFFDDDDDD : 0xFF99AABF), false);
        }

        tabHandlers[activeTab].render(g, font, dx + SIDEBAR_WIDTH + 8, dy + HEADER_H + 8,
                dw - SIDEBAR_WIDTH - 16, dh - HEADER_H - 16, mouseX, mouseY);
        g.pose().popPose();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!visible) return false;
        int[] d = bounds(parent.width, parent.height);
        int dx = d[0], dy = d[1], dw = d[2], dh = d[3];

        if (!in(mouseX, mouseY, dx, dy, dw, dh) || in(mouseX, mouseY, dx + dw - 20, dy + 5, 16, 16)) {
            close();
            playClickSound();
            return true;
        }
        for (int i = 0; i < tabHandlers.length; i++) {
            if (in(mouseX, mouseY, dx + 4, tabY(dy, i), SIDEBAR_WIDTH - 8, TAB_BTN_H)) {
                if (activeTab != i) {
                    activeTab = i;
                    playClickSound();
                }
                return true;
            }
        }
        return tabHandlers[activeTab].mouseClicked(mouseX, mouseY, dx + SIDEBAR_WIDTH + 8, dy + HEADER_H + 8,
                dw - SIDEBAR_WIDTH - 16, dh - HEADER_H - 16);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        return visible && tabHandlers[activeTab].mouseScrolled(delta);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        return visible && tabHandlers[activeTab].charTyped(codePoint, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!visible) return false;
        if (!tabHandlers[activeTab].keyPressed(keyCode, scanCode, modifiers) && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            close();
            playClickSound();
        }
        return true;
    }

    private void onSettingsChanged() {
        playClickSound();
        ApiStorage.getInstance().saveForCurrentContext();
        parent.rebuildWidgets();
        parent.markSummaryDirty();
    }

    private void playClickSound() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    // ---- shared drawing helpers ----

    private static ApiStorage bm() {
        return ApiStorage.getInstance();
    }

    private static String tr(String key) {
        return Component.translatable(key).getString();
    }

    private static boolean in(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h;
    }

    private static void drawCheckbox(GuiGraphics g, Font font, int x, int y, int w, int h, int mouseX, int mouseY, String label, boolean checked) {
        boolean hover = in(mouseX, mouseY, x, y, w, h);
        int boxX = x + 4;
        int boxY = y + (h - 14) / 2;
        g.fill(boxX, boxY, boxX + 14, boxY + 14, hover ? 0xFF2A364D : 0xFF1B2230);
        g.renderOutline(boxX, boxY, 14, 14, checked ? 0xFF55FF88 : (hover ? 0xFF5B9BD5 : 0xFF3A4B66));
        if (checked) g.drawCenteredString(font, "✔", boxX + 7, boxY + 3, 0xFF55FF88);
        g.drawString(font, label, boxX + 22, y + (h - 8) / 2, hover ? 0xFFFFFFFF : 0xFFDDDDDD, false);
    }

    private static void drawButton(GuiGraphics g, Font font, String text, int bx, int by, int bw, int bh, int mx, int my, int textCol) {
        drawButton(g, font, text, bx, by, bw, bh, mx, my, textCol, 0xFF222834, 0xFF35445E);
    }

    private static void drawButton(GuiGraphics g, Font font, String text, int bx, int by, int bw, int bh, int mx, int my, int textCol, int bg, int border) {
        boolean hover = in(mx, my, bx, by, bw, bh);
        g.fill(bx, by, bx + bw, by + bh, hover ? (bg + 0x00151515) : bg);
        g.renderOutline(bx, by, bw, bh, hover ? 0xFF657595 : border);
        g.drawCenteredString(font, text, bx + bw / 2, by + (bh - 8) / 2, hover ? 0xFFFFFFFF : textCol);
    }

    /** One checkbox setting: its label, current value and what a click does. */
    private record Check(Supplier<String> label, BooleanSupplier checked, Runnable toggle) {}

    private static Check check(String key, Predicate<ApiStorage> get, BiConsumer<ApiStorage, Boolean> set) {
        return new Check(() -> tr(key), () -> get.test(bm()), () -> set.accept(bm(), !get.test(bm())));
    }

    private static void drawChecks(GuiGraphics g, Font font, List<Check> checks, int x, int y, int w, int rowH, int step, int mx, int my) {
        for (Check c : checks) {
            drawCheckbox(g, font, x, y, w, rowH, mx, my, c.label().get(), c.checked().getAsBoolean());
            y += step;
        }
    }

    private boolean clickChecks(List<Check> checks, double mx, double my, int x, int y, int w, int rowH, int step) {
        for (Check c : checks) {
            if (in(mx, my, x, y, w, rowH)) {
                c.toggle().run();
                onSettingsChanged();
                return true;
            }
            y += step;
        }
        return false;
    }

    private abstract static class Tab {
        abstract void render(GuiGraphics g, Font font, int x, int y, int w, int h, int mouseX, int mouseY);

        abstract boolean mouseClicked(double mouseX, double mouseY, int x, int y, int w, int h);

        boolean mouseScrolled(double delta) {
            return false;
        }

        boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            return false;
        }

        boolean charTyped(char codePoint, int modifiers) {
            return false;
        }

        void onOpen() {}

        void onClose() {}
    }

    /** GUI scale, HUD overlays, animations and card layout. */
    private class Hud extends Tab {
        private final List<Check> checks = List.of(
                check("gui.gtcalcboard.settings.show_hotkey_hud", ApiStorage::isShowHotkeyHud, ApiStorage::setShowHotkeyHud),
                check("gui.gtcalcboard.settings.addon_catalog_list_view", ApiStorage::isAddonCatalogListView, ApiStorage::setAddonCatalogListView),
                new Check(() -> tr("gui.gtcalcboard.settings.show_pulse_anim") + ": §b" + bm().getWireAnimationMode().getDisplayName(),
                        () -> bm().isShowWirePulseAnimation(), () -> bm().cycleWireAnimationMode()),
                check("gui.gtcalcboard.settings.collapse_summary", ApiStorage::isSummaryOverlayCollapsed, ApiStorage::setSummaryOverlayCollapsed),
                check("gui.gtcalcboard.settings.grid_snap", ApiStorage::isGridSnapEnabled, ApiStorage::setGridSnapEnabled),
                check("gui.gtcalcboard.settings.show_debug_info", ApiStorage::isShowDebugInfo, ApiStorage::setShowDebugInfo),
                check("gui.gtcalcboard.settings.slim_card_mode", ApiStorage::isSlimCardMode, ApiStorage::setSlimCardMode));

        @Override
        void render(GuiGraphics g, Font font, int x, int y, int w, int h, int mouseX, int mouseY) {
            g.drawString(font, "§b" + tr("gui.gtcalcboard.settings.hud_desc"), x, y, 0xFFFFFFFF, false);
            g.drawString(font, tr("gui.gtcalcboard.settings.gui_scale_label"), x, y + 25, 0xFFCCCCCC, false);
            drawButton(g, font, bm().getBoardGuiScale().getDisplayName() + " ▼", x + w - 124, y + 20, 120, 20, mouseX, mouseY, 0xFF58D3FF);
            drawChecks(g, font, checks, x, y + 46, w, 22, 24, mouseX, mouseY);
        }

        @Override
        boolean mouseClicked(double mouseX, double mouseY, int x, int y, int w, int h) {
            if (in(mouseX, mouseY, x + w - 124, y + 20, 120, 20)) {
                bm().cycleBoardGuiScale();
                onSettingsChanged();
                parent.onGuiScaleChanged();
                return true;
            }
            return clickChecks(checks, mouseX, mouseY, x, y + 46, w, 22, 24);
        }
    }

    /** Machine category default presets: browse and clear. */
    private class Presets extends Tab {
        private int presetScrollOffset = 0;

        @Override
        void render(GuiGraphics g, Font font, int x, int y, int w, int h, int mouseX, int mouseY) {
            g.drawString(font, "§d" + tr("gui.gtcalcboard.settings.presets_desc"), x, y, 0xFFFFFFFF, false);
            var allPresets = ApiModelPresets.getInstance().getAllPresets();
            int startY = y + 18;
            if (allPresets.isEmpty()) {
                g.drawString(font, "§7" + tr("gui.gtcalcboard.settings.no_presets"), x + 4, startY + 10, 0xFF8899AA, false);
                g.drawString(font, "§8" + tr("gui.gtcalcboard.settings.no_presets_hint"), x + 4, startY + 24, 0xFF667788, false);
                return;
            }

            int clearX = x + w - 68, clearY = y - 2;
            boolean clearHover = in(mouseX, mouseY, clearX, clearY, 64, 16);
            g.fill(clearX, clearY, clearX + 64, clearY + 16, clearHover ? 0xFF882222 : 0xFF442222);
            g.renderOutline(clearX, clearY, 64, 16, clearHover ? 0xFFFF6666 : 0xFF883333);
            g.drawCenteredString(font, "✖ " + tr("gui.gtcalcboard.settings.clear_all_presets"), clearX + 32, clearY + 4, 0xFFFFFFFF);

            int listH = h - 22;
            ClientGui.Scissor.enableScissor(g, x, startY, x + w, startY + listH);
            int rowY = startY - presetScrollOffset;
            for (var entry : allPresets.entrySet()) {
                if (rowY + 26 >= startY && rowY <= startY + listH) {
                    renderPresetRow(g, font, x, rowY, w, mouseX, mouseY, entry.getKey(), entry.getValue());
                }
                rowY += 26;
            }
            ClientGui.Scissor.disableScissor(g);
        }

        private void renderPresetRow(GuiGraphics g, Font font, int x, int rowY, int w, int mouseX, int mouseY,
                                     net.minecraft.resources.ResourceLocation catId, ApiModelPresets.Preset preset) {
            boolean rowHover = in(mouseX, mouseY, x, rowY, w - 4, 24);
            g.fill(x, rowY, x + w - 4, rowY + 24, rowHover ? 0xFF222836 : 0xFF181C26);
            g.renderOutline(x, rowY, w - 4, 24, rowHover ? 0xFF5B9BD5 : 0xFF35445E);

            if (preset.getMachineIcon() != null) {
                var item = ForgeRegistries.ITEMS.getValue(preset.getMachineIcon());
                if (item != null && item != Items.AIR) g.renderItem(new ItemStack(item), x + 4, rowY + 3);
            }

            String catText = catId.toString();
            if (font.width(catText) > 120) catText = font.plainSubstrByWidth(catText, 110) + "...";
            g.drawString(font, "§f" + catText, x + 26, rowY + 7, 0xFFFFFFFF, false);

            List<String> badges = new ArrayList<>(List.of(preset.isMultiblock() ? "§a[MB]" : "§7[SB]"));
            if (preset.getTargetTier() != null) badges.add("§e" + preset.getTargetTier().name());
            if (preset.getParallel() > 1) badges.add("§b⚡" + preset.getParallel() + "x");
            if (!preset.getAddons().isEmpty()) badges.add("§d▦" + preset.getAddons().size());
            int badgeX = x + 155;
            for (String badge : badges) {
                g.drawString(font, badge, badgeX, rowY + 7, 0xFFFFFFFF, false);
                badgeX += font.width(badge) + 4;
            }

            int delX = x + w - 28, delY = rowY + 3;
            boolean delHover = in(mouseX, mouseY, delX, delY, 20, 18);
            g.fill(delX, delY, delX + 20, delY + 18, delHover ? 0xFF882222 : 0xFF3D2020);
            g.renderOutline(delX, delY, 20, 18, delHover ? 0xFFFF4444 : 0xFF663333);
            g.drawCenteredString(font, "✖", delX + 10, delY + 5, 0xFFFFFFFF);
        }

        @Override
        boolean mouseClicked(double mouseX, double mouseY, int x, int y, int w, int h) {
            var presetManager = ApiModelPresets.getInstance();
            var allPresets = presetManager.getAllPresets();
            if (!allPresets.isEmpty() && in(mouseX, mouseY, x + w - 68, y - 2, 64, 16)) {
                presetManager.clearAll();
                onSettingsChanged();
                playClickSound();
                return true;
            }

            int startY = y + 18;
            int listH = h - 22;
            int rowY = startY - presetScrollOffset;
            for (var catId : allPresets.keySet()) {
                if (rowY + 26 >= startY && rowY <= startY + listH && in(mouseX, mouseY, x + w - 28, rowY + 3, 20, 18)) {
                    presetManager.removePreset(catId);
                    onSettingsChanged();
                    playClickSound();
                    return true;
                }
                rowY += 26;
            }
            return false;
        }

        @Override
        boolean mouseScrolled(double delta) {
            int maxScroll = Math.max(0, ApiModelPresets.getInstance().getAllPresets().size() * 26 - 180);
            presetScrollOffset = (int) Math.max(0, Math.min(maxScroll, presetScrollOffset - delta * 20));
            return true;
        }
    }

    /** Auto ratio solver preferences, harmonize limits and tolerances. */
    private class Ratio extends Tab {
        private final EditBox maxScaleInput = new EditBox(Minecraft.getInstance().font, 0, 0, 48, 18, Component.literal("Max Scale"));

        Ratio() {
            maxScaleInput.setFilter(s -> s.isEmpty() || (s.matches("\\d+") && s.length() <= 4));
            maxScaleInput.setResponder(s -> {
                if (s.isEmpty()) return;
                int val = Integer.parseInt(s);
                if (val > 0) {
                    bm().setMaxHarmonizeScale(val);
                    bm().saveForCurrentContext();
                }
            });
        }

        @Override
        void onOpen() {
            maxScaleInput.setValue(String.valueOf(bm().getMaxHarmonizeScale()));
        }

        @Override
        void onClose() {
            maxScaleInput.setFocused(false);
        }

        private void setScale(int value) {
            bm().setMaxHarmonizeScale(value);
            maxScaleInput.setValue(String.valueOf(value));
            onSettingsChanged();
        }

        @Override
        void render(GuiGraphics g, Font font, int x, int y, int w, int h, int mouseX, int mouseY) {
            ApiStorage bm = bm();
            int btnX = x + w - 154;
            g.drawString(font, "§6" + tr("gui.gtcalcboard.settings.ratio_desc"), x, y, 0xFFFFFFFF, false);

            g.drawString(font, tr("gui.gtcalcboard.settings.auto_ratio_default_mode"), x, y + 18, 0xFFCCCCCC, false);
            boolean frac = bm.isAutoRatioFractionalDefault();
            String modeTxt = frac
                    ? "§b⚡ " + tr("gui.gtcalcboard.settings.auto_ratio_mode_fractional") + " ▼"
                    : "⚖ " + tr("gui.gtcalcboard.settings.auto_ratio_mode_integer") + " ▼";
            drawButton(g, font, modeTxt, btnX, y + 14, 150, 18, mouseX, mouseY, frac ? 0xFF66E5FF : 0xFFFFFFFF);

            drawCheckbox(g, font, x, y + 36, w, 18, mouseX, mouseY,
                    tr("gui.gtcalcboard.settings.preserve_fractional_anchor"), bm.isPreserveFractionalAnchor());

            g.drawString(font, tr("gui.gtcalcboard.settings.max_harmonize_scale_label"), x, y + 60, 0xFFCCCCCC, false);
            drawButton(g, font, "-", x + w - 84, y + 56, 16, 16, mouseX, mouseY, 0xFFFFFFFF);
            maxScaleInput.setX(x + w - 66);
            maxScaleInput.setY(y + 56);
            maxScaleInput.setWidth(44);
            maxScaleInput.render(g, mouseX, mouseY, 0);
            drawButton(g, font, "+", x + w - 20, y + 56, 16, 16, mouseX, mouseY, 0xFFFFFFFF);

            int curScale = bm.getMaxHarmonizeScale();
            for (int i = 0; i < SCALE_PRESETS.length; i++) {
                boolean isCur = SCALE_PRESETS[i] == curScale;
                drawButton(g, font, SCALE_PRESETS[i] + "x", x + w - 190 + i * 31, y + 76, 28, 14, mouseX, mouseY,
                        isCur ? 0xFF55FF88 : 0xFFCCCCCC, isCur ? 0xFF1C3524 : 0xFF1F2533, isCur ? 0xFF3B774E : 0xFF35445E);
            }

            g.drawString(font, tr("gui.gtcalcboard.settings.surplus_tolerance_label"), x, y + 100, 0xFFCCCCCC, false);
            double curTol = bm.getHarmonizeSurplusTolerance();
            String tolBtnTxt = String.format(Locale.ROOT, "%.0f%%", curTol * 100.0) + " ("
                    + tr(curTol <= 0.0001 ? "gui.gtcalcboard.settings.exact_match_only" : "gui.gtcalcboard.settings.tolerance_allowed") + ") ▼";
            drawButton(g, font, tolBtnTxt, btnX, y + 96, 150, 18, mouseX, mouseY, 0xFF66E5FF);

            int hintY = y + 118;
            g.fill(x, hintY, x + w - 4, hintY + 52, 0x55111822);
            g.renderOutline(x, hintY, w - 4, 52, 0xFF2C394F);
            g.drawString(font, "§e★ " + tr("gui.gtcalcboard.settings.ratio_hint_title"), x + 8, hintY + 5, 0xFFFFF176, false);
            String[] hintKeys = {"gui.gtcalcboard.settings.ratio_hint_line1", "gui.gtcalcboard.settings.ratio_hint_line2", "gui.gtcalcboard.settings.ratio_hint_line3"};
            for (int i = 0; i < hintKeys.length; i++) {
                g.drawString(font, "§7" + tr(hintKeys[i]), x + 8, hintY + 18 + i * 12, 0xFFAABBCC, false);
            }
        }

        @Override
        boolean mouseClicked(double mouseX, double mouseY, int x, int y, int w, int h) {
            ApiStorage bm = bm();
            int btnX = x + w - 154;
            if (in(mouseX, mouseY, btnX, y + 14, 150, 18)) {
                bm.setAutoRatioFractionalDefault(!bm.isAutoRatioFractionalDefault());
                onSettingsChanged();
            } else if (in(mouseX, mouseY, x, y + 36, w, 18)) {
                bm.setPreserveFractionalAnchor(!bm.isPreserveFractionalAnchor());
                onSettingsChanged();
            } else if (in(mouseX, mouseY, x + w - 84, y + 56, 16, 16)) {
                setScale(Math.max(1, bm.getMaxHarmonizeScale() - 1));
            } else if (in(mouseX, mouseY, x + w - 66, y + 56, 44, 16)) {
                maxScaleInput.mouseClicked(mouseX, mouseY, 0);
            } else if (in(mouseX, mouseY, x + w - 20, y + 56, 16, 16)) {
                setScale(Math.min(256, bm.getMaxHarmonizeScale() + 1));
            } else if (in(mouseX, mouseY, btnX, y + 96, 150, 18)) {
                bm.cycleHarmonizeSurplusTolerance();
                onSettingsChanged();
            } else {
                for (int i = 0; i < SCALE_PRESETS.length; i++) {
                    if (in(mouseX, mouseY, x + w - 190 + i * 31, y + 76, 28, 14)) {
                        setScale(SCALE_PRESETS[i]);
                        break;
                    }
                }
            }
            return true;
        }

        @Override
        boolean charTyped(char codePoint, int modifiers) {
            return maxScaleInput.isFocused() && maxScaleInput.charTyped(codePoint, modifiers);
        }

        @Override
        boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!maxScaleInput.isFocused()) return false;
            maxScaleInput.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }
    }

    /** One "label ........ [value ▼]" button that cycles a setting. */
    private record Cycle(String labelKey, Supplier<String> text, int color, Runnable action) {}

    /** Measurement units, rate display and game pause. */
    private class Units extends Tab {
        private final Cycle[] cycles = {
                new Cycle("gui.gtcalcboard.settings.time_unit_label", () -> {
                    ApiModelTypes.RateUnit u = bm().getTimeUnit();
                    return u.getSuffix() + " (" + tr(u.getTranslationKey()) + ") ▼";
                }, 0xFFFFF176, () -> ClientGuiFormat.setActiveTimeUnit(bm().cycleTimeUnit())),
                new Cycle("gui.gtcalcboard.settings.fluid_unit_label", () -> {
                    ApiModelTypes.FluidUnit u = bm().getFluidUnitMode();
                    return u.getLabel() + " (" + tr(u.getTranslationKey()) + ") ▼";
                }, 0xFF66E5FF, () -> ClientGuiFormat.setActiveFluidUnitMode(bm().cycleFluidUnitMode())),
                new Cycle("gui.gtcalcboard.settings.power_unit_label", () -> bm().getPowerDisplayMode().getLabel() + " ▼",
                        0xFFFFCC66, () -> bm().cyclePowerDisplayMode())
        };

        private final Check preserve = new Check(() -> tr("gui.gtcalcboard.settings.preserve_units"),
                () -> ClientPrefs.getInstance().isPreserveUnitPreferences(), () -> {
                    ClientPrefs prefs = ClientPrefs.getInstance();
                    boolean cur = prefs.isPreserveUnitPreferences();
                    prefs.setPreserveUnitPreferences(!cur);
                    if (!cur) {
                        prefs.onTimeUnitChanged(bm().getTimeUnit());
                        prefs.onFluidUnitModeChanged(bm().getFluidUnitMode());
                    }
                });
        private final Check pause = check("gui.gtcalcboard.settings.singleplayer_pause",
                ApiStorage::isPauseGameInSingleplayer, ApiStorage::setPauseGameInSingleplayer);

        /** The pause option only applies in singleplayer. */
        private List<Check> checks() {
            return Minecraft.getInstance().hasSingleplayerServer() ? List.of(preserve, pause) : List.of(preserve);
        }

        @Override
        void render(GuiGraphics g, Font font, int x, int y, int w, int h, int mouseX, int mouseY) {
            g.drawString(font, "§e" + tr("gui.gtcalcboard.settings.units_desc"), x, y, 0xFFFFFFFF, false);
            for (int i = 0; i < cycles.length; i++) {
                int rowY = y + 20 + i * 26;
                g.drawString(font, tr(cycles[i].labelKey()), x, rowY + 5, 0xFFCCCCCC, false);
                drawButton(g, font, cycles[i].text().get(), x + w - 154, rowY, 150, 20, mouseX, mouseY, cycles[i].color());
            }
            drawChecks(g, font, checks(), x, y + 98, w, 22, 24, mouseX, mouseY);
        }

        @Override
        boolean mouseClicked(double mouseX, double mouseY, int x, int y, int w, int h) {
            for (int i = 0; i < cycles.length; i++) {
                if (in(mouseX, mouseY, x + w - 154, y + 20 + i * 26, 150, 20)) {
                    cycles[i].action().run();
                    onSettingsChanged();
                    return true;
                }
            }
            return clickChecks(checks(), mouseX, mouseY, x, y + 98, w, 22, 24);
        }
    }

    /** Turns the local web dashboard on and off. */
    private class Web extends Tab {
        @Override
        void render(GuiGraphics g, Font font, int x, int y, int w, int h, int mouseX, int mouseY) {
            g.drawString(font, "§b" + tr("gui.gtcalcboard.settings.web_server_section"), x, y, 0xFFFFFFFF, false);
            drawCheckbox(g, font, x, y + 12, w, 20, mouseX, mouseY,
                    tr("gui.gtcalcboard.settings.enable_web_server"), CalcBoard.Config.ENABLE_LOCAL_WEB_SERVER.get());
        }

        @Override
        boolean mouseClicked(double mouseX, double mouseY, int x, int y, int w, int h) {
            if (!in(mouseX, mouseY, x, y + 12, w, 20)) return false;
            boolean wasEnabled = CalcBoard.Config.ENABLE_LOCAL_WEB_SERVER.get();
            CalcBoard.Config.ENABLE_LOCAL_WEB_SERVER.set(!wasEnabled);
            CalcBoard.Config.SPEC.save();
            playClickSound();
            if (wasEnabled) {
                ClientWeb.getInstance().stop();
            } else {
                ClientWeb.getInstance().start();
                ClientWeb.SyncBus.publishCurrentBoard();
            }
            return true;
        }
    }

    /** Default and matched wire color palettes with a live preview. */
    private class Wires extends Tab {
        @Override
        void render(GuiGraphics g, Font font, int x, int y, int w, int h, int mouseX, int mouseY) {
            ApiStorage bm = bm();
            g.drawString(font, "§a" + tr("gui.gtcalcboard.settings.wires_desc"), x, y, 0xFFFFFFFF, false);
            ApiModelTypes.WireColors curDef = bm.getWireColorPreset();
            ApiModelTypes.WireColors curMatched = bm.getMatchedWireColorPreset();
            drawPalette(g, font, tr("gui.gtcalcboard.settings.default_wire_color"), curDef, x, y + 18, mouseX, mouseY);
            drawPalette(g, font, tr("gui.gtcalcboard.settings.matched_wire_color"), curMatched, x, y + 62, mouseX, mouseY);
            renderLiveWirePreview(g, font, x, y + 108, w, curDef.getArgb(), curMatched.getArgb());
        }

        private void drawPalette(GuiGraphics g, Font font, String label, ApiModelTypes.WireColors cur, int x, int y, int mouseX, int mouseY) {
            g.drawString(font, label, x, y, 0xFFCCCCCC, false);
            y += 12;
            for (ApiModelTypes.WireColors p : ApiModelTypes.WireColors.values()) {
                boolean isSel = p == cur;
                boolean hover = in(mouseX, mouseY, x, y, 18, 18);
                g.fill(x, y, x + 18, y + 18, p.getArgb());
                g.renderOutline(x, y, 18, 18, isSel ? 0xFFFFFFFF : (hover ? 0xFFAAAAAA : 0xFF3D4B66));
                if (isSel) g.drawCenteredString(font, "✔", x + 9, y + 5, 0xFF000000);
                if (hover) ClientRenderTooltips.Board.renderTooltip(g, font, p.getDisplayName(), mouseX, mouseY, parent.width, parent.height);
                x += 24;
            }
        }

        private void renderLiveWirePreview(GuiGraphics g, Font font, int x, int rowY, int w, int defColor, int matchedColor) {
            int previewW = w - 4;
            g.fill(x, rowY, x + previewW, rowY + 54, 0xEE10131A);
            g.renderOutline(x, rowY, previewW, 54, 0xFF2C394F);
            g.drawString(font, tr("gui.gtcalcboard.settings.preview_label"), x + 6, rowY + 4, 0xFF8899AA, false);

            float sectionW = (previewW - 20) / 3.0f;
            drawWire(g, font, x + 10, x + 10 + sectionW - 8, rowY, defColor, 2.0f, "0%");
            drawWire(g, font, x + 10 + sectionW + 4, x + 10 + 2 * sectionW - 4, rowY,
                    ClientGui.Colors.interpolateOklab(defColor, matchedColor, 0.5f), 2.5f, "50%");
            drawWire(g, font, x + 10 + 2 * sectionW + 8, x + previewW - 10, rowY, matchedColor, 2.5f, "100%");

            int barW = previewW - 20;
            int barY = rowY + 48;
            int[] lut = ClientGui.Colors.getWireColorLut(defColor, matchedColor);
            for (int i = 0; i < barW; i++) {
                g.fill(x + 10 + i, barY, x + 11 + i, barY + 2, lut[(i * (lut.length - 1)) / (barW - 1)]);
            }
        }

        private void drawWire(GuiGraphics g, Font font, float x1, float x2, int rowY, int color, float width, String label) {
            ClientRender.Connections.renderBezier(g, x1, rowY + 34, x2, rowY + 20, color, width);
            g.drawCenteredString(font, label, (int) (x1 + x2) / 2, rowY + 12, color);
        }

        @Override
        boolean mouseClicked(double mouseX, double mouseY, int x, int y, int w, int h) {
            ApiModelTypes.WireColors[] all = ApiModelTypes.WireColors.values();
            for (int i = 0; i < all.length; i++) {
                if (in(mouseX, mouseY, x + i * 24, y + 30, 18, 18)) {
                    bm().setWireColorPreset(all[i]);
                    onSettingsChanged();
                    return true;
                }
                if (in(mouseX, mouseY, x + i * 24, y + 74, 18, 18)) {
                    bm().setMatchedWireColorPreset(all[i]);
                    onSettingsChanged();
                    return true;
                }
            }
            return false;
        }
    }
}
