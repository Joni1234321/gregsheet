package com.gtceu.calcboard.core
import com.gtceu.calcboard.CalcBoardMod
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.Reflect
import com.gtceu.calcboard.core.CoreUtil.has
import com.gtceu.calcboard.core.CoreUtil.id
import java.util.Collections
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.crafting.RecipeType
import net.minecraftforge.registries.ForgeRegistries
/**
 * What is known about multiblock controllers: coils, turbines, parallel and laser hatches, batch mode, steam,
 * threading and more. Mod adapters fill it in; the multiblock shapes fill in the rest when asked.
 */
object CoreCatalogMultiblocks {
    val MULTIBLOCK_RECIPE_CONTROLLERS: MutableSet<ResourceLocation> = ConcurrentHashMap.newKeySet()
    val COIL_MULTIBLOCK_CONTROLLERS: MutableSet<ResourceLocation> = ConcurrentHashMap.newKeySet()
    val COIL_RECIPE_CATEGORIES: MutableSet<ResourceLocation> = ConcurrentHashMap.newKeySet()
    val TURBINE_CONTROLLERS: MutableSet<ResourceLocation> = ConcurrentHashMap.newKeySet()
    val TURBINE_RECIPE_CATEGORIES: MutableSet<ResourceLocation> = ConcurrentHashMap.newKeySet()
    val BATCH_MODE_CONTROLLERS: MutableSet<ResourceLocation> = ConcurrentHashMap.newKeySet()
    val THROUGHPUT_BOOSTING_CONTROLLERS: MutableSet<ResourceLocation> = ConcurrentHashMap.newKeySet()
    val BULK_PROCESSING_CONTROLLERS: MutableSet<ResourceLocation> = ConcurrentHashMap.newKeySet()
    val OVERPRESSURE_CONTROLLERS: MutableSet<ResourceLocation> = ConcurrentHashMap.newKeySet()
    val COIL_PARALLEL_CONTROLLERS: MutableSet<ResourceLocation> = ConcurrentHashMap.newKeySet()
    val PARALLEL_HATCH_CONTROLLERS: MutableSet<ResourceLocation> = ConcurrentHashMap.newKeySet()
    val LASER_HATCH_CONTROLLERS: MutableSet<ResourceLocation> = ConcurrentHashMap.newKeySet()
    val PERFECT_OVERCLOCK_MACHINES: MutableSet<ResourceLocation> = ConcurrentHashMap.newKeySet()
    val STEAM_MULTIBLOCKS: MutableSet<ResourceLocation> = ConcurrentHashMap.newKeySet()
    val STEAM_MULTIBLOCK_CONSUMPTIONS: MutableMap<ResourceLocation, Double> = ConcurrentHashMap()
    val THREADING_MAX_HELIX_CAPACITY: MutableMap<ResourceLocation, Int> = ConcurrentHashMap()
    val DEFAULT_MULTIBLOCK_PARALLELS: MutableMap<ResourceLocation, Int> = ConcurrentHashMap()
    val COMBUSTION_GENERATOR = id("gtceu:combustion_generator")
    val STEAM_ORE_FACTORIES = setOfNotNull(id("gtceu:steam_ore_factory"), id("gtceu:bronze_steam_ore_factory"), id("gtceu:steel_steam_ore_factory"))
    @Volatile var initialized = Toggle.OFF
    @Volatile var initializing = Toggle.OFF

    /** Adds the controller to the set and marks it as a multiblock. */
    fun addController(set: MutableSet<ResourceLocation>, controllerId: ResourceLocation) {
        set.add(controllerId)
        MULTIBLOCK_RECIPE_CONTROLLERS.add(controllerId)
    }

    /** Known from the registry, or learned from the multiblock's shape (and then remembered through `register`). */
    fun knownOrShapeHas(machineId: ResourceLocation?, known: Set<ResourceLocation>, ability: String, register: (ResourceLocation) -> Unit): Boolean {
        if (machineId == null) return false
        ensureInitialized()
        if (known.contains(machineId)) return true
        val def = CoreCatalogParts.Structures.getStructure(machineId)
        if (def == null || !def.supportsAbility(ability)) return false
        register(machineId)
        return true
    }

