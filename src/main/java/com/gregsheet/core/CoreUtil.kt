package com.gregsheet.core
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Locale
import java.util.Optional
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.function.Function
import kotlin.reflect.KMutableProperty0
import net.minecraft.nbt.*
import net.minecraft.network.chat.*
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.*
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.material.Fluid
import net.minecraftforge.fml.ModList
import net.minecraftforge.registries.ForgeRegistries
fun id(text: String?) = ResourceLocation.tryParse(text)
fun <T> or(value: T?, fallback: T): T = value ?: fallback
/** A text of ours by its lang key without "gui.gregsheet.": [tr] as plain text, [label] as a component. */
fun tr(key: String, vararg args: Any?): String = label(key, *args).string
fun label(key: String, vararg args: Any?): MutableComponent = Component.translatable("gui.gregsheet.$key", *args)
/** Any text by its full lang key. */
fun text(key: String, vararg args: Any?): String = Component.translatable(key, *args).string
/** The saved enum under this key, or the current value when it is missing or unknown. */
@Suppress("UNCHECKED_CAST") fun <E : Enum<E>, T : E?> readEnum(tag: CompoundTag, key: String, type: Class<E>, current: T): T =
    try { java.lang.Enum.valueOf(type, tag.getString(key)) as T } catch (ignored: IllegalArgumentException) { current }
/**
 * The fields an object saves, each by the name it is saved under. The object lists them once: `val saved get() = fields(::parallel, ::note)`, and a field
 * saved under another name as `+ ("isBuffer" to ::buffering)`.
 */
typealias Fields = Map<String, KMutableProperty0<*>>
fun fields(vararg own: KMutableProperty0<*>): Fields = own.associateBy { it.name }
/** The fields that are not as in a new object. */
infix fun Fields.unlike(new: Fields) = filter { (name, field) -> field.get() != new[name]!!.get() }

fun CompoundTag.putFields(fields: Fields) {
    for ((name, field) in fields) {
        when (val value = field.get()) {
            is Toggle -> putBoolean(name, value == ON)
            is Enum<*> -> putString(name, value.name)
            is String -> putString(name, value)
            is Int -> putInt(name, value)
            is Double -> putDouble(name, value)
        }
    }
}

/** Missing names, unknown enum names and broken numbers leave a field as it is. */
@Suppress("UNCHECKED_CAST")
fun CompoundTag.readFields(fields: Fields) {
    for ((name, field) in fields) {
        if (!contains(name)) continue
        (field as KMutableProperty0<Any>).set(when (val value = field.get()) {
            is Toggle -> toggle(getBoolean(name))
            is Enum<*> -> value.declaringJavaClass.enumConstants.firstOrNull { it.name == getString(name) } ?: value
            is String -> getString(name)
            is Int -> getInt(name)
            else -> getDouble(name).let { if (it.isFinite()) it else value }
        })
    }
}

