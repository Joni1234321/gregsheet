package com.gtceu.calcboard;

import com.gtceu.calcboard.CompatStart.HellForge.HeatingFluid;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

public final class ClientDialogDetailsSections {
    private ClientDialogDetailsSections() {}

    public interface Section {

        void bind(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext screen);

        boolean isApplicable(ApiModelNode node);

        int getHeight(ApiModelNode node);

        void render(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY);

        boolean mouseClicked(int x, int y, int w, double mouseX, double mouseY, int button);

        default Component getPendingTooltip() {
            return null;
        }

        default boolean isFullWidth() {
            return false;
        }
    }

    /**
     * Declarative node inspector section for configuring Bacterial Hydrocarbon Harvester colony stats directly from the side panel.
     */
    public static class BacteriaStats implements Section {

        private ClientGuiNode widget;
        private ApiModelNode node;
        private ClientGui.ScreenContext screen;

        @Override
        public void bind(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext screen) {
            this.widget = widget;
            this.node = node;
            this.screen = screen;
        }

        @Override
        public boolean isApplicable(ApiModelNode node) {
            return CompatStart.Ports.isBacterialHarvester(node);
        }

        @Override
        public int getHeight(ApiModelNode node) {
            return 74;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            if (node == null) return;

            String title = "✦ " + Component.translatable("gui.gtcalcboard.bacteria_stats.title").getString();
            graphics.drawString(font, "§d" + title, x, y, 0xFFFFFFFF, false);

            int prod = CompatStart.Bacteria.getProduction(node);
            int meta = CompatStart.Bacteria.getMetabolism(node);

            int prodY = y + 12;
            renderStatRow(graphics, font, "P", prod, true, x, prodY, w, mouseX, mouseY);

            int metaY = prodY + 18;
            renderStatRow(graphics, font, "M", meta, false, x, metaY, w, mouseX, mouseY);

            int presetY = metaY + 18;
            renderPresetButtons(graphics, font, x, presetY, w, mouseX, mouseY);
        }

        private void renderStatRow(GuiGraphics graphics, Font font, String label, int val, boolean highIsGood,
                                   int x, int y, int w, int mouseX, int mouseY) {
            graphics.drawString(font, "§7" + label + ":", x, y + 2, 0xFFFFFFFF, false);

            int btnMinusX = x + 16;
            renderMiniButton(graphics, font, "-", btnMinusX, y, 14, 12, mouseX, mouseY);

            String valStr = "§e" + val;
            int valX = btnMinusX + 16;
            graphics.drawString(font, valStr, valX, y + 2, 0xFFFFFFFF, false);

            int btnPlusX = valX + 8;
            renderMiniButton(graphics, font, "+", btnPlusX, y, 14, 12, mouseX, mouseY);

            String bar = ClientDialogMachineViews.Bacteria.formatStatBar(val, highIsGood);
            int barX = btnPlusX + 18;
            graphics.drawString(font, bar, barX, y + 2, 0xFFFFFFFF, false);
        }

        private void renderPresetButtons(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            int gap = 3;
            int btnW = (w - gap * 2) / 3;

            renderPresetChip(graphics, font, "★ 5/1", x, y, btnW, 14, mouseX, mouseY);
            renderPresetChip(graphics, font, "5/5", x + btnW + gap, y, btnW, 14, mouseX, mouseY);
            renderPresetChip(graphics, font, "1/5", x + (btnW + gap) * 2, y, btnW, 14, mouseX, mouseY);
        }

        private void renderPresetChip(GuiGraphics graphics, Font font, String label,
                                      int bx, int by, int bw, int bh, int mouseX, int mouseY) {
            boolean hov = isMouseOver(mouseX, mouseY, bx, by, bw, bh);
            graphics.fill(bx, by, bx + bw, by + bh, hov ? 0xFF35445E : 0xFF1C273A);
            graphics.renderOutline(bx, by, bw, bh, hov ? 0xFF5890FF : 0xFF2A3448);
            graphics.drawCenteredString(font, label, bx + bw / 2, by + (bh - 8) / 2, 0xFFE2E8F0);
        }

        private void renderMiniButton(GuiGraphics graphics, Font font, String text,
                                      int bx, int by, int bw, int bh, int mouseX, int mouseY) {
            boolean hov = isMouseOver(mouseX, mouseY, bx, by, bw, bh);
            graphics.fill(bx, by, bx + bw, by + bh, hov ? 0xFF35445E : 0xFF1E293B);
            graphics.renderOutline(bx, by, bw, bh, hov ? 0xFF5890FF : 0xFF334155);
            graphics.drawCenteredString(font, text, bx + bw / 2, by + (bh - 8) / 2, 0xFFFFFFFF);
        }

        @Override
        public boolean mouseClicked(int x, int y, int w, double mouseX, double mouseY, int button) {
            if (button != 0 || node == null) return false;

            int prodY = y + 12;
            int btnMinusX = x + 16;
            if (isMouseOver(mouseX, mouseY, btnMinusX, prodY, 14, 12)) {
                changeStat(-1, 0);
                return true;
            }
            int btnPlusX = btnMinusX + 16 + 8;
            if (isMouseOver(mouseX, mouseY, btnPlusX, prodY, 14, 12)) {
                changeStat(1, 0);
                return true;
            }

            int metaY = prodY + 18;
            if (isMouseOver(mouseX, mouseY, btnMinusX, metaY, 14, 12)) {
                changeStat(0, -1);
                return true;
            }
            if (isMouseOver(mouseX, mouseY, btnPlusX, metaY, 14, 12)) {
                changeStat(0, 1);
                return true;
            }

            int presetY = metaY + 18;
            int gap = 3;
            int btnW = (w - gap * 2) / 3;

            if (isMouseOver(mouseX, mouseY, x, presetY, btnW, 14)) {
                applyPreset(5, 1);
                return true;
            }
            if (isMouseOver(mouseX, mouseY, x + btnW + gap, presetY, btnW, 14)) {
                applyPreset(5, 5);
                return true;
            }
            if (isMouseOver(mouseX, mouseY, x + (btnW + gap) * 2, presetY, btnW, 14)) {
                applyPreset(1, 5);
                return true;
            }

            return false;
        }

        private void changeStat(int prodDelta, int metaDelta) {
            playClickSound();
            int p = CompatStart.Bacteria.getProduction(node) + prodDelta;
            int m = CompatStart.Bacteria.getMetabolism(node) + metaDelta;
            CompatStart.Bacteria.setProduction(node, p);
            CompatStart.Bacteria.setMetabolism(node, m);
            notifyStatChanged();
        }

        private void applyPreset(int prod, int meta) {
            playClickSound();
            CompatStart.Bacteria.setProduction(node, prod);
            CompatStart.Bacteria.setMetabolism(node, meta);
            notifyStatChanged();
        }

        private void notifyStatChanged() {
            node.syncProjectedPorts();
            if (widget != null) widget.invalidateCache();
            if (screen == null) return;
            if (node.isCompoundNode() && screen.getGraph() != null) {
                screen.getGraph().syncCompoundParameters(node);
                screen.rebuildBoardWidgets();
            }
            screen.markSummaryDirty();
        }

        static void playClickSound() {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getSoundManager() != null) {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            }
        }