    /** True if the machine icon or any workstation passes the test. */
    fun anyMachine(icon: ResourceLocation?, workstations: List<ResourceLocation?>?, test: (ResourceLocation) -> Boolean): Boolean {
        if (icon != null && test(icon)) return true
        if (workstations == null) return false
        for (ws in workstations) { if (ws != null && test(ws)) return true }
        return false
    }

    fun isCombustionEngine(machineId: ResourceLocation) = CoreMods.getAdapterForModId(machineId.namespace).isCombustionEngine(machineId)
    @JvmStatic fun registerMultiblock(controllerId: ResourceLocation) { MULTIBLOCK_RECIPE_CONTROLLERS.add(controllerId) }

    @JvmStatic fun registerCoilMultiblock(controllerId: ResourceLocation, recipeCategoryId: ResourceLocation?) {
        addController(COIL_MULTIBLOCK_CONTROLLERS, controllerId)
        if (recipeCategoryId != null) COIL_RECIPE_CATEGORIES.add(recipeCategoryId)
    }

    /** Registers the controller (and its large_/_large alias) and the recipe type. Combustion engines are not turbines. */
    @JvmStatic fun registerTurbine(controllerId: ResourceLocation?, recipeCategoryId: ResourceLocation?, baseTier: CoreModelTypes.Voltage?, baseProduction: Double) {
        if (controllerId != null) {
            if (isCombustionEngine(controllerId)) return
            val alias = CoreCatalog.Turbines.getTurbineAlias(controllerId)
            for (rl in if (alias != null && alias != controllerId) listOf(controllerId, alias) else listOf(controllerId)) {
                addController(TURBINE_CONTROLLERS, rl)
                CoreCatalog.Turbines.registerTurbineTierAndProduction(rl, baseTier, baseProduction)
            }
        }
        if (recipeCategoryId != null && COMBUSTION_GENERATOR != recipeCategoryId) {
            TURBINE_RECIPE_CATEGORIES.add(recipeCategoryId)
            CoreCatalog.Turbines.registerTurbineTierAndProduction(recipeCategoryId, baseTier, baseProduction)
        }
    }

    @JvmStatic fun registerBatchModeMultiblock(controllerId: ResourceLocation) { addController(BATCH_MODE_CONTROLLERS, controllerId) }
    @JvmStatic fun registerThroughputBoostingMultiblock(controllerId: ResourceLocation) { addController(THROUGHPUT_BOOSTING_CONTROLLERS, controllerId) }
    @JvmStatic fun supportsThroughputBoosting(controllerId: ResourceLocation?) = knownOrShapeHas(controllerId, THROUGHPUT_BOOSTING_CONTROLLERS, "THROUGHPUT_BOOSTING") { registerThroughputBoostingMultiblock(it) }
    @JvmStatic fun registerBulkProcessingMultiblock(controllerId: ResourceLocation) { addController(BULK_PROCESSING_CONTROLLERS, controllerId) }
    @JvmStatic fun supportsBulkProcessing(controllerId: ResourceLocation?) = knownOrShapeHas(controllerId, BULK_PROCESSING_CONTROLLERS, "BULK_PROCESSING") { registerBulkProcessingMultiblock(it) }
    @JvmStatic fun registerOverpressureMultiblock(controllerId: ResourceLocation) { OVERPRESSURE_CONTROLLERS.add(controllerId) }
    @JvmStatic fun supportsOverpressure(controllerId: ResourceLocation?) = knownOrShapeHas(controllerId, OVERPRESSURE_CONTROLLERS, "OVERPRESSURE") { registerOverpressureMultiblock(it) }
    @JvmStatic fun registerCoilParallelMultiblock(controllerId: ResourceLocation) { addController(COIL_PARALLEL_CONTROLLERS, controllerId) }
    @JvmStatic fun isCoilParallelMultiblock(controllerId: ResourceLocation?) = knownOrShapeHas(controllerId, COIL_PARALLEL_CONTROLLERS, "COIL_PARALLEL") { registerCoilParallelMultiblock(it) }
    @JvmStatic fun isCoilParallelMultiblock(node: CoreModelNode): Boolean = anyMachine(node.machineIcon, node.availableWorkstations) { isCoilParallelMultiblock(it) }
    @JvmStatic fun isSteamOreFactory(node: CoreModelNode): Boolean = anyMachine(node.machineIcon, node.availableWorkstations) { STEAM_ORE_FACTORIES.contains(it) }
    @JvmStatic fun registerParallelHatchMultiblock(controllerId: ResourceLocation) { addController(PARALLEL_HATCH_CONTROLLERS, controllerId) }
    @JvmStatic fun registerLaserHatchMultiblock(controllerId: ResourceLocation) { addController(LASER_HATCH_CONTROLLERS, controllerId) }

