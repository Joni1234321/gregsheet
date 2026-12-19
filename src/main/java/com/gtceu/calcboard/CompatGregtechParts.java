package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;

import java.util.*;

/**
 * GTCEu-specific multiblock structure part resolution, dynamic hatch sizing,
 * coil/helix configuration, and casing reduction calculator.
 */
public final class CompatGregtechParts {

    public static final ResourceLocation STEAM_INPUT_HATCH_ID = ResourceLocation.tryParse("gtceu:steam_input_hatch");
    public static final ResourceLocation STEAM_HATCH_ID = ResourceLocation.tryParse("gtceu:steam_hatch");
    public static final ResourceLocation STEAM_INPUT_BUS_ID = ResourceLocation.tryParse("gtceu:steam_input_bus");
    public static final ResourceLocation STEAM_OUTPUT_BUS_ID = ResourceLocation.tryParse("gtceu:steam_output_bus");

    private CompatGregtechParts() {}

    public static boolean isSteamInputHatchId(ResourceLocation id) {
        if (id == null) return false;
        return STEAM_INPUT_HATCH_ID.equals(id) || STEAM_HATCH_ID.equals(id);
    }

    public static boolean isSteamBusId(ResourceLocation id) {
        if (id == null) return false;
        return STEAM_INPUT_BUS_ID.equals(id) || STEAM_OUTPUT_BUS_ID.equals(id);
    }

    private static boolean hasSteamInputHatch(List<CoreCatalogParts.StructurePart> parts) {
        if (parts == null) return false;
        for (CoreCatalogParts.StructurePart p : parts) {
            if (p != null && isSteamInputHatchId(p.itemId())) {
                return true;
            }
        }
        return false;
    }

    private static void ensureSteamInputHatch(List<CoreCatalogParts.StructurePart> list) {
        if (!hasSteamInputHatch(list)) {
            list.add(new CoreCatalogParts.StructurePart(
                STEAM_INPUT_HATCH_ID,
                resolveDisplayName(STEAM_INPUT_HATCH_ID, "Steam Input Hatch"),
                1,
                CoreCatalogParts.Category.HATCH_BUS
            ));
        }
    }

    private static void appendMaintenancePart(List<CoreCatalogParts.StructurePart> list, CoreCatalogAddon equippedMaint, CoreCatalogParts.StructurePart part) {
        if (equippedMaint != null && equippedMaint.getItemIcon() != null) {
            list.add(new CoreCatalogParts.StructurePart(
                equippedMaint.getItemIcon(),
                equippedMaint.getName(),
                part.amount(),
                CoreCatalogParts.Category.HATCH_BUS
            ));
            return;
        }
        ResourceLocation defMaint = ResourceLocation.tryParse("gtceu:maintenance_hatch");
        list.add(new CoreCatalogParts.StructurePart(
            defMaint != null ? defMaint : part.itemId(),
            resolveDisplayName(defMaint != null ? defMaint : part.itemId(), "Maintenance Hatch"),
            part.amount(),
            CoreCatalogParts.Category.HATCH_BUS
        ));
    }

    public static boolean isSteamMachine(CoreModelNode node, CoreCatalogParts.StructureDef def) {
        if (node == null) return false;
        if (node.getSteamMode() != null && node.getSteamMode().isSteam()) return true;
        if (CoreCatalogMultiblocks.isSteamMultiblock(node)) return true;
        ResourceLocation icon = node.getMachineIcon();
        if (icon != null && CoreCatalogMultiblocks.isSteamMultiblock(icon)) return true;
        if (node.getMultiblockWorkstation() != null && CoreCatalogMultiblocks.isSteamMultiblock(node.getMultiblockWorkstation())) return true;
        if (def != null && isSteamStructureDef(def)) return true;
        return false;
    }

    private static boolean isSteamStructureDef(CoreCatalogParts.StructureDef def) {
        if (def == null) return false;
        if (CoreCatalogMultiblocks.isSteamMultiblock(def.controllerId())) return true;
        if (def.supportsAbility("STEAM")
                || def.supportsAbility("STEAM_IMPORT_ITEMS")
                || def.supportsAbility("STEAM_EXPORT_ITEMS")
                || def.supportsAbility("STEAM_IMPORT_FLUIDS")
                || def.supportsAbility("STEAM_EXPORT_FLUIDS")) {
            return true;
        }
        for (CoreCatalogParts.StructurePart part : def.parts()) {
            if (part != null && part.itemId() != null) {
                if (isSteamInputHatchId(part.itemId()) || isSteamBusId(part.itemId())) {
                    return true;
                }
            }
        }
        return false;
    }

    public static List<CoreCatalogParts.StructurePart> resolveGTMultiblockParts(CoreModelNode node, boolean dualLowerTierEnergyHatches) {
        return resolveGTMultiblockParts(node, dualLowerTierEnergyHatches, CoreCatalogParts.HatchTierMode.MATCH_MACHINE);
    }

    public static List<CoreCatalogParts.StructurePart> resolveGTMultiblockParts(CoreModelNode node, boolean dualLowerTierEnergyHatches, CoreCatalogParts.HatchTierMode tierMode) {
        if (node == null) return List.of();

        ResourceLocation machineId = node.getMachineIcon();
        if (machineId == null && !node.getAvailableWorkstations().isEmpty()) {
            machineId = node.getAvailableWorkstations().get(0);
        }
        if (machineId == null) return List.of();

        int reqFluidIn = (int) node.getInputs().stream().filter(CoreModelRecipe.Stack::isFluid).count();
        int reqItemIn = (int) node.getInputs().stream().filter(CoreModelRecipe.Stack::isItem).count();
        int reqFluidOut = (int) node.getOutputs().stream().filter(CoreModelRecipe.Stack::isFluid).count();
        int reqItemOut = (int) node.getOutputs().stream().filter(CoreModelRecipe.Stack::isItem).count();

        boolean isDT = com.gtceu.calcboard.CompatGregtechAddons.Compatibility.DISTILLATION_TOWER_ID.equals(machineId);
        int[] adjustedReqs = computeAdjustedHatchRequirements(node, isDT, reqFluidOut, reqItemOut, reqFluidIn, reqItemIn);
        reqFluidOut = adjustedReqs[0];
        reqItemOut = adjustedReqs[1];
        reqFluidIn = adjustedReqs[2];
        reqItemIn = adjustedReqs[3];

        CoreCatalogParts.StructureDef def = CoreCatalogParts.Structures.getMatchingStructure(machineId, reqFluidOut, reqItemOut, reqFluidIn, reqItemIn);
        if (def == null) {
            def = findMatchingStructureFromWorkstations(node.getAvailableWorkstations(), reqFluidOut, reqItemOut, reqFluidIn, reqItemIn);
        }

        List<CoreCatalogParts.StructurePart> list = resolveMachineParts(node, def, dualLowerTierEnergyHatches, tierMode);
        if (CompatGregtechCombustion.isModularCombustionFrame(node)) {
            list = appendMCFModuleParts(node, list, dualLowerTierEnergyHatches);
        }
        return list;
    }

