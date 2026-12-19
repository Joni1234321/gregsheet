package com.gtceu.calcboard;

import com.gtceu.calcboard.CoreCatalogParts.Category;
import com.gtceu.calcboard.CoreCatalogParts.HatchTierMode;
import com.gtceu.calcboard.CoreCatalogParts.StructureDef;
import com.gtceu.calcboard.CoreCatalogParts.StructurePart;
import com.gtceu.calcboard.CoreModelTypes.Voltage;
import net.minecraft.resources.ResourceLocation;

import java.util.*;

/**
 * GTCEu multiblock parts lists (BOM): structure parts, hatch sizing, coils, helixes and casing reduction.
 */
public final class CompatGregtechParts {

    private static final ResourceLocation STEAM_INPUT_HATCH_ID = ResourceLocation.tryParse("gtceu:steam_input_hatch");
    private static final ResourceLocation STEAM_HATCH_ID = ResourceLocation.tryParse("gtceu:steam_hatch");
    private static final ResourceLocation STEAM_INPUT_BUS_ID = ResourceLocation.tryParse("gtceu:steam_input_bus");
    private static final ResourceLocation STEAM_OUTPUT_BUS_ID = ResourceLocation.tryParse("gtceu:steam_output_bus");
    private static final ResourceLocation MAINTENANCE_HATCH_ID = ResourceLocation.tryParse("gtceu:maintenance_hatch");

    /** Item/fluid input/output slot kinds, as indexes into the per-kind arrays below. */
    private static final int ITEM_IN = 0, ITEM_OUT = 1, FLUID_IN = 2, FLUID_OUT = 3;
    private static final String[] STEAM_ABILITIES = {"STEAM_IMPORT_ITEMS", "STEAM_EXPORT_ITEMS", "STEAM_IMPORT_FLUIDS", "STEAM_EXPORT_FLUIDS"};
    private static final String[] ID_SUFFIXES = {"_input_bus", "_output_bus", "_input_hatch", "_output_hatch"};

    private CompatGregtechParts() {}

    private static boolean isSteamInputHatchId(ResourceLocation id) {
        return id != null && (STEAM_INPUT_HATCH_ID.equals(id) || STEAM_HATCH_ID.equals(id));
    }

    private static boolean isSteamBusId(ResourceLocation id) {
        return id != null && (STEAM_INPUT_BUS_ID.equals(id) || STEAM_OUTPUT_BUS_ID.equals(id));
    }

    /** A hatch/bus part named after its item. */
    private static StructurePart named(ResourceLocation id, int amount) {
        return new StructurePart(id, CoreCatalogParts.Names.resolve(id, CoreCatalogParts.Structures.formatMachineName(id.getPath())), amount, Category.HATCH_BUS);
    }

    private static StructurePart addonPart(CoreCatalogAddon addon, int amount) {
        return new StructurePart(addon.getItemIcon(), addon.getName(), amount, Category.HATCH_BUS);
    }

    private static StructurePart steamInputHatch() {
        return new StructurePart(STEAM_INPUT_HATCH_ID, CoreCatalogParts.Names.resolve(STEAM_INPUT_HATCH_ID, "Steam Input Hatch"), 1, Category.HATCH_BUS);
    }

    private static void ensureSteamInputHatch(List<StructurePart> list) {
        if (list.stream().noneMatch(p -> p != null && isSteamInputHatchId(p.itemId()))) list.add(steamInputHatch());
    }

    private static StructurePart maintenancePart(CoreCatalogAddon equippedMaint, int amount) {
        return equippedMaint != null && equippedMaint.getItemIcon() != null
                ? addonPart(equippedMaint, amount)
                : new StructurePart(MAINTENANCE_HATCH_ID, CoreCatalogParts.Names.resolve(MAINTENANCE_HATCH_ID, "Maintenance Hatch"), amount, Category.HATCH_BUS);
    }

