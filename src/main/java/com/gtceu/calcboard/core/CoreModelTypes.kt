package com.gtceu.calcboard.core
import com.gtceu.calcboard.core.CoreModelNode.Anchoring
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.Numbers.TICKS_PER_SECOND
import com.gtceu.calcboard.core.CoreUtil.has
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.listTag
import com.gtceu.calcboard.core.CoreUtil.readEnum
import com.gtceu.calcboard.core.CoreUtil.text
import java.util.Collections
import java.util.Locale
import java.util.Objects
import java.util.function.BiConsumer
import java.util.function.Consumer
import java.util.function.Function
import java.util.function.Predicate
import kotlin.math.abs
import kotlin.math.max
import net.minecraft.nbt.*
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.Items
import net.minecraftforge.eventbus.ListenerList
import net.minecraftforge.eventbus.api.Event
import net.minecraftforge.registries.ForgeRegistries
object CoreModelTypes {
    /** The constant after this one, wrapping round. */
    fun <E : Enum<E>> nextOf(e: E): E {
        val all = e.declaringJavaClass.enumConstants
        return all[(e.ordinal + 1) % all.size]
    }

    /** The board's own GUI scale, apart from the game's. */
    enum class GuiScale(val scaleFactor: Int, val translationKey: String) {
        AUTO(0, "gui.gtcalcboard.scale.auto"), SCALE_1X(1, "gui.gtcalcboard.scale.1x"), SCALE_2X(2, "gui.gtcalcboard.scale.2x"), SCALE_3X(3, "gui.gtcalcboard.scale.3x"), SCALE_4X(4, "gui.gtcalcboard.scale.4x");
        val displayName: String get() = text(translationKey)
        fun next() = nextOf(this)
        /** Auto uses the game's own GUI scale, so the board is the same size as the rest of Minecraft. */
        fun resolveEffectiveScale(gameGuiScale: Int) = if (scaleFactor > 0) scaleFactor else max(1, gameGuiScale)
    }

    /** What drives a recipe. */
    enum class Energy(val unitLabel: String) {
        ELECTRIC_EU("EU/t"),   // GregTech electric
        ELECTRIC_FE("FE/t"),   // Thermal / Mekanism RF
        KINETIC_SU("SU"),      // Create stress units
        HEAT_OR_SELF("Steam"), // steam boilers and self-burning generators
        MANA("Mana/t"),
        NONE("-")              // crafting table, campfire and other unpowered recipes
    }

    /** How a junction splits its flow over its outgoing wires. */
    enum class SplitMode { PROPORTIONAL, EQUAL, WEIGHTED }

    /** Fluid amounts in mB, in buckets, or whichever fits. */
    enum class FluidUnit(val label: String, val translationKey: String) {
        AUTO("Auto", "gui.gtcalcboard.config.fluid_unit.auto"), ALWAYS_MB("mB", "gui.gtcalcboard.config.fluid_unit.always_mb"), ALWAYS_B("B", "gui.gtcalcboard.config.fluid_unit.always_b");
        fun next() = nextOf(this)
    }

    /** GregTech steam boiler types. */
    enum class BoilerTier(val displayName: String, val formatCode: String, val speedMultiplierSolid: Double, val speedMultiplierLiquid: Double, val steamRatePerSecSolid: Double, val steamRatePerSecLiquid: Double, val defaultSolidIcon: ResourceLocation?, val defaultLiquidIcon: ResourceLocation?, val build: Build) {
        LP_BRONZE("LP Bronze", "§6", 1.0, 1.0, 120.0, 300.0, id("gtceu:lp_steam_solid_boiler"), id("gtceu:lp_steam_liquid_boiler"), Build.SINGLEBLOCK), HP_STEEL("HP Steel", "§7", 2.5, 2.0, 300.0, 600.0, id("gtceu:hp_steam_solid_boiler"), id("gtceu:hp_steam_liquid_boiler"), Build.SINGLEBLOCK), LARGE_BRONZE("L-Bronze", "§6", 800.0 / 6.0, 800.0 / 15.0, 16000.0, 16000.0, id("gtceu:bronze_large_boiler"), id("gtceu:bronze_large_boiler"), Build.MULTIBLOCK), LARGE_STEEL("L-Steel", "§7", 1800.0 / 6.0, 1800.0 / 15.0, 36000.0, 36000.0, id("gtceu:steel_large_boiler"), id("gtceu:steel_large_boiler"), Build.MULTIBLOCK), LARGE_TITANIUM("L-Titanium", "§b", 3200.0 / 6.0, 3200.0 / 15.0, 64000.0, 64000.0, id("gtceu:titanium_large_boiler"), id("gtceu:titanium_large_boiler"), Build.MULTIBLOCK), LARGE_TUNGSTENSTEEL("L-Tungsten", "§1", 6400.0 / 6.0, 6400.0 / 15.0, 128000.0, 128000.0, id("gtceu:tungstensteel_large_boiler"), id("gtceu:tungstensteel_large_boiler"), Build.MULTIBLOCK);
        fun getSpeedMultiplier(isLiquid: Toggle) = if (isLiquid == Toggle.ON) speedMultiplierLiquid else speedMultiplierSolid

        /** For a large boiler recipe the speed is relative to the bronze large boiler. */
        fun getSpeedMultiplier(isLiquid: Toggle, isLargeBoiler: Toggle): Double {
            if (isLargeBoiler == Toggle.OFF) return getSpeedMultiplier(isLiquid)
            return when (this) {
                LARGE_BRONZE -> 1.0
                LARGE_STEEL -> 1800.0 / 800.0
                LARGE_TITANIUM -> 3200.0 / 800.0
                LARGE_TUNGSTENSTEEL -> 6400.0 / 800.0
                LP_BRONZE -> (if (isLiquid == Toggle.ON) 15.0 else 6.0) / 800.0
                HP_STEEL -> (if (isLiquid == Toggle.ON) 30.0 else 15.0) / 800.0
            }
        }

        fun getSteamRatePerSec(isLiquid: Toggle) = if (isLiquid == Toggle.ON) steamRatePerSecLiquid else steamRatePerSecSolid
        val defaultIcon: ResourceLocation? get() = defaultSolidIcon ?: defaultLiquidIcon
        fun getDefaultIcon(isLiquid: Toggle) = if (isLiquid == Toggle.ON) defaultLiquidIcon else defaultSolidIcon

