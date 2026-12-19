package com.gtceu.calcboard;

import java.io.File;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
 * Registry for client-side {@link Handler} instances.
 */
@OnlyIn(Dist.CLIENT)
public final class CompatGui {

    private static final Map<String, Handler> HANDLERS = new HashMap<>();
    private static final Handler FALLBACK_HANDLER = new Generic();

    static {
        register(new CompatGregtechGui());
        register(new CompatCreateGui());
        register(new CompatDieselGui());
        register(new CompatNewAgeGui());
        register(new CompatSteamGui());
        register(new CompatThermalGui());
        register(new Vanilla());

        var gtHandler = HANDLERS.get("gtceu");
        if (gtHandler != null) {
            HANDLERS.put("start_core", gtHandler);
            HANDLERS.put("gtceu_start", gtHandler);
            HANDLERS.put("start", gtHandler);
            HANDLERS.put("star_technology", gtHandler);
        }
    }

    private CompatGui() {}

    public static void register(Handler handler) {
        if (handler != null && handler.getModId() != null) {
            HANDLERS.put(handler.getModId(), handler);
        }
    }

    public static Handler getHandler(String modId) {
        if (modId == null) return FALLBACK_HANDLER;
        return HANDLERS.getOrDefault(modId, FALLBACK_HANDLER);
    }

    public static Handler getHandlerForNode(CoreModelNode node) {
        if (node == null) return FALLBACK_HANDLER;

        var adapter = CoreMods.getAdapterForNode(node);
        if (adapter != null) {
            Handler handler = HANDLERS.get(adapter.getModId());
            if (handler != null) return handler;
            if (adapter instanceof com.gtceu.calcboard.CompatGregtech) {
                return HANDLERS.getOrDefault("gtceu", FALLBACK_HANDLER);
            }
        }

        if (node.getMachineIcon() != null) {
            String ns = node.getMachineIcon().getNamespace();
            Handler handler = HANDLERS.get(ns);
            if (handler != null) return handler;
            if (ns.equals("start_core") || ns.equals("gtceu_start") || ns.equals("start") || ns.equals("star_technology")) {
                return HANDLERS.getOrDefault("gtceu", FALLBACK_HANDLER);
            }
        }

        return FALLBACK_HANDLER;
    }

    /**
     * Client-only Service Provider Interface (SPI) for GUI rendering, card controls,
     * and dialog interaction handling of machine nodes.
     */
    @OnlyIn(Dist.CLIENT)
    public interface Handler {

        String getModId();

        /**
         * Precomputes Row 2 control buttons for caching in ClientRenderCard.TextCache.
         */
        default void populateRow2Buttons(ClientGuiCard widget, Font font, CoreModelNode node, int cardW, boolean isOperational, List<ClientRenderCard.TextCache.Row2Button> buttons) {}

        /**
         * Renders row 2 machine controls (tiers, speeds, overclock modes, generator badges, parallel buttons).
         */
        void renderCardControls(GuiGraphics graphics, Font font, CoreModelNode node, int x, int row2Y, int cardW, int mouseX, int mouseY, boolean isGlowing);

        default void renderCardControls(ClientGuiCard widget, GuiGraphics graphics, Font font, CoreModelNode node, int x, int row2Y, int cardW, int mouseX, int mouseY, boolean isGlowing) {
            List<ClientRenderCard.TextCache.Row2Button> buttons = (widget != null && widget.getTextCache() != null)
                    ? widget.getTextCache().getRow2Buttons()
                    : null;
            if (buttons != null && !buttons.isEmpty()) {
                for (ClientRenderCard.TextCache.Row2Button btn : buttons) {
                    int btnX = x + btn.relX();
                    boolean glow = btn.isGlowing() || (isGlowing && btn.role() == ClientRenderCard.TextCache.Row2Button.ButtonRole.CONFIG);
                    ClientRenderCard.drawBtn(graphics, font, btn.text(), btn.textWidth(), btnX, row2Y, btn.width(), 14, mouseX, mouseY, btn.color(), btn.isAlert(), glow);
                }
                return;
            }
            renderCardControls(graphics, font, node, x, row2Y, cardW, mouseX, mouseY, isGlowing);
        }

        /**
         * Handles clicking on row 2 controls for this node.
         */
        boolean handleControlClick(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY, int button);

