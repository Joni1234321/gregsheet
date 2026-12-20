package com.gtceu.calcboard.core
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
        @JvmOverloads fun resolveEffectiveScale(gameGuiScale: Int, windowPhysW: Int = 1920, windowPhysH: Int = 1080) = if (scaleFactor > 0) scaleFactor else max(1, gameGuiScale)
    }

    /** What drives a recipe. */
    enum class Energy(@JvmField val unitLabel: String) {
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
    enum class FluidUnit(@JvmField val label: String, @JvmField val translationKey: String) {
        AUTO("Auto", "gui.gtcalcboard.config.fluid_unit.auto"), ALWAYS_MB("mB", "gui.gtcalcboard.config.fluid_unit.always_mb"), ALWAYS_B("B", "gui.gtcalcboard.config.fluid_unit.always_b");
        fun next() = nextOf(this)
    }

    /** GregTech steam boiler types. */
    enum class BoilerTier(@JvmField val displayName: String, @JvmField val formatCode: String, val speedMultiplierSolid: Double, val speedMultiplierLiquid: Double, val steamRatePerSecSolid: Double, val steamRatePerSecLiquid: Double, val defaultSolidIcon: ResourceLocation?, val defaultLiquidIcon: ResourceLocation?, @JvmField val build: Build) {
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

            @JvmStatic fun getBoilerTier(node: CoreModelNode?): BoilerTier {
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
    enum class ThreadingHelix(id: String, @JvmField val englishName: String, @JvmField val tier: Voltage, @JvmField val category: Category, @JvmField val general: Int, @JvmField val speed: Int, @JvmField val efficiency: Int, @JvmField val parallels: Int, @JvmField val threading: Int) {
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
            @JvmStatic fun fromId(id: ResourceLocation?): ThreadingHelix? = entries.firstOrNull { it.id == id }
            /** By item id or by constant name. */
            @JvmStatic fun fromId(idStr: String?): ThreadingHelix? = if (idStr == null) null else entries.firstOrNull { it.id.toString() == idStr || it.name.equals(idStr, ignoreCase = true) }
        }
    }

    /** GregTech voltage tiers, ULV to MAX. Each constant's name is also the tier's display name (LuV, OpV). */
    enum class Voltage(@JvmField val voltage: Long, @JvmField val color: Int, @JvmField val formatCode: String) {
        ULV(8L, 0xFF8C8C8C.toInt(), "§7"), LV(32L, 0xFFFFFFFF.toInt(), "§f"), MV(128L, 0xFF55FFFF.toInt(), "§b"), HV(512L, 0xFFFFAA00.toInt(), "§6"), EV(2048L, 0xFFAA00AA.toInt(), "§5"), IV(8192L, 0xFF0000AA.toInt(), "§1"), LuV(32768L, 0xFFFF55FF.toInt(), "§d"), ZPM(131072L, 0xFFFF5555.toInt(), "§c"), UV(524288L, 0xFF55FF55.toInt(), "§a"), UHV(2097152L, 0xFF00AA00.toInt(), "§2"), UEV(8388608L, 0xFF00AAAA.toInt(), "§3"), UIV(33554432L, 0xFFAA0000.toInt(), "§4"), UXV(134217728L, 0xFFFFD700.toInt(), "§e"), OpV(536870912L, 0xFF40E0D0.toInt(), "§3"), MAX(2147483647L, 0xFFFF0055.toInt(), "§c");

        companion object {
            @JvmStatic fun getTierForVoltage(voltage: Long) = entries.firstOrNull { voltage <= it.voltage } ?: MAX

            @JvmStatic fun getMaxTierProvided(totalEUtCapacity: Long): Voltage {
                var tier = ULV
                for (t in entries) {
                    if (totalEUtCapacity < t.voltage) break
                    tier = t
                }
                return tier
            }

            @JvmStatic fun getByIndex(index: Int) = if (index < 0) ULV else if (index >= entries.size) MAX else entries[index]
            @JvmStatic fun fromName(name: String?): Voltage? = if (name.isNullOrEmpty()) null else entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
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
            @get:JvmName("getCyclesPerSecond") val cyclesPerSecond: Double get() = if (durationTicks <= 0.0) TICKS_PER_SECOND * batchesPerTick else (TICKS_PER_SECOND / durationTicks) * batchesPerTick
        }
    }

    /** Power shown as EU/t, Amperes or both. */
    enum class PowerDisplay(@JvmField val label: String, val translatableKey: String) {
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
    enum class RateUnit(@JvmField val suffix: String, @JvmField val factor: Double, @JvmField val translationKey: String) {
        PER_TICK("/t", 0.05, "gui.gtcalcboard.unit.per_tick"), PER_SECOND("/s", 1.0, "gui.gtcalcboard.unit.per_second"), PER_MINUTE("/min", 60.0, "gui.gtcalcboard.unit.per_minute"), PER_HOUR("/h", 3600.0, "gui.gtcalcboard.unit.per_hour"), PER_DAY("/d", 86400.0, "gui.gtcalcboard.unit.per_day"), PER_RECIPE("1x", 1.0, "gui.gtcalcboard.unit.per_recipe");
        val isRecipeBatchMode: Boolean get() = this == PER_RECIPE
        fun next() = nextOf(this)
    }

    /** Steam-era GregTech machines: electric, low or high pressure steam. */
    enum class SteamMode(@JvmField val displayName: String, @JvmField val formatCode: String, @JvmField val durationMultiplier: Double) {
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
    enum class Supply(@JvmField val translationKey: String, @JvmField val external: Toggle) {
        NONE("gui.gtcalcboard.junction.supply_mode.none", Toggle.OFF), INFINITE("gui.gtcalcboard.junction.supply_mode.infinite", Toggle.ON), FIXED_RATE("gui.gtcalcboard.junction.supply_mode.fixed_rate", Toggle.ON), VOID_SINK("gui.gtcalcboard.junction.supply_mode.void_sink", Toggle.OFF), FIXED_DRAIN("gui.gtcalcboard.junction.supply_mode.fixed_drain", Toggle.OFF), LINKED_JUNCTION("gui.gtcalcboard.junction.supply_mode.linked_junction", Toggle.ON)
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
        @JvmRecord data class Projected(val stack: CoreModelRecipe.Stack, val role: Role, val coreIndex: Int, val sourceAddonId: String?) {
            init { Objects.requireNonNull(stack, "stack cannot be null") }
            val isCore: Boolean get() = role == Role.CORE_RECIPE
            val isAuxiliary: Boolean get() = role != Role.CORE_RECIPE

            companion object {
                @JvmStatic fun ofCore(stack: CoreModelRecipe.Stack, coreIndex: Int) = Projected(stack, Role.CORE_RECIPE, coreIndex, null)
                @JvmStatic fun ofAuxInput(stack: CoreModelRecipe.Stack, sourceAddonId: String?) = Projected(stack, Role.AUXILIARY_INPUT, -1, sourceAddonId)
            }
        }

        /** Where a junction exports to on another page, with a priority (0-99) and an optional flow cap. A plain class, not a record, so the constructor can clamp; it keeps the record's accessors and equality. */
        class CrossPageTarget(targetPageId: String?, priority: Int, fixedLimit: Double) {
            @get:JvmName("targetPageId") val targetPageId: String = if (targetPageId.isNullOrBlank()) throw IllegalArgumentException("targetPageId cannot be blank") else targetPageId
            @get:JvmName("priority") val priority = priority.coerceIn(0, 99)
            @get:JvmName("fixedLimit") val fixedLimit = if (fixedLimit.isFinite()) max(0.0, fixedLimit) else 0.0
            fun hasFixedLimit() = fixedLimit > EPS
            fun hasLimit() = hasFixedLimit()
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
            class AddonsReady @JvmOverloads constructor(@JvmField val addonCount: Int = 0) : CatalogLifecycle() {
                override fun getListenerList() = LISTENER_LIST
                companion object { @JvmField var LISTENER_LIST = ListenerList(CatalogLifecycle.LISTENER_LIST) }
            }

            /** Fired when GTCEu 3D multiblock structures and EMI fallback blueprints are fully indexed. */
            class MultiblocksReady @JvmOverloads constructor(@JvmField val structureCount: Int = 0) : CatalogLifecycle() {
                override fun getListenerList() = LISTENER_LIST
                companion object { @JvmField var LISTENER_LIST = ListenerList(CatalogLifecycle.LISTENER_LIST) }
            }

            companion object { @JvmField var LISTENER_LIST = ListenerList() }
        }

        /** Base Forge event for flow graph solver lifecycle hooks. */
        abstract class Graph @JvmOverloads constructor(@JvmField val graph: CoreModelGraph? = null) : Event() {
            override fun getListenerList() = LISTENER_LIST

            /** Fired before flow graph solving starts (Balance, bottleneck solving). */
            class PreSolve @JvmOverloads constructor(graph: CoreModelGraph? = null) : Graph(graph) {
                override fun getListenerList() = LISTENER_LIST
                companion object { @JvmField var LISTENER_LIST = ListenerList(Graph.LISTENER_LIST) }
            }

            /** Fired after flow graph solving completes. */
            class PostSolve @JvmOverloads constructor(graph: CoreModelGraph? = null) : Graph(graph) {
                override fun getListenerList() = LISTENER_LIST
                companion object { @JvmField var LISTENER_LIST = ListenerList(Graph.LISTENER_LIST) }
            }

            /** Fired when a connection wire is created between two nodes. */
            class WireConnected @JvmOverloads constructor(graph: CoreModelGraph? = null, @JvmField val edge: CoreModelGraph.ConnectionEdge? = null, @JvmField val shiftDown: Toggle = Toggle.OFF) : Graph(graph) {
                override fun getListenerList() = LISTENER_LIST
                companion object { @JvmField var LISTENER_LIST = ListenerList(Graph.LISTENER_LIST) }
            }

            /** Fired when a connection wire is cut or removed. */
            class WireDisconnected @JvmOverloads constructor(graph: CoreModelGraph? = null, @JvmField val edge: CoreModelGraph.ConnectionEdge? = null) : Graph(graph) {
                override fun getListenerList() = LISTENER_LIST
                companion object { @JvmField var LISTENER_LIST = ListenerList(Graph.LISTENER_LIST) }
            }

            /** Fired when a wire is split by inserting a junction. */
            class JunctionInserted @JvmOverloads constructor(graph: CoreModelGraph? = null, @JvmField val originalEdge: CoreModelGraph.ConnectionEdge? = null, @JvmField val junction: CoreModelNode? = null) : Graph(graph) {
                override fun getListenerList() = LISTENER_LIST
                companion object { @JvmField var LISTENER_LIST = ListenerList(Graph.LISTENER_LIST) }
            }

            /** Fired when a junction node's external supply mode, drain, or buffer configuration is modified. */
            class JunctionConfigured @JvmOverloads constructor(graph: CoreModelGraph? = null, @JvmField val junction: CoreModelNode? = null, @JvmField val mode: Supply? = null) : Graph(graph) {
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
        abstract class Node @JvmOverloads constructor(@JvmField val node: CoreModelNode? = null) : Event() {
            override fun getListenerList() = LISTENER_LIST

            /** Fired when a CoreModelNode is created or initialized from EMI/Search. */
            class Created @JvmOverloads constructor(node: CoreModelNode? = null) : Node(node) {
                override fun getListenerList() = LISTENER_LIST
                companion object { @JvmField var LISTENER_LIST = ListenerList(Node.LISTENER_LIST) }
            }

            /** Fired before overclocking, duration, and energy calculations are computed. */
            class PreCalculation @JvmOverloads constructor(node: CoreModelNode? = null) : Node(node) {
                override fun getListenerList() = LISTENER_LIST
                companion object { @JvmField var LISTENER_LIST = ListenerList(Node.LISTENER_LIST) }
            }

            /** Fired after effective input/output rates are calculated. Listeners can read and modify the effective rate mappings. */
            class PostCalculation @JvmOverloads constructor(node: CoreModelNode? = null, @JvmField val inputRates: MutableMap<CoreModelRecipe.Stack, Double> = Collections.emptyMap(), @JvmField val outputRates: MutableMap<CoreModelRecipe.Stack, Double> = Collections.emptyMap()) : Node(node) {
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
        class Preset(categoryId: ResourceLocation) {
            val categoryId: ResourceLocation = Objects.requireNonNull(categoryId, "categoryId cannot be null")
            @JvmField var machineIcon: ResourceLocation? = null
            @JvmField var build = Build.SINGLEBLOCK
            @JvmField var targetTier = Voltage.ULV
            @JvmField var parallel = 1
            var overclockMode = Overclock.STANDARD
            var steamMode = SteamMode.NONE
            @JvmField val addons: MutableList<CoreCatalogAddon> = ArrayList()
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
                @JvmStatic fun fromNode(node: CoreModelNode): Preset? {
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
            @JvmField val INSTANCE = Presets()
            fun categoryOf(node: CoreModelNode): ResourceLocation? = node.recipeCategoryId ?: node.machineIcon
        }
    }
}