        companion object {
            val EXACT_MAP = HashMap<ResourceLocation?, BoilerTier>()

            init {
                for (tier in entries) {
                    if (tier.defaultSolidIcon != null) EXACT_MAP[tier.defaultSolidIcon] = tier
                    if (tier.defaultLiquidIcon != null) EXACT_MAP[tier.defaultLiquidIcon] = tier
                }
                EXACT_MAP[id("gtceu:lp_steam_solar_boiler")] = LP_BRONZE
                EXACT_MAP[id("gtceu:hp_steam_solar_boiler")] = HP_STEEL
                EXACT_MAP[id("gtceu:large_bronze_boiler")] = LARGE_BRONZE
                EXACT_MAP[id("gtceu:large_steel_boiler")] = LARGE_STEEL
                EXACT_MAP[id("gtceu:large_titanium_boiler")] = LARGE_TITANIUM
                EXACT_MAP[id("gtceu:large_tungstensteel_boiler")] = LARGE_TUNGSTENSTEEL
            }

            fun getBoilerTier(node: CoreModelNode?): BoilerTier {
                if (node == null) return LP_BRONZE
                val icon = node.machineIcon
                if (icon != null) {
                    EXACT_MAP[icon]?.let { return it }
                    val p = icon.path.lowercase()
                    if (p.contains("tungstensteel")) return LARGE_TUNGSTENSTEEL
                    if (p.contains("titanium")) return LARGE_TITANIUM
                    if (p.contains("steel_large_boiler") || (p.contains("steel") && p.contains("large"))) return LARGE_STEEL
                    if (p.contains("bronze_large_boiler") || (p.contains("bronze") && p.contains("large")) || p.contains("large_boiler")) return LARGE_BRONZE
                    if (has(p, "steel_boiler", "hp_", "high_pressure", "steel_liquid_boiler")) return HP_STEEL
                    if (has(p, "bronze_boiler", "lp_", "small_boiler", "bronze_liquid_boiler")) return LP_BRONZE
                }
                return if (node.isMultiblock) LARGE_BRONZE else LP_BRONZE
            }
        }
    }

    /** Star Technology threading helixes and their stats. */
    enum class ThreadingHelix(id: String, val englishName: String, val tier: Voltage, val category: Category, val general: Int, val speed: Int, val efficiency: Int, val parallels: Int, val threading: Int) {
        // Supreme
        UEV_SUPREME("start_core:uev_supreme_thread_helix", "UEV Supreme", Voltage.UEV, Category.SUPREME, 20, 0, 0, 0, 0),
        UXV_SUPREME("start_core:uxv_supreme_thread_helix", "UXV Supreme", Voltage.UXV, Category.SUPREME, 40, 0, 0, 0, 0),
        MAX_SUPREME("start_core:max_supreme_thread_helix", "MAX Supreme", Voltage.MAX, Category.SUPREME, 60, 0, 0, 0, 0),
        // Overdrive (Speed)
        UHV_OVERDRIVE("start_core:uhv_overdrive_thread_helix", "UHV Overdrive", Voltage.UHV, Category.OVERDRIVE, 4, 12, 4, 0, 0),
        UIV_OVERDRIVE("start_core:uiv_overdrive_thread_helix", "UIV Overdrive", Voltage.UIV, Category.OVERDRIVE, 6, 18, 6, 0, 0),
        OPV_OVERDRIVE("start_core:opv_overdrive_thread_helix", "OpV Overdrive", Voltage.OpV, Category.OVERDRIVE, 9, 33, 8, 0, 0),
        // Co-Processor (Parallels)
        UHV_COPROCESSOR("start_core:uhv_coprocessor_thread_helix", "UHV Co-Processor", Voltage.UHV, Category.COPROCESSOR, 3, 5, 2, 10, 0),
        UIV_COPROCESSOR("start_core:uiv_coprocessor_thread_helix", "UIV Co-Processor", Voltage.UIV, Category.COPROCESSOR, 6, 5, 4, 15, 0),
        OPV_COPROCESSOR("start_core:opv_coprocessor_thread_helix", "OpV Co-Processor", Voltage.OpV, Category.COPROCESSOR, 9, 10, 6, 25, 0),
        // Weaving (Multi-threading)
        UHV_WEAVING("start_core:uhv_weaving_thread_helix", "UHV Weaving", Voltage.UHV, Category.WEAVING, 3, 2, 5, 0, 10), UIV_WEAVING("start_core:uiv_weaving_thread_helix", "UIV Weaving", Voltage.UIV, Category.WEAVING, 6, 4, 5, 0, 15), OPV_WEAVING("start_core:opv_weaving_thread_helix", "OpV Weaving", Voltage.OpV, Category.WEAVING, 9, 6, 10, 0, 25);

        enum class Category { SUPREME, OVERDRIVE, COPROCESSOR, WEAVING }
        @JvmField val id: ResourceLocation? = CoreUtil.id(id)

        val displayName: Component
            get() {
                try {
                    val item = ForgeRegistries.ITEMS.getValue(id)
                    if (item != null && item !== Items.AIR) return item.description
                } catch (ignored: Throwable) {} // no registry in tests or without Star Technology
                return Component.translatable("gui.gtcalcboard.threading.helix." + name.lowercase())
            }

        companion object {
            fun fromId(id: ResourceLocation?): ThreadingHelix? = entries.firstOrNull { it.id == id }
            /** By item id or by constant name. */
            fun fromId(idStr: String?): ThreadingHelix? = if (idStr == null) null else entries.firstOrNull { it.id.toString() == idStr || it.name.equals(idStr, ignoreCase = true) }
        }
    }

    /** GregTech voltage tiers, ULV to MAX. Each constant's name is also the tier's display name (LuV, OpV). */
    enum class Voltage(@JvmField val voltage: Long, @JvmField val color: Int, @JvmField val formatCode: String) {
        ULV(8L, 0xFF8C8C8C.toInt(), "§7"), LV(32L, 0xFFFFFFFF.toInt(), "§f"), MV(128L, 0xFF55FFFF.toInt(), "§b"), HV(512L, 0xFFFFAA00.toInt(), "§6"), EV(2048L, 0xFFAA00AA.toInt(), "§5"), IV(8192L, 0xFF0000AA.toInt(), "§1"), LuV(32768L, 0xFFFF55FF.toInt(), "§d"), ZPM(131072L, 0xFFFF5555.toInt(), "§c"), UV(524288L, 0xFF55FF55.toInt(), "§a"), UHV(2097152L, 0xFF00AA00.toInt(), "§2"), UEV(8388608L, 0xFF00AAAA.toInt(), "§3"), UIV(33554432L, 0xFFAA0000.toInt(), "§4"), UXV(134217728L, 0xFFFFD700.toInt(), "§e"), OpV(536870912L, 0xFF40E0D0.toInt(), "§3"), MAX(2147483647L, 0xFFFF0055.toInt(), "§c");

        companion object {
            fun getTierForVoltage(voltage: Long) = entries.firstOrNull { voltage <= it.voltage } ?: MAX

            fun getMaxTierProvided(totalEUtCapacity: Long): Voltage {
                var tier = ULV
                for (t in entries) {
                    if (totalEUtCapacity < t.voltage) break
                    tier = t
                }
                return tier
            }

            fun getByIndex(index: Int) = if (index < 0) ULV else if (index >= entries.size) MAX else entries[index]
            fun fromName(name: String?): Voltage? = if (name.isNullOrEmpty()) null else entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
        }
    }

    /** How much EU and speed each tier of overclock gives. */
    enum class Overclock(@JvmField val displayName: String, @JvmField val energyFactor: Double, @JvmField val speedFactor: Double) {
        STANDARD("Standard (4x EU / 2x Speed)", 4.0, 2.0), PERFECT("Perfect (4x EU / 4x Speed)", 4.0, 4.0), LOSSLESS("Lossless (2x EU / 2x Speed)", 2.0, 2.0);

