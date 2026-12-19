package com.gtceu.calcboard;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Overlay panel widget displaying real-time power balance, machine statistics,
 * external raw materials, and net products for the active board page.
 */
public class ClientGuiSummary {
    public static final int WIDTH = 240;
    private final ClientGui.ScreenContext screen;
    private boolean collapsed = false;
    private double scrollY = 0;
    private double maxScrollY = 0;

    private ApiModelRecipe.Stack hoveredStack = null;
    private double hoveredRate = 0.0;
    private boolean hoveredPower = false;
    private boolean hoveredStress = false;
    private boolean hoveredFusion = false;
    private final java.util.Set<String> foldedSections = new java.util.HashSet<>(java.util.Set.of("inside"));
    private ApiModelRecipe.Stack hoveredActionStack = null;
    private boolean hoveredActionIsRestore = false;
    private String hoveredSection = null;
    private boolean hoveredStackIsInput = false;
    private boolean hoveredStackIsVoid = false;
    private ApiSolverSummary.Balance lastSummary = null;

    private int rightOffset = 0;

    public ClientGuiSummary() {
        this(null);
    }

    public ClientGuiSummary(ClientGui.ScreenContext screen) {
        this.screen = screen;
    }

    public int getRightOffset() {
        return rightOffset;
    }

    public void setRightOffset(int rightOffset) {
        this.rightOffset = Math.max(0, rightOffset);
    }

    public boolean isCollapsed() {
        return collapsed;
    }

    public void setCollapsed(boolean collapsed) {
        this.collapsed = collapsed;
        ApiStorage.getInstance().setSummaryOverlayCollapsed(collapsed);
    }

    public void toggle() {
        this.collapsed = !this.collapsed;
        if (collapsed) {
            scrollY = 0;
        }
        ApiStorage.getInstance().setSummaryOverlayCollapsed(this.collapsed);
        if (screen != null) {
            screen.onSummaryOverlayToggled();
        } else if (Minecraft.getInstance().screen instanceof ClientGui.ScreenContext bs) {
            bs.onSummaryOverlayToggled();
        }
    }

    public static int getEffectiveWidth(int screenWidth) {
        return getEffectiveWidth(screenWidth, 0);
    }

    public static int getEffectiveWidth(int screenWidth, int rightOffset) {
        int avail = screenWidth - rightOffset - 40;
        if (avail < WIDTH) {
            return Math.max(160, avail);
        }
        return WIDTH;
    }

    public int getPanelX(int screenWidth) {
        int effectiveW = getEffectiveWidth(screenWidth, rightOffset);
        int right = (rightOffset > 0) ? (screenWidth - rightOffset - 4) : (screenWidth - 10);
        return Math.max(36, right - effectiveW);
    }

    public int getTabX(int screenWidth) {
        int tabW = 24;
        return (rightOffset > 0) ? (screenWidth - rightOffset - tabW - 4) : (screenWidth - tabW - 4);
    }

