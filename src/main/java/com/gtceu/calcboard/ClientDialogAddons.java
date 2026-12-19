package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

public final class ClientDialogAddons {
    private ClientDialogAddons() {}

    public static class ActiveAddons {

        private final ClientDialogMachine dialog;
        private int scrollOffset = 0;

        public ActiveAddons(ClientDialogMachine dialog) {
            this.dialog = dialog;
        }

        public void resetScroll() {
            this.scrollOffset = 0;
        }

        public int getScrollOffset() {
            return scrollOffset;
        }

        public void setScrollOffset(int scrollOffset) {
            this.scrollOffset = scrollOffset;
        }

        public void render(GuiGraphics graphics, Font font, ApiModelNode node, int x, int y, int dialogW, int virtualMouseX, int virtualMouseY, ClientGuiScreen parent) {
            graphics.fill(x + 6, y + 70, x + dialogW - 6, y + 124, 0xFF1A1C25);
            graphics.renderOutline(x + 6, y + 70, dialogW - 12, 54, 0xFF353C4D);

            List<ApiCatalogAddon> activeAddons = node.getAddons();
            int maxActiveScroll = Math.max(0, activeAddons.size() - 10);
            if (scrollOffset > maxActiveScroll) scrollOffset = maxActiveScroll;

            String activeCountLabel = "§b" + Component.translatable("gui.gtcalcboard.config.active_addons", String.valueOf(activeAddons.size())).getString();
            graphics.drawString(font, activeCountLabel, x + 10, y + 73, 0xFFD0D6E4, false);

            if (!activeAddons.isEmpty()) {
                int clearAllX = x + dialogW - 80;
                boolean clearHover = virtualMouseX >= clearAllX && virtualMouseX <= clearAllX + 72 && virtualMouseY >= y + 72 && virtualMouseY <= y + 84;
                graphics.fill(clearAllX, y + 72, clearAllX + 72, y + 84, clearHover ? 0xFF772222 : 0xFF3D2020);
                graphics.renderOutline(clearAllX, y + 72, 72, 12, clearHover ? 0xFFA03333 : 0xFF553030);
                graphics.drawCenteredString(font, Component.translatable("gui.gtcalcboard.config.clear_all").getString(), clearAllX + 36, y + 74, 0xFFFFFFFF);
            }

            if (activeAddons.size() > 10) {
                int navX = x + dialogW - 150;
                boolean leftHover = virtualMouseX >= navX && virtualMouseX <= navX + 16 && virtualMouseY >= y + 72 && virtualMouseY <= y + 84;
                boolean rightHover = virtualMouseX >= navX + 40 && virtualMouseX <= navX + 56 && virtualMouseY >= y + 72 && virtualMouseY <= y + 84;

                graphics.fill(navX, y + 72, navX + 16, y + 84, leftHover ? 0xFF3E485A : 0xFF242A35);
                graphics.renderOutline(navX, y + 72, 16, 12, 0xFF4A556B);
                graphics.drawCenteredString(font, "◀", navX + 8, y + 74, scrollOffset > 0 ? 0xFFFFFFFF : 0xFF666666);

                String pageStr = (scrollOffset + 1) + "/" + (maxActiveScroll + 1);
                graphics.drawCenteredString(font, pageStr, navX + 28, y + 74, 0xFFAAAAAA);

                graphics.fill(navX + 40, y + 72, navX + 56, y + 84, rightHover ? 0xFF3E485A : 0xFF242A35);
                graphics.renderOutline(navX + 40, y + 72, 16, 12, 0xFF4A556B);
                graphics.drawCenteredString(font, "▶", navX + 48, y + 74, scrollOffset < maxActiveScroll ? 0xFFFFFFFF : 0xFF666666);
            }

            ApiCatalogAddon hoveredActiveAddon = null;

            if (activeAddons.isEmpty()) {
                graphics.drawString(font, "§8" + Component.translatable("gui.gtcalcboard.config.no_addons_installed").getString(), x + 10, y + 96, 0xFF888888, false);
            } else {
                int slotSize = 32;
                int slotSpacing = 36;
                int maxShow = Math.min(activeAddons.size(), scrollOffset + 10);
                for (int i = scrollOffset; i < maxShow; i++) {
                    int sx = x + 10 + (i - scrollOffset) * slotSpacing;
                    int sy = y + 86;
                    boolean h = virtualMouseX >= sx && virtualMouseX <= sx + slotSize && virtualMouseY >= sy && virtualMouseY <= sy + slotSize;

                    ApiCatalogAddon addon = activeAddons.get(i);
                    graphics.fill(sx, sy, sx + slotSize, sy + slotSize, h ? 0xFF352B35 : 0xFF202430);
                    graphics.renderOutline(sx, sy, slotSize, slotSize, h ? 0xFFFF5555 : 0xFF384052);

                    ItemStack sample = addon.getRenderItemStack();
                    if (sample != null && !sample.isEmpty()) {
                        graphics.renderItem(sample, sx + 8, sy + 4);
                        if (sample.getCount() > 1) {
                            graphics.renderItemDecorations(font, sample, sx + 8, sy + 4);
                        }
                    }

                    String badge = dialog.formatAddonBadge(addon);
                    if (!badge.isEmpty()) {
                        graphics.drawCenteredString(font, font.plainSubstrByWidth(badge, slotSize + 6), sx + slotSize / 2, sy + 22, 0xFFCCCCCC);
                    }

                    if (h) {
                        hoveredActiveAddon = addon;
                    }
                }
            }

            if (hoveredActiveAddon != null) {
                List<Component> tooltip = new ArrayList<>();
                tooltip.add(Component.literal("§f" + hoveredActiveAddon.getName()));
                ApiMods.Adapter adapter = ApiMods.getAdapterForNode(node);
                adapter.buildAddonTooltip(node, hoveredActiveAddon, true, tooltip);
                if (tooltip.size() <= 1 && hoveredActiveAddon.getDescription() != null && !hoveredActiveAddon.getDescription().isEmpty()) {
                    tooltip.add(Component.literal("§7" + hoveredActiveAddon.getDescription()));
                }
                tooltip.add(Component.literal("§c").append(Component.translatable("gui.gtcalcboard.config.remove")));
                ClientDialogMachine.appendAdvancedTooltipDebugInfo(tooltip, hoveredActiveAddon);
                dialog.setDeferredTooltip(tooltip);
            }
        }

        public boolean mouseClicked(double mX, double mY, int button, ApiModelNode node, int x, int y, int dialogW, ClientGuiScreen parent) {
            List<ApiCatalogAddon> activeAddons = node.getAddons();
            ApiMods.Adapter adapter = ApiMods.getAdapterForNode(node);

            if (!activeAddons.isEmpty()) {
                int clearAllX = x + dialogW - 80;
                if (mX >= clearAllX && mX <= clearAllX + 72 && mY >= y + 72 && mY <= y + 84) {
                    List<ApiCatalogAddon> toRemove = new ArrayList<>(node.getAddons());
                    for (ApiCatalogAddon a : toRemove) {
                        adapter.handleUninstallAddon(node, a);
                    }
                    if (CompatStart.Threading.hasThreading(node)) {
                        CompatStart.Threading.getThreadingConfig(node).getHelixCounts().clear();
                        CompatStart.Threading.getThreadingConfig(node).reset();
                    }
                    node.getAddons().clear();
                    node.setRotorEfficiency(100);
                    node.setRotorPower(100);
                    node.setRotorName("Standard (100%)");
                    if (node.isGenerator()) {
                        node.autoCalculateTurbineParallel();
                    }
                    scrollOffset = 0;
                    dialog.invalidateFilteredCatalog();
                    if (parent != null) parent.markSummaryDirty();
                    return true;
                }
            }

            int maxActiveScroll = Math.max(0, activeAddons.size() - 10);
            if (activeAddons.size() > 10) {
                int navX = x + dialogW - 150;
                if (mX >= navX && mX <= navX + 16 && mY >= y + 72 && mY <= y + 84) {
                    if (scrollOffset > 0) scrollOffset--;
                    return true;
                }
                if (mX >= navX + 40 && mX <= navX + 56 && mY >= y + 72 && mY <= y + 84) {
                    if (scrollOffset < maxActiveScroll) scrollOffset++;
                    return true;
                }
            }

            int slotSize = 32;
            int slotSpacing = 36;
            int maxShow = Math.min(activeAddons.size(), scrollOffset + 10);
            for (int i = scrollOffset; i < maxShow; i++) {
                int sx = x + 10 + (i - scrollOffset) * slotSpacing;
                if (mX >= sx && mX <= sx + slotSize && mY >= y + 86 && mY <= y + 118) {
                    ApiCatalogAddon addon = activeAddons.get(i);
                    adapter.handleUninstallAddon(node, addon);
                    if (addon.getCategory() == ApiCatalogAddon.Category.ROTOR) {
                        node.setRotorEfficiency(100);
                        node.setRotorPower(100);
                        node.setRotorName("Standard (100%)");
                        node.setParallel(1);
                    }
                    maxActiveScroll = Math.max(0, node.getAddons().size() - 10);
                    if (scrollOffset > maxActiveScroll) scrollOffset = maxActiveScroll;
                    dialog.invalidateFilteredCatalog();
                    if (parent != null) parent.markSummaryDirty();
                    return true;
                }
            }

            return false;
        }
    }

