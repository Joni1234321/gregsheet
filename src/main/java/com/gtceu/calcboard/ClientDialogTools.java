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
import java.util.*;

/** The smaller tool pop-ups: Settings, Batch Run and the Auto Connect filter. */
public final class ClientDialogTools {

    /**
     * Settings dialog: a sidebar of tabs for HUD, units, Balance, presets and the web dashboard.
     */
    public static class Settings extends ClientDialog.Popup {
        private static final int SIDEBAR_WIDTH = 125;
        private static final int HEADER_H = 20;
        private static final int TAB_BTN_H = 24;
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

        /** One "label ........ [value]" button that cycles a setting. */
        private record Cycle(String labelKey, Supplier<String> text, Runnable action) {}

        private SettingsTab activeTab = SettingsTab.HUD;
        private final ClientDialog.Scroll presetScroll = new ClientDialog.Scroll();
        private final EditBox maxScaleInput = ClientGuiDock.newField(Component.empty(), 4);

        private final List<Check> hudChecks = List.of(
                check("addon_catalog_list_view", CoreStorage::isAddonCatalogListView, CoreStorage::setAddonCatalogListView),
                new Check(() -> tr("show_pulse_anim") + ": " + bm().getWireAnimationMode().getDisplayName(),
                        () -> bm().isShowWirePulseAnimation(), () -> bm().cycleWireAnimationMode()),
                check("collapse_summary", CoreStorage::isSummaryOverlayCollapsed, CoreStorage::setSummaryOverlayCollapsed),
                check("straight_wires", CoreStorage::isStraightWires, CoreStorage::setStraightWires),
                check("grid_snap", CoreStorage::isGridSnapEnabled, CoreStorage::setGridSnapEnabled),
                check("show_debug_info", CoreStorage::isShowDebugInfo, CoreStorage::setShowDebugInfo));

        private final Cycle[] cycles = {
                new Cycle("time_unit_label", () -> bm().getTimeUnit().suffix + " (" + ClientDialog.text(bm().getTimeUnit().translationKey) + ")",
                        () -> ClientGuiFormat.setActiveTimeUnit(bm().cycleTimeUnit())),
                new Cycle("fluid_unit_label", () -> bm().getFluidUnitMode().label + " (" + ClientDialog.text(bm().getFluidUnitMode().translationKey) + ")",
                        () -> ClientGuiFormat.setActiveFluidUnitMode(bm().cycleFluidUnitMode())),
                new Cycle("power_unit_label", () -> bm().getPowerDisplayMode().label, () -> bm().cyclePowerDisplayMode())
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
            maxScaleInput.setFilter(s -> s.matches("\\d*"));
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
            maxScaleInput.setFocused(false);
        }

        private static CoreStorage bm() {
            return CoreStorage.getInstance();
        }

        private static String tr(String key, Object... args) {
            return ClientDialog.text("gui.gtcalcboard.settings." + key, args);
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
            fitSize(510, 275);
            super.renderModal(ctx);
        }

        @Override
        protected void draw(Kit k, int x, int y) {
            frame(k, x, y, tr("title"));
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
            k.text(tr("hud_desc"), x, y, Theme.MUTED);
            k.text(tr("gui_scale_label"), x, y + 25, Theme.TEXT);
            k.button(bm().getBoardGuiScale().getDisplayName(), x + w - 124, y + 20, 120, 20, () -> {
                bm().cycleBoardGuiScale();
                changed();
                parent.onGuiScaleChanged();
            });
            drawChecks(k, hudChecks, x, y + 46, w);
        }

        /** Measurement units, rate display and game pause (singleplayer only). */
        private void drawUnits(Kit k, int x, int y, int w) {
            k.text(tr("units_desc"), x, y, Theme.MUTED);
            for (int i = 0; i < cycles.length; i++) {
                k.text(tr(cycles[i].labelKey()), x, y + 25 + i * 26, Theme.TEXT);
                k.button(cycles[i].text().get(), x + w - 154, y + 20 + i * 26, 150, 20, changes(cycles[i].action()));
            }
            drawChecks(k, Minecraft.getInstance().hasSingleplayerServer() ? List.of(preserveUnits, pause) : List.of(preserveUnits), x, y + 98, w);
        }

