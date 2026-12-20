package com.gtceu.calcboard.compat
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelRecipe.Stack
import com.gtceu.calcboard.core.CoreModelTypes.Energy
import com.gtceu.calcboard.core.CoreModelTypes.PowerFlow
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.ModCompat
import com.gtceu.calcboard.core.CoreUtil.Numbers.formatCompactNumber
import com.gtceu.calcboard.core.CoreUtil.Reflect
import com.gtceu.calcboard.core.CoreUtil.fluid
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.keyOf
import com.gtceu.calcboard.core.CoreUtil.lower
import com.gtceu.calcboard.core.CoreUtil.text
import java.util.concurrent.ConcurrentHashMap
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.crafting.Recipe
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.fluids.FluidStack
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

        @JvmRecord data class BoiledFluidResult(val outputFluidId: ResourceLocation?, val outputName: String?, val waterToSteamRatio: Double)

        /** Water, plus Thermal steam and the Systeams steams that can be boiled further. */
        @JvmStatic fun getAllBoilingFluidInputs(): List<ResourceLocation?> {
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
        @JvmStatic fun isDynamoToBoilerConvertible(node: CoreModelNode?): Boolean {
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
        @JvmStatic fun updateBoilerFluidRecipe(node: CoreModelNode?, selectedFluidId: ResourceLocation?) {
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
            node.setBaseSpec(CoreModelRecipe.Spec.of(node.id, node.recipeCategoryId, durationTicks, node.baseEUt, node.inputs, node.outputs))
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
