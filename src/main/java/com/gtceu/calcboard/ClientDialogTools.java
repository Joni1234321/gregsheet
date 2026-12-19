package com.gtceu.calcboard;

import com.gtceu.calcboard.ClientDialog.Kit;
import com.gtceu.calcboard.ClientGui.Theme;
import java.util.function.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;
import java.util.*;
import net.minecraft.client.gui.components.events.GuiEventListener;

/** The smaller tool pop-ups: Settings, All-Page Totals, Batch Run and the Auto Connect filter. */
public final class ClientDialogTools {

    /**
     * Settings dialog: a sidebar of tabs for HUD, units, Balance, presets and the web dashboard.
     */
    public static class Settings extends ClientDialog.Popup {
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
                () -> ClientGui.Prefs.INSTANCE.isPreserveUnitPreferences(), () -> {
                    ClientGui.Prefs prefs = ClientGui.Prefs.INSTANCE;
                    boolean cur = prefs.isPreserveUnitPreferences();
                    prefs.setPreserveUnitPreferences(!cur);
                    if (!cur) {
                        prefs.onTimeUnitChanged(bm().getTimeUnit());
                        prefs.onFluidUnitModeChanged(bm().getFluidUnitMode());
                    }
                });
        private final Check pause = check("singleplayer_pause", CoreStorage::isPauseGameInSingleplayer, CoreStorage::setPauseGameInSingleplayer);

        public Settings(ClientGuiScreen parent) {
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
            var presets = CoreModelTypes.Presets.INSTANCE.getAllPresets();
            if (presets.isEmpty()) {
                k.text(tr("no_presets"), x + 4, y + 28, Theme.MUTED);
                k.text(tr("no_presets_hint"), x + 4, y + 42, Theme.FAINT);
                return;
            }
            k.button("✖ " + tr("clear_all_presets"), x + w - 68, y - 2, 64, 16, Kit.Style.DANGER, changes(CoreModelTypes.Presets.INSTANCE::clearAll));
            int rows = (h - 22) / PRESET_ROW_H;
            presetScroll = Math.max(0, Math.min(presets.size() - rows, presetScroll));
            int rowY = y + 18;
            for (var entry : presets.entrySet().stream().skip(presetScroll).limit(rows).toList()) {
                drawPresetRow(k, x, rowY, w, entry.getKey(), entry.getValue());
                rowY += PRESET_ROW_H;
            }
        }

