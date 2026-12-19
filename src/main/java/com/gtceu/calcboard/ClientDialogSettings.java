package com.gtceu.calcboard;

import com.gtceu.calcboard.ClientDialog.Kit;
import com.gtceu.calcboard.ClientGui.Theme;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

/**
 * Settings dialog: a sidebar of tabs for HUD, units, Balance, presets and the web dashboard.
 */
public class ClientDialogSettings extends ClientDialog.Popup {
    private static final int SIDEBAR_WIDTH = 125;
    private static final int HEADER_H = 20;
    private static final int TAB_BTN_H = 24;
    private static final int PRESET_ROW_H = 26;
    private static final int[] SCALE_PRESETS = {4, 8, 16, 32, 64, 128};

    public enum SettingsTab {
        HUD("tab_hud"), UNITS("tab_units"), RATIO("tab_ratio"), PRESETS("tab_presets"), WEB("tab_web");

        private final String key;

        SettingsTab(String key) {
            this.key = key;
        }
    }

    /** One checkbox setting: its label, current value and what a click does. */
    private record Check(Supplier<String> label, BooleanSupplier checked, Runnable toggle) {}

    /** One "label ........ [value ▼]" button that cycles a setting. */
    private record Cycle(String labelKey, Supplier<String> text, Runnable action) {}

    private SettingsTab activeTab = SettingsTab.HUD;
    private int presetScroll;
    private final EditBox maxScaleInput = new EditBox(Minecraft.getInstance().font, 0, 0, 44, 18, Component.literal("Max Scale"));

    private final List<Check> hudChecks = List.of(
            check("addon_catalog_list_view", CoreStorage::isAddonCatalogListView, CoreStorage::setAddonCatalogListView),
            new Check(() -> tr("show_pulse_anim") + ": " + bm().getWireAnimationMode().getDisplayName(),
                    () -> bm().isShowWirePulseAnimation(), () -> bm().cycleWireAnimationMode()),
            check("collapse_summary", CoreStorage::isSummaryOverlayCollapsed, CoreStorage::setSummaryOverlayCollapsed),
            check("grid_snap", CoreStorage::isGridSnapEnabled, CoreStorage::setGridSnapEnabled),
            check("show_debug_info", CoreStorage::isShowDebugInfo, CoreStorage::setShowDebugInfo));

    private final Cycle[] cycles = {
            new Cycle("time_unit_label", () -> bm().getTimeUnit().suffix + " (" + ClientDialog.text(bm().getTimeUnit().translationKey) + ") ▼",
                    () -> ClientGuiFormat.setActiveTimeUnit(bm().cycleTimeUnit())),
            new Cycle("fluid_unit_label", () -> bm().getFluidUnitMode().label + " (" + ClientDialog.text(bm().getFluidUnitMode().translationKey) + ") ▼",
                    () -> ClientGuiFormat.setActiveFluidUnitMode(bm().cycleFluidUnitMode())),
            new Cycle("power_unit_label", () -> bm().getPowerDisplayMode().label + " ▼", () -> bm().cyclePowerDisplayMode())
    };

    private final Check preserveUnits = new Check(() -> tr("preserve_units"),
            () -> ClientPrefs.INSTANCE.isPreserveUnitPreferences(), () -> {
                ClientPrefs prefs = ClientPrefs.INSTANCE;
                boolean cur = prefs.isPreserveUnitPreferences();
                prefs.setPreserveUnitPreferences(!cur);
                if (!cur) {
                    prefs.onTimeUnitChanged(bm().getTimeUnit());
                    prefs.onFluidUnitModeChanged(bm().getFluidUnitMode());
                }
            });
    private final Check pause = check("singleplayer_pause", CoreStorage::isPauseGameInSingleplayer, CoreStorage::setPauseGameInSingleplayer);