        /**
         * Handles mouse wheel scrolling on row 2 controls for this node.
         */
        default boolean handleControlScroll(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY, double delta) {
            return false;
        }

        /**
         * Renders Section 1 (Top Header / Machine Base Settings) inside ClientDialogMachine.
         */
        default void renderDialogHeader(ClientDialogMachine dialog, GuiGraphics graphics, Font font, CoreModelNode node, int x, int y, int dialogW,
                                        int mouseX, int mouseY, float partialTicks,
                                        EditBox parallelBox, ClientGuiScreen parent) {
            renderDialogHeader(graphics, font, node, x, y, dialogW, mouseX, mouseY, partialTicks, parallelBox, parent);
        }

        /**
         * Renders Section 1 (Top Header / Machine Base Settings) inside ClientDialogMachine (legacy fallback).
         */
        default void renderDialogHeader(GuiGraphics graphics, Font font, CoreModelNode node, int x, int y, int dialogW,
                                        int mouseX, int mouseY, float partialTicks,
                                        EditBox parallelBox, ClientGuiScreen parent) {}

        /**
         * Handles clicks on Section 1 controls inside ClientDialogMachine.
         */
        default boolean handleDialogHeaderClick(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                                                double mouseX, double mouseY, int button,
                                                EditBox parallelBox, ClientGuiScreen parent) {
            return false;
        }

        /**
         * Handles mouse drag on Section 1 header inside ClientDialogMachine.
         */
        default boolean handleDialogHeaderDrag(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                                               double mouseX, double mouseY, int button, double dragX, double dragY) {
            return false;
        }

        /**
         * Handles mouse release on Section 1 header inside ClientDialogMachine.
         */
        default boolean handleDialogHeaderRelease(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                                                  double mouseX, double mouseY, int button,
                                                  EditBox parallelBox, ClientGuiScreen parent) {
            return false;
        }

        /**
         * Handles mouse wheel scroll on Section 1 header inside ClientDialogMachine.
         */
        default boolean handleDialogHeaderScroll(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                                                 double mouseX, double mouseY, double delta) {
            return false;
        }

        /**
         * Checks if the primary tier / speed selector button on row 2 is hovered.
         */
        default boolean isTierOrSpeedControlHovered(CoreModelNode node, double mouseX, double mouseY) {
            return false;
        }

        default boolean isTierOrSpeedControlHovered(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY) {
            return isTierOrSpeedControlHovered(node, mouseX, mouseY);
        }

        /**
         * Checks if the secondary mode button (e.g. Overclock Mode STD/PERF) is hovered.
         */
        default boolean isSecondaryControlHovered(CoreModelNode node, double mouseX, double mouseY) {
            return false;
        }

        default boolean isSecondaryControlHovered(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY) {
            return isSecondaryControlHovered(node, mouseX, mouseY);
        }

        /**
         * Checks if the machine configuration / parallel button on row 2 is hovered.
         */
        default boolean isMachineConfigHovered(CoreModelNode node, double mouseX, double mouseY) {
            return false;
        }

        default boolean isMachineConfigHovered(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY) {
            return isMachineConfigHovered(node, mouseX, mouseY);
        }
    }

    /**
     * Generic fallback implementation of {@link Handler}.
     */
    @OnlyIn(Dist.CLIENT)
    public static class Generic implements Handler {

        @Override
        public String getModId() {
            return "generic";
        }

        @Override
        public void renderCardControls(GuiGraphics graphics, Font font, CoreModelNode node, int x, int row2Y, int cardW, int mouseX, int mouseY, boolean isGlowing) {
            renderCardControls(null, graphics, font, node, x, row2Y, cardW, mouseX, mouseY, isGlowing);
        }

