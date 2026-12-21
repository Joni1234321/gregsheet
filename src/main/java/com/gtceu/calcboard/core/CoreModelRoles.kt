package com.gtceu.calcboard.core
import com.gtceu.calcboard.core.CoreModelTypes.RateBasis
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.PowerFlow
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.Numbers.TICKS_PER_SECOND
import com.gtceu.calcboard.core.CoreUtil.addUnique
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.listTag
import com.gtceu.calcboard.core.CoreUtil.readEnum
import com.gtceu.calcboard.core.CoreUtil.toggle
import java.util.Collections
import java.util.IdentityHashMap
import net.minecraft.nbt.*
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
object CoreModelRoles {
    /** The behaviour a [CoreModelNode] takes on: machine, module or junction. */
    interface Role {
        val roleType: Type
        fun attach(owner: CoreModelNode)
        fun detach()
        fun markDirty()
        fun isOperational(graph: CoreModelGraph?): Boolean
        val singleMachinePower: Double
        val totalPower: Double
        val effectiveDurationSeconds: Double
        val cyclesPerSecond: Double
        val defaultCardWidth: Int
        val defaultCardHeight: Int
        val isFixedSize: Boolean
        fun serializeRoleNBT(tag: CompoundTag, visitedGraphs: MutableSet<CoreModelGraph>, depth: Int)
        fun deserializeRoleNBT(tag: CompoundTag)
        fun captureSnapshot(graph: CoreModelGraph): CalcSnapshot
        fun copy(visitedGraphs: MutableSet<CoreModelGraph>, depth: Int): Role
    }

    /** Owner handling plus the defaults of a small fixed-size card that does no work (junctions). */
    abstract class Base : Role {
        var owner: CoreModelNode? = null
        override fun attach(owner: CoreModelNode) { this.owner = owner }
        override fun detach() { owner = null }
        override fun markDirty() {}
        override fun isOperational(graph: CoreModelGraph?) = true
        override val singleMachinePower get() = 0.0
        override val totalPower get() = 0.0
        override val effectiveDurationSeconds get() = 1.0
        override val cyclesPerSecond get() = 1.0
        override val defaultCardWidth get() = 32
        override val defaultCardHeight get() = 32
        override val isFixedSize get() = true
        fun inRates(owner: CoreModelNode): Map<Int, Double> = java.util.Map.copyOf(owner.inputs.indices.associateWith { owner.getInputSlotRate(it, RateBasis.EFFECTIVE) })
        fun outRates(owner: CoreModelNode): Map<Int, Double> = java.util.Map.copyOf(owner.outputs.indices.associateWith { owner.getOutputSlotRate(it, RateBasis.EFFECTIVE) })

        /** Snapshot of a working card (machine or module); the caller computes the numbers in its own order. */
        fun workingSnapshot(graph: CoreModelGraph, op: Toggle, nomCps: Double, efficiency: Double, singlePower: Double, totPower: Double, durSec: Double, totPar: Int, et: CoreModelTypes.Energy?): CalcSnapshot {
            val owner = owner!!
            val effCps = if (op == Toggle.ON) nomCps * efficiency else 0.0
            return CalcSnapshot(owner.id, roleType, nomCps, effCps, singlePower, totPower, totPower * efficiency, durSec, totPar, et, op, toggle(effCps < nomCps * 0.999 && op == Toggle.ON), java.util.List.copyOf(owner.getOperationalWarnings(graph)), inRates(owner), outRates(owner), java.util.Map.copyOf(owner.inputs.indices.associateWith { owner.getEffectiveInputChance(it) }), java.util.Map.copyOf(owner.outputs.indices.associateWith { owner.getEffectiveOutputChance(it) }))
        }
    }

    /** A junction: splits, buffers or voids flow, and can take or give fixed external rates. */
    class Junction : Base() {
        var supplyMode = CoreModelTypes.Supply.NONE
            set(value) {
                field = value
                if (value != CoreModelTypes.Supply.LINKED_JUNCTION) allocatedInputRate = 0.0
            }

        /** The rate typed in; [currentSupplyRate] is what comes in now. */
        var externalSupplyRate = 0.0
            set(value) { field = Math.max(0.0, value) }

        var externalDrainRate = 0.0
            set(value) { field = Math.max(0.0, value) }

