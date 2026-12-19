package com.gtceu.calcboard;

import static com.gtceu.calcboard.CompatGregtechGui.*;

import com.gtceu.calcboard.CompatStarTech.HellForge;
import com.gtceu.calcboard.CompatStarTech.HellForge.HeatingFluid;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Header of the Star Technology Hellforge: controller row (shared with the coil header) and a row of heating fluids.
 */
@OnlyIn(Dist.CLIENT)
public final class CompatStarTechGui {

    private CompatStarTechGui() {}

    static void renderHellForgeHeader(ClientDialogMachine dialog, GuiGraphics g, Font font, CoreModelNode node,
                                      int x, int y, int dialogW, int mouseX, int mouseY, DialogState state) {
        HellForge.ensureDefaultHeat(node);
        g.drawString(font, "§6🔥 " + tr("gui.gtcalcboard.config.multiblock_controller_title") + " & " + tr("gui.gtcalcboard.hellforge.crucible_heat"), x + 10, y + 28, 0xFFFFFFFF, false);
        drawRight(g, font, String.format(Locale.ROOT, "§7⚡ %dx Par (§6🔥 %dx§7)", node.getTotalParallel(), HellForge.computeInfernalParallel(node)), x + dialogW - 10, y + 28);

        ResourceLocation hc = drawControllerRow(g, font, node, x, y, dialogW, mouseX, mouseY, state);

        int curTemp = HellForge.getOperatingTemperature(node);
        int reqTemp = HellForge.getRequiredTemperature(node);
        List<HeatingFluid> fluids = HellForge.getAllHeatingFluids();
        List<String> labels = fluids.stream().map(HeatingFluid::getShortChipLabel).toList();
        int hf = drawChips(g, font, state, 2, x, y, dialogW - 20, crossOut(labels, i -> ok(fluids.get(i), reqTemp)), widths(font, labels, 58, 14), mouseX, mouseY,
                (i, hov) -> chipColors(fluids.get(i).maxTempMK() == curTemp, hov, ok(fluids.get(i), reqTemp), new int[]{0xFF3A2416, 0xFFFF8833, 0xFFFFAA44}));
        drawArrows(g, font, state, 2, x, y, dialogW - 20);

        if (hc != null) {
            dialog.setDeferredTooltip(controllerTooltip(node, hc, null));
        } else if (hf >= 0) {
            HeatingFluid fluid = fluids.get(hf);
            List<Component> tt = new ArrayList<>();
            tt.add(lit("§6" + fluid.formulaSymbol() + " " + fluid.getDisplayName()));
            tt.add(lit("§7").append(Component.translatable("gui.gtcalcboard.hellforge.fluid_max_temp", String.format(Locale.ROOT, "§e%,d", fluid.maxTempMK()), fluid.heatPerBucketMK())));
            if (reqTemp > 0 && !ok(fluid, reqTemp)) {
                tt.add(lit("§c❌ ").append(Component.translatable("gui.gtcalcboard.node_warning.hellforge_temp_deficit", fluid.maxTempMK(), reqTemp)));
            } else if (reqTemp > 0) {
                tt.add(lit("§a⚡ ").append(Component.translatable("gui.gtcalcboard.hellforge.infernal_parallel_tooltip",
                        HellForge.computeInfernalParallelForTemp(reqTemp, fluid.maxTempMK()), HellForge.computeExcessTiers(reqTemp, fluid.maxTempMK()))));
            }
            tt.add(fluid.maxTempMK() == curTemp ? lit("§a✔ ").append(Component.translatable("gui.gtcalcboard.hellforge.active_fluid"))
                    : lit("§7").append(Component.translatable("gui.gtcalcboard.action.click_to_select")));
            dialog.setDeferredTooltip(tt);
        }
    }

    private static boolean ok(HeatingFluid fluid, int reqTemp) {
        return reqTemp <= 0 || fluid.maxTempMK() >= reqTemp;
    }

    static boolean selectHellForgeFluid(CoreModelNode node, int x, double vMouseX, ClientGuiScreen parent) {
        List<HeatingFluid> fluids = HellForge.getAllHeatingFluids();
        int i = chipAt(widths(Minecraft.getInstance().font, fluids.stream().map(HeatingFluid::getShortChipLabel).toList(), 58, 14), x, vMouseX);
        if (i < 0) return false;
        HellForge.setOperatingTemperature(node, fluids.get(i).maxTempMK());
        parent.markSummaryDirty();
        playClick();
        return true;
    }
}
