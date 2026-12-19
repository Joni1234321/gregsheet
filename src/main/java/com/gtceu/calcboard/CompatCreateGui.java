package com.gtceu.calcboard;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * Create implementation of {@link CompatGui.Handler}.
 */
@OnlyIn(Dist.CLIENT)
public class CompatCreateGui implements CompatGui.Handler {

    @Override
    public String getModId() {
        return "create";
    }

    @Override
    public void renderCardControls(GuiGraphics graphics, Font font, CoreModelNode node, int x, int row2Y, int cardW, int mouseX, int mouseY, boolean isGlowing) {
        if (node.isGenerator()) {
            if (com.gtceu.calcboard.CompatCreate.Properties.isCreateBoiler(node)) {
                renderBoilerCardControls(graphics, font, node, x, row2Y, cardW, mouseX, mouseY);
            } else {
                String genBadge = "⚡ " + Component.translatable("gui.gtcalcboard.kinetic_generator").getString();
                int badgeW = cardW - 12;
                ClientRenderCard.drawBtn(graphics, font, genBadge, x + 6, row2Y, badgeW, 14, mouseX, mouseY, 0xFF55FF88);
            }
        } else {
            int rpm = node.getRpm();
            String rpmText = rpm + " RPM";
            int rpmW = Math.max(50, font.width(rpmText) + 10);
            ClientRenderCard.drawBtn(graphics, font, rpmText, x + 6, row2Y, rpmW, 14, mouseX, mouseY, 0xFFFFAA00);

            int rscX = x + 6 + rpmW + 3;
            int rscW = (x + cardW - 6) - rscX;
            String rscText = "⚙ " + Component.translatable("gui.gtcalcboard.rotation_speed_controller").getString();
            if (font.width(rscText) > rscW - 4) {
                rscText = "⚙ RSC";
            }
            ClientRenderCard.drawBtn(graphics, font, rscText, rscX, row2Y, rscW, 14, mouseX, mouseY, 0xFFE07A28);
        }
    }

    private void renderBoilerCardControls(GuiGraphics graphics, Font font, CoreModelNode node, int x, int row2Y, int cardW, int mouseX, int mouseY) {
        String levelText = getBoilerLevelText(node);
        int levelW = Math.max(48, font.width(levelText) + 8);
        ClientRenderCard.drawBtn(graphics, font, levelText, x + 6, row2Y, levelW, 14, mouseX, mouseY, 0xFFFF8822);

        int cfgX = x + 6 + levelW + 3;
        int cfgW = (x + cardW - 6) - cfgX;
        int addonCount = node.getAddons().size();
        String cfgBase = Component.translatable("gui.gtcalcboard.create.boiler_config").getString();
        String cfgText = addonCount > 0 ? "⚙ " + cfgBase + " (+" + addonCount + ")" : "⚙ " + cfgBase;
        if (font.width(cfgText) > cfgW - 4) {
            cfgText = addonCount > 0 ? "⚙ (+" + addonCount + ")" : "⚙";
        }
        boolean hasAddons = addonCount > 0;
        ClientRenderCard.drawBtn(graphics, font, cfgText, cfgX, row2Y, cfgW, 14, mouseX, mouseY, hasAddons ? 0xFF55FFFF : 0xFF58D3FF);
    }

    private static String getBoilerLevelText(CoreModelNode node) {
        int level = node.getProperties().get(com.gtceu.calcboard.CompatCreate.Properties.BOILER_LEVEL);
        int size = node.getProperties().get(com.gtceu.calcboard.CompatCreate.Properties.BOILER_SIZE_BLOCKS);
        int heat = node.getProperties().get(com.gtceu.calcboard.CompatCreate.Properties.BOILER_HEAT_LEVEL);
        int water = node.getProperties().get(com.gtceu.calcboard.CompatCreate.Properties.BOILER_WATER_MB_TICK);
        var bn = com.gtceu.calcboard.CompatCreate.Properties.getBottleneck(size, heat, water);

        String base = level == 0
                ? "♨ " + Component.translatable("gui.gtcalcboard.create.boiler_passive").getString()
                : "♨ " + Component.translatable("gui.gtcalcboard.create.boiler_level", level).getString();
        return (bn != com.gtceu.calcboard.CompatCreate.Properties.BoilerBottleneck.NONE && bn != com.gtceu.calcboard.CompatCreate.Properties.BoilerBottleneck.INACTIVE)
                ? base + " ⚠"
                : base;
    }

