package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

/** The add-on parts of the machine settings dialog: installed add-ons tray, add-on catalog, custom add-on builder. */
public final class ClientDialogAddons {
    private ClientDialogAddons() {}

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private static String tr(String key) {
        return Component.translatable(key).getString();
    }

    /** Placeholder cards that remove the rotor or reflector. */
    private static boolean isResetCard(CoreCatalogAddon addon) {
        String id = addon.getId();
        return "gtceu:rotor_standard".equals(id) || "gtceu:reflector_none".equals(id);
    }

    private static void resetRotor(CoreModelNode node) {
        node.setRotorEfficiency(100);
        node.setRotorPower(100);
        node.setRotorName("Standard (100%)");
    }

    /** Name, mod-specific lines, and the description when the mod adds nothing. */
    private static List<Component> baseTooltip(CoreModelNode node, CoreCatalogAddon addon, boolean installed) {
        List<Component> tooltip = new ArrayList<>();
        tooltip.add(Component.literal("§f" + addon.getName()));
        CoreMods.getAdapterForNode(node).buildAddonTooltip(node, addon, installed, tooltip);
        String desc = addon.getDescription();
        if (tooltip.size() <= 1 && desc != null && !desc.isEmpty()) tooltip.add(Component.literal("§7" + desc));
        return tooltip;
    }

    // ---- Installed add-ons tray ----

    public static class ActiveAddons {
        private static final int PER_PAGE = 10;
        private final ClientDialogMachine dialog;
        private int scrollOffset = 0;

        public ActiveAddons(ClientDialogMachine dialog) {
            this.dialog = dialog;
        }

        public void resetScroll() {
            scrollOffset = 0;
        }

        /** Mouse wheel over the tray moves one add-on per notch. */
        public void scroll(double delta) {
            if (delta < 0) {
                scrollOffset++;
            } else if (delta > 0 && scrollOffset > 0) {
                scrollOffset--;
            }
        }

        private static void navButton(GuiGraphics g, Font font, int bx, int by, String label, boolean enabled, int mX, int mY) {
            g.fill(bx, by, bx + 16, by + 12, in(mX, mY, bx, by, 16, 12) ? 0xFF3E485A : 0xFF242A35);
            g.renderOutline(bx, by, 16, 12, 0xFF4A556B);
            g.drawCenteredString(font, label, bx + 8, by + 2, enabled ? 0xFFFFFFFF : 0xFF666666);
        }

        public void render(GuiGraphics g, Font font, CoreModelNode node, int x, int y, int dialogW, int mX, int mY) {
            g.fill(x + 6, y + 70, x + dialogW - 6, y + 124, 0xFF1A1C25);
            g.renderOutline(x + 6, y + 70, dialogW - 12, 54, 0xFF353C4D);

            List<CoreCatalogAddon> active = node.getAddons();
            int maxScroll = Math.max(0, active.size() - PER_PAGE);
            if (scrollOffset > maxScroll) scrollOffset = maxScroll;

            g.drawString(font, "§b" + Component.translatable("gui.gtcalcboard.config.active_addons", String.valueOf(active.size())).getString(), x + 10, y + 73, 0xFFD0D6E4, false);
            if (active.isEmpty()) {
                g.drawString(font, "§8" + tr("gui.gtcalcboard.config.no_addons_installed"), x + 10, y + 96, 0xFF888888, false);
                return;
            }

            int clearX = x + dialogW - 80;
            boolean clearHover = in(mX, mY, clearX, y + 72, 72, 12);
            g.fill(clearX, y + 72, clearX + 72, y + 84, clearHover ? 0xFF772222 : 0xFF3D2020);
            g.renderOutline(clearX, y + 72, 72, 12, clearHover ? 0xFFA03333 : 0xFF553030);
            g.drawCenteredString(font, tr("gui.gtcalcboard.config.clear_all"), clearX + 36, y + 74, 0xFFFFFFFF);

            if (active.size() > PER_PAGE) {
                int navX = x + dialogW - 150;
                navButton(g, font, navX, y + 72, "◀", scrollOffset > 0, mX, mY);
                g.drawCenteredString(font, (scrollOffset + 1) + "/" + (maxScroll + 1), navX + 28, y + 74, 0xFFAAAAAA);
                navButton(g, font, navX + 40, y + 72, "▶", scrollOffset < maxScroll, mX, mY);
            }

            CoreCatalogAddon hovered = null;
            for (int i = scrollOffset; i < Math.min(active.size(), scrollOffset + PER_PAGE); i++) {
                int sx = x + 10 + (i - scrollOffset) * 36;
                int sy = y + 86;
                boolean h = in(mX, mY, sx, sy, 32, 32);
                CoreCatalogAddon addon = active.get(i);
                g.fill(sx, sy, sx + 32, sy + 32, h ? 0xFF352B35 : 0xFF202430);
                g.renderOutline(sx, sy, 32, 32, h ? 0xFFFF5555 : 0xFF384052);

                ItemStack sample = addon.getRenderItemStack();
                if (sample != null && !sample.isEmpty()) {
                    g.renderItem(sample, sx + 8, sy + 4);
                    if (sample.getCount() > 1) g.renderItemDecorations(font, sample, sx + 8, sy + 4);
                }
                String badge = dialog.formatAddonBadge(addon);
                if (!badge.isEmpty()) g.drawCenteredString(font, font.plainSubstrByWidth(badge, 38), sx + 16, sy + 22, 0xFFCCCCCC);
                if (h) hovered = addon;
            }

            if (hovered != null) {
                List<Component> tooltip = baseTooltip(node, hovered, true);
                tooltip.add(Component.literal("§c").append(Component.translatable("gui.gtcalcboard.config.remove")));
                ClientDialogMachine.appendAdvancedTooltipDebugInfo(tooltip, hovered);
                dialog.setDeferredTooltip(tooltip);
            }
        }

        public boolean mouseClicked(double mX, double mY, CoreModelNode node, int x, int y, int dialogW) {
            List<CoreCatalogAddon> active = node.getAddons();
            if (active.isEmpty()) return false;
            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);

            if (in(mX, mY, x + dialogW - 80, y + 72, 72, 12)) {
                for (CoreCatalogAddon a : new ArrayList<>(active)) adapter.handleUninstallAddon(node, a);
                if (CompatStarTech.Threading.hasThreading(node)) {
                    CompatStarTech.Threading.getThreadingConfig(node).getHelixCounts().clear();
                    CompatStarTech.Threading.getThreadingConfig(node).reset();
                }
                node.getAddons().clear();
                resetRotor(node);
                if (node.isGenerator()) node.autoCalculateTurbineParallel();
                scrollOffset = 0;
                changed();
                return true;
            }

