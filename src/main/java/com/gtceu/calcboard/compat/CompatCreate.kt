package com.gtceu.calcboard.compat
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Energy
import com.gtceu.calcboard.core.CoreModelTypes.PowerFlow
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreModelRecipe.Stack
import com.gtceu.calcboard.core.CoreUtil.ModCompat
import com.gtceu.calcboard.core.CoreUtil.Numbers.TICKS_PER_SECOND
import com.gtceu.calcboard.core.CoreUtil.Reflect
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.clamp
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.item
import com.gtceu.calcboard.core.CoreUtil.keyOf
import com.gtceu.calcboard.core.CoreUtil.lower
import com.gtceu.calcboard.core.CoreUtil.text
import java.lang.reflect.Method
import net.minecraft.core.Registry
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.resources.*
import net.minecraft.world.item.*
import net.minecraft.world.item.crafting.*
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.material.Fluid
import net.minecraftforge.fml.ModList
import net.minecraftforge.registries.ForgeRegistries
/** Create and Create Crafts & Additions: generators, machines, boilers and sequenced assembly. */
class CompatCreate : Compat.KineticAdapter() {
    override val supportedExtensions: Set<Class<out CoreMods.Extension>> get() = setOf(CoreMods.EnergySimulation::class.java, CoreMods.CompoundRecipes::class.java, CoreMods.CapabilityMatrixProvider::class.java, CoreMods.HardwareAddons::class.java, CoreMods.PartsProvider::class.java)
    override val modId get() = MOD_ID
    override val priority get() = 90
    override val isLoaded get() = Compat.anyModLoaded(Toggle.ON, MOD_ID, MOD_ID_ADDITION)

    override fun handlesCategory(categoryId: ResourceLocation?): Boolean {
        if (categoryId == null) return false
        val ns = categoryId.namespace
        // New Age and Diesel Generators have their own adapters.
        if (ns == "create_new_age" || ns == "createdieselgenerators") return false
        return ModCompat.isCreateFamilyNamespace(ns) || ("gtcalcboard" == ns && "kinetic_generation" == categoryId.path)
    }

    override fun initialize() { CoreModelProps.Extractors.register(RpmExtractor()) }
    override fun handlesNode(node: CoreModelNode?) = node != null && node.machineIcon?.namespace != "createdieselgenerators" && node.recipeCategoryId?.namespace != "createdieselgenerators" && ModCompat.isCreateMachine(node)
    override fun adaptRecipeDetails(emiRecipe: Any?, backingRecipe: Any?, details: CoreModelRecipe.Details?) = Recipes.adaptRecipeDetails(emiRecipe, backingRecipe, details)
    override fun buildCompoundRecipe(recipeObj: Any?, backingRecipe: Any?, preferredWorkstation: ResourceLocation?, startX: Double, startY: Double) = Sequenced.buildCompoundCluster(backingRecipe, if (preferredWorkstation != null) CoreUtil.RecipeConversion.formatName(preferredWorkstation.path) else "Sequenced Assembly", preferredWorkstation, Voltage.ULV, startX, startY)
    override fun getApplicableAddonCategories(node: CoreModelNode?): List<CoreCatalogAddon.Category> = if (Properties.isCreateBoiler(node)) listOf(CoreCatalogAddon.Category.HEATER, CoreCatalogAddon.Category.CUSTOM) else listOf()

    override fun discoverAddons(collector: MutableList<CoreCatalogAddon>, recipeOutputStacks: List<ItemStack>) {
        collector.add(newHeater(Toggle.OFF))
        collector.add(newHeater(Toggle.ON))
    }

    override fun canInstallAddon(node: CoreModelNode?, addon: CoreCatalogAddon?): Boolean {
        if (!isAddonCompatible(node, addon)) return false
        if (addon !is HeaterAddon) return true
        return node!!.addons.count { it is HeaterAddon } < 9 && Properties.calculateTotalHeatFromAddons(node) + addon.heatLevel <= 18
    }

    override fun onAddonInstalled(node: CoreModelNode?, addon: CoreCatalogAddon?) {
        if (node == null || addon == null) return
        node.addons.add(addon)
        onAddonRemoved(node, addon)
    }

    /** Sets the boiler heat from its burners. */
    override fun onAddonRemoved(node: CoreModelNode?, addon: CoreCatalogAddon?) {
        if (node == null || addon == null) return
        Properties.setBoilerHeat(node, Properties.calculateTotalHeatFromAddons(node))
        node.markOverclockDirty()
    }

    override fun collectNativeCatalogRecipes(collector: MutableList<CoreModelRecipe.Searchable>) { Recipes.collectNativeCatalogRecipes(collector) }

    override fun populateExtraBOMParts(node: CoreModelNode?, parts: MutableList<CoreCatalogParts.StructurePart>) {
        if (!Properties.isCreateBoiler(node)) return
        val sizeBlocks = node!!.properties.get(Properties.BOILER_SIZE_BLOCKS)
        if (sizeBlocks > 0) { parts.add(CoreCatalogParts.StructurePart(ITEM_FLUID_TANK, CoreCatalogParts.Names.resolve(ITEM_FLUID_TANK, "Fluid Tank"), sizeBlocks, CoreCatalogParts.Category.CASING)) }
        val requiredEngines = node.properties.get(Properties.BOILER_LEVEL)
        if (requiredEngines <= 1) return
        val i = parts.indexOfFirst { it.category == CoreCatalogParts.Category.CONTROLLER && it.itemId == node.machineIcon }
        if (i >= 0) parts[i] = CoreCatalogParts.StructurePart(parts[i].itemId, parts[i].displayName, requiredEngines, parts[i].category)
    }