        private void drawPresetRow(Kit k, int x, int y, int w, ResourceLocation catId, CoreModelTypes.Presets.Preset preset) {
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

            k.button("✖", x + w - 28, y + 3, 20, 18, Kit.Style.DANGER, changes(() -> CoreModelTypes.Presets.INSTANCE.removePreset(catId)));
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

    /**
     * All-Page Totals: net balance over the chosen pages, total power made and used,
     * and per-item drill-down into which pages make and use it.
     */
    public static class Totals extends ClientDialog.Popup {
        private static final int SIDEBAR_WIDTH = 155;
        private static final int PAGE_ROW_H = 18;
        private static final int ITEM_ROW_H = 20;

        private final Set<String> selectedPageIds = new LinkedHashSet<>();
        private CoreSolverSummary.GlobalSummary cachedSummary;
        private boolean dirty = true;

        private int filterTab = 0; // 0: All, 1: Deficits, 2: Surplus, 3: Balanced
        private final EditBox searchBox;
        /** First shown row of the page list and of the item list. */
        private int pageScroll, itemScroll;

        private final ClientGuiWidgets.ContributionPopup contributionPopup = new ClientGuiWidgets.ContributionPopup();

        private CoreModelRecipe.Stack hoveredStack;
        private double hoveredRate;
        private boolean hoveredPower, hoveredMachines;

        /** statusType: 0 deficit, 1 surplus, 2 balanced. */
        private record BalanceRowItem(CoreModelRecipe.Stack stack, double netRate, double producedRate, double consumedRate, int statusType) {}

        public Totals(ClientGuiScreen parent) {
            super(parent, 580, 320);
            searchBox = new EditBox(Minecraft.getInstance().font, 0, 0, 85, 14, Component.translatable("gui.gtcalcboard.search"));
            searchBox.setMaxLength(256);
            searchBox.setResponder(text -> itemScroll = 0);
        }

        private List<CoreStoragePages.Page> getDisplayPages() {
            return CoreStorage.getInstance().pageManager.getPages().stream().filter(p -> !p.isModuleSubPage()).toList();
        }

        public void open() {
            visible = true;
            pageScroll = 0;
            itemScroll = 0;
            contributionPopup.close();
            if (selectedPageIds.isEmpty()) selectAll(true);
            dirty = true;
            searchBox.setValue("");
            ClientTutorial.INSTANCE.onGlobalBalanceOpened();
        }

        @Override
        public void close() {
            super.close();
            contributionPopup.close();
            searchBox.setFocused(false);
        }

        public void markDirty() {
            dirty = true;
        }

        private void selectAll(boolean all) {
            if (all) getDisplayPages().forEach(p -> selectedPageIds.add(p.id));
            else selectedPageIds.clear();
            dirty = true;
        }

        private static String tr(String key) {
            return ClientDialog.text("gui.gtcalcboard." + key);
        }

        @Override
        public void renderModal(ClientDialog.ModalContext ctx) {
            w = Math.min(580, parent.width - 16);
            h = Math.min(320, parent.height - 16);
            if (dirty) {
                cachedSummary = CoreSolverSummary.Global.compute(getDisplayPages().stream().filter(p -> selectedPageIds.contains(p.id)).toList());
                dirty = false;
            }
            hoveredStack = null;
            super.renderModal(ctx);
            if (contributionPopup.visible) {
                contributionPopup.render(ctx.graphics(), ctx.screenWidth(), ctx.screenHeight(), ctx.mouseX(), ctx.mouseY());
            } else {
                renderTooltips(ctx);
            }
        }

        @Override
        protected void draw(Kit k, int x, int y) {
            k.frame(x, y, w, h, "∑ " + tr("global_balance.modal_title"));
            k.closeBox(x + w - 18, y + 3, this::close);
            k.box(x + 6, y + 26, w - 12, 26, Theme.CARD, Theme.LINE);

            int pX = x + 12, pY = y + 31;
            double gen = cachedSummary.totalGeneratedEUt(), drain = cachedSummary.totalConsumedEUt(), net = gen - drain;
            String powerText;
            int powerColor;
            if (Math.abs(net) < 0.001) {
                powerText = "⚡ " + tr("global_balance.power_balanced");
                powerColor = Theme.SELECTED;
            } else if (net > 0) {
                powerText = "⚡ +" + CoreUtil.Numbers.formatEUt(net) + " (" + tr("global_balance.power_surplus") + " ●)";
                powerColor = Theme.POWER;
            } else {
                powerText = "⚡ -" + CoreUtil.Numbers.formatEUt(-net) + " (" + tr("global_balance.power_deficit") + " ●)";
                powerColor = Theme.PROBLEM;
            }
            k.text(powerText, pX, pY, powerColor);
            int powerW = k.font.width(powerText);
            hoveredPower = k.hover(pX, pY, powerW, 12);
            k.text("(+" + CoreUtil.Numbers.formatCompactNumber(gen) + " / -" + CoreUtil.Numbers.formatCompactNumber(drain) + ")", pX + powerW + 6, pY + 1, Theme.MUTED);

            int machines = cachedSummary.totalMachineCount();
            String machStr = "▦ " + (machines >= 100_000 ? CoreUtil.Numbers.formatCompactNumber(machines) : String.format(Locale.ROOT, "%,d", machines)) + tr("machine_unit");
            int machW = k.font.width(machStr);
            int machX = x + w - 18 - machW;
            k.text(machStr, machX, pY, Theme.SELECTED);
            hoveredMachines = k.hover(machX, pY, machW, 12);
            k.textRight("(" + cachedSummary.selectedPages().size() + "/" + CoreStorage.getInstance().pageManager.getPages().size() + " "
                    + tr("global_balance.pages_selected") + ")", machX - 8, pY, Theme.MUTED);

            drawSidebar(k, x + 6, y + 56, h - 62);
            drawMain(k, x + SIDEBAR_WIDTH + 12, y + 56, w - SIDEBAR_WIDTH - 18, h - 62);
        }

        private void drawSidebar(Kit k, int x, int y, int h) {
            k.box(x, y, SIDEBAR_WIDTH, h, Theme.SLOT, Theme.SLOT_LINE);
            k.box(x, y, SIDEBAR_WIDTH, 16, Theme.BAR, Theme.SLOT_LINE);
            k.text(tr("global_balance.included_pages"), x + 6, y + 4, Theme.SELECTED);

            int btnY = y + h - 18, btnW = (SIDEBAR_WIDTH - 9) / 2;
            k.button(tr("global_balance.select_all"), x + 3, btnY, btnW, 15, () -> selectAll(true));
            k.button(tr("global_balance.deselect_all"), x + 6 + btnW, btnY, btnW, 15, () -> selectAll(false));

            List<CoreStoragePages.Page> pages = getDisplayPages();
            int listY = y + 18, rows = (btnY - 2 - listY) / PAGE_ROW_H;
            pageScroll = Math.max(0, Math.min(pages.size() - rows, pageScroll));
            for (int i = pageScroll; i < pages.size() && i < pageScroll + rows; i++) {
                CoreStoragePages.Page page = pages.get(i);
                String name = (i + 1) + ". " + page.name;
                if (k.font.width(name) > SIDEBAR_WIDTH - 30) name = k.font.plainSubstrByWidth(name, SIDEBAR_WIDTH - 34) + "..";
                k.checkbox(name, x + 3, listY + (i - pageScroll) * PAGE_ROW_H, SIDEBAR_WIDTH - 6, PAGE_ROW_H - 1, selectedPageIds.contains(page.id), () -> {
                    if (!selectedPageIds.remove(page.id)) selectedPageIds.add(page.id);
                    dirty = true;
                });
            }
        }

        private String[] tabLabels() {
            return new String[] {
                tr("addon_cat.all") + " (" + (cachedSummary.rawInputs().size() + cachedSummary.netOutputs().size() + cachedSummary.fullyBalanced().size()) + ")",
                tr("global_balance.tab_deficits") + " (" + cachedSummary.rawInputs().size() + ")",
                tr("global_balance.tab_surplus") + " (" + cachedSummary.netOutputs().size() + ")",
                tr("global_balance.tab_balanced") + " (" + cachedSummary.fullyBalanced().size() + ")"
            };
        }

        private void drawMain(Kit k, int x, int y, int w, int h) {
            k.box(x, y, w, h, Theme.SLOT, Theme.SLOT_LINE);
            String[] tabs = tabLabels();
            int tabX = x + 4;
            for (int i = 0; i < tabs.length; i++) {
                int tabW = k.font.width(tabs[i]) + 8, tab = i;
                k.tab(tabs[i], tabX, y + 3, tabW, 14, filterTab == i, () -> {
                    filterTab = tab;
                    itemScroll = 0;
                });
                tabX += tabW + 3;
            }
            searchBox.setX(x + w - 89);
            searchBox.setY(y + 3);
            searchBox.render(k.g, k.mouseX, k.mouseY, 0);

            int listY = y + 22, listH = h - 26, fit = listH / ITEM_ROW_H;
            List<BalanceRowItem> rows = buildDisplayRows();
            itemScroll = Math.max(0, Math.min(rows.size() - fit, itemScroll));
            if (rows.isEmpty()) k.text(tr("none"), x + 10, listY + 8, Theme.FAINT);
            for (int i = itemScroll; i < rows.size() && i < itemScroll + fit; i++) {
                drawItemRow(k, x + 3, listY + (i - itemScroll) * ITEM_ROW_H, w - 6, rows.get(i));
            }
            if (rows.size() > fit) {
                int thumbH = Math.max(14, listH * fit / rows.size());
                int thumbY = listY + (listH - thumbH) * itemScroll / (rows.size() - fit);
                k.g.fill(x + w - 4, thumbY, x + w - 2, thumbY + thumbH, Theme.MUTED);
            }
        }

        private List<BalanceRowItem> buildDisplayRows() {
            List<BalanceRowItem> items = new ArrayList<>();
            addRows(items, cachedSummary.rawInputs(), 0);
            addRows(items, cachedSummary.netOutputs(), 1);
            addRows(items, cachedSummary.fullyBalanced(), 2);
            return items;
        }

        private void addRows(List<BalanceRowItem> items, Map<CoreModelRecipe.Stack, Double> map, int status) {
            if (filterTab != 0 && filterTab != status + 1) return;
            String query = searchBox.getValue().trim().toLowerCase(Locale.ROOT);
            for (Map.Entry<CoreModelRecipe.Stack, Double> e : map.entrySet()) {
                CoreModelRecipe.Stack stack = e.getKey();
                if (!query.isEmpty() && !stack.getDisplayName().toLowerCase(Locale.ROOT).contains(query)) continue;
                if (status == 2) {
                    items.add(new BalanceRowItem(stack, 0.0, e.getValue(), e.getValue(), 2));
                } else {
                    double prod = findRate(cachedSummary.totalProduction(), stack);
                    double cons = findRate(cachedSummary.totalConsumption(), stack);
                    items.add(new BalanceRowItem(stack, status == 0 ? -e.getValue() : e.getValue(), prod, cons, status));
                }
            }
        }

        private void drawItemRow(Kit k, int x, int y, int w, BalanceRowItem item) {
            CoreModelRecipe.Stack stack = item.stack;
            if (k.row(x, y, w, ITEM_ROW_H - 1, false, () -> contributionPopup.open(stack, cachedSummary.getContributionsFor(stack), item.netRate))) {
                hoveredStack = stack;
                hoveredRate = item.netRate;
            }
            ClientRender.Ingredients.render(k.g, stack, x + 4, y + 1);

            int color = item.statusType == 0 ? Theme.PROBLEM : item.statusType == 1 ? Theme.POWER : Theme.INPUT;
            String tag = "[" + tr(item.statusType == 0 ? "tooltip.deficit" : item.statusType == 1 ? "tooltip.surplus" : "global_balance.balanced_tag") + " ●]";
            int tagX = x + w - 6 - k.font.width(tag);
            k.text(tag, tagX, y + 5, color);

            String rate = (item.netRate > 0.0001 ? "+" : "") + (stack.isStressUnit() ? ClientGuiFormat.formatRate(item.netRate, stack) : ClientGuiFormat.formatRate(item.netRate, stack.isFluid()));
            int rateX = tagX - 6 - k.font.width(rate);
            k.text(rate, rateX, y + 5, color);

            String flow = "(+" + CoreUtil.Numbers.formatCompactNumber(item.producedRate) + " -" + CoreUtil.Numbers.formatCompactNumber(item.consumedRate) + ")";
            int flowX = rateX - 6 - k.font.width(flow);
            k.text(flow, flowX, y + 5, Theme.MUTED);

            int maxNameW = Math.max(20, flowX - 6 - (x + 24));
            String name = stack.getDisplayName();
            if (k.font.width(name) > maxNameW) name = k.font.plainSubstrByWidth(name, maxNameW - 6) + "..";
            k.text(name, x + 24, y + 5, Theme.TEXT);
        }

        private void renderTooltips(ClientDialog.ModalContext ctx) {
            List<Component> tooltip = new ArrayList<>();
            if (hoveredPower) {
                tooltip.add(Component.literal("§6⚡ " + tr("global_balance.modal_title")));
                double netEUt = cachedSummary.totalGeneratedEUt() - cachedSummary.totalConsumedEUt();
                var tier = cachedSummary.highestVoltageTier();
                if (tier == null) tier = CoreModelTypes.Voltage.LV;
                double amps = Math.abs(netEUt) / (double) tier.voltage;
                tooltip.add(Component.literal(String.format(Locale.ROOT, "§a+Gen: §f%,.2f EU/t", cachedSummary.totalGeneratedEUt())));
                tooltip.add(Component.literal(String.format(Locale.ROOT, "§c-Drain: §f%,.2f EU/t", cachedSummary.totalConsumedEUt())));
                tooltip.add(Component.literal(String.format(Locale.ROOT, "§e= Net: §f%,.2f EU/t (%,.2fA %s)", netEUt, amps, tier.name)));
            } else if (hoveredMachines && !cachedSummary.machineBreakdown().isEmpty()) {
                tooltip.add(Component.literal("§6▦ " + tr("total_machines_breakdown")));
                cachedSummary.machineBreakdown().forEach((name, count) -> tooltip.add(Component.literal("§7• " + name + ": §f" + count + tr("machine_unit"))));
            } else if (hoveredStack != null) {
                tooltip.add(Component.literal(hoveredStack.getDisplayName()));
                tooltip.add(Component.literal("§7" + tr("global_balance.net_rate") + ": §f" + (hoveredRate > 0 ? "+" : "") + ClientGuiFormat.formatExactRate(hoveredRate, hoveredStack)));
                appendRecirculationBreakdown(tooltip, hoveredStack);
                tooltip.add(Component.literal("§8" + tr("global_balance.click_drilldown_hint")));
            } else {
                return;
            }
            ClientRenderTooltips.Board.renderComponentTooltip(ctx.graphics(), Minecraft.getInstance().font, tooltip, ctx.mouseX(), ctx.mouseY(), ctx.screenWidth(), ctx.screenHeight());
        }

        private void appendRecirculationBreakdown(List<Component> tooltip, CoreModelRecipe.Stack stack) {
            double internal = 0, total = 0;
            for (CoreStoragePages.Page page : getDisplayPages()) {
                CoreModelGraph graph = page.graph;
                if (!selectedPageIds.contains(page.id) || graph == null) continue;
                for (var meta : CoreSolverEfficiency.precomputeDampedLoopMetas(graph, null)) {
                    if (!meta.resource().matches(stack)) continue;
                    double sExt = meta.computeExternalSupply(graph, null, null);
                    double sSteady = meta.computeSteadyStateSupply(graph, null, null);
                    internal += Math.max(0.0, sSteady - sExt);
                    total += sSteady;
                }
            }
            if (internal > 0.0001) {
                tooltip.add(Component.literal("§7" + tr("tooltip.internal_recirculation") + ": §b" + ClientGuiFormat.formatExactRate(internal, stack)));
                tooltip.add(Component.literal("§7" + tr("tooltip.total_recirculation_throughput") + ": §a" + ClientGuiFormat.formatExactRate(total, stack)));
            }
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
            if (contributionPopup.visible) return contributionPopup.mouseClicked(mouseX, mouseY, button, screenWidth, screenHeight);
            return searchBox.mouseClicked(mouseX, mouseY, button) || super.mouseClicked(mouseX, mouseY, button);
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (contributionPopup.visible) return contributionPopup.mouseScrolled(mouseX, mouseY, delta, parent.width, parent.height);
            int step = (int) Math.signum(delta), listY = y() + 56, listH = h - 62;
            if (ClientDialog.inside(mouseX, mouseY, x() + 6, listY, SIDEBAR_WIDTH, listH)) {
                pageScroll = Math.max(0, pageScroll - step);
            } else if (ClientDialog.inside(mouseX, mouseY, x() + SIDEBAR_WIDTH + 12, listY, w - SIDEBAR_WIDTH - 18, listH)) {
                itemScroll = Math.max(0, itemScroll - step);
            } else {
                return false;
            }
            return true;
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (contributionPopup.visible) return contributionPopup.keyPressed(keyCode, scanCode, modifiers);
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) close();
            else if (searchBox.isFocused()) searchBox.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }

        @Override
        public boolean charTyped(char codePoint, int modifiers) {
            if (contributionPopup.visible) return true;
            return searchBox.isFocused() && searchBox.charTyped(codePoint, modifiers);
        }

        private static double findRate(Map<CoreModelRecipe.Stack, Double> map, CoreModelRecipe.Stack stack) {
            for (Map.Entry<CoreModelRecipe.Stack, Double> entry : map.entrySet()) {
                if (entry.getKey().equals(stack) || entry.getKey().matchesOrAlternative(stack) || stack.matchesOrAlternative(entry.getKey())) {
                    return entry.getValue();
                }
            }
            return 0.0;
        }
    }