        // Kept here until attached; afterwards the owner's properties are the source of truth.
        var buffering = Toggle.OFF
        var storedBufferSize = 0.0
        var storedSplitMode = CoreModelTypes.SplitMode.PROPORTIONAL
        var boundIngredient: CoreModelRecipe.Stack? = null
        val exportTargets = ArrayList<CoreModelTypes.Ports.CrossPageTarget>()

        var linkedSourcePageId = ""
            set(value) { field = value.trim() }

        var linkedSourceNodeId = ""
            set(value) { field = value.trim() }

        var allocatedInputRate = 0.0
            set(value) { field = Math.max(0.0, value) }

        var allocatedExportRate = 0.0
            set(value) { field = Math.max(0.0, value) }

        override val roleType get() = Type.JUNCTION
        /** A source or sink with an item is one slot tile ([CoreModelNode.isSupplyTile]); other junctions are 32 square. */
        override val defaultCardWidth get() = if (owner?.isSupplyTile() == true) CoreModelNode.SUPPLY_TILE_W else 32
        override val defaultCardHeight get() = if (owner?.isSupplyTile() == true) CoreModelNode.SUPPLY_TILE_H else 32

        override fun attach(owner: CoreModelNode) {
            this.owner = owner
            if (buffering == Toggle.ON) {
                owner.properties.set(CoreModelProps.JUNCTION_IS_BUFFER, true)
                owner.properties.set(CoreModelProps.JUNCTION_BUFFER_SIZE, storedBufferSize)
            }
            if (storedSplitMode != CoreModelTypes.SplitMode.PROPORTIONAL) { owner.properties.set(CoreModelProps.JUNCTION_SPLIT_MODE, storedSplitMode) }
            if (boundIngredient != null) { CoreModelNodeLogic.Junction.bindJunctionIngredient(owner, boundIngredient!!) }
            else { owner.junctionIngredient?.let { boundIngredient = it.copy() } }
        }

        val isExternalSupply get() = supplyMode.external == Toggle.ON
        val isInfiniteSupply get() = supplyMode == CoreModelTypes.Supply.INFINITE
        val isVoidSink get() = supplyMode == CoreModelTypes.Supply.VOID_SINK
        val isFixedDrain get() = supplyMode == CoreModelTypes.Supply.FIXED_DRAIN
        val isLinkedJunction get() = supplyMode == CoreModelTypes.Supply.LINKED_JUNCTION
        val currentSupplyRate get() = if (supplyMode == CoreModelTypes.Supply.LINKED_JUNCTION) allocatedInputRate else externalSupplyRate

        fun setLinkedSource(pageId: String?, nodeId: String?) {
            linkedSourcePageId = pageId ?: ""
            linkedSourceNodeId = nodeId ?: ""
        }

        fun replaceExportTargets(targets: List<CoreModelTypes.Ports.CrossPageTarget>) {
            exportTargets.clear()
            targets.forEach { addExportTarget(it) }
        }

        fun addExportTarget(target: CoreModelTypes.Ports.CrossPageTarget) {
            exportTargets.removeIf { it.targetPageId == target.targetPageId }
            exportTargets.add(target)
        }

        val isBuffer: Boolean get() = owner?.properties?.get(CoreModelProps.JUNCTION_IS_BUFFER) ?: (buffering == Toggle.ON)

        fun setBuffer(buffer: Toggle) {
            buffering = buffer
            owner?.properties?.set(CoreModelProps.JUNCTION_IS_BUFFER, buffer == Toggle.ON)
        }

        var bufferSize: Double
            get() = owner?.properties?.get(CoreModelProps.JUNCTION_BUFFER_SIZE) ?: storedBufferSize
            set(size) {
                storedBufferSize = Math.max(0.0, size)
                owner?.properties?.set(CoreModelProps.JUNCTION_BUFFER_SIZE, storedBufferSize)
            }

        var splitMode: CoreModelTypes.SplitMode
            get() = owner?.properties?.get(CoreModelProps.JUNCTION_SPLIT_MODE) ?: storedSplitMode
            set(mode) {
                storedSplitMode = mode
                owner?.properties?.set(CoreModelProps.JUNCTION_SPLIT_MODE, mode)
            }

        fun bindIngredient(stack: CoreModelRecipe.Stack?) {
            boundIngredient = stack?.copy()
            owner?.let { CoreModelNodeLogic.Junction.bindJunctionIngredient(it, stack) }
        }

