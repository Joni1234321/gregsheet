package com.gtceu.calcboard;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Dialog for finite batch runs: how long a given amount of an input lasts (input mode),
 * or what it takes to make a given amount of an output (output mode).
 */
public class ClientDialogBatchRun implements ClientDialog.Modal {

    private static final int DIALOG_WIDTH = 480;
    private static final int DIALOG_HEIGHT = 290;
    private static final int VISIBLE_CANDIDATE_COUNT = 3;
    private static final int ROW_HEIGHT = 18;
    private static final int TAB_W = 150;
    private static final int CHIP_W = 88;
    private static final int CHIP_H = 30;
    private static final int COL_W = (DIALOG_WIDTH - 30) / 2;
    private static final int ROW_INPUT = 0, ROW_OUTPUT = 1, ROW_VOIDED = 2;

    private final ClientGuiScreen parent;
    private boolean visible = false;
    private boolean isInputMode = true;

    private CoreModelRecipe.Stack selectedIngredient = null;
    private EditBox amountEditBox;
    private CoreSolverBatch.Result currentResult = CoreSolverBatch.Result.empty();

    private int candidateOffset = 0;
    /** Scroll position and limit of the inputs column [0] and outputs column [1]. */
    private final double[] scrollY = new double[2];
    private final double[] maxScrollY = new double[2];

    private CoreModelRecipe.Stack hoveredStack = null;
    private double hoveredAmount = 0.0;
    private CoreModelRecipe.Stack hoveredCandidate = null;

    private record Row(CoreModelRecipe.Stack stack, double amount, int kind) {}

