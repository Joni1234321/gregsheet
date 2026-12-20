package com.gtceu.calcboard.compat
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreCatalogAddon.Category
import com.gtceu.calcboard.core.CoreModelRecipe.Stack
import com.gtceu.calcboard.core.CoreModelTypes.Energy
import com.gtceu.calcboard.core.CoreModelTypes.PowerFlow
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.ModCompat
import com.gtceu.calcboard.core.CoreUtil.Numbers.formatCompactNumber
import com.gtceu.calcboard.core.CoreUtil.Reflect
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.fluid
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.has
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.item
import com.gtceu.calcboard.core.CoreUtil.keyOf
import com.gtceu.calcboard.core.CoreUtil.lower
import com.gtceu.calcboard.core.CoreUtil.readEnum
import com.gtceu.calcboard.core.CoreUtil.text
import java.util.concurrent.ConcurrentHashMap
import net.minecraft.core.registries.Registries
import net.minecraft.nbt.*
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.tags.TagKey
import net.minecraft.world.item.*
import net.minecraft.world.item.crafting.Recipe
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fml.ModList
import net.minecraftforge.registries.ForgeRegistries
/** Thermal Series (Expansion, Foundation, Innovation): dynamos, machines, augments and upgrade kits. */
class CompatThermal : CoreMods.Adapter {
    override val supportedExtensions: Set<Class<out CoreMods.Extension>> get() = setOf(CoreMods.HardwareAddons::class.java, CoreMods.EnergySimulation::class.java, CoreMods.CompoundRecipes::class.java, CoreMods.CapabilityMatrixProvider::class.java)
    override val modId get() = "thermal"
    override val priority get() = 101
    override val isLoaded get() = try { ModList.get() == null || ModCompat.isThermalLoaded() || ModList.get().isLoaded("cofh_core") } catch (ignored: Throwable) { true }
    override fun handlesCategory(categoryId: ResourceLocation?) = categoryId != null && categoryId.namespace.let { it == "thermal" || it == "thermal_expansion" || it == "cofh_core" }

    override fun handlesNode(node: CoreModelNode?): Boolean {
        if (node == null) return false
        if (node.machineIcon?.namespace.equals("gtceu", ignoreCase = true) && CompatGregtechPower.Boilers.isBoilerRecipe(node)) return false
        return Augments.isThermalMachine(node)
    }

    override fun supportsAddons(node: CoreModelNode?) = true
    override fun getApplicableAddonCategories(node: CoreModelNode?): List<Category> = listOf(Category.THERMAL_AUGMENT, Category.CUSTOM)

    /** Augments made for dynamos don't fit machines and the other way round. */
    override fun isAddonCompatible(node: CoreModelNode?, addon: CoreCatalogAddon?): Boolean {
        if (node == null || addon == null) return false
        if (addon.category == Category.CUSTOM) return true
        if (addon.category != Category.THERMAL_AUGMENT) return false
        if (addon !is AugmentAddon) return true
        val isDynamo = Augments.isDynamoNode(node)
        return !(addon.target == AugmentAddon.AugmentTarget.DYNAMO && !isDynamo) && !(addon.target == AugmentAddon.AugmentTarget.MACHINE && isDynamo)
    }

    override fun canInstallAddon(node: CoreModelNode?, addon: CoreCatalogAddon?) = Augments.canInstallThermalAddon(node, addon, ::isAddonCompatible)
    override fun onAddonInstalled(node: CoreModelNode?, addon: CoreCatalogAddon?) { Augments.onThermalAddonInstalled(node, addon) }
    override fun handleInstallAddon(node: CoreModelNode?, addon: CoreCatalogAddon?, shiftClick: Toggle?) { Augments.handleInstallThermalAddon(node, addon, shiftClick) }
    override fun handleUninstallAddon(node: CoreModelNode?, addon: CoreCatalogAddon?) { Augments.handleUninstallThermalAddon(node, addon, ::onAddonRemoved) }
    override fun buildAddonTooltip(node: CoreModelNode?, addon: CoreCatalogAddon?, isActiveAddon: Toggle?, tooltip: MutableList<Component>) { Augments.buildThermalAddonTooltip(node, addon, isActiveAddon, tooltip) }
    /** Thermal needs nothing here; the default would mark the overclock dirty. */
    override fun onAddonRemoved(node: CoreModelNode?, addon: CoreCatalogAddon?) {}
    override fun formatAddonBadge(node: CoreModelNode?, addon: CoreCatalogAddon?) = augmentBadge(addon)
    override fun discoverAddons(collector: MutableList<CoreCatalogAddon>, recipeOutputStacks: List<ItemStack>) { Crawler.discoverAddons(collector, recipeOutputStacks) }
    override fun adaptRecipeDetails(emiRecipe: Any?, backingRecipe: Any?, details: CoreModelRecipe.Details?) = Recipes.adaptRecipeDetails(emiRecipe, backingRecipe, details)
    override fun isThermalMachine(node: CoreModelNode?) = Augments.isThermalMachine(node)

    override fun computeOverclock(node: CoreModelNode?, targetTier: CoreModelTypes.Voltage?, powerFlow: PowerFlow?): CoreModelTypes.Overclock.OverclockResult {
        val scaleFactor = Math.max(1, node!!.combinedParallelMultiplier).toDouble()
        val powerMult = Math.max(0.01, node.combinedEutMultiplier)
        val rawDuration = if (powerFlow == PowerFlow.GENERATOR) node.baseDurationTicks * Math.max(0.01, node.combinedDurationMultiplier) / (scaleFactor * powerMult) else node.baseDurationTicks / (scaleFactor * node.combinedDurationMultiplier)
        return CoreModelTypes.Overclock.OverclockResult(Math.max(1.0, rawDuration), Math.max(1.0, node.baseEUt * scaleFactor * powerMult), if (rawDuration < 1.0 && rawDuration > 0.0) 1.0 / rawDuration else 1.0, 0)
    }

    override fun formatAddonSubtitle(node: CoreModelNode?, addon: CoreCatalogAddon?) = ""
    override fun computeEffectiveParallel(node: CoreModelNode?) = Math.max(1, node!!.parallel)
    override fun computeSingleMachinePower(node: CoreModelNode?) = node?.overclockResult?.eut ?: 0.0

    override fun formatEnergyStats(node: CoreModelNode?, displayMode: CoreModelTypes.PowerDisplay?): String {
        if (node == null) return ""
        if (node.energyType == Energy.HEAT_OR_SELF) return if (node.efficiency < 0.999) fmt("§e♨%.0f%%", node.efficiency * 100.0) else "§6♨"
        return rfStats(node)
    }