    /**
     * Dialog for finite batch runs: how long a given amount of an input lasts (input mode),
     * or what it takes to make a given amount of an output (output mode).
     */
    public static class BatchRun extends ClientDialog.Popup {
        private static final int VISIBLE_CANDIDATE_COUNT = 3;
        private static final int ROW_HEIGHT = 18;
        private static final int TAB_W = 150;
        private static final int CHIP_W = 88;
        private static final int CHIP_H = 30;
        private static final int COL_W = (480 - 30) / 2;
        private static final int ROW_INPUT = 0, ROW_OUTPUT = 1, ROW_VOIDED = 2;

        private boolean isInputMode = true;
        private CoreModelRecipe.Stack selectedIngredient;
        private final EditBox amountEditBox = new EditBox(Minecraft.getInstance().font, 0, 0, 146, 18, Component.empty());
        private CoreSolverBatch.Result currentResult = CoreSolverBatch.Result.empty();

        private int candidateOffset = 0;
        /** First shown row of the inputs column [0] and outputs column [1]. */
        private final int[] scroll = new int[2];

        private CoreModelRecipe.Stack hoveredStack, hoveredCandidate;
        private double hoveredAmount;

        private record Row(CoreModelRecipe.Stack stack, double amount, int kind) {}

        public BatchRun(ClientGuiScreen parent) {
            super(parent, 480, 290);
            amountEditBox.setMaxLength(32);
            amountEditBox.setResponder(text -> recalculate());
        }