    /**
     * Renderer for addon catalog grid and list view cards, status badges, and deep scan pill.
     */
    public static final class Card {

        private Card() {}

        public record CachedCardData(
                ApiCatalogAddon addon,
                ItemStack sample,
                String gridName,
                String listName,
                String badgeText,
                String subtitleText,
                boolean isInstalled,
                int installedCount,
                boolean isThermal,
                boolean isUpgradeKit,
                boolean isThermalFull,
                int maxSlots,
                int sameTypeTotal
        ) {}

        public static CachedCardData buildCardData(Font font, ApiModelNode node, ApiCatalogAddon addon, int cardW, boolean isListView, ClientDialogMachine dialog) {
            boolean isResetCard = "gtceu:rotor_standard".equals(addon.getId()) || "gtceu:reflector_none".equals(addon.getId());
            int installedCount = 0;
            for (ApiCatalogAddon a : node.getAddons()) {
                if (a.getId().equals(addon.getId())) installedCount++;
            }
            boolean isInstalled = !isResetCard && installedCount > 0;
            if (isResetCard) {
                isInstalled = checkResetCardInstalled(node, addon);
            }

            boolean isThermal = addon.getCategory() == ApiCatalogAddon.Category.THERMAL_AUGMENT;
            boolean isUpgradeKit = addon.isThermalUpgradeKit();
            boolean isThermalFull = isThermal && !isUpgradeKit && countThermalAugments(node) >= 3;

            ItemStack sample = addon.getRenderItemStack();
            String badgeText = dialog.formatAddonBadge(addon);

            String listName = "";
            String gridName = "";
            String subtitleText = "";

            if (isListView) {
                listName = font.plainSubstrByWidth(addon.getName(), cardW - 100);
            } else {
                gridName = formatGridCardName(font, addon.getName(), cardW);
                String sub = ClientDialogMachine.getAddonSubtitle(addon, node);
                int maxSubW = cardW - 28;
                if (font.width(sub) > maxSubW) {
                    subtitleText = font.plainSubstrByWidth(sub, Math.max(16, maxSubW - font.width("..."))) + "...";
                } else {
                    subtitleText = sub;
                }
            }

            int maxSlots = 0;
            int sameTypeTotal = 0;
            if (addon.getCategory() == ApiCatalogAddon.Category.HATCH_BUS) {
                maxSlots = HatchSlots.getMaxHatchSlotsAllowed(node, addon);
                sameTypeTotal = HatchSlots.getTotalInstalledHatchesOfSameType(node, addon);
            } else if (addon.getCategory() == ApiCatalogAddon.Category.ENERGY_HATCH) {
                maxSlots = com.gtceu.calcboard.CompatGregtechHatches.EnergyCalculator.getMaxAllowedEnergyHatches(node);
                sameTypeTotal = (int) node.getAddons().stream().filter(a -> a.getCategory() == ApiCatalogAddon.Category.ENERGY_HATCH).count();
            }

            return new CachedCardData(
                    addon, sample, gridName, listName, badgeText, subtitleText,
                    isInstalled, installedCount, isThermal, isUpgradeKit, isThermalFull,
                    maxSlots, sameTypeTotal
            );
        }

        private static boolean checkResetCardInstalled(ApiModelNode node, ApiCatalogAddon addon) {
            if ("gtceu:rotor_standard".equals(addon.getId())) {
                for (ApiCatalogAddon a : node.getAddons()) {
                    if (a.getCategory() == ApiCatalogAddon.Category.ROTOR) return false;
                }
                return true;
            }
            if ("gtceu:reflector_none".equals(addon.getId())) {
                for (ApiCatalogAddon a : node.getAddons()) {
                    if (a.getCategory() == ApiCatalogAddon.Category.REFLECTOR) return false;
                }
                return true;
            }
            return false;
        }

        private static int countThermalAugments(ApiModelNode node) {
            int count = 0;
            for (ApiCatalogAddon a : node.getAddons()) {
                if (a.getCategory() == ApiCatalogAddon.Category.THERMAL_AUGMENT && !a.isThermalUpgradeKit()) {
                    count++;
                }
            }
            return count;
        }

        public static String formatGridCardName(Font font, String rawName, int cardW) {
            String aName = rawName
                    .replace("Turbine Rotor", "Rotor")
                    .replace("Reflector", "Refl.")
                    .replace("Maintenance", "Maint.")
                    .replace("Advanced", "Adv.")
                    .replace("Borealic", "Boreal.")
                    .replace("Complex", "Compl.");
            if (font.width(aName) > cardW - 36) {
                return font.plainSubstrByWidth(aName, Math.max(16, cardW - 36 - font.width("..."))) + "...";
            }
            return aName;
        }

        public static void renderListViewCard(GuiGraphics graphics, Font font, CachedCardData card, ItemStack sample, int bx, int by, int cardW, boolean hover) {
            if (sample != null && !sample.isEmpty()) {
                graphics.renderItem(sample, bx + 2, by + 2);
            }
            graphics.drawString(font, card.listName(), bx + 22, by + 6, card.isInstalled() ? 0xFF55FF88 : 0xFFE0E0E0, false);

            if (!card.badgeText().isEmpty()) {
                graphics.drawString(font, card.badgeText(), bx + cardW - 65, by + 6, 0xFFFFFFFF, false);
            }

            if (card.isInstalled()) {
                graphics.drawString(font, hover ? "§c✖" : (card.installedCount() > 1 ? "§a✔x" + card.installedCount() : "§a✔"), bx + cardW - 16, by + 6, 0xFFFFFFFF, false);
            } else {
                graphics.drawString(font, hover ? "§a+" : "§7+", bx + cardW - 14, by + 6, 0xFFFFFFFF, false);
            }
        }

        public static void renderGridViewCard(GuiGraphics graphics, Font font, CachedCardData card, ItemStack sample, int bx, int by, int cardW, int cardH, boolean hover) {
            if (sample != null && !sample.isEmpty()) {
                graphics.renderItem(sample, bx + 4, by + (cardH - 16) / 2);
            }

            renderCardStatusBadge(graphics, font, card, bx, by, cardW, hover);

            graphics.drawString(font, "§f" + card.gridName(), bx + 24, by + 5, 0xFFFFFFFF, false);
            graphics.drawString(font, card.badgeText(), bx + 24, by + 19, 0xFFCCCCCC, false);
            graphics.drawString(font, card.subtitleText(), bx + 24, by + 33, 0xFF888888, false);
        }

        public static void renderCardStatusBadge(GuiGraphics graphics, Font font, CachedCardData card, int bx, int by, int cardW, boolean hover) {
            int count = card.installedCount();
            ApiCatalogAddon addon = card.addon();

            if (addon.getCategory() == ApiCatalogAddon.Category.ENERGY_HATCH) {
                if (count > 1) {
                    graphics.drawString(font, "§a✔x" + count, bx + cardW - 28, by + 4, 0xFFFFFFFF, false);
                } else if (count == 1) {
                    boolean canAddMore = card.sameTypeTotal() < card.maxSlots();
                    graphics.drawString(font, hover ? (canAddMore ? "§a+§7/§c-" : "§c✖") : "§a✔", bx + cardW - (hover && canAddMore ? 18 : 11), by + 4, 0xFFFFFFFF, false);
                }
                return;
            }

            if (addon.getCategory() == ApiCatalogAddon.Category.HATCH_BUS) {
                int maxSlots = card.maxSlots();
                int sameTypeTotal = card.sameTypeTotal();
                if (count > 1) {
                    graphics.drawString(font, "§a✔x" + count, bx + cardW - (count >= 10 ? 36 : 28), by + 4, 0xFFFFFFFF, false);
                } else if (count == 1) {
                    graphics.drawString(font, hover ? "§a+§7/§c-" : "§a✔", bx + cardW - (hover ? 18 : 11), by + 4, 0xFFFFFFFF, false);
                } else if (sameTypeTotal >= maxSlots) {
                    graphics.drawString(font, "§8" + sameTypeTotal + "/" + maxSlots, bx + cardW - 24, by + 4, 0xFF888888, false);
                }
                return;
            }

            if (card.isThermal() && !card.isUpgradeKit()) {
                if (count > 1) {
                    graphics.drawString(font, "§a✔x" + count, bx + cardW - 28, by + 4, 0xFFFFFFFF, false);
                } else if (count == 1) {
                    graphics.drawString(font, hover ? "§a+§7/§c-" : "§a✔", bx + cardW - (hover ? 18 : 11), by + 4, 0xFFFFFFFF, false);
                } else if (card.isThermalFull()) {
                    graphics.drawString(font, "§83/3", bx + cardW - 18, by + 4, 0xFF888888, false);
                }
                return;
            }

            if (card.isInstalled()) {
                graphics.drawString(font, hover ? "§c✖" : "§a✔", bx + cardW - 11, by + 4, 0xFFFFFFFF, false);
            }
        }

