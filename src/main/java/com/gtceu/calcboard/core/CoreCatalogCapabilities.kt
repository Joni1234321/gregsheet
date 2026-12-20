package com.gtceu.calcboard.core
import com.gtceu.calcboard.CalcBoardMod
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.Reflect
import com.gtceu.calcboard.core.CoreUtil.id
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import net.minecraft.resources.ResourceLocation
class CoreCatalogCapabilities {
    val capabilities: MutableMap<ResourceLocation, Capability> = ConcurrentHashMap()
    var baked = Toggle.OFF
    var currentBuilders: MutableMap<ResourceLocation, CategoryBuilder>? = null
    init { initTestDefaults() }

    fun getCapability(categoryId: ResourceLocation?): Capability {
        if (categoryId == null) return Capability.DEFAULT
        return capabilities[categoryId] ?: buildFallback(categoryId)
    }

    val isBaked get() = baked == Toggle.ON || !capabilities.isEmpty()

    @Synchronized fun reset() {
        capabilities.clear()
        baked = Toggle.OFF
        initTestDefaults()
    }

    /** During [bake] this returns the shared builder for the category; otherwise a throwaway one. */
    fun getOrCreateBuilder(categoryId: ResourceLocation?): CategoryBuilder {
        val builders = currentBuilders
        if (builders != null && categoryId != null) return builders.computeIfAbsent(categoryId) { CategoryBuilder(it) }
        return CategoryBuilder(categoryId)
    }

    /** Works out, for every recipe category, which machines can run it and what options they have. */
    @Synchronized fun bake(emiRecipeManager: Any?) {
        CalcBoardMod.LOGGER.info("[GTCalcBoard] [CoreCatalogCapabilities] Starting pre-baking capability matrix...")
        CoreCatalogMultiblocks.reinitialize(emiRecipeManager)
        val builders = HashMap<ResourceLocation, CategoryBuilder>()
        currentBuilders = builders
        CoreMods.ViewerBridges.getActiveBridges().forEach { bridge ->
            bridge.discoverCategoryWorkstations { catId, ws ->
                val b = getOrCreateBuilder(catId)
                b.addWorkstation(ws, if (CoreCatalogMultiblocks.inspectAndRegisterMachine(ws, Reflect.call(Reflect.getStatic(CoreCatalogMultiblocks.GT_REGISTRIES_CLS, "MACHINES"), "get", ws), catId)) Toggle.ON else Toggle.OFF)
                if (CoreCatalogMultiblocks.isCoilMultiblock(ws)) {
                    b.canUseCoils = Toggle.ON
                    CoreCatalogMultiblocks.registerCoilCategory(catId)
                }
                if (CoreCatalogMultiblocks.isTurbineMachine(ws) && CoreCatalogMultiblocks.isTurbineRecipeCategory(catId)) b.isTurbine = Toggle.ON
            }
        }
        for (adapter in CoreMods.getAllLoadedAdapters()) {
            try { adapter.enrichCapabilities(this, emiRecipeManager) } catch (e: Exception) {
                CalcBoardMod.LOGGER.warn("[GTCalcBoard] [CoreCatalogCapabilities] Adapter '{}' enrichCapabilities failed: {}", adapter.modId, e.message)
            }
        }
        for (catId in CoreCatalogMultiblocks.getAllCoilCategories()) {
            val b = getOrCreateBuilder(catId)
            b.canUseCoils = Toggle.ON
            b.hasMultiblockOption = Toggle.ON
        }
        for (catId in CoreCatalogMultiblocks.getAllTurbineCategories()) {
            val b = getOrCreateBuilder(catId)
            b.isTurbine = Toggle.ON
            b.hasMultiblockOption = Toggle.ON
            CoreCatalogMultiblocks.getTurbineBaseTier(catId)?.let { b.turbineBaseTier = it }
            CoreCatalogMultiblocks.getTurbineBaseProduction(catId)?.let { if (it > 0) b.turbineBaseProduction = it }
        }
        val newMap = builders.mapValuesTo(HashMap()) { it.value.build() }
        currentBuilders = null
        if (newMap.isEmpty()) {
            CalcBoardMod.LOGGER.info("[GTCalcBoard] [CoreCatalogCapabilities] Pre-baking deferred: recipe list not yet available.")
            return
        }
        capabilities.clear()
        capabilities.putAll(newMap)
        baked = Toggle.ON
        CalcBoardMod.LOGGER.info("[GTCalcBoard] [CoreCatalogCapabilities] Pre-baking completed successfully. Total baked categories: {}", capabilities.size)
    }