        public void open(CoreModelRecipe.Stack preselected, boolean isInput) {
            visible = true;
            isInputMode = isInput;
            resetScroll();

            List<CoreModelRecipe.Stack> candidates = getCandidates(getEffectiveSummary());
            CoreModelRecipe.Stack match = findMatchingStack(candidates, preselected);
            selectedIngredient = match != null ? match : preselected != null ? preselected : candidates.isEmpty() ? null : candidates.get(0);
            adjustCandidateOffsetToSelected(candidates);

            amountEditBox.setValue(getDefaultAmountString(selectedIngredient));
            amountEditBox.setFocused(true);
            recalculate();
        }

        @Override
        public boolean closesOnOutsideClick() {
            return true;
        }

        @Override
        public GuiEventListener getFocusedWidget() {
            return amountEditBox;
        }

        private static String tr(String key) {
            return ClientDialog.text("gui.gtcalcboard.dialog.batch_run." + key);
        }

        private void resetScroll() {
            candidateOffset = 0;
            scroll[0] = 0;
            scroll[1] = 0;
        }

        private String getDefaultAmountString(CoreModelRecipe.Stack stack) {
            if (stack == null) return "100";
            if (stack.isFluid()) {
                return stack.amount >= 1000.0 ? ClientGuiFormat.formatEditAmount(stack.amount, true) : "10000mB";
            }
            return stack.amount > 1.0 ? ClientGuiFormat.formatEditAmount(stack.amount, false) : "64";
        }