        /** Balance preferences, harmonize limits and tolerances. */
        private void drawRatio(Kit k, int x, int y, int w) {
            CoreStorage bm = bm();
            int btnX = x + w - 154;
            k.text(tr("ratio_desc"), x, y, Theme.MUTED);

            k.text(tr("auto_ratio_default_mode"), x, y + 18, Theme.TEXT);
            String mode = tr(bm.isAutoRatioFractionalDefault() ? "auto_ratio_mode_fractional" : "auto_ratio_mode_integer");
            k.button(mode, btnX, y + 14, 150, 18, changes(() -> bm.setAutoRatioFractionalDefault(!bm.isAutoRatioFractionalDefault())));
            k.checkbox(tr("preserve_fractional_anchor"), x, y + 36, w, 18, bm.isPreserveFractionalAnchor(),
                    changes(() -> bm.setPreserveFractionalAnchor(!bm.isPreserveFractionalAnchor())));

            k.text(tr("max_harmonize_scale_label"), x, y + 60, Theme.TEXT);
            k.button("-", x + w - 84, y + 56, 16, 16, () -> setScale(Math.max(1, bm.getMaxHarmonizeScale() - 1)));
            k.input(maxScaleInput, x + w - 66, y + 56, 44, 16);
            k.button("+", x + w - 20, y + 56, 16, 16, () -> setScale(Math.min(256, bm.getMaxHarmonizeScale() + 1)));
            for (int i = 0; i < SCALE_PRESETS.length; i++) {
                int scale = SCALE_PRESETS[i];
                k.tab(scale + "x", x + w - 190 + i * 31, y + 76, 28, 14, scale == bm.getMaxHarmonizeScale(), () -> setScale(scale));
            }

            k.text(tr("surplus_tolerance_label"), x, y + 100, Theme.TEXT);
            double tol = bm.getHarmonizeSurplusTolerance();
            String tolText = String.format(Locale.ROOT, "%.0f%% (%s)", tol * 100.0, tr(tol <= 0.0001 ? "exact_match_only" : "tolerance_allowed"));
            k.button(tolText, btnX, y + 96, 150, 18, changes(bm::cycleHarmonizeSurplusTolerance));

            int hintY = y + 118;
            k.box(x, hintY, w - 4, 52, Theme.CARD, Theme.LINE);
            k.text(tr("ratio_hint_title"), x + 8, hintY + 5, Theme.TEXT);
            for (int i = 1; i <= 3; i++) k.text(tr("ratio_hint_line" + i), x + 8, hintY + 6 + i * 12, Theme.MUTED);
        }

        private void setScale(int value) {
            bm().setMaxHarmonizeScale(value);
            maxScaleInput.setValue(String.valueOf(value));
            changed();
        }

        /** Machine category default presets: browse and clear. */
        private void drawPresets(Kit k, int x, int y, int w, int h) {
            k.text(tr("presets_desc"), x, y, Theme.MUTED);
            var presets = CoreModelTypes.Presets.INSTANCE.getAllPresets();
            if (presets.isEmpty()) {
                k.text(tr("no_presets"), x + 4, y + 28, Theme.MUTED);
                k.text(tr("no_presets_hint"), x + 4, y + 42, Theme.FAINT);
                return;
            }
            k.button(tr("clear_all_presets"), x + w - 68, y - 2, 64, 16, Kit.Style.DANGER, changes(CoreModelTypes.Presets.INSTANCE::clearAll));
            k.list(presetScroll, List.copyOf(presets.entrySet()), x, y + 18, w - 4, h - 18, 24,
                    (entry, i, rx, ry, rw) -> drawPresetRow(k, rx, ry, rw, entry.getKey(), entry.getValue()));
        }