    /** A guess from the category id alone, for categories the bake did not see. */
    fun buildFallback(categoryId: ResourceLocation): Capability {
        val isCoil = CoreCatalogMultiblocks.isCoilRecipeCategory(categoryId)
        val isTurbine = CoreCatalogMultiblocks.isTurbineRecipeCategory(categoryId)
        val prod = if (isTurbine) CoreCatalogMultiblocks.getTurbineBaseProduction(categoryId) else null
        return Capability(categoryId, emptyList(), null, Toggle.ON, if (isCoil || isTurbine) Toggle.ON else Toggle.OFF, if (isCoil) Toggle.ON else Toggle.OFF, if (isTurbine) Toggle.ON else Toggle.OFF, if (isThermalNamespace(categoryId)) Toggle.ON else Toggle.OFF, Toggle.OFF, Toggle.OFF, null, null, if (isTurbine) CoreCatalogMultiblocks.getTurbineBaseTier(categoryId) else null, prod ?: 0.0)
    }

    /** Built-in categories, used in tests and until the recipe viewers have been read. Plain names are gtceu ids. */
    fun initTestDefaults() {
        for (cat in listOf("electric_blast_furnace", "pyrolyse_oven", "cracker", "multi_smelter")) { gt(cat, cat, Toggle.OFF, Toggle.ON, Toggle.ON, Toggle.OFF, null, 0.0, cat) }
        gt("large_chemical_reactor", "large_chemical_reactor", Toggle.OFF, Toggle.ON, Toggle.ON, Toggle.OFF, null, 0.0, "large_chemical_reactor", "extreme_chemical_reactor", "incomprehensible_chemical_reactor")
        gt("chemical_reactor", "chemical_reactor", Toggle.ON, Toggle.ON, Toggle.ON, Toggle.OFF, null, 0.0, "chemical_reactor", "large_chemical_reactor", "extreme_chemical_reactor", "incomprehensible_chemical_reactor")
        gt("alloy_blast_smelter", "alloy_blast_smelter", Toggle.OFF, Toggle.ON, Toggle.ON, Toggle.OFF, null, 0.0, "alloy_blast_smelter", "super_abs", "mega_abs", "ultimate_abs")
        for (cat in listOf("steam_turbine", "steam_turbine_fuels")) { gt(cat, "steam_large_turbine", Toggle.ON, Toggle.ON, Toggle.OFF, Toggle.ON, CoreModelTypes.Voltage.HV, 1024.0, "lv_steam_turbine", "mv_steam_turbine", "hv_steam_turbine", "steam_large_turbine", "large_steam_turbine") }
        for (cat in listOf("gas_turbine", "gas_turbine_fuels")) { gt(cat, "gas_large_turbine", Toggle.ON, Toggle.ON, Toggle.OFF, Toggle.ON, CoreModelTypes.Voltage.EV, 4096.0, "lv_gas_turbine", "mv_gas_turbine", "hv_gas_turbine", "gas_large_turbine", "large_gas_turbine") }
        for (cat in listOf("combustion_generator", "combustion_generator_fuels")) { gt(cat, "large_combustion_engine", Toggle.ON, Toggle.ON, Toggle.OFF, Toggle.OFF, CoreModelTypes.Voltage.EV, 4096.0, "lv_combustion", "mv_combustion", "hv_combustion", "large_combustion_engine", "extreme_combustion_engine") }
        for (cat in listOf("plasma_turbine", "plasma_generator_fuels")) { gt(cat, "plasma_large_turbine", Toggle.OFF, Toggle.ON, Toggle.OFF, Toggle.ON, CoreModelTypes.Voltage.IV, 16384.0, "plasma_large_turbine", "large_plasma_turbine", "supreme_plasma_turbine", "nyinsane_plasma_turbine") }
        val lapidary = id("thermal:dynamo_lapidary")!!
        add(Capability(id("thermal:lapidary_fuel"), listOf(lapidary), lapidary, Toggle.ON, Toggle.OFF, Toggle.OFF, Toggle.OFF, Toggle.ON, Toggle.OFF, Toggle.OFF, null, null, null, 0.0))
        gt("rock_filtrator", "rock_filtrator", Toggle.OFF, Toggle.ON, Toggle.OFF, Toggle.OFF, null, 0.0, "rock_filtrator")
        for (cat in listOf("macerator", "ore_crushing", "macerator_recycling")) steam(cat, "macerator", Toggle.ON, "large_macerator")
        steam("compressor", "compressor", Toggle.OFF)
        steam("alloy_smelter", "alloy_smelter", Toggle.ON, "combination_smelter")
        for (machine in listOf("extractor", "forge_hammer", "ore_washer", "rock_breaker")) steam(machine, machine, Toggle.OFF)
        gt("thermal_centrifuge", "lv_thermal_centrifuge", Toggle.ON, Toggle.OFF, Toggle.OFF, Toggle.OFF, null, 0.0, "lv_thermal_centrifuge", "mv_thermal_centrifuge", "hv_thermal_centrifuge")
        gt("centrifuge", "mv_centrifuge", Toggle.ON, Toggle.OFF, Toggle.OFF, Toggle.OFF, null, 0.0, "mv_centrifuge", "hv_centrifuge")
    }