    @JvmStatic @JvmOverloads fun registerSteamMultiblock(controllerId: ResourceLocation, defaultParallel: Int, steamDrainRate: Double = 64.0) {
        addController(STEAM_MULTIBLOCKS, controllerId)
        DEFAULT_MULTIBLOCK_PARALLELS[controllerId] = defaultParallel
        if (steamDrainRate > 0) STEAM_MULTIBLOCK_CONSUMPTIONS[controllerId] = steamDrainRate
    }

    @JvmStatic fun registerThreadingMultiblock(controllerId: ResourceLocation, maxHelixCount: Int) {
        THREADING_MAX_HELIX_CAPACITY[controllerId] = maxHelixCount
        MULTIBLOCK_RECIPE_CONTROLLERS.add(controllerId)
    }

    @JvmStatic fun registerPerfectOverclockMachine(controllerId: ResourceLocation) { PERFECT_OVERCLOCK_MACHINES.add(controllerId) }

    @JvmStatic fun isPerfectOverclockMachine(machineId: ResourceLocation?): Boolean {
        if (machineId == null) return false
        ensureInitialized()
        return PERFECT_OVERCLOCK_MACHINES.contains(machineId) || CoreMods.getAdapterForModId(machineId.namespace).hasNativePerfectOverclock(machineId)
    }

    fun registerBaselineSteamMultiblocks() {
        for (name in listOf("steam_grinder", "steam_oven", "steam_compressor", "steam_hammer", "steam_alloy_smelter", "steam_purifier", "steam_rock_breaker", "steam_kiln")) { registerSteamMultiblock(id("gtceu:$name")!!, 8) }
        for (rl in STEAM_ORE_FACTORIES) registerSteamMultiblock(rl, 6)
    }

    @JvmStatic fun registerDefaultParallel(controllerId: ResourceLocation, defaultParallel: Int) { if (defaultParallel > 1) DEFAULT_MULTIBLOCK_PARALLELS[controllerId] = defaultParallel }
    @JvmStatic fun isSteamMultiblock(machineId: ResourceLocation?) = machineId != null && STEAM_MULTIBLOCKS.contains(machineId)

    /** A multiblock with an energy hatch added runs on EU, not steam. */
    @JvmStatic fun isSteamMultiblock(node: CoreModelNode): Boolean {
        if (!node.isMultiblock) return false
        for (addon in node.addons) { if (addon.category === CoreCatalogAddon.Category.ENERGY_HATCH) return false }
        if (node.machineIcon != null) return isSteamMultiblock(node.machineIcon)
        return node.steamMode.isSteam || isSteamMultiblock(node.multiblockWorkstation)
    }

    /** Steam use per tick; low pressure uses half. */
    @JvmStatic fun getSteamMultiblockConsumption(machineId: ResourceLocation?, mode: CoreModelTypes.SteamMode?): Double {
        if (machineId == null) return 32.0
        val customRate = STEAM_MULTIBLOCK_CONSUMPTIONS[machineId]
        if (customRate != null) return if (mode == CoreModelTypes.SteamMode.LOW_PRESSURE) customRate / 2.0 else customRate
        return if (mode == CoreModelTypes.SteamMode.LOW_PRESSURE) 32.0 else 64.0
    }

