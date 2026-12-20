package com.gtceu.calcboard.core
import com.gtceu.calcboard.core.CoreModelNode.Anchoring
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.text
import java.util.Objects
import java.util.function.BiConsumer
import java.util.function.Consumer
import java.util.function.Function
import java.util.function.Predicate
import net.minecraft.nbt.*
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
/**
 * Registry of node property keys. Mod-specific keys live in their compat files and are added with [register];
 * loading a node reads every registered key, so a key's id is its save name.
 */
object CoreModelProps {
    val REGISTRY = HashMap<String, Key<*>>()
    @JvmField val TARGET_BATCH_AMOUNT: Key<Double> = register(Key.ofDouble("target_batch_amount", 0.0))
    @JvmField val TARGET_BATCH_TIME_SEC: Key<Double> = register(Key.ofDouble("target_batch_time_sec", 0.0))
    @JvmField val IS_OUTPUT_PORT: Key<Boolean> = register(Key.ofBoolean("is_output_port", Toggle.OFF))
    /** Marks a recipe the calculator can only show, not compute. */
    @JvmField val IS_GENERIC_UNSUPPORTED: Key<Boolean> = register(Key.ofBoolean("is_generic_unsupported", Toggle.OFF))
    @JvmField val CIRCUIT_NUMBER: Key<Int> = register(Key.ofInt("circuit_number", -1))
    @JvmField val STEAM_MODE: Key<CoreModelTypes.SteamMode> = register(Key.ofEnum("steam_mode", CoreModelTypes.SteamMode::class.java, CoreModelTypes.SteamMode.NONE))
    // Compound (layered) recipes
    @JvmField val COMPOUND_GROUP_ID: Key<String> = register(Key.ofString("compound_group_id", ""))
    @JvmField val COMPOUND_LAYER_INDEX: Key<Int> = register(Key.ofInt("compound_layer_index", 0))
    @JvmField val COMPOUND_TOTAL_LAYERS: Key<Int> = register(Key.ofInt("compound_total_layers", 1))
    @JvmField val COMPOUND_MASTER_NODE_ID: Key<String> = register(Key.ofString("compound_master_node_id", ""))
    // Recipes that take turns in one machine share this id
    @JvmField val SHARED_GROUP: Key<String> = register(Key.ofString("shared_group", ""))
    // Junction split and buffer
    @JvmField val JUNCTION_IS_BUFFER: Key<Boolean> = register(Key.ofBoolean("junction_is_buffer", Toggle.OFF))
    @JvmField val JUNCTION_BUFFER_SIZE: Key<Double> = register(Key.ofDouble("junction_buffer_size", 0.0))
    @JvmField val JUNCTION_SPLIT_MODE: Key<CoreModelTypes.SplitMode> = register(Key.ofEnum("junction_split_mode", CoreModelTypes.SplitMode::class.java, CoreModelTypes.SplitMode.PROPORTIONAL))
    // Balance warnings about loops that don't settle
    @JvmField val DIVERGENCE_WARNING: Key<Boolean> = register(Key.ofBoolean("divergence_warning", Toggle.OFF))
    @JvmField val DIVERGENCE_REASON: Key<Divergence> = register(Key.ofEnumLowerCase("divergence_reason", Divergence::class.java, Divergence.NONE))
    @JvmField val DIVERGENCE_DETAIL: Key<String> = register(Key.ofString("divergence_detail", ""))
    // Manual recipe overrides
    @JvmField val IS_MANUAL_OVERRIDE: Key<Boolean> = register(Key.ofBoolean("is_manual_override", Toggle.OFF))
    @JvmField val ORIGINAL_RECIPE_SPEC: Key<CompoundTag> = register(Key.ofCompoundTag("original_recipe_spec"))

    @JvmStatic fun <T> register(key: Key<T>): Key<T> {
        REGISTRY[key.id] = key
        return key
    }

    @JvmStatic fun getById(id: String): Key<*>? = REGISTRY[id]

    /** Why Balance put a warning on a machine; saved by its lower-case name. */
    enum class Divergence { NONE, POSITIVE_FEEDBACK, RECIRCULATION_LOOP, ANCHOR_CONFLICT, MICRO_YIELD_CLAMP, SAFETY_CLAMP }