    public ClientDialogSettings(ClientGuiScreen parent) {
        super(parent, 510, 275);
        maxScaleInput.setFilter(s -> s.isEmpty() || (s.matches("\\d+") && s.length() <= 4));
        maxScaleInput.setResponder(s -> {
            if (s.isEmpty() || Integer.parseInt(s) <= 0) return;
            bm().setMaxHarmonizeScale(Integer.parseInt(s));
            bm().saveForCurrentContext();
        });
    }

    public void openTab(SettingsTab tab) {
        if (tab != null) activeTab = tab;
        visible = true;
        maxScaleInput.setValue(String.valueOf(bm().getMaxHarmonizeScale()));
    }

    @Override
    public void close() {
        super.close();
        maxScaleInput.setFocused(false);
    }

    private static CoreStorage bm() {
        return CoreStorage.getInstance();
    }

    private static String tr(String key) {
        return ClientDialog.text("gui.gtcalcboard.settings." + key);
    }

    private static Check check(String key, Predicate<CoreStorage> get, BiConsumer<CoreStorage, Boolean> set) {
        return new Check(() -> tr(key), () -> get.test(bm()), () -> set.accept(bm(), !get.test(bm())));
    }

    private void changed() {
        bm().saveForCurrentContext();
        parent.rebuildWidgets();
        parent.markSummaryDirty();
    }

    /** The action, followed by saving and refreshing the board. */
    private Runnable changes(Runnable action) {
        return () -> {
            action.run();
            changed();
        };
    }

    @Override
    public void renderModal(ClientDialog.ModalContext ctx) {
        w = Math.min(510, parent.width - 24);
        h = Math.min(275, parent.height - 24);
        super.renderModal(ctx);
    }

    @Override
    protected void draw(Kit k, int x, int y) {
        k.frame(x, y, w, h, "⚙ " + tr("title"));
        k.closeBox(x + w - 18, y + 3, this::close);
        k.box(x, y + HEADER_H, SIDEBAR_WIDTH, h - HEADER_H, Theme.BAR, Theme.LINE);
        for (SettingsTab tab : SettingsTab.values()) {
            k.tab(tr(tab.key), x + 4, y + HEADER_H + 6 + tab.ordinal() * (TAB_BTN_H + 4), SIDEBAR_WIDTH - 8, TAB_BTN_H,
                    tab == activeTab, () -> activeTab = tab);
        }
        int cx = x + SIDEBAR_WIDTH + 8, cy = y + HEADER_H + 8, cw = w - SIDEBAR_WIDTH - 16;
        switch (activeTab) {
            case HUD -> drawHud(k, cx, cy, cw);
            case UNITS -> drawUnits(k, cx, cy, cw);
            case RATIO -> drawRatio(k, cx, cy, cw);
            case PRESETS -> drawPresets(k, cx, cy, cw, h - HEADER_H - 16);
            case WEB -> drawWeb(k, cx, cy, cw);
        }
    }

    private void drawChecks(Kit k, List<Check> checks, int x, int y, int w) {
        for (Check c : checks) {
            k.checkbox(c.label().get(), x, y, w, 22, c.checked().getAsBoolean(), changes(c.toggle()));
            y += 24;
        }
    }

    /** GUI scale, HUD overlays, animations and card layout. */
    private void drawHud(Kit k, int x, int y, int w) {
        k.text(tr("hud_desc"), x, y, Theme.INPUT);
        k.text(tr("gui_scale_label"), x, y + 25, Theme.MUTED);
        k.button(bm().getBoardGuiScale().getDisplayName() + " ▼", x + w - 124, y + 20, 120, 20, () -> {
            bm().cycleBoardGuiScale();
            changed();
            parent.onGuiScaleChanged();
        });
        drawChecks(k, hudChecks, x, y + 46, w);
    }