    @JvmStatic fun initializeAsync(): CompletableFuture<Void> {
        if (initialized == Toggle.ON || initializing == Toggle.ON) return CompletableFuture.completedFuture(null)
        return CompletableFuture.runAsync({ initialize(null) }, net.minecraft.Util.backgroundExecutor())
    }

    fun initialize(rmObj: Any?) {
        if (initialized == Toggle.ON || initializing == Toggle.ON) return
        synchronized(this) {
            if (initialized == Toggle.ON || initializing == Toggle.ON) return
            initializing = Toggle.ON
            try {
                CoreCatalog.Turbines.registerBaselineTurbines()
                val lcr = id("gtceu:large_chemical_reactor")!!
                if (CoreMods.getAdapterForModId("gtceu").hasNativePerfectOverclock(lcr)) registerPerfectOverclockMachine(lcr)
                registerBaselineSteamMultiblocks()
                CoreCatalogParts.Structures.initialize()
                CoreMods.ViewerBridges.getActiveBridges().forEach { b -> b.discoverMultiblockControllers { MULTIBLOCK_RECIPE_CONTROLLERS.add(it) } }
                for (adapter in CoreMods.getAllLoadedAdapters()) {
                    try { adapter.scanMultiblocks(rmObj) } catch (t: Throwable) {
                        CalcBoardMod.LOGGER.warn("[GTCalcBoard] [CoreCatalogMultiblocks] Adapter '{}' scanMultiblocks failed: {}", adapter.modId, t.message)
                    }
                }
            } finally {
                initialized = Toggle.ON
                initializing = Toggle.OFF
            }
        }
    }

    /** Forgets everything and scans again; rmObj is the recipe viewer's recipe manager, if any. */
    @JvmStatic @JvmOverloads fun reinitialize(rmObj: Any? = null) {
        initialized = Toggle.OFF
        for (c in listOf(MULTIBLOCK_RECIPE_CONTROLLERS, COIL_MULTIBLOCK_CONTROLLERS, COIL_RECIPE_CATEGORIES, TURBINE_CONTROLLERS, TURBINE_RECIPE_CATEGORIES, BATCH_MODE_CONTROLLERS, THROUGHPUT_BOOSTING_CONTROLLERS, BULK_PROCESSING_CONTROLLERS, OVERPRESSURE_CONTROLLERS, PARALLEL_HATCH_CONTROLLERS, LASER_HATCH_CONTROLLERS, PERFECT_OVERCLOCK_MACHINES, STEAM_MULTIBLOCKS)) { c.clear() }
        CoreCatalog.Turbines.clear()
        DEFAULT_MULTIBLOCK_PARALLELS.clear()
        STEAM_MULTIBLOCK_CONSUMPTIONS.clear()
        THREADING_MAX_HELIX_CAPACITY.clear()
        initialize(rmObj)
    }

    fun ensureInitialized() { if (initialized == Toggle.OFF || MULTIBLOCK_RECIPE_CONTROLLERS.isEmpty()) initialize(null) }
    /** Starts the scan unless it is done or running. */
    fun initIfNeeded() { if (initialized == Toggle.OFF && initializing == Toggle.OFF) initialize(null) }

    @JvmStatic fun supportsLaserHatch(machineIcon: ResourceLocation?, availableWorkstations: List<ResourceLocation?>?): Boolean {
        ensureInitialized()
        return anyMachine(machineIcon, availableWorkstations) { LASER_HATCH_CONTROLLERS.contains(it) }
    }

    /** A combustion engine as the machine never takes a rotor. */
    @JvmStatic fun supportsTurbineRotor(machineIcon: ResourceLocation?, availableWorkstations: List<ResourceLocation?>?): Boolean {
        if (machineIcon != null && isCombustionEngine(machineIcon)) return false
        return anyMachine(machineIcon, availableWorkstations) { isTurbineMachine(it) }
    }