    private static boolean isSteamMachine(CoreModelNode node, StructureDef def) {
        if (node.getSteamMode() != null && node.getSteamMode().isSteam()) return true;
        if (CoreCatalogMultiblocks.isSteamMultiblock(node)) return true;
        if (node.getMachineIcon() != null && CoreCatalogMultiblocks.isSteamMultiblock(node.getMachineIcon())) return true;
        if (node.getMultiblockWorkstation() != null && CoreCatalogMultiblocks.isSteamMultiblock(node.getMultiblockWorkstation())) return true;
        if (def == null) return false;
        if (CoreCatalogMultiblocks.isSteamMultiblock(def.controllerId()) || def.supportsAbility("STEAM")
                || Arrays.stream(STEAM_ABILITIES).anyMatch(def::supportsAbility)) {
            return true;
        }
        return def.parts().stream().anyMatch(p -> p != null && (isSteamInputHatchId(p.itemId()) || isSteamBusId(p.itemId())));
    }

    public static List<StructurePart> resolveGTMultiblockParts(CoreModelNode node, boolean dualLowerTierEnergyHatches, HatchTierMode tierMode) {
        if (node == null) return List.of();

        ResourceLocation machineId = node.getMachineIcon();
        if (machineId == null && !node.getAvailableWorkstations().isEmpty()) {
            machineId = node.getAvailableWorkstations().get(0);
        }
        if (machineId == null) return List.of();

        // Hatches the player equipped lower how many slots the matching structure must offer.
        int[] req = {
                (int) node.getOutputs().stream().filter(CoreModelRecipe.Stack::isFluid).count(),
                (int) node.getOutputs().stream().filter(CoreModelRecipe.Stack::isItem).count(),
                (int) node.getInputs().stream().filter(CoreModelRecipe.Stack::isFluid).count(),
                (int) node.getInputs().stream().filter(CoreModelRecipe.Stack::isItem).count()};
        boolean isDT = CompatGregtechAddons.Compatibility.DISTILLATION_TOWER_ID.equals(machineId);
        for (CoreCatalogAddon addon : node.getAddons()) {
            if (!(addon instanceof CompatGregtechAddons.Hatch gh)) continue;
            int cap = gh.getSlotCapacity();
            switch (gh.getHatchType()) {
                case FLUID_OUTPUT -> reduceRequirement(req, 0, cap, isDT);
                case ITEM_OUTPUT -> reduceRequirement(req, 1, cap, false);
                case FLUID_INPUT -> reduceRequirement(req, 2, cap, false);
                case ITEM_INPUT -> reduceRequirement(req, 3, cap, false);
                case DUAL_OUTPUT -> {
                    reduceRequirement(req, 0, cap, isDT);
                    reduceRequirement(req, 1, cap, false);
                }
                case DUAL_INPUT -> {
                    reduceRequirement(req, 2, cap, false);
                    reduceRequirement(req, 3, cap, false);
                }
                case ME_PATTERN_PROVIDER -> {
                    req[2] = 1;
                    req[3] = 1;
                }
                default -> {}
            }
        }

        StructureDef def = CoreCatalogParts.Structures.getMatchingStructure(machineId, req[0], req[1], req[2], req[3]);
        for (ResourceLocation ws : node.getAvailableWorkstations()) {
            if (def != null) break;
            if (ws != null) def = CoreCatalogParts.Structures.getMatchingStructure(ws, req[0], req[1], req[2], req[3]);
        }

        List<StructurePart> list = resolveMachineParts(node, def, dualLowerTierEnergyHatches, tierMode);
        return CompatGregtechCombustion.isModularCombustionFrame(node) ? appendMCFModuleParts(node, list) : list;
    }

    private static void reduceRequirement(int[] req, int i, int cap, boolean skip) {
        if (!skip) req[i] = Math.max(1, 1 + Math.max(0, req[i] - cap));
    }

    private static Voltage determineBusTier(Voltage machineTier, int itemCount, HatchTierMode tierMode) {
        if (tierMode == HatchTierMode.AUTO_MINIMUM) return itemCount <= 4 ? Voltage.LV : itemCount <= 9 ? Voltage.MV : Voltage.HV;
        return determineHatchTier(machineTier, tierMode);
    }

    private static Voltage determineHatchTier(Voltage machineTier, HatchTierMode tierMode) {
        return switch (tierMode == null ? HatchTierMode.MATCH_MACHINE : tierMode) {
            case FORCE_LV, AUTO_MINIMUM -> Voltage.LV;
            case FORCE_MV -> Voltage.MV;
            case FORCE_HV -> Voltage.HV;
            case MATCH_MACHINE -> machineTier != null ? machineTier : Voltage.LV;
        };
    }