    override fun classifyBOMPart(itemId: ResourceLocation?) = when (itemId) {
        ITEM_FLUID_TANK -> CoreCatalogParts.Category.CASING
        ITEM_STEAM_ENGINE -> CoreCatalogParts.Category.CONTROLLER
        else -> null
    }

    override fun onDetach(node: CoreModelNode?) { if (node != null) { for (key in listOf(Properties.IS_CREATE_BOILER, Properties.BOILER_HEAT_LEVEL, Properties.BOILER_SIZE_BLOCKS, Properties.BOILER_WATER_MB_TICK, Properties.BOILER_LEVEL)) node.properties.remove(key) } }

    companion object {
        const val MOD_ID = "create"
        const val MOD_ID_ADDITION = "createaddition"
        val ITEM_FLUID_TANK = id("create:fluid_tank")
        val ITEM_STEAM_ENGINE = id("create:steam_engine")
        val ITEM_BLAZE_BURNER = id("create:blaze_burner")

        init {
            Properties.init()
            CoreCatalogAddon.Factories.register(CoreCatalogAddon.Category.HEATER) { id, name, desc, icon, tag -> HeaterAddon(id, name, desc, icon, if (tag.contains("heatLevel")) tag.getInt("heatLevel") else if ("create:blaze_burner_superheated" == id) 2 else 1) }
        }

        /** A blaze burner addon for the steam boiler: heated (1 heat) or superheated (2 heat). */
        fun newHeater(superheated: Toggle): HeaterAddon {
            val key = if (superheated == Toggle.ON) "create_superheated_heater" else "create_heater"
            return HeaterAddon(if (superheated == Toggle.ON) "create:blaze_burner_superheated" else "create:blaze_burner_heated", "gui.gtcalcboard.addon.$key", "gui.gtcalcboard.addon.${key}_desc", ITEM_BLAZE_BURNER, if (superheated == Toggle.ON) 2 else 1)
        }

        @JvmStatic fun createKineticGeneratorNode(stack: ItemStack?): CoreModelNode? = Recipes.createKineticGeneratorNode(stack) ?: CompatNewAge.Recipes.createKineticGeneratorNode(stack) ?: stack?.takeIf { !it.isEmpty }?.let { Diesel.Recipes.createKineticGeneratorNode(keyOf(it.item), it.hoverName.string) }
    }

    /** Create's saved node settings: RPM, steam boiler and windmill. The key names are saved in boards. */
    object Properties {
        @JvmField val KINETIC_RPM: CoreModelProps.Key<Int> = CoreModelProps.register(CoreModelProps.Key.ofInt("kinetic_rpm", 32))
        @JvmField val BASE_GENERATOR_RPM: CoreModelProps.Key<Int> = CoreModelProps.register(CoreModelProps.Key.ofInt("base_generator_rpm", 0))
        @JvmField val BOILER_SIZE_BLOCKS: CoreModelProps.Key<Int> = CoreModelProps.register(CoreModelProps.Key.ofInt("create_boiler_size_blocks", 72))
        @JvmField val BOILER_HEAT_LEVEL: CoreModelProps.Key<Int> = CoreModelProps.register(CoreModelProps.Key.ofInt("create_boiler_heat_level", 0))
        @JvmField val BOILER_WATER_MB_TICK: CoreModelProps.Key<Int> = CoreModelProps.register(CoreModelProps.Key.ofInt("create_boiler_water_mbt", 180))
        @JvmField val BOILER_LEVEL: CoreModelProps.Key<Int> = CoreModelProps.register(CoreModelProps.Key.ofInt("create_boiler_level", 0))
        @JvmField val BOILER_WATER_MODE: CoreModelProps.Key<Boolean> = CoreModelProps.register(CoreModelProps.Key.ofBoolean("create_boiler_water_mode", Toggle.ON))
        @JvmField val IS_CREATE_BOILER: CoreModelProps.Key<Boolean> = CoreModelProps.register(CoreModelProps.Key.ofBoolean("is_create_boiler", Toggle.OFF))
        @JvmField val WINDMILL_SAILS: CoreModelProps.Key<Int> = CoreModelProps.register(CoreModelProps.Key.ofInt("windmill_sails", 8))
        enum class BoilerBottleneck { NONE, SIZE, WATER, HEAT, INACTIVE }
        /** Loading the class registers the keys. */
        fun init() {}
        @JvmStatic fun isCreateBoiler(node: CoreModelNode?) = node != null && node.isGenerator && node.energyType == Energy.KINETIC_SU && (node.properties.get(IS_CREATE_BOILER) || Stress.isSteamEngine(Stress.findBlock(node.machineIcon)))
        fun getSizeLevel(sizeBlocks: Int) = clamp(sizeBlocks / 4, 0, 18)
        fun getWaterLevel(waterMbTick: Int) = clamp(waterMbTick / 10, 0, 18)

        /** The boiler level: -1 when too small or dry, 0 when unheated (passive). */
        fun calculateEffectiveLevel(sizeBlocks: Int, heatLevel: Int, waterMbTick: Int): Int {
            val sizeLvl = getSizeLevel(sizeBlocks)
            val waterLvl = getWaterLevel(waterMbTick)
            if (sizeLvl < 1 || waterLvl < 1) return -1
            return if (heatLevel <= 0) 0 else minOf(sizeLvl, waterLvl, heatLevel)
        }