    /** Checks the machine icon alone if there is one, else the workstations, then the recipe type. Turbines never do. */
    @JvmStatic @JvmOverloads fun supportsParallelHatch(machineIcon: ResourceLocation?, availableWorkstations: List<ResourceLocation?>? = null, categoryId: ResourceLocation? = null): Boolean {
        ensureInitialized()
        val check = { rl: ResourceLocation? -> rl != null && !isTurbineMachine(rl) && knownOrShapeHas(rl, PARALLEL_HATCH_CONTROLLERS, "PARALLEL_HATCH") { registerParallelHatchMultiblock(it) } }
        if (machineIcon != null) return check(machineIcon)
        if (availableWorkstations != null && availableWorkstations.any(check)) return true
        return categoryId != null && !isTurbineRecipeCategory(categoryId) && knownOrShapeHas(categoryId, PARALLEL_HATCH_CONTROLLERS, "PARALLEL_HATCH") { registerParallelHatchMultiblock(it) }
    }

    /** Checks the machine icon alone if there is one, else the workstations. */
    @JvmStatic @JvmOverloads fun supportsBatchMode(machineIcon: ResourceLocation?, availableWorkstations: List<ResourceLocation?>? = null): Boolean {
        ensureInitialized()
        val check = { rl: ResourceLocation? -> knownOrShapeHas(rl, BATCH_MODE_CONTROLLERS, "BATCH_MODE") { registerBatchModeMultiblock(it) } }
        if (machineIcon != null) return check(machineIcon)
        return availableWorkstations != null && availableWorkstations.any(check)
    }

    @JvmStatic fun getDefaultParallel(machineId: ResourceLocation?): Int {
        if (machineId == null) return 1
        initIfNeeded()
        return DEFAULT_MULTIBLOCK_PARALLELS.getOrDefault(machineId, 1)
    }

    @JvmStatic fun getDefaultParallel(node: CoreModelNode): Int {
        if (node.machineIcon != null) return getDefaultParallel(node.machineIcon)
        for (ws in node.availableWorkstations) { getDefaultParallel(ws).let { if (it > 1) return it } }
        return 1
    }

    @JvmStatic fun getTurbineBaseTier(node: CoreModelNode) = CoreCatalog.Turbines.getTurbineBaseTier(node)
    @JvmStatic fun getTurbineBaseProduction(node: CoreModelNode) = CoreCatalog.Turbines.getTurbineBaseProduction(node)
    @JvmStatic fun requiresMinimumBaseTier(turbineId: ResourceLocation?) = CoreCatalog.Turbines.requiresMinimumBaseTier(turbineId)

    @JvmStatic fun getTurbineBaseTier(machineId: ResourceLocation?): CoreModelTypes.Voltage? {
        ensureInitialized()
        return CoreCatalog.Turbines.getTurbineBaseTier(machineId)
    }

    @JvmStatic fun getTurbineBaseProduction(machineId: ResourceLocation?): Double? {
        ensureInitialized()
        return CoreCatalog.Turbines.getTurbineBaseProduction(machineId)
    }

    @JvmStatic fun isMultiblock(workstationId: ResourceLocation?): Boolean {
        if (workstationId == null) return false
        initIfNeeded()
        for (set in listOf(MULTIBLOCK_RECIPE_CONTROLLERS, COIL_MULTIBLOCK_CONTROLLERS, PARALLEL_HATCH_CONTROLLERS, THROUGHPUT_BOOSTING_CONTROLLERS, BATCH_MODE_CONTROLLERS, STEAM_MULTIBLOCKS)) { if (set.contains(workstationId)) return true }
        if (THREADING_MAX_HELIX_CAPACITY.containsKey(workstationId)) return true
        if (CoreCatalogParts.Structures.getStructure(workstationId) != null) return true
        if (CoreMods.getAdapterForModId(workstationId.namespace).isMultiblock(workstationId)) return true
        val path = workstationId.path.lowercase()
        return path.endsWith("fusion_reactor") || path.startsWith("auxiliary_fusion") || path.startsWith("auxiliary_booster")
    }