    fun gt(cat: String, defWs: String, single: Toggle, multi: Toggle, coil: Toggle, turbine: Toggle, tier: CoreModelTypes.Voltage?, prod: Double, vararg ws: String) { add(Capability(gtId(cat), ws.map { gtId(it) }, gtId(defWs), single, multi, coil, turbine, Toggle.OFF, Toggle.OFF, Toggle.OFF, null, null, tier, prod)) }

    /** A machine line with low and high pressure steam versions: lp_steam_X, hp_steam_X, lv_X, then extras. */
    fun steam(cat: String, machine: String, multi: Toggle, vararg extra: String) { add(Capability(gtId(cat), listOf(gtId("lp_steam_$machine"), gtId("hp_steam_$machine"), gtId("lv_$machine")) + extra.map { gtId(it) }, gtId("lv_$machine"), Toggle.ON, multi, Toggle.OFF, Toggle.OFF, Toggle.OFF, Toggle.ON, Toggle.ON, gtId("lp_steam_$machine"), gtId("hp_steam_$machine"), null, 0.0)) }

    fun add(c: Capability) { capabilities[c.categoryId!!] = c }

    /** Collects what is known about one category while baking; the adapters fill in the public fields. */
    class CategoryBuilder(@JvmField val categoryId: ResourceLocation?) {
        @JvmField val workstations = ArrayList<ResourceLocation>()
        @JvmField var defaultWorkstation: ResourceLocation? = null
        @JvmField var hasSingleblockOption = Toggle.OFF
        @JvmField var hasMultiblockOption = Toggle.OFF
        @JvmField var canUseCoils = Toggle.OFF
        @JvmField var isTurbine = Toggle.OFF
        @JvmField var isThermal = if (isThermalNamespace(categoryId)) Toggle.ON else Toggle.OFF
        @JvmField var hasLowPressureSteamOption = Toggle.OFF
        @JvmField var hasHighPressureSteamOption = Toggle.OFF
        @JvmField var lowPressureWorkstation: ResourceLocation? = null
        @JvmField var highPressureWorkstation: ResourceLocation? = null
        @JvmField var turbineBaseTier: CoreModelTypes.Voltage? = null
        @JvmField var turbineBaseProduction = 0.0