    override fun buildEnergyTooltip(node: CoreModelNode?): List<Component> {
        if (node == null) return ArrayList()
        val totPower = node.effectiveTotalEUt
        return if (node.isGenerator) arrayListOf(Component.literal("§a⚡ " + text("gui.gtcalcboard.dynamo_badge")), Component.literal(fmt("§7Total Generation: §a+%,.2f RF/t §7(§a+%,.2f EU/t eq§7)", totPower, totPower / 4.0)), durationLine(node))
        else arrayListOf(Component.literal("§e⚡ " + text("gui.gtcalcboard.total_power")), Component.literal(fmt("§7Total Consumption: §c%,.2f RF/t §7(§c%,.2f EU/t eq§7)", totPower, totPower / 4.0)), durationLine(node))
    }

    override fun getEnergyType(node: CoreModelNode?) = Energy.ELECTRIC_FE
    override fun computeEffectiveIngredientRate(node: CoreModelNode?, stack: Stack?, side: Side?, defaultRate: Double) = waterSteamRate(node, stack, side, defaultRate)
    override fun computeSingleMachineIngredientRate(node: CoreModelNode?, stack: Stack?, side: Side?, defaultRate: Double) = waterSteamRate(node, stack, side, defaultRate)

    companion object {
        init {
            Properties.init()
            CoreCatalogAddon.Factories.register(Category.THERMAL_AUGMENT) { id, name, desc, icon, _ -> AugmentAddon(id, name, desc, icon) }
        }

        val WATER_FLUID_IDS = setOf(id("minecraft:water"), id("minecraft:flowing_water"))
        val STEAM_FLUID_IDS = setOf(id("gtceu:steam"), id("thermal:steam"), id("systeams:steamier"), id("systeams:steamiest"), id("systeams:steamiester"), id("systeams:steamiestest"))

        /** The badge on an installed augment. Also used by the Systeams adapter. */
        fun augmentBadge(addon: CoreCatalogAddon?): String {
            if (addon == null) return ""
            if ((addon is AugmentAddon && addon.isUpgradeKit == Toggle.ON) || addon.parallelMultiplier > 1) return String.format("§d⚡%dx", addon.parallelMultiplier)
            val eut = addon.eutMultiplier != 1.0
            val dur = addon.durationMultiplier != 1.0
            return when {
                eut && dur -> String.format("§e⚡%.1fx ⏱%.1fx", addon.eutMultiplier, addon.durationMultiplier)
                eut -> String.format("§e⚡%.1fx", addon.eutMultiplier)
                dur -> String.format("§a⏱%.1fx", addon.durationMultiplier)
                else -> ""
            }
        }

        /** The recipe's energy in RF, from getEnergy() or the energy field, or 0. */
        fun extractEnergyRF(backing: Any?): Long = (Reflect.call(backing, "getEnergy") as? Number)?.toLong() ?: (Reflect.get(backing, "energy") as? Number)?.toLong() ?: 0L

        /** "+N RF/t" for a dynamo or "N RF/t" for a machine, with the efficiency when below 100%. Also used by Systeams. */
        fun rfStats(node: CoreModelNode): String {
            val rfStr = fmt(if (node.isGenerator) "§a+%,.0f RF/t" else "§e%,.0f RF/t", node.effectiveTotalEUt)
            return if (node.efficiency < 0.999) fmt("§e⚡%.0f%% %s", node.efficiency * 100.0, rfStr) else rfStr
        }

        fun durationLine(node: CoreModelNode): Component = Component.literal(fmt("§7Duration: §f%.4fs §7(§f%,.4f cycles/s§7)", node.role.effectiveDurationSeconds, node.effectiveCyclesPerSecond))
        fun isSteamFluid(id: ResourceLocation?) = id != null && (STEAM_FLUID_IDS.contains(id) || id.path == "steam")

        /** Water in and steam out follow the fuel augments. Also used by Systeams. */
        fun waterSteamRate(node: CoreModelNode?, stack: Stack?, side: Side?, defaultRate: Double): Double {
            if (node == null || stack == null || !stack.isFluid) return defaultRate
            val id = stack.id
            val scaled = if (side == Side.INPUT) id != null && (WATER_FLUID_IDS.contains(id) || id.path == "water") else isSteamFluid(id)
            return if (scaled) defaultRate * Math.max(0.01, node.combinedDurationMultiplier) else defaultRate
        }
    }

    /** Finds Thermal augments and KubeJS upgrade kits that carry AugmentData. */
    object Crawler {
        val CANDIDATE_PATH_PARTS = arrayOf("augment", "upgrade_kit", "integral_component", "reaction_chamber", "injector", "amplifier", "sieve", "throttle")

        fun discoverAddons(collector: MutableList<CoreCatalogAddon>, recipeOutputStacks: List<ItemStack>) {
            val seenIds = collector.mapTo(HashSet()) { it.id }
            val nbtItemSamples = HashMap<Item, ItemStack>()
            val activeRecipeItems = HashSet<Item>()
            for (s in recipeOutputStacks) {
                if (blank(s)) continue
                activeRecipeItems.add(s.item)
                val id = keyOf(s.item) ?: continue
                if (s.hasTag()) nbtItemSamples[s.item] = s
                addAugment(collector, seenIds, s, id)
            }
            try {
                for (item in ForgeRegistries.ITEMS) {
                    val id = keyOf(item) ?: continue
                    // Once recipes are scanned, only items that some recipe makes.
                    if (activeRecipeItems.isNotEmpty() && !activeRecipeItems.contains(item)) continue
                    if (!Augments.isThermalNamespace(id.namespace) && id.namespace != "kubejs" && CANDIDATE_PATH_PARTS.none { id.path.contains(it) }) continue
                    if (CoreCatalog.Crawler.isItemDisabledOrHidden(item, activeRecipeItems)) continue
                    addAugment(collector, seenIds, nbtItemSamples.getOrDefault(item, ItemStack(item)), id)
                }
            } catch (ignored: Throwable) {}
        }

        /** Reads the stack by reflection on its item, so anything can fail. */
        fun addAugment(collector: MutableList<CoreCatalogAddon>, seenIds: MutableSet<String>, stack: ItemStack, id: ResourceLocation) {
            try { Augments.parseThermalAugment(stack, id)?.let { if (seenIds.add(it.id)) collector.add(it) } } catch (ignored: Throwable) {}
        }
    }

    /** Thermal's saved node settings. The key name is saved in boards. */
    object Properties {
        val THERMAL_BASE_ENERGY_RF: CoreModelProps.Key<Double> = CoreModelProps.register(CoreModelProps.Key.ofDouble("thermal_base_energy_rf", 0.0))
        /** Loading the class registers the key. */
        fun init() {}
    }