        fun unbindIngredient() {
            boundIngredient = null
            owner?.let { CoreModelNodeLogic.Junction.unbindJunctionIngredient(it) }
        }

        fun getChargeDuration(graph: CoreModelGraph) = owner?.let { CoreModelNodeLogic.Junction.getJunctionChargeDuration(it, graph) } ?: 0.0

        override fun serializeRoleNBT(tag: CompoundTag, visitedGraphs: MutableSet<CoreModelGraph>, depth: Int) {
            tag.putBoolean("isReroute", true)
            if (supplyMode != CoreModelTypes.Supply.NONE) tag.putString("supplyMode", supplyMode.name)
            if (externalSupplyRate > 0.0) tag.putDouble("externalSupplyRate", externalSupplyRate)
            if (externalDrainRate > 0.0) tag.putDouble("externalDrainRate", externalDrainRate)
            if (buffering == Toggle.ON) tag.putBoolean("isBuffer", true)
            if (storedBufferSize > 0.0) tag.putDouble("bufferSize", storedBufferSize)
            if (storedSplitMode != CoreModelTypes.SplitMode.PROPORTIONAL) tag.putString("splitMode", storedSplitMode.name)
            boundIngredient?.let { tag.put("boundIngredient", it.serializeNBT()) }
            if (!linkedSourcePageId.isBlank()) tag.putString("linkedSourcePage", linkedSourcePageId)
            if (!linkedSourceNodeId.isBlank()) tag.putString("linkedSourceNode", linkedSourceNodeId)
            if (!exportTargets.isEmpty()) {
                tag.put("exportTargets", listTag(exportTargets) { t ->
                    CompoundTag().apply {
                        putString("pageId", t.targetPageId)
                        putInt("priority", t.priority)
                        putDouble("limit", t.fixedLimit)
                    }
                })
            }
        }

        override fun deserializeRoleNBT(tag: CompoundTag) {
            supplyMode = readEnum(tag, "supplyMode", CoreModelTypes.Supply::class.java, supplyMode)
            if (tag.contains("externalSupplyRate")) externalSupplyRate = tag.getDouble("externalSupplyRate")
            if (tag.contains("externalDrainRate")) externalDrainRate = tag.getDouble("externalDrainRate")
            if (tag.contains("isBuffer")) buffering = toggle(tag.getBoolean("isBuffer"))
            if (tag.contains("bufferSize")) storedBufferSize = tag.getDouble("bufferSize")
            storedSplitMode = readEnum(tag, "splitMode", CoreModelTypes.SplitMode::class.java, storedSplitMode)
            if (tag.contains("boundIngredient")) boundIngredient = CoreModelRecipe.Stack.deserializeNBT(tag.getCompound("boundIngredient"))
            if (tag.contains("linkedSourcePage")) linkedSourcePageId = tag.getString("linkedSourcePage")
            if (tag.contains("linkedSourceNode")) linkedSourceNodeId = tag.getString("linkedSourceNode")
            if (tag.contains("exportTargets", Tag.TAG_LIST.toInt())) {
                exportTargets.clear()
                for (t in tag.getList("exportTargets", Tag.TAG_COMPOUND.toInt())) {
                    t as CompoundTag
                    if (!t.getString("pageId").isBlank()) { exportTargets.add(CoreModelTypes.Ports.CrossPageTarget(t.getString("pageId"), t.getInt("priority"), t.getDouble("limit"))) }
                }
            }
        }

        override fun captureSnapshot(graph: CoreModelGraph) = owner?.let { CalcSnapshot(it.id, roleType, 1.0, 1.0, 0.0, 0.0, 0.0, 1.0, 1, CoreModelTypes.Energy.NONE, Toggle.ON, Toggle.OFF, listOf(), inRates(it), outRates(it), mapOf(), mapOf()) } ?: CalcSnapshot.EMPTY

