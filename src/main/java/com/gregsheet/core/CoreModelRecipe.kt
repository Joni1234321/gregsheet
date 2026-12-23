package com.gregsheet.core
import java.util.Collections
import java.util.IdentityHashMap
import java.util.Objects
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import net.minecraft.nbt.*
import net.minecraft.resources.ResourceLocation
import net.minecraft.tags.ItemTags
import net.minecraft.world.item.Items
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.registries.ForgeRegistries
object CoreModelRecipe {
    /** An indexed recipe for search and filtering. */
    data class Searchable(
            val recipe: Any?,
            val recipeId: ResourceLocation?,
            val displayName: String,
            val modId: String?,
            val categoryId: String?,
            val categoryName: String,
            val inputIndex: String?,
            val outputIndex: String?,
            val inputIds: Array<ResourceLocation>?,
            val outputIds: Array<ResourceLocation>?,
            val inputNames: Array<String>?,
            val outputNames: Array<String>?,
            val isSupported: Toggle,
            val workstationIndex: String?,
            /** displayName and categoryName lowercased once, for search. */
            val nameLower: String,
            val categoryLower: String
    ) {
        constructor(recipe: Any?, recipeId: ResourceLocation?, displayName: String, modId: String?, categoryId: String?, categoryName: String,
            inputIndex: String?, outputIndex: String?, inputIds: Array<ResourceLocation>?, outputIds: Array<ResourceLocation>?, inputNames: Array<String>?,
            outputNames: Array<String>?,
            isSupported: Toggle) : this(recipe, recipeId, displayName, modId, categoryId, categoryName, inputIndex, outputIndex, inputIds, outputIds, inputNames, outputNames, isSupported, "")
        constructor(recipe: Any?, recipeId: ResourceLocation?, displayName: String, modId: String?, categoryId: String?, categoryName: String,
            inputIndex: String?, outputIndex: String?, inputIds: Array<ResourceLocation>?, outputIds: Array<ResourceLocation>?, inputNames: Array<String>?,
            outputNames: Array<String>?, isSupported: Toggle,
            workstationIndex: String?) : this(recipe, recipeId, displayName, modId, categoryId, categoryName, inputIndex, outputIndex, inputIds, outputIds, inputNames, outputNames, isSupported, workstationIndex, displayName.lowercase(), categoryName.lowercase())
        fun hasExactInput(id: ResourceLocation?) = any(inputIds, id) { id == it }
        fun hasExactOutput(id: ResourceLocation?) = any(outputIds, id) { id == it }
        fun hasInputPath(path: String?) = any(inputIds, path) { path.equals(it.path, ignoreCase = true) }
        fun hasOutputPath(path: String?) = any(outputIds, path) { path.equals(it.path, ignoreCase = true) }
        fun hasExactInputName(name: String?) = any(inputNames, name) { name.equals(it, ignoreCase = true) }
        fun hasExactOutputName(name: String?) = any(outputNames, name) { name.equals(it, ignoreCase = true) }
        fun inputSearchIndex() = inputIndex ?: ""
        fun outputSearchIndex() = outputIndex ?: ""
        fun workstationSearchIndex() = workstationIndex ?: ""

        companion object {
            fun <T> any(values: Array<T>?, key: Any?, test: (T) -> Boolean) = key != null && values != null && values.any(test)
        }
    }

    /**
     * GregTech gives the Large Chemical Reactor a copy of every Chemical Reactor recipe, "large_chemical_reactor/x" of "chemical_reactor/x", so search can show
     * the two as one. A few copies give more (Water, for which the small machine has no slot): those are recipes of their own.
     */
    object Copies {
        /** The small machine's recipe for each copy. */
        var originals: Map<Searchable, Searchable> = mapOf()
        var builtFor = -1L

        /** The copies in this recipe list, looked up once per list version. */
        @Synchronized fun current(version: Long, recipes: List<Searchable>): Map<Searchable, Searchable> {
            if (version == builtFor) return originals
            val copies = recipes.filter { it.recipeId?.path?.startsWith("large_") == true }
                .associateBy { it.recipeId!!.withPath(it.recipeId.path.removePrefix("large_")) }
            originals = IdentityHashMap<Searchable, Searchable>().also { found ->
                for (sr in recipes) {
                    val copy = copies[sr.recipeId ?: continue] ?: continue
                    if (copy.inputIds?.toSet() == sr.inputIds?.toSet() && copy.outputIds?.toSet() == sr.outputIds?.toSet()) { found[copy] = sr }
                }
            }
            builtFor = version
            return originals
        }
    }

