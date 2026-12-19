package com.gtceu.calcboard;

import static com.gtceu.calcboard.CompatGregtechGui.*;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.List;

/**
 * Clicks, drags and scrolling on the GTCEu machine header drawn by {@link CompatGregtechGui}.
 * Every click that returns true makes the dialog refresh its add-on list, so handlers don't do that themselves.
 */
@OnlyIn(Dist.CLIENT)
public class CompatGregtechGuiHeader {

    private final CompatGregtechGui.DialogState state;

    public CompatGregtechGuiHeader(CompatGregtechGui.DialogState state) {
        this.state = state;
    }

    public boolean handleDialogHeaderClick(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                                           double mouseX, double mouseY, int button, EditBox parallelBox, ClientGuiScreen parent) {
        boolean handled;
        if (CompatGregtechCombustion.isCombustionEngine(node)) {
            handled = combustionClick(node, x, y, dialogW, mouseX, mouseY);
        } else if (CoreCatalogAddon.isTurbineMachine(node) && node.isMultiblock()) {
            return turbineClick(node, x, y, dialogW, mouseX, mouseY, button, parallelBox, parent);
        } else if (isBoiler(node)) {
            handled = boilerClick(node, x, y, dialogW, mouseX, mouseY);
        } else if (!node.isMultiblock()) {
            handled = steamModeClick(node, x, y, mouseX, mouseY);
        } else if (hasChipRows(node)) {
            return chipRowsClick(dialog, node, x, y, dialogW, mouseX, mouseY, parent);
        } else {
            return genericMultiblockClick(dialog, node, x, y, dialogW, mouseX, mouseY, parent);
        }
        if (handled) {
            parent.markSummaryDirty();
            playClick();
        }
        return handled;
    }

    // ---- combustion engines ----

    private static boolean combustionClick(CoreModelNode node, int x, int y, int dialogW, double mouseX, double mouseY) {
        if (in(mouseX, mouseY, x + dialogW - 64, y + 28, 54, 14)) {
            clearCombustionBoosts(node);
            return true;
        }
        Font font = Minecraft.getInstance().font;
        int bx = x + 10;
        int by = y + 46;
        Boost boost = Boost.of(node);
        if (boost != null) {
            if (!in(mouseX, mouseY, bx, by, Math.max(140, font.width(boost.label()) + 12), 16)) return false;
            CoreCatalogAddon addon = boost.on() ? null : CoreCatalogAddon.Catalog.getInstance().getAddon(boost.addonId());
            if (boost.on() || addon != null) node.getAddons().removeIf(a -> boost.addonId().equals(a.getId()));
            if (addon != null) node.getAddons().add(addon);
            node.getProperties().set(boost.prop(), !boost.on());
            CompatGregtechCombustion.syncCombustionInputs(node);
            return true;
        }
        if (!isStarTCombustion(node)) return false;
        if (CompatGregtechCombustion.isStarTModule(node)) {
            int w = Math.max(120, font.width(oxidizerLabel(node)) + 12);
            if (in(mouseX, mouseY, bx, by, w, 16)) {
                toggleStarTOxidizer(node);
                return true;
            }
            bx += w + 4;
        }
        if (CompatGregtechCombustion.isModularCombustionFrame(node) && in(mouseX, mouseY, bx, by, Math.max(110, font.width(coolantLabel(node)) + 12), 16)) {
            cycleStarTCoolant(node);
            return true;
        }
        return false;
    }

    private static void toggleStarTOxidizer(CoreModelNode node) {
        if (CompatGregtechCombustion.isOxidizerBoosted(node)) {
            node.getAddons().removeIf(CompatGregtechAddons.Compatibility::isOxidizerAddon);
            node.getProperties().set(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE, "none");
        } else {
            String addonId = CompatGregtechCombustion.getExpectedOxidizerAddonId(node);
            String oxType = CompatGregtechCombustion.getExpectedOxidizerPropertyType(node);
            if (addonId != null && oxType != null) {
                node.getAddons().removeIf(CompatGregtechAddons.Compatibility::isOxidizerAddon);
                CoreCatalogAddon addon = CoreCatalogAddon.Catalog.getInstance().getAddon(addonId);
                if (addon != null) node.getAddons().add(addon);
                node.getProperties().set(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE, oxType);
            }
        }
        CompatGregtechCombustion.syncCombustionInputs(node);
    }

