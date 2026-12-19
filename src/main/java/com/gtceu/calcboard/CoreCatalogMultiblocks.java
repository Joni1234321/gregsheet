package com.gtceu.calcboard;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.ResourceLocation;

/**
 * Universal Registry and Query Facade for Multiblock Structures and Capabilities.
 * Mod-specific multiblock discovery is delegated to each respective CoreMods.Adapter.
 */
public class CoreCatalogMultiblocks {

    private static final Set<ResourceLocation> MULTIBLOCK_RECIPE_CONTROLLERS = ConcurrentHashMap.newKeySet();
    private static final Set<ResourceLocation> COIL_MULTIBLOCK_CONTROLLERS = ConcurrentHashMap.newKeySet();
    private static final Set<ResourceLocation> COIL_RECIPE_CATEGORIES = ConcurrentHashMap.newKeySet();
    private static final Set<ResourceLocation> TURBINE_CONTROLLERS = ConcurrentHashMap.newKeySet();
    private static final Set<ResourceLocation> TURBINE_RECIPE_CATEGORIES = ConcurrentHashMap.newKeySet();
    private static final Set<ResourceLocation> BATCH_MODE_CONTROLLERS = ConcurrentHashMap.newKeySet();
    private static final Set<ResourceLocation> THROUGHPUT_BOOSTING_CONTROLLERS = ConcurrentHashMap.newKeySet();
    private static final Set<ResourceLocation> BULK_PROCESSING_CONTROLLERS = ConcurrentHashMap.newKeySet();
    private static final Set<ResourceLocation> OVERPRESSURE_CONTROLLERS = ConcurrentHashMap.newKeySet();
    private static final Set<ResourceLocation> COIL_PARALLEL_CONTROLLERS = ConcurrentHashMap.newKeySet();
    private static final Set<ResourceLocation> PARALLEL_HATCH_CONTROLLERS = ConcurrentHashMap.newKeySet();
    private static final Set<ResourceLocation> LASER_HATCH_CONTROLLERS = ConcurrentHashMap.newKeySet();
    private static final Set<ResourceLocation> PERFECT_OVERCLOCK_MACHINES = ConcurrentHashMap.newKeySet();
    private static final Set<ResourceLocation> STEAM_MULTIBLOCKS = ConcurrentHashMap.newKeySet();
    private static final Map<ResourceLocation, Double> STEAM_MULTIBLOCK_CONSUMPTIONS = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, Integer> THREADING_MAX_HELIX_CAPACITY = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, Integer> DEFAULT_MULTIBLOCK_PARALLELS = new ConcurrentHashMap<>();
    private static volatile boolean initialized = false;
    private static volatile boolean initializing = false;

    static {
        registerBaselineTurbines();
        registerBaselineSteamMultiblocks();
    }

    public static void registerMultiblock(ResourceLocation id) {
        if (id != null) {
            MULTIBLOCK_RECIPE_CONTROLLERS.add(id);
        }
    }

    public static void registerCoilMultiblock(ResourceLocation controllerId, ResourceLocation recipeCategoryId) {
        if (controllerId != null) {
            COIL_MULTIBLOCK_CONTROLLERS.add(controllerId);
            MULTIBLOCK_RECIPE_CONTROLLERS.add(controllerId);
        }
        if (recipeCategoryId != null) {
            COIL_RECIPE_CATEGORIES.add(recipeCategoryId);
        }
    }

    public static void registerTurbine(ResourceLocation controllerId, ResourceLocation recipeCategoryId, CoreModelTypes.Voltage baseTier, double baseProduction) {
        if (controllerId != null) {
            CoreMods.Adapter adapter = CoreMods.getAdapterForMod(controllerId.getNamespace());
            if (adapter != null && adapter.isCombustionEngine(controllerId)) {
                return;
            }
            TURBINE_CONTROLLERS.add(controllerId);
            MULTIBLOCK_RECIPE_CONTROLLERS.add(controllerId);
            CoreCatalog.Turbines.registerTurbineTierAndProduction(controllerId, baseTier, baseProduction);

            ResourceLocation alias = getTurbineAlias(controllerId);
            if (alias != null && !alias.equals(controllerId)) {
                TURBINE_CONTROLLERS.add(alias);
                MULTIBLOCK_RECIPE_CONTROLLERS.add(alias);
                CoreCatalog.Turbines.registerTurbineTierAndProduction(alias, baseTier, baseProduction);
            }
        }
        if (recipeCategoryId != null) {
            if (ResourceLocation.tryParse("gtceu:combustion_generator").equals(recipeCategoryId)) {
                return;
            }
            TURBINE_RECIPE_CATEGORIES.add(recipeCategoryId);
            CoreCatalog.Turbines.registerTurbineTierAndProduction(recipeCategoryId, baseTier, baseProduction);
        }
    }

    public static void registerBaselineTurbines() {
        CoreCatalog.Turbines.registerBaselineTurbines();
    }

    public static ResourceLocation getTurbineAlias(ResourceLocation id) {
        return CoreCatalog.Turbines.getTurbineAlias(id);
    }

    public static void registerBatchModeMultiblock(ResourceLocation controllerId) {
        if (controllerId != null) {
            BATCH_MODE_CONTROLLERS.add(controllerId);
            MULTIBLOCK_RECIPE_CONTROLLERS.add(controllerId);
        }
    }

    public static void registerBatchModeController(ResourceLocation controllerId) {
        registerBatchModeMultiblock(controllerId);
    }

    public static boolean supportsBatchMode(ResourceLocation controllerId) {
        return supportsBatchMode(controllerId, null);
    }

    public static void registerThroughputBoostingMultiblock(ResourceLocation controllerId) {
        if (controllerId != null) {
            THROUGHPUT_BOOSTING_CONTROLLERS.add(controllerId);
            MULTIBLOCK_RECIPE_CONTROLLERS.add(controllerId);
        }
    }