    /** Measurement units, rate display and game pause (singleplayer only). */
    private void drawUnits(Kit k, int x, int y, int w) {
        k.text(tr("units_desc"), x, y, Theme.SELECTED);
        for (int i = 0; i < cycles.length; i++) {
            k.text(tr(cycles[i].labelKey()), x, y + 25 + i * 26, Theme.MUTED);
            k.button(cycles[i].text().get(), x + w - 154, y + 20 + i * 26, 150, 20, changes(cycles[i].action()));
        }
        drawChecks(k, Minecraft.getInstance().hasSingleplayerServer() ? List.of(preserveUnits, pause) : List.of(preserveUnits), x, y + 98, w);
    }

    /** Balance preferences, harmonize limits and tolerances. */
    private void drawRatio(Kit k, int x, int y, int w) {
        CoreStorage bm = bm();
        int btnX = x + w - 154;
        k.text(tr("ratio_desc"), x, y, Theme.SELECTED);

        k.text(tr("auto_ratio_default_mode"), x, y + 18, Theme.MUTED);
        String mode = bm.isAutoRatioFractionalDefault() ? "⚡ " + tr("auto_ratio_mode_fractional") : "⚖ " + tr("auto_ratio_mode_integer");
        k.button(mode + " ▼", btnX, y + 14, 150, 18, changes(() -> bm.setAutoRatioFractionalDefault(!bm.isAutoRatioFractionalDefault())));
        k.checkbox(tr("preserve_fractional_anchor"), x, y + 36, w, 18, bm.isPreserveFractionalAnchor(),
                changes(() -> bm.setPreserveFractionalAnchor(!bm.isPreserveFractionalAnchor())));

        k.text(tr("max_harmonize_scale_label"), x, y + 60, Theme.MUTED);
        k.button("-", x + w - 84, y + 56, 16, 16, () -> setScale(Math.max(1, bm.getMaxHarmonizeScale() - 1)));
        maxScaleInput.setX(x + w - 66);
        maxScaleInput.setY(y + 56);
        maxScaleInput.render(k.g, k.mouseX, k.mouseY, 0);
        k.button("+", x + w - 20, y + 56, 16, 16, () -> setScale(Math.min(256, bm.getMaxHarmonizeScale() + 1)));
        for (int i = 0; i < SCALE_PRESETS.length; i++) {
            int scale = SCALE_PRESETS[i];
            k.tab(scale + "x", x + w - 190 + i * 31, y + 76, 28, 14, scale == bm.getMaxHarmonizeScale(), () -> setScale(scale));
        }

        k.text(tr("surplus_tolerance_label"), x, y + 100, Theme.MUTED);
        double tol = bm.getHarmonizeSurplusTolerance();
        String tolText = String.format(Locale.ROOT, "%.0f%% (%s) ▼", tol * 100.0, tr(tol <= 0.0001 ? "exact_match_only" : "tolerance_allowed"));
        k.button(tolText, btnX, y + 96, 150, 18, changes(bm::cycleHarmonizeSurplusTolerance));

        int hintY = y + 118;
        k.box(x, hintY, w - 4, 52, Theme.CARD, Theme.LINE);
        k.text("★ " + tr("ratio_hint_title"), x + 8, hintY + 5, Theme.SELECTED);
        for (int i = 1; i <= 3; i++) k.text(tr("ratio_hint_line" + i), x + 8, hintY + 6 + i * 12, Theme.MUTED);
    }

    private void setScale(int value) {
        bm().setMaxHarmonizeScale(value);
        maxScaleInput.setValue(String.valueOf(value));
        changed();
    }