    public static CoreModelTypes.Voltage determineBusTier(CoreModelTypes.Voltage machineTier, int itemCount, CoreCatalogParts.HatchTierMode tierMode) {
        if (tierMode == null || tierMode == CoreCatalogParts.HatchTierMode.MATCH_MACHINE) {
            return machineTier != null ? machineTier : CoreModelTypes.Voltage.LV;
        }
        return switch (tierMode) {
            case FORCE_LV -> CoreModelTypes.Voltage.LV;
            case FORCE_MV -> CoreModelTypes.Voltage.MV;
            case FORCE_HV -> CoreModelTypes.Voltage.HV;
            case AUTO_MINIMUM -> {
                if (itemCount <= 4) yield CoreModelTypes.Voltage.LV;
                if (itemCount <= 9) yield CoreModelTypes.Voltage.MV;
                yield CoreModelTypes.Voltage.HV;
            }
            case MATCH_MACHINE -> machineTier != null ? machineTier : CoreModelTypes.Voltage.LV;
        };
    }

    public static CoreModelTypes.Voltage determineHatchTier(CoreModelTypes.Voltage machineTier, CoreCatalogParts.HatchTierMode tierMode) {
        if (tierMode == null || tierMode == CoreCatalogParts.HatchTierMode.MATCH_MACHINE) {
            return machineTier != null ? machineTier : CoreModelTypes.Voltage.LV;
        }
        return switch (tierMode) {
            case FORCE_LV, AUTO_MINIMUM -> CoreModelTypes.Voltage.LV;
            case FORCE_MV -> CoreModelTypes.Voltage.MV;
            case FORCE_HV -> CoreModelTypes.Voltage.HV;
            case MATCH_MACHINE -> machineTier != null ? machineTier : CoreModelTypes.Voltage.LV;
        };
    }

    private static int[] computeAdjustedHatchRequirements(CoreModelNode node, boolean isDT, int fluidOut, int itemOut, int fluidIn, int itemIn) {
        int rFluidOut = fluidOut;
        int rItemOut = itemOut;
        int rFluidIn = fluidIn;
        int rItemIn = itemIn;

        for (CoreCatalogAddon addon : node.getAddons()) {
            if (addon instanceof CompatGregtechAddons.Hatch gh) {
                int cap = gh.getSlotCapacity();
                switch (gh.getHatchType()) {
                    case FLUID_OUTPUT -> rFluidOut = reduceRequirement(rFluidOut, cap, isDT);
                    case ITEM_OUTPUT -> rItemOut = reduceRequirement(rItemOut, cap, false);
                    case FLUID_INPUT -> rFluidIn = reduceRequirement(rFluidIn, cap, false);
                    case ITEM_INPUT -> rItemIn = reduceRequirement(rItemIn, cap, false);
                    case DUAL_OUTPUT -> {
                        rFluidOut = reduceRequirement(rFluidOut, cap, isDT);
                        rItemOut = reduceRequirement(rItemOut, cap, false);
                    }
                    case DUAL_INPUT -> {
                        rFluidIn = reduceRequirement(rFluidIn, cap, false);
                        rItemIn = reduceRequirement(rItemIn, cap, false);
                    }
                    case ME_PATTERN_PROVIDER -> {
                        rFluidIn = 1;
                        rItemIn = 1;
                    }
                    default -> {}
                }
            }
        }
        return new int[]{rFluidOut, rItemOut, rFluidIn, rItemIn};
    }

    private static int reduceRequirement(int current, int cap, boolean skip) {
        if (skip) return current;
        return Math.max(1, 1 + Math.max(0, current - cap));
    }

    private static CoreCatalogParts.StructureDef findMatchingStructureFromWorkstations(List<ResourceLocation> workstations, int fluidOut, int itemOut, int fluidIn, int itemIn) {
        if (workstations == null) return null;
        for (ResourceLocation ws : workstations) {
            if (ws == null) continue;
            CoreCatalogParts.StructureDef def = CoreCatalogParts.Structures.getMatchingStructure(ws, fluidOut, itemOut, fluidIn, itemIn);
            if (def != null) return def;
        }
        return null;
    }

    private static List<CoreCatalogParts.StructurePart> resolveMachineParts(CoreModelNode node, CoreCatalogParts.StructureDef def, boolean dualLowerTierEnergyHatches, CoreCatalogParts.HatchTierMode tierMode) {
        CoreModelTypes.Voltage tier = node.getTargetTier() != null ? node.getTargetTier() : CoreModelTypes.Voltage.LV;
        boolean isSteam = isSteamMachine(node, def);
        if (def == null) {
            return resolvePartsWithoutStructure(node, tier, isSteam, dualLowerTierEnergyHatches);
        }

        PartsBuild build = new PartsBuild(node, def, tier, isSteam, dualLowerTierEnergyHatches, tierMode);
        for (CoreCatalogParts.StructurePart part : def.parts()) {
            if (part != null) {
                build.placeStructurePart(part);
            }
        }
        build.addCustomHatches();
        build.addLeftoverHelixesAndParallel();
        int baseHatchCount = countHatches(def.parts());
        build.addMissingParts(baseHatchCount);
        adjustPrimaryCasing(build.list, def, baseHatchCount);
        return build.list;
    }

