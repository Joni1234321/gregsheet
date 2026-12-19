package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

public final class ClientDialogMachineViews {
    private ClientDialogMachineViews() {}

    /**
     * Configuration view for editing Bacterial Hydrocarbon Harvester production and metabolism tiers in ClientDialogMachine.
     */
    public static class Bacteria {

        private final ClientDialogMachine dialog;

        public Bacteria(ClientDialogMachine dialog) {
            this.dialog = dialog;
        }

        public void render(GuiGraphics graphics, Font font, ApiModelNode node, int startX, int startY, int width, int height, int mouseX, int mouseY) {
            int leftW = 210;
            renderLeftPanel(graphics, font, node, startX, startY, leftW, height, mouseX, mouseY);

            int rightX = startX + leftW + 4;
            int rightW = width - leftW - 4;
            renderRightPanel(graphics, font, node, rightX, startY, rightW, height, mouseX, mouseY);
        }

        private void renderLeftPanel(GuiGraphics graphics, Font font, ApiModelNode node, int startX, int startY, int leftW, int height, int mouseX, int mouseY) {
            graphics.fill(startX, startY, startX + leftW, startY + height, 0xFF14161E);
            graphics.renderOutline(startX, startY, leftW, height, 0xFF2D3342);

            graphics.drawString(font, "§d✦ " + Component.translatable("gui.gtcalcboard.bacteria_stats.title").getString(), startX + 6, startY + 6, 0xFFFFFFFF, false);

            int prod = CompatStart.Bacteria.getProduction(node);
            int meta = CompatStart.Bacteria.getMetabolism(node);

            renderProductionControl(graphics, font, prod, startX + 6, startY + 22, leftW - 12, mouseX, mouseY);
            renderMetabolismControl(graphics, font, meta, startX + 6, startY + 64, leftW - 12, mouseX, mouseY);

            graphics.fill(startX + 6, startY + 112, startX + leftW - 6, startY + 113, 0xFF2D3342);

            renderPresetSection(graphics, font, startX + 6, startY + 118, leftW - 12, mouseX, mouseY);
        }

        private void renderProductionControl(GuiGraphics graphics, Font font, int prod, int x, int y, int w, int mouseX, int mouseY) {
            String prodTitle = Component.translatable("gui.gtcalcboard.bacteria_stats.production").getString();
            graphics.drawString(font, "§f" + prodTitle + ": " + formatStatBar(prod, true), x, y, 0xFFFFFFFF, false);

            int btnY = y + 12;
            renderStepperButton(graphics, font, "-", x, btnY, 20, 14, mouseX, mouseY);
            graphics.drawString(font, "§e" + prod + " / 5", x + 30, btnY + 3, 0xFFFFFFFF, false);
            renderStepperButton(graphics, font, "+", x + 68, btnY, 20, 14, mouseX, mouseY);

            String multText = String.format(Locale.ROOT, "%,dx", prod);
            String desc = Component.translatable("gui.gtcalcboard.bacteria_stats.production_desc", multText).getString();
            graphics.drawString(font, "§7" + desc, x, y + 28, 0xFFAAAAAA, false);
        }

        private void renderMetabolismControl(GuiGraphics graphics, Font font, int meta, int x, int y, int w, int mouseX, int mouseY) {
            String metaTitle = Component.translatable("gui.gtcalcboard.bacteria_stats.metabolism").getString();
            graphics.drawString(font, "§f" + metaTitle + ": " + formatStatBar(meta, false), x, y, 0xFFFFFFFF, false);

            int btnY = y + 12;
            renderStepperButton(graphics, font, "-", x, btnY, 20, 14, mouseX, mouseY);
            graphics.drawString(font, "§b" + meta + " / 5", x + 30, btnY + 3, 0xFFFFFFFF, false);
            renderStepperButton(graphics, font, "+", x + 68, btnY, 20, 14, mouseX, mouseY);

            int sugar = 1 << meta;
            long biomass = 100L << meta;
            String saving = meta == 1 ? "§a(-93.8%)" : (meta == 5 ? "§c(100%)" : "§e(2^" + meta + ")");
            String summary = String.format(Locale.ROOT, "§7%s: §e%d §7| §7%s: §a%,d mB %s",
                    Component.translatable("gui.gtcalcboard.bacteria_stats.sugar").getString(), sugar,
                    Component.translatable("gui.gtcalcboard.bacteria_stats.biomass").getString(), biomass, saving);
            graphics.drawString(font, font.plainSubstrByWidth(summary, w), x, y + 28, 0xFF888888, false);
        }

        private void renderPresetSection(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            graphics.drawString(font, "§6★ " + Component.translatable("gui.gtcalcboard.bacteria_stats.presets").getString(), x, y, 0xFFFFFFFF, false);

            renderButton(graphics, font, "gui.gtcalcboard.bacteria_stats.preset_perfect", x, y + 12, w, 14, 0xFF2A422D, 0xFF3E6643, mouseX, mouseY);
            renderButton(graphics, font, "gui.gtcalcboard.bacteria_stats.preset_default", x, y + 29, w, 14, 0xFF252D3D, 0xFF35445E, mouseX, mouseY);
            renderButton(graphics, font, "gui.gtcalcboard.bacteria_stats.preset_initial", x, y + 46, w, 14, 0xFF3D2525, 0xFF5E3535, mouseX, mouseY);
        }

        private void renderRightPanel(GuiGraphics graphics, Font font, ApiModelNode node, int rightX, int startY, int rightW, int height, int mouseX, int mouseY) {
            graphics.fill(rightX, startY, rightX + rightW, startY + height, 0xFF14161E);
            graphics.renderOutline(rightX, startY, rightW, height, 0xFF2D3342);

            graphics.drawString(font, "§b▦ " + Component.translatable("gui.gtcalcboard.bacteria_stats.preview_title").getString(), rightX + 6, startY + 6, 0xFFFFFFFF, false);
            graphics.drawString(font, "§78.0s (160t) | ZPM 65.5k EU/t", rightX + 6, startY + 18, 0xFF888888, false);

            graphics.fill(rightX + 6, startY + 29, rightX + rightW - 6, startY + 30, 0xFF2D3342);

            int cy = startY + 34;
            graphics.drawString(font, "§6↳ " + Component.translatable("gui.gtcalcboard.bacteria_stats.inputs_header").getString() + ":", rightX + 6, cy, 0xFFDDDDDD, false);
            cy += 12;

            List<ApiModelPorts.Projected> inputs = node.getProjectedInputs();
            for (ApiModelPorts.Projected p : inputs) {
                String line = String.format(Locale.ROOT, "  §7- §f%s: §e%,.0f%s",
                        p.stack().getDisplayName(),
                        p.stack().getAmount(),
                        p.stack().isFluid() ? " mB" : "x");
                graphics.drawString(font, font.plainSubstrByWidth(line, rightW - 12), rightX + 6, cy, 0xFFFFFFFF, false);
                cy += 11;
            }

            graphics.fill(rightX + 6, cy + 2, rightX + rightW - 6, cy + 3, 0xFF2D3342);
            cy += 7;

            graphics.drawString(font, "§a↳ " + Component.translatable("gui.gtcalcboard.bacteria_stats.outputs_header").getString() + ":", rightX + 6, cy, 0xFFDDDDDD, false);
            cy += 12;

            List<ApiModelPorts.Projected> outputs = node.getProjectedOutputs();
            for (ApiModelPorts.Projected p : outputs) {
                String line = String.format(Locale.ROOT, "  §7- §f%s: §a%,.0f mB",
                        p.stack().getDisplayName(),
                        p.stack().getAmount());
                graphics.drawString(font, font.plainSubstrByWidth(line, rightW - 12), rightX + 6, cy, 0xFFFFFFFF, false);
                cy += 11;
            }
        }

        public boolean mouseClicked(int startX, int startY, int width, int height, double mouseX, double mouseY, int button, ApiModelNode node, ClientGuiScreen parent) {
            if (button != 0 || node == null) return false;

            int leftW = 210;
            int x = startX + 6;

            int prodY = startY + 34;
            if (isMouseOver(mouseX, mouseY, x, prodY, 20, 14)) {
                changeStat(node, parent, -1, 0);
                return true;
            }
            if (isMouseOver(mouseX, mouseY, x + 68, prodY, 20, 14)) {
                changeStat(node, parent, 1, 0);
                return true;
            }

            int metaY = startY + 76;
            if (isMouseOver(mouseX, mouseY, x, metaY, 20, 14)) {
                changeStat(node, parent, 0, -1);
                return true;
            }
            if (isMouseOver(mouseX, mouseY, x + 68, metaY, 20, 14)) {
                changeStat(node, parent, 0, 1);
                return true;
            }

            int presetY = startY + 130;
            int btnW = leftW - 12;
            if (isMouseOver(mouseX, mouseY, x, presetY, btnW, 14)) {
                applyPreset(node, parent, 5, 1);
                return true;
            }
            if (isMouseOver(mouseX, mouseY, x, presetY + 17, btnW, 14)) {
                applyPreset(node, parent, 5, 5);
                return true;
            }
            if (isMouseOver(mouseX, mouseY, x, presetY + 34, btnW, 14)) {
                applyPreset(node, parent, 1, 5);
                return true;
            }

            return false;
        }

        private void changeStat(ApiModelNode node, ClientGuiScreen parent, int prodDelta, int metaDelta) {
            playClickSound();
            int p = CompatStart.Bacteria.getProduction(node) + prodDelta;
            int m = CompatStart.Bacteria.getMetabolism(node) + metaDelta;
            CompatStart.Bacteria.setProduction(node, p);
            CompatStart.Bacteria.setMetabolism(node, m);
            node.syncProjectedPorts();
            if (parent != null) {
                parent.markSummaryDirty();
            }
        }

        private void applyPreset(ApiModelNode node, ClientGuiScreen parent, int prod, int meta) {
            playClickSound();
            CompatStart.Bacteria.setProduction(node, prod);
            CompatStart.Bacteria.setMetabolism(node, meta);
            node.syncProjectedPorts();
            if (parent != null) {
                parent.markSummaryDirty();
            }
        }

        private static void playClickSound() {
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }

        private static boolean isMouseOver(double mouseX, double mouseY, int x, int y, int w, int h) {
            return mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h;
        }