        @Override
        public void populateRow2Buttons(ClientGuiCard widget, Font font, CoreModelNode node, int cardW, boolean isOperational, List<com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button> buttons) {
            if (node.getEnergyType() == CoreModelTypes.Energy.NONE) {
                String bannerText = "~ " + Component.translatable("gui.gtcalcboard.energy_passive_banner").getString();
                int bannerW = cardW - 12;
                int textW = font.width(bannerText);
                buttons.add(new com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button(6, bannerW, bannerText, textW, 0xFF88D49E, false, false, com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.BANNER, null));
                return;
            }

            CoreModelTypes.Voltage tier = node.getTargetTier();
            String tierName = tier != null ? tier.getName() : "LV";
            int tierTextW = font.width(tierName);
            int tierBtnW = 32;
            int tierColor = tier != null ? tier.getColor() : 0xFFFFFFFF;
            buttons.add(new com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button(6, tierBtnW, tierName, tierTextW, tierColor, false, false, com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.TIER, null));

            int nextRelX = 6 + tierBtnW + 4;
            CoreModelGraph graph = (widget != null && widget.getParent() != null) ? widget.getParent().getGraph() : (node != null ? node.getParentGraph() : null);
            List<com.gtceu.calcboard.CoreModelProps.Badge> badges = com.gtceu.calcboard.CoreModelProps.Badges.getBadgesForNode(node, graph);
            for (com.gtceu.calcboard.CoreModelProps.Badge badge : badges) {
                int textW = font.width(badge.text());
                int badgeW = textW + 8;
                if (nextRelX + badgeW > cardW - 46) break;
                buttons.add(new com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button(nextRelX, badgeW, badge.text(), textW, badge.outlineColor(), badge.isWarning(), false, com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.BADGE, badge));
                nextRelX += badgeW + 3;
            }

            if (node.isGenerator()) {
                String genBadge = Component.translatable("gui.gtcalcboard.gen_badge").getString();
                int genTextW = font.width(genBadge);
                int genW = Math.max(28, genTextW + 4);
                buttons.add(new com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button(nextRelX, genW, genBadge, genTextW, 0xFF55FF88, false, false, com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.GEN, null));
                nextRelX += genW + 3;

                String dynamoPar = "⚙ " + node.getParallel() + "x";
                if (!node.getAddons().isEmpty()) {
                    dynamoPar += " (+" + node.getAddons().size() + ")";
                }
                int parTextW = font.width(dynamoPar);
                int parW = Math.max(46, (cardW - 6) - nextRelX);
                int parCol = !node.getAddons().isEmpty() ? 0xFF55FFFF : 0xFF58D3FF;
                buttons.add(new com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button(nextRelX, parW, dynamoPar, parTextW, parCol, false, false, com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.CONFIG, null));
            } else {
                String ocKey = node.getOverclockMode() == CoreModelTypes.Overclock.PERFECT ? "gui.gtcalcboard.oc_perf" : "gui.gtcalcboard.oc_std";
                String ocText = Component.translatable(ocKey).getString();
                int ocColor = node.getOverclockMode() == CoreModelTypes.Overclock.PERFECT ? 0xFF55FF55 : 0xFFAAAAAA;
                int ocTextW = font.width(ocText);
                int ocW = Math.max(50, ocTextW + 6);
                buttons.add(new com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button(nextRelX, ocW, ocText, ocTextW, ocColor, false, false, com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.OC, null));
                nextRelX += ocW + 3;

                String parLabel = "⚙ " + node.getTotalParallel() + "x";
                if (!node.getAddons().isEmpty()) {
                    parLabel += " (+" + node.getAddons().size() + ")";
                }
                int parTextW = font.width(parLabel);
                int parW = Math.max(46, (cardW - 6) - nextRelX);
                int parCol = !node.getAddons().isEmpty() ? 0xFF55FFFF : 0xFF58D3FF;
                buttons.add(new com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button(nextRelX, parW, parLabel, parTextW, parCol, false, false, com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.CONFIG, null));
            }
        }

        @Override
        public void renderCardControls(ClientGuiCard widget, GuiGraphics graphics, Font font, CoreModelNode node, int x, int row2Y, int cardW, int mouseX, int mouseY, boolean isGlowing) {
            Handler.super.renderCardControls(widget, graphics, font, node, x, row2Y, cardW, mouseX, mouseY, isGlowing);
        }

        @Override
        public boolean isTierOrSpeedControlHovered(CoreModelNode node, double mouseX, double mouseY) {
            if (node == null) return false;
            int x = (int) node.getPosX();
            int y = (int) node.getPosY();
            int ctrlY = y + 20 + 6;
            int row2Y = ctrlY + 18;
            if (node.getEnergyType() == CoreModelTypes.Energy.NONE) {
                int cardW = node.getCardWidth();
                return mouseX >= x + 6 && mouseX <= x + cardW - 6 && mouseY >= row2Y && mouseY <= row2Y + 14;
            }
            int btnW = computeTierButtonWidth(node);
            return mouseX >= x + 6 && mouseX <= x + 6 + btnW && mouseY >= row2Y && mouseY <= row2Y + 14;
        }

