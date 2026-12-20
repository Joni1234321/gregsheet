package com.gtceu.calcboard.client;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.viewer.Viewer;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreModelTypes.Side;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;
import java.util.*;
import com.gtceu.calcboard.client.ClientGui.Theme;
import com.gtceu.calcboard.client.ClientRenderTooltips.Tip;
import static com.gtceu.calcboard.core.CoreUtil.*;
import static com.gtceu.calcboard.client.ClientGui.Safety.*;
/** The Overview tab: the page's power, inputs, outputs, used inside, voided, and machines. */
public class ClientGuiSummary {
    private final ClientGuiScreen screen;
    /** Where the dock last drew this tab. */
    private int areaX, areaY, areaW, areaBottom;
    private double scrollY = 0;
    private double maxScrollY = 0;
    private CoreModelRecipe.Stack hoveredStack = null;
    private double hoveredRate = 0.0;
    private Toggle hoveredPower = Toggle.OFF;
    private Toggle hoveredStress = Toggle.OFF;
    private Toggle hoveredFusion = Toggle.OFF;
    private final Set<String> foldedSections = new HashSet<>(Set.of("inside"));
    private CoreModelRecipe.Stack hoveredActionStack = null;
    private Toggle hoveredActionIsRestore = Toggle.OFF;
    private String hoveredSection = null;
    private Side hoveredStackSide = Side.OUTPUT;
    private Toggle hoveredStackIsVoid = Toggle.OFF;
    private CoreSolverSummary.Balance lastSummary = null;
    /** Machines lit up on the board by the row under the mouse. Clicking the row moves the view to them. */
    public final Set<String> highlightIds = new HashSet<>();
    private String hoveredRowSection = null;
    private String hoveredMachineName = null;
    private Problem hoveredProblem = null;
    private CoreSolverSummary.PowerRow hoveredPowerRow = null;
    private List<Problem> problems = List.of();
    private List<CoreSolverSummary.PowerRow> powerRows = List.of();
    /** A machine that can't run, or runs below full speed (then reason is set, the same as its card's reason bar). */
    private record Problem(CoreModelNode node, CoreSolver.Reason reason, List<Component> warnings) {}

    /** Machines that can't run first, then dead loops, stopped machines and short ones. */
    private static List<Problem> findProblems(CoreModelGraph graph) {
        var found = new ArrayList<Problem>();
        for (CoreModelNode node : graph.getNodes()) {
            if (node.isJunction()) continue;
            var warnings = node.getOperationalWarnings(graph);
            CoreSolver.Reason reason = CoreSolver.reason(graph, node);
            if (!warnings.isEmpty() || reason != null || !node.role.isOperational(graph)) found.add(new Problem(node, reason, warnings));
        }
        found.sort(Comparator.comparingInt(p -> p.reason() == null ? 0 : 3 - p.reason().kind().ordinal()));
        return found;
    }

    private static boolean has(List<CoreModelRecipe.Stack> stacks, CoreModelRecipe.Stack stack) {
        for (CoreModelRecipe.Stack s : stacks) if (s != null && s.equals(stack)) return true;
        return false;
    }

    /** Fills highlightIds from whatever row the mouse is on. */
    private void updateHighlight() {
        highlightIds.clear();
        CoreModelGraph graph = screen.getGraph();
        if (graph == null) return;
        if (hoveredProblem != null || hoveredPowerRow != null) {
            highlightIds.add(hoveredProblem != null ? hoveredProblem.node().id : hoveredPowerRow.node().id);
            return;
        }
        if (hoveredStack == null && hoveredMachineName == null) return;
        for (CoreModelNode node : graph.getNodes()) {
            if (node.isJunction()) continue;
            boolean match;
            if (hoveredMachineName != null) { match = !node.isModule() && hoveredMachineName.equals(node.getMachineDisplayName()); }
            else {
                boolean in = "inputs".equals(hoveredRowSection) || "inside".equals(hoveredRowSection);
                boolean out = !"inputs".equals(hoveredRowSection);
                match = (in && has(node.inputs, hoveredStack)) || (out && has(node.outputs, hoveredStack));
            }
            if (match) highlightIds.add(node.id);
        }
    }