    /** Parts for a machine with no known structure: the controller, its power input and its addons. */
    private static List<CoreCatalogParts.StructurePart> resolvePartsWithoutStructure(CoreModelNode node, CoreModelTypes.Voltage tier, boolean isSteam, boolean dualLowerTierEnergyHatches) {
        List<CoreCatalogParts.StructurePart> list = new ArrayList<>();
        ResourceLocation machineId = node.getMachineIcon();
        CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
        if (adapter != null) {
            ResourceLocation tieredWs = adapter.getWorkstationForTier(node, tier);
            if (tieredWs != null) {
                machineId = tieredWs;
            }
        }
        boolean isMachine = adapter != null && adapter.isLikelyMachineOrStructure(node, machineId);
        if (!isMachine) {
            return list;
        }
        if (machineId != null) {
            String controllerName = resolveDisplayName(machineId, com.gtceu.calcboard.CoreCatalogParts.Structures.formatMachineName(machineId.getPath()));
            list.add(new CoreCatalogParts.StructurePart(machineId, controllerName, 1, CoreCatalogParts.Category.CONTROLLER));
        }
        if (isSteam) {
            list.add(new CoreCatalogParts.StructurePart(
                STEAM_INPUT_HATCH_ID,
                resolveDisplayName(STEAM_INPUT_HATCH_ID, "Steam Input Hatch"),
                1,
                CoreCatalogParts.Category.HATCH_BUS
            ));
        } else if (node.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_EU) {
            ResourceLocation ehId = resolveEnergyHatchId(tier, dualLowerTierEnergyHatches);
            if (ehId != null) {
                list.add(new CoreCatalogParts.StructurePart(ehId, resolveDisplayName(ehId, formatDisplayName(ehId)), dualLowerTierEnergyHatches ? 2 : 1, CoreCatalogParts.Category.HATCH_BUS));
            }
        }
        for (CoreCatalogAddon addon : node.getAddons()) {
            if (addon != null && addon.getItemIcon() != null) {
                list.add(new CoreCatalogParts.StructurePart(addon.getItemIcon(), addon.getName(), 1, CoreCatalogParts.Category.HATCH_BUS));
            }
        }
        return list;
    }

    private static int countHatches(List<CoreCatalogParts.StructurePart> parts) {
        int count = 0;
        for (CoreCatalogParts.StructurePart p : parts) {
            if (p != null && p.category() == CoreCatalogParts.Category.HATCH_BUS) {
                count += p.amount();
            }
        }
        return count;
    }

    /** Takes casings away for each hatch added beyond the structure's own, or adds them back for each one fewer. */
    private static void adjustPrimaryCasing(List<CoreCatalogParts.StructurePart> list, CoreCatalogParts.StructureDef def, int baseHatchCount) {
        int extraHatches = countHatches(list) - baseHatchCount;
        if (extraHatches == 0) return;
        int maxCasingIdx = findPrimaryCasingIndex(list, def);
        if (maxCasingIdx < 0) return;
        CoreCatalogParts.StructurePart primaryCasing = list.get(maxCasingIdx);
        int adjustedAmount = Math.max(0, primaryCasing.amount() - extraHatches);
        if (adjustedAmount > 0) {
            list.set(maxCasingIdx, new CoreCatalogParts.StructurePart(
                primaryCasing.itemId(),
                primaryCasing.displayName(),
                adjustedAmount,
                CoreCatalogParts.Category.CASING
            ));
        } else {
            list.remove(maxCasingIdx);
        }
    }

    /** The parts list for one machine with a known structure, built in steps. */
    private static final class PartsBuild {
        final List<CoreCatalogParts.StructurePart> list = new ArrayList<>();
        private final CoreModelNode node;
        private final CoreCatalogParts.StructureDef def;
        private final CoreModelTypes.Voltage tier;
        private final boolean isSteam;
        private final boolean dualLowerTierEnergyHatches;
        private final CoreCatalogParts.HatchTierMode tierMode;

        private final int fluidInCount;
        private final int fluidOutCount;
        private final int itemInCount;
        private final int itemOutCount;

        private CoreCatalogAddon equippedCoil;
        private CoreCatalogAddon equippedMaint;
        private CoreCatalogAddon equippedMuffler;
        private CoreCatalogAddon equippedParallel;
        private final List<CoreCatalogAddon> equippedEnergyHatches = new ArrayList<>();
        private Map<com.gtceu.calcboard.CoreModelTypes.ThreadingHelix, Integer> equippedHelixes;

        private boolean hasCustomItemIn;
        private boolean hasCustomItemOut;
        private boolean hasCustomFluidIn;
        private boolean hasCustomFluidOut;
        private int neededItemIn;
        private int neededItemOut;
        private int neededFluidIn;
        private int neededFluidOut;
        private final Map<ResourceLocation, Integer> customHatchCounts = new LinkedHashMap<>();
        private final Map<ResourceLocation, String> customHatchNames = new LinkedHashMap<>();

        private boolean handledEnergyHatch;
        private boolean handledItemIn;
        private boolean handledItemOut;
        private boolean handledFluidIn;
        private boolean handledFluidOut;
        private boolean handledMaint;
        private boolean handledParallel;
        private boolean handledHelixes;

        PartsBuild(CoreModelNode node, CoreCatalogParts.StructureDef def, CoreModelTypes.Voltage tier, boolean isSteam, boolean dualLowerTierEnergyHatches, CoreCatalogParts.HatchTierMode tierMode) {
            this.node = node;
            this.def = def;
            this.tier = tier;
            this.isSteam = isSteam;
            this.dualLowerTierEnergyHatches = dualLowerTierEnergyHatches;
            this.tierMode = tierMode;
            this.fluidInCount = (int) node.getInputs().stream().filter(CoreModelRecipe.Stack::isFluid).count();
            this.fluidOutCount = (int) node.getOutputs().stream().filter(CoreModelRecipe.Stack::isFluid).count();
            this.itemInCount = (int) node.getInputs().stream().filter(CoreModelRecipe.Stack::isItem).count();
            this.itemOutCount = (int) node.getOutputs().stream().filter(CoreModelRecipe.Stack::isItem).count();
            this.neededItemIn = itemInCount;
            this.neededItemOut = itemOutCount;
            this.neededFluidIn = fluidInCount;
            this.neededFluidOut = fluidOutCount;
            findEquippedAddons();
            for (CompatGregtechAddons.Hatch h : collectCustomHatches()) {
                applyCustomHatch(h);
            }
        }

        private void findEquippedAddons() {
            for (CoreCatalogAddon addon : node.getAddons()) {
                if (addon == null) continue;
                if (addon.getCategory() == CoreCatalogAddon.Category.COIL && equippedCoil == null) {
                    equippedCoil = addon;
                }
                if (addon.getCategory() == CoreCatalogAddon.Category.MAINTENANCE) {
                    if (addon.getId() != null && addon.getId().toLowerCase(Locale.ROOT).contains("muffler")) {
                        equippedMuffler = addon;
                    } else if (equippedMaint == null) {
                        equippedMaint = addon;
                    }
                }
                if (addon.getCategory() == CoreCatalogAddon.Category.ENERGY_HATCH) {
                    equippedEnergyHatches.add(addon);
                }
                if (addon.getCategory() == CoreCatalogAddon.Category.PARALLEL && equippedParallel == null) {
                    equippedParallel = addon;
                }
            }
            if (node.hasThreading() && CompatStarTech.Threading.getThreadingConfig(node).getTotalHelixCount() > 0) {
                equippedHelixes = CompatStarTech.Threading.getThreadingConfig(node).getHelixCounts();
            }
        }