    @Override
    public boolean isTierOrSpeedControlHovered(CoreModelNode node, double mouseX, double mouseY) {
        if (node.isGenerator()) {
            if (!com.gtceu.calcboard.CompatCreate.Properties.isCreateBoiler(node)) return false;
            int x = (int) node.getPosX();
            int y = (int) node.getPosY();
            int row2Y = y + 20 + 6 + 18;
            int levelW = Math.max(48, Minecraft.getInstance().font.width(getBoilerLevelText(node)) + 8);
            return mouseX >= x + 6 && mouseX <= x + 6 + levelW && mouseY >= row2Y && mouseY <= row2Y + 14;
        }
        int x = (int) node.getPosX();
        int y = (int) node.getPosY();
        int row2Y = y + 20 + 6 + 18;
        int rpmW = Math.max(50, Minecraft.getInstance().font.width(node.getRpm() + " RPM") + 10);
        return mouseX >= x + 6 && mouseX <= x + 6 + rpmW && mouseY >= row2Y && mouseY <= row2Y + 14;
    }

    @Override
    public boolean isMachineConfigHovered(CoreModelNode node, double mouseX, double mouseY) {
        if (!com.gtceu.calcboard.CompatCreate.Properties.isCreateBoiler(node)) return false;
        int x = (int) node.getPosX();
        int y = (int) node.getPosY();
        int row2Y = y + 20 + 6 + 18;
        int cardW = node.getCardWidth();
        int levelW = Math.max(48, Minecraft.getInstance().font.width(getBoilerLevelText(node)) + 8);
        int modeX = x + 6 + levelW + 3;
        return mouseX >= modeX && mouseX <= x + cardW - 6 && mouseY >= row2Y && mouseY <= row2Y + 14;
    }

    @Override
    public boolean handleControlClick(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY, int button) {
        if (isTierOrSpeedControlHovered(node, mouseX, mouseY)) {
            widget.commitCountEdit();
            if (com.gtceu.calcboard.CompatCreate.Properties.isCreateBoiler(node)) {
                com.gtceu.calcboard.CompatCreate.Properties.cycleBoilerLevel(node, button == 1 ? -1 : 1);
            } else {
                com.gtceu.calcboard.CompatCreate.Properties.cycleRpm(node, button == 1 ? -1 : 1);
            }
            if (widget.getParent() != null) widget.getParent().markSummaryDirty();
            widget.invalidateCache();
            playClickSound();
            return true;
        }
        if (isMachineConfigHovered(node, mouseX, mouseY)) {
            widget.commitCountEdit();
            if (widget.getParent() != null) widget.getParent().openMachineConfigDialog(node);
            playClickSound();
            return true;
        }
        return false;
    }

    @Override
    public boolean handleControlScroll(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY, double delta) {
        if (isTierOrSpeedControlHovered(node, mouseX, mouseY)) {
            widget.commitCountEdit();
            if (com.gtceu.calcboard.CompatCreate.Properties.isCreateBoiler(node)) {
                com.gtceu.calcboard.CompatCreate.Properties.cycleBoilerLevel(node, delta > 0 ? 1 : -1);
            } else {
                com.gtceu.calcboard.CompatCreate.Properties.cycleRpm(node, delta > 0 ? 1 : -1);
            }
            if (widget.getParent() != null) widget.getParent().markSummaryDirty();
            widget.invalidateCache();
            playClickSound();
            return true;
        }
        return false;
    }