    /** Thermal recipe details: dynamos make RF, machines use it. */
    object Recipes {
        fun adaptRecipeDetails(emiRecipeObj: Any?, backing: Any?, details: CoreModelRecipe.Details?): Boolean {
            val catId = if (ModCompat.isEmiLoaded()) Compat.EmiCategory.of(emiRecipeObj) else null
            if (catId != null) { if (catId.namespace !in listOf("thermal", "thermal_expansion", "cofh_core", "systeams")) return false }
            else if (backing != null && !has(backing.javaClass.name.lowercase(), "thermal", "cofh", "systeams")) return false
            val energyRF = extractEnergyRF(backing)
            if (energyRF <= 0) return false
            val powerFlow = if (Augments.isDynamoRecipe(backing) || (catId != null && Augments.isDynamoItem(catId))) PowerFlow.GENERATOR else PowerFlow.CONSUMER
            val basePowerRF = if (powerFlow == PowerFlow.GENERATOR) Augments.getThermalDynamoBasePowerRF() else Augments.getThermalMachineBasePowerRF()
            details!!.powerFlow = powerFlow
            details.energyType = Energy.ELECTRIC_FE
            details.eut = basePowerRF
            details.durationTicks = Math.max(1.0, energyRF.toDouble() / basePowerRF)
            details.tier = CoreModelTypes.Voltage.LV
            return true
        }
    }

    /** A Thermal augment or upgrade kit. Kits scale the machine; augments change power and fuel. */
    class AugmentAddon(id: String, name: String?, description: String?, itemIcon: ResourceLocation?) : CoreCatalogAddon(id, name, Category.THERMAL_AUGMENT, description, itemIcon) {
        enum class AugmentTarget { ALL, DYNAMO, MACHINE }
        var isUpgradeKit = Toggle.OFF
        var target = AugmentTarget.ALL
        init { modId = "thermal" }

        constructor(id: String, name: String?, description: String?, itemIcon: ResourceLocation?, parallel: Int, durationMultiplier: Double, eutMultiplier: Double, isUpgradeKit: Toggle, target: AugmentTarget?) : this(id, name, description, itemIcon) {
            this.isUpgradeKit = isUpgradeKit
            upgradeTierKit = isUpgradeKit
            this.target = target ?: AugmentTarget.ALL
            setParallelMultiplier(parallel)
            setDurationMultiplier(durationMultiplier)
            setEutMultiplier(eutMultiplier)
            powerConstant = Toggle.ON // Thermal keeps its scaled base power instead of GregTech overclocking
        }

        override fun copy(): CoreCatalogAddon {
            val cp = AugmentAddon(id, getName(), getDescription(), itemIcon, parallelMultiplier, durationMultiplier, eutMultiplier, isUpgradeKit, target)
            cp.modId = getModId()
            cp.discoverySource = discoverySource
            cp.setItemStackSample(getItemStackSample())
            return cp
        }

        override fun serializeNBT(): CompoundTag = super.serializeNBT().also {
            it.putBoolean("isUpgradeKit", isUpgradeKit == Toggle.ON)
            it.putString("augmentTarget", target.name)
        }

        override fun deserializeAdditionalNBT(tag: CompoundTag) {
            super.deserializeAdditionalNBT(tag)
            isUpgradeKit = if (tag.getBoolean("isUpgradeKit")) Toggle.ON else Toggle.OFF
            if (tag.contains("augmentTarget")) target = readEnum(tag, "augmentTarget", AugmentTarget::class.java, target)
        }
    }

    /** Reads augments, recognises dynamos and machines, and installs augments with Thermal's slot rules. */
    object Augments {
        val DYNAMO_BLOCK_ENTITY_CLS = Reflect.cls("cofh.thermal.expansion.block.entity.dynamo.DynamoBlockEntity")
        val MACHINE_BLOCK_ENTITY_CLS = Reflect.cls("cofh.thermal.expansion.block.entity.machine.MachineBlockEntity")
        val THERMAL_CORE_CONFIG_CLS = Reflect.cls("cofh.thermal.core.config.ThermalCoreConfig")
        const val MAX_AUGMENTS = 3
        val AUGMENT_KEYS = arrayOf("Scale", "BaseMod", "DynScale", "DynamoScale", "Parallel", "Factor", "Tier", "Level", "DynamoPower", "DynPower", "PowerMod", "EnergyMod", "ProcessPower", "MachinePower", "SteamMod", "DynamoEnergy", "DynEnergy", "SpeedMod", "FuelMod", "EfficiencyMod", "ProcessEnergy", "MachineEnergy", "ProcessSpeed", "Type", "AugmentData")
        val DYNAMO_AUGMENT_TYPES = setOf("dynamo", "fuel")
        val MACHINE_AUGMENT_TYPES = setOf("machine", "process")
        val DYNAMO_AUGMENT_PATHS = setOf("dynamo", "reaction_chamber", "injector", "flux_linkage")
        val MACHINE_AUGMENT_PATHS = setOf("machine", "sieve", "reclamation", "catalyst", "filter")
        val KNOWN_DYNAMO_CATEGORIES = setOf(id("thermal:dynamo_stirling"), id("thermal:dynamo_compression"), id("thermal:dynamo_magmatic"), id("thermal:dynamo_numismatic"), id("thermal:dynamo_lapidary"), id("thermal:dynamo_disenchantment"), id("thermal:dynamo_gourmand"), id("thermal:stirling_fuel"), id("thermal:compression_fuel"), id("thermal:magmatic_fuel"), id("thermal:numismatic_fuel"), id("thermal:lapidary_fuel"), id("thermal:disenchantment_fuel"), id("thermal:gourmand_fuel"), id("thermal:dynamo_steam"), id("systeams:steam_dynamo"))

        fun parseThermalAugment(stack: ItemStack, id: ResourceLocation): CoreCatalogAddon? {
            if (blank(stack)) return null
            val augTag = extractAugmentTag(stack) ?: return null
            return parseThermalAugmentTag(augTag, stack.hoverName.string, id)?.also {
                it.setItemStackSample(stack)
                it.discoverySource = (if (stack.hasTag()) "Active Recipe Output NBT (AugmentData)" else "Thermal IAugmentItem Reflection") + " [" + id + "]"
            }
        }

        /** The augment data from the stack's NBT, else from an augment-looking method or field on its item. */
        fun extractAugmentTag(stack: ItemStack): CompoundTag? {
            if (stack.hasTag()) {
                val tag = stack.tag!!
                if (tag.contains("AugmentData")) return tag.getCompound("AugmentData")
                if (hasAnyAugmentKey(tag)) return tag
            }
            val item = stack.item
            for (m in item.javaClass.methods) {
                if (!has(lower(m.name), "augment", "data")) continue
                try {
                    val res = if (m.parameterCount == 1 && m.parameterTypes[0].isAssignableFrom(ItemStack::class.java)) m.invoke(item, stack) else if (m.parameterCount == 0) m.invoke(item) else null
                    if (res is CompoundTag && hasAnyAugmentKey(res)) return res
                } catch (ignored: ReflectiveOperationException) {}
            }
            for (cl in generateSequence<Class<*>>(item.javaClass) { it.superclass }.takeWhile { it != Any::class.java }) {
                for (f in cl.declaredFields) {
                    try {
                        f.isAccessible = true
                        val ct = f.get(item) as? CompoundTag ?: continue
                        if (ct.contains("AugmentData")) return ct.getCompound("AugmentData")
                        if (hasAnyAugmentKey(ct)) return ct
                    } catch (ignored: ReflectiveOperationException) {}
                }
            }
            return null
        }