        private List<CompatGregtechAddons.Hatch> collectCustomHatches() {
            List<CompatGregtechAddons.Hatch> hatches = new ArrayList<>();
            for (CoreCatalogAddon addon : node.getAddons()) {
                if (addon instanceof CompatGregtechAddons.Hatch gh) {
                    hatches.add(gh);
                } else if (addon != null && addon.getCategory() == CoreCatalogAddon.Category.HATCH_BUS) {
                    var stats = CompatGregtechHatches.Hatches.extractStatsFromMachineDef(null, addon.getItemIcon());
                    if (stats != null) {
                        hatches.add(new CompatGregtechAddons.Hatch(
                            addon.getId(), addon.getName(), addon.getDescription(), addon.getItemIcon(),
                            stats.hatchType(), stats.tier(), stats.slotCapacity(), stats.tankCapacityMB(), stats.isME()
                        ));
                    } else {
                        hatches.add(new CompatGregtechAddons.Hatch(
                            addon.getId(), addon.getName(), addon.getDescription(), addon.getItemIcon()
                        ));
                    }
                }
            }
            return hatches;
        }

        /** Counts a hatch the player added, and lowers how many standard hatches are still needed. */
        private void applyCustomHatch(CompatGregtechAddons.Hatch h) {
            if (h.getItemIcon() != null) {
                customHatchCounts.put(h.getItemIcon(), customHatchCounts.getOrDefault(h.getItemIcon(), 0) + 1);
                customHatchNames.put(h.getItemIcon(), h.getName());
            }

            int cap = h.getSlotCapacity();
            switch (h.getHatchType()) {
                case ITEM_INPUT -> {
                    hasCustomItemIn = true;
                    neededItemIn = Math.max(0, neededItemIn - cap);
                }
                case ITEM_OUTPUT -> {
                    hasCustomItemOut = true;
                    neededItemOut = Math.max(0, neededItemOut - cap);
                }
                case FLUID_INPUT -> {
                    hasCustomFluidIn = true;
                    neededFluidIn = Math.max(0, neededFluidIn - cap);
                }
                case FLUID_OUTPUT -> {
                    hasCustomFluidOut = true;
                    neededFluidOut = Math.max(0, neededFluidOut - cap);
                }
                case DUAL_INPUT -> {
                    hasCustomItemIn = true;
                    hasCustomFluidIn = true;
                    neededItemIn = Math.max(0, neededItemIn - cap);
                    neededFluidIn = Math.max(0, neededFluidIn - cap);
                }
                case DUAL_OUTPUT -> {
                    hasCustomItemOut = true;
                    hasCustomFluidOut = true;
                    neededItemOut = Math.max(0, neededItemOut - cap);
                    neededFluidOut = Math.max(0, neededFluidOut - cap);
                }
                case ME_PATTERN_PROVIDER -> {
                    hasCustomItemIn = true;
                    hasCustomFluidIn = true;
                    neededItemIn = 0;
                    neededFluidIn = 0;
                }
                default -> {}
            }
        }

        /** Adds one slot of the structure, swapped for what the player equipped where that applies. */
        void placeStructurePart(CoreCatalogParts.StructurePart part) {
            String path = part.itemId() != null ? part.itemId().getPath().toLowerCase(Locale.ROOT) : "";

            if (path.contains("parallel")) {
                if (equippedParallel != null && equippedParallel.getItemIcon() != null) {
                    handledParallel = true;
                    list.add(new CoreCatalogParts.StructurePart(equippedParallel.getItemIcon(), equippedParallel.getName(), part.amount(), CoreCatalogParts.Category.HATCH_BUS));
                }
            } else if (path.contains("data_access") || path.contains("computing_data") || path.contains("optical_data") || path.contains("object_holder")) {
                if (isDataAccessPartEquipped(node, part.itemId())) {
                    list.add(part);
                }
            } else if (path.contains("helix")) {
                if (!handledHelixes) {
                    handledHelixes = true;
                    appendHelixParts(list, equippedHelixes, part);
                }
            } else if (part.category() == CoreCatalogParts.Category.COIL || CompatGregtechHardware.Coils.isHeatingCoil(part.itemId())) {
                if (equippedCoil != null && equippedCoil.getItemIcon() != null && def.coilSlotCount() > 0) {
                    list.add(new CoreCatalogParts.StructurePart(equippedCoil.getItemIcon(), equippedCoil.getName(), part.amount(), CoreCatalogParts.Category.COIL));
                } else {
                    list.add(part);
                }
            } else if ((path.contains("energy") && path.contains("hatch")) || (path.contains("power") && path.contains("hatch")) || path.contains("laser_target") || path.contains("laser_source")) {
                handledEnergyHatch = true;
                placeEnergyHatch(part);
            } else if (path.contains("input_bus") || path.contains("import_bus") || path.contains("item_import")) {
                handledItemIn = true;
                appendInputBusPart(list, part, def, tier, isSteam, hasCustomItemIn, neededItemIn, itemInCount, tierMode);
            } else if (path.contains("output_bus") || path.contains("export_bus") || path.contains("item_export")) {
                handledItemOut = true;
                appendOutputBusPart(list, part, def, tier, isSteam, hasCustomItemOut, neededItemOut, itemOutCount, tierMode);
            } else if (path.contains("input_hatch") || path.contains("fluid_import")) {
                handledFluidIn = true;
                appendInputHatchPart(list, part, def, tier, isSteam, hasCustomFluidIn, neededFluidIn, fluidInCount, tierMode);
            } else if (path.contains("output_hatch") || path.contains("fluid_export")) {
                handledFluidOut = true;
                appendOutputHatchPart(list, part, def, tier, isSteam, hasCustomFluidOut, neededFluidOut, fluidOutCount, tierMode);
            } else if (path.contains("maintenance")) {
                handledMaint = true;
                if (!isSteam) {
                    appendMaintenancePart(list, equippedMaint, part);
                }
            } else if (path.contains("muffler")) {
                placeMuffler(part);
            } else {
                list.add(part);
            }
        }