        /** Duration and EU/t after overclocking `tierDelta` tiers. */
        fun calculate(baseDurationTicks: Double, baseEUt: Double, tierDelta: Int): OverclockResult {
            if (tierDelta <= 0) return OverclockResult(baseDurationTicks, baseEUt, 1.0, 0)
            var duration = baseDurationTicks
            var eut = baseEUt
            // Step by step, not Math.pow, so the numbers stay exactly as before.
            for (i in 0 until tierDelta) {
                eut *= energyFactor
                duration /= speedFactor
            }
            // Below one tick it runs several batches per tick.
            if (duration < 1.0 && duration > 0.0) return OverclockResult(1.0, eut, 1.0 / duration, tierDelta)
            return OverclockResult(duration, eut, 1.0, tierDelta)
        }

        @JvmRecord data class OverclockResult(val durationTicks: Double, val eut: Double, val batchesPerTick: Double, val overclocks: Int) {
            val cyclesPerSecond: Double get() = if (durationTicks <= 0.0) TICKS_PER_SECOND * batchesPerTick else (TICKS_PER_SECOND / durationTicks) * batchesPerTick
        }
    }

    /** Power shown as EU/t, Amperes or both. */
    enum class PowerDisplay(val label: String, val translatableKey: String) {
        EUT("EU/t", "gui.gtcalcboard.power_mode.eut"), AMPS("Amperes (A)", "gui.gtcalcboard.power_mode.amps"), BOTH("Both (EU/t + A)", "gui.gtcalcboard.power_mode.both");
        val displayName: String get() = text(translatableKey)
        fun next() = nextOf(this)

        /** The power line of a machine card. */
        fun formatNodePower(node: CoreModelNode?): String {
            if (node == null) return "0 EU/t"
            if (node.energyType == Energy.NONE) return text("gui.gtcalcboard.energy_passive_stat")
            if (node.energyType == Energy.HEAT_OR_SELF) return "§6♨"
            if (node.steamMode.isSteam) return String.format(Locale.ROOT, "§b♨ %,.0f mB/s", node.baseEUt * 2.0 * TICKS_PER_SECOND * node.machineCount)
            val totalEUt = node.effectiveTotalEUt
            val tier = node.targetTier ?: Voltage.LV
            val amps = totalEUt / tier.voltage.toDouble()
            val head = if (node.isGenerator) "§a+" else "§e"
            val eut = CoreUtil.Numbers.formatEUt(totalEUt)
            val ampsText = CoreUtil.Numbers.formatAmps(amps, tier)
            val ampsFull = if (abs(amps) >= 10_000.0 || (abs(amps) < 0.0001 && amps != 0.0)) ampsText else String.format(Locale.ROOT, "%.1fA %s", amps, tier.name)
            if (node.isModule) {
                val tag = Component.translatable(if (node.isGenerator) "gui.gtcalcboard.gen_tag" else "gui.gtcalcboard.drain_tag").string
                return head + when (this) {
                    EUT -> "$eut §7($tag)"
                    AMPS -> "$ampsFull §7($tag)"
                    BOTH -> "$eut §7($ampsText, $tag)"
                }
            }
            return head + when (this) {
                EUT -> "$eut §7(${tier.name})"
                AMPS -> ampsFull
                BOTH -> "$eut §7($ampsText)"
            }
        }

        /** The power line of the Overview panel; below zero the page makes power. */
        fun formatSummaryPower(totalEUt: Double, tier: Voltage?): String {
            val t = tier ?: Voltage.LV
            val generates = totalEUt < -0.001
            val shown = if (generates) -totalEUt else totalEUt
            val eut = CoreUtil.Numbers.formatEUt(shown)
            val amps = CoreUtil.Numbers.formatAmps(shown / t.voltage.toDouble(), t)
            if (generates) {
                val genTag = text("gui.gtcalcboard.gen_tag")
                return if (this == AMPS) "§a+$amps §2($genTag)" else "§a+$eut §7($amps) §2($genTag)"
            }
            return if (this == AMPS) "§e$amps" else "§e$eut §7($amps)"
        }
    }

    /** The time unit rates are shown in; 1x is per craft. */
    enum class RateUnit(val suffix: String, val factor: Double, val translationKey: String) {
        PER_TICK("/t", 0.05, "gui.gtcalcboard.unit.per_tick"), PER_SECOND("/s", 1.0, "gui.gtcalcboard.unit.per_second"), PER_MINUTE("/min", 60.0, "gui.gtcalcboard.unit.per_minute"), PER_HOUR("/h", 3600.0, "gui.gtcalcboard.unit.per_hour"), PER_DAY("/d", 86400.0, "gui.gtcalcboard.unit.per_day"), PER_RECIPE("1x", 1.0, "gui.gtcalcboard.unit.per_recipe");
        val isRecipeBatchMode: Boolean get() = this == PER_RECIPE
        fun next() = nextOf(this)
    }

    /** Steam-era GregTech machines: electric, low or high pressure steam. */
    enum class SteamMode(val displayName: String, val formatCode: String, val durationMultiplier: Double) {
        NONE("Electric", "§f", 1.0), LOW_PRESSURE("LP Steam", "§6", 2.0), HIGH_PRESSURE("HP Steam", "§7", 1.0);
        val isSteam: Boolean get() = this != NONE
    }

    /** A plain on/off setting. */
    enum class Toggle {
        ON, OFF;
        fun other() = if (this == ON) OFF else ON
    }

    /** One machine block, or a multiblock structure. */
    enum class Build { SINGLEBLOCK, MULTIBLOCK }

    /** Whether a machine uses power or makes it. */
    enum class PowerFlow { CONSUMER, GENERATOR }

    /** A rate at full speed (nominal), or at the speed the machine really reaches (effective). */
    enum class RateBasis { NOMINAL, EFFECTIVE }

    /** Whether working out rates tells the other mods' listeners. */
    enum class Notify { POST, SILENT }

    /** Which side of a machine a slot is on. */
    enum class Side { INPUT, OUTPUT }

    /** Where a junction gets its supply from, or whether it drains. */
    enum class Supply(val translationKey: String, val external: Toggle) {
        NONE("gui.gtcalcboard.junction.supply_mode.none", Toggle.OFF), INFINITE("gui.gtcalcboard.junction.supply_mode.infinite", Toggle.ON), FIXED_RATE("gui.gtcalcboard.junction.supply_mode.fixed_rate", Toggle.ON), VOID_SINK("gui.gtcalcboard.junction.supply_mode.void_sink", Toggle.OFF), FIXED_DRAIN("gui.gtcalcboard.junction.supply_mode.fixed_drain", Toggle.OFF), LINKED_JUNCTION("gui.gtcalcboard.junction.supply_mode.linked_junction", Toggle.ON);
        /** The one slot a source or sink is drawn with as a tile: a source's output, a sink's input; null for a plain or linked junction. */
        val tile: Side? get() = when (this) { INFINITE, FIXED_RATE -> Side.OUTPUT; VOID_SINK, FIXED_DRAIN -> Side.INPUT; else -> null }
    }

    /** Toolbar layout; saved in the settings by name. */
    enum class ToolbarMode { AUTO, COMPACT, FULL }