        override fun copy(visitedGraphs: MutableSet<CoreModelGraph>, depth: Int): Junction {
            val cp = Junction()
            cp.supplyMode = supplyMode
            cp.externalSupplyRate = externalSupplyRate
            cp.externalDrainRate = externalDrainRate
            cp.buffering = toggle(isBuffer)
            cp.storedBufferSize = bufferSize
            cp.storedSplitMode = splitMode
            cp.boundIngredient = boundIngredient?.copy()
            cp.linkedSourcePageId = linkedSourcePageId
            cp.linkedSourceNodeId = linkedSourceNodeId
            cp.allocatedInputRate = allocatedInputRate
            cp.allocatedExportRate = allocatedExportRate
            cp.exportTargets.addAll(exportTargets)
            return cp
        }
    }

    /** A singleblock or multiblock machine: tier, overclock, parallels, addons and machine count. */
    class Machine(baseDurationTicks: Double, baseEUt: Double, recipeTier: CoreModelTypes.Voltage?) : Base() {
        var machineIcon: ResourceLocation? = null
            set(value) {
                if (field == value) return
                cachedModAdapter = null
                val oldIcon = field
                field = value
                owner?.let { CoreMods.getAdapterForNode(it).onMachineIconChanged(it, oldIcon, value) }
                markDirty()
            }

        var recipeCategoryId: ResourceLocation? = null
            set(value) {
                if (field == value) return
                field = value
                storedWorkstations.clear()
                markDirty()
            }

        /** Filled from the recipe category the first time [availableWorkstations] is asked. */
        val storedWorkstations = ArrayList<ResourceLocation>()

        var baseDurationTicks = Math.max(0.0, baseDurationTicks)
            set(value) { field = Math.max(0.0, value); markDirty() }

        var baseEUt = Math.abs(baseEUt)
            set(value) { field = Math.abs(value); markDirty() }

        var recipeTier: CoreModelTypes.Voltage = recipeTier ?: CoreModelTypes.Voltage.getTierForVoltage(baseEUt.toLong())
            set(value) { field = value; markDirty() }

        var targetTier: CoreModelTypes.Voltage? = this.recipeTier
            set(value) {
                val owner = owner
                if (owner != null) {
                    field = CoreMods.getAdapterForNode(owner).sanitizeTargetTier(owner, value)
                    if (build != Build.MULTIBLOCK && !owner.isLargeTurbine && !owner.steamMode.isSteam && !CoreCatalogMultiblocks.isMultiblock(machineIcon)) { owner.getWorkstationForTier(field)?.let { machineIcon = it } }
                    if (owner.isTurbine) owner.autoCalculateTurbineParallel()
                }
                else { field = value }
                markDirty()
            }

        var machineCount = 1.0
            set(value) { field = Math.max(0.01, value); markDirty() }

        var parallel = 1
            set(value) { field = Math.max(1, value); markDirty() }

        var customParallel = 0
            set(value) { field = Math.max(0, value); markDirty() }

        var overclockMode = CoreModelTypes.Overclock.STANDARD
            set(value) { field = value; markDirty() }

        /** The tier picked for its power when that is below its own ([CoreModelNode.powerTier]). */
        var powerLimit: CoreModelTypes.Voltage? = null
        var powerFlow = PowerFlow.CONSUMER

        var efficiency = 1.0
            set(value) { field = value.coerceIn(0.0, 1.0) }

        /** Set by a recipe or a mod; null goes by the mod adapter ([energyType]). */
        var energyTypeOverride: CoreModelTypes.Energy? = null
            set(value) { field = value; markDirty() }

        var build = Build.SINGLEBLOCK
        val addons: MutableList<CoreCatalogAddon> = ArrayList()
        @Transient var cachedOverclockResult: CoreModelTypes.Overclock.OverclockResult? = null
        @Transient var cachedModAdapter: CoreMods.Adapter? = null
        @Transient var cachedTotalParallel = -1
        @Transient var cachedNominalCps = -1.0
        @Transient var cachedSingleMachinePower = -1.0
        @Transient var cachedOperational: Boolean? = null
        @Transient var cachedOperationalGraph: CoreModelGraph? = null
        constructor() : this(20.0, 0.0, CoreModelTypes.Voltage.ULV)
        override val roleType get() = Type.MACHINE

        override fun attach(owner: CoreModelNode) {
            this.owner = owner
            markDirty()
        }

        override fun detach() {
            owner = null
            markDirty()
        }

        override fun markDirty() {
            cachedOverclockResult = null
            cachedTotalParallel = -1
            cachedNominalCps = -1.0
            cachedSingleMachinePower = -1.0
            cachedModAdapter = null
            cachedOperational = null
            cachedOperationalGraph = null
        }

