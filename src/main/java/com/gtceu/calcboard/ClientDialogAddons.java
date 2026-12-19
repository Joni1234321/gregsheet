package com.gtceu.calcboard;

import static com.gtceu.calcboard.ClientDialog.text;

import com.gtceu.calcboard.ClientDialog.Kit;
import com.gtceu.calcboard.ClientGui.Theme;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * The add-on parts of the machine settings dialog: installed add-ons tray, add-on catalog, custom add-on builder.
 * Each part owns a Kit: the dialog calls render, then sends clicks to mouseClicked, which runs the part drawn under the mouse.
 */
public final class ClientDialogAddons {
    private ClientDialogAddons() {}

    /** Placeholder cards that remove the rotor or reflector. */
    private static boolean isResetCard(CoreCatalogAddon addon) {
        return "gtceu:rotor_standard".equals(addon.id) || "gtceu:reflector_none".equals(addon.id);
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

    private static void renderItem(Kit k, ItemStack stack, int x, int y) {
        if (stack != null && !stack.isEmpty()) k.g.renderItem(stack, x, y);
    }

    // ---- Installed add-ons tray ----

    public static class ActiveAddons {
        private static final int PER_PAGE = 10;
        private final ClientDialogMachine dialog;
        private final Kit kit = new Kit();
        private int scrollOffset = 0;

        public ActiveAddons(ClientDialogMachine dialog) {
            this.dialog = dialog;
        }

        public void resetScroll() {
            scrollOffset = 0;
        }

        /** Mouse wheel over the tray moves one add-on per notch. */
        public void scroll(double delta) {
            if (delta < 0) scrollOffset++;
            else if (delta > 0 && scrollOffset > 0) scrollOffset--;
        }

        public void render(GuiGraphics g, Font font, CoreModelNode node, int x, int y, int dialogW, int mX, int mY) {
            Kit k = kit.begin(g, mX, mY);
            k.panel(x + 6, y + 70, dialogW - 12, 54);

            List<CoreCatalogAddon> active = node.getAddons();
            int maxScroll = Math.max(0, active.size() - PER_PAGE);
            scrollOffset = Math.min(scrollOffset, maxScroll);

            k.text(text("gui.gtcalcboard.config.active_addons", String.valueOf(active.size())), x + 10, y + 73, Theme.INPUT);
            if (active.isEmpty()) {
                k.text(text("gui.gtcalcboard.config.no_addons_installed"), x + 10, y + 96, Theme.FAINT);
                return;
            }

            k.button(text("gui.gtcalcboard.config.clear_all"), x + dialogW - 80, y + 72, 72, 12, Kit.Style.DANGER, () -> clearAll(node));
            if (maxScroll > 0) {
                int navX = x + dialogW - 150;
                k.button("◀", navX, y + 72, 16, 12, () -> scrollOffset = Math.max(0, scrollOffset - 1));
                g.drawCenteredString(font, (scrollOffset + 1) + "/" + (maxScroll + 1), navX + 28, y + 74, Theme.MUTED);
                k.button("▶", navX + 40, y + 72, 16, 12, () -> scrollOffset = Math.min(maxScroll, scrollOffset + 1));
            }

            for (int i = scrollOffset; i < Math.min(active.size(), scrollOffset + PER_PAGE); i++) {
                CoreCatalogAddon addon = active.get(i);
                int sx = x + 10 + (i - scrollOffset) * 36;
                int sy = y + 86;
                boolean hover = k.hit(sx, sy, 32, 32, () -> remove(node, addon));
                k.box(sx, sy, 32, 32, hover ? Theme.CARD_LINE : Theme.SLOT, hover ? Theme.PROBLEM : Theme.SLOT_LINE);

                ItemStack sample = addon.getRenderItemStack();
                renderItem(k, sample, sx + 8, sy + 4);
                if (sample != null && sample.getCount() > 1) g.renderItemDecorations(font, sample, sx + 8, sy + 4);
                String badge = dialog.formatAddonBadge(addon);
                if (!badge.isEmpty()) g.drawCenteredString(font, font.plainSubstrByWidth(badge, 38), sx + 16, sy + 22, Theme.MUTED);

                if (hover) {
                    List<Component> tooltip = baseTooltip(node, addon, true);
                    tooltip.add(Component.literal("§c").append(Component.translatable("gui.gtcalcboard.config.remove")));
                    ClientDialogMachine.appendAdvancedTooltipDebugInfo(tooltip, addon);
                    dialog.deferredTooltip = tooltip;
                }
            }
        }

        public boolean mouseClicked(double mX, double mY, CoreModelNode node, int x, int y, int dialogW) {
            return kit.click(mX, mY);
        }

        private void clearAll(CoreModelNode node) {
            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
            for (CoreCatalogAddon a : new ArrayList<>(node.getAddons())) adapter.handleUninstallAddon(node, a);
            if (CompatStarTech.Threading.hasThreading(node)) {
                CompatStarTech.Threading.getThreadingConfig(node).helixCounts.clear();
                CompatStarTech.Threading.getThreadingConfig(node).reset();
            }
            node.getAddons().clear();
            resetRotor(node);
            if (node.isGenerator()) node.autoCalculateTurbineParallel();
            scrollOffset = 0;
            changed();
        }

        private void remove(CoreModelNode node, CoreCatalogAddon addon) {
            CoreMods.getAdapterForNode(node).handleUninstallAddon(node, addon);
            if (addon.category == CoreCatalogAddon.Category.ROTOR) {
                resetRotor(node);
                node.setParallel(1);
            }
            scrollOffset = Math.min(scrollOffset, Math.max(0, node.getAddons().size() - PER_PAGE));
            changed();
        }

        private void changed() {
            dialog.addonCatalogView.invalidateCache();
            dialog.parent.markSummaryDirty();
        }
    }

    // ---- Catalog cards ----

    /** One catalog card, worked out once per page. name is the list or grid name, subtitle is empty in list view. */
    private record CardData(CoreCatalogAddon addon, ItemStack sample, String name, String badge, String subtitle,
                            boolean installed, int count, boolean thermalFull, int maxSlots, int sameTypeTotal) {}

    private static CardData buildCardData(Font font, CoreModelNode node, CoreCatalogAddon addon, int cardW, boolean list, ClientDialogMachine dialog) {
        int count = (int) node.getAddons().stream().filter(a -> a.id.equals(addon.id)).count();
        boolean installed;
        if (isResetCard(addon)) {
            // A reset card counts as installed while no add-on of its kind is
            CoreCatalogAddon.Category kind = "gtceu:rotor_standard".equals(addon.id) ? CoreCatalogAddon.Category.ROTOR : CoreCatalogAddon.Category.REFLECTOR;
            installed = node.getAddons().stream().noneMatch(a -> a.category == kind);
        } else {
            installed = count > 0;
        }

        boolean thermalFull = addon.category == CoreCatalogAddon.Category.THERMAL_AUGMENT && !addon.isThermalUpgradeKit() && node.getAddons().stream()
                .filter(a -> a.category == CoreCatalogAddon.Category.THERMAL_AUGMENT && !a.isThermalUpgradeKit()).count() >= 3;

        String name = list
                ? font.plainSubstrByWidth(addon.getName(), cardW - 100)
                : ellipsize(font, addon.getName()
                        .replace("Turbine Rotor", "Rotor")
                        .replace("Reflector", "Refl.")
                        .replace("Maintenance", "Maint.")
                        .replace("Advanced", "Adv.")
                        .replace("Borealic", "Boreal.")
                        .replace("Complex", "Compl."), cardW - 36);
        String subtitle = list ? "" : ellipsize(font, ClientDialogMachine.getAddonSubtitle(addon, node), cardW - 28);

        int maxSlots = 0, sameTypeTotal = 0;
        if (addon.category == CoreCatalogAddon.Category.HATCH_BUS) {
            maxSlots = maxHatchSlots(node, addon);
            sameTypeTotal = installedHatchesOfType(node, addon);
        } else if (addon.category == CoreCatalogAddon.Category.ENERGY_HATCH) {
            maxSlots = CompatGregtechHatches.EnergyCalculator.getMaxAllowedEnergyHatches(node);
            sameTypeTotal = countAddons(node, addon.category);
        }

        return new CardData(addon, addon.getRenderItemStack(), name, dialog.formatAddonBadge(addon), subtitle,
                installed, count, thermalFull, maxSlots, sameTypeTotal);
    }

    private static String ellipsize(Font font, String text, int maxW) {
        return font.width(text) > maxW ? font.plainSubstrByWidth(text, Math.max(16, maxW - font.width("..."))) + "..." : text;
    }

    private static void renderCard(Kit k, CardData card, boolean list, int bx, int by, int cardW, int cardH, boolean hover) {
        int right = bx + cardW - 4;
        if (list) {
            renderItem(k, card.sample(), bx + 2, by + 2);
            k.text(card.name(), bx + 22, by + 6, card.installed() ? Theme.POWER : Theme.TEXT);
            if (!card.badge().isEmpty()) k.text(card.badge(), bx + cardW - 65, by + 6, Theme.TEXT);
            if (card.installed()) {
                k.textRight(hover ? "✖" : card.count() > 1 ? "✔x" + card.count() : "✔", right, by + 6, hover ? Theme.PROBLEM : Theme.POWER);
            } else {
                k.textRight("+", right, by + 6, hover ? Theme.POWER : Theme.MUTED);
            }
            return;
        }
        renderItem(k, card.sample(), bx + 4, by + (cardH - 16) / 2);
        renderStatusMark(k, card, right, by + 4, hover);
        k.text(card.name(), bx + 24, by + 5, Theme.TEXT);
        k.text(card.badge(), bx + 24, by + 19, Theme.MUTED);
        k.text(card.subtitle(), bx + 24, by + 33, Theme.FAINT);
    }

    /** Top-right mark of a grid card: installed count, add/remove hint, or "full". */
    private static void renderStatusMark(Kit k, CardData card, int right, int y, boolean hover) {
        int count = card.count();
        CoreCatalogAddon.Category cat = card.addon().category;
        boolean energy = cat == CoreCatalogAddon.Category.ENERGY_HATCH;
        boolean hatch = cat == CoreCatalogAddon.Category.HATCH_BUS;
        boolean thermal = cat == CoreCatalogAddon.Category.THERMAL_AUGMENT && !card.addon().isThermalUpgradeKit();

        if (!energy && !hatch && !thermal) {
            if (card.installed()) k.textRight(hover ? "✖" : "✔", right, y, hover ? Theme.PROBLEM : Theme.POWER);
        } else if (count > 1) {
            k.textRight("✔x" + count, right, y, Theme.POWER);
        } else if (count == 1) {
            boolean canAddMore = !energy || card.sameTypeTotal() < card.maxSlots();
            k.textRight(!hover ? "✔" : canAddMore ? "§a+§7/§c-" : "✖", right, y, hover ? Theme.PROBLEM : Theme.POWER);
        } else if (hatch && card.sameTypeTotal() >= card.maxSlots()) {
            k.textRight(card.sameTypeTotal() + "/" + card.maxSlots(), right, y, Theme.FAINT);
        } else if (thermal && card.thermalFull()) {
            k.textRight("3/3", right, y, Theme.FAINT);
        }
    }

    private static List<Component> catalogTooltip(CoreModelNode node, CoreCatalogAddon addon) {
        List<Component> tooltip = baseTooltip(node, addon, false);
        if (addon.category == CoreCatalogAddon.Category.HATCH_BUS) {
            int maxSlots = maxHatchSlots(node, addon);
            tooltip.add(Component.literal(String.format(Locale.ROOT, "§7[Slots: §a%d §7/ §e%d§7]", installedHatchesOfType(node, addon), maxSlots)));
            tooltip.add(Component.literal("§eLeft-Click: §aAdd 1 Hatch"));
            tooltip.add(Component.literal("§eShift + Left-Click: §aFill All (" + maxSlots + "x)"));
            tooltip.add(Component.literal("§eRight-Click: §cRemove 1 Hatch"));
        } else if (!addon.isThermalUpgradeKit()) {
            boolean installed = !isResetCard(addon) && CoreMods.getAdapterForNode(node).isAddonInstalled(node, addon);
            tooltip.add(installed
                    ? Component.literal("§c").append(Component.translatable("gui.gtcalcboard.config.remove"))
                    : Component.literal("§a").append(Component.translatable("gui.gtcalcboard.config.install")));
        }
        ClientDialogMachine.appendAdvancedTooltipDebugInfo(tooltip, addon);
        return tooltip;
    }

    /** Left click installs (or toggles), right click removes one. Hatches and energy hatches stack up to their slot limit. */
    private static void handleCardClick(CoreModelNode node, CoreCatalogAddon addon, int button) {
        CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
        CoreCatalogAddon.Category cat = addon.category;
        boolean shift = Screen.hasShiftDown();
        boolean install;
        if (button == 1) {
            install = false;
        } else if (cat == CoreCatalogAddon.Category.ENERGY_HATCH) {
            install = adapter.getAddonInstalledCount(node, addon) == 0
                    || countAddons(node, cat) < CompatGregtechHatches.EnergyCalculator.getMaxAllowedEnergyHatches(node);
            shift = false;
        } else if (cat == CoreCatalogAddon.Category.HATCH_BUS) {
            int maxSlots = maxHatchSlots(node, addon);
            int sameTypeTotal = installedHatchesOfType(node, addon);
            if (shift) {
                for (int k = Math.max(1, maxSlots - sameTypeTotal); k > 0 && adapter.canInstallAddon(node, addon); k--) {
                    adapter.handleInstallAddon(node, addon, false);
                }
                return;
            }
            install = sameTypeTotal < maxSlots;
        } else {
            install = cat == CoreCatalogAddon.Category.MAGNET || cat == CoreCatalogAddon.Category.THREADING
                    || cat == CoreCatalogAddon.Category.THERMAL_AUGMENT || !adapter.isAddonInstalled(node, addon);
        }
        if (install) adapter.handleInstallAddon(node, addon, shift);
        else adapter.handleUninstallAddon(node, addon);
    }

    private static int countAddons(CoreModelNode node, CoreCatalogAddon.Category cat) {
        return (int) node.getAddons().stream().filter(a -> a.category == cat).count();
    }

    // ---- Catalog order ----

    private static int categorySpecificKey(CoreCatalogAddon a) {
        CoreCatalogAddon.Category cat = a.category;
        if (cat == CoreCatalogAddon.Category.REFLECTOR) return a instanceof CompatGregtechAddons.Reflector r ? r.reflectorTier : 0;
        if (cat == CoreCatalogAddon.Category.COIL) return a instanceof CompatGregtechAddons.Coil c ? c.coilTemperature : 0;
        if (a instanceof CompatGregtechAddons.Hatch h && h.tier != null) return h.tier.ordinal();
        if (a instanceof CompatGregtechAddons.EnergyHatch e && e.tier != null) return e.tier.ordinal();
        return -1;
    }

    /** Reset cards first, then by category priority, tier or temperature, parallel, name and id. */
    private static final Comparator<CoreCatalogAddon> SORTING = Comparator.nullsLast(
            Comparator.comparing((CoreCatalogAddon a) -> !isResetCard(a))
                    .thenComparing(a -> a.category != null ? a.category : CoreCatalogAddon.Category.CUSTOM,
                            Comparator.comparingInt((CoreCatalogAddon.Category c) -> c.priority).reversed().thenComparing(c -> c.id))
                    .thenComparingInt(ClientDialogAddons::categorySpecificKey)
                    .thenComparingInt(a -> a.parallelMultiplier)
                    .thenComparing(a -> Objects.toString(a.getName(), ""), String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(a -> Objects.toString(a.id, "")));

    // ---- Category chips ----

    static String categoryLabel(CoreCatalogAddon.Category cat) {
        return text(cat == null ? "gui.gtcalcboard.addon_cat.all" : cat.translatableKey);
    }

    /** "All", the categories this machine can use, then Recipe Override and Custom. */
    private static List<CoreCatalogAddon.Category> categoriesForFilter(CoreModelNode node) {
        CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
        Set<CoreCatalogAddon.Category> activeCategories = new HashSet<>();
        for (CoreCatalogAddon r : adapter.getResetAddonCards(node)) {
            if (r != null && adapter.isAddonCompatible(node, r)) activeCategories.add(r.category);
        }
        for (CoreCatalogAddon a : CoreCatalogAddon.Catalog.getInstance().getAllAddons()) {
            if (a != null && a.isCompatibleWith(node)) activeCategories.add(a.category);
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
        int fluidOut = (int) node.outputs.stream().filter(CoreModelRecipe.Stack::isFluid).count();
        int itemOut = (int) node.outputs.stream().filter(CoreModelRecipe.Stack::isItem).count();
        int fluidIn = (int) node.inputs.stream().filter(CoreModelRecipe.Stack::isFluid).count();
        int itemIn = (int) node.inputs.stream().filter(CoreModelRecipe.Stack::isItem).count();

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
                .filter(a -> a.category == CoreCatalogAddon.Category.HATCH_BUS && hatchType(a) == type).count();
    }

    private static CompatGregtechAddons.Hatch.HatchType hatchType(CoreCatalogAddon addon) {
        if (addon instanceof CompatGregtechAddons.Hatch gh) return gh.hatchType;
        var stats = CompatGregtechHatches.Hatches.extractStatsFromMachineDef(null, addon.itemIcon);
        if (stats != null) return stats.hatchType();
        String path = addon.id.toLowerCase(Locale.ROOT);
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
        private final Kit kit = new Kit();
        private int catalogScroll = 0;
        public double categoryScrollX = 0;
        /** The mouse button and height of the click being handled: right click removes, the scrollbar jumps to the height. */
        private int button;
        private double clickY;
        private List<CoreCatalogAddon> cachedFilteredCatalog = null;
        private List<CoreCatalogAddon.Category> cachedFilterCategories = null;

        private List<CardData> pageCardCache = null;
        /** What pageCardCache was built for: scroll, layout, result count and installed add-ons. */
        private List<Object> pageCardKey = null;

        /** Card layout for the current view mode and size. */
        private record Grid(boolean list, int cols, int cardW, int cardH, int rowSpacing, int visibleRows,
                            int maxRows, int maxScroll, int cardsPerPage, int totalPages, int searchW) {}

        public CatalogView(ClientDialogMachine dialog) {
            this.dialog = dialog;
            this.searchBox = new EditBox(Minecraft.getInstance().font, 0, 0, 160, 14, Component.translatable("gui.gtcalcboard.config.search_hint"));
            this.searchBox.setMaxLength(256);
            this.searchBox.setHint(Component.literal("§8").append(Component.translatable("gui.gtcalcboard.config.search_hint")));
            this.searchBox.setResponder(s -> {
                catalogScroll = 0;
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
            int chipW = font.width(categoryLabel(targetCat)) + 12;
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

        /** Draws the chips only: the dialog handles chip clicks itself. */
        public void renderCategoryFilterChips(GuiGraphics g, Font font, CoreModelNode node, int startX, int startY, int dialogW, int mouseX, int mouseY) {
            Kit k = kit.begin(g, mouseX, mouseY);
            List<CoreCatalogAddon.Category> allCats = getAllCategoriesForFilter(node);
            int availW = dialogW - 20;
            int totalWidth = -4;
            for (CoreCatalogAddon.Category cat : allCats) totalWidth += font.width(categoryLabel(cat)) + 16;

            boolean needsScroll = totalWidth > availW;
            int areaX = startX + (needsScroll ? 8 : 0);
            int areaW = availW - (needsScroll ? 16 : 0);
            double maxScrollX = Math.max(0, totalWidth - areaW);
            categoryScrollX = Math.max(0, Math.min(maxScrollX, categoryScrollX));

            if (categoryScrollX > 2) k.text("◀", startX, startY + 4, Theme.SELECTED);
            dialog.enableScaledScissor(g, areaX, startY - 1, areaX + areaW, startY + 17);
            int cx = areaX - (int) categoryScrollX;
            for (CoreCatalogAddon.Category cat : allCats) {
                String label = categoryLabel(cat);
                int bw = font.width(label) + 12;
                boolean active = dialog.isCustomBuilderActive ? cat == CoreCatalogAddon.Category.CUSTOM : Objects.equals(dialog.selectedCategory, cat);
                if (cx + bw >= areaX && cx <= areaX + areaW) k.tab(label, cx, startY, bw, 16, active, null);
                cx += bw + 4;
            }
            g.disableScissor();
            if (categoryScrollX < maxScrollX - 2) k.text("▶", startX + availW - 6, startY + 4, Theme.SELECTED);
        }

        private static boolean inCategory(CoreCatalogAddon addon, CoreCatalogAddon.Category sel, List<CoreCatalogAddon.Category> rel) {
            return sel != null ? addon.category.equals(sel) : (rel == null || rel.contains(addon.category));
        }

        public List<CoreCatalogAddon> getFilteredCatalog(CoreModelNode node) {
            if (cachedFilteredCatalog != null) return cachedFilteredCatalog;
            String q = searchBox.getValue().toLowerCase().trim();
            String qClean = q.replace('_', ' ').trim();
            String qUnder = q.replace(' ', '_').trim();
            CoreCatalogAddon.Category sel = dialog.selectedCategory;
            List<CoreCatalogAddon.Category> rel = sel == null ? CoreCatalogAddon.getRelevantCategories(node) : null;

            List<CoreCatalogAddon> filtered = new ArrayList<>();
            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
            String resetBtnText = text("gui.gtcalcboard.rotor.reset_btn").toLowerCase();
            for (CoreCatalogAddon resetCard : adapter.getResetAddonCards(node)) {
                if (!adapter.isAddonCompatible(node, resetCard) || !inCategory(resetCard, sel, rel)) continue;
                if (q.isEmpty() || resetCard.getName().toLowerCase().contains(q) || "reset".contains(q) || "standard".contains(q)
                        || resetBtnText.contains(q) || "none".contains(q)) {
                    filtered.add(resetCard);
                }
            }
            Predicate<String> matches = s -> s != null && (s.toLowerCase().contains(q) || s.toLowerCase().contains(qClean) || s.toLowerCase().contains(qUnder));
            for (CoreCatalogAddon addon : CoreCatalogAddon.Catalog.getInstance().getAllAddons()) {
                if (addon == null || !inCategory(addon, sel, rel) || !addon.isCompatibleWith(node)) continue;
                if (q.isEmpty() || matches.test(addon.getName()) || matches.test(addon.getDescription()) || matches.test(addon.id)) filtered.add(addon);
            }
            filtered.sort(SORTING);
            cachedFilteredCatalog = filtered;
            return filtered;
        }

        private boolean supportsCatalog(CoreModelNode node) {
            return node.hasMultiblockOption() || CoreMods.getAdapterForNode(node).supportsAddons(node) || dialog.isCustomBuilderActive;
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

        public void renderCatalogGrid(GuiGraphics g, Font font, CoreModelNode node, int startX, int startY, int width, int height, int mouseX, int mouseY) {
            Kit k = kit.begin(g, mouseX, mouseY);
            if (!supportsCatalog(node)) {
                g.drawCenteredString(font, text("gui.gtcalcboard.config.singleblock_no_addons"), startX + width / 2, startY + 12, Theme.MUTED);
                g.drawCenteredString(font, text("gui.gtcalcboard.config.singleblock_custom_hint"), startX + width / 2, startY + 28, Theme.FAINT);
                return;
            }

            List<CoreCatalogAddon> filtered = getFilteredCatalog(node);
            Grid gr = grid(width, height, filtered.size());
            catalogScroll = Math.min(catalogScroll, gr.maxScroll());
            int currentPage = Math.min(gr.totalPages(), (int) Math.ceil((double) (catalogScroll + gr.visibleRows()) / gr.visibleRows()));

            searchBox.setX(startX + 2);
            searchBox.setY(startY);
            searchBox.setWidth(gr.searchW());
            searchBox.render(g, mouseX, mouseY, 0);
            // setValue runs the responder, which scrolls back to the top
            if (!searchBox.getValue().isEmpty()) k.button("✕", startX + gr.searchW() - 14, startY + 2, 12, 12, Kit.Style.DANGER, () -> searchBox.setValue(""));

            int viewBtnX = startX + gr.searchW() + 4;
            if (k.button(gr.list() ? "☰" : "▦", viewBtnX, startY, 16, 14, this::toggleListView)) {
                dialog.deferredTooltip = List.of(Component.translatable(gr.list() ? "gui.gtcalcboard.config.view_mode.list" : "gui.gtcalcboard.config.view_mode.grid"));
            }
            if (gr.totalPages() > 1) {
                int navX = viewBtnX + 20;
                k.button("◀", navX, startY, 14, 14, () -> catalogScroll = Math.max(0, catalogScroll - gr.visibleRows()));
                g.drawCenteredString(font, currentPage + "/" + gr.totalPages(), navX + 38, startY + 3, Theme.MUTED);
                k.button("▶", navX + 62, startY, 14, 14, () -> catalogScroll = Math.min(gr.maxScroll(), catalogScroll + gr.visibleRows()));
            }
            renderIndexerStatusPill(k, startX + width - 2, startY);

            int gridStartY = startY + 18;
            if (filtered.isEmpty()) {
                renderEmptyCatalog(k, node, startX, width, gridStartY + (gr.visibleRows() * gr.cardH()) / 2, gridStartY);
                return;
            }

            updatePageCardCache(font, node, filtered, gr);
            for (int i = 0; i < pageCardCache.size(); i++) {
                CardData card = pageCardCache.get(i);
                int bx = startX + (gr.list() ? 2 : (i % gr.cols()) * (gr.cardW() + 4));
                int by = gridStartY + (i / gr.cols()) * gr.rowSpacing();
                boolean hover = k.hit(bx, by, gr.cardW(), gr.cardH(), () -> {
                    handleCardClick(node, card.addon(), button);
                    invalidateCache();
                    dialog.parent.markSummaryDirty();
                });
                boolean full = !card.installed() && card.thermalFull();
                int fill = full ? Theme.SLOT : hover ? Theme.CARD_LINE : card.installed() ? Theme.CARD : Theme.SLOT;
                int border = full ? Theme.LINE : card.installed() ? (hover ? Theme.PROBLEM : Theme.SELECTED) : (hover ? Theme.HOVER_LINE : Theme.SLOT_LINE);
                k.box(bx, by, gr.cardW(), gr.cardH(), fill, border);
                renderCard(k, card, gr.list(), bx, by, gr.cardW(), gr.cardH(), hover);
                if (hover) dialog.deferredTooltip = catalogTooltip(node, card.addon());
            }

            // After the cards, so the bar wins where a list card runs under it
            if (gr.maxScroll() > 0) {
                int sbH = gr.visibleRows() * gr.rowSpacing() - 4;
                k.hit(startX + width - 8, gridStartY, 8, sbH, () ->
                        catalogScroll = Math.max(0, Math.min(gr.maxScroll(), Math.round((float) (clickY - gridStartY) / sbH * gr.maxScroll()))));
                int sbX = startX + width - 5;
                k.box(sbX, gridStartY, 4, sbH, Theme.SLOT, Theme.LINE);
                int thumbH = Math.max(14, (int) (sbH * ((float) gr.visibleRows() / gr.maxRows())));
                int thumbY = gridStartY + (int) ((sbH - thumbH) * ((float) catalogScroll / gr.maxScroll()));
                k.box(sbX, thumbY, 4, thumbH, Theme.CARD_LINE, Theme.HOVER_LINE);
            }
        }

        private void toggleListView() {
            CoreStorage storage = CoreStorage.getInstance();
            storage.setAddonCatalogListView(!storage.isAddonCatalogListView());
            storage.saveForCurrentContext();
            catalogScroll = 0;
        }

        /** Small pill showing the background deep scan of add-ons. */
        private void renderIndexerStatusPill(Kit k, int rightX, int y) {
            var catalog = CoreCatalogAddon.Catalog.getInstance();
            boolean running = catalog.isExhaustiveScanRunning;
            if (!running && !catalog.isExhaustiveScanComplete) return;

            String pct = String.valueOf((int) Math.round(catalog.exhaustiveProgress * 100.0));
            String label = running
                    ? "🔍 " + text("gui.gtcalcboard.catalog.deep_scan_running", pct)
                    : "✔ " + text("gui.gtcalcboard.catalog.deep_scan_complete");
            int color = running ? Theme.SELECTED : Theme.POWER;
            int pillW = Math.min(200, k.font.width(label)) + 12;
            int pillX = rightX - pillW;
            boolean hover = k.hover(pillX, y, pillW, 14);
            k.box(pillX, y, pillW, 14, hover ? Theme.CARD_LINE : Theme.CARD, color);
            k.g.drawCenteredString(k.font, label, pillX + pillW / 2, y + 3, color);

            if (hover) {
                dialog.deferredTooltip = List.of(
                        Component.literal("§e🔍 " + text("gui.gtcalcboard.catalog.deep_scan_tooltip_title")),
                        Component.literal(text("gui.gtcalcboard.catalog.deep_scan_tooltip_track1")),
                        Component.literal(running
                                ? text("gui.gtcalcboard.catalog.deep_scan_tooltip_track2_running", pct)
                                : text("gui.gtcalcboard.catalog.deep_scan_tooltip_track2_complete")));
            }
        }

        /** Loading bar while the catalog is still being built, otherwise a "no results" line. */
        private void renderEmptyCatalog(Kit k, CoreModelNode node, int startX, int width, int centerY, int gridStartY) {
            var catalog = CoreCatalogAddon.Catalog.getInstance();
            int midX = startX + width / 2;
            if (catalog.getAllAddons().isEmpty() && !catalog.isFastLoaded) {
                if (!catalog.isLoading()) catalog.preloadAsync();
                double prog = catalog.exhaustiveProgress;
                k.g.drawCenteredString(k.font, "⏳ " + text("gui.gtcalcboard.loading_addons") + " (" + (int) (prog * 100.0) + "%)", midX, centerY - 14, Theme.SELECTED);

                int barW = Math.min(220, width - 40);
                int barX = midX - barW / 2;
                int barY = centerY + 2;
                k.box(barX, barY, barW, 6, Theme.SLOT, Theme.LINE);
                k.g.fill(barX + 1, barY + 1, barX + (int) (barW * Math.max(0.05f, (float) prog)) - 1, barY + 5, Theme.INPUT);
            } else {
                String msg = searchBox.getValue().isEmpty() && !node.isMultiblock()
                        ? text("gui.gtcalcboard.config.singleblock_no_addons")
                        : text("gui.gtcalcboard.search.no_results");
                k.g.drawCenteredString(k.font, msg, midX, gridStartY + 24, Theme.FAINT);
            }
        }

        private void updatePageCardCache(Font font, CoreModelNode node, List<CoreCatalogAddon> filtered, Grid gr) {
            List<Object> key = List.of(catalogScroll, gr, filtered.size(), node.getAddons().hashCode());
            if (pageCardCache != null && key.equals(pageCardKey)) return;
            int startIndex = catalogScroll * gr.cols();
            pageCardCache = new ArrayList<>(gr.cardsPerPage());
            for (int i = startIndex; i < Math.min(filtered.size(), startIndex + gr.cardsPerPage()); i++) {
                pageCardCache.add(buildCardData(font, node, filtered.get(i), gr.cardW(), gr.list(), dialog));
            }
            pageCardKey = key;
        }

        public boolean mouseClicked(double mX, double mY, int button, CoreModelNode node, int startX, int startY, int width, int height) {
            if (!supportsCatalog(node)) return false;
            this.button = button;
            this.clickY = mY;
            boolean onBox = searchBox.mouseClicked(mX, mY, button);
            searchBox.setFocused(onBox);
            return kit.click(mX, mY) || onBox;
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
        private final Kit kit = new Kit();
        /** The machine of the click being handled; the dialog passes it only with clicks. */
        private CoreModelNode node;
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
            this.customNameBox = new EditBox(Minecraft.getInstance().font, 0, 0, 180, 14, Component.translatable("gui.gtcalcboard.config.custom_name_hint"));
            this.customNameBox.setMaxLength(64);
        }

        public void init() {
            customNameBox.setValue(text("gui.gtcalcboard.config.custom_name_default"));
            customNameBox.setFocused(false);
            customDurationMult = 1.0;
            customEutMult = 1.0;
            customParallelMult = 1;
        }

        public void render(GuiGraphics g, Font font, int startX, int startY, int width, int mouseX, int mouseY) {
            Kit k = kit.begin(g, mouseX, mouseY);
            customNameBox.setX(startX + 4);
            customNameBox.setY(startY + 4);
            customNameBox.render(g, mouseX, mouseY, 0);

            String[] labels = {
                    text("gui.gtcalcboard.config.time_mult", String.format(Locale.ROOT, "%.2fx", customDurationMult)),
                    text("gui.gtcalcboard.config.eut_mult", String.format(Locale.ROOT, "%.2fx", customEutMult)),
                    text("gui.gtcalcboard.config.parallel_mult", String.valueOf(customParallelMult))
            };
            for (int row = 0; row < labels.length; row++) k.text(labels[row], startX + 6, startY + 27 + row * 20, Theme.TEXT);
            for (MiniButton b : buttons) k.button(b.label(), startX + b.dx(), startY + 24 + b.row() * 20, b.w(), 14, b.action());
            k.button(text("gui.gtcalcboard.config.create_install"), startX + width - 130, startY + 45, 126, 23, Kit.Style.PRIMARY, this::createAndInstall);
        }

        private void createAndInstall() {
            String cName = customNameBox.getValue().trim();
            if (cName.isEmpty()) cName = "Custom Mod";
            CoreCatalogAddon customAddon = CoreCatalogAddon.custom(cName, customDurationMult, customEutMult, customParallelMult);
            CoreCatalogAddon.Catalog.getInstance().registerCustomAddon(customAddon);
            node.addAddon(customAddon.copy());
            dialog.parent.markSummaryDirty();
        }

        public boolean mouseClicked(double mX, double mY, int button, int startX, int startY, int width, CoreModelNode node) {
            this.node = node;
            boolean onBox = customNameBox.mouseClicked(mX, mY, button);
            customNameBox.setFocused(onBox);
            return onBox || kit.click(mX, mY);
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            return customNameBox.isFocused() && customNameBox.keyPressed(keyCode, scanCode, modifiers);
        }

        public boolean charTyped(char codePoint, int modifiers) {
            return customNameBox.isFocused() && customNameBox.charTyped(codePoint, modifiers);
        }
    }
}