    /**
     * Recipes that are one recipe repeated per material ("Crushed X Ore + Water → Purified X Ore"), so search can show them as one row.
     * Found by item name: a recipe's material is the one an output is made of and an input names too, and recipes of one machine whose
     * names match once the material is taken out are a family. Of the outputs only the first with the material is compared (byproducts differ),
     * and inputs with the material are compared as a set, since a tag's choices (the ore in every rock) come in any order.
     * An ore block counts the same in every rock, so grinding ore is one family, not one per rock.
     */
    object Families {
        const val MIN_MATERIALS = 3
        /** Every material name the game knows ("iron", "nether_quartz"). */
        @Volatile var materials: Set<String> = setOf()
        var members: Map<Searchable, Member> = mapOf()
        var builtFor = -1L
        /** materialCount: how many different materials the members cover. */
        class Family(val key: String, val title: String, val members: List<Searchable>, val materialCount: Int)
        class Member(val family: Family, val material: String)

        /** The families of this recipe list, worked out once per list version. */
        @Synchronized fun current(version: Long, recipes: List<Searchable>, materialNames: () -> Set<String>): Map<Searchable, Member> {
            if (version != builtFor) {
                materials = materialNames()
                members = build(recipes)
                builtFor = version
            }
            return members
        }

        fun build(recipes: List<Searchable>): Map<Searchable, Member> {
            val found = HashMap<String, List<String>>()
            val find = { path: String -> found.getOrPut(path) { materialsIn(path) } }
            val byKey = LinkedHashMap<String, ArrayList<Pair<Searchable, String>>>()
            for (sr in recipes) {
                val material = (if (sr.isSupported == ON) material(sr, find) else null) ?: continue
                byKey.getOrPut(key(sr, material, find)) { ArrayList() }.add(sr to material)
            }
            val out = IdentityHashMap<Searchable, Member>()
            for ((key, list) in byKey) {
                val count = list.distinctBy { it.second }.size
                if (count < MIN_MATERIALS) { continue }
                val family = Family(key, title(list[0].first, list[0].second, find), list.map { it.first }, count)
                for ((sr, material) in list) { out[sr] = Member(family, material) }
            }
            return out
        }

        /**
         * Every material name standing as whole words in an item name, longest first: "nether_quartz" then "quartz" in crushed_nether_quartz_ore, the rock and
         * the ore in red_granite_almandine_ore, nothing in platinum for "tin".
         */
        fun materialsIn(path: String): List<String> {
            val words = path.split('_')
            return (words.size downTo 1).flatMap { length -> (0..words.size - length).map { words.subList(it, it + length).joinToString("_") } }
                .filter { it in materials }
        }

        /** What an output is made of (its longest material name) that an input names too; the one most outputs are made of, then the first. */
        fun material(sr: Searchable, find: (String) -> List<String>): String? {
            val inputs = sr.inputIds?.flatMapTo(HashSet()) { find(it.path) } ?: return null
            return sr.outputIds?.mapNotNull { find(it.path).firstOrNull() }?.filter { it in inputs }?.groupingBy { it }?.eachCount()?.maxByOrNull { it.value }
                ?.key
        }

        fun key(sr: Searchable, material: String, find: (String) -> List<String>) = sr.categoryId + "|" + inputShapes(sr, material, "*", find).sorted()
            .joinToString(",") + "|" + sr.inputIds!!.filter { material !in find(it.path) }
            .joinToString(",") { it.path } + "|" + blanked(sr.outputIds!!.first { material in find(it.path) }.path, material, "*")
        /** The inputs that name the material, with [mark] in its place and an ore block's rock left out: "crushed_*_ore", "*_ore". */
        fun inputShapes(sr: Searchable, material: String, mark: String, find: (String) -> List<String>) = sr.inputIds!!.filter { material in find(it.path) }
            .map { id ->
                if (CoreSolverOres.Items.parse(id).let { it?.form == CoreSolverOres.Items.Form.ORE && it.material == material }) {
                    mark + CoreSolverOres.Items.ORE_SUFFIX
                }
                else blanked(id.path, material, mark)
            }.distinct()
        fun blanked(path: String, material: String, mark: String) = CoreSolverOres.Items.rename(path, CoreSolverOres.Items.MaterialChange(material, mark))
        /** "Crushed Ore → Purified Ore": the input with the shortest name and the first output that name the material, with the material left out. */
        fun title(sr: Searchable, material: String, find: (String) -> List<String>) = listOf(inputShapes(sr, material, "", find).minBy { it.length },
            blanked(sr.outputIds!!.first { material in find(it.path) }.path, material, "")).joinToString(" → ") { shape ->
            words(shape)
        }

