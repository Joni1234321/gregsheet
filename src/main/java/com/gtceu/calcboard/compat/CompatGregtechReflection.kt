package com.gtceu.calcboard.compat
import com.gtceu.calcboard.core.CoreCatalogMultiblocks
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreUtil.Reflect
import com.gtceu.calcboard.core.CoreUtil.has
import com.gtceu.calcboard.core.CoreUtil.lower
import java.lang.reflect.Method
import java.util.IdentityHashMap
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.level.block.Block
object CompatGregtechReflection {
    const val GT = "com.gregtechceu.gtceu."
    const val BASE_PRODUCTION_KEY = "gtceu.universal.tooltip.base_production_eut"
    const val TURBINE_EFFICIENCY_KEY = "gtceu.multiblock.turbine.efficiency_tooltip"
    val MULTIBLOCK_DEF_CLASS = Reflect.cls(GT + "api.machine.MultiblockMachineDefinition")
    /** The class isGenerator and the generator field are read on: the multiblock definition, else any machine definition. */
    val GENERATOR_DEF_CLASS = Reflect.cls(GT + "api.machine.MultiblockMachineDefinition", GT + "api.machine.MachineDefinition")
    val MULTIBLOCK_MACHINE_CLASSES = classes(GT + "api.machine.feature.multiblock.IMultiController", GT + "api.machine.multiblock.WorkableElectricMultiblockMachine", GT + "api.machine.multiblock.WorkableMultiblockMachine", GT + "api.machine.multiblock.MultiblockControllerMachine", GT + "api.machine.feature.multiblock.IMultiMachine", GT + "api.machine.MultiblockMachine", GT + "api.machine.multiblock.MultiblockMachine", GT + "api.machine.IMultiblockMachine")
    val STEAM_MACHINE_CLASSES = classes(GT + "common.machine.multiblock.steam.SteamParallelMultiblockMachine", GT + "api.machine.steam.SteamWorkableTieredMachine", GT + "api.machine.steam.SteamProgressMachine", GT + "api.machine.steam.SteamMinerMachine", GT + "api.machine.steam.SteamBoilerMachine")
    val COIL_WORKABLE_CLASS = Reflect.cls(GT + "api.machine.multiblock.CoilWorkableElectricMultiblockMachine", GT + "common.machine.multiblock.electric.CoilWorkableElectricMultiblockMachine")
    val LARGE_TURBINE_CLASS = Reflect.cls(GT + "common.machine.multiblock.generator.LargeTurbineMachine")
    val I_TURBINE_CLASS = Reflect.cls(GT + "api.machine.feature.multiblock.ITurbineMachine")
    val LARGE_COMBUSTION_ENGINE_CLASS = Reflect.cls(GT + "common.machine.multiblock.generator.LargeCombustionEngineMachine")
    val MUFFLER_PART_CLASS = Reflect.cls(GT + "common.machine.multiblock.part.MufflerPartMachine", GT + "common.machine.multiblock.part.MufflerHatchPartMachine")
    val MAINTENANCE_HATCH_CLASS = Reflect.cls(GT + "common.machine.multiblock.part.MaintenanceHatchPartMachine")
    val CONFIGURABLE_MAINT_HATCH_CLASS = Reflect.cls(GT + "common.machine.multiblock.part.ConfigurableMaintenanceHatchPartMachine")
    val GT_REGISTRIES = Reflect.cls(GT + "api.registry.GTRegistries")
    /** GTRecipeModifiers' constants by object, named after their field. */
    val RECIPE_MODIFIER_NAMES = IdentityHashMap<Any, String>()
    init { Reflect.cls(GT + "common.data.GTRecipeModifiers")?.let { modifiers -> for (f in modifiers.fields) Reflect.getStatic(modifiers, f.name)?.let { RECIPE_MODIFIER_NAMES[it] = f.name.uppercase() } } }
    /** get(ResourceLocation), else get(Object). By hand: Reflect.call picks by argument count only. */
    var registryGet: Method? = null
    fun classes(vararg names: String) = names.mapNotNull { Reflect.cls(it) }
    fun registry() = Reflect.getStatic(GT_REGISTRIES, "MACHINES")
    @JvmStatic fun getMachinesRegistryIterable() = Reflect.call(registry(), "values") as? Iterable<*>