        private static void renderStepperButton(GuiGraphics graphics, Font font, String text, int x, int y, int w, int h, int mouseX, int mouseY) {
            boolean hov = isMouseOver(mouseX, mouseY, x, y, w, h);
            graphics.fill(x, y, x + w, y + h, hov ? 0xFF35445E : 0xFF1C273A);
            graphics.renderOutline(x, y, w, h, hov ? 0xFF5890FF : 0xFF2A3448);
            graphics.drawCenteredString(font, text, x + w / 2, y + (h - 8) / 2, 0xFFFFFFFF);
        }

        private static void renderButton(GuiGraphics graphics, Font font, String transKey, int x, int y, int w, int h, int bg, int hoverBg, int mouseX, int mouseY) {
            boolean hov = isMouseOver(mouseX, mouseY, x, y, w, h);
            graphics.fill(x, y, x + w, y + h, hov ? hoverBg : bg);
            graphics.renderOutline(x, y, w, h, hov ? 0xFF88BBFF : 0xFF3D4C63);
            String label = Component.translatable(transKey).getString();
            graphics.drawCenteredString(font, font.plainSubstrByWidth(label, w - 4), x + w / 2, y + (h - 8) / 2, 0xFFFFFFFF);
        }

        public static String formatStatBar(int stat, boolean highIsGood) {
            String color = switch (stat) {
                case 1 -> highIsGood ? "§4" : "§a";
                case 2 -> highIsGood ? "§c" : "§2";
                case 3 -> "§e";
                case 4 -> highIsGood ? "§2" : "§c";
                case 5 -> highIsGood ? "§a" : "§4";
                default -> "§f";
            };
            StringBuilder sb = new StringBuilder(color);
            for (int i = 0; i < stat; i++) sb.append('■');
            for (int i = stat; i < 5; i++) sb.append('□');
            return sb.append("§r").toString();
        }
    }

    public static class Mcf {

        private final ClientDialogMachine dialog;
        private double scrollY = 0;

        public Mcf(ClientDialogMachine dialog) {
            this.dialog = dialog;
        }

        public void render(GuiGraphics graphics, Font font, ApiModelNode node, int startX, int startY, int width, int height, int mouseX, int mouseY) {
            int leftW = 168;
            renderLeftPanel(graphics, font, node, startX, startY, leftW, height, mouseX, mouseY);

            int rightX = startX + leftW + 4;
            int rightW = width - leftW - 4;
            renderRightPanel(graphics, font, node, rightX, startY, rightW, height, mouseX, mouseY);
        }

        private void renderLeftPanel(GuiGraphics graphics, Font font, ApiModelNode node, int startX, int startY, int leftW, int height, int mouseX, int mouseY) {
            graphics.fill(startX, startY, startX + leftW, startY + height, 0xFF14161E);
            graphics.renderOutline(startX, startY, leftW, height, 0xFF2D3342);

            graphics.drawString(font, "§b✦ " + Component.translatable("gui.gtcalcboard.mcf.cooling_boost").getString(), startX + 4, startY + 4, 0xFFFFFFFF, false);

            String currentCoolant = CompatGregtechCombustion.getMCFCoolantType(node);
            renderCoolantOption(graphics, font, "none", "gui.gtcalcboard.mcf.coolant_none", currentCoolant, startX + 4, startY + 16, leftW - 8, 13, mouseX, mouseY);
            renderCoolantOption(graphics, font, "distilled_water", "gui.gtcalcboard.mcf.coolant_distilled", currentCoolant, startX + 4, startY + 31, leftW - 8, 13, mouseX, mouseY);
            renderCoolantOption(graphics, font, "deionized_water", "gui.gtcalcboard.mcf.coolant_deionized", currentCoolant, startX + 4, startY + 46, leftW - 8, 13, mouseX, mouseY);

            CompatGregtechMcf.SlotConfig cfg = CompatGregtechCombustion.getMCFConfiguration(node);
            int activeModules = cfg.getActiveSlotCount();
            double demandRate = CompatGregtechCombustion.getCentralCoolantDemandMbPerSec(node);
            long demandBPerHr = (long) Math.round(activeModules * 500);
            String demandText = "none".equalsIgnoreCase(currentCoolant)
                    ? "0 B/hr"
                    : String.format(Locale.ROOT, "%,d B/hr (%.1f mB/s)", demandBPerHr, demandRate);
            graphics.drawString(font, font.plainSubstrByWidth("§7" + Component.translatable("gui.gtcalcboard.mcf.coolant_demand", demandText).getString(), leftW - 8), startX + 4, startY + 62, 0xFFFFFFFF, false);

            graphics.fill(startX + 4, startY + 75, startX + leftW - 4, startY + 76, 0xFF2D3342);

            double totalPower = CompatGregtechCombustion.computeMCFTotalPower(node);
            CompatGregtechCombustion.LaserHatchRecommendation rec = CompatGregtechCombustion.getLaserHatchRecommendation(totalPower);
            graphics.drawString(font, "§e⚡ " + Component.translatable("gui.gtcalcboard.mcf.net_generation", String.format(Locale.ROOT, "%,d EU/t", (long) totalPower)).getString(), startX + 4, startY + 79, 0xFFFFFFFF, false);
            graphics.drawString(font, "§d↳ " + rec.label(), startX + 4, startY + 91, 0xFFB0C0D8, false);

            String bomText = String.valueOf(activeModules);
            graphics.drawString(font, font.plainSubstrByWidth("§b▦ " + Component.translatable("gui.gtcalcboard.mcf.bom_summary", bomText).getString(), leftW - 8), startX + 4, startY + 103, 0xFFA0C0B0, false);

            Map<CompatGregtechMcf.Fuel, Double> fuelDemands = CompatGregtechCombustion.getMCFFuelDemandMbPerSec(node);
            int fy = startY + 115;
            for (Map.Entry<CompatGregtechMcf.Fuel, Double> entry : fuelDemands.entrySet()) {
                if (fy + 10 > startY + height) break;
                double rateSec = entry.getValue();
                double rateTick = rateSec / 20.0;
                String fuelStr = String.format(Locale.ROOT, "§6⛽ %s: §e%.1f §7mB/t", entry.getKey().getDisplayName(), rateTick);
                graphics.drawString(font, font.plainSubstrByWidth(fuelStr, leftW - 8), startX + 4, fy, 0xFFFFFFFF, false);
                fy += 11;
            }
        }

        private void renderCoolantOption(GuiGraphics graphics, Font font, String typeId, String transKey, String currentCoolant, int ox, int oy, int ow, int oh, int mouseX, int mouseY) {
            boolean selected = typeId.equalsIgnoreCase(currentCoolant);
            boolean hover = mouseX >= ox && mouseX <= ox + ow && mouseY >= oy && mouseY <= oy + oh;
            graphics.fill(ox, oy, ox + ow, oy + oh, hover ? 0xFF252D3D : (selected ? 0xFF1C273A : 0xFF1B202B));
            graphics.renderOutline(ox, oy, ow, oh, selected ? 0xFF5890FF : (hover ? 0xFF3D4C63 : 0xFF2A3448));
            String radio = selected ? "§a● " : "§7○ ";
            String label = radio + Component.translatable(transKey).getString();
            graphics.drawString(font, font.plainSubstrByWidth(label, ow - 4), ox + 4, oy + 3, selected ? 0xFFFFFFFF : 0xFFAAAAAA, false);
        }

        private void renderRightPanel(GuiGraphics graphics, Font font, ApiModelNode node, int rightX, int startY, int rightW, int height, int mouseX, int mouseY) {
            graphics.fill(rightX, startY, rightX + rightW, startY + height, 0xFF14161E);
            graphics.renderOutline(rightX, startY, rightW, height, 0xFF2D3342);

            renderPresetButtons(graphics, font, rightX, startY, rightW, mouseX, mouseY);
            graphics.fill(rightX + 4, startY + 18, rightX + rightW - 4, startY + 19, 0xFF2D3342);

            CompatGregtechMcf.SlotConfig cfg = CompatGregtechCombustion.getMCFConfiguration(node);
            renderSlotRows(graphics, font, cfg, rightX, startY, rightW, height, mouseX, mouseY);
        }

        private void renderPresetButtons(GuiGraphics graphics, Font font, int rightX, int startY, int rightW, int mouseX, int mouseY) {
            renderMiniBtn(graphics, font, Component.translatable("gui.gtcalcboard.mcf.preset_8x_ucm").getString(), rightX + 4, startY + 3, 86, mouseX, mouseY);
            renderMiniBtn(graphics, font, Component.translatable("gui.gtcalcboard.mcf.preset_8x_scm").getString(), rightX + 94, startY + 3, 86, mouseX, mouseY);
            renderMiniBtn(graphics, font, Component.translatable("gui.gtcalcboard.mcf.preset_clear").getString(), rightX + 184, startY + 3, 64, mouseX, mouseY);
        }

        private void renderSlotRows(GuiGraphics graphics, Font font, CompatGregtechMcf.SlotConfig cfg, int rightX, int startY, int rightW, int height, int mouseX, int mouseY) {
            int clipTop = startY + 20;
            int clipBottom = startY + height - 2;
            dialog.enableScaledScissor(graphics, rightX + 2, clipTop, rightX + rightW - 2, clipBottom);

            int typeBtnW = 68;
            int fuelBtnW = 94;
            int typeBtnX = rightX + 38;
            int fuelBtnX = typeBtnX + typeBtnW + 3;
            int oxBtnX = fuelBtnX + fuelBtnW + 3;
            int oxBtnW = rightW - (oxBtnX - rightX) - 6;

            for (int i = 0; i < CompatGregtechMcf.SlotConfig.MAX_SLOTS; i++) {
                CompatGregtechMcf.Slot slot = cfg.getSlot(i);
                int rowY = startY + 20 + i * 14 - (int) scrollY;
                if (rowY + 13 < clipTop || rowY > clipBottom) continue;

                boolean enabled = slot.isEnabled();
                graphics.fill(rightX + 4, rowY, rightX + rightW - 4, rowY + 13, enabled ? 0xFF1C212E : 0xFF161922);

                int cbX = rightX + 6;
                graphics.fill(cbX, rowY + 1, cbX + 11, rowY + 12, enabled ? 0xFF285038 : 0xFF222632);
                graphics.renderOutline(cbX, rowY + 1, 11, 11, enabled ? 0xFF45A065 : 0xFF3D4759);
                graphics.drawCenteredString(font, enabled ? "✔" : "", cbX + 5, rowY + 2, 0xFF55FF55);

                graphics.drawString(font, "#" + (i + 1), rightX + 20, rowY + 3, enabled ? 0xFFFFFFFF : 0xFF777777, false);

                renderSlotBtn(graphics, font, slot.getModuleType().getDisplayName(), typeBtnX, rowY + 1, typeBtnW, 11, mouseX, mouseY, enabled, 0xFF58D3FF);
                renderSlotBtn(graphics, font, slot.getFuel().getDisplayName(), fuelBtnX, rowY + 1, fuelBtnW, 11, mouseX, mouseY, enabled, 0xFFFFB347);

                int amps = slot.isOxidizerBoosted() ? slot.getModuleType().getBoostAmps() : slot.getModuleType().getBaseAmps();
                String oxLabel = (slot.isOxidizerBoosted() ? "⚡ Ox " : "○ Ox ") + amps + "A";
                renderSlotBtn(graphics, font, oxLabel, oxBtnX, rowY + 1, oxBtnW, 11, mouseX, mouseY, enabled, slot.isOxidizerBoosted() ? 0xFF55FF55 : 0xFF888888);

                if (enabled && mouseX >= fuelBtnX && mouseX <= fuelBtnX + fuelBtnW && mouseY >= rowY + 1 && mouseY <= rowY + 12) {
                    CompatGregtechMcf.ModuleType type = slot.getModuleType();
                    CompatGregtechMcf.Fuel fuel = slot.getFuel();
                    double demandPerTick = ((double) type.getTier().getVoltage() * (slot.isOxidizerBoosted() ? 2.0 : 1.0)) / fuel.getEnergyPerMb();
                    double demandPerSec = demandPerTick * 20.0;
                    dialog.setDeferredTooltip(List.of(
                            Component.literal("§6" + fuel.getDisplayName()),
                            Component.literal(String.format(Locale.ROOT, "§7Demand: §e%.2f §7mB/t (§e%.1f §7mB/s)", demandPerTick, demandPerSec))
                    ));
                }
            }

            ClientGui.Scissor.disableScissor(graphics);
        }