        private static int computeTierButtonWidth(CoreModelNode node) {
            var adapter = CoreMods.getAdapterForNode(node);
            if (node.isLiquidBoilerRecipe() || (adapter != null && adapter.isBoilerRecipe(node))) {
                CoreModelTypes.BoilerTier bTier = CoreModelTypes.BoilerTier.getBoilerTier(node);
                return Math.max(54, safeFontWidth(bTier.getDisplayName(), 46) + 8);
            }
            if (node.getSteamMode() != null && node.getSteamMode().isSteam()) {
                String prefix = node.isMultiblock() ? "▦ " : "";
                String steamText = prefix + node.getSteamMode().getDisplayName();
                return Math.max(48, safeFontWidth(steamText, 40) + 8);
            }
            CoreModelTypes.Voltage tier = node.getTargetTier();
            String tierText = (tier != null ? tier.getName() : "LV");
            if (node.isMultiblock()) tierText = "▦ " + tierText;
            return Math.max(32, safeFontWidth(tierText, 24) + 8);
        }

        private static int computePostTierStartX(CoreModelNode node, int x) {
            return x + 6 + computeTierButtonWidth(node) + 4;
        }

        private static int computePostBadgeStartX(CoreModelNode node, CoreModelGraph graph, int x) {
            int nextCtrlX = computePostTierStartX(node, x);
            CoreModelGraph effectiveGraph = graph != null ? graph : (node != null ? node.getParentGraph() : null);
            List<com.gtceu.calcboard.CoreModelProps.Badge> badges = com.gtceu.calcboard.CoreModelProps.Badges.getBadgesForNode(node, effectiveGraph);
            for (com.gtceu.calcboard.CoreModelProps.Badge badge : badges) {
                int badgeW = safeFontWidth(badge.text(), 30) + 8;
                if (nextCtrlX + badgeW > x + node.getCardWidth() - 46) break;
                nextCtrlX += badgeW + 3;
            }
            return nextCtrlX;
        }

        @Override
        public boolean isTierOrSpeedControlHovered(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY) {
            if (node == null) return false;
            if (hasCachedButtons(widget)) {
                return isCachedButtonHovered(widget, node, mouseX, mouseY,
                        btn -> btn.role() == com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.TIER
                                || btn.role() == com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.BANNER);
            }
            return isTierOrSpeedControlHovered(node, mouseX, mouseY);
        }

        @Override
        public boolean isSecondaryControlHovered(CoreModelNode node, double mouseX, double mouseY) {
            if (node == null || node.getEnergyType() == CoreModelTypes.Energy.NONE || node.isGenerator() || node.isFusion() || node.getEnergyType() == CoreModelTypes.Energy.HEAT_OR_SELF || (node.getSteamMode() != null && node.getSteamMode().isSteam())) return false;
            int x = (int) node.getPosX();
            int y = (int) node.getPosY();
            int ctrlY = y + 20 + 6;
            int row2Y = ctrlY + 18;
            int ocX = computePostBadgeStartX(node, null, x);
            String ocKey = node.getOverclockMode() == CoreModelTypes.Overclock.PERFECT ? "gui.gtcalcboard.oc_perf" : "gui.gtcalcboard.oc_std";
            String ocText = Component.translatable(ocKey).getString();
            int ocW = Math.max(50, safeFontWidth(ocText, 44) + 6);
            if (ocX + ocW > x + node.getCardWidth() - 46) return false;
            return mouseX >= ocX && mouseX <= ocX + ocW && mouseY >= row2Y && mouseY <= row2Y + 14;
        }

        @Override
        public boolean isSecondaryControlHovered(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY) {
            if (node == null) return false;
            if (hasCachedButtons(widget)) {
                return isCachedButtonHovered(widget, node, mouseX, mouseY,
                        btn -> btn.role() == com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.OC);
            }
            return isSecondaryControlHovered(node, mouseX, mouseY);
        }