        private static boolean isMouseOver(double mouseX, double mouseY, int x, int y, int w, int h) {
            return mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h;
        }
    }

    public static class BoilerThrottle implements Section {

        private static final int[] PRESETS = new int[]{25, 50, 75, 100};

        private ClientGuiNode widget;
        private ApiModelNode node;
        private ClientGui.ScreenContext screen;

        @Override
        public void bind(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext screen) {
            this.widget = widget;
            this.node = node;
            this.screen = screen;
        }

        @Override
        public boolean isApplicable(ApiModelNode node) {
            return isBoiler(node);
        }

        public static boolean isBoiler(ApiModelNode node) {
            if (node == null) return false;
            if (node.isLiquidBoilerRecipe()) return true;
            var adapter = ApiMods.getAdapterForNode(node);
            return adapter != null && adapter.isBoilerRecipe(node);
        }

        @Override
        public int getHeight(ApiModelNode node) {
            return 68;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            if (node == null) return;

            String headerLabel = "♨ " + Component.translatable("gui.gtcalcboard.inspector.boiler_control").getString();
            graphics.drawString(font, headerLabel, x, y, 0xFF94A3B8, false);

            int tierY = y + 12;
            renderTierButton(graphics, font, x, tierY, w, mouseX, mouseY);

            int throttleLabelY = tierY + 24;
            String throttleLabel = Component.translatable("gui.gtcalcboard.inspector.boiler_throttle", node.getBoilerThrottle()).getString();
            graphics.drawString(font, throttleLabel, x, throttleLabelY, 0xFF94A3B8, false);

            int presetY = throttleLabelY + 12;
            renderThrottlePresets(graphics, font, x, presetY, w, mouseX, mouseY);
        }

        private void renderTierButton(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            boolean hov = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + 20;
            graphics.fill(x, y, x + w, y + 20, hov ? 0xFF1E293B : 0xFF0F172A);
            graphics.renderOutline(x, y, w, 20, hov ? 0xFF38BDF8 : 0xFF334155);

            ApiModelTypes.BoilerTier boilerTier = ApiModelTypes.BoilerTier.getBoilerTier(node);
            String tierName = boilerTier.getDisplayName();
            graphics.drawString(font, tierName, x + 6, y + 6, 0xFFE2E8F0, false);
            graphics.drawString(font, "»", x + w - 12, y + 6, 0xFF64748B, false);
        }

        private void renderThrottlePresets(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            int cur = node.getBoilerThrottle();
            int cols = 4;
            int gap = 4;
            int chipW = (w - gap * (cols - 1)) / cols;

            for (int i = 0; i < cols; i++) {
                int preset = PRESETS[i];
                int cx = x + i * (chipW + gap);
                boolean isCur = (preset == cur);
                boolean hov = mouseX >= cx && mouseX <= cx + chipW && mouseY >= y && mouseY <= y + 16;

                int bg = isCur ? 0xFF0284C7 : (hov ? 0xFF334155 : 0xFF1E293B);
                int border = isCur ? 0xFF38BDF8 : (hov ? 0xFF64748B : 0xFF334155);
                int textColor = isCur ? 0xFFFFFFFF : 0xFF94A3B8;

                graphics.fill(cx, y, cx + chipW, y + 16, bg);
                graphics.renderOutline(cx, y, chipW, 16, border);
                graphics.drawCenteredString(font, preset + "%", cx + chipW / 2, y + 4, textColor);
            }
        }

        @Override
        public boolean mouseClicked(int x, int y, int w, double mouseX, double mouseY, int button) {
            if (button != 0 || node == null) return false;

            int tierY = y + 12;
            if (mouseX >= x && mouseX <= x + w && mouseY >= tierY && mouseY <= tierY + 20) {
                ClientGuiNode.TierChange.changeTier(widget, node, screen, 1);
                Minecraft mc = Minecraft.getInstance();
                if (mc != null && mc.getSoundManager() != null) {
                    mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                }
                return true;
            }

            int presetY = tierY + 24 + 12;
            int cols = 4;
            int gap = 4;
            int chipW = (w - gap * (cols - 1)) / cols;

            for (int i = 0; i < cols; i++) {
                int preset = PRESETS[i];
                int cx = x + i * (chipW + gap);
                if (mouseX >= cx && mouseX <= cx + chipW && mouseY >= presetY && mouseY <= presetY + 16) {
                    applyThrottle(preset);
                    return true;
                }
            }
            return false;
        }

        private void applyThrottle(int throttle) {
            node.setBoilerThrottle(throttle);
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getSoundManager() != null) {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            }
            if (widget != null) widget.invalidateCache();
            if (screen != null) {
                if (node.isCompoundNode() && screen.getGraph() != null) {
                    screen.getGraph().syncCompoundParameters(node);
                    screen.rebuildBoardWidgets();
                }
                screen.markSummaryDirty();
            }
        }
    }

    public static class HardwareConfig implements Section {

        private ClientGuiNode widget;
        private ApiModelNode node;
        private ClientGui.ScreenContext screen;

        @Override
        public void bind(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext screen) {
            this.widget = widget;
            this.node = node;
            this.screen = screen;
        }

        @Override
        public boolean isApplicable(ApiModelNode node) {
            return node != null && !node.isModule();
        }

        @Override
        public int getHeight(ApiModelNode node) {
            return 44;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            if (node == null) return;

            boolean hov = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + 36;
            graphics.fill(x, y, x + w, y + 36, hov ? 0xFF1E293B : 0xFF0F172A);
            graphics.renderOutline(x, y, w, 36, hov ? 0xFF38BDF8 : 0xFF334155);

            String title = "⚙ " + Component.translatable("gui.gtcalcboard.inspector.machine_config").getString();
            graphics.drawString(font, title, x + 6, y + 5, 0xFF38BDF8, false);

            String subText = node.isMultiblock()
                    ? Component.translatable("gui.gtcalcboard.inspector.multiblock").getString()
                    : Component.translatable("gui.gtcalcboard.inspector.singleblock").getString();
            graphics.drawString(font, subText, x + 6, y + 20, 0xFF94A3B8, false);
            graphics.drawString(font, "»", x + w - 12, y + 12, 0xFF64748B, false);
        }

        @Override
        public boolean mouseClicked(int x, int y, int w, double mouseX, double mouseY, int button) {
            if (button != 0 || node == null) return false;

            if (mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + 36) {
                if (widget != null) widget.commitCountEdit();
                if (screen != null) {
                    screen.openMachineConfigDialog(node);
                }
                return true;
            }
            return false;
        }
    }

    /**
     * Declarative node inspector section for configuring Star Technology Hellforge crucible heating fluid and infernal parallels.
     */
    public static class HellForgeHeat implements Section {

        private ClientGuiNode widget;
        private ApiModelNode node;
        private ClientGui.ScreenContext screen;

        @Override
        public void bind(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext screen) {
            this.widget = widget;
            this.node = node;
            this.screen = screen;
        }

        @Override
        public boolean isApplicable(ApiModelNode node) {
            return CompatStart.HellForge.isHellForge(node);
        }

        @Override
        public int getHeight(ApiModelNode node) {
            return 54;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            if (node == null) return;
            CompatStart.HellForge.ensureDefaultHeat(node);

            String title = "🔥 " + Component.translatable("gui.gtcalcboard.hellforge.crucible_heat").getString();
            graphics.drawString(font, "§6" + title, x, y, 0xFFFFFFFF, false);

            int curTemp = CompatStart.HellForge.getOperatingTemperature(node);
            int reqTemp = CompatStart.HellForge.getRequiredTemperature(node);
            HeatingFluid fluid = CompatStart.HellForge.getSelectedFluid(node);
            boolean isDeficit = reqTemp > 0 && curTemp < reqTemp;

            int rowY = y + 12;
            renderMiniButton(graphics, font, "-", x, rowY, 16, 14, mouseX, mouseY);

            int valBtnX = x + 19;
            int valBtnW = 68;
            String tempLabel = String.format(Locale.ROOT, "%,d MK", curTemp);
            renderValueChip(graphics, font, tempLabel, valBtnX, rowY, valBtnW, 14, isDeficit, mouseX, mouseY);

            int plusBtnX = valBtnX + valBtnW + 3;
            renderMiniButton(graphics, font, "+", plusBtnX, rowY, 16, 14, mouseX, mouseY);

            int statusX = plusBtnX + 20;
            String statusStr = isDeficit
                    ? String.format(Locale.ROOT, "§c⚠ <%,d", reqTemp)
                    : String.format(Locale.ROOT, "§a⚡ %dx", CompatStart.HellForge.computeInfernalParallel(node));
            graphics.drawString(font, statusStr, statusX, rowY + 3, 0xFFFFFFFF, false);

            String fluidLine = "§6" + fluid.formulaSymbol() + " §e" + fluid.getDisplayName();
            graphics.drawString(font, font.plainSubstrByWidth(fluidLine, w), x, y + 30, 0xFFFFFFFF, false);
        }

        private void renderMiniButton(GuiGraphics graphics, Font font, String text,
                                      int bx, int by, int bw, int bh, int mouseX, int mouseY) {
            boolean hov = isMouseOver(mouseX, mouseY, bx, by, bw, bh);
            graphics.fill(bx, by, bx + bw, by + bh, hov ? 0xFF35445E : 0xFF1E293B);
            graphics.renderOutline(bx, by, bw, bh, hov ? 0xFF5890FF : 0xFF334155);
            graphics.drawCenteredString(font, text, bx + bw / 2, by + (bh - 8) / 2, 0xFFFFFFFF);
        }

        private void renderValueChip(GuiGraphics graphics, Font font, String text,
                                     int bx, int by, int bw, int bh, boolean isDeficit, int mouseX, int mouseY) {
            boolean hov = isMouseOver(mouseX, mouseY, bx, by, bw, bh);
            int bg = isDeficit ? (hov ? 0xFF4A1E24 : 0xFF3A1C22) : (hov ? 0xFF4A2E1A : 0xFF3A2416);
            int border = isDeficit ? 0xFFFF5555 : (hov ? 0xFFFFAA44 : 0xFFFF8833);
            int textCol = isDeficit ? 0xFFFF8888 : 0xFFFFAA44;
            graphics.fill(bx, by, bx + bw, by + bh, bg);
            graphics.renderOutline(bx, by, bw, bh, border);
            graphics.drawCenteredString(font, text, bx + bw / 2, by + (bh - 8) / 2, textCol);
        }

        @Override
        public boolean mouseClicked(int x, int y, int w, double mouseX, double mouseY, int button) {
            if (button != 0 || node == null) return false;

            int rowY = y + 12;
            if (isMouseOver(mouseX, mouseY, x, rowY, 16, 14)) {
                stepTemperature(-1);
                return true;
            }
            int valBtnX = x + 19;
            int valBtnW = 68;
            if (isMouseOver(mouseX, mouseY, valBtnX, rowY, valBtnW, 14)) {
                resetToRequiredMinimum();
                return true;
            }
            int plusBtnX = valBtnX + valBtnW + 3;
            if (isMouseOver(mouseX, mouseY, plusBtnX, rowY, 16, 14)) {
                stepTemperature(1);
                return true;
            }
            return false;
        }

        private void stepTemperature(int delta) {
            BacteriaStats.playClickSound();
            CompatStart.HellForge.cycleTemperature(node, delta);
            notifyChanged();
        }

        private void resetToRequiredMinimum() {
            BacteriaStats.playClickSound();
            int req = CompatStart.HellForge.getRequiredTemperature(node);
            CompatStart.HellForge.setOperatingTemperature(node, CompatStart.HellForge.getFluidForTemperature(req).maxTempMK());
            notifyChanged();
        }

        private void notifyChanged() {
            if (widget != null) widget.invalidateCache();
            if (screen == null) return;
            if (node != null && node.isCompoundNode() && screen.getGraph() != null) {
                screen.getGraph().syncCompoundParameters(node);
                screen.rebuildBoardWidgets();
            }
            screen.markSummaryDirty();
        }

        private static boolean isMouseOver(double mouseX, double mouseY, int x, int y, int w, int h) {
            return mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h;
        }
    }

    public static class Header implements Section {

        private ClientGuiNode widget;
        private ApiModelNode node;
        private ClientGui.ScreenContext screen;

        @Override
        public void bind(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext screen) {
            this.widget = widget;
            this.node = node;
            this.screen = screen;
        }

        @Override
        public boolean isApplicable(ApiModelNode node) {
            return node != null;
        }

        @Override
        public int getHeight(ApiModelNode node) {
            return 28;
        }

        @Override
        public boolean isFullWidth() {
            return true;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            if (node == null) return;

            graphics.fill(x, y, x + w, y + 22, 0xFF1E293B);
            graphics.renderOutline(x, y, w, 22, 0xFF475569);

            int titleX = renderNodeIcon(graphics, x, y);
            renderTitleAndClose(graphics, font, x, y, w, titleX, mouseX, mouseY);
        }

        private int renderNodeIcon(GuiGraphics graphics, int x, int y) {
            if (node.getMachineIcon() == null) {
                return x + 6;
            }

            Item item = ForgeRegistries.ITEMS != null ? ForgeRegistries.ITEMS.getValue(node.getMachineIcon()) : null;
            if ((item == null || item == Items.AIR) && ForgeRegistries.BLOCKS != null) {
                var block = ForgeRegistries.BLOCKS.getValue(node.getMachineIcon());
                if (block != null && block.asItem() != Items.AIR) {
                    item = block.asItem();
                }
            }

            if (item != null && item != Items.AIR) {
                graphics.renderItem(new ItemStack(item), x + 4, y + 3);
                return x + 24;
            }
            return x + 6;
        }

        private void renderTitleAndClose(GuiGraphics graphics, Font font, int x, int y, int w, int titleX, int mouseX, int mouseY) {
            String nodeName = font.plainSubstrByWidth(node.getName(), w - 44);
            graphics.drawString(font, nodeName, titleX, y + 7, 0xFFE2E8F0, false);

            int closeX = x + w - 16;
            int closeY = y + 5;
            boolean closeHov = mouseX >= closeX && mouseX <= closeX + 12 && mouseY >= closeY && mouseY <= closeY + 12;
            graphics.drawString(font, "✕", closeX + 1, closeY + 1, closeHov ? 0xFFEF4444 : 0xFF94A3B8, false);
        }

        @Override
        public boolean mouseClicked(int x, int y, int w, double mouseX, double mouseY, int button) {
            if (button != 0 || node == null) return false;

            int closeX = x + w - 16;
            int closeY = y + 5;
            if (mouseX >= closeX && mouseX <= closeX + 12 && mouseY >= closeY && mouseY <= closeY + 12) {
                if (screen != null && screen.getNodeInspectorPanel() != null) {
                    screen.getNodeInspectorPanel().close();
                }
                Minecraft mc = Minecraft.getInstance();
                if (mc != null && mc.getSoundManager() != null) {
                    mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                }
                return true;
            }
            return false;
        }
    }

    public static class MachineCount implements Section {

        private ClientGuiNode widget;
        private ApiModelNode node;
        private ClientGui.ScreenContext screen;

        @Override
        public void bind(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext screen) {
            this.widget = widget;
            this.node = node;
            this.screen = screen;
        }

        @Override
        public boolean isApplicable(ApiModelNode node) {
            return node != null;
        }

        @Override
        public int getHeight(ApiModelNode node) {
            return 34;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            if (node == null) return;

            String countLabel = Component.translatable("gui.gtcalcboard.inspector.count").getString();
            graphics.drawString(font, countLabel, x, y, 0xFF94A3B8, false);

            int ctrlY = y + 12;
            renderMinusButton(graphics, font, x, ctrlY, mouseX, mouseY);
            renderCountBox(graphics, font, x + 18, ctrlY);
            int plusX = x + 18 + 56 + 2;
            renderPlusButton(graphics, font, plusX, ctrlY, mouseX, mouseY);
            int halfX = plusX + 18;
            renderHalfButton(graphics, font, halfX, ctrlY, mouseX, mouseY);
            int doubleX = halfX + 24;
            renderDoubleButton(graphics, font, doubleX, ctrlY, mouseX, mouseY);
            int anchorX = doubleX + 24;
            renderAnchorButton(graphics, font, anchorX, ctrlY, mouseX, mouseY);
        }

        private void renderMinusButton(GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
            boolean hov = mouseX >= x && mouseX <= x + 16 && mouseY >= y && mouseY <= y + 16;
            graphics.fill(x, y, x + 16, y + 16, hov ? 0xFF334155 : 0xFF1E293B);
            graphics.renderOutline(x, y, 16, 16, hov ? 0xFF64748B : 0xFF334155);
            graphics.drawCenteredString(font, "-", x + 8, y + 4, hov ? 0xFFFFFFFF : 0xFFCBD5E1);
        }

        private void renderCountBox(GuiGraphics graphics, Font font, int x, int y) {
            graphics.fill(x, y, x + 56, y + 16, 0xFF0F172A);
            graphics.renderOutline(x, y, 56, 16, 0xFF38BDF8);
            String countStr = (widget != null && widget.getCountEditor() != null && widget.getCountEditor().isEditing())
                    ? widget.getCountEditor().getDisplayText()
                    : ClientGuiEditors.Count.formatCount(node.getMachineCount());
            graphics.drawCenteredString(font, countStr, x + 28, y + 4, 0xFFFCD34D);
        }

        private void renderPlusButton(GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
            boolean hov = mouseX >= x && mouseX <= x + 16 && mouseY >= y && mouseY <= y + 16;
            graphics.fill(x, y, x + 16, y + 16, hov ? 0xFF334155 : 0xFF1E293B);
            graphics.renderOutline(x, y, 16, 16, hov ? 0xFF64748B : 0xFF334155);
            graphics.drawCenteredString(font, "+", x + 8, y + 4, hov ? 0xFFFFFFFF : 0xFFCBD5E1);
        }

        private void renderHalfButton(GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
            boolean hov = mouseX >= x && mouseX <= x + 22 && mouseY >= y && mouseY <= y + 16;
            graphics.fill(x, y, x + 22, y + 16, hov ? 0xFF334155 : 0xFF1E293B);
            graphics.renderOutline(x, y, 22, 16, hov ? 0xFF64748B : 0xFF334155);
            graphics.drawCenteredString(font, "/2", x + 11, y + 4, hov ? 0xFFFFFFFF : 0xFF94A3B8);
        }

        private void renderDoubleButton(GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
            boolean hov = mouseX >= x && mouseX <= x + 22 && mouseY >= y && mouseY <= y + 16;
            graphics.fill(x, y, x + 22, y + 16, hov ? 0xFF334155 : 0xFF1E293B);
            graphics.renderOutline(x, y, 22, 16, hov ? 0xFF64748B : 0xFF334155);
            graphics.drawCenteredString(font, "x2", x + 11, y + 4, hov ? 0xFFFFFFFF : 0xFF94A3B8);
        }

        private void renderAnchorButton(GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
            boolean isBase = node.isBaseNode();
            boolean hov = mouseX >= x && mouseX <= x + 18 && mouseY >= y && mouseY <= y + 16;
            int bg = isBase ? 0xFF78350F : (hov ? 0xFF334155 : 0xFF1E293B);
            int border = isBase ? 0xFFF59E0B : (hov ? 0xFF64748B : 0xFF334155);
            graphics.fill(x, y, x + 18, y + 16, bg);
            graphics.renderOutline(x, y, 18, 16, border);
            graphics.drawCenteredString(font, "⌖", x + 9, y + 4, isBase ? 0xFFFDE68A : 0xFF94A3B8);
        }

        @Override
        public boolean mouseClicked(int x, int y, int w, double mouseX, double mouseY, int button) {
            if (button != 0 || node == null || widget == null) return false;

            int ctrlY = y + 12;
            if (mouseX >= x && mouseX <= x + 16 && mouseY >= ctrlY && mouseY <= ctrlY + 16) {
                return ClientGuiNode.Interaction.adjustMachineCount(widget, screen, node, -1, CalcBoardClient.Safety.isShiftDown());
            }

            int boxX = x + 18;
            if (mouseX >= boxX && mouseX <= boxX + 56 && mouseY >= ctrlY && mouseY <= ctrlY + 16) {
                if (widget.getCountEditor() != null) {
                    if (!widget.getCountEditor().isEditing()) {
                        widget.getCountEditor().startEditing();
                    } else {
                        Minecraft mc = Minecraft.getInstance();
                        if (mc != null && mc.font != null) {
                            widget.getCountEditor().onClick(mc.font, mouseX, boxX + 2, CalcBoardClient.Safety.isShiftDown());
                        }
                    }
                }
                return true;
            }

            int plusX = boxX + 56 + 2;
            if (mouseX >= plusX && mouseX <= plusX + 16 && mouseY >= ctrlY && mouseY <= ctrlY + 16) {
                return ClientGuiNode.Interaction.adjustMachineCount(widget, screen, node, 1, CalcBoardClient.Safety.isShiftDown());
            }

            int halfX = plusX + 18;
            if (mouseX >= halfX && mouseX <= halfX + 22 && mouseY >= ctrlY && mouseY <= ctrlY + 16) {
                return ClientGuiNode.Interaction.scaleMachineCount(widget, screen, node, 0.5);
            }

            int doubleX = halfX + 24;
            if (mouseX >= doubleX && mouseX <= doubleX + 22 && mouseY >= ctrlY && mouseY <= ctrlY + 16) {
                return ClientGuiNode.Interaction.scaleMachineCount(widget, screen, node, 2.0);
            }

            int anchorX = doubleX + 24;
            if (mouseX >= anchorX && mouseX <= anchorX + 18 && mouseY >= ctrlY && mouseY <= ctrlY + 16) {
                return ClientGuiNode.Interaction.handleTargetBaseToggle(screen, node);
            }
            return false;
        }
    }

    public static class EnergyHatch implements Section {

        private ClientGuiNode widget;
        private ApiModelNode node;
        private ClientGui.ScreenContext screen;
        private Component pendingTooltip;

        @Override
        public void bind(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext screen) {
            this.widget = widget;
            this.node = node;
            this.screen = screen;
        }

        @Override
        public boolean isApplicable(ApiModelNode node) {
            if (node == null) return false;
            if (SteamMode.isSteamNode(node) || BoilerThrottle.isBoiler(node)) return false;
            return node.isMultiblock() && CompatGregtechHatches.EnergyCalculator.requiresEnergyHatch(node);
        }

        @Override
        public int getHeight(ApiModelNode node) {
            return 42 + SingleblockTier.getTierControlsHeight(node);
        }

        @Override
        public Component getPendingTooltip() {
            return pendingTooltip;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            this.pendingTooltip = null;
            if (node == null) return;

            String headerLabel = "⚡ " + Component.translatable("gui.gtcalcboard.inspector.energy_hatch").getString();
            graphics.drawString(font, headerLabel, x, y, 0xFF94A3B8, false);

            int bannerY = y + 12;
            CompatGregtechAddons.EnergyHatch hatch = getPrimaryEnergyHatch(node);
            renderHatchStatusBanner(graphics, font, x, bannerY, w, hatch);

            int gridY = bannerY + 24;
            renderHatchTierGrid(graphics, font, x, gridY, w, hatch, mouseX, mouseY);
        }

        private void renderHatchStatusBanner(GuiGraphics graphics, Font font, int x, int y, int w, CompatGregtechAddons.EnergyHatch hatch) {
            if (hatch != null) {
                ApiModelTypes.Voltage tier = hatch.getTier();
                int amp = hatch.getAmperage();
                long capacity = CompatGregtechHatches.EnergyCalculator.getMaxEUtCapacity(node);
                int hatchCount = (int) node.getAddons().stream().filter(a -> a instanceof CompatGregtechAddons.EnergyHatch).count();
                String bannerText = hatchCount > 1
                        ? String.format(Locale.ROOT, "⚡ %dx %s %dA (%,d EU/t)", hatchCount, tier.getName(), amp, capacity)
                        : String.format(Locale.ROOT, "⚡ %s %dA (%,d EU/t)", tier.getName(), amp, capacity);

                graphics.fill(x, y, x + w, y + 20, 0xFF1E3A5F);
                graphics.renderOutline(x, y, w, 20, 0xFF2563EB);
                graphics.drawString(font, font.plainSubstrByWidth(bannerText, w - 8), x + 6, y + 6, 0xFF93C5FD, false);
            } else {
                String missingText = Component.translatable("gui.gtcalcboard.inspector.hatch_missing").getString();

                graphics.fill(x, y, x + w, y + 20, 0xFF3B1818);
                graphics.renderOutline(x, y, w, 20, 0xFFEF4444);
                graphics.drawString(font, font.plainSubstrByWidth(missingText, w - 8), x + 6, y + 6, 0xFFFCA5A5, false);
            }
        }

        private void renderHatchTierGrid(GuiGraphics graphics, Font font, int x, int y, int w,
                                         CompatGregtechAddons.EnergyHatch hatch, int mouseX, int mouseY) {
            List<ApiModelTypes.Voltage> tiers = SingleblockTier.getInspectorTiers(node);
            ApiModelTypes.Voltage currentTier = hatch != null ? hatch.getTier() : null;
            int cols = 4;
            int gap = 4;
            int chipW = (w - gap * (cols - 1)) / cols;
            int chipH = 16;

            for (int i = 0; i < tiers.size(); i++) {
                ApiModelTypes.Voltage t = tiers.get(i);
                int cx = x + (i % cols) * (chipW + gap);
                int cy = y + (i / cols) * (chipH + 4);
                boolean isCur = (currentTier != null && t == currentTier);
                boolean hov = mouseX >= cx && mouseX <= cx + chipW && mouseY >= cy && mouseY <= cy + chipH;

                int bg = isCur ? 0xFF0284C7 : (hov ? 0xFF334155 : 0xFF1E293B);
                int border = isCur ? 0xFF38BDF8 : (hov ? 0xFF64748B : 0xFF334155);
                int textColor = isCur ? 0xFFFFFFFF : 0xFF94A3B8;

                graphics.fill(cx, cy, cx + chipW, cy + chipH, bg);
                graphics.renderOutline(cx, cy, chipW, chipH, border);
                graphics.drawCenteredString(font, t.name(), cx + chipW / 2, cy + 4, textColor);

                if (hov) {
                    long cap = (long) t.getVoltage() * 2L;
                    this.pendingTooltip = Component.translatable("gui.gtcalcboard.inspector.hatch_install_tooltip", t.getName(), 2, cap);
                }
            }
        }

        @Override
        public boolean mouseClicked(int x, int y, int w, double mouseX, double mouseY, int button) {
            if (button != 0 || node == null) return false;

            List<ApiModelTypes.Voltage> tiers = SingleblockTier.getInspectorTiers(node);
            int cols = 4;
            int gap = 4;
            int chipW = (w - gap * (cols - 1)) / cols;
            int chipH = 16;
            int gridY = y + 12 + 24;
            CompatGregtechAddons.EnergyHatch currentHatch = getPrimaryEnergyHatch(node);

            for (int i = 0; i < tiers.size(); i++) {
                ApiModelTypes.Voltage t = tiers.get(i);
                int cx = x + (i % cols) * (chipW + gap);
                int cy = gridY + (i / cols) * (chipH + 4);
                if (mouseX >= cx && mouseX <= cx + chipW && mouseY >= cy && mouseY <= cy + chipH) {
                    if (currentHatch != null && currentHatch.getTier() == t) {
                        return true;
                    }
                    installEnergyHatch(t);
                    return true;
                }
            }
            return false;
        }

        private void installEnergyHatch(ApiModelTypes.Voltage tier) {
            boolean ok = CompatGregtechHatches.EnergyHatches.installDefaultEnergyHatch(node, tier);
            if (!ok) return;

            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getSoundManager() != null) {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            }
            if (widget != null) widget.invalidateCache();
            if (screen != null) screen.markSummaryDirty();
            syncSharedFrame();
        }

        private void syncSharedFrame() {
            if (screen == null || screen.getGraph() == null) return;
            if (node != null && node.isCompoundNode()) {
                screen.getGraph().syncCompoundParameters(node);
                screen.rebuildBoardWidgets();
            }
            var frame = screen.getGraph().findFrameEnclosingNode(node);
            if (frame != null && frame.isSharedMachineFrame()) {
                frame.syncHardwareConfig(node, screen.getGraph());
                screen.rebuildBoardWidgets();
            }
        }

        public static CompatGregtechAddons.EnergyHatch getPrimaryEnergyHatch(ApiModelNode node) {
            if (node == null) return null;
            CompatGregtechAddons.EnergyHatch primary = null;
            for (ApiCatalogAddon addon : node.getAddons()) {
                if (addon instanceof CompatGregtechAddons.EnergyHatch hatch) {
                    if (primary == null || hatch.getTier().ordinal() > primary.getTier().ordinal()) {
                        primary = hatch;
                    }
                }
            }
            return primary;
        }
    }

    public static class OverclockMode implements Section {

        private ClientGuiNode widget;
        private ApiModelNode node;
        private ClientGui.ScreenContext screen;

        @Override
        public void bind(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext screen) {
            this.widget = widget;
            this.node = node;
            this.screen = screen;
        }

        @Override
        public boolean isApplicable(ApiModelNode node) {
            return supportsOverclockMode(node);
        }

        public static boolean supportsOverclockMode(ApiModelNode node) {
            if (node == null || node.getOverclockMode() == null || node.isModule()) return false;
            if (node.isGenerator() || node.getEnergyType() == ApiModelTypes.Energy.NONE) return false;
            if (SteamMode.isSteamNode(node) || BoilerThrottle.isBoiler(node)) return false;
            return node.getEnergyType() == ApiModelTypes.Energy.ELECTRIC_EU;
        }

        @Override
        public int getHeight(ApiModelNode node) {
            return 32;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            if (node == null) return;

            String ocLabel = Component.translatable("gui.gtcalcboard.inspector.overclock").getString();
            graphics.drawString(font, ocLabel, x, y, 0xFF94A3B8, false);

            int btnY = y + 12;
            boolean hov = mouseX >= x && mouseX <= x + w && mouseY >= btnY && mouseY <= btnY + 16;
            graphics.fill(x, btnY, x + w, btnY + 16, hov ? 0xFF1E293B : 0xFF0F172A);
            graphics.renderOutline(x, btnY, w, 16, hov ? 0xFF38BDF8 : 0xFF334155);

            String modeName = font.plainSubstrByWidth(node.getOverclockMode().getDisplayName(), w - 20);
            graphics.drawString(font, modeName, x + 6, btnY + 4, 0xFFE2E8F0, false);
            graphics.drawString(font, "▼", x + w - 12, btnY + 4, 0xFF64748B, false);
        }

        @Override
        public boolean mouseClicked(int x, int y, int w, double mouseX, double mouseY, int button) {
            if (button != 0 || node == null) return false;

            int btnY = y + 12;
            if (mouseX >= x && mouseX <= x + w && mouseY >= btnY && mouseY <= btnY + 16) {
                cycleOverclockMode();
                return true;
            }
            return false;
        }

        private void cycleOverclockMode() {
            var curMode = node.getOverclockMode();
            var vals = ApiModelTypes.Overclock.values();
            var nextMode = vals[(curMode.ordinal() + 1) % vals.length];
            node.setOverclockMode(nextMode);

            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getSoundManager() != null) {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            }
            if (widget != null) widget.invalidateCache();
            syncSharedFrame();
            if (screen != null) {
                screen.recordCommand(ApiHistoryCommands.ModifyProperty.overclockMode(node.getId(), curMode, nextMode));
                screen.markSummaryDirty();
            }
        }

        private void syncSharedFrame() {
            if (screen == null || screen.getGraph() == null) return;
            if (node != null && node.isCompoundNode()) {
                screen.getGraph().syncCompoundParameters(node);
                screen.rebuildBoardWidgets();
            }
            var frame = screen.getGraph().findFrameEnclosingNode(node);
            if (frame != null && frame.isSharedMachineFrame()) {
                frame.syncHardwareConfig(node, screen.getGraph());
                screen.rebuildBoardWidgets();
            }
        }
    }

    public static class SingleblockTier implements Section {

        private ClientGuiNode widget;
        private ApiModelNode node;
        private ClientGui.ScreenContext screen;
        private Component pendingTooltip;

        @Override
        public void bind(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext screen) {
            this.widget = widget;
            this.node = node;
            this.screen = screen;
        }

        @Override
        public boolean isApplicable(ApiModelNode node) {
            if (!supportsVoltageTier(node)) return false;
            return !(node.isMultiblock() && CompatGregtechHatches.EnergyCalculator.requiresEnergyHatch(node));
        }

        public static boolean supportsVoltageTier(ApiModelNode node) {
            if (node == null || node.getTargetTier() == null || node.isModule()) return false;
            if (SteamMode.isSteamNode(node) || BoilerThrottle.isBoiler(node)) return false;
            return node.getEnergyType() == ApiModelTypes.Energy.ELECTRIC_EU;
        }

        @Override
        public int getHeight(ApiModelNode node) {
            return 12 + getTierControlsHeight(node) + 6;
        }

        public static int getTierControlsHeight(ApiModelNode node) {
            if (node == null || node.getTargetTier() == null) return 0;
            List<ApiModelTypes.Voltage> tiers = getInspectorTiers(node);
            if (tiers.isEmpty()) return 0;
            int cols = 4;
            int numRows = (tiers.size() + cols - 1) / cols;
            return numRows * 16 + (numRows - 1) * 4;
        }

        public static List<ApiModelTypes.Voltage> getInspectorTiers(ApiModelNode node) {
            if (node == null) return Collections.emptyList();
            if (CompatGregtechCombustion.isCombustionFamily(node)) {
                return CompatGregtechCombustion.getAvailableCombustionTiers();
            }
            if (node.isTurbine()) {
                return getTurbineInspectorTiers(node);
            }
            return getStandardInspectorTiers(node);
        }

        private static List<ApiModelTypes.Voltage> getTurbineInspectorTiers(ApiModelNode node) {
            if (!node.isMultiblock()) {
                return List.of(ApiModelTypes.Voltage.LV, ApiModelTypes.Voltage.MV, ApiModelTypes.Voltage.HV);
            }
            ApiModelTypes.Voltage baseTier = CompatGregtechTurbines.getTurbineBaseTier(node);
            int minIdx = baseTier != null ? baseTier.ordinal() : ApiModelTypes.Voltage.EV.ordinal();
            int maxIdx = ApiModelTypes.Voltage.MAX.ordinal();
            if (node.getTargetTier() != null) {
                minIdx = Math.min(minIdx, node.getTargetTier().ordinal());
                maxIdx = Math.max(maxIdx, node.getTargetTier().ordinal());
            }
            List<ApiModelTypes.Voltage> list = new ArrayList<>();
            for (int i = minIdx; i <= maxIdx; i++) {
                list.add(ApiModelTypes.Voltage.getByIndex(i));
            }
            return list;
        }

        private static List<ApiModelTypes.Voltage> getStandardInspectorTiers(ApiModelNode node) {
            int minIdx = node.getRecipeTier() != null ? node.getRecipeTier().ordinal() : ApiModelTypes.Voltage.LV.ordinal();
            if (node.isGenerator() && node.isMultiblock()) {
                minIdx = ApiModelTypes.Voltage.LV.ordinal();
            }
            var adapter = ApiMods.getAdapterForNode(node);
            if (node.isMultiblock()) {
                minIdx = Math.max(minIdx, ApiModelTypes.Voltage.LV.ordinal());
                if (adapter != null && adapter.isFusion(node)) {
                    var minFusion = adapter.getMinFusionVoltageTier(node);
                    if (minFusion != null) {
                        minIdx = Math.max(minIdx, minFusion.ordinal());
                    }
                }
            }
            boolean isVanillaCooking = node.getRecipeCategoryId() != null && CompatGregtech.VANILLA_COOKING_RECIPE_TYPES.contains(node.getRecipeCategoryId());
            if (adapter != null && !isVanillaCooking) {
                ApiModelTypes.Voltage minWsTier = adapter.getMinimumWorkstationTier(node);
                if (minWsTier != null) {
                    minIdx = Math.max(minIdx, minWsTier.ordinal());
                }
            }
            int maxIdx = ApiModelTypes.Voltage.MAX.ordinal();
            if (node.getTargetTier() != null) {
                minIdx = Math.min(minIdx, node.getTargetTier().ordinal());
                maxIdx = Math.max(maxIdx, node.getTargetTier().ordinal());
            }
            List<ApiModelTypes.Voltage> list = new ArrayList<>();
            for (int i = minIdx; i <= maxIdx; i++) {
                list.add(ApiModelTypes.Voltage.getByIndex(i));
            }
            return list;
        }

        @Override
        public Component getPendingTooltip() {
            return pendingTooltip;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            this.pendingTooltip = null;
            if (node == null) return;

            String tierLabel = Component.translatable("gui.gtcalcboard.inspector.tier").getString();
            graphics.drawString(font, tierLabel, x, y, 0xFF94A3B8, false);

            int gridY = y + 12;
            renderTierChips(graphics, font, x, gridY, w, mouseX, mouseY);
        }

        private void renderTierChips(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            ApiModelTypes.Voltage currentTier = node.getTargetTier();
            List<ApiModelTypes.Voltage> tiers = getInspectorTiers(node);
            boolean isEnergyHatchLocked = CompatGregtechAddons.Compatibility.hasEnergyHatch(node);
            int cols = 4;
            int gap = 4;
            int chipW = (w - gap * (cols - 1)) / cols;
            int chipH = 16;

            for (int i = 0; i < tiers.size(); i++) {
                ApiModelTypes.Voltage t = tiers.get(i);
                int cx = x + (i % cols) * (chipW + gap);
                int cy = y + (i / cols) * (chipH + 4);
                boolean isCur = (t == currentTier);
                boolean hov = mouseX >= cx && mouseX <= cx + chipW && mouseY >= cy && mouseY <= cy + chipH;

                renderChip(graphics, font, cx, cy, chipW, chipH, t, isCur, hov, isEnergyHatchLocked);

                if (hov && isEnergyHatchLocked) {
                    String hatchTierName = currentTier != null ? currentTier.getName() : "Unknown";
                    this.pendingTooltip = Component.translatable("gui.gtcalcboard.inspector.tier_locked_by_energy_hatch", hatchTierName);
                }
            }
        }

        private void renderChip(GuiGraphics graphics, Font font, int cx, int cy, int chipW, int chipH,
                                ApiModelTypes.Voltage tier, boolean isCur, boolean hov, boolean locked) {
            int bg = locked ? (isCur ? 0xFF1E3A5F : 0xFF0F172A) : (isCur ? 0xFF0284C7 : (hov ? 0xFF334155 : 0xFF1E293B));
            int border = locked ? (isCur ? 0xFF2563EB : 0xFF1E293B) : (isCur ? 0xFF38BDF8 : (hov ? 0xFF64748B : 0xFF334155));
            int textColor = locked ? (isCur ? 0xFF93C5FD : 0xFF475569) : (isCur ? 0xFFFFFFFF : 0xFF94A3B8);

            graphics.fill(cx, cy, cx + chipW, cy + chipH, bg);
            graphics.renderOutline(cx, cy, chipW, chipH, border);
            graphics.drawCenteredString(font, tier.name(), cx + chipW / 2, cy + 4, textColor);
        }

        @Override
        public boolean mouseClicked(int x, int y, int w, double mouseX, double mouseY, int button) {
            if (button != 0 || node == null) return false;
            if (CompatGregtechAddons.Compatibility.hasEnergyHatch(node)) return false;

            List<ApiModelTypes.Voltage> tiers = getInspectorTiers(node);
            int cols = 4;
            int gap = 4;
            int chipW = (w - gap * (cols - 1)) / cols;
            int chipH = 16;
            int gridY = y + 12;

            for (int i = 0; i < tiers.size(); i++) {
                ApiModelTypes.Voltage t = tiers.get(i);
                int cx = x + (i % cols) * (chipW + gap);
                int cy = gridY + (i / cols) * (chipH + 4);
                if (mouseX >= cx && mouseX <= cx + chipW && mouseY >= cy && mouseY <= cy + chipH) {
                    applyTierSelection(t);
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null && mc.getSoundManager() != null) {
                        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                    }
                    if (widget != null) widget.invalidateCache();
                    if (screen != null) screen.markSummaryDirty();
                    return true;
                }
            }
            return false;
        }

        private void applyTierSelection(ApiModelTypes.Voltage tier) {
            if (CompatGregtechCombustion.isCombustionFamily(node)) {
                ApiModelTypes.Voltage oldTier = node.getTargetTier();
                boolean ok = CompatGregtechCombustion.syncCombustionMachine(node, tier);
                if (ok && screen != null) {
                    screen.recordCommand(ApiHistoryCommands.ModifyProperty.targetTier(node.getId(), oldTier, tier));
                    syncSharedFrame();
                }
                return;
            }
            if (node.getSteamMode() != null && node.getSteamMode().isSteam()) {
                node.setSteamMode(ApiModelTypes.SteamMode.NONE);
            }
            ApiModelTypes.Voltage oldTier = node.getTargetTier();
            node.setTargetTier(tier);
            if (node.isLargeTurbine()) {
                CompatGregtechTurbines.setRotorHolderTier(node, tier);
            }
            if (!node.isMultiblock()) {
                var ws = ApiModelNodeLogic.Workstations.getWorkstationForTier(node, tier);
                if (ws != null) {
                    node.setMachineIcon(ws);
                }
            }
            CompatGregtech.syncTurbineMachineIcon(node);
            if (screen != null) {
                screen.recordCommand(ApiHistoryCommands.ModifyProperty.targetTier(node.getId(), oldTier, tier));
                syncSharedFrame();
            }
        }

        private void syncSharedFrame() {
            if (screen == null || screen.getGraph() == null) return;
            if (node != null && node.isCompoundNode()) {
                screen.getGraph().syncCompoundParameters(node);
                screen.rebuildBoardWidgets();
            }
            var frame = screen.getGraph().findFrameEnclosingNode(node);
            if (frame != null && frame.isSharedMachineFrame()) {
                frame.syncHardwareConfig(node, screen.getGraph());
                screen.rebuildBoardWidgets();
            }
        }
    }

    public static class StatsSummary implements Section {

        private ClientGuiNode widget;
        private ApiModelNode node;
        private ClientGui.ScreenContext screen;

        @Override
        public void bind(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext screen) {
            this.widget = widget;
            this.node = node;
            this.screen = screen;
        }

        @Override
        public boolean isApplicable(ApiModelNode node) {
            return node != null;
        }

        @Override
        public int getHeight(ApiModelNode node) {
            return 56;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            if (node == null) return;

            graphics.fill(x, y, x + w, y + 48, 0xFF0B1120);
            graphics.renderOutline(x, y, w, 48, 0xFF1E293B);

            renderSinglePower(graphics, font, x, y, w);
            renderTotalPower(graphics, font, x, y, w);
            renderDuration(graphics, font, x, y, w);
        }

        private void renderSinglePower(GuiGraphics graphics, Font font, int x, int y, int w) {
            double power = node.getSingleMachineEUt();
            String powerStr = formatPowerValue(node, power);
            int powerCol = power > 0 ? 0xFF10B981 : (power < 0 ? 0xFFF59E0B : 0xFF94A3B8);

            graphics.drawString(font, Component.translatable("gui.gtcalcboard.inspector.single_power").getString(), x + 6, y + 6, 0xFF64748B, false);
            graphics.drawString(font, powerStr, x + w - font.width(powerStr) - 6, y + 6, powerCol, false);
        }

        private void renderTotalPower(GuiGraphics graphics, Font font, int x, int y, int w) {
            double totalPower = node.getTotalEUt();
            String totalStr = formatPowerValue(node, totalPower);
            int powerCol = totalPower > 0 ? 0xFF10B981 : (totalPower < 0 ? 0xFFF59E0B : 0xFF94A3B8);

            graphics.drawString(font, Component.translatable("gui.gtcalcboard.inspector.total_power").getString(), x + 6, y + 20, 0xFF64748B, false);
            graphics.drawString(font, totalStr, x + w - font.width(totalStr) - 6, y + 20, powerCol, false);
        }

        private void renderDuration(GuiGraphics graphics, Font font, int x, int y, int w) {
            double duration = node.getEffectiveDurationSeconds();
            String durStr = String.format(Locale.ROOT, "%.2f s", duration);

            graphics.drawString(font, Component.translatable("gui.gtcalcboard.inspector.duration").getString(), x + 6, y + 34, 0xFF64748B, false);
            graphics.drawString(font, durStr, x + w - font.width(durStr) - 6, y + 34, 0xFFCBD5E1, false);
        }

        private String formatPowerValue(ApiModelNode node, double power) {
            ApiModelTypes.Energy type = node.getEnergyType();
            if (type == ApiModelTypes.Energy.NONE) {
                return Component.translatable("gui.gtcalcboard.energy_passive_stat").getString();
            }
            String unit = switch (type) {
                case KINETIC_SU -> "SU";
                case ELECTRIC_FE -> "FE/t";
                default -> "EU/t";
            };
            if (power > 0 || node.isGenerator()) {
                return String.format(Locale.ROOT, "+%,.0f %s", Math.abs(power), unit);
            }
            return String.format(Locale.ROOT, "%,.0f %s", power, unit);
        }

        @Override
        public boolean mouseClicked(int x, int y, int w, double mouseX, double mouseY, int button) {
            return false;
        }
    }

    public static class SteamMode implements Section {

        private ClientGuiNode widget;
        private ApiModelNode node;
        private ClientGui.ScreenContext screen;

        @Override
        public void bind(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext screen) {
            this.widget = widget;
            this.node = node;
            this.screen = screen;
        }

        @Override
        public boolean isApplicable(ApiModelNode node) {
            return isSteamNode(node);
        }

        public static boolean isSteamNode(ApiModelNode node) {
            if (node == null || BoilerThrottle.isBoiler(node)) return false;
            if (node.isMultiblock()) {
                return ApiCatalogMultiblocks.isSteamMultiblock(node);
            }
            return node.getSteamMode() != null && node.getSteamMode().isSteam();
        }

        @Override
        public int getHeight(ApiModelNode node) {
            return 52;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            if (node == null) return;

            String headerLabel = "♨ " + Component.translatable("gui.gtcalcboard.inspector.steam_mode").getString();
            graphics.drawString(font, headerLabel, x, y, 0xFF94A3B8, false);

            int btnY = y + 12;
            int btnW = (w - 4) / 2;
            ApiModelTypes.SteamMode curMode = (node.getSteamMode() != null && node.getSteamMode().isSteam()) ? node.getSteamMode() : ApiModelTypes.SteamMode.HIGH_PRESSURE;

            renderSteamButton(graphics, font, x, btnY, btnW, ApiModelTypes.SteamMode.LOW_PRESSURE, curMode == ApiModelTypes.SteamMode.LOW_PRESSURE, mouseX, mouseY);
            renderSteamButton(graphics, font, x + btnW + 4, btnY, btnW, ApiModelTypes.SteamMode.HIGH_PRESSURE, curMode == ApiModelTypes.SteamMode.HIGH_PRESSURE, mouseX, mouseY);

            int infoY = btnY + 22;
            renderSteamRateInfo(graphics, font, x, infoY, w, curMode);
        }

        private void renderSteamButton(GuiGraphics graphics, Font font, int x, int y, int w,
                                       ApiModelTypes.SteamMode mode, boolean isActive, int mouseX, int mouseY) {
            boolean hov = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + 18;
            int bg = isActive ? 0xFF0284C7 : (hov ? 0xFF334155 : 0xFF1E293B);
            int border = isActive ? 0xFF38BDF8 : (hov ? 0xFF64748B : 0xFF334155);
            int textColor = isActive ? 0xFFFFFFFF : 0xFF94A3B8;

            graphics.fill(x, y, x + w, y + 18, bg);
            graphics.renderOutline(x, y, w, 18, border);
            graphics.drawCenteredString(font, mode.getDisplayName(), x + w / 2, y + 5, textColor);
        }

        private void renderSteamRateInfo(GuiGraphics graphics, Font font, int x, int y, int w, ApiModelTypes.SteamMode mode) {
            graphics.fill(x, y, x + w, y + 18, 0xFF0F172A);
            graphics.renderOutline(x, y, w, 18, 0xFF334155);

            double ratePerTick = computeSteamRate(node, mode);
            String tickStr = String.format(Locale.ROOT, "%.1f", ratePerTick);
            String secStr = String.format(Locale.ROOT, "%,.0f", ratePerTick * 20.0);
            String flowText = Component.translatable("gui.gtcalcboard.inspector.steam_flow", tickStr, secStr).getString();
            graphics.drawCenteredString(font, flowText, x + w / 2, y + 5, 0xFFFCD34D);
        }

        private double computeSteamRate(ApiModelNode node, ApiModelTypes.SteamMode mode) {
            if (node.isMultiblock() || ApiCatalogMultiblocks.isSteamMultiblock(node.getMachineIcon())) {
                return ApiCatalogMultiblocks.getSteamMultiblockConsumption(node.getMachineIcon(), mode);
            }
            double baseEu = node.getBaseEUt() > 0 ? node.getBaseEUt() : 4.0;
            return baseEu * 2.0;
        }

        @Override
        public boolean mouseClicked(int x, int y, int w, double mouseX, double mouseY, int button) {
            if (button != 0 || node == null) return false;

            int btnY = y + 12;
            int btnW = (w - 4) / 2;

            if (mouseX >= x && mouseX <= x + btnW && mouseY >= btnY && mouseY <= btnY + 18) {
                applySteamMode(ApiModelTypes.SteamMode.LOW_PRESSURE);
                return true;
            }

            int hpX = x + btnW + 4;
            if (mouseX >= hpX && mouseX <= hpX + btnW && mouseY >= btnY && mouseY <= btnY + 18) {
                applySteamMode(ApiModelTypes.SteamMode.HIGH_PRESSURE);
                return true;
            }

            return false;
        }

        private void applySteamMode(ApiModelTypes.SteamMode mode) {
            node.setSteamMode(mode);
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getSoundManager() != null) {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            }
            if (widget != null) widget.invalidateCache();
            if (screen != null) {
                if (node.isCompoundNode() && screen.getGraph() != null) {
                    screen.getGraph().syncCompoundParameters(node);
                    screen.rebuildBoardWidgets();
                }
                screen.markSummaryDirty();
            }
        }
    }

    public static class SubPageModule implements Section {

        private ClientGuiNode widget;
        private ApiModelNode node;
        private ClientGui.ScreenContext screen;

        @Override
        public void bind(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext screen) {
            this.widget = widget;
            this.node = node;
            this.screen = screen;
        }

        @Override
        public boolean isApplicable(ApiModelNode node) {
            return node != null && node.isModule();
        }

        @Override
        public int getHeight(ApiModelNode node) {
            return 86;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            if (node == null) return;

            String headerLabel = Component.translatable("gui.gtcalcboard.inspector.subpage_module").getString();
            graphics.drawString(font, headerLabel, x, y, 0xFF94A3B8, false);

            int targetY = y + 12;
            renderSubPageTarget(graphics, font, x, targetY, w);

            int btnY = targetY + 24;
            renderOpenSubPageButton(graphics, font, x, btnY, w, mouseX, mouseY);

            int pinY = btnY + 26;
            renderPinSummary(graphics, font, x, pinY, w);
        }

        private void renderSubPageTarget(GuiGraphics graphics, Font font, int x, int y, int w) {
            graphics.fill(x, y, x + w, y + 20, 0xFF0F172A);
            graphics.renderOutline(x, y, w, 20, 0xFF334155);

            var subPage = node.getDedicatedSubPage();
            String path = subPage != null ? subPage.getName() : (node.getSubPageId().isEmpty() ? "/" : node.getSubPageId());
            graphics.drawString(font, "📁 " + font.plainSubstrByWidth(path, w - 20), x + 6, y + 6, 0xFFE2E8F0, false);
        }

        private void renderOpenSubPageButton(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            boolean hov = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + 22;
            graphics.fill(x, y, x + w, y + 22, hov ? 0xFF0369A1 : 0xFF0C4A6E);
            graphics.renderOutline(x, y, w, 22, hov ? 0xFF38BDF8 : 0xFF0284C7);

            String btnLabel = Component.translatable("gui.gtcalcboard.inspector.open_subpage").getString();
            graphics.drawCenteredString(font, btnLabel, x + w / 2, y + 7, 0xFFFFFFFF);
        }

        private void renderPinSummary(GuiGraphics graphics, Font font, int x, int y, int w) {
            graphics.fill(x, y, x + w, y + 20, 0xFF0B1120);
            graphics.renderOutline(x, y, w, 20, 0xFF1E293B);

            int inCount = node.getInputPinNodeIds().size();
            int outCount = node.getOutputPinNodeIds().size();
            String pinsLabel = Component.translatable("gui.gtcalcboard.inspector.module_pins", inCount, outCount).getString();
            graphics.drawCenteredString(font, pinsLabel, x + w / 2, y + 6, 0xFF94A3B8);
        }

        @Override
        public boolean mouseClicked(int x, int y, int w, double mouseX, double mouseY, int button) {
            if (button != 0 || node == null) return false;

            int btnY = y + 12 + 24;
            if (mouseX >= x && mouseX <= x + w && mouseY >= btnY && mouseY <= btnY + 22) {
                if (screen != null && !node.getSubPageId().isEmpty()) {
                    screen.openModuleSubPage(node);
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null && mc.getSoundManager() != null) {
                        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                    }
                }
                return true;
            }
            return false;
        }
    }
}