    private static List<StructurePart> resolveMachineParts(CoreModelNode node, StructureDef def, boolean dualLowerTierEnergyHatches, HatchTierMode tierMode) {
        Voltage tier = node.getTargetTier() != null ? node.getTargetTier() : Voltage.LV;
        boolean isSteam = isSteamMachine(node, def);
        if (def == null) return resolvePartsWithoutStructure(node, tier, isSteam, dualLowerTierEnergyHatches);

        PartsBuild build = new PartsBuild(node, def, tier, isSteam, dualLowerTierEnergyHatches, tierMode);
        for (StructurePart part : def.parts()) {
            if (part != null) build.placeStructurePart(part);
        }
        appendCounted(build.list, build.customHatches);
        build.addLeftoverHelixesAndParallel();
        int baseHatchCount = countHatches(def.parts());
        build.addMissingParts(baseHatchCount);
        adjustPrimaryCasing(build.list, def, baseHatchCount);
        return build.list;
    }

    /** Parts for a machine with no known structure: the controller, its power input and its addons. */
    private static List<StructurePart> resolvePartsWithoutStructure(CoreModelNode node, Voltage tier, boolean isSteam, boolean dualLowerTierEnergyHatches) {
        List<StructurePart> list = new ArrayList<>();
        CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
        if (adapter == null) return list;
        ResourceLocation tieredWs = adapter.getWorkstationForTier(node, tier);
        ResourceLocation machineId = tieredWs != null ? tieredWs : node.getMachineIcon();
        if (!adapter.isLikelyMachineOrStructure(node, machineId)) return list;
        if (machineId != null) {
            String controllerName = CoreCatalogParts.Names.resolve(machineId, CoreCatalogParts.Structures.formatMachineName(machineId.getPath()));
            list.add(new StructurePart(machineId, controllerName, 1, Category.CONTROLLER));
        }
        if (isSteam) {
            list.add(steamInputHatch());
        } else if (node.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_EU) {
            list.add(named(resolveEnergyHatchId(tier, dualLowerTierEnergyHatches), dualLowerTierEnergyHatches ? 2 : 1));
        }
        for (CoreCatalogAddon addon : node.getAddons()) {
            if (addon != null && addon.getItemIcon() != null) list.add(addonPart(addon, 1));
        }
        return list;
    }

    private static int countHatches(List<StructurePart> parts) {
        return parts.stream().filter(p -> p != null && p.category() == Category.HATCH_BUS).mapToInt(StructurePart::amount).sum();
    }

    /** Takes casings away for each hatch added beyond the structure's own, or adds them back for each one fewer. */
    private static void adjustPrimaryCasing(List<StructurePart> list, StructureDef def, int baseHatchCount) {
        int extraHatches = countHatches(list) - baseHatchCount;
        if (extraHatches == 0) return;
        int maxCasingIdx = -1;
        int maxCasingAmount = 0;
        for (int i = 0; i < list.size(); i++) {
            StructurePart p = list.get(i);
            if (p == null || p.category() != Category.CASING) continue;
            if ((def.isCandidateBlock(p.itemId()) || isReplaceableCasing(p.itemId())) && p.amount() > maxCasingAmount) {
                maxCasingAmount = p.amount();
                maxCasingIdx = i;
            }
        }
        if (maxCasingIdx < 0) return;
        StructurePart primaryCasing = list.get(maxCasingIdx);
        int adjustedAmount = Math.max(0, primaryCasing.amount() - extraHatches);
        if (adjustedAmount > 0) {
            list.set(maxCasingIdx, new StructurePart(primaryCasing.itemId(), primaryCasing.displayName(), adjustedAmount, Category.CASING));
        } else {
            list.remove(maxCasingIdx);
        }
    }

    /** The parts list for one machine with a known structure, built in steps. */
    private static final class PartsBuild {
        final List<StructurePart> list = new ArrayList<>();
        final List<CoreCatalogAddon> customHatches = new ArrayList<>();
        private final CoreModelNode node;
        private final StructureDef def;
        private final Voltage tier;
        private final boolean isSteam;
        private final boolean dualLowerTierEnergyHatches;
        private final HatchTierMode tierMode;