        public static void renderIndexerStatusPill(GuiGraphics graphics, Font font, int rightX, int y, int mouseX, int mouseY, ClientDialogMachine dialog) {
            var catalog = ApiCatalogAddon.Catalog.getInstance();
            boolean running = catalog.isExhaustiveScanRunning();
            boolean complete = catalog.isExhaustiveScanComplete();

            if (!running && !complete) return;

            int pct = (int) Math.round(catalog.getExhaustiveProgress() * 100.0);
            String pillText = running
                    ? "§e🔍 " + Component.translatable("gui.gtcalcboard.catalog.deep_scan_running", String.valueOf(pct)).getString()
                    : "§a✔ " + Component.translatable("gui.gtcalcboard.catalog.deep_scan_complete").getString();

            int pillW = font.width(font.plainSubstrByWidth(pillText, 200)) + 12;
            int pillX = rightX - pillW;
            boolean hover = mouseX >= pillX && mouseX <= rightX && mouseY >= y && mouseY <= y + 14;

            int bg = running ? (hover ? 0xFF2E2818 : 0xFF221E14) : (hover ? 0xFF182A1E : 0xFF142018);
            int border = running ? (hover ? 0xFFE0C040 : 0xFF8A7320) : (hover ? 0xFF45B074 : 0xFF2D6E49);

            graphics.fill(pillX, y, rightX, y + 14, bg);
            graphics.renderOutline(pillX, y, pillW, 14, border);
            graphics.drawCenteredString(font, pillText, pillX + pillW / 2, y + 3, 0xFFFFFFFF);

            if (hover) {
                List<Component> tooltip = new ArrayList<>();
                tooltip.add(Component.literal("§e🔍 " + Component.translatable("gui.gtcalcboard.catalog.deep_scan_tooltip_title").getString()));
                tooltip.add(Component.literal(Component.translatable("gui.gtcalcboard.catalog.deep_scan_tooltip_track1").getString()));
                if (running) {
                    tooltip.add(Component.literal(Component.translatable("gui.gtcalcboard.catalog.deep_scan_tooltip_track2_running", String.valueOf(pct)).getString()));
                } else {
                    tooltip.add(Component.literal(Component.translatable("gui.gtcalcboard.catalog.deep_scan_tooltip_track2_complete").getString()));
                }
                dialog.setDeferredTooltip(tooltip);
            }
        }

        public static void renderAddonHoverTooltip(ApiModelNode node, ApiCatalogAddon hoveredAddon, ClientDialogMachine dialog) {
            List<Component> tooltip = new ArrayList<>();
            tooltip.add(Component.literal("§f" + hoveredAddon.getName()));
            ApiMods.Adapter adapter = ApiMods.getAdapterForNode(node);
            adapter.buildAddonTooltip(node, hoveredAddon, false, tooltip);
            if (tooltip.size() <= 1 && hoveredAddon.getDescription() != null && !hoveredAddon.getDescription().isEmpty()) {
                tooltip.add(Component.literal("§7" + hoveredAddon.getDescription()));
            }

            boolean isReset = "gtceu:rotor_standard".equals(hoveredAddon.getId()) || "gtceu:reflector_none".equals(hoveredAddon.getId());
            boolean isInst = !isReset && adapter.isAddonInstalled(node, hoveredAddon);
            if (hoveredAddon.getCategory() == ApiCatalogAddon.Category.HATCH_BUS) {
                int maxSlots = CatalogView.getMaxHatchSlotsAllowed(node, hoveredAddon);
                int sameTypeTotal = CatalogView.getTotalInstalledHatchesOfSameType(node, hoveredAddon);
                tooltip.add(Component.literal(String.format(Locale.ROOT, "§7[Slots: §a%d §7/ §e%d§7]", sameTypeTotal, maxSlots)));
                tooltip.add(Component.literal("§eLeft-Click: §aAdd 1 Hatch"));
                tooltip.add(Component.literal("§eShift + Left-Click: §aFill All (" + maxSlots + "x)"));
                tooltip.add(Component.literal("§eRight-Click: §cRemove 1 Hatch"));
            } else if (!hoveredAddon.isThermalUpgradeKit()) {
                if (isInst) {
                    tooltip.add(Component.literal("§c").append(Component.translatable("gui.gtcalcboard.config.remove")));
                } else {
                    tooltip.add(Component.literal("§a").append(Component.translatable("gui.gtcalcboard.config.install")));
                }
            }

            ClientDialogMachine.appendAdvancedTooltipDebugInfo(tooltip, hoveredAddon);
            dialog.setDeferredTooltip(tooltip);
        }

        public static void handleCardClick(ApiModelNode node, ApiCatalogAddon addon, int button, ApiMods.Adapter adapter) {
            if (button == 1) {
                adapter.handleUninstallAddon(node, addon);
                return;
            }
            if (addon.getCategory() == ApiCatalogAddon.Category.ENERGY_HATCH) {
                handleEnergyHatchClick(node, addon, adapter);
                return;
            }
            if (addon.getCategory() == ApiCatalogAddon.Category.HATCH_BUS) {
                handleHatchBusClick(node, addon, adapter);
                return;
            }
            boolean shift = net.minecraft.client.gui.screens.Screen.hasShiftDown();
            if (isMultiInstallCategory(addon.getCategory())) {
                adapter.handleInstallAddon(node, addon, shift);
                return;
            }
            if (adapter.isAddonInstalled(node, addon)) {
                adapter.handleUninstallAddon(node, addon);
            } else {
                adapter.handleInstallAddon(node, addon, shift);
            }
        }

        private static boolean isMultiInstallCategory(com.gtceu.calcboard.ApiCatalogAddon.Category cat) {
            return cat.equals(com.gtceu.calcboard.ApiCatalogAddon.Category.MAGNET)
                    || cat.equals(com.gtceu.calcboard.ApiCatalogAddon.Category.THREADING)
                    || cat.equals(com.gtceu.calcboard.ApiCatalogAddon.Category.THERMAL_AUGMENT);
        }

        private static void handleEnergyHatchClick(ApiModelNode node, ApiCatalogAddon addon, ApiMods.Adapter adapter) {
            int installedCount = adapter.getAddonInstalledCount(node, addon);
            int totalEnergyHatches = (int) node.getAddons().stream().filter(a -> a.getCategory() == ApiCatalogAddon.Category.ENERGY_HATCH).count();
            int maxHatches = com.gtceu.calcboard.CompatGregtechHatches.EnergyCalculator.getMaxAllowedEnergyHatches(node);
            if (installedCount == 0 || (installedCount >= 1 && totalEnergyHatches < maxHatches)) {
                adapter.handleInstallAddon(node, addon, false);
            } else {
                adapter.handleUninstallAddon(node, addon);
            }
        }

        private static void handleHatchBusClick(ApiModelNode node, ApiCatalogAddon addon, ApiMods.Adapter adapter) {
            int maxSlots = HatchSlots.getMaxHatchSlotsAllowed(node, addon);
            int sameTypeTotal = HatchSlots.getTotalInstalledHatchesOfSameType(node, addon);
            if (net.minecraft.client.gui.screens.Screen.hasShiftDown()) {
                installBatchHatches(node, addon, adapter, Math.max(1, maxSlots - sameTypeTotal));
            } else if (sameTypeTotal < maxSlots) {
                adapter.handleInstallAddon(node, addon, false);
            } else {
                adapter.handleUninstallAddon(node, addon);
            }
        }

        private static void installBatchHatches(ApiModelNode node, ApiCatalogAddon addon, ApiMods.Adapter adapter, int toAdd) {
            for (int k = 0; k < toAdd; k++) {
                if (!adapter.canInstallAddon(node, addon)) break;
                adapter.handleInstallAddon(node, addon, false);
            }
        }
    }

    public static class Sorting implements Comparator<ApiCatalogAddon> {

        public static final Sorting INSTANCE = new Sorting();

        @Override
        public int compare(ApiCatalogAddon a, ApiCatalogAddon b) {
            if (a == b) return 0;
            if (a == null) return 1;
            if (b == null) return -1;

            int resetCmp = compareResetCards(a, b);
            if (resetCmp != 0) return resetCmp;

            int categoryCmp = compareCategories(a.getCategory(), b.getCategory());
            if (categoryCmp != 0) return categoryCmp;

            int specCmp = compareCategorySpecific(a.getCategory(), a, b);
            if (specCmp != 0) return specCmp;

            int parallelCmp = Integer.compare(a.getParallelMultiplier(), b.getParallelMultiplier());
            if (parallelCmp != 0) return parallelCmp;

            int nameCmp = compareNames(a.getName(), b.getName());
            if (nameCmp != 0) return nameCmp;

            return Objects.toString(a.getId(), "").compareTo(Objects.toString(b.getId(), ""));
        }

        private static int compareResetCards(ApiCatalogAddon a, ApiCatalogAddon b) {
            boolean aReset = isResetCard(a);
            boolean bReset = isResetCard(b);
            if (aReset == bReset) return 0;
            return aReset ? -1 : 1;
        }

        private static boolean isResetCard(ApiCatalogAddon addon) {
            String id = addon.getId();
            return "gtceu:rotor_standard".equals(id) || "gtceu:reflector_none".equals(id);
        }