        override val defaultCardWidth get() = CoreModelNode.DEFAULT_CARD_WIDTH
        override val defaultCardHeight get() = 0
        override val isFixedSize get() = false

        /** The machines the recipe category's capability lists, or none without a category. */
        fun capabilityWorkstations(): List<ResourceLocation> = CoreCatalogCapabilities.getCapability(recipeCategoryId).availableWorkstations

        val availableWorkstations: MutableList<ResourceLocation> get() {
            if (storedWorkstations.isEmpty()) { for (ws in capabilityWorkstations()) addUnique(storedWorkstations, ws) }
            return storedWorkstations
        }

        fun replaceWorkstations(workstations: List<ResourceLocation>) {
            storedWorkstations.clear()
            storedWorkstations.addAll(workstations)
        }

        val isGenerator get() = powerFlow == PowerFlow.GENERATOR && !CoreCatalogMultiblocks.isCoilMultiblock(machineIcon) && !CoreCatalogMultiblocks.isCoilRecipeCategory(recipeCategoryId)
        fun setGenerator(powerFlow: PowerFlow) { this.powerFlow = powerFlow; markDirty() }
        val energyType: CoreModelTypes.Energy get() = energyTypeOverride ?: owner.let { if (it != null) CoreMods.getAdapterForNode(it).getEnergyType(it) else CoreModelTypes.Energy.ELECTRIC_EU }

        fun setMultiblock(build: Build) {
            if (this.build == build) return
            this.build = build
            owner?.let { CoreModelNodeLogic.Multiblock.configureMultiblock(it, build) }
            markDirty()
        }

        fun addAddon(addon: CoreCatalogAddon) {
            val owner = owner
            if (owner != null) { CoreModelNodeLogic.Addons.addAddon(owner, addon) }
            else { addons.add(addon) }
            markDirty()
        }

        fun removeSingleAddon(addonId: String) {
            val owner = owner
            if (owner != null) { CoreModelNodeLogic.Addons.removeSingleAddon(owner, addons, addonId) }
            else { removeOneAddon(addonId) }
            markDirty()
        }

        fun removeAddon(addonId: String) {
            addons.removeIf { it.id == addonId }
            markDirty()
        }

        fun removeOneAddon(addonId: String): Boolean {
            val removed = CoreModelNodeLogic.Addons.removeOneAddon(addons, addonId)
            if (removed) markDirty()
            return removed
        }

        fun clearAddons() { addons.clear(); markDirty() }
        val combinedDurationMultiplier get() = CoreModelNodeLogic.Addons.getCombinedDurationMultiplier(addons)
        val combinedEutMultiplier get() = CoreModelNodeLogic.Addons.getCombinedEutMultiplier(addons)
        val combinedParallelMultiplier get() = CoreModelNodeLogic.Addons.getCombinedParallelMultiplier(addons)
        fun hasPowerConstantAddon() = CoreModelNodeLogic.Addons.hasPowerConstantAddon(addons)

        override fun isOperational(graph: CoreModelGraph?): Boolean {
            val owner = owner ?: return true
            if (cachedOperational == false) return false
            if (cachedOperational == true && (graph == null || cachedOperationalGraph === graph)) return true
            if (!owner.hasValidReflector()) {
                cachedOperational = false
                cachedOperationalGraph = null
                return false
            }
            val op = CoreMods.getAdapterForNode(owner).validateNode(owner, graph, ArrayList())
            if (graph != null || !op) {
                cachedOperational = op
                cachedOperationalGraph = graph
            }
            return op
        }

        override val singleMachinePower: Double get() {
            val owner = owner ?: return 0.0
            if (cachedSingleMachinePower < 0.0) cachedSingleMachinePower = CoreModelNodeLogic.Performance.computeSingleMachinePower(owner)
            return cachedSingleMachinePower
        }

        override val totalPower get() = owner?.let { CoreModelNodeLogic.Performance.computeTotalEUt(it) } ?: 0.0
        val overclockResult: CoreModelTypes.Overclock.OverclockResult get() = cachedOverclockResult ?: owner.let { if (it != null) CoreModelNodeLogic.Performance.computeOverclockResult(it) else CoreModelTypes.Overclock.OverclockResult(baseDurationTicks, baseEUt, 1.0, 0) }.also { cachedOverclockResult = it }
        override val effectiveDurationSeconds get() = overclockResult.durationTicks / TICKS_PER_SECOND