    public void render(GuiGraphics graphics, int screenWidth, int screenHeight, ApiSolverSummary.Balance summary, int mouseX, int mouseY) {
        this.lastSummary = summary;
        Font font = Minecraft.getInstance().font;

        graphics.pose().pushPose();
        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();

        int effectiveW = getEffectiveWidth(screenWidth, rightOffset);
        int x = getPanelX(screenWidth);
        int y = 66;
        int height = screenHeight - 74;
        hoveredStack = null;

        if (collapsed) {
            int tabW = 24;
            int tabH = 50;
            int tabX = getTabX(screenWidth);
            graphics.fill(tabX, y, tabX + tabW, y + tabH, 0xEE1E2430);
            graphics.renderOutline(tabX, y, tabW, tabH, 0xFF3D4B66);
            graphics.drawCenteredString(font, "⚡", tabX + tabW / 2, y + 8, 0xFFFFAA00);
            graphics.drawCenteredString(font, "«", tabX + tabW / 2, y + 24, 0xFFAAAAAA);
            graphics.pose().popPose();
            return;
        }

        hoveredStack = null;
        hoveredStackIsVoid = false;
        hoveredRate = 0.0;
        hoveredActionStack = null;
        hoveredActionIsRestore = false;
        hoveredSection = null;

        // Panel Background
        graphics.fill(x, y, x + effectiveW, y + height, 0xEE1A1E26);
        graphics.renderOutline(x, y, effectiveW, height, 0xFF3D4455);

        // 1. Fixed Header Title
        graphics.fill(x, y, x + effectiveW, y + 22, 0xFF242934);
        int selCount = (screen != null) ? screen.getSelectedNodeIds().size() : 0;
        String titleStr = (selCount > 0)
                ? "§6⚡ " + Component.translatable("gui.gtcalcboard.summary").getString() + " §b(" + selCount + ")"
                : "§6⚡ " + Component.translatable("gui.gtcalcboard.summary").getString();
        graphics.drawString(font, titleStr, x + 8, y + 7, 0xFFFFFFFF, false);

        // Collapse button [>>]
        graphics.drawString(font, "»", x + effectiveW - 16, y + 7, 0xFFAAAAAA, false);

        // 2. Fixed Total Power, Stress & Machines Section
        int curHeaderY = y + 26;

        // EU Power Section (Average & Peak Lines)
        boolean showEU = Math.abs(summary.totalEUt()) > 0.001 || Math.abs(summary.peakEUt()) > 0.001 || (summary.totalSU() == 0 && summary.totalFE() == 0);
        int powerY = curHeaderY;
        if (showEU) {
            boolean isGen = summary.totalEUt() < -0.001;
            String avgLabel = (isGen ? "§a" : "§e") + Component.translatable(isGen ? "gui.gtcalcboard.avg_gen" : "gui.gtcalcboard.avg_power").getString();
            String avgEutStr = ApiStorage.getInstance().getPowerDisplayMode().formatSummaryPower(summary.totalEUt(), summary.highestVoltageTier());
            curHeaderY = renderPowerLine(graphics, font, x, curHeaderY, effectiveW, avgLabel, avgEutStr);

            boolean isPeakGen = summary.peakEUt() < -0.001;
            String peakLabel = (isPeakGen ? "§a" : "§e") + Component.translatable(isPeakGen ? "gui.gtcalcboard.peak_gen" : "gui.gtcalcboard.peak_power").getString();
            String peakEutStr = ApiStorage.getInstance().getPowerDisplayMode().formatSummaryPower(summary.peakEUt(), summary.highestVoltageTier());
            curHeaderY = renderPowerLine(graphics, font, x, curHeaderY, effectiveW, peakLabel, peakEutStr);
        }
        int powerH = Math.max(13, curHeaderY - powerY);

        // Stress Capacity Line
        boolean showSU = Math.abs(summary.totalSU()) > 0.001;
        int stressY = curHeaderY;
        if (showSU) {
            String sLabel = "§6" + Component.translatable("gui.gtcalcboard.total_stress").getString();
            String sValStr = String.format("§f%,.0f SU", summary.totalSU());
            int sLabelW = font.width(sLabel) + 6;
            graphics.drawString(font, sLabel, x + 8, curHeaderY, 0xFFFFFFFF, false);
            graphics.drawString(font, sValStr, x + 8 + sLabelW, curHeaderY, 0xFFFFFFFF, false);
            curHeaderY += 13;
        }

        // Fusion Startup Energy Line
        boolean showFusion = summary.totalFusionStartupEU() > 0;
        int fusionY = curHeaderY;
        if (showFusion) {
            String fLabel = "§d⚛ " + Component.translatable("gui.gtcalcboard.fusion_start_buffer").getString();
            String fValStr = "§f" + ClientGuiFormat.formatCompactNumber(summary.totalFusionStartupEU()) + " EU";
            int fLabelW = font.width(fLabel) + 6;
            graphics.drawString(font, fLabel, x + 8, curHeaderY, 0xFFFFFFFF, false);
            graphics.drawString(font, fValStr, x + 8 + fLabelW, curHeaderY, 0xFFFFFFFF, false);
            curHeaderY += 13;
        }

        hoveredPower = showEU && mouseX >= x + 8 && mouseX <= x + effectiveW - 8 && mouseY >= powerY - 2 && mouseY <= powerY + powerH;
        hoveredStress = showSU && mouseX >= x + 8 && mouseX <= x + effectiveW - 8 && mouseY >= stressY - 2 && mouseY <= stressY + 12;
        hoveredFusion = showFusion && mouseX >= x + 8 && mouseX <= x + effectiveW - 8 && mouseY >= fusionY - 2 && mouseY <= fusionY + 12;

        int headerBottom = curHeaderY + 1;
        graphics.fill(x + 8, headerBottom, x + effectiveW - 8, headerBottom + 1, 0xFF353C4D);

        // Scrolling sections. Their height is measured while drawing, so scrolling uses last frame's height.
        Area area = new Area(graphics, font, x, effectiveW, headerBottom + 4, (y + height) - headerBottom - 8, mouseX, mouseY);
        scrollY = Math.max(0, Math.min(maxScrollY, scrollY));
        ClientGui.Scissor.enableScissor(graphics, x + 1, area.top, x + effectiveW - 1, area.top + area.height);

        int curY = area.top - (int) scrollY;
        curY = renderStackSection(area, curY, "inputs", "§c«", "gui.gtcalcboard.raw_inputs", "gui.gtcalcboard.summary.no_inputs",
                summary.rawInputs(), -1, 0xFFFF5555, false, false, true);
        curY = renderStackSection(area, curY, "outputs", "§a»", "gui.gtcalcboard.net_outputs", "gui.gtcalcboard.summary.no_outputs",
                summary.netOutputs(), 1, 0xFF55FF55, false, true, false);
        // Rows here can't open the batch calculator: nothing enters or leaves the page.
        curY = renderStackSection(area, curY, "inside", "§b⟳", "gui.gtcalcboard.summary.used_inside", "gui.gtcalcboard.summary.none_inside",
                summary.usedInside(), 1, 0xFF7DD3FC, true, false, false);
        if (summary.hasVoidedOutputs()) {
            curY = renderStackSection(area, curY, "voided", "§d\uD83D\uDDD1", "gui.gtcalcboard.voided_outputs", null,
                    summary.voidedOutputs(), 1, 0xFFC084FC, true, true, false);
        }
        curY = renderMachinesSection(area, curY, summary);

        ClientGui.Scissor.disableScissor(graphics);

        int totalContentH = curY + (int) scrollY - area.top;
        maxScrollY = Math.max(0, totalContentH - area.height);
        if (maxScrollY > 0) {
            int sbX = x + effectiveW - 5;
            graphics.fill(sbX, area.top, sbX + 3, area.top + area.height, 0x55000000);
            int thumbH = Math.max(16, (int) ((double) area.height / totalContentH * area.height));
            int thumbY = area.top + (int) ((Math.min(scrollY, maxScrollY) / maxScrollY) * (area.height - thumbH));
            graphics.fill(sbX, thumbY, sbX + 3, thumbY + thumbH, 0xFFAAAAAA);
        }

        graphics.pose().popPose();
    }