        private static int compareCategories(ApiCatalogAddon.Category catA, ApiCatalogAddon.Category catB) {
            ApiCatalogAddon.Category nonNullA = catA != null ? catA : ApiCatalogAddon.Category.CUSTOM;
            ApiCatalogAddon.Category nonNullB = catB != null ? catB : ApiCatalogAddon.Category.CUSTOM;
            if (nonNullA.equals(nonNullB)) return 0;

            int prioCmp = Integer.compare(nonNullB.getPriority(), nonNullA.getPriority());
            if (prioCmp != 0) return prioCmp;

            return nonNullA.getId().compareTo(nonNullB.getId());
        }

        private static int compareCategorySpecific(ApiCatalogAddon.Category category, ApiCatalogAddon a, ApiCatalogAddon b) {
            if (category == ApiCatalogAddon.Category.REFLECTOR) {
                return compareReflectors(a, b);
            }
            if (category == ApiCatalogAddon.Category.COIL) {
                return compareCoils(a, b);
            }

            int tierA = extractHatchTier(a);
            int tierB = extractHatchTier(b);
            if (tierA != tierB) {
                return Integer.compare(tierA, tierB);
            }

            return 0;
        }

        private static int compareReflectors(ApiCatalogAddon a, ApiCatalogAddon b) {
            int tA = (a instanceof CompatGregtechAddons.Reflector ra) ? ra.getReflectorTier() : 0;
            int tB = (b instanceof CompatGregtechAddons.Reflector rb) ? rb.getReflectorTier() : 0;
            return Integer.compare(tA, tB);
        }

        private static int compareCoils(ApiCatalogAddon a, ApiCatalogAddon b) {
            int tempA = (a instanceof CompatGregtechAddons.Coil ca) ? ca.getCoilTemperature() : 0;
            int tempB = (b instanceof CompatGregtechAddons.Coil cb) ? cb.getCoilTemperature() : 0;
            return Integer.compare(tempA, tempB);
        }

        private static int extractHatchTier(ApiCatalogAddon addon) {
            if (addon instanceof CompatGregtechAddons.Hatch ha && ha.getTier() != null) {
                return ha.getTier().ordinal();
            }
            if (addon instanceof CompatGregtechAddons.EnergyHatch ea && ea.getTier() != null) {
                return ea.getTier().ordinal();
            }
            return -1;
        }

        private static int compareNames(String nameA, String nameB) {
            String nonNullA = Objects.toString(nameA, "");
            String nonNullB = Objects.toString(nameB, "");
            return nonNullA.compareToIgnoreCase(nonNullB);
        }
    }

    /**
     * Filter and query matching helper for the addon catalog.
     */
    public static final class FilterHelper {

        private FilterHelper() {}

        public static List<ApiCatalogAddon> filterCatalog(ApiModelNode node, String searchQuery, ClientDialogMachine dialog) {
            List<ApiCatalogAddon> list = ApiCatalogAddon.Catalog.getInstance().getAllAddons();
            String q = searchQuery != null ? searchQuery.toLowerCase().trim() : "";
            String qClean = q.replace('_', ' ').trim();
            String qUnder = q.replace(' ', '_').trim();

            List<ApiCatalogAddon> filtered = new ArrayList<>();
            List<ApiCatalogAddon.Category> rel = (dialog.getSelectedCategory() == null) ? ApiCatalogAddon.getRelevantCategories(node) : null;

            ApiMods.Adapter adapter = ApiMods.getAdapterForNode(node);
            if (adapter != null) {
                List<ApiCatalogAddon> resetCards = adapter.getResetAddonCards(node);
                for (ApiCatalogAddon resetCard : resetCards) {
                    if (!adapter.isAddonCompatible(node, resetCard)) continue;
                    if (dialog.getSelectedCategory() != null && !resetCard.getCategory().equals(dialog.getSelectedCategory())) continue;
                    if (dialog.getSelectedCategory() == null && rel != null && !rel.contains(resetCard.getCategory())) continue;
                    String resetBtnText = Component.translatable("gui.gtcalcboard.rotor.reset_btn").getString().toLowerCase();
                    if (q.isEmpty() || resetCard.getName().toLowerCase().contains(q) || "reset".contains(q) || "standard".contains(q) || resetBtnText.contains(q) || "none".contains(q)) {
                        filtered.add(resetCard);
                    }
                }
            }

            for (ApiCatalogAddon addon : list) {
                if (addon == null) continue;
                if (dialog.getSelectedCategory() != null && !addon.getCategory().equals(dialog.getSelectedCategory())) continue;
                if (dialog.getSelectedCategory() == null && rel != null && !rel.contains(addon.getCategory())) continue;
                if (!addon.isCompatibleWith(node)) continue;
                if (!q.isEmpty()) {
                    String n = addon.getName().toLowerCase();
                    String d = addon.getDescription() != null ? addon.getDescription().toLowerCase() : "";
                    String idStr = addon.getId() != null ? addon.getId().toString().toLowerCase() : "";
                    if (!n.contains(q) && !n.contains(qClean) && !n.contains(qUnder)
                            && !d.contains(q) && !d.contains(qClean) && !d.contains(qUnder)
                            && !idStr.contains(q) && !idStr.contains(qClean) && !idStr.contains(qUnder)) {
                        continue;
                    }
                }
                filtered.add(addon);
            }
            filtered.sort(Sorting.INSTANCE);
            return filtered;
        }
    }

    /**
     * Searchable machine addon catalog view supporting dynamic responsive row layouts
     * and one-click grid/list view mode toggling.
     */
    public static class CatalogView {

        private final ClientDialogMachine dialog;
        private EditBox searchBox;
        private int catalogScroll = 0;
        private double categoryScrollX = 0;
        private double maxCategoryScrollX = 0;
        private List<ApiCatalogAddon> cachedFilteredCatalog = null;
        private List<ApiCatalogAddon.Category> cachedFilterCategories = null;

        private List<Card.CachedCardData> pageCardCache = null;
        private int cachedPageScroll = -1;
        private int cachedCols = -1;
        private int cachedCardW = -1;
        private boolean cachedIsListView = false;
        private int cachedNodeAddonHash = 0;
        private int cachedFilteredSize = 0;

        public CatalogView(ClientDialogMachine dialog) {
            this.dialog = dialog;
        }

        public void init() {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.font != null) {
                this.searchBox = new EditBox(mc.font, 0, 0, 160, 14, Component.translatable("gui.gtcalcboard.config.search_hint"));
                this.searchBox.setMaxLength(256);
                this.searchBox.setHint(Component.literal("§8").append(Component.translatable("gui.gtcalcboard.config.search_hint")));
                this.searchBox.setValue("");
                this.searchBox.setResponder(text -> {
                    this.catalogScroll = 0;
                    invalidateCache();
                });
            }
            this.catalogScroll = 0;
            this.categoryScrollX = 0;
            invalidateCache();
        }

        public void invalidateCache() {
            this.cachedFilteredCatalog = null;
            this.cachedFilterCategories = null;
            this.pageCardCache = null;
        }

        public double getCategoryScrollX() { return categoryScrollX; }
        public void setCategoryScrollX(double categoryScrollX) {
            this.categoryScrollX = Math.max(0, Math.min(maxCategoryScrollX, categoryScrollX));
        }

        public void ensureCategoryVisible(ApiModelNode node, ApiCatalogAddon.Category targetCat, int dialogWidth) {
            if (node == null) return;
            List<ApiCatalogAddon.Category> allCats = getAllCategoriesForFilter(node);
            this.categoryScrollX = CategoryChips.ensureCategoryVisible(node, targetCat, dialogWidth, this.categoryScrollX, allCats);
        }

        public List<ApiCatalogAddon.Category> getAllCategoriesForFilter(ApiModelNode node) {
            if (this.cachedFilterCategories == null) {
                this.cachedFilterCategories = CategoryChips.getAllCategoriesForFilter(node);
            }
            return this.cachedFilterCategories;
        }

        public String getCategoryLabel(ApiCatalogAddon.Category cat) { return CategoryChips.getCategoryLabel(cat); }

        public void renderCategoryFilterChips(GuiGraphics graphics, Font font, ApiModelNode node, int startX, int startY, int dialogW, int mouseX, int mouseY) {
            List<ApiCatalogAddon.Category> allCats = getAllCategoriesForFilter(node);
            this.categoryScrollX = CategoryChips.renderCategoryFilterChips(
                    graphics, font, node, startX, startY, dialogW, mouseX, mouseY, this.categoryScrollX, dialog, allCats);
        }

        public List<ApiCatalogAddon> getFilteredCatalog(ApiModelNode node) {
            if (this.cachedFilteredCatalog == null) {
                String q = searchBox != null ? searchBox.getValue() : "";
                this.cachedFilteredCatalog = FilterHelper.filterCatalog(node, q, dialog);
            }
            return this.cachedFilteredCatalog;
        }