    /** How the moving dots on wires behave. */
    enum class WireAnimation(val translationKey: String) {
        RATE_MODULATED("gui.gtcalcboard.wire_anim.rate_modulated"), UNIFORM_LEGACY("gui.gtcalcboard.wire_anim.uniform"), DISABLED("gui.gtcalcboard.wire_anim.disabled");
        val displayName: String get() = text(translationKey)
        fun next() = nextOf(this)
    }

    /** How wires are drawn: one curve, or straight pieces with 90 or 45 degree bends. */
    enum class WireStyle(val translationKey: String) {
        CURVED("gui.gtcalcboard.wire_style.curved"), RIGHT_ANGLES("gui.gtcalcboard.wire_style.right_angles"), CIRCUIT("gui.gtcalcboard.wire_style.circuit");
        val displayName: String get() = text(translationKey)
        fun next() = nextOf(this)
    }

    /** The mod whose pipes a wire's tooltip and thickness follow (CompatPipes). */
    enum class PipeMod(val translationKey: String) {
        OFF("gui.gtcalcboard.pipes.off"), GT("gui.gtcalcboard.pipes.gt"), PIPEZ("gui.gtcalcboard.pipes.pipez"), AE2("gui.gtcalcboard.pipes.ae2");
        val displayName: String get() = text(translationKey)
    }

    object Ports {
        /** Marks the steam slot of a machine in steam mode. */
        const val STEAM_MODE = "gtceu:steam_mode"
        /** A slot as shown on the card: a base-recipe slot or one added by hardware (steam, coolant...). */
        data class Projected(val stack: CoreModelRecipe.Stack, val role: Role, val coreIndex: Int, val sourceAddonId: String?) {
            val isCore: Boolean get() = role == Role.CORE_RECIPE
            val isAuxiliary: Boolean get() = role != Role.CORE_RECIPE

            companion object {
                fun ofCore(stack: CoreModelRecipe.Stack, coreIndex: Int) = Projected(stack, Role.CORE_RECIPE, coreIndex, null)
                fun ofAuxInput(stack: CoreModelRecipe.Stack, sourceAddonId: String?) = Projected(stack, Role.AUXILIARY_INPUT, -1, sourceAddonId)
            }
        }

        /** Where a junction exports to on another page, with a priority (0-99) and an optional flow cap; the constructor clamps both. */
        class CrossPageTarget(targetPageId: String?, priority: Int, fixedLimit: Double) {
            val targetPageId: String = if (targetPageId.isNullOrBlank()) throw IllegalArgumentException("targetPageId cannot be blank") else targetPageId
            val priority = priority.coerceIn(0, 99)
            val fixedLimit = if (fixedLimit.isFinite()) max(0.0, fixedLimit) else 0.0
            fun hasFixedLimit() = fixedLimit > EPS
            override fun equals(other: Any?) = other is CrossPageTarget && targetPageId == other.targetPageId && priority == other.priority && fixedLimit.compareTo(other.fixedLimit) == 0
            override fun hashCode() = Objects.hash(targetPageId, priority, fixedLimit)
        }

        /** Base-recipe slots keep stable 0-based indices; auxiliary ones are added by hardware settings. */
        enum class Role { CORE_RECIPE, AUXILIARY_INPUT, AUXILIARY_OUTPUT }
    }

    /** Forge events. Forge needs each event class to have a public no-arg constructor and its own listener list. */
    object Events {
        /** Base Forge event for catalog lifecycle transitions (Recipes, Addons, Multiblock structures). */
        abstract class CatalogLifecycle : Event() {
            override fun getListenerList() = LISTENER_LIST

            /** Fired when global recipe search indexing and capability matrices are fully baked. */
            class RecipesReady @JvmOverloads constructor(@JvmField val recipeCount: Int = 0, @JvmField val elapsedMs: Long = 0) : CatalogLifecycle() {
                override fun getListenerList() = LISTENER_LIST
                companion object { @JvmField var LISTENER_LIST = ListenerList(CatalogLifecycle.LISTENER_LIST) }
            }

            /** Fired when machine hardware addons (hatches, coils, rotors, augments) are crawled and cached. */
            class AddonsReady(val addonCount: Int = 0) : CatalogLifecycle() {
                override fun getListenerList() = LISTENER_LIST
                companion object { @JvmField var LISTENER_LIST = ListenerList(CatalogLifecycle.LISTENER_LIST) }
            }

            /** Fired when GTCEu 3D multiblock structures and EMI fallback blueprints are fully indexed. */
            class MultiblocksReady(val structureCount: Int = 0) : CatalogLifecycle() {
                override fun getListenerList() = LISTENER_LIST
                companion object { @JvmField var LISTENER_LIST = ListenerList(CatalogLifecycle.LISTENER_LIST) }
            }

            companion object { @JvmField var LISTENER_LIST = ListenerList() }
        }

        /** Base Forge event for flow graph solver lifecycle hooks. */
        abstract class Graph @JvmOverloads constructor(@JvmField val graph: CoreModelGraph? = null) : Event() {
            override fun getListenerList() = LISTENER_LIST

            /** Fired before flow graph solving starts (Balance, bottleneck solving). */
            class PreSolve(graph: CoreModelGraph? = null) : Graph(graph) {
                override fun getListenerList() = LISTENER_LIST
                companion object { @JvmField var LISTENER_LIST = ListenerList(Graph.LISTENER_LIST) }
            }

            /** Fired after flow graph solving completes. */
            class PostSolve(graph: CoreModelGraph? = null) : Graph(graph) {
                override fun getListenerList() = LISTENER_LIST
                companion object { @JvmField var LISTENER_LIST = ListenerList(Graph.LISTENER_LIST) }
            }

            /** Fired when a connection wire is created between two nodes. */
            class WireConnected(graph: CoreModelGraph? = null, val edge: CoreModelGraph.ConnectionEdge? = null, val shiftDown: Toggle = Toggle.OFF) : Graph(graph) {
                override fun getListenerList() = LISTENER_LIST
                companion object { @JvmField var LISTENER_LIST = ListenerList(Graph.LISTENER_LIST) }
            }

            /** Fired when a connection wire is cut or removed. */
            class WireDisconnected(graph: CoreModelGraph? = null, val edge: CoreModelGraph.ConnectionEdge? = null) : Graph(graph) {
                override fun getListenerList() = LISTENER_LIST
                companion object { @JvmField var LISTENER_LIST = ListenerList(Graph.LISTENER_LIST) }
            }

            /** Fired when a wire is split by inserting a junction. */
            class JunctionInserted(graph: CoreModelGraph? = null, val originalEdge: CoreModelGraph.ConnectionEdge? = null, val junction: CoreModelNode? = null) : Graph(graph) {
                override fun getListenerList() = LISTENER_LIST
                companion object { @JvmField var LISTENER_LIST = ListenerList(Graph.LISTENER_LIST) }
            }

