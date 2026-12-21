package com.gtceu.calcboard.core
import com.gtceu.calcboard.core.CoreModelRoles.Junction
import com.gtceu.calcboard.core.CoreModelRoles.Machine
import com.gtceu.calcboard.core.CoreModelRoles.SubPage
import java.util.Collections
import java.util.IdentityHashMap
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import net.minecraft.nbt.CompoundTag
import net.minecraft.resources.ResourceLocation
import net.minecraftforge.common.MinecraftForge
class CoreModelNode {
    var id: String
    var name: String? = null
    /** Whether the card's name follows its recipe or was typed by the player. */
    enum class Naming { AUTO, CUSTOM }

    /** Inputs on the left (normal) or on the right (flipped). */
    enum class Facing {
        NORMAL, FLIPPED;
        fun other() = if (this == NORMAL) FLIPPED else NORMAL
    }

    /** The anchor is the machine Balance works out all other counts from. */
    enum class Anchoring { FREE, ANCHOR }
    var naming = Naming.AUTO
    var posX = 0.0
    var posY = 0.0
    /** A fixed-size role (a junction) gives its own size; others keep what was set, clamped. */
    var cardWidth = DEFAULT_CARD_WIDTH
        get() = if (role.isFixedSize) role.defaultCardWidth else field
        set(value) { field = if (role.isFixedSize) role.defaultCardWidth else value.coerceIn(DEFAULT_CARD_WIDTH, 500) }
    var cardHeight = 0
        get() = if (role.isFixedSize) role.defaultCardHeight else field
        set(value) { field = if (role.isFixedSize) role.defaultCardHeight else value.coerceIn(0, 600) }
    var facing = Facing.NORMAL
    var anchoring = Anchoring.FREE
    val inputs: MutableList<CoreModelRecipe.Stack> = ArrayList()
    val outputs: MutableList<CoreModelRecipe.Stack> = ArrayList()
    /** The outputs that are thrown away, by slot index. */
    val voidedOutputs: MutableSet<Int> = LinkedHashSet()
    val properties = CoreModelProps.Store()
    @Transient var parentGraph: CoreModelGraph? = null
        set(value) { field = value; markOverclockDirty() }
    /**
     * Set by every constructor and never null afterwards. Java reads the field; change it only with setRole, which keeps the card size and the role's owner
     * right.
     */
    @set:JvmName("assignRole") lateinit var role: CoreModelRoles.Role
    /** The spec as stored, null until [baseSpec] first builds it. */
    var storedSpec: CoreModelRecipe.Spec? = null
    @Transient var portsDirty = Toggle.ON
    /** The card's slots, rebuilt from the base recipe first when they are stale. */
    @Transient var projectedInputs: List<Ports.Projected> = Collections.emptyList()
        get() { ensurePortsProjected(); return field }
    @Transient var projectedOutputs: List<Ports.Projected> = Collections.emptyList()
        get() { ensurePortsProjected(); return field }

    data class PortOrigin(val internalNodeId: String, val internalPortIndex: Int) {
        fun serializeNBT(): CompoundTag {
            val tag = CompoundTag()
            tag.putString("nodeId", internalNodeId)
            tag.putInt("portIdx", internalPortIndex)
            return tag
        }

        companion object { fun deserializeNBT(tag: CompoundTag) = PortOrigin(tag.getString("nodeId"), tag.getInt("portIdx")) }
    }

    constructor(id: String, name: String?, baseDurationTicks: Double, baseEUt: Double, recipeTier: Voltage?) {
        this.id = id
        this.name = name
        properties.changeListener = Runnable { markPortsDirty() }
        setRole(Machine(baseDurationTicks, baseEUt, recipeTier))
    }

    constructor(other: CoreModelNode, newId: String, visitedGraphs: MutableSet<CoreModelGraph>, depth: Int) {
        id = newId
        copyFieldsFrom(other, visitedGraphs, depth)
    }

    fun copyFieldsFrom(other: CoreModelNode, visitedGraphs: MutableSet<CoreModelGraph>, depth: Int) {
        posX = other.posX
        posY = other.posY
        facing = other.facing
        anchoring = other.anchoring
        storedSpec = other.storedSpec
        setRole(other.role.copy(visitedGraphs, depth))
        name = other.name
        naming = other.naming
        cardWidth = other.cardWidth
        cardHeight = other.cardHeight
        copyStacks(other.inputs, inputs)
        copyStacks(other.outputs, outputs)
        voidedOutputs.clear()
        voidedOutputs.addAll(other.voidedOutputs)
        properties.copyFrom(other.properties)
        properties.changeListener = Runnable { markPortsDirty() }
        syncProjectedPorts()
    }

    fun copy(newId: String = UUID.randomUUID().toString(), visitedGraphs: MutableSet<CoreModelGraph> = Collections.newSetFromMap(IdentityHashMap()),
        depth: Int = 0) = CoreModelNode(this, newId, visitedGraphs, depth)

    fun setRole(newRole: CoreModelRoles.Role) {
        val wasFixed = this::role.isInitialized && role.isFixedSize
        if (this::role.isInitialized) role.detach()
        role = newRole
        if (newRole.isFixedSize || wasFixed) {
            cardWidth = newRole.defaultCardWidth
            cardHeight = newRole.defaultCardHeight
        }
        role.attach(this)
        markOverclockDirty()
    }

    val isMachine: Boolean get() = role.roleType == CoreModelRoles.Type.MACHINE
    val isModule: Boolean get() = role.roleType == CoreModelRoles.Type.MODULE
    val isJunction: Boolean get() = role.roleType == CoreModelRoles.Type.JUNCTION
    fun asMachine() = asRole<Machine>("machine")
    fun asModule() = asRole<SubPage>("module")
    fun asJunction() = asRole<Junction>("junction")
    inline fun <reified T : CoreModelRoles.Role> asRole(what: String) =
        role as? T ?: throw IllegalStateException("Node $id is not a $what (role=${role.roleType})")
    val rawName: String get() = name ?: ""
    val machineDisplayName: String get() = machineIcon?.let { CoreModelNodeLogic.Workstations.getWorkstationDisplayName(it) } ?: name
        ?.takeIf { it.isNotEmpty() } ?: "Unknown Machine"