    @JvmStatic fun isCoilMultiblock(workstationId: ResourceLocation?): Boolean {
        if (workstationId == null) return false
        initIfNeeded()
        if (COIL_MULTIBLOCK_CONTROLLERS.contains(workstationId)) return true
        if (hasCoilsInShape(workstationId) || CoreMods.getAdapterForModId(workstationId.namespace).isCoilMultiblock(workstationId)) {
            COIL_MULTIBLOCK_CONTROLLERS.add(workstationId)
            return true
        }
        return false
    }

    fun hasCoilsInShape(machineId: ResourceLocation): Boolean {
        val def = CoreCatalogParts.Structures.getStructure(machineId)
        return def != null && def.supportsAbility("HEATING_COILS") && def.coilSlotCount > 0
    }

    fun registerCoilCategory(categoryId: ResourceLocation) { COIL_RECIPE_CATEGORIES.add(categoryId) }

    @JvmStatic fun isCoilRecipeCategory(categoryId: ResourceLocation?): Boolean {
        if (categoryId == null) return false
        initIfNeeded()
        return COIL_RECIPE_CATEGORIES.contains(categoryId)
    }

    /** Registered turbines, their alias, or a shape with a rotor holder that the mod adapter confirms. */
    @JvmStatic fun isTurbineMachine(workstationId: ResourceLocation?): Boolean {
        if (workstationId == null) return false
        val adapter = CoreMods.getAdapterForModId(workstationId.namespace)
        if (adapter.isCombustionEngine(workstationId)) return false
        initIfNeeded()
        if (TURBINE_CONTROLLERS.contains(workstationId)) return true
        val alias = CoreCatalog.Turbines.getTurbineAlias(workstationId)
        if (alias != null && TURBINE_CONTROLLERS.contains(alias)) {
            registerTurbine(workstationId, null, null, 0.0)
            return true
        }
        val def = CoreCatalogParts.Structures.getStructure(workstationId) ?: alias?.let { CoreCatalogParts.Structures.getStructure(it) }
        if (def != null && def.supportsAbility("ROTOR_HOLDER") && !isCoilMultiblock(workstationId) && adapter.hasTurbineSignature(workstationId, alias)) {
            registerTurbine(workstationId, null, null, 0.0)
            return true
        }
        return false
    }

    @JvmStatic fun isTurbineRecipeCategory(categoryId: ResourceLocation?): Boolean {
        if (categoryId == null || COMBUSTION_GENERATOR == categoryId) return false
        initIfNeeded()
        return TURBINE_RECIPE_CATEGORIES.contains(categoryId)
    }

    fun getAllCoilCategories(): Set<ResourceLocation> = Collections.unmodifiableSet(COIL_RECIPE_CATEGORIES)
    @JvmStatic fun getAllTurbineControllers(): Set<ResourceLocation> = Collections.unmodifiableSet(TURBINE_CONTROLLERS)
    @JvmStatic fun getAllTurbineCategories(): Set<ResourceLocation> = Collections.unmodifiableSet(TURBINE_RECIPE_CATEGORIES)

    @JvmStatic fun getMaxHelixCount(machineId: ResourceLocation?): Int {
        if (machineId == null) return 0
        initIfNeeded()
        return THREADING_MAX_HELIX_CAPACITY.getOrDefault(machineId, 0)
    }

    @JvmStatic fun getMaxHelixCount(node: CoreModelNode): Int {
        initIfNeeded()
        return node.machineIcon?.let { THREADING_MAX_HELIX_CAPACITY.getOrDefault(it, 0) } ?: 0
    }

