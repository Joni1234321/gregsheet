package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Items;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * GTCEu implementation of {@link com.gtceu.calcboard.CompatGui.Handler}.
 * Acts as a slim orchestrating facade delegating card controls to {@link NodeCard},
 * dialog header rendering to {@link HeaderRenderer}, and dialog interactions
 * to {@link CompatGregtechGuiHeader}.
 */
@OnlyIn(Dist.CLIENT)
public class CompatGregtechGui extends CompatGui.Generic {

    private final DialogState dialogState = new DialogState();
    private final NodeCard cardHandler = new NodeCard(new CompatGui.Generic());
    private final HeaderRenderer headerRenderer = new HeaderRenderer(dialogState);
    private final CompatGregtechGuiHeader headerHandler = new CompatGregtechGuiHeader(dialogState);

    public static void resetControllerScroll() {
        DialogState.resetControllerScroll();
    }

    @Override
    public String getModId() {
        return "gtceu";
    }

    @Override
    public void populateRow2Buttons(ClientGuiCard widget, Font font, CoreModelNode node, int cardW, boolean isOperational, java.util.List<com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button> buttons) {
        cardHandler.populateRow2Buttons(widget, font, node, cardW, isOperational, buttons);
    }

    @Override
    public void renderCardControls(GuiGraphics graphics, Font font, CoreModelNode node,
                                   int x, int row2Y, int cardW, int mouseX, int mouseY, boolean isGlowing) {
        cardHandler.renderCardControls(graphics, font, node, x, row2Y, cardW, mouseX, mouseY, isGlowing);
    }

    @Override
    public void renderCardControls(ClientGuiCard widget, GuiGraphics graphics, Font font, CoreModelNode node,
                                   int x, int row2Y, int cardW, int mouseX, int mouseY, boolean isGlowing) {
        cardHandler.renderCardControls(widget, graphics, font, node, x, row2Y, cardW, mouseX, mouseY, isGlowing);
    }

    @Override
    public boolean isTierOrSpeedControlHovered(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY) {
        return cardHandler.isTierOrSpeedControlHovered(widget, node, mouseX, mouseY);
    }

    @Override
    public boolean handleControlClick(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY, int button) {
        return cardHandler.handleControlClick(widget, node, mouseX, mouseY, button);
    }

    @Override
    public boolean isSecondaryControlHovered(CoreModelNode node, double mouseX, double mouseY) {
        return cardHandler.isSecondaryControlHovered(node, mouseX, mouseY);
    }

    @Override
    public boolean isSecondaryControlHovered(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY) {
        return cardHandler.isSecondaryControlHovered(widget, node, mouseX, mouseY);
    }

    @Override
    public boolean isMachineConfigHovered(CoreModelNode node, double mouseX, double mouseY) {
        return cardHandler.isMachineConfigHovered(node, mouseX, mouseY);
    }

    @Override
    public boolean isMachineConfigHovered(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY) {
        return cardHandler.isMachineConfigHovered(widget, node, mouseX, mouseY);
    }

    @Override
    public void renderDialogHeader(ClientDialogMachine dialog, GuiGraphics graphics, Font font, CoreModelNode node,
                                   int x, int y, int dialogW, int mouseX, int mouseY, float partialTicks,
                                   EditBox parallelBox, ClientGuiScreen parent) {
        headerRenderer.renderDialogHeader(dialog, graphics, font, node, x, y, dialogW, mouseX, mouseY, partialTicks, parallelBox, parent);
    }

    @Override
    public boolean handleDialogHeaderClick(ClientDialogMachine dialog, CoreModelNode node,
                                           int x, int y, int dialogW, double mouseX, double mouseY, int button,
                                           EditBox parallelBox, ClientGuiScreen parent) {
        return headerHandler.handleDialogHeaderClick(dialog, node, x, y, dialogW, mouseX, mouseY, button, parallelBox, parent);
    }

