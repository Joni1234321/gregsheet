package com.gtceu.calcboard.core
import com.gtceu.calcboard.core.CoreModelTypes.RateBasis
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.PowerFlow
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.Numbers.TICKS_PER_SECOND
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.listTag
import com.gtceu.calcboard.core.CoreUtil.readEnum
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
        fun captureSnapshot(graph: CoreModelGraph?): CalcSnapshot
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
        fun workingSnapshot(graph: CoreModelGraph?, op: Toggle, nomCps: Double, efficiency: Double, singlePower: Double, totPower: Double, durSec: Double, totPar: Int, et: CoreModelTypes.Energy?): CalcSnapshot {
            val owner = owner!!
            val effCps = if (op == Toggle.ON) nomCps * efficiency else 0.0
            return CalcSnapshot(owner.id, roleType, nomCps, effCps, singlePower, totPower, totPower * efficiency, durSec, totPar, et, op, if (effCps < nomCps * 0.999 && op == Toggle.ON) Toggle.ON else Toggle.OFF, java.util.List.copyOf(owner.getOperationalWarnings(graph)), inRates(owner), outRates(owner), java.util.Map.copyOf(owner.inputs.indices.associateWith { owner.getEffectiveInputChance(it) }), java.util.Map.copyOf(owner.outputs.indices.associateWith { owner.getEffectiveOutputChance(it) }))
        }
    }

    /** A junction: splits, buffers or voids flow, and can take or give fixed external rates. */
    class Junction : Base() {
        @JvmField var supplyMode = CoreModelTypes.Supply.NONE
        @JvmField var externalSupplyRate = 0.0
        @JvmField var externalDrainRate = 0.0
        // Kept here until attached; afterwards the owner's properties are the source of truth.
        var buffering = Toggle.OFF
        @JvmField var bufferSize = 0.0
        @JvmField var splitMode = CoreModelTypes.SplitMode.PROPORTIONAL
        @JvmField var boundIngredient: CoreModelRecipe.Stack? = null
        @JvmField val exportTargets = ArrayList<CoreModelTypes.Ports.CrossPageTarget>()
        @JvmField var linkedSourcePageId = ""
        @JvmField var linkedSourceNodeId = ""
        @JvmField var allocatedInputRate = 0.0
        @JvmField var allocatedExportRate = 0.0
        override val roleType get() = Type.JUNCTION
        /** A source or sink with an item is one slot tile ([CoreModelNode.isSupplyTile]); other junctions are 32 square. */
        override val defaultCardWidth get() = if (owner?.isSupplyTile() == true) CoreModelNode.SUPPLY_TILE_W else 32
        override val defaultCardHeight get() = if (owner?.isSupplyTile() == true) CoreModelNode.SUPPLY_TILE_H else 32

        override fun attach(owner: CoreModelNode) {
            this.owner = owner
            if (buffering == Toggle.ON) {
                owner.properties.set(CoreModelProps.JUNCTION_IS_BUFFER, true)
                owner.properties.set(CoreModelProps.JUNCTION_BUFFER_SIZE, bufferSize)
            }
            if (splitMode != CoreModelTypes.SplitMode.PROPORTIONAL) { owner.properties.set(CoreModelProps.JUNCTION_SPLIT_MODE, splitMode) }
            if (boundIngredient != null) { CoreModelNodeLogic.Junction.bindJunctionIngredient(owner, boundIngredient) }
            else { owner.junctionIngredient?.let { boundIngredient = it.copy() } }
        }

        fun setSupplyMode(supplyMode: CoreModelTypes.Supply?) {
            this.supplyMode = supplyMode ?: CoreModelTypes.Supply.NONE
            if (this.supplyMode != CoreModelTypes.Supply.LINKED_JUNCTION) allocatedInputRate = 0.0
        }

        val isExternalSupply get() = supplyMode.external == Toggle.ON
        val isInfiniteSupply get() = supplyMode == CoreModelTypes.Supply.INFINITE
        val isVoidSink get() = supplyMode == CoreModelTypes.Supply.VOID_SINK
        val isFixedDrain get() = supplyMode == CoreModelTypes.Supply.FIXED_DRAIN
        val isLinkedJunction get() = supplyMode == CoreModelTypes.Supply.LINKED_JUNCTION
        fun getExternalSupplyRate() = if (supplyMode == CoreModelTypes.Supply.LINKED_JUNCTION) allocatedInputRate else externalSupplyRate
        fun setExternalSupplyRate(rate: Double) { externalSupplyRate = Math.max(0.0, rate) }
        fun setAllocatedInputRate(rate: Double) { allocatedInputRate = Math.max(0.0, rate) }
        fun setAllocatedExportRate(rate: Double) { allocatedExportRate = Math.max(0.0, rate) }
        fun setLinkedSourcePageId(pageId: String?) { linkedSourcePageId = pageId?.trim() ?: "" }
        fun setLinkedSourceNodeId(nodeId: String?) { linkedSourceNodeId = nodeId?.trim() ?: "" }

        fun setLinkedSource(pageId: String?, nodeId: String?) {
            setLinkedSourcePageId(pageId)
            setLinkedSourceNodeId(nodeId)
        }

        fun getExportTargets(): List<CoreModelTypes.Ports.CrossPageTarget> = Collections.unmodifiableList(exportTargets)

        fun setExportTargets(targets: List<CoreModelTypes.Ports.CrossPageTarget>) {
            exportTargets.clear()
            targets.forEach { addExportTarget(it) }
        }

        fun addExportTarget(target: CoreModelTypes.Ports.CrossPageTarget) {
            exportTargets.removeIf { it.targetPageId == target.targetPageId }
            exportTargets.add(target)
        }

        fun setExternalDrainRate(rate: Double) { externalDrainRate = Math.max(0.0, rate) }
        val isBuffer: Boolean get() = owner?.properties?.get(CoreModelProps.JUNCTION_IS_BUFFER) ?: (buffering == Toggle.ON)

        fun setBuffer(buffer: Toggle) {
            buffering = buffer
            owner?.properties?.set(CoreModelProps.JUNCTION_IS_BUFFER, buffer == Toggle.ON)
        }

        fun getBufferSize(): Double = owner?.properties?.get(CoreModelProps.JUNCTION_BUFFER_SIZE) ?: bufferSize

        fun setBufferSize(size: Double) {
            bufferSize = Math.max(0.0, size)
            owner?.properties?.set(CoreModelProps.JUNCTION_BUFFER_SIZE, bufferSize)
        }

        fun getSplitMode(): CoreModelTypes.SplitMode = owner?.properties?.get(CoreModelProps.JUNCTION_SPLIT_MODE) ?: splitMode

        fun setSplitMode(splitMode: CoreModelTypes.SplitMode?) {
            this.splitMode = splitMode ?: CoreModelTypes.SplitMode.PROPORTIONAL
            owner?.properties?.set(CoreModelProps.JUNCTION_SPLIT_MODE, this.splitMode)
        }

        fun bindIngredient(stack: CoreModelRecipe.Stack?) {
            boundIngredient = stack?.copy()
            owner?.let { CoreModelNodeLogic.Junction.bindJunctionIngredient(it, stack) }
        }

        fun unbindIngredient() {
            boundIngredient = null
            owner?.let { CoreModelNodeLogic.Junction.unbindJunctionIngredient(it) }
        }

        fun getChargeDuration(graph: CoreModelGraph?) = owner?.let { CoreModelNodeLogic.Junction.getJunctionChargeDuration(it, graph) } ?: 0.0

        override fun serializeRoleNBT(tag: CompoundTag, visitedGraphs: MutableSet<CoreModelGraph>, depth: Int) {
            tag.putBoolean("isReroute", true)
            if (supplyMode != CoreModelTypes.Supply.NONE) tag.putString("supplyMode", supplyMode.name)
            if (externalSupplyRate > 0.0) tag.putDouble("externalSupplyRate", externalSupplyRate)
            if (externalDrainRate > 0.0) tag.putDouble("externalDrainRate", externalDrainRate)
            if (buffering == Toggle.ON) tag.putBoolean("isBuffer", true)
            if (bufferSize > 0.0) tag.putDouble("bufferSize", bufferSize)
            if (splitMode != CoreModelTypes.SplitMode.PROPORTIONAL) tag.putString("splitMode", splitMode.name)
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
            if (tag.contains("isBuffer")) buffering = if (tag.getBoolean("isBuffer")) Toggle.ON else Toggle.OFF
            if (tag.contains("bufferSize")) bufferSize = tag.getDouble("bufferSize")
            splitMode = readEnum(tag, "splitMode", CoreModelTypes.SplitMode::class.java, splitMode)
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

        override fun captureSnapshot(graph: CoreModelGraph?) = owner?.let { CalcSnapshot(it.id, roleType, 1.0, 1.0, 0.0, 0.0, 0.0, 1.0, 1, CoreModelTypes.Energy.NONE, Toggle.ON, Toggle.OFF, listOf(), inRates(it), outRates(it), mapOf(), mapOf()) } ?: CalcSnapshot.EMPTY

        override fun copy(visitedGraphs: MutableSet<CoreModelGraph>, depth: Int): Junction {
            val cp = Junction()
            cp.supplyMode = supplyMode
            cp.externalSupplyRate = Math.max(0.0, externalSupplyRate)
            cp.externalDrainRate = Math.max(0.0, externalDrainRate)
            cp.buffering = if (isBuffer) Toggle.ON else Toggle.OFF
            cp.bufferSize = getBufferSize()
            cp.splitMode = getSplitMode()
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
        @JvmField var machineIcon: ResourceLocation? = null
        @JvmField var recipeCategoryId: ResourceLocation? = null
        @JvmField val availableWorkstations = ArrayList<ResourceLocation>()
        @JvmField var baseDurationTicks = Math.max(0.0, baseDurationTicks)
        @JvmField var baseEUt = Math.abs(baseEUt)
        @JvmField var recipeTier: CoreModelTypes.Voltage = recipeTier ?: CoreModelTypes.Voltage.getTierForVoltage(baseEUt.toLong())
        @JvmField var targetTier: CoreModelTypes.Voltage? = this.recipeTier
        @JvmField var machineCount = 1.0
        @JvmField var parallel = 1
        @JvmField var customParallel = 0
        @JvmField var overclockMode = CoreModelTypes.Overclock.STANDARD
        /** The tier picked for its power when that is below its own ([CoreModelNode.powerTier]). */
        var powerLimit: CoreModelTypes.Voltage? = null
        var powerFlow = PowerFlow.CONSUMER
        @JvmField var efficiency = 1.0
        @JvmField var energyType: CoreModelTypes.Energy? = null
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

        fun setMachineIcon(machineIcon: ResourceLocation?) {
            if (this.machineIcon == machineIcon) return
            cachedModAdapter = null
            val oldIcon = this.machineIcon
            this.machineIcon = machineIcon
            owner?.let { CoreMods.getAdapterForNode(it).onMachineIconChanged(it, oldIcon, machineIcon) }
            markDirty()
        }

        fun setRecipeCategoryId(recipeCategoryId: ResourceLocation?) {
            if (this.recipeCategoryId == recipeCategoryId) return
            this.recipeCategoryId = recipeCategoryId
            availableWorkstations.clear()
            markDirty()
        }

        /** The machines the recipe category's capability lists, or none without a category. */
        fun capabilityWorkstations(): List<ResourceLocation> = CoreCatalogCapabilities.getCapability(recipeCategoryId).availableWorkstations

        fun getAvailableWorkstations(): MutableList<ResourceLocation> {
            if (availableWorkstations.isEmpty()) {
                for (ws in capabilityWorkstations()) { if (!availableWorkstations.contains(ws)) availableWorkstations.add(ws) }
            }
            return availableWorkstations
        }

        fun setAvailableWorkstations(availableWorkstations: List<ResourceLocation>) {
            this.availableWorkstations.clear()
            this.availableWorkstations.addAll(availableWorkstations)
        }

        fun setBaseDurationTicks(baseDurationTicks: Double) { this.baseDurationTicks = Math.max(0.0, baseDurationTicks); markDirty() }
        fun setBaseEUt(baseEUt: Double) { this.baseEUt = Math.abs(baseEUt); markDirty() }

        fun setRecipeTier(recipeTier: CoreModelTypes.Voltage?) {
            this.recipeTier = recipeTier ?: CoreModelTypes.Voltage.ULV
            markDirty()
        }

        fun setTargetTier(targetTier: CoreModelTypes.Voltage?) {
            val owner = owner
            if (owner != null) {
                this.targetTier = CoreMods.getAdapterForNode(owner).sanitizeTargetTier(owner, targetTier)
                if (build != Build.MULTIBLOCK && !owner.isLargeTurbine && !owner.steamMode.isSteam && !CoreCatalogMultiblocks.isMultiblock(machineIcon)) { owner.getWorkstationForTier(this.targetTier)?.let { setMachineIcon(it) } }
                if (owner.isTurbine) owner.autoCalculateTurbineParallel()
            }
            else { this.targetTier = targetTier }
            markDirty()
        }

        fun setMachineCount(machineCount: Double) { this.machineCount = Math.max(0.01, machineCount); markDirty() }
        fun setParallel(parallel: Int) { this.parallel = Math.max(1, parallel); markDirty() }
        fun setCustomParallel(customParallel: Int) { this.customParallel = Math.max(0, customParallel); markDirty() }

        fun setOverclockMode(overclockMode: CoreModelTypes.Overclock?) {
            this.overclockMode = overclockMode ?: CoreModelTypes.Overclock.STANDARD
            markDirty()
        }

        val isGenerator get() = powerFlow == PowerFlow.GENERATOR && !CoreCatalogMultiblocks.isCoilMultiblock(machineIcon) && !CoreCatalogMultiblocks.isCoilRecipeCategory(recipeCategoryId)
        fun setGenerator(powerFlow: PowerFlow) { this.powerFlow = powerFlow; markDirty() }
        fun setEfficiency(efficiency: Double) { this.efficiency = efficiency.coerceIn(0.0, 1.0) }
        fun getEnergyType(): CoreModelTypes.Energy = energyType ?: owner.let { if (it != null) CoreMods.getAdapterForNode(it).getEnergyType(it) else CoreModelTypes.Energy.ELECTRIC_EU }
        fun setEnergyType(energyType: CoreModelTypes.Energy?) { this.energyType = energyType; markDirty() }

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
            if (owner != null && owner.isMultiblock && (customParallel <= 1 || CoreModelNodeLogic.Addons.getCombinedParallelMultiplier(owner.addons) > 1)) { customParallel = 0 }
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
            energyType?.let { tag.putString("energyType", it.name) }
            recipeCategoryId?.let { tag.putString("recipeCategoryId", it.toString()) }
            if (!addons.isEmpty()) { tag.put("addons", listTag(addons) { it.serializeNBT() }) }
            // Workstations are only saved when they differ from what the recipe category already gives.
            if (!availableWorkstations.isEmpty() && availableWorkstations != capabilityWorkstations()) { tag.put("workstations", listTag(availableWorkstations) { StringTag.valueOf(it.toString()) }) }
        }

        override fun deserializeRoleNBT(tag: CompoundTag) {
            if (tag.contains("icon")) machineIcon = id(tag.getString("icon"))
            if (tag.contains("baseDuration")) baseDurationTicks = tag.getDouble("baseDuration")
            if (tag.contains("baseEUt")) baseEUt = tag.getDouble("baseEUt")
            recipeTier = readEnum(tag, "recipeTier", CoreModelTypes.Voltage::class.java, recipeTier)
            targetTier = if (tag.contains("targetTier")) readEnum(tag, "targetTier", CoreModelTypes.Voltage::class.java, targetTier) else recipeTier
            if (tag.contains("machineCount")) {
                val count = tag.getDouble("machineCount")
                machineCount = if (count.isFinite()) Math.max(0.01, count) else 1.0
            }
            if (tag.contains("parallel")) parallel = Math.max(1, tag.getInt("parallel"))
            if (tag.contains("customParallel")) customParallel = Math.max(0, tag.getInt("customParallel"))
            overclockMode = readEnum(tag, "overclockMode", CoreModelTypes.Overclock::class.java, overclockMode)
            powerLimit = readEnum(tag, "powerTier", CoreModelTypes.Voltage::class.java, powerLimit)
            if (tag.contains("isGenerator")) powerFlow = if (tag.getBoolean("isGenerator")) PowerFlow.GENERATOR else PowerFlow.CONSUMER
            if (tag.contains("isMultiblock")) build = if (tag.getBoolean("isMultiblock")) Build.MULTIBLOCK else Build.SINGLEBLOCK
            energyType = readEnum(tag, "energyType", CoreModelTypes.Energy::class.java, energyType)
            if (tag.contains("recipeCategoryId")) recipeCategoryId = id(tag.getString("recipeCategoryId"))
            if (tag.contains("workstations")) {
                availableWorkstations.clear()
                tag.getList("workstations", Tag.TAG_STRING.toInt()).mapNotNullTo(availableWorkstations) { id(it.asString) }
            } else if (!capabilityWorkstations().isEmpty()) {
                availableWorkstations.clear()
                availableWorkstations.addAll(capabilityWorkstations())
            }
            if (tag.contains("addons")) {
                addons.clear()
                tag.getList("addons", Tag.TAG_COMPOUND.toInt()).mapNotNullTo(addons) { CoreCatalogAddon.deserializeNBT(it as CompoundTag) }
            }
            markDirty()
        }

        override fun captureSnapshot(graph: CoreModelGraph?): CalcSnapshot {
            if (owner == null) return CalcSnapshot.EMPTY
            val op = isOperational(graph)
            return workingSnapshot(graph, if (op) Toggle.ON else Toggle.OFF, nominalCyclesPerSecond, efficiency, singleMachinePower, if (op) totalPower else 0.0, effectiveDurationSeconds, totalParallel, getEnergyType())
        }

        override fun copy(visitedGraphs: MutableSet<CoreModelGraph>, depth: Int): Machine {
            val cp = Machine(baseDurationTicks, baseEUt, recipeTier)
            cp.machineIcon = machineIcon
            cp.recipeCategoryId = recipeCategoryId
            cp.availableWorkstations.addAll(availableWorkstations)
            cp.targetTier = targetTier
            cp.machineCount = machineCount
            cp.parallel = parallel
            cp.customParallel = customParallel
            cp.overclockMode = overclockMode
            cp.powerLimit = powerLimit
            cp.powerFlow = powerFlow
            cp.efficiency = efficiency
            cp.energyType = energyType
            cp.build = build
            for (addon in addons) cp.addons.add(addon.copy())
            cp.markDirty()
            return cp
        }
    }

    /** A module: a card that stands for a whole sub-page, with summed power and slots worked out from its page. */
    class SubPage() : Base() {
        @JvmField var subPageId = ""
        @JvmField var subGraph: CoreModelGraph? = null
        @JvmField var containedMachineCount = 0
        @JvmField var scaleMultiplier = 1.0
        @JvmField var efficiency = 1.0
        @JvmField var baseEUt = 0.0
        @JvmField var baseDurationTicks = 20.0
        @JvmField var targetTier = CoreModelTypes.Voltage.LV
        @JvmField var powerFlow = PowerFlow.CONSUMER
        @JvmField var energyType = CoreModelTypes.Energy.ELECTRIC_EU
        val portOriginManager = CoreModelNodeLogic.PortOrigins()
        constructor(subPageId: String) : this() { setSubPageId(subPageId) }
        override val roleType get() = Type.MODULE
        override val singleMachinePower get() = baseEUt
        override val totalPower get() = baseEUt * scaleMultiplier
        override val effectiveDurationSeconds get() = baseDurationTicks / TICKS_PER_SECOND
        override val cyclesPerSecond get() = if (baseDurationTicks > 0.0) (20.0 / baseDurationTicks) * scaleMultiplier else 1.0
        override val defaultCardWidth get() = CoreModelNode.DEFAULT_CARD_WIDTH
        override val defaultCardHeight get() = 0
        override val isFixedSize get() = false
        fun setSubPageId(subPageId: String) { this.subPageId = subPageId }
        fun setContainedMachineCount(count: Int) { containedMachineCount = Math.max(0, count) }
        fun setScaleMultiplier(scale: Double) { scaleMultiplier = Math.max(0.01, scale) }
        fun setBaseEUt(baseEUt: Double) { this.baseEUt = Math.max(0.0, baseEUt) }
        fun setBaseDurationTicks(baseDurationTicks: Double) { this.baseDurationTicks = Math.max(1.0, baseDurationTicks) }
        fun setEfficiency(efficiency: Double) { this.efficiency = efficiency.coerceIn(0.0, 1.0) }
        fun setTargetTier(tier: CoreModelTypes.Voltage?) { targetTier = tier ?: CoreModelTypes.Voltage.LV }
        fun setEnergyType(energyType: CoreModelTypes.Energy?) { this.energyType = energyType ?: CoreModelTypes.Energy.ELECTRIC_EU }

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

        override fun captureSnapshot(graph: CoreModelGraph?): CalcSnapshot {
            val owner = owner ?: return CalcSnapshot.EMPTY
            val op = isOperational(graph)
            return workingSnapshot(graph, if (op) Toggle.ON else Toggle.OFF, cyclesPerSecond, owner.efficiency, singleMachinePower, if (op) totalPower else 0.0, effectiveDurationSeconds, 1, energyType)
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