    @JvmStatic fun isThreadingMultiblock(machineId: ResourceLocation?) = getMaxHelixCount(machineId) > 0
    // ---- Reading GregTech machine definitions by reflection (GregTech and Star Technology are optional) ----
    val COIL_WORKABLE_CLS = Reflect.cls("com.gregtechceu.gtceu.api.machine.multiblock.CoilWorkableElectricMultiblockMachine", "com.gregtechceu.gtceu.common.machine.multiblock.electric.CoilWorkableElectricMultiblockMachine")
    val THREADING_CAPABLE_CLS = Reflect.cls("com.startechnology.start_core.machine.threading.StarTThreadingCapableMachine")
    val THREADING_MODIFIER_CLS = Reflect.cls("com.startechnology.start_core.recipe.modifier.ThreadingMachineRecipeModifier")
    val START_THREADING_MOD_CLS = Reflect.cls("com.startechnology.start_core.recipe.modifier.StartRecipeModifiers\$Threading")
    val GT_MODIFIERS_CLS = Reflect.cls("com.gregtechceu.gtceu.api.recipe.modifier.GTRecipeModifiers")
    val GT_REGISTRIES_CLS = Reflect.cls("com.gregtechceu.gtceu.api.registry.GTRegistries")

    // Last, so every static field above is set before the built-in machines are registered.
    init {
        CoreCatalog.Turbines.registerBaselineTurbines()
        registerBaselineSteamMultiblocks()
    }

    /**
     * Works out from a machine definition (GregTech's, read by reflection) whether it is a multiblock and which
     * options it has, and registers them. Without a definition the known lists and shapes decide.
     */
    @JvmStatic fun inspectAndRegisterMachine(machineId: ResourceLocation, def: Any?, recipeCategoryId: ResourceLocation?): Boolean {
        if (def == null) {
            if (!isMultiblock(machineId)) return false
            registerMultiblock(machineId)
            if (CoreCatalogParts.Structures.getStructure(machineId)?.supportsAbility("PARALLEL_HATCH") == true) registerParallelHatchMultiblock(machineId)
            return true
        }
        val mCls = Reflect.call(def, "getMachineClass") as? Class<*>
        if (!has(def.javaClass.name.lowercase(), "multiblock") && Reflect.call(def, "isMultiblock") != true && !(mCls != null && has(mCls.name.lowercase(), "multiblock", "controller")) && CoreCatalogParts.Structures.getStructure(machineId) == null) return false
        registerMultiblock(machineId)
        val adapterCoil = CoreMods.getAdapterForModId(machineId.namespace).isCoilMultiblock(machineId)
        if ((mCls != null && COIL_WORKABLE_CLS != null && COIL_WORKABLE_CLS.isAssignableFrom(mCls)) || hasCoilsInShape(machineId) || adapterCoil) { registerCoilMultiblock(machineId, recipeCategoryId) }
        val turbine = isTurbineMachine(machineId)
        val shape = CoreCatalogParts.Structures.getStructure(machineId)
        if (!turbine) {
            if (hasRecipeModifier(def, "PARALLEL_HATCH") || (shape != null && shape.supportsAbility("PARALLEL_HATCH"))) registerParallelHatchMultiblock(machineId)
            if (hasRecipeModifier(def, "BATCH_MODE")) registerBatchModeMultiblock(machineId)
        }
        if (shape != null && (shape.supportsAbility("INPUT_LASER") || shape.supportsAbility("LASER_TARGET_HATCH") || shape.supportsAbility("LASER_SOURCE_HATCH"))) { registerLaserHatchMultiblock(machineId) }
        val modifiers = Reflect.call(def, "getRecipeModifiers")
        val threadingClass = mCls != null && ((THREADING_CAPABLE_CLS != null && THREADING_CAPABLE_CLS.isAssignableFrom(mCls)) || mCls.simpleName in listOf("StarTThreadingCapableMachine", "ThreadingCapableMachine"))
        val threadingModifier = when (modifiers) { is Iterable<*> -> modifiers.any { isThreadingModifier(it) }; is Array<*> -> modifiers.any { isThreadingModifier(it) }; else -> isThreadingModifier(modifiers) }
        if (threadingClass || threadingModifier || isThreadingFromCatalog(machineId)) {
            val helixes = CoreCatalogParts.Structures.getStructure(machineId)?.parts?.filter { isHelixPart(it.itemId) }?.maxOfOrNull { it.amount } ?: 0
            registerThreadingMultiblock(machineId, if (helixes > 0) helixes else 8)
        }
        return true
    }