            /** Fired when a junction node's external supply mode, drain, or buffer configuration is modified. */
            class JunctionConfigured(graph: CoreModelGraph? = null, val junction: CoreModelNode? = null, val mode: Supply? = null) : Graph(graph) {
                override fun getListenerList() = LISTENER_LIST
                companion object { @JvmField var LISTENER_LIST = ListenerList(Graph.LISTENER_LIST) }
            }

            companion object { @JvmField var LISTENER_LIST = ListenerList() }
        }

        /** Fired when finding machine addons; other mods and KubeJS can add their own. */
        class AddonRegister : Event() {
            @JvmField val registeredAddons: MutableList<CoreCatalogAddon> = ArrayList()
            /** Registers a custom machine addon. */
            fun register(addon: CoreCatalogAddon?) { if (addon != null) registeredAddons.add(addon) }
            /** Gets an unmodifiable list of registered custom addons. */
            fun getRegisteredAddons(): List<CoreCatalogAddon> = Collections.unmodifiableList(registeredAddons)
            override fun getListenerList() = LISTENER_LIST
            companion object { @JvmField var LISTENER_LIST = ListenerList() }
        }

        /** Fired when CoreMods starts; other mods can add CoreMods.Adapter implementations. */
        class AdapterRegister : Event() {
            @JvmField val registeredAdapters: MutableList<CoreMods.Adapter> = ArrayList()
            /** Registers a custom mod adapter with its defined priority and category handlers. */
            fun register(adapter: CoreMods.Adapter?) { if (adapter != null) registeredAdapters.add(adapter) }
            /** Gets an unmodifiable list of all registered custom adapters. */
            fun getRegisteredAdapters(): List<CoreMods.Adapter> = Collections.unmodifiableList(registeredAdapters)
            override fun getListenerList() = LISTENER_LIST
            companion object { @JvmField var LISTENER_LIST = ListenerList() }
        }

        /** Base Forge event for lifecycle hooks and calculation events of CoreModelNode instances. */
        abstract class Node(val node: CoreModelNode? = null) : Event() {
            override fun getListenerList() = LISTENER_LIST

            /** Fired when a CoreModelNode is created or initialized from EMI/Search. */
            class Created(node: CoreModelNode? = null) : Node(node) {
                override fun getListenerList() = LISTENER_LIST
                companion object { @JvmField var LISTENER_LIST = ListenerList(Node.LISTENER_LIST) }
            }

            /** Fired before overclocking, duration, and energy calculations are computed. */
            class PreCalculation(node: CoreModelNode? = null) : Node(node) {
                override fun getListenerList() = LISTENER_LIST
                companion object { @JvmField var LISTENER_LIST = ListenerList(Node.LISTENER_LIST) }
            }

            /** Fired after effective input/output rates are calculated. Listeners can read and modify the effective rate mappings. */
            class PostCalculation(node: CoreModelNode? = null, val inputRates: MutableMap<CoreModelRecipe.Stack, Double> = Collections.emptyMap(), val outputRates: MutableMap<CoreModelRecipe.Stack, Double> = Collections.emptyMap()) : Node(node) {
                override fun getListenerList() = LISTENER_LIST
                companion object { @JvmField var LISTENER_LIST = ListenerList(Node.LISTENER_LIST) }
            }

            companion object { @JvmField var LISTENER_LIST = ListenerList() }
        }
    }

    /** Default machine settings per recipe category, applied to new machines of that category. */
    class Presets {
        // A null category is never stored, so lookups with null simply miss.
        val presets = LinkedHashMap<ResourceLocation, Preset>()
        @Synchronized fun getPreset(categoryId: ResourceLocation?): Preset? = presets[categoryId]
        @Synchronized fun hasPreset(categoryId: ResourceLocation?) = presets.containsKey(categoryId)
        @Synchronized fun setPreset(preset: Preset?) { if (preset != null) presets[preset.categoryId] = preset }
        @Synchronized fun removePreset(categoryId: ResourceLocation?) = presets.remove(categoryId) != null
        @Synchronized fun clearAll() { presets.clear() }
        val allPresets: Map<ResourceLocation, Preset> @Synchronized get() = Collections.unmodifiableMap(LinkedHashMap(presets))

        @Synchronized fun applyPresetIfPresent(node: CoreModelNode): Boolean {
            val preset = presets[categoryOf(node)] ?: return false
            preset.applyTo(node)
            return true
        }

        @Synchronized fun serializeNBT(): CompoundTag {
            val list = ListTag()
            for (preset in presets.values) list.add(preset.serializeNBT())
            val root = CompoundTag()
            root.put("presets", list)
            return root
        }

        @Synchronized fun deserializeNBT(root: CompoundTag?) {
            presets.clear()
            if (root == null || !root.contains("presets", Tag.TAG_LIST.toInt())) return
            val list = root.getList("presets", Tag.TAG_COMPOUND.toInt())
            for (i in 0 until list.size) setPreset(Preset.deserializeNBT(list.getCompound(i)))
        }

        /** One category's defaults: machine, multiblock, tier, parallel, overclock, steam mode, addons and extra properties. */
        class Preset(val categoryId: ResourceLocation) {
            var machineIcon: ResourceLocation? = null
            var build = Build.SINGLEBLOCK
            var targetTier = Voltage.ULV
            var parallel = 1
            var overclockMode = Overclock.STANDARD
            var steamMode = SteamMode.NONE
            val addons: MutableList<CoreCatalogAddon> = ArrayList()
            val properties = CoreModelProps.Store()

            fun applyTo(node: CoreModelNode) {
                if (build == Build.SINGLEBLOCK) node.setMultiblock(Build.SINGLEBLOCK)
                else if (node.hasMultiblockOption()) node.setMultiblock(Build.MULTIBLOCK)
                machineIcon?.let {
                    node.machineIcon = it
                    if (!node.availableWorkstations.contains(it)) node.availableWorkstations.add(0, it)
                }
                // Never below what the recipe needs.
                val recTier = node.recipeTier
                node.targetTier = if (recTier > targetTier) recTier else targetTier
                node.customParallel = 0
                if (parallel > 1) node.parallel = parallel
                node.overclockMode = overclockMode
                if (steamMode.isSteam) node.steamMode = steamMode
                node.clearAddons()
                for (a in addons) node.addAddon(a.copy())
                node.properties.copyFrom(properties)
                node.autoCalculateTurbineParallel()
            }

            fun serializeNBT(): CompoundTag {
                val tag = CompoundTag()
                tag.putString("categoryId", categoryId.toString())
                if (machineIcon != null) tag.putString("machineIcon", machineIcon.toString())
                tag.putBoolean("isMultiblock", build == Build.MULTIBLOCK)
                tag.putString("targetTier", targetTier.name)
                tag.putInt("parallel", parallel)
                tag.putString("overclockMode", overclockMode.name)
                if (steamMode.isSteam) tag.putString("steamMode", steamMode.name)
                if (addons.isNotEmpty()) { tag.put("addons", listTag(addons) { it.serializeNBT() }) }
                val propTag = properties.serializeNBT()
                if (!propTag.isEmpty) tag.put("properties", propTag)
                return tag
            }