        fun getBottleneck(sizeBlocks: Int, heatLevel: Int, waterMbTick: Int): BoilerBottleneck {
            val eff = calculateEffectiveLevel(sizeBlocks, heatLevel, waterMbTick)
            if (eff < 0) return BoilerBottleneck.INACTIVE
            if (eff == 0) return BoilerBottleneck.NONE
            val sizeLvl = getSizeLevel(sizeBlocks)
            val waterLvl = getWaterLevel(waterMbTick)
            return when {
                sizeLvl == eff && (waterLvl > eff || heatLevel > eff) -> BoilerBottleneck.SIZE
                waterLvl == eff && (sizeLvl > eff || heatLevel > eff) -> BoilerBottleneck.WATER
                heatLevel == eff && (sizeLvl > eff || waterLvl > eff) -> BoilerBottleneck.HEAT
                else -> BoilerBottleneck.NONE
            }
        }

        fun recalculateAndApplyBoiler(node: CoreModelNode) {
            val eff = calculateEffectiveLevel(node.properties.get(BOILER_SIZE_BLOCKS), node.properties.get(BOILER_HEAT_LEVEL), node.properties.get(BOILER_WATER_MB_TICK))
            val totalSu = if (eff < 0) 0.0 else if (eff == 0) 2048.0 else eff * 16384.0
            val rpm = if (eff < 0) 0 else if (eff == 0) 16 else 64
            node.properties.set(BOILER_LEVEL, Math.max(0, eff))
            node.baseEUt = totalSu
            node.rpm = rpm
            node.properties.set(BASE_GENERATOR_RPM, rpm)
            val su = Stack.stressUnit(totalSu)
            if (node.outputs.isEmpty()) node.addOutput(su)
            else node.outputs[0] = su
            val water = Stack.fluid(id("minecraft:water"), "Water", Math.max(1, eff) * 200.0, 1.0)
            if (node.inputs.isEmpty()) node.addInput(water)
            else node.inputs[0] = water
        }

        fun applyBoilerLevel(node: CoreModelNode?, level: Int) {
            if (node == null) return
            val clamped = clamp(level, 0, 18)
            node.properties.set(BOILER_SIZE_BLOCKS, Math.max(1, clamped) * 4)
            node.properties.set(BOILER_HEAT_LEVEL, clamped)
            node.properties.set(BOILER_WATER_MB_TICK, Math.max(1, clamped) * 10)
            recalculateAndApplyBoiler(node)
        }

        fun setBoilerSize(node: CoreModelNode, sizeBlocks: Int) {
            node.properties.set(BOILER_SIZE_BLOCKS, clamp(sizeBlocks, 4, 72))
            recalculateAndApplyBoiler(node)
        }

        fun setBoilerHeat(node: CoreModelNode, heatLevel: Int) {
            node.properties.set(BOILER_HEAT_LEVEL, clamp(heatLevel, 0, 18))
            recalculateAndApplyBoiler(node)
        }

        fun setBoilerWater(node: CoreModelNode, waterMbTick: Int) {
            node.properties.set(BOILER_WATER_MB_TICK, clamp(waterMbTick, 10, 180))
            recalculateAndApplyBoiler(node)
        }

        /** Steps the boiler level, wrapping between 0 and 18. */
        fun cycleBoilerLevel(node: CoreModelNode, direction: Int) { applyBoilerLevel(node, Math.floorMod(node.properties.get(BOILER_LEVEL) + direction, 19)) }
        fun calculateTotalHeatFromAddons(node: CoreModelNode) = Math.min(18, node.addons.sumOf { (it as? HeaterAddon)?.heatLevel ?: 0 })
        fun isWindmill(node: CoreModelNode?) = node != null && node.isGenerator && (node.properties.has(WINDMILL_SAILS) || node.machineIcon?.let { "create" == it.namespace && "windmill_bearing" == it.path } == true)

        fun applyWindmillSails(node: CoreModelNode, sails: Int) {
            val clamped = clamp(sails, 8, 128)
            node.properties.set(WINDMILL_SAILS, clamped)
            val stats = Stress.calculateWindmillStats(clamped)
            node.rpm = stats.rpm
            node.properties.set(BASE_GENERATOR_RPM, stats.rpm)
            node.baseEUt = stats.totalSu
            node.outputs.clear()
            node.addOutput(Stack.stressUnit(stats.totalSu))
        }
    }

    /** The calculator's own search categories for kinetic sources, engines, motors and alternators. */
    enum class Kinetic(path: String) {
        SOURCE("kinetic_source"), FUEL_ENGINE("fuel_kinetic_engine"), MOTOR("electric_motor"), ALTERNATOR("kinetic_alternator");
        @JvmField val langKey = "category.gtcalcboard.$path"
        @JvmField val categoryId = id("gtcalcboard:$path")
    }

    /** A blaze burner heating a Create steam boiler. */
    class HeaterAddon(id: String, name: String?, description: String?, itemIcon: ResourceLocation?, @JvmField val heatLevel: Int) : CoreCatalogAddon(id, name, CoreCatalogAddon.Category.HEATER, description, itemIcon) {
        init { modId = "create" }
        val isSuperheated: Boolean get() = heatLevel >= 2

        override fun forMachine(node: CoreModelNode?): CoreCatalogAddon {
            val cp = HeaterAddon(id, getName(), description, itemIcon, heatLevel)
            cp.modId = getModId()
            cp.setItemStackSample(getItemStackSample()?.copy())
            cp.discoverySource = discoverySource
            return cp
        }

        override fun copy(): CoreCatalogAddon {
            val cp = forMachine(null)
            cp.setDurationMultiplier(durationMultiplier)
            cp.setEutMultiplier(eutMultiplier)
            cp.setParallelMultiplier(parallelMultiplier)
            cp.powerConstant = powerConstant
            return cp
        }

        override fun serializeNBT(): CompoundTag = super.serializeNBT().also { it.putInt("heatLevel", heatLevel) }
    }