    var machineIcon: ResourceLocation?
        get() = (role as? Machine)?.machineIcon
        set(machineIcon) {
            (role as? Machine)?.let {
                it.machineIcon = machineIcon
                markPortsDirty()
            }
        }

    var baseDurationTicks: Double
        get() = when (val r = role) { is Machine -> r.baseDurationTicks; is SubPage -> r.baseDurationTicks; else -> 0.0 }
        set(baseDurationTicks) {
            when (val r = role) { is Machine -> r.baseDurationTicks = baseDurationTicks; is SubPage -> r.baseDurationTicks = baseDurationTicks }
            storedSpec?.let { storedSpec = CoreModelRecipe.Spec(it.recipeId, it.categoryId, baseDurationTicks, it.baseEUt, it.baseInputs, it.baseOutputs) }
        }

    var baseEUt: Double
        get() = when (val r = role) { is Machine -> r.baseEUt; is SubPage -> r.baseEUt; else -> 0.0 }
        set(baseEUt) {
            when (val r = role) { is Machine -> r.baseEUt = baseEUt; is SubPage -> r.baseEUt = baseEUt }
            storedSpec?.let { storedSpec = CoreModelRecipe.Spec(it.recipeId, it.categoryId, it.baseDurationTicks, baseEUt, it.baseInputs, it.baseOutputs) }
        }

    var recipeTier: Voltage
        get() = (role as? Machine)?.recipeTier ?: Voltage.ULV
        set(recipeTier) { (role as? Machine)?.recipeTier = recipeTier }

    var targetTier: Voltage?
        get() = when (val r = role) { is Machine -> r.targetTier; is SubPage -> r.targetTier; else -> Voltage.ULV }
        set(targetTier) { when (val r = role) { is Machine -> r.targetTier = targetTier; is SubPage -> r.targetTier = targetTier ?: Voltage.LV } }

    fun getWorkstationForTier(tier: Voltage?) = CoreModelNodeLogic.Workstations.getWorkstationForTier(this, tier)
    fun getWorkstationForTierFromList(tier: Voltage) = CoreModelNodeLogic.Workstations.getWorkstationForTierFromList(this, tier)

    /** A module's count is its scale multiplier. */
    var machineCount: Double
        get() = when (val r = role) { is Machine -> r.machineCount; is SubPage -> r.scaleMultiplier; else -> 1.0 }
        set(machineCount) { when (val r = role) { is Machine -> r.machineCount = machineCount; is SubPage -> r.scaleMultiplier = machineCount } }

    var parallel: Int
        get() = (role as? Machine)?.parallel ?: 1
        set(parallel) { (role as? Machine)?.parallel = parallel }

    var overclockMode: Overclock
        get() = (role as? Machine)?.overclockMode ?: Overclock.STANDARD
        set(overclockMode) { (role as? Machine)?.overclockMode = overclockMode }

    /** The tiers a single block can be powered at: from its recipe's tier (LV at least) up to its own. Empty for anything else, which runs at its own tier. */
    fun powerTiers(): List<Voltage> =
        if (role !is Machine || isMultiblock || isGenerator || steamMode.isSteam || energyType != Energy.ELECTRIC_EU) listOf()
        else Voltage.entries.subList(max(recipeTier.ordinal, Voltage.LV.ordinal), Voltage.entries.size).filter { it <= (targetTier ?: Voltage.ULV) }
    /**
     * Set on a card for any material ("Crushed Ore → Purified Ore"): the material its recipe stands in with until a wire brings a real one. Empty on a normal
     * card.
     */
    var genericMaterial: String
        get() = properties.get(CoreModelProps.GENERIC_MATERIAL)
        set(value) { properties.set(CoreModelProps.GENERIC_MATERIAL, value) }

    /** The tier of the power it gets. Below its own tier it overclocks less, like GregTech's overclock setting. */
    var powerTier: Voltage?
        get() = (role as? Machine)?.powerLimit?.let { limit -> powerTiers().let { tiers -> tiers.lastOrNull { it <= limit } ?: tiers.firstOrNull() } } ?: targetTier
        set(powerTier) {
            (role as? Machine)?.powerLimit = powerTier.takeIf { it != targetTier }
            markOverclockDirty()
        }

    val isGenerator: Boolean get() = when (val r = role) { is Machine -> r.isGenerator; is SubPage -> r.powerFlow == PowerFlow.GENERATOR; else -> false }

    fun setGenerator(powerFlow: PowerFlow) {
        when (val r = role) {
            is Machine -> r.setGenerator(powerFlow)
            is SubPage -> r.powerFlow = powerFlow
        }
    }

    var circuitNumber: Int
        get() = properties.get(CoreModelProps.CIRCUIT_NUMBER)
        set(circuitNumber) { properties.set(CoreModelProps.CIRCUIT_NUMBER, circuitNumber) }

    var energyType: Energy
        get() = when (val r = role) { is Machine -> r.energyType; is SubPage -> r.energyType; else -> Energy.NONE }
        set(energyType) { when (val r = role) { is Machine -> r.energyTypeOverride = energyType; is SubPage -> r.energyType = energyType } }

    val energyTypeOverride: Energy? get() = (role as? Machine)?.energyTypeOverride
    fun setPos(posX: Double, posY: Double) { this.posX = posX; this.posY = posY }

    /**
     * The card's own height: the head row, one tile per shown slot down each side (the power tile last on the input side) or the machine and its count if
     * taller, a module's list of machines and the reason bar.
     */
    val autoCardHeight: Int
        get() {
            if (isJunction) return role.defaultCardHeight
            val rows = max(inputs.size - (if (powerSlot() >= 0) 1 else 0) + (if (hasPowerTile()) 1 else 0), outputs.size)
            return CARD_HEAD + max(rows * TILE_PITCH, if (insideHeight > 0) 36 else MIDDLE_HEIGHT) + 2 + insideHeight + (if (hasReasonBar()) 11 else 0)
        }