    public ClientGuiSummary(ClientGuiScreen screen) { this.screen = screen; }

    /** Forgets the row under the mouse, for when the tab is not drawn. */
    public void clearHover() {
        highlightIds.clear();
        hoveredStack = null;
        hoveredMachineName = null;
        hoveredProblem = null;
        hoveredPowerRow = null;
        hoveredActionStack = null;
        hoveredSection = null;
        hoveredPower = hoveredStress = hoveredFusion = Toggle.OFF;
    }

    private boolean inArea(double mouseX, double mouseY) { return mouseX >= areaX && mouseX <= areaX + areaW && mouseY >= areaY && mouseY <= areaBottom; }

    /** Draws the tab in the dock's content area: x, y and width w, down to bottom. */
    public void render(GuiGraphics graphics, int x, int y, int w, int bottom, CoreSolverSummary.Balance summary, int mouseX, int mouseY) {
        Font font = Minecraft.getInstance().font;
        areaX = x;
        areaY = y;
        areaW = w;
        areaBottom = bottom;
        int height = bottom - y;
        clearHover();
        hoveredStackIsVoid = Toggle.OFF;
        hoveredRate = 0.0;
        hoveredActionIsRestore = Toggle.OFF;
        if (summary != lastSummary) {
            problems = screen.getGraph() == null ? List.of() : findProblems(screen.getGraph());
            powerRows = screen.getGraph() == null ? List.of() : CoreSolverSummary.powerRows(screen.getGraph());
        }
        lastSummary = summary;
        // Fixed header: power, stress and fusion lines
        int curY = y + 6;
        boolean showEU = Math.abs(summary.totalEUt()) > 0.001 || Math.abs(summary.peakEUt()) > 0.001 || (summary.totalSU() == 0 && summary.totalFE() == 0);
        int powerY = curY;
        if (showEU) {
            curY = renderPowerLine(graphics, font, x, curY, w, summary.totalEUt(), Toggle.OFF, summary);
            curY = renderPowerLine(graphics, font, x, curY, w, summary.peakEUt(), Toggle.ON, summary);
        }
        int powerH = Math.max(13, curY - powerY);
        boolean showSU = Math.abs(summary.totalSU()) > 0.001;
        int stressY = curY;
        if (showSU) { curY = renderLabelValue(graphics, font, x, w, curY, text("gui.gtcalcboard.total_stress"), fmt("%,.0f SU", summary.totalSU())); }
        boolean showFusion = summary.totalFusionStartupEU() > 0;
        int fusionY = curY;
        if (showFusion) { curY = renderLabelValue(graphics, font, x, w, curY, text("gui.gtcalcboard.fusion_start_buffer"), CoreUtil.Numbers.formatCompactNumber(summary.totalFusionStartupEU()) + " EU"); }
        boolean inX = mouseX >= x + 8 && mouseX <= x + w - 8;
        hoveredPower = showEU && inX && mouseY >= powerY - 2 && mouseY <= powerY + powerH ? Toggle.ON : Toggle.OFF;
        hoveredStress = showSU && inX && mouseY >= stressY - 2 && mouseY <= stressY + 12 ? Toggle.ON : Toggle.OFF;
        hoveredFusion = showFusion && inX && mouseY >= fusionY - 2 && mouseY <= fusionY + 12 ? Toggle.ON : Toggle.OFF;
        if (hoveredPower == Toggle.ON) graphics.renderOutline(x + 4, powerY - 3, w - 8, powerH + 2, Theme.HOVER_LINE); // a click switches EU/t and amps
        int headerBottom = curY + 1;
        graphics.fill(x + 8, headerBottom, x + w - 8, headerBottom + 1, Theme.LINE);
        // Scrolling sections. Their height is measured while drawing, so scrolling uses last frame's height.
        Area area = new Area(graphics, font, x, w, headerBottom + 4, (y + height) - headerBottom - 8, mouseX, mouseY);
        scrollY = clamp(scrollY, 0, maxScrollY);
        ClientGui.Scissor.enableScissor(graphics, x + 1, area.top, x + w - 1, area.top + area.height);
        curY = area.top - (int) scrollY;
        if (!problems.isEmpty()) curY = renderProblemsSection(area, curY);
        if (!powerRows.isEmpty()) curY = renderPowerSection(area, curY);
        curY = renderStackSection(area, curY, "inputs", "gui.gtcalcboard.raw_inputs", "gui.gtcalcboard.summary.no_inputs", summary.rawInputs(), -1, Theme.INPUT, Toggle.OFF, Toggle.OFF, Side.INPUT);
        curY = renderStackSection(area, curY, "outputs", "gui.gtcalcboard.net_outputs", "gui.gtcalcboard.summary.no_outputs", summary.netOutputs(), 1, Theme.OUTPUT, Toggle.OFF, Toggle.ON, Side.OUTPUT);
        // Rows here can't open the batch calculator: nothing enters or leaves the page.
        curY = renderStackSection(area, curY, "inside", "gui.gtcalcboard.summary.used_inside", "gui.gtcalcboard.summary.none_inside", summary.usedInside(), 1, Theme.MUTED, Toggle.ON, Toggle.OFF, Side.OUTPUT);
        if (summary.hasVoidedOutputs()) { curY = renderStackSection(area, curY, "voided", "gui.gtcalcboard.voided_outputs", null, summary.voidedOutputs(), 1, Theme.VOIDED, Toggle.ON, Toggle.ON, Side.OUTPUT); }
        curY = renderMachinesSection(area, curY, summary);
        graphics.disableScissor();
        updateHighlight();
        int totalContentH = curY + (int) scrollY - area.top;
        maxScrollY = Math.max(0, totalContentH - area.height);
        if (maxScrollY > 0) {
            int sbX = x + w - 4;
            graphics.fill(sbX, area.top, sbX + 3, area.top + area.height, Theme.BAR);
            int thumbH = Math.max(16, (int) ((double) area.height / totalContentH * area.height));
            int thumbY = area.top + (int) ((Math.min(scrollY, maxScrollY) / maxScrollY) * (area.height - thumbH));
            graphics.fill(sbX, thumbY, sbX + 3, thumbY + thumbH, Theme.HOVER_LINE);
        }
    }