        @Override
        public boolean isMachineConfigHovered(CoreModelNode node, double mouseX, double mouseY) {
            if (node == null || node.getEnergyType() == CoreModelTypes.Energy.NONE) return false;
            int x = (int) node.getPosX();
            int y = (int) node.getPosY();
            int ctrlY = y + 20 + 6;
            int row2Y = ctrlY + 18;
            int postBadgeX = computePostBadgeStartX(node, null, x);
            int configStartX = computeConfigStartX(node, x, postBadgeX);
            return mouseX >= configStartX && mouseX <= x + node.getCardWidth() - 6 && mouseY >= row2Y && mouseY <= row2Y + 14;
        }

        private static int computeConfigStartX(CoreModelNode node, int x, int postBadgeX) {
            int maxMidEndX = x + node.getCardWidth() - 46;
            if (node.isGenerator()) {
                if (node.isFusion()) return postBadgeX;
                String genBadge = Component.translatable("gui.gtcalcboard.gen_badge").getString();
                int genW = Math.max(28, safeFontWidth(genBadge, 24) + 4);
                return (postBadgeX + genW <= maxMidEndX) ? postBadgeX + genW + 3 : postBadgeX;
            }
            boolean isSteam = node.getSteamMode() != null && node.getSteamMode().isSteam();
            if (node.isFusion() || node.getEnergyType() == CoreModelTypes.Energy.HEAT_OR_SELF || isSteam) {
                return postBadgeX;
            }
            String ocKey = node.getOverclockMode() == CoreModelTypes.Overclock.PERFECT ? "gui.gtcalcboard.oc_perf" : "gui.gtcalcboard.oc_std";
            String ocText = Component.translatable(ocKey).getString();
            int ocW = Math.max(50, safeFontWidth(ocText, 44) + 6);
            return (postBadgeX + ocW <= maxMidEndX) ? postBadgeX + ocW + 3 : postBadgeX;
        }