    /** The height of the card's count and the list of machines inside it multiplies, under a module card's tiles; 0 on other cards. */
    val insideHeight: Int get() = if (isModule) CoreSolverModules.inside(this).size.let { if (it > 0) INSIDE_HEAD + it * INSIDE_PITCH + 4 else 0 } else 0

    /** Whether the card ends in a bar saying why the machine runs below full speed ([CoreSolver.reason]). */
    fun hasReasonBar() = !isJunction && efficiency < CoreSolver.FULL_SPEED
    /** The input slot that is the card's power tile: the steam of a machine in steam mode or of a generator; -1 when there is none. */
    fun powerSlot() = projectedInputs.take(inputs.size).indexOfFirst { takesPower(it) }
    /** Whether the card's input side ends in a power tile, like GTNH Planner's: it burns steam, or makes or takes EU. */
    fun hasPowerTile() = !isJunction && (powerSlot() >= 0 || energyType == Energy.ELECTRIC_EU && baseEUt > 0)

    /** How tall the card is drawn: its own height, or taller if it was stretched. */
    val displayHeight: Int get() = max(autoCardHeight, cardHeight)

    var efficiency: Double
        get() = when (val r = role) { is Machine -> r.efficiency; is SubPage -> r.efficiency; else -> 1.0 }
        set(efficiency) { when (val r = role) { is Machine -> r.efficiency = efficiency; is SubPage -> r.efficiency = efficiency } }

    var supplyMode: Supply
        get() = (role as? Junction)?.supplyMode ?: Supply.NONE
        set(supplyMode) { (role as? Junction)?.supplyMode = supplyMode }

    val isExternalSupply: Boolean get() = (role as? Junction)?.isExternalSupply == true
    val isInfiniteSupply: Boolean get() = (role as? Junction)?.isInfiniteSupply == true
    val isVoidSink: Boolean get() = (role as? Junction)?.isVoidSink == true
    val isFixedDrain: Boolean get() = (role as? Junction)?.isFixedDrain == true
    /** A junction that takes from or gives to outside, with its item: drawn as one slot tile like GTNH Planner's non-recipe nodes. */
    fun isSupplyTile() = supplyMode.tile != null && junctionIngredient != null

    var externalSupplyRate: Double
        get() = (role as? Junction)?.currentSupplyRate ?: 0.0
        set(rate) { (role as? Junction)?.externalSupplyRate = rate }

    var externalDrainRate: Double
        get() = (role as? Junction)?.externalDrainRate ?: 0.0
        set(rate) { (role as? Junction)?.externalDrainRate = rate }

    val isLinkedJunction: Boolean get() = (role as? Junction)?.isLinkedJunction == true

    var allocatedInputRate: Double
        get() = (role as? Junction)?.allocatedInputRate ?: 0.0
        set(rate) { (role as? Junction)?.allocatedInputRate = rate }

    var allocatedExportRate: Double
        get() = (role as? Junction)?.allocatedExportRate ?: 0.0
        set(rate) { (role as? Junction)?.allocatedExportRate = rate }

    var linkedSourcePageId: String
        get() = (role as? Junction)?.linkedSourcePageId ?: ""
        set(pageId) { (role as? Junction)?.linkedSourcePageId = pageId }

    var linkedSourceNodeId: String
        get() = (role as? Junction)?.linkedSourceNodeId ?: ""
        set(nodeId) { (role as? Junction)?.linkedSourceNodeId = nodeId }

    fun setLinkedSource(pageId: String?, nodeId: String?) { (role as? Junction)?.setLinkedSource(pageId, nodeId) }
    val exportTargets: List<Ports.CrossPageTarget> get() = (role as? Junction)?.exportTargets ?: listOf()
    fun addExportTarget(target: Ports.CrossPageTarget) { (role as? Junction)?.addExportTarget(target) }

    var customParallel: Int
        get() = (role as? Machine)?.customParallel ?: 0
        set(customParallel) { (role as? Machine)?.customParallel = customParallel }

    fun bindJunctionIngredient(stack: CoreModelRecipe.Stack?) { (role as? Junction)?.bindIngredient(stack) }
    fun unbindJunctionIngredient() { (role as? Junction)?.unbindIngredient() }
    val junctionIngredient: CoreModelRecipe.Stack? get() = (role as? Junction)?.boundIngredient ?: outputs.firstOrNull()

    var targetBatchAmount: Double
        get() = properties.get(CoreModelProps.TARGET_BATCH_AMOUNT)
        set(amount) { properties.set(CoreModelProps.TARGET_BATCH_AMOUNT, max(0.0, amount)) }

    fun hasTargetBatch() = targetBatchAmount > EPS
    // Junction settings live in the role; any other node keeps them in its properties.
    val isJunctionBuffer: Boolean get() = (role as? Junction)?.isBuffer ?: properties.get(CoreModelProps.JUNCTION_IS_BUFFER)

    fun setJunctionBuffer(buffering: Toggle) {
        when (val r = role) {
            is Junction -> r.setBuffer(buffering)
            else -> properties.set(CoreModelProps.JUNCTION_IS_BUFFER, buffering == Toggle.ON)
        }
    }

    var junctionBufferSize: Double
        get() = (role as? Junction)?.bufferSize ?: properties.get(CoreModelProps.JUNCTION_BUFFER_SIZE)
        set(size) {
            when (val r = role) {
                is Junction -> r.bufferSize = size
                else -> properties.set(CoreModelProps.JUNCTION_BUFFER_SIZE, max(0.0, size))
            }
        }

    fun getJunctionChargeDuration(graph: CoreModelGraph) =
        (role as? Junction)?.getChargeDuration(graph) ?: CoreModelNodeLogic.Junction.getJunctionChargeDuration(this, graph)