        private void drawPresetRow(Kit k, int x, int y, int w, ResourceLocation catId, CoreModelTypes.Presets.Preset preset) {
            k.row(x, y, w, 24, false, null);
            var item = preset.machineIcon == null ? null : ForgeRegistries.ITEMS.getValue(preset.machineIcon);
            if (item != null) k.g.renderItem(new ItemStack(item), x + 4, y + 4);
            k.text(k.fit(catId.toString(), 124), x + 26, y + 8, Theme.TEXT);

            List<String> parts = new ArrayList<>();
            if (preset.isMultiblock) parts.add(ClientDialog.text("gui.gtcalcboard.multiblock_badge"));
            if (preset.targetTier != null) parts.add(preset.targetTier.name);
            if (preset.parallel > 1) parts.add(ClientDialog.text("gui.gtcalcboard.parallel", preset.parallel));
            if (!preset.addons.isEmpty()) parts.add(tr("preset_addons", preset.addons.size()));
            k.text(k.fit(String.join(", ", parts), w - 186), x + 156, y + 8, Theme.MUTED);
            k.button("✕", x + w - 24, y + 3, 20, 18, Kit.Style.DANGER, changes(() -> CoreModelTypes.Presets.INSTANCE.removePreset(catId)));
        }

        /** Turns the local web dashboard on and off. */
        private void drawWeb(Kit k, int x, int y, int w) {
            k.text(tr("web_server_section"), x, y, Theme.MUTED);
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
        public boolean closesOnOutsideClick() {
            return true;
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
        private final EditBox amountEditBox = ClientGuiDock.newField(Component.empty(), 32);
        private CoreSolverBatch.Result currentResult = CoreSolverBatch.Result.empty();

        private int candidateOffset = 0;
        /** The inputs column and the outputs column. */
        private final ClientDialog.Scroll[] scroll = {new ClientDialog.Scroll(), new ClientDialog.Scroll()};

        private record Row(CoreModelRecipe.Stack stack, double amount, int kind) {}

        public BatchRun(ClientGuiScreen parent) {
            super(parent, 480, 290);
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

        private static String tr(String key) {
            return ClientDialog.text("gui.gtcalcboard.dialog.batch_run." + key);
        }

        private void resetScroll() {
            candidateOffset = 0;
            for (var s : scroll) s.toTop();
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
            frame(k, x, y, tr("title"));
            k.tab(tr("tab_input"), x + 12, y + 26, TAB_W, 18, isInputMode, () -> switchMode(true));
            k.tab(tr("tab_output"), x + 18 + TAB_W, y + 26, TAB_W, 18, !isInputMode, () -> switchMode(false));

            CoreSolverSummary.Balance summary = getEffectiveSummary();
            drawCandidates(k, x + 12, y + 62, getCandidates(summary), summary);

            k.text(tr("amount_label"), x + 322, y + 48, Theme.MUTED);
            k.input(amountEditBox, x + 322, y + 62, 146, 18);

            // Summary bar: duration on the left, energy and machine count on the right
            k.box(x + 12, y + 96, w - 24, 22, Theme.CARD, Theme.LINE);
            drawDuration(k, x + 20, y + 103);
            drawEnergy(k, x + w - 20, y + 103);

            k.text(tr("required_inputs"), x + 12, y + 122, Theme.MUTED);
            k.text(tr("produced_outputs"), x + 18 + COL_W, y + 122, Theme.MUTED);
            for (int col = 0; col < 2; col++) {
                drawList(k, col, x + 12 + col * (COL_W + 6), y + 136, COL_W, h - 144);
            }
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
                if (k.tab("", cx, stripY, CHIP_W, CHIP_H, selected, () -> selectCandidate(c))) {
                    k.tooltip = List.of(Component.literal(c.getDisplayName()),
                            ClientDialog.line(ClientDialog.text("gui.gtcalcboard.summary.rate", ClientGuiFormat.formatExactRate(rateOf(summary, c), c)), Theme.MUTED));
                }
                ClientRender.Ingredients.render(k.g, c, cx + 4, stripY + 7);
                k.text(k.font.plainSubstrByWidth(c.getDisplayName(), CHIP_W - 24), cx + 22, stripY + 5, selected ? Theme.SELECTED : Theme.TEXT);
                k.text(k.font.plainSubstrByWidth(ClientGuiFormat.formatRate(rateOf(summary, c), c), CHIP_W - 24), cx + 22, stripY + 16, Theme.MUTED);
            }
        }

        private double rateOf(CoreSolverSummary.Balance summary, CoreModelRecipe.Stack stack) {
            return (isInputMode ? summary.rawInputs() : summary.netOutputs()).getOrDefault(stack, 0.0);
        }

        private void drawDuration(Kit k, int x, int y) {
            double seconds = currentResult.durationSeconds();
            int end = k.text(tr("duration") + ": ", x, y, Theme.MUTED);
            if (seconds <= 0.0) {
                k.text("0s", end, y, Theme.MUTED);
            } else if (currentResult.isInfinite()) {
                k.text(tr("duration_infinite"), end, y, Theme.PROBLEM);
            } else {
                end = k.text(ClientGuiFormat.formatETA(seconds), end, y, Theme.TEXT);
                k.text(String.format(Locale.ROOT, "(%.1fs / %,dt)", seconds, currentResult.durationTicks()), end + 6, y, Theme.FAINT);
            }
        }

        /** Machine count and energy, from the right. A positive EU value is a drain; FE and SU are the other way round. */
        private void drawEnergy(Kit k, int right, int y) {
            String machines = ClientDialog.text("gui.gtcalcboard.summary.machines") + ": " + currentResult.totalMachineCount();
            right = k.textRight(machines, right, y, Theme.MUTED);
            right = drawEnergy(k, currentResult.totalEnergySU(), " SU·s", right, y);
            right = drawEnergy(k, currentResult.totalEnergyFE(), " FE", right, y);
            drawEnergy(k, -currentResult.totalEnergyEU(), " EU", right, y);
        }

        private static int drawEnergy(Kit k, double made, String unit, int right, int y) {
            if (Math.abs(made) <= 0.01) return right;
            String s = (made > 0 ? "+" : "-") + CoreUtil.Numbers.formatCompactNumber(Math.abs(made)) + unit;
            return k.textRight(s, right - 10, y, made > 0 ? Theme.POWER : Theme.OUTPUT);
        }

        /** One breakdown column: required inputs (col 0) or produced and voided outputs (col 1). */
        private void drawList(Kit k, int col, int cx, int cy, int cw, int ch) {
            List<Row> rows = new ArrayList<>();
            if (currentResult.isInfinite()) {
                // Nothing to list: the bar above says the rate is zero.
            } else if (col == 0) {
                currentResult.requiredInputs().forEach((s, a) -> rows.add(new Row(s, a, ROW_INPUT)));
            } else {
                currentResult.producedOutputs().forEach((s, a) -> rows.add(new Row(s, a, ROW_OUTPUT)));
                currentResult.voidedOutputs().forEach((s, a) -> rows.add(new Row(s, a, ROW_VOIDED)));
            }
            k.list(scroll[col], rows, cx, cy, cw, ch, ROW_HEIGHT, (row, i, rx, ry, rw) -> drawRow(k, rx, ry, rw, row));
            if (rows.isEmpty()) k.text(tr(currentResult.isInfinite() ? "duration_infinite" : col == 0 ? "no_inputs" : "no_outputs"), cx + 8, cy + 8, Theme.FAINT);
        }

        private void drawRow(Kit k, int x, int y, int w, Row row) {
            CoreModelRecipe.Stack stack = row.stack();
            boolean voided = row.kind() == ROW_VOIDED;
            boolean isRef = !voided && selectedIngredient != null
                    && (stack.matchesOrAlternative(selectedIngredient) || selectedIngredient.matchesOrAlternative(stack));

            if (k.row(x, y, w, ROW_HEIGHT, isRef, null)) {
                k.tooltip = List.of(Component.literal(stack.getDisplayName()),
                        ClientDialog.line(ClientDialog.text("gui.gtcalcboard.amount") + " " + ClientGuiFormat.formatExactBatchAmount(row.amount(), stack.isFluid()), Theme.MUTED));
            }
            ClientRender.Ingredients.render(k.g, stack, x + 4, y + 1);
            String amount = (voided ? "" : row.kind() == ROW_INPUT ? "-" : "+") + ClientGuiFormat.formatRecipeBatchAmount(row.amount(), stack);
            int amountX = k.textRight(amount, x + w - 5, y + 5, voided ? Theme.VOIDED : row.kind() == ROW_INPUT ? Theme.PROBLEM : Theme.POWER);
            k.text(k.fit(stack.getDisplayName(), amountX - x - 30), x + 24, y + 5, voided ? Theme.MUTED : isRef ? Theme.SELECTED : Theme.TEXT);
        }

        /** The wheel over the item chips pages through them. */
        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (ClientDialog.inside(mouseX, mouseY, x() + 12, y() + 62, 306, 30)) {
                int maxOffset = Math.max(0, getCandidates(getEffectiveSummary()).size() - VISIBLE_CANDIDATE_COUNT);
                candidateOffset = Math.max(0, Math.min(maxOffset, candidateOffset - (int) Math.signum(delta)));
            }
            return super.mouseScrolled(mouseX, mouseY, delta);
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
        private static final int ROW_H = 20;
        private List<ResourceEntry> entries = List.of();
        private final ClientDialog.Scroll scroll = new ClientDialog.Scroll();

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
                ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.dialog.auto_connect.no_connections"));
                return;
            }
            entries = candidates;
            scroll.toTop();
            visible = true;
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
            fitSize(360, 280);
            super.renderModal(ctx);
        }