    private void renderSummaryRow(GuiGraphics graphics, Font font, int x, int y, ApiModelRecipe.Stack stack, double rate, int rateColor, int mouseX, int mouseY, int contentY, int contentH, int panelW, boolean isVoidSection, boolean hasActionButton, boolean isInput) {
        ClientRender.Ingredients.render(graphics, stack, x + 8, y - 2);

        String ratePrefix = rate > 0 ? "+" : "";
        String rateStr = ratePrefix + formatRate(rate, stack);
        int rateW = font.width(rateStr);

        int textPaddingRight = hasActionButton ? 18 : 0;
        graphics.drawString(font, rateStr, x + panelW - 10 - rateW - textPaddingRight, y + 2, rateColor, false);

        int maxNameW = Math.max(20, panelW - rateW - 46 - textPaddingRight);
        String name = font.plainSubstrByWidth(stack.getDisplayName(), maxNameW);
        graphics.drawString(font, "§f" + name, x + 26, y + 2, 0xFFFFFFFF, false);

        if (hasActionButton) {
            int btnX = x + panelW - 22;
            int btnY = y;
            boolean btnHover = mouseX >= btnX && mouseX <= btnX + 14 && mouseY >= btnY && mouseY <= btnY + 13 && mouseY >= contentY && mouseY <= contentY + contentH;
            if (btnHover) {
                graphics.fill(btnX - 1, btnY - 1, btnX + 14, btnY + 13, 0x44FFFFFF);
                hoveredActionStack = stack;
                hoveredActionIsRestore = isVoidSection;
            }
            String btnIcon = isVoidSection ? "§a↩" : "§d✖";
            graphics.drawString(font, btnIcon, btnX + 2, btnY + 2, 0xFFFFFFFF, false);
        }

        // Check if hovered
        if (mouseX >= x + 8 && mouseX <= x + panelW - 8 && mouseY >= y && mouseY <= y + 14 && mouseY >= contentY && mouseY <= contentY + contentH) {
            hoveredStack = stack;
            hoveredRate = rate;
            hoveredStackIsInput = isInput;
            hoveredStackIsVoid = isVoidSection;
        }
    }