    public ClientDialogBatchRun(ClientGuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public boolean isVisible() {
        return visible;
    }

    public void open(CoreModelRecipe.Stack preselected, boolean isInput) {
        visible = true;
        isInputMode = isInput;
        resetScroll();

        List<CoreModelRecipe.Stack> candidates = getCandidates(getEffectiveSummary());
        if (preselected != null) {
            CoreModelRecipe.Stack match = findMatchingStack(candidates, preselected);
            selectedIngredient = match != null ? match : preselected;
        } else {
            selectedIngredient = candidates.isEmpty() ? null : candidates.get(0);
        }
        adjustCandidateOffsetToSelected(candidates);

        amountEditBox = new EditBox(Minecraft.getInstance().font, (parent.width - DIALOG_WIDTH) / 2 + 322,
                (parent.height - DIALOG_HEIGHT) / 2 + 62, 146, 18, Component.empty());
        amountEditBox.setMaxLength(32);
        amountEditBox.setValue(getDefaultAmountString(selectedIngredient));
        amountEditBox.setResponder(text -> recalculate());
        amountEditBox.setFocused(true);
        recalculate();
    }

    @Override
    public void close() {
        visible = false;
        amountEditBox = null;
        hoveredStack = null;
        hoveredCandidate = null;
    }

    @Override
    public boolean requiresBackdropDim() {
        return true;
    }

    @Override
    public boolean closesOnOutsideClick() {
        return true;
    }

    @Override
    public GuiEventListener getFocusedWidget() {
        return amountEditBox;
    }

    private void resetScroll() {
        candidateOffset = 0;
        scrollY[0] = 0.0;
        scrollY[1] = 0.0;
    }

    private String getDefaultAmountString(CoreModelRecipe.Stack stack) {
        if (stack == null) return "100";
        if (stack.isFluid()) {
            return stack.getAmount() >= 1000.0 ? ClientGuiFormat.formatEditAmount(stack.getAmount(), true) : "10000mB";
        }
        return stack.getAmount() > 1.0 ? ClientGuiFormat.formatEditAmount(stack.getAmount(), false) : "64";
    }

    private void recalculate() {
        CoreSolverSummary.Balance summary = getEffectiveSummary();
        if (summary == null || selectedIngredient == null || amountEditBox == null) {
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
            if (amountEditBox != null) amountEditBox.setValue(getDefaultAmountString(selectedIngredient));
        }
        adjustCandidateOffsetToSelected(candidates);
        recalculate();
        playClickSound();
    }

    private void selectCandidate(CoreModelRecipe.Stack stack) {
        if (stack.equals(selectedIngredient)) return;
        selectedIngredient = stack;
        if (amountEditBox != null) amountEditBox.setValue(getDefaultAmountString(stack));
        recalculate();
        playClickSound();
    }

    @Override
    public void renderModal(ClientDialog.ModalContext context) {
        if (!visible) return;

        GuiGraphics g = context.graphics();
        Font font = Minecraft.getInstance().font;
        int mouseX = context.mouseX();
        int mouseY = context.mouseY();
        int x = (context.screenWidth() - DIALOG_WIDTH) / 2;
        int y = (context.screenHeight() - DIALOG_HEIGHT) / 2;

        hoveredStack = null;
        hoveredCandidate = null;

        g.pose().pushPose();
        g.pose().translate(0, 0, 600.0f);

        g.fill(x, y, x + DIALOG_WIDTH, y + DIALOG_HEIGHT, 0xF50F172A);
        g.renderOutline(x, y, DIALOG_WIDTH, DIALOG_HEIGHT, 0xFF334155);

        // Header
        g.fill(x, y, x + DIALOG_WIDTH, y + 22, 0xFF1E293B);
        g.renderOutline(x, y, DIALOG_WIDTH, 22, 0xFF334155);
        g.drawString(font, "§6⏱ " + tr("gui.gtcalcboard.dialog.batch_run.title"), x + 8, y + 7, 0xFFFFFFFF, false);
        int closeX = x + DIALOG_WIDTH - 18;
        int closeY = y + 3;
        boolean closeHover = in(mouseX, mouseY, closeX, closeY, 15, 15);
        g.fill(closeX, closeY, closeX + 15, closeY + 15, closeHover ? 0xFF7F1D1D : 0xFF1E293B);
        g.drawCenteredString(font, "✕", closeX + 8, closeY + 4, closeHover ? 0xFFFFFFFF : 0xFF94A3B8);

        // Input / output mode tabs
        for (int t = 0; t < 2; t++) {
            int tx = x + 12 + t * (TAB_W + 6);
            int ty = y + 26;
            boolean active = (t == 0) == isInputMode;
            boolean hover = in(mouseX, mouseY, tx, ty, TAB_W, 18);
            g.fill(tx, ty, tx + TAB_W, ty + 18, active ? 0xFF1E3A8A : (hover ? 0xFF334155 : 0xFF1E293B));
            g.renderOutline(tx, ty, TAB_W, 18, active ? 0xFF38BDF8 : (hover ? 0xFF94A3B8 : 0xFF334155));
            String text = t == 0 ? "⬇ " + tr("gui.gtcalcboard.dialog.batch_run.tab_input") : "⬆ " + tr("gui.gtcalcboard.dialog.batch_run.tab_output");
            g.drawCenteredString(font, text, tx + TAB_W / 2, ty + 5, active ? 0xFFFFFFFF : 0xFF94A3B8);
        }

        CoreSolverSummary.Balance summary = getEffectiveSummary();
        renderCandidateSelector(g, font, x, y, getCandidates(summary), summary, mouseX, mouseY);

        g.drawString(font, "§7" + tr("gui.gtcalcboard.dialog.batch_run.amount_label"), x + 322, y + 48, 0xFFAAAAAA, false);
        if (amountEditBox != null) {
            amountEditBox.setX(x + 322);
            amountEditBox.setY(y + 62);
            amountEditBox.render(g, mouseX, mouseY, 0);
        }

        // Summary bar: duration on the left, energy and machine count on the right
        int barX = x + 12;
        int barY = y + 96;
        int barW = DIALOG_WIDTH - 24;
        g.fill(barX, barY, barX + barW, barY + 22, 0xFF131B2A);
        g.renderOutline(barX, barY, barW, 22, 0xFF1E293B);
        g.drawString(font, formatDurationDisplay(currentResult), barX + 8, barY + 7, 0xFFFFFFFF, false);
        String energyRight = formatEnergyDisplay(currentResult);
        g.drawString(font, energyRight, barX + barW - font.width(energyRight) - 8, barY + 7, 0xFFFFFFFF, false);

        // Breakdown columns
        g.drawString(font, "§c« " + tr("gui.gtcalcboard.dialog.batch_run.required_inputs"), x + 12, y + 122, 0xFFFFFFFF, false);
        g.drawString(font, "§a» " + tr("gui.gtcalcboard.dialog.batch_run.produced_outputs"), x + 18 + COL_W, y + 122, 0xFFFFFFFF, false);
        for (int col = 0; col < 2; col++) {
            renderList(g, font, col, x + 12 + col * (COL_W + 6), y + 136, COL_W, DIALOG_HEIGHT - 144, mouseX, mouseY);
        }

        g.pose().popPose();

        renderTooltips(g, font, mouseX, mouseY);
    }

    private void renderCandidateSelector(GuiGraphics g, Font font, int x, int y, List<CoreModelRecipe.Stack> candidates,
                                         CoreSolverSummary.Balance summary, int mouseX, int mouseY) {
        int areaX = x + 12;
        int stripY = y + 62;
        g.drawString(font, "§7" + tr("gui.gtcalcboard.dialog.batch_run.select_resource"), areaX, y + 48, 0xFFAAAAAA, false);

        if (candidates.isEmpty()) {
            String emptyKey = isInputMode ? "gui.gtcalcboard.dialog.batch_run.no_inputs" : "gui.gtcalcboard.dialog.batch_run.no_outputs";
            g.drawString(font, "§8" + tr(emptyKey), areaX + 4, stripY + 10, 0xFF777777, false);
            return;
        }

        boolean paged = candidates.size() > VISIBLE_CANDIDATE_COUNT;
        int startX = areaX + (paged ? 16 : 0);
        if (paged) renderNavButton(g, font, areaX, stripY, "◀", candidateOffset > 0, mouseX, mouseY);

        int limit = Math.min(VISIBLE_CANDIDATE_COUNT, candidates.size() - candidateOffset);
        for (int i = 0; i < limit; i++) {
            renderCandidateChip(g, font, startX + i * (CHIP_W + 4), stripY, candidates.get(candidateOffset + i), summary, mouseX, mouseY);
        }

        if (paged) {
            renderNavButton(g, font, startX + VISIBLE_CANDIDATE_COUNT * (CHIP_W + 4), stripY, "▶",
                    candidateOffset + VISIBLE_CANDIDATE_COUNT < candidates.size(), mouseX, mouseY);
        }
    }

    private void renderNavButton(GuiGraphics g, Font font, int bx, int by, String symbol, boolean enabled, int mouseX, int mouseY) {
        boolean hover = enabled && in(mouseX, mouseY, bx, by, 12, 30);
        g.fill(bx, by, bx + 12, by + 30, hover ? 0xFF334155 : 0xFF1E293B);
        g.renderOutline(bx, by, 12, 30, hover ? 0xFF38BDF8 : 0xFF334155);
        g.drawCenteredString(font, symbol, bx + 6, by + 11, enabled ? 0xFFE2E8F0 : 0xFF475569);
    }

    private void renderCandidateChip(GuiGraphics g, Font font, int cx, int cy, CoreModelRecipe.Stack candidate,
                                     CoreSolverSummary.Balance summary, int mouseX, int mouseY) {
        boolean selected = candidate.equals(selectedIngredient);
        boolean hover = in(mouseX, mouseY, cx, cy, CHIP_W, CHIP_H);
        if (hover) hoveredCandidate = candidate;

        g.fill(cx, cy, cx + CHIP_W, cy + CHIP_H, selected ? 0xFF1E3A8A : (hover ? 0xFF1E293B : 0xFF0F172A));
        g.renderOutline(cx, cy, CHIP_W, CHIP_H, selected ? 0xFFF59E0B : (hover ? 0xFF38BDF8 : 0xFF334155));
        ClientRender.Ingredients.render(g, candidate, cx + 4, cy + 7);

        String name = font.plainSubstrByWidth(candidate.getDisplayName(), CHIP_W - 24);
        g.drawString(font, name, cx + 22, cy + 5, selected ? 0xFFF59E0B : 0xFFFFFFFF, false);
        String rateStr = font.plainSubstrByWidth(ClientGuiFormat.formatRate(rateOf(summary, candidate), candidate), CHIP_W - 24);
        g.drawString(font, "§7" + rateStr, cx + 22, cy + 16, 0xFF94A3B8, false);
    }

    private double rateOf(CoreSolverSummary.Balance summary, CoreModelRecipe.Stack stack) {
        return (isInputMode ? summary.rawInputs() : summary.netOutputs()).getOrDefault(stack, 0.0);
    }

    private String formatDurationDisplay(CoreSolverBatch.Result result) {
        String prefix = "⏱ " + tr("gui.gtcalcboard.dialog.batch_run.duration") + ": ";
        if (result.durationSeconds() <= 0.0) return prefix + "§70s";
        if (result.isInfinite()) return prefix + "§c" + tr("gui.gtcalcboard.dialog.batch_run.duration_infinite");
        String details = String.format(Locale.ROOT, "%.1fs / %,dt", result.durationSeconds(), result.durationTicks());
        return prefix + "§e" + ClientGuiFormat.formatETA(result.durationSeconds()) + " §7(" + details + ")";
    }

    private String formatEnergyDisplay(CoreSolverBatch.Result result) {
        StringBuilder sb = new StringBuilder();
        double eu = result.totalEnergyEU(), fe = result.totalEnergyFE(), su = result.totalEnergySU();
        appendEnergy(sb, eu, eu < 0, "§a⚡ +", "§e⚡ -", " EU  ");
        appendEnergy(sb, fe, fe > 0, "§a⚡ +", "§c⚡ -", " FE  ");
        appendEnergy(sb, su, su > 0, "§a⚙ +", "§c⚙ -", " SU·s  ");
        sb.append("§7▦ ").append(result.totalMachineCount()).append(tr("gui.gtcalcboard.machine_unit"));
        return sb.toString();
    }

    private static void appendEnergy(StringBuilder sb, double value, boolean gain, String gainPrefix, String lossPrefix, String unit) {
        if (Math.abs(value) > 0.01) {
            sb.append(gain ? gainPrefix : lossPrefix).append(ClientGuiFormat.formatCompactNumber(Math.abs(value))).append(unit);
        }
    }

    /** One breakdown column: required inputs (col 0) or produced and voided outputs (col 1). */
    private void renderList(GuiGraphics g, Font font, int col, int cx, int cy, int cw, int ch, int mouseX, int mouseY) {
        g.fill(cx, cy, cx + cw, cy + ch, 0xEE0A0F1A);
        g.renderOutline(cx, cy, cw, ch, 0xFF1E293B);

        if (currentResult.isInfinite()) {
            g.drawString(font, "§c" + tr("gui.gtcalcboard.dialog.batch_run.duration_infinite"), cx + 8, cy + 8, 0xFFEF4444, false);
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
            String key = col == 0 ? "gui.gtcalcboard.dialog.batch_run.no_inputs" : "gui.gtcalcboard.dialog.batch_run.no_outputs";
            g.drawString(font, "§8" + tr(key), cx + 8, cy + 8, 0xFF777777, false);
            return;
        }

        int totalH = rows.size() * ROW_HEIGHT;
        maxScrollY[col] = Math.max(0, totalH - ch);
        scrollY[col] = Math.max(0, Math.min(maxScrollY[col], scrollY[col]));

        ClientGui.Scissor.enableScissor(g, cx + 1, cy + 1, cx + cw - 1, cy + ch - 1);
        int itemY = cy + 2 - (int) scrollY[col];
        for (Row row : rows) {
            if (itemY >= cy - ROW_HEIGHT && itemY <= cy + ch) {
                renderRow(g, font, cx, itemY, cw, row, mouseX, mouseY, cy, ch);
            }
            itemY += ROW_HEIGHT;
        }
        ClientGui.Scissor.disableScissor(g);

        if (maxScrollY[col] > 0) {
            int sx = cx + cw - 4;
            g.fill(sx, cy, sx + 3, cy + ch, 0x55000000);
            int thumbH = Math.max(16, (int) ((double) ch / totalH * ch));
            int thumbY = cy + (int) ((scrollY[col] / maxScrollY[col]) * (ch - thumbH));
            g.fill(sx, thumbY, sx + 3, thumbY + thumbH, 0xFFAAAAAA);
        }
    }

    private void renderRow(GuiGraphics g, Font font, int rx, int ry, int rw, Row row, int mouseX, int mouseY, int clipY, int clipH) {
        CoreModelRecipe.Stack stack = row.stack();
        boolean voided = row.kind() == ROW_VOIDED;
        boolean isRef = !voided && (stack.matchesOrAlternative(selectedIngredient)
                || (selectedIngredient != null && selectedIngredient.matchesOrAlternative(stack)));

        if (isRef) {
            g.fill(rx + 2, ry, rx + rw - 2, ry + ROW_HEIGHT - 2, 0x33F59E0B);
            g.renderOutline(rx + 2, ry, rw - 4, ROW_HEIGHT - 2, 0x66F59E0B);
        }
        ClientRender.Ingredients.render(g, stack, rx + 4, ry - 1);

        String amount = ClientGuiFormat.formatRecipeBatchAmount(row.amount(), stack);
        String amtStr = voided ? "§d\uD83D\uDDD1 " + amount : (row.kind() == ROW_INPUT ? "§c-" : "§a+") + amount;
        int amtW = font.width(amtStr);
        g.drawString(font, amtStr, rx + rw - amtW - 6, ry + 4, voided ? 0xFFC084FC : 0xFFFFFFFF, false);

        String name = font.plainSubstrByWidth(stack.getDisplayName(), Math.max(20, rw - amtW - 32));
        g.drawString(font, (voided ? "§7" : isRef ? "§e" : "§f") + name, rx + 24, ry + 4, voided ? 0xFF94A3B8 : 0xFFFFFFFF, false);

        if (in(mouseX, mouseY, rx, ry, rw, ROW_HEIGHT) && mouseY >= clipY && mouseY <= clipY + clipH) {
            hoveredStack = stack;
            hoveredAmount = row.amount();
        }
    }

    private void renderTooltips(GuiGraphics g, Font font, int mouseX, int mouseY) {
        List<Component> tooltip = new ArrayList<>();
        if (hoveredStack != null) {
            tooltip.add(Component.literal(hoveredStack.getDisplayName()));
            String exact = ClientGuiFormat.formatExactBatchAmount(hoveredAmount, hoveredStack.isFluid());
            tooltip.add(Component.literal("§7" + tr("gui.gtcalcboard.amount") + " §f" + exact));
        } else if (hoveredCandidate != null) {
            tooltip.add(Component.literal(hoveredCandidate.getDisplayName()));
            CoreSolverSummary.Balance summary = getEffectiveSummary();
            if (summary != null) {
                String rate = ClientGuiFormat.formatExactRate(rateOf(summary, hoveredCandidate), hoveredCandidate);
                tooltip.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.summary.rate", rate).getString()));
            }
        } else {
            return;
        }
        ClientRenderTooltips.Board.renderComponentTooltip(g, font, tooltip, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
        if (!visible) return false;

        int x = (screenWidth - DIALOG_WIDTH) / 2;
        int y = (screenHeight - DIALOG_HEIGHT) / 2;
        if (!in(mouseX, mouseY, x, y, DIALOG_WIDTH, DIALOG_HEIGHT)) {
            close();
            return false;
        }

        if (button == 0) {
            if (in(mouseX, mouseY, x + DIALOG_WIDTH - 18, y + 3, 15, 15)) {
                close();
                playClickSound();
                return true;
            }
            for (int t = 0; t < 2; t++) {
                if (in(mouseX, mouseY, x + 12 + t * (TAB_W + 6), y + 26, TAB_W, 18)) {
                    switchMode(t == 0);
                    return true;
                }
            }
            if (handleCandidateClick(mouseX, mouseY, x, y)) return true;
        }

        if (amountEditBox != null) {
            amountEditBox.setX(x + 322);
            amountEditBox.setY(y + 62);
            amountEditBox.mouseClicked(mouseX, mouseY, button);
        }
        return true;
    }

    private boolean handleCandidateClick(double mouseX, double mouseY, int x, int y) {
        List<CoreModelRecipe.Stack> candidates = getCandidates(getEffectiveSummary());
        int stripY = y + 62;
        if (candidates.isEmpty() || mouseY < stripY || mouseY > stripY + CHIP_H) return false;

        int areaX = x + 12;
        boolean paged = candidates.size() > VISIBLE_CANDIDATE_COUNT;
        int startX = areaX + (paged ? 16 : 0);

        if (paged && mouseX >= areaX && mouseX <= areaX + 12 && candidateOffset > 0) {
            candidateOffset--;
            playClickSound();
            return true;
        }

        int limit = Math.min(VISIBLE_CANDIDATE_COUNT, candidates.size() - candidateOffset);
        for (int i = 0; i < limit; i++) {
            int chipX = startX + i * (CHIP_W + 4);
            if (mouseX >= chipX && mouseX <= chipX + CHIP_W) {
                selectCandidate(candidates.get(candidateOffset + i));
                return true;
            }
        }

        int nextX = startX + VISIBLE_CANDIDATE_COUNT * (CHIP_W + 4);
        if (paged && mouseX >= nextX && mouseX <= nextX + 12 && candidateOffset + VISIBLE_CANDIDATE_COUNT < candidates.size()) {
            candidateOffset++;
            playClickSound();
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!visible) return false;

        int x = (parent.width - DIALOG_WIDTH) / 2;
        int y = (parent.height - DIALOG_HEIGHT) / 2;
        for (int col = 0; col < 2; col++) {
            if (in(mouseX, mouseY, x + 12 + col * (COL_W + 6), y + 136, COL_W, DIALOG_HEIGHT - 144)) {
                scrollY[col] = Math.max(0, Math.min(maxScrollY[col], scrollY[col] - delta * 18));
                return true;
            }
        }

        if (in(mouseX, mouseY, x + 12, y + 62, 306, 30)) {
            int maxOffset = Math.max(0, getCandidates(getEffectiveSummary()).size() - VISIBLE_CANDIDATE_COUNT);
            if (delta < 0 && candidateOffset < maxOffset) {
                candidateOffset++;
            } else if (delta > 0 && candidateOffset > 0) {
                candidateOffset--;
            }
        }
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!visible) return false;
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            close();
            return true;
        }
        return amountEditBox == null || !amountEditBox.isFocused() || amountEditBox.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        return visible && amountEditBox != null && amountEditBox.isFocused() && amountEditBox.charTyped(codePoint, modifiers);
    }

    private CoreSolverSummary.Balance getEffectiveSummary() {
        CoreSolverSummary.Balance cached = parent.getCachedSummary();
        if (cached != null) return cached;
        return parent.getGraph() != null ? CoreSolverSummary.computeSummary(parent.getGraph()) : null;
    }

    private List<CoreModelRecipe.Stack> getCandidates(CoreSolverSummary.Balance summary) {
        if (summary == null) return List.of();
        Map<CoreModelRecipe.Stack, Double> pool = isInputMode ? summary.rawInputs() : summary.netOutputs();
        return pool == null ? List.of() : new ArrayList<>(pool.keySet());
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

    private static boolean in(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h;
    }

    private static String tr(String key) {
        return Component.translatable(key).getString();
    }

    private void playClickSound() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }
}
