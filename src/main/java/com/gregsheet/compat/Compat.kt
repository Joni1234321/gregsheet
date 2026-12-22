package com.gregsheet.compat
import com.gregsheet.core.*
import com.mojang.blaze3d.vertex.BufferBuilder
import java.lang.ref.WeakReference
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation

/** "2,400", "0.0033": no zeros at the end. */
fun trim(value: Double, digits: Int = 2) = fmt("%,.${digits}f", value).trimEnd('0').trimEnd('.')

/** "2.5s a craft · 0.4 crafts/s", for a machine's tooltip. */
fun craftTime(node: CoreModelNode, craftsPerSecond: Double = node.effectiveCyclesPerSecond): Component =
    Component.literal(tr("tooltip.craft_time", trim(node.role.effectiveDurationSeconds), trim(craftsPerSecond, 4)))

/** "+2,400 RF/t (600 EU/t)": what all machines of a card make or use, for a machine's tooltip. */
fun energyLine(node: CoreModelNode, power: Double, unit: String): Component =
    Component.literal((if (node.isGenerator) "+" else "") + trim(power) + " " + unit + " (" + trim(power / 4.0) + " EU/t)")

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
        CoreMods.fallbackAdapter = vanilla
    }

    /** Whether one of the mods is loaded, or with orDev also in a dev run. Tests have no mod list and count as loaded. */
    fun anyModLoaded(orDev: Toggle, vararg modIds: String): Boolean = attempt {
        val list = net.minecraftforge.fml.ModList.get()
        list == null || modIds.any { list.isLoaded(it) } || orDev == ON && !net.minecraftforge.fml.loading.FMLLoader.isProduction()
    } ?: true

    /** Reads an EMI recipe's category. Its own class, so EMI classes load only when it is used. */
    object EmiCategory {
        fun of(emiRecipe: Any?): ResourceLocation? = (emiRecipe as? dev.emi.emi.api.recipe.EmiRecipe)?.category?.id
    }

    /**
     * Keeps the game running after a crash, but ends the drawing buffers that were open without releasing them. Such a buffer never starts over:
     * it fills up until a later draw, of any mod, finds no room in it and crashes the game once more. So they are emptied when its crash screen opens.
     */
    object NotEnoughCrashes {
        /** Every drawing buffer in the game; the mod keeps this list for itself. */
        val buffers get() = (Reflect.getStatic(Reflect.cls("fudge.notenoughcrashes.StateManager"), "resettableRefs") as? Set<*>).orEmpty()
            .mapNotNull { (it as? WeakReference<*>)?.get() as? BufferBuilder }

        /** Must not throw: the mod closes the game when its crash screen cannot open. */
        fun onScreenOpening(screen: Screen?) {
            if (!Reflect.`is`(Reflect.cls("fudge.notenoughcrashes.gui.CrashScreen"), screen)) return
            attempt { for (buffer in buffers) { if (!buffer.building()) { buffer.discard() } } }
        }
    }

    /** Iron Furnaces: the speed in its config is the ticks a furnace takes for a 200-tick recipe, and other recipes go in proportion. */
    object IronFurnaces {
        const val MOD_ID = "ironfurnaces"

        /** How long the card's recipe takes in its furnace: the recipe's own time in one that is not from this mod. */
        fun cookTicks(node: CoreModelNode): Double {
            val icon = node.machineIcon
            if (icon?.namespace != MOD_ID) return node.baseDurationTicks
            val config = Reflect.getStatic(Reflect.cls("ironfurnaces.Config"), icon.path.removeSuffix("_furnace") + "FurnaceSpeed")
            val speed = Reflect.call(config, "get") as? Int ?: return node.baseDurationTicks
            return Math.floor(speed * node.baseDurationTicks / 200.0)
        }
    }

    object Categories {
        /** Generator categories whose path does not end in _generator, _turbine or _dynamo. */
        val OTHER_GENERATOR_CATEGORIES = setOf(id("thermal:stirling_fuel"), id("thermal:compression_fuel"), id("thermal:magmatic_fuel"),
            id("thermal:numismatic_fuel"), id("thermal:lapidary_fuel"), id("thermal:disenchantment_fuel"), id("thermal:gourmand_fuel"),
            id("createdieselgenerators:diesel_engine"), id("createdieselgenerators:large_diesel_engine"), id("create_new_age:generator_coil"),
            id("create_new_age:motor"), id("gregsheet:kinetic_generation"))
        val KINETIC_SEARCH_IDS = setOf(id("create:stress_units"), id("create:cogwheel"), id("create:large_cogwheel"), id("create:shaft"))

        fun isGeneratorOrBoilerCategory(categoryId: ResourceLocation): Boolean {
            if (CompatGregtechPower.Boilers.isBoilerCategory(categoryId)) return true
            return OTHER_GENERATOR_CATEGORIES.contains(categoryId) || listOf("generator", "turbine", "dynamo").any {
                categoryId.path.endsWith("_$it") || categoryId.path == it
            }
        }

        fun isKineticUnitOrGear(id: ResourceLocation) = KINETIC_SEARCH_IDS.contains(id)
    }

    /** Fallback adapter for vanilla Minecraft and mods without their own adapter. */
    class Vanilla : CoreMods.Adapter {
        override val modId get() = "minecraft"
        override val priority get() = 0
        override val isGenericFallback get() = true
        override val isLoaded get() = true
        override fun handlesNode(node: CoreModelNode) = true
        override fun getEnergyType(node: CoreModelNode) = Energy.NONE
        override fun computeSingleMachinePower(node: CoreModelNode) = 0.0
        override fun handlesCategory(categoryId: ResourceLocation?) =
            categoryId != null && (lower(categoryId.namespace) == "minecraft" || VANILLA_CATEGORIES.contains(lower(categoryId.path)))
        override fun computeEffectiveParallel(node: CoreModelNode) = Math.max(1, node.parallel)
        override fun formatEnergyStats(node: CoreModelNode, displayMode: PowerDisplay) = tr("energy_passive_stat")
        override fun buildEnergyTooltip(node: CoreModelNode): List<Component> = listOf(craftTime(node))
        companion object {
            val VANILLA_CATEGORIES = setOf("crafting", "smelting", "blasting", "smoking", "campfire_cooking", "stonecutting", "smithing", "brewing",
                "composting", "anvil")
        }
    }

    /** Base adapter for Create-style kinetic (SU) machines: RPM-based speed, SU formatting and tooltips. */
    abstract class KineticAdapter : CoreMods.Adapter {
        override fun getEnergyType(node: CoreModelNode) = Energy.KINETIC_SU
        override fun computeSingleMachinePower(node: CoreModelNode) = node.overclockResult?.eut ?: 0.0
        override fun computeEffectiveParallel(node: CoreModelNode) = Math.max(1, node.parallel)

        override fun computeOverclock(node: CoreModelNode, targetTier: Voltage?, powerFlow: PowerFlow): Overclock.OverclockResult {
            val rpm = node.rpm
            val basePower = node.baseEUt
            val speedFactor = Math.max(0.01, rpm / 32.0)
            var batchesPerTick = 1.0
            val durationTicks = if (powerFlow == PowerFlow.GENERATOR || isFanProcessingRecipe(node)) Math.max(1.0, node.baseDurationTicks)
            else {
                val rawDuration = node.baseDurationTicks / speedFactor
                if (rawDuration < 1.0 && rawDuration > 0.0) batchesPerTick = 1.0 / rawDuration
                Math.max(1.0, rawDuration)
            }
            val effectivePower = if (powerFlow == PowerFlow.GENERATOR) node.properties.get(CompatCreate.Properties.BASE_GENERATOR_RPM).let {
                    if (it > 0 && rpm > 0) basePower * (rpm.toDouble() / it) else basePower
                }
                else basePower * speedFactor
            return Overclock.OverclockResult(durationTicks, effectivePower, batchesPerTick, 0)
        }

        override fun formatEnergyStats(node: CoreModelNode, displayMode: PowerDisplay) =
            fmt(if (node.isGenerator) "§6+%,.0f SU" else "§e%,.0f SU", node.effectiveTotalEUt)

        override fun buildEnergyTooltip(node: CoreModelNode): List<Component> = listOfNotNull(
            Component.literal((if (node.isGenerator) "+" else "") + trim(node.effectiveTotalEUt) + " SU · " + node.rpm + " RPM"), craftTime(node),
            if (isFanProcessingRecipe(node)) label("tooltip.fan_fixed_duration_hint") else null)

        companion object {
            val FAN_PROCESSING_PATHS = setOf("splashing", "washing", "haunting", "smoking", "blasting")
            val FAN_ICON_PATHS = setOf("encased_fan", "fan")
            fun isFanProcessingRecipe(node: CoreModelNode) = node.recipeCategoryId?.let { FAN_PROCESSING_PATHS.contains(lower(it.path)) } == true
                || node.machineIcon?.let { FAN_ICON_PATHS.contains(lower(it.path)) } == true
        }
    }
}