        @Override
        public boolean isMachineConfigHovered(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY) {
            if (node == null) return false;
            if (hasCachedButtons(widget)) {
                return isCachedButtonHovered(widget, node, mouseX, mouseY,
                        btn -> btn.role() == com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.CONFIG);
            }
            return isMachineConfigHovered(node, mouseX, mouseY);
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

        @Override
        public boolean handleControlClick(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY, int button) {
            if (node == null) return false;
            if (isBadgeHovered(widget, node, mouseX, mouseY)) {
                return handleHoveredBadgeClick(widget, node, mouseX, mouseY);
            }

            if (isTierOrSpeedControlHovered(widget, node, mouseX, mouseY)) {
                widget.commitCountEdit();
                var adapter = CoreMods.getAdapterForNode(node);
                if (node.isMultiblock() && !node.isGenerator() && !node.isTurbine() && adapter != null && adapter.supportsAddons(node)) {
                    if (widget.getParent() != null) {
                        widget.getParent().openMachineConfigDialog(node, CoreCatalogAddon.Category.ENERGY_HATCH);
                    }
                    return true;
                }
                int direction = (button == 1) ? -1 : 1;
                return widget.changeTier(direction);
            }

            if (isSecondaryControlHovered(widget, node, mouseX, mouseY)) {
                widget.commitCountEdit();
                CoreModelTypes.Overclock oldOc = node.getOverclockMode();
                CoreModelTypes.Overclock newOc = (oldOc == CoreModelTypes.Overclock.STANDARD) ? CoreModelTypes.Overclock.PERFECT : CoreModelTypes.Overclock.STANDARD;
                node.setOverclockMode(newOc);
                if (widget.getParent() != null) {
                    widget.getParent().recordCommand(CoreHistoryCommands.ModifyProperty.overclockMode(node.getId(), oldOc, newOc));
                    var frame = widget.getParent().getGraph().findFrameEnclosingNode(node);
                    if (frame != null && frame.isSharedMachineFrame()) {
                        frame.syncHardwareConfig(node, widget.getParent().getGraph());
                        widget.getParent().rebuildBoardWidgets();
                    }
                    widget.getParent().markSummaryDirty();
                }
                widget.invalidateCache();
                return true;
            }

            if (isMachineConfigHovered(widget, node, mouseX, mouseY)) {
                widget.commitCountEdit();
                if (widget.getParent() != null) {
                    widget.getParent().openMachineConfigDialog(node);
                }
                return true;
            }

            return false;
        }

        private boolean isBadgeHovered(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY) {
            if (hasCachedButtons(widget)) {
                return isCachedButtonHovered(widget, node, mouseX, mouseY,
                        btn -> btn.role() == com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.BADGE);
            }
            return findHoveredUncachedBadge(widget, node, mouseX, mouseY) != null;
        }

        private boolean handleHoveredBadgeClick(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY) {
            if (hasCachedButtons(widget)) {
                int x = (int) node.getPosX();
                int row2Y = (int) node.getPosY() + 20 + 6 + 18;
                for (var btn : widget.getTextCache().getRow2Buttons()) {
                    if (btn.role() != com.gtceu.calcboard.ClientRenderCard.TextCache.Row2Button.ButtonRole.BADGE || btn.badge() == null) continue;
                    int bx = x + btn.relX();
                    if (mouseX >= bx && mouseX <= bx + btn.width() && mouseY >= row2Y && mouseY <= row2Y + 14) {
                        return triggerBadgeClick(widget, btn.badge());
                    }
                }
                return false;
            }
            com.gtceu.calcboard.CoreModelProps.Badge badge = findHoveredUncachedBadge(widget, node, mouseX, mouseY);
            return badge != null && triggerBadgeClick(widget, badge);
        }

        private com.gtceu.calcboard.CoreModelProps.Badge findHoveredUncachedBadge(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY) {
            int x = (int) node.getPosX();
            int row2Y = (int) node.getPosY() + 20 + 6 + 18;
            if (mouseY < row2Y || mouseY > row2Y + 14) return null;
            int nextCtrlX = computePostTierStartX(node, x);
            CoreModelGraph graph = (widget != null && widget.getParent() != null) ? widget.getParent().getGraph() : node.getParentGraph();
            List<com.gtceu.calcboard.CoreModelProps.Badge> badges = com.gtceu.calcboard.CoreModelProps.Badges.getBadgesForNode(node, graph);
            for (com.gtceu.calcboard.CoreModelProps.Badge badge : badges) {
                int badgeW = safeFontWidth(badge.text(), 30) + 8;
                if (nextCtrlX + badgeW > x + node.getCardWidth() - 46) break;
                if (mouseX >= nextCtrlX && mouseX <= nextCtrlX + badgeW) {
                    return badge;
                }
                nextCtrlX += badgeW + 3;
            }
            return null;
        }

        private boolean triggerBadgeClick(ClientGuiCard widget, com.gtceu.calcboard.CoreModelProps.Badge badge) {
            if (badge.onClick() == null) return false;
            widget.commitCountEdit();
            badge.onClick().run();
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.2F)
            );
            widget.invalidateCache();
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

        @Override
        public boolean handleControlScroll(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY, double delta) {
            if (isTierOrSpeedControlHovered(widget, node, mouseX, mouseY)) {
                widget.commitCountEdit();
                return widget.changeTier(delta > 0 ? 1 : -1);
            }
            return false;
        }