        /** Per slot kind (ITEM_IN...FLUID_OUT): slots the recipe uses, slots still needed after the player's own hatches,
         *  whether the player added a hatch of that kind, and whether the structure already had a slot for it. */
        private final int[] recipeCount = new int[4];
        private final int[] needed = new int[4];
        private final boolean[] custom = new boolean[4];
        private final boolean[] handled = new boolean[4];

        private CoreCatalogAddon equippedCoil;
        private CoreCatalogAddon equippedMaint;
        private CoreCatalogAddon equippedMuffler;
        private CoreCatalogAddon equippedParallel;
        private final List<CoreCatalogAddon> equippedEnergyHatches = new ArrayList<>();
        private Map<CoreModelTypes.ThreadingHelix, Integer> equippedHelixes;

        private boolean handledEnergyHatch;
        private boolean handledMaint;
        private boolean handledParallel;
        private boolean handledHelixes;

        PartsBuild(CoreModelNode node, StructureDef def, Voltage tier, boolean isSteam, boolean dualLowerTierEnergyHatches, HatchTierMode tierMode) {
            this.node = node;
            this.def = def;
            this.tier = tier;
            this.isSteam = isSteam;
            this.dualLowerTierEnergyHatches = dualLowerTierEnergyHatches;
            this.tierMode = tierMode;
            recipeCount[ITEM_IN] = (int) node.getInputs().stream().filter(CoreModelRecipe.Stack::isItem).count();
            recipeCount[ITEM_OUT] = (int) node.getOutputs().stream().filter(CoreModelRecipe.Stack::isItem).count();
            recipeCount[FLUID_IN] = (int) node.getInputs().stream().filter(CoreModelRecipe.Stack::isFluid).count();
            recipeCount[FLUID_OUT] = (int) node.getOutputs().stream().filter(CoreModelRecipe.Stack::isFluid).count();
            System.arraycopy(recipeCount, 0, needed, 0, 4);

            for (CoreCatalogAddon addon : node.getAddons()) {
                if (addon == null) continue;
                if (addon.getCategory() == CoreCatalogAddon.Category.COIL && equippedCoil == null) equippedCoil = addon;
                if (addon.getCategory() == CoreCatalogAddon.Category.MAINTENANCE) {
                    if (addon.getId() != null && addon.getId().toLowerCase(Locale.ROOT).contains("muffler")) {
                        equippedMuffler = addon;
                    } else if (equippedMaint == null) {
                        equippedMaint = addon;
                    }
                }
                if (addon.getCategory() == CoreCatalogAddon.Category.ENERGY_HATCH) equippedEnergyHatches.add(addon);
                if (addon.getCategory() == CoreCatalogAddon.Category.PARALLEL && equippedParallel == null) equippedParallel = addon;
            }
            if (node.hasThreading() && CompatStarTech.Threading.getThreadingConfig(node).getTotalHelixCount() > 0) {
                equippedHelixes = CompatStarTech.Threading.getThreadingConfig(node).getHelixCounts();
            }

            for (CoreCatalogAddon addon : node.getAddons()) {
                CompatGregtechAddons.Hatch h;
                if (addon instanceof CompatGregtechAddons.Hatch gh) {
                    h = gh;
                } else if (addon != null && addon.getCategory() == CoreCatalogAddon.Category.HATCH_BUS) {
                    var stats = CompatGregtechHatches.Hatches.extractStatsFromMachineDef(null, addon.getItemIcon());
                    h = stats != null
                            ? new CompatGregtechAddons.Hatch(addon.getId(), addon.getName(), addon.getDescription(), addon.getItemIcon(),
                                    stats.hatchType(), stats.tier(), stats.slotCapacity(), stats.tankCapacityMB(), stats.isME())
                            : new CompatGregtechAddons.Hatch(addon.getId(), addon.getName(), addon.getDescription(), addon.getItemIcon());
                } else {
                    continue;
                }
                applyCustomHatch(h);
            }
        }