    public static boolean supportsThroughputBoosting(ResourceLocation controllerId) {
        if (controllerId == null) return false;
        ensureInitialized();
        if (THROUGHPUT_BOOSTING_CONTROLLERS.contains(controllerId)) return true;
        var defStruct = com.gtceu.calcboard.CoreCatalogParts.Structures.getStructure(controllerId);
        if (defStruct != null && defStruct.supportsAbility("THROUGHPUT_BOOSTING")) {
            registerThroughputBoostingMultiblock(controllerId);
            return true;
        }
        return false;
    }

    public static void registerBulkProcessingMultiblock(ResourceLocation controllerId) {
        if (controllerId != null) {
            BULK_PROCESSING_CONTROLLERS.add(controllerId);
            MULTIBLOCK_RECIPE_CONTROLLERS.add(controllerId);
        }
    }

    public static boolean supportsBulkProcessing(ResourceLocation controllerId) {
        if (controllerId == null) return false;
        ensureInitialized();
        if (BULK_PROCESSING_CONTROLLERS.contains(controllerId)) return true;
        var defStruct = com.gtceu.calcboard.CoreCatalogParts.Structures.getStructure(controllerId);
        if (defStruct != null && defStruct.supportsAbility("BULK_PROCESSING")) {
            registerBulkProcessingMultiblock(controllerId);
            return true;
        }
        return false;
    }

    public static void registerOverpressureMultiblock(ResourceLocation controllerId) {
        if (controllerId != null) {
            OVERPRESSURE_CONTROLLERS.add(controllerId);
        }
    }

    public static boolean supportsOverpressure(ResourceLocation controllerId) {
        if (controllerId == null) return false;
        ensureInitialized();
        if (OVERPRESSURE_CONTROLLERS.contains(controllerId)) return true;
        var defStruct = com.gtceu.calcboard.CoreCatalogParts.Structures.getStructure(controllerId);
        if (defStruct != null && defStruct.supportsAbility("OVERPRESSURE")) {
            registerOverpressureMultiblock(controllerId);
            return true;
        }
        return false;
    }

    public static void registerCoilParallelMultiblock(ResourceLocation controllerId) {
        if (controllerId != null) {
            COIL_PARALLEL_CONTROLLERS.add(controllerId);
            MULTIBLOCK_RECIPE_CONTROLLERS.add(controllerId);
        }
    }

    public static boolean isCoilParallelMultiblock(ResourceLocation controllerId) {
        if (controllerId == null) return false;
        ensureInitialized();
        if (COIL_PARALLEL_CONTROLLERS.contains(controllerId)) return true;
        var defStruct = com.gtceu.calcboard.CoreCatalogParts.Structures.getStructure(controllerId);
        if (defStruct != null && defStruct.supportsAbility("COIL_PARALLEL")) {
            registerCoilParallelMultiblock(controllerId);
            return true;
        }
        return false;
    }

    public static boolean isCoilParallelMultiblock(CoreModelNode node) {
        if (node == null) return false;
        if (node.getMachineIcon() != null && isCoilParallelMultiblock(node.getMachineIcon())) return true;
        for (ResourceLocation ws : node.getAvailableWorkstations()) {
            if (ws != null && isCoilParallelMultiblock(ws)) return true;
        }
        return false;
    }

    private static final Set<ResourceLocation> STEAM_ORE_FACTORIES = Set.of(
            ResourceLocation.tryParse("gtceu:steam_ore_factory"),
            ResourceLocation.tryParse("gtceu:bronze_steam_ore_factory"),
            ResourceLocation.tryParse("gtceu:steel_steam_ore_factory")
    );

    public static boolean isSteamOreFactory(CoreModelNode node) {
        if (node == null) return false;
        if (node.getMachineIcon() != null && STEAM_ORE_FACTORIES.contains(node.getMachineIcon())) return true;
        for (ResourceLocation ws : node.getAvailableWorkstations()) {
            if (ws != null && STEAM_ORE_FACTORIES.contains(ws)) return true;
        }
        return false;
    }

    public static void registerParallelHatchMultiblock(ResourceLocation controllerId) {
        if (controllerId != null) {
            PARALLEL_HATCH_CONTROLLERS.add(controllerId);
            MULTIBLOCK_RECIPE_CONTROLLERS.add(controllerId);
        }
    }

    public static void registerParallelHatchController(ResourceLocation controllerId) {
        registerParallelHatchMultiblock(controllerId);
    }

    public static void registerLaserHatchMultiblock(ResourceLocation controllerId) {
        if (controllerId != null) {
            LASER_HATCH_CONTROLLERS.add(controllerId);
            MULTIBLOCK_RECIPE_CONTROLLERS.add(controllerId);
        }
    }

    public static void registerLaserHatchController(ResourceLocation controllerId) {
        registerLaserHatchMultiblock(controllerId);
    }

    public static void registerSteamMultiblock(ResourceLocation controllerId, int defaultParallel) {
        registerSteamMultiblock(controllerId, defaultParallel, 64.0);
    }

    public static void registerSteamMultiblock(ResourceLocation controllerId, int defaultParallel, double steamDrainRate) {
        if (controllerId != null) {
            STEAM_MULTIBLOCKS.add(controllerId);
            MULTIBLOCK_RECIPE_CONTROLLERS.add(controllerId);
            DEFAULT_MULTIBLOCK_PARALLELS.put(controllerId, defaultParallel);
            if (steamDrainRate > 0) {
                STEAM_MULTIBLOCK_CONSUMPTIONS.put(controllerId, steamDrainRate);
            }
        }
    }

    public static void registerThreadingMultiblock(ResourceLocation controllerId, int maxHelixCount) {
        if (controllerId != null && maxHelixCount > 0) {
            THREADING_MAX_HELIX_CAPACITY.put(controllerId, maxHelixCount);
            MULTIBLOCK_RECIPE_CONTROLLERS.add(controllerId);
        }
    }

    public static void registerPerfectOverclockMachine(ResourceLocation controllerId) {
        if (controllerId != null) {
            PERFECT_OVERCLOCK_MACHINES.add(controllerId);
        }
    }