    var junctionSplitMode: SplitMode
        get() = (role as? Junction)?.splitMode ?: properties.get(CoreModelProps.JUNCTION_SPLIT_MODE)
        set(mode) {
            when (val r = role) {
                is Junction -> r.splitMode = mode
                else -> properties.set(CoreModelProps.JUNCTION_SPLIT_MODE, mode)
            }
        }

    fun setOutputPort(isOutput: Toggle) { properties.set(CoreModelProps.IS_OUTPUT_PORT, isOutput == Toggle.ON) }

    /** Turns a machine into a module or back, carrying over duration, EU/t, tier and the generator flag. */
    fun setModule(module: Toggle) {
        if ((module == Toggle.ON) == isModule) return
        if (module == Toggle.ON) {
            val m = role as? Machine
            val sub = SubPage()
            sub.baseDurationTicks = m?.baseDurationTicks ?: 20.0
            sub.baseEUt = m?.baseEUt ?: 0.0
            sub.targetTier = m?.targetTier ?: Voltage.LV
            sub.powerFlow = if (m != null && m.isGenerator) PowerFlow.GENERATOR else PowerFlow.CONSUMER
            setRole(sub)
        } else {
            val sub = asModule()
            val machine = Machine(sub.baseDurationTicks, sub.baseEUt, sub.targetTier)
            machine.setGenerator(sub.powerFlow)
            setRole(machine)
        }
    }

    var subGraph: CoreModelGraph?
        get() = (role as? SubPage)?.graph
        set(subGraph) { (role as? SubPage)?.subGraph = subGraph }

    var containedMachineCount: Int
        get() = (role as? SubPage)?.containedMachineCount ?: 0
        set(count) { (role as? SubPage)?.containedMachineCount = count }

    var subPageId: String
        get() = (role as? SubPage)?.subPageId ?: ""
        set(subPageId) { (role as? SubPage)?.subPageId = subPageId }

    val dedicatedSubPage: CoreStoragePages.Page? get() = subPageId.let { if (it.isEmpty()) null else CoreStorage.pageManager.getPage(it).orElse(null) }
    // Anything but a module gets a throwaway list.
    val moduleInputOrigins: MutableList<List<PortOrigin>> get() = portOrigins().inputOrigins
    val moduleOutputOrigins: MutableList<List<PortOrigin>> get() = portOrigins().outputOrigins
    fun portOrigins() = (role as? SubPage)?.portOriginManager ?: CoreModelNodeLogic.PortOrigins()
    fun addInput(stack: CoreModelRecipe.Stack) { addStack(stack, Side.INPUT) }
    fun addOutput(stack: CoreModelRecipe.Stack) { addStack(stack, Side.OUTPUT) }

    /** With hardware slots on the card the stack goes into the base recipe and the slots are rebuilt from it. */
    fun addStack(stack: CoreModelRecipe.Stack, side: Side) {
        if (hasAuxiliaryPorts(projected(side))) {
            val ins = extractCore(Side.INPUT)
            val outs = extractCore(Side.OUTPUT)
            (if (side == Side.INPUT) ins else outs).add(stack)
            val spec = storedSpec
            storedSpec = CoreModelRecipe.Spec(if (spec != null) spec.recipeId else id, if (spec != null) spec.categoryId else recipeCategoryId,
                baseDurationTicks, baseEUt, ins, outs)
            syncProjectedPorts()
            return
        }
        slots(side).add(stack)
        storedSpec?.let {
            val grown = ArrayList(it.slots(side))
            grown.add(stack)
            storedSpec = if (side == Side.INPUT) respec(it, grown, it.baseOutputs) else respec(it, it.baseInputs, grown)
        }
        markPortsDirty()
    }

    fun clearInputs() {
        inputs.clear()
        storedSpec?.let { storedSpec = respec(it, listOf(), it.baseOutputs) }
        markPortsDirty()
    }

    fun clearOutputs() {
        outputs.clear()
        storedSpec?.let { storedSpec = respec(it, it.baseInputs, listOf()) }
        markPortsDirty()
    }

    val baseSpec: CoreModelRecipe.Spec get() = storedSpec ?: CoreModelRecipe.Spec(id, recipeCategoryId, baseDurationTicks, baseEUt, extractCore(Side.INPUT),
        extractCore(Side.OUTPUT)).also { storedSpec = it }

    /** The base-recipe stacks: from the spec, else the core projected slots, else the plain slot list. */
    fun extractCore(side: Side): MutableList<CoreModelRecipe.Stack> {
        storedSpec?.let { return ArrayList(it.slots(side)) }
        val projected = projected(side)
        if (projected.isEmpty()) return ArrayList(slots(side))
        return projected.filter { it.isCore }.mapTo(ArrayList()) { it.stack }
    }

    fun setBaseSpec(spec: CoreModelRecipe.Spec) {
        setBaseSpecOnly(spec)
        copyStacks(spec.baseInputs, inputs)
        copyStacks(spec.baseOutputs, outputs)
        syncProjectedPorts()
    }

    /**
     * Item slots that take a choice start on the most common one: Minecraft's own before GregTech's before other mods', then the shortest name (Oak Log, not
     * Stripped Ashen Wood).
     */
    fun pickCommonChoices() {
        val spec = baseSpec
        val inputs = spec.baseInputs.map { it.copy() }
        if (inputs.count { stack -> stack.isItem && stack.alternatives.size > 1 && stack.selectAlternative(stack.alternatives.minWith(compareBy<ResourceLocation> { COMMON_MODS.indexOf(it.namespace).let { rank -> if (rank < 0) COMMON_MODS.size else rank } }.thenBy { it.path.length })) } > 0) {
            setBaseSpec(CoreModelRecipe.Spec(spec.recipeId, spec.categoryId, spec.baseDurationTicks, spec.baseEUt, inputs, spec.baseOutputs))
        }
    }

