package com.gtceu.calcboard;

import com.gtceu.calcboard.ClientDialog.Kit;
import com.gtceu.calcboard.ClientGui.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Dialog for finite batch runs: how long a given amount of an input lasts (input mode),
 * or what it takes to make a given amount of an output (output mode).
 */
public class ClientDialogBatchRun extends ClientDialog.Popup {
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

    public ClientDialogBatchRun(ClientGuiScreen parent) {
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