    private int renderPowerLine(GuiGraphics graphics, Font font, int x, int curY, int effectiveW, String label, String valStr) {
        int labelW = font.width(label) + 6;
        int valW = font.width(valStr);
        if (labelW + valW <= effectiveW - 16) {
            graphics.drawString(font, label, x + 8, curY, 0xFFFFFFFF, false);
            graphics.drawString(font, valStr, x + effectiveW - 8 - valW, curY, 0xFFFFFFFF, false);
            return curY + 13;
        }
        graphics.drawString(font, label, x + 8, curY, 0xFFFFFFFF, false);
        curY += 11;
        graphics.drawString(font, "  " + valStr, x + 8, curY, 0xFFFFFFFF, false);
        return curY + 13;
    }

    public void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        if (hoveredPower && lastSummary != null) {
            List<Component> tooltip = new ArrayList<>();
            tooltip.add(Component.literal("§6⚡ " + Component.translatable("gui.gtcalcboard.power_summary").getString()));

            int selCount = (screen != null) ? screen.getSelectedNodeIds().size() : 0;
            if (selCount > 0) {
                tooltip.add(Component.literal("§bℹ " + Component.translatable("gui.gtcalcboard.tooltip.selection_summary_hint", selCount).getString()));
            }

            var tier = lastSummary.highestVoltageTier();
            if (tier == null) tier = com.gtceu.calcboard.ApiModelTypes.Voltage.LV;

            double avgEUt = lastSummary.totalEUt();
            double avgAmps = Math.abs(avgEUt) / (double) tier.getVoltage();
            String avgLabel = Component.translatable(avgEUt < -0.001 ? "gui.gtcalcboard.avg_gen" : "gui.gtcalcboard.avg_power").getString();
            tooltip.add(Component.literal("§e" + avgLabel));
            tooltip.add(Component.literal(String.format(java.util.Locale.ROOT, "  §7EU/t: §f%,.2f EU/t §7| Current: §f%,.4fA %s", avgEUt, avgAmps, tier.getName())));

            double peakEUt = lastSummary.peakEUt();
            double peakAmps = Math.abs(peakEUt) / (double) tier.getVoltage();
            String peakLabel = Component.translatable(peakEUt < -0.001 ? "gui.gtcalcboard.peak_gen" : "gui.gtcalcboard.peak_power").getString();
            tooltip.add(Component.literal("§e" + peakLabel));
            tooltip.add(Component.literal(String.format(java.util.Locale.ROOT, "  §7EU/t: §f%,.2f EU/t §7| Current: §f%,.4fA %s", peakEUt, peakAmps, tier.getName())));

            tooltip.add(Component.literal("§8" + Component.translatable("gui.gtcalcboard.tooltip.power_mode_hint").getString()));
            ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, tooltip, mouseX, mouseY);
            return;
        }

        if (hoveredStress && lastSummary != null) {
            List<Component> tooltip = new ArrayList<>();
            tooltip.add(Component.literal("§6⚙ " + Component.translatable("gui.gtcalcboard.total_stress").getString()));
            double totSU = lastSummary.totalSU();
            if (totSU >= 0) {
                tooltip.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.summary.capacity_surplus", String.format(java.util.Locale.ROOT, "%,.0f", totSU))));
            } else {
                tooltip.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.summary.stress_deficit", String.format(java.util.Locale.ROOT, "%,.0f", -totSU))));
                tooltip.add(Component.literal("§4⚠ " + Component.translatable("gui.gtcalcboard.tooltip.overstressed").getString()));
            }
            ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, tooltip, mouseX, mouseY);
            return;
        }

        if (hoveredFusion && lastSummary != null && lastSummary.totalFusionStartupEU() > 0) {
            List<Component> tooltip = new ArrayList<>();
            tooltip.add(Component.literal("§d⚛ " + Component.translatable("gui.gtcalcboard.fusion_start_buffer_title").getString()));
            tooltip.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.badge.required_ignition_energy", String.format(java.util.Locale.ROOT, "§e%,d", lastSummary.totalFusionStartupEU()))));
            tooltip.add(Component.literal(String.format(java.util.Locale.ROOT, "§7Formatted: §f%s EU", ClientGuiFormat.formatCompactNumber(lastSummary.totalFusionStartupEU()))));
            tooltip.add(Component.literal("§8§m------------------------"));
            tooltip.add(Component.literal("§b" + Component.translatable("gui.gtcalcboard.fusion_breakdown_title").getString()));
            for (Map.Entry<Integer, Integer> entry : lastSummary.fusionTierCounts().entrySet()) {
                int fTier = entry.getKey();
                int count = entry.getValue();
                long tierStartEU = lastSummary.fusionTierStartupEU().getOrDefault(fTier, 0L);
                tooltip.add(Component.literal(String.format(java.util.Locale.ROOT, "§7• Fusion Mk%d: §f%d%s §7(%s EU)",
                        fTier, count, Component.translatable("gui.gtcalcboard.machine_unit").getString(), ClientGuiFormat.formatCompactNumber(tierStartEU))));
            }
            tooltip.add(Component.literal("§8§m------------------------"));
            tooltip.add(Component.literal("§e" + Component.translatable("gui.gtcalcboard.fusion_start_buffer_desc").getString()));
            ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, tooltip, mouseX, mouseY);
            return;
        }

        if (hoveredActionStack != null) {
            String actKey = hoveredActionIsRestore ? "gui.gtcalcboard.tooltip.unmark_void" : "gui.gtcalcboard.tooltip.mark_as_void";
            ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, List.of(Component.translatable(actKey)), mouseX, mouseY);
            return;
        }

        if (hoveredStack != null) {
            List<Component> tooltip = new ArrayList<>();
            tooltip.add(Component.literal(hoveredStack.getDisplayName()));
            String exactRateStr = ClientGuiFormat.formatExactRate(hoveredRate, hoveredStack);
            String ratePrefix = hoveredRate > 0 ? "+" : "";
            tooltip.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.summary.rate", "§f" + ratePrefix + exactRateStr)));
            if (!hoveredStackIsVoid) {
                tooltip.add(Component.literal("§e").append(Component.translatable("gui.gtcalcboard.dialog.batch_run.summary_hint")));
            }
            tooltip.add(Component.literal("§8").append(Component.translatable("gui.gtcalcboard.tooltip.recipes_uses")));
            ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, tooltip, mouseX, mouseY);
        }
    }

    private String formatRate(double rate, ApiModelRecipe.Stack stack) {
        if (stack != null && stack.isStressUnit()) {
            return ClientGuiFormat.formatRate(rate, stack);
        }
        return ClientRenderCard.formatRate(rate, stack != null && stack.isFluid());
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta, int screenWidth, int screenHeight) {
        if (collapsed) return false;

        int effectiveW = getEffectiveWidth(screenWidth, rightOffset);
        int x = getPanelX(screenWidth);
        int y = 66;
        int height = screenHeight - 74;

        if (mouseX >= x && mouseX <= x + effectiveW && mouseY >= y && mouseY <= y + height) {
            if (maxScrollY > 0) {
                scrollY = Math.max(0, Math.min(maxScrollY, scrollY - (delta * 18.0)));
                return true;
            }
        }
        return false;
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
        if (collapsed) {
            int tabW = 24;
            int tabH = 50;
            int tabX = getTabX(screenWidth);
            int y = 66;
            if (mouseX >= tabX && mouseX <= tabX + tabW && mouseY >= y && mouseY <= y + tabH) {
                toggle();
                return true;
            }
            return false;
        }

        int effectiveW = getEffectiveWidth(screenWidth, rightOffset);
        int x = getPanelX(screenWidth);
        int y = 66;

        if (hoveredSection != null && button == 0) {
            if (!foldedSections.remove(hoveredSection)) foldedSections.add(hoveredSection);
            Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.1F));
            return true;
        }

        // Action Button Click (Void or Restore)
        if (hoveredActionStack != null && button == 0) {
            executeVoidAction(hoveredActionStack, hoveredActionIsRestore);
            return true;
        }

        // Header click -> collapse/expand
        if (mouseX >= x && mouseX <= x + effectiveW && mouseY >= y && mouseY <= y + 22) {
            toggle();
            return true;
        }

        // Total Power line click -> cycle power display mode (EU/t <-> Amps <-> Both)
        if (hoveredPower && button == 0) {
            var newMode = ApiStorage.getInstance().cyclePowerDisplayMode();
            Minecraft mc = Minecraft.getInstance();
            mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F));
            ClientGuiWidgets.Notice.show(Component.literal("§e⚡ ").append(Component.translatable("message.gtcalcboard.power_mode_changed", newMode.getDisplayName())));
            return true;
        }

        // Ingredient Row Click -> open batch run calculator
        if (hoveredStack != null && !hoveredStackIsVoid && button == 0) {
            ClientGui.ScreenContext ctx = this.screen;
            if (ctx == null && Minecraft.getInstance().screen instanceof ClientGui.ScreenContext bs) {
                ctx = bs;
            }
            if (ctx != null) {
                ctx.openBatchRunCalculator(hoveredStack, hoveredStackIsInput);
                Minecraft.getInstance().getSoundManager().play(
                        net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F)
                );
                return true;
            }
        }
        return false;
    }

    public ApiModelRecipe.Stack getHoveredStack() {
        return hoveredStack;
    }

    public void setHoveredStack(ApiModelRecipe.Stack hoveredStack) {
        this.hoveredStack = hoveredStack;
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (collapsed || hoveredStack == null || hoveredActionStack != null) {
            return false;
        }
        if (isControlDown(modifiers) || isAltDown(modifiers)) {
            return false;
        }
        if (keyCode == GLFW.GLFW_KEY_R || keyCode == GLFW.GLFW_KEY_U) {
            var adapter = Integration.getActiveAdapter();
            if (adapter == null) {
                return false;
            }
            boolean success = (keyCode == GLFW.GLFW_KEY_R)
                    ? adapter.displayRecipes(hoveredStack)
                    : adapter.displayUses(hoveredStack);
            if (success) {
                ClientTutorial.getInstance().onRecipeLookup();
                return true;
            }
        }
        return false;
    }

    private static boolean isControlDown(int modifiers) {
        if ((modifiers & GLFW.GLFW_MOD_CONTROL) != 0) return true;
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.getWindow() != null && Screen.hasControlDown();
    }

    private static boolean isAltDown(int modifiers) {
        if ((modifiers & GLFW.GLFW_MOD_ALT) != 0) return true;
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.getWindow() != null && Screen.hasAltDown();
    }

    private void executeVoidAction(ApiModelRecipe.Stack stack, boolean restore) {
        ClientGui.ScreenContext ctx = this.screen;
        if (ctx == null && Minecraft.getInstance().screen instanceof ClientGui.ScreenContext bs) {
            ctx = bs;
        }
        if (ctx == null) {
            return;
        }
        ApiModelGraph graph = ctx.getGraph();
        if (graph == null) {
            return;
        }
        boolean changed = updateMatchingOutputPortsVoidState(graph, stack, restore);
        if (changed) {
            ctx.markSummaryDirty();
            Minecraft.getInstance().getSoundManager().play(
                net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                    SoundEvents.UI_BUTTON_CLICK, restore ? 1.4F : 0.9F
                )
            );
        }
    }

    private boolean updateMatchingOutputPortsVoidState(ApiModelGraph graph, ApiModelRecipe.Stack stack, boolean restore) {
        boolean changed = false;
        for (ApiModelNode node : graph.getNodes()) {
            if (node == null || node.isReroute()) {
                continue;
            }
            changed |= updateNodeOutputsVoidState(node, stack, restore);
        }
        return changed;
    }

    private boolean updateNodeOutputsVoidState(ApiModelNode node, ApiModelRecipe.Stack stack, boolean restore) {
        boolean changed = false;
        for (int i = 0; i < node.getOutputs().size(); i++) {
            ApiModelRecipe.Stack out = node.getOutputs().get(i);
            if (out == null || !out.equals(stack)) {
                continue;
            }
            if (restore && node.isOutputPortVoided(i)) {
                node.setOutputPortVoided(i, false);
                changed = true;
            } else if (!restore && !node.isOutputPortVoided(i)) {
                node.setOutputPortVoided(i, true);
                changed = true;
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

    /** Draws a heading with its count and fold arrow. Returns where the rows start, or -1 when folded. */
    private int renderSectionHeader(Area area, int curY, String key, String icon, String labelKey, int count) {
        boolean folded = foldedSections.contains(key);
        String text = icon + " §f" + Component.translatable(labelKey).getString() + " §7(" + count + ") " + (folded ? "▶" : "▼");
        area.graphics().drawString(area.font(), text, area.x() + 8, curY, 0xFFFFFFFF, false);
        if (area.hovers(curY, 12)) hoveredSection = key;
        return curY + 14;
    }

    private int renderStackSection(Area area, int curY, String key, String icon, String labelKey, String emptyKey,
                                   Map<ApiModelRecipe.Stack, Double> stacks, double sign, int rateColor,
                                   boolean noBatchRun, boolean hasActionButton, boolean isInput) {
        curY = renderSectionHeader(area, curY, key, icon, labelKey, stacks.size());
        if (foldedSections.contains(key)) return curY + 4;
        if (stacks.isEmpty() && emptyKey != null) {
            area.graphics().drawString(area.font(), "  §7" + Component.translatable(emptyKey).getString(), area.x() + 8, curY, 0xFF888888, false);
            curY += 14;
        }
        for (Map.Entry<ApiModelRecipe.Stack, Double> entry : stacks.entrySet()) {
            if (area.shows(curY)) {
                renderSummaryRow(area.graphics(), area.font(), area.x(), curY, entry.getKey(), sign * entry.getValue(), rateColor,
                        area.mouseX(), area.mouseY(), area.top(), area.height(), area.width(), noBatchRun, hasActionButton, isInput);
            }
            curY += 16;
        }
        return curY + 6;
    }

    private int renderMachinesSection(Area area, int curY, ApiSolverSummary.Balance summary) {
        curY = renderSectionHeader(area, curY, "machines", "§6▦", "gui.gtcalcboard.summary.machines", summary.totalMachineCount());
        if (foldedSections.contains("machines")) return curY + 4;
        Font font = area.font();
        for (Map.Entry<String, Integer> entry : summary.machineBreakdown().entrySet()) {
            if (area.shows(curY)) {
                String count = "§f×" + entry.getValue();
                int countW = font.width(count);
                String name = font.plainSubstrByWidth(entry.getKey(), area.width() - countW - 28);
                area.graphics().drawString(font, "§7" + name, area.x() + 12, curY, 0xFFFFFFFF, false);
                area.graphics().drawString(font, count, area.x() + area.width() - 10 - countW, curY, 0xFFFFFFFF, false);
            }
            curY += 12;
        }
        return curY + 6;
    }
}
