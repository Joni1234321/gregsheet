package com.gtceu.calcboard;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import com.gtceu.calcboard.ClientGui.Theme;

/**
 * The Overview: a panel docked on the left, under the top bar, with the page's power, inputs, outputs,
 * what is used inside, what is voided, and its machines. Folds to a thin strip.
 */
public class ClientGuiSummary {
    private static final int WIDTH = 240;
    private static final int TOP = 44;
    private static final int TAB_W = 14;

    private final ClientGui.ScreenContext screen;
    private boolean collapsed = false;
    private double scrollY = 0;
    private double maxScrollY = 0;

    private CoreModelRecipe.Stack hoveredStack = null;
    private double hoveredRate = 0.0;
    private boolean hoveredPower = false;
    private boolean hoveredStress = false;
    private boolean hoveredFusion = false;
    private final Set<String> foldedSections = new HashSet<>(Set.of("inside"));
    private CoreModelRecipe.Stack hoveredActionStack = null;
    private boolean hoveredActionIsRestore = false;
    private String hoveredSection = null;
    private boolean hoveredStackIsInput = false;
    private boolean hoveredStackIsVoid = false;
    private CoreSolverSummary.Balance lastSummary = null;

    public ClientGuiSummary(ClientGui.ScreenContext screen) {
        this.screen = screen;
    }

    public boolean isCollapsed() {
        return collapsed;
    }

    public void setCollapsed(boolean collapsed) {
        this.collapsed = collapsed;
        CoreStorage.getInstance().setSummaryOverlayCollapsed(collapsed);
    }

    private void toggle() {
        collapsed = !collapsed;
        if (collapsed) scrollY = 0;
        CoreStorage.getInstance().setSummaryOverlayCollapsed(collapsed);
        screen.onSummaryOverlayToggled();
    }

    private static int panelWidth(int screenWidth) {
        return Math.min(WIDTH, Math.max(160, screenWidth / 3));
    }

    private static int panelX() {
        return ClientGuiWidgets.ActivityBar.BAR_WIDTH;
    }

    private static int panelBottom(int screenHeight) {
        return screenHeight - ClientGuiWidgets.StatusBar.BAR_HEIGHT;
    }

    /** How much of the left edge the panel covers, open or folded. The canvas and left-side widgets start after it. */
    public int reservedWidth(int screenWidth) {
        return collapsed ? TAB_W : panelWidth(screenWidth);
    }

