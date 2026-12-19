package com.gtceu.calcboard;

import com.gtceu.calcboard.CompatStarTech.HellForge.HeatingFluid;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

public final class ClientDialogDetailsSections {
    private ClientDialogDetailsSections() {}

    public interface Section {

        void bind(ClientGuiCard widget, CoreModelNode node, ClientGui.ScreenContext screen);

        boolean isApplicable(CoreModelNode node);

        int getHeight(CoreModelNode node);

        void render(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY);

        boolean mouseClicked(int x, int y, int w, double mouseX, double mouseY, int button);

        default Component getPendingTooltip() {
            return null;
        }

        default boolean isFullWidth() {
            return false;
        }
    }

    // ---- Drawing helpers shared by the sections and ClientDialogDetails ----

    static String tr(String key, Object... args) {
        return Component.translatable("gui.gtcalcboard." + key, args).getString();
    }

    static void box(GuiGraphics g, int x, int y, int w, int h, int fill, int border) {
        g.fill(x, y, x + w, y + h, fill);
        g.renderOutline(x, y, w, h, border);
    }

    /** Dark button box that turns blue when hovered. Returns whether it is hovered. */
    static boolean hoverBox(GuiGraphics g, int x, int y, int w, int h, int mouseX, int mouseY) {
        boolean hov = ClientDialog.inside(mouseX, mouseY, x, y, w, h);
        box(g, x, y, w, h, hov ? 0xFF1E293B : 0xFF0F172A, hov ? 0xFF38BDF8 : 0xFF334155);
        return hov;
    }

    /** Selectable chip: blue when it is the current choice, lighter when hovered. */
    static void chip(GuiGraphics g, Font font, String label, int x, int y, int w, int h, boolean cur, boolean hov) {
        box(g, x, y, w, h, cur ? 0xFF0284C7 : (hov ? 0xFF334155 : 0xFF1E293B), cur ? 0xFF38BDF8 : (hov ? 0xFF64748B : 0xFF334155));
        g.drawCenteredString(font, label, x + w / 2, y + (h - 8) / 2, cur ? 0xFFFFFFFF : 0xFF94A3B8);
    }