    /** None, then distilled water, then deionized water, then none again. */
    private static void cycleStarTCoolant(CoreModelNode node) {
        String cur = CompatGregtechCombustion.getMCFCoolantType(node);
        node.getAddons().removeIf(CompatGregtechAddons.Compatibility::isCoolantAddon);
        String next = !isSet(cur) ? "distilled_water" : "distilled_water".equalsIgnoreCase(cur) ? "deionized_water" : "none";
        if (!next.equals("none")) {
            CoreCatalogAddon addon = CoreCatalogAddon.Catalog.getInstance().getAddon("start_core:" + next + "_coolant");
            if (addon != null) node.getAddons().add(addon);
        }
        CompatGregtechCombustion.setMCFCoolantType(node, next);
    }

    private static void clearCombustionBoosts(CoreModelNode node) {
        node.getAddons().removeIf(a -> a.getCategory() == CoreCatalogAddon.Category.MULTIBLOCK_TRAIT);
        node.getProperties().set(CompatGregtech.Properties.OXYGEN_BOOST, false);
        node.getProperties().set(CompatGregtech.Properties.LIQUID_OXYGEN_BOOST, false);
        node.getProperties().set(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE, "none");
        node.getProperties().set(CompatGregtech.Properties.COMBUSTION_COOLANT_TYPE, "none");
        node.setParallel(1);
        node.setCustomParallel(0);
        CompatGregtechCombustion.syncCombustionInputs(node);
    }

    // ---- large turbines ----

    private boolean turbineClick(CoreModelNode node, int x, int y, int dialogW, double mouseX, double mouseY, int button,
                                 EditBox parallelBox, ClientGuiScreen parent) {
        int pmaxX = x + dialogW - 84;
        if (in(mouseX, mouseY, pmaxX, y + 28, 74, 14)) {
            int pmax = CompatGregtechPower.getMaxParallelCapacity(node);
            node.setParallel(pmax);
            if (parallelBox != null) parallelBox.setValue(String.valueOf(pmax));
        } else if (in(mouseX, mouseY, pmaxX - 58, y + 28, 54, 14)) {
            resetRotorAddons(node);
        } else if (!cycleTurbinePart(node, x, y, mouseX, mouseY, button == 1 ? -1 : 1)) {
            return false;
        }
        parent.markSummaryDirty();
        playClick();
        return true;
    }

    /** The rotor holder, dynamo tier, dynamo amps and booster buttons, which a click or scroll steps. */
    private static boolean cycleTurbinePart(CoreModelNode node, int x, int y, double mouseX, double mouseY, int dir) {
        int bx = x + 10;
        for (int part = 0; part < 4; part++) {
            int w = part == 3 ? 110 : part == 2 ? 70 : 100;
            if (in(mouseX, mouseY, bx, y + 46, w, 16)) {
                var adapter = CoreMods.getAdapterForNode(node);
                switch (part) {
                    case 0 -> CompatGregtechTurbines.cycleRotorHolderTier(node, dir);
                    case 1 -> CompatGregtechTurbines.cycleDynamoTier(node, dir);
                    case 2 -> CompatGregtechTurbines.cycleDynamoAmperage(node, dir);
                    default -> {
                        if (!adapter.supportsBoosterControl(node)) return false;
                        adapter.cycleBooster(node, dir);
                    }
                }
                return true;
            }
            bx += w + 4;
        }
        return false;
    }

    private static void resetRotorAddons(CoreModelNode node) {
        var adapter = CoreMods.getAdapterForNode(node);
        node.getAddons().stream().filter(a -> a.getCategory() == CoreCatalogAddon.Category.ROTOR).toList()
                .forEach(r -> adapter.handleUninstallAddon(node, r));
        node.setRotorEfficiency(100);
        node.setRotorPower(100);
        node.setRotorName(null);
    }

    // ---- boilers and steam ----

    private static boolean boilerClick(CoreModelNode node, int x, int y, int dialogW, double mouseX, double mouseY) {
        if (CoreModelTypes.BoilerTier.getBoilerTier(node).isMultiblock()) {
            int throttle = node.getBoilerThrottle();
            String title = "§e⚡ " + tr("gui.gtcalcboard.boiler_throttle") + ":";
            int minusX = x + dialogW - 250 + Minecraft.getInstance().font.width(title) + 6;
            if (in(mouseX, mouseY, minusX, y + 28, 14, 12)) {
                node.setBoilerThrottle(Math.max(25, throttle - 5));
                return true;
            }
            if (in(mouseX, mouseY, minusX + 50, y + 28, 14, 12)) {
                node.setBoilerThrottle(Math.min(100, throttle + 5));
                return true;
            }
            int preX = minusX + 68;
            for (int pre : THROTTLE_PRESETS) {
                int w = pre == 100 ? 28 : 24;
                if (in(mouseX, mouseY, preX, y + 28, w, 12)) {
                    node.setBoilerThrottle(pre);
                    return true;
                }
                preX += w + 3;
            }
        }
        var tiers = CoreModelTypes.BoilerTier.values();
        for (int i = 0; i < tiers.length; i++) {
            if (in(mouseX, mouseY, x + 10 + i * 74, y + 44, 70, 16)) {
                node.setMachineIcon(tiers[i].getDefaultIcon(node.isLiquidBoilerRecipe()));
                node.setMultiblock(tiers[i].isMultiblock());
                return true;
            }
        }
        return false;
    }