        /** Counts a hatch the player added, and lowers how many standard hatches are still needed. */
        private void applyCustomHatch(CompatGregtechAddons.Hatch h) {
            customHatches.add(h);
            int cap = h.getSlotCapacity();
            switch (h.getHatchType()) {
                case ITEM_INPUT -> useCustom(ITEM_IN, cap);
                case ITEM_OUTPUT -> useCustom(ITEM_OUT, cap);
                case FLUID_INPUT -> useCustom(FLUID_IN, cap);
                case FLUID_OUTPUT -> useCustom(FLUID_OUT, cap);
                case DUAL_INPUT -> {
                    useCustom(ITEM_IN, cap);
                    useCustom(FLUID_IN, cap);
                }
                case DUAL_OUTPUT -> {
                    useCustom(ITEM_OUT, cap);
                    useCustom(FLUID_OUT, cap);
                }
                case ME_PATTERN_PROVIDER -> {
                    useCustom(ITEM_IN, Integer.MAX_VALUE);
                    useCustom(FLUID_IN, Integer.MAX_VALUE);
                }
                default -> {}
            }
        }

        private void useCustom(int kind, int cap) {
            custom[kind] = true;
            needed[kind] = Math.max(0, needed[kind] - cap);
        }

        /** Adds one slot of the structure, swapped for what the player equipped where that applies. */
        void placeStructurePart(StructurePart part) {
            String path = part.itemId() != null ? part.itemId().getPath().toLowerCase(Locale.ROOT) : "";

            if (path.contains("parallel")) {
                if (equippedParallel != null && equippedParallel.getItemIcon() != null) {
                    handledParallel = true;
                    list.add(addonPart(equippedParallel, part.amount()));
                }
            } else if (path.contains("data_access") || path.contains("computing_data") || path.contains("optical_data") || path.contains("object_holder")) {
                if (part.itemId() != null && node.getAddons().stream().anyMatch(a -> a != null && part.itemId().equals(a.getItemIcon()))) {
                    list.add(part);
                }
            } else if (path.contains("helix")) {
                if (!handledHelixes) {
                    handledHelixes = true;
                    appendHelixParts(part);
                }
            } else if (part.category() == Category.COIL || CompatGregtechHardware.Coils.isHeatingCoil(part.itemId())) {
                if (equippedCoil != null && equippedCoil.getItemIcon() != null && def.coilSlotCount() > 0) {
                    list.add(new StructurePart(equippedCoil.getItemIcon(), equippedCoil.getName(), part.amount(), Category.COIL));
                } else {
                    list.add(part);
                }
            } else if ((path.contains("energy") && path.contains("hatch")) || (path.contains("power") && path.contains("hatch")) || path.contains("laser_target") || path.contains("laser_source")) {
                handledEnergyHatch = true;
                if (!placeSteamOrEquippedEnergy()) {
                    int count = dualLowerTierEnergyHatches ? Math.max(2, part.amount() * 2) : part.amount();
                    list.add(named(resolveEnergyHatchId(tier, dualLowerTierEnergyHatches), count));
                }
            } else if (path.contains("input_bus") || path.contains("import_bus") || path.contains("item_import")) {
                addIoPart(ITEM_IN, part);
            } else if (path.contains("output_bus") || path.contains("export_bus") || path.contains("item_export")) {
                addIoPart(ITEM_OUT, part);
            } else if (path.contains("input_hatch") || path.contains("fluid_import")) {
                addIoPart(FLUID_IN, part);
            } else if (path.contains("output_hatch") || path.contains("fluid_export")) {
                addIoPart(FLUID_OUT, part);
            } else if (path.contains("maintenance")) {
                handledMaint = true;
                if (!isSteam) list.add(maintenancePart(equippedMaint, part.amount()));
            } else if (path.contains("muffler")) {
                if (equippedMuffler != null && equippedMuffler.getItemIcon() != null) {
                    list.add(addonPart(equippedMuffler, part.amount()));
                } else {
                    Voltage mufflerTier = tier.ordinal() < Voltage.LV.ordinal() ? Voltage.LV : tier;
                    list.add(named(tieredId(mufflerTier, "_muffler_hatch"), part.amount()));
                }
            } else {
                list.add(part);
            }
        }

        /** Steam machines take a steam hatch and equipped energy hatches replace the default; false if neither applies. */
        private boolean placeSteamOrEquippedEnergy() {
            if (isSteam) {
                ensureSteamInputHatch(list);
            } else if (!equippedEnergyHatches.isEmpty()) {
                appendCounted(list, equippedEnergyHatches);
            } else {
                return false;
            }
            return true;
        }