    /** A typed property: its id (also the NBT key), default value, and how it is written and read. */
    class Key<T> @JvmOverloads constructor(id: String, type: Class<T>, @JvmField val defaultValue: T, serializer: BiConsumer<CompoundTag, T>?, deserializer: Function<CompoundTag, T>?, presenceChecker: Predicate<CompoundTag>? = null) {
        @JvmField val id: String = Objects.requireNonNull(id, "Property key ID must not be null")
        val type: Class<T> = Objects.requireNonNull(type, "Property key type must not be null")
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
            @JvmStatic fun ofInt(id: String, defaultValue: Int) = Key(id, Int::class.javaObjectType, defaultValue, { tag, v -> tag.putInt(id, v) }, { tag -> if (tag.contains(id, Tag.TAG_ANY_NUMERIC.toInt())) tag.getInt(id) else defaultValue })
            @JvmStatic fun ofLong(id: String, defaultValue: Long) = Key(id, Long::class.javaObjectType, defaultValue, { tag, v -> tag.putLong(id, v) }, { tag -> (tag.get(id) as? NumericTag)?.asLong ?: defaultValue })
            @JvmStatic fun ofDouble(id: String, defaultValue: Double) = Key(id, Double::class.javaObjectType, defaultValue, { tag, v -> tag.putDouble(id, v) }, { tag -> if (tag.contains(id, Tag.TAG_ANY_NUMERIC.toInt())) tag.getDouble(id) else defaultValue })
            @JvmStatic fun ofBoolean(id: String, defaultValue: Toggle) = Key(id, Boolean::class.javaObjectType, defaultValue == Toggle.ON, { tag, v -> tag.putBoolean(id, v) }, { tag -> if (tag.contains(id, Tag.TAG_ANY_NUMERIC.toInt())) tag.getBoolean(id) else defaultValue == Toggle.ON })
            @JvmStatic fun ofString(id: String, defaultValue: String) = Key(id, String::class.java, defaultValue, { tag, v -> tag.putString(id, v) }, { tag -> if (tag.contains(id, Tag.TAG_STRING.toInt())) tag.getString(id) else defaultValue })
            /** Like ofEnum, for values that were saved as lower-case text before they became an enum. */
            @JvmStatic fun <E : Enum<E>> ofEnumLowerCase(id: String, enumClass: Class<E>, defaultValue: E) = Key(id, enumClass, defaultValue, { tag, v -> tag.putString(id, v.name.lowercase()) }, { tag -> java.lang.Enum.valueOf(enumClass, tag.getString(id).uppercase()) })
            /** An unknown saved name reads as the default (the read's catch-all). */
            @JvmStatic fun <E : Enum<E>> ofEnum(id: String, enumClass: Class<E>, defaultValue: E) = Key(id, enumClass, defaultValue, { tag, v -> tag.putString(id, v.name) }, { tag -> if (tag.contains(id, Tag.TAG_STRING.toInt())) java.lang.Enum.valueOf(enumClass, tag.getString(id)) else defaultValue })
            @JvmStatic fun ofCompoundTag(id: String) = Key(id, CompoundTag::class.java, CompoundTag(), { tag, v -> if (!v.isEmpty) tag.put(id, v.copy()) }, { tag -> if (tag.contains(id, Tag.TAG_COMPOUND.toInt())) tag.getCompound(id).copy() else CompoundTag() })
        }
    }

    /** A node's extra settings (temperatures, RPM, cleanroom...). Only values that differ from the default are kept. */
    class Store {
        val values = LinkedHashMap<Key<*>, Any?>()
        @JvmField var changeListener: Runnable? = null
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
        @JvmStatic @Synchronized fun register(extractor: Extractor) { if (!EXTRACTORS.contains(extractor)) EXTRACTORS.add(extractor) }

        @JvmStatic fun extractAll(backingRecipe: Any?, recipeDataTag: CompoundTag?, categoryId: ResourceLocation?, store: Store) {
            for (extractor in EXTRACTORS) {
                try { if (extractor.matches(backingRecipe, categoryId)) extractor.extract(backingRecipe, recipeDataTag, categoryId, store) } catch (ignored: Throwable) {}
            }
        }
    }

    /** A label on a machine card; `warning` marks a failed requirement, `onClick` is optional. */
    @JvmRecord data class Badge @JvmOverloads constructor(val text: String, val textColor: Int, val bgColor: Int, val outlineColor: Int, val tooltipLines: List<Component>, val warning: Toggle = Toggle.OFF, val onClick: Runnable? = null)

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

        @JvmStatic @Synchronized fun register(provider: BadgeProvider) { if (!PROVIDERS.contains(provider)) PROVIDERS.add(provider) }

        /** All badges for the node; a null graph means the node's own page. A failing provider is skipped. */
        @JvmStatic @JvmOverloads fun getBadgesForNode(node: CoreModelNode?, graph: CoreModelGraph? = null): List<Badge> {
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