    private static boolean steamModeClick(CoreModelNode node, int x, int y, double mouseX, double mouseY) {
        if (!node.supportsSteamMode()) return false;
        for (int i = 0; i < STEAM_BUTTONS.size(); i++) {
            if (in(mouseX, mouseY, x + 10 + i * 116, y + 44, STEAM_BUTTONS.get(i).w(), 16)) {
                node.setSteamMode(STEAM_BUTTONS.get(i).mode());
                return true;
            }
        }
        return false;
    }

    // ---- fusion, coil and Hellforge chip rows: a press starts a drag, a release without dragging picks ----

    private boolean chipRowsClick(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                                  double mouseX, double mouseY, ClientGuiScreen parent) {
        if (!isFusion(node) && supportsParallelHatch(node) && in(mouseX, mouseY, x + dialogW - 130, y + 38, 120, 12)) {
            return toggleParallelHatch(dialog, node, parent);
        }
        int row = mouseX < x + 10 || mouseX > x + dialogW - 10 ? 0
                : mouseY >= y + 36 && mouseY <= y + 50 ? 1 : mouseY >= y + 51 && mouseY <= y + 66 ? 2 : 0;
        if (row == 0) return false;
        state.dragRow = row;
        state.dragStartX = mouseX;
        state.dragged = false;
        return true;
    }

    public boolean handleDialogHeaderDrag(double mouseX, double dragX) {
        if (state.dragRow == 0) return false;
        if (Math.abs(mouseX - state.dragStartX) > 2) state.dragged = true;
        state.scrollBy(state.dragRow, -dragX);
        return true;
    }

    public boolean handleDialogHeaderRelease(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                                             double mouseX, double mouseY, ClientGuiScreen parent) {
        int row = state.dragRow;
        if (row == 0) return false;
        boolean dragged = state.dragged;
        state.dragRow = 0;
        state.dragged = false;
        return dragged || pickChip(dialog, node, x, y, dialogW, mouseX, mouseY, parent, row);
    }

    private boolean pickChip(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                             double mouseX, double mouseY, ClientGuiScreen parent, int row) {
        Font font = Minecraft.getInstance().font;
        boolean fusion = isFusion(node);
        if (!fusion && !hasChipRows(node)) return false;
        double vMouseX = mouseX + state.scroll[row];
        int i;
        if (row == 1) {
            boolean inRow = fusion ? in(mouseX, mouseY, x + 10, y + 38, dialogW - 20, 12) : in(mouseX, mouseY, x + 10, y + 36, controllerAreaW(node, dialogW), 15);
            List<ResourceLocation> ws = workstations(node);
            if (!inRow || (i = chipAt(widths(font, controllerLabels(ws), fusion ? 68 : 64, 12), x, vMouseX)) < 0) return false;
            if (fusion) {
                node.setMachineIcon(ws.get(i));
                CoreModelTypes.Voltage tier = CompatGregtech.extractVoltageTierFromIcon(ws.get(i));
                if (tier != null) node.setTargetTier(tier);
            } else {
                applyControllerSelection(dialog, node, ws.get(i), parent);
                return true;
            }
        } else if (fusion) {
            List<Integer> tiers = CompatGregtechHardware.Reflectors.getAvailableReflectorTiers();
            if (!in(mouseX, mouseY, x + 10, y + 52, dialogW - 20, 12) || (i = chipAt(widths(font, reflectorLabels(tiers), 48, 12), x, vMouseX)) < 0) return false;
            CompatGregtechHardware.Reflectors.installReflector(node, tiers.get(i));
        } else if (!in(mouseX, mouseY, x + 10, y + 51, dialogW - 20, 15)) {
            return false;
        } else if (CompatStarTech.HellForge.isHellForge(node)) {
            return CompatStarTechGui.selectHellForgeFluid(node, x, vMouseX, parent);
        } else {
            List<CoreCatalogAddon> coils = CompatGregtechHardware.Coils.getAllCoils();
            if ((i = chipAt(widths(font, coilLabels(coils), 54, 12), x, vMouseX)) < 0) return false;
            CompatGregtechHardware.Coils.installCoil(node, coils.get(i));
        }
        parent.markSummaryDirty();
        playClick();
        return true;
    }