    /** Average or peak power. The value goes on its own line when the panel is too narrow. */
    private int renderPowerLine(GuiGraphics graphics, Font font, int x, int curY, int w, double eut, Toggle peak, CoreSolverSummary.Balance summary) {
        boolean gen = eut < -0.001;
        String label = powerLabel(eut, peak);
        String value = CoreStorage.getInstance().getPowerDisplayMode().formatSummaryPower(eut, summary.highestVoltageTier());
        int labelW = font.width(label) + 6;
        int valW = font.width(value);
        graphics.drawString(font, label, x + 8, curY, Theme.MUTED, false);
        int valueColor = gen ? Theme.POWER : Theme.TEXT;
        if (labelW + valW <= w - 16) {
            graphics.drawString(font, value, x + w - 8 - valW, curY, valueColor, false);
            return curY + 13;
        }
        graphics.drawString(font, "  " + value, x + 8, curY + 11, valueColor, false);
        return curY + 24;
    }

    private static String powerLabel(double eut, Toggle peak) {
        boolean gen = eut < -0.001;
        return Component.translatable(peak == Toggle.ON ? (gen ? "gui.gtcalcboard.peak_gen" : "gui.gtcalcboard.peak_power") : (gen ? "gui.gtcalcboard.avg_gen" : "gui.gtcalcboard.avg_power")).getString();
    }