    @Override
    public boolean handleDialogHeaderDrag(ClientDialogMachine dialog, CoreModelNode node,
                                          int x, int y, int dialogW, double mouseX, double mouseY, int button,
                                          double dragX, double dragY) {
        return headerHandler.handleDialogHeaderDrag(dialog, node, x, y, dialogW, mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean handleDialogHeaderRelease(ClientDialogMachine dialog, CoreModelNode node,
                                             int x, int y, int dialogW, double mouseX, double mouseY, int button,
                                             EditBox parallelBox, ClientGuiScreen parent) {
        return headerHandler.handleDialogHeaderRelease(dialog, node, x, y, dialogW, mouseX, mouseY, button, parallelBox, parent);
    }

    @Override
    public boolean handleDialogHeaderScroll(ClientDialogMachine dialog, CoreModelNode node,
                                            int x, int y, int dialogW, double mouseX, double mouseY, double delta) {
        return headerHandler.handleDialogHeaderScroll(dialog, node, x, y, dialogW, mouseX, mouseY, delta);
    }

    /**
     * Dedicated header renderer for GTCEu heating coil and fusion reflector multiblock machines.
     */
    @OnlyIn(Dist.CLIENT)
    public static final class CoilFusionHeader {

        private CoilFusionHeader() {}

        public static void renderFusionReflectorHeader(
                ClientDialogMachine dialog, GuiGraphics graphics, Font font, CoreModelNode node,
                int x, int y, int dialogW, int mouseX, int mouseY, DialogState state) {
            List<ResourceLocation> mbWorkstations = CoreMods.getAdapterForNode(node).getMultiblockWorkstations(node);
            if (mbWorkstations.isEmpty() && node.getMachineIcon() != null) {
                mbWorkstations = List.of(node.getMachineIcon());
            }

            int totalCount = mbWorkstations.size();
            int curReflectorTier = node.getInstalledReflectorTier();
            int reqReflectorTier = node.getProperties().get(CompatGregtech.Properties.REQUIRED_REFLECTOR_TIER);
            long reqStartEU = node.getProperties().get(CompatGregtech.Properties.FUSION_START_EU);
            CoreModelTypes.Voltage minTier = node.getMinFusionVoltageTier();

            String mbHeader = "§b⚛ " + Component.translatable("gui.gtcalcboard.config.multiblock_controller_title").getString() + " & " + Component.translatable("gui.gtcalcboard.config.reflector_tier_title").getString();
            graphics.drawString(font, mbHeader, x + 10, y + 28, 0xFFFFFFFF, false);

            String parSummary = (reqStartEU > 0) ? ("§e⚡ " + ClientGuiFormat.formatCompactNumber(reqStartEU) + " EU Start") : ("§7⚡ " + node.getTotalParallel() + "x Par");
            int parSummaryW = font.width(parSummary);
            graphics.drawString(font, parSummary, x + dialogW - 10 - parSummaryW, y + 28, 0xFFFFFFFF, false);

            int controllersAreaW = dialogW - 20;
            List<Integer> ctrlWidths = new ArrayList<>();
            int totalCtrlW = 0;
            for (ResourceLocation ws : mbWorkstations) {
                String label = HardwareStatus.getMultiblockShortLabel(ws);
                int w = Math.max(68, font.width(label) + 12);
                ctrlWidths.add(w);
                totalCtrlW += w + 3;
            }
            if (!ctrlWidths.isEmpty()) totalCtrlW -= 3;

            state.setMaxHeaderRow1ScrollX(Math.max(0, totalCtrlW - controllersAreaW));
            state.setHeaderRow1ScrollX(Math.max(0, Math.min(state.getMaxHeaderRow1ScrollX(), state.getHeaderRow1ScrollX())));

            ResourceLocation hoveredController = null;
            boolean hoveredControllerLocked = false;
            String hoveredControllerReq = "";

            ClientGui.Scissor.enableScissor(graphics, x + 10, y + 36, x + 10 + controllersAreaW, y + 51);
            graphics.pose().pushPose();
            graphics.pose().translate((float) -state.getHeaderRow1ScrollX(), 0, 0);

            int curX = x + 10;
            for (int i = 0; i < totalCount; i++) {
                ResourceLocation mbWs = mbWorkstations.get(i);
                int w = ctrlWidths.get(i);
                boolean isSelected = mbWs.equals(node.getMachineIcon());
                double vMouseX = mouseX + state.getHeaderRow1ScrollX();
                boolean hov = mouseX >= x + 10 && mouseX <= x + 10 + controllersAreaW && vMouseX >= curX && vMouseX <= curX + w && mouseY >= y + 38 && mouseY <= y + 50;

                boolean locked = false;
                String reqText = "";
                if (minTier != null) {
                    String path = mbWs.getPath().toLowerCase(Locale.ROOT);
                    int rTierNum = 1;
                    if (path.contains("mk2") || path.contains("ii")) rTierNum = 2;
                    else if (path.contains("mk3") || path.contains("iii")) rTierNum = 3;
                    else if (path.contains("mk4") || path.contains("iv")) rTierNum = 4;
                    else if (path.contains("mk5") || path.contains("v")) rTierNum = 5;

                    int minReqTierNum = (minTier == CoreModelTypes.Voltage.LuV) ? 1 : ((minTier == CoreModelTypes.Voltage.ZPM) ? 2 : ((minTier == CoreModelTypes.Voltage.UV) ? 3 : ((minTier == CoreModelTypes.Voltage.UHV) ? 4 : 5)));
                    if (rTierNum < minReqTierNum) {
                        locked = true;
                        reqText = "Requires Fusion MK" + minReqTierNum + " (" + minTier.getName() + "+)";
                    }
                }

                int bgCol = isSelected ? 0xFF2A5580 : (hov ? (locked ? 0xFF352020 : 0xFF2A2D3A) : (locked ? 0xFF201818 : 0xFF1E2028));
                int borderCol = isSelected ? 0xFF55AAFF : (hov ? (locked ? 0xFF884444 : 0xFF4A5068) : (locked ? 0xFF442828 : 0xFF313545));
                graphics.fill(curX, y + 38, curX + w, y + 50, bgCol);
                graphics.renderOutline(curX, y + 38, w, 12, borderCol);

                String label = HardwareStatus.getMultiblockShortLabel(mbWs);
                int labelW = font.width(label);
                int textCol = locked ? 0xFF776666 : (isSelected ? 0xFFFFFFFF : (hov ? 0xFFE0E0E0 : 0xFF888888));
                graphics.drawString(font, label, curX + (w - labelW) / 2, y + 40, textCol, false);

                if (hov) {
                    hoveredController = mbWs;
                    hoveredControllerLocked = locked;
                    hoveredControllerReq = reqText;
                }
                curX += w + 3;
            }

            graphics.pose().popPose();
            ClientGui.Scissor.disableScissor(graphics);

            List<Integer> availableReflectorTiers = CompatGregtechHardware.Reflectors.getAvailableReflectorTiers();
            int reflAreaW = dialogW - 20;
            List<Integer> reflWidths = new ArrayList<>();
            int totalReflW = 0;

            for (int t : availableReflectorTiers) {
                String rLabel = (t == 0) ? Component.translatable("gui.gtcalcboard.reflector.none").getString() : ("✦ T" + t);
                int w = Math.max(48, font.width(rLabel) + 12);
                reflWidths.add(w);
                totalReflW += w + 3;
            }
            if (!reflWidths.isEmpty()) totalReflW -= 3;

            state.setMaxHeaderRow2ScrollX(Math.max(0, totalReflW - reflAreaW));
            state.setHeaderRow2ScrollX(Math.max(0, Math.min(state.getMaxHeaderRow2ScrollX(), state.getHeaderRow2ScrollX())));

            int hoveredReflectorTier = -1;
            boolean hoveredReflectorLocked = false;

            ClientGui.Scissor.enableScissor(graphics, x + 10, y + 51, x + 10 + reflAreaW, y + 66);
            graphics.pose().pushPose();
            graphics.pose().translate((float) -state.getHeaderRow2ScrollX(), 0, 0);

            int rCurX = x + 10;
            for (int i = 0; i < availableReflectorTiers.size(); i++) {
                int t = availableReflectorTiers.get(i);
                int w = reflWidths.get(i);
                boolean isSelected = (t == curReflectorTier);
                boolean isSufficient = (reqReflectorTier <= 0 || t >= reqReflectorTier);

                double vMouseX = mouseX + state.getHeaderRow2ScrollX();
                boolean hov = mouseX >= x + 10 && mouseX <= x + 10 + reflAreaW && vMouseX >= rCurX && vMouseX <= rCurX + w && mouseY >= y + 52 && mouseY <= y + 64;

                if (hov) {
                    hoveredReflectorTier = t;
                    hoveredReflectorLocked = !isSufficient;
                }

                int fill = !isSufficient ? (hov ? 0xFF4A1E24 : 0xFF3A1C22) : (isSelected ? 0xFF1C3A2A : (hov ? 0xFF3D4558 : 0xFF282D3B));
                int border = !isSufficient ? 0xFFFF5555 : (isSelected ? 0xFF45B074 : (hov ? 0xFF589CFF : 0xFF3F4658));

                graphics.fill(rCurX, y + 52, rCurX + w, y + 64, fill);
                graphics.renderOutline(rCurX, y + 52, w, 12, border);

                String rLabel = (t == 0) ? Component.translatable("gui.gtcalcboard.reflector.none").getString() : ("✦ T" + t);
                if (!isSufficient) {
                    rLabel = "✕ " + rLabel;
                }
                int textCol = !isSufficient ? 0xFFFF8888 : (isSelected ? 0xFF55FF88 : (hov ? 0xFFFFFFFF : 0xFFB0B8C8));
                graphics.drawCenteredString(font, font.plainSubstrByWidth(rLabel, w - 4), rCurX + w / 2, y + 54, textCol);
                rCurX += w + 3;
            }

            graphics.pose().popPose();
            ClientGui.Scissor.disableScissor(graphics);

            if (state.getMaxHeaderRow2ScrollX() > 0) {
                if (state.getHeaderRow2ScrollX() > 2) {
                    graphics.fill(x + 10, y + 52, x + 18, y + 64, 0xCC181C26);
                    graphics.drawCenteredString(font, "◀", x + 14, y + 54, 0xFF80D0FF);
                }
                if (state.getHeaderRow2ScrollX() < state.getMaxHeaderRow2ScrollX() - 2) {
                    graphics.fill(x + 10 + reflAreaW - 8, y + 52, x + 10 + reflAreaW, y + 64, 0xCC181C26);
                    graphics.drawCenteredString(font, "▶", x + 10 + reflAreaW - 4, y + 54, 0xFF80D0FF);
                }
            }

            if (hoveredController != null) {
                List<Component> tt = new ArrayList<>();
                var item = ForgeRegistries.ITEMS.getValue(hoveredController);
                String fullName = (item != null && item != Items.AIR) ? item.getDescription().getString() : hoveredController.getPath();
                tt.add(Component.literal("§e▦ " + fullName));
                tt.add(Component.literal("§8" + hoveredController));
                if (hoveredControllerLocked) {
                    tt.add(Component.literal("§c❌ " + hoveredControllerReq));
                } else if (hoveredController.equals(node.getMachineIcon())) {
                    tt.add(Component.literal("§a✔ " + Component.translatable("gui.gtcalcboard.config.active_controller").getString()));
                } else {
                    tt.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.action.click_to_select")));
                }
                HardwareStatus.showTooltip(dialog, graphics, font, tt, mouseX, mouseY);
            } else if (hoveredReflectorTier >= 0) {
                List<Component> tt = new ArrayList<>();
                if (hoveredReflectorTier == 0) {
                    tt.add(Component.literal("§e✦ " + Component.translatable("gui.gtcalcboard.reflector.none").getString()));
                    tt.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.reflector.none_desc").getString()));
                } else {
                    appendReflectorDescription(tt, hoveredReflectorTier);
                }
                if (hoveredReflectorLocked) {
                    tt.add(Component.literal("§c❌ " + Component.translatable("gui.gtcalcboard.config.reflector_req_tooltip", reqReflectorTier).getString()));
                } else if (hoveredReflectorTier == curReflectorTier) {
                    tt.add(Component.literal("§a✔ " + Component.translatable("gui.gtcalcboard.reflector_met").getString()));
                } else {
                    tt.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.action.click_to_equip")));
                }
                HardwareStatus.showTooltip(dialog, graphics, font, tt, mouseX, mouseY);
            }
        }

        public static void renderCoilDialogHeader(
                ClientDialogMachine dialog, GuiGraphics graphics, Font font, CoreModelNode node,
                int x, int y, int dialogW, int mouseX, int mouseY, DialogState state) {
            List<ResourceLocation> mbWorkstations = CoreMods.getAdapterForNode(node).getMultiblockWorkstations(node);
            if (mbWorkstations.isEmpty() && node.getMachineIcon() != null) {
                mbWorkstations = List.of(node.getMachineIcon());
            }

            int defPar = CoreMods.getAdapterForNode(node).getDefaultParallel(node);
            int totalCount = mbWorkstations.size();
            boolean supportsParHatch = CoreCatalogMultiblocks.supportsParallelHatch(node.getMachineIcon(), node.getAvailableWorkstations());
            int parBtnW = supportsParHatch ? 120 : 0;
            int parBtnX = x + dialogW - 10 - parBtnW;
            int controllersAreaW = supportsParHatch ? (parBtnX - (x + 10) - 6) : (dialogW - 20);

            CoreCatalogAddon equippedParallel = null;
            for (CoreCatalogAddon a : node.getAddons()) {
                if (a != null && a.getCategory() == CoreCatalogAddon.Category.PARALLEL) {
                    equippedParallel = a;
                    break;
                }
            }

            int curCoilTemp = CompatGregtechHardware.Coils.getInstalledCoilTemperature(node);
            int reqCoilTemp = node.getProperties().get(CompatGregtech.Properties.EBF_TEMPERATURE);
            if (reqCoilTemp <= 0) reqCoilTemp = node.getRecipeTemperature();

            String mbHeader = "§b▦ " + Component.translatable("gui.gtcalcboard.config.multiblock_controller_title").getString() + " & " + Component.translatable("gui.gtcalcboard.config.coil_tier_title").getString();
            graphics.drawString(font, mbHeader, x + 10, y + 28, 0xFFFFFFFF, false);

            String parSummary = "§7⚡ " + node.getTotalParallel() + "x Par" + (defPar > 1 ? " (Default " + defPar + "x)" : (node.getTotalParallel() > 1 ? " (Base " + node.getParallel() + "x)" : " (Default 1x)"));
            int parSummaryW = font.width(parSummary);
            graphics.drawString(font, parSummary, x + dialogW - 10 - parSummaryW, y + 28, 0xFFFFFFFF, false);

            List<Integer> ctrlWidths = new ArrayList<>();
            int totalCtrlW = 0;
            for (ResourceLocation ws : mbWorkstations) {
                String label = HardwareStatus.getMultiblockShortLabel(ws);
                int w = Math.max(64, font.width(label) + 12);
                ctrlWidths.add(w);
                totalCtrlW += w + 3;
            }
            if (!ctrlWidths.isEmpty()) totalCtrlW -= 3;

            state.setMaxHeaderRow1ScrollX(Math.max(0, totalCtrlW - controllersAreaW));
            state.setHeaderRow1ScrollX(Math.max(0, Math.min(state.getMaxHeaderRow1ScrollX(), state.getHeaderRow1ScrollX())));

            ResourceLocation hoveredController = null;

            ClientGui.Scissor.enableScissor(graphics, x + 10, y + 36, x + 10 + controllersAreaW, y + 51);
            graphics.pose().pushPose();
            graphics.pose().translate((float) -state.getHeaderRow1ScrollX(), 0, 0);

            int curX = x + 10;
            for (int i = 0; i < totalCount; i++) {
                ResourceLocation mbWs = mbWorkstations.get(i);
                int w = ctrlWidths.get(i);
                boolean isSelected = mbWs.equals(node.getMachineIcon());
                double vMouseX = mouseX + state.getHeaderRow1ScrollX();
                boolean hov = mouseX >= x + 10 && mouseX <= x + 10 + controllersAreaW && vMouseX >= curX && vMouseX <= curX + w && mouseY >= y + 38 && mouseY <= y + 50;
                if (hov) hoveredController = mbWs;

                int fill = isSelected ? 0xFF1C3A2A : (hov ? 0xFF3D4558 : 0xFF282D3B);
                int border = isSelected ? 0xFF45B074 : (hov ? 0xFF589CFF : 0xFF3F4658);

                graphics.fill(curX, y + 38, curX + w, y + 50, fill);
                graphics.renderOutline(curX, y + 38, w, 12, border);

                String label = HardwareStatus.getMultiblockShortLabel(mbWs);
                int textCol = isSelected ? 0xFF55FF88 : (hov ? 0xFFFFFFFF : 0xFFB0B8C8);
                graphics.drawCenteredString(font, font.plainSubstrByWidth(label, w - 4), curX + w / 2, y + 40, textCol);
                curX += w + 3;
            }

            graphics.pose().popPose();
            ClientGui.Scissor.disableScissor(graphics);

            if (state.getMaxHeaderRow1ScrollX() > 0) {
                if (state.getHeaderRow1ScrollX() > 2) {
                    graphics.fill(x + 10, y + 38, x + 18, y + 50, 0xCC181C26);
                    graphics.drawCenteredString(font, "◀", x + 14, y + 40, 0xFF80D0FF);
                }
                if (state.getHeaderRow1ScrollX() < state.getMaxHeaderRow1ScrollX() - 2) {
                    graphics.fill(x + 10 + controllersAreaW - 8, y + 38, x + 10 + controllersAreaW, y + 50, 0xCC181C26);
                    graphics.drawCenteredString(font, "▶", x + 10 + controllersAreaW - 4, y + 40, 0xFF80D0FF);
                }
            }

            if (supportsParHatch) {
                boolean parHov = mouseX >= parBtnX && mouseX <= parBtnX + parBtnW && mouseY >= y + 38 && mouseY <= y + 50;
                if (equippedParallel != null) {
                    graphics.fill(parBtnX, y + 38, parBtnX + parBtnW, y + 50, parHov ? 0xFF3A1C22 : 0xFF202B38);
                    graphics.renderOutline(parBtnX, y + 38, parBtnW, 12, parHov ? 0xFFFF6B6B : 0xFF45B074);
                    String parText = parHov ? ("✕ " + Component.translatable("gui.gtcalcboard.config.remove").getString())
                            : ("⚡ " + equippedParallel.getParallelMultiplier() + "x " + Component.translatable("gui.gtcalcboard.addon_cat.parallel").getString());
                    graphics.drawCenteredString(font, font.plainSubstrByWidth(parText, parBtnW - 4), parBtnX + parBtnW / 2, y + 40, parHov ? 0xFFFF8888 : 0xFF55FF88);
                } else {
                    graphics.fill(parBtnX, y + 38, parBtnX + parBtnW, y + 50, parHov ? 0xFF2B3A50 : 0xFF202633);
                    graphics.renderOutline(parBtnX, y + 38, parBtnW, 12, parHov ? 0xFF589CFF : 0xFF3F506B);
                    String pLabel = Component.translatable("gui.gtcalcboard.config.install_parallel_hatch").getString();
                    graphics.drawCenteredString(font, font.plainSubstrByWidth(pLabel, parBtnW - 4), parBtnX + parBtnW / 2, y + 40, parHov ? 0xFF80D0FF : 0xFF58A6FF);
                }
            }

            List<CoreCatalogAddon> allCoils = CompatGregtechHardware.Coils.getAllCoils();
            int coilAreaW = dialogW - 20;

            List<Integer> coilWidths = new ArrayList<>();
            int totalCoilsW = 0;
            for (CoreCatalogAddon coil : allCoils) {
                String label = CompatGregtechHardware.Coils.getCoilShortLabel(coil);
                int w = Math.max(54, font.width(label) + 12);
                coilWidths.add(w);
                totalCoilsW += w + 3;
            }
            if (!coilWidths.isEmpty()) totalCoilsW -= 3;

            state.setMaxHeaderRow2ScrollX(Math.max(0, totalCoilsW - coilAreaW));
            state.setHeaderRow2ScrollX(Math.max(0, Math.min(state.getMaxHeaderRow2ScrollX(), state.getHeaderRow2ScrollX())));

            CoreCatalogAddon hoveredCoil = null;
            boolean hoveredCoilLocked = false;

            ClientGui.Scissor.enableScissor(graphics, x + 10, y + 51, x + 10 + coilAreaW, y + 66);
            graphics.pose().pushPose();
            graphics.pose().translate((float) -state.getHeaderRow2ScrollX(), 0, 0);

            int cCurX = x + 10;
            for (int cIdx = 0; cIdx < allCoils.size(); cIdx++) {
                CoreCatalogAddon coil = allCoils.get(cIdx);
                int w = coilWidths.get(cIdx);
                int cTemp = (coil instanceof CompatGregtechAddons.Coil gtCoil) ? gtCoil.getCoilTemperature() : 1800;
                boolean isSelected = (cTemp == curCoilTemp);
                boolean isSufficient = (reqCoilTemp <= 0 || cTemp >= reqCoilTemp);

                double vMouseX = mouseX + state.getHeaderRow2ScrollX();
                boolean hov = mouseX >= x + 10 && mouseX <= x + 10 + coilAreaW && vMouseX >= cCurX && vMouseX <= cCurX + w && mouseY >= y + 52 && mouseY <= y + 64;

                if (hov) {
                    hoveredCoil = coil;
                    hoveredCoilLocked = !isSufficient;
                }

                int fill = !isSufficient ? (hov ? 0xFF4A1E24 : 0xFF3A1C22) : (isSelected ? 0xFF1C3A2A : (hov ? 0xFF3D4558 : 0xFF282D3B));
                int border = !isSufficient ? 0xFFFF5555 : (isSelected ? 0xFF45B074 : (hov ? 0xFF589CFF : 0xFF3F4658));

                graphics.fill(cCurX, y + 52, cCurX + w, y + 64, fill);
                graphics.renderOutline(cCurX, y + 52, w, 12, border);

                String cLabel = CompatGregtechHardware.Coils.getCoilShortLabel(coil);
                if (!isSufficient) {
                    cLabel = "✕ " + cLabel;
                }
                int textCol = !isSufficient ? 0xFFFF8888 : (isSelected ? 0xFF55FF88 : (hov ? 0xFFFFFFFF : 0xFFB0B8C8));
                graphics.drawCenteredString(font, font.plainSubstrByWidth(cLabel, w - 4), cCurX + w / 2, y + 54, textCol);

                cCurX += w + 3;
            }

            graphics.pose().popPose();
            ClientGui.Scissor.disableScissor(graphics);

            if (state.getMaxHeaderRow2ScrollX() > 0) {
                if (state.getHeaderRow2ScrollX() > 2) {
                    graphics.fill(x + 10, y + 52, x + 18, y + 64, 0xCC181C26);
                    graphics.drawCenteredString(font, "◀", x + 14, y + 54, 0xFF80D0FF);
                }
                if (state.getHeaderRow2ScrollX() < state.getMaxHeaderRow2ScrollX() - 2) {
                    graphics.fill(x + 10 + coilAreaW - 8, y + 52, x + 10 + coilAreaW, y + 64, 0xCC181C26);
                    graphics.drawCenteredString(font, "▶", x + 10 + coilAreaW - 4, y + 54, 0xFF80D0FF);
                }
            }

            if (hoveredController != null) {
                List<Component> tt = new ArrayList<>();
                var item = ForgeRegistries.ITEMS.getValue(hoveredController);
                String fullName = (item != null && item != Items.AIR) ? item.getDescription().getString() : hoveredController.getPath();
                tt.add(Component.literal("§e▦ " + fullName));
                tt.add(Component.literal("§8" + hoveredController));
                if (hoveredController.equals(node.getMachineIcon())) {
                    tt.add(Component.literal("§a✔ " + Component.translatable("gui.gtcalcboard.config.active_controller").getString()));
                } else {
                    tt.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.action.click_to_select")));
                }
                HardwareStatus.showTooltip(dialog, graphics, font, tt, mouseX, mouseY);
            } else if (hoveredCoil != null) {
                List<Component> tt = new ArrayList<>();
                tt.add(Component.literal("§6♨ " + hoveredCoil.getName()));
                for (String line : hoveredCoil.getDescription().split("\n")) {
                    tt.add(Component.literal("§7" + line));
                }
                if (hoveredCoilLocked) {
                    tt.add(Component.literal("§c❌ " + Component.translatable("gui.gtcalcboard.config.coil_req_tooltip", reqCoilTemp).getString()));
                } else if (hoveredCoil instanceof CompatGregtechAddons.Coil gtCoil && gtCoil.getCoilTemperature() == curCoilTemp) {
                    tt.add(Component.literal("§a✔ " + Component.translatable("gui.gtcalcboard.coil_met").getString()));
                } else {
                    tt.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.action.click_to_equip")));
                }
                HardwareStatus.showTooltip(dialog, graphics, font, tt, mouseX, mouseY);
            }
        }

        public static void appendReflectorDescription(List<Component> tt, int hoveredReflectorTier) {
            CoreCatalogAddon refAddon = CompatGregtechHardware.Reflectors.getReflectorForTier(hoveredReflectorTier);
            String titleName = (refAddon != null) ? refAddon.getName() : Component.translatable("gui.gtcalcboard.addon.reflector_tier_name", hoveredReflectorTier).getString();
            tt.add(Component.literal("§b✦ " + titleName));
            if (refAddon != null && refAddon.getDescription() != null) {
                for (String line : refAddon.getDescription().split("\n")) {
                    tt.add(Component.literal("§7" + line));
                }
                return;
            }
            tt.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.addon.reflector_desc", hoveredReflectorTier).getString()));
        }
    }

    /**
     * Dedicated renderer for hardware status controls: combustion engines, boilers, steam mode,
     * fusion reflectors, and multiblock coils.
     */
    @OnlyIn(Dist.CLIENT)
    public static final class HardwareStatus {

        private HardwareStatus() {}

        static void showTooltip(ClientDialogMachine dialog, GuiGraphics graphics, Font font, List<Component> tooltip, int mouseX, int mouseY) {
            if (dialog != null) {
                dialog.setDeferredTooltip(tooltip);
            } else {
                ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, tooltip, mouseX, mouseY);
            }
        }

        public static void renderCombustionDialogHeader(ClientDialogMachine dialog, GuiGraphics graphics, Font font, CoreModelNode node,
                                                        int x, int y, int dialogW, int mouseX, int mouseY, float partialTicks,
                                                        EditBox parallelBox, ClientGuiScreen parent) {
            double totEUt = node.getEffectiveTotalEUt();
            CoreModelTypes.Voltage tier = node.getTargetTier() != null ? node.getTargetTier() : CoreModelTypes.Voltage.EV;
            double amps = totEUt / (double) Math.max(1L, tier.getVoltage());
            String name = node.getName() != null && !node.getName().isEmpty() ? node.getName() : "Combustion Engine";

            int resetBtnW = Math.max(48, font.width("↺ " + Component.translatable("gui.gtcalcboard.rotor.reset_btn").getString()) + 8);
            int resetBtnX = x + dialogW - 10 - resetBtnW;
            boolean resetHover = mouseX >= resetBtnX && mouseX <= resetBtnX + resetBtnW && mouseY >= y + 28 && mouseY <= y + 42;
            graphics.fill(resetBtnX, y + 28, resetBtnX + resetBtnW, y + 42, resetHover ? 0xFF3E485A : 0xFF242A35);
            graphics.renderOutline(resetBtnX, y + 28, resetBtnW, 14, resetHover ? 0xFF58D3FF : 0xFF4A556B);
            graphics.drawCenteredString(font, "↺ " + Component.translatable("gui.gtcalcboard.rotor.reset_btn").getString(), resetBtnX + resetBtnW / 2, y + 31, 0xFFFFFFFF);

            String info = String.format(Locale.ROOT, "§6⚙ §f%s §7| §a⚡ +%,.1f EU/t §7(§e%.2fA %s§7)", name, totEUt, amps, tier.getName());
            graphics.drawString(font, info, x + 10, y + 31, 0xFFFFFFFF, false);

            int btnY = y + 46;
            int curX = x + 10;
            int gap = 4;

            boolean isLCE = CompatGregtechCombustion.isLargeCombustionEngine(node);
            boolean isECE = CompatGregtechCombustion.isExtremeCombustionEngine(node);
            boolean isStarT = CompatGregtechCombustion.isStarTModule(node) || CompatGregtechCombustion.isModularCombustionFrame(node);

            boolean boostBtnHover = false;
            boolean coolantBtnHover = false;

            if (isLCE) {
                boolean o2 = CompatGregtechCombustion.isOxygenBoosted(node);
                String label = (o2 ? "§b💨 " : "§7💨 ") + Component.translatable("gui.gtcalcboard.addon.oxygen_boost").getString() + (o2 ? " §a[ON]" : " §7[OFF]");
                int btnW = Math.max(140, font.width(label) + 12);
                boostBtnHover = mouseX >= curX && mouseX <= curX + btnW && mouseY >= btnY && mouseY <= btnY + 16;
                graphics.fill(curX, btnY, curX + btnW, btnY + 16, o2 ? (boostBtnHover ? 0xFF1C4535 : 0xFF143025) : (boostBtnHover ? 0xFF2A3548 : 0xFF1E2430));
                graphics.renderOutline(curX, btnY, btnW, 16, o2 ? (boostBtnHover ? 0xFF55FFAA : 0xFF33CC88) : (boostBtnHover ? 0xFF58D3FF : 0xFF3D4B60));
                graphics.drawCenteredString(font, label, curX + btnW / 2, btnY + 4, o2 ? 0xFF55FFAA : 0xFF8FA0B8);
                curX += btnW + gap;
            } else if (isECE) {
                boolean lox = CompatGregtechCombustion.isLiquidOxygenBoosted(node);
                String label = (lox ? "§b💨 " : "§7💨 ") + Component.translatable("gui.gtcalcboard.addon.liquid_oxygen_boost").getString() + (lox ? " §a[ON]" : " §7[OFF]");
                int btnW = Math.max(140, font.width(label) + 12);
                boostBtnHover = mouseX >= curX && mouseX <= curX + btnW && mouseY >= btnY && mouseY <= btnY + 16;
                graphics.fill(curX, btnY, curX + btnW, btnY + 16, lox ? (boostBtnHover ? 0xFF1C4535 : 0xFF143025) : (boostBtnHover ? 0xFF2A3548 : 0xFF1E2430));
                graphics.renderOutline(curX, btnY, btnW, 16, lox ? (boostBtnHover ? 0xFF55FFAA : 0xFF33CC88) : (boostBtnHover ? 0xFF58D3FF : 0xFF3D4B60));
                graphics.drawCenteredString(font, label, curX + btnW / 2, btnY + 4, lox ? 0xFF55FFAA : 0xFF8FA0B8);
                curX += btnW + gap;
            } else if (isStarT) {
                if (CompatGregtechCombustion.isStarTModule(node)) {
                    String ox = node.getProperties().get(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE);
                    boolean oxActive = ox != null && !ox.isEmpty() && !"none".equalsIgnoreCase(ox);
                    String oxLabel = "💨 " + (oxActive ? ("§b" + CompatGregtechCombustion.getOxidizerDisplayName(ox) + " §a(2x Fuel, Amp Boost)") : "§7Oxidizer: None");
                    int oxBtnW = Math.max(120, font.width(oxLabel) + 12);
                    boostBtnHover = mouseX >= curX && mouseX <= curX + oxBtnW && mouseY >= btnY && mouseY <= btnY + 16;
                    graphics.fill(curX, btnY, curX + oxBtnW, btnY + 16, oxActive ? (boostBtnHover ? 0xFF1C4535 : 0xFF143025) : (boostBtnHover ? 0xFF2A3548 : 0xFF1E2430));
                    graphics.renderOutline(curX, btnY, oxBtnW, 16, oxActive ? 0xFF33CC88 : 0xFF3D4B60);
                    graphics.drawCenteredString(font, oxLabel, curX + oxBtnW / 2, btnY + 4, oxActive ? 0xFF55FFAA : 0xFF8FA0B8);
                    curX += oxBtnW + gap;
                }

                if (CompatGregtechCombustion.isModularCombustionFrame(node)) {
                    String cl = CompatGregtechCombustion.getMCFCoolantType(node);
                    boolean clActive = cl != null && !cl.isEmpty() && !"none".equalsIgnoreCase(cl);
                    String clLabel = "❄ " + (clActive ? ("§b" + CompatGregtechCombustion.getCoolantDisplayName(cl)) : "§7Coolant: None");
                    int clBtnW = Math.max(110, font.width(clLabel) + 12);
                    coolantBtnHover = mouseX >= curX && mouseX <= curX + clBtnW && mouseY >= btnY && mouseY <= btnY + 16;
                    graphics.fill(curX, btnY, curX + clBtnW, btnY + 16, clActive ? (coolantBtnHover ? 0xFF1B3854 : 0xFF14273D) : (coolantBtnHover ? 0xFF2A3548 : 0xFF1E2430));
                    graphics.renderOutline(curX, btnY, clBtnW, 16, clActive ? 0xFF58D3FF : 0xFF3D4B60);
                    graphics.drawCenteredString(font, clLabel, curX + clBtnW / 2, btnY + 4, clActive ? 0xFF58D3FF : 0xFF8FA0B8);
                }
            }

            if (boostBtnHover) {
                List<Component> tt = new ArrayList<>();
                if (isLCE) {
                    tt.add(Component.literal("§b💨 " + Component.translatable("gui.gtcalcboard.addon.oxygen_boost").getString()));
                    tt.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.addon.oxygen_boost.desc").getString()));
                    tt.add(Component.literal("§8* " + Component.translatable("gui.gtcalcboard.tooltip.click_toggle").getString()));
                } else if (isECE) {
                    tt.add(Component.literal("§b💨 " + Component.translatable("gui.gtcalcboard.addon.liquid_oxygen_boost").getString()));
                    tt.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.addon.liquid_oxygen_boost.desc").getString()));
                    tt.add(Component.literal("§8* " + Component.translatable("gui.gtcalcboard.tooltip.click_toggle").getString()));
                } else if (isStarT) {
                    tt.add(Component.literal("§b💨 " + Component.translatable("gui.gtcalcboard.addon_cat.trait").getString() + ": " + Component.translatable("gui.gtcalcboard.tooltip.oxidizer_boost").getString()));
                    tt.add(Component.literal("§8* " + Component.translatable("gui.gtcalcboard.tooltip.click_toggle").getString()));
                }
                if (!tt.isEmpty()) {
                    showTooltip(dialog, graphics, font, tt, mouseX, mouseY);
                }
            } else if (coolantBtnHover && CompatGregtechCombustion.isModularCombustionFrame(node)) {
                List<Component> tt = new ArrayList<>();
                tt.add(Component.literal("§b❄ " + Component.translatable("gui.gtcalcboard.tooltip.coolant_boost").getString()));
                tt.add(Component.literal("§8* " + Component.translatable("gui.gtcalcboard.tooltip.click_toggle").getString()));
                showTooltip(dialog, graphics, font, tt, mouseX, mouseY);
            }
        }

        public static void renderBoilerDialogHeader(ClientDialogMachine dialog, GuiGraphics graphics, Font font, CoreModelNode node,
                                                    int x, int y, int dialogW, int mouseX, int mouseY) {
            graphics.drawString(font, "§6♨ " + Component.translatable("gui.gtcalcboard.boiler_type_title").getString(), x + 10, y + 30, 0xFFFFFFFF, false);
            CoreModelTypes.BoilerTier curTier = CoreModelTypes.BoilerTier.getBoilerTier(node);

            if (curTier.isMultiblock()) {
                int curThrottle = node.getBoilerThrottle();
                int thrX = x + dialogW - 250;
                String thrTitle = "§e⚡ " + Component.translatable("gui.gtcalcboard.boiler_throttle").getString() + ":";
                graphics.drawString(font, thrTitle, thrX, y + 30, 0xFFFFFFFF, false);
                int titleW = font.width(thrTitle);

                int minusX = thrX + titleW + 6;
                boolean minusHover = mouseX >= minusX && mouseX <= minusX + 14 && mouseY >= y + 28 && mouseY <= y + 40;
                graphics.fill(minusX, y + 28, minusX + 14, y + 40, minusHover ? 0xFF3D4558 : 0xFF242A35);
                graphics.renderOutline(minusX, y + 28, 14, 12, minusHover ? 0xFF58D3FF : 0xFF3F4658);
                graphics.drawCenteredString(font, "-", minusX + 7, y + 30, 0xFFFFFFFF);

                int valX = minusX + 16;
                graphics.fill(valX, y + 28, valX + 32, y + 40, 0xFF1B202A);
                graphics.renderOutline(valX, y + 28, 32, 12, 0xFF3F4658);
                graphics.drawCenteredString(font, curThrottle + "%", valX + 16, y + 30, 0xFF58D3FF);

                int plusX = valX + 34;
                boolean plusHover = mouseX >= plusX && mouseX <= plusX + 14 && mouseY >= y + 28 && mouseY <= y + 40;
                graphics.fill(plusX, y + 28, plusX + 14, y + 40, plusHover ? 0xFF3D4558 : 0xFF242A35);
                graphics.renderOutline(plusX, y + 28, 14, 12, plusHover ? 0xFF58D3FF : 0xFF3F4658);
                graphics.drawCenteredString(font, "+", plusX + 7, y + 30, 0xFFFFFFFF);

                int[] presets = {25, 50, 75, 100};
                int curPreX = plusX + 18;
                for (int pre : presets) {
                    int preW = pre == 100 ? 28 : 24;
                    boolean active = curThrottle == pre;
                    boolean preHover = mouseX >= curPreX && mouseX <= curPreX + preW && mouseY >= y + 28 && mouseY <= y + 40;
                    graphics.fill(curPreX, y + 28, curPreX + preW, y + 40, active ? 0xFF2A5288 : (preHover ? 0xFF3D4558 : 0xFF242A35));
                    graphics.renderOutline(curPreX, y + 28, preW, 12, active ? 0xFF589CFF : 0xFF3F4658);
                    graphics.drawCenteredString(font, pre + "%", curPreX + preW / 2, y + 30, active ? 0xFF58D3FF : 0xFFB0B8C8);
                    curPreX += preW + 3;
                }
            }

            CoreModelTypes.BoilerTier[] bTiers = CoreModelTypes.BoilerTier.values();
            boolean isLiquid = node.isLiquidBoilerRecipe();
            int btnW = 70;
            int gap = 4;
            int btnY = y + 44;
            CoreModelTypes.BoilerTier hoveredTier = null;
            for (int i = 0; i < bTiers.length; i++) {
                CoreModelTypes.BoilerTier bt = bTiers[i];
                boolean active = curTier == bt;
                int btnX = x + 10 + i * (btnW + gap);
                boolean hov = mouseX >= btnX && mouseX <= btnX + btnW && mouseY >= btnY && mouseY <= btnY + 16;
                if (hov) hoveredTier = bt;
                graphics.fill(btnX, btnY, btnX + btnW, btnY + 16, active ? 0xFF5D3E1A : (hov ? 0xFF3D4558 : 0xFF282D3B));
                graphics.renderOutline(btnX, btnY, btnW, 16, active ? bt.getColor() : 0xFF3F4658);
                String speedLabel = String.format(Locale.ROOT, "%.1fx", bt.getSpeedMultiplier(isLiquid)).replace(".0x", "x");
                String label = (bt.isMultiblock() ? "▦ " : "♨ ") + (i == 0 ? "LP (" + speedLabel + ")" : (i == 1 ? "HP (" + speedLabel + ")" : (i == 2 ? "L-Brz" : (i == 3 ? "L-Stl" : (i == 4 ? "L-Ti" : "L-W")))));
                graphics.drawCenteredString(font, label, btnX + btnW / 2, btnY + 4, active ? bt.getColor() : 0xFFB0B8C8);
            }
            if (hoveredTier != null) {
                List<Component> tooltip = new ArrayList<>();
                tooltip.add(Component.literal((hoveredTier.isMultiblock() ? "§6▦ " : "§6♨ ") + hoveredTier.getDisplayName()));
                double thrMult = hoveredTier.isMultiblock() ? (node.getBoilerThrottle() / 100.0) : 1.0;
                double speed = hoveredTier.getSpeedMultiplier(isLiquid) * thrMult;
                double steamRate = hoveredTier.getSteamRatePerSec(isLiquid) * thrMult;
                String thrSuffix = hoveredTier.isMultiblock() && node.getBoilerThrottle() < 100 ? " §8(" + node.getBoilerThrottle() + "% Throttle)" : "";
                tooltip.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.summary.fuel_burn_speed", String.format(Locale.ROOT, "§e%.2f", speed), thrSuffix)));
                tooltip.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.summary.steam_output", String.format(Locale.ROOT, "§b%,.0f", steamRate), String.format(Locale.ROOT, "%,.0f", steamRate / 20.0))));
                showTooltip(dialog, graphics, font, tooltip, mouseX, mouseY);
            }
        }

        public static void renderSteamModeDialogHeader(ClientDialogMachine dialog, GuiGraphics graphics, Font font, CoreModelNode node, int x, int y, int mouseX, int mouseY) {
            if (node.supportsSteamMode()) {
                graphics.drawString(font, "§6♨ " + Component.translatable("gui.gtcalcboard.config.steam_mode_title").getString(), x + 10, y + 30, 0xFFFFFFFF, false);
                int btnX = x + 10;
                CoreModelTypes.SteamMode curSteam = node.getSteamMode();

                boolean lpActive = curSteam == CoreModelTypes.SteamMode.LOW_PRESSURE;
                boolean lpHover = mouseX >= btnX && mouseX <= btnX + 110 && mouseY >= y + 44 && mouseY <= y + 60;
                graphics.fill(btnX, y + 44, btnX + 110, y + 60, lpActive ? 0xFF5D3E1A : (lpHover ? 0xFF3D4558 : 0xFF282D3B));
                graphics.renderOutline(btnX, y + 44, 110, 16, lpActive ? 0xFFD28C38 : 0xFF3F4658);
                graphics.drawCenteredString(font, "♨ LP Steam (0.5x)", btnX + 55, y + 48, lpActive ? 0xFFFFD28C : 0xFFB0B8C8);
                btnX += 116;

                boolean hpActive = curSteam == CoreModelTypes.SteamMode.HIGH_PRESSURE;
                boolean hpHover = mouseX >= btnX && mouseX <= btnX + 110 && mouseY >= y + 44 && mouseY <= y + 60;
                graphics.fill(btnX, y + 44, btnX + 110, y + 60, hpActive ? 0xFF4A4A4A : (hpHover ? 0xFF3D4558 : 0xFF282D3B));
                graphics.renderOutline(btnX, y + 44, 110, 16, hpActive ? 0xFFAAAAAA : 0xFF3F4658);
                graphics.drawCenteredString(font, "♨ HP Steam (1.0x)", btnX + 55, y + 48, hpActive ? 0xFFFFFFFF : 0xFFB0B8C8);
                btnX += 116;

                boolean elecActive = curSteam == CoreModelTypes.SteamMode.NONE;
                boolean elecHover = mouseX >= btnX && mouseX <= btnX + 90 && mouseY >= y + 44 && mouseY <= y + 60;
                graphics.fill(btnX, y + 44, btnX + 90, y + 60, elecActive ? 0xFF2A5288 : (elecHover ? 0xFF3D4558 : 0xFF282D3B));
                graphics.renderOutline(btnX, y + 44, 90, 16, elecActive ? 0xFF589CFF : 0xFF3F4658);
                graphics.drawCenteredString(font, "⚡ Electric", btnX + 45, y + 48, elecActive ? 0xFF58D3FF : 0xFFB0B8C8);
            } else {
                graphics.drawString(font, "§b" + Component.translatable("gui.gtcalcboard.config.singleblock_parallel_fixed").getString(), x + 10, y + 32, 0xFFFFFFFF, false);
                graphics.drawString(font, "§8" + Component.translatable("gui.gtcalcboard.config.singleblock_parallel_desc").getString(), x + 10, y + 48, 0xFF888888, false);
            }
        }

        public static void renderGenericMultiblockControllerHeader(
                ClientDialogMachine dialog, GuiGraphics graphics, Font font, CoreModelNode node,
                int x, int y, int dialogW, int mouseX, int mouseY) {
            List<ResourceLocation> mbWorkstations = CoreMods.getAdapterForNode(node).getMultiblockWorkstations(node);
            if (mbWorkstations.isEmpty() && node.getMachineIcon() != null) {
                mbWorkstations = List.of(node.getMachineIcon());
            }

            CoreCatalogAddon equippedParallel = null;
            for (CoreCatalogAddon a : node.getAddons()) {
                if (a != null && a.getCategory() == CoreCatalogAddon.Category.PARALLEL) {
                    equippedParallel = a;
                    break;
                }
            }

            int defPar = CoreMods.getAdapterForNode(node).getDefaultParallel(node);
            int totalCount = mbWorkstations.size();
            boolean supportsParHatch = CoreCatalogMultiblocks.supportsParallelHatch(node.getMachineIcon(), node.getAvailableWorkstations());
            int parBtnW = supportsParHatch ? 130 : 0;
            int parBtnX = x + dialogW - 10 - parBtnW;
            int controllersAreaW = supportsParHatch ? (parBtnX - (x + 10) - 8) : (dialogW - 20);

            int minBtnW = 80;
            int maxFitWithoutNav = Math.max(1, (controllersAreaW + 4) / (minBtnW + 4));
            boolean showNav = totalCount > maxFitWithoutNav;

            int visibleCount = showNav ? Math.max(1, (controllersAreaW - 40 + 4) / (minBtnW + 4)) : totalCount;
            int maxScroll = Math.max(0, totalCount - visibleCount);
            if (DialogState.getMbControllerScroll() > maxScroll) DialogState.setMbControllerScroll(maxScroll);

            String navIndicator = showNav ? " (" + (DialogState.getMbControllerScroll() + 1) + "-" + Math.min(totalCount, DialogState.getMbControllerScroll() + visibleCount) + "/" + totalCount + ")" : "";
            String mbHeader = "§b▦ " + Component.translatable("gui.gtcalcboard.config.multiblock_controller_title").getString() + "§7" + navIndicator;
            graphics.drawString(font, mbHeader, x + 10, y + 30, 0xFFFFFFFF, false);

            String parSummary = "§7⚡ " + node.getTotalParallel() + "x Par" + (defPar > 1 ? " (Default " + defPar + "x)" : (node.getTotalParallel() > 1 ? " (Base " + node.getParallel() + "x)" : " (Default 1x)"));
            int parSummaryW = font.width(parSummary);
            graphics.drawString(font, parSummary, x + dialogW - 10 - parSummaryW, y + 30, 0xFFFFFFFF, false);

            int curX = x + 10;
            int btnW;

            if (showNav) {
                int navBtnW = 16;
                boolean leftHov = mouseX >= curX && mouseX <= curX + navBtnW && mouseY >= y + 44 && mouseY <= y + 60;
                graphics.fill(curX, y + 44, curX + navBtnW, y + 60, leftHov ? 0xFF3D4558 : 0xFF282D3B);
                graphics.renderOutline(curX, y + 44, navBtnW, 16, leftHov ? 0xFF58D3FF : 0xFF3F4658);
                graphics.drawCenteredString(font, "◀", curX + navBtnW / 2, y + 48, DialogState.getMbControllerScroll() > 0 ? 0xFFFFFFFF : 0xFF666666);
                curX += navBtnW + 4;
                btnW = (controllersAreaW - 40 - (visibleCount - 1) * 4) / visibleCount;
            } else {
                btnW = (controllersAreaW - (visibleCount - 1) * 4) / Math.max(1, visibleCount);
            }

            ResourceLocation hoveredController = null;
            int startIdx = showNav ? DialogState.getMbControllerScroll() : 0;
            int endIdx = showNav ? Math.min(totalCount, DialogState.getMbControllerScroll() + visibleCount) : totalCount;

            for (int i = startIdx; i < endIdx; i++) {
                ResourceLocation mbWs = mbWorkstations.get(i);
                boolean isSelected = mbWs.equals(node.getMachineIcon());
                boolean hov = mouseX >= curX && mouseX <= curX + btnW && mouseY >= y + 44 && mouseY <= y + 60;
                if (hov) hoveredController = mbWs;

                int fill = isSelected ? 0xFF1C3A2A : (hov ? 0xFF3D4558 : 0xFF282D3B);
                int border = isSelected ? 0xFF45B074 : (hov ? 0xFF589CFF : 0xFF3F4658);

                graphics.fill(curX, y + 44, curX + btnW, y + 60, fill);
                graphics.renderOutline(curX, y + 44, btnW, 16, border);

                String label = getMultiblockShortLabel(mbWs);
                int textCol = isSelected ? 0xFF55FF88 : (hov ? 0xFFFFFFFF : 0xFFB0B8C8);
                graphics.drawCenteredString(font, font.plainSubstrByWidth(label, btnW - 4), curX + btnW / 2, y + 48, textCol);
                curX += btnW + 4;
            }

            if (showNav) {
                int navBtnW = 16;
                boolean rightHov = mouseX >= curX && mouseX <= curX + navBtnW && mouseY >= y + 44 && mouseY <= y + 60;
                graphics.fill(curX, y + 44, curX + navBtnW, y + 60, rightHov ? 0xFF3D4558 : 0xFF282D3B);
                graphics.renderOutline(curX, y + 44, navBtnW, 16, rightHov ? 0xFF58D3FF : 0xFF3F4658);
                graphics.drawCenteredString(font, "▶", curX + navBtnW / 2, y + 48, DialogState.getMbControllerScroll() < maxScroll ? 0xFFFFFFFF : 0xFF666666);
            }

            if (supportsParHatch) {
                boolean parHov = mouseX >= parBtnX && mouseX <= parBtnX + parBtnW && mouseY >= y + 44 && mouseY <= y + 60;
                if (equippedParallel != null) {
                    graphics.fill(parBtnX, y + 44, parBtnX + parBtnW, y + 60, parHov ? 0xFF3A1C22 : 0xFF202B38);
                    graphics.renderOutline(parBtnX, y + 44, parBtnW, 16, parHov ? 0xFFFF6B6B : 0xFF45B074);
                    String parText = parHov ? ("✕ " + Component.translatable("gui.gtcalcboard.config.remove").getString())
                            : ("⚡ " + equippedParallel.getParallelMultiplier() + "x " + Component.translatable("gui.gtcalcboard.addon_cat.parallel").getString());
                    graphics.drawCenteredString(font, font.plainSubstrByWidth(parText, parBtnW - 4), parBtnX + parBtnW / 2, y + 48, parHov ? 0xFFFF8888 : 0xFF55FF88);
                } else {
                    graphics.fill(parBtnX, y + 44, parBtnX + parBtnW, y + 60, parHov ? 0xFF2B3A50 : 0xFF202633);
                    graphics.renderOutline(parBtnX, y + 44, parBtnW, 16, parHov ? 0xFF589CFF : 0xFF3F506B);
                    String pLabel = Component.translatable("gui.gtcalcboard.config.install_parallel_hatch").getString();
                    graphics.drawCenteredString(font, font.plainSubstrByWidth(pLabel, parBtnW - 4), parBtnX + parBtnW / 2, y + 48, parHov ? 0xFF80D0FF : 0xFF58A6FF);
                }
            }

            if (hoveredController != null) {
                List<Component> tt = new ArrayList<>();
                var item = ForgeRegistries.ITEMS.getValue(hoveredController);
                String fullName = (item != null && item != Items.AIR) ? item.getDescription().getString() : hoveredController.getPath();
                tt.add(Component.literal("§e▦ " + fullName));
                tt.add(Component.literal("§8" + hoveredController));
                boolean active = hoveredController.equals(node.getMachineIcon());
                if (active) {
                    tt.add(Component.literal("§a✔ " + Component.translatable("gui.gtcalcboard.config.active_controller").getString()));
                } else {
                    tt.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.action.click_to_select")));
                }
                showTooltip(dialog, graphics, font, tt, mouseX, mouseY);
            }
        }

        public static String getMultiblockShortLabel(ResourceLocation id) {
            if (id == null) return "▦ Multi";
            String path = id.getPath().toLowerCase(Locale.ROOT);
            if (path.contains("auxiliary_booster_fusion") || path.contains("auxiliary_fusion") || path.contains("aux_booster")) {
                if (path.contains("mk2") || path.contains("mk_2") || path.contains("ii") || path.contains("aux2") || path.contains("aux_2") || path.contains("uiv")) return "⚡ Aux Mk2";
                if (path.contains("mk3") || path.contains("mk_3") || path.contains("iii") || path.contains("aux3") || path.contains("aux_3") || path.contains("opv")) return "⚡ Aux Mk3";
                return "⚡ Aux Mk1";
            }
            if (path.contains("reflector_fusion")) return "⚛ Reflector";
            if (path.contains("luv_fusion") || path.contains("fusion_reactor_mk1") || path.contains("fusion_mk1") || path.contains("mk_1") || path.contains("mk1") || path.contains("mki")) return "⚛ Fusion Mk1";
            if (path.contains("zpm_fusion") || path.contains("fusion_reactor_mk2") || path.contains("fusion_mk2") || path.contains("mk_2") || path.contains("mk2") || path.contains("mkii")) return "⚛ Fusion Mk2";
            if (path.contains("uv_fusion") || path.contains("fusion_reactor_mk3") || path.contains("fusion_mk3") || path.contains("mk_3") || path.contains("mk3") || path.contains("mkiii")) return "⚛ Fusion Mk3";
            if (path.contains("uev_fusion") || path.contains("fusion_reactor_mk4") || path.contains("fusion_mk4") || path.contains("mk_4") || path.contains("mk4") || path.contains("mkiv")) return "⚛ Fusion Mk4";
            if (path.contains("uxv_fusion") || path.contains("fusion_reactor_mk5") || path.contains("fusion_mk5") || path.contains("mk_5") || path.contains("mk5") || path.contains("mkv")) return "⚛ Fusion Mk5";
            if (path.contains("max_fusion") || path.contains("fusion_reactor_mk6") || path.contains("fusion_mk6") || path.contains("mk_6") || path.contains("mk6") || path.contains("mkvi")) return "⚛ Fusion Mk6";
            if (path.contains("extreme_chemical_reactor") || path.equals("ecr")) return "⚡ ECR";
            if (path.contains("incomprehensible_chemical_reactor") || path.equals("icr")) return "⚡ ICR";
            if (path.contains("large_chemical_reactor") || path.equals("lcr")) return "▦ LCR";
            if (path.contains("super_cracker") || path.contains("sdf")) return "⚡ SDF Cracker";
            if (path.contains("cracker")) return "▦ Cracker";
            if (path.contains("supreme")) return "⚡ Supreme";
            if (path.contains("nyinsane")) return "⚡ Nyinsane";
            if (path.contains("large_fluid_distillation") || path.contains("large_distillation")) return "▦ Large DT";
            if (path.contains("distillation_tower")) return "▦ Distillation";
            if (path.contains("yielding_exhaustor") || path.contains("yeast")) return "✦ Yeast";

            var item = ForgeRegistries.ITEMS.getValue(id);
            if (item != null && item != Items.AIR) {
                String name = item.getDescription().getString();
                name = name.replaceAll("\\[.*?\\]", "").trim();
                if (name.contains("Fusion Reactor")) {
                    if (name.contains("MK VI") || name.contains("Mk 6") || name.contains("Mk.6") || name.contains("MK 6") || name.contains("VI")) return "⚛ Fusion Mk6";
                    if (name.contains("MK V") || name.contains("Mk 5") || name.contains("Mk.5") || name.contains("MK 5") || name.contains("V")) return "⚛ Fusion Mk5";
                    if (name.contains("MK IV") || name.contains("Mk 4") || name.contains("Mk.4") || name.contains("MK 4") || name.contains("IV")) return "⚛ Fusion Mk4";
                    if (name.contains("MK III") || name.contains("Mk 3") || name.contains("Mk.3") || name.contains("MK 3") || name.contains("III")) return "⚛ Fusion Mk3";
                    if (name.contains("MK II") || name.contains("Mk 2") || name.contains("Mk.2") || name.contains("MK 2") || name.contains("II")) return "⚛ Fusion Mk2";
                    if (name.contains("MK I") || name.contains("Mk 1") || name.contains("Mk.1") || name.contains("MK 1") || name.contains("I")) return "⚛ Fusion Mk1";
                    return "⚛ Fusion";
                }
                if (name.contains("Auxiliary Booster") || name.contains("Auxiliary Fusion")) {
                    if (name.contains("III") || name.contains("3")) return "⚡ Aux Mk3";
                    if (name.contains("II") || name.contains("2")) return "⚡ Aux Mk2";
                    return "⚡ Aux Mk1";
                }
                if (name.contains("Reflector Fusion")) return "⚛ Reflector";
                if (name.startsWith("Advanced ")) name = "Adv. " + name.substring(9);
                else if (name.startsWith("Elite ")) name = "Elite " + name.substring(6);
                else if (name.startsWith("Ultimate ")) name = "Ult. " + name.substring(9);
                else if (name.startsWith("Material Processing ")) name = "Mat. Proc. " + name.substring(20);
                return "▦ " + name;
            }
            return "▦ " + id.getPath();
        }
    }

    /**
     * Dedicated renderer for GTCEu machine configuration dialog headers.
     * Delegated to TurbineHeader and HardwareStatus.
     */
    @OnlyIn(Dist.CLIENT)
    public static class HeaderRenderer {

        private final DialogState state;

        public HeaderRenderer(DialogState state) {
            this.state = state;
        }

        public void renderDialogHeader(GuiGraphics graphics, Font font, CoreModelNode node,
                                       int x, int y, int dialogW, int mouseX, int mouseY, float partialTicks,
                                       EditBox parallelBox, ClientGuiScreen parent) {
            renderDialogHeader(null, graphics, font, node, x, y, dialogW, mouseX, mouseY, partialTicks, parallelBox, parent);
        }

        public void renderDialogHeader(ClientDialogMachine dialog, GuiGraphics graphics, Font font, CoreModelNode node,
                                       int x, int y, int dialogW, int mouseX, int mouseY, float partialTicks,
                                       EditBox parallelBox, ClientGuiScreen parent) {
            if (CoreCatalogAddon.isTurbineMachine(node) && node.isMultiblock()) {
                TurbineHeader.renderTurbineDialogHeader(dialog, graphics, font, node, x, y, dialogW, mouseX, mouseY);
            } else if (CompatGregtechCombustion.isCombustionEngine(node)) {
                HardwareStatus.renderCombustionDialogHeader(dialog, graphics, font, node, x, y, dialogW, mouseX, mouseY, partialTicks, parallelBox, parent);
            } else if (node.isLiquidBoilerRecipe() || (CoreMods.getAdapterForNode(node) != null && CoreMods.getAdapterForNode(node).isBoilerRecipe(node))) {
                HardwareStatus.renderBoilerDialogHeader(dialog, graphics, font, node, x, y, dialogW, mouseX, mouseY);
            } else if (!node.isMultiblock()) {
                HardwareStatus.renderSteamModeDialogHeader(dialog, graphics, font, node, x, y, mouseX, mouseY);
            } else if (NodeCard.isFusionMachine(node)) {
                CoilFusionHeader.renderFusionReflectorHeader(dialog, graphics, font, node, x, y, dialogW, mouseX, mouseY, state);
            } else if (com.gtceu.calcboard.CompatStarTech.HellForge.isHellForge(node)) {
                CompatStarTechGui.renderHellForgeHeader(dialog, graphics, font, node, x, y, dialogW, mouseX, mouseY, state);
            } else if (NodeCard.isCoilMultiblock(node)) {
                CoilFusionHeader.renderCoilDialogHeader(dialog, graphics, font, node, x, y, dialogW, mouseX, mouseY, state);
            } else {
                HardwareStatus.renderGenericMultiblockControllerHeader(dialog, graphics, font, node, x, y, dialogW, mouseX, mouseY);
            }
        }

        public static String getMultiblockShortLabel(ResourceLocation id) {
            return HardwareStatus.getMultiblockShortLabel(id);
        }
    }

    /**
     * Encapsulates scroll, drag, and paging state for GTCEu machine configuration dialog headers.
     */
    @OnlyIn(Dist.CLIENT)
    public static class DialogState {

        private static int mbControllerScroll = 0;

        private double headerRow1ScrollX = 0;
        private double headerRow2ScrollX = 0;
        private double maxHeaderRow1ScrollX = 0;
        private double maxHeaderRow2ScrollX = 0;

        private boolean isDraggingHeader = false;
        private int draggingRow = 0;
        private double dragStartX = 0;
        private double dragStartScrollX = 0;
        private boolean hasDraggedHeader = false;

        public static void resetControllerScroll() {
            mbControllerScroll = 0;
        }

        public static int getMbControllerScroll() {
            return mbControllerScroll;
        }

        public static void setMbControllerScroll(int scroll) {
            mbControllerScroll = scroll;
        }

        public double getHeaderRow1ScrollX() {
            return headerRow1ScrollX;
        }

        public void setHeaderRow1ScrollX(double scrollX) {
            this.headerRow1ScrollX = scrollX;
        }

        public double getHeaderRow2ScrollX() {
            return headerRow2ScrollX;
        }

        public void setHeaderRow2ScrollX(double scrollX) {
            this.headerRow2ScrollX = scrollX;
        }

        public double getMaxHeaderRow1ScrollX() {
            return maxHeaderRow1ScrollX;
        }

        public void setMaxHeaderRow1ScrollX(double maxScrollX) {
            this.maxHeaderRow1ScrollX = maxScrollX;
        }

        public double getMaxHeaderRow2ScrollX() {
            return maxHeaderRow2ScrollX;
        }

        public void setMaxHeaderRow2ScrollX(double maxScrollX) {
            this.maxHeaderRow2ScrollX = maxScrollX;
        }

        public boolean isDraggingHeader() {
            return isDraggingHeader;
        }

        public void setDraggingHeader(boolean dragging) {
            this.isDraggingHeader = dragging;
        }

        public int getDraggingRow() {
            return draggingRow;
        }

        public void setDraggingRow(int row) {
            this.draggingRow = row;
        }

        public double getDragStartX() {
            return dragStartX;
        }

        public void setDragStartX(double x) {
            this.dragStartX = x;
        }

        public void setDragStartScrollX(double scrollX) {
            this.dragStartScrollX = scrollX;
        }

        public boolean hasDraggedHeader() {
            return hasDraggedHeader;
        }

        public void setHasDraggedHeader(boolean dragged) {
            this.hasDraggedHeader = dragged;
        }
    }

    /**
     * Dedicated GUI handler for GTCEu node card row 2 controls, badges, and click interactions.
     */
    @OnlyIn(Dist.CLIENT)
    public static class NodeCard {

        private final CompatGui.Generic fallbackHandler;

        public NodeCard(CompatGui.Generic fallbackHandler) {
            this.fallbackHandler = fallbackHandler;
        }

        public static boolean isFusionMachine(CoreModelNode node) {
            if (node == null) return false;
            return node.isFusion() || CompatGregtechHardware.Fusion.isFusion(node);
        }

        public static boolean isCoilMultiblock(CoreModelNode node) {
            if (node == null || !node.isMultiblock()) return false;
            if (isFusionMachine(node) || com.gtceu.calcboard.CompatStarTech.HellForge.isHellForge(node)) return false;
            if (node.getMachineIcon() != null) {
                return CoreCatalogMultiblocks.isCoilMultiblock(node.getMachineIcon())
                        || CompatGregtechHardware.CoilModifiers.getCoilMachineSpec(node.getMachineIcon()).kind() != CompatGregtechHardware.CoilModifiers.CoilMachineKind.GENERIC;
            }
            if (node.getMultiblockWorkstation() != null) {
                return CoreCatalogMultiblocks.isCoilMultiblock(node.getMultiblockWorkstation())
                        || CompatGregtechHardware.CoilModifiers.getCoilMachineSpec(node.getMultiblockWorkstation()).kind() != CompatGregtechHardware.CoilModifiers.CoilMachineKind.GENERIC;
            }
            if (CoreCatalogMultiblocks.isCoilRecipeCategory(node.getRecipeCategoryId())) return true;
            if (node.getRecipeTemperature() > 0) return true;
            return node.getProperties().get(CompatGregtech.Properties.EBF_TEMPERATURE) > 0;
        }

        public void renderCardControls(GuiGraphics graphics, Font font,
                                       CoreModelNode node, int x, int row2Y, int cardW, int mouseX, int mouseY,
                                       boolean isGlowing) {
            renderCardControls(null, graphics, font, node, x, row2Y, cardW, mouseX, mouseY, isGlowing);
        }

        public void renderCardControls(ClientGuiCard widget, GuiGraphics graphics, Font font,
                                       CoreModelNode node, int x, int row2Y, int cardW, int mouseX, int mouseY,
                                       boolean isGlowing) {
            List<com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button> buttons = (widget != null && widget.getTextCache() != null)
                    ? widget.getTextCache().getRow2Buttons()
                    : null;
            if (buttons != null && !buttons.isEmpty()) {
                for (com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button btn : buttons) {
                    int btnX = x + btn.relX();
                    boolean glow = btn.isGlowing() || (isGlowing && btn.role() == com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.CONFIG);
                    ClientRenderCard.drawBtn(graphics, font, btn.text(), btn.textWidth(), btnX, row2Y, btn.width(), 14, mouseX, mouseY, btn.color(), btn.isAlert(), glow);
                }
                return;
            }
            fallbackHandler.renderCardControls(widget, graphics, font, node, x, row2Y, cardW, mouseX, mouseY, isGlowing);
        }

        public void populateRow2Buttons(ClientGuiCard widget, Font font, CoreModelNode node, int cardW, boolean isOperational, List<com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button> buttons) {
            if (node.getEnergyType() == CoreModelTypes.Energy.NONE) {
                String bannerText = "~ " + Component.translatable("gui.gtcalcboard.energy_passive_banner").getString();
                int bannerW = cardW - 12;
                int textW = font.width(bannerText);
                buttons.add(new com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button(6, bannerW, bannerText, textW, 0xFF88D49E, false, false, com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.BANNER, null));
                return;
            }

            int nextRelX = 6;
            if (ClientDialogDetailsSections.BoilerThrottle.isBoiler(node)) {
                CoreModelTypes.BoilerTier boilerTier = CoreModelTypes.BoilerTier.getBoilerTier(node);
                String boilerText = boilerTier.getDisplayName();
                if (boilerTier.isMultiblock() && node.getBoilerThrottle() < 100) {
                    boilerText += " (" + node.getBoilerThrottle() + "%)";
                }
                int textW = font.width(boilerText);
                int tierBtnW = Math.max(54, textW + 8);
                int boilerColor = !isOperational ? 0xFFFF8888 : boilerTier.getColor();
                buttons.add(new com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button(nextRelX, tierBtnW, boilerText, textW, boilerColor, !isOperational, false, com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.TIER, null));
                nextRelX += tierBtnW + 4;
            } else if (isSteamNode(node)) {
                CoreModelTypes.SteamMode mode = (node.getSteamMode() != null && node.getSteamMode().isSteam()) ? node.getSteamMode() : CoreModelTypes.SteamMode.HIGH_PRESSURE;
                String prefix = node.isMultiblock() ? "▦ " : "";
                String steamText = prefix + mode.getDisplayName();
                int textW = font.width(steamText);
                int tierBtnW = Math.max(48, textW + 8);
                int steamColor = !isOperational ? 0xFFFF8888 : mode.getColor();
                buttons.add(new com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button(nextRelX, tierBtnW, steamText, textW, steamColor, !isOperational, false, com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.TIER, null));
                nextRelX += tierBtnW + 4;
            } else {
                CoreModelTypes.Voltage tier = node.getTargetTier();
                if (node.isLargeTurbine()) {
                    tier = CompatGregtechTurbines.getRotorHolderTier(node);
                    if (tier != null && (node.getTargetTier() == null || node.getTargetTier().ordinal() < tier.ordinal())) {
                        node.setTargetTier(tier);
                    }
                }
                CoreModelTypes.Voltage reqTier = CompatGregtechMachines.Validator.getRequiredRecipeTier(node);
                boolean isTierDeficit = (node.isGenerator() && node.isMultiblock() && CompatGregtechAddons.Compatibility.requiresEnergyHatch(node))
                        ? !CompatGregtechMachines.Validator.isGeneratorDynamoCapacitySufficient(node)
                        : (reqTier != null && tier != null && tier.ordinal() < reqTier.ordinal());
                int tierColor = (!isOperational || isTierDeficit) ? 0xFFFF8888 : (tier != null ? tier.getColor() : 0xFFFFFFFF);
                String prefix = node.isMultiblock() ? "▦ " : "";
                if (isTierDeficit) {
                    prefix += "⚠ ";
                }
                String tierName = prefix + (tier != null ? tier.getName() : "LV");
                int textW = font.width(tierName);
                int btnW = Math.max(32, textW + 8);
                buttons.add(new com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button(nextRelX, btnW, tierName, textW, tierColor, !isOperational || isTierDeficit, false, com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.TIER, null));
                nextRelX += btnW + 4;
            }

            CoreModelGraph graph = (widget != null && widget.getParent() != null) ? widget.getParent().getGraph() : (node != null ? node.getParentGraph() : null);
            List<CoreModelProps.Badge> badges = CoreModelProps.Badges.getBadgesForNode(node, graph);
            for (CoreModelProps.Badge badge : badges) {
                int textW = font.width(badge.text());
                int badgeW = textW + 8;
                if (nextRelX + badgeW > cardW - 46) break;
                int badgeColor = (!isOperational && !badge.isWarning()) ? 0xFFFF8888 : badge.outlineColor();
                buttons.add(new com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button(nextRelX, badgeW, badge.text(), textW, badgeColor, !isOperational || badge.isWarning(), false, com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.BADGE, badge));
                nextRelX += badgeW + 3;
            }

            if (node.isGenerator()) {
                populateGeneratorButtons(node, cardW, isOperational, nextRelX, font, buttons);
            } else {
                populateConsumerButtons(node, cardW, isOperational, nextRelX, font, buttons);
            }
        }

        private void populateGeneratorButtons(CoreModelNode node, int cardW, boolean isOperational, int nextRelX, Font font, List<com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button> buttons) {
            if (!node.isFusion()) {
                String genBadge = Component.translatable("gui.gtcalcboard.gen_badge").getString();
                int genTextW = font.width(genBadge);
                int genW = Math.max(28, genTextW + 4);
                if (nextRelX + genW <= cardW - 46) {
                    int genColor = !isOperational ? 0xFFFF8888 : 0xFF55FF88;
                    buttons.add(new com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button(nextRelX, genW, genBadge, genTextW, genColor, !isOperational, false, com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.GEN, null));
                    nextRelX += genW + 3;
                }
            }
            if (node.isLargeTurbine()) {
                populateRotorButtons(node, cardW, isOperational, nextRelX, font, buttons);
            } else {
                String dynamoPar = "⚙ " + node.getParallel() + "x";
                if (!node.getAddons().isEmpty()) {
                    dynamoPar += " (+" + node.getAddons().size() + ")";
                }
                int parTextW = font.width(dynamoPar);
                int parW = Math.max(46, (cardW - 6) - nextRelX);
                int configColor = !node.getAddons().isEmpty() ? 0xFF55FFFF : 0xFF58D3FF;
                buttons.add(new com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button(nextRelX, parW, dynamoPar, parTextW, configColor, !isOperational, false, com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.CONFIG, null));
            }
        }

        private void populateRotorButtons(CoreModelNode node, int cardW, boolean isOperational, int nextRelX, Font font, List<com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button> buttons) {
            int activeEff = node.getRotorEfficiency();
            for (CoreCatalogAddon a : node.getAddons()) {
                if (a.getCategory() == CoreCatalogAddon.Category.ROTOR) {
                    activeEff = (int) Math.round(a.getDurationMultiplier() * 100.0);
                    break;
                }
            }
            String rotorText = "⚙ " + activeEff + "%";
            if (!isOperational) {
                rotorText = "⚙ ⚠ " + activeEff + "%";
            } else if (node.getTotalParallel() > 1) {
                rotorText = "⚙ " + node.getTotalParallel() + "x (" + activeEff + "%)";
            } else {
                long nonRotorAddons = node.getAddons().stream().filter(a -> a.getCategory() != CoreCatalogAddon.Category.ROTOR).count();
                if (nonRotorAddons > 0) {
                    rotorText += " (+" + nonRotorAddons + ")";
                }
            }
            int rotorTextW = font.width(rotorText);
            int rotorW = Math.max(46, (cardW - 6) - nextRelX);
            int rotorColor = !isOperational ? 0xFFFF4444 : 0xFFFFAA00;
            buttons.add(new com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button(nextRelX, rotorW, rotorText, rotorTextW, rotorColor, !isOperational, false, com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.CONFIG, null));
        }

        private void populateConsumerButtons(CoreModelNode node, int cardW, boolean isOperational, int nextRelX, Font font, List<com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button> buttons) {
            boolean isSteam = isSteamNode(node);
            if (!node.isFusion() && node.getEnergyType() != CoreModelTypes.Energy.HEAT_OR_SELF && !isSteam) {
                String ocKey = node.getOverclockMode() == CoreModelTypes.Overclock.PERFECT ? "gui.gtcalcboard.oc_perf" : "gui.gtcalcboard.oc_std";
                String ocText = Component.translatable(ocKey).getString();
                int ocTextW = font.width(ocText);
                int ocW = Math.max(50, ocTextW + 6);
                int ocColor = !isOperational ? 0xFFFF8888 : (node.getOverclockMode() == CoreModelTypes.Overclock.PERFECT ? 0xFF55FF55 : 0xFFAAAAAA);
                if (nextRelX + ocW <= cardW - 46) {
                    buttons.add(new com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button(nextRelX, ocW, ocText, ocTextW, ocColor, !isOperational, false, com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.OC, null));
                    nextRelX += ocW + 3;
                }
            }
            String parLabel = CompatGregtechCombustion.isCombustionEngine(node)
                    ? "⚙ 1x"
                    : "⚙ " + node.getTotalParallel() + "x";
            if (!node.getAddons().isEmpty()) {
                parLabel += " (+" + node.getAddons().size() + ")";
            }
            int parTextW = font.width(parLabel);
            int parW = Math.max(46, (cardW - 6) - nextRelX);
            int configColor = !node.getAddons().isEmpty() ? 0xFF55FFFF : 0xFF58D3FF;
            buttons.add(new com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button(nextRelX, parW, parLabel, parTextW, configColor, !isOperational, false, com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.CONFIG, null));
        }

        public boolean handleControlClick(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY, int button) {
            if (node == null) return false;
            if (hasCachedButtons(widget)) {
                if (handleClickCachedButtons(widget, node, mouseX, mouseY)) {
                    return true;
                }
            } else if (handleClickUncachedBadges(widget, node, mouseX, mouseY)) {
                return true;
            }
            return fallbackHandler.handleControlClick(widget, node, mouseX, mouseY, button);
        }

        private boolean handleClickCachedButtons(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY) {
            if (widget == null || widget.getTextCache() == null) return false;
            int x = (int) node.getPosX();
            int row2Y = (int) node.getPosY() + 20 + 6 + 18;
            for (var btn : widget.getTextCache().getRow2Buttons()) {
                if (tryClickRow2Button(widget, node, btn, x, row2Y, mouseX, mouseY)) {
                    return true;
                }
            }
            return false;
        }

        private boolean handleClickUncachedBadges(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY) {
            int x = (int) node.getPosX();
            int row2Y = (int) node.getPosY() + 20 + 6 + 18;
            if (mouseY < row2Y || mouseY > row2Y + 14) return false;
            int nextCtrlX = calculateTierButtonEndX(node, x);
            CoreModelGraph graph = (widget != null && widget.getParent() != null) ? widget.getParent().getGraph() : node.getParentGraph();
            List<CoreModelProps.Badge> badges = CoreModelProps.Badges.getBadgesForNode(node, graph);
            for (CoreModelProps.Badge badge : badges) {
                int badgeW = safeFontWidth(badge.text(), 30) + 8;
                if (nextCtrlX + badgeW > x + node.getCardWidth() - 46) break;
                if (mouseX >= nextCtrlX && mouseX <= nextCtrlX + badgeW) {
                    return triggerBadgeClick(widget, badge) || handleSpecialBadgeClick(widget, node, badge);
                }
                nextCtrlX += badgeW + 3;
            }
            return false;
        }

        private boolean tryClickRow2Button(ClientGuiCard widget, CoreModelNode node, com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button btn, int x, int row2Y, double mouseX, double mouseY) {
            int btnX = x + btn.relX();
            if (mouseX < btnX || mouseX > btnX + btn.width() || mouseY < row2Y || mouseY > row2Y + 14) {
                return false;
            }
            if (btn.role() != com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.BADGE || btn.badge() == null) {
                return false;
            }
            return triggerBadgeClick(widget, btn.badge()) || handleSpecialBadgeClick(widget, node, btn.badge());
        }

        private int calculateTierButtonEndX(CoreModelNode node, int x) {
            if (ClientDialogDetailsSections.BoilerThrottle.isBoiler(node)) {
                CoreModelTypes.BoilerTier boilerTier = CoreModelTypes.BoilerTier.getBoilerTier(node);
                String boilerText = boilerTier.getDisplayName();
                if (boilerTier.isMultiblock() && node.getBoilerThrottle() < 100) {
                    boilerText += " (" + node.getBoilerThrottle() + "%)";
                }
                int tierBtnW = Math.max(54, safeFontWidth(boilerText, 46) + 8);
                return x + 6 + tierBtnW + 4;
            } else if (node.getSteamMode() != null && node.getSteamMode().isSteam()) {
                String prefix = node.isMultiblock() ? "▦ " : "";
                String steamText = prefix + node.getSteamMode().getDisplayName();
                int tierBtnW = Math.max(48, safeFontWidth(steamText, 40) + 8);
                return x + 6 + tierBtnW + 4;
            } else {
                CoreModelTypes.Voltage tier = node.getTargetTier();
                String tierText = (tier != null ? tier.getName() : "LV");
                if (node.isMultiblock()) tierText = "▦ " + tierText;
                int tierBtnW = Math.max(32, safeFontWidth(tierText, 24) + 8);
                return x + 6 + tierBtnW + 4;
            }
        }

        private boolean handleSpecialBadgeClick(ClientGuiCard widget, CoreModelNode node, CoreModelProps.Badge badge) {
            widget.commitCountEdit();
            if (badge.text().startsWith("♨")) {
                CompatGregtechHardware.Coils.cycleCoil(node);
                playButtonClickSound();
                refreshWidgetAndFrame(widget, node);
                return true;
            } else if (badge.text().startsWith("✦") || (badge.text().contains("T") && badge.text().contains("⚠"))) {
                CompatGregtechHardware.Reflectors.cycleReflector(node);
                playButtonClickSound();
                refreshWidgetAndFrame(widget, node);
                return true;
            }
            return false;
        }

        private void playButtonClickSound() {
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.2F)
            );
        }