    /** A tier choice: the tier label in the middle of a chip. Null is "Auto". Locked choices are dimmed. */
    static void tierChip(GuiGraphics g, Font font, CoreModelTypes.Voltage tier, int x, int y, int w, int h, boolean cur, boolean hov, boolean locked) {
        if (tier == null) {
            chip(g, font, "Auto", x, y, w, h, cur, hov);
            return;
        }
        box(g, x, y, w, h, cur ? 0xFF1E3A5F : (hov && !locked ? 0xFF334155 : 0xFF1E293B), cur ? 0xFF38BDF8 : (hov && !locked ? 0xFF64748B : 0xFF334155));
        int labelW = ClientGui.TierLabel.width(tier);
        ClientGui.TierLabel.draw(g, tier, x + (w - labelW) / 2, y + (h - ClientGui.TierLabel.HEIGHT) / 2);
        if (locked && !cur) g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xAA0F172A);
    }

    // Chip grids are 4 columns of 16px-high chips with 4px gaps.
    static int chipW(int w) {
        return (w - 12) / 4;
    }

    static int chipX(int x, int w, int i) {
        return x + (i % 4) * (chipW(w) + 4);
    }

    static int chipY(int y, int i) {
        return y + (i / 4) * 20;
    }

    /** Index of the grid chip under the mouse, or -1. */
    static int chipAt(double mouseX, double mouseY, int x, int y, int w, int count) {
        for (int i = 0; i < count; i++) {
            if (ClientDialog.inside(mouseX, mouseY, chipX(x, w, i), chipY(y, i), chipW(w), 16)) return i;
        }
        return -1;
    }

    static void miniButton(GuiGraphics g, Font font, String text, int x, int y, int w, int h, int mouseX, int mouseY) {
        boolean hov = ClientDialog.inside(mouseX, mouseY, x, y, w, h);
        box(g, x, y, w, h, hov ? 0xFF35445E : 0xFF1E293B, hov ? 0xFF5890FF : 0xFF334155);
        g.drawCenteredString(font, text, x + w / 2, y + (h - 8) / 2, 0xFFFFFFFF);
    }

    /** Grey label on the left, coloured value on the right. */
    static void statRow(GuiGraphics g, Font font, int x, int y, int w, String label, String value, int color) {
        g.drawString(font, label, x + 6, y, 0xFF64748B, false);
        g.drawString(font, value, x + w - font.width(value) - 6, y, color, false);
    }

    /** Title bar of the Details panel with an optional icon and the close cross. */
    static void panelHeader(GuiGraphics g, Font font, int x, int y, int w, String title, Runnable icon, int mouseX, int mouseY) {
        box(g, x, y, w, 22, 0xFF1E293B, 0xFF475569);
        if (icon != null) icon.run();
        g.drawString(font, font.plainSubstrByWidth(title, w - 44), icon != null ? x + 24 : x + 6, y + 7, 0xFFE2E8F0, false);
        int closeX = x + w - 16;
        int closeY = y + 5;
        g.drawString(font, "✕", closeX + 1, closeY + 1, ClientDialog.inside(mouseX, mouseY, closeX, closeY, 12, 12) ? 0xFFEF4444 : 0xFF94A3B8, false);
    }

    /**
     * Common state of a section. The Details panel binds the selected machine right before every draw or click,
     * so widget, node and screen are set whenever render or mouseClicked runs.
     */
    abstract static class Base implements Section {
        protected ClientGuiCard widget;
        protected CoreModelNode node;
        protected ClientGui.ScreenContext screen;
        protected Component pendingTooltip;

        @Override
        public void bind(ClientGuiCard widget, CoreModelNode node, ClientGui.ScreenContext screen) {
            this.widget = widget;
            this.node = node;
            this.screen = screen;
        }

        @Override
        public Component getPendingTooltip() {
            return pendingTooltip;
        }

        @Override
        public boolean mouseClicked(int x, int y, int w, double mouseX, double mouseY, int button) {
            return false;
        }

        /** Copies a compound node's settings to its children. */
        void syncCompound() {
            if (node.isCompoundNode() && screen.getGraph() != null) {
                screen.getGraph().syncCompoundParameters(node);
                screen.rebuildBoardWidgets();
            }
        }

        void refresh() {
            widget.invalidateCache();
            syncCompound();
            screen.markSummaryDirty();
        }

        /** Also copies the change to the other machines of a shared machine box. */
        void syncSharedFrame() {
            if (screen.getGraph() == null) return;
            syncCompound();
            var frame = screen.getGraph().findFrameEnclosingNode(node);
            if (frame != null && frame.isSharedMachineFrame()) {
                frame.syncHardwareConfig(node, screen.getGraph());
                screen.rebuildBoardWidgets();
            }
        }
    }

    /**
     * Declarative node inspector section for configuring Bacterial Hydrocarbon Harvester colony stats directly from the side panel.
     */
    public static class BacteriaStats extends Base {
        private static final String[] PRESET_LABELS = {"★ 5/1", "5/5", "1/5"};
        private static final int[][] PRESETS = {{5, 1}, {5, 5}, {1, 5}};

        @Override
        public boolean isApplicable(CoreModelNode node) {
            return CompatStarTech.Ports.isBacterialHarvester(node);
        }

        @Override
        public int getHeight(CoreModelNode node) {
            return 74;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            graphics.drawString(font, "§d✦ " + tr("bacteria_stats.title"), x, y, 0xFFFFFFFF, false);
            renderStatRow(graphics, font, "P", CompatStarTech.Bacteria.getProduction(node), true, x, y + 12, mouseX, mouseY);
            renderStatRow(graphics, font, "M", CompatStarTech.Bacteria.getMetabolism(node), false, x, y + 30, mouseX, mouseY);

            int btnW = (w - 6) / 3;
            for (int i = 0; i < 3; i++) {
                int bx = x + i * (btnW + 3);
                boolean hov = ClientDialog.inside(mouseX, mouseY, bx, y + 48, btnW, 14);
                box(graphics, bx, y + 48, btnW, 14, hov ? 0xFF35445E : 0xFF1C273A, hov ? 0xFF5890FF : 0xFF2A3448);
                graphics.drawCenteredString(font, PRESET_LABELS[i], bx + btnW / 2, y + 51, 0xFFE2E8F0);
            }
        }

        private void renderStatRow(GuiGraphics graphics, Font font, String label, int val, boolean highIsGood, int x, int y, int mouseX, int mouseY) {
            graphics.drawString(font, "§7" + label + ":", x, y + 2, 0xFFFFFFFF, false);
            miniButton(graphics, font, "-", x + 16, y, 14, 12, mouseX, mouseY);
            graphics.drawString(font, "§e" + val, x + 32, y + 2, 0xFFFFFFFF, false);
            miniButton(graphics, font, "+", x + 40, y, 14, 12, mouseX, mouseY);
            graphics.drawString(font, ClientDialogMachineViews.Bacteria.formatStatBar(val, highIsGood), x + 58, y + 2, 0xFFFFFFFF, false);
        }

        @Override
        public boolean mouseClicked(int x, int y, int w, double mouseX, double mouseY, int button) {
            for (int row = 0; row < 2; row++) {
                int rowY = y + 12 + row * 18;
                for (int delta = -1; delta <= 1; delta += 2) {
                    if (ClientDialog.inside(mouseX, mouseY, delta < 0 ? x + 16 : x + 40, rowY, 14, 12)) {
                        setStats(CompatStarTech.Bacteria.getProduction(node) + (row == 0 ? delta : 0),
                                CompatStarTech.Bacteria.getMetabolism(node) + (row == 1 ? delta : 0));
                        return true;
                    }
                }
            }
            int btnW = (w - 6) / 3;
            for (int i = 0; i < 3; i++) {
                if (ClientDialog.inside(mouseX, mouseY, x + i * (btnW + 3), y + 48, btnW, 14)) {
                    setStats(PRESETS[i][0], PRESETS[i][1]);
                    return true;
                }
            }
            return false;
        }

        private void setStats(int production, int metabolism) {
            ClientDialog.clickSound(1.0F);
            CompatStarTech.Bacteria.setProduction(node, production);
            CompatStarTech.Bacteria.setMetabolism(node, metabolism);
            node.syncProjectedPorts();
            refresh();
        }
    }

    public static class BoilerThrottle extends Base {

        private static final int[] PRESETS = {25, 50, 75, 100};

        @Override
        public boolean isApplicable(CoreModelNode node) {
            return isBoiler(node);
        }

        public static boolean isBoiler(CoreModelNode node) {
            if (node == null) return false;
            if (node.isLiquidBoilerRecipe()) return true;
            var adapter = CoreMods.getAdapterForNode(node);
            return adapter != null && adapter.isBoilerRecipe(node);
        }

        @Override
        public int getHeight(CoreModelNode node) {
            return 68;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            graphics.drawString(font, "♨ " + tr("inspector.boiler_control"), x, y, 0xFF94A3B8, false);
            hoverBox(graphics, x, y + 12, w, 20, mouseX, mouseY);
            graphics.drawString(font, CoreModelTypes.BoilerTier.getBoilerTier(node).getDisplayName(), x + 6, y + 18, 0xFFE2E8F0, false);
            graphics.drawString(font, "»", x + w - 12, y + 18, 0xFF64748B, false);

            int cur = node.getBoilerThrottle();
            graphics.drawString(font, tr("inspector.boiler_throttle", cur), x, y + 36, 0xFF94A3B8, false);
            int chipW = chipW(w);
            for (int i = 0; i < PRESETS.length; i++) {
                int cx = chipX(x, w, i);
                chip(graphics, font, PRESETS[i] + "%", cx, y + 48, chipW, 16, PRESETS[i] == cur, ClientDialog.inside(mouseX, mouseY, cx, y + 48, chipW, 16));
            }
        }

        @Override
        public boolean mouseClicked(int x, int y, int w, double mouseX, double mouseY, int button) {
            if (ClientDialog.inside(mouseX, mouseY, x, y + 12, w, 20)) {
                ClientGuiCard.TierChange.changeTier(widget, node, screen, 1);
                ClientDialog.clickSound(1.0F);
                return true;
            }
            int i = chipAt(mouseX, mouseY, x, y + 48, w, PRESETS.length);
            if (i < 0) return false;
            node.setBoilerThrottle(PRESETS[i]);
            ClientDialog.clickSound(1.0F);
            refresh();
            return true;
        }
    }

    public static class HardwareConfig extends Base {

        @Override
        public boolean isApplicable(CoreModelNode node) {
            return node != null && !node.isModule();
        }

        @Override
        public int getHeight(CoreModelNode node) {
            return 44;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            hoverBox(graphics, x, y, w, 36, mouseX, mouseY);
            graphics.drawString(font, "⚙ " + tr("inspector.machine_config"), x + 6, y + 5, 0xFF38BDF8, false);
            graphics.drawString(font, tr(node.isMultiblock() ? "inspector.multiblock" : "inspector.singleblock"), x + 6, y + 20, 0xFF94A3B8, false);
            graphics.drawString(font, "»", x + w - 12, y + 12, 0xFF64748B, false);
        }

        @Override
        public boolean mouseClicked(int x, int y, int w, double mouseX, double mouseY, int button) {
            if (!ClientDialog.inside(mouseX, mouseY, x, y, w, 36)) return false;
            widget.commitCountEdit();
            screen.openMachineConfigDialog(node);
            return true;
        }
    }

    /**
     * Declarative node inspector section for configuring Star Technology Hellforge crucible heating fluid and infernal parallels.
     */
    public static class HellForgeHeat extends Base {

        @Override
        public boolean isApplicable(CoreModelNode node) {
            return CompatStarTech.HellForge.isHellForge(node);
        }

        @Override
        public int getHeight(CoreModelNode node) {
            return 54;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            CompatStarTech.HellForge.ensureDefaultHeat(node);
            graphics.drawString(font, "§6🔥 " + tr("hellforge.crucible_heat"), x, y, 0xFFFFFFFF, false);

            int curTemp = CompatStarTech.HellForge.getOperatingTemperature(node);
            int reqTemp = CompatStarTech.HellForge.getRequiredTemperature(node);
            HeatingFluid fluid = CompatStarTech.HellForge.getSelectedFluid(node);
            boolean isDeficit = reqTemp > 0 && curTemp < reqTemp;

            int rowY = y + 12;
            miniButton(graphics, font, "-", x, rowY, 16, 14, mouseX, mouseY);
            // Temperature chip: clicking it resets to the minimum the recipe needs.
            boolean hov = ClientDialog.inside(mouseX, mouseY, x + 19, rowY, 68, 14);
            box(graphics, x + 19, rowY, 68, 14,
                    isDeficit ? (hov ? 0xFF4A1E24 : 0xFF3A1C22) : (hov ? 0xFF4A2E1A : 0xFF3A2416),
                    isDeficit ? 0xFFFF5555 : (hov ? 0xFFFFAA44 : 0xFFFF8833));
            graphics.drawCenteredString(font, String.format(Locale.ROOT, "%,d MK", curTemp), x + 53, rowY + 3, isDeficit ? 0xFFFF8888 : 0xFFFFAA44);
            miniButton(graphics, font, "+", x + 90, rowY, 16, 14, mouseX, mouseY);

            String statusStr = isDeficit
                    ? String.format(Locale.ROOT, "§c⚠ <%,d", reqTemp)
                    : String.format(Locale.ROOT, "§a⚡ %dx", CompatStarTech.HellForge.computeInfernalParallel(node));
            graphics.drawString(font, statusStr, x + 110, rowY + 3, 0xFFFFFFFF, false);
            graphics.drawString(font, font.plainSubstrByWidth("§6" + fluid.formulaSymbol() + " §e" + fluid.getDisplayName(), w), x, y + 30, 0xFFFFFFFF, false);
        }

        @Override
        public boolean mouseClicked(int x, int y, int w, double mouseX, double mouseY, int button) {
            int rowY = y + 12;
            boolean minus = ClientDialog.inside(mouseX, mouseY, x, rowY, 16, 14);
            boolean reset = ClientDialog.inside(mouseX, mouseY, x + 19, rowY, 68, 14);
            boolean plus = ClientDialog.inside(mouseX, mouseY, x + 90, rowY, 16, 14);
            if (!minus && !reset && !plus) return false;
            ClientDialog.clickSound(1.0F);
            if (reset) {
                int req = CompatStarTech.HellForge.getRequiredTemperature(node);
                CompatStarTech.HellForge.setOperatingTemperature(node, CompatStarTech.HellForge.getFluidForTemperature(req).maxTempMK());
            } else {
                CompatStarTech.HellForge.cycleTemperature(node, minus ? -1 : 1);
            }
            refresh();
            return true;
        }
    }

    public static class Header extends Base {

        @Override
        public boolean isApplicable(CoreModelNode node) {
            return node != null;
        }

        @Override
        public int getHeight(CoreModelNode node) {
            return 28;
        }

        @Override
        public boolean isFullWidth() {
            return true;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            Item item = iconItem();
            Runnable icon = item == null ? null : () -> graphics.renderItem(new ItemStack(item), x + 4, y + 3);
            panelHeader(graphics, font, x, y, w, node.getName(), icon, mouseX, mouseY);
        }

        private Item iconItem() {
            if (node.getMachineIcon() == null) return null;
            Item item = ForgeRegistries.ITEMS.getValue(node.getMachineIcon());
            if (item == null || item == Items.AIR) {
                var block = ForgeRegistries.BLOCKS.getValue(node.getMachineIcon());
                if (block != null && block.asItem() != Items.AIR) item = block.asItem();
            }
            return item != null && item != Items.AIR ? item : null;
        }

        @Override
        public boolean mouseClicked(int x, int y, int w, double mouseX, double mouseY, int button) {
            if (!ClientDialog.inside(mouseX, mouseY, x + w - 16, y + 5, 12, 12)) return false;
            if (screen.getNodeInspectorPanel() != null) screen.getNodeInspectorPanel().close();
            ClientDialog.clickSound(1.0F);
            return true;
        }
    }

    public static class MachineCount extends Base {

        @Override
        public boolean isApplicable(CoreModelNode node) {
            return node != null;
        }

        @Override
        public int getHeight(CoreModelNode node) {
            return 34;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            graphics.drawString(font, tr("inspector.count"), x, y, 0xFF94A3B8, false);
            int cy = y + 12;
            countButton(graphics, font, "-", x, cy, 16, mouseX, mouseY, 0xFFCBD5E1);

            box(graphics, x + 18, cy, 56, 16, 0xFF0F172A, 0xFF38BDF8);
            ClientGuiEditors.Count editor = widget.getCountEditor();
            String countStr = editor != null && editor.isEditing() ? editor.getDisplayText() : ClientGuiEditors.Count.formatCount(node.getMachineCount());
            graphics.drawCenteredString(font, countStr, x + 46, cy + 4, 0xFFFCD34D);

            countButton(graphics, font, "+", x + 76, cy, 16, mouseX, mouseY, 0xFFCBD5E1);
            countButton(graphics, font, "/2", x + 94, cy, 22, mouseX, mouseY, 0xFF94A3B8);
            countButton(graphics, font, "x2", x + 118, cy, 22, mouseX, mouseY, 0xFF94A3B8);

            boolean isBase = node.isBaseNode();
            boolean hov = ClientDialog.inside(mouseX, mouseY, x + 142, cy, 18, 16);
            box(graphics, x + 142, cy, 18, 16, isBase ? 0xFF78350F : (hov ? 0xFF334155 : 0xFF1E293B), isBase ? 0xFFF59E0B : (hov ? 0xFF64748B : 0xFF334155));
            graphics.drawCenteredString(font, "⌖", x + 151, cy + 4, isBase ? 0xFFFDE68A : 0xFF94A3B8);
        }

        private static void countButton(GuiGraphics graphics, Font font, String text, int x, int y, int w, int mouseX, int mouseY, int idleText) {
            boolean hov = ClientDialog.inside(mouseX, mouseY, x, y, w, 16);
            box(graphics, x, y, w, 16, hov ? 0xFF334155 : 0xFF1E293B, hov ? 0xFF64748B : 0xFF334155);
            graphics.drawCenteredString(font, text, x + w / 2, y + 4, hov ? 0xFFFFFFFF : idleText);
        }

        @Override
        public boolean mouseClicked(int x, int y, int w, double mouseX, double mouseY, int button) {
            int cy = y + 12;
            if (ClientDialog.inside(mouseX, mouseY, x, cy, 16, 16)) {
                return ClientGuiCard.Interaction.adjustMachineCount(widget, screen, node, -1, CalcBoardClient.Safety.isShiftDown());
            }
            if (ClientDialog.inside(mouseX, mouseY, x + 18, cy, 56, 16)) {
                ClientGuiEditors.Count editor = widget.getCountEditor();
                if (editor != null) {
                    if (!editor.isEditing()) editor.startEditing();
                    else editor.onClick(Minecraft.getInstance().font, mouseX, x + 20, CalcBoardClient.Safety.isShiftDown());
                }
                return true;
            }
            if (ClientDialog.inside(mouseX, mouseY, x + 76, cy, 16, 16)) {
                return ClientGuiCard.Interaction.adjustMachineCount(widget, screen, node, 1, CalcBoardClient.Safety.isShiftDown());
            }
            if (ClientDialog.inside(mouseX, mouseY, x + 94, cy, 22, 16)) {
                return ClientGuiCard.Interaction.scaleMachineCount(widget, screen, node, 0.5);
            }
            if (ClientDialog.inside(mouseX, mouseY, x + 118, cy, 22, 16)) {
                return ClientGuiCard.Interaction.scaleMachineCount(widget, screen, node, 2.0);
            }
            if (ClientDialog.inside(mouseX, mouseY, x + 142, cy, 18, 16)) {
                return ClientGuiCard.Interaction.handleTargetBaseToggle(screen, node);
            }
            return false;
        }
    }

    public static class EnergyHatch extends Base {

        @Override
        public boolean isApplicable(CoreModelNode node) {
            if (node == null || SteamMode.isSteamNode(node) || BoilerThrottle.isBoiler(node)) return false;
            return node.isMultiblock() && CompatGregtechHatches.EnergyCalculator.requiresEnergyHatch(node);
        }

        @Override
        public int getHeight(CoreModelNode node) {
            return 42 + SingleblockTier.getTierControlsHeight(node);
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            pendingTooltip = null;
            graphics.drawString(font, "⚡ " + tr("inspector.energy_hatch"), x, y, 0xFF94A3B8, false);

            int bannerY = y + 12;
            CompatGregtechAddons.EnergyHatch hatch = getPrimaryEnergyHatch(node);
            if (hatch != null) {
                CoreModelTypes.Voltage tier = hatch.getTier();
                int amp = hatch.getAmperage();
                long capacity = CompatGregtechHatches.EnergyCalculator.getMaxEUtCapacity(node);
                long hatchCount = node.getAddons().stream().filter(a -> a instanceof CompatGregtechAddons.EnergyHatch).count();
                String bannerText = hatchCount > 1
                        ? String.format(Locale.ROOT, "⚡ %dx %s %dA (%,d EU/t)", hatchCount, tier.getName(), amp, capacity)
                        : String.format(Locale.ROOT, "⚡ %s %dA (%,d EU/t)", tier.getName(), amp, capacity);
                box(graphics, x, bannerY, w, 20, 0xFF1E3A5F, 0xFF2563EB);
                graphics.drawString(font, font.plainSubstrByWidth(bannerText, w - 8), x + 6, bannerY + 6, 0xFF93C5FD, false);
            } else {
                box(graphics, x, bannerY, w, 20, 0xFF3B1818, 0xFFEF4444);
                graphics.drawString(font, font.plainSubstrByWidth(tr("inspector.hatch_missing"), w - 8), x + 6, bannerY + 6, 0xFFFCA5A5, false);
            }

            List<CoreModelTypes.Voltage> tiers = SingleblockTier.getInspectorTiers(node);
            CoreModelTypes.Voltage currentTier = hatch != null ? hatch.getTier() : null;
            int chipW = chipW(w);
            for (int i = 0; i < tiers.size(); i++) {
                CoreModelTypes.Voltage t = tiers.get(i);
                int cx = chipX(x, w, i);
                int cy = chipY(bannerY + 24, i);
                boolean hov = ClientDialog.inside(mouseX, mouseY, cx, cy, chipW, 16);
                tierChip(graphics, font, t, cx, cy, chipW, 16, t == currentTier, hov, false);
                if (hov) {
                    pendingTooltip = Component.translatable("gui.gtcalcboard.inspector.hatch_install_tooltip", t.getName(), 2, (long) t.getVoltage() * 2L);
                }
            }
        }

        @Override
        public boolean mouseClicked(int x, int y, int w, double mouseX, double mouseY, int button) {
            List<CoreModelTypes.Voltage> tiers = SingleblockTier.getInspectorTiers(node);
            int i = chipAt(mouseX, mouseY, x, y + 36, w, tiers.size());
            if (i < 0) return false;
            CoreModelTypes.Voltage t = tiers.get(i);
            CompatGregtechAddons.EnergyHatch currentHatch = getPrimaryEnergyHatch(node);
            if ((currentHatch == null || currentHatch.getTier() != t) && CompatGregtechHatches.EnergyHatches.installDefaultEnergyHatch(node, t)) {
                ClientDialog.clickSound(1.0F);
                widget.invalidateCache();
                screen.markSummaryDirty();
                syncSharedFrame();
            }
            return true;
        }

        private static CompatGregtechAddons.EnergyHatch getPrimaryEnergyHatch(CoreModelNode node) {
            CompatGregtechAddons.EnergyHatch primary = null;
            for (CoreCatalogAddon addon : node.getAddons()) {
                if (addon instanceof CompatGregtechAddons.EnergyHatch hatch && (primary == null || hatch.getTier().ordinal() > primary.getTier().ordinal())) {
                    primary = hatch;
                }
            }
            return primary;
        }
    }

    public static class OverclockMode extends Base {

        @Override
        public boolean isApplicable(CoreModelNode node) {
            if (node == null || node.getOverclockMode() == null || node.isModule()) return false;
            if (node.isGenerator() || SteamMode.isSteamNode(node) || BoilerThrottle.isBoiler(node)) return false;
            return node.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_EU;
        }

        @Override
        public int getHeight(CoreModelNode node) {
            return 32;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            graphics.drawString(font, tr("inspector.overclock"), x, y, 0xFF94A3B8, false);
            hoverBox(graphics, x, y + 12, w, 16, mouseX, mouseY);
            graphics.drawString(font, font.plainSubstrByWidth(node.getOverclockMode().getDisplayName(), w - 20), x + 6, y + 16, 0xFFE2E8F0, false);
            graphics.drawString(font, "▼", x + w - 12, y + 16, 0xFF64748B, false);
        }

        @Override
        public boolean mouseClicked(int x, int y, int w, double mouseX, double mouseY, int button) {
            if (!ClientDialog.inside(mouseX, mouseY, x, y + 12, w, 16)) return false;
            var curMode = node.getOverclockMode();
            var vals = CoreModelTypes.Overclock.values();
            var nextMode = vals[(curMode.ordinal() + 1) % vals.length];
            node.setOverclockMode(nextMode);
            ClientDialog.clickSound(1.0F);
            widget.invalidateCache();
            syncSharedFrame();
            screen.recordCommand(CoreHistoryCommands.ModifyProperty.overclockMode(node.getId(), curMode, nextMode));
            screen.markSummaryDirty();
            return true;
        }
    }

    public static class SingleblockTier extends Base {

        @Override
        public boolean isApplicable(CoreModelNode node) {
            if (node == null || node.getTargetTier() == null || node.isModule()) return false;
            if (SteamMode.isSteamNode(node) || BoilerThrottle.isBoiler(node)) return false;
            return node.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_EU
                    && !(node.isMultiblock() && CompatGregtechHatches.EnergyCalculator.requiresEnergyHatch(node));
        }

        @Override
        public int getHeight(CoreModelNode node) {
            return 12 + getTierControlsHeight(node) + 6;
        }

        public static int getTierControlsHeight(CoreModelNode node) {
            if (node == null || node.getTargetTier() == null) return 0;
            int count = getInspectorTiers(node).size();
            return count == 0 ? 0 : ((count + 3) / 4) * 20 - 4;
        }

        public static List<CoreModelTypes.Voltage> getInspectorTiers(CoreModelNode node) {
            if (node == null) return Collections.emptyList();
            if (CompatGregtechCombustion.isCombustionFamily(node)) {
                return CompatGregtechCombustion.getAvailableCombustionTiers();
            }
            if (node.isTurbine()) {
                if (!node.isMultiblock()) {
                    return List.of(CoreModelTypes.Voltage.LV, CoreModelTypes.Voltage.MV, CoreModelTypes.Voltage.HV);
                }
                CoreModelTypes.Voltage baseTier = CompatGregtechTurbines.getTurbineBaseTier(node);
                return tierRange(node, (baseTier != null ? baseTier : CoreModelTypes.Voltage.EV).ordinal());
            }
            int minIdx = node.getRecipeTier() != null ? node.getRecipeTier().ordinal() : CoreModelTypes.Voltage.LV.ordinal();
            if (node.isGenerator() && node.isMultiblock()) {
                minIdx = CoreModelTypes.Voltage.LV.ordinal();
            }
            var adapter = CoreMods.getAdapterForNode(node);
            if (node.isMultiblock()) {
                minIdx = Math.max(minIdx, CoreModelTypes.Voltage.LV.ordinal());
                if (adapter != null && adapter.isFusion(node)) {
                    var minFusion = adapter.getMinFusionVoltageTier(node);
                    if (minFusion != null) minIdx = Math.max(minIdx, minFusion.ordinal());
                }
            }
            boolean isVanillaCooking = node.getRecipeCategoryId() != null && CompatGregtech.VANILLA_COOKING_RECIPE_TYPES.contains(node.getRecipeCategoryId());
            if (adapter != null && !isVanillaCooking) {
                CoreModelTypes.Voltage minWsTier = adapter.getMinimumWorkstationTier(node);
                if (minWsTier != null) minIdx = Math.max(minIdx, minWsTier.ordinal());
            }
            return tierRange(node, minIdx);
        }

        /** Tiers from minIdx up to MAX, widened to include the node's current tier. */
        private static List<CoreModelTypes.Voltage> tierRange(CoreModelNode node, int minIdx) {
            int maxIdx = CoreModelTypes.Voltage.MAX.ordinal();
            if (node.getTargetTier() != null) {
                minIdx = Math.min(minIdx, node.getTargetTier().ordinal());
                maxIdx = Math.max(maxIdx, node.getTargetTier().ordinal());
            }
            List<CoreModelTypes.Voltage> list = new ArrayList<>();
            for (int i = minIdx; i <= maxIdx; i++) {
                list.add(CoreModelTypes.Voltage.getByIndex(i));
            }
            return list;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            pendingTooltip = null;
            graphics.drawString(font, tr("inspector.tier"), x, y, 0xFF94A3B8, false);

            CoreModelTypes.Voltage currentTier = node.getTargetTier();
            List<CoreModelTypes.Voltage> tiers = getInspectorTiers(node);
            // An energy hatch decides the tier, so the chips are greyed out.
            boolean locked = CompatGregtechAddons.Compatibility.hasEnergyHatch(node);
            int chipW = chipW(w);
            for (int i = 0; i < tiers.size(); i++) {
                CoreModelTypes.Voltage t = tiers.get(i);
                int cx = chipX(x, w, i);
                int cy = chipY(y + 12, i);
                boolean isCur = t == currentTier;
                boolean hov = ClientDialog.inside(mouseX, mouseY, cx, cy, chipW, 16);
                tierChip(graphics, font, t, cx, cy, chipW, 16, isCur, hov, locked);
                if (locked && hov) {
                    pendingTooltip = Component.translatable("gui.gtcalcboard.inspector.tier_locked_by_energy_hatch", currentTier != null ? currentTier.getName() : "Unknown");
                }
            }
        }

        @Override
        public boolean mouseClicked(int x, int y, int w, double mouseX, double mouseY, int button) {
            if (CompatGregtechAddons.Compatibility.hasEnergyHatch(node)) return false;
            List<CoreModelTypes.Voltage> tiers = getInspectorTiers(node);
            int i = chipAt(mouseX, mouseY, x, y + 12, w, tiers.size());
            if (i < 0) return false;
            applyTierSelection(tiers.get(i));
            ClientDialog.clickSound(1.0F);
            widget.invalidateCache();
            screen.markSummaryDirty();
            return true;
        }

        private void applyTierSelection(CoreModelTypes.Voltage tier) {
            CoreModelTypes.Voltage oldTier;
            if (CompatGregtechCombustion.isCombustionFamily(node)) {
                oldTier = node.getTargetTier();
                if (!CompatGregtechCombustion.syncCombustionMachine(node, tier)) return;
            } else {
                if (node.getSteamMode() != null && node.getSteamMode().isSteam()) {
                    node.setSteamMode(CoreModelTypes.SteamMode.NONE);
                }
                oldTier = node.getTargetTier();
                node.setTargetTier(tier);
                if (node.isLargeTurbine()) {
                    CompatGregtechTurbines.setRotorHolderTier(node, tier);
                }
                if (!node.isMultiblock()) {
                    var ws = CoreModelNodeLogic.Workstations.getWorkstationForTier(node, tier);
                    if (ws != null) node.setMachineIcon(ws);
                }
                CompatGregtech.syncTurbineMachineIcon(node);
            }
            screen.recordCommand(CoreHistoryCommands.ModifyProperty.targetTier(node.getId(), oldTier, tier));
            syncSharedFrame();
        }
    }

    public static class StatsSummary extends Base {

        @Override
        public boolean isApplicable(CoreModelNode node) {
            return node != null;
        }

        @Override
        public int getHeight(CoreModelNode node) {
            return 56;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            box(graphics, x, y, w, 48, 0xFF0B1120, 0xFF1E293B);
            double power = node.getSingleMachineEUt();
            statRow(graphics, font, x, y + 6, w, tr("inspector.single_power"), formatPowerValue(power), powerColor(power));
            double totalPower = node.getTotalEUt();
            statRow(graphics, font, x, y + 20, w, tr("inspector.total_power"), formatPowerValue(totalPower), powerColor(totalPower));
            statRow(graphics, font, x, y + 34, w, tr("inspector.duration"), String.format(Locale.ROOT, "%.2f s", node.getEffectiveDurationSeconds()), 0xFFCBD5E1);
        }

        private static int powerColor(double power) {
            return power > 0 ? 0xFF10B981 : (power < 0 ? 0xFFF59E0B : 0xFF94A3B8);
        }

        private String formatPowerValue(double power) {
            CoreModelTypes.Energy type = node.getEnergyType();
            if (type == CoreModelTypes.Energy.NONE) {
                return tr("energy_passive_stat");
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
    }

    public static class SteamMode extends Base {

        private static final CoreModelTypes.SteamMode[] MODES = {CoreModelTypes.SteamMode.LOW_PRESSURE, CoreModelTypes.SteamMode.HIGH_PRESSURE};

        @Override
        public boolean isApplicable(CoreModelNode node) {
            return isSteamNode(node);
        }

        public static boolean isSteamNode(CoreModelNode node) {
            if (node == null || BoilerThrottle.isBoiler(node)) return false;
            if (node.isMultiblock()) {
                return CoreCatalogMultiblocks.isSteamMultiblock(node);
            }
            return node.getSteamMode() != null && node.getSteamMode().isSteam();
        }

        @Override
        public int getHeight(CoreModelNode node) {
            return 52;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            graphics.drawString(font, "♨ " + tr("inspector.steam_mode"), x, y, 0xFF94A3B8, false);

            int btnW = (w - 4) / 2;
            CoreModelTypes.SteamMode curMode = node.getSteamMode() != null && node.getSteamMode().isSteam() ? node.getSteamMode() : CoreModelTypes.SteamMode.HIGH_PRESSURE;
            for (int i = 0; i < MODES.length; i++) {
                int bx = x + i * (btnW + 4);
                chip(graphics, font, MODES[i].getDisplayName(), bx, y + 12, btnW, 18, curMode == MODES[i], ClientDialog.inside(mouseX, mouseY, bx, y + 12, btnW, 18));
            }

            int infoY = y + 34;
            box(graphics, x, infoY, w, 18, 0xFF0F172A, 0xFF334155);
            double ratePerTick = node.isMultiblock() || CoreCatalogMultiblocks.isSteamMultiblock(node.getMachineIcon())
                    ? CoreCatalogMultiblocks.getSteamMultiblockConsumption(node.getMachineIcon(), curMode)
                    : (node.getBaseEUt() > 0 ? node.getBaseEUt() : 4.0) * 2.0;
            String flowText = tr("inspector.steam_flow", String.format(Locale.ROOT, "%.1f", ratePerTick), String.format(Locale.ROOT, "%,.0f", ratePerTick * 20.0));
            graphics.drawCenteredString(font, flowText, x + w / 2, infoY + 5, 0xFFFCD34D);
        }

        @Override
        public boolean mouseClicked(int x, int y, int w, double mouseX, double mouseY, int button) {
            int btnW = (w - 4) / 2;
            for (int i = 0; i < MODES.length; i++) {
                if (ClientDialog.inside(mouseX, mouseY, x + i * (btnW + 4), y + 12, btnW, 18)) {
                    node.setSteamMode(MODES[i]);
                    ClientDialog.clickSound(1.0F);
                    refresh();
                    return true;
                }
            }
            return false;
        }
    }

    public static class SubPageModule extends Base {

        @Override
        public boolean isApplicable(CoreModelNode node) {
            return node != null && node.isModule();
        }

        @Override
        public int getHeight(CoreModelNode node) {
            return 86;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            graphics.drawString(font, tr("inspector.subpage_module"), x, y, 0xFF94A3B8, false);

            int targetY = y + 12;
            box(graphics, x, targetY, w, 20, 0xFF0F172A, 0xFF334155);
            var subPage = node.getDedicatedSubPage();
            String path = subPage != null ? subPage.getName() : (node.getSubPageId().isEmpty() ? "/" : node.getSubPageId());
            graphics.drawString(font, "📁 " + font.plainSubstrByWidth(path, w - 20), x + 6, targetY + 6, 0xFFE2E8F0, false);

            int btnY = targetY + 24;
            boolean hov = ClientDialog.inside(mouseX, mouseY, x, btnY, w, 22);
            box(graphics, x, btnY, w, 22, hov ? 0xFF0369A1 : 0xFF0C4A6E, hov ? 0xFF38BDF8 : 0xFF0284C7);
            graphics.drawCenteredString(font, tr("inspector.open_subpage"), x + w / 2, btnY + 7, 0xFFFFFFFF);

            int pinY = btnY + 26;
            box(graphics, x, pinY, w, 20, 0xFF0B1120, 0xFF1E293B);
            String pinsLabel = tr("inspector.module_pins", node.getInputPinNodeIds().size(), node.getOutputPinNodeIds().size());
            graphics.drawCenteredString(font, pinsLabel, x + w / 2, pinY + 6, 0xFF94A3B8);
        }

        @Override
        public boolean mouseClicked(int x, int y, int w, double mouseX, double mouseY, int button) {
            if (!ClientDialog.inside(mouseX, mouseY, x, y + 36, w, 22)) return false;
            if (!node.getSubPageId().isEmpty()) {
                screen.openModuleSubPage(node);
                ClientDialog.clickSound(1.0F);
            }
            return true;
        }
    }
}