        fun hasAnyAugmentKey(tag: CompoundTag) = !tag.isEmpty && AUGMENT_KEYS.any { tag.contains(it) }

        fun parseThermalAugmentTag(tag: CompoundTag, name: String, id: ResourceLocation): CoreCatalogAddon? {
            val augTag = if (tag.contains("AugmentData")) tag.getCompound("AugmentData") else tag
            val parallel = listOf("Scale", "BaseMod", "Factor", "Tier", "Level", "DynScale", "DynamoScale", "MachineScale", "Parallel").firstNotNullOfOrNull { k -> (augTag.get(k) as? NumericTag)?.let { Math.round(it.asDouble).toInt() }?.takeIf { it > 0 } } ?: 1
            val eutMult = calculateEutMultiplier(augTag)
            val durMult = calculateDurationMultiplier(augTag)
            if (parallel <= 1 && eutMult == 1.0 && durMult == 1.0) return null
            val isKit = if (parallel > 1) Toggle.ON else Toggle.OFF
            val addon = AugmentAddon(id.toString() + (if (isKit == Toggle.ON) "_scale_$parallel" else ""), if (blank(name)) id.path else name, formatAugmentDescription(isKit, parallel, eutMult, durMult), id, parallel, durMult, eutMult, isKit, resolveAugmentTarget(augTag, id, isKit))
            addon.discoverySource = "AugmentData NBT Tag [$id]"
            return addon
        }

        fun calculateEutMultiplier(augTag: CompoundTag) = when {
            augTag.contains("DynamoPower") || augTag.contains("DynPower") -> 1.0 + tagNumber(augTag, 0.0, "DynamoPower", "DynPower")
            augTag.contains("MachinePower") || augTag.contains("ProcessPower") -> 1.0 + tagNumber(augTag, 0.0, "MachinePower", "ProcessPower")
            augTag.contains("PowerMod") || augTag.contains("EnergyMod") -> tagNumber(augTag, 1.0, "PowerMod", "EnergyMod")
            else -> 1.0
        }

        fun calculateDurationMultiplier(augTag: CompoundTag) = when {
            augTag.contains("DynamoEnergy") || augTag.contains("DynEnergy") -> tagNumber(augTag, 1.0, "DynamoEnergy", "DynEnergy")
            augTag.contains("MachineSpeed") || augTag.contains("ProcessSpeed") -> tagNumber(augTag, 0.0, "MachineSpeed", "ProcessSpeed").let { if (it > 0) 1.0 / (1.0 + it) else 1.0 }
            augTag.contains("SpeedMod") -> tagNumber(augTag, 1.0, "SpeedMod").let { if (it > 0) 1.0 / it else 1.0 }
            augTag.contains("FuelMod") -> tagNumber(augTag, 1.0, "FuelMod")
            augTag.contains("EfficiencyMod") || augTag.contains("ProcessEnergy") || augTag.contains("MachineEnergy") -> tagNumber(augTag, 1.0, "EfficiencyMod", "ProcessEnergy", "MachineEnergy")
            else -> 1.0
        }

        fun resolveAugmentTarget(augTag: CompoundTag, id: ResourceLocation, isKit: Toggle): AugmentAddon.AugmentTarget {
            if (isKit == Toggle.ON) return AugmentAddon.AugmentTarget.ALL
            val typeStr = augTag.getString("Type").lowercase()
            val path = lower(id.path)
            if (listOf("DynamoPower", "DynPower", "DynamoEnergy", "DynEnergy", "FuelMod").any { augTag.contains(it) } || DYNAMO_AUGMENT_TYPES.contains(typeStr) || path.startsWith("dynamo") || DYNAMO_AUGMENT_PATHS.contains(path)) return AugmentAddon.AugmentTarget.DYNAMO
            if (listOf("MachinePower", "ProcessPower", "MachineSpeed", "ProcessSpeed", "MachineEnergy").any { augTag.contains(it) } || MACHINE_AUGMENT_TYPES.contains(typeStr) || path.startsWith("machine") || MACHINE_AUGMENT_PATHS.contains(path)) return AugmentAddon.AugmentTarget.MACHINE
            return AugmentAddon.AugmentTarget.ALL
        }

        fun formatAugmentDescription(isKit: Toggle, parallel: Int, eutMult: Double, durMult: Double) = when {
            isKit == Toggle.ON -> fmt("⚡ %dx Scale", parallel)
            eutMult != 1.0 && durMult != 1.0 -> fmt("⚡%+d%% · ⏱%+d%%", Math.round((eutMult - 1.0) * 100).toInt(), Math.round((durMult - 1.0) * 100).toInt())
            durMult != 1.0 -> fmt("⏱ Fuel: %+d%%", Math.round((durMult - 1.0) * 100).toInt())
            eutMult != 1.0 -> fmt("⚡ Output: %+d%%", Math.round((eutMult - 1.0) * 100).toInt())
            else -> ""
        }

        fun isDynamoNode(node: CoreModelNode?): Boolean {
            if (node == null) return false
            if (node.isGenerator || node.baseEUt < 0) return true
            if (node.recipeCategoryId?.let { KNOWN_DYNAMO_CATEGORIES.contains(it) } == true) return true
            val icon = node.machineIcon
            return icon != null && (KNOWN_DYNAMO_CATEGORIES.contains(icon) || isDynamoItem(icon))
        }

        /** The first of these numeric tags, or the default. */
        fun tagNumber(tag: CompoundTag, def: Double, vararg keys: String) = keys.firstNotNullOfOrNull { (tag.get(it) as? NumericTag)?.asDouble } ?: def

        fun isThermalMachine(node: CoreModelNode?): Boolean {
            if (node == null) return false
            val icon = node.machineIcon
            if (icon != null && (isThermalNamespace(icon.namespace) || hasItemTag(icon, "thermal:dynamos", "systeams:dynamos", "thermal:machines", "systeams:machines", "systeams:boilers"))) return true
            if (node.recipeCategoryId?.let { isThermalNamespace(it.namespace) } == true) return true
            return node.addons.any { it is AugmentAddon || it.category === Category.THERMAL_AUGMENT || "thermal" == it.getModId() }
        }

        fun isThermalNamespace(ns: String) = when (lower(ns)) {
            "thermal", "thermal_expansion", "thermal_foundation", "thermal_innovation", "thermal_extra", "cofh_core", "systeams" -> true
            else -> false
        }