    /** Looks for GTRecipeModifiers.{targetName} among the definition's recipe modifiers. */
    fun hasRecipeModifier(def: Any, targetName: String): Boolean {
        val target = Reflect.getStatic(GT_MODIFIERS_CLS, targetName) ?: return false
        return arrayOf("getRecipeModifiers", "getRecipeModifier", "recipeModifiers").any { containsModifierObject(Reflect.call(def, it), target) }
    }

    fun isThreadingModifier(modifier: Any?): Boolean {
        if (modifier == null) return false
        val clazz = modifier.javaClass
        if (THREADING_MODIFIER_CLS != null && THREADING_MODIFIER_CLS.isAssignableFrom(clazz)) return true
        if (START_THREADING_MOD_CLS != null && START_THREADING_MOD_CLS.isAssignableFrom(clazz)) return true
        val simpleName = clazz.simpleName
        return "ThreadingMachineRecipeModifier" == simpleName || "Threading" == simpleName || clazz.name.endsWith("\$Threading")
    }

    fun isThreadingFromCatalog(machineId: ResourceLocation): Boolean {
        val defStruct = CoreCatalogParts.Structures.getStructure(machineId) ?: return false
        if (defStruct.supportsAbility("THREADING") || defStruct.supportsAbility("THREADING_HELIX")) return true
        return defStruct.candidateBlocks.any { b -> isHelixPart(b) || ("start_core" == b.namespace && "threading_controller" == b.path) }
    }

    fun isHelixPart(itemId: ResourceLocation?) = CoreModelTypes.ThreadingHelix.fromId(itemId) != null

    /** A recipe type's id from any mod: Forge registry, fields, getters, GT registry, then toString. */
    @JvmStatic fun extractRecipeTypeId(rt: Any?): ResourceLocation? {
        if (rt == null) return null
        if (rt is ResourceLocation) return rt
        if (rt is RecipeType<*> && ForgeRegistries.RECIPE_TYPES != null) {
            val loc = ForgeRegistries.RECIPE_TYPES.getKey(rt)
            if (loc != null && loc.path != "air") return loc
        }
        (Reflect.get(rt, "registryName") as? ResourceLocation)?.let { return it }
        for (mName in arrayOf("getRegistryName", "getId")) { (Reflect.call(rt, mName) as? ResourceLocation)?.let { return it } }
        (Reflect.call(Reflect.getStatic(GT_REGISTRIES_CLS, "RECIPE_TYPES"), "getKey", rt) as? ResourceLocation)?.let { return it }
        val str = rt.toString()
        return if (str.contains(":")) id(str) else null
    }

    /** The registry itself if it is iterable, else its values(). */
    @JvmStatic fun getRegistryIterable(registry: Any?): Iterable<*>? = registry as? Iterable<*> ?: Reflect.call(registry, "values") as? Iterable<*>

    /** Searches arrays, iterables and the fields of wrapper objects for the target modifier. */
    fun containsModifierObject(obj: Any?, target: Any): Boolean {
        if (obj == null) return false
        if (obj === target || obj == target) return true
        if (obj is Array<*>) return obj.any { containsModifierObject(it, target) }
        if (obj is Iterable<*>) return obj.any { containsModifierObject(it, target) }
        var cls: Class<*>? = obj.javaClass
        while (cls != null && cls != Any::class.java) {
            for (f in cls.declaredFields) {
                try {
                    f.setAccessible(true)
                    val v = f.get(obj)
                    if (v == null || v === obj) continue
                    if (v === target || v == target) return true
                    if ((v is Array<*> || v is Iterable<*>) && containsModifierObject(v, target)) return true
                } catch (ignored: ReflectiveOperationException) {} catch (ignored: LinkageError) {}
            }
            cls = cls.superclass
        }
        return false
    }
}