        /**
         * Adds a bus or hatch of one slot kind: in place of the structure's {@code part}, or, with no part, one the structure
         * lacks. With the player's own hatches of that kind (or no part) it covers only the slots still needed.
         */
        private void addIoPart(int kind, StructurePart part) {
            boolean bus = kind == ITEM_IN || kind == ITEM_OUT;
            ResourceLocation partId = part != null ? part.itemId() : null;
            if (part != null) handled[kind] = true;
            boolean steam = isSteam || def.supportsAbility(STEAM_ABILITIES[kind]) || (kind == FLUID_IN && def.supportsAbility("STEAM"))
                    || (bus ? isSteamBusId(partId) : kind == FLUID_IN && isSteamInputHatchId(partId));
            boolean exact = part == null || custom[kind];
            int count = exact ? needed[kind] : recipeCount[kind];
            ResourceLocation id;
            int amount;
            if (bus) {
                Voltage busTier = determineBusTier(tier, count, tierMode);
                int slotsPerBus = steam ? 4 : Math.max(1, CompatGregtechHatches.Hatches.getBusSlotCount(busTier));
                id = steam ? (kind == ITEM_IN ? STEAM_INPUT_BUS_ID : STEAM_OUTPUT_BUS_ID) : tieredId(busTier, ID_SUFFIXES[kind]);
                int buses = (int) Math.ceil((double) count / (double) slotsPerBus);
                amount = exact || count > 0 ? buses : part.amount();
            } else {
                id = steam ? (isSteamInputHatchId(partId) ? partId : STEAM_INPUT_HATCH_ID) : tieredId(determineHatchTier(tier, tierMode), ID_SUFFIXES[kind]);
                amount = exact ? count : Math.max(part.amount(), count);
            }
            if (!exact || amount > 0) list.add(named(id, amount));
        }

        private void appendHelixParts(StructurePart part) {
            if (equippedHelixes == null || equippedHelixes.isEmpty()) {
                list.add(part);
                return;
            }
            int totalEquipped = appendHelixes();
            if (totalEquipped < part.amount()) {
                list.add(new StructurePart(part.itemId(), part.displayName(), part.amount() - totalEquipped, Category.COIL));
            }
        }

        private int appendHelixes() {
            int total = 0;
            for (var entry : equippedHelixes.entrySet()) {
                if (entry.getValue() > 0) {
                    total += entry.getValue();
                    list.add(new StructurePart(entry.getKey().getId(), entry.getKey().getEnglishName(), entry.getValue(), Category.COIL));
                }
            }
            return total;
        }

        /** Helixes and parallel hatches the player equipped that the structure has no slot for. */
        void addLeftoverHelixesAndParallel() {
            if (!handledHelixes && equippedHelixes != null) appendHelixes();
            if (!handledParallel && equippedParallel != null && equippedParallel.getItemIcon() != null) {
                list.add(addonPart(equippedParallel, 1));
            }
        }

        /** Adds the hatches and buses the recipe needs that the structure did not list. */
        void addMissingParts(int baseHatchCount) {
            if (!handledEnergyHatch && !placeSteamOrEquippedEnergy() && baseHatchCount == 0 && !node.isGenerator()
                    && node.getEnergyType() != CoreModelTypes.Energy.NONE && node.getEnergyType() != CoreModelTypes.Energy.KINETIC_SU) {
                list.add(named(resolveEnergyHatchId(tier, dualLowerTierEnergyHatches), dualLowerTierEnergyHatches ? 2 : 1));
            }
            for (int kind = ITEM_IN; kind <= FLUID_OUT; kind++) {
                if (!handled[kind] && needed[kind] > 0 && !custom[kind]) addIoPart(kind, null);
            }
            if (!handledMaint && !isSteam) {
                if (equippedMaint != null && equippedMaint.getItemIcon() != null) {
                    list.add(addonPart(equippedMaint, 1));
                } else if (baseHatchCount == 0 && node.getEnergyType() != CoreModelTypes.Energy.NONE) {
                    list.add(maintenancePart(null, 1));
                }
            }
        }
    }

