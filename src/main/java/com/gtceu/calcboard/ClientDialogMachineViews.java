package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ObjIntConsumer;
import java.util.function.ToIntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

/** Special lower-body views of the machine settings dialog. */
public final class ClientDialogMachineViews {
    private ClientDialogMachineViews() {}

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private static String tr(String key) {
        return Component.translatable(key).getString();
    }

    private static void playClickSound() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    /** Panel background used by all views. */
    private static void panel(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, 0xFF14161E);
        g.renderOutline(x, y, w, h, 0xFF2D3342);
    }

    /** A small labelled button at an offset from a row's start. */
    private record Btn(String label, int dx, int w, Runnable action) {}

    /** Star Technology Bacterial Hydrocarbon Harvester: production and metabolism tiers. */
    public static class Bacteria {

        private static final int LEFT_W = 210;
        private record Preset(String key, int bg, int hoverBg, int prod, int meta) {}

        private static final Preset[] PRESETS = {
                new Preset("gui.gtcalcboard.bacteria_stats.preset_perfect", 0xFF2A422D, 0xFF3E6643, 5, 1),
                new Preset("gui.gtcalcboard.bacteria_stats.preset_default", 0xFF252D3D, 0xFF35445E, 5, 5),
                new Preset("gui.gtcalcboard.bacteria_stats.preset_initial", 0xFF3D2525, 0xFF5E3535, 1, 5),
        };

        private final ClientDialogMachine dialog;

        public Bacteria(ClientDialogMachine dialog) {
            this.dialog = dialog;
        }

        public void render(GuiGraphics g, Font font, CoreModelNode node, int startX, int startY, int width, int height, int mouseX, int mouseY) {
            panel(g, startX, startY, LEFT_W, height);
            g.drawString(font, "§d✦ " + tr("gui.gtcalcboard.bacteria_stats.title"), startX + 6, startY + 6, 0xFFFFFFFF, false);

            int x = startX + 6;
            int w = LEFT_W - 12;
            int prod = CompatStarTech.Bacteria.getProduction(node);
            int meta = CompatStarTech.Bacteria.getMetabolism(node);

            renderStatControl(g, font, "gui.gtcalcboard.bacteria_stats.production", prod, true, "§e", x, startY + 22, mouseX, mouseY);
            String multText = String.format(Locale.ROOT, "%,dx", prod);
            g.drawString(font, "§7" + Component.translatable("gui.gtcalcboard.bacteria_stats.production_desc", multText).getString(), x, startY + 50, 0xFFAAAAAA, false);

            renderStatControl(g, font, "gui.gtcalcboard.bacteria_stats.metabolism", meta, false, "§b", x, startY + 64, mouseX, mouseY);
            String saving = meta == 1 ? "§a(-93.8%)" : (meta == 5 ? "§c(100%)" : "§e(2^" + meta + ")");
            String summary = String.format(Locale.ROOT, "§7%s: §e%d §7| §7%s: §a%,d mB %s",
                    tr("gui.gtcalcboard.bacteria_stats.sugar"), 1 << meta,
                    tr("gui.gtcalcboard.bacteria_stats.biomass"), 100L << meta, saving);
            g.drawString(font, font.plainSubstrByWidth(summary, w), x, startY + 92, 0xFF888888, false);

            g.fill(x, startY + 112, startX + LEFT_W - 6, startY + 113, 0xFF2D3342);

            g.drawString(font, "§6★ " + tr("gui.gtcalcboard.bacteria_stats.presets"), x, startY + 118, 0xFFFFFFFF, false);
            for (int i = 0; i < PRESETS.length; i++) {
                int by = startY + 130 + i * 17;
                boolean hov = in(mouseX, mouseY, x, by, w, 14);
                g.fill(x, by, x + w, by + 14, hov ? PRESETS[i].hoverBg() : PRESETS[i].bg());
                g.renderOutline(x, by, w, 14, hov ? 0xFF88BBFF : 0xFF3D4C63);
                g.drawCenteredString(font, font.plainSubstrByWidth(tr(PRESETS[i].key()), w - 4), x + w / 2, by + 3, 0xFFFFFFFF);
            }

            renderPreview(g, font, node, startX + LEFT_W + 4, startY, width - LEFT_W - 4, height);
        }

        /** Title with a bar of filled squares, then [-] value / 5 [+]. */
        private static void renderStatControl(GuiGraphics g, Font font, String titleKey, int stat, boolean highIsGood, String valueColor, int x, int y, int mouseX, int mouseY) {
            g.drawString(font, "§f" + tr(titleKey) + ": " + formatStatBar(stat, highIsGood), x, y, 0xFFFFFFFF, false);
            int btnY = y + 12;
            renderStepperButton(g, font, "-", x, btnY, mouseX, mouseY);
            g.drawString(font, valueColor + stat + " / 5", x + 30, btnY + 3, 0xFFFFFFFF, false);
            renderStepperButton(g, font, "+", x + 68, btnY, mouseX, mouseY);
        }

        private static void renderStepperButton(GuiGraphics g, Font font, String text, int x, int y, int mouseX, int mouseY) {
            boolean hov = in(mouseX, mouseY, x, y, 20, 14);
            g.fill(x, y, x + 20, y + 14, hov ? 0xFF35445E : 0xFF1C273A);
            g.renderOutline(x, y, 20, 14, hov ? 0xFF5890FF : 0xFF2A3448);
            g.drawCenteredString(font, text, x + 10, y + 3, 0xFFFFFFFF);
        }

        private static void renderPreview(GuiGraphics g, Font font, CoreModelNode node, int rightX, int startY, int rightW, int height) {
            panel(g, rightX, startY, rightW, height);
            g.drawString(font, "§b▦ " + tr("gui.gtcalcboard.bacteria_stats.preview_title"), rightX + 6, startY + 6, 0xFFFFFFFF, false);
            g.drawString(font, "§78.0s (160t) | ZPM 65.5k EU/t", rightX + 6, startY + 18, 0xFF888888, false);
            g.fill(rightX + 6, startY + 29, rightX + rightW - 6, startY + 30, 0xFF2D3342);

            int cy = startY + 34;
            g.drawString(font, "§6↳ " + tr("gui.gtcalcboard.bacteria_stats.inputs_header") + ":", rightX + 6, cy, 0xFFDDDDDD, false);
            cy += 12;
            for (CoreModelPorts.Projected p : node.getProjectedInputs()) {
                String line = String.format(Locale.ROOT, "  §7- §f%s: §e%,.0f%s", p.stack().getDisplayName(), p.stack().getAmount(), p.stack().isFluid() ? " mB" : "x");
                g.drawString(font, font.plainSubstrByWidth(line, rightW - 12), rightX + 6, cy, 0xFFFFFFFF, false);
                cy += 11;
            }

            g.fill(rightX + 6, cy + 2, rightX + rightW - 6, cy + 3, 0xFF2D3342);
            cy += 7;
            g.drawString(font, "§a↳ " + tr("gui.gtcalcboard.bacteria_stats.outputs_header") + ":", rightX + 6, cy, 0xFFDDDDDD, false);
            cy += 12;
            for (CoreModelPorts.Projected p : node.getProjectedOutputs()) {
                String line = String.format(Locale.ROOT, "  §7- §f%s: §a%,.0f mB", p.stack().getDisplayName(), p.stack().getAmount());
                g.drawString(font, font.plainSubstrByWidth(line, rightW - 12), rightX + 6, cy, 0xFFFFFFFF, false);
                cy += 11;
            }
        }

        public boolean mouseClicked(int startX, int startY, double mouseX, double mouseY, int button, CoreModelNode node) {
            if (button != 0) return false;
            int x = startX + 6;
            int prod = CompatStarTech.Bacteria.getProduction(node);
            int meta = CompatStarTech.Bacteria.getMetabolism(node);

            if (in(mouseX, mouseY, x, startY + 34, 20, 14)) return setStats(node, prod - 1, meta);
            if (in(mouseX, mouseY, x + 68, startY + 34, 20, 14)) return setStats(node, prod + 1, meta);
            if (in(mouseX, mouseY, x, startY + 76, 20, 14)) return setStats(node, prod, meta - 1);
            if (in(mouseX, mouseY, x + 68, startY + 76, 20, 14)) return setStats(node, prod, meta + 1);
            for (int i = 0; i < PRESETS.length; i++) {
                if (in(mouseX, mouseY, x, startY + 130 + i * 17, LEFT_W - 12, 14)) return setStats(node, PRESETS[i].prod(), PRESETS[i].meta());
            }
            return false;
        }

        private boolean setStats(CoreModelNode node, int prod, int meta) {
            playClickSound();
            CompatStarTech.Bacteria.setProduction(node, prod);
            CompatStarTech.Bacteria.setMetabolism(node, meta);
            node.syncProjectedPorts();
            dialog.getParent().markSummaryDirty();
            return true;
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

    /** GregTech Modular Combustion Frame: coolant, module slots and presets. */
    public static class Mcf {

        private static final int LEFT_W = 168;
        private static final String[][] COOLANTS = {
                {"none", "gui.gtcalcboard.mcf.coolant_none"},
                {"distilled_water", "gui.gtcalcboard.mcf.coolant_distilled"},
                {"deionized_water", "gui.gtcalcboard.mcf.coolant_deionized"},
        };
        private static final String[] PRESET_KEYS = {"gui.gtcalcboard.mcf.preset_8x_ucm", "gui.gtcalcboard.mcf.preset_8x_scm", "gui.gtcalcboard.mcf.preset_clear"};
        private static final int[] PRESET_DX = {4, 94, 184};
        private static final int[] PRESET_W = {86, 86, 64};

        private final ClientDialogMachine dialog;
        private double scrollY = 0;

        public Mcf(ClientDialogMachine dialog) {
            this.dialog = dialog;
        }

        public void render(GuiGraphics g, Font font, CoreModelNode node, int startX, int startY, int width, int height, int mouseX, int mouseY) {
            renderLeftPanel(g, font, node, startX, startY, height, mouseX, mouseY);
            int rightX = startX + LEFT_W + 4;
            int rightW = width - LEFT_W - 4;
            panel(g, rightX, startY, rightW, height);
            for (int i = 0; i < PRESET_KEYS.length; i++) {
                int bx = rightX + PRESET_DX[i];
                int by = startY + 3;
                boolean hover = in(mouseX, mouseY, bx, by, PRESET_W[i], 13);
                g.fill(bx, by, bx + PRESET_W[i], by + 13, hover ? 0xFF35445C : 0xFF232B3A);
                g.renderOutline(bx, by, PRESET_W[i], 13, hover ? 0xFF58D3FF : 0xFF3D4C63);
                g.drawCenteredString(font, tr(PRESET_KEYS[i]), bx + PRESET_W[i] / 2, by + 3, hover ? 0xFF58D3FF : 0xFFB0C0D8);
            }
            g.fill(rightX + 4, startY + 18, rightX + rightW - 4, startY + 19, 0xFF2D3342);
            renderSlotRows(g, font, CompatGregtechCombustion.getMCFConfiguration(node), rightX, startY, rightW, height, mouseX, mouseY);
        }

        private void renderLeftPanel(GuiGraphics g, Font font, CoreModelNode node, int startX, int startY, int height, int mouseX, int mouseY) {
            panel(g, startX, startY, LEFT_W, height);
            int x = startX + 4;
            int w = LEFT_W - 8;
            g.drawString(font, "§b✦ " + tr("gui.gtcalcboard.mcf.cooling_boost"), x, startY + 4, 0xFFFFFFFF, false);

            String currentCoolant = CompatGregtechCombustion.getMCFCoolantType(node);
            for (int i = 0; i < COOLANTS.length; i++) {
                int oy = startY + 16 + i * 15;
                boolean selected = COOLANTS[i][0].equalsIgnoreCase(currentCoolant);
                boolean hover = in(mouseX, mouseY, x, oy, w, 13);
                g.fill(x, oy, x + w, oy + 13, hover ? 0xFF252D3D : (selected ? 0xFF1C273A : 0xFF1B202B));
                g.renderOutline(x, oy, w, 13, selected ? 0xFF5890FF : (hover ? 0xFF3D4C63 : 0xFF2A3448));
                String label = (selected ? "§a● " : "§7○ ") + tr(COOLANTS[i][1]);
                g.drawString(font, font.plainSubstrByWidth(label, w - 4), x + 4, oy + 3, selected ? 0xFFFFFFFF : 0xFFAAAAAA, false);
            }

            int activeModules = CompatGregtechCombustion.getMCFConfiguration(node).getActiveSlotCount();
            String demandText = "none".equalsIgnoreCase(currentCoolant)
                    ? "0 B/hr"
                    : String.format(Locale.ROOT, "%,d B/hr (%.1f mB/s)", (long) activeModules * 500, CompatGregtechCombustion.getCentralCoolantDemandMbPerSec(node));
            g.drawString(font, font.plainSubstrByWidth("§7" + Component.translatable("gui.gtcalcboard.mcf.coolant_demand", demandText).getString(), w), x, startY + 62, 0xFFFFFFFF, false);

            g.fill(x, startY + 75, startX + LEFT_W - 4, startY + 76, 0xFF2D3342);

            double totalPower = CompatGregtechCombustion.computeMCFTotalPower(node);
            g.drawString(font, "§e⚡ " + Component.translatable("gui.gtcalcboard.mcf.net_generation", String.format(Locale.ROOT, "%,d EU/t", (long) totalPower)).getString(), x, startY + 79, 0xFFFFFFFF, false);
            g.drawString(font, "§d↳ " + CompatGregtechCombustion.getLaserHatchRecommendation(totalPower).label(), x, startY + 91, 0xFFB0C0D8, false);
            g.drawString(font, font.plainSubstrByWidth("§b▦ " + Component.translatable("gui.gtcalcboard.mcf.bom_summary", String.valueOf(activeModules)).getString(), w), x, startY + 103, 0xFFA0C0B0, false);

            int fy = startY + 115;
            for (Map.Entry<CompatGregtechMcf.Fuel, Double> entry : CompatGregtechCombustion.getMCFFuelDemandMbPerSec(node).entrySet()) {
                if (fy + 10 > startY + height) break;
                String fuelStr = String.format(Locale.ROOT, "§6⛽ %s: §e%.1f §7mB/t", entry.getKey().getDisplayName(), entry.getValue() / 20.0);
                g.drawString(font, font.plainSubstrByWidth(fuelStr, w), x, fy, 0xFFFFFFFF, false);
                fy += 11;
            }
        }

        /** x of the module type, fuel and oxidizer buttons, and the oxidizer button width. */
        private static int[] slotColumns(int rightX, int rightW) {
            int typeX = rightX + 38;
            int fuelX = typeX + 71;
            int oxX = fuelX + 97;
            return new int[] {typeX, fuelX, oxX, rightW - (oxX - rightX) - 6};
        }

        private void renderSlotRows(GuiGraphics g, Font font, CompatGregtechMcf.SlotConfig cfg, int rightX, int startY, int rightW, int height, int mouseX, int mouseY) {
            int clipTop = startY + 20;
            int clipBottom = startY + height - 2;
            dialog.enableScaledScissor(g, rightX + 2, clipTop, rightX + rightW - 2, clipBottom);
            int[] col = slotColumns(rightX, rightW);

            for (int i = 0; i < CompatGregtechMcf.SlotConfig.MAX_SLOTS; i++) {
                CompatGregtechMcf.Slot slot = cfg.getSlot(i);
                int rowY = startY + 20 + i * 14 - (int) scrollY;
                if (rowY + 13 < clipTop || rowY > clipBottom) continue;

                boolean enabled = slot.isEnabled();
                g.fill(rightX + 4, rowY, rightX + rightW - 4, rowY + 13, enabled ? 0xFF1C212E : 0xFF161922);
                int cbX = rightX + 6;
                g.fill(cbX, rowY + 1, cbX + 11, rowY + 12, enabled ? 0xFF285038 : 0xFF222632);
                g.renderOutline(cbX, rowY + 1, 11, 11, enabled ? 0xFF45A065 : 0xFF3D4759);
                g.drawCenteredString(font, enabled ? "✔" : "", cbX + 5, rowY + 2, 0xFF55FF55);
                g.drawString(font, "#" + (i + 1), rightX + 20, rowY + 3, enabled ? 0xFFFFFFFF : 0xFF777777, false);

                boolean boosted = slot.isOxidizerBoosted();
                int amps = boosted ? slot.getModuleType().getBoostAmps() : slot.getModuleType().getBaseAmps();
                renderSlotBtn(g, font, slot.getModuleType().getDisplayName(), col[0], rowY + 1, 68, mouseX, mouseY, enabled, 0xFF58D3FF);
                renderSlotBtn(g, font, slot.getFuel().getDisplayName(), col[1], rowY + 1, 94, mouseX, mouseY, enabled, 0xFFFFB347);
                renderSlotBtn(g, font, (boosted ? "⚡ Ox " : "○ Ox ") + amps + "A", col[2], rowY + 1, col[3], mouseX, mouseY, enabled, boosted ? 0xFF55FF55 : 0xFF888888);

                if (enabled && in(mouseX, mouseY, col[1], rowY + 1, 94, 11)) {
                    CompatGregtechMcf.Fuel fuel = slot.getFuel();
                    double demandPerTick = ((double) slot.getModuleType().getTier().getVoltage() * (boosted ? 2.0 : 1.0)) / fuel.getEnergyPerMb();
                    dialog.setDeferredTooltip(List.of(
                            Component.literal("§6" + fuel.getDisplayName()),
                            Component.literal(String.format(Locale.ROOT, "§7Demand: §e%.2f §7mB/t (§e%.1f §7mB/s)", demandPerTick, demandPerTick * 20.0))));
                }
            }
            ClientGui.Scissor.disableScissor(g);
        }

        private static void renderSlotBtn(GuiGraphics g, Font font, String label, int bx, int by, int bw, int mouseX, int mouseY, boolean active, int textColor) {
            boolean hover = in(mouseX, mouseY, bx, by, bw, 11);
            g.fill(bx, by, bx + bw, by + 11, hover ? 0xFF35445C : (active ? 0xFF232B3A : 0xFF1A1E29));
            g.renderOutline(bx, by, bw, 11, hover ? 0xFF58D3FF : (active ? 0xFF3D4C63 : 0xFF2A303F));
            g.drawCenteredString(font, font.plainSubstrByWidth(label, bw - 2), bx + bw / 2, by + 2, active ? textColor : 0xFF666666);
        }

        public boolean mouseClicked(int startX, int startY, int width, int height, double mX, double mY, int button, CoreModelNode node) {
            // Left panel: coolant choice
            if (mX >= startX + 4 && mX <= startX + LEFT_W - 4) {
                for (int i = 0; i < COOLANTS.length; i++) {
                    int oy = startY + 16 + i * 15;
                    if (mY >= oy && mY <= oy + 13) {
                        CompatGregtechCombustion.setMCFCoolantType(node, COOLANTS[i][0]);
                        onConfigChanged(node);
                        return true;
                    }
                }
            }

            int rightX = startX + LEFT_W + 4;
            int rightW = width - LEFT_W - 4;
            CompatGregtechMcf.SlotConfig cfg = CompatGregtechCombustion.getMCFConfiguration(node);

            if (mY >= startY + 3 && mY <= startY + 16) {
                for (int i = 0; i < PRESET_KEYS.length; i++) {
                    if (mX >= rightX + PRESET_DX[i] && mX <= rightX + PRESET_DX[i] + PRESET_W[i]) {
                        switch (i) {
                            case 0 -> cfg.applyPreset8xUCM();
                            case 1 -> cfg.applyPreset8xSCM();
                            default -> cfg.clearAll();
                        }
                        saveAndNotify(cfg, node);
                        return true;
                    }
                }
                return false;
            }

            if (mY < startY + 20 || mY > startY + height - 2) return false;
            int[] col = slotColumns(rightX, rightW);
            for (int i = 0; i < CompatGregtechMcf.SlotConfig.MAX_SLOTS; i++) {
                int rowY = startY + 20 + i * 14 - (int) scrollY;
                if (mY < rowY || mY > rowY + 13) continue;

                CompatGregtechMcf.Slot slot = cfg.getSlot(i);
                if (mX >= rightX + 6 && mX <= rightX + 17) {
                    slot.setEnabled(!slot.isEnabled());
                } else if (mX >= col[0] && mX <= col[0] + 68) {
                    slot.setModuleType(button == 1 ? previousModuleType(slot.getModuleType()) : slot.getModuleType().next());
                    slot.setEnabled(true);
                } else if (mX >= col[1] && mX <= col[1] + 94) {
                    slot.setFuel(button == 1 ? slot.getModuleType().getPreviousFuel(slot.getFuel()) : slot.getModuleType().getNextFuel(slot.getFuel()));
                    slot.setEnabled(true);
                } else if (mX >= col[2] && mX <= col[2] + col[3]) {
                    slot.setOxidizerBoosted(!slot.isOxidizerBoosted());
                    slot.setEnabled(true);
                } else {
                    continue;
                }
                saveAndNotify(cfg, node);
                return true;
            }
            return false;
        }

        private static void saveAndNotify(CompatGregtechMcf.SlotConfig cfg, CoreModelNode node) {
            cfg.saveToNode(node);
            onConfigChanged(node);
        }

        private static void onConfigChanged(CoreModelNode node) {
            CompatGregtechCombustion.syncCombustionInputs(node);
            playClickSound();
        }

        private static CompatGregtechMcf.ModuleType previousModuleType(CompatGregtechMcf.ModuleType current) {
            CompatGregtechMcf.ModuleType[] vals = CompatGregtechMcf.ModuleType.values();
            int idx = current != null ? current.ordinal() : 0;
            return vals[(idx - 1 + vals.length) % vals.length];
        }

        public boolean mouseScrolled(double mX, double mY, double delta, int startX, int startY, int width, int height) {
            int rightX = startX + LEFT_W + 4;
            if (!in(mX, mY, rightX, startY + 20, width - LEFT_W - 4, height - 20)) return false;
            double maxScroll = Math.max(0, CompatGregtechMcf.SlotConfig.MAX_SLOTS * 14 - (height - 22));
            scrollY = Math.max(0, Math.min(maxScroll, scrollY - delta * 14.0));
            return true;
        }
    }

    /** Manual override of recipe duration, base EU/t and ingredient amounts. */
    public static class RecipeOverride {

        private static final int DUR_BOX_W = 34;
        private static final int PWR_BOX_W = 36;
        private static final int GEN_W = 44;
        private static final int AMT_BOX_W = 42;
        private static final int RESET_W = 104;

        private final ClientDialogMachine dialog;
        private CoreModelNode node;

        private final EditBox durationBox;
        private final EditBox powerBox;
        private final EditBox amountBox;

        private boolean isInputSelected = true;
        private int selectedIngredientIndex = 0;
        private int inputScroll = 0;
        private int outputScroll = 0;
        private boolean isSyncing = false;

        private final Btn[] durationButtons = {
                new Btn("-20t", 0, 24, () -> setDuration(Math.max(1.0, node.getBaseDurationTicks() - 20.0))),
                new Btn("+20t", 26, 24, () -> setDuration(Math.max(1.0, node.getBaseDurationTicks() + 20.0))),
                new Btn("1s", 52, 18, () -> setDuration(20.0)),
                new Btn("5s", 72, 18, () -> setDuration(100.0)),
        };
        private final Btn[] powerButtons = {
                new Btn("0", 0, 14, () -> setPower(0.0)),
                new Btn("32", 16, 18, () -> setPower(32.0)),
                new Btn("128", 36, 22, () -> setPower(128.0)),
                new Btn("512", 60, 22, () -> setPower(512.0)),
        };
        private final Btn[] amountButtons = {
                new Btn("-1", 0, 16, () -> stepSelectedAmount(-1.0)),
                new Btn("+1", 18, 16, () -> stepSelectedAmount(1.0)),
                new Btn("/2", 36, 16, () -> scaleSelectedAmount(0.5)),
                new Btn("x2", 54, 16, () -> scaleSelectedAmount(2.0)),
        };

        /** Positions in the top row: duration box, seconds text, duration buttons, power label/box, generator toggle, power buttons. */
        private record Header(String durLabel, String secStr, String pwrLabel, int durBoxX, int secX, int durBtnX, int pwrStartX, int pwrBoxX, int genX, int pwrBtnX) {}

        public RecipeOverride(ClientDialogMachine dialog) {
            this.dialog = dialog;
            Font font = Minecraft.getInstance().font;
            this.durationBox = numberBox(font, DUR_BOX_W, 8, "gui.gtcalcboard.config.override.duration", val -> {
                if (val > 0.0) {
                    node.overrideDurationTicks(val);
                    notifyGraphChanged();
                }
            });
            this.powerBox = numberBox(font, PWR_BOX_W, 10, "gui.gtcalcboard.config.override.power", val -> {
                if (val >= 0.0) {
                    node.overrideBaseEUt(val, node.isGenerator());
                    notifyGraphChanged();
                }
            });
            this.amountBox = numberBox(font, AMT_BOX_W, 10, "gui.gtcalcboard.config.override.amount", val -> {
                if (val > 0.0) {
                    if (selectedIngredientIndex >= 0 && !isSelectedAuxiliary()) overrideAmount(isInputSelected, selectedIngredientIndex, val);
                    notifyGraphChanged();
                }
            });
        }

        private EditBox numberBox(Font font, int w, int maxLength, String key, java.util.function.DoubleConsumer onValue) {
            EditBox box = new EditBox(font, 0, 0, w, 14, Component.translatable(key));
            box.setMaxLength(maxLength);
            box.setResponder(text -> {
                if (isSyncing || node == null) return;
                try {
                    onValue.accept(Double.parseDouble(text.trim()));
                } catch (NumberFormatException ignored) {}
            });
            return box;
        }

        public void init(CoreModelNode node) {
            this.node = node;
            this.inputScroll = 0;
            this.outputScroll = 0;
            for (EditBox box : boxes()) box.setFocused(false);
            selectDefaultIngredient();
            syncBoxesFromNode();
        }

        private EditBox[] boxes() {
            return new EditBox[] {durationBox, powerBox, amountBox};
        }

        private void selectDefaultIngredient() {
            if (!node.getInputs().isEmpty()) {
                isInputSelected = true;
                selectedIngredientIndex = 0;
            } else if (!node.getOutputs().isEmpty()) {
                isInputSelected = false;
                selectedIngredientIndex = 0;
            } else {
                selectedIngredientIndex = -1;
            }
        }

        private void syncBoxesFromNode() {
            isSyncing = true;
            try {
                durationBox.setValue(formatNumber(node.getBaseDurationTicks()));
                powerBox.setValue(formatNumber(node.getBaseEUt()));
                syncAmountBox();
            } finally {
                isSyncing = false;
            }
        }

        private void syncAmountBox() {
            CoreModelRecipe.Stack stack = getSelectedStack();
            amountBox.setValue(stack != null && !isSelectedAuxiliary() ? formatNumber(stack.getAmount()) : "");
        }

        /** Sets a box without firing its responder. */
        private void setQuietly(EditBox box, double value) {
            isSyncing = true;
            box.setValue(formatNumber(value));
            isSyncing = false;
        }

        private CoreModelRecipe.Stack getSelectedStack() {
            if (selectedIngredientIndex < 0) return null;
            List<CoreModelRecipe.Stack> list = isInputSelected ? node.getInputs() : node.getOutputs();
            return selectedIngredientIndex < list.size() ? list.get(selectedIngredientIndex) : null;
        }

        private boolean isAux(boolean isInput, int idx) {
            return isInput ? node.isAuxiliaryInputPort(idx) : node.isAuxiliaryOutputPort(idx);
        }

        private boolean isSelectedAuxiliary() {
            return selectedIngredientIndex >= 0 && isAux(isInputSelected, selectedIngredientIndex);
        }

        private void overrideAmount(boolean isInput, int idx, double amount) {
            if (isInput) {
                node.overrideInputAmount(idx, amount);
            } else {
                node.overrideOutputAmount(idx, amount);
            }
        }

        private void notifyGraphChanged() {
            dialog.getParent().markSummaryDirty();
        }

        private Header header(Font font, int startX, int width) {
            String durLabel = "§f⏱ " + tr("gui.gtcalcboard.config.override.duration");
            String secStr = String.format(Locale.ROOT, "§7%.2fs", node.getBaseDurationTicks() / 20.0);
            String pwrLabel = "§e⚡ " + tr("gui.gtcalcboard.config.override.power");
            int durBoxX = startX + 8 + font.width(durLabel);
            int secX = durBoxX + DUR_BOX_W + 4;
            int pwrStartX = startX + (width - 8) / 2 + 8;
            int pwrBoxX = pwrStartX + 6 + font.width(pwrLabel);
            int genX = pwrBoxX + PWR_BOX_W + 4;
            return new Header(durLabel, secStr, pwrLabel, durBoxX, secX, secX + font.width(secStr) + 6, pwrStartX, pwrBoxX, genX, genX + GEN_W + 4);
        }

        private static void placeBox(EditBox box, int x, int y, int w) {
            box.setX(x);
            box.setY(y);
            box.setWidth(w);
        }

        private static void renderMiniButton(GuiGraphics g, Font font, String label, int bx, int by, int bw, int mouseX, int mouseY) {
            boolean h = in(mouseX, mouseY, bx, by, bw, 14);
            g.fill(bx, by, bx + bw, by + 14, h ? 0xFF3F4E6B : 0xFF283142);
            g.renderOutline(bx, by, bw, 14, h ? 0xFF58D3FF : 0xFF3E4B63);
            g.drawCenteredString(font, label, bx + bw / 2, by + 3, h ? 0xFFFFFFFF : 0xFFD0D8E6);
        }

        private static void renderButtons(GuiGraphics g, Font font, Btn[] btns, int x, int y, int mouseX, int mouseY) {
            for (Btn b : btns) renderMiniButton(g, font, b.label(), x + b.dx(), y, b.w(), mouseX, mouseY);
        }

        private static boolean clickButtons(Btn[] btns, int x, int y, double mX, double mY) {
            for (Btn b : btns) {
                if (in(mX, mY, x + b.dx(), y, b.w(), 14)) {
                    b.action().run();
                    return true;
                }
            }
            return false;
        }

        /** Clicks the box, focusing it only when hit. */
        private static boolean clickBox(EditBox box, double mX, double mY) {
            boolean click = box.mouseClicked(mX, mY, 0);
            box.setFocused(click);
            return click;
        }

        public void render(GuiGraphics g, Font font, int startX, int startY, int width, int height, int mouseX, int mouseY) {
            if (node == null) return;
            renderHeaderControls(g, font, startX, startY, width, mouseX, mouseY);
            int colW = (width - 8) / 2;
            renderIngredientList(g, font, startX, startY + 24, colW, true, mouseX, mouseY);
            renderIngredientList(g, font, startX + colW + 8, startY + 24, colW, false, mouseX, mouseY);
            renderBottomBar(g, font, startX, startY + height - 26, width, mouseX, mouseY);
        }

        private void renderHeaderControls(GuiGraphics g, Font font, int startX, int startY, int width, int mouseX, int mouseY) {
            Header h = header(font, startX, width);
            int by = startY + 2;

            g.drawString(font, h.durLabel(), startX + 4, startY + 4, 0xFFFFFFFF, false);
            placeBox(durationBox, h.durBoxX(), by, DUR_BOX_W);
            durationBox.render(g, mouseX, mouseY, 0);
            g.drawString(font, h.secStr(), h.secX(), startY + 4, 0xFFB0C0D8, false);
            renderButtons(g, font, durationButtons, h.durBtnX(), by, mouseX, mouseY);

            g.drawString(font, h.pwrLabel(), h.pwrStartX(), startY + 4, 0xFFFFFFFF, false);
            placeBox(powerBox, h.pwrBoxX(), by, PWR_BOX_W);
            powerBox.render(g, mouseX, mouseY, 0);

            boolean isGen = node.isGenerator();
            boolean genHover = in(mouseX, mouseY, h.genX(), by, GEN_W, 14);
            g.fill(h.genX(), by, h.genX() + GEN_W, startY + 16, isGen ? (genHover ? 0xFF285078 : 0xFF1C3D60) : (genHover ? 0xFF353C4D : 0xFF252A36));
            g.renderOutline(h.genX(), by, GEN_W, 14, isGen ? 0xFF58D3FF : 0xFF454E62);
            String genLabel = tr(isGen ? "gui.gtcalcboard.config.override.generator" : "gui.gtcalcboard.config.override.consumer");
            g.drawCenteredString(font, font.plainSubstrByWidth(genLabel, GEN_W - 4), h.genX() + GEN_W / 2, startY + 4, isGen ? 0xFF58D3FF : 0xFFB0C0D8);

            renderButtons(g, font, powerButtons, h.pwrBtnX(), by, mouseX, mouseY);
        }

        private void renderIngredientList(GuiGraphics g, Font font, int x, int y, int width, boolean isInput, int mouseX, int mouseY) {
            String title = isInput ? "§b⬇ " + tr("gui.gtcalcboard.config.override.inputs") : "§a⬆ " + tr("gui.gtcalcboard.config.override.outputs");
            g.drawString(font, title, x + 2, y + 2, 0xFFFFFFFF, false);

            List<CoreModelRecipe.Stack> list = isInput ? node.getInputs() : node.getOutputs();
            if (list.isEmpty()) {
                String empty = tr(isInput ? "gui.gtcalcboard.config.override.no_inputs" : "gui.gtcalcboard.config.override.no_outputs");
                g.drawString(font, "§7" + empty, x + 4, y + 18, 0xFF777777, false);
                return;
            }
            int scroll = isInput ? inputScroll : outputScroll;
            for (int idx = scroll; idx < Math.min(list.size(), scroll + 3); idx++) {
                renderIngredientRow(g, font, x, y + 14 + (idx - scroll) * 19, width, list.get(idx), idx, isInput, mouseX, mouseY);
            }
        }

        private void renderIngredientRow(GuiGraphics g, Font font, int x, int y, int width, CoreModelRecipe.Stack stack, int index, boolean isInput, int mouseX, int mouseY) {
            boolean selected = isInputSelected == isInput && selectedIngredientIndex == index;
            boolean hover = in(mouseX, mouseY, x, y, width, 18);
            boolean isAux = isAux(isInput, index);

            g.fill(x, y, x + width, y + 18, selected ? 0xFF2A364F : (hover ? 0xFF202634 : 0xFF181C26));
            g.renderOutline(x, y, width, 18, selected ? 0xFF58D3FF : (hover ? 0xFF4F5B73 : 0xFF2D3546));
            ClientRender.Ingredients.render(g, stack, x + 1, y + 1);
            g.drawString(font, font.plainSubstrByWidth(stack.getDisplayName(), width - 96), x + 20, y + 5, selected ? 0xFFFFFFFF : 0xFFD0D8E6, false);
            g.drawString(font, formatStackAmount(stack), x + width - 72, y + 5, 0xFF58D3FF, false);

            if (isAux) {
                int tagX = x + width - 36;
                g.fill(tagX, y + 2, tagX + 32, y + 16, 0xFF222634);
                g.renderOutline(tagX, y + 2, 32, 14, 0xFF3D4658);
                g.drawCenteredString(font, "Auto", tagX + 16, y + 5, 0xFF8E99AC);
            } else {
                renderMiniButton(g, font, "-", x + width - 36, y + 2, 14, mouseX, mouseY);
                renderMiniButton(g, font, "+", x + width - 18, y + 2, 14, mouseX, mouseY);
            }

            if (hover && mouseX <= x + width - 40) {
                List<Component> tooltip = new ArrayList<>();
                tooltip.add(Component.literal("§f" + stack.getDisplayName()));
                tooltip.add(Component.literal("§7ID: §8" + (stack.getId() != null ? stack.getId().toString() : "unknown")));
                tooltip.add(Component.literal("§bAmount: §f" + formatNumber(stack.getAmount()) + (stack.isFluid() ? " mB" : "")));
                if (isAux) tooltip.add(Component.literal("§e⚠ ").append(Component.translatable("gui.gtcalcboard.config.override.auxiliary_tooltip")));
                dialog.setDeferredTooltip(tooltip);
            }
        }

        private void renderBottomBar(GuiGraphics g, Font font, int startX, int startY, int width, int mouseX, int mouseY) {
            String prefix = tr("gui.gtcalcboard.config.override.amount");
            int amtBoxX = startX + 30 + font.width(prefix);
            CoreModelRecipe.Stack selected = getSelectedStack();

            if (selected != null) {
                ClientRender.Ingredients.render(g, selected, startX + 4, startY + 2);
                if (isSelectedAuxiliary()) {
                    g.drawString(font, "§e⚙ §7" + tr("gui.gtcalcboard.config.override.auxiliary_notice"), startX + 24, startY + 6, 0xFFB0C0D8, false);
                } else {
                    g.drawString(font, "§f" + prefix, startX + 24, startY + 6, 0xFFFFFFFF, false);
                    placeBox(amountBox, amtBoxX, startY + 3, AMT_BOX_W);
                    amountBox.render(g, mouseX, mouseY, 0);
                    renderButtons(g, font, amountButtons, amtBoxX + AMT_BOX_W + 6, startY + 3, mouseX, mouseY);
                }
            }

            boolean overridden = node.isManualOverride();
            int resetX = startX + width - RESET_W - 2;
            boolean resetHover = in(mouseX, mouseY, resetX, startY + 2, RESET_W, 16);
            g.fill(resetX, startY + 2, resetX + RESET_W, startY + 18, overridden ? (resetHover ? 0xFF6B2A2A : 0xFF4A1E1E) : 0xFF252A36);
            g.renderOutline(resetX, startY + 2, RESET_W, 16, overridden ? 0xFFE05252 : 0xFF3D4658);
            g.drawCenteredString(font, font.plainSubstrByWidth(tr("gui.gtcalcboard.config.override.reset"), RESET_W - 6), resetX + RESET_W / 2, startY + 6, overridden ? 0xFFFFFFFF : 0xFF7A8499);
            if (resetHover) {
                dialog.setDeferredTooltip(List.of(
                        Component.literal("§c↺ ").append(Component.translatable("gui.gtcalcboard.config.override.reset")),
                        Component.translatable("gui.gtcalcboard.config.override.reset_tooltip")));
            }
            if (overridden && resetX - 140 > startX + 220) {
                g.drawString(font, tr("gui.gtcalcboard.config.override.active_status"), resetX - 140, startY + 6, 0xFF38BDF8, false);
            }
        }

        public boolean mouseClicked(double mX, double mY, int startX, int startY, int width, int height) {
            if (node == null) return false;
            Font font = Minecraft.getInstance().font;

            // Top row
            Header h = header(font, startX, width);
            int by = startY + 2;
            placeBox(durationBox, h.durBoxX(), by, DUR_BOX_W);
            if (clickBox(durationBox, mX, mY) || clickButtons(durationButtons, h.durBtnX(), by, mX, mY)) return true;
            placeBox(powerBox, h.pwrBoxX(), by, PWR_BOX_W);
            if (clickBox(powerBox, mX, mY)) return true;
            if (in(mX, mY, h.genX(), by, GEN_W, 14)) {
                node.overrideBaseEUt(node.getBaseEUt(), !node.isGenerator());
                notifyGraphChanged();
                playClickSound();
                return true;
            }
            if (clickButtons(powerButtons, h.pwrBtnX(), by, mX, mY)) return true;

            // Ingredient columns
            int colW = (width - 8) / 2;
            if (clickIngredientList(mX, mY, startX, startY + 24, colW, true)) return true;
            if (clickIngredientList(mX, mY, startX + colW + 8, startY + 24, colW, false)) return true;

            // Bottom bar
            int barY = startY + height - 26;
            if (getSelectedStack() != null && !isSelectedAuxiliary()) {
                int amtBoxX = startX + 30 + font.width(tr("gui.gtcalcboard.config.override.amount"));
                placeBox(amountBox, amtBoxX, barY + 3, AMT_BOX_W);
                if (clickBox(amountBox, mX, mY) || clickButtons(amountButtons, amtBoxX + AMT_BOX_W + 6, barY + 3, mX, mY)) return true;
            }
            if (in(mX, mY, startX + width - RESET_W - 2, barY + 2, RESET_W, 16) && node.resetToOriginalRecipe()) {
                selectDefaultIngredient();
                syncBoxesFromNode();
                notifyGraphChanged();
                playClickSound();
                return true;
            }
            return false;
        }

        private void setDuration(double ticks) {
            node.overrideDurationTicks(ticks);
            setQuietly(durationBox, ticks);
            notifyGraphChanged();
            playClickSound();
        }

        private void setPower(double eut) {
            node.overrideBaseEUt(eut, node.isGenerator());
            setQuietly(powerBox, eut);
            notifyGraphChanged();
            playClickSound();
        }

        private boolean clickIngredientList(double mX, double mY, int x, int y, int width, boolean isInput) {
            List<CoreModelRecipe.Stack> list = isInput ? node.getInputs() : node.getOutputs();
            int scroll = isInput ? inputScroll : outputScroll;
            for (int idx = scroll; idx < Math.min(list.size(), scroll + 3); idx++) {
                if (!in(mX, mY, x, y + 14 + (idx - scroll) * 19, width, 18)) continue;
                boolean aux = isAux(isInput, idx);
                if (!aux && mX >= x + width - 36 && mX <= x + width - 22) {
                    stepAmount(isInput, idx, list.get(idx), -1.0);
                } else if (!aux && mX >= x + width - 18 && mX <= x + width - 4) {
                    stepAmount(isInput, idx, list.get(idx), 1.0);
                } else {
                    isInputSelected = isInput;
                    selectedIngredientIndex = idx;
                    syncAmountBox();
                    playClickSound();
                }
                return true;
            }
            return false;
        }

        /** +/- one item, or 100 mB for fluids; also selects that ingredient. */
        private void stepAmount(boolean isInput, int idx, CoreModelRecipe.Stack stack, double step) {
            if (isAux(isInput, idx)) return;
            double delta = stack.isFluid() ? step * 100.0 : step;
            overrideAmount(isInput, idx, Math.max(stack.isFluid() ? 1.0 : 0.01, stack.getAmount() + delta));
            isInputSelected = isInput;
            selectedIngredientIndex = idx;
            syncAmountBox();
            notifyGraphChanged();
            playClickSound();
        }

        private void stepSelectedAmount(double step) {
            stepAmount(isInputSelected, selectedIngredientIndex, getSelectedStack(), step);
        }

        private void scaleSelectedAmount(double factor) {
            if (isAux(isInputSelected, selectedIngredientIndex)) return;
            overrideAmount(isInputSelected, selectedIngredientIndex, Math.max(0.0001, getSelectedStack().getAmount() * factor));
            syncAmountBox();
            notifyGraphChanged();
            playClickSound();
        }

        public boolean mouseScrolled(double mouseX, double mouseY, double delta, int startX, int startY, int width) {
            int colW = (width - 8) / 2;
            int listY = startY + 24;
            if (mouseY < listY || mouseY > listY + 64) return false;
            if (mouseX >= startX && mouseX <= startX + colW) {
                inputScroll = Math.max(0, Math.min(Math.max(0, node.getInputs().size() - 3), inputScroll - (int) Math.signum(delta)));
                return true;
            }
            if (mouseX >= startX + colW + 8 && mouseX <= startX + width) {
                outputScroll = Math.max(0, Math.min(Math.max(0, node.getOutputs().size() - 3), outputScroll - (int) Math.signum(delta)));
                return true;
            }
            return false;
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            for (EditBox box : boxes()) {
                if (box.isFocused()) return box.keyPressed(keyCode, scanCode, modifiers);
            }
            return false;
        }

        public boolean charTyped(char codePoint, int modifiers) {
            for (EditBox box : boxes()) {
                if (box.isFocused()) return box.charTyped(codePoint, modifiers);
            }
            return false;
        }

        private static String formatStackAmount(CoreModelRecipe.Stack stack) {
            double amt = stack.getAmount();
            if (stack.isFluid()) return String.format(Locale.ROOT, "%.0fmB", amt);
            return String.format(Locale.ROOT, amt == Math.floor(amt) ? "%.0fx" : "%.2fx", amt);
        }

        private static String formatNumber(double val) {
            return String.format(Locale.ROOT, val == Math.floor(val) ? "%.0f" : "%.2f", val);
        }
    }

    /** Star Technology threading helixes: helix counts on the left, stat allocation on the right. */
    public static class ThreadingHelix {

        private static final int LEFT_PANEL_WIDTH = 212;
        private static final int PANEL_GAP = 6;
        private static final int ROW_HEIGHT = 28;

        private static final String[] TAB_ICONS = {"⚛", "⚡", "⚙", "~"};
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
        private static final CoreModelTypes.ThreadingHelix[][] TAB_TIERS = {
                {CoreModelTypes.ThreadingHelix.UEV_SUPREME, CoreModelTypes.ThreadingHelix.UXV_SUPREME, CoreModelTypes.ThreadingHelix.MAX_SUPREME},
                {CoreModelTypes.ThreadingHelix.UHV_OVERDRIVE, CoreModelTypes.ThreadingHelix.UIV_OVERDRIVE, CoreModelTypes.ThreadingHelix.OPV_OVERDRIVE},
                {CoreModelTypes.ThreadingHelix.UHV_COPROCESSOR, CoreModelTypes.ThreadingHelix.UIV_COPROCESSOR, CoreModelTypes.ThreadingHelix.OPV_COPROCESSOR},
                {CoreModelTypes.ThreadingHelix.UHV_WEAVING, CoreModelTypes.ThreadingHelix.UIV_WEAVING, CoreModelTypes.ThreadingHelix.OPV_WEAVING},
        };

        /** A helix stat: icon, name key, value. */
        private record HelixStat(String icon, String key, ToIntFunction<CoreModelTypes.ThreadingHelix> value) {}

        private static final HelixStat[] HELIX_STATS = {
                new HelixStat("§b⚛", "gui.gtcalcboard.threading.stat.gen", CoreModelTypes.ThreadingHelix::getGeneral),
                new HelixStat("§a⚡", "gui.gtcalcboard.threading.stat.spd", CoreModelTypes.ThreadingHelix::getSpeed),
                new HelixStat("§e★", "gui.gtcalcboard.threading.stat.eff", CoreModelTypes.ThreadingHelix::getEfficiency),
                new HelixStat("§c⚙", "gui.gtcalcboard.threading.stat.par", CoreModelTypes.ThreadingHelix::getParallels),
                new HelixStat("§9~", "gui.gtcalcboard.threading.stat.thrd", CoreModelTypes.ThreadingHelix::getThreading),
        };

        /** A stat that general points can be assigned to. */
        private record Allocation(String labelKey, Function<CompatStarTech.ThreadingConfig, String> effect,
                                  ToIntFunction<CompatStarTech.ThreadingConfig> get, ObjIntConsumer<CompatStarTech.ThreadingConfig> set) {}

        private static final Allocation[] ALLOCATIONS = {
                new Allocation("gui.gtcalcboard.threading.stat.velocitas",
                        c -> Component.translatable("gui.gtcalcboard.threading.effect.speed",
                                c.calculateDurationMultiplier(), 1.0 / Math.max(0.001, c.calculateDurationMultiplier())).getString(),
                        CompatStarTech.ThreadingConfig::getAssignedSpeed, CompatStarTech.ThreadingConfig::setAssignedSpeed),
                new Allocation("gui.gtcalcboard.threading.stat.efficienta",
                        c -> Component.translatable("gui.gtcalcboard.threading.effect.efficiency",
                                c.calculateEnergyMultiplier(), c.calculateEnergyMultiplier() * 100.0).getString(),
                        CompatStarTech.ThreadingConfig::getAssignedEfficiency, CompatStarTech.ThreadingConfig::setAssignedEfficiency),
                new Allocation("gui.gtcalcboard.threading.stat.parallelismus",
                        c -> Component.translatable("gui.gtcalcboard.threading.effect.parallels",
                                c.getEffectiveParallels(), (Math.sqrt(c.getEffectiveParallels()) - 1.0) * 100.0).getString(),
                        CompatStarTech.ThreadingConfig::getAssignedParallels, CompatStarTech.ThreadingConfig::setAssignedParallels),
                new Allocation("gui.gtcalcboard.threading.stat.filum",
                        c -> Component.translatable("gui.gtcalcboard.threading.effect.threads", c.getEffectiveThreads()).getString(),
                        CompatStarTech.ThreadingConfig::getAssignedThreading, CompatStarTech.ThreadingConfig::setAssignedThreading),
        };
        private static final String[] ALLOC_LABELS = {"-10", "-1", "+1", "+10"};
        private static final int[] ALLOC_STEPS = {-10, -1, 1, 10};
        private static final int[] ALLOC_DX = {0, 18, 34, 50};
        private static final int[] ALLOC_W = {16, 14, 14, 20};

        /** Bottom buttons: reset, then put all free points into speed, efficiency or parallels. */
        private static final String[] ACTION_KEYS = {
                "gui.gtcalcboard.threading.btn.reset", "gui.gtcalcboard.threading.btn.max_spd",
                "gui.gtcalcboard.threading.btn.max_eff", "gui.gtcalcboard.threading.btn.max_par"
        };

        private final ClientDialogMachine dialog;
        private int selectedHelixTab = 0;

        public ThreadingHelix(ClientDialogMachine dialog) {
            this.dialog = dialog;
        }

        private static void renderMiniBtn(GuiGraphics g, Font font, String label, int bx, int by, int bw, int mouseX, int mouseY) {
            boolean h = in(mouseX, mouseY, bx, by, bw, 14);
            g.fill(bx, by, bx + bw, by + 14, h ? 0xFF3F4658 : 0xFF2B313E);
            g.renderOutline(bx, by, bw, 14, 0xFF454E62);
            g.drawCenteredString(font, label, bx + bw / 2, by + 3, 0xFFE0E6F0);
        }

        public void render(GuiGraphics g, Font font, CoreModelNode node, int startX, int startY, int width, int height, int mouseX, int mouseY) {
            CompatStarTech.ThreadingConfig cfg = CompatStarTech.Threading.getThreadingConfig(node);
            int maxHelix = CoreCatalogMultiblocks.getMaxHelixCount(node);
            if (maxHelix > 0) cfg.setMaxHelixCapacity(maxHelix);

            int leftW = LEFT_PANEL_WIDTH;
            panel(g, startX, startY, leftW, height);

            int tabW = leftW / 4;
            for (int i = 0; i < 4; i++) {
                int tx = startX + i * tabW;
                int currentTabW = i == 3 ? leftW - tx + startX : tabW;
                boolean active = selectedHelixTab == i;
                boolean h = mouseX >= tx && mouseX < tx + currentTabW && mouseY >= startY && mouseY <= startY + 14;
                g.fill(tx, startY, tx + currentTabW, startY + 14, active ? 0xFF2A344A : (h ? 0xFF202636 : 0xFF181C26));
                if (active) g.fill(tx, startY + 13, tx + currentTabW, startY + 14, 0xFF5890FF);
                g.drawCenteredString(font, TAB_ICONS[i] + " " + tr(TAB_LABEL_KEYS[i]), tx + currentTabW / 2, startY + 3, active ? 0xFFFFFFFF : 0xFF888888);
                if (h) dialog.setDeferredTooltip(List.of(Component.translatable(TAB_TOOLTIP_KEYS[i])));
            }

            int totalInstalled = cfg.getTotalHelixCount();
            boolean atMax = maxHelix > 0 && totalInstalled >= maxHelix;
            int maxTextW = leftW - 76;
            int rowY = startY + 18;
            for (CoreModelTypes.ThreadingHelix helix : TAB_TIERS[selectedHelixTab]) {
                int count = cfg.getHelixCount(helix);
                g.drawString(font, font.plainSubstrByWidth(helix.getTier().getFormatCode() + helix.getDisplayName().getString(), maxTextW), startX + 4, rowY + 3, 0xFFFFFFFF, false);

                StringBuilder sb = new StringBuilder();
                for (HelixStat s : HELIX_STATS) {
                    int v = s.value().applyAsInt(helix);
                    if (v > 0) sb.append(s.icon()).append('+').append(v).append(' ');
                }
                g.drawString(font, font.plainSubstrByWidth(sb.toString().trim(), maxTextW), startX + 4, rowY + 15, 0xFFAAAAAA, false);

                int btnX = startX + leftW - 68;
                int btnY = rowY + 6;
                renderMiniBtn(g, font, "-", btnX, btnY, 14, mouseX, mouseY);
                g.drawCenteredString(font, String.valueOf(count), btnX + 22, btnY + 3, count > 0 ? 0xFF55FF55 : 0xFF888888);
                // At the helix limit the add buttons get a bogus mouse x so they never look hovered
                renderMiniBtn(g, font, "+", btnX + 30, btnY, 14, atMax ? 0xFF333333 : mouseX, mouseY);
                renderMiniBtn(g, font, "+10", btnX + 46, btnY, 20, atMax ? 0xFF333333 : mouseX, mouseY);

                if (mouseX >= startX && mouseX < btnX && mouseY >= rowY && mouseY < rowY + ROW_HEIGHT) {
                    List<Component> tt = new ArrayList<>();
                    tt.add(helix.getDisplayName().copy().withStyle(net.minecraft.ChatFormatting.GOLD));
                    for (HelixStat s : HELIX_STATS) {
                        int v = s.value().applyAsInt(helix);
                        if (v > 0) tt.add(Component.literal(s.icon() + " ").append(Component.translatable(s.key())).append(": +" + v));
                    }
                    dialog.setDeferredTooltip(tt);
                }
                rowY += ROW_HEIGHT;
            }

            String helixCapStr = maxHelix > 0
                    ? Component.translatable("gui.gtcalcboard.threading.helixes_cap", totalInstalled, maxHelix).getString()
                    : Component.translatable("gui.gtcalcboard.threading.helixes_count", totalInstalled).getString();
            g.drawString(font, font.plainSubstrByWidth(helixCapStr, leftW - 8), startX + 4, startY + height - 22, 0xFFFFFFFF, false);
            String baseStatsStr = Component.translatable("gui.gtcalcboard.threading.base_stats",
                    cfg.getBaseSpeed(), cfg.getBaseEfficiency(), cfg.getBaseParallels(), cfg.getBaseThreading()).getString();
            g.drawString(font, font.plainSubstrByWidth(baseStatsStr, leftW - 8), startX + 4, startY + height - 11, 0xFF888888, false);

            int rightX = startX + leftW + PANEL_GAP;
            int rightW = width - leftW - PANEL_GAP;
            panel(g, rightX, startY, rightW, height);
            String genBadge = Component.translatable("gui.gtcalcboard.threading.stat.generalis", cfg.getRemainingGeneral(), cfg.getBaseGeneral()).getString();
            g.drawString(font, font.plainSubstrByWidth(genBadge, rightW - 8), rightX + 4, startY + 4, 0xFFFFFFFF, false);

            for (int r = 0; r < ALLOCATIONS.length; r++) {
                Allocation a = ALLOCATIONS[r];
                int ry = startY + 16 + r * 22;
                g.drawString(font, tr(a.labelKey()) + " §8(+" + a.get().applyAsInt(cfg) + ")", rightX + 4, ry + 1, 0xFFFFFFFF, false);
                g.drawString(font, a.effect().apply(cfg), rightX + 4, ry + 10, 0xFFAAAAAA, false);
                int btnX = rightX + rightW - 72;
                for (int b = 0; b < ALLOC_LABELS.length; b++) renderMiniBtn(g, font, ALLOC_LABELS[b], btnX + ALLOC_DX[b], ry + 2, ALLOC_W[b], mouseX, mouseY);
            }

            int curBtnX = rightX + 4;
            for (String key : ACTION_KEYS) {
                String text = tr(key);
                int w = font.width(text) + 8;
                renderMiniBtn(g, font, text, curBtnX, startY + height - 15, w, mouseX, mouseY);
                curBtnX += w + 4;
            }
        }

        public boolean mouseClicked(int startX, int startY, int width, int height, double mouseX, double mouseY, CoreModelNode node) {
            CompatStarTech.ThreadingConfig cfg = CompatStarTech.Threading.getThreadingConfig(node);
            int leftW = LEFT_PANEL_WIDTH;

            if (in(mouseX, mouseY, startX, startY, leftW, height)) {
                if (mouseY <= startY + 14) {
                    int clickedTab = (int) ((mouseX - startX) / (leftW / 4));
                    if (clickedTab >= 0 && clickedTab < 4) {
                        selectedHelixTab = clickedTab;
                        return true;
                    }
                }
                int rowY = startY + 18;
                for (CoreModelTypes.ThreadingHelix helix : TAB_TIERS[selectedHelixTab]) {
                    int btnX = startX + leftW - 68;
                    int btnY = rowY + 6;
                    if (in(mouseX, mouseY, btnX, btnY, 14, 14)) {
                        cfg.addHelixCount(helix, -1);
                        return true;
                    }
                    if (in(mouseX, mouseY, btnX + 30, btnY, 14, 14)) {
                        cfg.addHelixCount(helix, 1);
                        return true;
                    }
                    if (in(mouseX, mouseY, btnX + 46, btnY, 20, 14)) {
                        cfg.addHelixCount(helix, 10);
                        return true;
                    }
                    rowY += ROW_HEIGHT;
                }
            }

            int rightX = startX + leftW + PANEL_GAP;
            int rightW = width - leftW - PANEL_GAP;
            if (!in(mouseX, mouseY, rightX, startY, rightW, height)) return false;

            int btnX = rightX + rightW - 72;
            for (int r = 0; r < ALLOCATIONS.length; r++) {
                int ry = startY + 16 + r * 22;
                if (mouseY < ry + 2 || mouseY > ry + 16) continue;
                for (int b = 0; b < ALLOC_STEPS.length; b++) {
                    if (mouseX >= btnX + ALLOC_DX[b] && mouseX <= btnX + ALLOC_DX[b] + ALLOC_W[b]) {
                        Allocation a = ALLOCATIONS[r];
                        int cur = a.get().applyAsInt(cfg);
                        int step = ALLOC_STEPS[b];
                        a.set().accept(cfg, step < 0 ? Math.max(0, cur + step) : cur + Math.min(step, cfg.getRemainingGeneral()));
                        return true;
                    }
                }
            }

            int actY = startY + height - 15;
            if (mouseY >= actY && mouseY <= actY + 14) {
                Font font = Minecraft.getInstance().font;
                int curBtnX = rightX + 4;
                for (int i = 0; i < ACTION_KEYS.length; i++) {
                    int w = font.width(tr(ACTION_KEYS[i])) + 8;
                    if (mouseX >= curBtnX && mouseX <= curBtnX + w) {
                        if (i == 0) {
                            cfg.reset();
                        } else {
                            // Max speed / efficiency / parallels: the first three allocations
                            Allocation a = ALLOCATIONS[i - 1];
                            a.set().accept(cfg, a.get().applyAsInt(cfg) + cfg.getRemainingGeneral());
                        }
                        return true;
                    }
                    curBtnX += w + 4;
                }
            }
            return false;
        }
    }
}
