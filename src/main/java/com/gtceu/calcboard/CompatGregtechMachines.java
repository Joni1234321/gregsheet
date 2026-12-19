package com.gtceu.calcboard;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public final class CompatGregtechMachines {
    private CompatGregtechMachines() {}

    /**
     * Validates GTCEu operational constraints (reflector tiers, turbine fluid deficits, hatch slot capacities, fusion energy tiers).
     */
    public static final class Validator {

        private Validator() {}

        public static boolean validateNode(CoreModelNode node, CoreModelGraph graph, List<Component> warnings) {
            if (node == null) return true;
            boolean valid = true;
            if (com.gtceu.calcboard.CompatGregtechCombustion.isCombustionEngine(node)) {
                if (node.getParallel() != 1 || node.getCustomParallel() != 0) {
                    node.setParallel(1);
                    node.setCustomParallel(0);
                }
            }

            // 1. Reflector requirement check (RFC-001 & RFC-002)
            int req = node.getProperties().get(CompatGregtech.Properties.REQUIRED_REFLECTOR_TIER);
            if (req > 0) {
                int inst = node.getInstalledReflectorTier();
                if (inst < req) {
                    if (warnings != null) {
                        warnings.add(Component.translatable("gui.gtcalcboard.reflector_required_warning", req, inst > 0 ? ("T" + inst) : Component.translatable("gui.gtcalcboard.none_plain")));
                    }
                    valid = false;
                }
            }

            // 2. Heating Coil Temperature Check
            if (!validateRequiredTemperature(node, warnings)) {
                valid = false;
            }

            if (CompatGregtechAddons.Compatibility.requiresEnergyHatch(node)) {
                if (!validateRequiredEnergyOrDynamoHatch(node, warnings)) {
                    valid = false;
                }
            } else if (!node.isMultiblock() && !node.isGenerator() && !node.isModule()
                    && node.getEnergyType() == com.gtceu.calcboard.CoreModelTypes.Energy.ELECTRIC_EU
                    && (node.getSteamMode() == null || !node.getSteamMode().isSteam())) {
                com.gtceu.calcboard.CoreModelTypes.Voltage curTier = node.getTargetTier();
                com.gtceu.calcboard.CoreModelTypes.Voltage reqTier = getRequiredRecipeTier(node);
                if (curTier != null && reqTier != null && curTier.ordinal() < reqTier.ordinal()) {
                    if (warnings != null) {
                        warnings.add(Component.translatable("gui.gtcalcboard.node_warning.voltage_tier_deficit",
                                reqTier.getName(), curTier.getName()));
                    }
                    valid = false;
                }
            }

            if (!validateTurbineFlow(node, graph, warnings)) {
                valid = false;
            }

            // 3. Equipped Custom Hatch / Bus Capacity & Slot Validation
            int totalEquippedItemInSlots = 0;
            int totalEquippedItemOutSlots = 0;
            int totalEquippedFluidInSlots = 0;
            int totalEquippedFluidOutSlots = 0;
            long maxOutputTankCapacityMB = 0;
            boolean hasCustomItemIn = false;
            boolean hasCustomItemOut = false;
            boolean hasCustomFluidIn = false;
            boolean hasCustomFluidOut = false;

            for (CoreCatalogAddon addon : node.getAddons()) {
                if (addon instanceof CompatGregtechAddons.Hatch h) {
                    int cap = h.getSlotCapacity();
                    long tankPerSlot = h.getTankCapacityMB() / Math.max(1, cap);
                    switch (h.getHatchType()) {
                        case ITEM_INPUT -> {
                            hasCustomItemIn = true;
                            totalEquippedItemInSlots += cap;
                        }
                        case ITEM_OUTPUT -> {
                            hasCustomItemOut = true;
                            totalEquippedItemOutSlots += cap;
                        }
                        case FLUID_INPUT -> {
                            hasCustomFluidIn = true;
                            totalEquippedFluidInSlots += cap;
                        }
                        case FLUID_OUTPUT -> {
                            hasCustomFluidOut = true;
                            totalEquippedFluidOutSlots += cap;
                            maxOutputTankCapacityMB = Math.max(maxOutputTankCapacityMB, tankPerSlot);
                        }
                        case DUAL_INPUT -> {
                            hasCustomItemIn = true;
                            hasCustomFluidIn = true;
                            totalEquippedItemInSlots += cap;
                            totalEquippedFluidInSlots += cap;
                        }
                        case DUAL_OUTPUT -> {
                            hasCustomItemOut = true;
                            hasCustomFluidOut = true;
                            totalEquippedItemOutSlots += cap;
                            totalEquippedFluidOutSlots += cap;
                            maxOutputTankCapacityMB = Math.max(maxOutputTankCapacityMB, tankPerSlot);
                        }
                        case ME_PATTERN_PROVIDER -> {
                            hasCustomItemIn = true;
                            hasCustomFluidIn = true;
                            totalEquippedItemInSlots += 36;
                            totalEquippedFluidInSlots += 36;
                        }
                        default -> {}
                    }
                }
            }

            int reqItemOut = 0;
            for (int i = 0; i < node.getOutputs().size(); i++) {
                CoreModelRecipe.Stack out = node.getOutputs().get(i);
                if (out.isItem() && node.getEffectiveOutputChance(i) > 0.0) {
                    reqItemOut++;
                }
            }
            if (hasCustomItemOut && reqItemOut > totalEquippedItemOutSlots) {
                if (warnings != null) {
                    warnings.add(Component.translatable("gui.gtcalcboard.node_warning.item_slot_deficit", reqItemOut, totalEquippedItemOutSlots));
                }
                valid = false;
            }

            int reqItemIn = (int) node.getInputs().stream().filter(CoreModelRecipe.Stack::isItem).count();
            if (hasCustomItemIn && reqItemIn > totalEquippedItemInSlots) {
                if (warnings != null) {
                    warnings.add(Component.translatable("gui.gtcalcboard.node_warning.item_input_slot_deficit", reqItemIn, totalEquippedItemInSlots));
                }
                valid = false;
            }

            int reqFluidOut = 0;
            for (int i = 0; i < node.getOutputs().size(); i++) {
                CoreModelRecipe.Stack out = node.getOutputs().get(i);
                if (out.isFluid() && node.getEffectiveOutputChance(i) > 0.0) {
                    reqFluidOut++;
                }
            }
            if (hasCustomFluidOut && reqFluidOut > totalEquippedFluidOutSlots) {
                if (warnings != null) {
                    warnings.add(Component.translatable("gui.gtcalcboard.node_warning.fluid_slot_deficit", reqFluidOut, totalEquippedFluidOutSlots));
                }
                valid = false;
            }

            int reqFluidIn = (int) node.getInputs().stream().filter(CoreModelRecipe.Stack::isFluid).count();
            if (hasCustomFluidIn && reqFluidIn > totalEquippedFluidInSlots) {
                if (warnings != null) {
                    warnings.add(Component.translatable("gui.gtcalcboard.node_warning.fluid_input_slot_deficit", reqFluidIn, totalEquippedFluidInSlots));
                }
                valid = false;
            }

            if (hasCustomFluidOut && maxOutputTankCapacityMB > 0 && !validateTankCapacityOverflow(node, maxOutputTankCapacityMB, warnings)) {
                valid = false;
            }

            if (!validateDistillationTower(node, warnings)) {
                valid = false;
            }

            if (!validateFusionEnergyHatches(node, warnings)) {
                valid = false;
            }

            return valid;
        }

        private static boolean validateTurbineFlow(CoreModelNode node, CoreModelGraph graph, List<Component> warnings) {
            if (graph == null || !CompatGregtechTurbines.isTurbine(node)) return true;
            boolean valid = true;
            for (int inIdx = 0; inIdx < node.getInputs().size(); inIdx++) {
                CoreSolver.PortFlowStats stats = graph.getInputPortStats(node, inIdx);
                if (stats != null && stats.isConnected() && stats.isNominalDeficit()) {
                    addWarning(warnings, Component.translatable("gui.gtcalcboard.turbine_flow_deficit_warning",
                            getTurbineInputName(node, inIdx), (int) Math.round(stats.getPercent())));
                    valid = false;
                }
            }
            return valid;
        }

        private static String getTurbineInputName(CoreModelNode node, int inIdx) {
            CoreModelRecipe.Stack inStack = node.getInputs().get(inIdx);
            return inStack != null ? inStack.getDisplayName() : "Fluid";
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
            if (warnings != null) {
                warnings.add(warning);
            }
        }

        private static boolean validateRequiredEnergyOrDynamoHatch(CoreModelNode node, List<Component> warnings) {
            if (!CompatGregtechAddons.Compatibility.hasEnergyHatch(node)) {
                if (warnings != null) {
                    warnings.add(Component.translatable("gui.gtcalcboard.node_warning.energy_hatch_missing"));
                }
                return false;
            }
            if (node.isGenerator()) {
                if (isGeneratorDynamoCapacitySufficient(node)) {
                    return true;
                }
                com.gtceu.calcboard.CoreModelTypes.Voltage hatchTier = CompatGregtechAddons.Compatibility.getPrimaryEnergyHatchTier(node);
                com.gtceu.calcboard.CoreModelTypes.Voltage reqTier = getRequiredRecipeTier(node);
                if (warnings != null) {
                    warnings.add(Component.translatable("gui.gtcalcboard.node_warning.energy_hatch_tier_deficit",
                            reqTier != null ? reqTier.getName() : "?",
                            hatchTier != null ? hatchTier.getName() : "?"));
                }
                return false;
            }
            com.gtceu.calcboard.CoreModelTypes.Voltage hatchTier = CompatGregtechAddons.Compatibility.getPrimaryEnergyHatchTier(node);
            com.gtceu.calcboard.CoreModelTypes.Voltage reqTier = getRequiredRecipeTier(node);
            if (hatchTier != null && reqTier != null && hatchTier.ordinal() < reqTier.ordinal()) {
                if (warnings != null) {
                    warnings.add(Component.translatable("gui.gtcalcboard.node_warning.energy_hatch_tier_deficit",
                            reqTier.getName(), hatchTier.getName()));
                }
                return false;
            }
            return true;
        }

        public static boolean isGeneratorDynamoCapacitySufficient(CoreModelNode node) {
            if (node == null || !node.isGenerator() || !node.isMultiblock()) return true;
            if (!CompatGregtechAddons.Compatibility.requiresEnergyHatch(node)) return true;
            if (!CompatGregtechAddons.Compatibility.hasEnergyHatch(node)) return false;
            long dynamoCap = CompatGregtechHatches.EnergyCalculator.getMaxEUtCapacity(node);
            long reqOutEUt = (long) Math.ceil(node.getBaseEUt() * node.getCombinedEutMultiplier());
            return dynamoCap >= reqOutEUt;
        }

        public static com.gtceu.calcboard.CoreModelTypes.Voltage getRequiredRecipeTier(CoreModelNode node) {
            if (node == null) return null;
            com.gtceu.calcboard.CoreModelTypes.Voltage req = node.getRecipeTier();
            if (req == null && node.getBaseEUt() > 0) {
                req = com.gtceu.calcboard.CoreModelTypes.Voltage.getTierForVoltage((long) Math.ceil(node.getBaseEUt()));
            }
            return req;
        }

        private static boolean validateRequiredTemperature(CoreModelNode node, List<Component> warnings) {
            int reqTemp = node.getProperties().get(CompatGregtech.Properties.EBF_TEMPERATURE);
            if (reqTemp <= 0) {
                reqTemp = node.getRecipeTemperature();
            }
            if (reqTemp <= 0) return true;
            if (com.gtceu.calcboard.CompatStarTech.HellForge.isHellForge(node)) {
                return validateHellForgeTemperature(node, reqTemp, warnings);
            }
            return validateCoilTemperature(node, reqTemp, warnings);
        }

        private static boolean validateHellForgeTemperature(CoreModelNode node, int reqTemp, List<Component> warnings) {
            int curTemp = com.gtceu.calcboard.CompatStarTech.HellForge.getOperatingTemperature(node);
            if (curTemp >= reqTemp) return true;
            if (warnings != null) {
                warnings.add(Component.translatable("gui.gtcalcboard.node_warning.hellforge_temp_deficit", curTemp, reqTemp));
            }
            return false;
        }

        private static boolean validateCoilTemperature(CoreModelNode node, int reqTemp, List<Component> warnings) {
            int instTemp = com.gtceu.calcboard.CompatGregtechHardware.Coils.getInstalledCoilTemperature(node);
            if (instTemp >= reqTemp) return true;
            if (warnings != null) {
                warnings.add(Component.translatable("gui.gtcalcboard.node_warning.coil_temp_deficit", instTemp, reqTemp));
            }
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

            ResourceLocation catId = node.getRecipeCategoryId();
            if (catId != null) {
                for (ResourceLocation ws : availableWorkstations) {
                    if (CoreCatalogMultiblocks.isMultiblock(ws) && ws.getPath().equalsIgnoreCase(catId.getPath())) {
                        return ws;
                    }
                }
            }

            for (ResourceLocation ws : availableWorkstations) {
                if (CoreCatalogMultiblocks.isMultiblock(ws) && ws.getPath().toLowerCase(Locale.ROOT).startsWith("large_")) {
                    return ws;
                }
            }

            for (ResourceLocation ws : availableWorkstations) {
                if (isBaseMultiblockWithoutUpgradeTraits(ws)) {
                    String path = ws.getPath().toLowerCase(Locale.ROOT);
                    if (!isUpgradeVariantPrefix(path)) {
                        return ws;
                    }
                }
            }

            for (ResourceLocation ws : availableWorkstations) {
                if (isBaseMultiblockWithoutUpgradeTraits(ws)) {
                    return ws;
                }
            }

            for (ResourceLocation ws : availableWorkstations) {
                if (CoreCatalogMultiblocks.isMultiblock(ws)) {
                    String path = ws.getPath().toLowerCase(Locale.ROOT);
                    if (!isUpgradeVariantPrefix(path) && !path.startsWith("advanced_")) {
                        return ws;
                    }
                }
            }

            for (ResourceLocation ws : availableWorkstations) {
                if (CoreCatalogMultiblocks.isMultiblock(ws)) return ws;
            }
            return null;
        }

        private static boolean isBaseMultiblockWithoutUpgradeTraits(ResourceLocation ws) {
            if (!CoreCatalogMultiblocks.isMultiblock(ws)) return false;
            return !CoreCatalogMultiblocks.supportsThroughputBoosting(ws)
                    && !CoreCatalogMultiblocks.supportsBulkProcessing(ws)
                    && !CoreCatalogMultiblocks.isThreadingMultiblock(ws);
        }

        private static boolean isUpgradeVariantPrefix(String path) {
            return path.startsWith("mega_") || path.startsWith("extreme_") || path.startsWith("incomprehensible_")
                    || path.startsWith("yielding_") || path.startsWith("super_")
                    || path.startsWith("supreme_") || path.startsWith("nyinsane_")
                    || path.startsWith("true_") || path.startsWith("ultimate_");
        }

        private static ResourceLocation selectFusionWorkstation(CoreModelNode node, List<ResourceLocation> availableWorkstations) {
            CoreModelTypes.Voltage minTier = CompatGregtechHardware.Fusion.getMinFusionVoltageTier(node);
            for (ResourceLocation ws : availableWorkstations) {
                if (ws != null && CompatGregtech.extractVoltageTierFromIcon(ws) == minTier) {
                    return ws;
                }
            }
            ResourceLocation bestHigher = null;
            CoreModelTypes.Voltage bestTier = null;
            for (ResourceLocation ws : availableWorkstations) {
                if (ws == null) continue;
                CoreModelTypes.Voltage wsTier = CompatGregtech.extractVoltageTierFromIcon(ws);
                if (wsTier != null && wsTier.ordinal() >= minTier.ordinal()) {
                    if (bestTier == null || wsTier.ordinal() < bestTier.ordinal()) {
                        bestTier = wsTier;
                        bestHigher = ws;
                    }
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
        private static final Set<String> MUFFLER_ADDON_IDS;

        static {
            Set<String> set = new HashSet<>();
            set.add("gtceu:muffler_hatch");
            for (CoreModelTypes.Voltage tier : CoreModelTypes.Voltage.values()) {
                set.add("gtceu:" + tier.name().toLowerCase(Locale.ROOT) + "_muffler_hatch");
            }
            MUFFLER_ADDON_IDS = Collections.unmodifiableSet(set);
        }

        public static boolean isMufflerAddon(CoreCatalogAddon addon) {
            if (addon == null || addon.getId() == null) return false;
            String id = addon.getId();
            if (MUFFLER_ADDON_IDS.contains(id)) return true;
            return addon.getItemIcon() != null && CompatGregtechAddons.Crawler.isMufflerHatchItem(null, addon.getItemIcon());
        }

        public static boolean supportsMuffler(com.gtceu.calcboard.CoreCatalogParts.StructureDef def, ResourceLocation mbId) {
            if (def == null) return false;
            if (mbId != null) {
                Boolean cached = MUFFLER_SUPPORT_CACHE.get(mbId);
                if (cached != null) return cached;
            }
            boolean has = def.supportsAbility("MUFFLER") || def.parts().stream().anyMatch(p -> p != null && p.itemId() != null && CompatGregtechAddons.Crawler.isMufflerHatchItem(null, p.itemId()));
            if (mbId != null) {
                MUFFLER_SUPPORT_CACHE.put(mbId, has);
            }
            return has;
        }

        public static boolean isMaintenanceAddonCompatible(CoreModelNode node, CoreCatalogAddon addon) {
            if (!node.isMultiblock()) return false;
            ResourceLocation mbId = node.getMachineIcon() != null ? node.getMachineIcon() : node.getMultiblockWorkstation();
            if (mbId == null) return true;
            var def = CoreCatalogParts.Structures.getStructure(mbId);
            if (def == null) return true;
            if (isMufflerAddon(addon)) {
                return supportsMuffler(def, mbId);
            }
            return def.maintenanceSlotCount() > 0 || def.supportsAbility("MAINTENANCE");
        }
    }

    /**
     * Single Source of Truth (SSOT) analyzer for intrinsic GTCEu machine capabilities and archetypes.
     * Evaluates machine classes, recipe modifiers, and definitions deterministically
     * through positive contract deduction without guessing from block items or UI recipe pages.
     */
    public static final class Analyzer {

        public record MachineCapabilities(
                ResourceLocation id,
                CompatGregtech.Archetype archetype,
                boolean isMultiblock,
                CoreModelTypes.Voltage turbineTier,
                double turbineBaseEnergy,
                boolean supportsParallelHatch,
                boolean supportsBatchMode,
                boolean supportsThroughputBoosting,
                boolean supportsBulkProcessing,
                boolean supportsOverpressure,
                boolean supportsLaserHatch,
                double steamDrainRate,
                int defaultParallel,
                Set<String> allowedAbilities,
                boolean hasNativePerfectOverclock
        ) {
            public MachineCapabilities(
                    ResourceLocation id,
                    boolean isMultiblock,
                    boolean isCoilWorkable,
                    boolean isTurbine,
                    CoreModelTypes.Voltage turbineTier,
                    double turbineBaseEnergy,
                    boolean supportsParallelHatch,
                    boolean supportsBatchMode,
                    boolean supportsThroughputBoosting,
                    boolean supportsBulkProcessing,
                    boolean supportsOverpressure,
                    boolean supportsLaserHatch,
                    boolean isSteam,
                    double steamDrainRate,
                    int defaultParallel,
                    Set<String> allowedAbilities
            ) {
                this(
                        id,
                        resolveFallbackArchetype(isTurbine, isCoilWorkable, isSteam),
                        isMultiblock,
                        turbineTier,
                        turbineBaseEnergy,
                        supportsParallelHatch,
                        supportsBatchMode,
                        supportsThroughputBoosting,
                        supportsBulkProcessing,
                        supportsOverpressure,
                        supportsLaserHatch,
                        steamDrainRate,
                        defaultParallel,
                        allowedAbilities,
                        false
                );
            }

            private static CompatGregtech.Archetype resolveFallbackArchetype(boolean turbine, boolean coil, boolean steam) {
                if (turbine) return CompatGregtech.Archetype.TURBINE;
                if (coil) return CompatGregtech.Archetype.COIL_HEATED;
                if (steam) return CompatGregtech.Archetype.STEAM_MACHINE;
                return CompatGregtech.Archetype.STANDARD_PROCESSING;
            }

            public boolean isTurbine() {
                return archetype == CompatGregtech.Archetype.TURBINE;
            }

            public boolean isCoilWorkable() {
                return archetype == CompatGregtech.Archetype.COIL_HEATED;
            }

            public boolean isCombustion() {
                return archetype == CompatGregtech.Archetype.COMBUSTION_GENERATOR;
            }

            public boolean isSteam() {
                return archetype == CompatGregtech.Archetype.STEAM_MACHINE;
            }

            public boolean isFusion() {
                return archetype == CompatGregtech.Archetype.FUSION_REACTOR;
            }

            public boolean isThreading() {
                return archetype == CompatGregtech.Archetype.THREADED_SYNTHESIS;
            }
        }

        private Analyzer() {}

        public static MachineCapabilities analyze(ResourceLocation id, Object def) {
            if (id == null || def == null) {
                return emptyCapabilities(id);
            }

            Class<?> mCls = CompatGregtechReflection.getMachineClass(def);
            CompatGregtechMultiblocks.Patterns.PatternScanResult patternRes = CompatGregtechMultiblocks.Patterns.scanPattern(def);
            Set<String> scannedAbilities = patternRes.allowedAbilities();

            boolean isMb = CompatGregtechReflection.isMultiblockDefinition(def)
                    || (mCls != null && CompatGregtechReflection.isMultiblockClass(mCls))
                    || !scannedAbilities.isEmpty();

            CompatGregtech.Archetype archetype = deductArchetype(id, def, mCls, scannedAbilities, isMb);

            CoreModelTypes.Voltage turbineTier = null;
            double baseEnergy = 0.0;
            if (archetype == CompatGregtech.Archetype.TURBINE) {
                CompatGregtechReflection.TurbineSpecs specs = CompatGregtechReflection.deductTurbineSpecs(def);
                turbineTier = specs.tier();
                baseEnergy = specs.baseEnergy();
            }

            boolean isSteam = archetype == CompatGregtech.Archetype.STEAM_MACHINE;
            double steamDrainRate = isSteam ? CompatGregtechReflection.getSteamDrainRate(def) : 0.0;
            int innatePar = CompatGregtechReflection.getDefaultParallel(def);
            if (isSteam && innatePar <= 1) {
                innatePar = 8;
            }

            boolean supportsParallelHatch = scannedAbilities.contains("PARALLEL_HATCH")
                    || CoreCatalogMultiblocks.supportsParallelHatch(id, (java.util.List<ResourceLocation>) null);
            boolean supportsBatchMode = scannedAbilities.contains("BATCH_MODE")
                    || CoreCatalogMultiblocks.supportsBatchMode(id, (java.util.List<ResourceLocation>) null);
            boolean supportsThroughputBoosting = scannedAbilities.contains("THROUGHPUT_BOOSTING")
                    || CoreCatalogMultiblocks.supportsThroughputBoosting(id);
            boolean supportsBulkProcessing = scannedAbilities.contains("BULK_PROCESSING")
                    || CoreCatalogMultiblocks.supportsBulkProcessing(id);
            boolean supportsOverpressure = scannedAbilities.contains("OVERPRESSURE")
                    || CoreCatalogMultiblocks.supportsOverpressure(id);
            boolean supportsCoilParallel = scannedAbilities.contains("COIL_PARALLEL")
                    || CoreCatalogMultiblocks.isCoilParallelMultiblock(id);
            boolean supportsLaserHatch = scannedAbilities.contains("INPUT_LASER")
                    || scannedAbilities.contains("LASER_TARGET_HATCH")
                    || scannedAbilities.contains("LASER_SOURCE_HATCH")
                    || CoreCatalogMultiblocks.supportsLaserHatch(id, null);

            Set<String> abilities = new HashSet<>(scannedAbilities);
            if (archetype == CompatGregtech.Archetype.COIL_HEATED) abilities.add("HEATING_COILS");
            if (supportsCoilParallel) {
                abilities.add("COIL_PARALLEL");
                CoreCatalogMultiblocks.registerCoilParallelMultiblock(id);
            }
            if (supportsParallelHatch) abilities.add("PARALLEL_HATCH");
            if (supportsBatchMode) abilities.add("BATCH_MODE");
            if (supportsThroughputBoosting) abilities.add("THROUGHPUT_BOOSTING");
            if (supportsBulkProcessing) abilities.add("BULK_PROCESSING");
            if (supportsOverpressure) abilities.add("OVERPRESSURE");

            boolean hasNativePerfectOverclock = Overclock.hasNativePerfectOverclock(id, def);

            return new MachineCapabilities(
                    id,
                    archetype,
                    isMb,
                    turbineTier,
                    baseEnergy,
                    supportsParallelHatch,
                    supportsBatchMode,
                    supportsThroughputBoosting,
                    supportsBulkProcessing,
                    supportsOverpressure,
                    supportsLaserHatch,
                    steamDrainRate,
                    innatePar,
                    Collections.unmodifiableSet(abilities),
                    hasNativePerfectOverclock
            );
        }

        public static CompatGregtech.Archetype deductArchetype(
                ResourceLocation id,
                Object def,
                Class<?> mCls,
                Set<String> abilities,
                boolean isMb
        ) {
            boolean isGen = CompatGregtechReflection.isGenerator(def);

            if (isGen) {
                if (isTurbineContract(mCls, abilities, def)) {
                    return CompatGregtech.Archetype.TURBINE;
                }
                if (isCombustionContract(mCls, id)) {
                    return CompatGregtech.Archetype.COMBUSTION_GENERATOR;
                }
                return CompatGregtech.Archetype.STANDARD_PROCESSING;
            }

            if (isMb) {
                if (isSteamContract(def, id, abilities)) {
                    return CompatGregtech.Archetype.STEAM_MACHINE;
                }
                if (isCoilContract(mCls, abilities, id)) {
                    return CompatGregtech.Archetype.COIL_HEATED;
                }
                if (isFusionContract(abilities, id)) {
                    return CompatGregtech.Archetype.FUSION_REACTOR;
                }
                if (isThreadedContract(abilities, id)) {
                    return CompatGregtech.Archetype.THREADED_SYNTHESIS;
                }
            }

            if (isSteamContract(def, id, abilities)) {
                return CompatGregtech.Archetype.STEAM_MACHINE;
            }

            return CompatGregtech.Archetype.STANDARD_PROCESSING;
        }

        private static boolean isTurbineContract(Class<?> mCls, Set<String> abilities, Object def) {
            if (CompatGregtechReflection.isLargeTurbineClass(mCls) || CompatGregtechReflection.isITurbineClass(mCls)) {
                return true;
            }
            return abilities.contains("ROTOR_HOLDER") && CompatGregtechReflection.hasTurbineSignature(def);
        }

        private static boolean isCombustionContract(Class<?> mCls, ResourceLocation id) {
            if (mCls != null && CompatGregtechReflection.isCombustionMachineClass(mCls)) {
                return true;
            }
            return CompatGregtechCombustion.isCombustionEngine(id) || CompatGregtechCombustion.isSingleblockCombustionGenerator(id);
        }

        private static boolean isCoilContract(Class<?> mCls, Set<String> abilities, ResourceLocation id) {
            if (mCls != null && CompatGregtechReflection.isCoilWorkableClass(mCls)) {
                return true;
            }
            if (abilities.contains("HEATING_COILS")) {
                return true;
            }
            if (CompatGregtechHardware.CoilModifiers.getCoilMachineSpec(id).kind() != CompatGregtechHardware.CoilModifiers.CoilMachineKind.GENERIC) {
                return true;
            }
            return CoreCatalogMultiblocks.isCoilMultiblock(id);
        }

        private static boolean isFusionContract(Set<String> abilities, ResourceLocation id) {
            if (abilities.contains("REFLECTOR")) return true;
            String path = id != null ? id.getPath().toLowerCase(Locale.ROOT) : "";
            return path.endsWith("fusion_reactor") || path.contains("auxiliary_fusion");
        }

        private static boolean isThreadedContract(Set<String> abilities, ResourceLocation id) {
            if (abilities.contains("THREADING") || abilities.contains("HELIX")) return true;
            return CoreCatalogMultiblocks.isThreadingMultiblock(id);
        }

        private static boolean isSteamContract(Object def, ResourceLocation id, Set<String> abilities) {
            if (CoreCatalogMultiblocks.isSteamMultiblock(id)) return true;
            if (abilities != null && (abilities.contains("STEAM") || abilities.contains("STEAM_IMPORT_ITEMS"))) return true;
            return CompatGregtechReflection.isSteamMachine(def);
        }

        private static MachineCapabilities emptyCapabilities(ResourceLocation id) {
            return new MachineCapabilities(
                    id, CompatGregtech.Archetype.STANDARD_PROCESSING, false, null, 0.0,
                    false, false, false, false, false, false, 0.0, 1, Collections.emptySet(),
                    false
            );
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
                if (node.getSteamMode().isSteam()) {
                    node.setSteamMode(CoreModelTypes.SteamMode.NONE);
                }
            } else if (CoreCatalogMultiblocks.isSteamMultiblock(newIcon)) {
                node.setMultiblock(true);
                int defPar = CoreCatalogMultiblocks.getDefaultParallel(newIcon);
                node.setParallel(Math.max(1, defPar));
                node.setSteamMode(CoreModelTypes.SteamMode.HIGH_PRESSURE);
            } else if (CoreCatalogMultiblocks.isMultiblock(newIcon) || node.isFusion() || CompatGregtechCombustion.isCombustionEngine(newIcon)) {
                node.setMultiblock(true);
                if (node.getSteamMode().isSteam()) {
                    node.setSteamMode(CoreModelTypes.SteamMode.NONE);
                }
                int defPar = CoreCatalogMultiblocks.getDefaultParallel(newIcon);
                if (defPar > 1 && node.getParallel() <= 1) {
                    node.setParallel(defPar);
                }
            } else {
                node.setMultiblock(false);
                node.setCustomParallel(0);
                if (node.getParallel() > 1 && oldIcon != null && CoreCatalogMultiblocks.isMultiblock(oldIcon)) {
                    node.setParallel(1);
                }
                syncSingleblockSteamState(node, newIcon);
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
            if (wasCombustion || isCombustion) {
                if (wasCombustion && !isCombustion) {
                    CompatGregtechCombustion.removeCombustionAuxiliaryInputs(node);
                } else {
                    CompatGregtechCombustion.syncCombustionInputs(node);
                }
            }
        }

        public static void purgeIncompatibleAddons(CoreModelNode node, ResourceLocation oldIcon, ResourceLocation newIcon) {
            if (oldIcon != null && CoreCatalogMultiblocks.isMultiblock(oldIcon) && !CoreCatalogMultiblocks.isMultiblock(newIcon)) {
                node.getAddons().removeIf(a -> a.getCategory() == CoreCatalogAddon.Category.MAINTENANCE
                        || a.getCategory() == CoreCatalogAddon.Category.ENERGY_HATCH
                        || a.getCategory() == CoreCatalogAddon.Category.HATCH_BUS
                        || a.getCategory() == CoreCatalogAddon.Category.MULTIBLOCK_TRAIT);
            }

            if (CoreCatalogMultiblocks.isSteamMultiblock(newIcon)) {
                node.getAddons().removeIf(a -> a.getCategory() != CoreCatalogAddon.Category.CUSTOM);
            }

            if (!CoreCatalogMultiblocks.isCoilMultiblock(newIcon) && !node.canUseCoils()) {
                node.getAddons().removeIf(a -> a.getCategory() == CoreCatalogAddon.Category.COIL);
            }

            if (!CoreCatalogMultiblocks.supportsParallelHatch(newIcon, null, null)) {
                boolean hadParAddon = node.getAddons().removeIf(a -> a.getCategory() == CoreCatalogAddon.Category.PARALLEL);
                if (hadParAddon || CompatGregtechCombustion.isCombustionEngine(newIcon)) {
                    int defPar = CoreCatalogMultiblocks.getDefaultParallel(newIcon);
                    node.setParallel(Math.max(1, defPar));
                    node.setCustomParallel(0);
                }
            }

            if (!CoreCatalogMultiblocks.supportsTurbineRotor(newIcon, null) && !CoreCatalogMultiblocks.isTurbineMachine(newIcon)) {
                node.getAddons().removeIf(a -> a.getCategory() == CoreCatalogAddon.Category.ROTOR);
                node.setRotorEfficiency(100);
                node.setRotorPower(100);
                node.setRotorName(null);
            }

            if (!CoreCatalogMultiblocks.supportsLaserHatch(newIcon, null)) {
                node.getAddons().removeIf(a -> a instanceof CompatGregtechAddons.EnergyHatch eh && eh.isLaser());
            }

            if (CoreCatalogMultiblocks.getMaxHelixCount(newIcon) == 0) {
                CompatStarTech.Threading.setThreadingConfig(node, null);
            } else {
                CompatStarTech.ThreadingConfig cfg = node.getProperties().get(CompatStarTech.Properties.THREADING_CONFIG);
                if (cfg != null) {
                    cfg.setMaxHelixCapacity(CoreCatalogMultiblocks.getMaxHelixCount(newIcon));
                }
            }

            if (!node.isFusion() && node.getRequiredReflectorTier() <= 0) {
                node.getAddons().removeIf(a -> a.getCategory() == CoreCatalogAddon.Category.REFLECTOR);
            }

            if (!CoreCatalogMultiblocks.supportsThroughputBoosting(newIcon)) {
                node.getAddons().removeIf(a -> a.getId() != null && a.getId().equals("gtceu:throughput_boosting"));
            }
            if (!CoreCatalogMultiblocks.supportsBulkProcessing(newIcon)) {
                node.getAddons().removeIf(CompatGregtechAddons.Compatibility::isBulkProcessingAddon);
            }
            if (!CoreCatalogMultiblocks.supportsOverpressure(newIcon)) {
                node.getAddons().removeIf(a -> a.getId() != null && a.getId().equals("gtceu:overpressure_autoclave"));
            }
            if (!CompatGregtechCombustion.isLargeCombustionEngine(node)) {
                node.getProperties().set(CompatGregtech.Properties.OXYGEN_BOOST, false);
                node.getAddons().removeIf(a -> "gtceu:oxygen_boost".equals(a.getId()));
            }
            if (!CompatGregtechCombustion.isExtremeCombustionEngine(node)) {
                node.getProperties().set(CompatGregtech.Properties.LIQUID_OXYGEN_BOOST, false);
                node.getAddons().removeIf(a -> "gtceu:liquid_oxygen_boost".equals(a.getId()));
            }
            if (!CompatGregtechCombustion.isStarTCombustionModule(node) && !CompatGregtechCombustion.isStarTRocketModule(node)) {
                node.getProperties().set(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE, "none");
                node.getAddons().removeIf(CompatGregtechAddons.Compatibility::isOxidizerAddon);
            }
            if (!CompatGregtechCombustion.isModularCombustionFrame(newIcon)) {
                node.getProperties().set(CompatGregtech.Properties.COMBUSTION_COOLANT_TYPE, "none");
                node.getProperties().set(CompatGregtech.Properties.MCF_COOLANT_TYPE, "none");
                node.getProperties().set(CompatGregtech.Properties.MCF_SLOTS_DATA, "[]");
                node.getAddons().removeIf(CompatGregtechAddons.Compatibility::isCoolantAddon);
            }
            if (!CompatGregtechCombustion.isCombustionEngine(node) || !node.isMultiblock()) {
                node.getAddons().removeIf(CompatGregtechAddons.Compatibility::isCombustionBoostAddon);
            }
        }

        public static void applyMachinePresets(CoreModelNode node, ResourceLocation oldIcon, ResourceLocation newIcon) {
            boolean isGen = CompatGregtechCombustion.isCombustionMachine(newIcon)
                    || CompatGregtechTurbines.isTurbineMachine(newIcon)
                    || isNodeRecipeGenerator(node);
            boolean wasGen = CompatGregtechCombustion.isCombustionMachine(oldIcon)
                    || CompatGregtechTurbines.isTurbineMachine(oldIcon);

            if (isGen) {
                node.setGenerator(true);
            } else if (wasGen) {
                node.setGenerator(false);
            }

            updateOverclockModeForMachine(node, oldIcon, newIcon);

            if (CoreCatalogMultiblocks.isTurbineMachine(newIcon)) {
                node.setGenerator(true);
                CoreModelTypes.Voltage baseTier = CoreCatalogMultiblocks.getTurbineBaseTier(newIcon);
                if (baseTier != null && (node.getTargetTier() == null || (CoreCatalogMultiblocks.requiresMinimumBaseTier(newIcon) && node.getTargetTier().ordinal() < baseTier.ordinal()))) {
                    node.setTargetTier(baseTier);
                }
                int defPar = CoreCatalogMultiblocks.getDefaultParallel(newIcon);
                configureTurbineParallel(node, oldIcon, defPar);
            }

            if (oldIcon != null && !oldIcon.equals(newIcon) && node.isMultiblock()) {
                ensureAddonIfSupported(node, "gtceu:throughput_boosting", CoreCatalogMultiblocks.supportsThroughputBoosting(newIcon));
                ensureAddonIfSupported(node, "gtceu:overpressure_autoclave", CoreCatalogMultiblocks.supportsOverpressure(newIcon));
            }

            CoreModelTypes.Voltage iconTier = Workstations.extractVoltageTierFromIcon(newIcon);
            if (iconTier != null && !node.isTurbine()) {
                CoreModelTypes.Voltage effectiveTier = Workstations.sanitizeTargetTier(node, iconTier);
                node.setTargetTier(effectiveTier);
                if (node.isFusion()) {
                    node.getAddons().removeIf(a -> a.getCategory() == CoreCatalogAddon.Category.ENERGY_HATCH
                            && a instanceof CompatGregtechAddons.EnergyHatch eh
                            && eh.getTier() != effectiveTier);
                }
            }

            if (node.getRecipeCategoryId() != null && CompatGregtech.VANILLA_COOKING_RECIPE_TYPES.contains(node.getRecipeCategoryId())) {
                String newNs = newIcon.getNamespace().toLowerCase(Locale.ROOT);
                if (newNs.equals("gtceu") || newNs.contains("start")) {
                    node.setBaseEUt(4.0);
                    node.setRecipeTier(CoreModelTypes.Voltage.LV);
                    if (node.getTargetTier() == null || node.getTargetTier() == CoreModelTypes.Voltage.ULV) {
                        node.setTargetTier(CoreModelTypes.Voltage.LV);
                    }
                    node.setBaseDurationTicks(128.0);
                    node.setEnergyType(CoreModelTypes.Energy.ELECTRIC_EU);
                } else if (newNs.equals("minecraft")) {
                    node.setBaseEUt(0.0);
                    node.setRecipeTier(CoreModelTypes.Voltage.ULV);
                    node.setTargetTier(CoreModelTypes.Voltage.ULV);
                    node.setBaseDurationTicks(200.0);
                    node.setEnergyType(CoreModelTypes.Energy.NONE);
                }
            }
        }

        public static void updateOverclockModeForMachine(CoreModelNode node, ResourceLocation oldIcon, ResourceLocation newIcon) {
            if (node == null || newIcon == null) return;
            boolean isPoc = CoreCatalogMultiblocks.isPerfectOverclockMachine(newIcon);
            boolean wasPoc = oldIcon != null && CoreCatalogMultiblocks.isPerfectOverclockMachine(oldIcon);
            if (isPoc && (oldIcon == null || !wasPoc)) {
                node.setOverclockMode(CoreModelTypes.Overclock.PERFECT);
            } else if (wasPoc && !isPoc && node.getOverclockMode() == CoreModelTypes.Overclock.PERFECT) {
                node.setOverclockMode(CoreModelTypes.Overclock.STANDARD);
            }
        }

        private static void configureTurbineParallel(CoreModelNode node, ResourceLocation oldIcon, int defPar) {
            if (node.getProperties().has(CompatGregtech.Properties.DYNAMO_AMPERAGE)) {
                CompatGregtechTurbines.setDynamoAmperage(node, CompatGregtechTurbines.getDynamoAmperage(node));
            }
            if (oldIcon != null && CoreCatalogMultiblocks.isTurbineMachine(oldIcon)) {
                if (CompatGregtechTurbines.hasRotorAddon(node)) {
                    CompatGregtechTurbines.autoCalculateTurbineParallel(node);
                    return;
                }
                node.setParallel(Math.max(1, defPar));
                return;
            }
            if (defPar > 1) {
                node.setParallel(defPar);
            }
        }

        public static void ensureDefaultMachineTraits(CoreModelNode node, ResourceLocation icon) {
            if (node == null || icon == null || !node.isMultiblock()) return;
            ensureAddonIfSupported(node, "gtceu:throughput_boosting", CoreCatalogMultiblocks.supportsThroughputBoosting(icon));
            ensureAddonIfSupported(node, "gtceu:overpressure_autoclave", CoreCatalogMultiblocks.supportsOverpressure(icon));
        }

        private static void ensureAddonIfSupported(CoreModelNode node, String addonId, boolean isSupported) {
            if (!isSupported) return;
            boolean hasAddon = node.getAddons().stream().anyMatch(a -> addonId.equals(a.getId()));
            if (hasAddon) return;
            CoreCatalogAddon addon = CoreCatalogAddon.Catalog.getInstance().getAddon(addonId);
            if (addon != null) {
                node.addAddon(addon);
            }
        }

        private static boolean isNodeRecipeGenerator(CoreModelNode node) {
            if (node == null) return false;
            ResourceLocation catId = node.getRecipeCategoryId();
            if (catId == null) return false;
            return CoreCatalogMultiblocks.isTurbineRecipeCategory(catId)
                    || CompatGregtechCombustion.COMBUSTION_GENERATOR.equals(catId)
                    || ResourceLocation.tryParse("gtceu:combustion_generator_fuels").equals(catId);
        }

        public static void onSteamModeChanged(CoreModelNode node, CoreModelTypes.SteamMode oldMode, CoreModelTypes.SteamMode newMode) {
            if (newMode != null && newMode.isSteam()) {
                updateSteamWorkstationIcon(node, newMode);
            } else if (oldMode != null && oldMode.isSteam()) {
                if (!node.isMultiblock() && !CoreCatalogMultiblocks.isSteamMultiblock(node.getMachineIcon())) {
                    ResourceLocation sbWs = node.getWorkstationForTier(node.getTargetTier());
                    if (sbWs == null) {
                        sbWs = node.getSingleblockWorkstation();
                    }
                    if (sbWs != null) {
                        node.setMachineIcon(sbWs);
                    }
                }
            }
            node.syncProjectedPorts();
        }

        private static void updateSteamWorkstationIcon(CoreModelNode node, CoreModelTypes.SteamMode newMode) {
            if (node.isMultiblock() || CoreCatalogMultiblocks.isSteamMultiblock(node.getMachineIcon()) || node.getRecipeCategoryId() == null) {
                return;
            }
            CoreCatalogCapabilities.Capability cap = CoreCatalogCapabilities.getInstance().getCapability(node.getRecipeCategoryId());
            ResourceLocation icon = resolveSteamWorkstationIcon(node.getRecipeCategoryId(), cap, newMode);
            if (icon != null) {
                node.setMachineIcon(icon);
            }
        }

        private static ResourceLocation resolveSteamWorkstationIcon(ResourceLocation catId, CoreCatalogCapabilities.Capability cap, CoreModelTypes.SteamMode mode) {
            if (mode == CoreModelTypes.SteamMode.LOW_PRESSURE) {
                if (cap != null && cap.lowPressureWorkstation() != null) return cap.lowPressureWorkstation();
                if (CompatGregtech.VANILLA_COOKING_RECIPE_TYPES.contains(catId)) return ResourceLocation.tryParse("gtceu:lp_steam_furnace");
            } else if (mode == CoreModelTypes.SteamMode.HIGH_PRESSURE) {
                if (cap != null && cap.highPressureWorkstation() != null) return cap.highPressureWorkstation();
                if (CompatGregtech.VANILLA_COOKING_RECIPE_TYPES.contains(catId)) return ResourceLocation.tryParse("gtceu:hp_steam_furnace");
            }
            return null;
        }

        public static double computeSteamRate(CoreModelNode node, CoreModelRecipe.Stack stack) {
            if (node == null || stack == null || node.getSteamMode() == null || !node.getSteamMode().isSteam()) {
                return -1.0;
            }
            if (!"gtceu:steam".equals(stack.getId().toString())) {
                return -1.0;
            }
            if (node.isMultiblock() || CoreCatalogMultiblocks.isSteamMultiblock(node.getMachineIcon())) {
                double steamRatePerTick = CoreCatalogMultiblocks.getSteamMultiblockConsumption(node.getMachineIcon(), node.getSteamMode());
                return steamRatePerTick * 20.0 * node.getMachineCount();
            }
            return (node.getBaseEUt() * 2.0 * 20.0) * node.getMachineCount();
        }

        public static double computeSingleMachineSteamRate(CoreModelNode node, CoreModelRecipe.Stack stack) {
            if (node == null || stack == null || node.getSteamMode() == null || !node.getSteamMode().isSteam()) {
                return -1.0;
            }
            if (!"gtceu:steam".equals(stack.getId().toString())) {
                return -1.0;
            }
            if (node.isMultiblock() || CoreCatalogMultiblocks.isSteamMultiblock(node.getMachineIcon())) {
                double steamRatePerTick = CoreCatalogMultiblocks.getSteamMultiblockConsumption(node.getMachineIcon(), node.getSteamMode());
                return steamRatePerTick * 20.0;
            }
            return node.getBaseEUt() * 2.0 * 20.0;
        }

        public static double computeEffectiveIngredientRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate) {
            if (!isInput || stack == null || !stack.isFluid() || stack.getId() == null) {
                return defaultRate;
            }
            double steamRate = computeSteamRate(node, stack);
            if (steamRate >= 0.0) {
                return steamRate;
            }
            if (!CompatGregtechCombustion.COMBUSTION_AUXILIARY_FLUIDS.contains(stack.getId())) {
                return defaultRate;
            }
            double boostRate = CompatGregtechCombustion.getCombustionAuxiliaryRate(node, stack.getId());
            if (boostRate > 0.0) {
                if (!node.isOperational()) {
                    return 0.0;
                }
                return boostRate * node.getMachineCount();
            }
            return defaultRate;
        }

        public static double computeSingleMachineIngredientRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate) {
            if (!isInput || stack == null || !stack.isFluid() || stack.getId() == null) {
                return defaultRate;
            }
            double steamRate = computeSingleMachineSteamRate(node, stack);
            if (steamRate >= 0.0) {
                return steamRate;
            }
            if (!CompatGregtechCombustion.COMBUSTION_AUXILIARY_FLUIDS.contains(stack.getId())) {
                return defaultRate;
            }
            double boostRate = CompatGregtechCombustion.getCombustionAuxiliaryRate(node, stack.getId());
            if (boostRate > 0.0) {
                if (!node.isOperational()) {
                    return 0.0;
                }
                return boostRate;
            }
            return defaultRate;
        }

        private static void syncSingleblockSteamState(CoreModelNode node, ResourceLocation icon) {
            if (node == null || icon == null) return;
            Object def = CompatGregtechReflection.getMachineDefinition(icon);
            if (!Capabilities.isSteamDefinition(def, icon) && node.getSteamMode().isSteam()) {
                node.setSteamMode(CoreModelTypes.SteamMode.NONE);
            }
        }
    }

    public static final class Workstations {

        private Workstations() {}

        private static final Map<ResourceLocation, Map<CoreModelTypes.Voltage, ResourceLocation>> DEDUCTED_TIER_WORKSTATIONS = new ConcurrentHashMap<>();
        private static final Map<ResourceLocation, List<ResourceLocation>> DEDUCTED_MULTIBLOCK_WORKSTATIONS = new ConcurrentHashMap<>();

        private static final Map<String, CoreModelTypes.Voltage> FUSION_TIER_TOKEN_MAP = Map.ofEntries(
                Map.entry("mk1", CoreModelTypes.Voltage.LuV),
                Map.entry("mk_1", CoreModelTypes.Voltage.LuV),
                Map.entry("mk_i", CoreModelTypes.Voltage.LuV),
                Map.entry("mki", CoreModelTypes.Voltage.LuV),
                Map.entry("mk2", CoreModelTypes.Voltage.ZPM),
                Map.entry("mk_2", CoreModelTypes.Voltage.ZPM),
                Map.entry("mk_ii", CoreModelTypes.Voltage.ZPM),
                Map.entry("mkii", CoreModelTypes.Voltage.ZPM),
                Map.entry("mk3", CoreModelTypes.Voltage.UV),
                Map.entry("mk_3", CoreModelTypes.Voltage.UV),
                Map.entry("mk_iii", CoreModelTypes.Voltage.UV),
                Map.entry("mkiii", CoreModelTypes.Voltage.UV),
                Map.entry("aux1", CoreModelTypes.Voltage.UHV),
                Map.entry("aux_1", CoreModelTypes.Voltage.UHV),
                Map.entry("aux_i", CoreModelTypes.Voltage.UHV),
                Map.entry("auxi", CoreModelTypes.Voltage.UHV),
                Map.entry("mk4", CoreModelTypes.Voltage.UEV),
                Map.entry("mk_4", CoreModelTypes.Voltage.UEV),
                Map.entry("mk_iv", CoreModelTypes.Voltage.UEV),
                Map.entry("mkiv", CoreModelTypes.Voltage.UEV),
                Map.entry("aux2", CoreModelTypes.Voltage.UIV),
                Map.entry("aux_2", CoreModelTypes.Voltage.UIV),
                Map.entry("aux_ii", CoreModelTypes.Voltage.UIV),
                Map.entry("auxii", CoreModelTypes.Voltage.UIV),
                Map.entry("mk5", CoreModelTypes.Voltage.UXV),
                Map.entry("mk_5", CoreModelTypes.Voltage.UXV),
                Map.entry("aux3", CoreModelTypes.Voltage.OpV),
                Map.entry("aux_3", CoreModelTypes.Voltage.OpV),
                Map.entry("mk6", CoreModelTypes.Voltage.MAX),
                Map.entry("mk_6", CoreModelTypes.Voltage.MAX)
        );

        public static CoreModelTypes.Voltage extractVoltageTierFromIcon(ResourceLocation icon) {
            if (icon == null) return null;

            Object def = CompatGregtechReflection.getMachineDefinition(icon);
            if (def != null) {
                CoreModelTypes.Voltage tier = CompatGregtechReflection.getMachineTier(def);
                if (tier != null) return tier;
            }

            String path = icon.getPath().toLowerCase(Locale.ROOT);

            if (path.contains("auxiliary") || path.contains("aux_booster") || path.contains("aux_fusion")) {
                if (path.contains("mk2") || path.contains("mk_2") || path.contains("ii") || path.contains("aux2") || path.contains("aux_2") || path.contains("uiv")) return CoreModelTypes.Voltage.UIV;
                if (path.contains("mk3") || path.contains("mk_3") || path.contains("iii") || path.contains("aux3") || path.contains("aux_3") || path.contains("opv")) return CoreModelTypes.Voltage.OpV;
                return CoreModelTypes.Voltage.UHV;
            }

            CoreModelTypes.Voltage[] tiers = CoreModelTypes.Voltage.values().clone();
            java.util.Arrays.sort(tiers, (a, b) -> Integer.compare(b.name().length(), a.name().length()));
            for (CoreModelTypes.Voltage tier : tiers) {
                String nameLower = tier.name().toLowerCase(Locale.ROOT);
                if (path.startsWith(nameLower + "_") || path.contains("_" + nameLower + "_") || path.endsWith("_" + nameLower)) {
                    return tier;
                }
            }

            for (Map.Entry<String, CoreModelTypes.Voltage> entry : FUSION_TIER_TOKEN_MAP.entrySet()) {
                String token = entry.getKey();
                if (path.startsWith(token + "_") || path.contains("_" + token + "_") || path.endsWith("_" + token) || path.contains(token)) {
                    return entry.getValue();
                }
            }

            if (CompatGregtechCombustion.START_MCF.equals(icon)) {
                return CoreModelTypes.Voltage.LuV;
            }

            return null;
        }

        public static List<ResourceLocation> getMultiblockWorkstations(CoreModelNode node) {
            if (node == null) return Collections.emptyList();
            List<ResourceLocation> result = new ArrayList<>();

            for (ResourceLocation ws : node.getAvailableWorkstations()) {
                if (ws != null && CoreCatalogMultiblocks.isMultiblock(ws) && !result.contains(ws)) {
                    result.add(ws);
                }
            }

            ResourceLocation catId = node.getRecipeCategoryId();
            if (catId != null) {
                List<ResourceLocation> cached = DEDUCTED_MULTIBLOCK_WORKSTATIONS.computeIfAbsent(catId, Workstations::deductMultiblocksFromGTRegistries);
                for (ResourceLocation mb : cached) {
                    if (mb != null && !result.contains(mb)) {
                        result.add(mb);
                    }
                }
            }

            appendCapabilityMultiblocks(catId, result);
            appendModularCombustionFrame(node, catId, result);

            if (result.isEmpty() && node.getMachineIcon() != null && CoreCatalogMultiblocks.isMultiblock(node.getMachineIcon())) {
                result.add(node.getMachineIcon());
            }

            if (result.size() > 1) {
                result.sort((a, b) -> {
                    if (catId != null) {
                        String catPath = catId.getPath().toLowerCase(Locale.ROOT);
                        boolean aMatch = a.equals(catId) || a.getPath().endsWith("_" + catPath);
                        boolean bMatch = b.equals(catId) || b.getPath().endsWith("_" + catPath);
                        if (aMatch != bMatch) return aMatch ? -1 : 1;
                    }

                    CoreModelTypes.Voltage tierA = extractVoltageTierFromIcon(a);
                    CoreModelTypes.Voltage tierB = extractVoltageTierFromIcon(b);
                    int tA = tierA != null ? tierA.ordinal() : -1;
                    int tB = tierB != null ? tierB.ordinal() : -1;
                    if (tA != tB) {
                        return Integer.compare(tA, tB);
                    }

                    return a.toString().compareTo(b.toString());
                });
            }

            return result;
        }

        private static void appendModularCombustionFrame(CoreModelNode node, ResourceLocation catId, List<ResourceLocation> result) {
            if (node == null || result == null) return;
            boolean isCombustion = (catId != null && CompatGregtechCombustion.COMBUSTION_CATEGORY_ID.equals(catId))
                    || (node.getMachineIcon() != null && CompatGregtechCombustion.isCombustionMachine(node.getMachineIcon()));
            boolean isRocket = (catId != null && CompatGregtechCombustion.ROCKET_CATEGORY_ID.equals(catId))
                    || (node.getMachineIcon() != null && CompatGregtechCombustion.isStarTRocketMachine(node.getMachineIcon()));
            if ((isCombustion || isRocket) && CompatGregtechCombustion.hasModularCombustionFrame()) {
                if (!result.contains(CompatGregtechCombustion.START_MCF)) {
                    result.add(CompatGregtechCombustion.START_MCF);
                }
            }
        }

        private static void appendCapabilityMultiblocks(ResourceLocation catId, List<ResourceLocation> result) {
            if (catId == null) return;
            CoreCatalogCapabilities.Capability cap = CoreCatalogCapabilities.getInstance().getCapability(catId);
            if (cap == null || cap.availableWorkstations() == null) return;
            for (ResourceLocation ws : cap.availableWorkstations()) {
                if (ws != null && CoreCatalogMultiblocks.isMultiblock(ws) && !result.contains(ws)) {
                    result.add(ws);
                }
            }
        }

        public static List<ResourceLocation> deductMultiblocksFromGTRegistries(ResourceLocation catId) {
            List<ResourceLocation> list = new ArrayList<>();
            if (catId == null) return list;
            Iterable<?> iterable = CompatGregtechReflection.getMachinesRegistryIterable();
            if (iterable == null) return list;
            for (Object machineDef : iterable) {
                ResourceLocation id = extractMatchingMultiblockId(machineDef, catId);
                if (id != null && !list.contains(id)) {
                    list.add(id);
                }
            }
            return list;
        }

        private static ResourceLocation extractMatchingMultiblockId(Object machineDef, ResourceLocation catId) {
            if (machineDef == null) return null;
            ResourceLocation id = CompatGregtechReflection.getMachineId(machineDef);
            if (id == null || !CoreCatalogMultiblocks.isMultiblock(id)) return null;
            return matchesRecipeType(machineDef, catId) ? id : null;
        }

        public static ResourceLocation getWorkstationForTier(CoreModelNode node, CoreModelTypes.Voltage tier) {
            if (node == null || tier == null) return null;
            if (CoreModelNodeLogic.Workstations.isMultiblockOnly(node)) {
                return null;
            }
            ResourceLocation catId = node.getRecipeCategoryId();
            if (catId != null) {
                CoreCatalogCapabilities.Capability cap = CoreCatalogCapabilities.getInstance().getCapability(catId);
                if (cap != null && !cap.hasSingleblockOption()) {
                    return null;
                }
            }
            if (node.getSteamMode() != null && node.getSteamMode().isSteam()) {
                return null;
            }
            if (CompatGregtechPower.isBoilerRecipe(node) || CompatGregtechPower.isLiquidBoilerRecipe(node)) {
                return null;
            }

            if (CompatGregtechCombustion.isCombustionFamily(node)) {
                ResourceLocation combustionWs = CompatGregtechCombustion.getCombustionMachineForTier(tier);
                if (combustionWs != null) {
                    return combustionWs;
                }
            }

            ResourceLocation fromList = node.getWorkstationForTierFromList(tier);
            if (fromList != null) {
                return fromList;
            }

            if (catId != null) {
                Map<CoreModelTypes.Voltage, ResourceLocation> tierMap = DEDUCTED_TIER_WORKSTATIONS.get(catId);
                if (tierMap != null) {
                    ResourceLocation cached = tierMap.get(tier);
                    if (cached != null) return cached;
                }
            }

            ResourceLocation resolved = deductWorkstationFromGTRegistries(catId, tier);
            if (resolved != null) {
                if (catId != null) {
                    DEDUCTED_TIER_WORKSTATIONS.computeIfAbsent(catId, k -> new ConcurrentHashMap<>()).put(tier, resolved);
                }
                return resolved;
            }

            ResourceLocation wsFromCap = findWorkstationInCapability(catId, tier);
            if (wsFromCap != null) {
                return wsFromCap;
            }

            if (catId != null && "gtceu".equals(catId.getNamespace())) {
                if (tier == CoreModelTypes.Voltage.ULV) {
                    return null;
                }
                String cPath = catId.getPath();
                for (CoreModelTypes.Voltage t : CoreModelTypes.Voltage.values()) {
                    String prefix = t.name().toLowerCase(Locale.ROOT) + "_";
                    if (cPath.startsWith(prefix)) {
                        cPath = cPath.substring(prefix.length());
                        break;
                    }
                }
                ResourceLocation cand = ResourceLocation.tryParse("gtceu:" + tier.name().toLowerCase(Locale.ROOT) + "_" + cPath);
                var itemReg = net.minecraftforge.registries.ForgeRegistries.ITEMS;
                boolean hasGtItems = itemReg != null && itemReg.containsKey(ResourceLocation.tryParse("gtceu:lv_macerator"));
                if (cand != null && (itemReg == null || itemReg.isEmpty() || !hasGtItems || itemReg.containsKey(cand))) {
                    return cand;
                }
                return null;
            }

            return null;
        }

        private static ResourceLocation findWorkstationInCapability(ResourceLocation catId, CoreModelTypes.Voltage tier) {
            if (catId == null) return null;
            CoreCatalogCapabilities.Capability cap = CoreCatalogCapabilities.getInstance().getCapability(catId);
            if (cap == null || cap.availableWorkstations() == null) return null;
            String tierName = tier.name().toLowerCase(Locale.ROOT);
            for (ResourceLocation ws : cap.availableWorkstations()) {
                if (ws == null || CoreCatalogMultiblocks.isMultiblock(ws)) continue;
                String path = ws.getPath().toLowerCase(Locale.ROOT);
                if (path.startsWith(tierName + "_") || path.contains("_" + tierName + "_")) {
                    return ws;
                }
            }
            return null;
        }

        public static ResourceLocation deductWorkstationFromGTRegistries(ResourceLocation catId, CoreModelTypes.Voltage targetTier) {
            if (catId == null || targetTier == null) return null;
            Iterable<?> iterable = CompatGregtechReflection.getMachinesRegistryIterable();
            if (iterable != null) {
                for (Object machineDef : iterable) {
                    if (machineDef == null) continue;
                    ResourceLocation id = CompatGregtechReflection.getMachineId(machineDef);
                    if (id == null || CoreCatalogMultiblocks.isMultiblock(id)) continue;

                    CoreModelTypes.Voltage tier = CompatGregtechReflection.getMachineTier(machineDef);
                    if (tier == targetTier && matchesRecipeType(machineDef, catId)) {
                        return id;
                    }
                }
            }
            return null;
        }

        public static boolean matchesRecipeType(Object machineDef, ResourceLocation catId) {
            if (machineDef == null || catId == null) return false;
            List<Object> recipeTypes = CompatGregtechReflection.getRecipeTypes(machineDef);
            for (Object rt : recipeTypes) {
                ResourceLocation rtId = CoreCatalogMultiblocks.extractRecipeTypeId(rt);
                if (catId.equals(rtId)) {
                    return true;
                }
            }
            return false;
        }

        public static ResourceLocation getRecipeCategoryIdForMachine(ResourceLocation machineId) {
            if (machineId == null) return null;
            Object def = CompatGregtechReflection.getMachineDefinition(machineId);
            if (def == null) return null;
            List<Object> recipeTypes = CompatGregtechReflection.getRecipeTypes(def);
            if (recipeTypes == null || recipeTypes.isEmpty()) return null;
            return CoreCatalogMultiblocks.extractRecipeTypeId(recipeTypes.get(0));
        }

        public static CoreModelTypes.Voltage getMinimumWorkstationTier(CoreModelNode node) {
            if (node == null) return null;
            List<ResourceLocation> workstations = node.getAvailableWorkstations();
            if (workstations == null || workstations.isEmpty()) {
                ResourceLocation catId = node.getRecipeCategoryId();
                if (catId != null) {
                    CoreCatalogCapabilities.Capability cap = CoreCatalogCapabilities.getInstance().getCapability(catId);
                    if (cap != null && cap.availableWorkstations() != null) {
                        workstations = cap.availableWorkstations();
                    }
                }
            }
            if (workstations == null || workstations.isEmpty()) {
                ResourceLocation catId = node.getRecipeCategoryId();
                if (catId != null && "gtceu".equals(catId.getNamespace())) {
                    return CoreModelTypes.Voltage.LV;
                }
                return null;
            }

            CoreModelTypes.Voltage minTier = null;
            for (ResourceLocation ws : workstations) {
                if (ws == null || CoreUtil.RecipeConversion.isDummyConditionMarker(ws) || CoreUtil.RecipeConversion.isIgnoredWorkstation(ws)) {
                    continue;
                }
                CoreModelTypes.Voltage tier = extractVoltageTierFromIcon(ws);
                if (tier != null && (minTier == null || tier.ordinal() < minTier.ordinal())) {
                    minTier = tier;
                }
            }
            if (minTier == null) {
                ResourceLocation catId = node.getRecipeCategoryId();
                if (catId != null && "gtceu".equals(catId.getNamespace())) {
                    return CoreModelTypes.Voltage.LV;
                }
            }
            return minTier;
        }

        public static CoreModelTypes.Voltage sanitizeTargetTier(CoreModelNode node, CoreModelTypes.Voltage requestedTier) {
            if (node != null && com.gtceu.calcboard.CompatGregtechAddons.Compatibility.hasEnergyHatch(node)) {
                CoreModelTypes.Voltage hatchTier = com.gtceu.calcboard.CompatGregtechAddons.Compatibility.getPrimaryEnergyHatchTier(node);
                if (hatchTier != null) {
                    return hatchTier;
                }
            }

            CoreModelTypes.Voltage tier = requestedTier != null ? requestedTier : (node != null ? node.getRecipeTier() : CoreModelTypes.Voltage.ULV);
            if (node == null) return tier;

            tier = clampToRecipeMinimumTier(node, tier);
            tier = clampToFusionMinimumTier(node, tier);
            tier = clampToTurbineMinimumTier(node, tier);
            tier = clampToWorkstationMinimumTier(node, tier);
            return tier;
        }

        private static CoreModelTypes.Voltage clampToRecipeMinimumTier(CoreModelNode node, CoreModelTypes.Voltage tier) {
            if (node.isTurbine()) {
                return tier;
            }
            boolean isVanillaCooking = node.getRecipeCategoryId() != null && CompatGregtech.VANILLA_COOKING_RECIPE_TYPES.contains(node.getRecipeCategoryId());
            boolean isPassiveOrSteam = (node.getSteamMode() != null && node.getSteamMode().isSteam()) || node.getEnergyType() == CoreModelTypes.Energy.NONE;
            if (!isVanillaCooking && !isPassiveOrSteam && node.getRecipeTier() != null) {
                if (tier.ordinal() < node.getRecipeTier().ordinal()) {
                    return node.getRecipeTier();
                }
            }
            return tier;
        }

        private static CoreModelTypes.Voltage clampToFusionMinimumTier(CoreModelNode node, CoreModelTypes.Voltage tier) {
            if (CompatGregtechHardware.Fusion.isFusion(node)) {
                CoreModelTypes.Voltage minTier = CompatGregtechHardware.Fusion.getMinFusionVoltageTier(node);
                if (minTier != null && tier.ordinal() < minTier.ordinal()) {
                    return minTier;
                }
            }
            return tier;
        }

        private static CoreModelTypes.Voltage clampToTurbineMinimumTier(CoreModelNode node, CoreModelTypes.Voltage tier) {
            if (node.isTurbine() && node.isMultiblock()) {
                CoreModelTypes.Voltage baseTier = CompatGregtechTurbines.getTurbineBaseTier(node);
                if (baseTier != null && tier.ordinal() < baseTier.ordinal()) {
                    return baseTier;
                }
            }
            return tier;
        }

        private static CoreModelTypes.Voltage clampToWorkstationMinimumTier(CoreModelNode node, CoreModelTypes.Voltage tier) {
            boolean isVanillaCooking = node.getRecipeCategoryId() != null && CompatGregtech.VANILLA_COOKING_RECIPE_TYPES.contains(node.getRecipeCategoryId());
            boolean isPassiveOrSteam = (node.getSteamMode() != null && node.getSteamMode().isSteam()) || node.getEnergyType() == CoreModelTypes.Energy.NONE;
            if (isVanillaCooking || isPassiveOrSteam) {
                return tier;
            }
            CoreModelTypes.Voltage minWsTier = getMinimumWorkstationTier(node);
            if (minWsTier != null && tier.ordinal() < minWsTier.ordinal()) {
                return minWsTier;
            }
            return tier;
        }
    }

    public static class Capabilities {

        public static void enrichCapabilities(CoreCatalogCapabilities matrix, Object emiRecipeManager) {
            if (!CoreUtil.ModCompat.isGTLoaded()) {
                return;
            }

            try {
                Class<?> gtRegistriesCls = Class.forName("com.gregtechceu.gtceu.api.registry.GTRegistries");
                Object machinesRegistry = gtRegistriesCls.getField("MACHINES").get(null);
                Iterable<?> iterable = CoreCatalogMultiblocks.getRegistryIterable(machinesRegistry);
                if (iterable == null) return;

                for (Object def : iterable) {
                    processMachineDefinition(def, matrix);
                }
            } catch (Throwable ignored) {}
        }

        private static void processMachineDefinition(Object def, CoreCatalogCapabilities matrix) {
            if (def == null) return;
            try {
                Method mGetId = def.getClass().getMethod("getId");
                ResourceLocation mId = (ResourceLocation) mGetId.invoke(def);
                if (mId == null) return;

                List<Object> recipeTypesList = extractRecipeTypes(def);
                for (Object rt : recipeTypesList) {
                    registerMachineRecipeType(mId, def, rt, matrix);
                }
            } catch (Throwable ignored) {}
        }

        private static List<Object> extractRecipeTypes(Object def) {
            List<Object> recipeTypesList = new java.util.ArrayList<>();
            try {
                Method mGetRecipeTypes = def.getClass().getMethod("getRecipeTypes");
                Object rTypes = mGetRecipeTypes.invoke(def);
                collectRecipeTypes(rTypes, recipeTypesList);
            } catch (Throwable ignored) {}

            if (recipeTypesList.isEmpty()) {
                try {
                    Method mGetRecipeType = def.getClass().getMethod("getRecipeType");
                    Object rt = mGetRecipeType.invoke(def);
                    if (rt != null) recipeTypesList.add(rt);
                } catch (Throwable ignored) {}
            }
            return recipeTypesList;
        }

        private static void collectRecipeTypes(Object rTypes, List<Object> collector) {
            if (rTypes instanceof Object[] arr) {
                for (Object rt : arr) {
                    if (rt != null) collector.add(rt);
                }
            } else if (rTypes instanceof Iterable<?> it) {
                for (Object rt : it) {
                    if (rt != null) collector.add(rt);
                }
            }
        }

        private static void registerMachineRecipeType(ResourceLocation mId, Object def, Object rt, CoreCatalogCapabilities matrix) {
            ResourceLocation catId = CoreCatalogMultiblocks.extractRecipeTypeId(rt);
            if (catId == null) return;

            boolean isMb = CoreCatalogMultiblocks.inspectAndRegisterMachine(mId, def, catId);
            boolean usesCoils = CoreCatalogMultiblocks.isCoilMultiblock(mId);
            boolean isTurbine = CoreCatalogMultiblocks.isTurbineMachine(mId);
            boolean isSteam = isSteamDefinition(def, mId);
            boolean isHp = isHighPressureDefinition(def, mId);

            CoreModelTypes.Voltage turbineTier = isTurbine ? CoreCatalogMultiblocks.getTurbineBaseTier(mId) : null;
            double turbineBaseEnergy = isTurbine ? (CoreCatalogMultiblocks.getTurbineBaseProduction(mId) != null ? CoreCatalogMultiblocks.getTurbineBaseProduction(mId) : 4096.0) : 0.0;

            CoreCatalogCapabilities.CategoryBuilder b = matrix.getOrCreateBuilder(catId);
            b.addWorkstation(mId, isMb);
            if (usesCoils) b.canUseCoils = true;
            configureSteamOptions(b, mId, isSteam, isHp);
            configureTurbineOptions(b, catId, isTurbine, turbineTier, turbineBaseEnergy);
            shareRelatedWorkstations(matrix, catId, mId, isMb, usesCoils);
        }

        private static void configureSteamOptions(CoreCatalogCapabilities.CategoryBuilder b, ResourceLocation mId, boolean isSteam, boolean isHp) {
            if (!isSteam) return;
            if (isHp) {
                b.hasHighPressureSteamOption = true;
                b.highPressureWorkstation = mId;
            } else {
                b.hasLowPressureSteamOption = true;
                b.lowPressureWorkstation = mId;
            }
        }

        private static void configureTurbineOptions(CoreCatalogCapabilities.CategoryBuilder b, ResourceLocation catId, boolean isTurbine, CoreModelTypes.Voltage turbineTier, double turbineBaseEnergy) {
            if (!isTurbine || !CoreCatalogMultiblocks.isTurbineRecipeCategory(catId)) return;
            b.isTurbine = true;
            if (turbineTier != null) b.turbineBaseTier = turbineTier;
            if (turbineBaseEnergy > 0) b.turbineBaseProduction = turbineBaseEnergy;
        }

        private static void shareRelatedWorkstations(CoreCatalogCapabilities matrix, ResourceLocation catId, ResourceLocation mId, boolean isMb, boolean usesCoils) {
            if (!isMb) return;
            ResourceLocation relatedCatId = getRelatedRecipeCategory(catId);
            if (relatedCatId == null || relatedCatId.equals(catId)) return;

            CoreCatalogCapabilities.CategoryBuilder relB = matrix.getOrCreateBuilder(relatedCatId);
            relB.addWorkstation(mId, true);
            if (usesCoils) relB.canUseCoils = true;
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

        public static boolean isSteamDefinition(Object def, ResourceLocation id) {
            if (id != null && CoreCatalogMultiblocks.isSteamMultiblock(id)) {
                return true;
            }
            if (def == null) {
                if (id != null) {
                    String path = id.getPath().toLowerCase(Locale.ROOT);
                    return path.startsWith("lp_steam_") || path.startsWith("hp_steam_") || path.startsWith("steam_");
                }
                return false;
            }
            try {
                Class<?> steamCls = Class.forName("com.gregtechceu.gtceu.api.machine.SteamMachineDefinition");
                if (steamCls.isInstance(def)) return true;
            } catch (Throwable ignored) {}
            try {
                Class<?> steamMbCls = Class.forName("com.gregtechceu.gtceu.api.machine.multiblock.SteamMultiblockMachineDefinition");
                if (steamMbCls.isInstance(def)) return true;
            } catch (Throwable ignored) {}
            if (id != null) {
                String path = id.getPath().toLowerCase(Locale.ROOT);
                return path.startsWith("lp_steam_") || path.startsWith("hp_steam_") || path.startsWith("steam_");
            }
            return false;
        }

        public static boolean isHighPressureDefinition(Object def, ResourceLocation id) {
            if (id != null && CoreCatalogMultiblocks.isSteamMultiblock(id)) {
                return true;
            }
            if (def != null) {
                try {
                    Method mIsHp = def.getClass().getMethod("isHighPressure");
                    Object res = mIsHp.invoke(def);
                    if (res instanceof Boolean b) return b;
                } catch (Throwable ignored) {}
            }
            if (id != null) {
                String path = id.getPath().toLowerCase(Locale.ROOT);
                if (path.startsWith("hp_steam_") || path.contains("_hp_") || path.contains("high_pressure") || path.startsWith("steam_")) {
                    return true;
                }
                if (path.startsWith("lp_steam_") || path.contains("_lp_") || path.contains("low_pressure")) {
                    return false;
                }
            }
            return true;
        }
    }

    /**
     * Deterministic runtime helper for evaluating native GTCEu machine overclock capabilities.
     * Inspects machine definitions, recipe modifiers, and environment configurations without heuristic path matching.
     */
    public static final class Overclock {

        private static final ResourceLocation LCR_ID = ResourceLocation.tryParse("gtceu:large_chemical_reactor");

        private Overclock() {}

        public static boolean hasNativePerfectOverclock(ResourceLocation machineId) {
            if (machineId == null) return false;

            if (isLargeChemicalReactor(machineId)) {
                return !CompatGregtechHardware.CoilModifiers.isStarTCoilReactor();
            }

            Object def = CompatGregtechReflection.getMachineDefinition(machineId);
            return def != null && hasNativePerfectOverclock(machineId, def);
        }

        public static boolean hasNativePerfectOverclock(ResourceLocation id, Object def) {
            if (def == null) return hasNativePerfectOverclock(id);
            if (isLargeChemicalReactor(id)) {
                return !CompatGregtechHardware.CoilModifiers.isStarTCoilReactor();
            }

            List<Object> modifiers = CompatGregtechReflection.getRecipeModifiers(def);
            if (modifiers == null || modifiers.isEmpty()) return false;

            for (Object mod : modifiers) {
                if (isPerfectOverclockModifier(mod)) {
                    return true;
                }
            }
            return false;
        }

        public static boolean isPerfectOverclockModifier(Object modifier) {
            if (modifier == null) return false;

            String modName = CompatGregtechReflection.getRecipeModifierName(modifier);
            if (modName != null && !modName.isBlank()) {
                return isPerfectOverclockModifierName(modName);
            }

            String desc = extractModifierDescriptor(modifier);
            return isPerfectOverclockDescriptor(desc);
        }

        public static boolean isPerfectOverclockModifierName(String name) {
            if (name == null || name.isBlank()) return false;
            String upper = name.toUpperCase(Locale.ROOT);
            if (upper.contains("NON_PERFECT")
                    || upper.contains("NONPERFECT")
                    || upper.contains("NOT_PERFECT")
                    || upper.contains("IMPERFECT")
                    || upper.contains("EBF")) {
                return false;
            }
            return upper.equals("OC_PERFECT")
                    || upper.equals("OC_PERFECT_SUBTICK")
                    || upper.contains("OC_PERFECT")
                    || upper.contains("PERFECT_OC")
                    || upper.contains("PERFECT_OVERCLOCK");
        }

        public static boolean isLargeChemicalReactor(ResourceLocation machineId) {
            return LCR_ID != null && LCR_ID.equals(machineId);
        }

        private static boolean isPerfectOverclockDescriptor(String desc) {
            if (desc == null || desc.isBlank()) return false;
            String lower = desc.toLowerCase(Locale.ROOT);
            if (lower.contains("non_perfect")
                    || lower.contains("nonperfect")
                    || lower.contains("not_perfect")
                    || lower.contains("imperfect")
                    || lower.contains("ebf")) {
                return false;
            }
            return lower.contains("perfect_overclock")
                    || lower.contains("oc_perfect")
                    || lower.contains("perfectoverclock");
        }

        private static String extractModifierDescriptor(Object modifier) {
            if (modifier == null) return "";
            StringBuilder sb = new StringBuilder();
            sb.append(modifier.getClass().getName()).append(' ').append(modifier).append(' ');
            for (Field f : modifier.getClass().getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                Class<?> type = f.getType();
                if (type == String.class || ResourceLocation.class.isAssignableFrom(type)) {
                    try {
                        f.setAccessible(true);
                        Object val = f.get(modifier);
                        if (val != null) {
                            sb.append(val).append(' ');
                        }
                    } catch (Throwable ignored) {}
                }
            }
            return sb.toString();
        }
    }
}