    private static void click(float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, pitch));
    }

    public void render(GuiGraphics graphics, int screenWidth, int screenHeight, CoreSolverSummary.Balance summary, int mouseX, int mouseY) {
        lastSummary = summary;
        Font font = Minecraft.getInstance().font;

        graphics.pose().pushPose();
        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();

        int w = panelWidth(screenWidth);
        int x = panelX();
        int y = TOP;
        int height = panelBottom(screenHeight) - TOP;
        hoveredStack = null;

        if (collapsed) {
            boolean hover = mouseX >= x && mouseX <= x + TAB_W && mouseY >= y && mouseY <= y + height;
            graphics.fill(x, y, x + TAB_W, y + height, hover ? Theme.ROW_HOVER : Theme.PANEL);
            graphics.fill(x + TAB_W - 1, y, x + TAB_W, y + height, Theme.LINE);
            graphics.drawString(font, "»", x + 4, y + 8, hover ? Theme.TEXT : Theme.MUTED, false);
            graphics.pose().popPose();
            return;
        }

        hoveredStackIsVoid = false;
        hoveredRate = 0.0;
        hoveredActionStack = null;
        hoveredActionIsRestore = false;
        hoveredSection = null;

        graphics.fill(x, y, x + w, y + height, Theme.PANEL);
        graphics.fill(x + w - 1, y, x + w, y + height, Theme.LINE);

        // Fixed header: title, then power, stress and fusion lines
        int selCount = screen.getSelectedNodeIds().size();
        String title = Component.translatable("gui.gtcalcboard.summary").getString().toUpperCase(Locale.ROOT);
        graphics.drawString(font, title, x + 8, y + 8, Theme.MUTED, false);
        if (selCount > 0) {
            graphics.drawString(font, "(" + selCount + ")", x + 12 + font.width(title), y + 8, Theme.SELECTED, false);
        }
        boolean foldHover = mouseX >= x + w - 18 && mouseX <= x + w - 4 && mouseY >= y + 4 && mouseY <= y + 18;
        graphics.drawString(font, "«", x + w - 14, y + 8, foldHover ? Theme.TEXT : Theme.MUTED, false);

        int curY = y + 24;
        boolean showEU = Math.abs(summary.totalEUt()) > 0.001 || Math.abs(summary.peakEUt()) > 0.001 || (summary.totalSU() == 0 && summary.totalFE() == 0);
        int powerY = curY;
        if (showEU) {
            curY = renderPowerLine(graphics, font, x, curY, w, summary.totalEUt(), false, summary);
            curY = renderPowerLine(graphics, font, x, curY, w, summary.peakEUt(), true, summary);
        }
        int powerH = Math.max(13, curY - powerY);

        boolean showSU = Math.abs(summary.totalSU()) > 0.001;
        int stressY = curY;
        if (showSU) {
            curY = renderLabelValue(graphics, font, x, curY, "§6" + Component.translatable("gui.gtcalcboard.total_stress").getString(),
                    String.format("§f%,.0f SU", summary.totalSU()));
        }

        boolean showFusion = summary.totalFusionStartupEU() > 0;
        int fusionY = curY;
        if (showFusion) {
            curY = renderLabelValue(graphics, font, x, curY, "§d⚛ " + Component.translatable("gui.gtcalcboard.fusion_start_buffer").getString(),
                    "§f" + ClientGuiFormat.formatCompactNumber(summary.totalFusionStartupEU()) + " EU");
        }

        boolean inX = mouseX >= x + 8 && mouseX <= x + w - 8;
        hoveredPower = showEU && inX && mouseY >= powerY - 2 && mouseY <= powerY + powerH;
        hoveredStress = showSU && inX && mouseY >= stressY - 2 && mouseY <= stressY + 12;
        hoveredFusion = showFusion && inX && mouseY >= fusionY - 2 && mouseY <= fusionY + 12;

        int headerBottom = curY + 1;
        graphics.fill(x + 8, headerBottom, x + w - 8, headerBottom + 1, Theme.LINE);

        // Scrolling sections. Their height is measured while drawing, so scrolling uses last frame's height.
        Area area = new Area(graphics, font, x, w, headerBottom + 4, (y + height) - headerBottom - 8, mouseX, mouseY);
        scrollY = Math.max(0, Math.min(maxScrollY, scrollY));
        ClientGui.Scissor.enableScissor(graphics, x + 1, area.top, x + w - 1, area.top + area.height);

        curY = area.top - (int) scrollY;
        curY = renderStackSection(area, curY, "inputs", "gui.gtcalcboard.raw_inputs", "gui.gtcalcboard.summary.no_inputs",
                summary.rawInputs(), -1, Theme.INPUT, false, false, true);
        curY = renderStackSection(area, curY, "outputs", "gui.gtcalcboard.net_outputs", "gui.gtcalcboard.summary.no_outputs",
                summary.netOutputs(), 1, Theme.OUTPUT, false, true, false);
        // Rows here can't open the batch calculator: nothing enters or leaves the page.
        curY = renderStackSection(area, curY, "inside", "gui.gtcalcboard.summary.used_inside", "gui.gtcalcboard.summary.none_inside",
                summary.usedInside(), 1, Theme.MUTED, true, false, false);
        if (summary.hasVoidedOutputs()) {
            curY = renderStackSection(area, curY, "voided", "gui.gtcalcboard.voided_outputs", null,
                    summary.voidedOutputs(), 1, Theme.VOIDED, true, true, false);
        }
        curY = renderMachinesSection(area, curY, summary);

        ClientGui.Scissor.disableScissor(graphics);

        int totalContentH = curY + (int) scrollY - area.top;
        maxScrollY = Math.max(0, totalContentH - area.height);
        if (maxScrollY > 0) {
            int sbX = x + w - 5;
            graphics.fill(sbX, area.top, sbX + 3, area.top + area.height, Theme.BAR);
            int thumbH = Math.max(16, (int) ((double) area.height / totalContentH * area.height));
            int thumbY = area.top + (int) ((Math.min(scrollY, maxScrollY) / maxScrollY) * (area.height - thumbH));
            graphics.fill(sbX, thumbY, sbX + 3, thumbY + thumbH, Theme.HOVER_LINE);
        }

        graphics.pose().popPose();
    }

    /** Average or peak power. The value goes on its own line when the panel is too narrow. */
    private int renderPowerLine(GuiGraphics graphics, Font font, int x, int curY, int w, double eut, boolean peak, CoreSolverSummary.Balance summary) {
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

    private static String powerLabel(double eut, boolean peak) {
        boolean gen = eut < -0.001;
        return Component.translatable(peak ? (gen ? "gui.gtcalcboard.peak_gen" : "gui.gtcalcboard.peak_power")
                : (gen ? "gui.gtcalcboard.avg_gen" : "gui.gtcalcboard.avg_power")).getString();
    }

    private static int renderLabelValue(GuiGraphics graphics, Font font, int x, int curY, String label, String value) {
        graphics.drawString(font, label, x + 8, curY, 0xFFFFFFFF, false);
        graphics.drawString(font, value, x + 8 + font.width(label) + 6, curY, 0xFFFFFFFF, false);
        return curY + 13;
    }

    private void renderSummaryRow(Area area, int y, CoreModelRecipe.Stack stack, double rate, int rateColor,
                                  boolean isVoidSection, boolean hasActionButton, boolean isInput) {
        GuiGraphics graphics = area.graphics();
        Font font = area.font();
        int x = area.x(), panelW = area.width(), mouseX = area.mouseX(), mouseY = area.mouseY();
        boolean inContent = mouseY >= area.top() && mouseY <= area.top() + area.height();
        if (inContent && mouseX >= x + 1 && mouseX <= x + panelW - 2 && mouseY >= y - 1 && mouseY <= y + 16) {
            graphics.fill(x + 1, y - 1, x + panelW - 2, y + 17, Theme.ROW_HOVER);
        }
        ClientRender.Ingredients.render(graphics, stack, x + 18, y);

        String rateStr = (rate > 0 ? "+" : "") + withoutTimeUnit(ClientGuiFormat.formatRate(rate, stack));
        int rateW = font.width(rateStr);
        int padRight = hasActionButton ? 18 : 0;
        graphics.drawString(font, rateStr, x + panelW - 10 - rateW - padRight, y + 4, rateColor, false);
        String name = font.plainSubstrByWidth(stack.getDisplayName(), Math.max(20, panelW - rateW - 56 - padRight));
        graphics.drawString(font, name, x + 38, y + 4, Theme.TEXT, false);

        if (hasActionButton) {
            int btnX = x + panelW - 22;
            if (inContent && mouseX >= btnX && mouseX <= btnX + 14 && mouseY >= y && mouseY <= y + 15) {
                graphics.fill(btnX - 1, y + 1, btnX + 14, y + 15, 0x22FFFFFF);
                hoveredActionStack = stack;
                hoveredActionIsRestore = isVoidSection;
            }
            graphics.drawString(font, isVoidSection ? "↩" : "✖", btnX + 2, y + 4, isVoidSection ? Theme.POWER : Theme.VOIDED, false);
        }

        if (inContent && mouseX >= x + 1 && mouseX <= x + panelW - 2 && mouseY >= y - 1 && mouseY <= y + 16) {
            hoveredStack = stack;
            hoveredRate = rate;
            hoveredStackIsInput = isInput;
            hoveredStackIsVoid = isVoidSection;
        }
    }

    public void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        List<Component> tooltip = new ArrayList<>();
        if (hoveredPower && lastSummary != null) {
            tooltip.add(Component.literal("§6⚡ " + Component.translatable("gui.gtcalcboard.power_summary").getString()));
            int selCount = screen.getSelectedNodeIds().size();
            if (selCount > 0) {
                tooltip.add(Component.literal("§bℹ " + Component.translatable("gui.gtcalcboard.tooltip.selection_summary_hint", selCount).getString()));
            }
            var tier = lastSummary.highestVoltageTier();
            if (tier == null) tier = CoreModelTypes.Voltage.LV;
            for (boolean peak : new boolean[]{false, true}) {
                double eut = peak ? lastSummary.peakEUt() : lastSummary.totalEUt();
                double amps = Math.abs(eut) / (double) tier.getVoltage();
                tooltip.add(Component.literal("§e" + powerLabel(eut, peak)));
                tooltip.add(Component.literal(String.format(Locale.ROOT, "  §7EU/t: §f%,.2f EU/t §7| Current: §f%,.4fA %s", eut, amps, tier.getName())));
            }
            tooltip.add(Component.literal("§8" + Component.translatable("gui.gtcalcboard.tooltip.power_mode_hint").getString()));
        } else if (hoveredStress && lastSummary != null) {
            tooltip.add(Component.literal("§6⚙ " + Component.translatable("gui.gtcalcboard.total_stress").getString()));
            double totSU = lastSummary.totalSU();
            String amount = String.format(Locale.ROOT, "%,.0f", Math.abs(totSU));
            if (totSU >= 0) {
                tooltip.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.summary.capacity_surplus", amount)));
            } else {
                tooltip.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.summary.stress_deficit", amount)));
                tooltip.add(Component.literal("§4⚠ " + Component.translatable("gui.gtcalcboard.tooltip.overstressed").getString()));
            }
        } else if (hoveredFusion && lastSummary != null && lastSummary.totalFusionStartupEU() > 0) {
            tooltip.add(Component.literal("§d⚛ " + Component.translatable("gui.gtcalcboard.fusion_start_buffer_title").getString()));
            tooltip.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.badge.required_ignition_energy", String.format(Locale.ROOT, "§e%,d", lastSummary.totalFusionStartupEU()))));
            tooltip.add(Component.literal(String.format(Locale.ROOT, "§7Formatted: §f%s EU", ClientGuiFormat.formatCompactNumber(lastSummary.totalFusionStartupEU()))));
            tooltip.add(Component.literal("§8§m------------------------"));
            tooltip.add(Component.literal("§b" + Component.translatable("gui.gtcalcboard.fusion_breakdown_title").getString()));
            String unit = Component.translatable("gui.gtcalcboard.machine_unit").getString();
            lastSummary.fusionTierCounts().forEach((fTier, count) -> tooltip.add(Component.literal(String.format(Locale.ROOT, "§7• Fusion Mk%d: §f%d%s §7(%s EU)",
                    fTier, count, unit, ClientGuiFormat.formatCompactNumber(lastSummary.fusionTierStartupEU().getOrDefault(fTier, 0L))))));
            tooltip.add(Component.literal("§8§m------------------------"));
            tooltip.add(Component.literal("§e" + Component.translatable("gui.gtcalcboard.fusion_start_buffer_desc").getString()));
        } else if (hoveredActionStack != null) {
            tooltip.add(Component.translatable(hoveredActionIsRestore ? "gui.gtcalcboard.tooltip.unmark_void" : "gui.gtcalcboard.tooltip.mark_as_void"));
        } else if (hoveredStack != null) {
            tooltip.add(Component.literal(hoveredStack.getDisplayName()));
            String rate = (hoveredRate > 0 ? "+" : "") + ClientGuiFormat.formatExactRate(hoveredRate, hoveredStack);
            tooltip.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.summary.rate", "§f" + rate)));
            if (!hoveredStackIsVoid) {
                tooltip.add(Component.literal("§e").append(Component.translatable("gui.gtcalcboard.dialog.batch_run.summary_hint")));
            }
            tooltip.add(Component.literal("§8").append(Component.translatable("gui.gtcalcboard.tooltip.recipes_uses")));
        } else {
            return;
        }
        ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, tooltip, mouseX, mouseY);
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta, int screenWidth, int screenHeight) {
        if (collapsed) return false;
        int x = panelX();
        if (mouseX < x || mouseX > x + panelWidth(screenWidth) || mouseY < TOP || mouseY > panelBottom(screenHeight)) return false;
        scrollY = Math.max(0, Math.min(maxScrollY, scrollY - delta * 18.0));
        return true;
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
        if (collapsed) {
            int x = panelX();
            if (mouseX >= x && mouseX <= x + TAB_W && mouseY >= TOP && mouseY <= panelBottom(screenHeight)) {
                toggle();
                return true;
            }
            return false;
        }

        if (hoveredSection != null && button == 0) {
            if (!foldedSections.remove(hoveredSection)) foldedSections.add(hoveredSection);
            click(1.1F);
            return true;
        }

        if (hoveredActionStack != null && button == 0) {
            CoreModelGraph graph = screen.getGraph();
            if (graph != null && setVoided(graph, hoveredActionStack, !hoveredActionIsRestore)) {
                screen.markSummaryDirty();
                click(hoveredActionIsRestore ? 1.4F : 0.9F);
            }
            return true;
        }

        // Header click folds the panel. The rest of the panel swallows clicks, so they don't reach the board.
        int x = panelX();
        if (mouseX >= x && mouseX <= x + panelWidth(screenWidth) && mouseY >= TOP && mouseY <= TOP + 20) {
            toggle();
            return true;
        }

        // Power line click cycles the power display mode (EU/t, Amps, both)
        if (hoveredPower && button == 0) {
            var newMode = CoreStorage.getInstance().cyclePowerDisplayMode();
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F));
            ClientGuiWidgets.Notice.show(Component.literal("§e⚡ ").append(Component.translatable("message.gtcalcboard.power_mode_changed", newMode.getDisplayName())));
            return true;
        }

        // Ingredient row click opens the batch run calculator
        if (hoveredStack != null && !hoveredStackIsVoid && button == 0) {
            screen.openBatchRunCalculator(hoveredStack, hoveredStackIsInput);
            click(1.0F);
            return true;
        }
        return mouseX >= x && mouseX <= x + panelWidth(screenWidth) && mouseY >= TOP && mouseY <= panelBottom(screenHeight);
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (collapsed || hoveredStack == null || hoveredActionStack != null) return false;
        if ((modifiers & GLFW.GLFW_MOD_CONTROL) != 0 || Screen.hasControlDown()
                || (modifiers & GLFW.GLFW_MOD_ALT) != 0 || Screen.hasAltDown()) return false;
        if (keyCode != GLFW.GLFW_KEY_R && keyCode != GLFW.GLFW_KEY_U) return false;
        var adapter = Viewer.getActiveAdapter();
        if (adapter == null) return false;
        boolean success = keyCode == GLFW.GLFW_KEY_R ? adapter.displayRecipes(hoveredStack) : adapter.displayUses(hoveredStack);
        if (success) ClientTutorial.getInstance().onRecipeLookup();
        return success;
    }

    /** Marks every matching machine output on the page as voided, or not. Returns whether anything changed. */
    private static boolean setVoided(CoreModelGraph graph, CoreModelRecipe.Stack stack, boolean voided) {
        boolean changed = false;
        for (CoreModelNode node : graph.getNodes()) {
            if (node == null || node.isReroute()) continue;
            for (int i = 0; i < node.getOutputs().size(); i++) {
                CoreModelRecipe.Stack out = node.getOutputs().get(i);
                if (out != null && out.equals(stack) && node.isOutputPortVoided(i) != voided) {
                    node.setOutputPortVoided(i, voided);
                    changed = true;
                }
            }
        }
        return changed;
    }

    /** What the scrolling part of the panel needs to draw a row. */
    private record Area(GuiGraphics graphics, Font font, int x, int width, int top, int height, int mouseX, int mouseY) {
        boolean shows(int rowY) {
            return rowY >= top - 16 && rowY <= top + height;
        }

        boolean hovers(int rowY, int rowH) {
            return mouseX >= x + 8 && mouseX <= x + width - 8 && mouseY >= rowY - 2 && mouseY <= rowY + rowH
                    && mouseY >= top && mouseY <= top + height;
        }
    }

    /** A rate with the time unit taken off, since each section heading shows it. */
    private static String withoutTimeUnit(String rate) {
        String suffix = ClientGuiFormat.getActiveTimeUnit().getSuffix();
        return rate.endsWith(suffix) ? rate.substring(0, rate.length() - suffix.length()) : rate;
    }

    /** "▼ INPUTS 2 ... /s": fold arrow, coloured name, count, and the unit on the right. Returns where the rows start. */
    private int renderSectionHeader(Area area, int curY, String key, int color, String labelKey, int count, String right) {
        Font font = area.font();
        GuiGraphics g = area.graphics();
        int x = area.x() + 6;
        curY += 4;
        boolean hover = area.hovers(curY, 12);
        if (hover) hoveredSection = key;
        g.drawString(font, foldedSections.contains(key) ? "▶" : "▼", x, curY, Theme.FAINT, false);
        String name = Component.translatable(labelKey).getString().toUpperCase(Locale.ROOT);
        g.drawString(font, name, x + 10, curY, hover ? Theme.TEXT : color, false);
        g.drawString(font, String.valueOf(count), x + 14 + font.width(name), curY, Theme.FAINT, false);
        g.drawString(font, right, area.x() + area.width() - 10 - font.width(right), curY, Theme.FAINT, false);
        return curY + 14;
    }

    private int renderStackSection(Area area, int curY, String key, String labelKey, String emptyKey,
                                   Map<CoreModelRecipe.Stack, Double> stacks, double sign, int rateColor,
                                   boolean noBatchRun, boolean hasActionButton, boolean isInput) {
        curY = renderSectionHeader(area, curY, key, rateColor, labelKey, stacks.size(), ClientGuiFormat.getActiveTimeUnit().getSuffix());
        if (foldedSections.contains(key)) return curY;
        if (stacks.isEmpty() && emptyKey != null) {
            area.graphics().drawString(area.font(), Component.translatable(emptyKey).getString(), area.x() + 18, curY + 2, Theme.FAINT, false);
            curY += 14;
        }
        for (Map.Entry<CoreModelRecipe.Stack, Double> entry : stacks.entrySet()) {
            if (area.shows(curY)) {
                renderSummaryRow(area, curY, entry.getKey(), sign * entry.getValue(), rateColor, noBatchRun, hasActionButton, isInput);
            }
            curY += 18;
        }
        return curY + 2;
    }

    private int renderMachinesSection(Area area, int curY, CoreSolverSummary.Balance summary) {
        String power = ClientGuiFormat.formatCompactNumber(Math.abs(summary.totalEUt())) + " EU/t";
        curY = renderSectionHeader(area, curY, "machines", Theme.TEXT, "gui.gtcalcboard.summary.machines", summary.totalMachineCount(), power);
        if (foldedSections.contains("machines")) return curY;
        Font font = area.font();
        for (Map.Entry<String, Integer> entry : summary.machineBreakdown().entrySet()) {
            if (area.shows(curY)) {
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