@Suppress("UNCHECKED_CAST")
fun copyFields(from: Fields, to: Fields) { for ((name, field) in from) (to[name] as KMutableProperty0<Any?>).set(field.get()) }
fun <T> listTag(items: Collection<T>, save: Function<in T, out Tag>) = ListTag().apply { for (item in items) add(save.apply(item)) }
fun lower(text: String) = text.lowercase()
fun fmt(pattern: String, vararg args: Any?): String = String.format(Locale.ROOT, pattern, *args)
/** `ON` and `OFF`, and the classes used most, by their short names. */
inline val ON get() = Toggle.ON
inline val OFF get() = Toggle.OFF
typealias Stack = CoreModelRecipe.Stack
typealias StackType = CoreModelRecipe.Stack.Type
typealias Searchable = CoreModelRecipe.Searchable
typealias Page = CoreStoragePages.Page
typealias ConnectionEdge = CoreModelGraph.ConnectionEdge
typealias Anchoring = CoreModelNode.Anchoring
typealias Facing = CoreModelNode.Facing
typealias Naming = CoreModelNode.Naming
/** What [block] gives, or null when it throws: for calls into other mods, files and saved text. */
inline fun <T> attempt(block: () -> T): T? = try { block() } catch (ignored: Throwable) { null }
/** ON for a yes, OFF for a no. */
fun toggle(yes: Boolean) = if (yes) ON else OFF
fun clamp(value: Int, low: Int, high: Int) = Math.max(low, Math.min(high, value))
fun clamp(value: Long, low: Long, high: Long) = Math.max(low, Math.min(high, value))
fun clamp(value: Float, low: Float, high: Float) = Math.max(low, Math.min(high, value))
fun clamp(value: Double, low: Double, high: Double) = Math.max(low, Math.min(high, value))
fun blank(text: String?) = text == null || text.isEmpty()
fun blank(items: Collection<*>?) = items == null || items.isEmpty()
fun blank(map: Map<*, *>?) = map == null || map.isEmpty()
fun blank(stack: ItemStack?) = stack == null || stack.isEmpty()
fun item(id: ResourceLocation?) = ForgeRegistries.ITEMS.getValue(id)
fun fluid(id: ResourceLocation?) = ForgeRegistries.FLUIDS.getValue(id)
fun block(id: ResourceLocation?) = ForgeRegistries.BLOCKS.getValue(id)
/** The item with this id, or else the block's item, as a stack; empty when neither exists. */
fun stackOf(id: ResourceLocation?): ItemStack =
    (item(id)?.takeIf { it !== Items.AIR } ?: block(id)?.asItem()?.takeIf { it !== Items.AIR })?.let { ItemStack(it) } ?: ItemStack.EMPTY
fun keyOf(item: Item?) = ForgeRegistries.ITEMS.getKey(item)
fun keyOf(fluid: Fluid?) = ForgeRegistries.FLUIDS.getKey(fluid)
fun keyOf(block: Block?) = ForgeRegistries.BLOCKS.getKey(block)
/** True when the word stands in the text between underscores or at an end, like a tier name in an item id. */
fun hasWord(text: String, word: String) = text.startsWith(word + "_") || text.contains("_" + word + "_") || text.endsWith("_" + word)
fun <T> addUnique(list: MutableList<T>, item: T?) { if (item != null && !list.contains(item)) list.add(item) }
/** True when the text holds any of the parts. */
fun has(text: String, vararg parts: String) = parts.any { text.contains(it) }

/** Where a one-time scan is: not started, running, or done. */
enum class Load { NOT_STARTED, RUNNING, DONE }

/** Work that runs once, often on a background thread. A caller that finds it running or done goes on without waiting; it counts as done even when it fails. */
class Once {
    @Volatile var state = Load.NOT_STARTED

    fun run(work: () -> Unit) {
        if (state != Load.NOT_STARTED) return
        synchronized(this) {
            if (state != Load.NOT_STARTED) return
            state = Load.RUNNING
            try { work() } finally { state = Load.DONE }
        }
    }

    fun runAsync(work: () -> Unit): CompletableFuture<Void> = if (state != Load.NOT_STARTED) CompletableFuture.completedFuture(null)
        else CompletableFuture.runAsync({ run(work) }, net.minecraft.Util.backgroundExecutor())
}

/** Soft dependency checks, so optional mod code only runs when that mod is present. */
object ModCompat {
    val TEST_OVERRIDES = ConcurrentHashMap<String, Boolean>()
    val CREATE_NAMESPACES = setOf("create", "createaddition", "createdieselgenerators", "vintageimprovements", "vintage_improvements", "vintage",
        "createbigcannons", "createsifter", "sliceanddice")
    val NOT_CREATE = setOf("minecraft", "emi", "gtceu", "start_core", "gtceu_start")
    fun setTestOverride(modId: String, loaded: Toggle) { TEST_OVERRIDES[modId] = loaded == ON }
    fun clearTestOverrides() { TEST_OVERRIDES.clear() }
    fun isGTLoaded() = isModLoaded("gtceu")
    fun isThermalLoaded() = isModLoaded("thermal") || isModLoaded("thermal_expansion") || isModLoaded("thermal_foundation")
    fun isSysteamsLoaded() = isModLoaded("systeams")
    fun isStarTLoaded() = arrayOf("start_core",
        "start").firstNotNullOfOrNull { TEST_OVERRIDES[it] } ?: (isModLoaded("start_core") || isModLoaded("gtceu_start") || isModLoaded("start"))
    fun isCreateLoaded() = isModLoaded("create")
    fun isCreateNewAgeLoaded() = isModLoaded("create_new_age")
    fun isCreateAdditionsLoaded() = isModLoaded("createaddition")
    fun isCreateDieselGeneratorsLoaded() = isModLoaded("createdieselgenerators")