        private void refreshWidgetAndFrame(ClientGuiCard widget, CoreModelNode node) {
            widget.invalidateCache();
            if (widget.getParent() == null) return;
            if (node != null && node.isCompoundNode() && widget.getParent().getGraph() != null) {
                widget.getParent().getGraph().syncCompoundParameters(node);
                widget.getParent().rebuildBoardWidgets();
            }
            var frame = widget.getParent().getGraph().findFrameEnclosingNode(node);
            if (frame != null && frame.isSharedMachineFrame()) {
                frame.syncHardwareConfig(node, widget.getParent().getGraph());
                widget.getParent().rebuildBoardWidgets();
            }
            widget.getParent().markSummaryDirty();
        }

        private boolean triggerBadgeClick(ClientGuiCard widget, CoreModelProps.Badge badge) {
            if (badge.onClick() == null) return false;
            widget.commitCountEdit();
            badge.onClick().run();
            playButtonClickSound();
            refreshWidgetAndFrame(widget, widget.getNode());
            notifyWidgetParentUpdated(widget);
            return true;
        }

        private void notifyWidgetParentUpdated(ClientGuiCard widget) {
            if (widget.getParent() == null) return;
            if (widget.getNode() != null && widget.getNode().isBaseNode() && widget.getParent().getGraph() != null) {
                widget.getParent().getGraph().setBaseNode(widget.getNode());
            }
            widget.getParent().rebuildBoardWidgets();
            widget.getParent().markSummaryDirty();
        }