        fun isDynamoItem(itemId: ResourceLocation?) = hasItemTag(itemId, "thermal:dynamos", "systeams:dynamos", "forge:dynamos") || itemClassNameContains(itemId, "Dynamo")
        fun isBoilerItem(itemId: ResourceLocation?) = hasItemTag(itemId, "systeams:boilers", "thermal:boilers", "forge:boilers") || itemClassNameContains(itemId, "Boiler")

        /** Whether the item's class, a superclass, or one of their interfaces has the text in its simple name. */
        fun itemClassNameContains(itemId: ResourceLocation?, searchName: String): Boolean {
            val item = (if (itemId == null) null else item(itemId)) ?: return false
            return generateSequence<Class<*>>(item.javaClass) { it.superclass }.takeWhile { it != Any::class.java }.any { cur -> cur.simpleName.contains(searchName) || cur.interfaces.any { it.simpleName.contains(searchName) } }
        }

        fun hasItemTag(itemId: ResourceLocation?, vararg tagIds: String): Boolean {
            val item = (if (itemId == null) null else item(itemId)) ?: return false
            val holder = ForgeRegistries.ITEMS.getHolder(item).orElse(null) ?: return false
            return tagIds.any { holder.containsTag(TagKey.create(Registries.ITEM, id(it))) }
        }

        /** A fuel recipe: Thermal's or Systeams' fuel class, or a class or interface named like a fuel or dynamo recipe. */
        fun isDynamoRecipe(backing: Any?): Boolean {
            if (backing == null) return false
            for (cl in generateSequence<Class<*>>(backing.javaClass) { it.superclass }.takeWhile { it != Any::class.java }) {
                if (cl.name == "cofh.thermal.lib.util.recipes.ThermalFuel" || cl.name == "chiefarug.mods.systeams.recipe.SteamFuel" || cl.simpleName.endsWith("Fuel") || cl.simpleName.endsWith("FuelRecipe")) return true
                if (cl.interfaces.any { it.simpleName.endsWith("Fuel") || it.simpleName.endsWith("FuelRecipe") || it.simpleName.contains("Dynamo") }) return true
            }
            return false
        }

        fun getThermalDynamoBasePowerRF(): Double {
            val power = readStaticDoubleField(DYNAMO_BLOCK_ENTITY_CLS) { it.equals("BASE_POWER", ignoreCase = true) || it.equals("DEFAULT_POWER", ignoreCase = true) }
            if (power > 0) return power
            return readStaticDoubleField(THERMAL_CORE_CONFIG_CLS) { has(lower(it), "dynamopower", "defaultpower") }.let { if (it > 0) it else 200.0 }
        }

        fun getThermalMachineBasePowerRF() = readStaticDoubleField(MACHINE_BLOCK_ENTITY_CLS) { it.equals("BASE_POWER", ignoreCase = true) || it.equals("DEFAULT_POWER", ignoreCase = true) }.let { if (it > 0) it else 20.0 }

        fun readStaticDoubleField(cls: Class<*>?, nameFilter: (String) -> Boolean): Double {
            if (cls == null) return 0.0
            for (f in cls.declaredFields) {
                if (!nameFilter(f.name)) continue
                try {
                    f.isAccessible = true
                    val num = f.get(null) as? Number
                    if (num != null && num.toDouble() > 0) return num.toDouble()
                } catch (ignored: ReflectiveOperationException) {}
            }
            return 0.0
        }

        fun isThermalUpgradeKit(addon: CoreCatalogAddon?): Boolean {
            if (addon == null) return false
            if ((addon is AugmentAddon && addon.isUpgradeKit == Toggle.ON) || addon.upgradeTierKit == Toggle.ON) return true
            return addon.category === Category.THERMAL_AUGMENT && addon.parallelMultiplier > 1
        }

        fun augmentCount(node: CoreModelNode) = node.addons.count { !isThermalUpgradeKit(it) }

        /** One upgrade kit of each kind, and up to three augments. */
        fun canInstallThermalAddon(node: CoreModelNode?, addon: CoreCatalogAddon?, compatibilityChecker: (CoreModelNode?, CoreCatalogAddon?) -> Boolean): Boolean {
            if (node == null || addon == null || !compatibilityChecker(node, addon)) return false
            if (isThermalUpgradeKit(addon)) return node.countOf(addon) == 0
            return augmentCount(node) < MAX_AUGMENTS
        }

        /** A new upgrade kit replaces the old one. */
        fun onThermalAddonInstalled(node: CoreModelNode?, addon: CoreCatalogAddon?) {
            if (node == null || addon == null) return
            if (isThermalUpgradeKit(addon)) node.addons.removeIf { isThermalUpgradeKit(it) }
            node.addons.add(addon)
        }

        /** Shift-click fills the free augment slots. */
        fun handleInstallThermalAddon(node: CoreModelNode?, addon: CoreCatalogAddon?, shiftClick: Toggle?) {
            if (node == null || addon == null) return
            if (isThermalUpgradeKit(addon)) {
                onThermalAddonInstalled(node, addon.copy())
                return
            }
            val free = MAX_AUGMENTS - augmentCount(node)
            repeat(if (shiftClick == Toggle.ON) free else Math.min(1, free)) { onThermalAddonInstalled(node, addon.copy()) }
        }

        fun handleUninstallThermalAddon(node: CoreModelNode?, addon: CoreCatalogAddon?, onRemovedCallback: (CoreModelNode?, CoreCatalogAddon?) -> Unit) {
            if (node == null || addon == null) return
            if (isThermalUpgradeKit(addon)) {
                node.addons.removeIf { it.id == addon.id || isThermalUpgradeKit(it) }
                onRemovedCallback(node, addon)
            }
            else { node.removeSingleAddon(addon.id) }
        }

        fun line(prefix: String, key: String, vararg args: Any?): Component = Component.literal(prefix).append(Component.translatable("gui.gtcalcboard.addon.thermal.$key", *args))