    private static void playClickSound() {
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.2F)
        );
    }

    private static final int[] MACHINE_RPM_PRESETS = {16, 32, 64, 128, 256};
    private static final int[] GENERATOR_RPM_PRESETS = {4, 8, 16, 32, 64};
    private static final int[] BOILER_LEVEL_PRESETS = {0, 1, 4, 9, 18};
    private static final int[] WINDMILL_SAIL_PRESETS = {8, 16, 32, 64, 128};

    @Override
    public void renderDialogHeader(GuiGraphics graphics, Font font, CoreModelNode node, int x, int y, int dialogW,
                                   int mouseX, int mouseY, float partialTicks, EditBox parallelBox, ClientGuiScreen parent) {
        if (CompatCreate.isFanProcessingRecipe(node)) {
            graphics.drawString(font, "§6⚙ " + Component.translatable("gui.gtcalcboard.encased_fan").getString(), x + 10, y + 32, 0xFFFFFFFF, false);
            graphics.drawString(font, "§8" + Component.translatable("gui.gtcalcboard.tooltip.fan_fixed_duration_hint").getString(), x + 10, y + 48, 0xFF888888, false);
            return;
        }
        if (com.gtceu.calcboard.CompatCreate.Properties.isCreateBoiler(node)) {
            renderBoilerDialogHeader(graphics, font, node, x, y, mouseX, mouseY);
            return;
        }
        if (com.gtceu.calcboard.CompatCreate.Properties.isWindmill(node)) {
            renderWindmillDialogHeader(graphics, font, node, x, y, mouseX, mouseY);
            return;
        }
        if (!node.isGenerator()) {
            graphics.drawString(font, "§6⚙ " + Component.translatable("gui.gtcalcboard.rotation_speed_controller").getString() + ": §e" + node.getRpm() + " RPM", x + 10, y + 30, 0xFFFFFFFF, false);
            renderRpmPresetButtons(graphics, font, node, x + 10, y + 44, mouseX, mouseY, MACHINE_RPM_PRESETS);
            return;
        }
        String genTitle = String.format(Locale.ROOT, "§a⚡ %s: §e+%,.0f SU §7(%d RPM)",
                Component.translatable("gui.gtcalcboard.kinetic_generator").getString(),
                node.getEffectiveTotalEUt(),
                node.getRpm()
        );
        graphics.drawString(font, genTitle, x + 10, y + 30, 0xFFFFFFFF, false);
        renderRpmPresetButtons(graphics, font, node, x + 10, y + 44, mouseX, mouseY, GENERATOR_RPM_PRESETS);
    }

    private void renderWindmillDialogHeader(GuiGraphics graphics, Font font, CoreModelNode node, int x, int y, int mouseX, int mouseY) {
        int sails = node.getProperties().get(com.gtceu.calcboard.CompatCreate.Properties.WINDMILL_SAILS);
        if (sails <= 0) sails = 8;
        int rpm = node.getRpm();
        String title = String.format(Locale.ROOT, "§a🌀 %s: §e+%,.0f SU §7(%d Sails, %d RPM)",
                Component.translatable("gui.gtcalcboard.create.windmill_title").getString(),
                node.getBaseEUt(),
                sails,
                rpm
        );
        graphics.drawString(font, title, x + 10, y + 30, 0xFFFFFFFF, false);
        renderWindmillPresetButtons(graphics, font, node, x + 10, y + 44, mouseX, mouseY);
    }

    private void renderWindmillPresetButtons(GuiGraphics graphics, Font font, CoreModelNode node, int startX, int startY, int mouseX, int mouseY) {
        int curSails = node.getProperties().get(com.gtceu.calcboard.CompatCreate.Properties.WINDMILL_SAILS);
        if (curSails <= 0) curSails = 8;
        int btnX = startX;

        for (int s : WINDMILL_SAIL_PRESETS) {
            String label = s + " Sails";
            int w = Math.max(38, font.width(label) + 8);
            boolean active = curSails == s;
            drawPresetButton(graphics, font, label, btnX, startY, w, active, mouseX, mouseY);
            btnX += w + 4;
        }

        drawPresetButton(graphics, font, "-8", btnX, startY, 24, false, mouseX, mouseY);
        btnX += 28;
        drawPresetButton(graphics, font, "+8", btnX, startY, 24, false, mouseX, mouseY);
    }

    private void renderBoilerDialogHeader(GuiGraphics graphics, Font font, CoreModelNode node, int x, int y, int mouseX, int mouseY) {
        int level = node.getProperties().get(com.gtceu.calcboard.CompatCreate.Properties.BOILER_LEVEL);
        int size = node.getProperties().get(com.gtceu.calcboard.CompatCreate.Properties.BOILER_SIZE_BLOCKS);
        int heat = node.getProperties().get(com.gtceu.calcboard.CompatCreate.Properties.BOILER_HEAT_LEVEL);
        int water = node.getProperties().get(com.gtceu.calcboard.CompatCreate.Properties.BOILER_WATER_MB_TICK);
        var bn = com.gtceu.calcboard.CompatCreate.Properties.getBottleneck(size, heat, water);

        String levelStr = level == 0
                ? Component.translatable("gui.gtcalcboard.create.boiler_passive").getString()
                : Component.translatable("gui.gtcalcboard.create.boiler_level", level).getString();
        String bnStr = switch (bn) {
            case SIZE -> " §e(⚠ " + Component.translatable("gui.gtcalcboard.create.boiler_bn_size").getString() + ")";
            case WATER -> " §9(⚠ " + Component.translatable("gui.gtcalcboard.create.boiler_bn_water").getString() + ")";
            case HEAT -> " §6(⚠ " + Component.translatable("gui.gtcalcboard.create.boiler_bn_heat").getString() + ")";
            case NONE, INACTIVE -> "";
        };

        String title = String.format(Locale.ROOT, "§6♨ %s: §e%s §7(+%,.0f SU)%s",
                Component.translatable("gui.gtcalcboard.create.boiler_title").getString(),
                levelStr, node.getBaseEUt(), bnStr);
        graphics.drawString(font, title, x + 10, y + 30, 0xFFFFFFFF, false);
        renderBoilerPresetButtons(graphics, font, node, x + 10, y + 44, mouseX, mouseY);
    }

    private void renderBoilerPresetButtons(GuiGraphics graphics, Font font, CoreModelNode node, int startX, int startY, int mouseX, int mouseY) {
        int curLevel = node.getProperties().get(com.gtceu.calcboard.CompatCreate.Properties.BOILER_LEVEL);
        int btnX = startX;

        for (int lvl : BOILER_LEVEL_PRESETS) {
            String label = lvl == 0
                    ? Component.translatable("gui.gtcalcboard.create.boiler_passive").getString()
                    : ("Lv." + lvl);
            int w = lvl == 0 ? Math.max(44, font.width(label) + 8) : 32;
            boolean active = curLevel == lvl;
            drawPresetButton(graphics, font, label, btnX, startY, w, active, mouseX, mouseY);
            btnX += w + 4;
        }

        drawPresetButton(graphics, font, "-", btnX, startY, 20, false, mouseX, mouseY);
        btnX += 24;
        drawPresetButton(graphics, font, "+", btnX, startY, 20, false, mouseX, mouseY);
    }

    private void drawPresetButton(GuiGraphics graphics, Font font, String label, int btnX, int startY, int w, boolean active, int mouseX, int mouseY) {
        boolean hov = mouseX >= btnX && mouseX <= btnX + w && mouseY >= startY && mouseY <= startY + 16;
        graphics.fill(btnX, startY, btnX + w, startY + 16, active ? 0xFF5D3E1A : (hov ? 0xFF3D4558 : 0xFF282D3B));
        graphics.renderOutline(btnX, startY, w, 16, active ? 0xFFFFAA00 : 0xFF3F4658);
        graphics.drawCenteredString(font, label, btnX + w / 2, startY + 4, active ? 0xFFFFD28C : 0xFFB0B8C8);
    }

    private static void renderRpmPresetButtons(GuiGraphics graphics, Font font, CoreModelNode node, int startX, int startY, int mouseX, int mouseY, int[] presets) {
        int btnX = startX;
        for (int r : presets) {
            boolean active = node.getRpm() == r;
            boolean hov = mouseX >= btnX && mouseX <= btnX + 44 && mouseY >= startY && mouseY <= startY + 16;
            graphics.fill(btnX, startY, btnX + 44, startY + 16, active ? 0xFF5D3E1A : (hov ? 0xFF3D4558 : 0xFF282D3B));
            graphics.renderOutline(btnX, startY, 44, 16, active ? 0xFFFFAA00 : 0xFF3F4658);
            graphics.drawCenteredString(font, r + " RPM", btnX + 22, startY + 4, active ? 0xFFFFD28C : 0xFFB0B8C8);
            btnX += 48;
        }
    }

    @Override
    public boolean handleDialogHeaderClick(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                                           double mouseX, double mouseY, int button, EditBox parallelBox, ClientGuiScreen parent) {
        if (CompatCreate.isFanProcessingRecipe(node)) return false;
        if (com.gtceu.calcboard.CompatCreate.Properties.isCreateBoiler(node)) {
            return handleBoilerHeaderClick(node, x + 10, y + 44, mouseX, mouseY, parent);
        }
        if (com.gtceu.calcboard.CompatCreate.Properties.isWindmill(node)) {
            return handleWindmillHeaderClick(node, x + 10, y + 44, mouseX, mouseY, parent);
        }
        int[] presets = node.isGenerator() ? GENERATOR_RPM_PRESETS : MACHINE_RPM_PRESETS;
        return handleRpmButtonClick(node, x + 10, y + 44, mouseX, mouseY, presets, parent);
    }

    private boolean handleWindmillHeaderClick(CoreModelNode node, int startX, int startY, double mouseX, double mouseY, ClientGuiScreen parent) {
        int curSails = node.getProperties().get(com.gtceu.calcboard.CompatCreate.Properties.WINDMILL_SAILS);
        if (curSails <= 0) curSails = 8;
        int btnX = startX;

        for (int s : WINDMILL_SAIL_PRESETS) {
            int w = 48;
            if (mouseX >= btnX && mouseX <= btnX + w && mouseY >= startY && mouseY <= startY + 16) {
                com.gtceu.calcboard.CompatCreate.Properties.applyWindmillSails(node, s);
                if (parent != null) parent.markSummaryDirty();
                playClickSound();
                return true;
            }
            btnX += w + 4;
        }

        if (mouseX >= btnX && mouseX <= btnX + 24 && mouseY >= startY && mouseY <= startY + 16) {
            com.gtceu.calcboard.CompatCreate.Properties.applyWindmillSails(node, curSails - 8);
            if (parent != null) parent.markSummaryDirty();
            playClickSound();
            return true;
        }
        btnX += 28;

        if (mouseX >= btnX && mouseX <= btnX + 24 && mouseY >= startY && mouseY <= startY + 16) {
            com.gtceu.calcboard.CompatCreate.Properties.applyWindmillSails(node, curSails + 8);
            if (parent != null) parent.markSummaryDirty();
            playClickSound();
            return true;
        }
        return false;
    }

    private boolean handleBoilerHeaderClick(CoreModelNode node, int startX, int startY, double mouseX, double mouseY, ClientGuiScreen parent) {
        int btnX = startX;
        for (int lvl : BOILER_LEVEL_PRESETS) {
            int w = lvl == 0 ? 44 : 32;
            if (mouseX >= btnX && mouseX <= btnX + w && mouseY >= startY && mouseY <= startY + 16) {
                com.gtceu.calcboard.CompatCreate.Properties.applyBoilerLevel(node, lvl);
                if (parent != null) parent.markSummaryDirty();
                playClickSound();
                return true;
            }
            btnX += w + 4;
        }
        if (mouseX >= btnX && mouseX <= btnX + 20 && mouseY >= startY && mouseY <= startY + 16) {
            com.gtceu.calcboard.CompatCreate.Properties.cycleBoilerLevel(node, -1);
            if (parent != null) parent.markSummaryDirty();
            playClickSound();
            return true;
        }
        btnX += 24;
        if (mouseX >= btnX && mouseX <= btnX + 20 && mouseY >= startY && mouseY <= startY + 16) {
            com.gtceu.calcboard.CompatCreate.Properties.cycleBoilerLevel(node, 1);
            if (parent != null) parent.markSummaryDirty();
            playClickSound();
            return true;
        }
        return false;
    }

    private static boolean handleRpmButtonClick(CoreModelNode node, int startX, int startY, double mouseX, double mouseY, int[] presets, ClientGuiScreen parent) {
        int btnX = startX;
        for (int r : presets) {
            if (mouseX >= btnX && mouseX <= btnX + 44 && mouseY >= startY && mouseY <= startY + 16) {
                node.setRpm(r);
                if (parent != null) parent.markSummaryDirty();
                playClickSound();
                return true;
            }
            btnX += 48;
        }
        return false;
    }

    /**
     * Client GUI view component for configuring Create Steam Boiler physical parameters (ADR-036).
     */
    @OnlyIn(Dist.CLIENT)
    public static class BoilerView {

        private final ClientDialogMachine dialog;

        private static final int[] SIZE_PRESETS = {4, 16, 36, 72};
        private static final int[] HEAT_PRESETS = {0, 1, 4, 9, 18};

        public BoilerView(ClientDialogMachine dialog) {
            this.dialog = dialog;
        }

        public void render(GuiGraphics graphics, Font font, CoreModelNode node, int startX, int startY, int width, int height, int mouseX, int mouseY) {
            renderHeaderSummary(graphics, font, node, startX, startY, width, mouseX, mouseY);
            renderSizeControlRow(graphics, font, node, startX, startY + 38, width, mouseX, mouseY);
            renderHeatControlRow(graphics, font, node, startX, startY + 68, width, mouseX, mouseY);
            renderWaterControlRow(graphics, font, node, startX, startY + 98, width, mouseX, mouseY);
            renderQuickAddonRow(graphics, font, node, startX, startY + 128, width, mouseX, mouseY);
        }

        private void renderHeaderSummary(GuiGraphics graphics, Font font, CoreModelNode node, int x, int y, int w, int mx, int my) {
            int size = node.getProperties().get(CompatCreate.Properties.BOILER_SIZE_BLOCKS);
            int heat = node.getProperties().get(CompatCreate.Properties.BOILER_HEAT_LEVEL);
            int water = node.getProperties().get(CompatCreate.Properties.BOILER_WATER_MB_TICK);
            int eff = CompatCreate.Properties.calculateEffectiveLevel(size, heat, water);
            CompatCreate.Properties.BoilerBottleneck bottleneck = CompatCreate.Properties.getBottleneck(size, heat, water);

            graphics.fill(x, y, x + w, y + 34, 0xFF14161E);
            graphics.renderOutline(x, y, w, 34, 0xFF2D3342);

            String title = formatSummaryTitle(eff, node.getBaseEUt(), bottleneck);
            graphics.drawString(font, title, x + 6, y + 5, 0xFFFFFFFF, false);

            int barW = (w - 24) / 3;
            renderMiniStatusBar(graphics, font, "Size", size, 72, x + 6, y + 17, barW, 0xFF44AAFF);
            renderMiniStatusBar(graphics, font, "Heat", heat, 18, x + 10 + barW, y + 17, barW, 0xFFFF8822);
            renderMiniStatusBar(graphics, font, "Water", water, 180, x + 14 + barW * 2, y + 17, barW, 0xFF55DDFF);
        }

        private String formatSummaryTitle(int eff, double su, CompatCreate.Properties.BoilerBottleneck bn) {
            if (eff < 0) {
                return "§c♨ " + Component.translatable("gui.gtcalcboard.create.boiler_inactive").getString();
            }
            String levelStr = eff == 0
                    ? Component.translatable("gui.gtcalcboard.create.boiler_passive").getString()
                    : Component.translatable("gui.gtcalcboard.create.boiler_level", eff).getString();
            String bnStr = switch (bn) {
                case SIZE -> " §e⚠ " + Component.translatable("gui.gtcalcboard.create.boiler_bn_size").getString();
                case WATER -> " §9⚠ " + Component.translatable("gui.gtcalcboard.create.boiler_bn_water").getString();
                case HEAT -> " §6⚠ " + Component.translatable("gui.gtcalcboard.create.boiler_bn_heat").getString();
                case NONE, INACTIVE -> " §a✔ " + Component.translatable("gui.gtcalcboard.create.boiler_bn_balanced").getString();
            };
            return String.format(Locale.ROOT, "§6♨ %s §7(+%,.0f SU) |%s", levelStr, su, bnStr);
        }

        private void renderMiniStatusBar(GuiGraphics graphics, Font font, String label, int current, int max, int bx, int by, int bw, int color) {
            graphics.fill(bx, by, bx + bw, by + 12, 0xFF1C202B);
            graphics.renderOutline(bx, by, bw, 12, 0xFF353C4D);
            int fillW = Math.max(0, Math.min(bw - 2, (bw - 2) * current / max));
            if (fillW > 0) {
                graphics.fill(bx + 1, by + 1, bx + 1 + fillW, by + 11, color | 0x88000000);
            }
            String text = String.format(Locale.ROOT, "%s: %d/%d", label, current, max);
            graphics.drawCenteredString(font, text, bx + bw / 2, by + 2, 0xFFE0E6F0);
        }

        private void renderSizeControlRow(GuiGraphics graphics, Font font, CoreModelNode node, int x, int y, int w, int mx, int my) {
            int size = node.getProperties().get(CompatCreate.Properties.BOILER_SIZE_BLOCKS);
            int cap = CompatCreate.Properties.getSizeLevel(size);

            graphics.fill(x, y, x + w, y + 26, 0xFF181B24);
            graphics.renderOutline(x, y, w, 26, 0xFF2D3342);

            String label = String.format(Locale.ROOT, "§b📦 %s: §f%d §7(Lv.%d Cap)",
                    Component.translatable("gui.gtcalcboard.create.boiler_size").getString(), size, cap);
            graphics.drawString(font, label, x + 6, y + 9, 0xFFFFFFFF, false);

            int bx = x + w - 176;
            renderButton(graphics, font, "-", bx, y + 5, 18, 16, mx, my, false);
            bx += 22;
            renderButton(graphics, font, "+", bx, y + 5, 18, 16, mx, my, false);
            bx += 22;

            for (int p : SIZE_PRESETS) {
                boolean active = size == p;
                renderButton(graphics, font, String.valueOf(p), bx, y + 5, 30, 16, mx, my, active);
                bx += 34;
            }
        }

        private void renderHeatControlRow(GuiGraphics graphics, Font font, CoreModelNode node, int x, int y, int w, int mx, int my) {
            int heat = node.getProperties().get(CompatCreate.Properties.BOILER_HEAT_LEVEL);
            String heatName = heat == 0
                    ? Component.translatable("gui.gtcalcboard.create.boiler_passive").getString()
                    : Component.translatable("gui.gtcalcboard.create.boiler_level", heat).getString();

            graphics.fill(x, y, x + w, y + 26, 0xFF181B24);
            graphics.renderOutline(x, y, w, 26, 0xFF2D3342);

            String label = String.format(Locale.ROOT, "§6♨ %s: §f%s",
                    Component.translatable("gui.gtcalcboard.create.boiler_heat").getString(), heatName);
            graphics.drawString(font, label, x + 6, y + 9, 0xFFFFFFFF, false);

            int bx = x + w - 212;
            renderButton(graphics, font, "-", bx, y + 5, 18, 16, mx, my, false);
            bx += 22;
            renderButton(graphics, font, "+", bx, y + 5, 18, 16, mx, my, false);
            bx += 22;

            for (int p : HEAT_PRESETS) {
                String pLabel = p == 0 ? "Pass" : ("Lv." + p);
                int pw = p == 0 ? 36 : 30;
                boolean active = heat == p;
                renderButton(graphics, font, pLabel, bx, y + 5, pw, 16, mx, my, active);
                bx += pw + 4;
            }
        }

        private void renderWaterControlRow(GuiGraphics graphics, Font font, CoreModelNode node, int x, int y, int w, int mx, int my) {
            int water = node.getProperties().get(CompatCreate.Properties.BOILER_WATER_MB_TICK);
            double flowSec = water * 20.0;

            graphics.fill(x, y, x + w, y + 26, 0xFF181B24);
            graphics.renderOutline(x, y, w, 26, 0xFF2D3342);

            String label = String.format(Locale.ROOT, "§3💧 %s: §f%d mB/t §7(%,.0f/s)",
                    Component.translatable("gui.gtcalcboard.create.boiler_water_supply").getString(), water, flowSec);
            graphics.drawString(font, label, x + 6, y + 9, 0xFFFFFFFF, false);

            String matchLabel = Component.translatable("gui.gtcalcboard.create.boiler_auto_match").getString();
            int matchW = Math.max(50, font.width(matchLabel) + 8);
            int bx = x + w - (48 + matchW);

            renderButton(graphics, font, "-", bx, y + 5, 18, 16, mx, my, false);
            bx += 22;
            renderButton(graphics, font, "+", bx, y + 5, 18, 16, mx, my, false);
            bx += 22;
            renderButton(graphics, font, matchLabel, bx, y + 5, matchW, 16, mx, my, false);
        }

        private void renderQuickAddonRow(GuiGraphics graphics, Font font, CoreModelNode node, int x, int y, int w, int mx, int my) {
            long heatedBurners = node.getAddons().stream().filter(a -> a instanceof CompatCreate.HeaterAddon h && !h.isSuperheated()).count();
            long superheatedBurners = node.getAddons().stream().filter(a -> a instanceof CompatCreate.HeaterAddon h && h.isSuperheated()).count();
            long totalBurners = heatedBurners + superheatedBurners;

            graphics.fill(x, y, x + w, y + 26, 0xFF161922);
            graphics.renderOutline(x, y, w, 26, 0xFF2D3342);

            String countLabel = String.format(Locale.ROOT, "§e✦ %s: §f%d/9 §7(🔥%d / ⚡%d)",
                    Component.translatable("gui.gtcalcboard.create.boiler_burners").getString(), totalBurners, heatedBurners, superheatedBurners);
            graphics.drawString(font, countLabel, x + 6, y + 9, 0xFFFFFFFF, false);

            int bx = x + w - 212;
            boolean canAdd = totalBurners < 9;
            renderButton(graphics, font, "+ Heated", bx, y + 5, 54, 16, mx, my, false, canAdd);
            bx += 58;
            renderButton(graphics, font, "+ Super", bx, y + 5, 52, 16, mx, my, false, canAdd);
            bx += 56;
            renderButton(graphics, font, "- 1", bx, y + 5, 26, 16, mx, my, false, totalBurners > 0);
            bx += 30;
            renderButton(graphics, font, "Clr", bx, y + 5, 26, 16, mx, my, false, totalBurners > 0);
        }

        private void renderButton(GuiGraphics graphics, Font font, String text, int bx, int by, int bw, int bh, int mx, int my, boolean active) {
            renderButton(graphics, font, text, bx, by, bw, bh, mx, my, active, true);
        }

        private void renderButton(GuiGraphics graphics, Font font, String text, int bx, int by, int bw, int bh, int mx, int my, boolean active, boolean enabled) {
            boolean hover = enabled && mx >= bx && mx <= bx + bw && my >= by && my <= by + bh;
            int bg = !enabled ? 0xFF1A1C24 : (active ? 0xFF5D3E1A : (hover ? 0xFF3D4558 : 0xFF282D3B));
            int border = !enabled ? 0xFF2A2D3A : (active ? 0xFFFFAA00 : (hover ? 0xFF65728F : 0xFF3F4658));
            int txtColor = !enabled ? 0xFF555A6A : (active ? 0xFFFFD28C : (hover ? 0xFFFFFFFF : 0xFFB0B8C8));

            graphics.fill(bx, by, bx + bw, by + bh, bg);
            graphics.renderOutline(bx, by, bw, bh, border);
            graphics.drawCenteredString(font, text, bx + bw / 2, by + (bh - 8) / 2, txtColor);
        }

        public boolean mouseClicked(CoreModelNode node, int startX, int startY, int width, int height, double mouseX, double mouseY, int button, ClientGuiScreen parent) {
            if (mouseY >= startY + 38 && mouseY <= startY + 64) {
                return handleSizeRowClick(node, startX, startY + 38, width, mouseX, mouseY, parent);
            }
            if (mouseY >= startY + 68 && mouseY <= startY + 94) {
                return handleHeatRowClick(node, startX, startY + 68, width, mouseX, mouseY, parent);
            }
            if (mouseY >= startY + 98 && mouseY <= startY + 124) {
                return handleWaterRowClick(node, startX, startY + 98, width, mouseX, mouseY, parent);
            }
            if (mouseY >= startY + 128 && mouseY <= startY + 154) {
                return handleQuickAddonRowClick(node, startX, startY + 128, width, mouseX, mouseY, parent);
            }
            return false;
        }

        private boolean handleSizeRowClick(CoreModelNode node, int x, int y, int w, double mx, double my, ClientGuiScreen parent) {
            int cur = node.getProperties().get(CompatCreate.Properties.BOILER_SIZE_BLOCKS);
            int bx = x + w - 176;

            if (isInside(mx, my, bx, y + 5, 18, 16)) {
                CompatCreate.Properties.setBoilerSize(node, cur - 4);
                triggerUpdate(parent);
                return true;
            }
            bx += 22;
            if (isInside(mx, my, bx, y + 5, 18, 16)) {
                CompatCreate.Properties.setBoilerSize(node, cur + 4);
                triggerUpdate(parent);
                return true;
            }
            bx += 22;

            for (int p : SIZE_PRESETS) {
                if (isInside(mx, my, bx, y + 5, 30, 16)) {
                    CompatCreate.Properties.setBoilerSize(node, p);
                    triggerUpdate(parent);
                    return true;
                }
                bx += 34;
            }
            return false;
        }

        private boolean handleHeatRowClick(CoreModelNode node, int x, int y, int w, double mx, double my, ClientGuiScreen parent) {
            int cur = node.getProperties().get(CompatCreate.Properties.BOILER_HEAT_LEVEL);
            int bx = x + w - 212;

            if (isInside(mx, my, bx, y + 5, 18, 16)) {
                CompatCreate.Properties.setBoilerHeat(node, cur - 1);
                triggerUpdate(parent);
                return true;
            }
            bx += 22;
            if (isInside(mx, my, bx, y + 5, 18, 16)) {
                CompatCreate.Properties.setBoilerHeat(node, cur + 1);
                triggerUpdate(parent);
                return true;
            }
            bx += 22;

            for (int p : HEAT_PRESETS) {
                int pw = p == 0 ? 36 : 30;
                if (isInside(mx, my, bx, y + 5, pw, 16)) {
                    CompatCreate.Properties.setBoilerHeat(node, p);
                    triggerUpdate(parent);
                    return true;
                }
                bx += pw + 4;
            }
            return false;
        }

        private boolean handleWaterRowClick(CoreModelNode node, int x, int y, int w, double mx, double my, ClientGuiScreen parent) {
            int cur = node.getProperties().get(CompatCreate.Properties.BOILER_WATER_MB_TICK);
            int matchW = Math.max(50, Minecraft.getInstance().font.width(Component.translatable("gui.gtcalcboard.create.boiler_auto_match").getString()) + 8);
            int bx = x + w - (48 + matchW);

            if (isInside(mx, my, bx, y + 5, 18, 16)) {
                CompatCreate.Properties.setBoilerWater(node, cur - 10);
                triggerUpdate(parent);
                return true;
            }
            bx += 22;
            if (isInside(mx, my, bx, y + 5, 18, 16)) {
                CompatCreate.Properties.setBoilerWater(node, cur + 10);
                triggerUpdate(parent);
                return true;
            }
            bx += 22;

            if (isInside(mx, my, bx, y + 5, matchW, 16)) {
                int sizeLvl = CompatCreate.Properties.getSizeLevel(node.getProperties().get(CompatCreate.Properties.BOILER_SIZE_BLOCKS));
                int heatLvl = node.getProperties().get(CompatCreate.Properties.BOILER_HEAT_LEVEL);
                int targetLvl = Math.max(1, Math.min(sizeLvl, heatLvl > 0 ? heatLvl : 1));
                CompatCreate.Properties.setBoilerWater(node, targetLvl * 10);
                triggerUpdate(parent);
                return true;
            }
            return false;
        }

        private boolean handleQuickAddonRowClick(CoreModelNode node, int x, int y, int w, double mx, double my, ClientGuiScreen parent) {
            CompatCreate adapter = (CompatCreate) CoreMods.getAdapterForNode(node);
            if (adapter == null) return false;

            int bx = x + w - 212;
            if (isInside(mx, my, bx, y + 5, 54, 16)) {
                CoreCatalogAddon heater = new CompatCreate.HeaterAddon("create:blaze_burner_heated", "gui.gtcalcboard.addon.create_heater", "gui.gtcalcboard.addon.create_heater_desc", ResourceLocation.tryParse("create:blaze_burner"), 1);
                if (adapter.canInstallAddon(node, heater)) {
                    adapter.onAddonInstalled(node, heater);
                    triggerUpdate(parent);
                    return true;
                }
            }
            bx += 58;
            if (isInside(mx, my, bx, y + 5, 52, 16)) {
                CoreCatalogAddon superheated = new CompatCreate.HeaterAddon("create:blaze_burner_superheated", "gui.gtcalcboard.addon.create_superheated_heater", "gui.gtcalcboard.addon.create_superheated_heater_desc", ResourceLocation.tryParse("create:blaze_burner"), 2);
                if (adapter.canInstallAddon(node, superheated)) {
                    adapter.onAddonInstalled(node, superheated);
                    triggerUpdate(parent);
                    return true;
                }
            }
            bx += 56;
            if (isInside(mx, my, bx, y + 5, 26, 16) && !node.getAddons().isEmpty()) {
                CoreCatalogAddon removed = node.getAddons().remove(node.getAddons().size() - 1);
                adapter.onAddonRemoved(node, removed);
                triggerUpdate(parent);
                return true;
            }
            bx += 30;
            if (isInside(mx, my, bx, y + 5, 26, 16) && !node.getAddons().isEmpty()) {
                node.getAddons().clear();
                CompatCreate.Properties.setBoilerHeat(node, 0);
                triggerUpdate(parent);
                return true;
            }
            return false;
        }

        private static boolean isInside(double mx, double my, int x, int y, int w, int h) {
            return mx >= x && mx <= x + w && my >= y && my <= y + h;
        }

        private void triggerUpdate(ClientGuiScreen parent) {
            if (parent != null) {
                parent.markSummaryDirty();
            }
            dialog.invalidateFilteredCatalog();
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.2F)
            );
        }
    }
}