        public boolean isTierOrSpeedControlHovered(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY) {
            if (node == null) return false;
            if (hasCachedButtons(widget)) {
                return isCachedButtonHovered(widget, node, mouseX, mouseY,
                        btn -> btn.role() == com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.TIER
                                || btn.role() == com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.BANNER);
            }
            return fallbackHandler.isTierOrSpeedControlHovered(widget, node, mouseX, mouseY);
        }

        public boolean isSecondaryControlHovered(CoreModelNode node, double mouseX, double mouseY) {
            return isSecondaryControlHovered(null, node, mouseX, mouseY);
        }

        public boolean isSecondaryControlHovered(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY) {
            if (node == null || node.isGenerator() || node.isFusion() || node.getEnergyType() == CoreModelTypes.Energy.HEAT_OR_SELF || node.getEnergyType() == CoreModelTypes.Energy.NONE || (node.getSteamMode() != null && node.getSteamMode().isSteam())) return false;
            if (hasCachedButtons(widget)) {
                return isCachedButtonHovered(widget, node, mouseX, mouseY,
                        btn -> btn.role() == com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.OC);
            }
            return fallbackHandler.isSecondaryControlHovered(widget, node, mouseX, mouseY);
        }

        public boolean isMachineConfigHovered(CoreModelNode node, double mouseX, double mouseY) {
            return isMachineConfigHovered(null, node, mouseX, mouseY);
        }