        private void placeEnergyHatch(CoreCatalogParts.StructurePart part) {
            if (isSteam) {
                ensureSteamInputHatch(list);
            } else if (!equippedEnergyHatches.isEmpty()) {
                appendEquippedEnergyHatches(list, equippedEnergyHatches);
            } else {
                ResourceLocation ehId = resolveEnergyHatchId(tier, dualLowerTierEnergyHatches);
                int count = dualLowerTierEnergyHatches ? Math.max(2, part.amount() * 2) : part.amount();
                if (ehId != null) {
                    list.add(new CoreCatalogParts.StructurePart(ehId, resolveDisplayName(ehId, formatDisplayName(ehId)), count, CoreCatalogParts.Category.HATCH_BUS));
                } else {
                    list.add(part);
                }
            }
        }

        private void placeMuffler(CoreCatalogParts.StructurePart part) {
            if (equippedMuffler != null && equippedMuffler.getItemIcon() != null) {
                list.add(new CoreCatalogParts.StructurePart(equippedMuffler.getItemIcon(), equippedMuffler.getName(), part.amount(), CoreCatalogParts.Category.HATCH_BUS));
                return;
            }
            ResourceLocation mId = resolveMufflerHatchId(tier);
            if (mId != null) {
                list.add(new CoreCatalogParts.StructurePart(mId, resolveDisplayName(mId, formatDisplayName(mId)), part.amount(), CoreCatalogParts.Category.HATCH_BUS));
            } else {
                list.add(part);
            }
        }

        void addCustomHatches() {
            for (var entry : customHatchCounts.entrySet()) {
                list.add(new CoreCatalogParts.StructurePart(entry.getKey(), customHatchNames.get(entry.getKey()), entry.getValue(), CoreCatalogParts.Category.HATCH_BUS));
            }
        }

        /** Helixes and parallel hatches the player equipped that the structure has no slot for. */
        void addLeftoverHelixesAndParallel() {
            if (!handledHelixes && equippedHelixes != null && !equippedHelixes.isEmpty()) {
                for (var entry : equippedHelixes.entrySet()) {
                    if (entry.getValue() > 0) {
                        list.add(new CoreCatalogParts.StructurePart(entry.getKey().getId(), entry.getKey().getEnglishName(), entry.getValue(), CoreCatalogParts.Category.COIL));
                    }
                }
            }
            if (!handledParallel && equippedParallel != null && equippedParallel.getItemIcon() != null) {
                list.add(new CoreCatalogParts.StructurePart(equippedParallel.getItemIcon(), equippedParallel.getName(), 1, CoreCatalogParts.Category.HATCH_BUS));
            }
        }

        /** Adds the hatches and buses the recipe needs that the structure did not list. */
        void addMissingParts(int baseHatchCount) {
            if (!handledEnergyHatch) {
                addMissingEnergyHatch(baseHatchCount);
            }
            if (!handledItemIn && neededItemIn > 0 && !hasCustomItemIn) {
                addMissingBus(neededItemIn, isSteam || def.supportsAbility("STEAM_IMPORT_ITEMS"), STEAM_INPUT_BUS_ID, true);
            }
            if (!handledItemOut && neededItemOut > 0 && !hasCustomItemOut) {
                addMissingBus(neededItemOut, isSteam || def.supportsAbility("STEAM_EXPORT_ITEMS"), STEAM_OUTPUT_BUS_ID, false);
            }
            if (!handledFluidIn && neededFluidIn > 0 && !hasCustomFluidIn) {
                boolean isSteamHatch = isSteam || def.supportsAbility("STEAM_IMPORT_FLUIDS") || def.supportsAbility("STEAM");
                addMissingFluidHatch(neededFluidIn, isSteamHatch, true);
            }
            if (!handledFluidOut && neededFluidOut > 0 && !hasCustomFluidOut) {
                addMissingFluidHatch(neededFluidOut, isSteam || def.supportsAbility("STEAM_EXPORT_FLUIDS"), false);
            }
            if (!handledMaint && !isSteam) {
                addMissingMaintenance(baseHatchCount);
            }
        }

        private void addMissingEnergyHatch(int baseHatchCount) {
            if (isSteam) {
                ensureSteamInputHatch(list);
            } else if (!equippedEnergyHatches.isEmpty()) {
                appendEquippedEnergyHatches(list, equippedEnergyHatches);
            } else if (baseHatchCount == 0 && !node.isGenerator() && node.getEnergyType() != CoreModelTypes.Energy.NONE && node.getEnergyType() != CoreModelTypes.Energy.KINETIC_SU) {
                ResourceLocation ehId = resolveEnergyHatchId(tier, dualLowerTierEnergyHatches);
                if (ehId != null) {
                    list.add(new CoreCatalogParts.StructurePart(ehId, resolveDisplayName(ehId, formatDisplayName(ehId)), dualLowerTierEnergyHatches ? 2 : 1, CoreCatalogParts.Category.HATCH_BUS));
                }
            }
        }

        private void addMissingBus(int needed, boolean isSteamBus, ResourceLocation steamBusId, boolean input) {
            CoreModelTypes.Voltage busTier = isSteamBus ? null : determineBusTier(tier, needed, tierMode);
            int slotsPerBus = isSteamBus ? 4 : CompatGregtechHatches.Hatches.getBusSlotCount(busTier);
            int neededBuses = (int) Math.ceil((double) needed / (double) Math.max(1, slotsPerBus));
            ResourceLocation busId = isSteamBus ? steamBusId : (input ? resolveInputBusId(busTier) : resolveOutputBusId(busTier));
            if (busId != null && neededBuses > 0) {
                list.add(new CoreCatalogParts.StructurePart(busId, resolveDisplayName(busId, formatDisplayName(busId)), neededBuses, CoreCatalogParts.Category.HATCH_BUS));
            }
        }

        private void addMissingFluidHatch(int needed, boolean isSteamHatch, boolean input) {
            CoreModelTypes.Voltage hatchTier = isSteamHatch ? null : determineHatchTier(tier, tierMode);
            ResourceLocation hatchId = isSteamHatch ? STEAM_INPUT_HATCH_ID : (input ? resolveInputHatchId(hatchTier) : resolveOutputHatchId(hatchTier));
            if (hatchId != null) {
                list.add(new CoreCatalogParts.StructurePart(hatchId, resolveDisplayName(hatchId, formatDisplayName(hatchId)), needed, CoreCatalogParts.Category.HATCH_BUS));
            }
        }

