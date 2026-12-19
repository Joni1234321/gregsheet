package com.gtceu.calcboard;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.Locale;

/** Create: New Age machines in the Details panel: RPM presets and, on generators, the magnet count. */
@OnlyIn(Dist.CLIENT)
public class CompatNewAgeGui implements CompatGui.Handler {

    private static final int[] RPM_PRESETS = {16, 32, 64, 128, 256};

    @Override
    public String getModId() {
        return "create_new_age";
    }

    @Override
    public void renderDialogHeader(ClientDialogMachine dialog, GuiGraphics graphics, Font font, CoreModelNode node,
                                   int x, int y, int dialogW, int mouseX, int mouseY, float partialTicks,
                                   EditBox parallelBox, ClientGuiScreen parent) {
        String title;
        if (node.isGenerator()) {
            long magnetCount = node.getAddons().stream().filter(CompatNewAge::isMagnet).count();
            title = String.format(Locale.ROOT, "§6⚡ %s: §e%d/12 §7- Total Force: §e%d",
                    Component.translatable("gui.gtcalcboard.addon_cat.magnet").getString(), magnetCount, CompatNewAge.calculateTotalMagnetStrength(node));
        } else {
            title = "§6⚡ Motor Speed: §e" + node.getRpm() + " RPM";
        }
        graphics.drawString(font, title, x + 10, y + 30, 0xFFFFFFFF, false);

        int btnX = x + 10;
        for (int r : RPM_PRESETS) {
            CompatCreateGui.drawPreset(graphics, font, r + " RPM", btnX, y + 44, 44, node.getRpm() == r, mouseX, mouseY);
            btnX += 48;
        }

        if (node.isGenerator()) {
            int clearX = x + dialogW - 108;
            boolean clearHov = mouseX >= clearX && mouseX <= clearX + 100 && mouseY >= y + 44 && mouseY <= y + 60;
            graphics.fill(clearX, y + 44, clearX + 100, y + 60, clearHov ? 0xFF882222 : 0xFF442222);
            graphics.renderOutline(clearX, y + 44, 100, 16, clearHov ? 0xFFFF5555 : 0xFF552222);
            graphics.drawCenteredString(font, "✕ Clear Magnets", clearX + 50, y + 48, 0xFFFFFFFF);
        }
    }

    @Override
    public boolean handleDialogHeaderClick(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                                           double mouseX, double mouseY, int button, EditBox parallelBox, ClientGuiScreen parent) {
        if (mouseY < y + 44 || mouseY > y + 60) return false;
        int btnX = x + 10;
        for (int r : RPM_PRESETS) {
            if (mouseX >= btnX && mouseX <= btnX + 44) {
                node.setRpm(r);
                return changed(parent);
            }
            btnX += 48;
        }
        int clearX = x + dialogW - 108;
        if (node.isGenerator() && mouseX >= clearX && mouseX <= clearX + 100) {
            node.getAddons().removeIf(CompatNewAge::isMagnet);
            return changed(parent);
        }
        return false;
    }

    private static boolean changed(ClientGuiScreen parent) {
        if (parent != null) parent.markSummaryDirty();
        CompatCreateGui.playClickSound(1.0F);
        return true;
    }
}