    /** Gives Create family recipes a default of 32 RPM. */
    class RpmExtractor : CoreModelProps.Extractor {
        override val modId get() = "create"
        override fun matches(backingRecipe: Any?, categoryId: ResourceLocation?) = categoryId != null && ModCompat.isCreateFamilyNamespace(categoryId.namespace)
        override fun extract(backingRecipe: Any?, recipeDataTag: CompoundTag?, categoryId: ResourceLocation?, store: CoreModelProps.Store) { if (!store.hasById("kinetic_rpm")) store.setById("kinetic_rpm", 32) }
    }

    /** Stress capacity, impact and generated RPM, read from Create's API by reflection. */
    object Stress {
        @JvmRecord data class KineticStats(val capacityPerRpm: Double, val rpm: Int, val totalSu: Double)
        /** Total stress units produced by one Create steam engine. */
        const val STEAM_ENGINE_TOTAL_SU = 2048.0
        const val STEAM_ENGINE_RPM = 64
        var GET_CAPACITY_METHOD: Method? = null
        var GET_IMPACT_METHOD: Method? = null
        var RPM_REGISTRY: Any? = null
        var REGISTRY_GET_METHOD: Method? = null
        var RPM_VALUE_METHOD: Method? = null

        init {
            try {
                val bsvClass = Class.forName("com.simibubi.create.api.stress.BlockStressValues")
                GET_CAPACITY_METHOD = bsvClass.getMethod("getCapacity", Block::class.java)
                GET_IMPACT_METHOD = bsvClass.getMethod("getImpact", Block::class.java)
                RPM_REGISTRY = bsvClass.getField("RPM").get(null)
                REGISTRY_GET_METHOD = Class.forName("com.simibubi.create.api.registry.SimpleRegistry").getMethod("get", Any::class.java)
                RPM_VALUE_METHOD = Class.forName("com.simibubi.create.api.stress.BlockStressValues\$GeneratedRpm").getMethod("value")
            } catch (ignored: Throwable) {}
        }

        val STEAM_ENGINE_CLASSES = listOf("com.simibubi.create.content.kinetics.steamEngine.SteamEngineBlock", "com.teammoeg.steampowered.content.engine.SteamEngineBlock", "com.teammoeg.steampowered.content.engine.SteamEngineFlywheelBlock").mapNotNull { try { Class.forName(it) } catch (ignored: Throwable) { null } }
        @Suppress("DEPRECATION") fun findBlock(id: ResourceLocation?): Block? = if (id != null && BuiltInRegistries.BLOCK.containsKey(id)) BuiltInRegistries.BLOCK.get(id) else null

        fun invokePositive(method: Method?, block: Block?, fallback: Double): Double {
            if (block == null || method == null) return fallback
            return try { (method.invoke(null, block) as Double).let { if (it > 0.0) it else fallback } } catch (ignored: Throwable) { fallback }
        }

        fun getCapacity(block: Block?, fallback: Double) = invokePositive(GET_CAPACITY_METHOD, block, fallback)
        fun getImpact(block: Block?, fallback: Double) = invokePositive(GET_IMPACT_METHOD, block, fallback)

        fun getGeneratedRpm(block: Block?, fallback: Int): Int {
            if (block == null || RPM_REGISTRY == null) return fallback
            return try { REGISTRY_GET_METHOD?.invoke(RPM_REGISTRY, block)?.let { RPM_VALUE_METHOD?.invoke(it) as Int? } ?: fallback } catch (ignored: Throwable) { fallback }
        }

        fun deduceGeneratorStats(itemId: ResourceLocation?, fallbackCapacityPerRpm: Double, fallbackRpm: Int): KineticStats {
            val block = findBlock(itemId)
            if (isSteamEngine(block)) return KineticStats(STEAM_ENGINE_TOTAL_SU / STEAM_ENGINE_RPM, STEAM_ENGINE_RPM, STEAM_ENGINE_TOTAL_SU)
            val cap = getCapacity(block, fallbackCapacityPerRpm)
            val rpm = getGeneratedRpm(block, fallbackRpm)
            return KineticStats(cap, rpm, cap * rpm)
        }

        fun isSteamEngine(block: Block?) = block != null && STEAM_ENGINE_CLASSES.any { it.isInstance(block) }

        fun calculateWindmillStats(sails: Int): KineticStats {
            val clampedSails = clamp(sails, 8, 128)
            val rpm = clamp(clampedSails / 8, 1, 16)
            val totalSu = clampedSails * 64.0
            return KineticStats(totalSu / rpm, rpm, totalSu)
        }
    }

    /** Create recipe details and the kinetic generator nodes. */
    object Recipes {
        @JvmRecord data class KineticCategorySpec(val defaultDurationTicks: Int, val baseStressAt32Rpm: Double)
        /** Matched by "path contains key", in this map's iteration order. */
        val CATEGORY_SPEC_MAP = HashMap<String, KineticCategorySpec>()
        val DEFAULT_SPEC = KineticCategorySpec(100, 128.0)
        fun spec(ticks: Int, stress: Double, vararg paths: String) { for (p in paths) CATEGORY_SPEC_MAP[p] = KineticCategorySpec(ticks, stress) }

        init {
            spec(150, 128.0, "splashing", "washing", "haunting", "smoking", "blasting")
            spec(200, 256.0, "pressing", "compacting", "curving")
            spec(100, 512.0, "hammering")
            spec(100, 256.0, "crushing", "rolling", "lathe", "turning", "laser_cutting", "pressurizing")
            spec(100, 64.0, "polishing")
            spec(100, 128.0, "milling", "vibrating", "centrifugation")
        }