    @JvmStatic fun getMachineDefinition(id: ResourceLocation?): Any? {
        val registry = registry()
        if (id == null || registry == null) return null
        if (registryGet == null) registryGet = arrayOf(ResourceLocation::class.java, Any::class.java).firstNotNullOfOrNull { try { registry.javaClass.getMethod("get", it) } catch (ignored: NoSuchMethodException) { null } }
        return try { registryGet?.invoke(registry, id) } catch (e: Throwable) { null }
    }

    @JvmStatic fun getMachineId(def: Any?) = Reflect.call(def, "getId") as? ResourceLocation
    @JvmStatic fun getMachineClass(def: Any?) = Reflect.call(def, "getMachineClass") as? Class<*>

    @JvmStatic fun getMachineTier(def: Any?): Voltage? = when (val v = Reflect.call(def, "getTier")) {
        is Number -> v.toInt().let { if (it > 0 && it < Voltage.entries.size) Voltage.entries[it] else null }
        is Enum<*> -> try { Voltage.valueOf(v.name).takeIf { it != Voltage.ULV } } catch (ignored: IllegalArgumentException) { null }
        else -> null
    }

    @JvmRecord data class TurbineSpecs(val tier: Voltage, val baseEnergy: Double)

    /** Large turbine tier and EU/t: tooltips, machine tier, catalog, then name. */
    @JvmStatic fun deductTurbineSpecs(def: Any?): TurbineSpecs {
        if (def == null) return TurbineSpecs(Voltage.HV, 1024.0)
        var tier: Voltage? = null
        var base = 0.0
        for (line in tooltipLines(Reflect.call(def, "getPaginatedTooltips") ?: Reflect.get(def, "paginatedTooltips"))) {
            val production = tooltipArgs(line, BASE_PRODUCTION_KEY)?.firstOrNull() as? Number
            if (base <= 0.0 && production != null && production.toDouble() > 0.0) base = production.toDouble()
            val args = tooltipArgs(line, TURBINE_EFFICIENCY_KEY)
            if (tier == null && !args.isNullOrEmpty()) tier = Voltage.fromName((args[0] as? Component)?.string ?: args[0].toString())
        }
        if (tier == null && base > 0.0) tier = Voltage.getTierForVoltage(Math.round(base / 2.0))
        if (tier == null) tier = getMachineTier(def)
        val id = getMachineId(def)
        for (rl in listOfNotNull(id) + getRecipeTypes(def).mapNotNull { CoreCatalogMultiblocks.extractRecipeTypeId(it) }) {
            if (tier == null) tier = CoreCatalogMultiblocks.getTurbineBaseTier(rl)
            if (base <= 0.0) CoreCatalogMultiblocks.getTurbineBaseProduction(rl)?.takeIf { it > 0.0 }?.let { base = it }
        }
        val found = tier ?: lower(id?.path ?: "").let { path -> if (has(path, "gas_turbine", "gas_large", "large_gas")) Voltage.EV else if (path.contains("plasma")) Voltage.IV else Voltage.HV }
        return TurbineSpecs(found, if (base <= 0.0) (found.voltage * 2L).toDouble() else base)
    }

    /** The tooltip lines of all pages of a paginated tooltip (a list of pages, each a list of components). */
    fun tooltipLines(raw: Any?): List<Any?> = (raw as? List<*>)?.flatMap { it as? List<*> ?: emptyList() } ?: emptyList()
    fun tooltipArgs(line: Any?, key: String): Array<out Any?>? = ((line as? Component)?.contents as? TranslatableContents)?.takeIf { key == it.key }?.args
    @JvmStatic fun isGenerator(def: Any?) = Reflect.`is`(GENERATOR_DEF_CLASS, def) && (Reflect.call(def, "isGenerator") as? Boolean ?: (Reflect.get(def, "generator") == true))
    fun isCombustionMachineClass(mCls: Class<*>?) = isSub(LARGE_COMBUSTION_ENGINE_CLASS, mCls)

    @JvmStatic fun hasTurbineSignature(def: Any?): Boolean {
        if (!isGenerator(def)) return false
        val id = getMachineId(def)
        if (id != null && (CompatGregtechCombustion.isCombustionEngine(id) || CompatGregtechCombustion.isSingleblockCombustionGenerator(id))) return false
        val mCls = getMachineClass(def)
        if (isCombustionMachineClass(mCls)) return false
        if (isLargeTurbineClass(mCls) || isITurbineClass(mCls)) return true
        if (tooltipLines(Reflect.get(def, "paginatedTooltips")).any { tooltipArgs(it, TURBINE_EFFICIENCY_KEY) != null }) return true
        if (getRecipeModifierName(def)?.uppercase()?.contains("TURBINE") == true) return true
        return id != null && CoreCatalogMultiblocks.getAllTurbineControllers().contains(id)
    }

