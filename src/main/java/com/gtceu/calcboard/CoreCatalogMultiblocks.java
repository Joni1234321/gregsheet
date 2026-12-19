package com.gtceu.calcboard;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;

/**
 * What is known about multiblock controllers: coils, turbines, parallel and laser hatches, batch mode, steam,
 * threading and more. Mod adapters fill it in; the multiblock shapes fill in the rest when asked.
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
    private static final ResourceLocation COMBUSTION_GENERATOR = ResourceLocation.tryParse("gtceu:combustion_generator");
    private static final Set<ResourceLocation> STEAM_ORE_FACTORIES = Set.of(
            ResourceLocation.tryParse("gtceu:steam_ore_factory"),
            ResourceLocation.tryParse("gtceu:bronze_steam_ore_factory"),
            ResourceLocation.tryParse("gtceu:steel_steam_ore_factory")
    );
    private static volatile boolean initialized = false;
    private static volatile boolean initializing = false;

    /** Adds the controller to the set and marks it as a multiblock. */
    private static void addController(Set<ResourceLocation> set, ResourceLocation controllerId) {
        if (controllerId == null) return;
        set.add(controllerId);
        MULTIBLOCK_RECIPE_CONTROLLERS.add(controllerId);
    }

    /** Known from the registry, or learned from the multiblock's shape (and then remembered through {@code register}). */
    private static boolean knownOrShapeHas(ResourceLocation id, Set<ResourceLocation> known, String ability, Consumer<ResourceLocation> register) {
        if (known.contains(id)) return true;
        var def = CoreCatalogParts.Structures.getStructure(id);
        if (def == null || !def.supportsAbility(ability)) return false;
        register.accept(id);
        return true;
    }

    /** True if the machine icon or any workstation passes the test. */
    private static boolean anyMachine(ResourceLocation icon, List<ResourceLocation> workstations, Predicate<ResourceLocation> test) {
        if (icon != null && test.test(icon)) return true;
        if (workstations == null) return false;
        for (ResourceLocation ws : workstations) {
            if (ws != null && test.test(ws)) return true;
        }
        return false;
    }

    private static boolean isCombustionEngine(ResourceLocation id) {
        CoreMods.Adapter adapter = CoreMods.getAdapterForMod(id.getNamespace());
        return adapter != null && adapter.isCombustionEngine(id);
    }

    public static void registerMultiblock(ResourceLocation id) {
        if (id != null) MULTIBLOCK_RECIPE_CONTROLLERS.add(id);
    }

    public static void registerCoilMultiblock(ResourceLocation controllerId, ResourceLocation recipeCategoryId) {
        addController(COIL_MULTIBLOCK_CONTROLLERS, controllerId);
        if (recipeCategoryId != null) COIL_RECIPE_CATEGORIES.add(recipeCategoryId);
    }

    /** Registers the controller (and its large_/_large alias) and the recipe type. Combustion engines are not turbines. */
    public static void registerTurbine(ResourceLocation controllerId, ResourceLocation recipeCategoryId, CoreModelTypes.Voltage baseTier, double baseProduction) {
        if (controllerId != null) {
            if (isCombustionEngine(controllerId)) return;
            ResourceLocation alias = CoreCatalog.Turbines.getTurbineAlias(controllerId);
            for (ResourceLocation id : alias != null && !alias.equals(controllerId) ? List.of(controllerId, alias) : List.of(controllerId)) {
                addController(TURBINE_CONTROLLERS, id);
                CoreCatalog.Turbines.registerTurbineTierAndProduction(id, baseTier, baseProduction);
            }
        }
        if (recipeCategoryId != null && !COMBUSTION_GENERATOR.equals(recipeCategoryId)) {
            TURBINE_RECIPE_CATEGORIES.add(recipeCategoryId);
            CoreCatalog.Turbines.registerTurbineTierAndProduction(recipeCategoryId, baseTier, baseProduction);
        }
    }

    public static void registerBatchModeMultiblock(ResourceLocation controllerId) {
        addController(BATCH_MODE_CONTROLLERS, controllerId);
    }

    public static void registerBatchModeController(ResourceLocation controllerId) {
        registerBatchModeMultiblock(controllerId);
    }

    public static boolean supportsBatchMode(ResourceLocation controllerId) {
        return supportsBatchMode(controllerId, null);
    }

    public static void registerThroughputBoostingMultiblock(ResourceLocation controllerId) {
        addController(THROUGHPUT_BOOSTING_CONTROLLERS, controllerId);
    }

    public static boolean supportsThroughputBoosting(ResourceLocation controllerId) {
        if (controllerId == null) return false;
        ensureInitialized();
        return knownOrShapeHas(controllerId, THROUGHPUT_BOOSTING_CONTROLLERS, "THROUGHPUT_BOOSTING", CoreCatalogMultiblocks::registerThroughputBoostingMultiblock);
    }

    public static void registerBulkProcessingMultiblock(ResourceLocation controllerId) {
        addController(BULK_PROCESSING_CONTROLLERS, controllerId);
    }

    public static boolean supportsBulkProcessing(ResourceLocation controllerId) {
        if (controllerId == null) return false;
        ensureInitialized();
        return knownOrShapeHas(controllerId, BULK_PROCESSING_CONTROLLERS, "BULK_PROCESSING", CoreCatalogMultiblocks::registerBulkProcessingMultiblock);
    }

    public static void registerOverpressureMultiblock(ResourceLocation controllerId) {
        if (controllerId != null) OVERPRESSURE_CONTROLLERS.add(controllerId);
    }

    public static boolean supportsOverpressure(ResourceLocation controllerId) {
        if (controllerId == null) return false;
        ensureInitialized();
        return knownOrShapeHas(controllerId, OVERPRESSURE_CONTROLLERS, "OVERPRESSURE", CoreCatalogMultiblocks::registerOverpressureMultiblock);
    }

    public static void registerCoilParallelMultiblock(ResourceLocation controllerId) {
        addController(COIL_PARALLEL_CONTROLLERS, controllerId);
    }

    public static boolean isCoilParallelMultiblock(ResourceLocation controllerId) {
        if (controllerId == null) return false;
        ensureInitialized();
        return knownOrShapeHas(controllerId, COIL_PARALLEL_CONTROLLERS, "COIL_PARALLEL", CoreCatalogMultiblocks::registerCoilParallelMultiblock);
    }

    public static boolean isCoilParallelMultiblock(CoreModelNode node) {
        return node != null && anyMachine(node.getMachineIcon(), node.getAvailableWorkstations(), CoreCatalogMultiblocks::isCoilParallelMultiblock);
    }

    public static boolean isSteamOreFactory(CoreModelNode node) {
        return node != null && anyMachine(node.getMachineIcon(), node.getAvailableWorkstations(), STEAM_ORE_FACTORIES::contains);
    }

    public static void registerParallelHatchMultiblock(ResourceLocation controllerId) {
        addController(PARALLEL_HATCH_CONTROLLERS, controllerId);
    }

    public static void registerParallelHatchController(ResourceLocation controllerId) {
        registerParallelHatchMultiblock(controllerId);
    }

    public static void registerLaserHatchMultiblock(ResourceLocation controllerId) {
        addController(LASER_HATCH_CONTROLLERS, controllerId);
    }

    public static void registerLaserHatchController(ResourceLocation controllerId) {
        registerLaserHatchMultiblock(controllerId);
    }

    public static void registerSteamMultiblock(ResourceLocation controllerId, int defaultParallel) {
        registerSteamMultiblock(controllerId, defaultParallel, 64.0);
    }

    public static void registerSteamMultiblock(ResourceLocation controllerId, int defaultParallel, double steamDrainRate) {
        if (controllerId == null) return;
        addController(STEAM_MULTIBLOCKS, controllerId);
        DEFAULT_MULTIBLOCK_PARALLELS.put(controllerId, defaultParallel);
        if (steamDrainRate > 0) STEAM_MULTIBLOCK_CONSUMPTIONS.put(controllerId, steamDrainRate);
    }

    public static void registerThreadingMultiblock(ResourceLocation controllerId, int maxHelixCount) {
        if (controllerId != null && maxHelixCount > 0) {
            THREADING_MAX_HELIX_CAPACITY.put(controllerId, maxHelixCount);
            MULTIBLOCK_RECIPE_CONTROLLERS.add(controllerId);
        }
    }

    public static void registerPerfectOverclockMachine(ResourceLocation controllerId) {
        if (controllerId != null) PERFECT_OVERCLOCK_MACHINES.add(controllerId);
    }

    public static void unregisterPerfectOverclockMachine(ResourceLocation controllerId) {
        if (controllerId != null) PERFECT_OVERCLOCK_MACHINES.remove(controllerId);
    }

    public static boolean isPerfectOverclockMachine(ResourceLocation id) {
        if (id == null) return false;
        ensureInitialized();
        if (PERFECT_OVERCLOCK_MACHINES.contains(id)) return true;
        CoreMods.Adapter adapter = CoreMods.getAdapterForMod(id.getNamespace());
        return adapter != null && adapter.hasNativePerfectOverclock(id);
    }

    private static void registerBaselineSteamMultiblocks() {
        for (String id : List.of("steam_grinder", "steam_oven", "steam_compressor", "steam_hammer", "steam_alloy_smelter",
                "steam_purifier", "steam_rock_breaker", "steam_kiln")) {
            registerSteamMultiblock(ResourceLocation.tryParse("gtceu:" + id), 8);
        }
        for (ResourceLocation id : STEAM_ORE_FACTORIES) registerSteamMultiblock(id, 6);
    }

    public static void registerDefaultParallel(ResourceLocation controllerId, int defaultParallel) {
        if (controllerId != null && defaultParallel > 1) DEFAULT_MULTIBLOCK_PARALLELS.put(controllerId, defaultParallel);
    }

    public static boolean isSteamMultiblock(ResourceLocation id) {
        return id != null && STEAM_MULTIBLOCKS.contains(id);
    }

    /** A multiblock with an energy hatch added runs on EU, not steam. */
    public static boolean isSteamMultiblock(CoreModelNode node) {
        if (node == null || !node.isMultiblock()) return false;
        if (node.getAddons() != null) {
            for (CoreCatalogAddon addon : node.getAddons()) {
                if (addon != null && addon.getCategory() == CoreCatalogAddon.Category.ENERGY_HATCH) return false;
            }
        }
        if (node.getMachineIcon() != null) return isSteamMultiblock(node.getMachineIcon());
        if (node.getSteamMode() != null && node.getSteamMode().isSteam()) return true;
        return isSteamMultiblock(node.getMultiblockWorkstation());
    }

    /** Steam use per tick; low pressure uses half. */
    public static double getSteamMultiblockConsumption(ResourceLocation id, CoreModelTypes.SteamMode mode) {
        boolean low = mode == CoreModelTypes.SteamMode.LOW_PRESSURE;
        if (id == null) return 32.0;
        Double customRate = STEAM_MULTIBLOCK_CONSUMPTIONS.get(id);
        if (customRate != null && customRate > 0) return low ? customRate / 2.0 : customRate;
        return low ? 32.0 : 64.0;
    }

    public static java.util.concurrent.CompletableFuture<Void> initializeAsync() {
        if (initialized || initializing) return java.util.concurrent.CompletableFuture.completedFuture(null);
        return java.util.concurrent.CompletableFuture.runAsync(() -> initialize(null), net.minecraft.Util.backgroundExecutor());
    }

    private static void initialize(Object rmObj) {
        if (initialized || initializing) return;
        synchronized (CoreCatalogMultiblocks.class) {
            if (initialized || initializing) return;
            initializing = true;
            try {
                CoreCatalog.Turbines.registerBaselineTurbines();
                CoreMods.Adapter gt = CoreMods.getAdapterForMod("gtceu");
                ResourceLocation lcr = ResourceLocation.tryParse("gtceu:large_chemical_reactor");
                if (gt != null && gt.hasNativePerfectOverclock(lcr)) registerPerfectOverclockMachine(lcr);
                registerBaselineSteamMultiblocks();
                try {
                    CoreCatalogParts.Structures.initialize();
                } catch (Throwable ignored) {}
                CoreMods.ViewerBridges.getActiveBridges().forEach(b -> b.discoverMultiblockControllers(MULTIBLOCK_RECIPE_CONTROLLERS::add));
                for (CoreMods.Adapter adapter : CoreMods.getAllLoadedAdapters()) {
                    try {
                        adapter.scanMultiblocks(rmObj);
                    } catch (Throwable t) {
                        CalcBoard.LOGGER.warn("[GTCalcBoard] [CoreCatalogMultiblocks] Adapter '{}' scanMultiblocks failed: {}", adapter.getModId(), t.getMessage());
                    }
                }
            } finally {
                initialized = true;
                initializing = false;
            }
        }
    }

    public static void reinitialize() {
        reinitialize(null);
    }

    /** Forgets everything and scans again; rmObj is the recipe viewer's recipe manager, if any. */
    public static void reinitialize(Object rmObj) {
        initialized = false;
        for (Collection<?> c : List.of(MULTIBLOCK_RECIPE_CONTROLLERS, COIL_MULTIBLOCK_CONTROLLERS, COIL_RECIPE_CATEGORIES, TURBINE_CONTROLLERS,
                TURBINE_RECIPE_CATEGORIES, BATCH_MODE_CONTROLLERS, THROUGHPUT_BOOSTING_CONTROLLERS, BULK_PROCESSING_CONTROLLERS,
                OVERPRESSURE_CONTROLLERS, PARALLEL_HATCH_CONTROLLERS, LASER_HATCH_CONTROLLERS, PERFECT_OVERCLOCK_MACHINES, STEAM_MULTIBLOCKS)) {
            c.clear();
        }
        CoreCatalog.Turbines.clear();
        DEFAULT_MULTIBLOCK_PARALLELS.clear();
        STEAM_MULTIBLOCK_CONSUMPTIONS.clear();
        THREADING_MAX_HELIX_CAPACITY.clear();
        initialize(rmObj);
    }

    private static void ensureInitialized() {
        if (!initialized || MULTIBLOCK_RECIPE_CONTROLLERS.isEmpty()) initialize(null);
    }

    /** Starts the scan unless it is done or running. */
    private static void initIfNeeded() {
        if (!initialized && !initializing) initialize(null);
    }

    public static boolean supportsLaserHatch(ResourceLocation machineIcon, List<ResourceLocation> availableWorkstations) {
        ensureInitialized();
        return anyMachine(machineIcon, availableWorkstations, LASER_HATCH_CONTROLLERS::contains);
    }

    /** A combustion engine as the machine never takes a rotor. */
    public static boolean supportsTurbineRotor(ResourceLocation machineIcon, List<ResourceLocation> availableWorkstations) {
        if (machineIcon != null && isCombustionEngine(machineIcon)) return false;
        return anyMachine(machineIcon, availableWorkstations, CoreCatalogMultiblocks::isTurbineMachine);
    }

    public static boolean supportsParallelHatch(ResourceLocation controllerId) {
        return supportsParallelHatch(controllerId, null, null);
    }

    public static boolean supportsParallelHatch(ResourceLocation machineIcon, List<ResourceLocation> availableWorkstations) {
        return supportsParallelHatch(machineIcon, availableWorkstations, null);
    }

    /** Checks the machine icon alone if there is one, else the workstations, then the recipe type. Turbines never do. */
    public static boolean supportsParallelHatch(ResourceLocation machineIcon, List<ResourceLocation> availableWorkstations, ResourceLocation categoryId) {
        ensureInitialized();
        Predicate<ResourceLocation> check = id -> id != null && !isTurbineMachine(id)
                && knownOrShapeHas(id, PARALLEL_HATCH_CONTROLLERS, "PARALLEL_HATCH", CoreCatalogMultiblocks::registerParallelHatchController);
        if (machineIcon != null) return check.test(machineIcon);
        if (availableWorkstations != null) {
            for (ResourceLocation ws : availableWorkstations) {
                if (check.test(ws)) return true;
            }
        }
        return categoryId != null && !isTurbineRecipeCategory(categoryId)
                && knownOrShapeHas(categoryId, PARALLEL_HATCH_CONTROLLERS, "PARALLEL_HATCH", CoreCatalogMultiblocks::registerParallelHatchController);
    }

    /** Checks the machine icon alone if there is one, else the workstations. */
    public static boolean supportsBatchMode(ResourceLocation machineIcon, List<ResourceLocation> availableWorkstations) {
        ensureInitialized();
        Predicate<ResourceLocation> check = id -> id != null
                && knownOrShapeHas(id, BATCH_MODE_CONTROLLERS, "BATCH_MODE", CoreCatalogMultiblocks::registerBatchModeMultiblock);
        if (machineIcon != null) return check.test(machineIcon);
        return availableWorkstations != null && availableWorkstations.stream().anyMatch(check);
    }

    public static int getDefaultParallel(ResourceLocation id) {
        if (id == null) return 1;
        initIfNeeded();
        return DEFAULT_MULTIBLOCK_PARALLELS.getOrDefault(id, 1);
    }

    public static int getDefaultParallel(CoreModelNode node) {
        if (node == null) return 1;
        if (node.getMachineIcon() != null) return getDefaultParallel(node.getMachineIcon());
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
        initIfNeeded();
        for (Set<ResourceLocation> set : List.of(MULTIBLOCK_RECIPE_CONTROLLERS, COIL_MULTIBLOCK_CONTROLLERS, PARALLEL_HATCH_CONTROLLERS,
                THROUGHPUT_BOOSTING_CONTROLLERS, BATCH_MODE_CONTROLLERS, STEAM_MULTIBLOCKS)) {
            if (set.contains(workstationId)) return true;
        }
        if (THREADING_MAX_HELIX_CAPACITY.containsKey(workstationId)) return true;
        if (CoreCatalogParts.Structures.getStructure(workstationId) != null) return true;
        CoreMods.Adapter adapter = CoreMods.getAdapterForMod(workstationId.getNamespace());
        if (adapter != null && adapter.isMultiblock(workstationId)) return true;
        String path = workstationId.getPath().toLowerCase(Locale.ROOT);
        return path.endsWith("fusion_reactor") || path.startsWith("auxiliary_fusion") || path.startsWith("auxiliary_booster");
    }

    public static boolean isCoilMultiblock(ResourceLocation workstationId) {
        if (workstationId == null) return false;
        initIfNeeded();
        if (COIL_MULTIBLOCK_CONTROLLERS.contains(workstationId)) return true;
        CoreMods.Adapter adapter = CoreMods.getAdapterForMod(workstationId.getNamespace());
        if (hasCoilsInShape(workstationId) || (adapter != null && adapter.isCoilMultiblock(workstationId))) {
            COIL_MULTIBLOCK_CONTROLLERS.add(workstationId);
            return true;
        }
        return false;
    }

    private static boolean hasCoilsInShape(ResourceLocation id) {
        var def = CoreCatalogParts.Structures.getStructure(id);
        return def != null && def.supportsAbility("HEATING_COILS") && def.coilSlotCount() > 0;
    }

    public static void registerCoilCategory(ResourceLocation categoryId) {
        if (categoryId != null) COIL_RECIPE_CATEGORIES.add(categoryId);
    }

    public static boolean isCoilRecipeCategory(ResourceLocation categoryId) {
        if (categoryId == null) return false;
        initIfNeeded();
        return COIL_RECIPE_CATEGORIES.contains(categoryId);
    }

    /** Registered turbines, their alias, or a shape with a rotor holder that the mod adapter confirms. */
    public static boolean isTurbineMachine(ResourceLocation workstationId) {
        if (workstationId == null) return false;
        CoreMods.Adapter adapter = CoreMods.getAdapterForMod(workstationId.getNamespace());
        if (adapter != null && adapter.isCombustionEngine(workstationId)) return false;
        initIfNeeded();
        if (TURBINE_CONTROLLERS.contains(workstationId)) return true;

        ResourceLocation alias = CoreCatalog.Turbines.getTurbineAlias(workstationId);
        if (alias != null && TURBINE_CONTROLLERS.contains(alias)) {
            registerTurbine(workstationId, null, null, 0.0);
            return true;
        }
        var def = CoreCatalogParts.Structures.getStructure(workstationId);
        if (def == null && alias != null) def = CoreCatalogParts.Structures.getStructure(alias);
        if (def != null && def.supportsAbility("ROTOR_HOLDER") && !isCoilMultiblock(workstationId)
                && adapter != null && adapter.hasTurbineSignature(workstationId, alias)) {
            registerTurbine(workstationId, null, null, 0.0);
            return true;
        }
        return false;
    }

    public static boolean isTurbineRecipeCategory(ResourceLocation categoryId) {
        if (categoryId == null || COMBUSTION_GENERATOR.equals(categoryId)) return false;
        initIfNeeded();
        return TURBINE_RECIPE_CATEGORIES.contains(categoryId);
    }

    public static Set<ResourceLocation> getAllCoilCategories() {
        return Collections.unmodifiableSet(COIL_RECIPE_CATEGORIES);
    }

    public static Set<ResourceLocation> getAllTurbineControllers() {
        return Collections.unmodifiableSet(TURBINE_CONTROLLERS);
    }

    public static Set<ResourceLocation> getAllTurbineCategories() {
        return Collections.unmodifiableSet(TURBINE_RECIPE_CATEGORIES);
    }

    public static int getMaxHelixCount(ResourceLocation id) {
        if (id == null) return 0;
        initIfNeeded();
        return THREADING_MAX_HELIX_CAPACITY.getOrDefault(id, 0);
    }

    public static int getMaxHelixCount(CoreModelNode node) {
        if (node == null) return 0;
        initIfNeeded();
        return node.getMachineIcon() != null ? THREADING_MAX_HELIX_CAPACITY.getOrDefault(node.getMachineIcon(), 0) : 0;
    }

    public static boolean isThreadingMultiblock(ResourceLocation id) {
        return getMaxHelixCount(id) > 0;
    }

    // ---- Reading GregTech machine definitions by reflection (GregTech and Star Technology are optional) ----

    private static final Class<?> COIL_WORKABLE_CLS = findClass(
            "com.gregtechceu.gtceu.api.machine.multiblock.CoilWorkableElectricMultiblockMachine",
            "com.gregtechceu.gtceu.common.machine.multiblock.electric.CoilWorkableElectricMultiblockMachine");
    private static final Class<?> THREADING_CAPABLE_CLS = findClass("com.startechnology.start_core.machine.threading.StarTThreadingCapableMachine");
    private static final Class<?> THREADING_MODIFIER_CLS = findClass("com.startechnology.start_core.recipe.modifier.ThreadingMachineRecipeModifier");
    private static final Class<?> START_THREADING_MOD_CLS = findClass("com.startechnology.start_core.recipe.modifier.StartRecipeModifiers$Threading");
    private static final Class<?> GT_MODIFIERS_CLS = findClass("com.gregtechceu.gtceu.api.recipe.modifier.GTRecipeModifiers");
    private static final Field RECIPE_TYPES_FIELD;

    static {
        Field rtField = null;
        try {
            Class<?> gtRegs = findClass("com.gregtechceu.gtceu.api.registry.GTRegistries");
            if (gtRegs != null) rtField = gtRegs.getField("RECIPE_TYPES");
        } catch (ReflectiveOperationException | LinkageError ignored) {}
        RECIPE_TYPES_FIELD = rtField;
    }

    // Last, so every static field above is set before the built-in machines are registered.
    static {
        CoreCatalog.Turbines.registerBaselineTurbines();
        registerBaselineSteamMultiblocks();
    }

    /** The first of these classes that exists, without loading it; null if none. */
    private static Class<?> findClass(String... names) {
        for (String name : names) {
            try {
                return Class.forName(name, false, CoreCatalogMultiblocks.class.getClassLoader());
            } catch (ReflectiveOperationException | LinkageError ignored) {}
        }
        return null;
    }

    /** Calls a public no-argument method; null when it is missing or fails. */
    private static Object call(Object obj, String methodName) {
        try {
            Method m = obj.getClass().getMethod(methodName);
            m.setAccessible(true);
            return m.invoke(obj);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return null;
        }
    }

    /**
     * Works out from a machine definition (GregTech's, read by reflection) whether it is a multiblock and which
     * options it has, and registers them. Without a definition the known lists and shapes decide.
     */
    public static boolean inspectAndRegisterMachine(ResourceLocation id, Object def, ResourceLocation recipeCategoryId) {
        if (id == null) return false;
        if (def == null) {
            if (!isMultiblock(id) && CoreCatalogParts.Structures.getStructure(id) == null) return false;
            registerMultiblock(id);
            var defStruct = CoreCatalogParts.Structures.getStructure(id);
            if (defStruct != null && defStruct.supportsAbility("PARALLEL_HATCH")) registerParallelHatchController(id);
            return true;
        }

        Class<?> cls = def.getClass();
        Class<?> mCls = call(def, "getMachineClass") instanceof Class<?> c ? c : null;
        if (!isMultiblockDefinition(cls, def, mCls, id)) return false;

        registerMultiblock(id);
        CoreMods.Adapter adapter = CoreMods.getAdapterForMod(id.getNamespace());
        boolean adapterCoil = adapter != null && adapter.isCoilMultiblock(id);
        if ((mCls != null && COIL_WORKABLE_CLS != null && COIL_WORKABLE_CLS.isAssignableFrom(mCls)) || hasCoilsInShape(id) || adapterCoil) {
            registerCoilMultiblock(id, recipeCategoryId);
        }
        if (!isTurbineMachine(id)) {
            var shape = CoreCatalogParts.Structures.getStructure(id);
            boolean parallel = hasRecipeModifier(cls, def, "PARALLEL_HATCH") || (shape != null && shape.supportsAbility("PARALLEL_HATCH"));
            boolean batch = hasRecipeModifier(cls, def, "BATCH_MODE");
            if (parallel) registerParallelHatchController(id);
            if (batch) registerBatchModeController(id);
        }
        var shape = CoreCatalogParts.Structures.getStructure(id);
        if (shape != null && (shape.supportsAbility("INPUT_LASER") || shape.supportsAbility("LASER_TARGET_HATCH") || shape.supportsAbility("LASER_SOURCE_HATCH"))) {
            registerLaserHatchController(id);
        }
        if (isThreadingMachineClass(mCls) || hasThreadingModifier(def) || isThreadingFromCatalog(id)) {
            int helixes = detectHelixCountFromCatalog(id);
            registerThreadingMultiblock(id, helixes > 0 ? helixes : 8);
        }
        return true;
    }

    private static boolean isMultiblockDefinition(Class<?> cls, Object def, Class<?> mCls, ResourceLocation id) {
        if (cls.getSimpleName().toLowerCase(Locale.ROOT).contains("multiblock") || cls.getName().toLowerCase(Locale.ROOT).contains("multiblock")) return true;
        if (call(def, "isMultiblock") instanceof Boolean b && b) return true;
        if (mCls != null) {
            String mClsName = mCls.getName().toLowerCase(Locale.ROOT);
            if (mClsName.contains("multiblock") || mClsName.contains("controller")) return true;
        }
        return CoreCatalogParts.Structures.getStructure(id) != null;
    }

    /** Looks for GTRecipeModifiers.{targetName} among the definition's recipe modifiers. */
    private static boolean hasRecipeModifier(Class<?> cls, Object def, String targetName) {
        for (Method m : cls.getMethods()) {
            String name = m.getName();
            if (m.getParameterCount() != 0 || !(name.equals("getRecipeModifiers") || name.equals("getRecipeModifier") || name.equals("recipeModifiers"))) continue;
            try {
                m.setAccessible(true);
                Object modifiers = m.invoke(def);
                if (modifiers != null && containsRecipeModifier(modifiers, targetName)) return true;
            } catch (ReflectiveOperationException | LinkageError ignored) {}
        }
        return false;
    }

    private static boolean isThreadingMachineClass(Class<?> mCls) {
        if (mCls == null) return false;
        if (THREADING_CAPABLE_CLS != null && THREADING_CAPABLE_CLS.isAssignableFrom(mCls)) return true;
        String simpleName = mCls.getSimpleName();
        return "StarTThreadingCapableMachine".equals(simpleName) || "ThreadingCapableMachine".equals(simpleName);
    }

    private static boolean hasThreadingModifier(Object def) {
        Object modifiers = call(def, "getRecipeModifiers");
        if (modifiers == null) return false;
        if (modifiers instanceof Iterable<?> iterable) {
            for (Object item : iterable) {
                if (isThreadingModifier(item)) return true;
            }
            return false;
        }
        if (modifiers instanceof Object[] array) return Arrays.stream(array).anyMatch(CoreCatalogMultiblocks::isThreadingModifier);
        return isThreadingModifier(modifiers);
    }

    private static boolean isThreadingModifier(Object modifier) {
        if (modifier == null) return false;
        Class<?> clazz = modifier.getClass();
        if (THREADING_MODIFIER_CLS != null && THREADING_MODIFIER_CLS.isAssignableFrom(clazz)) return true;
        if (START_THREADING_MOD_CLS != null && START_THREADING_MOD_CLS.isAssignableFrom(clazz)) return true;
        String simpleName = clazz.getSimpleName();
        return "ThreadingMachineRecipeModifier".equals(simpleName) || "Threading".equals(simpleName) || clazz.getName().endsWith("$Threading");
    }

    private static boolean isThreadingFromCatalog(ResourceLocation id) {
        var defStruct = CoreCatalogParts.Structures.getStructure(id);
        if (defStruct == null) return false;
        if (defStruct.supportsAbility("THREADING") || defStruct.supportsAbility("THREADING_HELIX")) return true;
        return defStruct.candidateBlocks().stream().anyMatch(b ->
                isHelixPart(b) || (b != null && "start_core".equals(b.getNamespace()) && "threading_controller".equals(b.getPath())));
    }

    private static int detectHelixCountFromCatalog(ResourceLocation id) {
        var defStruct = CoreCatalogParts.Structures.getStructure(id);
        if (defStruct == null) return 0;
        int count = 0;
        for (var part : defStruct.parts()) {
            if (part != null && part.itemId() != null && isHelixPart(part.itemId())) count = Math.max(count, part.amount());
        }
        return count;
    }

    private static boolean isHelixPart(ResourceLocation itemId) {
        return itemId != null && (CoreModelTypes.ThreadingHelix.fromId(itemId) != null || CoreModelTypes.ThreadingHelix.fromId(itemId.toString()) != null);
    }

    /** The id of a recipe type object from any mod: Forge registry, registryName field, getRegistryName/getId, GT registry, then toString. */
    public static ResourceLocation extractRecipeTypeId(Object rt) {
        if (rt == null) return null;
        if (rt instanceof ResourceLocation rl) return rl;
        if (rt instanceof net.minecraft.world.item.crafting.RecipeType<?> rType && net.minecraftforge.registries.ForgeRegistries.RECIPE_TYPES != null) {
            ResourceLocation loc = net.minecraftforge.registries.ForgeRegistries.RECIPE_TYPES.getKey(rType);
            if (loc != null && !loc.getPath().equals("air")) return loc;
        }
        try {
            Field f = rt.getClass().getField("registryName");
            f.setAccessible(true);
            if (f.get(rt) instanceof ResourceLocation rl) return rl;
        } catch (ReflectiveOperationException | LinkageError ignored) {}
        for (String mName : new String[]{"getRegistryName", "getId"}) {
            if (call(rt, mName) instanceof ResourceLocation rl) return rl;
        }
        if (RECIPE_TYPES_FIELD != null) {
            try {
                Object recipeTypesReg = RECIPE_TYPES_FIELD.get(null);
                if (recipeTypesReg != null) {
                    Method mGetKey = recipeTypesReg.getClass().getMethod("getKey", Object.class);
                    mGetKey.setAccessible(true);
                    if (mGetKey.invoke(recipeTypesReg, rt) instanceof ResourceLocation rl) return rl;
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {}
        }
        String str = rt.toString();
        return str != null && str.contains(":") ? ResourceLocation.tryParse(str) : null;
    }

    /** The registry itself if it is iterable, else its values(). */
    public static Iterable<?> getRegistryIterable(Object registry) {
        if (registry == null) return null;
        if (registry instanceof Iterable<?> iterable) return iterable;
        return call(registry, "values") instanceof Iterable<?> iterable ? iterable : null;
    }

    private static boolean containsRecipeModifier(Object modifiersObj, String targetName) {
        if (GT_MODIFIERS_CLS == null) return false;
        try {
            Field f = GT_MODIFIERS_CLS.getField(targetName);
            f.setAccessible(true);
            Object targetModifier = f.get(null);
            if (targetModifier != null) return containsModifierObject(modifiersObj, targetModifier);
        } catch (ReflectiveOperationException | LinkageError ignored) {}
        return false;
    }

    /** Searches arrays, iterables and the fields of wrapper objects for the target modifier. */
    private static boolean containsModifierObject(Object obj, Object target) {
        if (obj == null) return false;
        if (obj == target || obj.equals(target)) return true;
        if (obj instanceof Object[] arr) return Arrays.stream(arr).anyMatch(item -> containsModifierObject(item, target));
        if (obj instanceof Iterable<?> it) {
            for (Object item : it) {
                if (containsModifierObject(item, target)) return true;
            }
            return false;
        }
        for (Class<?> cls = obj.getClass(); cls != null && cls != Object.class; cls = cls.getSuperclass()) {
            for (Field f : cls.getDeclaredFields()) {
                try {
                    f.setAccessible(true);
                    Object val = f.get(obj);
                    if (val == null || val == obj) continue;
                    if (val == target || val.equals(target)) return true;
                    if ((val instanceof Object[] || val instanceof Iterable<?>) && containsModifierObject(val, target)) return true;
                } catch (ReflectiveOperationException | LinkageError ignored) {}
            }
        }
        return false;
    }
}