    private static int renderLabelValue(GuiGraphics graphics, Font font, int x, int w, int curY, String label, String value) {
        graphics.drawString(font, label, x + 8, curY, Theme.MUTED, false);
        graphics.drawString(font, value, x + w - 8 - font.width(value), curY, Theme.TEXT, false);
        return curY + 13;
    }

    private void renderSummaryRow(Area area, String key, int y, CoreModelRecipe.Stack stack, double rate, int rateColor, Toggle isVoidSection, Toggle hasActionButton, Side side) {
        GuiGraphics graphics = area.graphics();
        Font font = area.font();
        int x = area.x(), panelW = area.width(), mouseX = area.mouseX(), mouseY = area.mouseY();
        boolean inContent = mouseY >= area.top() && mouseY <= area.top() + area.height();
        if (inContent && mouseX >= x + 1 && mouseX <= x + panelW - 2 && mouseY >= y - 1 && mouseY <= y + 16) { Theme.hoverBox(graphics, x + 1, y - 1, panelW - 3, 18); }
        ClientRender.Ingredients.render(graphics, stack, x + 18, y);
        String rateStr = (rate > 0 ? "+" : "") + withoutTimeUnit(ClientGuiFormat.formatRate(rate, stack));
        int rateW = font.width(rateStr);
        int padRight = hasActionButton == Toggle.ON ? 18 : 0;
        graphics.drawString(font, rateStr, x + panelW - 10 - rateW - padRight, y + 4, rateColor, false);
        String name = font.plainSubstrByWidth(stack.getDisplayName(), Math.max(20, panelW - rateW - 56 - padRight));
        graphics.drawString(font, name, x + 38, y + 4, Theme.TEXT, false);
        if (hasActionButton == Toggle.ON) {
            int btnX = x + panelW - 22;
            if (inContent && mouseX >= btnX && mouseX <= btnX + 14 && mouseY >= y && mouseY <= y + 15) {
                Theme.hoverBox(graphics, btnX - 1, y + 1, 15, 14);
                hoveredActionStack = stack;
                hoveredActionIsRestore = isVoidSection;
            }
            graphics.drawString(font, isVoidSection == Toggle.ON ? "↩" : "✖", btnX + 2, y + 4, isVoidSection == Toggle.ON ? Theme.POWER : Theme.VOIDED, false);
        }
        if (inContent && mouseX >= x + 1 && mouseX <= x + panelW - 2 && mouseY >= y - 1 && mouseY <= y + 16) {
            hoveredStack = stack;
            hoveredRowSection = key;
            hoveredRate = rate;
            hoveredStackSide = side;
            hoveredStackIsVoid = isVoidSection;
        }
    }