    fun isCreateFamilyNamespace(namespace: String?): Boolean {
        if (namespace == null) return false
        val lower = lower(namespace)
        return CREATE_NAMESPACES.contains(lower) || lower.startsWith("create_") || lower.startsWith("create-")
    }

    fun isCreateMachine(node: CoreModelNode): Boolean {
        if (node.energyTypeOverride == Energy.KINETIC_SU) return true
        for (id in arrayOf(node.machineIcon, node.recipeCategoryId)) {
            if (id == null) continue
            val ns = lower(id.namespace)
            if (NOT_CREATE.contains(ns)) return false
            if (isCreateFamilyNamespace(ns)) return true
        }
        return false
    }

    fun isEmiLoaded() = isModLoaded("emi")
    fun isJeiLoaded() =
        isModLoaded("jei") || isModLoaded("jei_plus_plus") || isModLoaded("jeiplusplus") || isModLoaded("justenoughcalculation") || isModLoaded("rei")
    fun isBoMSupported() = isEmiLoaded() || isJeiLoaded()
    fun isAe2Loaded() = isModLoaded("ae2") || isModLoaded("appliedenergistics2")

    fun isModLoaded(modId: String): Boolean {
        return TEST_OVERRIDES[modId] ?: try {
            val list: ModList? = ModList.get()
            list == null || list.isLoaded(modId)
        } catch (t: Throwable) {
            // Headless tests have no Forge ModList: count every mod as loaded.
            true
        }
    }
}

/** Rates and counts closer than this are equal; also the smallest machine count. */
const val EPS = 1e-4
const val TICKS_PER_SECOND = 20.0
/** Rounded to 4 decimals and at least [EPS]: how fractional machine counts are kept. */
fun round4(v: Double) = Math.max(EPS, Math.round(v * 10000.0) / 10000.0)

/** SI-prefixed numbers, EU/t and Amperes, with no client classes. */
object Numbers {
    val SI_PREFIXES = arrayOf("", "k", "M", "G", "T", "P", "E", "Z", "Y")
    fun eNotation(formatted: String) = formatted.replace("e-0", "E-").replace("e+", "E+").replace("e-", "E-")

    /** SI prefixes (k..Y), or E-notation below 0.0001 and beyond Yotta. */
    fun formatCompactNumber(v: Double): String {
        if (v == 0.0) return "0"
        val abs = Math.abs(v)
        val exponent = Math.floor(Math.log10(abs) / 3.0).toInt()
        if (abs < 1e-4 || exponent >= SI_PREFIXES.size) { return eNotation(fmt("%.2e", v)).replace(Regex("\\.?0+E"), "E") }
        if (exponent <= 0) {
            return fmt("%." + (when { abs >= 100.0 -> 1; abs >= 0.1 -> 2; abs >= 0.01 -> 3; else -> 4 }) + "f", v).replace(Regex("\\.?0+$"), "")
        }
        val scaled = v / Math.pow(10.0, (exponent * 3).toDouble())
        val prefix = SI_PREFIXES[exponent]
        return fmt(if (Math.abs(scaled) >= 100.0) "%.1f%s" else "%.2f%s", scaled, prefix).replace(Regex("\\.?0+" + prefix + "$"), prefix)
    }