        public void renderCatalogGrid(GuiGraphics graphics, Font font, ApiModelNode node, int startX, int startY, int width, int height, int mouseX, int mouseY) {
            if (!node.hasMultiblockOption() && !ApiMods.getAdapterForNode(node).supportsAddons(node) && !dialog.isCustomBuilderActive()) {
                int bannerY = startY + 12;
                graphics.drawCenteredString(font, Component.translatable("gui.gtcalcboard.config.singleblock_no_addons").getString(), startX + width / 2, bannerY, 0xFFAAAAAA);
                graphics.drawCenteredString(font, Component.translatable("gui.gtcalcboard.config.singleblock_custom_hint").getString(), startX + width / 2, bannerY + 16, 0xFF888888);
                return;
            }

            List<ApiCatalogAddon> filtered = getFilteredCatalog(node);
            int totalCards = filtered.size();

            boolean isListView = ApiStorage.getInstance().isAddonCatalogListView();
            int scrollbarW = 6;
            int gridW = width - scrollbarW - 2;

            int cols;
            int visibleRows;
            int cardW;
            int cardH;

            if (isListView) {
                cols = 1;
                cardH = 20;
                visibleRows = Math.max(4, (height - 22) / (cardH + 2));
                cardW = gridW;
            } else {
                cardH = 50;
                int minCardW = 120;
                cols = Math.max(3, (gridW + 4) / (minCardW + 4));
                visibleRows = Math.max(2, (height - 22) / (cardH + 4));
                cardW = (gridW - ((cols - 1) * 4)) / cols;
            }

            int cardsPerPage = cols * visibleRows;
            int maxRows = (int) Math.ceil((double) totalCards / (double) cols);
            int maxScroll = Math.max(0, maxRows - visibleRows);
            if (catalogScroll > maxScroll) catalogScroll = maxScroll;

            int totalPages = Math.max(1, (int) Math.ceil((double) totalCards / (double) cardsPerPage));
            int currentPage = Math.min(totalPages, (int) Math.ceil((double) (catalogScroll + visibleRows) / (double) visibleRows));

            int viewBtnW = 16;
            int navW = (totalPages > 1) ? 76 : 0;
            int pillSpace = 100;
            int searchW = Math.max(50, width - pillSpace - navW - viewBtnW - 16);

            if (searchBox != null) {
                searchBox.setX(startX + 2);
                searchBox.setY(startY);
                searchBox.setWidth(searchW);
                searchBox.render(graphics, mouseX, mouseY, 0);

                if (!searchBox.getValue().isEmpty()) {
                    int clearBtnX = startX + searchW - 14;
                    int clearBtnY = startY + 2;
                    boolean clearHover = mouseX >= clearBtnX && mouseX <= clearBtnX + 12 && mouseY >= clearBtnY && mouseY <= clearBtnY + 12;
                    graphics.fill(clearBtnX, clearBtnY, clearBtnX + 12, clearBtnY + 12, clearHover ? 0xFF772222 : 0xFF3D2020);
                    graphics.renderOutline(clearBtnX, clearBtnY, 12, 12, clearHover ? 0xFFA03333 : 0xFF553030);
                    graphics.drawCenteredString(font, "✕", clearBtnX + 6, clearBtnY + 2, 0xFFFFFFFF);
                }
            }

            // View Mode Toggle Button [▦ / ☰]
            int viewBtnX = startX + searchW + 4;
            boolean viewHov = mouseX >= viewBtnX && mouseX <= viewBtnX + viewBtnW && mouseY >= startY && mouseY <= startY + 14;
            graphics.fill(viewBtnX, startY, viewBtnX + viewBtnW, startY + 14, viewHov ? 0xFF3D4558 : 0xFF222733);
            graphics.renderOutline(viewBtnX, startY, viewBtnW, 14, viewHov ? 0xFF58D3FF : 0xFF333A48);
            graphics.drawCenteredString(font, isListView ? "☰" : "▦", viewBtnX + viewBtnW / 2, startY + 3, viewHov ? 0xFF58D3FF : 0xFFCCCCCC);
            if (viewHov) {
                String viewModeKey = isListView ? "gui.gtcalcboard.config.view_mode.list" : "gui.gtcalcboard.config.view_mode.grid";
                dialog.setDeferredTooltip(List.of(Component.translatable(viewModeKey)));
            }

            if (totalPages > 1) {
                int navX = viewBtnX + viewBtnW + 4;
                boolean prevHov = mouseX >= navX && mouseX <= navX + 14 && mouseY >= startY && mouseY <= startY + 14;
                graphics.fill(navX, startY, navX + 14, startY + 14, prevHov ? 0xFF3D4558 : 0xFF222733);
                graphics.renderOutline(navX, startY, 14, 14, prevHov ? 0xFF58D3FF : 0xFF333A48);
                graphics.drawCenteredString(font, "◀", navX + 7, startY + 3, catalogScroll > 0 ? 0xFFFFFFFF : 0xFF666666);

                String pageText = currentPage + "/" + totalPages;
                graphics.drawCenteredString(font, "§7" + pageText, navX + 38, startY + 3, 0xFFE0E0E0);

                boolean nextHov = mouseX >= navX + 62 && mouseX <= navX + 76 && mouseY >= startY && mouseY <= startY + 14;
                graphics.fill(navX + 62, startY, navX + 76, startY + 14, nextHov ? 0xFF3D4558 : 0xFF222733);
                graphics.renderOutline(navX + 62, startY, 14, 14, nextHov ? 0xFF58D3FF : 0xFF333A48);
                graphics.drawCenteredString(font, "▶", navX + 69, startY + 3, catalogScroll < maxScroll ? 0xFFFFFFFF : 0xFF666666);
            }

            Card.renderIndexerStatusPill(graphics, font, startX + width - 2, startY, mouseX, mouseY, dialog);

            int gridStartY = startY + 18;

            if (maxScroll > 0) {
                int sbX = startX + width - 5;
                int sbY = gridStartY;
                int rowSpacing = isListView ? (cardH + 2) : (cardH + 4);
                int sbH = visibleRows * rowSpacing - 4;
                graphics.fill(sbX, sbY, sbX + 4, sbY + sbH, 0xFF141720);
                graphics.renderOutline(sbX, sbY, 4, sbH, 0xFF2A3140);

                float thumbRatio = (float) visibleRows / (float) maxRows;
                int thumbH = Math.max(14, (int) (sbH * thumbRatio));
                int thumbY = sbY + (int) ((sbH - thumbH) * ((float) catalogScroll / (float) maxScroll));
                graphics.fill(sbX, thumbY, sbX + 4, thumbY + thumbH, 0xFF4A556B);
                graphics.renderOutline(sbX, thumbY, 4, thumbH, 0xFF657592);
            }

            if (filtered.isEmpty()) {
                boolean isCatalogEmpty = ApiCatalogAddon.Catalog.getInstance().getAllAddons().isEmpty();
                if (isCatalogEmpty && !ApiCatalogAddon.Catalog.getInstance().isReady()) {
                    if (!ApiCatalogAddon.Catalog.getInstance().isLoading()) {
                        ApiCatalogAddon.Catalog.getInstance().preloadAsync();
                    }
                    double prog = ApiCatalogAddon.Catalog.getInstance().getExhaustiveProgress();
                    int pct = (int) (prog * 100.0);
                    String msg = "§e⏳ " + Component.translatable("gui.gtcalcboard.loading_addons").getString() + " (" + pct + "%)";
                    int centerY = gridStartY + (visibleRows * cardH) / 2;
                    graphics.drawCenteredString(font, msg, startX + width / 2, centerY - 14, 0xFFE0C040);

                    int barW = Math.min(220, width - 40);
                    int barH = 6;
                    int barX = (startX + width / 2) - (barW / 2);
                    int barY = centerY + 2;

                    graphics.fill(barX, barY, barX + barW, barY + barH, 0xFF222733);
                    graphics.renderOutline(barX, barY, barW, barH, 0xFF3D4659);

                    float fillRatio = Math.max(0.05f, (float) prog);
                    int fillW = (int) (barW * fillRatio);
                    graphics.fill(barX + 1, barY + 1, barX + fillW - 1, barY + barH - 1, 0xFF4A90E2);
                    return;
                } else {
                    String msg = (searchBox != null && !searchBox.getValue().isEmpty())
                            ? "§8" + Component.translatable("gui.gtcalcboard.search.no_results").getString()
                            : (!node.isMultiblock()
                                    ? Component.translatable("gui.gtcalcboard.config.singleblock_no_addons").getString()
                                    : "§8" + Component.translatable("gui.gtcalcboard.search.no_results").getString());
                    graphics.drawCenteredString(font, msg, startX + width / 2, gridStartY + 24, 0xFF888888);
                    return;
                }
            }

            updatePageCardCache(font, node, filtered, catalogScroll * cols, cardsPerPage, catalogScroll, cols, cardW, isListView);

            ApiCatalogAddon hoveredAddon = null;

            for (int i = 0; i < pageCardCache.size(); i++) {
                Card.CachedCardData card = pageCardCache.get(i);
                int col = i % cols;
                int row = i / cols;
                int rowSpacing = isListView ? (cardH + 2) : (cardH + 4);
                int bx = isListView ? (startX + 2) : (startX + col * (cardW + 4));
                int by = gridStartY + row * rowSpacing;

                boolean hover = mouseX >= bx && mouseX <= bx + cardW && mouseY >= by && mouseY <= by + cardH;
                ApiCatalogAddon addon = card.addon();

                int fillCol = card.isInstalled() ? (hover ? 0xFF2A2026 : 0xFF1C3247) : (hover ? 0xFF273142 : 0xFF202430);
                int borderCol = card.isInstalled() ? (hover ? 0xFFFF6B6B : 0xFF58D3FF) : (hover ? 0xFF58D3FF : 0xFF363E50);
                if (!card.isInstalled() && card.isThermalFull()) {
                    fillCol = hover ? 0xFF22242C : 0xFF191B22;
                    borderCol = 0xFF2B303C;
                }

                graphics.fill(bx, by, bx + cardW, by + cardH, fillCol);
                graphics.renderOutline(bx, by, cardW, cardH, borderCol);

                ItemStack sample = card.sample();
                if (isListView) {
                    Card.renderListViewCard(graphics, font, card, sample, bx, by, cardW, hover);
                } else {
                    Card.renderGridViewCard(graphics, font, card, sample, bx, by, cardW, cardH, hover);
                }

                if (hover) {
                    hoveredAddon = addon;
                }
            }

            if (hoveredAddon != null) {
                Card.renderAddonHoverTooltip(node, hoveredAddon, dialog);
            }
        }