        @JvmStatic fun adaptRecipeDetails(emiRecipe: Any?, backingRecipe: Any?, details: CoreModelRecipe.Details?): Boolean {
            val catId = (if (ModCompat.isEmiLoaded()) Compat.EmiCategory.of(emiRecipe) else null) ?: return false
            if (!ModCompat.isCreateFamilyNamespace(catId.namespace)) return false
            if ("create_new_age" == catId.namespace) return false // New Age has its own adapter
            if ("liquid_burning" == catId.path) return false // the liquid burner makes FE from fuel
            details!!.energyType = Energy.KINETIC_SU
            details.tier = Voltage.ULV
            val duration = listOf("getProcessingDuration", "getProcessingTime", "getDuration").firstNotNullOfOrNull { Reflect.call(backingRecipe, it) as? Int } ?: 0
            val path = lower(catId.path)
            val spec = CATEGORY_SPEC_MAP.entries.firstOrNull { path.contains(it.key) }?.value ?: DEFAULT_SPEC
            details.durationTicks = (if (duration > 0) duration else spec.defaultDurationTicks).toDouble()
            details.eut = spec.baseStressAt32Rpm
            details.extraInputs.add(Stack.stressUnit(details.eut))
            return true
        }

        fun createKineticGeneratorNode(stack: ItemStack?): CoreModelNode? = if (blank(stack)) null else keyOf(stack!!.item)?.let { createKineticGeneratorNode(it, stack.hoverName.string) }

        /** The item's in-game name, else the fallback, else the id path. */
        fun getItemDisplayName(itemId: ResourceLocation?, fallback: String?): String {
            if (itemId != null) {
                try {
                    val item = item(itemId)
                    if (item != null && item !== Items.AIR) { ItemStack(item).hoverName.string.let { if (it.isNotEmpty()) return it } }
                } catch (ignored: Throwable) {}
            }
            return fallback ?: itemId?.path ?: ""
        }

        fun buildKineticNode(itemId: ResourceLocation, name: String, fallbackCap: Double, fallbackRpm: Int) = Stress.deduceGeneratorStats(itemId, fallbackCap, fallbackRpm).let { buildDynamicKineticNode(itemId, name, it.capacityPerRpm, it.rpm, Toggle.OFF) }

        fun buildDynamicKineticNode(itemId: ResourceLocation, name: String, capPerRpm: Double, rpm: Int, isSteam: Toggle): CoreModelNode {
            val totalSu = capPerRpm * rpm
            val node = CoreModelNode.create(name, 20.0, totalSu, Voltage.LV)
            node.energyType = Energy.KINETIC_SU
            node.setGenerator(PowerFlow.GENERATOR)
            node.machineIcon = itemId
            node.recipeCategoryId = id("create:kinetic_generation")
            node.addOutput(Stack.stressUnit(totalSu))
            if (isSteam == Toggle.ON) {
                node.properties.set(Properties.IS_CREATE_BOILER, true)
                node.properties.set(Properties.BOILER_LEVEL, 0)
                node.properties.set(Properties.BOILER_WATER_MODE, true)
                node.addInput(Stack.fluid(id("minecraft:water"), "Water", 200.0, 1.0))
            }
            val nodeRpm = if (isSteam == Toggle.ON) 16 else rpm
            node.rpm = nodeRpm
            node.properties.set(Properties.BASE_GENERATOR_RPM, nodeRpm)
            return node
        }

        fun createKineticGeneratorNode(itemId: ResourceLocation?, displayName: String?): CoreModelNode? {
            if (itemId == null) return null
            val path = itemId.path
            val name = getItemDisplayName(itemId, displayName)
            val block = Stress.findBlock(itemId)
            if (Stress.isSteamEngine(block)) return buildDynamicKineticNode(itemId, name, Stress.STEAM_ENGINE_TOTAL_SU / Stress.STEAM_ENGINE_RPM, Stress.STEAM_ENGINE_RPM, Toggle.ON)
            if ("create" == itemId.namespace && "windmill_bearing" == path) return buildDynamicKineticNode(itemId, name, 512.0, 1, Toggle.OFF).also { Properties.applyWindmillSails(it, 8) }
            val cap = Stress.getCapacity(block, 0.0)
            if (cap > 0.0) return buildDynamicKineticNode(itemId, name, cap, Stress.getGeneratedRpm(block, 16), Toggle.OFF)
            return when (itemId.namespace) {
                "create" -> when (path) {
                    "large_water_wheel" -> buildKineticNode(itemId, name, 128.0, 4)
                    "water_wheel" -> buildKineticNode(itemId, name, 32.0, 8)
                    "steam_engine" -> buildDynamicKineticNode(itemId, name, 32.0, 64, Toggle.ON)
                    "hand_crank" -> buildKineticNode(itemId, name, 16.0, 16)
                    "creative_motor" -> buildKineticNode(itemId, name, 1024.0, 16)
                    else -> null
                }
                "createaddition" -> when (path) {
                    "alternator" -> feNode(itemId, name, 256.0, PowerFlow.GENERATOR, Stack.stressUnit(256.0))
                    "electric_motor" -> feNode(itemId, name, 512.0, PowerFlow.CONSUMER, Stack.stressUnit(1024.0))
                    else -> null
                }
                else -> null
            }
        }

        /** An FE machine from Crafts & Additions: the alternator takes SU, the motor makes it. */
        fun feNode(itemId: ResourceLocation, name: String, eut: Double, powerFlow: PowerFlow, su: Stack): CoreModelNode {
            val node = CoreModelNode.create(name, 20.0, eut, Voltage.ULV)
            node.energyType = Energy.ELECTRIC_FE
            node.setGenerator(powerFlow)
            node.machineIcon = itemId
            node.recipeCategoryId = itemId
            if (powerFlow == PowerFlow.GENERATOR) node.addInput(su)
            else node.addOutput(su)
            return node
        }