        public boolean isMachineConfigHovered(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY) {
            if (node == null || node.getEnergyType() == CoreModelTypes.Energy.NONE) return false;
            if (hasCachedButtons(widget)) {
                return isCachedButtonHovered(widget, node, mouseX, mouseY,
                        btn -> btn.role() == com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.CONFIG);
            }
            return fallbackHandler.isMachineConfigHovered(widget, node, mouseX, mouseY);
        }

        private static boolean hasCachedButtons(ClientGuiCard widget) {
            return widget != null && widget.getTextCache() != null && !widget.getTextCache().getRow2Buttons().isEmpty();
        }

        private static boolean isCachedButtonHovered(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY,
                                                     java.util.function.Predicate<com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button> filter) {
            int x = (int) node.getPosX();
            int row2Y = (int) node.getPosY() + 20 + 6 + 18;
            for (var btn : widget.getTextCache().getRow2Buttons()) {
                if (!filter.test(btn)) continue;
                int bx = x + btn.relX();
                if (mouseX >= bx && mouseX <= bx + btn.width() && mouseY >= row2Y && mouseY <= row2Y + 14) {
                    return true;
                }
            }
            return false;
        }

        public static boolean isSteamNode(CoreModelNode node) {
            if (node == null) return false;
            if (node.isMultiblock()) {
                return CoreCatalogMultiblocks.isSteamMultiblock(node);
            }
            return node.getSteamMode() != null && node.getSteamMode().isSteam();
        }