    /**
     * Outputs of the same thing at the same chance become one slot (GregTech splits 128 logs into two stacks of 64). Gives where each old slot went, or
     * null when nothing changed. A machine whose tier decides how many slots work, the Macerator, keeps them apart.
     */
    fun mergeDoubleOutputs(): List<Int>? {
        if (isJunction || isModule || CoreMods.getAdapterForNode(this).tierUnlocksOutputs(this)) { return null }
        val spec = baseSpec
        val merged = ArrayList<CoreModelRecipe.Stack>()
        val moved = spec.baseOutputs.map { out ->
            val same = merged.indexOfFirst { it.matches(out) && it.chance == out.chance && it.tierChanceBoost == out.tierChanceBoost }
            if (same < 0) { merged.add(out) }
            else { merged[same] = merged[same].withAmount(merged[same].amount + out.amount) }
            if (same < 0) merged.lastIndex else same
        }
        if (merged.size == moved.size) { return null }
        val voided = merged.indices.filter { slot -> moved.indices.all { moved[it] != slot || it in voidedOutputs } }
        voidedOutputs.clear()
        voidedOutputs.addAll(voided)
        storedSpec = respec(spec, spec.baseInputs, merged)
        markPortsDirty()
        ensurePortsProjected()
        refill(outputs, projectedOutputs)
        return moved
    }

    fun setBaseSpecOnly(spec: CoreModelRecipe.Spec?) {
        storedSpec = spec
        markPortsDirty()
    }

    fun restoreBaseRecipe() {
        val spec = baseSpec
        copyStacks(spec.baseInputs, inputs)
        copyStacks(spec.baseOutputs, outputs)
        markPortsDirty()
    }

    val isManualOverride: Boolean get() = properties.get(CoreModelProps.IS_MANUAL_OVERRIDE)
    fun setManualOverride(manual: Toggle) { properties.set(CoreModelProps.IS_MANUAL_OVERRIDE, manual == Toggle.ON) }
    fun hasOriginalRecipeSpec() = !properties.get(CoreModelProps.ORIGINAL_RECIPE_SPEC).isEmpty

    /** Saves the recipe as it was before the first manual override, so it can be reset later. */
    fun captureOriginalRecipeSpec() {
        if (hasOriginalRecipeSpec()) return
        val tag = baseSpec.serializeNBT()
        tag.putBoolean("isGenerator", isGenerator)
        tag.putString("energyType", energyType.name)
        tag.putString("recipeTier", recipeTier.name)
        properties.set(CoreModelProps.ORIGINAL_RECIPE_SPEC, tag)
    }

    fun overrideDurationTicks(ticks: Double) {
        captureOriginalRecipeSpec()
        baseDurationTicks = max(1.0, ticks)
        setManualOverride(Toggle.ON)
        markOverclockDirty()
    }

    fun overrideBaseEUt(eut: Double, isGen: Toggle) {
        captureOriginalRecipeSpec()
        val absEUt = abs(eut)
        baseEUt = absEUt
        setGenerator(if (isGen == Toggle.ON) PowerFlow.GENERATOR else PowerFlow.CONSUMER)
        if (absEUt > 0.0) {
            val minTier = Voltage.getTierForVoltage(absEUt.toLong())
            recipeTier = minTier
            targetTier.let { if (it == null || it.voltage < minTier.voltage) targetTier = minTier }
            if (energyType == Energy.NONE) energyType = Energy.ELECTRIC_EU
        }
        else { energyType = Energy.NONE }
        setManualOverride(Toggle.ON)
        markOverclockDirty()
    }

    fun overrideInputAmount(portIndex: Int, amount: Double) { overrideAmount(portIndex, amount, Side.INPUT) }
    fun overrideOutputAmount(portIndex: Int, amount: Double) { overrideAmount(portIndex, amount, Side.OUTPUT) }

    /** Sets a base-recipe amount (at least 0.0001) by slot index; hardware slots can't be overridden. */
    fun overrideAmount(portIndex: Int, amount: Double, side: Side) {
        if (portIndex < 0) return
        val projected = projected(side)
        var target = portIndex
        if (portIndex < projected.size) {
            val port = projected[portIndex]
            if (port.isAuxiliary) return
            if (port.coreIndex >= 0) target = port.coreIndex
        }
        captureOriginalRecipeSpec()
        val spec = baseSpec
        val ins = extractCore(Side.INPUT)
        val outs = extractCore(Side.OUTPUT)
        val changed = if (side == Side.INPUT) ins else outs
        if (target >= changed.size) return
        changed[target] = changed[target].withAmount(max(EPS, amount))
        storedSpec = respec(spec, ins, outs)
        setManualOverride(Toggle.ON)
        syncProjectedPorts()
    }

    /** Puts back the recipe saved by [captureOriginalRecipeSpec]; false if there is none. */
    fun resetToOriginalRecipe(): Boolean {
        if (!hasOriginalRecipeSpec()) return false
        val origTag = properties.get(CoreModelProps.ORIGINAL_RECIPE_SPEC)
        val originalSpec = CoreModelRecipe.Spec.deserializeNBT(origTag)!!
        baseDurationTicks = originalSpec.baseDurationTicks
        baseEUt = originalSpec.baseEUt
        if (origTag.contains("isGenerator")) setGenerator(if (origTag.getBoolean("isGenerator")) PowerFlow.GENERATOR else PowerFlow.CONSUMER)
        if (origTag.contains("energyType")) {
            try { energyType = Energy.valueOf(origTag.getString("energyType")) } catch (ignored: Throwable) {}
        }
        if (origTag.contains("recipeTier")) {
            try { recipeTier = Voltage.valueOf(origTag.getString("recipeTier")) } catch (ignored: Throwable) {}
        }
        else if (originalSpec.baseEUt > 0.0) { recipeTier = Voltage.getTierForVoltage(originalSpec.baseEUt.toLong()) }
        setBaseSpec(originalSpec)
        properties.set(CoreModelProps.IS_MANUAL_OVERRIDE, false)
        properties.set(CoreModelProps.ORIGINAL_RECIPE_SPEC, CompoundTag())
        markPortsDirty()
        return true
    }