    /** A machine count: 2 decimals, and all 4 it is kept in below 0.1, so that a small one never reads 0. */
    fun formatCount(count: Double) = fmt(if (count < 0.1) "%.4f" else "%.2f", count).replace(Regex("\\.?0+$"), "")
    /**
     * Where the - and + beside a count go: to the next whole number, with Shift to the next tenth, or null when there is none above 0. A count that reads as
     * a whole one (2.998 as ×3) counts as that.
     */
    fun nextCount(count: Double, sign: Int, shift: Toggle): Double? {
        val parts = if (shift == ON) 10.0 else 1.0
        val next = if (sign > 0) Math.floor((count + 0.005) * parts) + 1 else Math.ceil((count - 0.005) * parts) - 1
        return if (next >= 1) next / parts else null
    }

    fun formatEUt(eut: Double) = if (Math.abs(eut) >= 10_000.0) formatCompactNumber(eut) + " EU/t" else fmt("%.1f EU/t", eut)

    fun formatAmps(amps: Double, tier: Voltage?): String {
        val tierName = if (tier != null) tier.name else ""
        val abs = Math.abs(amps)
        if (abs >= 10_000.0) { return (formatCompactNumber(amps) + "A " + tierName).trim() }
        else if (abs < 0.0001 && abs > 0.0) { return eNotation(fmt("%.2eA %s", amps, tierName)).replace(Regex("\\.?0+A"), "A").trim() }
        else if (abs < 0.01 && abs > 0.0) { return fmt("%.4fA %s", amps, tierName).replace(Regex("\\.?0+A "), "A ").trim() }
        return fmt(if (Math.abs(amps - Math.round(amps)) < 0.001) "%.0fA %s"
            else if (Math.abs(amps * 10 - Math.round(amps * 10)) < 0.01) "%.1fA %s" else "%.2fA %s", amps, tierName).trim()
    }

    /** Up to 2 decimals, one trailing zero dropped. */
    fun formatMultiplier(v: Double): String = if (Math.abs(v - Math.round(v)) < 1e-6) Math.round(v).toString() else fmt("%.2f", v).removeSuffix("0")
}

/** Recipe input filtering and name formatting shared by the viewer and mod adapters. */
object RecipeConversion {
    val CREATE_BASIN_BLOCK_CLASS = Reflect.cls("com.simibubi.create.content.processing.basin.BasinBlock")
    val CREATE_BLAZE_BURNER_BLOCK_CLASS = Reflect.cls("com.simibubi.create.content.processing.burner.BlazeBurnerBlock")
    fun formatName(raw: String?): String = if (raw.isNullOrEmpty()) "Unknown Machine"
        else raw.split(Regex("[_\\-.\\s]")).filter { it.isNotEmpty() }.joinToString(" ") { it[0].uppercaseChar() + it.substring(1) }.trim()
    fun isIgnoredInput(id: ResourceLocation?, chance: Double) = id == null || isDummyConditionMarker(id) || isProgrammedCircuit(id)

    fun isProgrammedCircuit(id: ResourceLocation?): Boolean {
        if (id == null) return false
        val path = lower(id.path)
        val ns = lower(id.namespace)
        return (ns == "gtceu" || ns == "gtce" || ns == "gregtech")
            && (path == "programmed_circuit" || path == "integrated_circuit" || path.startsWith("circuit_config"))
    }

    fun isDummyConditionMarker(id: ResourceLocation?): Boolean {
        if (id == null) return false
        val path = lower(id.path)
        return path.endsWith("_marker") || path.endsWith("_marker_item") || path.endsWith("_marker_block") || path.startsWith("dimension_marker")
            || path.startsWith("biome_marker") || path.startsWith("planet_marker") || path.startsWith("environmental_marker")
            || path.startsWith("altitude_marker") || path.startsWith("temperature_marker")
    }

    fun isIgnoredWorkstation(id: ResourceLocation?): Boolean {
        if (id == null || isDummyConditionMarker(id)) return true
        val block = (item(id) as? BlockItem ?: return false).block
        return (CREATE_BASIN_BLOCK_CLASS != null && CREATE_BASIN_BLOCK_CLASS.isInstance(block))
            || (CREATE_BLAZE_BURNER_BLOCK_CLASS != null && CREATE_BLAZE_BURNER_BLOCK_CLASS.isInstance(block))
    }
}