        @Override
        public void renderDialogHeader(GuiGraphics graphics, Font font, CoreModelNode node, int x, int y, int dialogW,
                                       int mouseX, int mouseY, float partialTicks,
                                       EditBox parallelBox, ClientGuiScreen parent) {
            var adapter = CoreMods.getAdapterForNode(node);
            if (!node.isMultiblock() && (adapter == null || !adapter.supportsAddons(node))) {
                graphics.drawString(font, "§b" + Component.translatable("gui.gtcalcboard.config.singleblock_parallel_fixed").getString(), x + 10, y + 32, 0xFFFFFFFF, false);
                graphics.drawString(font, "§8" + Component.translatable("gui.gtcalcboard.config.singleblock_parallel_desc").getString(), x + 10, y + 48, 0xFF888888, false);
            } else {
                int curPar = node.getParallel();
                String parLabel = "§b" + Component.translatable("gui.gtcalcboard.config.base_parallel", String.valueOf(curPar)).getString()
                        + " §7(" + Component.translatable("gui.gtcalcboard.config.total_effective", String.valueOf(node.getTotalParallel())).getString() + "§7)";
                graphics.drawString(font, parLabel, x + 10, y + 30, 0xFFFFFFFF, false);

                if (parallelBox != null) {
                    parallelBox.setX(x + 10);
                    parallelBox.setY(y + 44);
                    parallelBox.render(graphics, mouseX, mouseY, partialTicks);
                }

                int[] quickPars = {1, 4, 16, 64, 256};
                int btnX = x + 64;
                for (int qp : quickPars) {
                    boolean active = curPar == qp;
                    boolean hov = mouseX >= btnX && mouseX <= btnX + 34 && mouseY >= y + 44 && mouseY <= y + 60;
                    graphics.fill(btnX, y + 44, btnX + 34, y + 60, active ? 0xFF285078 : (hov ? 0xFF3D4558 : 0xFF282D3B));
                    graphics.renderOutline(btnX, y + 44, 34, 16, active ? 0xFF589CFF : 0xFF3F4658);
                    graphics.drawCenteredString(font, qp + "x", btnX + 17, y + 48, active ? 0xFF58D3FF : 0xFFB0B8C8);
                    btnX += 38;
                }

                if (node.isGenerator()) {
                    int autoBtnX = x + dialogW - 98;
                    boolean autoHov = mouseX >= autoBtnX && mouseX <= autoBtnX + 90 && mouseY >= y + 44 && mouseY <= y + 60;
                    graphics.fill(autoBtnX, y + 44, autoBtnX + 90, y + 60, autoHov ? 0xFF285078 : 0xFF282D3B);
                    graphics.renderOutline(autoBtnX, y + 44, 90, 16, autoHov ? 0xFF589CFF : 0xFF3F4658);
                    graphics.drawCenteredString(font, "⚡ " + Component.translatable("gui.gtcalcboard.config.auto_parallel").getString(), autoBtnX + 45, y + 48, 0xFF58D3FF);
                }
            }
        }