        private void recalculate() {
            CoreSolverSummary.Balance summary = getEffectiveSummary();
            if (summary == null || selectedIngredient == null) {
                currentResult = CoreSolverBatch.Result.empty();
                return;
            }
            double parsedAmount = ClientGuiFormat.parseBatchAmount(amountEditBox.getValue(), selectedIngredient.isFluid());
            currentResult = CoreSolverBatch.calculate(summary, selectedIngredient, parsedAmount, isInputMode);
        }

        private void switchMode(boolean inputMode) {
            if (isInputMode == inputMode) return;
            isInputMode = inputMode;
            resetScroll();

            List<CoreModelRecipe.Stack> candidates = getCandidates(getEffectiveSummary());
            if (findMatchingStack(candidates, selectedIngredient) == null) {
                selectedIngredient = candidates.isEmpty() ? null : candidates.get(0);
                amountEditBox.setValue(getDefaultAmountString(selectedIngredient));
            }
            adjustCandidateOffsetToSelected(candidates);
            recalculate();
        }

        private void selectCandidate(CoreModelRecipe.Stack stack) {
            if (stack.equals(selectedIngredient)) return;
            selectedIngredient = stack;
            amountEditBox.setValue(getDefaultAmountString(stack));
            recalculate();
        }

        @Override
        protected void draw(Kit k, int x, int y) {
            hoveredStack = null;
            hoveredCandidate = null;
            k.frame(x, y, w, h, "⏱ " + tr("title"));
            k.closeBox(x + w - 18, y + 3, this::close);
            k.tab("⬇ " + tr("tab_input"), x + 12, y + 26, TAB_W, 18, isInputMode, () -> switchMode(true));
            k.tab("⬆ " + tr("tab_output"), x + 18 + TAB_W, y + 26, TAB_W, 18, !isInputMode, () -> switchMode(false));

            CoreSolverSummary.Balance summary = getEffectiveSummary();
            drawCandidates(k, x + 12, y + 62, getCandidates(summary), summary);

            k.text(tr("amount_label"), x + 322, y + 48, Theme.MUTED);
            amountEditBox.setX(x + 322);
            amountEditBox.setY(y + 62);
            amountEditBox.render(k.g, k.mouseX, k.mouseY, 0);

            // Summary bar: duration on the left, energy and machine count on the right
            k.box(x + 12, y + 96, w - 24, 22, Theme.CARD, Theme.LINE);
            k.text(formatDurationDisplay(currentResult), x + 20, y + 103, Theme.TEXT);
            k.textRight(formatEnergyDisplay(currentResult), x + w - 20, y + 103, Theme.TEXT);

            k.text("« " + tr("required_inputs"), x + 12, y + 122, Theme.PROBLEM);
            k.text("» " + tr("produced_outputs"), x + 18 + COL_W, y + 122, Theme.POWER);
            for (int col = 0; col < 2; col++) {
                drawList(k, col, x + 12 + col * (COL_W + 6), y + 136, COL_W, h - 144);
            }
            renderTooltips(k, summary);
        }

        private void drawCandidates(Kit k, int areaX, int stripY, List<CoreModelRecipe.Stack> candidates, CoreSolverSummary.Balance summary) {
            k.text(tr("select_resource"), areaX, stripY - 14, Theme.MUTED);
            if (candidates.isEmpty()) {
                k.text(tr(isInputMode ? "no_inputs" : "no_outputs"), areaX + 4, stripY + 10, Theme.FAINT);
                return;
            }

            boolean paged = candidates.size() > VISIBLE_CANDIDATE_COUNT;
            int startX = areaX + (paged ? 16 : 0);
            if (paged) {
                k.button("◀", areaX, stripY, 12, CHIP_H, candidateOffset > 0 ? () -> candidateOffset-- : null);
                k.button("▶", startX + VISIBLE_CANDIDATE_COUNT * (CHIP_W + 4), stripY, 12, CHIP_H,
                        candidateOffset + VISIBLE_CANDIDATE_COUNT < candidates.size() ? () -> candidateOffset++ : null);
            }
            for (int i = candidateOffset; i < candidates.size() && i < candidateOffset + VISIBLE_CANDIDATE_COUNT; i++) {
                CoreModelRecipe.Stack c = candidates.get(i);
                int cx = startX + (i - candidateOffset) * (CHIP_W + 4);
                boolean selected = c.equals(selectedIngredient);
                if (k.tab("", cx, stripY, CHIP_W, CHIP_H, selected, () -> selectCandidate(c))) hoveredCandidate = c;
                ClientRender.Ingredients.render(k.g, c, cx + 4, stripY + 7);
                k.text(k.font.plainSubstrByWidth(c.getDisplayName(), CHIP_W - 24), cx + 22, stripY + 5, selected ? Theme.SELECTED : Theme.TEXT);
                k.text(k.font.plainSubstrByWidth(ClientGuiFormat.formatRate(rateOf(summary, c), c), CHIP_W - 24), cx + 22, stripY + 16, Theme.MUTED);
            }
        }

        private double rateOf(CoreSolverSummary.Balance summary, CoreModelRecipe.Stack stack) {
            return (isInputMode ? summary.rawInputs() : summary.netOutputs()).getOrDefault(stack, 0.0);
        }

        private String formatDurationDisplay(CoreSolverBatch.Result result) {
            String prefix = "⏱ " + tr("duration") + ": ";
            if (result.durationSeconds() <= 0.0) return prefix + "§70s";
            if (result.isInfinite()) return prefix + "§c" + tr("duration_infinite");
            String details = String.format(Locale.ROOT, "%.1fs / %,dt", result.durationSeconds(), result.durationTicks());
            return prefix + "§e" + ClientGuiFormat.formatETA(result.durationSeconds()) + " §7(" + details + ")";
        }