    fun markPortsDirty() {
        portsDirty = Toggle.ON
        markOverclockDirty()
    }

    /** Rebuilds the card's slots from the base recipe; a mod extension or adapter may add hardware slots. */
    fun ensurePortsProjected() {
        if (portsDirty == Toggle.OFF) return
        // Off first, so reading the slots while they are rebuilt gives the old ones instead of looping.
        portsDirty = Toggle.OFF
        val spec = baseSpec
        val provider = CoreMods.findExtension(this, CoreMods.PortProjection::class.java).orElseGet { CoreMods.getAdapterForNode(this) }
        projectedInputs = provider.projectInputPorts(this, spec)
        projectedOutputs = provider.projectOutputPorts(this, spec)
        portsDirty = Toggle.OFF
    }

    /** The recipe's slots on one side; [projected] adds what hardware brings (steam, coolant...). */
    fun slots(side: Side) = if (side == Side.INPUT) inputs else outputs
    fun projected(side: Side) = if (side == Side.INPUT) projectedInputs else projectedOutputs
    fun isAuxiliaryPort(side: Side, index: Int) = projected(side).getOrNull(index)?.isAuxiliary == true
    fun getProjectedInput(index: Int) = projectedInputs.getOrNull(index)
    fun getProjectedOutput(index: Int) = projectedOutputs.getOrNull(index)
    fun isAuxiliaryInputPort(index: Int) = getProjectedInput(index)?.isAuxiliary == true
    /** A slot that takes power and is no recipe part: a steam machine's steam, or steam into a generator. */
    fun isPowerInput(index: Int) = getProjectedInput(index)?.let { takesPower(it) } == true
    fun takesPower(port: Ports.Projected) = port.sourceAddonId == Ports.STEAM_MODE || isGenerator && port.stack.isFluid && port.stack.id?.path == "steam"
    /** Steam a machine makes, like a boiler's: it goes to the page's steam pool, so the slot takes no wire. */
    fun isPowerOutput(index: Int) = !isJunction && outputs.getOrNull(index)?.let { it.isFluid && it.id?.path == "steam" } == true
    fun isPowerPort(side: Side, index: Int) = if (side == Side.INPUT) isPowerInput(index) else isPowerOutput(index)
    fun isAuxiliaryOutputPort(index: Int) = getProjectedOutput(index)?.isAuxiliary == true

    /** Re-projects the slots and makes the plain slot lists match them. */
    fun syncProjectedPorts() {
        markPortsDirty()
        ensurePortsProjected()
        refill(inputs, projectedInputs)
        refill(outputs, projectedOutputs)
        markOverclockDirty()
    }

    fun setOutputPortVoided(index: Int, voided: Toggle) {
        if (voided == Toggle.OFF) voidedOutputs.remove(index) else if (index in outputs.indices) voidedOutputs.add(index)
    }

    var availableWorkstations: MutableList<ResourceLocation>
        get() = (role as? Machine)?.availableWorkstations ?: Collections.emptyList()
        set(availableWorkstations) { (role as? Machine)?.replaceWorkstations(availableWorkstations) }

    var recipeCategoryId: ResourceLocation?
        get() = (role as? Machine)?.recipeCategoryId
        set(recipeCategoryId) {
            (role as? Machine)?.recipeCategoryId = recipeCategoryId
            storedSpec?.let {
                storedSpec = CoreModelRecipe.Spec(it.recipeId, recipeCategoryId, it.baseDurationTicks, it.baseEUt, it.baseInputs, it.baseOutputs)
            }
        }

    val addons: MutableList<CoreCatalogAddon> get() = (role as? Machine)?.addons ?: Collections.emptyList()
    fun countOf(addon: CoreCatalogAddon) = addons.count { it.id == addon.id }

    fun addAddon(addon: CoreCatalogAddon) {
        (role as? Machine)?.let {
            it.addAddon(addon)
            markPortsDirty()
        }
    }

    fun removeSingleAddon(addonId: String) {
        (role as? Machine)?.let {
            it.removeSingleAddon(addonId)
            markPortsDirty()
        }
    }

    fun removeAddon(addonId: String) {
        (role as? Machine)?.let {
            it.removeAddon(addonId)
            markPortsDirty()
        }
    }

    fun removeOneAddon(addonId: String): Boolean {
        if ((role as? Machine)?.removeOneAddon(addonId) == true) {
            markPortsDirty()
            return true
        }
        return false
    }

    fun clearAddons() {
        (role as? Machine)?.let {
            it.clearAddons()
            markPortsDirty()
        }
    }

    val combinedDurationMultiplier: Double get() = (role as? Machine)?.combinedDurationMultiplier ?: 1.0
    val combinedEutMultiplier: Double get() = (role as? Machine)?.combinedEutMultiplier ?: 1.0
    val combinedParallelMultiplier: Int get() = (role as? Machine)?.combinedParallelMultiplier ?: 1
    fun hasPowerConstantAddon() = (role as? Machine)?.hasPowerConstantAddon() == true

    var steamMode: SteamMode
        get() = properties.get(CoreModelProps.STEAM_MODE)
        set(steamMode) { CoreModelNodeLogic.Steam.setSteamMode(this, steamMode) }

    fun supportsSteamMode() = CoreModelNodeLogic.Steam.supportsSteamMode(this)
    val isLiquidBoilerRecipe: Boolean get() = CoreMods.getAdapterForNode(this).isLiquidBoilerRecipe(this)

    var recipeTemperature: Int
        get() = properties.getById("ebf_temperature", 0)
        set(value) { properties.setById("ebf_temperature", max(0, value)) }

    var boilerThrottle: Int
        get() = properties.getById("boiler_throttle", 100).coerceIn(25, 100)
        set(value) { properties.setById("boiler_throttle", value.coerceIn(25, 100)) }

