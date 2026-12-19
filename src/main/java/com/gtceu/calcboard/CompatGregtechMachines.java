package com.gtceu.calcboard;

import com.gtceu.calcboard.CoreModelTypes.Voltage;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public final class CompatGregtechMachines {
    private CompatGregtechMachines() {}

    private static boolean isSteamMode(CoreModelNode node) {
        return node.getSteamMode() != null && node.getSteamMode().isSteam();
    }

    private static void addUnique(List<ResourceLocation> list, ResourceLocation id) {
        if (id != null && !list.contains(id)) list.add(id);
    }

    /**
     * Validates GTCEu operational constraints (reflector tiers, turbine fluid deficits, hatch slot capacities, fusion energy tiers).
     */
    public static final class Validator {

        private Validator() {}

        // Slot kinds, in the order their deficit warnings are shown.
        private static final int ITEM_OUT = 0, ITEM_IN = 1, FLUID_OUT = 2, FLUID_IN = 3;
        private static final String[] SLOT_DEFICIT_KEYS = {"item_slot_deficit", "item_input_slot_deficit", "fluid_slot_deficit", "fluid_input_slot_deficit"};

        public static boolean validateNode(CoreModelNode node, CoreModelGraph graph, List<Component> warnings) {
            if (node == null) return true;
            boolean valid = true;
            if (CompatGregtechCombustion.isCombustionEngine(node) && (node.getParallel() != 1 || node.getCustomParallel() != 0)) {
                node.setParallel(1);
                node.setCustomParallel(0);
            }

            int req = node.getProperties().get(CompatGregtech.Properties.REQUIRED_REFLECTOR_TIER);
            int inst = node.getInstalledReflectorTier();
            if (req > 0 && inst < req) {
                addWarning(warnings, Component.translatable("gui.gtcalcboard.reflector_required_warning", req, inst > 0 ? ("T" + inst) : Component.translatable("gui.gtcalcboard.none_plain")));
                valid = false;
            }

            if (!validateRequiredTemperature(node, warnings)) valid = false;

            if (CompatGregtechAddons.Compatibility.requiresEnergyHatch(node)) {
                if (!validateRequiredEnergyOrDynamoHatch(node, warnings)) valid = false;
            } else if (!node.isMultiblock() && !node.isGenerator() && !node.isModule()
                    && node.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_EU && !isSteamMode(node)) {
                Voltage curTier = node.getTargetTier();
                Voltage reqTier = getRequiredRecipeTier(node);
                if (curTier != null && reqTier != null && curTier.ordinal() < reqTier.ordinal()) {
                    addWarning(warnings, Component.translatable("gui.gtcalcboard.node_warning.voltage_tier_deficit", reqTier.getName(), curTier.getName()));
                    valid = false;
                }
            }

            if (!validateTurbineFlow(node, graph, warnings)) valid = false;

            // Hatches and buses the player equipped must offer enough slots for the recipe.
            int[] equipped = new int[4];
            boolean[] custom = new boolean[4];
            long maxOutputTankCapacityMB = 0;
            for (CoreCatalogAddon addon : node.getAddons()) {
                if (!(addon instanceof CompatGregtechAddons.Hatch h)) continue;
                int cap = h.getSlotCapacity();
                long tankPerSlot = h.getTankCapacityMB() / Math.max(1, cap);
                switch (h.getHatchType()) {
                    case ITEM_INPUT -> equip(equipped, custom, cap, ITEM_IN);
                    case ITEM_OUTPUT -> equip(equipped, custom, cap, ITEM_OUT);
                    case FLUID_INPUT -> equip(equipped, custom, cap, FLUID_IN);
                    case FLUID_OUTPUT -> {
                        equip(equipped, custom, cap, FLUID_OUT);
                        maxOutputTankCapacityMB = Math.max(maxOutputTankCapacityMB, tankPerSlot);
                    }
                    case DUAL_INPUT -> equip(equipped, custom, cap, ITEM_IN, FLUID_IN);
                    case DUAL_OUTPUT -> {
                        equip(equipped, custom, cap, ITEM_OUT, FLUID_OUT);
                        maxOutputTankCapacityMB = Math.max(maxOutputTankCapacityMB, tankPerSlot);
                    }
                    case ME_PATTERN_PROVIDER -> equip(equipped, custom, 36, ITEM_IN, FLUID_IN);
                    default -> {}
                }
            }

            int[] required = new int[4];
            for (int i = 0; i < node.getOutputs().size(); i++) {
                CoreModelRecipe.Stack out = node.getOutputs().get(i);
                if (out.isItem() && node.getEffectiveOutputChance(i) > 0.0) required[ITEM_OUT]++;
            }
            required[ITEM_IN] = (int) node.getInputs().stream().filter(CoreModelRecipe.Stack::isItem).count();
            for (int i = 0; i < node.getOutputs().size(); i++) {
                CoreModelRecipe.Stack out = node.getOutputs().get(i);
                if (out.isFluid() && node.getEffectiveOutputChance(i) > 0.0) required[FLUID_OUT]++;
            }
            required[FLUID_IN] = (int) node.getInputs().stream().filter(CoreModelRecipe.Stack::isFluid).count();
            for (int kind = 0; kind < 4; kind++) {
                if (custom[kind] && required[kind] > equipped[kind]) {
                    addWarning(warnings, Component.translatable("gui.gtcalcboard.node_warning." + SLOT_DEFICIT_KEYS[kind], required[kind], equipped[kind]));
                    valid = false;
                }
            }

            if (custom[FLUID_OUT] && maxOutputTankCapacityMB > 0 && !validateTankCapacityOverflow(node, maxOutputTankCapacityMB, warnings)) valid = false;
            if (!validateDistillationTower(node, warnings)) valid = false;
            if (!validateFusionEnergyHatches(node, warnings)) valid = false;
            return valid;
        }

        private static void equip(int[] equipped, boolean[] custom, int cap, int... kinds) {
            for (int kind : kinds) {
                custom[kind] = true;
                equipped[kind] += cap;
            }
        }

        private static boolean validateTurbineFlow(CoreModelNode node, CoreModelGraph graph, List<Component> warnings) {
            if (graph == null || !CompatGregtechTurbines.isTurbine(node)) return true;
            boolean valid = true;
            for (int inIdx = 0; inIdx < node.getInputs().size(); inIdx++) {
                CoreSolver.PortFlowStats stats = graph.getInputPortStats(node, inIdx);
                if (stats != null && stats.isConnected() && stats.isNominalDeficit()) {
                    CoreModelRecipe.Stack inStack = node.getInputs().get(inIdx);
                    addWarning(warnings, Component.translatable("gui.gtcalcboard.turbine_flow_deficit_warning",
                            inStack != null ? inStack.getDisplayName() : "Fluid", (int) Math.round(stats.getPercent())));
                    valid = false;
                }
            }
            return valid;
        }

        private static boolean validateTankCapacityOverflow(CoreModelNode node, long maxOutputTankCapacityMB, List<Component> warnings) {
            boolean valid = true;
            for (CoreModelRecipe.Stack out : node.getOutputs()) {
                if (out == null || !out.isFluid()) continue;
                double batchMB = out.getAmount() * node.getTotalParallel();
                if (batchMB > maxOutputTankCapacityMB) {
                    addWarning(warnings, Component.translatable("gui.gtcalcboard.node_warning.tank_capacity_overflow",
                            out.getDisplayName(), (int) Math.round(batchMB), maxOutputTankCapacityMB));
                    valid = false;
                }
            }
            return valid;
        }

        /** A distillation tower takes one single-slot output hatch per layer, so no multi-fluid hatches and no more hatches than outputs. */
        private static boolean validateDistillationTower(CoreModelNode node, List<Component> warnings) {
            if (!CompatGregtechAddons.Compatibility.isDistillationTower(node)) return true;
            boolean valid = true;
            int reqFluidOutDT = (int) node.getOutputs().stream().filter(CoreModelRecipe.Stack::isFluid).count();
            int installedFluidOutHatches = 0;
            for (CoreCatalogAddon addon : node.getAddons()) {
                if (!(addon instanceof CompatGregtechAddons.Hatch h)) continue;
                if (h.getHatchType() != CompatGregtechAddons.Hatch.HatchType.FLUID_OUTPUT && h.getHatchType() != CompatGregtechAddons.Hatch.HatchType.DUAL_OUTPUT) continue;
                if (h.getSlotCapacity() > 1) {
                    addWarning(warnings, Component.translatable("gui.gtcalcboard.node_warning.dt_multi_fluid_unsupported", h.getName()));
                    valid = false;
                }
                installedFluidOutHatches++;
            }
            if (installedFluidOutHatches > reqFluidOutDT && reqFluidOutDT > 0) {
                addWarning(warnings, Component.translatable("gui.gtcalcboard.node_warning.dt_excess_output_hatches", installedFluidOutHatches, reqFluidOutDT));
                valid = false;
            }
            return valid;
        }

        private static boolean validateFusionEnergyHatches(CoreModelNode node, List<Component> warnings) {
            if (!node.isFusion()) return true;
            boolean valid = true;
            for (CoreCatalogAddon addon : node.getAddons()) {
                if (addon instanceof CompatGregtechAddons.EnergyHatch eh && eh.getTier() != node.getTargetTier()) {
                    addWarning(warnings, Component.translatable("gui.gtcalcboard.node_warning.fusion_energy_hatch_tier_mismatch",
                            node.getTargetTier().getName(), eh.getTier().getName()));
                    valid = false;
                }
            }
            return valid;
        }

        private static void addWarning(List<Component> warnings, Component warning) {
            if (warnings != null) warnings.add(warning);
        }

        private static boolean validateRequiredEnergyOrDynamoHatch(CoreModelNode node, List<Component> warnings) {
            if (!CompatGregtechAddons.Compatibility.hasEnergyHatch(node)) {
                addWarning(warnings, Component.translatable("gui.gtcalcboard.node_warning.energy_hatch_missing"));
                return false;
            }
            if (node.isGenerator() && isGeneratorDynamoCapacitySufficient(node)) return true;
            Voltage hatchTier = CompatGregtechAddons.Compatibility.getPrimaryEnergyHatchTier(node);
            Voltage reqTier = getRequiredRecipeTier(node);
            if (node.isGenerator()) {
                addWarning(warnings, Component.translatable("gui.gtcalcboard.node_warning.energy_hatch_tier_deficit",
                        reqTier != null ? reqTier.getName() : "?", hatchTier != null ? hatchTier.getName() : "?"));
                return false;
            }
            if (hatchTier != null && reqTier != null && hatchTier.ordinal() < reqTier.ordinal()) {
                addWarning(warnings, Component.translatable("gui.gtcalcboard.node_warning.energy_hatch_tier_deficit", reqTier.getName(), hatchTier.getName()));
                return false;
            }
            return true;
        }

        private static boolean isGeneratorDynamoCapacitySufficient(CoreModelNode node) {
            if (!node.isMultiblock() || !CompatGregtechAddons.Compatibility.requiresEnergyHatch(node)) return true;
            if (!CompatGregtechAddons.Compatibility.hasEnergyHatch(node)) return false;
            long reqOutEUt = (long) Math.ceil(node.getBaseEUt() * node.getCombinedEutMultiplier());
            return CompatGregtechHatches.EnergyCalculator.getMaxEUtCapacity(node) >= reqOutEUt;
        }

        private static Voltage getRequiredRecipeTier(CoreModelNode node) {
            Voltage req = node.getRecipeTier();
            if (req == null && node.getBaseEUt() > 0) req = Voltage.getTierForVoltage((long) Math.ceil(node.getBaseEUt()));
            return req;
        }

        private static boolean validateRequiredTemperature(CoreModelNode node, List<Component> warnings) {
            int reqTemp = node.getProperties().get(CompatGregtech.Properties.EBF_TEMPERATURE);
            if (reqTemp <= 0) reqTemp = node.getRecipeTemperature();
            if (reqTemp <= 0) return true;
            boolean hellForge = CompatStarTech.HellForge.isHellForge(node);
            int curTemp = hellForge ? CompatStarTech.HellForge.getOperatingTemperature(node) : CompatGregtechHardware.Coils.getInstalledCoilTemperature(node);
            if (curTemp >= reqTemp) return true;
            addWarning(warnings, Component.translatable(hellForge ? "gui.gtcalcboard.node_warning.hellforge_temp_deficit"
                    : "gui.gtcalcboard.node_warning.coil_temp_deficit", curTemp, reqTemp));
            return false;
        }
    }

    /**
     * Selects preferred multiblock workstations and controllers for recipes and nodes.
     */
    public static final class WorkstationSelector {

        private WorkstationSelector() {}

        public static ResourceLocation getPreferredMultiblockWorkstation(CoreModelNode node, List<ResourceLocation> availableWorkstations) {
            if (node == null || availableWorkstations == null || availableWorkstations.isEmpty()) return null;

            if (CompatGregtechHardware.Fusion.isFusion(node)) {
                ResourceLocation fusionWs = selectFusionWorkstation(node, availableWorkstations);
                if (fusionWs != null) return fusionWs;
            }

            // Preferences in order: named after the recipe category, a "large_" machine, a plain base machine, then any multiblock.
            ResourceLocation catId = node.getRecipeCategoryId();
            List<Predicate<ResourceLocation>> preferences = List.of(
                    ws -> catId != null && CoreCatalogMultiblocks.isMultiblock(ws) && ws.getPath().equalsIgnoreCase(catId.getPath()),
                    ws -> CoreCatalogMultiblocks.isMultiblock(ws) && lowerPath(ws).startsWith("large_"),
                    ws -> isBaseMultiblockWithoutUpgradeTraits(ws) && !isUpgradeVariantPrefix(lowerPath(ws)),
                    WorkstationSelector::isBaseMultiblockWithoutUpgradeTraits,
                    ws -> CoreCatalogMultiblocks.isMultiblock(ws) && !isUpgradeVariantPrefix(lowerPath(ws)) && !lowerPath(ws).startsWith("advanced_"),
                    CoreCatalogMultiblocks::isMultiblock);
            for (Predicate<ResourceLocation> preference : preferences) {
                for (ResourceLocation ws : availableWorkstations) {
                    if (preference.test(ws)) return ws;
                }
            }
            return null;
        }

        private static String lowerPath(ResourceLocation id) {
            return id.getPath().toLowerCase(Locale.ROOT);
        }

        private static boolean isBaseMultiblockWithoutUpgradeTraits(ResourceLocation ws) {
            return CoreCatalogMultiblocks.isMultiblock(ws)
                    && !CoreCatalogMultiblocks.supportsThroughputBoosting(ws)
                    && !CoreCatalogMultiblocks.supportsBulkProcessing(ws)
                    && !CoreCatalogMultiblocks.isThreadingMultiblock(ws);
        }

        private static boolean isUpgradeVariantPrefix(String path) {
            for (String prefix : new String[]{"mega_", "extreme_", "incomprehensible_", "yielding_", "super_", "supreme_", "nyinsane_", "true_", "ultimate_"}) {
                if (path.startsWith(prefix)) return true;
            }
            return false;
        }

        /** The fusion reactor of the recipe's minimum tier, else the lowest one above it. */
        private static ResourceLocation selectFusionWorkstation(CoreModelNode node, List<ResourceLocation> availableWorkstations) {
            Voltage minTier = CompatGregtechHardware.Fusion.getMinFusionVoltageTier(node);
            for (ResourceLocation ws : availableWorkstations) {
                if (ws != null && CompatGregtech.extractVoltageTierFromIcon(ws) == minTier) return ws;
            }
            ResourceLocation bestHigher = null;
            Voltage bestTier = null;
            for (ResourceLocation ws : availableWorkstations) {
                if (ws == null) continue;
                Voltage wsTier = CompatGregtech.extractVoltageTierFromIcon(ws);
                if (wsTier != null && wsTier.ordinal() >= minTier.ordinal() && (bestTier == null || wsTier.ordinal() < bestTier.ordinal())) {
                    bestTier = wsTier;
                    bestHigher = ws;
                }
            }
            return bestHigher;
        }
    }

    /**
     * Checks compatibility and structure support for muffler hatches and maintenance addons.
     */
    public static final class Muffler {

        private Muffler() {}

        private static final Map<ResourceLocation, Boolean> MUFFLER_SUPPORT_CACHE = new ConcurrentHashMap<>();
        private static final Set<String> MUFFLER_ADDON_IDS = Arrays.stream(Voltage.values())
                .map(tier -> "gtceu:" + tier.name().toLowerCase(Locale.ROOT) + "_muffler_hatch")
                .collect(Collectors.toCollection(() -> new java.util.HashSet<>(Set.of("gtceu:muffler_hatch"))));

        public static boolean isMufflerAddon(CoreCatalogAddon addon) {
            if (addon == null || addon.getId() == null) return false;
            return MUFFLER_ADDON_IDS.contains(addon.getId())
                    || (addon.getItemIcon() != null && CompatGregtechAddons.Crawler.isMufflerHatchItem(null, addon.getItemIcon()));
        }

        private static boolean supportsMuffler(CoreCatalogParts.StructureDef def, ResourceLocation mbId) {
            return MUFFLER_SUPPORT_CACHE.computeIfAbsent(mbId, k -> def.supportsAbility("MUFFLER") || def.parts().stream()
                    .anyMatch(p -> p != null && p.itemId() != null && CompatGregtechAddons.Crawler.isMufflerHatchItem(null, p.itemId())));
        }

        public static boolean isMaintenanceAddonCompatible(CoreModelNode node, CoreCatalogAddon addon) {
            if (!node.isMultiblock()) return false;
            ResourceLocation mbId = node.getMachineIcon() != null ? node.getMachineIcon() : node.getMultiblockWorkstation();
            if (mbId == null) return true;
            var def = CoreCatalogParts.Structures.getStructure(mbId);
            if (def == null) return true;
            if (isMufflerAddon(addon)) return supportsMuffler(def, mbId);
            return def.maintenanceSlotCount() > 0 || def.supportsAbility("MAINTENANCE");
        }
    }

    /**
     * Works out what a GTCEu machine can do from its class, recipe modifiers and definition,
     * not from block items or recipe viewer pages.
     */
    public static final class Analyzer {

        public record MachineCapabilities(
                ResourceLocation id,
                CompatGregtech.Archetype archetype,
                boolean isMultiblock,
                Voltage turbineTier,
                double turbineBaseEnergy,
                boolean supportsParallelHatch,
                boolean supportsBatchMode,
                boolean supportsThroughputBoosting,
                boolean supportsBulkProcessing,
                boolean supportsOverpressure,
                boolean supportsLaserHatch,
                double steamDrainRate,
                int defaultParallel,
                boolean hasNativePerfectOverclock
        ) {
            public boolean isTurbine() {
                return archetype == CompatGregtech.Archetype.TURBINE;
            }

            public boolean isCoilWorkable() {
                return archetype == CompatGregtech.Archetype.COIL_HEATED;
            }

            public boolean isSteam() {
                return archetype == CompatGregtech.Archetype.STEAM_MACHINE;
            }
        }

        private Analyzer() {}

        public static MachineCapabilities analyze(ResourceLocation id, Object def) {
            if (id == null || def == null) {
                return new MachineCapabilities(id, CompatGregtech.Archetype.STANDARD_PROCESSING, false, null, 0.0,
                        false, false, false, false, false, false, 0.0, 1, false);
            }

            Class<?> mCls = CompatGregtechReflection.getMachineClass(def);
            Set<String> abilities = CompatGregtechMultiblocks.Patterns.scanPattern(def).allowedAbilities();
            boolean isMb = CompatGregtechReflection.isMultiblockDefinition(def) || CompatGregtechReflection.isMultiblockClass(mCls) || !abilities.isEmpty();
            CompatGregtech.Archetype archetype = deductArchetype(id, def, mCls, abilities, isMb);

            Voltage turbineTier = null;
            double baseEnergy = 0.0;
            if (archetype == CompatGregtech.Archetype.TURBINE) {
                CompatGregtechReflection.TurbineSpecs specs = CompatGregtechReflection.deductTurbineSpecs(def);
                turbineTier = specs.tier();
                baseEnergy = specs.baseEnergy();
            }

            boolean isSteam = archetype == CompatGregtech.Archetype.STEAM_MACHINE;
            int innatePar = CompatGregtechReflection.getDefaultParallel(def);
            if (isSteam && innatePar <= 1) innatePar = 8;

            if (abilities.contains("COIL_PARALLEL") || CoreCatalogMultiblocks.isCoilParallelMultiblock(id)) {
                CoreCatalogMultiblocks.registerCoilParallelMultiblock(id);
            }

            return new MachineCapabilities(id, archetype, isMb, turbineTier, baseEnergy,
                    abilities.contains("PARALLEL_HATCH") || CoreCatalogMultiblocks.supportsParallelHatch(id, (List<ResourceLocation>) null),
                    abilities.contains("BATCH_MODE") || CoreCatalogMultiblocks.supportsBatchMode(id, (List<ResourceLocation>) null),
                    abilities.contains("THROUGHPUT_BOOSTING") || CoreCatalogMultiblocks.supportsThroughputBoosting(id),
                    abilities.contains("BULK_PROCESSING") || CoreCatalogMultiblocks.supportsBulkProcessing(id),
                    abilities.contains("OVERPRESSURE") || CoreCatalogMultiblocks.supportsOverpressure(id),
                    abilities.contains("INPUT_LASER") || abilities.contains("LASER_TARGET_HATCH") || abilities.contains("LASER_SOURCE_HATCH")
                            || CoreCatalogMultiblocks.supportsLaserHatch(id, null),
                    isSteam ? CompatGregtechReflection.getSteamDrainRate(def) : 0.0,
                    innatePar,
                    Overclock.hasNativePerfectOverclock(id, def));
        }

        private static CompatGregtech.Archetype deductArchetype(ResourceLocation id, Object def, Class<?> mCls, Set<String> abilities, boolean isMb) {
            if (CompatGregtechReflection.isGenerator(def)) {
                if (CompatGregtechReflection.isLargeTurbineClass(mCls) || CompatGregtechReflection.isITurbineClass(mCls)
                        || (abilities.contains("ROTOR_HOLDER") && CompatGregtechReflection.hasTurbineSignature(def))) {
                    return CompatGregtech.Archetype.TURBINE;
                }
                if (CompatGregtechReflection.isCombustionMachineClass(mCls)
                        || CompatGregtechCombustion.isCombustionEngine(id) || CompatGregtechCombustion.isSingleblockCombustionGenerator(id)) {
                    return CompatGregtech.Archetype.COMBUSTION_GENERATOR;
                }
                return CompatGregtech.Archetype.STANDARD_PROCESSING;
            }

            boolean isSteam = CoreCatalogMultiblocks.isSteamMultiblock(id) || abilities.contains("STEAM")
                    || abilities.contains("STEAM_IMPORT_ITEMS") || CompatGregtechReflection.isSteamMachine(def);
            if (isSteam) return CompatGregtech.Archetype.STEAM_MACHINE;
            if (isMb) {
                if (CompatGregtechReflection.isCoilWorkableClass(mCls) || abilities.contains("HEATING_COILS")
                        || CompatGregtechHardware.CoilModifiers.getCoilMachineSpec(id).kind() != CompatGregtechHardware.CoilModifiers.CoilMachineKind.GENERIC
                        || CoreCatalogMultiblocks.isCoilMultiblock(id)) {
                    return CompatGregtech.Archetype.COIL_HEATED;
                }
                String path = id.getPath().toLowerCase(Locale.ROOT);
                if (abilities.contains("REFLECTOR") || path.endsWith("fusion_reactor") || path.contains("auxiliary_fusion")) {
                    return CompatGregtech.Archetype.FUSION_REACTOR;
                }
                if (abilities.contains("THREADING") || abilities.contains("HELIX") || CoreCatalogMultiblocks.isThreadingMultiblock(id)) {
                    return CompatGregtech.Archetype.THREADED_SYNTHESIS;
                }
            }
            return CompatGregtech.Archetype.STANDARD_PROCESSING;
        }
    }

    public static final class Lifecycle {

        private Lifecycle() {}

        public static void onMachineIconChanged(CoreModelNode node, ResourceLocation oldIcon, ResourceLocation newIcon) {
            if (node == null || newIcon == null) return;

            ResourceLocation normalized = CompatGregtechCombustion.normalizeMachineIcon(newIcon);
            if (normalized != null && !normalized.equals(node.getMachineIcon())) {
                node.setMachineIcon(normalized);
                return;
            }

            if (CompatGregtechCombustion.isSingleblockCombustionGenerator(newIcon)) {
                node.setMultiblock(false);
                node.setGenerator(true);
                if (node.getSteamMode().isSteam()) node.setSteamMode(CoreModelTypes.SteamMode.NONE);
            } else if (CoreCatalogMultiblocks.isSteamMultiblock(newIcon)) {
                node.setMultiblock(true);
                node.setParallel(Math.max(1, CoreCatalogMultiblocks.getDefaultParallel(newIcon)));
                node.setSteamMode(CoreModelTypes.SteamMode.HIGH_PRESSURE);
            } else if (CoreCatalogMultiblocks.isMultiblock(newIcon) || node.isFusion() || CompatGregtechCombustion.isCombustionEngine(newIcon)) {
                node.setMultiblock(true);
                if (node.getSteamMode().isSteam()) node.setSteamMode(CoreModelTypes.SteamMode.NONE);
                int defPar = CoreCatalogMultiblocks.getDefaultParallel(newIcon);
                if (defPar > 1 && node.getParallel() <= 1) node.setParallel(defPar);
            } else {
                node.setMultiblock(false);
                node.setCustomParallel(0);
                if (node.getParallel() > 1 && oldIcon != null && CoreCatalogMultiblocks.isMultiblock(oldIcon)) node.setParallel(1);
                if (!Capabilities.isSteamDefinition(CompatGregtechReflection.getMachineDefinition(newIcon), newIcon) && node.getSteamMode().isSteam()) {
                    node.setSteamMode(CoreModelTypes.SteamMode.NONE);
                }
            }

            if (oldIcon != null && !oldIcon.equals(newIcon)) {
                if (CompatGregtechCombustion.START_MCF.equals(oldIcon) && !CompatGregtechCombustion.START_MCF.equals(newIcon)) {
                    node.restoreBaseRecipe();
                }
                purgeIncompatibleAddons(node, oldIcon, newIcon);
            }

            applyMachinePresets(node, oldIcon, newIcon);
            boolean wasCombustion = CompatGregtechCombustion.isCombustionMachine(oldIcon);
            boolean isCombustion = CompatGregtechCombustion.isCombustionFamily(node);
            if (wasCombustion && !isCombustion) {
                CompatGregtechCombustion.removeCombustionAuxiliaryInputs(node);
            } else if (isCombustion) {
                CompatGregtechCombustion.syncCombustionInputs(node);
            }
        }

        private static void removeAddons(CoreModelNode node, Predicate<CoreCatalogAddon> filter) {
            node.getAddons().removeIf(filter);
        }

        private static void purgeIncompatibleAddons(CoreModelNode node, ResourceLocation oldIcon, ResourceLocation newIcon) {
            if (oldIcon != null && CoreCatalogMultiblocks.isMultiblock(oldIcon) && !CoreCatalogMultiblocks.isMultiblock(newIcon)) {
                removeAddons(node, a -> a.getCategory() == CoreCatalogAddon.Category.MAINTENANCE
                        || a.getCategory() == CoreCatalogAddon.Category.ENERGY_HATCH
                        || a.getCategory() == CoreCatalogAddon.Category.HATCH_BUS
                        || a.getCategory() == CoreCatalogAddon.Category.MULTIBLOCK_TRAIT);
            }
            if (CoreCatalogMultiblocks.isSteamMultiblock(newIcon)) removeAddons(node, a -> a.getCategory() != CoreCatalogAddon.Category.CUSTOM);
            if (!CoreCatalogMultiblocks.isCoilMultiblock(newIcon) && !node.canUseCoils()) {
                removeAddons(node, a -> a.getCategory() == CoreCatalogAddon.Category.COIL);
            }
            if (!CoreCatalogMultiblocks.supportsParallelHatch(newIcon, null, null)) {
                boolean hadParAddon = node.getAddons().removeIf(a -> a.getCategory() == CoreCatalogAddon.Category.PARALLEL);
                if (hadParAddon || CompatGregtechCombustion.isCombustionEngine(newIcon)) {
                    node.setParallel(Math.max(1, CoreCatalogMultiblocks.getDefaultParallel(newIcon)));
                    node.setCustomParallel(0);
                }
            }
            if (!CoreCatalogMultiblocks.supportsTurbineRotor(newIcon, null) && !CoreCatalogMultiblocks.isTurbineMachine(newIcon)) {
                removeAddons(node, a -> a.getCategory() == CoreCatalogAddon.Category.ROTOR);
                node.setRotorEfficiency(100);
                node.setRotorPower(100);
                node.setRotorName(null);
            }
            if (!CoreCatalogMultiblocks.supportsLaserHatch(newIcon, null)) {
                removeAddons(node, a -> a instanceof CompatGregtechAddons.EnergyHatch eh && eh.isLaser());
            }
            if (CoreCatalogMultiblocks.getMaxHelixCount(newIcon) == 0) {
                CompatStarTech.Threading.setThreadingConfig(node, null);
            } else {
                CompatStarTech.ThreadingConfig cfg = node.getProperties().get(CompatStarTech.Properties.THREADING_CONFIG);
                if (cfg != null) cfg.setMaxHelixCapacity(CoreCatalogMultiblocks.getMaxHelixCount(newIcon));
            }
            if (!node.isFusion() && node.getRequiredReflectorTier() <= 0) {
                removeAddons(node, a -> a.getCategory() == CoreCatalogAddon.Category.REFLECTOR);
            }
            if (!CoreCatalogMultiblocks.supportsThroughputBoosting(newIcon)) removeAddons(node, a -> "gtceu:throughput_boosting".equals(a.getId()));
            if (!CoreCatalogMultiblocks.supportsBulkProcessing(newIcon)) removeAddons(node, CompatGregtechAddons.Compatibility::isBulkProcessingAddon);
            if (!CoreCatalogMultiblocks.supportsOverpressure(newIcon)) removeAddons(node, a -> "gtceu:overpressure_autoclave".equals(a.getId()));
            if (!CompatGregtechCombustion.isLargeCombustionEngine(node)) {
                node.getProperties().set(CompatGregtech.Properties.OXYGEN_BOOST, false);
                removeAddons(node, a -> "gtceu:oxygen_boost".equals(a.getId()));
            }
            if (!CompatGregtechCombustion.isExtremeCombustionEngine(node)) {
                node.getProperties().set(CompatGregtech.Properties.LIQUID_OXYGEN_BOOST, false);
                removeAddons(node, a -> "gtceu:liquid_oxygen_boost".equals(a.getId()));
            }
            if (!CompatGregtechCombustion.isStarTCombustionModule(node) && !CompatGregtechCombustion.isStarTRocketModule(node)) {
                node.getProperties().set(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE, "none");
                removeAddons(node, CompatGregtechAddons.Compatibility::isOxidizerAddon);
            }
            if (!CompatGregtechCombustion.isModularCombustionFrame(newIcon)) {
                node.getProperties().set(CompatGregtech.Properties.COMBUSTION_COOLANT_TYPE, "none");
                node.getProperties().set(CompatGregtech.Properties.MCF_COOLANT_TYPE, "none");
                node.getProperties().set(CompatGregtech.Properties.MCF_SLOTS_DATA, "[]");
                removeAddons(node, CompatGregtechAddons.Compatibility::isCoolantAddon);
            }
            if (!CompatGregtechCombustion.isCombustionEngine(node) || !node.isMultiblock()) {
                removeAddons(node, CompatGregtechAddons.Compatibility::isCombustionBoostAddon);
            }
        }

        private static void applyMachinePresets(CoreModelNode node, ResourceLocation oldIcon, ResourceLocation newIcon) {
            boolean isGen = CompatGregtechCombustion.isCombustionMachine(newIcon) || CompatGregtechTurbines.isTurbineMachine(newIcon) || isNodeRecipeGenerator(node);
            boolean wasGen = CompatGregtechCombustion.isCombustionMachine(oldIcon) || CompatGregtechTurbines.isTurbineMachine(oldIcon);
            if (isGen) {
                node.setGenerator(true);
            } else if (wasGen) {
                node.setGenerator(false);
            }

            boolean isPoc = CoreCatalogMultiblocks.isPerfectOverclockMachine(newIcon);
            boolean wasPoc = oldIcon != null && CoreCatalogMultiblocks.isPerfectOverclockMachine(oldIcon);
            if (isPoc && !wasPoc) {
                node.setOverclockMode(CoreModelTypes.Overclock.PERFECT);
            } else if (wasPoc && !isPoc && node.getOverclockMode() == CoreModelTypes.Overclock.PERFECT) {
                node.setOverclockMode(CoreModelTypes.Overclock.STANDARD);
            }

            if (CoreCatalogMultiblocks.isTurbineMachine(newIcon)) {
                node.setGenerator(true);
                Voltage baseTier = CoreCatalogMultiblocks.getTurbineBaseTier(newIcon);
                if (baseTier != null && (node.getTargetTier() == null || (CoreCatalogMultiblocks.requiresMinimumBaseTier(newIcon) && node.getTargetTier().ordinal() < baseTier.ordinal()))) {
                    node.setTargetTier(baseTier);
                }
                configureTurbineParallel(node, oldIcon, CoreCatalogMultiblocks.getDefaultParallel(newIcon));
            }

            if (oldIcon != null && !oldIcon.equals(newIcon)) ensureDefaultMachineTraits(node, newIcon);

            Voltage iconTier = Workstations.extractVoltageTierFromIcon(newIcon);
            if (iconTier != null && !node.isTurbine()) {
                Voltage effectiveTier = Workstations.sanitizeTargetTier(node, iconTier);
                node.setTargetTier(effectiveTier);
                if (node.isFusion()) {
                    removeAddons(node, a -> a.getCategory() == CoreCatalogAddon.Category.ENERGY_HATCH
                            && a instanceof CompatGregtechAddons.EnergyHatch eh && eh.getTier() != effectiveTier);
                }
            }

            // Vanilla cooking recipes run as a GregTech LV electric machine or as a plain unpowered furnace.
            if (node.getRecipeCategoryId() != null && CompatGregtech.VANILLA_COOKING_RECIPE_TYPES.contains(node.getRecipeCategoryId())) {
                String newNs = newIcon.getNamespace().toLowerCase(Locale.ROOT);
                if (newNs.equals("gtceu") || newNs.contains("start")) {
                    node.setBaseEUt(4.0);
                    node.setRecipeTier(Voltage.LV);
                    if (node.getTargetTier() == null || node.getTargetTier() == Voltage.ULV) node.setTargetTier(Voltage.LV);
                    node.setBaseDurationTicks(128.0);
                    node.setEnergyType(CoreModelTypes.Energy.ELECTRIC_EU);
                } else if (newNs.equals("minecraft")) {
                    node.setBaseEUt(0.0);
                    node.setRecipeTier(Voltage.ULV);
                    node.setTargetTier(Voltage.ULV);
                    node.setBaseDurationTicks(200.0);
                    node.setEnergyType(CoreModelTypes.Energy.NONE);
                }
            }
        }

        private static void configureTurbineParallel(CoreModelNode node, ResourceLocation oldIcon, int defPar) {
            if (node.getProperties().has(CompatGregtech.Properties.DYNAMO_AMPERAGE)) {
                CompatGregtechTurbines.setDynamoAmperage(node, CompatGregtechTurbines.getDynamoAmperage(node));
            }
            if (oldIcon != null && CoreCatalogMultiblocks.isTurbineMachine(oldIcon)) {
                if (CompatGregtechTurbines.hasRotorAddon(node)) {
                    CompatGregtechTurbines.autoCalculateTurbineParallel(node);
                } else {
                    node.setParallel(Math.max(1, defPar));
                }
            } else if (defPar > 1) {
                node.setParallel(defPar);
            }
        }

        public static void ensureDefaultMachineTraits(CoreModelNode node, ResourceLocation icon) {
            if (node == null || icon == null || !node.isMultiblock()) return;
            ensureAddonIfSupported(node, "gtceu:throughput_boosting", CoreCatalogMultiblocks.supportsThroughputBoosting(icon));
            ensureAddonIfSupported(node, "gtceu:overpressure_autoclave", CoreCatalogMultiblocks.supportsOverpressure(icon));
        }

        private static void ensureAddonIfSupported(CoreModelNode node, String addonId, boolean isSupported) {
            if (!isSupported || node.getAddons().stream().anyMatch(a -> addonId.equals(a.getId()))) return;
            CoreCatalogAddon addon = CoreCatalogAddon.Catalog.getInstance().getAddon(addonId);
            if (addon != null) node.addAddon(addon);
        }

        private static boolean isNodeRecipeGenerator(CoreModelNode node) {
            ResourceLocation catId = node.getRecipeCategoryId();
            return catId != null && (CoreCatalogMultiblocks.isTurbineRecipeCategory(catId)
                    || CompatGregtechCombustion.COMBUSTION_GENERATOR.equals(catId)
                    || ResourceLocation.tryParse("gtceu:combustion_generator_fuels").equals(catId));
        }

        public static void onSteamModeChanged(CoreModelNode node, CoreModelTypes.SteamMode oldMode, CoreModelTypes.SteamMode newMode) {
            if (newMode != null && newMode.isSteam()) {
                if (!node.isMultiblock() && !CoreCatalogMultiblocks.isSteamMultiblock(node.getMachineIcon()) && node.getRecipeCategoryId() != null) {
                    ResourceLocation catId = node.getRecipeCategoryId();
                    CoreCatalogCapabilities.Capability cap = CoreCatalogCapabilities.getInstance().getCapability(catId);
                    boolean cooking = CompatGregtech.VANILLA_COOKING_RECIPE_TYPES.contains(catId);
                    ResourceLocation icon = null;
                    if (newMode == CoreModelTypes.SteamMode.LOW_PRESSURE) {
                        icon = cap != null && cap.lowPressureWorkstation() != null ? cap.lowPressureWorkstation()
                                : cooking ? ResourceLocation.tryParse("gtceu:lp_steam_furnace") : null;
                    } else if (newMode == CoreModelTypes.SteamMode.HIGH_PRESSURE) {
                        icon = cap != null && cap.highPressureWorkstation() != null ? cap.highPressureWorkstation()
                                : cooking ? ResourceLocation.tryParse("gtceu:hp_steam_furnace") : null;
                    }
                    if (icon != null) node.setMachineIcon(icon);
                }
            } else if (oldMode != null && oldMode.isSteam() && !node.isMultiblock() && !CoreCatalogMultiblocks.isSteamMultiblock(node.getMachineIcon())) {
                ResourceLocation sbWs = node.getWorkstationForTier(node.getTargetTier());
                if (sbWs == null) sbWs = node.getSingleblockWorkstation();
                if (sbWs != null) node.setMachineIcon(sbWs);
            }
            node.syncProjectedPorts();
        }

        public static double computeEffectiveIngredientRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate) {
            return ingredientRate(node, stack, isInput, defaultRate, true);
        }

        public static double computeSingleMachineIngredientRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate) {
            return ingredientRate(node, stack, isInput, defaultRate, false);
        }

        /** Steam and combustion boost fluid input rates, which do not come from the recipe; for all machines or for one. */
        private static double ingredientRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate, boolean allMachines) {
            if (!isInput || stack == null || !stack.isFluid() || stack.getId() == null) return defaultRate;
            if (node != null && isSteamMode(node) && "gtceu:steam".equals(stack.getId().toString())) {
                // GregTech steam machines burn 2 mB of steam per EU.
                double perMachine = node.isMultiblock() || CoreCatalogMultiblocks.isSteamMultiblock(node.getMachineIcon())
                        ? CoreCatalogMultiblocks.getSteamMultiblockConsumption(node.getMachineIcon(), node.getSteamMode()) * 20.0
                        : node.getBaseEUt() * 2.0 * 20.0;
                double steamRate = allMachines ? perMachine * node.getMachineCount() : perMachine;
                if (steamRate >= 0.0) return steamRate;
            }
            if (!CompatGregtechCombustion.COMBUSTION_AUXILIARY_FLUIDS.contains(stack.getId())) return defaultRate;
            double boostRate = CompatGregtechCombustion.getCombustionAuxiliaryRate(node, stack.getId());
            if (boostRate <= 0.0) return defaultRate;
            if (!node.isOperational()) return 0.0;
            return allMachines ? boostRate * node.getMachineCount() : boostRate;
        }
    }

    public static final class Workstations {

        private Workstations() {}

        private static final Map<ResourceLocation, Map<Voltage, ResourceLocation>> DEDUCTED_TIER_WORKSTATIONS = new ConcurrentHashMap<>();
        private static final Map<ResourceLocation, List<ResourceLocation>> DEDUCTED_MULTIBLOCK_WORKSTATIONS = new ConcurrentHashMap<>();

        /** Longest tier names first, so "uhv" is not taken for "hv". */
        private static final Voltage[] TIERS_LONGEST_NAME_FIRST = Arrays.stream(Voltage.values())
                .sorted(Comparator.comparingInt((Voltage v) -> v.name().length()).reversed()).toArray(Voltage[]::new);

        /** Fusion reactor name tokens (Mk1, Mk_II, Aux1...) and the tier they run at. */
        private static final Map<String, Voltage> FUSION_TIER_TOKEN_MAP = fusionTokens(
                Voltage.LuV, "mk1", "mk_1", "mk_i", "mki",
                Voltage.ZPM, "mk2", "mk_2", "mk_ii", "mkii",
                Voltage.UV, "mk3", "mk_3", "mk_iii", "mkiii",
                Voltage.UHV, "aux1", "aux_1", "aux_i", "auxi",
                Voltage.UEV, "mk4", "mk_4", "mk_iv", "mkiv",
                Voltage.UIV, "aux2", "aux_2", "aux_ii", "auxii",
                Voltage.UXV, "mk5", "mk_5",
                Voltage.OpV, "aux3", "aux_3",
                Voltage.MAX, "mk6", "mk_6");

        @SuppressWarnings("unchecked")
        private static Map<String, Voltage> fusionTokens(Object... tiersAndTokens) {
            List<Map.Entry<String, Voltage>> entries = new ArrayList<>();
            Voltage tier = null;
            for (Object o : tiersAndTokens) {
                if (o instanceof Voltage v) tier = v;
                else entries.add(Map.entry((String) o, tier));
            }
            return Map.ofEntries(entries.toArray(new Map.Entry[0]));
        }

        public static Voltage extractVoltageTierFromIcon(ResourceLocation icon) {
            if (icon == null) return null;

            Object def = CompatGregtechReflection.getMachineDefinition(icon);
            if (def != null) {
                Voltage tier = CompatGregtechReflection.getMachineTier(def);
                if (tier != null) return tier;
            }

            String path = icon.getPath().toLowerCase(Locale.ROOT);
            if (path.contains("auxiliary") || path.contains("aux_booster") || path.contains("aux_fusion")) {
                if (path.contains("mk2") || path.contains("mk_2") || path.contains("ii") || path.contains("aux2") || path.contains("aux_2") || path.contains("uiv")) return Voltage.UIV;
                if (path.contains("mk3") || path.contains("mk_3") || path.contains("iii") || path.contains("aux3") || path.contains("aux_3") || path.contains("opv")) return Voltage.OpV;
                return Voltage.UHV;
            }
            for (Voltage tier : TIERS_LONGEST_NAME_FIRST) {
                String nameLower = tier.name().toLowerCase(Locale.ROOT);
                if (path.startsWith(nameLower + "_") || path.contains("_" + nameLower + "_") || path.endsWith("_" + nameLower)) return tier;
            }
            for (Map.Entry<String, Voltage> entry : FUSION_TIER_TOKEN_MAP.entrySet()) {
                if (path.contains(entry.getKey())) return entry.getValue();
            }
            return CompatGregtechCombustion.START_MCF.equals(icon) ? Voltage.LuV : null;
        }

        public static List<ResourceLocation> getMultiblockWorkstations(CoreModelNode node) {
            if (node == null) return Collections.emptyList();
            List<ResourceLocation> result = new ArrayList<>();
            for (ResourceLocation ws : node.getAvailableWorkstations()) {
                if (ws != null && CoreCatalogMultiblocks.isMultiblock(ws)) addUnique(result, ws);
            }

            ResourceLocation catId = node.getRecipeCategoryId();
            if (catId != null) {
                DEDUCTED_MULTIBLOCK_WORKSTATIONS.computeIfAbsent(catId, Workstations::deductMultiblocksFromGTRegistries).forEach(mb -> addUnique(result, mb));
                CoreCatalogCapabilities.Capability cap = CoreCatalogCapabilities.getInstance().getCapability(catId);
                if (cap != null && cap.availableWorkstations() != null) {
                    for (ResourceLocation ws : cap.availableWorkstations()) {
                        if (ws != null && CoreCatalogMultiblocks.isMultiblock(ws)) addUnique(result, ws);
                    }
                }
            }

            ResourceLocation icon = node.getMachineIcon();
            boolean isCombustion = (catId != null && CompatGregtechCombustion.COMBUSTION_CATEGORY_ID.equals(catId))
                    || (icon != null && CompatGregtechCombustion.isCombustionMachine(icon));
            boolean isRocket = (catId != null && CompatGregtechCombustion.ROCKET_CATEGORY_ID.equals(catId))
                    || (icon != null && CompatGregtechCombustion.isStarTRocketMachine(icon));
            if ((isCombustion || isRocket) && CompatGregtechCombustion.hasModularCombustionFrame()) {
                addUnique(result, CompatGregtechCombustion.START_MCF);
            }

            if (result.isEmpty() && icon != null && CoreCatalogMultiblocks.isMultiblock(icon)) result.add(icon);

            // Machines named after the recipe category first, then by tier, then by id.
            if (result.size() > 1) {
                result.sort((a, b) -> {
                    if (catId != null) {
                        String catPath = catId.getPath().toLowerCase(Locale.ROOT);
                        boolean aMatch = a.equals(catId) || a.getPath().endsWith("_" + catPath);
                        boolean bMatch = b.equals(catId) || b.getPath().endsWith("_" + catPath);
                        if (aMatch != bMatch) return aMatch ? -1 : 1;
                    }
                    Voltage tierA = extractVoltageTierFromIcon(a);
                    Voltage tierB = extractVoltageTierFromIcon(b);
                    int tA = tierA != null ? tierA.ordinal() : -1;
                    int tB = tierB != null ? tierB.ordinal() : -1;
                    return tA != tB ? Integer.compare(tA, tB) : a.toString().compareTo(b.toString());
                });
            }
            return result;
        }

        public static List<ResourceLocation> deductMultiblocksFromGTRegistries(ResourceLocation catId) {
            List<ResourceLocation> list = new ArrayList<>();
            Iterable<?> iterable = catId != null ? CompatGregtechReflection.getMachinesRegistryIterable() : null;
            if (iterable == null) return list;
            for (Object machineDef : iterable) {
                if (machineDef == null) continue;
                ResourceLocation id = CompatGregtechReflection.getMachineId(machineDef);
                if (id != null && CoreCatalogMultiblocks.isMultiblock(id) && matchesRecipeType(machineDef, catId)) addUnique(list, id);
            }
            return list;
        }

        public static ResourceLocation getWorkstationForTier(CoreModelNode node, Voltage tier) {
            if (node == null || tier == null || CoreModelNodeLogic.Workstations.isMultiblockOnly(node)) return null;
            ResourceLocation catId = node.getRecipeCategoryId();
            CoreCatalogCapabilities.Capability cap = catId != null ? CoreCatalogCapabilities.getInstance().getCapability(catId) : null;
            if (cap != null && !cap.hasSingleblockOption()) return null;
            if (isSteamMode(node) || CompatGregtechPower.isBoilerRecipe(node) || CompatGregtechPower.isLiquidBoilerRecipe(node)) return null;

            if (CompatGregtechCombustion.isCombustionFamily(node)) {
                ResourceLocation combustionWs = CompatGregtechCombustion.getCombustionMachineForTier(tier);
                if (combustionWs != null) return combustionWs;
            }

            ResourceLocation fromList = node.getWorkstationForTierFromList(tier);
            if (fromList != null) return fromList;

            if (catId != null) {
                Map<Voltage, ResourceLocation> tierMap = DEDUCTED_TIER_WORKSTATIONS.get(catId);
                ResourceLocation cached = tierMap != null ? tierMap.get(tier) : null;
                if (cached != null) return cached;
                ResourceLocation resolved = deductWorkstationFromGTRegistries(catId, tier);
                if (resolved != null) {
                    DEDUCTED_TIER_WORKSTATIONS.computeIfAbsent(catId, k -> new ConcurrentHashMap<>()).put(tier, resolved);
                    return resolved;
                }

                String tierName = tier.name().toLowerCase(Locale.ROOT);
                if (cap != null && cap.availableWorkstations() != null) {
                    for (ResourceLocation ws : cap.availableWorkstations()) {
                        if (ws == null || CoreCatalogMultiblocks.isMultiblock(ws)) continue;
                        String path = ws.getPath().toLowerCase(Locale.ROOT);
                        if (path.startsWith(tierName + "_") || path.contains("_" + tierName + "_")) return ws;
                    }
                }
            }

            // GTCEu names its single-block machines "<tier>_<recipe type>", e.g. gtceu:hv_macerator.
            if (catId != null && "gtceu".equals(catId.getNamespace()) && tier != Voltage.ULV) {
                String cPath = catId.getPath();
                for (Voltage t : Voltage.values()) {
                    String prefix = t.name().toLowerCase(Locale.ROOT) + "_";
                    if (cPath.startsWith(prefix)) {
                        cPath = cPath.substring(prefix.length());
                        break;
                    }
                }
                ResourceLocation cand = ResourceLocation.tryParse("gtceu:" + tier.name().toLowerCase(Locale.ROOT) + "_" + cPath);
                var itemReg = net.minecraftforge.registries.ForgeRegistries.ITEMS;
                boolean hasGtItems = itemReg != null && itemReg.containsKey(ResourceLocation.tryParse("gtceu:lv_macerator"));
                if (cand != null && (itemReg == null || itemReg.isEmpty() || !hasGtItems || itemReg.containsKey(cand))) return cand;
            }
            return null;
        }

        private static ResourceLocation deductWorkstationFromGTRegistries(ResourceLocation catId, Voltage targetTier) {
            Iterable<?> iterable = CompatGregtechReflection.getMachinesRegistryIterable();
            if (iterable == null) return null;
            for (Object machineDef : iterable) {
                if (machineDef == null) continue;
                ResourceLocation id = CompatGregtechReflection.getMachineId(machineDef);
                if (id == null || CoreCatalogMultiblocks.isMultiblock(id)) continue;
                if (CompatGregtechReflection.getMachineTier(machineDef) == targetTier && matchesRecipeType(machineDef, catId)) return id;
            }
            return null;
        }

        private static boolean matchesRecipeType(Object machineDef, ResourceLocation catId) {
            return CompatGregtechReflection.getRecipeTypes(machineDef).stream()
                    .anyMatch(rt -> catId.equals(CoreCatalogMultiblocks.extractRecipeTypeId(rt)));
        }

        public static ResourceLocation getRecipeCategoryIdForMachine(ResourceLocation machineId) {
            if (machineId == null) return null;
            Object def = CompatGregtechReflection.getMachineDefinition(machineId);
            if (def == null) return null;
            List<Object> recipeTypes = CompatGregtechReflection.getRecipeTypes(def);
            return recipeTypes.isEmpty() ? null : CoreCatalogMultiblocks.extractRecipeTypeId(recipeTypes.get(0));
        }

        /** The lowest tier among the recipe's machines; LV for a GTCEu recipe with no tiered machine. */
        public static Voltage getMinimumWorkstationTier(CoreModelNode node) {
            if (node == null) return null;
            ResourceLocation catId = node.getRecipeCategoryId();
            List<ResourceLocation> workstations = node.getAvailableWorkstations();
            if ((workstations == null || workstations.isEmpty()) && catId != null) {
                CoreCatalogCapabilities.Capability cap = CoreCatalogCapabilities.getInstance().getCapability(catId);
                if (cap != null && cap.availableWorkstations() != null) workstations = cap.availableWorkstations();
            }
            Voltage minTier = null;
            if (workstations != null) {
                for (ResourceLocation ws : workstations) {
                    if (ws == null || CoreUtil.RecipeConversion.isDummyConditionMarker(ws) || CoreUtil.RecipeConversion.isIgnoredWorkstation(ws)) continue;
                    Voltage tier = extractVoltageTierFromIcon(ws);
                    if (tier != null && (minTier == null || tier.ordinal() < minTier.ordinal())) minTier = tier;
                }
            }
            if (minTier == null && catId != null && "gtceu".equals(catId.getNamespace())) return Voltage.LV;
            return minTier;
        }

        public static Voltage sanitizeTargetTier(CoreModelNode node, Voltage requestedTier) {
            if (node != null && CompatGregtechAddons.Compatibility.hasEnergyHatch(node)) {
                Voltage hatchTier = CompatGregtechAddons.Compatibility.getPrimaryEnergyHatchTier(node);
                if (hatchTier != null) return hatchTier;
            }
            Voltage tier = requestedTier != null ? requestedTier : (node != null ? node.getRecipeTier() : Voltage.ULV);
            if (node == null) return tier;

            boolean unpoweredOrCooking = (node.getRecipeCategoryId() != null && CompatGregtech.VANILLA_COOKING_RECIPE_TYPES.contains(node.getRecipeCategoryId()))
                    || isSteamMode(node) || node.getEnergyType() == CoreModelTypes.Energy.NONE;
            if (!node.isTurbine() && !unpoweredOrCooking) tier = atLeast(tier, node.getRecipeTier());
            if (CompatGregtechHardware.Fusion.isFusion(node)) tier = atLeast(tier, CompatGregtechHardware.Fusion.getMinFusionVoltageTier(node));
            if (node.isTurbine() && node.isMultiblock()) tier = atLeast(tier, CompatGregtechTurbines.getTurbineBaseTier(node));
            if (!unpoweredOrCooking) tier = atLeast(tier, getMinimumWorkstationTier(node));
            return tier;
        }

        private static Voltage atLeast(Voltage tier, Voltage min) {
            return min != null && tier.ordinal() < min.ordinal() ? min : tier;
        }
    }

    public static class Capabilities {

        public static void enrichCapabilities(CoreCatalogCapabilities matrix, Object emiRecipeManager) {
            if (!CoreUtil.ModCompat.isGTLoaded()) return;
            try {
                Object machinesRegistry = Class.forName("com.gregtechceu.gtceu.api.registry.GTRegistries").getField("MACHINES").get(null);
                Iterable<?> iterable = CoreCatalogMultiblocks.getRegistryIterable(machinesRegistry);
                if (iterable == null) return;
                for (Object def : iterable) {
                    if (def == null) continue;
                    try {
                        ResourceLocation mId = (ResourceLocation) def.getClass().getMethod("getId").invoke(def);
                        if (mId == null) continue;
                        for (Object rt : extractRecipeTypes(def)) registerMachineRecipeType(mId, def, rt, matrix);
                    } catch (Throwable ignored) {}
                }
            } catch (Throwable ignored) {}
        }

        private static List<Object> extractRecipeTypes(Object def) {
            List<Object> recipeTypesList = new ArrayList<>();
            try {
                Object rTypes = def.getClass().getMethod("getRecipeTypes").invoke(def);
                Iterable<?> types = rTypes instanceof Object[] arr ? Arrays.asList(arr) : rTypes instanceof Iterable<?> it ? it : List.of();
                for (Object rt : types) {
                    if (rt != null) recipeTypesList.add(rt);
                }
            } catch (Throwable ignored) {}
            if (recipeTypesList.isEmpty()) {
                try {
                    Object rt = def.getClass().getMethod("getRecipeType").invoke(def);
                    if (rt != null) recipeTypesList.add(rt);
                } catch (Throwable ignored) {}
            }
            return recipeTypesList;
        }

        private static void registerMachineRecipeType(ResourceLocation mId, Object def, Object rt, CoreCatalogCapabilities matrix) {
            ResourceLocation catId = CoreCatalogMultiblocks.extractRecipeTypeId(rt);
            if (catId == null) return;

            boolean isMb = CoreCatalogMultiblocks.inspectAndRegisterMachine(mId, def, catId);
            boolean usesCoils = CoreCatalogMultiblocks.isCoilMultiblock(mId);
            boolean isTurbine = CoreCatalogMultiblocks.isTurbineMachine(mId);

            CoreCatalogCapabilities.CategoryBuilder b = matrix.getOrCreateBuilder(catId);
            b.addWorkstation(mId, isMb);
            if (usesCoils) b.canUseCoils = true;
            if (isSteamDefinition(def, mId)) {
                if (isHighPressureDefinition(def, mId)) {
                    b.hasHighPressureSteamOption = true;
                    b.highPressureWorkstation = mId;
                } else {
                    b.hasLowPressureSteamOption = true;
                    b.lowPressureWorkstation = mId;
                }
            }
            if (isTurbine && CoreCatalogMultiblocks.isTurbineRecipeCategory(catId)) {
                b.isTurbine = true;
                Voltage turbineTier = CoreCatalogMultiblocks.getTurbineBaseTier(mId);
                Double baseProduction = CoreCatalogMultiblocks.getTurbineBaseProduction(mId);
                double turbineBaseEnergy = baseProduction != null ? baseProduction : 4096.0;
                if (turbineTier != null) b.turbineBaseTier = turbineTier;
                if (turbineBaseEnergy > 0) b.turbineBaseProduction = turbineBaseEnergy;
            }

            // A large/mega machine also runs the recipes of its base machine's category.
            ResourceLocation relatedCatId = isMb ? getRelatedRecipeCategory(catId) : null;
            if (relatedCatId != null && !relatedCatId.equals(catId)) {
                CoreCatalogCapabilities.CategoryBuilder relB = matrix.getOrCreateBuilder(relatedCatId);
                relB.addWorkstation(mId, true);
                if (usesCoils) relB.canUseCoils = true;
            }
        }

        public static ResourceLocation getRelatedRecipeCategory(ResourceLocation catId) {
            if (catId == null) return null;
            String path = catId.getPath().toLowerCase(Locale.ROOT);
            String ns = catId.getNamespace();
            if (path.equals("large_chemical_reactor") || path.equals("extreme_chemical_reactor") || path.equals("incomprehensible_chemical_reactor")) {
                return ResourceLocation.tryParse(ns + ":chemical_reactor");
            } else if (path.startsWith("large_")) {
                return ResourceLocation.tryParse(ns + ":" + path.substring(6));
            } else if (path.startsWith("mega_")) {
                return ResourceLocation.tryParse(ns + ":" + path.substring(5));
            }
            return null;
        }

        private static boolean isInstanceOf(String className, Object o) {
            try {
                return Class.forName(className).isInstance(o);
            } catch (Throwable e) {
                return false;
            }
        }

        public static boolean isSteamDefinition(Object def, ResourceLocation id) {
            if (id != null && CoreCatalogMultiblocks.isSteamMultiblock(id)) return true;
            if (def != null && (isInstanceOf("com.gregtechceu.gtceu.api.machine.SteamMachineDefinition", def)
                    || isInstanceOf("com.gregtechceu.gtceu.api.machine.multiblock.SteamMultiblockMachineDefinition", def))) {
                return true;
            }
            if (id == null) return false;
            String path = id.getPath().toLowerCase(Locale.ROOT);
            return path.startsWith("lp_steam_") || path.startsWith("hp_steam_") || path.startsWith("steam_");
        }

        private static boolean isHighPressureDefinition(Object def, ResourceLocation id) {
            if (CoreCatalogMultiblocks.isSteamMultiblock(id)) return true;
            try {
                if (def.getClass().getMethod("isHighPressure").invoke(def) instanceof Boolean b) return b;
            } catch (Throwable ignored) {}
            String path = id.getPath().toLowerCase(Locale.ROOT);
            if (path.startsWith("hp_steam_") || path.contains("_hp_") || path.contains("high_pressure") || path.startsWith("steam_")) return true;
            return !(path.startsWith("lp_steam_") || path.contains("_lp_") || path.contains("low_pressure"));
        }
    }

    /**
     * Whether a GTCEu machine overclocks perfectly by itself, read from its definition and recipe modifiers.
     */
    public static final class Overclock {

        private static final ResourceLocation LCR_ID = ResourceLocation.tryParse("gtceu:large_chemical_reactor");

        private Overclock() {}

        public static boolean hasNativePerfectOverclock(ResourceLocation machineId) {
            return hasNativePerfectOverclock(machineId, null);
        }

        public static boolean hasNativePerfectOverclock(ResourceLocation id, Object def) {
            // The Large Chemical Reactor overclocks perfectly, unless StarT turns it into a coil reactor.
            if (LCR_ID.equals(id)) return !CompatGregtechHardware.CoilModifiers.isStarTCoilReactor();
            if (def == null && id != null) def = CompatGregtechReflection.getMachineDefinition(id);
            return def != null && CompatGregtechReflection.getRecipeModifiers(def).stream().anyMatch(Overclock::isPerfectOverclockModifier);
        }

        private static boolean isPerfectOverclockModifier(Object modifier) {
            if (modifier == null) return false;
            String modName = CompatGregtechReflection.getRecipeModifierName(modifier);
            if (modName != null && !modName.isBlank()) return isPerfectOverclockModifierName(modName);
            return isPerfectOverclockDescriptor(extractModifierDescriptor(modifier));
        }

        public static boolean isPerfectOverclockModifierName(String name) {
            if (name == null || name.isBlank()) return false;
            String upper = name.toUpperCase(Locale.ROOT);
            if (upper.contains("NON_PERFECT") || upper.contains("NONPERFECT") || upper.contains("NOT_PERFECT")
                    || upper.contains("IMPERFECT") || upper.contains("EBF")) {
                return false;
            }
            return upper.contains("OC_PERFECT") || upper.contains("PERFECT_OC") || upper.contains("PERFECT_OVERCLOCK");
        }

        private static boolean isPerfectOverclockDescriptor(String desc) {
            String lower = desc.toLowerCase(Locale.ROOT);
            if (lower.contains("non_perfect") || lower.contains("nonperfect") || lower.contains("not_perfect")
                    || lower.contains("imperfect") || lower.contains("ebf")) {
                return false;
            }
            return lower.contains("perfect_overclock") || lower.contains("oc_perfect") || lower.contains("perfectoverclock");
        }

        /** The modifier's class name, text and String/ResourceLocation fields, for modifiers without a registered name. */
        private static String extractModifierDescriptor(Object modifier) {
            StringBuilder sb = new StringBuilder();
            sb.append(modifier.getClass().getName()).append(' ').append(modifier).append(' ');
            for (Field f : modifier.getClass().getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                if (f.getType() == String.class || ResourceLocation.class.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        Object val = f.get(modifier);
                        if (val != null) sb.append(val).append(' ');
                    } catch (Throwable ignored) {}
                }
            }
            return sb.toString();
        }
    }
}