        private String formatEnergyDisplay(CoreSolverBatch.Result result) {
            StringBuilder sb = new StringBuilder();
            double eu = result.totalEnergyEU(), fe = result.totalEnergyFE(), su = result.totalEnergySU();
            appendEnergy(sb, eu, eu < 0, "§a⚡ +", "§e⚡ -", " EU  ");
            appendEnergy(sb, fe, fe > 0, "§a⚡ +", "§c⚡ -", " FE  ");
            appendEnergy(sb, su, su > 0, "§a⚙ +", "§c⚙ -", " SU·s  ");
            sb.append("§7▦ ").append(result.totalMachineCount()).append(ClientDialog.text("gui.gtcalcboard.machine_unit"));
            return sb.toString();
        }

        private static void appendEnergy(StringBuilder sb, double value, boolean gain, String gainPrefix, String lossPrefix, String unit) {
            if (Math.abs(value) > 0.01) {
                sb.append(gain ? gainPrefix : lossPrefix).append(CoreUtil.Numbers.formatCompactNumber(Math.abs(value))).append(unit);
            }
        }

        /** One breakdown column: required inputs (col 0) or produced and voided outputs (col 1). */
        private void drawList(Kit k, int col, int cx, int cy, int cw, int ch) {
            k.box(cx, cy, cw, ch, Theme.SLOT, Theme.SLOT_LINE);
            if (currentResult.isInfinite()) {
                k.text(tr("duration_infinite"), cx + 8, cy + 8, Theme.PROBLEM);
                return;
            }

            List<Row> rows = new ArrayList<>();
            if (col == 0) {
                currentResult.requiredInputs().forEach((s, a) -> rows.add(new Row(s, a, ROW_INPUT)));
            } else {
                currentResult.producedOutputs().forEach((s, a) -> rows.add(new Row(s, a, ROW_OUTPUT)));
                currentResult.voidedOutputs().forEach((s, a) -> rows.add(new Row(s, a, ROW_VOIDED)));
            }
            if (rows.isEmpty()) {
                k.text(tr(col == 0 ? "no_inputs" : "no_outputs"), cx + 8, cy + 8, Theme.FAINT);
                return;
            }

            int fit = (ch - 4) / ROW_HEIGHT;
            scroll[col] = Math.max(0, Math.min(rows.size() - fit, scroll[col]));
            for (int i = scroll[col]; i < rows.size() && i < scroll[col] + fit; i++) {
                drawRow(k, cx, cy + 2 + (i - scroll[col]) * ROW_HEIGHT, cw, rows.get(i));
            }
            if (rows.size() > fit) {
                int thumbH = Math.max(16, ch * fit / rows.size());
                int thumbY = cy + (ch - thumbH) * scroll[col] / (rows.size() - fit);
                k.g.fill(cx + cw - 4, thumbY, cx + cw - 1, thumbY + thumbH, Theme.MUTED);
            }
        }

        private void drawRow(Kit k, int rx, int ry, int rw, Row row) {
            CoreModelRecipe.Stack stack = row.stack();
            boolean voided = row.kind() == ROW_VOIDED;
            boolean isRef = !voided && selectedIngredient != null
                    && (stack.matchesOrAlternative(selectedIngredient) || selectedIngredient.matchesOrAlternative(stack));

            if (k.row(rx + 2, ry, rw - 4, ROW_HEIGHT - 2, isRef, null)) {
                hoveredStack = stack;
                hoveredAmount = row.amount();
            }
            ClientRender.Ingredients.render(k.g, stack, rx + 4, ry - 1);

            String amount = ClientGuiFormat.formatRecipeBatchAmount(row.amount(), stack);
            String amtStr = voided ? "\uD83D\uDDD1 " + amount : (row.kind() == ROW_INPUT ? "-" : "+") + amount;
            k.textRight(amtStr, rx + rw - 6, ry + 4, voided ? Theme.VOIDED : row.kind() == ROW_INPUT ? Theme.PROBLEM : Theme.POWER);
            String name = k.font.plainSubstrByWidth(stack.getDisplayName(), Math.max(20, rw - k.font.width(amtStr) - 32));
            k.text(name, rx + 24, ry + 4, voided ? Theme.MUTED : isRef ? Theme.SELECTED : Theme.TEXT);
        }

        private void renderTooltips(Kit k, CoreSolverSummary.Balance summary) {
            List<Component> tooltip = new ArrayList<>();
            if (hoveredStack != null) {
                tooltip.add(Component.literal(hoveredStack.getDisplayName()));
                String exact = ClientGuiFormat.formatExactBatchAmount(hoveredAmount, hoveredStack.isFluid());
                tooltip.add(Component.literal("§7" + ClientDialog.text("gui.gtcalcboard.amount") + " §f" + exact));
            } else if (hoveredCandidate != null) {
                tooltip.add(Component.literal(hoveredCandidate.getDisplayName()));
                String rate = ClientGuiFormat.formatExactRate(rateOf(summary, hoveredCandidate), hoveredCandidate);
                tooltip.add(Component.literal("§7" + ClientDialog.text("gui.gtcalcboard.summary.rate", rate)));
            } else {
                return;
            }
            ClientRenderTooltips.Board.renderComponentTooltip(k.g, k.font, tooltip, k.mouseX, k.mouseY);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            return amountEditBox.mouseClicked(mouseX, mouseY, button) || super.mouseClicked(mouseX, mouseY, button);
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            int x = x(), y = y(), step = (int) Math.signum(delta);
            for (int col = 0; col < 2; col++) {
                if (ClientDialog.inside(mouseX, mouseY, x + 12 + col * (COL_W + 6), y + 136, COL_W, h - 144)) {
                    scroll[col] = Math.max(0, scroll[col] - step);
                    return true;
                }
            }
            if (ClientDialog.inside(mouseX, mouseY, x + 12, y + 62, 306, 30)) {
                int maxOffset = Math.max(0, getCandidates(getEffectiveSummary()).size() - VISIBLE_CANDIDATE_COUNT);
                candidateOffset = Math.max(0, Math.min(maxOffset, candidateOffset - step));
            }
            return true;
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }
            return !amountEditBox.isFocused() || amountEditBox.keyPressed(keyCode, scanCode, modifiers);
        }