/**
 * Looks up classes, methods and fields of other mods by name, so the mod runs with or without them and
 * across their versions. A miss gives null instead of throwing, and what was found is remembered.
 */
object Reflect {
    val CLASSES = ConcurrentHashMap<String, Optional<Class<*>>>()
    val METHODS = ConcurrentHashMap<String, Optional<Method>>()
    val FIELDS = ConcurrentHashMap<String, Optional<Field>>()

    /** The first of these classes that exists, without running its static setup. */
    fun cls(vararg names: String): Class<*>? {
        for (name in names) {
            val found = CLASSES.computeIfAbsent(name) { n ->
                try { Optional.of<Class<*>>(Class.forName(n, false, Reflect::class.java.classLoader)) } catch (e: Throwable) { Optional.empty() }
            }
            if (found.isPresent) return found.get()
        }
        return null
    }

    fun `is`(type: Class<*>?, value: Any?) = type != null && type.isInstance(value)

    /** A method by name that can take these arguments: public ones first, then hidden ones up the class chain. */
    fun method(type: Class<*>?, name: String, vararg args: Any?): Method? {
        if (type == null) return null
        val key = StringBuilder(type.name).append("#").append(name)
        for (arg in args) key.append("/").append(if (arg == null) "null" else arg.javaClass.name)
        return METHODS.computeIfAbsent(key.toString()) {
            for (m in type.methods) { if (fits(m, name, args)) return@computeIfAbsent Optional.of(m) }
            for (c in generateSequence<Class<*>>(type) { it.superclass }) {
                for (m in c.declaredMethods) {
                    if (!fits(m, name, args)) continue
                    attempt {
                        m.setAccessible(true)
                        return@computeIfAbsent Optional.of(m)
                    }
                }
            }
            Optional.empty()
        }.orElse(null)
    }

    fun fits(m: Method, name: String, args: Array<out Any?>): Boolean {
        if (m.name != name || m.parameterCount != args.size) return false
        val types = m.parameterTypes
        for (i in args.indices) { if (if (args[i] == null) types[i].isPrimitive else !types[i].isPrimitive && !types[i].isInstance(args[i])) return false }
        return true
    }

    /** Calls target.name(args). Null when the target is null, the method is missing or it throws. */
    fun call(target: Any?, name: String, vararg args: Any?): Any? = if (target == null) null else invoke(method(target.javaClass, name, *args), target, args)
    fun callStatic(type: Class<*>?, name: String, vararg args: Any?): Any? = invoke(method(type, name, *args), null, args)
    fun invoke(m: Method?, target: Any?, args: Array<out Any?>): Any? = attempt { m?.invoke(target, *args) }

    /** A field by name, hidden or not, looked for up the class chain. */
    fun field(type: Class<*>?, name: String): Field? {
        if (type == null) return null
        return FIELDS.computeIfAbsent(type.name + "#" + name) {
            for (c in generateSequence<Class<*>>(type) { it.superclass }) {
                attempt {
                    val f = c.getDeclaredField(name)
                    f.setAccessible(true)
                    return@computeIfAbsent Optional.of(f)
                }
            }
            Optional.empty()
        }.orElse(null)
    }

    /** The value of target.name. Null when the target is null or the field is missing. */
    fun get(target: Any?, name: String): Any? = if (target == null) null else read(field(target.javaClass, name), target)

    /**
     * A static field's value. A class whose static setup failed never recovers, so the miss is remembered: in tests GregTech's registries cannot start, and
     * throwing that error again on every call took most of the test time.
     */
    fun getStatic(type: Class<*>?, name: String): Any? =
        try { field(type, name)?.get(null) } catch (e: LinkageError) { FIELDS[type!!.name + "#" + name] = Optional.empty(); null } catch (e: Throwable) { null }

    fun read(f: Field?, target: Any?): Any? = attempt { f?.get(target) }
}