        private void addMissingMaintenance(int baseHatchCount) {
            if (equippedMaint != null && equippedMaint.getItemIcon() != null) {
                list.add(new CoreCatalogParts.StructurePart(equippedMaint.getItemIcon(), equippedMaint.getName(), 1, CoreCatalogParts.Category.HATCH_BUS));
            } else if (baseHatchCount == 0 && node.getEnergyType() != CoreModelTypes.Energy.NONE) {
                ResourceLocation defMaint = ResourceLocation.tryParse("gtceu:maintenance_hatch");
                if (defMaint != null) {
                    list.add(new CoreCatalogParts.StructurePart(defMaint, resolveDisplayName(defMaint, "Maintenance Hatch"), 1, CoreCatalogParts.Category.HATCH_BUS));
                }
            }
        }
    }

    private static boolean isDataAccessPartEquipped(CoreModelNode node, ResourceLocation itemId) {
        if (itemId == null) return false;
        for (CoreCatalogAddon addon : node.getAddons()) {
            if (addon != null && itemId.equals(addon.getItemIcon())) {
                return true;
            }
        }
        return false;
    }

    private static void appendHelixParts(List<CoreCatalogParts.StructurePart> list, Map<CoreModelTypes.ThreadingHelix, Integer> equippedHelixes, CoreCatalogParts.StructurePart part) {
        if (equippedHelixes == null || equippedHelixes.isEmpty()) {
            list.add(part);
            return;
        }
        int totalEquipped = 0;
        for (var entry : equippedHelixes.entrySet()) {
            if (entry.getValue() > 0) {
                totalEquipped += entry.getValue();
                list.add(new CoreCatalogParts.StructurePart(
                    entry.getKey().getId(),
                    entry.getKey().getEnglishName(),
                    entry.getValue(),
                    CoreCatalogParts.Category.COIL
                ));
            }
        }
        if (totalEquipped < part.amount()) {
            list.add(new CoreCatalogParts.StructurePart(part.itemId(), part.displayName(), part.amount() - totalEquipped, CoreCatalogParts.Category.COIL));
        }
    }

    private static void appendEquippedEnergyHatches(List<CoreCatalogParts.StructurePart> list, List<CoreCatalogAddon> equippedEnergyHatches) {
        Map<ResourceLocation, Integer> counts = new LinkedHashMap<>();
        Map<ResourceLocation, String> names = new LinkedHashMap<>();
        for (CoreCatalogAddon h : equippedEnergyHatches) {
            if (h.getItemIcon() != null) {
                counts.put(h.getItemIcon(), counts.getOrDefault(h.getItemIcon(), 0) + 1);
                names.put(h.getItemIcon(), h.getName());
            }
        }
        for (var entry : counts.entrySet()) {
            list.add(new CoreCatalogParts.StructurePart(
                entry.getKey(),
                names.get(entry.getKey()),
                entry.getValue(),
                CoreCatalogParts.Category.HATCH_BUS
            ));
        }
    }

    private static void appendInputBusPart(List<CoreCatalogParts.StructurePart> list, CoreCatalogParts.StructurePart part, CoreCatalogParts.StructureDef def, CoreModelTypes.Voltage machineTier, boolean isSteam, boolean hasCustomItemIn, int neededItemIn, int itemInCount, CoreCatalogParts.HatchTierMode tierMode) {
        boolean isSteamBus = isSteam || isSteamBusId(part.itemId()) || def.supportsAbility("STEAM_IMPORT_ITEMS");
        int targetItemCount = hasCustomItemIn ? neededItemIn : itemInCount;
        CoreModelTypes.Voltage busTier = isSteamBus ? null : determineBusTier(machineTier, targetItemCount, tierMode);
        int slotsPerBus = isSteamBus ? 4 : CompatGregtechHatches.Hatches.getBusSlotCount(busTier);
        if (hasCustomItemIn) {
            int neededBuses = (int) Math.ceil((double) neededItemIn / (double) Math.max(1, slotsPerBus));
            if (neededBuses > 0) {
                ResourceLocation busId = isSteamBus ? resolveSteamInputBusId(part.itemId()) : resolveInputBusId(busTier);
                ResourceLocation targetId = busId != null ? busId : part.itemId();
                list.add(new CoreCatalogParts.StructurePart(targetId, resolveDisplayName(targetId, formatDisplayName(targetId)), neededBuses, CoreCatalogParts.Category.HATCH_BUS));
            }
            return;
        }
        int baseRequiredBuses = (int) Math.ceil((double) itemInCount / (double) Math.max(1, slotsPerBus));
        int count = itemInCount > 0 ? baseRequiredBuses : part.amount();
        ResourceLocation busId = isSteamBus ? resolveSteamInputBusId(part.itemId()) : resolveInputBusId(busTier);
        ResourceLocation targetId = busId != null ? busId : part.itemId();
        String name = busId != null ? resolveDisplayName(busId, formatDisplayName(busId)) : part.displayName();
        list.add(new CoreCatalogParts.StructurePart(targetId, name, count, CoreCatalogParts.Category.HATCH_BUS));
    }

    private static void appendOutputBusPart(List<CoreCatalogParts.StructurePart> list, CoreCatalogParts.StructurePart part, CoreCatalogParts.StructureDef def, CoreModelTypes.Voltage machineTier, boolean isSteam, boolean hasCustomItemOut, int neededItemOut, int itemOutCount, CoreCatalogParts.HatchTierMode tierMode) {
        boolean isSteamBus = isSteam || isSteamBusId(part.itemId()) || def.supportsAbility("STEAM_EXPORT_ITEMS");
        int targetItemCount = hasCustomItemOut ? neededItemOut : itemOutCount;
        CoreModelTypes.Voltage busTier = isSteamBus ? null : determineBusTier(machineTier, targetItemCount, tierMode);
        int slotsPerBus = isSteamBus ? 4 : CompatGregtechHatches.Hatches.getBusSlotCount(busTier);
        if (hasCustomItemOut) {
            int neededBuses = (int) Math.ceil((double) neededItemOut / (double) Math.max(1, slotsPerBus));
            if (neededBuses > 0) {
                ResourceLocation busId = isSteamBus ? resolveSteamOutputBusId(part.itemId()) : resolveOutputBusId(busTier);
                ResourceLocation targetId = busId != null ? busId : part.itemId();
                list.add(new CoreCatalogParts.StructurePart(targetId, resolveDisplayName(targetId, formatDisplayName(targetId)), neededBuses, CoreCatalogParts.Category.HATCH_BUS));
            }
            return;
        }
        int baseRequiredBuses = (int) Math.ceil((double) itemOutCount / (double) Math.max(1, slotsPerBus));
        int count = itemOutCount > 0 ? baseRequiredBuses : part.amount();
        ResourceLocation busId = isSteamBus ? resolveSteamOutputBusId(part.itemId()) : resolveOutputBusId(busTier);
        ResourceLocation targetId = busId != null ? busId : part.itemId();
        String name = busId != null ? resolveDisplayName(busId, formatDisplayName(busId)) : part.displayName();
        list.add(new CoreCatalogParts.StructurePart(targetId, name, count, CoreCatalogParts.Category.HATCH_BUS));
    }