    @JvmStatic fun isSteamMachine(def: Any?): Boolean {
        if (def == null) return false
        val mCls = getMachineClass(def)
        return STEAM_MACHINE_CLASSES.any { isSub(it, mCls) || it.isInstance(def) } || getRecipeModifiers(def).any { getRecipeModifierName(it)?.contains("STEAM") == true }
    }

    @JvmStatic fun getRecipeTypes(def: Any?): List<Any?> = (Reflect.call(def, "getRecipeTypes") as? Array<*>)?.toList()?.takeIf { it.isNotEmpty() } ?: listOfNotNull(Reflect.call(def, "getRecipeType"))
    @JvmStatic fun isMultiblockDefinition(def: Any?) = Reflect.`is`(MULTIBLOCK_DEF_CLASS, def) || Reflect.call(def, "isMultiblock") == true
    @JvmStatic fun getRecipeModifiers(def: Any?): List<Any> = ArrayList<Any>().also { flattenRecipeModifiers(Reflect.call(def, "getRecipeModifier") ?: Reflect.call(def, "getRecipeModifiers") ?: Reflect.get(def, "recipeModifier"), it) }

    /** Unpacks arrays, lists and combined modifiers (a `modifiers` method or field) into single modifiers. */
    fun flattenRecipeModifiers(modifier: Any?, collector: MutableList<Any>) {
        val m = (if (modifier is Array<*>) modifier.asList() else modifier) ?: return
        if (m is Iterable<*>) {
            for (each in m) flattenRecipeModifiers(each, collector)
            return
        }
        val inner = Reflect.call(m, "modifiers")?.takeIf { it !== m } ?: Reflect.get(m, "modifiers")
        if (inner != null && inner !== m) { flattenRecipeModifiers(inner, collector) }
        else { collector.add(m) }
    }

    @JvmStatic fun getRecipeModifierName(modifier: Any?): String? {
        if (modifier == null) return null
        RECIPE_MODIFIER_NAMES[modifier]?.let { return it }
        CompatStarTech.Reflection.getRecipeModifierName(modifier)?.let { return it }
        (Reflect.call(modifier, "getId") ?: Reflect.get(modifier, "id"))?.let { return it.toString().uppercase() }
        val delegate = Reflect.get(modifier, "delegate")
        return if (delegate != null && delegate !== modifier) getRecipeModifierName(delegate) else null
    }

    @JvmStatic fun isMultiblockClass(cls: Class<*>?) = MULTIBLOCK_MACHINE_CLASSES.any { isSub(it, cls) }
    @JvmStatic fun isCoilWorkableClass(cls: Class<*>?) = isSub(COIL_WORKABLE_CLASS, cls)
    @JvmStatic fun isLargeTurbineClass(cls: Class<*>?) = isSub(LARGE_TURBINE_CLASS, cls)
    @JvmStatic fun isITurbineClass(cls: Class<*>?) = isSub(I_TURBINE_CLASS, cls)
    @JvmStatic fun isMufflerMachineClass(cls: Class<*>?) = isSub(MUFFLER_PART_CLASS, cls)
    @JvmStatic fun isMaintenanceMachineClass(cls: Class<*>?) = isSub(MAINTENANCE_HATCH_CLASS, cls)
    @JvmStatic fun isConfigurableMaintenanceMachineClass(cls: Class<*>?) = isSub(CONFIGURABLE_MAINT_HATCH_CLASS, cls)
    @JvmStatic fun getDefaultParallel(def: Any?) = arrayOf("getParallelAmount", "getSteamParallel", "getBaseParallel", "getParallels", "getParallelCount", "getDefaultParallel").firstNotNullOfOrNull { (Reflect.call(def, it) as? Number)?.toInt()?.takeIf { n -> n > 1 } } ?: 1
    @JvmStatic fun getSteamDrainRate(def: Any?) = arrayOf("getSteamDrainRate", "getSteamDrain", "getSteamConsumption", "getSteamPerTick", "getSteamRate", "getBaseSteamRate", "getConversionRate").firstNotNullOfOrNull { (Reflect.call(def, it) as? Number)?.toDouble()?.takeIf { n -> n > 0 } } ?: 64.0
    @JvmStatic fun getBlockMachineDefinition(block: Block?) = Reflect.call(block, "getDefinition")
    fun isSub(base: Class<*>?, cls: Class<*>?) = base != null && cls != null && base.isAssignableFrom(cls)
}
