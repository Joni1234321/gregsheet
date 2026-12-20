package com.gtceu.calcboard.core
import com.gtceu.calcboard.core.CoreModelBox.BoxKind
import com.gtceu.calcboard.core.CoreModelTypes.PowerFlow
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.listTag
import java.util.Collections
import java.util.Objects
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import net.minecraft.nbt.*
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.Items
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.registries.ForgeRegistries
object CoreModelRecipe {
    /** An indexed recipe for search and filtering. */
    @JvmRecord data class Searchable(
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
        constructor(recipe: Any?, recipeId: ResourceLocation?, displayName: String, modId: String?, categoryId: String?, categoryName: String, inputIndex: String?, outputIndex: String?, inputIds: Array<ResourceLocation>?, outputIds: Array<ResourceLocation>?, inputNames: Array<String>?, outputNames: Array<String>?, isSupported: Toggle) : this(recipe, recipeId, displayName, modId, categoryId, categoryName, inputIndex, outputIndex, inputIds, outputIds, inputNames, outputNames, isSupported, "")
        constructor(recipe: Any?, recipeId: ResourceLocation?, displayName: String, modId: String?, categoryId: String?, categoryName: String, inputIndex: String?, outputIndex: String?, inputIds: Array<ResourceLocation>?, outputIds: Array<ResourceLocation>?, inputNames: Array<String>?, outputNames: Array<String>?, isSupported: Toggle, workstationIndex: String?) : this(recipe, recipeId, displayName, modId, categoryId, categoryName, inputIndex, outputIndex, inputIds, outputIds, inputNames, outputNames, isSupported, workstationIndex, displayName.lowercase(), categoryName.lowercase())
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

    class Stack(@JvmField val type: Type, @JvmField var id: ResourceLocation?, @JvmField val displayName: String?, @JvmField val amount: Double, chance: Double) {
        enum class Type { ITEM, FLUID }
        @JvmField var chance = 0.0 // 0.0 ~ 1.0 (1.0 = 100%)
        @JvmField var tierChanceBoost = 0.0
        @JvmField val alternatives: MutableList<ResourceLocation> = ArrayList()
        var selectedAltIndex = 0

        init {
            setChance(chance)
            id?.let { alternatives.add(it) }
        }

        val isStressUnit: Boolean get() = id?.path == "stress_units"

        fun setAlternatives(alts: List<ResourceLocation?>?) {
            alternatives.clear()
            if (alts != null) {
                for (r in alts) { if (r != null && !alternatives.contains(r)) alternatives.add(r) }
            }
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
            val c = Stack(type, id, displayName, newAmount, chance)
            c.setAlternatives(alternatives)
            c.selectedAltIndex = selectedAltIndex
            c.tierChanceBoost = tierChanceBoost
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
        fun matchesOrAlternative(other: Stack?) = matches(other) || other != null && other.type == type && other.id != null && alternatives.contains(other.id)
        fun getDisplayName(): String = (if (id == null) null else resolveRegistryDisplayName()) ?: displayName ?: ""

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

        fun setChance(chance: Double) { this.chance = chance.coerceIn(0.0, 1.0) }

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
            if (!displayName.isNullOrEmpty()) tag.putString("name", displayName)
            tag.putDouble("amount", amount)
            if (abs(chance - 1.0) > EPS) tag.putDouble("chance", chance)
            if (abs(tierChanceBoost) > 0.00001) tag.putDouble("tierChanceBoost", tierChanceBoost)
            if (alternatives.isNotEmpty()) { tag.put("alternatives", listTag(alternatives) { StringTag.valueOf(it.toString()) }) }
            return tag
        }

        override fun equals(other: Any?) = other is Stack && type == other.type && id == other.id
        override fun hashCode() = Objects.hash(type, id)

        companion object {
            @JvmStatic @JvmOverloads fun item(id: ResourceLocation?, displayName: String?, amount: Double, chance: Double = 1.0) = Stack(Type.ITEM, id, displayName, amount, chance)
            @JvmStatic @JvmOverloads fun fluid(id: ResourceLocation?, displayName: String?, amountMilliBuckets: Double, chance: Double = 1.0) = Stack(Type.FLUID, id, displayName, amountMilliBuckets, chance)
            @JvmStatic fun stressUnit(amount: Double) = item(CoreUtil.id("create:stress_units"), "Stress Units", amount)

            @JvmStatic fun deserializeNBT(tag: CompoundTag): Stack {
                val type = Type.valueOf(tag.getString("type"))
                val id = if (tag.getString("id").isEmpty()) null else CoreUtil.id(tag.getString("id"))
                val name = if (tag.contains("name")) tag.getString("name") else (id?.path ?: "")
                val chance = if (tag.contains("chance")) tag.getDouble("chance") else 1.0
                val stack = Stack(type, id, name, tag.getDouble("amount"), chance)
                stack.tierChanceBoost = tag.getDouble("tierChanceBoost")
                if (tag.contains("alternatives", Tag.TAG_LIST.toInt())) {
                    val altList = tag.getList("alternatives", Tag.TAG_STRING.toInt())
                    val alts = ArrayList<ResourceLocation>()
                    for (i in 0 until altList.size) {
                        val altId = CoreUtil.id(altList.getString(i))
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
        @JvmField var durationTicks = 20.0
        @JvmField var eut = 0.0
        @JvmField var tier = CoreModelTypes.Voltage.ULV
        @JvmField var powerFlow = PowerFlow.CONSUMER
        @JvmField var energyType = CoreModelTypes.Energy.NONE
        @JvmField var backingRecipeTemp = 0
        @JvmField var circuitNumber = -1
        @JvmField var extraInputs: MutableList<Stack> = ArrayList()
        @JvmField var extraOutputs: MutableList<Stack> = ArrayList()
        @JvmField var overrideOutputs = Toggle.OFF
        @JvmField var customOutputs: MutableList<Stack> = ArrayList()

        fun copy(): Details {
            val copy = Details()
            copy.durationTicks = durationTicks
            copy.eut = eut
            copy.tier = tier
            copy.powerFlow = powerFlow
            copy.energyType = energyType
            copy.backingRecipeTemp = backingRecipeTemp
            copy.circuitNumber = circuitNumber
            copy.extraInputs = ArrayList(extraInputs)
            copy.extraOutputs = ArrayList(extraOutputs)
            copy.overrideOutputs = overrideOutputs
            copy.customOutputs = ArrayList(customOutputs)
            return copy
        }
    }

    /** Fingerprint of the loaded recipe set, so indexing can be skipped when nothing changed. */
    @JvmRecord data class Fingerprint(val viewerId: String?, val recipeCount: Int, val contentHash: Long) {
        val isEmpty: Boolean get() = recipeCount <= 0 || viewerId.isNullOrEmpty()
        fun matches(other: Fingerprint?) = other != null && !isEmpty && !other.isEmpty && this == other
        companion object { @JvmField val EMPTY = Fingerprint("", 0, 0L) }
    }

    /** The recipe as loaded: inputs, outputs, duration and EU/t, never changed by overclocking or addons. A plain class, not a record, so the constructor can copy the stacks; it keeps the record's accessors. */
    class Spec(@get:JvmName("recipeId") val recipeId: String?, @get:JvmName("categoryId") val categoryId: ResourceLocation?, @get:JvmName("baseDurationTicks") val baseDurationTicks: Double, @get:JvmName("baseEUt") val baseEUt: Double, baseInputs: List<Stack?>?, baseOutputs: List<Stack?>?) {
        @get:JvmName("baseInputs") val baseInputs = copyStacks(baseInputs)
        @get:JvmName("baseOutputs") val baseOutputs = copyStacks(baseOutputs)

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
            fun copyStacks(stacks: List<Stack?>?): List<Stack> = stacks?.filterNotNull()?.map { it.copy() }?.let { Collections.unmodifiableList(it) } ?: listOf()
            @JvmStatic fun of(recipeId: String?, categoryId: ResourceLocation?, durationTicks: Double, eut: Double, inputs: List<Stack?>?, outputs: List<Stack?>?) = Spec(recipeId, categoryId, durationTicks, eut, inputs, outputs)

            fun readStacks(tag: CompoundTag, key: String): List<Stack> {
                val list = tag.getList(key, Tag.TAG_COMPOUND.toInt())
                val out = ArrayList<Stack>(list.size)
                for (i in 0 until list.size) out.add(Stack.deserializeNBT(list.getCompound(i)))
                return out
            }

            @JvmStatic fun deserializeNBT(tag: CompoundTag?): Spec? {
                if (tag == null || tag.isEmpty) return null
                return Spec(if (tag.contains("recipeId")) tag.getString("recipeId") else null, if (tag.contains("categoryId")) CoreUtil.id(tag.getString("categoryId")) else null, tag.getDouble("duration"), tag.getDouble("eut"), readStacks(tag, "baseInputs"), readStacks(tag, "baseOutputs"))
            }
        }
    }

    /** Builds the linked cards and Box for a multi-step (layered) recipe. */
    object CompoundBuilder {
        @JvmRecord data class LayerSpec(val layerName: String?, val machineIcon: ResourceLocation?, val durationTicks: Double, val eut: Double, val inputs: List<Stack>?, val outputs: List<Stack>?) {
            constructor(layerName: String?, durationTicks: Double, eut: Double, inputs: List<Stack>?, outputs: List<Stack>?) : this(layerName, null, durationTicks, eut, inputs, outputs)
        }

        @JvmRecord data class CompoundCluster(
                val nodes: List<CoreModelNode>,
                val box: CoreModelBox?,
                val internalEdges: List<CoreModelGraph.ConnectionEdge>
        )
        const val LAYER_SPACING_X = 285.0
        val ROMAN = arrayOf("I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI", "XII", "XIII", "XIV", "XV", "XVI")

        @JvmStatic fun build(baseMachineName: String, machineIcon: ResourceLocation?, baseDurationTicks: Double, baseEUt: Double, recipeTier: CoreModelTypes.Voltage, layers: List<LayerSpec>?, startX: Double, startY: Double): CompoundCluster {
            if (layers.isNullOrEmpty()) return CompoundCluster(listOf(), null, listOf())
            val groupId = UUID.randomUUID().toString()
            val totalLayers = layers.size
            val createdNodes = ArrayList<CoreModelNode>()
            var masterId: String? = null
            for (i in 0 until totalLayers) {
                val spec = layers[i]
                val node = CoreModelNode.create(spec.machineIcon ?: machineIcon, baseMachineName + " (Layer " + formatRoman(i + 1) + ")", if (spec.durationTicks > 0.0) spec.durationTicks else baseDurationTicks, if (spec.eut > 0.0) spec.eut else baseEUt, recipeTier)
                if (i == 0) masterId = node.id
                node.setCompoundMetadata(groupId, i, totalLayers, masterId)
                node.setPos(startX + i * LAYER_SPACING_X, startY)
                spec.inputs?.forEach { node.addInput(it.copy()) }
                spec.outputs?.forEach { node.addOutput(it.copy()) }
                createdNodes.add(node)
            }
            val box = CoreModelBox.createFromNodes("▦ " + baseMachineName + " (" + totalLayers + "-Layer)", createdNodes, CoreModelBox.COLOR_PURPLE)
            box.boxKind = BoxKind.COMPOUND
            box.setCompoundGroupId(groupId)
            return CompoundCluster(createdNodes, box, ArrayList())
        }

        @JvmStatic fun formatRoman(num: Int) = if (num >= 1 && num <= ROMAN.size) ROMAN[num - 1] else num.toString()
    }
}