    var euToStart: Long
        get() = properties.getById("fusion_start_eu", 0L)
        set(value) {
            properties.setById("fusion_start_eu", max(0L, value))
            targetTier = CoreMods.getAdapterForNode(this).sanitizeTargetTier(this, targetTier)
        }

    val isFusion: Boolean get() = CoreMods.getAdapterForNode(this).isFusion(this)
    val fusionTier: Int get() = CoreMods.getAdapterForNode(this).getFusionTier(this)
    val minFusionVoltageTier: Voltage? get() = CoreMods.getAdapterForNode(this).getMinFusionVoltageTier(this)
    val isThreadingAvailable: Boolean get() = CoreMods.getAdapterForNode(this).isThreadingAvailable(this)
    fun hasThreading() = CoreMods.getAdapterForNode(this).hasThreading(this)
    fun setThreadingActive(active: Toggle) { CoreMods.getAdapterForNode(this).setThreadingActive(this, active) }

    var requiredReflectorTier: Int
        get() = properties.getById("required_reflector_tier", 0)
        set(tier) { properties.setById("required_reflector_tier", max(0, tier)) }

    val installedReflectorTier: Int get() = addons.firstOrNull { it.category == CoreCatalogAddon.Category.REFLECTOR }?.reflectorTier ?: 0
    fun hasValidReflector() = requiredReflectorTier <= 0 || installedReflectorTier >= requiredReflectorTier

    fun getOperationalWarnings(graph: CoreModelGraph?) = CoreModelNodeLogic.Multiblock.getOperationalWarnings(this, graph)
    val isMultiblock: Boolean get() = (role as? Machine)?.build == Build.MULTIBLOCK
    fun setMultiblock(build: Build) { (role as? Machine)?.setMultiblock(build) }
    fun hasMultiblockOption() = CoreModelNodeLogic.Workstations.hasMultiblockOption(this)
    val multiblockWorkstation: ResourceLocation? get() = CoreModelNodeLogic.Workstations.getMultiblockWorkstation(this)
    val singleblockWorkstation: ResourceLocation? get() = CoreModelNodeLogic.Workstations.getSingleblockWorkstation(this)
    fun canUseCoils() = CoreModelNodeLogic.Workstations.canUseCoils(this)

    var rpm: Int
        get() = properties.getById("kinetic_rpm", 32).let { if (it > 0) it else 32 }
        set(value) {
            val v = value.coerceIn(1, 256)
            if (properties.getById("kinetic_rpm", 32) == v) return
            properties.setById("kinetic_rpm", v)
            markOverclockDirty()
        }

    var rotorEfficiency: Int
        get() = properties.getById("rotor_efficiency", 100)
        set(value) { properties.setById("rotor_efficiency", value.coerceIn(1, 100000)) }

    var rotorPower: Int
        get() = properties.getById("rotor_power", 100)
        set(value) { properties.setById("rotor_power", value.coerceIn(1, 1000000)) }

    var rotorName: String
        get() = properties.getById("rotor_name", STANDARD_ROTOR)
        set(value) { properties.setById("rotor_name", value) }

    val isLargeTurbine: Boolean get() = CoreMods.getAdapterForNode(this).isLargeTurbine(this)
    val isTurbine: Boolean get() = CoreMods.getAdapterForNode(this).isTurbine(this)
    fun autoCalculateTurbineParallel() { CoreMods.getAdapterForNode(this).autoTuneParallel(this) }
    /** How many tiers it overclocks; steam machines never do, whatever tier they had on EU. */
    val tierDelta: Int get() = powerTier?.takeIf { !steamMode.isSteam }?.let { CoreMods.getAdapterForNode(this).calculateTierDelta(this, it, recipeTier) } ?: 0

    /** Also dirties the other layers of a compound machine, which share one calculation. */
    fun markOverclockDirty() {
        role.markDirty()
        parentGraph?.let { if (isCompoundNode) it.markCompoundGroupRolesDirty(compoundGroupId) }
    }

    var cachedModAdapter: CoreMods.Adapter?
        get() = (role as? Machine)?.cachedModAdapter
        set(adapter) { (role as? Machine)?.cachedModAdapter = adapter }

    val overclockResult: Overclock.OverclockResult
        get() {
            (role as? Machine)?.let { return it.overclockResult }
            if (isModule) return Overclock.OverclockResult(baseDurationTicks, baseEUt, 1.0, 0)
            return Overclock.OverclockResult(20.0, 0.0, 1.0, 0)
        }

    val totalParallel: Int get() = (role as? Machine)?.totalParallel ?: 1
    val effectiveTotalEUt: Double get() = role.totalPower * efficiency
    val nominalCyclesPerSecond: Double get() = (role as? Machine)?.nominalCyclesPerSecond ?: role.cyclesPerSecond
    val effectiveCyclesPerSecond: Double get() = role.cyclesPerSecond * efficiency
    fun calculateInputRates() = CoreModelNodeLogic.Rates.sumRates(this, Side.INPUT, RateBasis.NOMINAL, Notify.POST)
    fun getInputSlotRate(index: Int, basis: RateBasis) = CoreModelNodeLogic.Rates.getInputSlotRate(this, index, basis)
    fun getEffectiveInputChance(inputIndex: Int) = CoreModelNodeLogic.Rates.getEffectiveInputChance(this, inputIndex)
    fun getEffectiveOutputChance(outputIndex: Int) = CoreModelNodeLogic.Rates.getEffectiveOutputChance(this, outputIndex)
    fun getOutputSlotRate(index: Int, basis: RateBasis) = CoreModelNodeLogic.Rates.getOutputSlotRate(this, index, basis)
    fun calculateOutputRates() = CoreModelNodeLogic.Rates.sumRates(this, Side.OUTPUT, RateBasis.NOMINAL, Notify.POST)
    fun calculateEffectiveInputRates(notify: Notify = Notify.POST) = CoreModelNodeLogic.Rates.sumRates(this, Side.INPUT, RateBasis.EFFECTIVE, notify)
    fun calculateEffectiveOutputRates(notify: Notify = Notify.POST) = CoreModelNodeLogic.Rates.sumRates(this, Side.OUTPUT, RateBasis.EFFECTIVE, notify)
    fun calculateSingleMachineOutputRate(out: CoreModelRecipe.Stack) = CoreModelNodeLogic.Rates.calculateSingleMachineOutputRate(this, out)
    fun calculateSingleMachineInputRate(input: CoreModelRecipe.Stack) = CoreModelNodeLogic.Rates.calculateSingleMachineInputRate(this, input)
    val isCompoundNode: Boolean get() = compoundGroupId.isNotEmpty()
    val isCompoundMaster: Boolean get() = isCompoundNode && compoundLayerIndex == 0
    val compoundGroupId: String get() = properties.get(CoreModelProps.COMPOUND_GROUP_ID)
    val compoundLayerIndex: Int get() = properties.get(CoreModelProps.COMPOUND_LAYER_INDEX)
    val compoundTotalLayers: Int get() = properties.get(CoreModelProps.COMPOUND_TOTAL_LAYERS)
    val compoundMasterNodeId: String get() = properties.get(CoreModelProps.COMPOUND_MASTER_NODE_ID)

