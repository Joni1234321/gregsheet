package com.gtceu.calcboard.compat
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.PowerFlow
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.lower
import com.gtceu.calcboard.core.CoreUtil.text
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
/** Registers the built-in mod adapters. Loaded by name at run time. */
object Compat {
    @JvmStatic fun registerBuiltinAdapters() {
        CoreMods.register(CompatSteam())     // Priority 110
        CoreMods.register(CompatStarTech())  // Priority 105
        CoreMods.register(CompatNewAge())    // Priority 105
        CoreMods.register(CompatThermal())   // Priority 100
        CoreMods.register(CompatGregtech())  // Priority 100
        CoreMods.register(CompatCreate.Diesel())    // Priority 95
        CoreMods.register(CompatCreate())    // Priority 90
        val vanilla = Vanilla()
        CoreMods.register(vanilla)           // Priority 0
        CoreMods.setFallbackAdapter(vanilla)
    }

    /** Whether one of the mods is loaded, or with orDev also in a dev run. Tests have no mod list and count as loaded. */
    fun anyModLoaded(orDev: Toggle, vararg modIds: String): Boolean = try {
        val list = net.minecraftforge.fml.ModList.get()
        list == null || modIds.any { list.isLoaded(it) } || orDev == Toggle.ON && !net.minecraftforge.fml.loading.FMLLoader.isProduction()
    } catch (t: Throwable) { true }

    /** Reads an EMI recipe's category. Its own class, so EMI classes load only when it is used. */
    object EmiCategory {
        fun of(emiRecipe: Any?): ResourceLocation? = (emiRecipe as? dev.emi.emi.api.recipe.EmiRecipe)?.category?.id
    }

    object Categories {
        /** Generator categories whose path does not end in _generator, _turbine or _dynamo. */
        val OTHER_GENERATOR_CATEGORIES = setOf(id("thermal:stirling_fuel"), id("thermal:compression_fuel"), id("thermal:magmatic_fuel"), id("thermal:numismatic_fuel"), id("thermal:lapidary_fuel"), id("thermal:disenchantment_fuel"), id("thermal:gourmand_fuel"), id("createdieselgenerators:diesel_engine"), id("createdieselgenerators:large_diesel_engine"), id("create_new_age:generator_coil"), id("create_new_age:motor"), id("gtcalcboard:kinetic_generation"))
        val KINETIC_SEARCH_IDS = setOf(id("create:stress_units"), id("create:cogwheel"), id("create:large_cogwheel"), id("create:shaft"))

        @JvmStatic fun isGeneratorOrBoilerCategory(categoryId: ResourceLocation?): Boolean {
            if (CompatGregtechPower.Boilers.isBoilerCategory(categoryId)) return true
            if (categoryId == null) return false
            return OTHER_GENERATOR_CATEGORIES.contains(categoryId) || listOf("generator", "turbine", "dynamo").any { categoryId.path.endsWith("_$it") || categoryId.path == it }
        }

        @JvmStatic fun isKineticUnitOrGear(id: ResourceLocation?) = id != null && KINETIC_SEARCH_IDS.contains(id)
    }

    /** Fallback adapter for vanilla Minecraft and mods without their own adapter. */
    class Vanilla : CoreMods.Adapter {
        override val supportedExtensions: Set<Class<out CoreMods.Extension>> get() = setOf(CoreMods.EnergySimulation::class.java)
        override val modId get() = "minecraft"
        override val priority get() = 0
        override val isGenericFallback get() = true
        override val isLoaded get() = true
        override fun handlesNode(node: CoreModelNode?) = true
        override fun getEnergyType(node: CoreModelNode?) = CoreModelTypes.Energy.NONE
        override fun computeSingleMachinePower(node: CoreModelNode?) = 0.0
        override fun handlesCategory(categoryId: ResourceLocation?) = categoryId != null && (lower(categoryId.namespace) == "minecraft" || VANILLA_CATEGORIES.contains(lower(categoryId.path)))
        override fun computeEffectiveParallel(node: CoreModelNode?) = if (node != null) Math.max(1, node.parallel) else 1
        override fun formatEnergyStats(node: CoreModelNode?, displayMode: CoreModelTypes.PowerDisplay?) = text("gui.gtcalcboard.energy_passive_stat")
        override fun buildEnergyTooltip(node: CoreModelNode?): List<Component> = listOf(Component.literal("§a~ " + text("gui.gtcalcboard.energy_passive_stat")), Component.literal(fmt("§7Duration: §f%.2fs §7(§f%,.4f cycles/s§7)", node!!.role.effectiveDurationSeconds, node.effectiveCyclesPerSecond)))
        companion object { val VANILLA_CATEGORIES = setOf("crafting", "smelting", "blasting", "smoking", "campfire_cooking", "stonecutting", "smithing", "brewing", "composting", "anvil") }
    }