    public static void unregisterPerfectOverclockMachine(ResourceLocation controllerId) {
        if (controllerId != null) {
            PERFECT_OVERCLOCK_MACHINES.remove(controllerId);
        }
    }

    public static boolean isPerfectOverclockMachine(ResourceLocation id) {
        if (id == null) return false;
        ensureInitialized();
        if (PERFECT_OVERCLOCK_MACHINES.contains(id)) return true;
        CoreMods.Adapter adapter = CoreMods.getAdapterForMod(id.getNamespace());
        return adapter != null && adapter.hasNativePerfectOverclock(id);
    }

    public static void registerBaselinePerfectOverclockMachines() {
        CoreMods.Adapter adapter = CoreMods.getAdapterForMod("gtceu");
        if (adapter != null) {
            ResourceLocation lcr = ResourceLocation.tryParse("gtceu:large_chemical_reactor");
            if (lcr != null && adapter.hasNativePerfectOverclock(lcr)) {
                registerPerfectOverclockMachine(lcr);
            }
        }
    }

    public static void registerBaselineSteamMultiblocks() {
        registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_grinder"), 8);
        registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_oven"), 8);
        registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_compressor"), 8);
        registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_ore_factory"), 6);
        registerSteamMultiblock(ResourceLocation.tryParse("gtceu:bronze_steam_ore_factory"), 6);
        registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steel_steam_ore_factory"), 6);
        registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_hammer"), 8);
        registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_alloy_smelter"), 8);
        registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_purifier"), 8);
        registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_rock_breaker"), 8);
        registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_kiln"), 8);
    }

    public static void registerDefaultParallel(ResourceLocation controllerId, int defaultParallel) {
        if (controllerId != null && defaultParallel > 1) {
            DEFAULT_MULTIBLOCK_PARALLELS.put(controllerId, defaultParallel);
        }
    }

    public static boolean isSteamMultiblock(ResourceLocation id) {
        if (id == null) return false;
        return STEAM_MULTIBLOCKS.contains(id);
    }

    public static boolean isSteamMultiblock(CoreModelNode node) {
        if (node == null || !node.isMultiblock()) return false;
        if (hasEnergyHatchAddon(node)) return false;
        if (node.getMachineIcon() != null) {
            return isSteamMultiblock(node.getMachineIcon());
        }
        if (node.getSteamMode() != null && node.getSteamMode().isSteam()) return true;
        if (node.getMultiblockWorkstation() != null && isSteamMultiblock(node.getMultiblockWorkstation())) {
            return true;
        }
        return false;
    }

    private static boolean hasEnergyHatchAddon(CoreModelNode node) {
        if (node.getAddons() == null) return false;
        for (CoreCatalogAddon addon : node.getAddons()) {
            if (addon != null && addon.getCategory() == CoreCatalogAddon.Category.ENERGY_HATCH) {
                return true;
            }
        }
        return false;
    }

    public static double getSteamConsumption(ResourceLocation id, CoreModelTypes.SteamMode mode) {
        if (id == null) return 32.0;
        Double customRate = STEAM_MULTIBLOCK_CONSUMPTIONS.get(id);
        if (customRate != null && customRate > 0) {
            return (mode == CoreModelTypes.SteamMode.LOW_PRESSURE) ? customRate / 2.0 : customRate;
        }
        return (mode == CoreModelTypes.SteamMode.LOW_PRESSURE) ? 32.0 : 64.0;
    }

    public static double getSteamMultiblockConsumption(ResourceLocation id, CoreModelTypes.SteamMode mode) {
        return getSteamConsumption(id, mode);
    }

    public static void initialize() {
        initialize(null);
    }

    public static java.util.concurrent.CompletableFuture<Void> initializeAsync() {
        if (initialized || initializing) return java.util.concurrent.CompletableFuture.completedFuture(null);
        return java.util.concurrent.CompletableFuture.runAsync(CoreCatalogMultiblocks::initialize, net.minecraft.Util.backgroundExecutor());
    }

    public static void initialize(Object rmObj) {
        if (initialized || initializing) return;
        synchronized (CoreCatalogMultiblocks.class) {
            if (initialized || initializing) return;
            initializing = true;
            try {
                registerBaselineTurbines();
                registerBaselinePerfectOverclockMachines();
                registerBaselineSteamMultiblocks();
                initializeStructureCatalog();
                scanEmiMultiblockRecipes(rmObj);
                scanAdapterMultiblocks(rmObj);
            } finally {
                initialized = true;
                initializing = false;
            }
        }
    }

    private static void initializeStructureCatalog() {
        try {
            com.gtceu.calcboard.CoreCatalogParts.Structures.initialize();
        } catch (Throwable ignored) {}
    }

    private static void scanAdapterMultiblocks(Object rmObj) {
        for (CoreMods.Adapter adapter : CoreMods.getAllLoadedAdapters()) {
            try {
                adapter.scanMultiblocks(rmObj);
            } catch (Throwable t) {
                com.gtceu.calcboard.CalcBoard.LOGGER.warn(
                        "[GTCalcBoard] [CoreCatalogMultiblocks] Adapter '{}' scanMultiblocks failed: {}",
                        adapter.getModId(), t.getMessage()
                );
            }
        }
    }

    private static void scanEmiMultiblockRecipes(Object rmObj) {
        CoreMods.ViewerBridges.getActiveBridges().forEach(b -> b.discoverMultiblockControllers(MULTIBLOCK_RECIPE_CONTROLLERS::add));
    }

    public static void reinitialize() {
        reinitialize(null);
    }