        val totalParallel: Int get() {
            val owner = owner
            if (customParallel > 0 && owner != null && owner.isMultiblock && (customParallel <= 1 || CoreModelNodeLogic.Addons.getCombinedParallelMultiplier(owner.addons) > 1)) { customParallel = 0 }
            if (customParallel > 0) return customParallel
            if (cachedTotalParallel < 1 && owner != null) cachedTotalParallel = CoreModelNodeLogic.Performance.computeTotalParallel(owner)
            return if (cachedTotalParallel > 0) cachedTotalParallel else 1
        }

        val nominalCyclesPerSecond: Double get() {
            val owner = owner ?: return 0.0
            if (cachedNominalCps < 0.0) cachedNominalCps = CoreModelNodeLogic.Performance.computeNominalCps(owner)
            return cachedNominalCps
        }

        override val cyclesPerSecond get() = if (isOperational(null)) nominalCyclesPerSecond else 0.0

        override fun serializeRoleNBT(tag: CompoundTag, visitedGraphs: MutableSet<CoreModelGraph>, depth: Int) {
            machineIcon?.let { tag.putString("icon", it.toString()) }
            if (baseDurationTicks != 0.0) tag.putDouble("baseDuration", baseDurationTicks)
            if (baseEUt != 0.0) tag.putDouble("baseEUt", baseEUt)
            tag.putString("recipeTier", recipeTier.name)
            targetTier?.let { if (it != recipeTier) tag.putString("targetTier", it.name) }
            if (Math.abs(machineCount - 1.0) > EPS) tag.putDouble("machineCount", machineCount)
            if (parallel > 1) tag.putInt("parallel", parallel)
            if (customParallel > 0) tag.putInt("customParallel", customParallel)
            tag.putString("overclockMode", overclockMode.name)
            powerLimit?.let { tag.putString("powerTier", it.name) }
            if (powerFlow == PowerFlow.GENERATOR) tag.putBoolean("isGenerator", true)
            if (build == Build.MULTIBLOCK) tag.putBoolean("isMultiblock", true)
            energyTypeOverride?.let { tag.putString("energyType", it.name) }
            recipeCategoryId?.let { tag.putString("recipeCategoryId", it.toString()) }
            if (!addons.isEmpty()) { tag.put("addons", listTag(addons) { it.serializeNBT() }) }
            // Workstations are only saved when they differ from what the recipe category already gives.
            if (!storedWorkstations.isEmpty() && storedWorkstations != capabilityWorkstations()) { tag.put("workstations", listTag(storedWorkstations) { StringTag.valueOf(it.toString()) }) }
        }

        override fun deserializeRoleNBT(tag: CompoundTag) {
            // Let go of the card while reading: saved values go in as they are, without the mod adapters reacting to each.
            val card = owner
            owner = null
            if (tag.contains("icon")) machineIcon = id(tag.getString("icon"))
            if (tag.contains("baseDuration")) baseDurationTicks = tag.getDouble("baseDuration")
            if (tag.contains("baseEUt")) baseEUt = tag.getDouble("baseEUt")
            recipeTier = readEnum(tag, "recipeTier", CoreModelTypes.Voltage::class.java, recipeTier)
            targetTier = if (tag.contains("targetTier")) readEnum(tag, "targetTier", CoreModelTypes.Voltage::class.java, targetTier) else recipeTier
            if (tag.contains("machineCount")) {
                val count = tag.getDouble("machineCount")
                machineCount = if (count.isFinite()) count else 1.0
            }
            if (tag.contains("parallel")) parallel = tag.getInt("parallel")
            if (tag.contains("customParallel")) customParallel = tag.getInt("customParallel")
            overclockMode = readEnum(tag, "overclockMode", CoreModelTypes.Overclock::class.java, overclockMode)
            powerLimit = readEnum(tag, "powerTier", CoreModelTypes.Voltage::class.java, powerLimit)
            if (tag.contains("isGenerator")) powerFlow = if (tag.getBoolean("isGenerator")) PowerFlow.GENERATOR else PowerFlow.CONSUMER
            if (tag.contains("isMultiblock")) build = if (tag.getBoolean("isMultiblock")) Build.MULTIBLOCK else Build.SINGLEBLOCK
            energyTypeOverride = readEnum(tag, "energyType", CoreModelTypes.Energy::class.java, energyTypeOverride)
            if (tag.contains("recipeCategoryId")) recipeCategoryId = id(tag.getString("recipeCategoryId"))
            if (tag.contains("workstations")) {
                storedWorkstations.clear()
                tag.getList("workstations", Tag.TAG_STRING.toInt()).mapNotNullTo(storedWorkstations) { id(it.asString) }
            }
            else if (!capabilityWorkstations().isEmpty()) { replaceWorkstations(capabilityWorkstations()) }
            if (tag.contains("addons")) {
                addons.clear()
                tag.getList("addons", Tag.TAG_COMPOUND.toInt()).mapNotNullTo(addons) { CoreCatalogAddon.deserializeNBT(it as CompoundTag) }
            }
            owner = card
            markDirty()
        }