        @Override
        public boolean charTyped(char codePoint, int modifiers) {
            return amountEditBox.isFocused() && amountEditBox.charTyped(codePoint, modifiers);
        }

        private CoreSolverSummary.Balance getEffectiveSummary() {
            CoreSolverSummary.Balance cached = parent.cachedSummary;
            if (cached != null) return cached;
            return parent.getGraph() != null ? CoreSolverSummary.computeSummary(parent.getGraph()) : null;
        }

        private List<CoreModelRecipe.Stack> getCandidates(CoreSolverSummary.Balance summary) {
            if (summary == null) return List.of();
            return new ArrayList<>((isInputMode ? summary.rawInputs() : summary.netOutputs()).keySet());
        }

        private CoreModelRecipe.Stack findMatchingStack(List<CoreModelRecipe.Stack> candidates, CoreModelRecipe.Stack target) {
            if (target == null) return null;
            for (CoreModelRecipe.Stack c : candidates) {
                if (c.equals(target) || c.matchesOrAlternative(target) || target.matchesOrAlternative(c)) return c;
            }
            return null;
        }

        private void adjustCandidateOffsetToSelected(List<CoreModelRecipe.Stack> candidates) {
            if (selectedIngredient == null) return;
            for (int i = 0; i < candidates.size(); i++) {
                if (candidates.get(i).equals(selectedIngredient) || candidates.get(i).matchesOrAlternative(selectedIngredient)) {
                    if (i < candidateOffset) {
                        candidateOffset = i;
                    } else if (i >= candidateOffset + VISIBLE_CANDIDATE_COUNT) {
                        candidateOffset = Math.max(0, i - VISIBLE_CANDIDATE_COUNT + 1);
                    }
                    return;
                }
            }
        }
    }

    /**
     * Lists what auto-connect would wire, by resource, so common ones (water, oxygen, steam) can be left out before wiring.
     */
    public static class AutoConnect extends ClientDialog.Popup {
        private static final int ROW_H = 22;
        private final List<ResourceEntry> entries = new ArrayList<>();
        /** First shown row. */
        private int scroll;

        private static class ResourceEntry {
            final CoreModelRecipe.Stack stack;
            int wires;
            boolean selected = true;

            ResourceEntry(CoreModelRecipe.Stack stack) {
                this.stack = stack;
            }
        }

        public AutoConnect(ClientGuiScreen parent) {
            super(parent, 360, 280);
        }

        public void open() {
            CoreModelGraph graph = parent.getGraph();
            List<ResourceEntry> candidates = graph == null ? List.of() : scanCandidates(graph);
            if (candidates.isEmpty()) {
                ClientGuiWidgets.Notice.show(Component.literal("§c✖ ").append(Component.translatable("gui.gtcalcboard.dialog.auto_connect.no_connections")));
                return;
            }
            entries.clear();
            entries.addAll(candidates);
            scroll = 0;
            visible = true;
        }

        @Override
        public void close() {
            super.close();
            entries.clear();
        }

        private static List<ResourceEntry> scanCandidates(CoreModelGraph graph) {
            Map<ResourceLocation, ResourceEntry> byId = new LinkedHashMap<>();
            for (CoreModelNode from : graph.getNodes()) {
                for (int outIdx = 0; outIdx < from.outputs.size(); outIdx++) {
                    CoreModelRecipe.Stack out = from.outputs.get(outIdx);
                    boolean fromFeedsReroute = !from.isJunction() && isOutputFeedingReroute(graph, from.id, outIdx);
                    for (CoreModelNode to : graph.getNodes()) {
                        if (from == to || (fromFeedsReroute && !to.isJunction())) continue;
                        for (int inIdx = 0; inIdx < to.inputs.size(); inIdx++) {
                            CoreModelRecipe.Stack in = to.inputs.get(inIdx);
                            if (!canConnectPort(graph, from, out, to, inIdx, in) || isPortConnected(graph, from.id, outIdx, to.id, inIdx)) continue;
                            if (!from.isJunction() && !to.isJunction()) {
                                CoreModelNode feedingReroute = findFeedingRerouteNode(graph, to.id, inIdx);
                                if (feedingReroute != null && isPortConnected(graph, from.id, outIdx, feedingReroute.id, 0)) continue;
                            }
                            ResourceLocation key = out.id != null ? out.id : in.id;
                            if (key != null) byId.computeIfAbsent(key, k -> new ResourceEntry(out.copy())).wires++;
                        }
                    }
                }
            }
            List<ResourceEntry> list = new ArrayList<>(byId.values());
            list.sort(Comparator.<ResourceEntry>comparingInt(e -> -e.wires)
                    .thenComparing(e -> e.stack.getDisplayName(), String.CASE_INSENSITIVE_ORDER));
            return list;
        }

        /** True if the output already reaches that input, directly or through reroute nodes. */
        private static boolean isPortConnected(CoreModelGraph graph, String fromNodeId, int outIdx, String toNodeId, int inIdx) {
            if (fromNodeId.equals(toNodeId)) return true;
            Set<String> visited = new HashSet<>();
            Queue<String> queue = new ArrayDeque<>();
            String current = null; // null: the starting output port itself
            do {
                for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                    boolean fromHere = current == null
                            ? edge.fromNodeId().equals(fromNodeId) && edge.outputIndex() == outIdx
                            : edge.fromNodeId().equals(current);
                    if (!fromHere) continue;
                    if (edge.toNodeId().equals(toNodeId) && edge.inputIndex() == inIdx) return true;
                    if (isReroute(graph, edge.toNodeId()) && visited.add(edge.toNodeId())) queue.add(edge.toNodeId());
                }
            } while ((current = queue.poll()) != null);
            return false;
        }

        private static boolean isReroute(CoreModelGraph graph, String nodeId) {
            CoreModelNode node = graph.findNodeById(nodeId);
            return node != null && node.isJunction();
        }

        private static boolean isOutputFeedingReroute(CoreModelGraph graph, String fromNodeId, int outIdx) {
            return graph.getConnections().stream().anyMatch(e -> e.fromNodeId().equals(fromNodeId) && e.outputIndex() == outIdx && isReroute(graph, e.toNodeId()));
        }

        private static CoreModelNode findFeedingRerouteNode(CoreModelGraph graph, String toNodeId, int inIdx) {
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                if (edge.toNodeId().equals(toNodeId) && edge.inputIndex() == inIdx && isReroute(graph, edge.fromNodeId())) {
                    return graph.findNodeById(edge.fromNodeId());
                }
            }
            return null;
        }

        private static boolean isReachable(CoreModelGraph graph, String startNodeId, String targetNodeId) {
            if (startNodeId.equals(targetNodeId)) return true;
            Set<String> visited = new HashSet<>(Set.of(startNodeId));
            Queue<String> queue = new ArrayDeque<>(visited);
            while (!queue.isEmpty()) {
                String curr = queue.poll();
                for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                    if (!edge.fromNodeId().equals(curr)) continue;
                    if (edge.toNodeId().equals(targetNodeId)) return true;
                    if (visited.add(edge.toNodeId())) queue.add(edge.toNodeId());
                }
            }
            return false;
        }

        private static boolean canConnectPort(CoreModelGraph graph, CoreModelNode from, CoreModelRecipe.Stack out, CoreModelNode to, int inIdx, CoreModelRecipe.Stack in) {
            if (out.equals(in) || Objects.equals(out.id, in.id)) return true;
            boolean inputFed = graph.getConnections().stream().anyMatch(e -> e.toNodeId().equals(to.id) && e.inputIndex() == inIdx);
            return !inputFed && in.matchesOrAlternative(out) && !isReachable(graph, to.id, from.id);
        }

        private static String tr(String key, Object... args) {
            return ClientDialog.text("gui.gtcalcboard.dialog.auto_connect." + key, args);
        }

        private int getSelectedWireCount() {
            return entries.stream().filter(e -> e.selected).mapToInt(e -> e.wires).sum();
        }

        private void selectAll(boolean selected) {
            for (ResourceEntry e : entries) e.selected = selected;
        }

        @Override
        public void renderModal(ClientDialog.ModalContext ctx) {
            w = Math.min(360, parent.width - 24);
            h = Math.min(280, parent.height - 32);
            super.renderModal(ctx);
        }

        @Override
        protected void draw(Kit k, int x, int y) {
            k.frame(x, y, w, h, "↔ " + tr("title"));
            k.closeBox(x + w - 18, y + 3, this::close);

            int subY = y + 28;
            k.text(tr("desc"), x + 10, subY + 2, Theme.MUTED);
            k.button(tr("select_all"), x + w - 170, subY, 74, 14, () -> selectAll(true));
            k.button(tr("deselect_all"), x + w - 92, subY, 82, 14, () -> selectAll(false));

            int listX = x + 8, listY = subY + 18, listW = w - 16, listH = h - 80, fit = (listH - 4) / ROW_H;
            k.box(listX, listY, listW, listH, Theme.SLOT, Theme.SLOT_LINE);
            scroll = Math.max(0, Math.min(entries.size() - fit, scroll));
            for (int i = scroll; i < entries.size() && i < scroll + fit; i++) {
                ResourceEntry entry = entries.get(i);
                int rowX = listX + 2, rowY = listY + 2 + (i - scroll) * ROW_H, rowW = listW - 10;
                k.row(rowX, rowY, rowW, ROW_H - 2, false, null);
                k.checkbox("", rowX, rowY, rowW, ROW_H - 2, entry.selected, () -> entry.selected ^= true);
                ClientRender.Ingredients.render(k.g, entry.stack, rowX + 22, rowY + 1);

                String name = entry.stack.getDisplayName();
                if (k.font.width(name) > listW - 100) name = k.font.plainSubstrByWidth(name, listW - 108) + "...";
                k.text(name, rowX + 42, rowY + 5, entry.selected ? Theme.TEXT : Theme.FAINT);

                String wireTxt = tr("wire_count", String.valueOf(entry.wires));
                int badgeW = k.font.width(wireTxt) + 6;
                int badgeX = listX + listW - 12 - badgeW;
                k.box(badgeX, rowY + 3, badgeW, 12, Theme.CARD, entry.selected ? Theme.INPUT : Theme.CARD_LINE);
                k.text(wireTxt, badgeX + 3, rowY + 5, entry.selected ? Theme.INPUT : Theme.FAINT);
            }
            if (entries.size() > fit) {
                int thumbH = Math.max(16, listH * fit / entries.size());
                int thumbY = listY + (listH - thumbH) * scroll / (entries.size() - fit);
                k.g.fill(listX + listW - 5, thumbY, listX + listW - 2, thumbY + thumbH, Theme.MUTED);
            }

            int bottomY = y + h - 28;
            k.button(tr("cancel"), x + 10, bottomY, 80, 20, this::close);
            int wires = getSelectedWireCount();
            k.button("⚡ " + tr("connect_count", String.valueOf(wires)), x + 96, bottomY, w - 106, 20,
                    wires > 0 ? Kit.Style.PRIMARY : Kit.Style.NORMAL, wires > 0 ? this::executeConnect : null);
        }

        @Override
        public boolean closesOnOutsideClick() {
            return true;
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (!ClientDialog.inside(mouseX, mouseY, x(), y(), w, h)) return false;
            scroll = Math.max(0, scroll - (int) Math.signum(delta));
            return true;
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) close();
            else if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && getSelectedWireCount() > 0) executeConnect();
            return true;
        }

        private void executeConnect() {
            Set<ResourceLocation> allowedIds = new HashSet<>();
            for (ResourceEntry e : entries) {
                if (e.selected && e.stack.id != null) allowedIds.add(e.stack.id);
            }
            close();
            ClientGuiActions.Toolbar.performAutoConnectWithFilter(parent, allowedIds);
        }
    }
}