    public static void reinitialize(Object rmObj) {
        initialized = false;
        MULTIBLOCK_RECIPE_CONTROLLERS.clear();
        COIL_MULTIBLOCK_CONTROLLERS.clear();
        COIL_RECIPE_CATEGORIES.clear();
        TURBINE_CONTROLLERS.clear();
        TURBINE_RECIPE_CATEGORIES.clear();
        CoreCatalog.Turbines.clear();
        DEFAULT_MULTIBLOCK_PARALLELS.clear();
        BATCH_MODE_CONTROLLERS.clear();
        THROUGHPUT_BOOSTING_CONTROLLERS.clear();
        BULK_PROCESSING_CONTROLLERS.clear();
        OVERPRESSURE_CONTROLLERS.clear();
        PARALLEL_HATCH_CONTROLLERS.clear();
        LASER_HATCH_CONTROLLERS.clear();
        PERFECT_OVERCLOCK_MACHINES.clear();
        STEAM_MULTIBLOCKS.clear();
        STEAM_MULTIBLOCK_CONSUMPTIONS.clear();
        THREADING_MAX_HELIX_CAPACITY.clear();
        initialize(rmObj);
    }

    public static boolean isInitialized() {
        return initialized;
    }

    private static void ensureInitialized() {
        if (!initialized || MULTIBLOCK_RECIPE_CONTROLLERS.isEmpty()) {
            initialize();
        }
    }

    public static boolean supportsLaserHatch(ResourceLocation machineIcon, List<ResourceLocation> availableWorkstations) {
        ensureInitialized();
        if (machineIcon != null && LASER_HATCH_CONTROLLERS.contains(machineIcon)) {
            return true;
        }
        if (availableWorkstations == null) return false;
        for (ResourceLocation ws : availableWorkstations) {
            if (ws != null && LASER_HATCH_CONTROLLERS.contains(ws)) {
                return true;
            }
        }
        return false;
    }

    public static boolean supportsTurbineRotor(ResourceLocation machineIcon, List<ResourceLocation> availableWorkstations) {
        if (machineIcon != null) {
            CoreMods.Adapter adapter = CoreMods.getAdapterForMod(machineIcon.getNamespace());
            if (adapter != null && adapter.isCombustionEngine(machineIcon)) {
                return false;
            }
        }
        if (isTurbineMachine(machineIcon)) return true;
        if (availableWorkstations == null) return false;
        for (ResourceLocation ws : availableWorkstations) {
            if (ws != null) {
                CoreMods.Adapter adapter = CoreMods.getAdapterForMod(ws.getNamespace());
                if (adapter != null && adapter.isCombustionEngine(ws)) {
                    continue;
                }
                if (isTurbineMachine(ws)) return true;
            }
        }
        return false;
    }

    public static boolean supportsParallelHatch(ResourceLocation controllerId) {
        return supportsParallelHatch(controllerId, null, null);
    }

    public static boolean supportsParallelHatch(ResourceLocation machineIcon, List<ResourceLocation> availableWorkstations) {
        return supportsParallelHatch(machineIcon, availableWorkstations, null);
    }

    public static boolean supportsParallelHatch(ResourceLocation machineIcon, List<ResourceLocation> availableWorkstations, ResourceLocation categoryId) {
        ensureInitialized();
        if (machineIcon != null) {
            return checkParallelHatch(machineIcon);
        }
        if (availableWorkstations != null) {
            for (ResourceLocation ws : availableWorkstations) {
                if (checkParallelHatch(ws)) return true;
            }
        }
        return checkParallelHatchCategory(categoryId);
    }

    private static boolean checkParallelHatch(ResourceLocation id) {
        if (id == null || isTurbineMachine(id)) return false;
        if (PARALLEL_HATCH_CONTROLLERS.contains(id)) return true;
        var defStruct = com.gtceu.calcboard.CoreCatalogParts.Structures.getStructure(id);
        if (defStruct != null && defStruct.supportsAbility("PARALLEL_HATCH")) {
            registerParallelHatchController(id);
            return true;
        }
        return false;
    }

    private static boolean checkParallelHatchCategory(ResourceLocation categoryId) {
        if (categoryId == null || isTurbineRecipeCategory(categoryId)) return false;
        if (PARALLEL_HATCH_CONTROLLERS.contains(categoryId)) return true;
        var defStruct = com.gtceu.calcboard.CoreCatalogParts.Structures.getStructure(categoryId);
        if (defStruct != null && defStruct.supportsAbility("PARALLEL_HATCH")) {
            registerParallelHatchController(categoryId);
            return true;
        }
        return false;
    }

    public static boolean supportsBatchMode(ResourceLocation machineIcon, List<ResourceLocation> availableWorkstations) {
        ensureInitialized();
        if (machineIcon != null) {
            return checkBatchMode(machineIcon);
        }
        if (availableWorkstations != null) {
            for (ResourceLocation ws : availableWorkstations) {
                if (checkBatchMode(ws)) return true;
            }
        }
        return false;
    }

    private static boolean checkBatchMode(ResourceLocation id) {
        if (id == null) return false;
        if (BATCH_MODE_CONTROLLERS.contains(id)) return true;
        var defStruct = com.gtceu.calcboard.CoreCatalogParts.Structures.getStructure(id);
        if (defStruct != null && defStruct.supportsAbility("BATCH_MODE")) {
            registerBatchModeMultiblock(id);
            return true;
        }
        return false;
    }

    public static int getDefaultParallel(ResourceLocation id) {
        if (id == null) return 1;
        if (!initialized && !initializing) {
            initialize();
        }
        return DEFAULT_MULTIBLOCK_PARALLELS.getOrDefault(id, 1);
    }

    public static int getDefaultParallel(CoreModelNode node) {
        if (node == null) return 1;
        if (node.getMachineIcon() != null) {
            return getDefaultParallel(node.getMachineIcon());
        }
        for (ResourceLocation ws : node.getAvailableWorkstations()) {
            int p = getDefaultParallel(ws);
            if (p > 1) return p;
        }
        return 1;
    }

    public static CoreModelTypes.Voltage getTurbineBaseTier(CoreModelNode node) {
        return CoreCatalog.Turbines.getTurbineBaseTier(node);
    }

    public static double getTurbineBaseProduction(CoreModelNode node) {
        return CoreCatalog.Turbines.getTurbineBaseProduction(node);
    }