        /** A machine named like the category goes first and becomes the default. */
        fun addWorkstation(ws: ResourceLocation?, isMb: Toggle) {
            if (ws == null) return
            if (ws.path.equals(categoryId!!.path, ignoreCase = true)) {
                workstations.remove(ws)
                workstations.add(0, ws)
                defaultWorkstation = ws
            }
            else if (!workstations.contains(ws)) { workstations.add(ws) }
            if (isMb == Toggle.ON) hasMultiblockOption = Toggle.ON
            else hasSingleblockOption = Toggle.ON
            if (defaultWorkstation == null) defaultWorkstation = ws
        }

        fun build(): Capability {
            // Order: the machine named like the category, then multiblocks (plain before large/mega/advanced), then by id.
            workstations.sortWith(compareBy({ !it.path.equals(categoryId!!.path, ignoreCase = true) }, { !CoreCatalogMultiblocks.isMultiblock(it) }, { CoreCatalogMultiblocks.isMultiblock(it) && it.path.lowercase().let { p -> listOf("large_", "mega_", "advanced_", "yielding_").any { p.startsWith(it) } } }, { it.toString() }))
            // Default: the single-block machine named like the category, else the first single block, else the first machine.
            if (!workstations.isEmpty()) {
                val singles = workstations.filter { !CoreCatalogMultiblocks.isMultiblock(it) }
                defaultWorkstation = singles.firstOrNull { it.path.equals(categoryId!!.path, ignoreCase = true) } ?: singles.firstOrNull() ?: workstations[0]
            }
            return Capability(categoryId, Collections.unmodifiableList(workstations), defaultWorkstation ?: workstations.firstOrNull(), hasSingleblockOption, hasMultiblockOption, canUseCoils, isTurbine, isThermal, hasLowPressureSteamOption, hasHighPressureSteamOption, lowPressureWorkstation, highPressureWorkstation, turbineBaseTier, turbineBaseProduction)
        }
    }