        override fun captureSnapshot(graph: CoreModelGraph): CalcSnapshot {
            if (owner == null) return CalcSnapshot.EMPTY
            val op = isOperational(graph)
            return workingSnapshot(graph, toggle(op), nominalCyclesPerSecond, efficiency, singleMachinePower, if (op) totalPower else 0.0, effectiveDurationSeconds, totalParallel, energyType)
        }

        override fun copy(visitedGraphs: MutableSet<CoreModelGraph>, depth: Int): Machine {
            val cp = Machine(baseDurationTicks, baseEUt, recipeTier)
            cp.machineIcon = machineIcon
            cp.recipeCategoryId = recipeCategoryId
            cp.storedWorkstations.addAll(storedWorkstations)
            cp.targetTier = targetTier
            cp.machineCount = machineCount
            cp.parallel = parallel
            cp.customParallel = customParallel
            cp.overclockMode = overclockMode
            cp.powerLimit = powerLimit
            cp.powerFlow = powerFlow
            cp.efficiency = efficiency
            cp.energyTypeOverride = energyTypeOverride
            cp.build = build
            for (addon in addons) cp.addons.add(addon.copy())
            cp.markDirty()
            return cp
        }
    }

    /** A module: a card that stands for a whole sub-page, with summed power and slots worked out from its page. */
    class SubPage() : Base() {
        var subPageId = ""
        var subGraph: CoreModelGraph? = null

        var containedMachineCount = 0
            set(value) { field = Math.max(0, value) }

        var scaleMultiplier = 1.0
            set(value) { field = Math.max(0.01, value) }

        var efficiency = 1.0
            set(value) { field = value.coerceIn(0.0, 1.0) }

        var baseEUt = 0.0
            set(value) { field = Math.max(0.0, value) }

        var baseDurationTicks = 20.0
            set(value) { field = Math.max(1.0, value) }

        var targetTier = CoreModelTypes.Voltage.LV
        var powerFlow = PowerFlow.CONSUMER
        var energyType = CoreModelTypes.Energy.ELECTRIC_EU
        val portOriginManager = CoreModelNodeLogic.PortOrigins()
        constructor(subPageId: String) : this() { this.subPageId = subPageId }
        override val roleType get() = Type.MODULE
        override val singleMachinePower get() = baseEUt
        override val totalPower get() = baseEUt * scaleMultiplier
        override val effectiveDurationSeconds get() = baseDurationTicks / TICKS_PER_SECOND
        override val cyclesPerSecond get() = if (baseDurationTicks > 0.0) (20.0 / baseDurationTicks) * scaleMultiplier else 1.0
        override val defaultCardWidth get() = CoreModelNode.DEFAULT_CARD_WIDTH
        override val defaultCardHeight get() = 0
        override val isFixedSize get() = false