        /** "crushed__ore" as "Crushed Ore"; an item named by its material alone is "Item", and raw ore "Raw Ore". */
        fun words(shape: String) = when (val text = shape.split('_').filter { it.isNotEmpty() }.joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }) {
            "" -> "Item"
            "Raw" -> "Raw Ore"
            else -> text
        }
    }

    /**
     * What a recipe does with the material it gives, told by item names like [Families], so search lists the Mixer that makes Bronze before what is cut from
     * Bronze, and what only turns Bronze back into Bronze after that.
     */
    object Makings {
        enum class Step {
            /** GregTech's recycling: parts ground or melted back into their material. */
            RECYCLES,
            /** The same material in a plainer or packed shape (an ingot ground to dust, small dusts put together), or an alloy taken apart. */
            RESHAPES,
            /** Parts, machines and all the rest. */
            OTHER,
            /** A material out of others, or out of its ore. */
            MAKES
        }
        /** materials: what it makes, as [spelled], for a search of just that name. */
        class Making(val step: Step, val materials: Set<String>)
        /** How a material looks when it was just made; `*` stands for its name. */
        val PLAIN = setOf("*", "*_dust", "*_ingot", "*_gem", "hot_*_ingot", "liquid_*", "molten_*")
        val PACKED = setOf("small_*_dust", "tiny_*_dust", "*_nugget", "*_block")
        val ORE = setOf("*_ore", "crushed_*_ore", "purified_*_ore", "refined_*_ore", "raw_*", "raw_*_block", "impure_*_dust", "pure_*_dust")
        var makings: Map<Searchable, Making> = mapOf()
        var builtFor = -1L

        /** The recipes of this list, looked at once per list version, after [Families.current] has read the material names. */
        @Synchronized fun current(version: Long, recipes: List<Searchable>): Map<Searchable, Making> {
            if (version != builtFor) {
                makings = build(recipes.filter { it.isSupported == ON })
                builtFor = version
            }
            return makings
        }

        /** Tungstensteel and Tungsten Steel are the same words. */
        fun spelled(name: String) = name.filter { it != '_' && it != ' ' }

        fun build(recipes: List<Searchable>): Map<Searchable, Making> {
            /** The material of an item and its shape; Magnetic Steel counts as Steel. */
            val found = HashMap<String, Pair<String, String>?>()
            fun look(id: ResourceLocation) = found.getOrPut(id.path) {
                val path = id.path.replace("magnetic_", "")
                Families.materialsIn(path).firstOrNull()?.let { it to Families.blanked(path, it, "*") }
            }
            val alloys = recipes.filter { it.categoryId == "mixer" }.flatMapTo(HashSet()) { sr -> sr.outputIds.orEmpty().filter { it.path.endsWith("_dust") } }
            return recipes.associateWithTo(IdentityHashMap()) { sr ->
                val inputs = sr.inputIds.orEmpty().mapNotNull(::look).groupBy({ it.first }, { it.second })
                val steps = sr.outputIds.orEmpty().map { id ->
                    val (material, shape) = look(id) ?: return@map Step.OTHER
                    val same = inputs[material].orEmpty()
                    /** Damascus Steel, which no Mixer makes, is told by its name. */
                    val apart = sr.categoryId == "centrifuge"
                        && (sr.inputIds!!.any { it in alloys } || inputs.keys.any { it != material && "_${material}_" in "_${it}_" })
                    when {
                        shape in PLAIN && (same.isEmpty() || same.any { it in ORE }) -> if (apart) Step.RESHAPES else Step.MAKES
                        same.isNotEmpty() && (shape in PACKED || shape == "*_dust" || shape in PLAIN && same.any { it in PACKED }) -> Step.RESHAPES
                        else -> Step.OTHER
                    }
                }
                if (sr.categoryId?.contains("recycling") == true) Making(Step.RECYCLES, setOf())
                /** A dust that comes out second is left over; a fluid always comes after the items, so it counts. */
                else Making(steps.firstOrNull() ?: Step.OTHER, steps.indices.filter { steps[it] == Step.MAKES }.map { it to look(sr.outputIds!![it])!! }
                    .filter { (i, made) -> i == 0 || made.second == "*" }.mapTo(HashSet()) { (_, made) -> spelled(made.first) })
            }
        }
    }

    /**
     * Recipes of one machine that make the same and differ in one thing that many of its recipes take: the Greenhouse's Fertilizer, the Cutter's Water,
     * Distilled Water or Lubricant, a blast furnace's gas. What only a few recipes take, like an ingot instead of a plate, is an ingredient, not a modifier.
     */
    object Modifiers {
        const val MIN_USES = 5
        /** One way to run a recipe: with this modifier, or as it is. */
        class Option(val recipe: Searchable, val modifier: ResourceLocation?)
        var members: Map<Searchable, List<Option>> = mapOf()
        var builtFor = -1L

        /** The options each recipe of this list is one of, worked out once per list version. Crafting has no modifiers, and its long tags take a second. */
        @Synchronized fun current(version: Long, recipes: List<Searchable>): Map<Searchable, List<Option>> {
            if (version != builtFor) {
                members = build(recipes.filter { it.isSupported == ON && it.categoryId != "crafting" })
                builtFor = version
            }
            return members
        }

        /** The recipes in rows, in the order of the list: those that are options of one together, any other alone. */
        fun rows(recipes: List<Searchable>, members: Map<Searchable, List<Option>>) = recipes.groupBy { members[it] ?: it }.values
            .map { row -> row.map { sr -> members[sr]?.first { it.recipe === sr } ?: Option(sr, null) } }

        fun build(recipes: List<Searchable>): Map<Searchable, List<Option>> {
            val byRest = LinkedHashMap<Any, ArrayList<Option>>()
            for ((made, same) in recipes.groupBy { listOf(it.categoryId, it.displayName, it.outputIds?.toSet()) }) {
                if (same.size < 2) continue
                for (sr in same) {
                    val inputs: Set<ResourceLocation?> = sr.inputIds.orEmpty().toSet()
                    for (modifier in inputs + null) {
                        val rest = inputs - modifier
                        if (rest.isNotEmpty()) { byRest.getOrPut(made to rest) { ArrayList() }.add(Option(sr, modifier)) }
                    }
                }
            }
            val shared = byRest.values.filter { it.size > 1 }
            val counts = shared.flatten().groupingBy { it.recipe.categoryId to it.modifier }.eachCount()
            fun uses(option: Option) = if (option.modifier == null) Int.MAX_VALUE else counts[option.recipe.categoryId to option.modifier]!!
            val found = IdentityHashMap<Searchable, List<Option>>()
            /**
             * The longest rows first: Bronze is two rows of four coppers, not four of two tins. Then the most used modifiers: a bolt cut from a rod or a screw
             * is grouped by its coolant.
             */
            for (options in shared.map { all -> all.filter { uses(it) >= MIN_USES } }.filter { it.size > 1 }
                .sortedWith(compareByDescending<List<Option>> { it.size }.thenByDescending { all -> all.minOf(::uses) })) {
                val free = options.filter { it.recipe !in found }
                if (free.size > 1 && free.distinctBy { it.modifier }.size == free.size) { free.forEach { found[it.recipe] = free } }
            }
            return found
        }
    }

    /** `savedName` is the name stored with the stack; [displayName] prefers the registry's. */
    class Stack(val type: Type, var id: ResourceLocation?, val savedName: String?, val amount: Double, chance: Double) {
        enum class Type { ITEM, FLUID }
        /** 0 to 1, where 1 is always. */
        var chance = 0.0
            set(value) { field = value.coerceIn(0.0, 1.0) }
        var tierChanceBoost = 0.0
        /** For what a GregTech recipe takes or makes every tick: the ticks [amount] adds up over, the recipe's own time. 0 for an amount per run. */
        var perTicks = 0.0
        /** What a tank must hold: one run's worth, or one tick's. */
        val atOnce get() = if (perTicks > 0.0) amount / perTicks else amount
        val alternatives: MutableList<ResourceLocation> = ArrayList()
        var selectedAltIndex = 0

        init {
            this.chance = chance
            id?.let { alternatives.add(it) }
        }

        val isStressUnit: Boolean get() = id?.path == "stress_units"

        fun setAlternatives(alts: List<ResourceLocation?>?) {
            alternatives.clear()
            if (alts != null) { for (r in alts) { if (r != null && !alternatives.contains(r)) alternatives.add(r) } }
            keepIdFirst()
        }

        fun addAlternative(alt: ResourceLocation?) {
            if (alt != null && !alternatives.contains(alt)) alternatives.add(alt)
            keepIdFirst()
        }

        fun keepIdFirst() { id?.let { if (!alternatives.contains(it)) alternatives.add(0, it) } }
        fun copy() = copyWith(amount)
        fun withAmount(newAmount: Double) = copyWith(max(0.0, newAmount))

        fun copyWith(newAmount: Double): Stack {
            val c = Stack(type, id, savedName, newAmount, chance)
            c.setAlternatives(alternatives)
            c.selectedAltIndex = selectedAltIndex
            c.tierChanceBoost = tierChanceBoost
            c.perTicks = perTicks
            return c
        }

        fun hasAlternatives() = alternatives.size > 1

        fun selectAlternative(targetId: ResourceLocation?): Boolean {
            val idx = if (targetId == null) -1 else alternatives.indexOf(targetId)
            if (idx < 0) return false
            id = targetId
            selectedAltIndex = idx
            return true
        }

        fun cycleAlternative(delta: Int) {
            if (alternatives.isEmpty()) return
            selectedAltIndex = Math.floorMod(selectedAltIndex + delta, alternatives.size)
            id = alternatives[selectedAltIndex]
        }

        fun matches(other: Stack?) = other != null && type == other.type && id == other.id
        fun matchesOrAlternative(other: Stack) = matches(other) || other.type == type && other.id != null && alternatives.contains(other.id)
        val displayName: String get() = (if (id == null) null else resolveRegistryDisplayName()) ?: savedName ?: ""
        /** What the slot takes, for a text: "Logs" for a whole tag, else its item or fluid. */
        val slotName: String get() = tagName ?: displayName
        /**
         * What an item slot with several choices takes, as one name: the smallest item tag that holds them all ("Logs"). Null with one choice or no such tag.
         */
        val tagName: String? get() = if (type != Type.ITEM || alternatives.size < 2) null
            else (TagNames.found[alternatives] ?: try { findTagName() } catch (e: RuntimeException) { "" }?.also { TagNames.found[alternatives.toList()] = it })?.ifEmpty { null }

        /**
         * The tag's translated name where the game has one ("tag.item.minecraft.logs"), else its id as words. Null while the game has no tags yet: the board
         * is read before they are there.
         */
        fun findTagName(): String? {
            val tags = ForgeRegistries.ITEMS.tags()?.takeIf { !it.getTag(ItemTags.LOGS).isEmpty } ?: return null
            val items = alternatives.mapNotNull { ForgeRegistries.ITEMS.getValue(it) }
            val tag = tags.getReverseTag(items[0]).orElse(null)?.tagKeys?.toList()?.filter { key -> items.all { tags.getTag(key).contains(it) } }
                ?.minByOrNull { tags.getTag(it).size() }?.location ?: return ""
            val key = "tag.item.${tag.namespace}.${tag.path.replace('/', '.')}"
            return text(key).takeIf { it != key } ?: tag.path.split('/', '_').joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
        }

        /** Most common first: Minecraft's own before GregTech's before other mods', then the shortest name: Oak Log, not Dark Oak Log or Stripped Ashen Wood. */
        object ByCommon : Comparator<ResourceLocation> {
            fun rank(id: ResourceLocation) = when (id.namespace) { "minecraft" -> 0; "gtceu" -> 1; else -> 2 }
            override fun compare(a: ResourceLocation, b: ResourceLocation) = (rank(a) - rank(b)).let { if (it != 0) it else a.path.length - b.path.length }
        }

        /** Tag names by the choices they stand for, "" for choices without a tag. */
        object TagNames { val found = ConcurrentHashMap<List<ResourceLocation>, String>() }

        /** The name from the item or fluid registry, or null when there is no usable one. */
        fun resolveRegistryDisplayName(): String? {
            try {
                val name: String
                if (type == Type.FLUID) {
                    val fluid = ForgeRegistries.FLUIDS.getValue(id)
                    if (fluid == null || fluid === Fluids.EMPTY) return null
                    name = fluid.fluidType.description.string
                    if ("empty".equals(name, ignoreCase = true)) return null
                } else {
                    val item = ForgeRegistries.ITEMS.getValue(id)
                    if (item == null || item === Items.AIR) return null
                    name = item.description.string
                }
                return if (name.isEmpty() || name.equals("air", ignoreCase = true)) null else name
            } catch (ignored: Throwable) { return null }
        }

        fun getEffectiveChance(tierDelta: Int): Double {
            if (chance >= 1.0 && tierChanceBoost >= 0.0) return 1.0
            if (tierChanceBoost == 0.0 || tierDelta <= 0) return chance
            return min(1.0, max(0.0, chance + tierDelta * tierChanceBoost))
        }

        val isFluid: Boolean get() = type == Type.FLUID
        val isItem: Boolean get() = type == Type.ITEM

        fun serializeNBT(): CompoundTag {
            val tag = CompoundTag()
            tag.putString("type", type.name)
            if (id != null) tag.putString("id", id.toString())
            if (!savedName.isNullOrEmpty()) tag.putString("name", savedName)
            tag.putDouble("amount", amount)
            if (abs(chance - 1.0) > EPS) tag.putDouble("chance", chance)
            if (abs(tierChanceBoost) > 0.00001) tag.putDouble("tierChanceBoost", tierChanceBoost)
            if (perTicks > 0.0) tag.putDouble("perTicks", perTicks)
            if (alternatives.isNotEmpty()) { tag.put("alternatives", listTag(alternatives) { StringTag.valueOf(it.toString()) }) }
            return tag
        }

        override fun equals(other: Any?) = other is Stack && type == other.type && id == other.id
        override fun hashCode() = Objects.hash(type, id)

        companion object {
            fun item(id: ResourceLocation?, name: String?, amount: Double, chance: Double = 1.0) = Stack(Type.ITEM, id, name, amount, chance)
            fun fluid(id: ResourceLocation?, name: String?, amountMilliBuckets: Double, chance: Double = 1.0) =
                Stack(Type.FLUID, id, name, amountMilliBuckets, chance)
            fun stressUnit(amount: Double) = item(id("create:stress_units"), "Stress Units", amount)

            fun deserializeNBT(tag: CompoundTag): Stack {
                val type = Type.valueOf(tag.getString("type"))
                val id = if (tag.getString("id").isEmpty()) null else id(tag.getString("id"))
                val name = if (tag.contains("name")) tag.getString("name") else (id?.path ?: "")
                val chance = if (tag.contains("chance")) tag.getDouble("chance") else 1.0
                val stack = Stack(type, id, name, tag.getDouble("amount"), chance)
                stack.tierChanceBoost = tag.getDouble("tierChanceBoost")
                stack.perTicks = tag.getDouble("perTicks")
                if (tag.contains("alternatives", Tag.TAG_LIST.toInt())) {
                    val altList = tag.getList("alternatives", Tag.TAG_STRING.toInt())
                    val alts = ArrayList<ResourceLocation>()
                    for (i in 0 until altList.size) {
                        val altId = id(altList.getString(i))
                        if (altId != null) alts.add(altId)
                    }
                    stack.setAlternatives(alts)
                }
                return stack
            }
        }
    }

    /** Recipe details pulled from a recipe viewer or a mod, before they become a node. */
    class Details {
        var durationTicks = 20.0
        var eut = 0.0
        var tier = Voltage.ULV
        var powerFlow = PowerFlow.CONSUMER
        var energyType = Energy.NONE
        var backingRecipeTemp = 0
        var circuitNumber = -1
        var extraInputs: MutableList<Stack> = ArrayList()
        var extraOutputs: MutableList<Stack> = ArrayList()
        var overrideOutputs = OFF
        var customOutputs: MutableList<Stack> = ArrayList()
    }

    /** Fingerprint of the loaded recipe set, so indexing can be skipped when nothing changed. */
    data class Fingerprint(val viewerId: String?, val recipeCount: Int, val contentHash: Long) {
        val isEmpty: Boolean get() = recipeCount <= 0 || viewerId.isNullOrEmpty()
        fun matches(other: Fingerprint?) = other != null && !isEmpty && !other.isEmpty && this == other
        companion object { val EMPTY = Fingerprint("", 0, 0L) }
    }

    /**
     * The recipe as loaded: inputs, outputs, duration and EU/t, never changed by overclocking or addons. The constructor keeps its own copies of the stacks.
     */
    class Spec(val recipeId: String?, val categoryId: ResourceLocation?, val baseDurationTicks: Double, val baseEUt: Double, baseInputs: List<Stack?>?,
        baseOutputs: List<Stack?>?) {
        val baseInputs = copyStacks(baseInputs)
        val baseOutputs = copyStacks(baseOutputs)
        fun slots(side: Side) = if (side == Side.INPUT) baseInputs else baseOutputs

        fun serializeNBT(): CompoundTag {
            val tag = CompoundTag()
            if (!recipeId.isNullOrEmpty()) tag.putString("recipeId", recipeId)
            if (categoryId != null) tag.putString("categoryId", categoryId.toString())
            tag.putDouble("duration", baseDurationTicks)
            tag.putDouble("eut", baseEUt)
            tag.put("baseInputs", listTag(baseInputs) { it.serializeNBT() })
            tag.put("baseOutputs", listTag(baseOutputs) { it.serializeNBT() })
            return tag
        }

        companion object {
            fun copyStacks(stacks: List<Stack?>?): List<Stack> =
                stacks?.filterNotNull()?.map { it.copy() }?.let { Collections.unmodifiableList(it) } ?: listOf()

            fun readStacks(tag: CompoundTag, key: String): List<Stack> {
                val list = tag.getList(key, Tag.TAG_COMPOUND.toInt())
                val out = ArrayList<Stack>(list.size)
                for (i in 0 until list.size) out.add(Stack.deserializeNBT(list.getCompound(i)))
                return out
            }

            fun deserializeNBT(tag: CompoundTag): Spec? {
                if (tag.isEmpty) return null
                return Spec(if (tag.contains("recipeId")) tag.getString("recipeId") else null,
                    if (tag.contains("categoryId")) id(tag.getString("categoryId")) else null, tag.getDouble("duration"), tag.getDouble("eut"),
                    readStacks(tag, "baseInputs"), readStacks(tag, "baseOutputs"))
            }
        }
    }

    /** Builds the linked cards for a multi-step (layered) recipe. */
    object CompoundBuilder {
        data class LayerSpec(val layerName: String?, val machineIcon: ResourceLocation?, val durationTicks: Double, val eut: Double, val inputs: List<Stack>?,
            val outputs: List<Stack>?) {
            constructor(layerName: String?, durationTicks: Double, eut: Double, inputs: List<Stack>?,
                outputs: List<Stack>?) : this(layerName, null, durationTicks, eut, inputs, outputs)
        }

        const val LAYER_SPACING_X = CoreModelNode.DEFAULT_CARD_WIDTH + CoreLayout.COLUMN_GAP
        val ROMAN = arrayOf("I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI", "XII", "XIII", "XIV", "XV", "XVI")

        fun build(baseMachineName: String, machineIcon: ResourceLocation?, baseDurationTicks: Double, baseEUt: Double, recipeTier: Voltage,
            layers: List<LayerSpec>?, startX: Double, startY: Double): List<CoreModelNode> {
            if (layers.isNullOrEmpty()) return listOf()
            val groupId = UUID.randomUUID().toString()
            val totalLayers = layers.size
            val createdNodes = ArrayList<CoreModelNode>()
            var masterId: String? = null
            for (i in 0 until totalLayers) {
                val spec = layers[i]
                val node = CoreModelNode.create(spec.machineIcon ?: machineIcon, baseMachineName + " (Layer " + formatRoman(i + 1) + ")",
                    if (spec.durationTicks > 0.0) spec.durationTicks else baseDurationTicks, if (spec.eut > 0.0) spec.eut else baseEUt, recipeTier)
                if (i == 0) masterId = node.id
                node.setCompoundMetadata(groupId, i, totalLayers, masterId)
                node.setPos(startX + i * LAYER_SPACING_X, startY)
                spec.inputs?.forEach { node.addInput(it.copy()) }
                spec.outputs?.forEach { node.addOutput(it.copy()) }
                createdNodes.add(node)
            }
            return createdNodes
        }

        fun formatRoman(num: Int) = if (num >= 1 && num <= ROMAN.size) ROMAN[num - 1] else num.toString()
    }
}