            if (active.size() > PER_PAGE) {
                int navX = x + dialogW - 150;
                if (in(mX, mY, navX, y + 72, 16, 12)) {
                    if (scrollOffset > 0) scrollOffset--;
                    return true;
                }
                if (in(mX, mY, navX + 40, y + 72, 16, 12)) {
                    if (scrollOffset < active.size() - PER_PAGE) scrollOffset++;
                    return true;
                }
            }

            for (int i = scrollOffset; i < Math.min(active.size(), scrollOffset + PER_PAGE); i++) {
                if (in(mX, mY, x + 10 + (i - scrollOffset) * 36, y + 86, 32, 32)) {
                    CoreCatalogAddon addon = active.get(i);
                    adapter.handleUninstallAddon(node, addon);
                    if (addon.getCategory() == CoreCatalogAddon.Category.ROTOR) {
                        resetRotor(node);
                        node.setParallel(1);
                    }
                    scrollOffset = Math.min(scrollOffset, Math.max(0, node.getAddons().size() - PER_PAGE));
                    changed();
                    return true;
                }
            }
            return false;
        }

        private void changed() {
            dialog.invalidateFilteredCatalog();
            dialog.getParent().markSummaryDirty();
        }
    }

    // ---- Catalog cards ----

    private record CardData(
            CoreCatalogAddon addon,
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

    private static CardData buildCardData(Font font, CoreModelNode node, CoreCatalogAddon addon, int cardW, boolean isListView, ClientDialogMachine dialog) {
        int installedCount = (int) node.getAddons().stream().filter(a -> a.getId().equals(addon.getId())).count();
        boolean isInstalled;
        if (isResetCard(addon)) {
            // A reset card counts as installed while no add-on of its kind is
            CoreCatalogAddon.Category kind = "gtceu:rotor_standard".equals(addon.getId()) ? CoreCatalogAddon.Category.ROTOR : CoreCatalogAddon.Category.REFLECTOR;
            isInstalled = node.getAddons().stream().noneMatch(a -> a.getCategory() == kind);
        } else {
            isInstalled = installedCount > 0;
        }

        boolean isThermal = addon.getCategory() == CoreCatalogAddon.Category.THERMAL_AUGMENT;
        boolean isUpgradeKit = addon.isThermalUpgradeKit();
        boolean isThermalFull = isThermal && !isUpgradeKit && node.getAddons().stream()
                .filter(a -> a.getCategory() == CoreCatalogAddon.Category.THERMAL_AUGMENT && !a.isThermalUpgradeKit()).count() >= 3;

        String listName = "";
        String gridName = "";
        String subtitleText = "";
        if (isListView) {
            listName = font.plainSubstrByWidth(addon.getName(), cardW - 100);
        } else {
            gridName = ellipsize(font, addon.getName()
                    .replace("Turbine Rotor", "Rotor")
                    .replace("Reflector", "Refl.")
                    .replace("Maintenance", "Maint.")
                    .replace("Advanced", "Adv.")
                    .replace("Borealic", "Boreal.")
                    .replace("Complex", "Compl."), cardW - 36);
            subtitleText = ellipsize(font, ClientDialogMachine.getAddonSubtitle(addon, node), cardW - 28);
        }

        int maxSlots = 0;
        int sameTypeTotal = 0;
        if (addon.getCategory() == CoreCatalogAddon.Category.HATCH_BUS) {
            maxSlots = maxHatchSlots(node, addon);
            sameTypeTotal = installedHatchesOfType(node, addon);
        } else if (addon.getCategory() == CoreCatalogAddon.Category.ENERGY_HATCH) {
            maxSlots = CompatGregtechHatches.EnergyCalculator.getMaxAllowedEnergyHatches(node);
            sameTypeTotal = (int) node.getAddons().stream().filter(a -> a.getCategory() == CoreCatalogAddon.Category.ENERGY_HATCH).count();
        }

        return new CardData(addon, addon.getRenderItemStack(), gridName, listName, dialog.formatAddonBadge(addon), subtitleText,
                isInstalled, installedCount, isThermal, isUpgradeKit, isThermalFull, maxSlots, sameTypeTotal);
    }

    private static String ellipsize(Font font, String text, int maxW) {
        return font.width(text) > maxW ? font.plainSubstrByWidth(text, Math.max(16, maxW - font.width("..."))) + "..." : text;
    }

    private static void renderListViewCard(GuiGraphics g, Font font, CardData card, int bx, int by, int cardW, boolean hover) {
        if (card.sample() != null && !card.sample().isEmpty()) g.renderItem(card.sample(), bx + 2, by + 2);
        g.drawString(font, card.listName(), bx + 22, by + 6, card.isInstalled() ? 0xFF55FF88 : 0xFFE0E0E0, false);
        if (!card.badgeText().isEmpty()) g.drawString(font, card.badgeText(), bx + cardW - 65, by + 6, 0xFFFFFFFF, false);
        if (card.isInstalled()) {
            g.drawString(font, hover ? "§c✖" : (card.installedCount() > 1 ? "§a✔x" + card.installedCount() : "§a✔"), bx + cardW - 16, by + 6, 0xFFFFFFFF, false);
        } else {
            g.drawString(font, hover ? "§a+" : "§7+", bx + cardW - 14, by + 6, 0xFFFFFFFF, false);
        }
    }

    private static void renderGridViewCard(GuiGraphics g, Font font, CardData card, int bx, int by, int cardW, int cardH, boolean hover) {
        if (card.sample() != null && !card.sample().isEmpty()) g.renderItem(card.sample(), bx + 4, by + (cardH - 16) / 2);
        renderCardStatusBadge(g, font, card, bx, by, cardW, hover);
        g.drawString(font, "§f" + card.gridName(), bx + 24, by + 5, 0xFFFFFFFF, false);
        g.drawString(font, card.badgeText(), bx + 24, by + 19, 0xFFCCCCCC, false);
        g.drawString(font, card.subtitleText(), bx + 24, by + 33, 0xFF888888, false);
    }

    /** Top-right mark of a grid card: installed count, add/remove hint, or "full". */
    private static void renderCardStatusBadge(GuiGraphics g, Font font, CardData card, int bx, int by, int cardW, boolean hover) {
        int count = card.installedCount();
        CoreCatalogAddon.Category cat = card.addon().getCategory();
        boolean energy = cat == CoreCatalogAddon.Category.ENERGY_HATCH;
        boolean hatch = cat == CoreCatalogAddon.Category.HATCH_BUS;
        boolean thermal = card.isThermal() && !card.isUpgradeKit();

        if (!energy && !hatch && !thermal) {
            if (card.isInstalled()) g.drawString(font, hover ? "§c✖" : "§a✔", bx + cardW - 11, by + 4, 0xFFFFFFFF, false);
            return;
        }
        if (count > 1) {
            g.drawString(font, "§a✔x" + count, bx + cardW - (hatch && count >= 10 ? 36 : 28), by + 4, 0xFFFFFFFF, false);
        } else if (count == 1) {
            boolean canAddMore = !energy || card.sameTypeTotal() < card.maxSlots();
            g.drawString(font, hover ? (canAddMore ? "§a+§7/§c-" : "§c✖") : "§a✔", bx + cardW - (hover && canAddMore ? 18 : 11), by + 4, 0xFFFFFFFF, false);
        } else if (hatch && card.sameTypeTotal() >= card.maxSlots()) {
            g.drawString(font, "§8" + card.sameTypeTotal() + "/" + card.maxSlots(), bx + cardW - 24, by + 4, 0xFF888888, false);
        } else if (thermal && card.isThermalFull()) {
            g.drawString(font, "§83/3", bx + cardW - 18, by + 4, 0xFF888888, false);
        }
    }

    /** Small pill showing the background deep scan of add-ons. */
    private static void renderIndexerStatusPill(GuiGraphics g, Font font, int rightX, int y, int mouseX, int mouseY, ClientDialogMachine dialog) {
        var catalog = CoreCatalogAddon.Catalog.getInstance();
        boolean running = catalog.isExhaustiveScanRunning();
        if (!running && !catalog.isExhaustiveScanComplete()) return;

        String pct = String.valueOf((int) Math.round(catalog.getExhaustiveProgress() * 100.0));
        String pillText = running
                ? "§e🔍 " + Component.translatable("gui.gtcalcboard.catalog.deep_scan_running", pct).getString()
                : "§a✔ " + tr("gui.gtcalcboard.catalog.deep_scan_complete");
        int pillW = font.width(font.plainSubstrByWidth(pillText, 200)) + 12;
        int pillX = rightX - pillW;
        boolean hover = mouseX >= pillX && mouseX <= rightX && mouseY >= y && mouseY <= y + 14;

        g.fill(pillX, y, rightX, y + 14, running ? (hover ? 0xFF2E2818 : 0xFF221E14) : (hover ? 0xFF182A1E : 0xFF142018));
        g.renderOutline(pillX, y, pillW, 14, running ? (hover ? 0xFFE0C040 : 0xFF8A7320) : (hover ? 0xFF45B074 : 0xFF2D6E49));
        g.drawCenteredString(font, pillText, pillX + pillW / 2, y + 3, 0xFFFFFFFF);

        if (hover) {
            dialog.setDeferredTooltip(List.of(
                    Component.literal("§e🔍 " + tr("gui.gtcalcboard.catalog.deep_scan_tooltip_title")),
                    Component.literal(tr("gui.gtcalcboard.catalog.deep_scan_tooltip_track1")),
                    Component.literal(running
                            ? Component.translatable("gui.gtcalcboard.catalog.deep_scan_tooltip_track2_running", pct).getString()
                            : tr("gui.gtcalcboard.catalog.deep_scan_tooltip_track2_complete"))));
        }
    }

    private static void renderAddonHoverTooltip(CoreModelNode node, CoreCatalogAddon addon, ClientDialogMachine dialog) {
        List<Component> tooltip = baseTooltip(node, addon, false);
        if (addon.getCategory() == CoreCatalogAddon.Category.HATCH_BUS) {
            int maxSlots = maxHatchSlots(node, addon);
            tooltip.add(Component.literal(String.format(Locale.ROOT, "§7[Slots: §a%d §7/ §e%d§7]", installedHatchesOfType(node, addon), maxSlots)));
            tooltip.add(Component.literal("§eLeft-Click: §aAdd 1 Hatch"));
            tooltip.add(Component.literal("§eShift + Left-Click: §aFill All (" + maxSlots + "x)"));
            tooltip.add(Component.literal("§eRight-Click: §cRemove 1 Hatch"));
        } else if (!addon.isThermalUpgradeKit()) {
            boolean isInst = !isResetCard(addon) && CoreMods.getAdapterForNode(node).isAddonInstalled(node, addon);
            tooltip.add(isInst
                    ? Component.literal("§c").append(Component.translatable("gui.gtcalcboard.config.remove"))
                    : Component.literal("§a").append(Component.translatable("gui.gtcalcboard.config.install")));
        }
        ClientDialogMachine.appendAdvancedTooltipDebugInfo(tooltip, addon);
        dialog.setDeferredTooltip(tooltip);
    }

    /** Left click installs (or toggles), right click removes one. Hatches and energy hatches stack up to their slot limit. */
    private static void handleCardClick(CoreModelNode node, CoreCatalogAddon addon, int button, CoreMods.Adapter adapter) {
        CoreCatalogAddon.Category cat = addon.getCategory();
        if (button == 1) {
            adapter.handleUninstallAddon(node, addon);
        } else if (cat == CoreCatalogAddon.Category.ENERGY_HATCH) {
            int totalEnergyHatches = (int) node.getAddons().stream().filter(a -> a.getCategory() == CoreCatalogAddon.Category.ENERGY_HATCH).count();
            int maxHatches = CompatGregtechHatches.EnergyCalculator.getMaxAllowedEnergyHatches(node);
            if (adapter.getAddonInstalledCount(node, addon) == 0 || totalEnergyHatches < maxHatches) {
                adapter.handleInstallAddon(node, addon, false);
            } else {
                adapter.handleUninstallAddon(node, addon);
            }
        } else if (cat == CoreCatalogAddon.Category.HATCH_BUS) {
            int maxSlots = maxHatchSlots(node, addon);
            int sameTypeTotal = installedHatchesOfType(node, addon);
            if (Screen.hasShiftDown()) {
                for (int k = Math.max(1, maxSlots - sameTypeTotal); k > 0 && adapter.canInstallAddon(node, addon); k--) {
                    adapter.handleInstallAddon(node, addon, false);
                }
            } else if (sameTypeTotal < maxSlots) {
                adapter.handleInstallAddon(node, addon, false);
            } else {
                adapter.handleUninstallAddon(node, addon);
            }
        } else if (cat == CoreCatalogAddon.Category.MAGNET || cat == CoreCatalogAddon.Category.THREADING || cat == CoreCatalogAddon.Category.THERMAL_AUGMENT) {
            adapter.handleInstallAddon(node, addon, Screen.hasShiftDown());
        } else if (adapter.isAddonInstalled(node, addon)) {
            adapter.handleUninstallAddon(node, addon);
        } else {
            adapter.handleInstallAddon(node, addon, Screen.hasShiftDown());
        }
    }

    // ---- Catalog order ----

    private static int categorySpecificKey(CoreCatalogAddon a) {
        CoreCatalogAddon.Category cat = a.getCategory();
        if (cat == CoreCatalogAddon.Category.REFLECTOR) return a instanceof CompatGregtechAddons.Reflector r ? r.getReflectorTier() : 0;
        if (cat == CoreCatalogAddon.Category.COIL) return a instanceof CompatGregtechAddons.Coil c ? c.getCoilTemperature() : 0;
        if (a instanceof CompatGregtechAddons.Hatch h && h.getTier() != null) return h.getTier().ordinal();
        if (a instanceof CompatGregtechAddons.EnergyHatch e && e.getTier() != null) return e.getTier().ordinal();
        return -1;
    }

    /** Reset cards first, then by category priority, tier or temperature, parallel, name and id. */
    private static final Comparator<CoreCatalogAddon> SORTING = Comparator.nullsLast(
            Comparator.comparing((CoreCatalogAddon a) -> !isResetCard(a))
                    .thenComparing(a -> a.getCategory() != null ? a.getCategory() : CoreCatalogAddon.Category.CUSTOM,
                            Comparator.comparingInt(CoreCatalogAddon.Category::getPriority).reversed().thenComparing(CoreCatalogAddon.Category::getId))
                    .thenComparingInt(ClientDialogAddons::categorySpecificKey)
                    .thenComparingInt(CoreCatalogAddon::getParallelMultiplier)
                    .thenComparing(a -> Objects.toString(a.getName(), ""), String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(a -> Objects.toString(a.getId(), "")));

    // ---- Category chips ----

    static String categoryLabel(CoreCatalogAddon.Category cat) {
        return tr(cat == null ? "gui.gtcalcboard.addon_cat.all" : cat.getTranslatableKey());
    }

    /** "All", the categories this machine can use, then Recipe Override and Custom. */
    private static List<CoreCatalogAddon.Category> categoriesForFilter(CoreModelNode node) {
        CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
        Set<CoreCatalogAddon.Category> activeCategories = new HashSet<>();
        for (CoreCatalogAddon r : adapter.getResetAddonCards(node)) {
            if (r != null && adapter.isAddonCompatible(node, r)) activeCategories.add(r.getCategory());
        }
        for (CoreCatalogAddon a : CoreCatalogAddon.Catalog.getInstance().getAllAddons()) {
            if (a != null && a.isCompatibleWith(node)) activeCategories.add(a.getCategory());
        }

        List<CoreCatalogAddon.Category> list = new ArrayList<>();
        list.add(null);
        for (CoreCatalogAddon.Category cat : CoreCatalogAddon.getRelevantCategories(node)) {
            if (cat == null || cat == CoreCatalogAddon.Category.CUSTOM || cat == CoreCatalogAddon.Category.MANUAL_OVERRIDE || list.contains(cat)) continue;
            if (cat == CoreCatalogAddon.Category.THREADING
                    || cat == CoreCatalogAddon.Category.MCF_MODULE
                    || cat == CoreCatalogAddon.Category.BACTERIA_STATS
                    || (cat == CoreCatalogAddon.Category.HEATER && CompatCreate.Properties.isCreateBoiler(node))
                    || activeCategories.contains(cat)) {
                list.add(cat);
            }
        }
        list.add(CoreCatalogAddon.Category.MANUAL_OVERRIDE);
        list.add(CoreCatalogAddon.Category.CUSTOM);
        return list;
    }

    // ---- Hatch slots ----

    private static int maxHatchSlots(CoreModelNode node, CoreCatalogAddon addon) {
        CompatGregtechAddons.Hatch.HatchType type = hatchType(addon);
        int fluidOut = (int) node.getOutputs().stream().filter(CoreModelRecipe.Stack::isFluid).count();
        int itemOut = (int) node.getOutputs().stream().filter(CoreModelRecipe.Stack::isItem).count();
        int fluidIn = (int) node.getInputs().stream().filter(CoreModelRecipe.Stack::isFluid).count();
        int itemIn = (int) node.getInputs().stream().filter(CoreModelRecipe.Stack::isItem).count();

        int reqCount = switch (type) {
            case FLUID_OUTPUT -> fluidOut;
            case FLUID_INPUT -> fluidIn;
            case ITEM_OUTPUT -> itemOut;
            case ITEM_INPUT -> itemIn;
            case DUAL_INPUT -> Math.max(fluidIn, itemIn);
            case DUAL_OUTPUT -> Math.max(fluidOut, itemOut);
            default -> 1;
        };

        ResourceLocation mbId = node.getMachineIcon();
        if (mbId == null || !CoreCatalogMultiblocks.isMultiblock(mbId)) mbId = node.getMultiblockWorkstation();
        if (mbId != null) {
            var def = CoreCatalogParts.Structures.getMatchingStructure(mbId, fluidOut, itemOut, fluidIn, itemIn);
            if (def == null) def = CoreCatalogParts.Structures.getStructure(mbId);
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

    private static int installedHatchesOfType(CoreModelNode node, CoreCatalogAddon addon) {
        CompatGregtechAddons.Hatch.HatchType type = hatchType(addon);
        return (int) node.getAddons().stream()
                .filter(a -> a.getCategory() == CoreCatalogAddon.Category.HATCH_BUS && hatchType(a) == type).count();
    }

    private static CompatGregtechAddons.Hatch.HatchType hatchType(CoreCatalogAddon addon) {
        if (addon instanceof CompatGregtechAddons.Hatch gh) return gh.getHatchType();
        var stats = CompatGregtechHatches.Hatches.extractStatsFromMachineDef(null, addon.getItemIcon());
        if (stats != null) return stats.hatchType();
        String path = addon.getId().toLowerCase(Locale.ROOT);
        if (path.contains("input_hatch") || path.contains("fluid_import")) return CompatGregtechAddons.Hatch.HatchType.FLUID_INPUT;
        if (path.contains("output_bus") || path.contains("export_bus")) return CompatGregtechAddons.Hatch.HatchType.ITEM_OUTPUT;
        if (path.contains("input_bus") || path.contains("import_bus")) return CompatGregtechAddons.Hatch.HatchType.ITEM_INPUT;
        return CompatGregtechAddons.Hatch.HatchType.FLUID_OUTPUT;
    }

    // ---- Add-on catalog view ----

    /** Searchable add-on catalog with category chips, in grid or list view. */
    public static class CatalogView {

        private final ClientDialogMachine dialog;
        private final EditBox searchBox;
        private int catalogScroll = 0;
        private double categoryScrollX = 0;
        private List<CoreCatalogAddon> cachedFilteredCatalog = null;
        private List<CoreCatalogAddon.Category> cachedFilterCategories = null;

        private List<CardData> pageCardCache = null;
        private int cachedPageScroll = -1;
        private int cachedCols = -1;
        private int cachedCardW = -1;
        private boolean cachedIsListView = false;
        private int cachedNodeAddonHash = 0;
        private int cachedFilteredSize = 0;

        /** Card layout for the current view mode and size. */
        private record Grid(boolean list, int cols, int cardW, int cardH, int rowSpacing, int visibleRows,
                            int maxRows, int maxScroll, int cardsPerPage, int totalPages, int searchW) {}

        public CatalogView(ClientDialogMachine dialog) {
            this.dialog = dialog;
            this.searchBox = new EditBox(Minecraft.getInstance().font, 0, 0, 160, 14, Component.translatable("gui.gtcalcboard.config.search_hint"));
            this.searchBox.setMaxLength(256);
            this.searchBox.setHint(Component.literal("§8").append(Component.translatable("gui.gtcalcboard.config.search_hint")));
            this.searchBox.setResponder(text -> {
                this.catalogScroll = 0;
                invalidateCache();
            });
        }

        public void init() {
            searchBox.setValue("");
            searchBox.setFocused(false);
            catalogScroll = 0;
            categoryScrollX = 0;
            invalidateCache();
        }

        public void invalidateCache() {
            cachedFilteredCatalog = null;
            cachedFilterCategories = null;
            pageCardCache = null;
        }

        public double getCategoryScrollX() {
            return categoryScrollX;
        }

        /**
         * Mouse wheel over the category chips. The old code clamped this to a limit that was never set,
         * so the wheel always jumps back to the first chip; kept as it was.
         */
        public void scrollCategories(double delta) {
            categoryScrollX = 0;
        }

        public void ensureCategoryVisible(CoreModelNode node, CoreCatalogAddon.Category targetCat, int dialogWidth) {
            if (node == null) return;
            List<CoreCatalogAddon.Category> allCats = getAllCategoriesForFilter(node);
            int targetIdx = allCats.indexOf(targetCat);
            if (targetIdx < 0) return;
            Font font = Minecraft.getInstance().font;
            int chipLeft = 0;
            for (int i = 0; i < targetIdx; i++) chipLeft += font.width(categoryLabel(allCats.get(i))) + 16;
            int chipW = font.width(categoryLabel(allCats.get(targetIdx))) + 12;
            int availW = dialogWidth - 20;
            if (chipLeft < categoryScrollX) {
                categoryScrollX = chipLeft;
            } else if (chipLeft + chipW > categoryScrollX + availW) {
                categoryScrollX = chipLeft + chipW - availW;
            }
        }

        public List<CoreCatalogAddon.Category> getAllCategoriesForFilter(CoreModelNode node) {
            if (cachedFilterCategories == null) cachedFilterCategories = categoriesForFilter(node);
            return cachedFilterCategories;
        }

        public void renderCategoryFilterChips(GuiGraphics g, Font font, CoreModelNode node, int startX, int startY, int dialogW, int mouseX, int mouseY) {
            List<CoreCatalogAddon.Category> allCats = getAllCategoriesForFilter(node);
            int availW = dialogW - 20;
            int[] chipWidths = new int[allCats.size()];
            int totalWidth = 0;
            for (int i = 0; i < chipWidths.length; i++) {
                chipWidths[i] = font.width(categoryLabel(allCats.get(i))) + 12;
                totalWidth += chipWidths[i] + 4;
            }
            totalWidth = Math.max(0, totalWidth - 4);

            boolean needsScroll = totalWidth > availW;
            int areaX = startX + (needsScroll ? 8 : 0);
            int areaW = availW - (needsScroll ? 16 : 0);
            double maxScrollX = Math.max(0, totalWidth - areaW);
            categoryScrollX = Math.max(0, Math.min(maxScrollX, categoryScrollX));

            if (maxScrollX > 0 && categoryScrollX > 2) g.drawString(font, "◀", startX, startY + 4, 0xFFFFAA00, false);
            dialog.enableScaledScissor(g, areaX, startY - 1, areaX + areaW, startY + 17);

            int cx = areaX - (int) categoryScrollX;
            for (int i = 0; i < chipWidths.length; i++) {
                CoreCatalogAddon.Category cat = allCats.get(i);
                int bw = chipWidths[i];
                boolean active = dialog.isCustomBuilderActive() ? cat == CoreCatalogAddon.Category.CUSTOM : Objects.equals(dialog.getSelectedCategory(), cat);
                if (cx + bw >= areaX && cx <= areaX + areaW) {
                    boolean hover = in(mouseX, mouseY, cx, startY, bw, 16) && mouseX >= areaX && mouseX <= areaX + areaW;
                    g.fill(cx, startY, cx + bw, startY + 16, active ? 0xFF1B1E28 : (hover ? 0xFF2E3544 : 0xFF222733));
                    g.renderOutline(cx, startY, bw, 16, active ? 0xFF58D3FF : 0xFF333A48);
                    g.drawCenteredString(font, categoryLabel(cat), cx + bw / 2, startY + 4, active ? 0xFF58D3FF : 0xFF9CA5B8);
                }
                cx += bw + 4;
            }
            ClientGui.Scissor.disableScissor(g);

            if (maxScrollX > 0 && categoryScrollX < maxScrollX - 2) g.drawString(font, "▶", startX + availW - 6, startY + 4, 0xFFFFAA00, false);
        }

        private static boolean inCategory(CoreCatalogAddon addon, CoreCatalogAddon.Category sel, List<CoreCatalogAddon.Category> rel) {
            return sel != null ? addon.getCategory().equals(sel) : (rel == null || rel.contains(addon.getCategory()));
        }

        private static boolean containsAny(String s, String a, String b, String c) {
            return s.contains(a) || s.contains(b) || s.contains(c);
        }

        public List<CoreCatalogAddon> getFilteredCatalog(CoreModelNode node) {
            if (cachedFilteredCatalog != null) return cachedFilteredCatalog;
            String q = searchBox.getValue().toLowerCase().trim();
            String qClean = q.replace('_', ' ').trim();
            String qUnder = q.replace(' ', '_').trim();
            CoreCatalogAddon.Category sel = dialog.getSelectedCategory();
            List<CoreCatalogAddon.Category> rel = sel == null ? CoreCatalogAddon.getRelevantCategories(node) : null;

            List<CoreCatalogAddon> filtered = new ArrayList<>();
            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
            String resetBtnText = tr("gui.gtcalcboard.rotor.reset_btn").toLowerCase();
            for (CoreCatalogAddon resetCard : adapter.getResetAddonCards(node)) {
                if (!adapter.isAddonCompatible(node, resetCard) || !inCategory(resetCard, sel, rel)) continue;
                if (q.isEmpty() || resetCard.getName().toLowerCase().contains(q) || "reset".contains(q) || "standard".contains(q)
                        || resetBtnText.contains(q) || "none".contains(q)) {
                    filtered.add(resetCard);
                }
            }
            for (CoreCatalogAddon addon : CoreCatalogAddon.Catalog.getInstance().getAllAddons()) {
                if (addon == null || !inCategory(addon, sel, rel) || !addon.isCompatibleWith(node)) continue;
                if (!q.isEmpty()) {
                    String d = addon.getDescription() != null ? addon.getDescription().toLowerCase() : "";
                    String idStr = addon.getId() != null ? addon.getId().toLowerCase() : "";
                    if (!containsAny(addon.getName().toLowerCase(), q, qClean, qUnder) && !containsAny(d, q, qClean, qUnder)
                            && !containsAny(idStr, q, qClean, qUnder)) continue;
                }
                filtered.add(addon);
            }
            filtered.sort(SORTING);
            cachedFilteredCatalog = filtered;
            return filtered;
        }

        private boolean supportsCatalog(CoreModelNode node) {
            return node.hasMultiblockOption() || CoreMods.getAdapterForNode(node).supportsAddons(node) || dialog.isCustomBuilderActive();
        }

        private static Grid grid(int width, int height, int totalCards) {
            boolean list = CoreStorage.getInstance().isAddonCatalogListView();
            int gridW = width - 8;
            int cols = list ? 1 : Math.max(3, (gridW + 4) / 124);
            int cardH = list ? 20 : 50;
            int rowSpacing = list ? 22 : 54;
            int visibleRows = Math.max(list ? 4 : 2, (height - 22) / rowSpacing);
            int cardW = list ? gridW : (gridW - (cols - 1) * 4) / cols;
            int maxRows = (int) Math.ceil((double) totalCards / cols);
            int cardsPerPage = cols * visibleRows;
            int totalPages = Math.max(1, (int) Math.ceil((double) totalCards / cardsPerPage));
            int searchW = Math.max(50, width - 100 - (totalPages > 1 ? 76 : 0) - 32);
            return new Grid(list, cols, cardW, cardH, rowSpacing, visibleRows, maxRows, Math.max(0, maxRows - visibleRows), cardsPerPage, totalPages, searchW);
        }

        private void placeSearchBox(int startX, int startY, int searchW) {
            searchBox.setX(startX + 2);
            searchBox.setY(startY);
            searchBox.setWidth(searchW);
        }

        private static void squareButton(GuiGraphics g, Font font, int bx, int by, int w, String label, int textColor, boolean hover) {
            g.fill(bx, by, bx + w, by + 14, hover ? 0xFF3D4558 : 0xFF222733);
            g.renderOutline(bx, by, w, 14, hover ? 0xFF58D3FF : 0xFF333A48);
            g.drawCenteredString(font, label, bx + w / 2, by + 3, textColor);
        }

        public void renderCatalogGrid(GuiGraphics g, Font font, CoreModelNode node, int startX, int startY, int width, int height, int mouseX, int mouseY) {
            if (!supportsCatalog(node)) {
                g.drawCenteredString(font, tr("gui.gtcalcboard.config.singleblock_no_addons"), startX + width / 2, startY + 12, 0xFFAAAAAA);
                g.drawCenteredString(font, tr("gui.gtcalcboard.config.singleblock_custom_hint"), startX + width / 2, startY + 28, 0xFF888888);
                return;
            }

            List<CoreCatalogAddon> filtered = getFilteredCatalog(node);
            Grid gr = grid(width, height, filtered.size());
            if (catalogScroll > gr.maxScroll()) catalogScroll = gr.maxScroll();
            int currentPage = Math.min(gr.totalPages(), (int) Math.ceil((double) (catalogScroll + gr.visibleRows()) / gr.visibleRows()));

            placeSearchBox(startX, startY, gr.searchW());
            searchBox.render(g, mouseX, mouseY, 0);
            if (!searchBox.getValue().isEmpty()) {
                int clearX = startX + gr.searchW() - 14;
                int clearY = startY + 2;
                boolean clearHover = in(mouseX, mouseY, clearX, clearY, 12, 12);
                g.fill(clearX, clearY, clearX + 12, clearY + 12, clearHover ? 0xFF772222 : 0xFF3D2020);
                g.renderOutline(clearX, clearY, 12, 12, clearHover ? 0xFFA03333 : 0xFF553030);
                g.drawCenteredString(font, "✕", clearX + 6, clearY + 2, 0xFFFFFFFF);
            }

            // View mode toggle [▦ / ☰]
            int viewBtnX = startX + gr.searchW() + 4;
            boolean viewHov = in(mouseX, mouseY, viewBtnX, startY, 16, 14);
            squareButton(g, font, viewBtnX, startY, 16, gr.list() ? "☰" : "▦", viewHov ? 0xFF58D3FF : 0xFFCCCCCC, viewHov);
            if (viewHov) {
                dialog.setDeferredTooltip(List.of(Component.translatable(gr.list() ? "gui.gtcalcboard.config.view_mode.list" : "gui.gtcalcboard.config.view_mode.grid")));
            }

            if (gr.totalPages() > 1) {
                int navX = viewBtnX + 20;
                squareButton(g, font, navX, startY, 14, "◀", catalogScroll > 0 ? 0xFFFFFFFF : 0xFF666666, in(mouseX, mouseY, navX, startY, 14, 14));
                g.drawCenteredString(font, "§7" + currentPage + "/" + gr.totalPages(), navX + 38, startY + 3, 0xFFE0E0E0);
                squareButton(g, font, navX + 62, startY, 14, "▶", catalogScroll < gr.maxScroll() ? 0xFFFFFFFF : 0xFF666666, in(mouseX, mouseY, navX + 62, startY, 14, 14));
            }

            renderIndexerStatusPill(g, font, startX + width - 2, startY, mouseX, mouseY, dialog);

            int gridStartY = startY + 18;
            if (gr.maxScroll() > 0) {
                int sbX = startX + width - 5;
                int sbH = gr.visibleRows() * gr.rowSpacing() - 4;
                g.fill(sbX, gridStartY, sbX + 4, gridStartY + sbH, 0xFF141720);
                g.renderOutline(sbX, gridStartY, 4, sbH, 0xFF2A3140);
                int thumbH = Math.max(14, (int) (sbH * ((float) gr.visibleRows() / (float) gr.maxRows())));
                int thumbY = gridStartY + (int) ((sbH - thumbH) * ((float) catalogScroll / (float) gr.maxScroll()));
                g.fill(sbX, thumbY, sbX + 4, thumbY + thumbH, 0xFF4A556B);
                g.renderOutline(sbX, thumbY, 4, thumbH, 0xFF657592);
            }

            if (filtered.isEmpty()) {
                renderEmptyCatalog(g, font, node, startX, width, gridStartY + (gr.visibleRows() * gr.cardH()) / 2, gridStartY);
                return;
            }

            updatePageCardCache(font, node, filtered, gr);

            CoreCatalogAddon hoveredAddon = null;
            for (int i = 0; i < pageCardCache.size(); i++) {
                CardData card = pageCardCache.get(i);
                int bx = startX + (gr.list() ? 2 : (i % gr.cols()) * (gr.cardW() + 4));
                int by = gridStartY + (i / gr.cols()) * gr.rowSpacing();
                boolean hover = in(mouseX, mouseY, bx, by, gr.cardW(), gr.cardH());

                int fillCol = card.isInstalled() ? (hover ? 0xFF2A2026 : 0xFF1C3247) : (hover ? 0xFF273142 : 0xFF202430);
                int borderCol = card.isInstalled() ? (hover ? 0xFFFF6B6B : 0xFF58D3FF) : (hover ? 0xFF58D3FF : 0xFF363E50);
                if (!card.isInstalled() && card.isThermalFull()) {
                    fillCol = hover ? 0xFF22242C : 0xFF191B22;
                    borderCol = 0xFF2B303C;
                }
                g.fill(bx, by, bx + gr.cardW(), by + gr.cardH(), fillCol);
                g.renderOutline(bx, by, gr.cardW(), gr.cardH(), borderCol);

                if (gr.list()) {
                    renderListViewCard(g, font, card, bx, by, gr.cardW(), hover);
                } else {
                    renderGridViewCard(g, font, card, bx, by, gr.cardW(), gr.cardH(), hover);
                }
                if (hover) hoveredAddon = card.addon();
            }
            if (hoveredAddon != null) renderAddonHoverTooltip(node, hoveredAddon, dialog);
        }

        /** Loading bar while the catalog is still being built, otherwise a "no results" line. */
        private void renderEmptyCatalog(GuiGraphics g, Font font, CoreModelNode node, int startX, int width, int centerY, int gridStartY) {
            var catalog = CoreCatalogAddon.Catalog.getInstance();
            if (catalog.getAllAddons().isEmpty() && !catalog.isReady()) {
                if (!catalog.isLoading()) catalog.preloadAsync();
                double prog = catalog.getExhaustiveProgress();
                String msg = "§e⏳ " + tr("gui.gtcalcboard.loading_addons") + " (" + (int) (prog * 100.0) + "%)";
                g.drawCenteredString(font, msg, startX + width / 2, centerY - 14, 0xFFE0C040);

                int barW = Math.min(220, width - 40);
                int barX = (startX + width / 2) - (barW / 2);
                int barY = centerY + 2;
                g.fill(barX, barY, barX + barW, barY + 6, 0xFF222733);
                g.renderOutline(barX, barY, barW, 6, 0xFF3D4659);
                int fillW = (int) (barW * Math.max(0.05f, (float) prog));
                g.fill(barX + 1, barY + 1, barX + fillW - 1, barY + 5, 0xFF4A90E2);
            } else {
                String msg = searchBox.getValue().isEmpty() && !node.isMultiblock()
                        ? tr("gui.gtcalcboard.config.singleblock_no_addons")
                        : "§8" + tr("gui.gtcalcboard.search.no_results");
                g.drawCenteredString(font, msg, startX + width / 2, gridStartY + 24, 0xFF888888);
            }
        }

        private void updatePageCardCache(Font font, CoreModelNode node, List<CoreCatalogAddon> filtered, Grid gr) {
            int addonHash = node.getAddons().hashCode();
            if (pageCardCache != null && cachedPageScroll == catalogScroll && cachedCols == gr.cols() && cachedCardW == gr.cardW()
                    && cachedIsListView == gr.list() && cachedFilteredSize == filtered.size() && cachedNodeAddonHash == addonHash) {
                return;
            }
            int startIndex = catalogScroll * gr.cols();
            List<CardData> list = new ArrayList<>(gr.cardsPerPage());
            for (int i = startIndex; i < Math.min(filtered.size(), startIndex + gr.cardsPerPage()); i++) {
                list.add(buildCardData(font, node, filtered.get(i), gr.cardW(), gr.list(), dialog));
            }
            pageCardCache = list;
            cachedPageScroll = catalogScroll;
            cachedCols = gr.cols();
            cachedCardW = gr.cardW();
            cachedIsListView = gr.list();
            cachedFilteredSize = filtered.size();
            cachedNodeAddonHash = addonHash;
        }

        public boolean mouseClicked(double mX, double mY, int button, CoreModelNode node, int startX, int startY, int width, int height) {
            if (!supportsCatalog(node)) return false;

            List<CoreCatalogAddon> filtered = getFilteredCatalog(node);
            Grid gr = grid(width, height, filtered.size());

            placeSearchBox(startX, startY, gr.searchW());
            if (!searchBox.getValue().isEmpty() && in(mX, mY, startX + gr.searchW() - 14, startY + 2, 12, 12)) {
                searchBox.setValue("");
                catalogScroll = 0;
                return true;
            }
            boolean clicked = searchBox.mouseClicked(mX, mY, button);
            searchBox.setFocused(clicked);
            if (clicked) return true;

            int viewBtnX = startX + gr.searchW() + 4;
            if (in(mX, mY, viewBtnX, startY, 16, 14)) {
                CoreStorage storage = CoreStorage.getInstance();
                storage.setAddonCatalogListView(!storage.isAddonCatalogListView());
                storage.saveForCurrentContext();
                catalogScroll = 0;
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                return true;
            }

            if (gr.totalPages() > 1) {
                int navX = viewBtnX + 20;
                if (in(mX, mY, navX, startY, 14, 14)) {
                    if (catalogScroll > 0) catalogScroll = Math.max(0, catalogScroll - gr.visibleRows());
                    return true;
                }
                if (in(mX, mY, navX + 62, startY, 14, 14)) {
                    if (catalogScroll < gr.maxScroll()) catalogScroll = Math.min(gr.maxScroll(), catalogScroll + gr.visibleRows());
                    return true;
                }
            }

            int gridStartY = startY + 18;
            if (gr.maxScroll() > 0) {
                int sbX = startX + width - 8;
                int sbH = gr.visibleRows() * gr.rowSpacing() - 4;
                if (in(mX, mY, sbX, gridStartY, 8, sbH)) {
                    float clickRatio = (float) (mY - gridStartY) / (float) sbH;
                    catalogScroll = Math.max(0, Math.min(gr.maxScroll(), Math.round(clickRatio * gr.maxScroll())));
                    return true;
                }
            }

            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
            for (int i = 0; i < gr.cardsPerPage(); i++) {
                int cardIndex = catalogScroll * gr.cols() + i;
                if (cardIndex >= filtered.size()) break;
                int bx = startX + (gr.list() ? 2 : (i % gr.cols()) * (gr.cardW() + 4));
                int by = gridStartY + (i / gr.cols()) * gr.rowSpacing();
                if (in(mX, mY, bx, by, gr.cardW(), gr.cardH())) {
                    handleCardClick(node, filtered.get(cardIndex), button, adapter);
                    invalidateCache();
                    dialog.getParent().markSummaryDirty();
                    return true;
                }
            }
            return false;
        }

        public boolean mouseScrolled(double delta, CoreModelNode node, int width, int height) {
            int maxScroll = grid(width, height, getFilteredCatalog(node).size()).maxScroll();
            if (maxScroll <= 0) return false;
            catalogScroll = Math.max(0, Math.min(maxScroll, catalogScroll - (int) Math.signum(delta)));
            return true;
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (searchBox.keyPressed(keyCode, scanCode, modifiers)) catalogScroll = 0;
            return searchBox.isFocused();
        }

        public boolean charTyped(char codePoint, int modifiers) {
            if (!searchBox.charTyped(codePoint, modifiers)) return false;
            catalogScroll = 0;
            return true;
        }
    }

    // ---- Custom add-on builder ----

    public static class CustomAddon {

        private record MiniButton(String label, int row, int dx, int w, Runnable action) {}

        private final ClientDialogMachine dialog;
        private final EditBox customNameBox;
        private double customDurationMult = 1.0;
        private double customEutMult = 1.0;
        private int customParallelMult = 1;

        private final MiniButton[] buttons = {
                new MiniButton("-0.1x", 0, 110, 32, () -> customDurationMult = Math.max(0.1, customDurationMult - 0.1)),
                new MiniButton("1.0x", 0, 146, 26, () -> customDurationMult = 1.0),
                new MiniButton("+0.1x", 0, 176, 32, () -> customDurationMult += 0.1),
                new MiniButton("-0.05x", 1, 110, 36, () -> customEutMult = Math.max(0.05, customEutMult - 0.05)),
                new MiniButton("1.0x", 1, 150, 26, () -> customEutMult = 1.0),
                new MiniButton("+0.05x", 1, 180, 36, () -> customEutMult += 0.05),
                new MiniButton("1x", 2, 70, 22, () -> customParallelMult = 1),
                new MiniButton("4x", 2, 96, 22, () -> customParallelMult = 4),
                new MiniButton("16x", 2, 122, 26, () -> customParallelMult = 16),
                new MiniButton("64x", 2, 152, 26, () -> customParallelMult = 64),
        };

        public CustomAddon(ClientDialogMachine dialog) {
            this.dialog = dialog;
            this.customNameBox = new EditBox(Minecraft.getInstance().font, 0, 0, 160, 14, Component.translatable("gui.gtcalcboard.config.custom_name_hint"));
            this.customNameBox.setMaxLength(64);
        }

        public void init() {
            customNameBox.setValue(tr("gui.gtcalcboard.config.custom_name_default"));
            customNameBox.setFocused(false);
            customDurationMult = 1.0;
            customEutMult = 1.0;
            customParallelMult = 1;
        }

        private void placeNameBox(int startX, int startY) {
            customNameBox.setX(startX + 4);
            customNameBox.setY(startY + 4);
            customNameBox.setWidth(180);
        }

        public void render(GuiGraphics g, Font font, int startX, int startY, int width, int mouseX, int mouseY) {
            placeNameBox(startX, startY);
            customNameBox.render(g, mouseX, mouseY, 0);

            String[] labels = {
                    Component.translatable("gui.gtcalcboard.config.time_mult", String.format("%.2fx", customDurationMult)).getString(),
                    Component.translatable("gui.gtcalcboard.config.eut_mult", String.format("%.2fx", customEutMult)).getString(),
                    Component.translatable("gui.gtcalcboard.config.parallel_mult", String.valueOf(customParallelMult)).getString()
            };
            for (int row = 0; row < labels.length; row++) {
                g.drawString(font, labels[row], startX + 6, startY + 27 + row * 20, 0xFFFFFFFF, false);
            }
            for (MiniButton b : buttons) {
                int bx = startX + b.dx();
                int by = startY + 24 + b.row() * 20;
                g.fill(bx, by, bx + b.w(), by + 14, in(mouseX, mouseY, bx, by, b.w(), 14) ? 0xFF3F4658 : 0xFF2B313E);
                g.renderOutline(bx, by, b.w(), 14, 0xFF454E62);
                g.drawCenteredString(font, b.label(), bx + b.w() / 2, by + 3, 0xFFE0E6F0);
            }

            int createBtnX = startX + width - 130;
            g.fill(createBtnX, startY + 45, createBtnX + 126, startY + 68, in(mouseX, mouseY, createBtnX, startY + 45, 126, 23) ? 0xFF358050 : 0xFF24603B);
            g.renderOutline(createBtnX, startY + 45, 126, 23, 0xFF4EA86F);
            g.drawCenteredString(font, tr("gui.gtcalcboard.config.create_install"), createBtnX + 63, startY + 52, 0xFFFFFFFF);
        }

        public boolean mouseClicked(double mX, double mY, int button, int startX, int startY, int width, CoreModelNode node) {
            placeNameBox(startX, startY);
            boolean clicked = customNameBox.mouseClicked(mX, mY, button);
            customNameBox.setFocused(clicked);
            if (clicked) return true;

            for (MiniButton b : buttons) {
                if (in(mX, mY, startX + b.dx(), startY + 24 + b.row() * 20, b.w(), 14)) {
                    b.action().run();
                    return true;
                }
            }

            if (in(mX, mY, startX + width - 130, startY + 45, 126, 23)) {
                String cName = customNameBox.getValue().trim();
                if (cName.isEmpty()) cName = "Custom Mod";
                CoreCatalogAddon customAddon = CoreCatalogAddon.custom(cName, customDurationMult, customEutMult, customParallelMult);
                CoreCatalogAddon.Catalog.getInstance().registerCustomAddon(customAddon);
                node.addAddon(customAddon.copy());
                dialog.getParent().markSummaryDirty();
                return true;
            }
            return false;
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            return customNameBox.isFocused() && customNameBox.keyPressed(keyCode, scanCode, modifiers);
        }

        public boolean charTyped(char codePoint, int modifiers) {
            return customNameBox.isFocused() && customNameBox.charTyped(codePoint, modifiers);
        }
    }
}