        fun buildThermalAddonTooltip(node: CoreModelNode?, addon: CoreCatalogAddon?, isActiveAddon: Toggle?, tooltip: MutableList<Component>) {
            if (addon == null) return
            if (isThermalUpgradeKit(addon)) {
                tooltip.add(line("§6", "upgrade_desc", addon.parallelMultiplier))
                tooltip.add(if (isActiveAddon == Toggle.ON || (node != null && node.countOf(addon) > 0)) line("§c", "remove_kit") else line("§a", "install_kit"))
                return
            }
            val powerFlow = if (node != null && (node.isGenerator || isDynamoNode(node))) PowerFlow.GENERATOR else PowerFlow.CONSUMER
            val eutMult = addon.eutMultiplier
            val durMult = addon.durationMultiplier
            val parallel = addon.parallelMultiplier
            if (parallel > 1) tooltip.add(line("§d⚡ ", "scale_factor", parallel))
            if (eutMult != 1.0) tooltip.add(line("§b⚡ ", if (powerFlow == PowerFlow.GENERATOR) "power_output" else "machine_power", fmt("%+d%%", Math.round((eutMult - 1.0) * 100).toInt()), fmt("%.2fx", eutMult)))
            if (durMult != 1.0) tooltip.add(line("§e⏱ ", if (powerFlow == PowerFlow.GENERATOR) "fuel_energy" else "process_duration", fmt("%.2fx", durMult), fmt("%+d%%", Math.round((durMult - 1.0) * 100).toInt())))
            val totalRegAugs = if (node != null) augmentCount(node) else 0
            val targetCount = node?.countOf(addon) ?: 0
            if (targetCount > 1 && (eutMult != 1.0 || durMult != 1.0 || parallel > 1)) {
                val sb = StringBuilder()
                if (parallel > 1) sb.append(fmt("⚡%dx ", Math.pow(parallel.toDouble(), targetCount.toDouble()).toInt()))
                if (eutMult != 1.0) sb.append(fmt("⚡%.2fx ", Math.pow(eutMult, targetCount.toDouble())))
                if (durMult != 1.0) sb.append(fmt("⏱%.2fx ", Math.pow(durMult, targetCount.toDouble())))
                tooltip.add(line("§a  ↳ ", "combined_effect", targetCount, sb.toString().trim()))
            }
            tooltip.add(line("§7", "slots", totalRegAugs))
            if (targetCount > 0) {
                tooltip.add(line("§a", "installed", targetCount))
                if (isActiveAddon == Toggle.OFF) {
                    if (totalRegAugs < MAX_AUGMENTS) tooltip.add(line("§a", "add_copy"))
                    tooltip.add(line("§c", "remove_copy"))
                }
            }
            else { tooltip.add(if (totalRegAugs < MAX_AUGMENTS) line("§a", "install") else line("§e", "slots_full")) }
        }
    }
}

/** Thermal Systeams: boilers that turn dynamo fuel into steam, and the steam dynamo. */
class CompatSteam : CoreMods.Adapter {
    override val supportedExtensions: Set<Class<out CoreMods.Extension>> get() = setOf(CoreMods.EnergySimulation::class.java, CoreMods.CompoundRecipes::class.java)
    override val modId get() = "systeams"
    override val priority get() = 110
    override val isLoaded get() = Compat.anyModLoaded(Toggle.OFF, "systeams")

    override fun handlesCategory(categoryId: ResourceLocation?): Boolean {
        if (categoryId == null) return false
        val ns = categoryId.namespace
        return ns == "systeams" || (ns == "thermal" && CompatThermal.Augments.isBoilerItem(categoryId))
    }

    override fun handlesNode(node: CoreModelNode?): Boolean {
        if (node == null) return false
        val icon = node.machineIcon
        if (icon != null) {
            if (icon.namespace == "gtceu") return false
            if (icon.namespace == "systeams" || (icon.namespace == "thermal" && CompatThermal.Augments.isBoilerItem(icon))) return true
        }
        return handlesCategory(node.recipeCategoryId)
    }

    override fun supportsAddons(node: CoreModelNode?) = true
    override fun getApplicableAddonCategories(node: CoreModelNode?): List<CoreCatalogAddon.Category> = listOf(CoreCatalogAddon.Category.THERMAL_AUGMENT, CoreCatalogAddon.Category.CUSTOM)
    override fun canInstallAddon(node: CoreModelNode?, addon: CoreCatalogAddon?) = CompatThermal.Augments.canInstallThermalAddon(node, addon, ::isAddonCompatible)
    override fun onAddonInstalled(node: CoreModelNode?, addon: CoreCatalogAddon?) { CompatThermal.Augments.onThermalAddonInstalled(node, addon) }
    override fun handleInstallAddon(node: CoreModelNode?, addon: CoreCatalogAddon?, shiftClick: Toggle?) { CompatThermal.Augments.handleInstallThermalAddon(node, addon, shiftClick) }
    override fun handleUninstallAddon(node: CoreModelNode?, addon: CoreCatalogAddon?) { CompatThermal.Augments.handleUninstallThermalAddon(node, addon, ::onAddonRemoved) }
    override fun buildAddonTooltip(node: CoreModelNode?, addon: CoreCatalogAddon?, isActiveAddon: Toggle?, tooltip: MutableList<Component>) { CompatThermal.Augments.buildThermalAddonTooltip(node, addon, isActiveAddon, tooltip) }

    override fun adaptRecipeDetails(emiRecipe: Any?, backingRecipe: Any?, details: CoreModelRecipe.Details?): Boolean {
        val catId = if (ModCompat.isEmiLoaded()) Compat.EmiCategory.of(emiRecipe) else null
        if (catId == null || !handlesCategory(catId)) return false
        if (CompatThermal.Augments.isDynamoRecipe(backingRecipe) || CompatThermal.Augments.isDynamoItem(catId)) return Recipes.adaptSteamDynamoRecipe(backingRecipe, details!!)
        return Recipes.adaptBoilerRecipe(backingRecipe, details!!, catId)
    }

    /** Dynamos scale RF/t with augments; boilers make none. Augments speed both up, fuel augments slow them. */
    override fun computeOverclock(node: CoreModelNode?, targetTier: CoreModelTypes.Voltage?, powerFlow: PowerFlow?): CoreModelTypes.Overclock.OverclockResult {
        val scaleFactor = Math.max(1, node!!.combinedParallelMultiplier).toDouble()
        val powerMult = Math.max(0.01, node.combinedEutMultiplier)
        val rawDuration = node.baseDurationTicks * Math.max(0.01, node.combinedDurationMultiplier) / (scaleFactor * powerMult)
        return CoreModelTypes.Overclock.OverclockResult(Math.max(1.0, rawDuration), if (node.isGenerator) node.baseEUt * scaleFactor * powerMult else 0.0, if (rawDuration < 1.0 && rawDuration > 0.0) 1.0 / rawDuration else 1.0, 0)
    }

    override fun formatAddonSubtitle(node: CoreModelNode?, addon: CoreCatalogAddon?) = ""
    override fun formatAddonBadge(node: CoreModelNode?, addon: CoreCatalogAddon?) = CompatThermal.augmentBadge(addon)
    override fun computeEffectiveParallel(node: CoreModelNode?) = Math.max(1, node!!.parallel)
    override fun computeSingleMachinePower(node: CoreModelNode?) = node?.overclockResult?.eut ?: 0.0

    override fun formatEnergyStats(node: CoreModelNode?, displayMode: CoreModelTypes.PowerDisplay?): String {
        if (node == null) return ""
        if (isDynamoMode(node)) return CompatThermal.rfStats(node)
        if (node.efficiency < 0.999) return fmt("§e♨%.0f%%", node.efficiency * 100.0)
        val steamRate = steamRate(node)
        if (steamRate <= 0) return "§6♨"
        return "§b♨ +" + (if (steamRate >= 1000.0) formatCompactNumber(steamRate / 1000.0) + " B/s" else formatCompactNumber(steamRate) + " mB/s") + " Steam"
    }