        fun collectNativeCatalogRecipes(collector: MutableList<CoreModelRecipe.Searchable>) {
            if (!ModCompat.isCreateLoaded() && !ModCompat.isCreateAdditionsLoaded()) return
            addNativeRecipe(collector, "create", "large_water_wheel", "Large Water Wheel", Kinetic.SOURCE, ::createKineticGeneratorNode)
            addNativeRecipe(collector, "create", "water_wheel", "Water Wheel", Kinetic.SOURCE, ::createKineticGeneratorNode)
            addNativeRecipe(collector, "create", "windmill_bearing", "Windmill Bearing", Kinetic.SOURCE, ::createKineticGeneratorNode)
            addNativeRecipe(collector, "create", "hand_crank", "Hand Crank", Kinetic.SOURCE, ::createKineticGeneratorNode)
            addNativeRecipe(collector, "create", "creative_motor", "Creative Motor", Kinetic.SOURCE, ::createKineticGeneratorNode)
            addNativeRecipe(collector, "create", "steam_engine", "Steam Engine", Kinetic.FUEL_ENGINE, ::createKineticGeneratorNode)
            addNativeRecipe(collector, "createaddition", "alternator", "Alternator", Kinetic.ALTERNATOR, ::createKineticGeneratorNode)
            addNativeRecipe(collector, "createaddition", "electric_motor", "Electric Motor", Kinetic.MOTOR, ::createKineticGeneratorNode)
        }

        /**
         * Adds one generator to recipe search. With the real mod loaded, missing or hidden items are skipped and the
         * in-game name is used. Shared by the Create, New Age and Diesel Generators adapters.
         */
        fun addNativeRecipe(collector: MutableList<CoreModelRecipe.Searchable>, modId: String, path: String, defaultName: String, category: Kinetic, factory: (ResourceLocation, String) -> CoreModelNode?) {
            val itemId = id("$modId:$path")!!
            var name = defaultName
            if (try { ModList.get()?.isLoaded(modId) == true } catch (t: Throwable) { false }) {
                val item = item(itemId)
                if (item == null || item === Items.AIR || CoreCatalog.Crawler.isItemDisabledOrHidden(item, null)) return
                ItemStack(item).hoverName.string.let { if (it.isNotEmpty()) name = it }
            }
            val templateNode = factory(itemId, name) ?: return
            collector.add(CoreCatalog.NativeSearch.createRecipe(templateNode, itemId, category.categoryId.toString(), text(category.langKey)) { factory(itemId, name)!! })
        }
    }

    /** Turns a Create sequenced assembly recipe into a compound of one step per card, read by reflection. */
    object Sequenced {
        const val SEQUENCED_RECIPE_CLASS = "com.simibubi.create.content.processing.sequenced.SequencedAssemblyRecipe"
        val SEQUENCED_STEP_MACHINES = mapOf(id("create:deploying") to id("create:deployer"), id("create:filling") to id("create:spout"), id("create:pressing") to id("create:mechanical_press"), id("create:cutting") to id("create:mechanical_saw"))
        val STEP_CLASS_SIMPLE_NAME_MACHINES = mapOf("DeployerApplicationRecipe" to id("create:deployer"), "FillingRecipe" to id("create:spout"), "PressingRecipe" to id("create:mechanical_press"), "CuttingRecipe" to id("create:mechanical_saw"))
        val DEFAULT_STEP_MACHINE = id("create:deployer")
        fun call(target: Any, method: String): Any? = target.javaClass.getMethod(method).invoke(target)
        fun itemStack(st: ItemStack) = Stack.item(keyOf(st.item), st.hoverName.string, (if (st.count > 0) st.count else 1).toDouble())

        fun buildCompoundCluster(backingRecipe: Any?, defaultMachineName: String?, defaultMachineIcon: ResourceLocation?, tier: Voltage?, startX: Double, startY: Double): CoreModelRecipe.CompoundBuilder.CompoundCluster? {
            if (backingRecipe == null) return null
            try {
                if (!Class.forName(SEQUENCED_RECIPE_CLASS).isInstance(backingRecipe)) return null
                val loops = (Reflect.call(backingRecipe, "getLoops") as? Number)?.toInt()?.takeIf { it > 0 } ?: 1
                val rawSteps = call(backingRecipe, "getSequence") as? List<*>
                if (rawSteps == null || rawSteps.isEmpty()) return null
                val baseIngredient = Reflect.call(backingRecipe, "getIngredient") as? Ingredient
                val finalOutputs = ArrayList<Stack>()
                (Reflect.call(backingRecipe, "getResultItem") as? ItemStack)?.takeIf { !it.isEmpty }?.let { finalOutputs.add(Stack.item(keyOf(it.item), it.hoverName.string, it.count.toDouble())) }
                val layers = ArrayList<CoreModelRecipe.CompoundBuilder.LayerSpec>()
                var totalDurationTicks = 0.0
                val baseSU = 128.0
                var stepNumber = 1
                for (loop in 0 until loops) {
                    for (stepObj in rawSteps) {
                        if (stepObj == null) continue
                        val subRecipe = (try { call(stepObj, "getRecipe") } catch (ignored: Throwable) { stepObj }) ?: continue
                        val stepInputs = ArrayList<Stack>()
                        if (stepNumber == 1 && baseIngredient != null && baseIngredient.items.isNotEmpty()) stepInputs.add(itemStack(baseIngredient.items[0]))
                        extractSubRecipeInputs(subRecipe, stepInputs)
                        val stepDuration = (Reflect.call(subRecipe, "getProcessingDuration") as? Number)?.toInt()?.takeIf { it > 0 } ?: 20
                        totalDurationTicks += stepDuration
                        val stepTitle = "Step $stepNumber" + if (loops > 1) " (Loop ${loop + 1}/$loops)" else ""
                        val isLastStep = loop == loops - 1 && stepObj === rawSteps[rawSteps.size - 1]
                        layers.add(CoreModelRecipe.CompoundBuilder.LayerSpec(stepTitle, extractStepMachineIcon(subRecipe), stepDuration.toDouble(), baseSU, stepInputs, if (isLastStep) ArrayList(finalOutputs) else ArrayList()))
                        stepNumber++
                    }
                }
                if (layers.isEmpty()) return null
                return CoreModelRecipe.CompoundBuilder.build(defaultMachineName ?: "Sequenced Assembly", defaultMachineIcon ?: id("create:sequenced_assembly"), totalDurationTicks, baseSU, tier ?: Voltage.ULV, layers, startX, startY)
            } catch (ignored: Throwable) { return null }
        }

