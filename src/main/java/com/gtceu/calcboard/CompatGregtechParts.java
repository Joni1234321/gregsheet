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

    private static boolean hasSteamInputHatch(List<ApiCatalogParts.StructurePart> parts) {
        if (parts == null) return false;
        for (ApiCatalogParts.StructurePart p : parts) {
            if (p != null && isSteamInputHatchId(p.itemId())) {
                return true;
            }
        }
        return false;
    }

    private static void ensureSteamInputHatch(List<ApiCatalogParts.StructurePart> list) {
        if (!hasSteamInputHatch(list)) {
            list.add(new ApiCatalogParts.StructurePart(
                STEAM_INPUT_HATCH_ID,
                resolveDisplayName(STEAM_INPUT_HATCH_ID, "Steam Input Hatch"),
                1,
                ApiCatalogParts.Category.HATCH_BUS
            ));
        }
    }

    private static void appendMaintenancePart(List<ApiCatalogParts.StructurePart> list, ApiCatalogAddon equippedMaint, ApiCatalogParts.StructurePart part) {
        if (equippedMaint != null && equippedMaint.getItemIcon() != null) {
            list.add(new ApiCatalogParts.StructurePart(
                equippedMaint.getItemIcon(),
                equippedMaint.getName(),
                part.amount(),
                ApiCatalogParts.Category.HATCH_BUS
            ));
            return;
        }
        ResourceLocation defMaint = ResourceLocation.tryParse("gtceu:maintenance_hatch");
        list.add(new ApiCatalogParts.StructurePart(
            defMaint != null ? defMaint : part.itemId(),
            resolveDisplayName(defMaint != null ? defMaint : part.itemId(), "Maintenance Hatch"),
            part.amount(),
            ApiCatalogParts.Category.HATCH_BUS
        ));
    }

    public static boolean isSteamMachine(ApiModelNode node, ApiCatalogParts.StructureDef def) {
        if (node == null) return false;
        if (node.getSteamMode() != null && node.getSteamMode().isSteam()) return true;
        if (ApiCatalogMultiblocks.isSteamMultiblock(node)) return true;
        ResourceLocation icon = node.getMachineIcon();
        if (icon != null && ApiCatalogMultiblocks.isSteamMultiblock(icon)) return true;
        if (node.getMultiblockWorkstation() != null && ApiCatalogMultiblocks.isSteamMultiblock(node.getMultiblockWorkstation())) return true;
        if (def != null && isSteamStructureDef(def)) return true;
        return false;
    }

    private static boolean isSteamStructureDef(ApiCatalogParts.StructureDef def) {
        if (def == null) return false;
        if (ApiCatalogMultiblocks.isSteamMultiblock(def.controllerId())) return true;
        if (def.supportsAbility("STEAM")
                || def.supportsAbility("STEAM_IMPORT_ITEMS")
                || def.supportsAbility("STEAM_EXPORT_ITEMS")
                || def.supportsAbility("STEAM_IMPORT_FLUIDS")
                || def.supportsAbility("STEAM_EXPORT_FLUIDS")) {
            return true;
        }
        for (ApiCatalogParts.StructurePart part : def.parts()) {
            if (part != null && part.itemId() != null) {
                if (isSteamInputHatchId(part.itemId()) || isSteamBusId(part.itemId())) {
                    return true;
                }
            }
        }
        return false;
    }

    public static List<ApiCatalogParts.StructurePart> resolveGTMultiblockParts(ApiModelNode node, boolean dualLowerTierEnergyHatches) {
        return resolveGTMultiblockParts(node, dualLowerTierEnergyHatches, ApiCatalogParts.HatchTierMode.MATCH_MACHINE);
    }

    public static List<ApiCatalogParts.StructurePart> resolveGTMultiblockParts(ApiModelNode node, boolean dualLowerTierEnergyHatches, ApiCatalogParts.HatchTierMode tierMode) {
        if (node == null) return List.of();

        ResourceLocation machineId = node.getMachineIcon();
        if (machineId == null && !node.getAvailableWorkstations().isEmpty()) {
            machineId = node.getAvailableWorkstations().get(0);
        }
        if (machineId == null) return List.of();

        int reqFluidIn = (int) node.getInputs().stream().filter(ApiModelRecipe.Stack::isFluid).count();
        int reqItemIn = (int) node.getInputs().stream().filter(ApiModelRecipe.Stack::isItem).count();
        int reqFluidOut = (int) node.getOutputs().stream().filter(ApiModelRecipe.Stack::isFluid).count();
        int reqItemOut = (int) node.getOutputs().stream().filter(ApiModelRecipe.Stack::isItem).count();

        boolean isDT = com.gtceu.calcboard.CompatGregtechAddons.Compatibility.DISTILLATION_TOWER_ID.equals(machineId);
        int[] adjustedReqs = computeAdjustedHatchRequirements(node, isDT, reqFluidOut, reqItemOut, reqFluidIn, reqItemIn);
        reqFluidOut = adjustedReqs[0];
        reqItemOut = adjustedReqs[1];
        reqFluidIn = adjustedReqs[2];
        reqItemIn = adjustedReqs[3];

        ApiCatalogParts.StructureDef def = ApiCatalogParts.Structures.getMatchingStructure(machineId, reqFluidOut, reqItemOut, reqFluidIn, reqItemIn);
        if (def == null) {
            def = findMatchingStructureFromWorkstations(node.getAvailableWorkstations(), reqFluidOut, reqItemOut, reqFluidIn, reqItemIn);
        }

        List<ApiCatalogParts.StructurePart> list = resolveMachineParts(node, def, dualLowerTierEnergyHatches, tierMode);
        if (CompatGregtechCombustion.isModularCombustionFrame(node)) {
            list = appendMCFModuleParts(node, list, dualLowerTierEnergyHatches);
        }
        return list;
    }

    public static ApiModelTypes.Voltage determineBusTier(ApiModelTypes.Voltage machineTier, int itemCount, ApiCatalogParts.HatchTierMode tierMode) {
        if (tierMode == null || tierMode == ApiCatalogParts.HatchTierMode.MATCH_MACHINE) {
            return machineTier != null ? machineTier : ApiModelTypes.Voltage.LV;
        }
        return switch (tierMode) {
            case FORCE_LV -> ApiModelTypes.Voltage.LV;
            case FORCE_MV -> ApiModelTypes.Voltage.MV;
            case FORCE_HV -> ApiModelTypes.Voltage.HV;
            case AUTO_MINIMUM -> {
                if (itemCount <= 4) yield ApiModelTypes.Voltage.LV;
                if (itemCount <= 9) yield ApiModelTypes.Voltage.MV;
                yield ApiModelTypes.Voltage.HV;
            }
            case MATCH_MACHINE -> machineTier != null ? machineTier : ApiModelTypes.Voltage.LV;
        };
    }

    public static ApiModelTypes.Voltage determineHatchTier(ApiModelTypes.Voltage machineTier, ApiCatalogParts.HatchTierMode tierMode) {
        if (tierMode == null || tierMode == ApiCatalogParts.HatchTierMode.MATCH_MACHINE) {
            return machineTier != null ? machineTier : ApiModelTypes.Voltage.LV;
        }
        return switch (tierMode) {
            case FORCE_LV, AUTO_MINIMUM -> ApiModelTypes.Voltage.LV;
            case FORCE_MV -> ApiModelTypes.Voltage.MV;
            case FORCE_HV -> ApiModelTypes.Voltage.HV;
            case MATCH_MACHINE -> machineTier != null ? machineTier : ApiModelTypes.Voltage.LV;
        };
    }

    private static int[] computeAdjustedHatchRequirements(ApiModelNode node, boolean isDT, int fluidOut, int itemOut, int fluidIn, int itemIn) {
        int rFluidOut = fluidOut;
        int rItemOut = itemOut;
        int rFluidIn = fluidIn;
        int rItemIn = itemIn;

        for (ApiCatalogAddon addon : node.getAddons()) {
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

    private static ApiCatalogParts.StructureDef findMatchingStructureFromWorkstations(List<ResourceLocation> workstations, int fluidOut, int itemOut, int fluidIn, int itemIn) {
        if (workstations == null) return null;
        for (ResourceLocation ws : workstations) {
            if (ws == null) continue;
            ApiCatalogParts.StructureDef def = ApiCatalogParts.Structures.getMatchingStructure(ws, fluidOut, itemOut, fluidIn, itemIn);
            if (def != null) return def;
        }
        return null;
    }

    private static List<ApiCatalogParts.StructurePart> resolveMachineParts(ApiModelNode node, ApiCatalogParts.StructureDef def, boolean dualLowerTierEnergyHatches, ApiCatalogParts.HatchTierMode tierMode) {
        ApiModelTypes.Voltage tier = node.getTargetTier() != null ? node.getTargetTier() : ApiModelTypes.Voltage.LV;
        boolean isSteam = isSteamMachine(node, def);
        if (def == null) {
            return resolvePartsWithoutStructure(node, tier, isSteam, dualLowerTierEnergyHatches);
        }

        PartsBuild build = new PartsBuild(node, def, tier, isSteam, dualLowerTierEnergyHatches, tierMode);
        for (ApiCatalogParts.StructurePart part : def.parts()) {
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
    private static List<ApiCatalogParts.StructurePart> resolvePartsWithoutStructure(ApiModelNode node, ApiModelTypes.Voltage tier, boolean isSteam, boolean dualLowerTierEnergyHatches) {
        List<ApiCatalogParts.StructurePart> list = new ArrayList<>();
        ResourceLocation machineId = node.getMachineIcon();
        ApiMods.Adapter adapter = ApiMods.getAdapterForNode(node);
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
            String controllerName = resolveDisplayName(machineId, com.gtceu.calcboard.ApiCatalogParts.Structures.formatMachineName(machineId.getPath()));
            list.add(new ApiCatalogParts.StructurePart(machineId, controllerName, 1, ApiCatalogParts.Category.CONTROLLER));
        }
        if (isSteam) {
            list.add(new ApiCatalogParts.StructurePart(
                STEAM_INPUT_HATCH_ID,
                resolveDisplayName(STEAM_INPUT_HATCH_ID, "Steam Input Hatch"),
                1,
                ApiCatalogParts.Category.HATCH_BUS
            ));
        } else if (node.getEnergyType() == ApiModelTypes.Energy.ELECTRIC_EU) {
            ResourceLocation ehId = resolveEnergyHatchId(tier, dualLowerTierEnergyHatches);
            if (ehId != null) {
                list.add(new ApiCatalogParts.StructurePart(ehId, resolveDisplayName(ehId, formatDisplayName(ehId)), dualLowerTierEnergyHatches ? 2 : 1, ApiCatalogParts.Category.HATCH_BUS));
            }
        }
        for (ApiCatalogAddon addon : node.getAddons()) {
            if (addon != null && addon.getItemIcon() != null) {
                list.add(new ApiCatalogParts.StructurePart(addon.getItemIcon(), addon.getName(), 1, ApiCatalogParts.Category.HATCH_BUS));
            }
        }
        return list;
    }

    private static int countHatches(List<ApiCatalogParts.StructurePart> parts) {
        int count = 0;
        for (ApiCatalogParts.StructurePart p : parts) {
            if (p != null && p.category() == ApiCatalogParts.Category.HATCH_BUS) {
                count += p.amount();
            }
        }
        return count;
    }

    /** Takes casings away for each hatch added beyond the structure's own, or adds them back for each one fewer. */
    private static void adjustPrimaryCasing(List<ApiCatalogParts.StructurePart> list, ApiCatalogParts.StructureDef def, int baseHatchCount) {
        int extraHatches = countHatches(list) - baseHatchCount;
        if (extraHatches == 0) return;
        int maxCasingIdx = findPrimaryCasingIndex(list, def);
        if (maxCasingIdx < 0) return;
        ApiCatalogParts.StructurePart primaryCasing = list.get(maxCasingIdx);
        int adjustedAmount = Math.max(0, primaryCasing.amount() - extraHatches);
        if (adjustedAmount > 0) {
            list.set(maxCasingIdx, new ApiCatalogParts.StructurePart(
                primaryCasing.itemId(),
                primaryCasing.displayName(),
                adjustedAmount,
                ApiCatalogParts.Category.CASING
            ));
        } else {
            list.remove(maxCasingIdx);
        }
    }

    /** The parts list for one machine with a known structure, built in steps. */
    private static final class PartsBuild {
        final List<ApiCatalogParts.StructurePart> list = new ArrayList<>();
        private final ApiModelNode node;
        private final ApiCatalogParts.StructureDef def;
        private final ApiModelTypes.Voltage tier;
        private final boolean isSteam;
        private final boolean dualLowerTierEnergyHatches;
        private final ApiCatalogParts.HatchTierMode tierMode;

        private final int fluidInCount;
        private final int fluidOutCount;
        private final int itemInCount;
        private final int itemOutCount;

        private ApiCatalogAddon equippedCoil;
        private ApiCatalogAddon equippedMaint;
        private ApiCatalogAddon equippedMuffler;
        private ApiCatalogAddon equippedParallel;
        private final List<ApiCatalogAddon> equippedEnergyHatches = new ArrayList<>();
        private Map<com.gtceu.calcboard.ApiModelTypes.ThreadingHelix, Integer> equippedHelixes;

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

        PartsBuild(ApiModelNode node, ApiCatalogParts.StructureDef def, ApiModelTypes.Voltage tier, boolean isSteam, boolean dualLowerTierEnergyHatches, ApiCatalogParts.HatchTierMode tierMode) {
            this.node = node;
            this.def = def;
            this.tier = tier;
            this.isSteam = isSteam;
            this.dualLowerTierEnergyHatches = dualLowerTierEnergyHatches;
            this.tierMode = tierMode;
            this.fluidInCount = (int) node.getInputs().stream().filter(ApiModelRecipe.Stack::isFluid).count();
            this.fluidOutCount = (int) node.getOutputs().stream().filter(ApiModelRecipe.Stack::isFluid).count();
            this.itemInCount = (int) node.getInputs().stream().filter(ApiModelRecipe.Stack::isItem).count();
            this.itemOutCount = (int) node.getOutputs().stream().filter(ApiModelRecipe.Stack::isItem).count();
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
            for (ApiCatalogAddon addon : node.getAddons()) {
                if (addon == null) continue;
                if (addon.getCategory() == ApiCatalogAddon.Category.COIL && equippedCoil == null) {
                    equippedCoil = addon;
                }
                if (addon.getCategory() == ApiCatalogAddon.Category.MAINTENANCE) {
                    if (addon.getId() != null && addon.getId().toLowerCase(Locale.ROOT).contains("muffler")) {
                        equippedMuffler = addon;
                    } else if (equippedMaint == null) {
                        equippedMaint = addon;
                    }
                }
                if (addon.getCategory() == ApiCatalogAddon.Category.ENERGY_HATCH) {
                    equippedEnergyHatches.add(addon);
                }
                if (addon.getCategory() == ApiCatalogAddon.Category.PARALLEL && equippedParallel == null) {
                    equippedParallel = addon;
                }
            }
            if (node.hasThreading() && CompatStart.Threading.getThreadingConfig(node).getTotalHelixCount() > 0) {
                equippedHelixes = CompatStart.Threading.getThreadingConfig(node).getHelixCounts();
            }
        }

        private List<CompatGregtechAddons.Hatch> collectCustomHatches() {
            List<CompatGregtechAddons.Hatch> hatches = new ArrayList<>();
            for (ApiCatalogAddon addon : node.getAddons()) {
                if (addon instanceof CompatGregtechAddons.Hatch gh) {
                    hatches.add(gh);
                } else if (addon != null && addon.getCategory() == ApiCatalogAddon.Category.HATCH_BUS) {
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
        void placeStructurePart(ApiCatalogParts.StructurePart part) {
            String path = part.itemId() != null ? part.itemId().getPath().toLowerCase(Locale.ROOT) : "";

            if (path.contains("parallel")) {
                if (equippedParallel != null && equippedParallel.getItemIcon() != null) {
                    handledParallel = true;
                    list.add(new ApiCatalogParts.StructurePart(equippedParallel.getItemIcon(), equippedParallel.getName(), part.amount(), ApiCatalogParts.Category.HATCH_BUS));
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
            } else if (part.category() == ApiCatalogParts.Category.COIL || CompatGregtechHardware.Coils.isHeatingCoil(part.itemId())) {
                if (equippedCoil != null && equippedCoil.getItemIcon() != null && def.coilSlotCount() > 0) {
                    list.add(new ApiCatalogParts.StructurePart(equippedCoil.getItemIcon(), equippedCoil.getName(), part.amount(), ApiCatalogParts.Category.COIL));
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

        private void placeEnergyHatch(ApiCatalogParts.StructurePart part) {
            if (isSteam) {
                ensureSteamInputHatch(list);
            } else if (!equippedEnergyHatches.isEmpty()) {
                appendEquippedEnergyHatches(list, equippedEnergyHatches);
            } else {
                ResourceLocation ehId = resolveEnergyHatchId(tier, dualLowerTierEnergyHatches);
                int count = dualLowerTierEnergyHatches ? Math.max(2, part.amount() * 2) : part.amount();
                if (ehId != null) {
                    list.add(new ApiCatalogParts.StructurePart(ehId, resolveDisplayName(ehId, formatDisplayName(ehId)), count, ApiCatalogParts.Category.HATCH_BUS));
                } else {
                    list.add(part);
                }
            }
        }

        private void placeMuffler(ApiCatalogParts.StructurePart part) {
            if (equippedMuffler != null && equippedMuffler.getItemIcon() != null) {
                list.add(new ApiCatalogParts.StructurePart(equippedMuffler.getItemIcon(), equippedMuffler.getName(), part.amount(), ApiCatalogParts.Category.HATCH_BUS));
                return;
            }
            ResourceLocation mId = resolveMufflerHatchId(tier);
            if (mId != null) {
                list.add(new ApiCatalogParts.StructurePart(mId, resolveDisplayName(mId, formatDisplayName(mId)), part.amount(), ApiCatalogParts.Category.HATCH_BUS));
            } else {
                list.add(part);
            }
        }

        void addCustomHatches() {
            for (var entry : customHatchCounts.entrySet()) {
                list.add(new ApiCatalogParts.StructurePart(entry.getKey(), customHatchNames.get(entry.getKey()), entry.getValue(), ApiCatalogParts.Category.HATCH_BUS));
            }
        }

        /** Helixes and parallel hatches the player equipped that the structure has no slot for. */
        void addLeftoverHelixesAndParallel() {
            if (!handledHelixes && equippedHelixes != null && !equippedHelixes.isEmpty()) {
                for (var entry : equippedHelixes.entrySet()) {
                    if (entry.getValue() > 0) {
                        list.add(new ApiCatalogParts.StructurePart(entry.getKey().getId(), entry.getKey().getEnglishName(), entry.getValue(), ApiCatalogParts.Category.COIL));
                    }
                }
            }
            if (!handledParallel && equippedParallel != null && equippedParallel.getItemIcon() != null) {
                list.add(new ApiCatalogParts.StructurePart(equippedParallel.getItemIcon(), equippedParallel.getName(), 1, ApiCatalogParts.Category.HATCH_BUS));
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
            } else if (baseHatchCount == 0 && !node.isGenerator() && node.getEnergyType() != ApiModelTypes.Energy.NONE && node.getEnergyType() != ApiModelTypes.Energy.KINETIC_SU) {
                ResourceLocation ehId = resolveEnergyHatchId(tier, dualLowerTierEnergyHatches);
                if (ehId != null) {
                    list.add(new ApiCatalogParts.StructurePart(ehId, resolveDisplayName(ehId, formatDisplayName(ehId)), dualLowerTierEnergyHatches ? 2 : 1, ApiCatalogParts.Category.HATCH_BUS));
                }
            }
        }

        private void addMissingBus(int needed, boolean isSteamBus, ResourceLocation steamBusId, boolean input) {
            ApiModelTypes.Voltage busTier = isSteamBus ? null : determineBusTier(tier, needed, tierMode);
            int slotsPerBus = isSteamBus ? 4 : CompatGregtechHatches.Hatches.getBusSlotCount(busTier);
            int neededBuses = (int) Math.ceil((double) needed / (double) Math.max(1, slotsPerBus));
            ResourceLocation busId = isSteamBus ? steamBusId : (input ? resolveInputBusId(busTier) : resolveOutputBusId(busTier));
            if (busId != null && neededBuses > 0) {
                list.add(new ApiCatalogParts.StructurePart(busId, resolveDisplayName(busId, formatDisplayName(busId)), neededBuses, ApiCatalogParts.Category.HATCH_BUS));
            }
        }

        private void addMissingFluidHatch(int needed, boolean isSteamHatch, boolean input) {
            ApiModelTypes.Voltage hatchTier = isSteamHatch ? null : determineHatchTier(tier, tierMode);
            ResourceLocation hatchId = isSteamHatch ? STEAM_INPUT_HATCH_ID : (input ? resolveInputHatchId(hatchTier) : resolveOutputHatchId(hatchTier));
            if (hatchId != null) {
                list.add(new ApiCatalogParts.StructurePart(hatchId, resolveDisplayName(hatchId, formatDisplayName(hatchId)), needed, ApiCatalogParts.Category.HATCH_BUS));
            }
        }

        private void addMissingMaintenance(int baseHatchCount) {
            if (equippedMaint != null && equippedMaint.getItemIcon() != null) {
                list.add(new ApiCatalogParts.StructurePart(equippedMaint.getItemIcon(), equippedMaint.getName(), 1, ApiCatalogParts.Category.HATCH_BUS));
            } else if (baseHatchCount == 0 && node.getEnergyType() != ApiModelTypes.Energy.NONE) {
                ResourceLocation defMaint = ResourceLocation.tryParse("gtceu:maintenance_hatch");
                if (defMaint != null) {
                    list.add(new ApiCatalogParts.StructurePart(defMaint, resolveDisplayName(defMaint, "Maintenance Hatch"), 1, ApiCatalogParts.Category.HATCH_BUS));
                }
            }
        }
    }

    private static boolean isDataAccessPartEquipped(ApiModelNode node, ResourceLocation itemId) {
        if (itemId == null) return false;
        for (ApiCatalogAddon addon : node.getAddons()) {
            if (addon != null && itemId.equals(addon.getItemIcon())) {
                return true;
            }
        }
        return false;
    }

    private static void appendHelixParts(List<ApiCatalogParts.StructurePart> list, Map<ApiModelTypes.ThreadingHelix, Integer> equippedHelixes, ApiCatalogParts.StructurePart part) {
        if (equippedHelixes == null || equippedHelixes.isEmpty()) {
            list.add(part);
            return;
        }
        int totalEquipped = 0;
        for (var entry : equippedHelixes.entrySet()) {
            if (entry.getValue() > 0) {
                totalEquipped += entry.getValue();
                list.add(new ApiCatalogParts.StructurePart(
                    entry.getKey().getId(),
                    entry.getKey().getEnglishName(),
                    entry.getValue(),
                    ApiCatalogParts.Category.COIL
                ));
            }
        }
        if (totalEquipped < part.amount()) {
            list.add(new ApiCatalogParts.StructurePart(part.itemId(), part.displayName(), part.amount() - totalEquipped, ApiCatalogParts.Category.COIL));
        }
    }

    private static void appendEquippedEnergyHatches(List<ApiCatalogParts.StructurePart> list, List<ApiCatalogAddon> equippedEnergyHatches) {
        Map<ResourceLocation, Integer> counts = new LinkedHashMap<>();
        Map<ResourceLocation, String> names = new LinkedHashMap<>();
        for (ApiCatalogAddon h : equippedEnergyHatches) {
            if (h.getItemIcon() != null) {
                counts.put(h.getItemIcon(), counts.getOrDefault(h.getItemIcon(), 0) + 1);
                names.put(h.getItemIcon(), h.getName());
            }
        }
        for (var entry : counts.entrySet()) {
            list.add(new ApiCatalogParts.StructurePart(
                entry.getKey(),
                names.get(entry.getKey()),
                entry.getValue(),
                ApiCatalogParts.Category.HATCH_BUS
            ));
        }
    }

    private static void appendInputBusPart(List<ApiCatalogParts.StructurePart> list, ApiCatalogParts.StructurePart part, ApiCatalogParts.StructureDef def, ApiModelTypes.Voltage machineTier, boolean isSteam, boolean hasCustomItemIn, int neededItemIn, int itemInCount, ApiCatalogParts.HatchTierMode tierMode) {
        boolean isSteamBus = isSteam || isSteamBusId(part.itemId()) || def.supportsAbility("STEAM_IMPORT_ITEMS");
        int targetItemCount = hasCustomItemIn ? neededItemIn : itemInCount;
        ApiModelTypes.Voltage busTier = isSteamBus ? null : determineBusTier(machineTier, targetItemCount, tierMode);
        int slotsPerBus = isSteamBus ? 4 : CompatGregtechHatches.Hatches.getBusSlotCount(busTier);
        if (hasCustomItemIn) {
            int neededBuses = (int) Math.ceil((double) neededItemIn / (double) Math.max(1, slotsPerBus));
            if (neededBuses > 0) {
                ResourceLocation busId = isSteamBus ? resolveSteamInputBusId(part.itemId()) : resolveInputBusId(busTier);
                ResourceLocation targetId = busId != null ? busId : part.itemId();
                list.add(new ApiCatalogParts.StructurePart(targetId, resolveDisplayName(targetId, formatDisplayName(targetId)), neededBuses, ApiCatalogParts.Category.HATCH_BUS));
            }
            return;
        }
        int baseRequiredBuses = (int) Math.ceil((double) itemInCount / (double) Math.max(1, slotsPerBus));
        int count = itemInCount > 0 ? baseRequiredBuses : part.amount();
        ResourceLocation busId = isSteamBus ? resolveSteamInputBusId(part.itemId()) : resolveInputBusId(busTier);
        ResourceLocation targetId = busId != null ? busId : part.itemId();
        String name = busId != null ? resolveDisplayName(busId, formatDisplayName(busId)) : part.displayName();
        list.add(new ApiCatalogParts.StructurePart(targetId, name, count, ApiCatalogParts.Category.HATCH_BUS));
    }

    private static void appendOutputBusPart(List<ApiCatalogParts.StructurePart> list, ApiCatalogParts.StructurePart part, ApiCatalogParts.StructureDef def, ApiModelTypes.Voltage machineTier, boolean isSteam, boolean hasCustomItemOut, int neededItemOut, int itemOutCount, ApiCatalogParts.HatchTierMode tierMode) {
        boolean isSteamBus = isSteam || isSteamBusId(part.itemId()) || def.supportsAbility("STEAM_EXPORT_ITEMS");
        int targetItemCount = hasCustomItemOut ? neededItemOut : itemOutCount;
        ApiModelTypes.Voltage busTier = isSteamBus ? null : determineBusTier(machineTier, targetItemCount, tierMode);
        int slotsPerBus = isSteamBus ? 4 : CompatGregtechHatches.Hatches.getBusSlotCount(busTier);
        if (hasCustomItemOut) {
            int neededBuses = (int) Math.ceil((double) neededItemOut / (double) Math.max(1, slotsPerBus));
            if (neededBuses > 0) {
                ResourceLocation busId = isSteamBus ? resolveSteamOutputBusId(part.itemId()) : resolveOutputBusId(busTier);
                ResourceLocation targetId = busId != null ? busId : part.itemId();
                list.add(new ApiCatalogParts.StructurePart(targetId, resolveDisplayName(targetId, formatDisplayName(targetId)), neededBuses, ApiCatalogParts.Category.HATCH_BUS));
            }
            return;
        }
        int baseRequiredBuses = (int) Math.ceil((double) itemOutCount / (double) Math.max(1, slotsPerBus));
        int count = itemOutCount > 0 ? baseRequiredBuses : part.amount();
        ResourceLocation busId = isSteamBus ? resolveSteamOutputBusId(part.itemId()) : resolveOutputBusId(busTier);
        ResourceLocation targetId = busId != null ? busId : part.itemId();
        String name = busId != null ? resolveDisplayName(busId, formatDisplayName(busId)) : part.displayName();
        list.add(new ApiCatalogParts.StructurePart(targetId, name, count, ApiCatalogParts.Category.HATCH_BUS));
    }

    private static void appendInputHatchPart(List<ApiCatalogParts.StructurePart> list, ApiCatalogParts.StructurePart part, ApiCatalogParts.StructureDef def, ApiModelTypes.Voltage machineTier, boolean isSteam, boolean hasCustomFluidIn, int neededFluidIn, int fluidInCount, ApiCatalogParts.HatchTierMode tierMode) {
        boolean isSteamHatch = isSteam || isSteamInputHatchId(part.itemId()) || def.supportsAbility("STEAM_IMPORT_FLUIDS") || def.supportsAbility("STEAM");
        ApiModelTypes.Voltage hatchTier = isSteamHatch ? null : determineHatchTier(machineTier, tierMode);
        if (hasCustomFluidIn) {
            if (neededFluidIn > 0) {
                ResourceLocation hatchId = isSteamHatch ? resolveSteamInputHatchId(part.itemId()) : resolveInputHatchId(hatchTier);
                ResourceLocation targetId = hatchId != null ? hatchId : part.itemId();
                list.add(new ApiCatalogParts.StructurePart(targetId, resolveDisplayName(targetId, formatDisplayName(targetId)), neededFluidIn, ApiCatalogParts.Category.HATCH_BUS));
            }
            return;
        }
        int count = Math.max(part.amount(), fluidInCount);
        ResourceLocation hatchId = isSteamHatch ? resolveSteamInputHatchId(part.itemId()) : resolveInputHatchId(hatchTier);
        ResourceLocation targetId = hatchId != null ? hatchId : part.itemId();
        String name = hatchId != null ? resolveDisplayName(hatchId, formatDisplayName(hatchId)) : part.displayName();
        list.add(new ApiCatalogParts.StructurePart(targetId, name, count, ApiCatalogParts.Category.HATCH_BUS));
    }

    private static void appendOutputHatchPart(List<ApiCatalogParts.StructurePart> list, ApiCatalogParts.StructurePart part, ApiCatalogParts.StructureDef def, ApiModelTypes.Voltage machineTier, boolean isSteam, boolean hasCustomFluidOut, int neededFluidOut, int fluidOutCount, ApiCatalogParts.HatchTierMode tierMode) {
        boolean isSteamHatch = isSteam || def.supportsAbility("STEAM_EXPORT_FLUIDS");
        ApiModelTypes.Voltage hatchTier = isSteamHatch ? null : determineHatchTier(machineTier, tierMode);
        if (hasCustomFluidOut) {
            if (neededFluidOut > 0) {
                ResourceLocation hatchId = isSteamHatch ? resolveSteamInputHatchId(part.itemId()) : resolveOutputHatchId(hatchTier);
                ResourceLocation targetId = hatchId != null ? hatchId : part.itemId();
                list.add(new ApiCatalogParts.StructurePart(targetId, resolveDisplayName(targetId, formatDisplayName(targetId)), neededFluidOut, ApiCatalogParts.Category.HATCH_BUS));
            }
            return;
        }
        int count = Math.max(part.amount(), fluidOutCount);
        ResourceLocation hatchId = isSteamHatch ? resolveSteamInputHatchId(part.itemId()) : resolveOutputHatchId(hatchTier);
        ResourceLocation targetId = hatchId != null ? hatchId : part.itemId();
        String name = hatchId != null ? resolveDisplayName(hatchId, formatDisplayName(hatchId)) : part.displayName();
        list.add(new ApiCatalogParts.StructurePart(targetId, name, count, ApiCatalogParts.Category.HATCH_BUS));
    }

    private static int findPrimaryCasingIndex(List<ApiCatalogParts.StructurePart> list, ApiCatalogParts.StructureDef def) {
        int maxCasingIdx = -1;
        int maxCasingAmount = 0;
        for (int i = 0; i < list.size(); i++) {
            ApiCatalogParts.StructurePart p = list.get(i);
            if (p == null || p.category() != ApiCatalogParts.Category.CASING) continue;
            boolean isCandidate = def.isCandidateBlock(p.itemId()) || isReplaceableCasing(p.itemId());
            if (isCandidate && p.amount() > maxCasingAmount) {
                maxCasingAmount = p.amount();
                maxCasingIdx = i;
            }
        }
        return maxCasingIdx;
    }

    private static List<ApiCatalogParts.StructurePart> appendMCFModuleParts(ApiModelNode node, List<ApiCatalogParts.StructurePart> list, boolean dualLowerTierEnergyHatches) {
        List<ApiCatalogParts.StructurePart> result = new ArrayList<>(list);

        boolean hasMCFController = result.stream().anyMatch(p -> p != null && CompatGregtechCombustion.START_MCF.equals(p.itemId()));
        if (!hasMCFController) {
            result.add(0, new ApiCatalogParts.StructurePart(
                    CompatGregtechCombustion.START_MCF,
                    "Modular Combustion Frame",
                    1,
                    ApiCatalogParts.Category.CONTROLLER
            ));
        }

        double totalPower = CompatGregtechCombustion.computeMCFTotalPower(node);
        CompatGregtechCombustion.LaserHatchRecommendation rec = CompatGregtechCombustion.getLaserHatchRecommendation(totalPower);
        ResourceLocation laserId = ResourceLocation.tryParse("gtceu:" + rec.tier().getName().toLowerCase(Locale.ROOT) + "_laser_source_hatch");
        if (laserId != null) {
            result.add(new ApiCatalogParts.StructurePart(
                    laserId,
                    rec.tier().name() + " Laser Source Hatch",
                    1,
                    ApiCatalogParts.Category.HATCH_BUS
            ));
        }

        CompatGregtechMcf.SlotConfig config = CompatGregtechCombustion.getMCFConfiguration(node);
        for (CompatGregtechMcf.Slot slot : config.getActiveSlots()) {
            CompatGregtechMcf.ModuleType type = slot.getModuleType();
            if (type == null) continue;
            ApiCatalogParts.StructureDef moduleDef = ApiCatalogParts.Structures.getStructure(type.getMachineId());
            if (moduleDef != null) {
                appendModuleDefParts(result, moduleDef, type);
            } else {
                appendModuleFallbackParts(result, type, slot.isOxidizerBoosted());
            }
        }

        return result;
    }

    private static void appendModuleDefParts(List<ApiCatalogParts.StructurePart> result, ApiCatalogParts.StructureDef moduleDef, CompatGregtechMcf.ModuleType type) {
        boolean hasController = false;
        for (ApiCatalogParts.StructurePart p : moduleDef.parts()) {
            if (p == null) continue;
            if (p.category() == ApiCatalogParts.Category.CONTROLLER || (moduleDef.controllerId() != null && moduleDef.controllerId().equals(p.itemId()))) {
                hasController = true;
            }
            result.add(p);
        }
        if (!hasController) {
            result.add(0, new ApiCatalogParts.StructurePart(
                    moduleDef.controllerId() != null ? moduleDef.controllerId() : type.getMachineId(),
                    moduleDef.controllerName() != null ? moduleDef.controllerName() : type.getDisplayName(),
                    1,
                    ApiCatalogParts.Category.CONTROLLER
            ));
        }
    }

    private static void appendModuleFallbackParts(List<ApiCatalogParts.StructurePart> result, CompatGregtechMcf.ModuleType type, boolean oxidizerBoosted) {
        result.add(new ApiCatalogParts.StructurePart(
                type.getMachineId(),
                type.getDisplayName() + " Controller",
                1,
                ApiCatalogParts.Category.CONTROLLER
        ));
        ResourceLocation inputHatch = resolveInputHatchId(type.getTier());
        if (inputHatch == null) return;

        String hatchName = resolveDisplayName(inputHatch, formatDisplayName(inputHatch));
        result.add(new ApiCatalogParts.StructurePart(inputHatch, hatchName, 2, ApiCatalogParts.Category.HATCH_BUS));
        if (oxidizerBoosted) {
            result.add(new ApiCatalogParts.StructurePart(inputHatch, hatchName, 1, ApiCatalogParts.Category.HATCH_BUS));
        }
    }

    public static ResourceLocation resolveEnergyHatchId(ApiModelTypes.Voltage tier, boolean dualLowerTier) {
        ApiModelTypes.Voltage target = tier != null ? tier : ApiModelTypes.Voltage.LV;
        if (dualLowerTier && target.ordinal() > 0) {
            target = ApiModelTypes.Voltage.getByIndex(target.ordinal() - 1);
        }
        String prefix = target.getName().toLowerCase(Locale.ROOT);
        return ResourceLocation.tryParse("gtceu:" + prefix + "_energy_input_hatch");
    }

    public static ResourceLocation resolveInputBusId(ApiModelTypes.Voltage tier) {
        ApiModelTypes.Voltage target = tier != null ? tier : ApiModelTypes.Voltage.LV;
        String prefix = target.getName().toLowerCase(Locale.ROOT);
        return ResourceLocation.tryParse("gtceu:" + prefix + "_input_bus");
    }

    public static ResourceLocation resolveOutputBusId(ApiModelTypes.Voltage tier) {
        ApiModelTypes.Voltage target = tier != null ? tier : ApiModelTypes.Voltage.LV;
        String prefix = target.getName().toLowerCase(Locale.ROOT);
        return ResourceLocation.tryParse("gtceu:" + prefix + "_output_bus");
    }

    public static ResourceLocation resolveInputHatchId(ApiModelTypes.Voltage tier) {
        ApiModelTypes.Voltage target = tier != null ? tier : ApiModelTypes.Voltage.LV;
        String prefix = target.getName().toLowerCase(Locale.ROOT);
        return ResourceLocation.tryParse("gtceu:" + prefix + "_input_hatch");
    }

    public static ResourceLocation resolveOutputHatchId(ApiModelTypes.Voltage tier) {
        ApiModelTypes.Voltage target = tier != null ? tier : ApiModelTypes.Voltage.LV;
        String prefix = target.getName().toLowerCase(Locale.ROOT);
        return ResourceLocation.tryParse("gtceu:" + prefix + "_output_hatch");
    }

    public static ResourceLocation resolveMufflerHatchId(ApiModelTypes.Voltage tier) {
        ApiModelTypes.Voltage target = (tier == null || tier.ordinal() < ApiModelTypes.Voltage.LV.ordinal()) ? ApiModelTypes.Voltage.LV : tier;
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
        return com.gtceu.calcboard.ApiCatalogParts.Names.resolve(id, fallback);
    }

    private static String formatDisplayName(ResourceLocation id) {
        if (id == null) return "";
        return com.gtceu.calcboard.ApiCatalogParts.Structures.formatMachineName(id.getPath());
    }
}