    /** What a recipe category can run on: its machines, single/multiblock, coils, turbine, steam and thermal options. */
    @JvmRecord data class Capability(val categoryId: ResourceLocation?, val availableWorkstations: List<ResourceLocation>, val defaultWorkstation: ResourceLocation?, val hasSingleblockOption: Toggle, val hasMultiblockOption: Toggle, val canUseCoils: Toggle, val isTurbine: Toggle, val isThermal: Toggle, val hasLowPressureSteamOption: Toggle, val hasHighPressureSteamOption: Toggle, val lowPressureWorkstation: ResourceLocation?, val highPressureWorkstation: ResourceLocation?, val turbineBaseTier: CoreModelTypes.Voltage?, val turbineBaseProduction: Double) {
        /** The addon tabs to show for this node. */
        fun getActiveCategoriesForNode(node: CoreModelNode?): List<CoreCatalogAddon.Category> {
            if (node == null) return ArrayList(CoreCatalogAddon.Category.values())
            val cats = ArrayList<CoreCatalogAddon.Category>()
            if (isThermal == Toggle.ON) {
                cats.add(CoreCatalogAddon.Category.THERMAL_AUGMENT)
                cats.add(CoreCatalogAddon.Category.CUSTOM)
                return cats
            }
            val isMb = node.isMultiblock || node.hasMultiblockOption() || hasMultiblockOption == Toggle.ON
            val isTurbineNode = (isTurbine == Toggle.ON && (node.machineIcon == null || CoreCatalogMultiblocks.isTurbineMachine(node.machineIcon))) || node.isTurbine
            if (isTurbineNode) {
                if (!isMb) return listOf(CoreCatalogAddon.Category.CUSTOM)
                cats.add(CoreCatalogAddon.Category.ROTOR)
                cats.add(CoreCatalogAddon.Category.MAINTENANCE)
                if (CoreMods.getAdapterForNode(node).isPlasmaTurbine(node)) cats.add(CoreCatalogAddon.Category.MULTIBLOCK_TRAIT)
                cats.add(CoreCatalogAddon.Category.CUSTOM)
                return cats
            }
            if (node.isFusion || node.requiredReflectorTier > 0) {
                cats.addAll(listOf(CoreCatalogAddon.Category.REFLECTOR, CoreCatalogAddon.Category.ENERGY_HATCH, CoreCatalogAddon.Category.HATCH_BUS, CoreCatalogAddon.Category.PARALLEL, CoreCatalogAddon.Category.MAINTENANCE, CoreCatalogAddon.Category.CUSTOM))
                return cats
            }
            if (isMb) {
                val mbId = node.machineIcon ?: node.multiblockWorkstation
                val def = if (mbId != null) CoreCatalogParts.Structures.getStructure(mbId) else null
                val isSteamMb = node.steamMode?.isSteam == true || (mbId != null && CoreCatalogMultiblocks.isSteamMultiblock(mbId))
                val energy = node.energyType
                if (!isSteamMb && !node.isTurbine && energy != CoreModelTypes.Energy.NONE && energy != CoreModelTypes.Energy.KINETIC_SU) { cats.add(CoreCatalogAddon.Category.ENERGY_HATCH) }
                cats.add(CoreCatalogAddon.Category.HATCH_BUS)
                if (CoreMods.getAdapterForNode(node).canUseCoils(node) && !node.isGenerator && (CoreCatalogMultiblocks.isCoilMultiblock(mbId) || (mbId == null && canUseCoils == Toggle.ON) || node.recipeTemperature > 0)) cats.add(CoreCatalogAddon.Category.COIL)
                val supportsPar = if (mbId != null) CoreCatalogMultiblocks.supportsParallelHatch(mbId) || (def != null && def.supportsAbility("PARALLEL_HATCH")) else CoreCatalogMultiblocks.supportsParallelHatch(null, node.availableWorkstations, node.recipeCategoryId)
                if (!isSteamMb && supportsPar) cats.add(CoreCatalogAddon.Category.PARALLEL)
                if (!isSteamMb && (def == null || def.supportsAbility("MAINTENANCE") || def.maintenanceSlotCount > 0 || energy != CoreModelTypes.Energy.NONE)) { cats.add(CoreCatalogAddon.Category.MAINTENANCE) }
                if (node.hasThreading()) cats.add(CoreCatalogAddon.Category.THREADING)
                cats.add(CoreCatalogAddon.Category.MULTIBLOCK_TRAIT)
            }
            else if (node.hasThreading()) { cats.add(CoreCatalogAddon.Category.THREADING) }
            cats.add(CoreCatalogAddon.Category.CUSTOM)
            return cats
        }

        fun supportsSteamMode() = hasLowPressureSteamOption == Toggle.ON || hasHighPressureSteamOption == Toggle.ON

        companion object {
            @JvmField val DEFAULT = Capability(null, emptyList(), null, Toggle.ON, Toggle.OFF, Toggle.OFF, Toggle.OFF, Toggle.OFF, Toggle.OFF, Toggle.OFF, null, null, null, 0.0)
        }
    }

    companion object {
        @JvmField val INSTANCE = CoreCatalogCapabilities()
        fun isThermalNamespace(id: ResourceLocation?) = id?.namespace?.lowercase() in listOf("thermal", "thermal_expansion", "systeams", "cofh_core")
        fun gtId(path: String): ResourceLocation = id("gtceu:$path")!!
    }
}