    public static boolean requiresMinimumBaseTier(ResourceLocation turbineId) {
        return CoreCatalog.Turbines.requiresMinimumBaseTier(turbineId);
    }

    public static CoreModelTypes.Voltage getTurbineBaseTier(ResourceLocation id) {
        ensureInitialized();
        return CoreCatalog.Turbines.getTurbineBaseTier(id);
    }

    public static Double getTurbineBaseProduction(ResourceLocation id) {
        ensureInitialized();
        return CoreCatalog.Turbines.getTurbineBaseProduction(id);
    }

    public static boolean isMultiblock(ResourceLocation workstationId) {
        if (workstationId == null) return false;
        if (!initialized && !initializing) {
            initialize();
        }
        if (MULTIBLOCK_RECIPE_CONTROLLERS.contains(workstationId)) return true;
        if (COIL_MULTIBLOCK_CONTROLLERS.contains(workstationId)) return true;
        if (PARALLEL_HATCH_CONTROLLERS.contains(workstationId)) return true;
        if (THROUGHPUT_BOOSTING_CONTROLLERS.contains(workstationId)) return true;
        if (BATCH_MODE_CONTROLLERS.contains(workstationId)) return true;
        if (STEAM_MULTIBLOCKS.contains(workstationId)) return true;
        if (THREADING_MAX_HELIX_CAPACITY.containsKey(workstationId)) return true;
        if (CoreCatalogParts.Structures.getStructure(workstationId) != null) return true;
        CoreMods.Adapter adapter = CoreMods.getAdapterForMod(workstationId.getNamespace());
        if (adapter != null && adapter.isMultiblock(workstationId)) return true;
        String path = workstationId.getPath().toLowerCase(Locale.ROOT);
        return path.endsWith("fusion_reactor") || path.startsWith("auxiliary_fusion") || path.startsWith("auxiliary_booster");
    }

    public static boolean isCoilMultiblock(ResourceLocation workstationId) {
        if (workstationId == null) return false;
        if (!initialized && !initializing) {
            initialize();
        }
        if (COIL_MULTIBLOCK_CONTROLLERS.contains(workstationId)) return true;

        var defStruct = com.gtceu.calcboard.CoreCatalogParts.Structures.getStructure(workstationId);
        if (defStruct != null && defStruct.supportsAbility("HEATING_COILS") && defStruct.coilSlotCount() > 0) {
            COIL_MULTIBLOCK_CONTROLLERS.add(workstationId);
            return true;
        }

        CoreMods.Adapter adapter = CoreMods.getAdapterForMod(workstationId.getNamespace());
        if (adapter != null && adapter.isCoilMultiblock(workstationId)) {
            COIL_MULTIBLOCK_CONTROLLERS.add(workstationId);
            return true;
        }

        return false;
    }

    public static void registerCoilCategory(ResourceLocation categoryId) {
        if (categoryId != null) {
            COIL_RECIPE_CATEGORIES.add(categoryId);
        }
    }

    public static boolean isCoilRecipeCategory(ResourceLocation categoryId) {
        if (categoryId == null) return false;
        if (!initialized && !initializing) {
            initialize();
        }
        return COIL_RECIPE_CATEGORIES.contains(categoryId);
    }

    public static boolean isTurbineMachine(ResourceLocation workstationId) {
        if (workstationId == null) return false;
        CoreMods.Adapter adapter = CoreMods.getAdapterForMod(workstationId.getNamespace());
        if (adapter != null && adapter.isCombustionEngine(workstationId)) {
            return false;
        }
        if (!initialized && !initializing) {
            initialize();
        }
        if (TURBINE_CONTROLLERS.contains(workstationId)) return true;

        ResourceLocation alias = getTurbineAlias(workstationId);
        if (alias != null && TURBINE_CONTROLLERS.contains(alias)) {
            registerTurbine(workstationId, null, null, 0.0);
            return true;
        }

        var def = com.gtceu.calcboard.CoreCatalogParts.Structures.getStructure(workstationId);
        if (def == null && alias != null) {
            def = com.gtceu.calcboard.CoreCatalogParts.Structures.getStructure(alias);
        }
        if (def != null && def.supportsAbility("ROTOR_HOLDER")) {
            if (!isCoilMultiblock(workstationId)) {
                if (adapter != null && adapter.hasTurbineSignature(workstationId, alias)) {
                    registerTurbine(workstationId, null, null, 0.0);
                    return true;
                }
            }
        }

        return false;
    }

    public static boolean isTurbineRecipeCategory(ResourceLocation categoryId) {
        if (categoryId == null) return false;
        if (ResourceLocation.tryParse("gtceu:combustion_generator").equals(categoryId)) {
            return false;
        }
        if (!initialized && !initializing) {
            initialize();
        }
        return TURBINE_RECIPE_CATEGORIES.contains(categoryId);
    }

    public static Set<ResourceLocation> getAllCoilCategories() {
        return java.util.Collections.unmodifiableSet(COIL_RECIPE_CATEGORIES);
    }

    public static Set<ResourceLocation> getAllTurbineControllers() {
        return java.util.Collections.unmodifiableSet(TURBINE_CONTROLLERS);
    }

    public static Set<ResourceLocation> getAllTurbineCategories() {
        return java.util.Collections.unmodifiableSet(TURBINE_RECIPE_CATEGORIES);
    }

    public static int getMaxHelixCount(ResourceLocation id) {
        if (id == null) return 0;
        if (!initialized && !initializing) {
            initialize();
        }
        return THREADING_MAX_HELIX_CAPACITY.getOrDefault(id, 0);
    }

    public static int getMaxHelixCount(CoreModelNode node) {
        if (node == null) return 0;
        if (!initialized && !initializing) {
            initialize();
        }
        if (node.getMachineIcon() != null) {
            return THREADING_MAX_HELIX_CAPACITY.getOrDefault(node.getMachineIcon(), 0);
        }
        return 0;
    }

    public static boolean isTurbine(ResourceLocation workstationId) {
        return isTurbineMachine(workstationId);
    }