        override fun serializeRoleNBT(tag: CompoundTag, visitedGraphs: MutableSet<CoreModelGraph>, depth: Int) {
            tag.putBoolean("isModule", true)
            if (!subPageId.isEmpty()) tag.putString("subPageId", subPageId)
            if (containedMachineCount > 0) tag.putInt("containedMachineCount", containedMachineCount)
            if (Math.abs(scaleMultiplier - 1.0) > 0.001) {
                tag.putDouble("scaleMultiplier", scaleMultiplier)
                tag.putDouble("machineCount", scaleMultiplier)
            }
            if (baseEUt != 0.0) tag.putDouble("baseEUt", baseEUt)
            if (baseDurationTicks != 20.0) tag.putDouble("baseDuration", baseDurationTicks)
            if (powerFlow == PowerFlow.GENERATOR) tag.putBoolean("isGenerator", true)
            tag.putString("targetTier", targetTier.name)
            if (energyType != CoreModelTypes.Energy.ELECTRIC_EU) tag.putString("energyType", energyType.name)
            portOriginManager.serialize(tag)
            subGraph?.let { if (depth < 16 && visitedGraphs.add(it)) { tag.put("subGraph", it.serializeNBT(0.0, 0.0, 1.0, visitedGraphs, depth + 1)) } }
        }

        override fun deserializeRoleNBT(tag: CompoundTag) {
            if (tag.contains("subPageId")) subPageId = tag.getString("subPageId")
            if (tag.contains("containedMachineCount")) containedMachineCount = tag.getInt("containedMachineCount")
            if (tag.contains("scaleMultiplier")) { scaleMultiplier = tag.getDouble("scaleMultiplier") }
            else if (tag.contains("machineCount")) { scaleMultiplier = tag.getDouble("machineCount") }
            if (tag.contains("baseEUt")) baseEUt = tag.getDouble("baseEUt")
            if (tag.contains("baseDuration")) baseDurationTicks = tag.getDouble("baseDuration")
            if (tag.contains("isGenerator")) powerFlow = if (tag.getBoolean("isGenerator")) PowerFlow.GENERATOR else PowerFlow.CONSUMER
            targetTier = readEnum(tag, "targetTier", CoreModelTypes.Voltage::class.java, targetTier)
            energyType = readEnum(tag, "energyType", CoreModelTypes.Energy::class.java, energyType)
            portOriginManager.deserialize(tag)
            if (tag.contains("subGraph")) subGraph = CoreModelGraph.deserializeNBT(tag.getCompound("subGraph"))
        }

        override fun captureSnapshot(graph: CoreModelGraph): CalcSnapshot {
            val owner = owner ?: return CalcSnapshot.EMPTY
            val op = isOperational(graph)
            return workingSnapshot(graph, toggle(op), cyclesPerSecond, owner.efficiency, singleMachinePower, if (op) totalPower else 0.0, effectiveDurationSeconds, 1, energyType)
        }

        override fun copy(visitedGraphs: MutableSet<CoreModelGraph>, depth: Int): SubPage {
            val cp = SubPage(subPageId)
            cp.containedMachineCount = containedMachineCount
            cp.scaleMultiplier = scaleMultiplier
            cp.efficiency = efficiency
            cp.baseEUt = baseEUt
            cp.baseDurationTicks = baseDurationTicks
            cp.targetTier = targetTier
            cp.powerFlow = powerFlow
            cp.energyType = energyType
            cp.portOriginManager.copyFrom(portOriginManager)
            subGraph?.let { if (depth < 10) cp.subGraph = it.copy(Collections.newSetFromMap(IdentityHashMap<CoreModelGraph, Boolean>()).apply { addAll(visitedGraphs) }, depth + 1) }
            return cp
        }
    }

    /** Immutable snapshot of a node's worked-out throughput, power, duration and slot rates, for drawing. The callers pass immutable copies. */
    data class CalcSnapshot(val nodeId: String, val roleType: Type, val nominalCyclesPerSecond: Double, val effectiveCyclesPerSecond: Double, val singleMachinePower: Double, val totalPower: Double, val effectiveTotalPower: Double, val durationSeconds: Double, val totalParallel: Int, val energyType: CoreModelTypes.Energy?, val isOperational: Toggle, val isStarved: Toggle, val operationalWarnings: List<Component>, val inputPortRates: Map<Int, Double>, val outputPortRates: Map<Int, Double>, val effectiveInputChances: Map<Int, Double>, val effectiveOutputChances: Map<Int, Double>) {
        companion object {
            val EMPTY = CalcSnapshot("", Type.MACHINE, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 1, CoreModelTypes.Energy.ELECTRIC_EU, Toggle.ON, Toggle.OFF, listOf(), mapOf(), mapOf(), mapOf(), mapOf())
        }
    }

    /** The roles a [CoreModelNode] can take. */
    enum class Type {
        MACHINE,
        MODULE,
        JUNCTION
    }
}