    override fun buildEnergyTooltip(node: CoreModelNode?): List<Component> {
        val lines = ArrayList<Component>()
        if (node == null) return lines
        if (isDynamoMode(node)) {
            val totPower = node.effectiveTotalEUt
            lines.add(Component.literal("§a⚡ " + text("gui.gtcalcboard.dynamo_badge")))
            lines.add(Component.literal(fmt("§7Total Generation: §a+%,.2f RF/t §7(§a+%,.2f EU/t eq§7)", totPower, totPower / 4.0)))
        } else {
            lines.add(Component.literal("§6♨ " + text("gui.gtcalcboard.boiler_badge")))
            val steamRate = steamRate(node)
            if (steamRate > 0) lines.add(Component.literal(fmt("§7Total Steam: §b+%,.2f mB/s §7(§b+%,.2f mB/t§7)", steamRate, steamRate / 20.0)))
        }
        lines.add(CompatThermal.durationLine(node))
        return lines
    }

    override fun computeEffectiveIngredientRate(node: CoreModelNode?, stack: Stack?, side: Side?, defaultRate: Double) = CompatThermal.waterSteamRate(node, stack, side, defaultRate)
    override fun computeSingleMachineIngredientRate(node: CoreModelNode?, stack: Stack?, side: Side?, defaultRate: Double) = CompatThermal.waterSteamRate(node, stack, side, defaultRate)

    companion object {
        fun isDynamoMode(node: CoreModelNode) = node.isGenerator || node.energyType == Energy.ELECTRIC_FE
        fun steamRate(node: CoreModelNode) = node.calculateEffectiveOutputRates().entries.filter { it.key.isFluid && CompatThermal.isSteamFluid(it.key.id) }.sumOf { it.value }
    }

    /** Boiler and steam dynamo recipes, the boiler's input fluid, and Systeams' config values read by reflection. */
    object Recipes {
        val WATER = id("minecraft:water")
        val GT_STEAM = id("gtceu:steam")
        val DYNAMO_BOILER_TYPES = setOf("lapidary", "stirling", "compression", "gourmand", "magmatic", "pneumatic", "disenchantment")
        /** Fuel categories, boilers, dynamos and boiling recipes, each to its systeams:type. */
        val KNOWN_BOILER_CATEGORY_MAP = HashMap<ResourceLocation?, ResourceLocation?>().apply { for (type in DYNAMO_BOILER_TYPES) { for (s in arrayOf("thermal:${type}_fuel", "systeams:${type}_boiler", "thermal:dynamo_$type", "systeams:boiling/$type")) put(id(s), id("systeams:$type")) } }
        val STEAM_DYNAMO_IDS = setOf(id("thermal:dynamo_steam"), id("systeams:steam_dynamo"), id("thermal:steam"), id("systeams:steam"))
        val SYSTEAMS_FLUID_NAMES = mapOf(id("systeams:steamier") to "Warm Steam", id("systeams:steamiest") to "Hot Steam", id("systeams:steamiester") to "Superhot Steam", id("systeams:steamiestest") to "Plasma", WATER to "Water", GT_STEAM to "Steam")
        const val DEFAULT_STEAM_DYNAMO_BASE_POWER = 400.0
        const val DEFAULT_STEAM_RATIO = 0.5
        const val DEFAULT_SPEED_MULTIPLIER = 15.0
        const val DEFAULT_WATER_TO_STEAM_RATIO = 0.25
        val STEAM_RATIO_SUPPLIERS = ConcurrentHashMap<String, () -> Double>()
        val SPEED_MULTIPLIER_SUPPLIERS = ConcurrentHashMap<String, () -> Double>()
        val SYSTEAMS_CONFIG = Reflect.cls("chiefarug.mods.systeams.SysteamsConfig")
        val STEAM_DYNAMO_BASE_POWER = configValue("STEAM_DYNAMO_BASE_POWER", DEFAULT_STEAM_DYNAMO_BASE_POWER)
        val BOILING_RECIPES = Reflect.callStatic(Reflect.cls("chiefarug.mods.systeams.recipe.BoilingRecipeManager"), "instance")

        /** Reads a Systeams config value each time, falling back to the default. */
        fun configValue(fieldName: String, defaultVal: Double): () -> Double {
            val value = Reflect.getStatic(SYSTEAMS_CONFIG, fieldName)
            return { (Reflect.call(value, "get") as? Number)?.toDouble() ?: defaultVal }
        }

        fun adaptSteamDynamoRecipe(backing: Any?, details: CoreModelRecipe.Details): Boolean {
            val energyRF = CompatThermal.extractEnergyRF(backing)
            if (energyRF <= 0) return false
            val basePowerRF = STEAM_DYNAMO_BASE_POWER()
            details.powerFlow = PowerFlow.GENERATOR
            details.energyType = Energy.ELECTRIC_FE
            details.eut = basePowerRF
            details.durationTicks = Math.max(1.0, energyRF.toDouble() / basePowerRF)
            details.tier = CoreModelTypes.Voltage.LV
            details.overrideOutputs = Toggle.OFF
            return true
        }

        fun adaptBoilerRecipe(backing: Any?, details: CoreModelRecipe.Details, catId: ResourceLocation): Boolean {
            val energyRF = CompatThermal.extractEnergyRF(backing)
            if (energyRF <= 0) return false
            val effectiveCat = if (CompatGregtechPower.Boilers.isBoilerCategory(catId)) KNOWN_BOILER_CATEGORY_MAP[catId] ?: (backing as? Recipe<*>)?.let { KNOWN_BOILER_CATEGORY_MAP[it.id] } ?: catId else catId
            val totalSteam = energyRF.toDouble() * getSteamRatio(effectiveCat)
            val totalWater = totalSteam * getWaterToSteamRatio()
            details.overrideOutputs = Toggle.ON
            details.customOutputs.clear()
            details.customOutputs.add(Stack.fluid(GT_STEAM, "Steam", totalSteam))
            details.extraInputs.add(Stack.fluid(WATER, "Water", totalWater).also { it.setAlternatives(getAllBoilingFluidInputs()) })
            details.powerFlow = PowerFlow.CONSUMER
            details.eut = 0.0
            details.energyType = Energy.HEAT_OR_SELF
            details.durationTicks = Math.max(1.0, totalSteam / getBaseSteamPerTick(effectiveCat))
            details.tier = CoreModelTypes.Voltage.LV
            return true
        }

        data class BoiledFluidResult(val outputFluidId: ResourceLocation?, val outputName: String?, val waterToSteamRatio: Double)

        /** Water, plus Thermal steam and the Systeams steams that can be boiled further. */
        fun getAllBoilingFluidInputs(): List<ResourceLocation?> {
            val list = arrayListOf(WATER)
            if (ModCompat.isThermalLoaded()) list.add(id("thermal:steam"))
            if (ModCompat.isSysteamsLoaded()) { for (s in arrayOf("systeams:steam", "systeams:steamier", "systeams:steamiest", "systeams:steamiester")) list.add(id(s)) }
            return list
        }