    /** Base adapter for Create-style kinetic (SU) machines: RPM-based speed, SU formatting and tooltips. */
    abstract class KineticAdapter : CoreMods.Adapter {
        override val supportedExtensions: Set<Class<out CoreMods.Extension>> get() = setOf(CoreMods.EnergySimulation::class.java)
        override fun getEnergyType(node: CoreModelNode?) = CoreModelTypes.Energy.KINETIC_SU
        override fun computeSingleMachinePower(node: CoreModelNode?) = node?.overclockResult?.eut ?: 0.0
        override fun computeEffectiveParallel(node: CoreModelNode?) = if (node != null) Math.max(1, node.parallel) else 1

        override fun computeOverclock(node: CoreModelNode?, targetTier: CoreModelTypes.Voltage?, powerFlow: PowerFlow?): CoreModelTypes.Overclock.OverclockResult {
            val rpm = node!!.rpm
            val basePower = node.baseEUt
            val speedFactor = Math.max(0.01, rpm / 32.0)
            var batchesPerTick = 1.0
            val durationTicks = if (powerFlow == PowerFlow.GENERATOR || isFanProcessingRecipe(node)) Math.max(1.0, node.baseDurationTicks)
            else {
                val rawDuration = node.baseDurationTicks / speedFactor
                if (rawDuration < 1.0 && rawDuration > 0.0) batchesPerTick = 1.0 / rawDuration
                Math.max(1.0, rawDuration)
            }
            val effectivePower = if (powerFlow == PowerFlow.GENERATOR) node.properties.get(CompatCreate.Properties.BASE_GENERATOR_RPM).let { if (it > 0 && rpm > 0) basePower * (rpm.toDouble() / it) else basePower } else basePower * speedFactor
            return CoreModelTypes.Overclock.OverclockResult(durationTicks, effectivePower, batchesPerTick, 0)
        }

        override fun formatEnergyStats(node: CoreModelNode?, displayMode: CoreModelTypes.PowerDisplay?) = if (node == null) "" else fmt(if (node.isGenerator) "§6+%,.0f SU" else "§e%,.0f SU", node.effectiveTotalEUt)

        override fun buildEnergyTooltip(node: CoreModelNode?): List<Component> {
            if (node == null) return ArrayList()
            val gen = node.isGenerator
            return arrayListOf<Component>(Component.literal(if (gen) "§6⚙ " + text("gui.gtcalcboard.total_gen") else "§e⚙ " + text("gui.gtcalcboard.total_power")), Component.literal(fmt(if (gen) "§7Total Capacity: §6+%,.0f SU" else "§7Total Stress Impact: §e%,.0f SU", node.effectiveTotalEUt)), Component.literal(fmt("§7Rotation Speed: §6%d RPM", node.rpm)), Component.literal(fmt("§7Duration: §f%.4fs §7(§f%,.4f cycles/s§7)", node.role.effectiveDurationSeconds, node.effectiveCyclesPerSecond))).apply { if (isFanProcessingRecipe(node)) add(Component.translatable("gui.gtcalcboard.tooltip.fan_fixed_duration_hint")) }
        }

        companion object {
            val FAN_PROCESSING_PATHS = setOf("splashing", "washing", "haunting", "smoking", "blasting")
            val FAN_ICON_PATHS = setOf("encased_fan", "fan")
            fun isFanProcessingRecipe(node: CoreModelNode?) = node != null && (node.recipeCategoryId?.let { FAN_PROCESSING_PATHS.contains(lower(it.path)) } == true || node.machineIcon?.let { FAN_ICON_PATHS.contains(lower(it.path)) } == true)
        }
    }
}