    private static void appendInputHatchPart(List<CoreCatalogParts.StructurePart> list, CoreCatalogParts.StructurePart part, CoreCatalogParts.StructureDef def, CoreModelTypes.Voltage machineTier, boolean isSteam, boolean hasCustomFluidIn, int neededFluidIn, int fluidInCount, CoreCatalogParts.HatchTierMode tierMode) {
        boolean isSteamHatch = isSteam || isSteamInputHatchId(part.itemId()) || def.supportsAbility("STEAM_IMPORT_FLUIDS") || def.supportsAbility("STEAM");
        CoreModelTypes.Voltage hatchTier = isSteamHatch ? null : determineHatchTier(machineTier, tierMode);
        if (hasCustomFluidIn) {
            if (neededFluidIn > 0) {
                ResourceLocation hatchId = isSteamHatch ? resolveSteamInputHatchId(part.itemId()) : resolveInputHatchId(hatchTier);
                ResourceLocation targetId = hatchId != null ? hatchId : part.itemId();
                list.add(new CoreCatalogParts.StructurePart(targetId, resolveDisplayName(targetId, formatDisplayName(targetId)), neededFluidIn, CoreCatalogParts.Category.HATCH_BUS));
            }
            return;
        }
        int count = Math.max(part.amount(), fluidInCount);
        ResourceLocation hatchId = isSteamHatch ? resolveSteamInputHatchId(part.itemId()) : resolveInputHatchId(hatchTier);
        ResourceLocation targetId = hatchId != null ? hatchId : part.itemId();
        String name = hatchId != null ? resolveDisplayName(hatchId, formatDisplayName(hatchId)) : part.displayName();
        list.add(new CoreCatalogParts.StructurePart(targetId, name, count, CoreCatalogParts.Category.HATCH_BUS));
    }

    private static void appendOutputHatchPart(List<CoreCatalogParts.StructurePart> list, CoreCatalogParts.StructurePart part, CoreCatalogParts.StructureDef def, CoreModelTypes.Voltage machineTier, boolean isSteam, boolean hasCustomFluidOut, int neededFluidOut, int fluidOutCount, CoreCatalogParts.HatchTierMode tierMode) {
        boolean isSteamHatch = isSteam || def.supportsAbility("STEAM_EXPORT_FLUIDS");
        CoreModelTypes.Voltage hatchTier = isSteamHatch ? null : determineHatchTier(machineTier, tierMode);
        if (hasCustomFluidOut) {
            if (neededFluidOut > 0) {
                ResourceLocation hatchId = isSteamHatch ? resolveSteamInputHatchId(part.itemId()) : resolveOutputHatchId(hatchTier);
                ResourceLocation targetId = hatchId != null ? hatchId : part.itemId();
                list.add(new CoreCatalogParts.StructurePart(targetId, resolveDisplayName(targetId, formatDisplayName(targetId)), neededFluidOut, CoreCatalogParts.Category.HATCH_BUS));
            }
            return;
        }
        int count = Math.max(part.amount(), fluidOutCount);
        ResourceLocation hatchId = isSteamHatch ? resolveSteamInputHatchId(part.itemId()) : resolveOutputHatchId(hatchTier);
        ResourceLocation targetId = hatchId != null ? hatchId : part.itemId();
        String name = hatchId != null ? resolveDisplayName(hatchId, formatDisplayName(hatchId)) : part.displayName();
        list.add(new CoreCatalogParts.StructurePart(targetId, name, count, CoreCatalogParts.Category.HATCH_BUS));
    }

    private static int findPrimaryCasingIndex(List<CoreCatalogParts.StructurePart> list, CoreCatalogParts.StructureDef def) {
        int maxCasingIdx = -1;
        int maxCasingAmount = 0;
        for (int i = 0; i < list.size(); i++) {
            CoreCatalogParts.StructurePart p = list.get(i);
            if (p == null || p.category() != CoreCatalogParts.Category.CASING) continue;
            boolean isCandidate = def.isCandidateBlock(p.itemId()) || isReplaceableCasing(p.itemId());
            if (isCandidate && p.amount() > maxCasingAmount) {
                maxCasingAmount = p.amount();
                maxCasingIdx = i;
            }
        }
        return maxCasingIdx;
    }

    private static List<CoreCatalogParts.StructurePart> appendMCFModuleParts(CoreModelNode node, List<CoreCatalogParts.StructurePart> list, boolean dualLowerTierEnergyHatches) {
        List<CoreCatalogParts.StructurePart> result = new ArrayList<>(list);

        boolean hasMCFController = result.stream().anyMatch(p -> p != null && CompatGregtechCombustion.START_MCF.equals(p.itemId()));
        if (!hasMCFController) {
            result.add(0, new CoreCatalogParts.StructurePart(
                    CompatGregtechCombustion.START_MCF,
                    "Modular Combustion Frame",
                    1,
                    CoreCatalogParts.Category.CONTROLLER
            ));
        }

        double totalPower = CompatGregtechCombustion.computeMCFTotalPower(node);
        CompatGregtechCombustion.LaserHatchRecommendation rec = CompatGregtechCombustion.getLaserHatchRecommendation(totalPower);
        ResourceLocation laserId = ResourceLocation.tryParse("gtceu:" + rec.tier().getName().toLowerCase(Locale.ROOT) + "_laser_source_hatch");
        if (laserId != null) {
            result.add(new CoreCatalogParts.StructurePart(
                    laserId,
                    rec.tier().name() + " Laser Source Hatch",
                    1,
                    CoreCatalogParts.Category.HATCH_BUS
            ));
        }

        CompatGregtechMcf.SlotConfig config = CompatGregtechCombustion.getMCFConfiguration(node);
        for (CompatGregtechMcf.Slot slot : config.getActiveSlots()) {
            CompatGregtechMcf.ModuleType type = slot.getModuleType();
            if (type == null) continue;
            CoreCatalogParts.StructureDef moduleDef = CoreCatalogParts.Structures.getStructure(type.getMachineId());
            if (moduleDef != null) {
                appendModuleDefParts(result, moduleDef, type);
            } else {
                appendModuleFallbackParts(result, type, slot.isOxidizerBoosted());
            }
        }

        return result;
    }