        private boolean isPageCardCacheValid(ApiModelNode node, int scroll, int cols, int cardW, boolean isListView, int filteredSize) {
            if (pageCardCache == null) return false;
            if (cachedPageScroll != scroll) return false;
            if (cachedCols != cols) return false;
            if (cachedCardW != cardW) return false;
            if (cachedIsListView != isListView) return false;
            if (cachedFilteredSize != filteredSize) return false;
            int currentAddonHash = node != null ? node.getAddons().hashCode() : 0;
            return cachedNodeAddonHash == currentAddonHash;
        }

        private void updatePageCardCache(Font font, ApiModelNode node, List<ApiCatalogAddon> filtered, int startIndex, int count, int scroll, int cols, int cardW, boolean isListView) {
            if (isPageCardCacheValid(node, scroll, cols, cardW, isListView, filtered.size())) {
                return;
            }

            List<Card.CachedCardData> list = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                int cardIndex = startIndex + i;
                if (cardIndex >= filtered.size()) break;
                ApiCatalogAddon addon = filtered.get(cardIndex);
                list.add(Card.buildCardData(font, node, addon, cardW, isListView, dialog));
            }

            this.pageCardCache = list;
            this.cachedPageScroll = scroll;
            this.cachedCols = cols;
            this.cachedCardW = cardW;
            this.cachedIsListView = isListView;
            this.cachedFilteredSize = filtered.size();
            this.cachedNodeAddonHash = node != null ? node.getAddons().hashCode() : 0;
        }

        public boolean mouseClicked(double mX, double mY, int button, ApiModelNode node, int startX, int startY, int width, int height, ClientGuiScreen parent) {
            if (!node.hasMultiblockOption() && !ApiMods.getAdapterForNode(node).supportsAddons(node) && !dialog.isCustomBuilderActive()) {
                return false;
            }

            List<ApiCatalogAddon> filtered = getFilteredCatalog(node);
            int totalCards = filtered.size();

            boolean isListView = ApiStorage.getInstance().isAddonCatalogListView();
            int scrollbarW = 6;
            int gridW = width - scrollbarW - 2;

            int cols;
            int visibleRows;
            int cardW;
            int cardH;

            if (isListView) {
                cols = 1;
                cardH = 20;
                visibleRows = Math.max(4, (height - 22) / (cardH + 2));
                cardW = gridW;
            } else {
                cardH = 50;
                int minCardW = 120;
                cols = Math.max(3, (gridW + 4) / (minCardW + 4));
                visibleRows = Math.max(2, (height - 22) / (cardH + 4));
                cardW = (gridW - ((cols - 1) * 4)) / cols;
            }

            int cardsPerPage = cols * visibleRows;
            int maxRows = (int) Math.ceil((double) totalCards / (double) cols);
            int maxScroll = Math.max(0, maxRows - visibleRows);
            int totalPages = Math.max(1, (int) Math.ceil((double) totalCards / (double) cardsPerPage));

            int viewBtnW = 16;
            int navW = (totalPages > 1) ? 76 : 0;
            int pillSpace = 100;
            int searchW = Math.max(50, width - pillSpace - navW - viewBtnW - 16);

            if (searchBox != null) {
                searchBox.setX(startX + 2);
                searchBox.setY(startY);
                searchBox.setWidth(searchW);

                if (!searchBox.getValue().isEmpty()) {
                    int clearBtnX = startX + searchW - 14;
                    int clearBtnY = startY + 2;
                    if (mX >= clearBtnX && mX <= clearBtnX + 12 && mY >= clearBtnY && mY <= clearBtnY + 12) {
                        searchBox.setValue("");
                        catalogScroll = 0;
                        return true;
                    }
                }

                boolean clicked = searchBox.mouseClicked(mX, mY, button);
                searchBox.setFocused(clicked);
                if (clicked) return true;
            }

            // View Mode Toggle Button
            int viewBtnX = startX + searchW + 4;
            if (mX >= viewBtnX && mX <= viewBtnX + viewBtnW && mY >= startY && mY <= startY + 14) {
                boolean nextView = !ApiStorage.getInstance().isAddonCatalogListView();
                ApiStorage.getInstance().setAddonCatalogListView(nextView);
                ApiStorage.getInstance().saveForCurrentContext();
                catalogScroll = 0;
                Minecraft.getInstance().getSoundManager().play(
                        net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F)
                );
                return true;
            }

            if (totalPages > 1) {
                int navX = viewBtnX + viewBtnW + 4;
                if (mX >= navX && mX <= navX + 14 && mY >= startY && mY <= startY + 14) {
                    if (catalogScroll > 0) {
                        catalogScroll = Math.max(0, catalogScroll - visibleRows);
                    }
                    return true;
                }
                if (mX >= navX + 62 && mX <= navX + 76 && mY >= startY && mY <= startY + 14) {
                    if (catalogScroll < maxScroll) {
                        catalogScroll = Math.min(maxScroll, catalogScroll + visibleRows);
                    }
                    return true;
                }
            }

            int gridStartY = startY + 18;

            if (maxScroll > 0) {
                int sbX = startX + width - 8;
                int sbY = gridStartY;
                int rowSpacing = isListView ? (cardH + 2) : (cardH + 4);
                int sbH = visibleRows * rowSpacing - 4;
                if (mX >= sbX && mX <= sbX + 8 && mY >= sbY && mY <= sbY + sbH) {
                    float clickRatio = (float) (mY - sbY) / (float) sbH;
                    catalogScroll = Math.max(0, Math.min(maxScroll, (int) Math.round(clickRatio * maxScroll)));
                    return true;
                }
            }

            ApiMods.Adapter adapter = ApiMods.getAdapterForNode(node);
            for (int i = 0; i < cardsPerPage; i++) {
                int cardIndex = (catalogScroll * cols) + i;
                if (cardIndex >= totalCards) break;

                int col = i % cols;
                int row = i / cols;
                int rowSpacing = isListView ? (cardH + 2) : (cardH + 4);
                int bx = isListView ? (startX + 2) : (startX + col * (cardW + 4));
                int by = gridStartY + row * rowSpacing;

                if (mX >= bx && mX <= bx + cardW && mY >= by && mY <= by + cardH) {
                    ApiCatalogAddon addon = filtered.get(cardIndex);
                    Card.handleCardClick(node, addon, button, adapter);
                    invalidateCache();
                    if (parent != null) parent.markSummaryDirty();
                    return true;
                }
            }

            return false;
        }

        public boolean mouseScrolled(double mouseX, double mouseY, double delta, ApiModelNode node, int startX, int startY, int width, int height) {
            List<ApiCatalogAddon> filtered = getFilteredCatalog(node);
            boolean isListView = ApiStorage.getInstance().isAddonCatalogListView();
            int scrollbarW = 6;
            int gridW = width - scrollbarW - 2;
            int cols = isListView ? 1 : Math.max(3, (gridW + 4) / 124);
            int cardH = isListView ? 20 : 50;
            int rowSpacing = isListView ? (cardH + 2) : (cardH + 4);
            int visibleRows = isListView ? Math.max(4, (height - 22) / rowSpacing) : Math.max(2, (height - 22) / rowSpacing);

            int maxRows = (int) Math.ceil((double) filtered.size() / (double) cols);
            int maxScroll = Math.max(0, maxRows - visibleRows);
            if (maxScroll > 0) {
                catalogScroll = Math.max(0, Math.min(maxScroll, catalogScroll - (int) Math.signum(delta)));
                return true;
            }
            return false;
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (searchBox != null) {
                if (searchBox.keyPressed(keyCode, scanCode, modifiers)) {
                    catalogScroll = 0;
                }
                if (searchBox.isFocused()) {
                    return true;
                }
            }
            return false;
        }

        public boolean charTyped(char codePoint, int modifiers) {
            if (searchBox != null) {
                if (searchBox.charTyped(codePoint, modifiers)) {
                    catalogScroll = 0;
                    return true;
                }
            }
            return false;
        }

        public static int getMaxHatchSlotsAllowed(ApiModelNode node, ApiCatalogAddon addon) { return HatchSlots.getMaxHatchSlotsAllowed(node, addon); }
        public static int getTotalInstalledHatchesOfSameType(ApiModelNode node, ApiCatalogAddon addon) { return HatchSlots.getTotalInstalledHatchesOfSameType(node, addon); }
        public static CompatGregtechAddons.Hatch.HatchType getHatchType(ApiCatalogAddon addon) { return HatchSlots.getHatchType(addon); }
    }

    /**
     * Renderer and layout coordinator for category filter chips in the addon catalog.
     */
    public static final class CategoryChips {

        private CategoryChips() {}

        public static String getCategoryLabel(ApiCatalogAddon.Category cat) {
            if (cat == null) return Component.translatable("gui.gtcalcboard.addon_cat.all").getString();
            return Component.translatable(cat.getTranslatableKey()).getString();
        }

        public static List<ApiCatalogAddon.Category> getAllCategoriesForFilter(ApiModelNode node) {
            List<ApiCatalogAddon.Category> list = new ArrayList<>();
            list.add(null);
            List<ApiCatalogAddon.Category> relCats = ApiCatalogAddon.getRelevantCategories(node);
            ApiMods.Adapter adapter = ApiMods.getAdapterForNode(node);
            List<ApiCatalogAddon> allAddons = ApiCatalogAddon.Catalog.getInstance().getAllAddons();

            java.util.Set<ApiCatalogAddon.Category> activeCategories = new java.util.HashSet<>();
            if (adapter != null) {
                for (ApiCatalogAddon r : adapter.getResetAddonCards(node)) {
                    if (r != null && adapter.isAddonCompatible(node, r)) {
                        activeCategories.add(r.getCategory());
                    }
                }
            }

            for (ApiCatalogAddon a : allAddons) {
                if (a != null && a.isCompatibleWith(node)) {
                    activeCategories.add(a.getCategory());
                }
            }

            for (ApiCatalogAddon.Category cat : relCats) {
                if (cat != null && !cat.equals(ApiCatalogAddon.Category.CUSTOM) && !cat.equals(ApiCatalogAddon.Category.MANUAL_OVERRIDE) && !list.contains(cat)) {
                    if (cat.equals(ApiCatalogAddon.Category.THREADING)
                            || cat.equals(ApiCatalogAddon.Category.MCF_MODULE)
                            || cat.equals(ApiCatalogAddon.Category.BACTERIA_STATS)
                            || (cat.equals(ApiCatalogAddon.Category.HEATER) && com.gtceu.calcboard.CompatCreate.Properties.isCreateBoiler(node))
                            || activeCategories.contains(cat)) {
                        list.add(cat);
                    }
                }
            }
            list.add(ApiCatalogAddon.Category.MANUAL_OVERRIDE);
            list.add(ApiCatalogAddon.Category.CUSTOM);
            return list;
        }

        public static double ensureCategoryVisible(ApiModelNode node, ApiCatalogAddon.Category targetCat, int dialogWidth, double currentScrollX, List<ApiCatalogAddon.Category> allCats) {
            if (node == null) return currentScrollX;
            int targetIdx = allCats.indexOf(targetCat);
            if (targetIdx < 0) return currentScrollX;
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.font == null) return currentScrollX;
            Font font = mc.font;
            int chipLeft = 0;
            for (int i = 0; i < targetIdx; i++) {
                chipLeft += font.width(getCategoryLabel(allCats.get(i))) + 12 + 4;
            }
            int chipW = font.width(getCategoryLabel(allCats.get(targetIdx))) + 12;
            int availW = dialogWidth - 20;
            if (chipLeft < currentScrollX) {
                return chipLeft;
            } else if (chipLeft + chipW > currentScrollX + availW) {
                return chipLeft + chipW - availW;
            }
            return currentScrollX;
        }

        public static double renderCategoryFilterChips(
                GuiGraphics graphics, Font font, ApiModelNode node, int startX, int startY, int dialogW,
                int mouseX, int mouseY, double categoryScrollX, ClientDialogMachine dialog, List<ApiCatalogAddon.Category> allCats) {
            int totalCats = allCats.size();
            int availW = dialogW - 20;

            int totalWidth = 0;
            List<Integer> chipWidths = new ArrayList<>();
            for (ApiCatalogAddon.Category cat : allCats) {
                int w = font.width(getCategoryLabel(cat)) + 12;
                chipWidths.add(w);
                totalWidth += w + 4;
            }
            totalWidth = Math.max(0, totalWidth - 4);

            boolean needsScroll = totalWidth > availW;
            int scrollAreaX = startX + (needsScroll ? 8 : 0);
            int scrollAreaW = availW - (needsScroll ? 16 : 0);

            double maxCategoryScrollX = Math.max(0, totalWidth - scrollAreaW);
            categoryScrollX = Math.max(0, Math.min(maxCategoryScrollX, categoryScrollX));

            if (maxCategoryScrollX > 0 && categoryScrollX > 2) {
                graphics.drawString(font, "◀", startX, startY + 4, 0xFFFFAA00, false);
            }

            dialog.enableScaledScissor(graphics, scrollAreaX, startY - 1, scrollAreaX + scrollAreaW, startY + 17);

            int cx = scrollAreaX - (int) categoryScrollX;
            for (int i = 0; i < totalCats; i++) {
                ApiCatalogAddon.Category cat = allCats.get(i);
                int bw = chipWidths.get(i);
                boolean active = dialog.isCustomBuilderActive() ? (cat != null && cat.equals(ApiCatalogAddon.Category.CUSTOM))
                        : ((dialog.getSelectedCategory() == null && cat == null) || (dialog.getSelectedCategory() != null && dialog.getSelectedCategory().equals(cat)));
                if (cx + bw >= scrollAreaX && cx <= scrollAreaX + scrollAreaW) {
                    renderChip(graphics, font, getCategoryLabel(cat), active, cx, startY, bw, mouseX, mouseY, scrollAreaX, scrollAreaX + scrollAreaW);
                }
                cx += bw + 4;
            }

            ClientGui.Scissor.disableScissor(graphics);

            if (maxCategoryScrollX > 0 && categoryScrollX < maxCategoryScrollX - 2) {
                graphics.drawString(font, "▶", startX + availW - 6, startY + 4, 0xFFFFAA00, false);
            }

            return categoryScrollX;
        }

        private static void renderChip(GuiGraphics graphics, Font font, String label, boolean active, int bx, int by, int bw, int mouseX, int mouseY, int clipMinX, int clipMaxX) {
            boolean hover = mouseX >= bx && mouseX <= bx + bw && mouseY >= by && mouseY <= by + 16 && mouseX >= clipMinX && mouseX <= clipMaxX;
            graphics.fill(bx, by, bx + bw, by + 16, active ? 0xFF1B1E28 : (hover ? 0xFF2E3544 : 0xFF222733));
            graphics.renderOutline(bx, by, bw, 16, active ? 0xFF58D3FF : 0xFF333A48);
            graphics.drawCenteredString(font, label, bx + bw / 2, by + 4, active ? 0xFF58D3FF : 0xFF9CA5B8);
        }
    }

    /**
     * Helper providing hatch slot capacity checks, installed counts, and hatch type resolution.
     */
    public static final class HatchSlots {

        private HatchSlots() {}

        public static int getMaxHatchSlotsAllowed(ApiModelNode node, ApiCatalogAddon addon) {
            if (node == null || addon == null) return 1;
            CompatGregtechAddons.Hatch.HatchType type = getHatchType(addon);

            int reqCount = switch (type) {
                case FLUID_OUTPUT -> (int) node.getOutputs().stream().filter(ApiModelRecipe.Stack::isFluid).count();
                case FLUID_INPUT -> (int) node.getInputs().stream().filter(ApiModelRecipe.Stack::isFluid).count();
                case ITEM_OUTPUT -> (int) node.getOutputs().stream().filter(ApiModelRecipe.Stack::isItem).count();
                case ITEM_INPUT -> (int) node.getInputs().stream().filter(ApiModelRecipe.Stack::isItem).count();
                case DUAL_INPUT -> Math.max(
                        (int) node.getInputs().stream().filter(ApiModelRecipe.Stack::isFluid).count(),
                        (int) node.getInputs().stream().filter(ApiModelRecipe.Stack::isItem).count()
                );
                case DUAL_OUTPUT -> Math.max(
                        (int) node.getOutputs().stream().filter(ApiModelRecipe.Stack::isFluid).count(),
                        (int) node.getOutputs().stream().filter(ApiModelRecipe.Stack::isItem).count()
                );
                default -> 1;
            };

            ResourceLocation mbId = node.getMachineIcon();
            if (mbId == null || !ApiCatalogMultiblocks.isMultiblock(mbId)) {
                mbId = node.getMultiblockWorkstation();
            }

            if (mbId != null) {
                int rFluidOut = (int) node.getOutputs().stream().filter(ApiModelRecipe.Stack::isFluid).count();
                int rItemOut = (int) node.getOutputs().stream().filter(ApiModelRecipe.Stack::isItem).count();
                int rFluidIn = (int) node.getInputs().stream().filter(ApiModelRecipe.Stack::isFluid).count();
                int rItemIn = (int) node.getInputs().stream().filter(ApiModelRecipe.Stack::isItem).count();
                var def = com.gtceu.calcboard.ApiCatalogParts.Structures.getMatchingStructure(mbId, rFluidOut, rItemOut, rFluidIn, rItemIn);
                if (def == null) {
                    def = com.gtceu.calcboard.ApiCatalogParts.Structures.getStructure(mbId);
                }
                if (def != null) {
                    int defSlots = switch (type) {
                        case FLUID_OUTPUT -> def.outputHatchSlotCount();
                        case FLUID_INPUT -> def.inputHatchSlotCount();
                        case ITEM_OUTPUT -> def.outputBusSlotCount();
                        case ITEM_INPUT -> def.inputBusSlotCount();
                        default -> 1;
                    };
                    reqCount = Math.max(reqCount, defSlots);
                }
            }

            return Math.max(1, reqCount);
        }

        public static int getTotalInstalledHatchesOfSameType(ApiModelNode node, ApiCatalogAddon addon) {
            if (node == null || addon == null) return 0;
            CompatGregtechAddons.Hatch.HatchType type = getHatchType(addon);
            int total = 0;
            for (ApiCatalogAddon a : node.getAddons()) {
                if (a.getCategory() == ApiCatalogAddon.Category.HATCH_BUS) {
                    if (getHatchType(a) == type) {
                        total++;
                    }
                }
            }
            return total;
        }

        public static CompatGregtechAddons.Hatch.HatchType getHatchType(ApiCatalogAddon addon) {
            if (addon instanceof CompatGregtechAddons.Hatch gh) return gh.getHatchType();
            var stats = com.gtceu.calcboard.CompatGregtechHatches.Hatches.extractStatsFromMachineDef(null, addon.getItemIcon());
            if (stats != null) return stats.hatchType();
            String path = addon.getId().toLowerCase(Locale.ROOT);
            if (path.contains("input_hatch") || path.contains("fluid_import")) return CompatGregtechAddons.Hatch.HatchType.FLUID_INPUT;
            if (path.contains("output_bus") || path.contains("export_bus")) return CompatGregtechAddons.Hatch.HatchType.ITEM_OUTPUT;
            if (path.contains("input_bus") || path.contains("import_bus")) return CompatGregtechAddons.Hatch.HatchType.ITEM_INPUT;
            return CompatGregtechAddons.Hatch.HatchType.FLUID_OUTPUT;
        }
    }

    public static class CustomAddon {

        private final ClientDialogMachine dialog;
        private EditBox customNameBox;
        private double customDurationMult = 1.0;
        private double customEutMult = 1.0;
        private int customParallelMult = 1;

        public CustomAddon(ClientDialogMachine dialog) {
            this.dialog = dialog;
        }

        public void init() {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.font != null) {
                this.customNameBox = new EditBox(mc.font, 0, 0, 160, 14, Component.translatable("gui.gtcalcboard.config.custom_name_hint"));
                this.customNameBox.setMaxLength(64);
                this.customNameBox.setValue(Component.translatable("gui.gtcalcboard.config.custom_name_default").getString());
            }
            this.customDurationMult = 1.0;
            this.customEutMult = 1.0;
            this.customParallelMult = 1;
        }

        public void render(GuiGraphics graphics, Font font, int startX, int startY, int width, int height, int mouseX, int mouseY) {
            if (customNameBox != null) {
                customNameBox.setX(startX + 4);
                customNameBox.setY(startY + 4);
                customNameBox.setWidth(180);
                customNameBox.render(graphics, mouseX, mouseY, 0);
            }

            int rowY = startY + 24;
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.config.time_mult", String.format("%.2fx", customDurationMult)).getString(), startX + 6, rowY + 3, 0xFFFFFFFF, false);
            renderMiniBtn(graphics, font, "-0.1x", startX + 110, rowY, 32, mouseX, mouseY);
            renderMiniBtn(graphics, font, "1.0x", startX + 146, rowY, 26, mouseX, mouseY);
            renderMiniBtn(graphics, font, "+0.1x", startX + 176, rowY, 32, mouseX, mouseY);

            rowY += 20;
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.config.eut_mult", String.format("%.2fx", customEutMult)).getString(), startX + 6, rowY + 3, 0xFFFFFFFF, false);
            renderMiniBtn(graphics, font, "-0.05x", startX + 110, rowY, 36, mouseX, mouseY);
            renderMiniBtn(graphics, font, "1.0x", startX + 150, rowY, 26, mouseX, mouseY);
            renderMiniBtn(graphics, font, "+0.05x", startX + 180, rowY, 36, mouseX, mouseY);

            rowY += 20;
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.config.parallel_mult", String.valueOf(customParallelMult)).getString(), startX + 6, rowY + 3, 0xFFFFFFFF, false);
            renderMiniBtn(graphics, font, "1x", startX + 70, rowY, 22, mouseX, mouseY);
            renderMiniBtn(graphics, font, "4x", startX + 96, rowY, 22, mouseX, mouseY);
            renderMiniBtn(graphics, font, "16x", startX + 122, rowY, 26, mouseX, mouseY);
            renderMiniBtn(graphics, font, "64x", startX + 152, rowY, 26, mouseX, mouseY);

            int createBtnX = startX + width - 130;
            boolean btnH = mouseX >= createBtnX && mouseX <= createBtnX + 126 && mouseY >= startY + 45 && mouseY <= startY + 68;
            graphics.fill(createBtnX, startY + 45, createBtnX + 126, startY + 68, btnH ? 0xFF358050 : 0xFF24603B);
            graphics.renderOutline(createBtnX, startY + 45, 126, 23, 0xFF4EA86F);
            graphics.drawCenteredString(font, Component.translatable("gui.gtcalcboard.config.create_install").getString(), createBtnX + 63, startY + 52, 0xFFFFFFFF);
        }

        private void renderMiniBtn(GuiGraphics graphics, Font font, String label, int bx, int by, int bw, int mouseX, int mouseY) {
            boolean h = mouseX >= bx && mouseX <= bx + bw && mouseY >= by && mouseY <= by + 14;
            graphics.fill(bx, by, bx + bw, by + 14, h ? 0xFF3F4658 : 0xFF2B313E);
            graphics.renderOutline(bx, by, bw, 14, 0xFF454E62);
            graphics.drawCenteredString(font, label, bx + bw / 2, by + 3, 0xFFE0E6F0);
        }

        public boolean mouseClicked(double mX, double mY, int button, int startX, int startY, int width, int height, ApiModelNode node, ClientGuiScreen parent) {
            if (customNameBox != null) {
                customNameBox.setX(startX + 4);
                customNameBox.setY(startY + 4);
                customNameBox.setWidth(180);
                boolean clicked = customNameBox.mouseClicked(mX, mY, button);
                customNameBox.setFocused(clicked);
                if (clicked) return true;
            }

            int rowY = startY + 24;
            if (mX >= startX + 110 && mX <= startX + 142 && mY >= rowY && mY <= rowY + 14) {
                customDurationMult = Math.max(0.1, customDurationMult - 0.1);
                return true;
            }
            if (mX >= startX + 146 && mX <= startX + 172 && mY >= rowY && mY <= rowY + 14) {
                customDurationMult = 1.0;
                return true;
            }
            if (mX >= startX + 176 && mX <= startX + 208 && mY >= rowY && mY <= rowY + 14) {
                customDurationMult += 0.1;
                return true;
            }

            rowY += 20;
            if (mX >= startX + 110 && mX <= startX + 146 && mY >= rowY && mY <= rowY + 14) {
                customEutMult = Math.max(0.05, customEutMult - 0.05);
                return true;
            }
            if (mX >= startX + 150 && mX <= startX + 176 && mY >= rowY && mY <= rowY + 14) {
                customEutMult = 1.0;
                return true;
            }
            if (mX >= startX + 180 && mX <= startX + 216 && mY >= rowY && mY <= rowY + 14) {
                customEutMult += 0.05;
                return true;
            }

            rowY += 20;
            if (mX >= startX + 70 && mX <= startX + 92 && mY >= rowY && mY <= rowY + 14) {
                customParallelMult = 1;
                return true;
            }
            if (mX >= startX + 96 && mX <= startX + 118 && mY >= rowY && mY <= rowY + 14) {
                customParallelMult = 4;
                return true;
            }
            if (mX >= startX + 122 && mX <= startX + 148 && mY >= rowY && mY <= rowY + 14) {
                customParallelMult = 16;
                return true;
            }
            if (mX >= startX + 152 && mX <= startX + 178 && mY >= rowY && mY <= rowY + 14) {
                customParallelMult = 64;
                return true;
            }

            int createBtnX = startX + width - 130;
            if (mX >= createBtnX && mX <= createBtnX + 126 && mY >= startY + 45 && mY <= startY + 68) {
                String cName = customNameBox != null ? customNameBox.getValue().trim() : "Custom Mod";
                if (cName.isEmpty()) cName = "Custom Mod";
                ApiCatalogAddon customAddon = ApiCatalogAddon.custom(cName, customDurationMult, customEutMult, customParallelMult);
                ApiCatalogAddon.Catalog.getInstance().registerCustomAddon(customAddon);
                node.addAddon(customAddon.copy());
                if (parent != null) parent.markSummaryDirty();
                return true;
            }

            return false;
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (customNameBox != null && customNameBox.isFocused()) {
                return customNameBox.keyPressed(keyCode, scanCode, modifiers);
            }
            return false;
        }

        public boolean charTyped(char codePoint, int modifiers) {
            if (customNameBox != null && customNameBox.isFocused()) {
                return customNameBox.charTyped(codePoint, modifiers);
            }
            return false;
        }
    }
}