    /** Machine category default presets: browse and clear. */
    private void drawPresets(Kit k, int x, int y, int w, int h) {
        k.text(tr("presets_desc"), x, y, Theme.MODULE);
        var presets = CoreModelPresets.INSTANCE.getAllPresets();
        if (presets.isEmpty()) {
            k.text(tr("no_presets"), x + 4, y + 28, Theme.MUTED);
            k.text(tr("no_presets_hint"), x + 4, y + 42, Theme.FAINT);
            return;
        }
        k.button("✖ " + tr("clear_all_presets"), x + w - 68, y - 2, 64, 16, Kit.Style.DANGER, changes(CoreModelPresets.INSTANCE::clearAll));
        int rows = (h - 22) / PRESET_ROW_H;
        presetScroll = Math.max(0, Math.min(presets.size() - rows, presetScroll));
        int rowY = y + 18;
        for (var entry : presets.entrySet().stream().skip(presetScroll).limit(rows).toList()) {
            drawPresetRow(k, x, rowY, w, entry.getKey(), entry.getValue());
            rowY += PRESET_ROW_H;
        }
    }

    private void drawPresetRow(Kit k, int x, int y, int w, ResourceLocation catId, CoreModelPresets.Preset preset) {
        k.box(x, y, w - 4, 24, Theme.CARD, k.hover(x, y, w - 4, 24) ? Theme.HOVER_LINE : Theme.CARD_LINE);
        if (preset.machineIcon != null) {
            var item = ForgeRegistries.ITEMS.getValue(preset.machineIcon);
            if (item != null) k.g.renderItem(new ItemStack(item), x + 4, y + 3);
        }
        String cat = catId.toString();
        if (k.font.width(cat) > 120) cat = k.font.plainSubstrByWidth(cat, 110) + "...";
        k.text(cat, x + 26, y + 7, Theme.TEXT);

        int bx = badge(k, preset.isMultiblock ? "[MB]" : "[SB]", x + 155, y + 7, preset.isMultiblock ? Theme.POWER : Theme.MUTED);
        if (preset.targetTier != null) bx = badge(k, preset.targetTier.name(), bx, y + 7, Theme.SELECTED);
        if (preset.parallel > 1) bx = badge(k, "⚡" + preset.parallel + "x", bx, y + 7, Theme.INPUT);
        if (!preset.addons.isEmpty()) badge(k, "▦" + preset.addons.size(), bx, y + 7, Theme.MODULE);

        k.button("✖", x + w - 28, y + 3, 20, 18, Kit.Style.DANGER, changes(() -> CoreModelPresets.INSTANCE.removePreset(catId)));
    }

    /** Draws a badge and returns where the next one starts. */
    private static int badge(Kit k, String s, int x, int y, int color) {
        k.text(s, x, y, color);
        return x + k.font.width(s) + 4;
    }

    /** Turns the local web dashboard on and off. */
    private void drawWeb(Kit k, int x, int y, int w) {
        k.text(tr("web_server_section"), x, y, Theme.INPUT);
        k.checkbox(tr("enable_web_server"), x, y + 12, w, 20, CalcBoard.Config.ENABLE_LOCAL_WEB_SERVER.get(), () -> {
            boolean wasEnabled = CalcBoard.Config.ENABLE_LOCAL_WEB_SERVER.get();
            CalcBoard.Config.ENABLE_LOCAL_WEB_SERVER.set(!wasEnabled);
            CalcBoard.Config.SPEC.save();
            if (wasEnabled) {
                ClientWeb.INSTANCE.stop();
            } else {
                ClientWeb.INSTANCE.start();
                ClientWeb.SyncBus.publishCurrentBoard();
            }
        });
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return activeTab == SettingsTab.RATIO && maxScaleInput.mouseClicked(mouseX, mouseY, button) || super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean closesOnOutsideClick() {
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (activeTab != SettingsTab.PRESETS) return false;
        presetScroll = Math.max(0, presetScroll - (int) Math.signum(delta));
        return true;
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        return activeTab == SettingsTab.RATIO && maxScaleInput.isFocused() && maxScaleInput.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (activeTab == SettingsTab.RATIO && maxScaleInput.isFocused()) {
            maxScaleInput.keyPressed(keyCode, scanCode, modifiers);
        } else if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            close();
            ClientDialog.clickSound(1.0F);
        }
        return true;
    }
}