    /** Marks the card as one layer of a compound (multi-step) recipe; a blank group id clears it. */
    fun setCompoundMetadata(groupId: String?, layerIndex: Int, totalLayers: Int, masterId: String?) {
        if (groupId.isNullOrEmpty()) {
            properties.remove(CoreModelProps.COMPOUND_GROUP_ID)
            properties.remove(CoreModelProps.COMPOUND_LAYER_INDEX)
            properties.remove(CoreModelProps.COMPOUND_TOTAL_LAYERS)
            properties.remove(CoreModelProps.COMPOUND_MASTER_NODE_ID)
        } else {
            properties.set(CoreModelProps.COMPOUND_GROUP_ID, groupId)
            properties.set(CoreModelProps.COMPOUND_LAYER_INDEX, max(0, layerIndex))
            properties.set(CoreModelProps.COMPOUND_TOTAL_LAYERS, max(1, totalLayers))
            properties.set(CoreModelProps.COMPOUND_MASTER_NODE_ID, masterId)
        }
    }
    fun serializeNBT(): CompoundTag = CoreStorageNodes.serialize(this)
    fun serializeNBT(visitedGraphs: MutableSet<CoreModelGraph>, depth: Int): CompoundTag = CoreStorageNodes.serialize(this, visitedGraphs, depth)

    companion object {
        /** Width of a machine card, shared with the web board. */
        /** Whose items a slot with a choice starts on, best first. */
        val COMMON_MODS = listOf("minecraft", "gtceu")
        const val DEFAULT_CARD_WIDTH = 300
        /** The head row's height: tiles start this far below the card's top. */
        const val CARD_HEAD = 20
        /** A slot tile: icon, rate and name, down the card's left or right edge. */
        const val TILE_W = 100
        const val TILE_H = 24
        const val TILE_PITCH = 26
        /** A row of the list of machines inside a module. */
        const val INSIDE_PITCH = 14
        /** How far the machines of a module inside the module are indented under it. */
        const val INSIDE_INDENT = 10
        /** The row over the list of machines inside a module, with the card's count. */
        const val INSIDE_HEAD = 20
        /** A source or sink junction drawn as one slot tile. */
        const val SUPPLY_TILE_W = 112
        const val SUPPLY_TILE_H = 30
        /** The machine and its count in the middle column. */
        const val MIDDLE_HEIGHT = 56
        const val STANDARD_ROTOR = "Standard (100%)"

        fun create(machineId: ResourceLocation?, name: String?, baseDurationTicks: Double, baseEUt: Double, recipeTier: Voltage): CoreModelNode {
            val node = CoreModelNode(UUID.randomUUID().toString(), name, baseDurationTicks, baseEUt, recipeTier)
            if (machineId != null) {
                node.machineIcon = machineId
                node.recipeCategoryId = machineId
                node.availableWorkstations.add(machineId)
            }
            try { MinecraftForge.EVENT_BUS.post(Events.Node.Created(node)) } catch (ignored: Throwable) {}
            return node
        }

        fun create(name: String?, baseDurationTicks: Double, baseEUt: Double, recipeTier: Voltage) =
            create(CoreModelNodeLogic.Workstations.resolveLocationFromName(name), name, baseDurationTicks, baseEUt, recipeTier)

        fun createJunction(posX: Double, posY: Double): CoreModelNode {
            val node = CoreModelNode(UUID.randomUUID().toString(), "Junction", 0.0, 0.0, Voltage.ULV)
            node.setRole(Junction())
            node.setPos(posX, posY)
            return node
        }

        /** Replaces `into` with copies of `from`. */
        fun copyStacks(from: List<CoreModelRecipe.Stack>, into: MutableList<CoreModelRecipe.Stack>) {
            into.clear()
            for (s in from) into.add(s.copy())
        }

        fun respec(spec: CoreModelRecipe.Spec, ins: List<CoreModelRecipe.Stack>, outs: List<CoreModelRecipe.Stack>) =
            CoreModelRecipe.Spec(spec.recipeId, spec.categoryId, spec.baseDurationTicks, spec.baseEUt, ins, outs)
        fun hasAuxiliaryPorts(ports: List<Ports.Projected>) = ports.any { it.isAuxiliary }

        /** The recipe only knows each slot's first ingredient, so a slot keeps the alternative it had picked. */
        fun refill(ports: MutableList<CoreModelRecipe.Stack>, projected: List<Ports.Projected>) {
            val old = ArrayList(ports)
            ports.clear()
            for (p in projected) ports.add(p.stack.copy())
            for (i in 0 until min(old.size, ports.size)) ports[i].selectAlternative(old[i].id)
        }

        fun deserializeNBT(tag: CompoundTag) = CoreStorageNodes.deserialize(tag)
    }
}
