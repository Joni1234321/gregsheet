package com.gtceu.calcboard;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * Thermal machines in the Details panel: a note for single blocks (with the augment scale), or a parallel box
 * with quick buttons. Systeams machines show the same.
 */
@OnlyIn(Dist.CLIENT)
public class CompatThermalGui implements CompatGui.Handler {

    private static final int[] QUICK_PARALLELS = {1, 4, 16, 64, 256};

    @Override
    public String getModId() {
        return "thermal";
    }

    @Override
    public void renderDialogHeader(ClientDialogMachine dialog, GuiGraphics graphics, Font font, CoreModelNode node,
                                   int x, int y, int dialogW, int mouseX, int mouseY, float partialTicks,
                                   EditBox parallelBox, ClientGuiScreen parent) {
        if (!node.isMultiblock()) {
            int scale = node.getCombinedParallelMultiplier();
            String scaleInfo = scale > 1 ? " §7(§d⚡ " + scale + "x Scale§7)" : "";
            graphics.drawString(font, "§b" + Component.translatable("gui.gtcalcboard.config.singleblock_parallel_fixed").getString() + scaleInfo, x + 10, y + 32, 0xFFFFFFFF, false);
            graphics.drawString(font, "§8" + Component.translatable("gui.gtcalcboard.config.singleblock_parallel_desc").getString(), x + 10, y + 48, 0xFF888888, false);
            return;
        }
        int curPar = node.getParallel();
        String parLabel = "§b" + Component.translatable("gui.gtcalcboard.config.base_parallel", String.valueOf(curPar)).getString()
                + " §7(" + Component.translatable("gui.gtcalcboard.config.total_effective", String.valueOf(node.getTotalParallel())).getString() + "§7)";
        graphics.drawString(font, parLabel, x + 10, y + 30, 0xFFFFFFFF, false);

        if (parallelBox != null) {
            parallelBox.setX(x + 10);
            parallelBox.setY(y + 44);
            parallelBox.render(graphics, mouseX, mouseY, partialTicks);
        }

        int btnX = x + 64;
        for (int qp : QUICK_PARALLELS) {
            boolean active = curPar == qp;
            boolean hov = mouseX >= btnX && mouseX <= btnX + 34 && mouseY >= y + 44 && mouseY <= y + 60;
            graphics.fill(btnX, y + 44, btnX + 34, y + 60, active ? 0xFF285078 : (hov ? 0xFF3D4558 : 0xFF282D3B));
            graphics.renderOutline(btnX, y + 44, 34, 16, active ? 0xFF589CFF : 0xFF3F4658);
            graphics.drawCenteredString(font, qp + "x", btnX + 17, y + 48, active ? 0xFF58D3FF : 0xFFB0B8C8);
            btnX += 38;
        }
    }

    @Override
    public boolean handleDialogHeaderClick(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                                           double mouseX, double mouseY, int button, EditBox parallelBox, ClientGuiScreen parent) {
        if (!node.isMultiblock()) return false;
        int btnX = x + 64;
        for (int qp : QUICK_PARALLELS) {
            if (mouseX >= btnX && mouseX <= btnX + 34 && mouseY >= y + 44 && mouseY <= y + 60) {
                node.setParallel(qp);
                if (parallelBox != null) parallelBox.setValue(String.valueOf(qp));
                if (parent != null) parent.markSummaryDirty();
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F));
                return true;
            }
            btnX += 38;
        }
        return false;
    }
}