        private void renderSlotBtn(GuiGraphics graphics, Font font, String label, int bx, int by, int bw, int bh, int mouseX, int mouseY, boolean active, int textColor) {
            boolean hover = mouseX >= bx && mouseX <= bx + bw && mouseY >= by && mouseY <= by + bh;
            graphics.fill(bx, by, bx + bw, by + bh, hover ? 0xFF35445C : (active ? 0xFF232B3A : 0xFF1A1E29));
            graphics.renderOutline(bx, by, bw, bh, hover ? 0xFF58D3FF : (active ? 0xFF3D4C63 : 0xFF2A303F));
            graphics.drawCenteredString(font, font.plainSubstrByWidth(label, bw - 2), bx + bw / 2, by + 2, active ? textColor : 0xFF666666);
        }

        private void renderMiniBtn(GuiGraphics graphics, Font font, String label, int bx, int by, int bw, int mouseX, int mouseY) {
            boolean hover = mouseX >= bx && mouseX <= bx + bw && mouseY >= by && mouseY <= by + 13;
            graphics.fill(bx, by, bx + bw, by + 13, hover ? 0xFF35445C : 0xFF232B3A);
            graphics.renderOutline(bx, by, bw, 13, hover ? 0xFF58D3FF : 0xFF3D4C63);
            graphics.drawCenteredString(font, label, bx + bw / 2, by + 3, hover ? 0xFF58D3FF : 0xFFB0C0D8);
        }

        public boolean mouseClicked(int startX, int startY, int width, int height, double mX, double mY, int button, ApiModelNode node, ClientGuiScreen parent) {
            int leftW = 168;
            if (handleLeftPanelClick(startX, startY, leftW, mX, mY, node)) {
                return true;
            }

            int rightX = startX + leftW + 4;
            int rightW = width - leftW - 4;
            return handleRightPanelClick(rightX, startY, rightW, height, mX, mY, button, node);
        }

        private boolean handleLeftPanelClick(int startX, int startY, int leftW, double mX, double mY, ApiModelNode node) {
            if (mX < startX + 4 || mX > startX + leftW - 4) return false;

            if (mY >= startY + 16 && mY <= startY + 29) {
                CompatGregtechCombustion.setMCFCoolantType(node, "none");
                onConfigChanged(node);
                return true;
            }
            if (mY >= startY + 31 && mY <= startY + 44) {
                CompatGregtechCombustion.setMCFCoolantType(node, "distilled_water");
                onConfigChanged(node);
                return true;
            }
            if (mY >= startY + 46 && mY <= startY + 59) {
                CompatGregtechCombustion.setMCFCoolantType(node, "deionized_water");
                onConfigChanged(node);
                return true;
            }
            return false;
        }

        private boolean handleRightPanelClick(int rightX, int startY, int rightW, int height, double mX, double mY, int button, ApiModelNode node) {
            CompatGregtechMcf.SlotConfig cfg = CompatGregtechCombustion.getMCFConfiguration(node);
            if (handlePresetClick(rightX, startY, mX, mY, cfg, node)) {
                return true;
            }

            return handleSlotRowsClick(rightX, startY, rightW, height, mX, mY, button, cfg, node);
        }

        private boolean handlePresetClick(int rightX, int startY, double mX, double mY, CompatGregtechMcf.SlotConfig cfg, ApiModelNode node) {
            if (mY < startY + 3 || mY > startY + 16) return false;

            if (mX >= rightX + 4 && mX <= rightX + 90) {
                cfg.applyPreset8xUCM();
                cfg.saveToNode(node);
                onConfigChanged(node);
                return true;
            }
            if (mX >= rightX + 94 && mX <= rightX + 180) {
                cfg.applyPreset8xSCM();
                cfg.saveToNode(node);
                onConfigChanged(node);
                return true;
            }
            if (mX >= rightX + 184 && mX <= rightX + 248) {
                cfg.clearAll();
                cfg.saveToNode(node);
                onConfigChanged(node);
                return true;
            }
            return false;
        }

        private boolean handleSlotRowsClick(int rightX, int startY, int rightW, int height, double mX, double mY, int button, CompatGregtechMcf.SlotConfig cfg, ApiModelNode node) {
            int clipTop = startY + 20;
            int clipBottom = startY + height - 2;
            if (mY < clipTop || mY > clipBottom) return false;

            int typeBtnW = 68;
            int fuelBtnW = 94;
            int typeBtnX = rightX + 38;
            int fuelBtnX = typeBtnX + typeBtnW + 3;
            int oxBtnX = fuelBtnX + fuelBtnW + 3;
            int oxBtnW = rightW - (oxBtnX - rightX) - 6;

            for (int i = 0; i < CompatGregtechMcf.SlotConfig.MAX_SLOTS; i++) {
                int rowY = startY + 20 + i * 14 - (int) scrollY;
                if (mY < rowY || mY > rowY + 13) continue;

                CompatGregtechMcf.Slot slot = cfg.getSlot(i);
                if (mX >= rightX + 6 && mX <= rightX + 17) {
                    slot.setEnabled(!slot.isEnabled());
                    saveAndNotify(cfg, node);
                    return true;
                }
                if (mX >= typeBtnX && mX <= typeBtnX + typeBtnW) {
                    CompatGregtechMcf.ModuleType next = (button == 1) ? previousModuleType(slot.getModuleType()) : slot.getModuleType().next();
                    slot.setModuleType(next);
                    slot.setEnabled(true);
                    saveAndNotify(cfg, node);
                    return true;
                }
                if (mX >= fuelBtnX && mX <= fuelBtnX + fuelBtnW) {
                    CompatGregtechMcf.Fuel next = (button == 1)
                            ? slot.getModuleType().getPreviousFuel(slot.getFuel())
                            : slot.getModuleType().getNextFuel(slot.getFuel());
                    slot.setFuel(next);
                    slot.setEnabled(true);
                    saveAndNotify(cfg, node);
                    return true;
                }
                if (mX >= oxBtnX && mX <= oxBtnX + oxBtnW) {
                    slot.setOxidizerBoosted(!slot.isOxidizerBoosted());
                    slot.setEnabled(true);
                    saveAndNotify(cfg, node);
                    return true;
                }
            }
            return false;
        }

        private void saveAndNotify(CompatGregtechMcf.SlotConfig cfg, ApiModelNode node) {
            cfg.saveToNode(node);
            onConfigChanged(node);
        }

        private void onConfigChanged(ApiModelNode node) {
            CompatGregtechCombustion.syncCombustionInputs(node);
            playClickSound();
        }

        private static CompatGregtechMcf.ModuleType previousModuleType(CompatGregtechMcf.ModuleType current) {
            CompatGregtechMcf.ModuleType[] vals = CompatGregtechMcf.ModuleType.values();
            int idx = current != null ? current.ordinal() : 0;
            return vals[(idx - 1 + vals.length) % vals.length];
        }

        public boolean mouseScrolled(double mX, double mY, double delta, int startX, int startY, int width, int height) {
            int leftW = 168;
            int rightX = startX + leftW + 4;
            int rightW = width - leftW - 4;
            if (mX >= rightX && mX <= rightX + rightW && mY >= startY + 20 && mY <= startY + height) {
                double maxScroll = Math.max(0, CompatGregtechMcf.SlotConfig.MAX_SLOTS * 14 - (height - 22));
                scrollY = Math.max(0, Math.min(maxScroll, scrollY - delta * 14.0));
                return true;
            }
            return false;
        }