        /** What boiling this fluid gives: asked from Systeams, else the next steam up, else GregTech steam. */
        fun getBoiledResult(inputFluidId: ResourceLocation): BoiledFluidResult {
            extractBoiledResultFromMod(inputFluidId)?.let { return it }
            if (ModCompat.isSysteamsLoaded()) {
                val next = when (inputFluidId.path) {
                    "steam" -> "steamier"
                    "steamier", "warm_steam" -> "steamiest"
                    "steamiest", "hot_steam" -> "steamiester"
                    "steamiester", "superhot_steam" -> "steamiestest"
                    else -> null
                }
                if (next != null) return id("systeams:$next").let { BoiledFluidResult(it, SYSTEAMS_FLUID_NAMES[it], getWaterToSteamRatio()) }
            }
            return BoiledFluidResult(GT_STEAM, "Steam", getWaterToSteamRatio())
        }

        fun extractBoiledResultFromMod(inputFluidId: ResourceLocation?): BoiledFluidResult? {
            if (BOILING_RECIPES == null) return null
            val fluid = fluid(inputFluidId)
            if (fluid == null || fluid === Fluids.EMPTY) return null
            val input = FluidStack(fluid, 1000)
            val boiled = Reflect.call(BOILING_RECIPES, "boil", input) ?: Reflect.call(BOILING_RECIPES, "getBoiledFluid", input)
            val ratio = Reflect.call(boiled, "inToOutRatio") as? Number ?: return null
            val out = Reflect.call(boiled, "fluidOut") ?: Reflect.call(boiled, "fluid")
            return if (out is FluidStack && !out.isEmpty) BoiledFluidResult(keyOf(out.fluid), out.displayName.string, ratio.toDouble()) else null
        }

        fun getFluidDisplayName(fluidId: ResourceLocation): String {
            val fluid = fluid(fluidId)
            if (fluid != null && fluid !== Fluids.EMPTY) { fluid.fluidType.description.string.let { if (it.isNotEmpty()) return it } }
            return SYSTEAMS_FLUID_NAMES.getOrDefault(fluidId, fluidId.path)
        }

        /** A Thermal dynamo (or a boiler made from one) that Systeams can turn into a boiler and back. */
        fun isDynamoToBoilerConvertible(node: CoreModelNode?): Boolean {
            if (node == null || !ModCompat.isSysteamsLoaded()) return false
            if (STEAM_DYNAMO_IDS.contains(node.machineIcon) || STEAM_DYNAMO_IDS.contains(node.recipeCategoryId)) return false
            return getDynamoBoilerType(node) != null
        }

        fun getDynamoBoilerType(node: CoreModelNode): String? {
            KNOWN_BOILER_CATEGORY_MAP[node.machineIcon]?.let { return it.path }
            val cat = node.recipeCategoryId ?: return null
            KNOWN_BOILER_CATEGORY_MAP[cat]?.let { return it.path }
            return if (DYNAMO_BOILER_TYPES.contains(cat.path)) cat.path else null
        }

        /** The fuel energy behind the node, saved the first time it is needed. */
        fun baseEnergyRF(node: CoreModelNode, catRef: ResourceLocation?): Double {
            val saved = node.properties.get(CompatThermal.Properties.THERMAL_BASE_ENERGY_RF)
            if (saved > 0) return saved
            val steamRatio = getSteamRatio(catRef)
            val energyRF = if (steamRatio > 0) node.outputs.filter { it.isFluid }.sumOf { it.amount } / steamRatio else 300000.0
            node.properties.set(CompatThermal.Properties.THERMAL_BASE_ENERGY_RF, energyRF)
            return energyRF
        }

        /** Re-plans a boiler for another input fluid: steam can be boiled again into hotter steam. */
        fun updateBoilerFluidRecipe(node: CoreModelNode?, selectedFluidId: ResourceLocation?) {
            if (node == null || selectedFluidId == null) return
            val catRef = id("systeams:" + getDynamoBoilerType(node))
            val energyRF = baseEnergyRF(node, catRef)
            val boiled = getBoiledResult(selectedFluidId)
            val totalBoiledFluid = energyRF * getSteamRatio(catRef)
            val durationTicks = Math.max(1.0, totalBoiledFluid / getBaseSteamPerTick(catRef))
            val i = node.inputs.indexOfFirst { it.isFluid }
            if (i >= 0) {
                node.inputs[i] = Stack.fluid(selectedFluidId, getFluidDisplayName(selectedFluidId), totalBoiledFluid * boiled.waterToSteamRatio).also {
                    it.setAlternatives(node.inputs[i].alternatives)
                    it.selectAlternative(selectedFluidId)
                }
            }
            node.clearOutputs()
            node.addOutput(Stack.fluid(boiled.outputFluidId, boiled.outputName, totalBoiledFluid))
            node.baseDurationTicks = durationTicks
            node.setBaseSpec(CoreModelRecipe.Spec(node.id, node.recipeCategoryId, durationTicks, node.baseEUt, node.inputs, node.outputs))
        }

        /** "stirling_fuel", "dynamo_stirling", "stirling_boiler" and so on all become "stirling". */
        fun boilerType(catId: ResourceLocation) = lower(catId.path).replace("_fuel", "").replace("dynamo_", "").replace("_boiler", "").replace("boiler_", "").replace("dynamo", "")
        fun getSteamRatio(catId: ResourceLocation?) = if (catId == null) DEFAULT_STEAM_RATIO else STEAM_RATIO_SUPPLIERS.computeIfAbsent(boilerType(catId)) { configValue("STEAM_RATIO_" + it.uppercase(), DEFAULT_STEAM_RATIO) }()

        fun getSpeedMultiplier(catId: ResourceLocation?): Double {
            if (catId == null) return DEFAULT_SPEED_MULTIPLIER
            val type = boilerType(catId)
            val fallback = if ("stirling" == type) 5.0 else DEFAULT_SPEED_MULTIPLIER
            return SPEED_MULTIPLIER_SUPPLIERS.computeIfAbsent(type) { configValue("SPEED_" + it.uppercase(), fallback) }()
        }

        fun getWaterToSteamRatio() = extractBoiledResultFromMod(WATER)?.waterToSteamRatio?.takeIf { it > 0 } ?: DEFAULT_WATER_TO_STEAM_RATIO

        /** Steam per tick: 20 x speed (a config above 50 is taken as ten times too big) x steam ratio. */
        fun getBaseSteamPerTick(catId: ResourceLocation?): Double {
            val speedMult = getSpeedMultiplier(catId).let { if (it > 50.0) it / 10.0 else it }
            return Math.max(1.0, 20.0 * speedMult * getSteamRatio(catId))
        }
    }
}