            companion object {
                fun fromNode(node: CoreModelNode): Preset? {
                    val preset = Preset(categoryOf(node) ?: return null)
                    preset.machineIcon = node.machineIcon
                    preset.build = if (node.isMultiblock) Build.MULTIBLOCK else Build.SINGLEBLOCK
                    preset.targetTier = node.targetTier ?: Voltage.ULV
                    preset.parallel = max(1, node.parallel)
                    preset.overclockMode = node.overclockMode
                    preset.steamMode = node.steamMode
                    for (addon in node.addons) preset.addons.add(addon.copy())
                    preset.properties.copyFrom(node.properties)
                    return preset
                }

                @JvmStatic fun deserializeNBT(tag: CompoundTag): Preset? {
                    if (!tag.contains("categoryId")) return null
                    val preset = Preset(id(tag.getString("categoryId")) ?: return null)
                    if (tag.contains("machineIcon")) preset.machineIcon = id(tag.getString("machineIcon"))
                    preset.build = if (tag.getBoolean("isMultiblock")) Build.MULTIBLOCK else Build.SINGLEBLOCK
                    preset.targetTier = readEnum(tag, "targetTier", Voltage::class.java, preset.targetTier)
                    preset.parallel = max(1, tag.getInt("parallel"))
                    preset.overclockMode = readEnum(tag, "overclockMode", Overclock::class.java, preset.overclockMode)
                    preset.steamMode = readEnum(tag, "steamMode", SteamMode::class.java, preset.steamMode)
                    if (tag.contains("addons", Tag.TAG_LIST.toInt())) {
                        val addonList = tag.getList("addons", Tag.TAG_COMPOUND.toInt())
                        for (i in 0 until addonList.size) {
                            val a = CoreCatalogAddon.deserializeNBT(addonList.getCompound(i))
                            if (a != null) preset.addons.add(a)
                        }
                    }
                    if (tag.contains("properties", Tag.TAG_COMPOUND.toInt())) { preset.properties.deserializeNBT(tag.getCompound("properties")) }
                    else if (tag.contains("threadingJson")) {
                        val legacyProps = CompoundTag()
                        legacyProps.putString("threadingJson", tag.getString("threadingJson"))
                        preset.properties.deserializeNBT(legacyProps)
                    }
                    return preset
                }
            }
        }

        companion object {
            val INSTANCE = Presets()
            fun categoryOf(node: CoreModelNode): ResourceLocation? = node.recipeCategoryId ?: node.machineIcon
        }
    }
}

/**
 * Registry of node property keys. Mod-specific keys live in their compat files and are added with [register];
 * loading a node reads every registered key, so a key's id is its save name.
 */
object CoreModelProps {
    val REGISTRY = HashMap<String, Key<*>>()
    val TARGET_BATCH_AMOUNT: Key<Double> = register(Key.ofDouble("target_batch_amount", 0.0))
    val TARGET_BATCH_TIME_SEC: Key<Double> = register(Key.ofDouble("target_batch_time_sec", 0.0))
    val IS_OUTPUT_PORT: Key<Boolean> = register(Key.ofBoolean("is_output_port", Toggle.OFF))
    /** Marks a recipe the calculator can only show, not compute. */
    val IS_GENERIC_UNSUPPORTED: Key<Boolean> = register(Key.ofBoolean("is_generic_unsupported", Toggle.OFF))
    val CIRCUIT_NUMBER: Key<Int> = register(Key.ofInt("circuit_number", -1))
    val STEAM_MODE: Key<CoreModelTypes.SteamMode> = register(Key.ofEnum("steam_mode", CoreModelTypes.SteamMode::class.java, CoreModelTypes.SteamMode.NONE))
    // Compound (layered) recipes
    val COMPOUND_GROUP_ID: Key<String> = register(Key.ofString("compound_group_id", ""))
    val COMPOUND_LAYER_INDEX: Key<Int> = register(Key.ofInt("compound_layer_index", 0))
    val COMPOUND_TOTAL_LAYERS: Key<Int> = register(Key.ofInt("compound_total_layers", 1))
    val COMPOUND_MASTER_NODE_ID: Key<String> = register(Key.ofString("compound_master_node_id", ""))
    // Recipes that take turns in one machine share this id
    @JvmField val SHARED_GROUP: Key<String> = register(Key.ofString("shared_group", ""))
    // Junction split and buffer
    val JUNCTION_IS_BUFFER: Key<Boolean> = register(Key.ofBoolean("junction_is_buffer", Toggle.OFF))
    val JUNCTION_BUFFER_SIZE: Key<Double> = register(Key.ofDouble("junction_buffer_size", 0.0))
    val JUNCTION_SPLIT_MODE: Key<CoreModelTypes.SplitMode> = register(Key.ofEnum("junction_split_mode", CoreModelTypes.SplitMode::class.java, CoreModelTypes.SplitMode.PROPORTIONAL))
    // Balance warnings about loops that don't settle
    val DIVERGENCE_WARNING: Key<Boolean> = register(Key.ofBoolean("divergence_warning", Toggle.OFF))
    val DIVERGENCE_REASON: Key<Divergence> = register(Key.ofEnumLowerCase("divergence_reason", Divergence::class.java, Divergence.NONE))
    val DIVERGENCE_DETAIL: Key<String> = register(Key.ofString("divergence_detail", ""))
    // Manual recipe overrides
    val IS_MANUAL_OVERRIDE: Key<Boolean> = register(Key.ofBoolean("is_manual_override", Toggle.OFF))
    val ORIGINAL_RECIPE_SPEC: Key<CompoundTag> = register(Key.ofCompoundTag("original_recipe_spec"))

    fun <T> register(key: Key<T>): Key<T> {
        REGISTRY[key.id] = key
        return key
    }

    fun getById(id: String): Key<*>? = REGISTRY[id]

    /** Why Balance put a warning on a machine; saved by its lower-case name. */
    enum class Divergence { NONE, POSITIVE_FEEDBACK, RECIRCULATION_LOOP, ANCHOR_CONFLICT, MICRO_YIELD_CLAMP, SAFETY_CLAMP }

    /** A typed property: its id (also the NBT key), default value, and how it is written and read. */
    class Key<T>(@JvmField val id: String, val type: Class<T>, val defaultValue: T, serializer: BiConsumer<CompoundTag, T>?, deserializer: Function<CompoundTag, T>?, presenceChecker: Predicate<CompoundTag>? = null) {
        val serializer: BiConsumer<CompoundTag, T> = serializer ?: BiConsumer { _, _ -> }
        val deserializer: Function<CompoundTag, T> = deserializer ?: Function { defaultValue }
        val presenceChecker: Predicate<CompoundTag> = presenceChecker ?: Predicate { it.contains(id) }

        fun readFromNBT(tag: CompoundTag): T {
            try {
                return deserializer.apply(tag) ?: defaultValue
            } catch (ignored: Throwable) { return defaultValue }
        }

        override fun equals(other: Any?) = other is Key<*> && id == other.id
        override fun hashCode() = id.hashCode()
        override fun toString() = "Key[" + id + " : " + type.simpleName + "]"