        /** Adds the step's extra items (the first ingredient is the item being assembled) and its fluids. */
        fun extractSubRecipeInputs(subRecipe: Any, collector: MutableList<Stack>) {
            (Reflect.call(subRecipe, "getIngredients") as? List<*>)?.let { ingList ->
                for (i in 1 until ingList.size) { (ingList[i] as? Ingredient)?.items?.firstOrNull()?.takeIf { !it.isEmpty }?.let { collector.add(itemStack(it)) } }
            }
            (Reflect.call(subRecipe, "getFluidIngredients") as? List<*>)?.let { fluidList ->
                for (fIng in fluidList) {
                    if (fIng == null) continue
                    val amount = (Reflect.call(fIng, "getRequiredAmount") as? Number)?.toLong() ?: 1000L
                    ((Reflect.call(fIng, "getMatchingFluidStacks") as? List<*>)?.firstOrNull()?.let { Reflect.call(it, "getFluid") } as? Fluid)?.let { keyOf(it) }?.let { collector.add(Stack.fluid(it, it.path, amount.toDouble())) }
                }
            }
        }

        @Suppress("DEPRECATION")
        fun extractStepMachineIcon(subRecipe: Any): ResourceLocation? {
            STEP_CLASS_SIMPLE_NAME_MACHINES[subRecipe.javaClass.simpleName]?.let { return it }
            (Reflect.call(subRecipe, "getSerializer") as? RecipeSerializer<*>)?.let { serializer -> (ForgeRegistries.RECIPE_SERIALIZERS.getKey(serializer) ?: BuiltInRegistries.RECIPE_SERIALIZER.getKey(serializer))?.let { SEQUENCED_STEP_MACHINES[it] }?.let { return it } }
            return DEFAULT_STEP_MACHINE
        }
    }

    /** Create: Diesel Generators: diesel engines, distillation and basin fermenting. */
    class Diesel : Compat.KineticAdapter() {
        override val modId get() = MOD_ID
        override val priority get() = 95
        override val isLoaded get() = Compat.anyModLoaded(Toggle.ON, MOD_ID)
        override fun handlesCategory(categoryId: ResourceLocation?) = categoryId != null && MOD_ID == categoryId.namespace
        override fun handlesNode(node: CoreModelNode?) = node != null && (node.machineIcon?.namespace == MOD_ID || handlesCategory(node.recipeCategoryId))
        override fun adaptRecipeDetails(emiRecipe: Any?, backingRecipe: Any?, details: CoreModelRecipe.Details?) = Recipes.adaptRecipeDetails(emiRecipe, backingRecipe, details)
        override fun getEnergyType(node: CoreModelNode?) = if (node?.recipeCategoryId?.let { PASSIVE_PATHS.contains(it.path) } == true) Energy.NONE else Energy.KINETIC_SU
        override fun formatEnergyStats(node: CoreModelNode?, displayMode: CoreModelTypes.PowerDisplay?) = if (node != null && getEnergyType(node) == Energy.NONE) text("gui.gtcalcboard.energy_passive_stat") else super.formatEnergyStats(node, displayMode)
        override fun buildEnergyTooltip(node: CoreModelNode?): List<Component> = if (node != null && getEnergyType(node) == Energy.NONE) arrayListOf<Component>(Component.literal("§a~ " + text("gui.gtcalcboard.energy_passive_stat")), Component.literal(fmt("§7Duration: §f%.4fs §7(§f%,.4f cycles/s§7)", node.role.effectiveDurationSeconds, node.effectiveCyclesPerSecond))) else super.buildEnergyTooltip(node)
        override fun collectNativeCatalogRecipes(collector: MutableList<CoreModelRecipe.Searchable>) { Recipes.collectNativeCatalogRecipes(collector) }

        companion object {
            const val MOD_ID = "createdieselgenerators"
            val PASSIVE_PATHS = setOf("basin_fermenting", "bulk_fermenting", "casting", "distillation", "hammering", "wire_cutting")
        }

        /** Recipe details and engine stats, read from the mod's fuel registry by reflection. */
        object Recipes {
            val CAT_DIESEL_COMBUSTION = id("createdieselgenerators:diesel_combustion")
            val ITEM_DIESEL_ENGINE = id("createdieselgenerators:diesel_engine")
            val ITEM_MODULAR_DIESEL_ENGINE = id("createdieselgenerators:large_diesel_engine")
            val ITEM_HUGE_DIESEL_ENGINE = id("createdieselgenerators:huge_diesel_engine")
            val FLUID_DIESEL = id("createdieselgenerators:diesel")
            val FUEL_TYPE_REGISTRY_KEY: ResourceKey<Registry<Any>> = ResourceKey.createRegistryKey(id("createdieselgenerators:fuel_type"))