        private void playClickSound() {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getSoundManager() != null) {
                mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            }
        }
    }

    /**
     * Configuration dialog view that allows players to manually override recipe durations,
     * base power (EU/t), and ingredient quantities on machine nodes.
     */
    public static class RecipeOverride {

        private final ClientDialogMachine dialog;
        private ApiModelNode node;

        private EditBox durationBox;
        private EditBox powerBox;
        private EditBox amountBox;

        private boolean isInputSelected = true;
        private int selectedIngredientIndex = 0;
        private int inputScroll = 0;
        private int outputScroll = 0;
        private boolean isSyncing = false;

        public RecipeOverride(ClientDialogMachine dialog) {
            this.dialog = dialog;
        }

        public void init(ApiModelNode node) {
            this.node = node;
            this.inputScroll = 0;
            this.outputScroll = 0;
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.font == null) return;

            initDurationBox(mc.font);
            initPowerBox(mc.font);
            initAmountBox(mc.font);

            selectDefaultIngredient();
            syncBoxesFromNode();
        }

        private void initDurationBox(Font font) {
            this.durationBox = new EditBox(font, 0, 0, 34, 14, Component.translatable("gui.gtcalcboard.config.override.duration"));
            this.durationBox.setMaxLength(8);
            this.durationBox.setResponder(text -> {
                if (isSyncing || node == null) return;
                try {
                    double val = Double.parseDouble(text.trim());
                    if (val > 0.0) {
                        node.overrideDurationTicks(val);
                        notifyGraphChanged();
                    }
                } catch (NumberFormatException ignored) {}
            });
        }

        private void initPowerBox(Font font) {
            this.powerBox = new EditBox(font, 0, 0, 36, 14, Component.translatable("gui.gtcalcboard.config.override.power"));
            this.powerBox.setMaxLength(10);
            this.powerBox.setResponder(text -> {
                if (isSyncing || node == null) return;
                try {
                    double val = Double.parseDouble(text.trim());
                    if (val >= 0.0) {
                        node.overrideBaseEUt(val, node.isGenerator());
                        notifyGraphChanged();
                    }
                } catch (NumberFormatException ignored) {}
            });
        }

        private void initAmountBox(Font font) {
            this.amountBox = new EditBox(font, 0, 0, 42, 14, Component.translatable("gui.gtcalcboard.config.override.amount"));
            this.amountBox.setMaxLength(10);
            this.amountBox.setResponder(text -> {
                if (isSyncing || node == null) return;
                try {
                    double val = Double.parseDouble(text.trim());
                    if (val > 0.0) {
                        applySelectedAmount(val);
                        notifyGraphChanged();
                    }
                } catch (NumberFormatException ignored) {}
            });
        }

        private void selectDefaultIngredient() {
            if (node == null) return;
            if (!node.getInputs().isEmpty()) {
                this.isInputSelected = true;
                this.selectedIngredientIndex = 0;
            } else if (!node.getOutputs().isEmpty()) {
                this.isInputSelected = false;
                this.selectedIngredientIndex = 0;
            } else {
                this.selectedIngredientIndex = -1;
            }
        }

        private void syncBoxesFromNode() {
            if (node == null) return;
            isSyncing = true;
            try {
                if (durationBox != null) {
                    durationBox.setValue(formatNumber(node.getBaseDurationTicks()));
                }
                if (powerBox != null) {
                    powerBox.setValue(formatNumber(node.getBaseEUt()));
                }
                syncAmountBox();
            } finally {
                isSyncing = false;
            }
        }

        private void syncAmountBox() {
            if (amountBox == null || node == null) return;
            ApiModelRecipe.Stack stack = getSelectedStack();
            boolean isAux = isSelectedAuxiliary();
            if (stack != null && !isAux) {
                amountBox.setValue(formatNumber(stack.getAmount()));
            } else {
                amountBox.setValue("");
            }
        }

        private ApiModelRecipe.Stack getSelectedStack() {
            if (node == null || selectedIngredientIndex < 0) return null;
            List<ApiModelRecipe.Stack> list = isInputSelected ? node.getInputs() : node.getOutputs();
            if (selectedIngredientIndex < list.size()) {
                return list.get(selectedIngredientIndex);
            }
            return null;
        }

        private boolean isSelectedAuxiliary() {
            if (node == null || selectedIngredientIndex < 0) return false;
            return isInputSelected
                    ? node.isAuxiliaryInputPort(selectedIngredientIndex)
                    : node.isAuxiliaryOutputPort(selectedIngredientIndex);
        }

        private void applySelectedAmount(double amount) {
            if (node == null || selectedIngredientIndex < 0 || isSelectedAuxiliary()) return;
            if (isInputSelected) {
                node.overrideInputAmount(selectedIngredientIndex, amount);
            } else {
                node.overrideOutputAmount(selectedIngredientIndex, amount);
            }
        }

        private void notifyGraphChanged() {
            ClientGuiScreen parent = dialog.getParent();
            if (parent != null) {
                parent.markSummaryDirty();
            }
        }

        public void render(GuiGraphics graphics, Font font, int startX, int startY, int width, int height, int mouseX, int mouseY) {
            if (node == null) return;

            renderHeaderControls(graphics, font, startX, startY, width, mouseX, mouseY);
            renderIngredientColumns(graphics, font, startX, startY + 24, width, mouseX, mouseY);
            renderBottomBar(graphics, font, startX, startY + height - 26, width, mouseX, mouseY);
        }

        private HeaderLayout computeHeaderLayout(Font font, int startX, int width) {
            String durLabel = "§f⏱ " + Component.translatable("gui.gtcalcboard.config.override.duration").getString();
            String secStr = String.format(Locale.ROOT, "§7%.2fs", node.getBaseDurationTicks() / 20.0);
            String pwrLabel = "§e⚡ " + Component.translatable("gui.gtcalcboard.config.override.power").getString();
            return new HeaderLayout(font, startX, width, durLabel, secStr, pwrLabel);
        }

        private void renderHeaderControls(GuiGraphics graphics, Font font, int startX, int startY, int width, int mouseX, int mouseY) {
            HeaderLayout layout = computeHeaderLayout(font, startX, width);

            graphics.drawString(font, layout.durLabel, startX + 4, startY + 4, 0xFFFFFFFF, false);
            if (durationBox != null) {
                durationBox.setX(layout.durBoxX);
                durationBox.setY(startY + 2);
                durationBox.setWidth(layout.durBoxW);
                durationBox.render(graphics, mouseX, mouseY, 0);
            }
            graphics.drawString(font, layout.secStr, layout.secX, startY + 4, 0xFFB0C0D8, false);

            renderMiniButton(graphics, font, "-20t", layout.durBtnStartX, startY + 2, 24, mouseX, mouseY);
            renderMiniButton(graphics, font, "+20t", layout.durBtnStartX + 26, startY + 2, 24, mouseX, mouseY);
            renderMiniButton(graphics, font, "1s", layout.durBtnStartX + 52, startY + 2, 18, mouseX, mouseY);
            renderMiniButton(graphics, font, "5s", layout.durBtnStartX + 72, startY + 2, 18, mouseX, mouseY);

            graphics.drawString(font, layout.pwrLabel, layout.pwrStartX, startY + 4, 0xFFFFFFFF, false);
            if (powerBox != null) {
                powerBox.setX(layout.pwrBoxX);
                powerBox.setY(startY + 2);
                powerBox.setWidth(layout.pwrBoxW);
                powerBox.render(graphics, mouseX, mouseY, 0);
            }

            boolean isGen = node.isGenerator();
            boolean genHover = mouseX >= layout.genX && mouseX <= layout.genX + layout.genW && mouseY >= startY + 2 && mouseY <= startY + 16;
            graphics.fill(layout.genX, startY + 2, layout.genX + layout.genW, startY + 16, isGen ? (genHover ? 0xFF285078 : 0xFF1C3D60) : (genHover ? 0xFF353C4D : 0xFF252A36));
            graphics.renderOutline(layout.genX, startY + 2, layout.genW, 14, isGen ? 0xFF58D3FF : 0xFF454E62);
            String genLabel = isGen ? Component.translatable("gui.gtcalcboard.config.override.generator").getString()
                    : Component.translatable("gui.gtcalcboard.config.override.consumer").getString();
            graphics.drawCenteredString(font, font.plainSubstrByWidth(genLabel, layout.genW - 4), layout.genX + layout.genW / 2, startY + 4, isGen ? 0xFF58D3FF : 0xFFB0C0D8);

            renderMiniButton(graphics, font, "0", layout.pwrBtnStartX, startY + 2, 14, mouseX, mouseY);
            renderMiniButton(graphics, font, "32", layout.pwrBtnStartX + 16, startY + 2, 18, mouseX, mouseY);
            renderMiniButton(graphics, font, "128", layout.pwrBtnStartX + 36, startY + 2, 22, mouseX, mouseY);
            renderMiniButton(graphics, font, "512", layout.pwrBtnStartX + 60, startY + 2, 22, mouseX, mouseY);
        }

        private void renderIngredientColumns(GuiGraphics graphics, Font font, int startX, int startY, int width, int mouseX, int mouseY) {
            int colW = (width - 8) / 2;
            renderIngredientList(graphics, font, startX, startY, colW, true, mouseX, mouseY);
            renderIngredientList(graphics, font, startX + colW + 8, startY, colW, false, mouseX, mouseY);
        }

        private void renderIngredientList(GuiGraphics graphics, Font font, int x, int y, int width, boolean isInput, int mouseX, int mouseY) {
            String title = isInput ? ("§b⬇ " + Component.translatable("gui.gtcalcboard.config.override.inputs").getString())
                    : ("§a⬆ " + Component.translatable("gui.gtcalcboard.config.override.outputs").getString());
            graphics.drawString(font, title, x + 2, y + 2, 0xFFFFFFFF, false);

            List<ApiModelRecipe.Stack> list = isInput ? node.getInputs() : node.getOutputs();
            int scroll = isInput ? inputScroll : outputScroll;

            if (list.isEmpty()) {
                String empty = isInput ? Component.translatable("gui.gtcalcboard.config.override.no_inputs").getString()
                        : Component.translatable("gui.gtcalcboard.config.override.no_outputs").getString();
                graphics.drawString(font, "§7" + empty, x + 4, y + 18, 0xFF777777, false);
                return;
            }

            int rowH = 19;
            int maxRows = 3;
            for (int i = 0; i < maxRows; i++) {
                int idx = scroll + i;
                if (idx >= list.size()) break;
                ApiModelRecipe.Stack stack = list.get(idx);
                int rowY = y + 14 + i * rowH;
                renderIngredientRow(graphics, font, x, rowY, width, stack, idx, isInput, mouseX, mouseY);
            }
        }

        private void renderIngredientRow(GuiGraphics graphics, Font font, int x, int y, int width,
                                         ApiModelRecipe.Stack stack, int index, boolean isInput, int mouseX, int mouseY) {
            boolean selected = (this.isInputSelected == isInput && this.selectedIngredientIndex == index);
            boolean hover = mouseX >= x && mouseX <= x + width && mouseY >= y && mouseY <= y + 18;
            boolean isAux = isInput ? node.isAuxiliaryInputPort(index) : node.isAuxiliaryOutputPort(index);

            int bgCol = selected ? 0xFF2A364F : (hover ? 0xFF202634 : 0xFF181C26);
            int borderCol = selected ? 0xFF58D3FF : (hover ? 0xFF4F5B73 : 0xFF2D3546);
            graphics.fill(x, y, x + width, y + 18, bgCol);
            graphics.renderOutline(x, y, width, 18, borderCol);

            ClientRender.Ingredients.render(graphics, stack, x + 1, y + 1);

            String name = stack.getDisplayName();
            int nameMaxW = width - 96;
            graphics.drawString(font, font.plainSubstrByWidth(name, nameMaxW), x + 20, y + 5, selected ? 0xFFFFFFFF : 0xFFD0D8E6, false);

            String amtStr = formatStackAmount(stack);
            graphics.drawString(font, amtStr, x + width - 72, y + 5, 0xFF58D3FF, false);

            if (isAux) {
                int tagW = 32;
                int tagX = x + width - tagW - 4;
                graphics.fill(tagX, y + 2, tagX + tagW, y + 16, 0xFF222634);
                graphics.renderOutline(tagX, y + 2, tagW, 14, 0xFF3D4658);
                graphics.drawCenteredString(font, "Auto", tagX + tagW / 2, y + 5, 0xFF8E99AC);
            } else {
                renderMiniButton(graphics, font, "-", x + width - 36, y + 2, 14, mouseX, mouseY);
                renderMiniButton(graphics, font, "+", x + width - 18, y + 2, 14, mouseX, mouseY);
            }

            if (hover && mouseX <= x + width - 40) {
                List<Component> tooltip = new ArrayList<>();
                tooltip.add(Component.literal("§f" + stack.getDisplayName()));
                tooltip.add(Component.literal("§7ID: §8" + (stack.getId() != null ? stack.getId().toString() : "unknown")));
                tooltip.add(Component.literal("§bAmount: §f" + formatNumber(stack.getAmount()) + (stack.isFluid() ? " mB" : "")));
                if (isAux) {
                    tooltip.add(Component.literal("§e⚠ ").append(Component.translatable("gui.gtcalcboard.config.override.auxiliary_tooltip")));
                }
                dialog.setDeferredTooltip(tooltip);
            }
        }

        private BottomBarLayout computeBottomBarLayout(Font font, int startX, int width) {
            String prefix = Component.translatable("gui.gtcalcboard.config.override.amount").getString();
            return new BottomBarLayout(font, startX, width, prefix);
        }

        private void renderBottomBar(GuiGraphics graphics, Font font, int startX, int startY, int width, int mouseX, int mouseY) {
            BottomBarLayout layout = computeBottomBarLayout(font, startX, width);
            ApiModelRecipe.Stack selected = getSelectedStack();
            boolean isAux = isSelectedAuxiliary();

            if (selected != null) {
                ClientRender.Ingredients.render(graphics, selected, startX + 4, startY + 2);
                if (isAux) {
                    String auxNotice = Component.translatable("gui.gtcalcboard.config.override.auxiliary_notice").getString();
                    graphics.drawString(font, "§e⚙ §7" + auxNotice, startX + 24, startY + 6, 0xFFB0C0D8, false);
                } else {
                    graphics.drawString(font, "§f" + layout.prefix, startX + 24, startY + 6, 0xFFFFFFFF, false);

                    if (amountBox != null) {
                        amountBox.setX(layout.amtBoxX);
                        amountBox.setY(startY + 3);
                        amountBox.setWidth(layout.amtBoxW);
                        amountBox.render(graphics, mouseX, mouseY, 0);
                    }

                    renderMiniButton(graphics, font, "-1", layout.btnStartX, startY + 3, 16, mouseX, mouseY);
                    renderMiniButton(graphics, font, "+1", layout.btnStartX + 18, startY + 3, 16, mouseX, mouseY);
                    renderMiniButton(graphics, font, "/2", layout.btnStartX + 36, startY + 3, 16, mouseX, mouseY);
                    renderMiniButton(graphics, font, "x2", layout.btnStartX + 54, startY + 3, 16, mouseX, mouseY);
                }
            }

            boolean overridden = node.isManualOverride();
            boolean resetHover = mouseX >= layout.resetX && mouseX <= layout.resetX + layout.resetW && mouseY >= startY + 2 && mouseY <= startY + 18;

            graphics.fill(layout.resetX, startY + 2, layout.resetX + layout.resetW, startY + 18, overridden ? (resetHover ? 0xFF6B2A2A : 0xFF4A1E1E) : 0xFF252A36);
            graphics.renderOutline(layout.resetX, startY + 2, layout.resetW, 16, overridden ? 0xFFE05252 : 0xFF3D4658);
            String resetText = Component.translatable("gui.gtcalcboard.config.override.reset").getString();
            graphics.drawCenteredString(font, font.plainSubstrByWidth(resetText, layout.resetW - 6), layout.resetX + layout.resetW / 2, startY + 6, overridden ? 0xFFFFFFFF : 0xFF7A8499);

            if (resetHover) {
                dialog.setDeferredTooltip(List.of(
                        Component.literal("§c↺ ").append(Component.translatable("gui.gtcalcboard.config.override.reset")),
                        Component.translatable("gui.gtcalcboard.config.override.reset_tooltip")
                ));
            }

            if (overridden) {
                int statusX = layout.resetX - 140;
                if (statusX > startX + 220) {
                    graphics.drawString(font, Component.translatable("gui.gtcalcboard.config.override.active_status").getString(), statusX, startY + 6, 0xFF38BDF8, false);
                }
            }
        }

        private void renderMiniButton(GuiGraphics graphics, Font font, String label, int bx, int by, int bw, int mouseX, int mouseY) {
            boolean h = mouseX >= bx && mouseX <= bx + bw && mouseY >= by && mouseY <= by + 14;
            graphics.fill(bx, by, bx + bw, by + 14, h ? 0xFF3F4E6B : 0xFF283142);
            graphics.renderOutline(bx, by, bw, 14, h ? 0xFF58D3FF : 0xFF3E4B63);
            graphics.drawCenteredString(font, label, bx + bw / 2, by + 3, h ? 0xFFFFFFFF : 0xFFD0D8E6);
        }

        public boolean mouseClicked(double mX, double mY, int button, int startX, int startY, int width, int height, ApiModelNode node, ClientGuiScreen parent) {
            if (this.node == null) return false;

            if (handleHeaderClick(mX, mY, startX, startY, width)) return true;
            if (handleIngredientColumnsClick(mX, mY, startX, startY + 24, width)) return true;
            if (handleBottomBarClick(mX, mY, startX, startY + height - 26, width)) return true;

            return false;
        }

        private boolean handleHeaderClick(double mX, double mY, int startX, int startY, int width) {
            Font font = Minecraft.getInstance().font;
            HeaderLayout layout = computeHeaderLayout(font, startX, width);

            if (durationBox != null) {
                durationBox.setX(layout.durBoxX);
                durationBox.setY(startY + 2);
                durationBox.setWidth(layout.durBoxW);
                boolean click = durationBox.mouseClicked(mX, mY, 0);
                durationBox.setFocused(click);
                if (click) return true;
            }

            if (mX >= layout.durBtnStartX && mX <= layout.durBtnStartX + 24 && mY >= startY + 2 && mY <= startY + 16) {
                adjustDuration(-20.0);
                return true;
            }
            if (mX >= layout.durBtnStartX + 26 && mX <= layout.durBtnStartX + 50 && mY >= startY + 2 && mY <= startY + 16) {
                adjustDuration(20.0);
                return true;
            }
            if (mX >= layout.durBtnStartX + 52 && mX <= layout.durBtnStartX + 70 && mY >= startY + 2 && mY <= startY + 16) {
                setDuration(20.0);
                return true;
            }
            if (mX >= layout.durBtnStartX + 72 && mX <= layout.durBtnStartX + 90 && mY >= startY + 2 && mY <= startY + 16) {
                setDuration(100.0);
                return true;
            }

            if (powerBox != null) {
                powerBox.setX(layout.pwrBoxX);
                powerBox.setY(startY + 2);
                powerBox.setWidth(layout.pwrBoxW);
                boolean click = powerBox.mouseClicked(mX, mY, 0);
                powerBox.setFocused(click);
                if (click) return true;
            }

            if (mX >= layout.genX && mX <= layout.genX + layout.genW && mY >= startY + 2 && mY <= startY + 16) {
                node.overrideBaseEUt(node.getBaseEUt(), !node.isGenerator());
                notifyGraphChanged();
                playClickSound();
                return true;
            }

            if (mX >= layout.pwrBtnStartX && mX <= layout.pwrBtnStartX + 14 && mY >= startY + 2 && mY <= startY + 16) {
                setPower(0.0);
                return true;
            }
            if (mX >= layout.pwrBtnStartX + 16 && mX <= layout.pwrBtnStartX + 34 && mY >= startY + 2 && mY <= startY + 16) {
                setPower(32.0);
                return true;
            }
            if (mX >= layout.pwrBtnStartX + 36 && mX <= layout.pwrBtnStartX + 58 && mY >= startY + 2 && mY <= startY + 16) {
                setPower(128.0);
                return true;
            }
            if (mX >= layout.pwrBtnStartX + 60 && mX <= layout.pwrBtnStartX + 82 && mY >= startY + 2 && mY <= startY + 16) {
                setPower(512.0);
                return true;
            }

            return false;
        }

        private void adjustDuration(double delta) {
            double next = Math.max(1.0, node.getBaseDurationTicks() + delta);
            setDuration(next);
        }

        private void setDuration(double ticks) {
            node.overrideDurationTicks(ticks);
            if (durationBox != null) {
                isSyncing = true;
                durationBox.setValue(formatNumber(ticks));
                isSyncing = false;
            }
            notifyGraphChanged();
            playClickSound();
        }

        private void setPower(double eut) {
            node.overrideBaseEUt(eut, node.isGenerator());
            if (powerBox != null) {
                isSyncing = true;
                powerBox.setValue(formatNumber(eut));
                isSyncing = false;
            }
            notifyGraphChanged();
            playClickSound();
        }

        private boolean handleIngredientColumnsClick(double mX, double mY, int startX, int startY, int width) {
            int colW = (width - 8) / 2;
            if (handleIngredientListClick(mX, mY, startX, startY, colW, true)) return true;
            if (handleIngredientListClick(mX, mY, startX + colW + 8, startY, colW, false)) return true;
            return false;
        }

        private boolean handleIngredientListClick(double mX, double mY, int x, int y, int width, boolean isInput) {
            List<ApiModelRecipe.Stack> list = isInput ? node.getInputs() : node.getOutputs();
            if (list.isEmpty()) return false;

            int scroll = isInput ? inputScroll : outputScroll;
            int rowH = 19;
            int maxRows = 3;

            for (int i = 0; i < maxRows; i++) {
                int idx = scroll + i;
                if (idx >= list.size()) break;
                int rowY = y + 14 + i * rowH;
                if (mX >= x && mX <= x + width && mY >= rowY && mY <= rowY + 18) {
                    return handleRowClick(mX, x, width, isInput, idx, list.get(idx));
                }
            }
            return false;
        }

        private boolean handleRowClick(double mX, int x, int width, boolean isInput, int idx, ApiModelRecipe.Stack stack) {
            boolean isAux = isInput ? node.isAuxiliaryInputPort(idx) : node.isAuxiliaryOutputPort(idx);
            if (!isAux && mX >= x + width - 36 && mX <= x + width - 22) {
                adjustIngredientAmount(isInput, idx, stack, -1.0);
                return true;
            }
            if (!isAux && mX >= x + width - 18 && mX <= x + width - 4) {
                adjustIngredientAmount(isInput, idx, stack, 1.0);
                return true;
            }
            this.isInputSelected = isInput;
            this.selectedIngredientIndex = idx;
            syncAmountBox();
            playClickSound();
            return true;
        }

        private void adjustIngredientAmount(boolean isInput, int idx, ApiModelRecipe.Stack stack, double step) {
            boolean isAux = isInput ? node.isAuxiliaryInputPort(idx) : node.isAuxiliaryOutputPort(idx);
            if (isAux) return;

            double delta = stack.isFluid() ? step * 100.0 : step;
            double next = Math.max(stack.isFluid() ? 1.0 : 0.01, stack.getAmount() + delta);
            if (isInput) {
                node.overrideInputAmount(idx, next);
            } else {
                node.overrideOutputAmount(idx, next);
            }
            this.isInputSelected = isInput;
            this.selectedIngredientIndex = idx;
            syncAmountBox();
            notifyGraphChanged();
            playClickSound();
        }

        private boolean handleBottomBarClick(double mX, double mY, int startX, int startY, int width) {
            Font font = Minecraft.getInstance().font;
            BottomBarLayout layout = computeBottomBarLayout(font, startX, width);
            ApiModelRecipe.Stack sel = getSelectedStack();
            boolean isAux = isSelectedAuxiliary();

            if (sel != null && !isAux && amountBox != null) {
                amountBox.setX(layout.amtBoxX);
                amountBox.setY(startY + 3);
                amountBox.setWidth(layout.amtBoxW);
                boolean click = amountBox.mouseClicked(mX, mY, 0);
                amountBox.setFocused(click);
                if (click) return true;

                int btnX = layout.btnStartX;
                if (mX >= btnX && mX <= btnX + 16 && mY >= startY + 3 && mY <= startY + 17) {
                    adjustIngredientAmount(isInputSelected, selectedIngredientIndex, sel, -1.0);
                    return true;
                }
                if (mX >= btnX + 18 && mX <= btnX + 34 && mY >= startY + 3 && mY <= startY + 17) {
                    adjustIngredientAmount(isInputSelected, selectedIngredientIndex, sel, 1.0);
                    return true;
                }
                if (mX >= btnX + 36 && mX <= btnX + 52 && mY >= startY + 3 && mY <= startY + 17) {
                    scaleIngredientAmount(isInputSelected, selectedIngredientIndex, sel, 0.5);
                    return true;
                }
                if (mX >= btnX + 54 && mX <= btnX + 70 && mY >= startY + 3 && mY <= startY + 17) {
                    scaleIngredientAmount(isInputSelected, selectedIngredientIndex, sel, 2.0);
                    return true;
                }
            }

            if (mX >= layout.resetX && mX <= layout.resetX + layout.resetW && mY >= startY + 2 && mY <= startY + 18) {
                if (node.resetToOriginalRecipe()) {
                    selectDefaultIngredient();
                    syncBoxesFromNode();
                    notifyGraphChanged();
                    playClickSound();
                    return true;
                }
            }

            return false;
        }

        private void scaleIngredientAmount(boolean isInput, int idx, ApiModelRecipe.Stack stack, double factor) {
            boolean isAux = isInput ? node.isAuxiliaryInputPort(idx) : node.isAuxiliaryOutputPort(idx);
            if (isAux) return;

            double next = Math.max(0.0001, stack.getAmount() * factor);
            if (isInput) {
                node.overrideInputAmount(idx, next);
            } else {
                node.overrideOutputAmount(idx, next);
            }
            syncAmountBox();
            notifyGraphChanged();
            playClickSound();
        }

        public boolean mouseScrolled(double mouseX, double mouseY, double delta, int startX, int startY, int width, int height) {
            int colW = (width - 8) / 2;
            int listY = startY + 24;
            int listH = 64;

            if (mouseY >= listY && mouseY <= listY + listH) {
                if (mouseX >= startX && mouseX <= startX + colW) {
                    int maxScroll = Math.max(0, node.getInputs().size() - 3);
                    inputScroll = Math.max(0, Math.min(maxScroll, inputScroll - (int) Math.signum(delta)));
                    return true;
                }
                if (mouseX >= startX + colW + 8 && mouseX <= startX + width) {
                    int maxScroll = Math.max(0, node.getOutputs().size() - 3);
                    outputScroll = Math.max(0, Math.min(maxScroll, outputScroll - (int) Math.signum(delta)));
                    return true;
                }
            }
            return false;
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (durationBox != null && durationBox.isFocused()) {
                return durationBox.keyPressed(keyCode, scanCode, modifiers);
            }
            if (powerBox != null && powerBox.isFocused()) {
                return powerBox.keyPressed(keyCode, scanCode, modifiers);
            }
            if (amountBox != null && amountBox.isFocused()) {
                return amountBox.keyPressed(keyCode, scanCode, modifiers);
            }
            return false;
        }

        public boolean charTyped(char codePoint, int modifiers) {
            if (durationBox != null && durationBox.isFocused()) {
                return durationBox.charTyped(codePoint, modifiers);
            }
            if (powerBox != null && powerBox.isFocused()) {
                return powerBox.charTyped(codePoint, modifiers);
            }
            if (amountBox != null && amountBox.isFocused()) {
                return amountBox.charTyped(codePoint, modifiers);
            }
            return false;
        }

        private String formatStackAmount(ApiModelRecipe.Stack stack) {
            if (stack.isFluid()) {
                return String.format(Locale.ROOT, "%.0fmB", stack.getAmount());
            }
            double amt = stack.getAmount();
            return (amt == Math.floor(amt)) ? String.format(Locale.ROOT, "%.0fx", amt) : String.format(Locale.ROOT, "%.2fx", amt);
        }

        private String formatNumber(double val) {
            return (val == Math.floor(val)) ? String.format(Locale.ROOT, "%.0f", val) : String.format(Locale.ROOT, "%.2f", val);
        }

        private void playClickSound() {
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F)
            );
        }

        private static final class HeaderLayout {
            final String durLabel;
            final int durBoxX;
            final int durBoxW = 34;
            final String secStr;
            final int secX;
            final int durBtnStartX;
            final String pwrLabel;
            final int pwrStartX;
            final int pwrBoxX;
            final int pwrBoxW = 36;
            final int genX;
            final int genW = 44;
            final int pwrBtnStartX;

            HeaderLayout(Font font, int startX, int width, String durLabel, String secStr, String pwrLabel) {
                this.durLabel = durLabel;
                this.secStr = secStr;
                this.pwrLabel = pwrLabel;

                int halfW = (width - 8) / 2;
                int durLabelW = font.width(durLabel);
                this.durBoxX = startX + 4 + durLabelW + 4;
                this.secX = durBoxX + durBoxW + 4;
                int secW = font.width(secStr);
                this.durBtnStartX = secX + secW + 6;

                this.pwrStartX = startX + halfW + 8;
                int pwrLabelW = font.width(pwrLabel);
                this.pwrBoxX = pwrStartX + 2 + pwrLabelW + 4;
                this.genX = pwrBoxX + pwrBoxW + 4;
                this.pwrBtnStartX = genX + genW + 4;
            }
        }

        private static final class BottomBarLayout {
            final String prefix;
            final int amtBoxX;
            final int amtBoxW = 42;
            final int btnStartX;
            final int resetX;
            final int resetW = 104;

            BottomBarLayout(Font font, int startX, int width, String prefix) {
                this.prefix = prefix;
                int prefixW = font.width(prefix);
                this.amtBoxX = startX + 24 + prefixW + 6;
                this.btnStartX = amtBoxX + amtBoxW + 6;
                this.resetX = startX + width - resetW - 2;
            }
        }
    }

    public static class ThreadingHelix {

        private static final int LEFT_PANEL_WIDTH = 212;
        private static final int PANEL_GAP = 6;
        private static final int ROW_HEIGHT = 28;

        private static final String[] TAB_LABEL_KEYS = {
                "gui.gtcalcboard.threading.tab.supreme",
                "gui.gtcalcboard.threading.tab.overdrive",
                "gui.gtcalcboard.threading.tab.coprocessor",
                "gui.gtcalcboard.threading.tab.weaving"
        };
        private static final String[] TAB_TOOLTIP_KEYS = {
                "gui.gtcalcboard.threading.cat.supreme",
                "gui.gtcalcboard.threading.cat.overdrive",
                "gui.gtcalcboard.threading.cat.coprocessor",
                "gui.gtcalcboard.threading.cat.weaving"
        };

        private final ClientDialogMachine dialog;
        private int selectedHelixTab = 0;

        public ThreadingHelix(ClientDialogMachine dialog) {
            this.dialog = dialog;
        }

        public void render(GuiGraphics graphics, Font font, ApiModelNode node, int startX, int startY, int width, int height, int mouseX, int mouseY) {
            CompatStart.ThreadingConfig cfg = CompatStart.Threading.getThreadingConfig(node);
            int maxHelix = ApiCatalogMultiblocks.getMaxHelixCount(node);
            if (maxHelix > 0) {
                cfg.setMaxHelixCapacity(maxHelix);
            }

            int leftW = LEFT_PANEL_WIDTH;
            graphics.fill(startX, startY, startX + leftW, startY + height, 0xFF14161E);
            graphics.renderOutline(startX, startY, leftW, height, 0xFF2D3342);

            int tabW = leftW / 4;
            String[] tabIcons = {"⚛", "⚡", "⚙", "~"};
            for (int i = 0; i < 4; i++) {
                int tx = startX + i * tabW;
                int currentTabW = (i == 3) ? (leftW - tx + startX) : tabW;
                boolean active = selectedHelixTab == i;
                boolean h = mouseX >= tx && mouseX < tx + currentTabW && mouseY >= startY && mouseY <= startY + 14;
                graphics.fill(tx, startY, tx + currentTabW, startY + 14, active ? 0xFF2A344A : (h ? 0xFF202636 : 0xFF181C26));
                if (active) {
                    graphics.fill(tx, startY + 13, tx + currentTabW, startY + 14, 0xFF5890FF);
                }
                String tabLabel = tabIcons[i] + " " + Component.translatable(TAB_LABEL_KEYS[i]).getString();
                graphics.drawCenteredString(font, tabLabel, tx + currentTabW / 2, startY + 3, active ? 0xFFFFFFFF : 0xFF888888);

                if (h && dialog != null) {
                    dialog.setDeferredTooltip(List.of(Component.translatable(TAB_TOOLTIP_KEYS[i])));
                }
            }

            ApiModelTypes.ThreadingHelix[] currentTiers;
            if (selectedHelixTab == 0) {
                currentTiers = new ApiModelTypes.ThreadingHelix[]{ApiModelTypes.ThreadingHelix.UEV_SUPREME, ApiModelTypes.ThreadingHelix.UXV_SUPREME, ApiModelTypes.ThreadingHelix.MAX_SUPREME};
            } else if (selectedHelixTab == 1) {
                currentTiers = new ApiModelTypes.ThreadingHelix[]{ApiModelTypes.ThreadingHelix.UHV_OVERDRIVE, ApiModelTypes.ThreadingHelix.UIV_OVERDRIVE, ApiModelTypes.ThreadingHelix.OPV_OVERDRIVE};
            } else if (selectedHelixTab == 2) {
                currentTiers = new ApiModelTypes.ThreadingHelix[]{ApiModelTypes.ThreadingHelix.UHV_COPROCESSOR, ApiModelTypes.ThreadingHelix.UIV_COPROCESSOR, ApiModelTypes.ThreadingHelix.OPV_COPROCESSOR};
            } else {
                currentTiers = new ApiModelTypes.ThreadingHelix[]{ApiModelTypes.ThreadingHelix.UHV_WEAVING, ApiModelTypes.ThreadingHelix.UIV_WEAVING, ApiModelTypes.ThreadingHelix.OPV_WEAVING};
            }

            int totalInstalled = cfg.getTotalHelixCount();
            boolean atMax = maxHelix > 0 && totalInstalled >= maxHelix;

            int rowY = startY + 18;
            int btnAreaWidth = 68;
            int maxTextW = leftW - btnAreaWidth - 8;

            for (ApiModelTypes.ThreadingHelix helix : currentTiers) {
                int count = cfg.getHelixCount(helix);
                String hLabel = helix.getTier().getFormatCode() + helix.getDisplayName().getString();
                graphics.drawString(font, font.plainSubstrByWidth(hLabel, maxTextW), startX + 4, rowY + 3, 0xFFFFFFFF, false);

                StringBuilder sb = new StringBuilder();
                if (helix.getGeneral() > 0) sb.append("§b⚛+").append(helix.getGeneral()).append(" ");
                if (helix.getSpeed() > 0) sb.append("§a⚡+").append(helix.getSpeed()).append(" ");
                if (helix.getEfficiency() > 0) sb.append("§e★+").append(helix.getEfficiency()).append(" ");
                if (helix.getParallels() > 0) sb.append("§c⚙+").append(helix.getParallels()).append(" ");
                if (helix.getThreading() > 0) sb.append("§9~+").append(helix.getThreading()).append(" ");
                String statStr = sb.toString().trim();
                graphics.drawString(font, font.plainSubstrByWidth(statStr, maxTextW), startX + 4, rowY + 15, 0xFFAAAAAA, false);

                int btnX = startX + leftW - btnAreaWidth;
                int btnY = rowY + 6;
                renderMiniBtn(graphics, font, "-", btnX, btnY, 14, mouseX, mouseY);
                graphics.drawCenteredString(font, String.valueOf(count), btnX + 22, btnY + 3, count > 0 ? 0xFF55FF55 : 0xFF888888);
                renderMiniBtn(graphics, font, "+", btnX + 30, btnY, 14, atMax ? 0xFF333333 : mouseX, mouseY);
                renderMiniBtn(graphics, font, "+10", btnX + 46, btnY, 20, atMax ? 0xFF333333 : mouseX, mouseY);

                boolean rowHover = mouseX >= startX && mouseX < btnX && mouseY >= rowY && mouseY < rowY + ROW_HEIGHT;
                if (rowHover && dialog != null) {
                    List<Component> tt = new ArrayList<>();
                    tt.add(helix.getDisplayName().copy().withStyle(net.minecraft.ChatFormatting.GOLD));
                    if (helix.getGeneral() > 0) {
                        tt.add(Component.literal("§b⚛ ").append(Component.translatable("gui.gtcalcboard.threading.stat.gen")).append(": +" + helix.getGeneral()));
                    }
                    if (helix.getSpeed() > 0) {
                        tt.add(Component.literal("§a⚡ ").append(Component.translatable("gui.gtcalcboard.threading.stat.spd")).append(": +" + helix.getSpeed()));
                    }
                    if (helix.getEfficiency() > 0) {
                        tt.add(Component.literal("§e★ ").append(Component.translatable("gui.gtcalcboard.threading.stat.eff")).append(": +" + helix.getEfficiency()));
                    }
                    if (helix.getParallels() > 0) {
                        tt.add(Component.literal("§c⚙ ").append(Component.translatable("gui.gtcalcboard.threading.stat.par")).append(": +" + helix.getParallels()));
                    }
                    if (helix.getThreading() > 0) {
                        tt.add(Component.literal("§9~ ").append(Component.translatable("gui.gtcalcboard.threading.stat.thrd")).append(": +" + helix.getThreading()));
                    }
                    dialog.setDeferredTooltip(tt);
                }

                rowY += ROW_HEIGHT;
            }

            String helixCapStr = maxHelix > 0
                    ? Component.translatable("gui.gtcalcboard.threading.helixes_cap", totalInstalled, maxHelix).getString()
                    : Component.translatable("gui.gtcalcboard.threading.helixes_count", totalInstalled).getString();
            graphics.drawString(font, font.plainSubstrByWidth(helixCapStr, leftW - 8), startX + 4, startY + height - 22, 0xFFFFFFFF, false);

            String baseStatsStr = Component.translatable("gui.gtcalcboard.threading.base_stats",
                    cfg.getBaseSpeed(), cfg.getBaseEfficiency(), cfg.getBaseParallels(), cfg.getBaseThreading()).getString();
            graphics.drawString(font, font.plainSubstrByWidth(baseStatsStr, leftW - 8), startX + 4, startY + height - 11, 0xFF888888, false);

            int rightX = startX + leftW + PANEL_GAP;
            int rightW = width - leftW - PANEL_GAP;
            graphics.fill(rightX, startY, rightX + rightW, startY + height, 0xFF14161E);
            graphics.renderOutline(rightX, startY, rightW, height, 0xFF2D3342);

            int remGen = cfg.getRemainingGeneral();
            int baseGen = cfg.getBaseGeneral();
            String genBadge = Component.translatable("gui.gtcalcboard.threading.stat.generalis", remGen, baseGen).getString();
            graphics.drawString(font, font.plainSubstrByWidth(genBadge, rightW - 8), rightX + 4, startY + 4, 0xFFFFFFFF, false);

            int statRowY = startY + 16;
            String vLabel = Component.translatable("gui.gtcalcboard.threading.stat.velocitas").getString();
            String vEffect = Component.translatable("gui.gtcalcboard.threading.effect.speed",
                    cfg.calculateDurationMultiplier(), 1.0 / Math.max(0.001, cfg.calculateDurationMultiplier())).getString();
            renderStatAllocationRow(graphics, font, rightX, statRowY, rightW, vLabel, cfg.getAssignedSpeed(), cfg.getTotalSpeed(),
                    vEffect, mouseX, mouseY);

            statRowY += 22;
            String eLabel = Component.translatable("gui.gtcalcboard.threading.stat.efficienta").getString();
            String eEffect = Component.translatable("gui.gtcalcboard.threading.effect.efficiency",
                    cfg.calculateEnergyMultiplier(), cfg.calculateEnergyMultiplier() * 100.0).getString();
            renderStatAllocationRow(graphics, font, rightX, statRowY, rightW, eLabel, cfg.getAssignedEfficiency(), cfg.getTotalEfficiency(),
                    eEffect, mouseX, mouseY);

            statRowY += 22;
            int effPar = cfg.getEffectiveParallels();
            double parPen = Math.sqrt(effPar);
            String pLabel = Component.translatable("gui.gtcalcboard.threading.stat.parallelismus").getString();
            String pEffect = Component.translatable("gui.gtcalcboard.threading.effect.parallels",
                    effPar, (parPen - 1.0) * 100.0).getString();
            renderStatAllocationRow(graphics, font, rightX, statRowY, rightW, pLabel, cfg.getAssignedParallels(), cfg.getTotalParallels(),
                    pEffect, mouseX, mouseY);

            statRowY += 22;
            int effThrd = cfg.getEffectiveThreads();
            String fLabel = Component.translatable("gui.gtcalcboard.threading.stat.filum").getString();
            String fEffect = Component.translatable("gui.gtcalcboard.threading.effect.threads", effThrd).getString();
            renderStatAllocationRow(graphics, font, rightX, statRowY, rightW, fLabel, cfg.getAssignedThreading(), cfg.getTotalThreading(),
                    fEffect, mouseX, mouseY);

            int actY = startY + height - 15;
            String rText = Component.translatable("gui.gtcalcboard.threading.btn.reset").getString();
            String sText = Component.translatable("gui.gtcalcboard.threading.btn.max_spd").getString();
            String eText = Component.translatable("gui.gtcalcboard.threading.btn.max_eff").getString();
            String pText = Component.translatable("gui.gtcalcboard.threading.btn.max_par").getString();
            int btnW1 = font.width(rText) + 8;
            int btnW2 = font.width(sText) + 8;
            int btnW3 = font.width(eText) + 8;
            int btnW4 = font.width(pText) + 8;
            int curBtnX = rightX + 4;
            renderMiniBtn(graphics, font, rText, curBtnX, actY, btnW1, mouseX, mouseY);
            curBtnX += btnW1 + 4;
            renderMiniBtn(graphics, font, sText, curBtnX, actY, btnW2, mouseX, mouseY);
            curBtnX += btnW2 + 4;
            renderMiniBtn(graphics, font, eText, curBtnX, actY, btnW3, mouseX, mouseY);
            curBtnX += btnW3 + 4;
            renderMiniBtn(graphics, font, pText, curBtnX, actY, btnW4, mouseX, mouseY);
        }

        private void renderStatAllocationRow(GuiGraphics graphics, Font font, int rx, int ry, int rw, String label, int assigned, int total, String statEffect, int mouseX, int mouseY) {
            graphics.drawString(font, label + " §8(+" + assigned + ")", rx + 4, ry + 1, 0xFFFFFFFF, false);
            graphics.drawString(font, statEffect, rx + 4, ry + 10, 0xFFAAAAAA, false);

            int btnX = rx + rw - 72;
            renderMiniBtn(graphics, font, "-10", btnX, ry + 2, 16, mouseX, mouseY);
            renderMiniBtn(graphics, font, "-1", btnX + 18, ry + 2, 14, mouseX, mouseY);
            renderMiniBtn(graphics, font, "+1", btnX + 34, ry + 2, 14, mouseX, mouseY);
            renderMiniBtn(graphics, font, "+10", btnX + 50, ry + 2, 20, mouseX, mouseY);
        }

        private void renderMiniBtn(GuiGraphics graphics, Font font, String label, int bx, int by, int bw, int mouseX, int mouseY) {
            boolean h = mouseX >= bx && mouseX <= bx + bw && mouseY >= by && mouseY <= by + 14;
            graphics.fill(bx, by, bx + bw, by + 14, h ? 0xFF3F4658 : 0xFF2B313E);
            graphics.renderOutline(bx, by, bw, 14, 0xFF454E62);
            graphics.drawCenteredString(font, label, bx + bw / 2, by + 3, 0xFFE0E6F0);
        }

        public boolean mouseClicked(int startX, int startY, int width, int height, double mouseX, double mouseY, ApiModelNode node) {
            CompatStart.ThreadingConfig cfg = CompatStart.Threading.getThreadingConfig(node);

            int leftW = LEFT_PANEL_WIDTH;
            if (mouseX >= startX && mouseX <= startX + leftW && mouseY >= startY && mouseY <= startY + height) {
                int tabW = leftW / 4;
                if (mouseY >= startY && mouseY <= startY + 14) {
                    int clickedTab = (int) ((mouseX - startX) / tabW);
                    if (clickedTab >= 0 && clickedTab < 4) {
                        selectedHelixTab = clickedTab;
                        return true;
                    }
                }

                ApiModelTypes.ThreadingHelix[] currentTiers;
                if (selectedHelixTab == 0) {
                    currentTiers = new ApiModelTypes.ThreadingHelix[]{ApiModelTypes.ThreadingHelix.UEV_SUPREME, ApiModelTypes.ThreadingHelix.UXV_SUPREME, ApiModelTypes.ThreadingHelix.MAX_SUPREME};
                } else if (selectedHelixTab == 1) {
                    currentTiers = new ApiModelTypes.ThreadingHelix[]{ApiModelTypes.ThreadingHelix.UHV_OVERDRIVE, ApiModelTypes.ThreadingHelix.UIV_OVERDRIVE, ApiModelTypes.ThreadingHelix.OPV_OVERDRIVE};
                } else if (selectedHelixTab == 2) {
                    currentTiers = new ApiModelTypes.ThreadingHelix[]{ApiModelTypes.ThreadingHelix.UHV_COPROCESSOR, ApiModelTypes.ThreadingHelix.UIV_COPROCESSOR, ApiModelTypes.ThreadingHelix.OPV_COPROCESSOR};
                } else {
                    currentTiers = new ApiModelTypes.ThreadingHelix[]{ApiModelTypes.ThreadingHelix.UHV_WEAVING, ApiModelTypes.ThreadingHelix.UIV_WEAVING, ApiModelTypes.ThreadingHelix.OPV_WEAVING};
                }

                int rowY = startY + 18;
                for (ApiModelTypes.ThreadingHelix helix : currentTiers) {
                    int btnX = startX + leftW - 68;
                    int btnY = rowY + 6;
                    if (mouseX >= btnX && mouseX <= btnX + 14 && mouseY >= btnY && mouseY <= btnY + 14) {
                        cfg.addHelixCount(helix, -1);
                        return true;
                    }
                    if (mouseX >= btnX + 30 && mouseX <= btnX + 44 && mouseY >= btnY && mouseY <= btnY + 14) {
                        cfg.addHelixCount(helix, 1);
                        return true;
                    }
                    if (mouseX >= btnX + 46 && mouseX <= btnX + 66 && mouseY >= btnY && mouseY <= btnY + 14) {
                        cfg.addHelixCount(helix, 10);
                        return true;
                    }
                    rowY += ROW_HEIGHT;
                }
            }

            int rightX = startX + leftW + PANEL_GAP;
            int rightW = width - leftW - PANEL_GAP;
            if (mouseX >= rightX && mouseX <= rightX + rightW && mouseY >= startY && mouseY <= startY + height) {
                int btnX = rightX + rightW - 72;

                int statRowY = startY + 16;
                if (mouseY >= statRowY + 2 && mouseY <= statRowY + 16) {
                    if (mouseX >= btnX && mouseX <= btnX + 16) {
                        cfg.setAssignedSpeed(Math.max(0, cfg.getAssignedSpeed() - 10));
                        return true;
                    }
                    if (mouseX >= btnX + 18 && mouseX <= btnX + 32) {
                        cfg.setAssignedSpeed(Math.max(0, cfg.getAssignedSpeed() - 1));
                        return true;
                    }
                    if (mouseX >= btnX + 34 && mouseX <= btnX + 48) {
                        int add = Math.min(1, cfg.getRemainingGeneral());
                        cfg.setAssignedSpeed(cfg.getAssignedSpeed() + add);
                        return true;
                    }
                    if (mouseX >= btnX + 50 && mouseX <= btnX + 70) {
                        int add = Math.min(10, cfg.getRemainingGeneral());
                        cfg.setAssignedSpeed(cfg.getAssignedSpeed() + add);
                        return true;
                    }
                }

                statRowY += 22;
                if (mouseY >= statRowY + 2 && mouseY <= statRowY + 16) {
                    if (mouseX >= btnX && mouseX <= btnX + 16) {
                        cfg.setAssignedEfficiency(Math.max(0, cfg.getAssignedEfficiency() - 10));
                        return true;
                    }
                    if (mouseX >= btnX + 18 && mouseX <= btnX + 32) {
                        cfg.setAssignedEfficiency(Math.max(0, cfg.getAssignedEfficiency() - 1));
                        return true;
                    }
                    if (mouseX >= btnX + 34 && mouseX <= btnX + 48) {
                        int add = Math.min(1, cfg.getRemainingGeneral());
                        cfg.setAssignedEfficiency(cfg.getAssignedEfficiency() + add);
                        return true;
                    }
                    if (mouseX >= btnX + 50 && mouseX <= btnX + 70) {
                        int add = Math.min(10, cfg.getRemainingGeneral());
                        cfg.setAssignedEfficiency(cfg.getAssignedEfficiency() + add);
                        return true;
                    }
                }

                statRowY += 22;
                if (mouseY >= statRowY + 2 && mouseY <= statRowY + 16) {
                    if (mouseX >= btnX && mouseX <= btnX + 16) {
                        cfg.setAssignedParallels(Math.max(0, cfg.getAssignedParallels() - 10));
                        return true;
                    }
                    if (mouseX >= btnX + 18 && mouseX <= btnX + 32) {
                        cfg.setAssignedParallels(Math.max(0, cfg.getAssignedParallels() - 1));
                        return true;
                    }
                    if (mouseX >= btnX + 34 && mouseX <= btnX + 48) {
                        int add = Math.min(1, cfg.getRemainingGeneral());
                        cfg.setAssignedParallels(cfg.getAssignedParallels() + add);
                        return true;
                    }
                    if (mouseX >= btnX + 50 && mouseX <= btnX + 70) {
                        int add = Math.min(10, cfg.getRemainingGeneral());
                        cfg.setAssignedParallels(cfg.getAssignedParallels() + add);
                        return true;
                    }
                }

                statRowY += 22;
                if (mouseY >= statRowY + 2 && mouseY <= statRowY + 16) {
                    if (mouseX >= btnX && mouseX <= btnX + 16) {
                        cfg.setAssignedThreading(Math.max(0, cfg.getAssignedThreading() - 10));
                        return true;
                    }
                    if (mouseX >= btnX + 18 && mouseX <= btnX + 32) {
                        cfg.setAssignedThreading(Math.max(0, cfg.getAssignedThreading() - 1));
                        return true;
                    }
                    if (mouseX >= btnX + 34 && mouseX <= btnX + 48) {
                        int add = Math.min(1, cfg.getRemainingGeneral());
                        cfg.setAssignedThreading(cfg.getAssignedThreading() + add);
                        return true;
                    }
                    if (mouseX >= btnX + 50 && mouseX <= btnX + 70) {
                        int add = Math.min(10, cfg.getRemainingGeneral());
                        cfg.setAssignedThreading(cfg.getAssignedThreading() + add);
                        return true;
                    }
                }

                int actY = startY + height - 15;
                if (mouseY >= actY && mouseY <= actY + 14) {
                    net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
                    Font font = mc != null ? mc.font : null;
                    String rText = Component.translatable("gui.gtcalcboard.threading.btn.reset").getString();
                    String sText = Component.translatable("gui.gtcalcboard.threading.btn.max_spd").getString();
                    String eText = Component.translatable("gui.gtcalcboard.threading.btn.max_eff").getString();
                    String pText = Component.translatable("gui.gtcalcboard.threading.btn.max_par").getString();
                    int btnW1 = (font != null ? font.width(rText) : 32) + 8;
                    int btnW2 = (font != null ? font.width(sText) : 38) + 8;
                    int btnW3 = (font != null ? font.width(eText) : 38) + 8;
                    int btnW4 = (font != null ? font.width(pText) : 34) + 8;

                    int curBtnX = rightX + 4;
                    if (mouseX >= curBtnX && mouseX <= curBtnX + btnW1) {
                        cfg.reset();
                        return true;
                    }
                    curBtnX += btnW1 + 4;
                    if (mouseX >= curBtnX && mouseX <= curBtnX + btnW2) {
                        cfg.setAssignedSpeed(cfg.getAssignedSpeed() + cfg.getRemainingGeneral());
                        return true;
                    }
                    curBtnX += btnW2 + 4;
                    if (mouseX >= curBtnX && mouseX <= curBtnX + btnW3) {
                        cfg.setAssignedEfficiency(cfg.getAssignedEfficiency() + cfg.getRemainingGeneral());
                        return true;
                    }
                    curBtnX += btnW3 + 4;
                    if (mouseX >= curBtnX && mouseX <= curBtnX + btnW4) {
                        cfg.setAssignedParallels(cfg.getAssignedParallels() + cfg.getRemainingGeneral());
                        return true;
                    }
                }
            }

            return false;
        }
    }
}