        companion object {
            fun ofInt(id: String, defaultValue: Int) = Key(id, Int::class.javaObjectType, defaultValue, { tag, v -> tag.putInt(id, v) }, { tag -> if (tag.contains(id, Tag.TAG_ANY_NUMERIC.toInt())) tag.getInt(id) else defaultValue })
            fun ofLong(id: String, defaultValue: Long) = Key(id, Long::class.javaObjectType, defaultValue, { tag, v -> tag.putLong(id, v) }, { tag -> (tag.get(id) as? NumericTag)?.asLong ?: defaultValue })
            fun ofDouble(id: String, defaultValue: Double) = Key(id, Double::class.javaObjectType, defaultValue, { tag, v -> tag.putDouble(id, v) }, { tag -> if (tag.contains(id, Tag.TAG_ANY_NUMERIC.toInt())) tag.getDouble(id) else defaultValue })
            fun ofBoolean(id: String, defaultValue: Toggle) = Key(id, Boolean::class.javaObjectType, defaultValue == Toggle.ON, { tag, v -> tag.putBoolean(id, v) }, { tag -> if (tag.contains(id, Tag.TAG_ANY_NUMERIC.toInt())) tag.getBoolean(id) else defaultValue == Toggle.ON })
            fun ofString(id: String, defaultValue: String) = Key(id, String::class.java, defaultValue, { tag, v -> tag.putString(id, v) }, { tag -> if (tag.contains(id, Tag.TAG_STRING.toInt())) tag.getString(id) else defaultValue })
            /** Like ofEnum, for values that were saved as lower-case text before they became an enum. */
            fun <E : Enum<E>> ofEnumLowerCase(id: String, enumClass: Class<E>, defaultValue: E) = Key(id, enumClass, defaultValue, { tag, v -> tag.putString(id, v.name.lowercase()) }, { tag -> java.lang.Enum.valueOf(enumClass, tag.getString(id).uppercase()) })
            /** An unknown saved name reads as the default (the read's catch-all). */
            fun <E : Enum<E>> ofEnum(id: String, enumClass: Class<E>, defaultValue: E) = Key(id, enumClass, defaultValue, { tag, v -> tag.putString(id, v.name) }, { tag -> if (tag.contains(id, Tag.TAG_STRING.toInt())) java.lang.Enum.valueOf(enumClass, tag.getString(id)) else defaultValue })
            fun ofCompoundTag(id: String) = Key(id, CompoundTag::class.java, CompoundTag(), { tag, v -> if (!v.isEmpty) tag.put(id, v.copy()) }, { tag -> if (tag.contains(id, Tag.TAG_COMPOUND.toInt())) tag.getCompound(id).copy() else CompoundTag() })
        }
    }

    /** A node's extra settings (temperatures, RPM, cleanroom...). Only values that differ from the default are kept. */
    class Store {
        val values = LinkedHashMap<Key<*>, Any?>()
        var changeListener: Runnable? = null
        fun notifyChanged() { changeListener?.run() }
        @Suppress("UNCHECKED_CAST") fun <T> get(key: Key<T>): T = values.getOrDefault(key, key.defaultValue) as T

        /** Setting null or the default removes the entry. */
        fun <T> set(key: Key<T>, value: T?) {
            if (value == null || value == key.defaultValue) values.remove(key)
            else values[key] = value
            notifyChanged()
        }

        fun <T> has(key: Key<T>) = values.containsKey(key)
        fun hasById(keyId: String) = CoreModelProps.getById(keyId)?.let { has(it) } ?: false
        @Suppress("UNCHECKED_CAST") fun <T> getById(keyId: String, defaultValue: T): T = CoreModelProps.getById(keyId).let { if (it != null && values.containsKey(it)) values[it] as T else defaultValue }
        @Suppress("UNCHECKED_CAST") fun <T> setById(keyId: String, value: T) { (CoreModelProps.getById(keyId) as Key<T>?)?.let { set(it, value) } }

        fun <T> remove(key: Key<T>) {
            values.remove(key)
            notifyChanged()
        }

        fun copyFrom(other: Store) {
            values.clear()
            values.putAll(other.values)
            notifyChanged()
        }

        @Suppress("UNCHECKED_CAST")
        fun serializeNBT(): CompoundTag {
            val tag = CompoundTag()
            values.forEach { (key, v) -> (key as Key<Any?>).serializer.accept(tag, v) }
            return tag
        }

        fun deserializeNBT(tag: CompoundTag?) {
            values.clear()
            if (tag == null || tag.isEmpty) return
            for (key in REGISTRY.values) { if (key.presenceChecker.test(tag)) readAndPutKey(tag, key) }
        }

        fun readAndPutKey(tag: CompoundTag, key: Key<*>) {
            val v = key.readFromNBT(tag)
            if (v != key.defaultValue) values[key] = v
        }

        fun copy(): Store {
            val copy = Store()
            copy.values.putAll(values)
            return copy
        }

        override fun equals(other: Any?) = other is Store && javaClass == other.javaClass && values == other.values
        override fun hashCode() = values.hashCode()
        override fun toString() = "Store$values"
    }

    /** Reads mod-specific recipe data (EBF temperature, fusion start EU, RPM...) into a node's [Store]. */
    interface Extractor {
        val modId: String
        fun matches(backingRecipe: Any?, categoryId: ResourceLocation?): Boolean
        fun extract(backingRecipe: Any?, recipeDataTag: CompoundTag?, categoryId: ResourceLocation?, store: Store)
    }

    object Extractors {
        val EXTRACTORS = ArrayList<Extractor>()
        @Synchronized fun register(extractor: Extractor) { if (!EXTRACTORS.contains(extractor)) EXTRACTORS.add(extractor) }

        fun extractAll(backingRecipe: Any?, recipeDataTag: CompoundTag?, categoryId: ResourceLocation?, store: Store) {
            for (extractor in EXTRACTORS) {
                try { if (extractor.matches(backingRecipe, categoryId)) extractor.extract(backingRecipe, recipeDataTag, categoryId, store) } catch (ignored: Throwable) {}
            }
        }
    }

    /** A label on a machine card; `warning` marks a failed requirement, `onClick` is optional. */
    data class Badge(val text: String, val textColor: Int, val bgColor: Int, val outlineColor: Int, val tooltipLines: List<Component>, val warning: Toggle = Toggle.OFF, val onClick: Runnable? = null)

    object Badges {
        const val KEY = "gui.gtcalcboard.node_badge."
        val PROVIDERS = ArrayList<BadgeProvider>()
        @JvmField var loopScaledListener: Consumer<CoreModelNode>? = null