            fun adaptRecipeDetails(emiRecipe: Any?, backingRecipe: Any?, details: CoreModelRecipe.Details?): Boolean {
                val catId = Compat.EmiCategory.of(emiRecipe)
                if (catId == null || MOD_ID != catId.namespace) return false
                val duration = (Reflect.call(backingRecipe, "getProcessingDuration") as? Number)?.toInt() ?: 0
                val path = lower(catId.path)
                details!!.tier = Voltage.ULV
                details.energyType = Energy.NONE
                details.eut = 0.0
                details.durationTicks = (if (duration > 0) duration else when (path) { "basin_fermenting", "bulk_fermenting" -> 200; "hammering", "wire_cutting", "diesel_combustion" -> 20; else -> 100 }).toDouble()
                when (path) {
                    "compression_molding" -> {
                        details.energyType = Energy.KINETIC_SU
                        details.eut = Stress.getImpact(Stress.findBlock(id("create:mechanical_press")), 8.0) * 32.0
                        details.extraInputs.add(Stack.stressUnit(details.eut * (details.durationTicks / TICKS_PER_SECOND)))
                    }
                    "diesel_combustion" -> {
                        details.energyType = Energy.KINETIC_SU
                        details.powerFlow = PowerFlow.GENERATOR
                        details.eut = deduceEngineSpec(ITEM_DIESEL_ENGINE, 96, 6144.0, 1.0).totalSu
                        details.tier = Voltage.LV
                        details.extraOutputs.add(Stack.stressUnit(details.eut))
                    }
                }
                return true
            }

            @JvmRecord data class EngineSpec(val rpm: Int, val totalSu: Double, val fuelMbPerSec: Double)

            fun deduceEngineSpec(itemId: ResourceLocation?, fallbackRpm: Int, fallbackSu: Double, fallbackBurnMbPerSec: Double): EngineSpec {
                val fallback = EngineSpec(fallbackRpm, fallbackSu, fallbackBurnMbPerSec)
                if (!ModCompat.isCreateDieselGeneratorsLoaded()) return fallback
                val regAccess = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer()?.registryAccess() ?: CoreCatalog.Crawler.levelRecipeProvider.registryAccess ?: return fallback
                val reg = regAccess.registry(FUEL_TYPE_REGISTRY_KEY).orElse(null) ?: return fallback
                val fuelObj = if (reg.containsKey(FLUID_DIESEL)) reg.get(FLUID_DIESEL) else if (reg.size() > 0) reg.iterator().next() else null
                val propObj = Reflect.call(fuelObj, if (itemId == ITEM_MODULAR_DIESEL_ENGINE) "modular" else if (itemId == ITEM_HUGE_DIESEL_ENGINE) "huge" else "normal") ?: return fallback
                return EngineSpec((Reflect.call(propObj, "speed") as? Number)?.let { Math.round(it.toFloat()) } ?: fallbackRpm, (Reflect.call(propObj, "strength") as? Number)?.toDouble() ?: fallbackSu, (Reflect.call(propObj, "burn") as? Number)?.let { it.toDouble() * 20.0 } ?: fallbackBurnMbPerSec)
            }

            fun createKineticGeneratorNode(itemId: ResourceLocation?, displayName: String?): CoreModelNode? = when (itemId?.path) {
                "diesel_engine" -> buildEngineNode(itemId, displayName, "Diesel Engine", deduceEngineSpec(itemId, 96, 6144.0, 1.0))
                "large_diesel_engine" -> buildEngineNode(itemId, displayName, "Modular Diesel Engine", deduceEngineSpec(itemId, 96, 8192.0, 1.0))
                "huge_diesel_engine" -> buildEngineNode(itemId, displayName, "Huge Diesel Engine", deduceEngineSpec(itemId, 224, 16384.0, 1.0))
                else -> null
            }

            fun buildEngineNode(itemId: ResourceLocation?, displayName: String?, fallbackName: String, spec: EngineSpec): CoreModelNode {
                val node = CoreModelNode.create(if (!blank(displayName)) displayName else CompatCreate.Recipes.getItemDisplayName(itemId, fallbackName), 20.0, spec.totalSu, Voltage.LV)
                node.energyType = Energy.KINETIC_SU
                node.setGenerator(PowerFlow.GENERATOR)
                node.rpm = spec.rpm
                node.properties.set(Properties.BASE_GENERATOR_RPM, spec.rpm)
                node.machineIcon = itemId
                node.recipeCategoryId = CAT_DIESEL_COMBUSTION
                node.addOutput(Stack.stressUnit(spec.totalSu))
                node.addInput(Stack.fluid(FLUID_DIESEL, "Diesel", spec.fuelMbPerSec, 1.0))
                return node
            }

            fun collectNativeCatalogRecipes(collector: MutableList<CoreModelRecipe.Searchable>) {
                if (!ModCompat.isCreateDieselGeneratorsLoaded()) return
                CompatCreate.Recipes.addNativeRecipe(collector, MOD_ID, "diesel_engine", "Diesel Engine", Kinetic.FUEL_ENGINE, ::createKineticGeneratorNode)
                CompatCreate.Recipes.addNativeRecipe(collector, MOD_ID, "large_diesel_engine", "Modular Diesel Engine", Kinetic.FUEL_ENGINE, ::createKineticGeneratorNode)
                CompatCreate.Recipes.addNativeRecipe(collector, MOD_ID, "huge_diesel_engine", "Huge Diesel Engine", Kinetic.FUEL_ENGINE, ::createKineticGeneratorNode)
            }
        }
    }
}