    public void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        Tip tip = new Tip();
        if (hoveredPower == Toggle.ON && lastSummary != null) {
            tip.line(text("gui.gtcalcboard.power_summary"));
            int selCount = screen.selectionModel.selectedNodeIds.size();
            if (selCount > 0) tip.line(text("gui.gtcalcboard.tooltip.selection_summary_hint", selCount));
            var tier = lastSummary.highestVoltageTier();
            if (tier == null) tier = CoreModelTypes.Voltage.LV;
            for (boolean peak : new boolean[]{false, true}) {
                double eut = peak ? lastSummary.peakEUt() : lastSummary.totalEUt();
                tip.value(powerLabel(eut, peak ? Toggle.ON : Toggle.OFF), Theme.TEXT, fmt("%,.2f EU/t", eut), fmt(" (%,.4fA %s)", Math.abs(eut) / (double) tier.voltage, tier.name()));
            }
            tip.hint(text("gui.gtcalcboard.tooltip.power_mode_hint"));
        } else if (hoveredStress == Toggle.ON && lastSummary != null) {
            double totSU = lastSummary.totalSU();
            String amount = fmt("%,.0f", Math.abs(totSU));
            tip.line(text("gui.gtcalcboard.total_stress"));
            if (totSU >= 0) { tip.line(text("gui.gtcalcboard.summary.capacity_surplus", amount)); }
            else {
                tip.line(Theme.PROBLEM, text("gui.gtcalcboard.summary.stress_deficit", amount));
                tip.line(Theme.PROBLEM, "⚠ " + text("gui.gtcalcboard.tooltip.overstressed"));
            }
        } else if (hoveredFusion == Toggle.ON && lastSummary != null) {
            tip.line(text("gui.gtcalcboard.fusion_start_buffer_title"));
            tip.line(text("gui.gtcalcboard.badge.required_ignition_energy", fmt("%,d", lastSummary.totalFusionStartupEU())));
            tip.line(Theme.TEXT, text("gui.gtcalcboard.fusion_breakdown_title"));
            lastSummary.fusionTierCounts().forEach((fTier, count) -> tip.value("Fusion Mk" + fTier, Theme.TEXT, "×" + count, " (" + CoreUtil.Numbers.formatCompactNumber(lastSummary.fusionTierStartupEU().getOrDefault(fTier, 0L)) + " EU)"));
            tip.hint(text("gui.gtcalcboard.fusion_start_buffer_desc"));
        }
        else if (hoveredActionStack != null) { tip.line(text(hoveredActionIsRestore == Toggle.ON ? "gui.gtcalcboard.tooltip.unmark_void" : "gui.gtcalcboard.tooltip.mark_as_void")); }
        else if (hoveredProblem != null) {
            Problem p = hoveredProblem;
            tip.line(p.node().getMachineDisplayName());
            if (p.reason() != null) { tip.line(ClientRenderCard.reasonColor(p.reason()), p.reason().text(p.node())); }
            if (p.reason() != null && p.reason().kind() == CoreSolver.Reason.Kind.DEAD_LOOP) { tip.line(text("gui.gtcalcboard.reason.dead_loop_desc")); }
            else if (p.reason() == null && p.warnings().isEmpty()) { tip.problems(List.of()); }
            for (Component w : p.warnings()) tip.line(Theme.PROBLEM, w.getString());
            tip.hint(text("gui.gtcalcboard.summary.click_show"));
        }
        else if (hoveredPowerRow != null) {
            var row = hoveredPowerRow;
            tip.line(row.node().getMachineDisplayName());
            if (row.steam() != null) {
                tip.value(row.steam().getDisplayName(), Theme.WIRE_POWER, (row.flow() == CoreModelTypes.PowerFlow.GENERATOR ? "+" : "-") + ClientGuiFormat.formatExactRate(row.steamRate(), row.steam()), "");
                tip.line(text("gui.gtcalcboard.summary.power_steam_worth", fmt("%,.1f", row.eut())));
            } else {
                var tier = or(row.node().getTargetTier(), CoreModelTypes.Voltage.LV);
                tip.value(text(row.flow() == CoreModelTypes.PowerFlow.GENERATOR ? "gui.gtcalcboard.summary.power_makes" : "gui.gtcalcboard.summary.power_takes"), row.flow() == CoreModelTypes.PowerFlow.GENERATOR ? Theme.POWER : Theme.OUTPUT, fmt("%,.2f EU/t", row.eut()), " (" + CoreUtil.Numbers.formatAmps(row.eut() / tier.voltage, tier) + ")");
                tip.line(text("gui.gtcalcboard.summary.power_per_machine", fmt("%,.2f", row.eut() / Math.max(1.0, row.node().getMachineCount())), CoreUtil.Numbers.formatCompactNumber(row.node().getMachineCount())));
            }
            tip.hint(text("gui.gtcalcboard.summary.click_show"));
        }
        else if (hoveredMachineName != null) { tip.line(hoveredMachineName).hint(text("gui.gtcalcboard.summary.click_select")); }
        else if (hoveredStack != null) {
            tip.line(hoveredStack.getDisplayName());
            tip.line(text("gui.gtcalcboard.summary.rate", (hoveredRate > 0 ? "+" : "") + ClientGuiFormat.formatExactRate(hoveredRate, hoveredStack)));
            tip.hint(text("gui.gtcalcboard.summary.click_show"));
            if (hoveredStackIsVoid == Toggle.OFF) tip.hint(text("gui.gtcalcboard.dialog.batch_run.summary_hint"));
            tip.hint(text("gui.gtcalcboard.tooltip.recipes_uses"));
        }
        ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, tip, mouseX, mouseY);
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!inArea(mouseX, mouseY)) return false;
        scrollY = clamp(scrollY - delta * 18.0, 0, maxScrollY);
        return true;
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (hoveredSection != null && button == 0) {
            if (!foldedSections.remove(hoveredSection)) foldedSections.add(hoveredSection);
            clickSound(1.1F);
            return true;
        }
        if (hoveredActionStack != null && button == 0) {
            CoreModelGraph graph = screen.getGraph();
            if (graph != null && setVoided(graph, hoveredActionStack, hoveredActionIsRestore.other())) {
                screen.markSummaryDirty();
                clickSound(hoveredActionIsRestore == Toggle.ON ? 1.4F : 0.9F);
            }
            return true;
        }
        // Power line click cycles the power display mode (EU/t, Amps, both)
        if (hoveredPower == Toggle.ON && button == 0) {
            var newMode = CoreStorage.getInstance().cyclePowerDisplayMode();
            playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F);
            ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.power_mode_changed", newMode.getDisplayName()));
            return true;
        }
        if (hoveredMachineName != null && button == 0 && !highlightIds.isEmpty()) {
            screen.selectionModel.clear();
            screen.selectionModel.selectedNodeIds.addAll(highlightIds);
            clickSound(1.0F);
            return true;
        }
        if (hoveredMachineName != null && button == 1) {
            screen.canvasHandler.ctx.contextMenu.openForMachines(mouseX, mouseY, hoveredMachineName, List.copyOf(highlightIds));
            return true;
        }
        // A row click shows its machines on the board; right-click opens the batch run calculator.
        if ((hoveredProblem != null || hoveredPowerRow != null || hoveredStack != null) && button == 0) {
            screen.actionHandler.showNodes(highlightIds);
            clickSound(1.0F);
            return true;
        }
        if (hoveredStack != null && hoveredStackIsVoid == Toggle.OFF && button == 1) {
            screen.dialogManager.openBatchRunCalculator(hoveredStack, hoveredStackSide);
            clickSound(1.0F);
            return true;
        }
        return inArea(mouseX, mouseY);
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (hoveredStack == null || hoveredActionStack != null) return false;
        if ((modifiers & GLFW.GLFW_MOD_CONTROL) != 0 || Screen.hasControlDown() || (modifiers & GLFW.GLFW_MOD_ALT) != 0 || Screen.hasAltDown()) return false;
        if (keyCode != GLFW.GLFW_KEY_R && keyCode != GLFW.GLFW_KEY_U) return false;
        var adapter = Viewer.getActiveAdapter();
        if (adapter == null) return false;
        boolean success = keyCode == GLFW.GLFW_KEY_R ? adapter.displayRecipes(hoveredStack) : adapter.displayUses(hoveredStack);
        if (success) ClientTutorial.INSTANCE.onRecipeLookup();
        return success;
    }

    /** Marks every matching machine output on the page as voided, or not. Returns whether anything changed. */
    private static boolean setVoided(CoreModelGraph graph, CoreModelRecipe.Stack stack, Toggle voided) {
        boolean changed = false;
        for (CoreModelNode node : graph.getNodes()) {
            if (node == null || node.isJunction()) continue;
            for (int i = 0; i < node.outputs.size(); i++) {
                CoreModelRecipe.Stack out = node.outputs.get(i);
                if (out != null && out.equals(stack) && node.portVisibility.isOutputPortVoided(i) != (voided == Toggle.ON)) {
                    node.setOutputPortVoided(i, voided);
                    changed = true;
                }
            }
        }
        return changed;
    }

    /** What the scrolling part of the panel needs to draw a row. */
    private record Area(GuiGraphics graphics, Font font, int x, int width, int top, int height, int mouseX, int mouseY) {
        boolean shows(int rowY) { return rowY >= top - 16 && rowY <= top + height; }
        boolean hovers(int rowY, int rowH) { return mouseX >= x + 8 && mouseX <= x + width - 8 && mouseY >= rowY - 2 && mouseY <= rowY + rowH && mouseY >= top && mouseY <= top + height; }
    }

    /** A rate with the time unit taken off, since each section heading shows it. */
    private static String withoutTimeUnit(String rate) {
        String suffix = ClientGuiFormat.getActiveTimeUnit().suffix;
        return rate.endsWith(suffix) ? rate.substring(0, rate.length() - suffix.length()) : rate;
    }

    /** "▼ INPUTS 2 ... /s": fold arrow, coloured name, count, and the unit on the right. Returns where the rows start. */
    private int renderSectionHeader(Area area, int curY, String key, int color, String labelKey, int count, String right) {
        Font font = area.font();
        GuiGraphics g = area.graphics();
        int x = area.x() + 6;
        curY += 4;
        boolean hover = area.hovers(curY, 12);
        if (hover) {
            hoveredSection = key;
            Theme.hoverBox(g, area.x() + 1, curY - 2, area.width() - 3, 13);
        }
        g.drawString(font, foldedSections.contains(key) ? "▶" : "▼", x, curY, Theme.FAINT, false);
        String name = text(labelKey).toUpperCase(Locale.ROOT);
        g.drawString(font, name, x + 10, curY, hover ? Theme.TEXT : color, false);
        g.drawString(font, String.valueOf(count), x + 14 + font.width(name), curY, Theme.FAINT, false);
        g.drawString(font, right, area.x() + area.width() - 10 - font.width(right), curY, Theme.FAINT, false);
        return curY + 14;
    }

    private int renderStackSection(Area area, int curY, String key, String labelKey, String emptyKey, Map<CoreModelRecipe.Stack, Double> stacks, double sign, int rateColor, Toggle noBatchRun, Toggle hasActionButton, Side side) {
        curY = renderSectionHeader(area, curY, key, rateColor, labelKey, stacks.size(), ClientGuiFormat.getActiveTimeUnit().suffix);
        if (foldedSections.contains(key)) return curY;
        if (stacks.isEmpty() && emptyKey != null) {
            area.graphics().drawString(area.font(), text(emptyKey), area.x() + 18, curY + 2, Theme.FAINT, false);
            curY += 14;
        }
        for (var entry : stacks.entrySet()) {
            if (area.shows(curY)) { renderSummaryRow(area, key, curY, entry.getKey(), sign * entry.getValue(), rateColor, noBatchRun, hasActionButton, side); }
            curY += 18;
        }
        return curY + 2;
    }

    private int renderProblemsSection(Area area, int curY) {
        curY = renderSectionHeader(area, curY, "problems", Theme.PROBLEM, "gui.gtcalcboard.summary.problems", problems.size(), "");
        if (foldedSections.contains("problems")) return curY;
        Font font = area.font();
        for (Problem p : problems) {
            if (area.shows(curY)) {
                if (area.hovers(curY, 14)) {
                    hoveredProblem = p;
                    Theme.hoverBox(area.graphics(), area.x() + 1, curY - 1, area.width() - 3, 18);
                }
                String right = p.reason() == null ? "" : p.reason().kind() == CoreSolver.Reason.Kind.DEAD_LOOP ? text("gui.gtcalcboard.reason.loop") : p.reason().percent() + "%";
                int rightW = font.width(right);
                int textX = area.x() + 18;
                if (p.reason() != null && p.reason().port() >= 0) {
                    ClientRender.Ingredients.render(area.graphics(), p.node().inputs.get(p.reason().port()), textX, curY);
                    textX += 20;
                }
                String name = font.plainSubstrByWidth(p.node().getMachineDisplayName(), area.x() + area.width() - 14 - rightW - textX);
                area.graphics().drawString(font, name, textX, curY + 4, Theme.TEXT, false);
                area.graphics().drawString(font, right, area.x() + area.width() - 10 - rightW, curY + 4, p.reason() == null ? Theme.PROBLEM : ClientRenderCard.reasonColor(p.reason()), false);
            }
            curY += 18;
        }
        return curY + 2;
    }

    /** Who makes and takes power, one card a row: "32 EU/t · 1A LV", or the steam a steam machine burns. */
    private int renderPowerSection(Area area, int curY) {
        curY = renderSectionHeader(area, curY, "power", Theme.WIRE_POWER, "gui.gtcalcboard.summary.power", powerRows.size(), CoreUtil.Numbers.formatCompactNumber(Math.abs(lastSummary.totalEUt())) + " EU/t");
        if (foldedSections.contains("power")) return curY;
        Font font = area.font();
        for (var row : powerRows) {
            if (area.shows(curY)) {
                if (area.hovers(curY, 12)) {
                    hoveredPowerRow = row;
                    Theme.hoverBox(area.graphics(), area.x() + 1, curY - 1, area.width() - 3, 13);
                }
                boolean maker = row.flow() == CoreModelTypes.PowerFlow.GENERATOR;
                var tier = or(row.node().getTargetTier(), CoreModelTypes.Voltage.LV);
                String value = (maker ? "+" : "") + (row.steam() != null ? ClientGuiFormat.formatRate(row.steamRate(), row.steam()) : CoreUtil.Numbers.formatCompactNumber(row.eut()) + " EU/t · " + CoreUtil.Numbers.formatAmps(row.eut() / tier.voltage, tier));
                int valueW = font.width(value);
                area.graphics().drawString(font, font.plainSubstrByWidth(row.node().getMachineDisplayName(), area.width() - valueW - 34), area.x() + 18, curY + 2, Theme.TEXT, false);
                area.graphics().drawString(font, value, area.x() + area.width() - 10 - valueW, curY + 2, row.steam() != null ? Theme.WIRE_POWER : maker ? Theme.POWER : Theme.OUTPUT, false);
            }
            curY += 14;
        }
        return curY + 2;
    }

    private int renderMachinesSection(Area area, int curY, CoreSolverSummary.Balance summary) {
        curY = renderSectionHeader(area, curY, "machines", Theme.TEXT, "gui.gtcalcboard.summary.machines", summary.totalMachineCount(), "");
        if (foldedSections.contains("machines")) return curY;
        Font font = area.font();
        for (var entry : summary.machineBreakdown().entrySet()) {
            if (area.shows(curY)) {
                if (area.hovers(curY, 12)) {
                    hoveredMachineName = entry.getKey();
                    Theme.hoverBox(area.graphics(), area.x() + 1, curY - 1, area.width() - 3, 13);
                }
                String count = "×" + entry.getValue();
                int countW = font.width(count);
                String name = font.plainSubstrByWidth(entry.getKey(), area.width() - countW - 32);
                area.graphics().drawString(font, name, area.x() + 18, curY + 2, Theme.TEXT, false);
                area.graphics().drawString(font, count, area.x() + area.width() - 10 - countW, curY + 2, Theme.MUTED, false);
            }
            curY += 14;
        }
        return curY + 2;
    }
}