        protected static int safeFontWidth(String text, int defaultWidth) {
            try {
                if (Minecraft.getInstance() != null && Minecraft.getInstance().font != null) {
                    return Minecraft.getInstance().font.width(text);
                }
            } catch (Throwable ignored) {
            }
            return defaultWidth;
        }
    }

    /**
     * Dedicated renderer for GTCEu large turbine header controls, rotor parameters, and lifespans.
     */
    @OnlyIn(Dist.CLIENT)
    public static final class TurbineHeader {

        private TurbineHeader() {}

        public static void renderTurbineDialogHeader(ClientDialogMachine dialog, GuiGraphics graphics, Font font, CoreModelNode node,
                                                     int x, int y, int dialogW, int mouseX, int mouseY) {
            String rName = node.getRotorName();
            if (rName == null || rName.isEmpty() || rName.startsWith("Standard")) {
                rName = Component.translatable("gui.gtcalcboard.rotor.standard").getString();
            }
            int eff = node.getRotorEfficiency();
            int pwr = node.getRotorPower();
            int holderBonus = CompatGregtechTurbines.getTurbineHolderEfficiencyBonus(node);
            int totalEff = CompatGregtechTurbines.getTotalTurbineEfficiency(node);

            CoreModelTypes.Voltage holderTier = CompatGregtechTurbines.getRotorHolderTier(node);
            CoreModelTypes.Voltage dynamoTier = CompatGregtechTurbines.getDynamoTier(node);
            int dynamoAmps = CompatGregtechTurbines.getDynamoAmperage(node);

            int pmax = CompatGregtechPower.getMaxParallelCapacity(node);
            boolean isDynamoBottleneck = CompatGregtechTurbines.isDynamoBottleneck(node);
            String pmaxText = isDynamoBottleneck ? ("⚡ Pmax: " + pmax + " ⚠") : ("⚡ Pmax: " + pmax);
            int pmaxBtnW = Math.max(70, font.width(pmaxText) + 8);
            int pmaxBtnX = x + dialogW - 10 - pmaxBtnW;
            boolean pmaxHover = mouseX >= pmaxBtnX && mouseX <= pmaxBtnX + pmaxBtnW && mouseY >= y + 28 && mouseY <= y + 42;

            int pmaxBg = isDynamoBottleneck ? (pmaxHover ? 0xFF5A3C1A : 0xFF3D2A14) : (pmaxHover ? 0xFF2A5288 : 0xFF1C304A);
            int pmaxBorder = isDynamoBottleneck ? (pmaxHover ? 0xFFFFCC00 : 0xFFFFAA00) : (pmaxHover ? 0xFF58D3FF : 0xFF35587A);
            int pmaxTextColor = isDynamoBottleneck ? (pmaxHover ? 0xFFFFF0A0 : 0xFFFFD080) : (pmaxHover ? 0xFF58D3FF : 0xFFB0D0FF);

            graphics.fill(pmaxBtnX, y + 28, pmaxBtnX + pmaxBtnW, y + 42, pmaxBg);
            graphics.renderOutline(pmaxBtnX, y + 28, pmaxBtnW, 14, pmaxBorder);
            graphics.drawCenteredString(font, pmaxText, pmaxBtnX + pmaxBtnW / 2, y + 31, pmaxTextColor);

            int resetBtnW = Math.max(48, font.width("↺ " + Component.translatable("gui.gtcalcboard.rotor.reset_btn").getString()) + 8);
            int resetBtnX = pmaxBtnX - 4 - resetBtnW;
            boolean resetHover = mouseX >= resetBtnX && mouseX <= resetBtnX + resetBtnW && mouseY >= y + 28 && mouseY <= y + 42;
            graphics.fill(resetBtnX, y + 28, resetBtnX + resetBtnW, y + 42, resetHover ? 0xFF3E485A : 0xFF242A35);
            graphics.renderOutline(resetBtnX, y + 28, resetBtnW, 14, resetHover ? 0xFF58D3FF : 0xFF4A556B);
            graphics.drawCenteredString(font, "↺ " + Component.translatable("gui.gtcalcboard.rotor.reset_btn").getString(), resetBtnX + resetBtnW / 2, y + 31, 0xFFFFFFFF);

            int maxRotorInfoW = resetBtnX - (x + 10) - 6;
            String rotorInfo = "§6~ §f" + rName + " §7| §b⏱ " + eff + "% §e⚡ " + pwr + "%";
            if (holderBonus > 0) {
                rotorInfo += " §a(+" + holderBonus + "% -> " + totalEff + "%)";
            }
            rotorInfo += formatRotorLifespan(node, false);
            if (font.width(rotorInfo) > maxRotorInfoW) {
                String shortRName = rName.replace("Turbine Rotor", "Rotor");
                rotorInfo = "§6~ §f" + shortRName + " §7| §b⏱" + eff + "% §e⚡" + pwr + "%";
                if (holderBonus > 0) {
                    rotorInfo += " §a(+" + holderBonus + "%→" + totalEff + "%)";
                }
                rotorInfo += formatRotorLifespan(node, true);
                if (font.width(rotorInfo) > maxRotorInfoW) {
                    rotorInfo = font.plainSubstrByWidth(rotorInfo, Math.max(16, maxRotorInfoW - font.width("..."))) + "...";
                }
            }
            boolean rotorInfoHover = mouseX >= x + 10 && mouseX <= resetBtnX - 4 && mouseY >= y + 28 && mouseY <= y + 42;
            graphics.drawString(font, rotorInfo, x + 10, y + 31, 0xFFFFFFFF, false);

            int btnY = y + 46;
            int curX = x + 10;
            int gap = 4;

            int holderBtnW = 100;
            boolean holderHover = mouseX >= curX && mouseX <= curX + holderBtnW && mouseY >= btnY && mouseY <= btnY + 16;
            graphics.fill(curX, btnY, curX + holderBtnW, btnY + 16, holderHover ? 0xFF2A3548 : 0xFF1E2430);
            graphics.renderOutline(curX, btnY, holderBtnW, 16, holderHover ? 0xFF58D3FF : 0xFF3D4B60);
            graphics.drawCenteredString(font, Component.translatable("gui.gtcalcboard.config.turbine_holder_tier", holderTier.getFormatCode() + holderTier.getName()).getString(), curX + holderBtnW / 2, btnY + 4, 0xFFFFFFFF);
            curX += holderBtnW + gap;

            int dynamoTierBtnW = 100;
            boolean dynamoHover = mouseX >= curX && mouseX <= curX + dynamoTierBtnW && mouseY >= btnY && mouseY <= btnY + 16;
            int dynamoBorder = isDynamoBottleneck ? (dynamoHover ? 0xFFFFCC00 : 0xFFFFAA00) : (dynamoHover ? 0xFF58D3FF : 0xFF3D4B60);
            graphics.fill(curX, btnY, curX + dynamoTierBtnW, btnY + 16, dynamoHover ? 0xFF2A3548 : 0xFF1E2430);
            graphics.renderOutline(curX, btnY, dynamoTierBtnW, 16, dynamoBorder);
            graphics.drawCenteredString(font, Component.translatable("gui.gtcalcboard.config.turbine_dynamo_tier", dynamoTier.getFormatCode() + dynamoTier.getName()).getString(), curX + dynamoTierBtnW / 2, btnY + 4, 0xFFFFFFFF);
            curX += dynamoTierBtnW + gap;

            int dynamoAmpsBtnW = 70;
            boolean ampsHover = mouseX >= curX && mouseX <= curX + dynamoAmpsBtnW && mouseY >= btnY && mouseY <= btnY + 16;
            int ampsBorder = isDynamoBottleneck ? (ampsHover ? 0xFFFFCC00 : 0xFFFFAA00) : (ampsHover ? 0xFF58D3FF : 0xFF3D4B60);
            graphics.fill(curX, btnY, curX + dynamoAmpsBtnW, btnY + 16, ampsHover ? 0xFF2A3548 : 0xFF1E2430);
            graphics.renderOutline(curX, btnY, dynamoAmpsBtnW, 16, ampsBorder);
            graphics.drawCenteredString(font, Component.translatable("gui.gtcalcboard.config.turbine_dynamo_amps", dynamoAmps).getString(), curX + dynamoAmpsBtnW / 2, btnY + 4, 0xFFFFE066);
            curX += dynamoAmpsBtnW + gap;

            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
            boolean supportsBoost = adapter != null && adapter.supportsBoosterControl(node);
            boolean boostHover = false;
            if (supportsBoost) {
                Component boostComp = adapter.getBoosterDisplayComponent(node);
                String boostText = boostComp != null ? boostComp.getString() : "";

                int boostBtnW = Math.max(105, font.width(boostText) + 8);
                boostHover = mouseX >= curX && mouseX <= curX + boostBtnW && mouseY >= btnY && mouseY <= btnY + 16;
                int boostBg = adapter.getBoosterBackgroundColor(node, boostHover);
                int boostBorder = adapter.getBoosterBorderColor(node, boostHover);
                int boostTextColor = adapter.getBoosterTextColor(node, boostHover);
                graphics.fill(curX, btnY, curX + boostBtnW, btnY + 16, boostBg);
                graphics.renderOutline(curX, btnY, boostBtnW, 16, boostBorder);
                graphics.drawCenteredString(font, boostText, curX + boostBtnW / 2, btnY + 4, boostTextColor);
            }

            renderTurbineTooltips(dialog, graphics, font, node, mouseX, mouseY, pmax, isDynamoBottleneck,
                    pmaxHover, dynamoHover, ampsHover, rotorInfoHover, boostHover, supportsBoost, adapter,
                    rName, eff, pwr, holderBonus, totalEff);
        }

        private static void renderTurbineTooltips(
                ClientDialogMachine dialog, GuiGraphics graphics, Font font, CoreModelNode node,
                int mouseX, int mouseY, int pmax, boolean isDynamoBottleneck,
                boolean pmaxHover, boolean dynamoHover, boolean ampsHover, boolean rotorInfoHover,
                boolean boostHover, boolean supportsBoost, CoreMods.Adapter adapter,
                String rName, int eff, int pwr, int holderBonus, int totalEff) {
            if (pmaxHover) {
                List<Component> tt = new ArrayList<>();
                tt.add(Component.literal("§6⚡ " + Component.translatable("gui.gtcalcboard.config.pmax_title").getString() + ": §f" + pmax + "x"));
                if (isDynamoBottleneck) {
                    double holderCap = CompatGregtechTurbines.getRotorHolderCapacity(node);
                    double dynamoCap = CompatGregtechTurbines.getDynamoMaxCapacity(node);
                    int holderPmax = CompatGregtechTurbines.getRotorHolderMaxParallel(node);
                    tt.add(Component.literal("§c" + Component.translatable("gui.gtcalcboard.tooltip.pmax_dynamo_limited").getString()));
                    tt.add(Component.literal(String.format(Locale.ROOT, "§7" + Component.translatable("gui.gtcalcboard.tooltip.pmax_holder_cap").getString(), ClientGuiFormat.formatCompactNumber(holderCap), holderPmax)));
                    tt.add(Component.literal(String.format(Locale.ROOT, "§7" + Component.translatable("gui.gtcalcboard.tooltip.pmax_dynamo_cap").getString(), ClientGuiFormat.formatCompactNumber(dynamoCap), pmax)));
                    tt.add(Component.literal("§a" + Component.translatable("gui.gtcalcboard.tooltip.pmax_dynamo_tip").getString()));
                } else {
                    double cap = CompatGregtechTurbines.getGeneratorMaxEUt(node);
                    tt.add(Component.literal("§a" + Component.translatable("gui.gtcalcboard.tooltip.pmax_fully_utilized").getString()));
                    tt.add(Component.literal(String.format(Locale.ROOT, "§7" + Component.translatable("gui.gtcalcboard.tooltip.pmax_max_cap").getString(), ClientGuiFormat.formatCompactNumber(cap))));
                }
                HardwareStatus.showTooltip(dialog, graphics, font, tt, mouseX, mouseY);
            } else if ((dynamoHover || ampsHover) && isDynamoBottleneck) {
                List<Component> tt = new ArrayList<>();
                double holderCap = CompatGregtechTurbines.getRotorHolderCapacity(node);
                double dynamoCap = CompatGregtechTurbines.getDynamoMaxCapacity(node);
                tt.add(Component.literal(String.format(Locale.ROOT, "§c" + Component.translatable("gui.gtcalcboard.tooltip.pmax_dynamo_bottleneck_hatch").getString(), ClientGuiFormat.formatCompactNumber(dynamoCap), ClientGuiFormat.formatCompactNumber(holderCap))));
                HardwareStatus.showTooltip(dialog, graphics, font, tt, mouseX, mouseY);
            } else if (rotorInfoHover) {
                List<Component> tt = new ArrayList<>();
                tt.add(Component.literal("§6~ §f" + rName));
                tt.add(Component.literal(String.format(Locale.ROOT, "§7" + Component.translatable("gui.gtcalcboard.addon.rotor.efficiency").getString(), eff + "%")));
                tt.add(Component.literal(String.format(Locale.ROOT, "§7" + Component.translatable("gui.gtcalcboard.addon.rotor.power").getString(), pwr + "%")));
                if (holderBonus > 0) {
                    tt.add(Component.literal("§a+ " + Component.translatable("gui.gtcalcboard.config.holder_bonus_tooltip", holderBonus + "%", totalEff + "%").getString()));
                }
                if (CompatGregtechTurbines.hasRotorAddon(node)) {
                    appendRotorLifespanTooltip(tt, node);
                }
                HardwareStatus.showTooltip(dialog, graphics, font, tt, mouseX, mouseY);
            } else if (boostHover && supportsBoost && adapter != null) {
                List<Component> tt = new ArrayList<>();
                adapter.buildBoosterTooltip(node, tt);
                if (!tt.isEmpty()) {
                    HardwareStatus.showTooltip(dialog, graphics, font, tt, mouseX, mouseY);
                }
            }
        }

        public static String formatRotorLifespan(CoreModelNode node, boolean compact) {
            if (!CompatGregtechTurbines.hasRotorAddon(node)) return "";
            double lifespanHours = CompatGregtechTurbines.calculateRotorLifespanHours(node);
            if (Double.isInfinite(lifespanHours) || lifespanHours <= 0) return "";
            return compact
                    ? String.format(Locale.ROOT, " §7| §6⌛%.1fh", lifespanHours)
                    : String.format(Locale.ROOT, " §7| §6⌛ %.1fh", lifespanHours);
        }

        public static void appendRotorLifespanTooltip(List<Component> tt, CoreModelNode node) {
            double wearPerSec = CompatGregtechTurbines.calculateRotorWearPerSecond(node);
            double lifespanHours = CompatGregtechTurbines.calculateRotorLifespanHours(node);
            double replacementRate = CompatGregtechTurbines.calculateRotorReplacementRatePerHour(node);
            tt.add(Component.literal("§8§m------------------------"));
            tt.add(Component.literal(String.format(Locale.ROOT, "§7" + Component.translatable("gui.gtcalcboard.tooltip.rotor_wear_rate").getString() + ": §c-%,.2f dmg/s", wearPerSec)));
            if (Double.isInfinite(lifespanHours) || lifespanHours <= 0) return;
            tt.add(Component.literal(String.format(Locale.ROOT, "§7" + Component.translatable("gui.gtcalcboard.tooltip.rotor_lifespan").getString() + ": §e%,.2f h", lifespanHours)));
            if (replacementRate > 0) {
                tt.add(Component.literal(String.format(Locale.ROOT, "§7" + Component.translatable("gui.gtcalcboard.tooltip.rotor_replacement_rate").getString() + ": §6%,.4f /h", replacementRate)));
            }
        }
    }
}