        @Override
        protected void draw(Kit k, int x, int y) {
            frame(k, x, y, tr("title"));
            k.text(tr("desc"), x + 10, y + 30, Theme.MUTED);
            k.button(tr("select_all"), x + w - 170, y + 26, 74, 16, () -> selectAll(true));
            k.button(tr("deselect_all"), x + w - 92, y + 26, 82, 16, () -> selectAll(false));
            k.list(scroll, entries, x + 10, y + 46, w - 20, h - 80, ROW_H, (entry, i, rx, ry, rw) -> {
                k.row(rx, ry, rw, ROW_H, false, null);
                k.checkbox("", rx, ry, rw, ROW_H, entry.selected, () -> entry.selected ^= true);
                ClientRender.Ingredients.render(k.g, entry.stack, rx + 22, ry + 2);
                int wiresX = k.textRight(tr("wire_count", entry.wires), rx + rw - 6, ry + 6, entry.selected ? Theme.MUTED : Theme.FAINT);
                k.text(k.fit(entry.stack.getDisplayName(), wiresX - rx - 50), rx + 42, ry + 6, entry.selected ? Theme.TEXT : Theme.FAINT);
            });
            int wires = getSelectedWireCount();
            k.button(ClientDialog.text("gui.gtcalcboard.cancel"), x + 10, y + h - 28, 80, 20, this::close);
            k.button(tr("connect_count", wires), x + 96, y + h - 28, w - 106, 20, Kit.Style.PRIMARY, wires > 0 ? this::executeConnect : null);
        }

        @Override
        public boolean closesOnOutsideClick() {
            return true;
        }

        @Override
        protected void enter() {
            if (getSelectedWireCount() > 0) executeConnect();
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