    /** One part per distinct item, counting how many of the addons use it. */
    private static void appendCounted(List<StructurePart> list, List<CoreCatalogAddon> addons) {
        Map<ResourceLocation, Integer> counts = new LinkedHashMap<>();
        Map<ResourceLocation, String> names = new HashMap<>();
        for (CoreCatalogAddon h : addons) {
            if (h.getItemIcon() != null) {
                counts.merge(h.getItemIcon(), 1, Integer::sum);
                names.put(h.getItemIcon(), h.getName());
            }
        }
        counts.forEach((id, count) -> list.add(new StructurePart(id, names.get(id), count, Category.HATCH_BUS)));
    }

    private static List<StructurePart> appendMCFModuleParts(CoreModelNode node, List<StructurePart> list) {
        List<StructurePart> result = new ArrayList<>(list);
        if (result.stream().noneMatch(p -> p != null && CompatGregtechCombustion.START_MCF.equals(p.itemId()))) {
            result.add(0, new StructurePart(CompatGregtechCombustion.START_MCF, "Modular Combustion Frame", 1, Category.CONTROLLER));
        }

        Voltage laserTier = CompatGregtechCombustion.getLaserHatchRecommendation(CompatGregtechCombustion.computeMCFTotalPower(node)).tier();
        result.add(new StructurePart(tieredId(laserTier, "_laser_source_hatch"), laserTier.name() + " Laser Source Hatch", 1, Category.HATCH_BUS));

        for (CompatGregtechMcf.Slot slot : CompatGregtechCombustion.getMCFConfiguration(node).getActiveSlots()) {
            CompatGregtechMcf.ModuleType type = slot.getModuleType();
            if (type == null) continue;
            StructureDef moduleDef = CoreCatalogParts.Structures.getStructure(type.getMachineId());
            if (moduleDef != null) {
                appendModuleDefParts(result, moduleDef, type);
                continue;
            }
            result.add(new StructurePart(type.getMachineId(), type.getDisplayName() + " Controller", 1, Category.CONTROLLER));
            StructurePart inputHatch = named(tieredId(type.getTier(), "_input_hatch"), 2);
            result.add(inputHatch);
            if (slot.isOxidizerBoosted()) {
                result.add(new StructurePart(inputHatch.itemId(), inputHatch.displayName(), 1, Category.HATCH_BUS));
            }
        }
        return result;
    }

    private static void appendModuleDefParts(List<StructurePart> result, StructureDef moduleDef, CompatGregtechMcf.ModuleType type) {
        boolean hasController = false;
        for (StructurePart p : moduleDef.parts()) {
            if (p == null) continue;
            if (p.category() == Category.CONTROLLER || (moduleDef.controllerId() != null && moduleDef.controllerId().equals(p.itemId()))) {
                hasController = true;
            }
            result.add(p);
        }
        if (!hasController) {
            result.add(0, new StructurePart(
                    moduleDef.controllerId() != null ? moduleDef.controllerId() : type.getMachineId(),
                    moduleDef.controllerName() != null ? moduleDef.controllerName() : type.getDisplayName(),
                    1, Category.CONTROLLER));
        }
    }

    /** The GTCEu item {@code <tier><suffix>}, e.g. {@code gtceu:hv_input_bus}; no tier means LV. */
    private static ResourceLocation tieredId(Voltage tier, String suffix) {
        return ResourceLocation.tryParse("gtceu:" + (tier != null ? tier : Voltage.LV).getName().toLowerCase(Locale.ROOT) + suffix);
    }

    private static ResourceLocation resolveEnergyHatchId(Voltage tier, boolean dualLowerTier) {
        Voltage target = tier != null ? tier : Voltage.LV;
        if (dualLowerTier && target.ordinal() > 0) target = Voltage.getByIndex(target.ordinal() - 1);
        return tieredId(target, "_energy_input_hatch");
    }

    private static boolean isReplaceableCasing(ResourceLocation itemId) {
        if (itemId == null) return false;
        String path = itemId.getPath().toLowerCase(Locale.ROOT);
        for (String notCasing : new String[]{"pipe", "frame", "glass", "gearbox", "firebox", "coil", "filter", "grate", "muffler", "rotor", "turbine"}) {
            if (path.contains(notCasing)) return false;
        }
        return path.contains("casing") || path.contains("wall") || path.contains("plating") || path.contains("hull");
    }
}