        @Override
        public boolean handleDialogHeaderClick(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                                               double mouseX, double mouseY, int button,
                                               EditBox parallelBox, ClientGuiScreen parent) {
            var adapter = CoreMods.getAdapterForNode(node);
            if (!node.isMultiblock() && (adapter == null || !adapter.supportsAddons(node))) {
                return false;
            }
            int[] quickPars = {1, 4, 16, 64, 256};
            int btnX = x + 64;
            for (int qp : quickPars) {
                if (mouseX >= btnX && mouseX <= btnX + 34 && mouseY >= y + 44 && mouseY <= y + 60) {
                    node.setParallel(qp);
                    if (parallelBox != null) parallelBox.setValue(String.valueOf(qp));
                    if (parent != null) parent.markSummaryDirty();
                    Minecraft.getInstance().getSoundManager().play(
                            SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F)
                    );
                    return true;
                }
                btnX += 38;
            }
            if (node.isGenerator()) {
                int autoBtnX = x + dialogW - 98;
                if (mouseX >= autoBtnX && mouseX <= autoBtnX + 90 && mouseY >= y + 44 && mouseY <= y + 60) {
                    node.autoCalculateTurbineParallel();
                    if (parallelBox != null) parallelBox.setValue(String.valueOf(node.getParallel()));
                    if (parent != null) parent.markSummaryDirty();
                    Minecraft.getInstance().getSoundManager().play(
                            SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F)
                    );
                    return true;
                }
            }
            return false;
        }

        protected static int safeFontWidth(String text, int defaultWidth) {
            try {
                var mc = Minecraft.getInstance();
                if (mc != null && mc.font != null) {
                    return mc.font.width(text);
                }
            } catch (Throwable ignored) {}
            return defaultWidth;
        }
    }

    public static class InventoryProfiles {

        public static final String HINT_JSON = "{\n"
                + "  \"com.gtceu.calcboard.ClientGuiScreen\": {\n"
                + "    \"ignore\": true\n"
                + "  },\n"
                + "  \"com.gtceu.calcboard.ViewerEmiMenu\": {\n"
                + "    \"ignore\": true\n"
                + "  }\n"
                + "}\n";

        public static void ensureIntegrationHintInstalled() {
            try {
                Path configDir = resolveConfigDirectory();
                Path ipnDir = configDir.resolve("inventoryprofilesnext");
                if (!isIpnTargeted(ipnDir)) {
                    return;
                }

                Path hintsDir = ipnDir.resolve("integrationHints");
                if (!Files.exists(hintsDir)) {
                    Files.createDirectories(hintsDir);
                }

                Path targetFile = hintsDir.resolve("gtcalcboard.json");
                if (!Files.exists(targetFile) || !HINT_JSON.trim().equals(Files.readString(targetFile).trim())) {
                    Files.writeString(targetFile, HINT_JSON);
                    CalcBoard.LOGGER.info("[GTCalcBoard] Installed IPN integration hint at: {}", targetFile);
                }
            } catch (Throwable t) {
                CalcBoard.LOGGER.warn("[GTCalcBoard] Failed to write IPN integration hint: {}", t.getMessage());
            }
        }

        private static boolean isIpnTargeted(Path ipnDir) {
            if (Files.exists(ipnDir)) {
                return true;
            }
            try {
                Class<?> modListClass = Class.forName("net.minecraftforge.fml.ModList");
                Method getMethod = modListClass.getMethod("get");
                Object modList = getMethod.invoke(null);
                if (modList != null) {
                    Method isLoadedMethod = modListClass.getMethod("isLoaded", String.class);
                    boolean ipnLoaded = (boolean) isLoadedMethod.invoke(modList, "inventoryprofilesnext")
                            || (boolean) isLoadedMethod.invoke(modList, "inventoryprofiles");
                    if (ipnLoaded) {
                        return true;
                    }
                }
            } catch (Throwable ignored) {
            }
            return false;
        }

        private static Path resolveConfigDirectory() {
            try {
                Class<?> pathsClass = Class.forName("net.minecraftforge.fml.loading.FMLPaths");
                Object configDirEnum = pathsClass.getField("CONFIGDIR").get(null);
                if (configDirEnum != null) {
                    Method getMethod = configDirEnum.getClass().getMethod("get");
                    Object pathObj = getMethod.invoke(configDirEnum);
                    if (pathObj instanceof Path path) {
                        return path;
                    }
                }
            } catch (Throwable ignored) {
            }
            return new File("config").toPath();
        }
    }

    /**
     * Vanilla Minecraft implementation of {@link Handler}.
     */
    @OnlyIn(Dist.CLIENT)
    public static class Vanilla implements Handler {

        @Override
        public String getModId() {
            return "minecraft";
        }

        @Override
        public void renderCardControls(GuiGraphics graphics, Font font, CoreModelNode node, int x, int row2Y, int cardW, int mouseX, int mouseY, boolean isGlowing) {
            String bannerText = "~ " + Component.translatable("gui.gtcalcboard.energy_passive_banner").getString();
            int bannerW = cardW - 12;
            ClientRenderCard.drawBtn(graphics, font, bannerText, x + 6, row2Y, bannerW, 14, mouseX, mouseY, 0xFF88D49E, false, false);
        }

        @Override
        public boolean isTierOrSpeedControlHovered(CoreModelNode node, double mouseX, double mouseY) {
            if (node == null || node.isModule()) return false;
            int x = (int) node.getPosX();
            int y = (int) node.getPosY();
            int ctrlY = y + ClientGuiCard.HEADER_HEIGHT + 6;
            int row2Y = ctrlY + 18;
            int cardW = node.getCardWidth();
            return mouseX >= x + 6 && mouseX <= x + cardW - 6 && mouseY >= row2Y && mouseY <= row2Y + 14;
        }

        @Override
        public boolean handleControlClick(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY, int button) {
            if (isTierOrSpeedControlHovered(node, mouseX, mouseY)) {
                return widget.changeTier(button == 1 ? -1 : 1);
            }
            return false;
        }

        @Override
        public void renderDialogHeader(GuiGraphics graphics, Font font, CoreModelNode node, int x, int y, int dialogW,
                                       int mouseX, int mouseY, float partialTicks, EditBox parallelBox, ClientGuiScreen parent) {
            graphics.drawString(font, "§b" + Component.translatable("gui.gtcalcboard.config.singleblock_parallel_fixed").getString(), x + 10, y + 32, 0xFFFFFFFF, false);
            graphics.drawString(font, "§8" + Component.translatable("gui.gtcalcboard.config.singleblock_parallel_desc").getString(), x + 10, y + 48, 0xFF888888, false);
        }

        @Override
        public boolean handleDialogHeaderClick(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                                               double mouseX, double mouseY, int button, EditBox parallelBox, ClientGuiScreen parent) {
            return false;
        }
    }
}