    private static void appendModuleDefParts(List<CoreCatalogParts.StructurePart> result, CoreCatalogParts.StructureDef moduleDef, CompatGregtechMcf.ModuleType type) {
        boolean hasController = false;
        for (CoreCatalogParts.StructurePart p : moduleDef.parts()) {
            if (p == null) continue;
            if (p.category() == CoreCatalogParts.Category.CONTROLLER || (moduleDef.controllerId() != null && moduleDef.controllerId().equals(p.itemId()))) {
                hasController = true;
            }
            result.add(p);
        }
        if (!hasController) {
            result.add(0, new CoreCatalogParts.StructurePart(
                    moduleDef.controllerId() != null ? moduleDef.controllerId() : type.getMachineId(),
                    moduleDef.controllerName() != null ? moduleDef.controllerName() : type.getDisplayName(),
                    1,
                    CoreCatalogParts.Category.CONTROLLER
            ));
        }
    }

    private static void appendModuleFallbackParts(List<CoreCatalogParts.StructurePart> result, CompatGregtechMcf.ModuleType type, boolean oxidizerBoosted) {
        result.add(new CoreCatalogParts.StructurePart(
                type.getMachineId(),
                type.getDisplayName() + " Controller",
                1,
                CoreCatalogParts.Category.CONTROLLER
        ));
        ResourceLocation inputHatch = resolveInputHatchId(type.getTier());
        if (inputHatch == null) return;

        String hatchName = resolveDisplayName(inputHatch, formatDisplayName(inputHatch));
        result.add(new CoreCatalogParts.StructurePart(inputHatch, hatchName, 2, CoreCatalogParts.Category.HATCH_BUS));
        if (oxidizerBoosted) {
            result.add(new CoreCatalogParts.StructurePart(inputHatch, hatchName, 1, CoreCatalogParts.Category.HATCH_BUS));
        }
    }

    public static ResourceLocation resolveEnergyHatchId(CoreModelTypes.Voltage tier, boolean dualLowerTier) {
        CoreModelTypes.Voltage target = tier != null ? tier : CoreModelTypes.Voltage.LV;
        if (dualLowerTier && target.ordinal() > 0) {
            target = CoreModelTypes.Voltage.getByIndex(target.ordinal() - 1);
        }
        String prefix = target.getName().toLowerCase(Locale.ROOT);
        return ResourceLocation.tryParse("gtceu:" + prefix + "_energy_input_hatch");
    }

    public static ResourceLocation resolveInputBusId(CoreModelTypes.Voltage tier) {
        CoreModelTypes.Voltage target = tier != null ? tier : CoreModelTypes.Voltage.LV;
        String prefix = target.getName().toLowerCase(Locale.ROOT);
        return ResourceLocation.tryParse("gtceu:" + prefix + "_input_bus");
    }

    public static ResourceLocation resolveOutputBusId(CoreModelTypes.Voltage tier) {
        CoreModelTypes.Voltage target = tier != null ? tier : CoreModelTypes.Voltage.LV;
        String prefix = target.getName().toLowerCase(Locale.ROOT);
        return ResourceLocation.tryParse("gtceu:" + prefix + "_output_bus");
    }

    public static ResourceLocation resolveInputHatchId(CoreModelTypes.Voltage tier) {
        CoreModelTypes.Voltage target = tier != null ? tier : CoreModelTypes.Voltage.LV;
        String prefix = target.getName().toLowerCase(Locale.ROOT);
        return ResourceLocation.tryParse("gtceu:" + prefix + "_input_hatch");
    }

    public static ResourceLocation resolveOutputHatchId(CoreModelTypes.Voltage tier) {
        CoreModelTypes.Voltage target = tier != null ? tier : CoreModelTypes.Voltage.LV;
        String prefix = target.getName().toLowerCase(Locale.ROOT);
        return ResourceLocation.tryParse("gtceu:" + prefix + "_output_hatch");
    }

    public static ResourceLocation resolveMufflerHatchId(CoreModelTypes.Voltage tier) {
        CoreModelTypes.Voltage target = (tier == null || tier.ordinal() < CoreModelTypes.Voltage.LV.ordinal()) ? CoreModelTypes.Voltage.LV : tier;
        String prefix = target.getName().toLowerCase(Locale.ROOT);
        return ResourceLocation.tryParse("gtceu:" + prefix + "_muffler_hatch");
    }

    public static ResourceLocation resolveSteamInputHatchId(ResourceLocation fallback) {
        if (fallback != null && isSteamInputHatchId(fallback)) {
            return fallback;
        }
        return STEAM_INPUT_HATCH_ID;
    }

    public static ResourceLocation resolveSteamInputBusId(ResourceLocation fallback) {
        if (fallback != null && STEAM_INPUT_BUS_ID.equals(fallback)) {
            return fallback;
        }
        return STEAM_INPUT_BUS_ID;
    }

    public static ResourceLocation resolveSteamOutputBusId(ResourceLocation fallback) {
        if (fallback != null && STEAM_OUTPUT_BUS_ID.equals(fallback)) {
            return fallback;
        }
        return STEAM_OUTPUT_BUS_ID;
    }

    public static boolean isReplaceableCasing(ResourceLocation itemId) {
        if (itemId == null) return false;
        String path = itemId.getPath().toLowerCase(Locale.ROOT);
        if (path.contains("pipe") || path.contains("frame") || path.contains("glass")
                || path.contains("gearbox") || path.contains("firebox") || path.contains("coil")
                || path.contains("filter") || path.contains("grate") || path.contains("muffler")
                || path.contains("rotor") || path.contains("turbine")) {
            return false;
        }
        return path.contains("casing") || path.contains("wall") || path.contains("plating") || path.contains("hull");
    }

    private static String resolveDisplayName(ResourceLocation id, String fallback) {
        if (id == null) return fallback;
        return com.gtceu.calcboard.CoreCatalogParts.Names.resolve(id, fallback);
    }

    private static String formatDisplayName(ResourceLocation id) {
        if (id == null) return "";
        return com.gtceu.calcboard.CoreCatalogParts.Structures.formatMachineName(id.getPath());
    }
}