    public static boolean isThreadingMultiblock(ResourceLocation id) {
        return getMaxHelixCount(id) > 0;
    }

    public static boolean inspectAndRegisterMachine(ResourceLocation id, Object def, ResourceLocation recipeCategoryId) {
        return Inspector.inspectAndRegisterMachine(id, def, recipeCategoryId);
    }

    public static ResourceLocation extractRecipeTypeId(Object rt) {
        return Inspector.extractRecipeTypeId(rt);
    }

    public static Iterable<?> getRegistryIterable(Object registry) {
        return Inspector.getRegistryIterable(registry);
    }

    /**
     * Low-level machine reflection inspector and modifier analyzer for multiblock detection.
     */
    public static final class Inspector {

        private static final Class<?> COIL_WORKABLE_CLS;
        private static final Class<?> THREADING_CAPABLE_CLS;
        private static final Class<?> THREADING_MODIFIER_CLS;
        private static final Class<?> START_THREADING_MOD_CLS;
        private static final Class<?> GT_MODIFIERS_CLS;
        private static final Class<?> GT_REGISTRIES_CLS;
        private static final Field RECIPE_TYPES_FIELD;

        static {
            ClassLoader cl = Inspector.class.getClassLoader();
            Class<?> coilCls = null;
            try {
                coilCls = Class.forName("com.gregtechceu.gtceu.api.machine.multiblock.CoilWorkableElectricMultiblockMachine", false, cl);
            } catch (ReflectiveOperationException | LinkageError ignored) {
                try {
                    coilCls = Class.forName("com.gregtechceu.gtceu.common.machine.multiblock.electric.CoilWorkableElectricMultiblockMachine", false, cl);
                } catch (ReflectiveOperationException | LinkageError ignored2) {}
            }
            COIL_WORKABLE_CLS = coilCls;

            Class<?> threadCls = null;
            try {
                threadCls = Class.forName("com.startechnology.start_core.machine.threading.StarTThreadingCapableMachine", false, cl);
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            THREADING_CAPABLE_CLS = threadCls;

            Class<?> threadModCls = null;
            try {
                threadModCls = Class.forName("com.startechnology.start_core.recipe.modifier.ThreadingMachineRecipeModifier", false, cl);
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            THREADING_MODIFIER_CLS = threadModCls;

            Class<?> startThreadModCls = null;
            try {
                startThreadModCls = Class.forName("com.startechnology.start_core.recipe.modifier.StartRecipeModifiers$Threading", false, cl);
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            START_THREADING_MOD_CLS = startThreadModCls;

            Class<?> modCls = null;
            try {
                modCls = Class.forName("com.gregtechceu.gtceu.api.recipe.modifier.GTRecipeModifiers", false, cl);
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            GT_MODIFIERS_CLS = modCls;

            Class<?> gtRegs = null;
            Field rtField = null;
            try {
                gtRegs = Class.forName("com.gregtechceu.gtceu.api.registry.GTRegistries", false, cl);
                rtField = gtRegs.getField("RECIPE_TYPES");
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            GT_REGISTRIES_CLS = gtRegs;
            RECIPE_TYPES_FIELD = rtField;
        }

        private Inspector() {}

        public static boolean inspectAndRegisterMachine(ResourceLocation id, Object def, ResourceLocation recipeCategoryId) {
            if (id == null) return false;
            if (def == null) {
                return registerFallbackFromCatalog(id);
            }

            Class<?> cls = def.getClass();
            Class<?> mCls = extractMachineClass(cls, def);
            boolean isMb = isMultiblockDefinition(cls, def, mCls, id);

            if (isMb) {
                CoreCatalogMultiblocks.registerMultiblock(id);
                detectAndRegisterCoilMultiblock(id, mCls, recipeCategoryId);
                detectAndRegisterParallelAndBatch(id, def, cls);
                detectAndRegisterLaserHatch(id);
                detectAndRegisterThreading(id, def, cls, mCls);
            }

            return isMb;
        }

        private static boolean registerFallbackFromCatalog(ResourceLocation id) {
            if (!CoreCatalogMultiblocks.isMultiblock(id) && CoreCatalogParts.Structures.getStructure(id) == null) {
                return false;
            }
            CoreCatalogMultiblocks.registerMultiblock(id);
            var defStruct = CoreCatalogParts.Structures.getStructure(id);
            if (defStruct != null && defStruct.supportsAbility("PARALLEL_HATCH")) {
                CoreCatalogMultiblocks.registerParallelHatchController(id);
            }
            return true;
        }

        public static Class<?> extractMachineClass(Class<?> cls, Object def) {
            try {
                Method mGetMachineClass = cls.getMethod("getMachineClass");
                mGetMachineClass.setAccessible(true);
                return (Class<?>) mGetMachineClass.invoke(def);
            } catch (ReflectiveOperationException | LinkageError ignored) {
                return null;
            }
        }

        public static boolean isMultiblockDefinition(Class<?> cls, Object def, Class<?> mCls, ResourceLocation id) {
            String clsName = cls.getName().toLowerCase(Locale.ROOT);
            String simpleName = cls.getSimpleName().toLowerCase(Locale.ROOT);
            if (simpleName.contains("multiblock") || clsName.contains("multiblock")) {
                return true;
            }

            try {
                Method mIsMb = cls.getMethod("isMultiblock");
                mIsMb.setAccessible(true);
                Object res = mIsMb.invoke(def);
                if (res instanceof Boolean b && b) return true;
            } catch (ReflectiveOperationException | LinkageError ignored) {}

            if (mCls != null) {
                String mClsName = mCls.getName().toLowerCase(Locale.ROOT);
                if (mClsName.contains("multiblock") || mClsName.contains("controller")) {
                    return true;
                }
            }

            return CoreCatalogParts.Structures.getStructure(id) != null;
        }

        public static void detectAndRegisterCoilMultiblock(ResourceLocation id, Class<?> mCls, ResourceLocation recipeCategoryId) {
            CoreMods.Adapter adapter = id != null ? CoreMods.getAdapterForMod(id.getNamespace()) : null;
            boolean adapterCoil = adapter != null && adapter.isCoilMultiblock(id);
            if (isCoilMachineClass(mCls)
                    || isCoilFromCatalog(id)
                    || adapterCoil) {
                CoreCatalogMultiblocks.registerCoilMultiblock(id, recipeCategoryId);
            }
        }

        public static boolean isCoilMachineClass(Class<?> mCls) {
            if (mCls == null || COIL_WORKABLE_CLS == null) return false;
            return COIL_WORKABLE_CLS.isAssignableFrom(mCls);
        }

        public static boolean isCoilFromCatalog(ResourceLocation id) {
            var defStruct = CoreCatalogParts.Structures.getStructure(id);
            return defStruct != null && defStruct.supportsAbility("HEATING_COILS") && defStruct.coilSlotCount() > 0;
        }

        public static void detectAndRegisterParallelAndBatch(ResourceLocation id, Object def, Class<?> cls) {
            if (CoreCatalogMultiblocks.isTurbineMachine(id)) return;

            boolean supportsParallel = hasParallelModifier(cls, def) || hasParallelFromCatalog(id);
            boolean supportsBatch = hasBatchModifier(cls, def);

            if (supportsParallel) CoreCatalogMultiblocks.registerParallelHatchController(id);
            if (supportsBatch) CoreCatalogMultiblocks.registerBatchModeController(id);
        }

        public static boolean hasParallelModifier(Class<?> cls, Object def) {
            return hasRecipeModifier(cls, def, "PARALLEL_HATCH");
        }

        public static boolean hasBatchModifier(Class<?> cls, Object def) {
            return hasRecipeModifier(cls, def, "BATCH_MODE");
        }

        public static boolean hasRecipeModifier(Class<?> cls, Object def, String targetName) {
            for (Method m : cls.getMethods()) {
                if (m.getParameterCount() != 0 || !isRecipeModifierGetter(m.getName())) continue;
                try {
                    m.setAccessible(true);
                    Object modifiers = m.invoke(def);
                    if (modifiers != null && containsRecipeModifier(modifiers, targetName)) {
                        return true;
                    }
                } catch (ReflectiveOperationException | LinkageError ignored) {}
            }
            return false;
        }

        private static boolean isRecipeModifierGetter(String name) {
            return name.equals("getRecipeModifiers") || name.equals("getRecipeModifier") || name.equals("recipeModifiers");
        }

        public static boolean hasParallelFromCatalog(ResourceLocation id) {
            var defStruct = CoreCatalogParts.Structures.getStructure(id);
            return defStruct != null && defStruct.supportsAbility("PARALLEL_HATCH");
        }

        public static void detectAndRegisterLaserHatch(ResourceLocation id) {
            var defStruct = CoreCatalogParts.Structures.getStructure(id);
            if (defStruct != null && (defStruct.supportsAbility("INPUT_LASER") || defStruct.supportsAbility("LASER_TARGET_HATCH") || defStruct.supportsAbility("LASER_SOURCE_HATCH"))) {
                CoreCatalogMultiblocks.registerLaserHatchController(id);
            }
        }

        public static void detectAndRegisterThreading(ResourceLocation id, Object def, Class<?> cls, Class<?> mCls) {
            boolean isThreading = isThreadingMachineClass(mCls) || hasThreadingModifier(cls, def) || isThreadingFromCatalog(id);
            if (!isThreading) return;

            int detectedHelixCount = detectHelixCountFromCatalog(id);
            CoreCatalogMultiblocks.registerThreadingMultiblock(id, detectedHelixCount > 0 ? detectedHelixCount : 8);
        }

        public static boolean isThreadingMachineClass(Class<?> mCls) {
            if (mCls == null) return false;
            if (THREADING_CAPABLE_CLS != null && THREADING_CAPABLE_CLS.isAssignableFrom(mCls)) {
                return true;
            }
            String simpleName = mCls.getSimpleName();
            return "StarTThreadingCapableMachine".equals(simpleName) || "ThreadingCapableMachine".equals(simpleName);
        }

        public static boolean hasThreadingModifier(Class<?> cls, Object def) {
            try {
                Method mGetModifiers = cls.getMethod("getRecipeModifiers");
                mGetModifiers.setAccessible(true);
                Object modifiers = mGetModifiers.invoke(def);
                if (modifiers != null) {
                    return containsThreadingModifier(modifiers);
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return false;
        }

        private static boolean containsThreadingModifier(Object modifiers) {
            if (modifiers instanceof Iterable<?> iterable) {
                return containsInIterable(iterable);
            }
            if (modifiers instanceof Object[] array) {
                return containsInArray(array);
            }
            return isThreadingModifier(modifiers);
        }

        private static boolean containsInIterable(Iterable<?> iterable) {
            for (Object item : iterable) {
                if (isThreadingModifier(item)) return true;
            }
            return false;
        }

        private static boolean containsInArray(Object[] array) {
            for (Object item : array) {
                if (isThreadingModifier(item)) return true;
            }
            return false;
        }

        private static boolean isThreadingModifier(Object modifier) {
            if (modifier == null) return false;
            Class<?> clazz = modifier.getClass();
            if (THREADING_MODIFIER_CLS != null && THREADING_MODIFIER_CLS.isAssignableFrom(clazz)) {
                return true;
            }
            if (START_THREADING_MOD_CLS != null && START_THREADING_MOD_CLS.isAssignableFrom(clazz)) {
                return true;
            }
            String simpleName = clazz.getSimpleName();
            String fullName = clazz.getName();
            return "ThreadingMachineRecipeModifier".equals(simpleName)
                    || "Threading".equals(simpleName)
                    || fullName.endsWith("StartRecipeModifiers$Threading")
                    || fullName.endsWith("$Threading");
        }

        public static boolean isThreadingFromCatalog(ResourceLocation id) {
            var defStruct = CoreCatalogParts.Structures.getStructure(id);
            if (defStruct == null) return false;

            if (defStruct.supportsAbility("THREADING") || defStruct.supportsAbility("THREADING_HELIX")) {
                return true;
            }
            return defStruct.candidateBlocks().stream().anyMatch(b ->
                    isHelixPart(b) || (b != null && "start_core".equals(b.getNamespace()) && "threading_controller".equals(b.getPath())));
        }

        public static int detectHelixCountFromCatalog(ResourceLocation id) {
            var defStruct = CoreCatalogParts.Structures.getStructure(id);
            if (defStruct == null) return 0;

            int count = 0;
            for (var part : defStruct.parts()) {
                if (part != null && part.itemId() != null && isHelixPart(part.itemId())) {
                    count = Math.max(count, part.amount());
                }
            }
            return count;
        }

        public static boolean isHelixPart(ResourceLocation itemId) {
            if (itemId == null) return false;
            return CoreModelTypes.ThreadingHelix.fromId(itemId) != null
                    || CoreModelTypes.ThreadingHelix.fromId(itemId.toString()) != null;
        }

        public static ResourceLocation extractRecipeTypeId(Object rt) {
            if (rt == null) return null;
            if (rt instanceof ResourceLocation rl) return rl;

            ResourceLocation loc = extractFromForgeRecipeTypes(rt);
            if (loc != null) return loc;

            ResourceLocation refLoc = extractRecipeTypeIdViaReflection(rt);
            if (refLoc != null) return refLoc;

            String str = rt.toString();
            if (str != null && str.contains(":")) {
                return ResourceLocation.tryParse(str);
            }
            return null;
        }

        private static ResourceLocation extractFromForgeRecipeTypes(Object rt) {
            if (rt instanceof net.minecraft.world.item.crafting.RecipeType<?> rType && net.minecraftforge.registries.ForgeRegistries.RECIPE_TYPES != null) {
                ResourceLocation loc = net.minecraftforge.registries.ForgeRegistries.RECIPE_TYPES.getKey(rType);
                if (loc != null && !loc.getPath().equals("air")) return loc;
            }
            return null;
        }

        private static ResourceLocation extractRecipeTypeIdViaReflection(Object rt) {
            ResourceLocation fromField = extractRegistryNameFromField(rt);
            if (fromField != null) return fromField;

            ResourceLocation fromMethod = extractRegistryNameFromMethod(rt);
            if (fromMethod != null) return fromMethod;

            return extractRegistryNameFromGTRegistry(rt);
        }

        private static ResourceLocation extractRegistryNameFromField(Object rt) {
            try {
                Field f = rt.getClass().getField("registryName");
                f.setAccessible(true);
                Object val = f.get(rt);
                if (val instanceof ResourceLocation rl) return rl;
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return null;
        }

        private static ResourceLocation extractRegistryNameFromMethod(Object rt) {
            for (String mName : new String[]{"getRegistryName", "getId"}) {
                try {
                    Method m = rt.getClass().getMethod(mName);
                    m.setAccessible(true);
                    Object idVal = m.invoke(rt);
                    if (idVal instanceof ResourceLocation rl) return rl;
                } catch (ReflectiveOperationException | LinkageError ignored) {}
            }
            return null;
        }

        private static ResourceLocation extractRegistryNameFromGTRegistry(Object rt) {
            if (RECIPE_TYPES_FIELD == null) return null;
            try {
                Object recipeTypesReg = RECIPE_TYPES_FIELD.get(null);
                if (recipeTypesReg != null) {
                    Method mGetKey = recipeTypesReg.getClass().getMethod("getKey", Object.class);
                    mGetKey.setAccessible(true);
                    Object k = mGetKey.invoke(recipeTypesReg, rt);
                    if (k instanceof ResourceLocation rl) return rl;
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return null;
        }

        public static Iterable<?> getRegistryIterable(Object registry) {
            if (registry == null) return null;
            if (registry instanceof Iterable<?> iterable) {
                return iterable;
            }
            try {
                Method valuesMethod = registry.getClass().getMethod("values");
                valuesMethod.setAccessible(true);
                Object result = valuesMethod.invoke(registry);
                if (result instanceof Iterable<?> iterable) {
                    return iterable;
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return null;
        }

        public static boolean containsRecipeModifier(Object modifiersObj, String targetName) {
            if (modifiersObj == null || targetName == null || GT_MODIFIERS_CLS == null) return false;
            try {
                Field f = GT_MODIFIERS_CLS.getField(targetName);
                f.setAccessible(true);
                Object targetModifier = f.get(null);
                if (targetModifier != null) {
                    return containsModifierObject(modifiersObj, targetModifier);
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return false;
        }

        private static boolean containsModifierObject(Object obj, Object target) {
            if (obj == null || target == null) return false;
            if (obj == target || obj.equals(target)) return true;

            if (obj instanceof Object[] arr) {
                for (Object item : arr) {
                    if (containsModifierObject(item, target)) return true;
                }
                return false;
            }

            if (obj instanceof Iterable<?> it) {
                for (Object item : it) {
                    if (containsModifierObject(item, target)) return true;
                }
                return false;
            }

            return inspectModifierFields(obj, target);
        }

        private static boolean inspectModifierFields(Object obj, Object target) {
            Class<?> cls = obj.getClass();
            while (cls != null && cls != Object.class) {
                for (Field f : cls.getDeclaredFields()) {
                    try {
                        f.setAccessible(true);
                        Object val = f.get(obj);
                        if (val != null && val != obj && isMatchingModifierValue(val, target)) {
                            return true;
                        }
                    } catch (ReflectiveOperationException | LinkageError ignored) {}
                }
                cls = cls.getSuperclass();
            }
            return false;
        }

        private static boolean isMatchingModifierValue(Object val, Object target) {
            if (val == target || val.equals(target)) return true;
            if (val instanceof Object[] || val instanceof Iterable<?>) {
                return containsModifierObject(val, target);
            }
            return false;
        }
    }
}