    // ---- other multiblocks: the paged controller row ----

    private static boolean genericMultiblockClick(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                                                  double mouseX, double mouseY, ClientGuiScreen parent) {
        List<ResourceLocation> ws = workstations(node);
        Paging p = Paging.of(node, ws.size(), dialogW);
        int bx = x + 10;
        if (p.nav()) {
            if (in(mouseX, mouseY, bx, y + 44, 16, 16)) return page(-1, p);
            bx += 20;
        }
        int start = p.nav() ? Math.min(DialogState.mbScroll, p.maxScroll()) : 0;
        for (int i = start; i < Math.min(ws.size(), start + p.visible()); i++, bx += p.btnW() + 4) {
            if (in(mouseX, mouseY, bx, y + 44, p.btnW(), 16)) {
                applyControllerSelection(dialog, node, ws.get(i), parent);
                return true;
            }
        }
        if (p.nav() && in(mouseX, mouseY, bx, y + 44, 16, 16)) return page(1, p);
        if (p.parW() > 0 && in(mouseX, mouseY, x + dialogW - 10 - p.parW(), y + 44, p.parW(), 16)) {
            return toggleParallelHatch(dialog, node, parent);
        }
        return false;
    }

    /** Moves the controller page one step; always swallows the click. */
    private static boolean page(int dir, Paging p) {
        if (dir < 0 ? DialogState.mbScroll > 0 : DialogState.mbScroll < p.maxScroll()) {
            DialogState.mbScroll += dir;
            playClick();
        }
        return true;
    }

    public boolean handleDialogHeaderScroll(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                                            double mouseX, double mouseY, double delta) {
        if (CompatGregtechCombustion.isCombustionEngine(node)) return false;
        if (CoreCatalogAddon.isTurbineMachine(node) && node.isMultiblock()
                && cycleTurbinePart(node, x, y, mouseX, mouseY, delta > 0 ? 1 : -1)) {
            dialog.getParent().markSummaryDirty();
            playClick();
            return true;
        }
        if (hasChipRows(node) && mouseX >= x + 10 && mouseX <= x + dialogW - 10) {
            int row = mouseY >= y + 36 && mouseY <= y + 50 ? 1 : mouseY >= y + 51 && mouseY <= y + 66 ? 2 : 0;
            if (row > 0) {
                state.scrollBy(row, -delta * 24.0);
                return true;
            }
        }
        if (!node.isMultiblock()) return false;
        Paging p = Paging.of(node, workstations(node).size(), 460); // 460: the dialog's usual width
        if (!p.nav() || p.maxScroll() <= 0) return false;
        if (delta > 0 && DialogState.mbScroll > 0) DialogState.mbScroll--;
        else if (delta < 0 && DialogState.mbScroll < p.maxScroll()) DialogState.mbScroll++;
        else return false;
        return true;
    }

    // ---- shared ----

    private static boolean toggleParallelHatch(ClientDialogMachine dialog, CoreModelNode node, ClientGuiScreen parent) {
        CoreCatalogAddon equipped = parallelHatch(node);
        if (equipped != null) CoreMods.getAdapterForNode(node).handleUninstallAddon(node, equipped);
        else dialog.setSelectedCategory(CoreCatalogAddon.Category.PARALLEL);
        parent.markSummaryDirty();
        playClick();
        return true;
    }

    private static void applyControllerSelection(ClientDialogMachine dialog, CoreModelNode node, ResourceLocation ws, ClientGuiScreen parent) {
        boolean threading = CoreCatalogMultiblocks.isThreadingMultiblock(ws);
        node.setMachineIcon(ws);
        node.setThreadingActive(threading);
        if (!supportsParallelHatch(node)) {
            node.getAddons().removeIf(a -> a.getCategory() == CoreCatalogAddon.Category.PARALLEL);
            node.setParallel(1);
            if (dialog.getSelectedCategory() == CoreCatalogAddon.Category.PARALLEL) dialog.setSelectedCategory(null);
        }
        if (!threading && dialog.getSelectedCategory() == CoreCatalogAddon.Category.THREADING) dialog.setSelectedCategory(null);
        parent.markSummaryDirty();
        playClick();
    }
}