        init {
            register { _, store -> if (!store.get(IS_GENERIC_UNSUPPORTED)) listOf() else listOf(Badge(tr("generic_unsupported"), 0xFFFB923C.toInt(), 0xEE3D2C1C.toInt(), 0xFFFB923C.toInt(), listOf(line("§6⚙ ", "generic_unsupported_title"), line("§7", "generic_unsupported_desc"), line("§e★ ", "generic_unsupported_hint")))) }
            register { _, store -> if (!store.get(IS_MANUAL_OVERRIDE)) listOf() else listOf(Badge(tr("manual_override"), 0xFF38BDF8.toInt(), 0xEE082F49.toInt(), 0xFF38BDF8.toInt(), listOf(line("§b✎ ", "manual_override_title"), line("§7", "manual_override_desc"), line("§e💡 ", "manual_override_hint")))) }
            register { node, _ ->
                if (!node.isCompoundNode) return@register listOf()
                val totalLayers = node.compoundTotalLayers
                val roman = CoreModelRecipe.CompoundBuilder.formatRoman(node.compoundLayerIndex + 1)
                listOf(Badge("▦ " + roman + "/" + CoreModelRecipe.CompoundBuilder.formatRoman(totalLayers), 0xFFE879F9.toInt(), 0xEE3B1D45.toInt(), 0xFFC084FC.toInt(), listOf(line("§d▦ ", "compound_layer_title", roman, totalLayers), line("§7", "compound_layer_desc"), line("§b↔ ", "compound_layer_hint"))))
            }
            register { node, store ->
                if (!store.get(DIVERGENCE_WARNING)) return@register listOf()
                when (store.get(DIVERGENCE_REASON)) {
                    Divergence.POSITIVE_FEEDBACK -> listOf(divergenceBadge(node, store, "positive_feedback", "§b", 0xFF06B6D4.toInt(), 0xEE083344.toInt(), 0xFF0891B2.toInt()))
                    Divergence.ANCHOR_CONFLICT -> listOf(anchorConflictBadge(node, store))
                    Divergence.MICRO_YIELD_CLAMP -> listOf(divergenceBadge(node, store, "micro_yield", "§6", 0xFFF59E0B.toInt(), 0xEE451A03.toInt(), 0xFFD97706.toInt()))
                    Divergence.NONE, Divergence.RECIRCULATION_LOOP, Divergence.SAFETY_CLAMP -> listOf(divergenceBadge(node, store, "divergence_warning", "§6", 0xFFF59E0B.toInt(), 0xEE451A03.toInt(), 0xFFD97706.toInt()))
                }
            }
            register(GraphBadgeProvider { node, _, graph ->
                if (graph == null) listOf()
                else if (hasUnfedDampedLoop(graph, node)) listOf(dampedLoopBadge())
                else if (hasSteadyStateRecirculatingLoop(graph, node)) listOf(steadyStateLoopBadge(node, graph))
                else listOf()
            })
        }

        fun tr(key: String, vararg args: Any?) = text(KEY + key, *args)
        fun line(prefix: String, key: String, vararg args: Any?): Component = Component.literal(prefix + tr(key, *args))

        fun hasUnfedDampedLoop(graph: CoreModelGraph, node: CoreModelNode): Boolean {
            if (node.isJunction) return false
            return node.inputs.indices.any { graph.getInputPortStats(node, it)?.unfedDampedLoop == Toggle.ON }
        }

        fun hasSteadyStateRecirculatingLoop(graph: CoreModelGraph, node: CoreModelNode): Boolean {
            if (node.isJunction) return false
            return CoreSolver.loopOf(graph, node)?.isDamped == true
        }

        /** The Balance loop warnings; clicking one makes the machine the anchor, unless it already is. */
        fun divergenceBadge(node: CoreModelNode, store: Store, name: String, color: String, text: Int, bg: Int, outline: Int): Badge {
            val anchored = node.anchoring == Anchoring.ANCHOR
            return Badge(tr(name), text, bg, outline, listOf(Component.literal(color + "§l[⚠ " + tr(name + "_title") + "]"), line("§7", name + "_desc"), line("§e💡 ", name + "_hint_1"), if (anchored) line("§e💡 ", "divergence_warning_hint_2_anchored") else line("§e💡 ", name + "_hint_2"), if (anchored) line("§e⚓ ", "divergence_warning_already_anchor") else Component.literal("§b§n[" + tr("divergence_warning_action") + "]")), Toggle.ON, if (anchored) Runnable {} else Runnable { clearWarning(node, store, Toggle.ON) })
        }

        fun anchorConflictBadge(node: CoreModelNode, store: Store) = Badge(tr("anchor_conflict"), 0xFFEF4444.toInt(), 0xEE450A0A.toInt(), 0xFFDC2626.toInt(), listOf(Component.literal("§c§l[⚠ " + tr("anchor_conflict_title") + "]"), line("§7", "anchor_conflict_desc"), line("§e💡 ", "anchor_conflict_hint_1"), line("§e💡 ", "anchor_conflict_hint_2"), Component.literal("§b§n[" + tr("anchor_conflict_action") + "]")), Toggle.ON) { clearWarning(node, store, Toggle.OFF) }

        fun clearWarning(node: CoreModelNode, store: Store, anchor: Toggle) {
            node.anchoring = if (anchor == Toggle.ON) Anchoring.ANCHOR else Anchoring.FREE
            store.set(DIVERGENCE_WARNING, false)
            store.set(DIVERGENCE_REASON, Divergence.NONE)
        }

        fun dampedLoopBadge() = Badge(tr("damped_loop"), 0xFFF59E0B.toInt(), 0xEE451A03.toInt(), 0xFFD97706.toInt(), listOf(Component.literal("§6§l[⚠ " + tr("damped_loop_title") + "]"), line("§7", "damped_loop_desc"), line("§e💡 ", "damped_loop_hint_1"), line("§e💡 ", "damped_loop_hint_2"), line("§7", "damped_loop_action")), Toggle.ON) {}

        fun steadyStateLoopBadge(node: CoreModelNode, graph: CoreModelGraph) = Badge(tr("steady_state_loop"), 0xFF38BDF8.toInt(), 0xEE082F49.toInt(), 0xFF0284C7.toInt(), listOf(Component.literal("§b§l[🔄 " + tr("steady_state_loop_title") + "]"), line("§7", "steady_state_loop_desc"), Component.literal("§b§n[" + tr("steady_state_loop_action") + "]")), Toggle.OFF) {
            CoreSolver.fitLoop(graph, node)
            loopScaledListener?.accept(node)
        }

        @Synchronized fun register(provider: BadgeProvider) { if (!PROVIDERS.contains(provider)) PROVIDERS.add(provider) }

        /** All badges for the node; a null graph means the node's own page. A failing provider is skipped. */
        fun getBadgesForNode(node: CoreModelNode?, graph: CoreModelGraph? = null): List<Badge> {
            if (node == null) return listOf()
            val effectiveGraph = graph ?: node.parentGraph
            val list = ArrayList<Badge>()
            for (provider in PROVIDERS) {
                try {
                    val badges = provider.createBadges(node, node.properties, effectiveGraph)
                    if (badges != null) list.addAll(badges)
                } catch (ignored: Throwable) {}
            }
            return list
        }
    }

    fun interface BadgeProvider {
        fun createBadges(node: CoreModelNode, store: Store): List<Badge>?
        fun createBadges(node: CoreModelNode, store: Store, graph: CoreModelGraph?): List<Badge>? = createBadges(node, store)
    }

    /** A [BadgeProvider] that also looks at the page's wiring. */
    fun interface GraphBadgeProvider : BadgeProvider {
        override fun createBadges(node: CoreModelNode, store: Store): List<Badge>? = createBadges(node, store, node.parentGraph)
        override fun createBadges(node: CoreModelNode, store: Store, graph: CoreModelGraph?): List<Badge>?
    }
}
