package com.gtceu.calcboard.core
import com.gtceu.calcboard.core.CoreModelNode.Naming
import com.gtceu.calcboard.core.CoreModelNode.PortOrigin
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.Notify
import com.gtceu.calcboard.core.CoreModelTypes.PowerFlow
import com.gtceu.calcboard.core.CoreModelTypes.RateBasis
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreSolver.Wiring
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.block
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.item
import com.gtceu.calcboard.core.CoreUtil.text
import java.util.Collections
import kotlin.math.max
import net.minecraft.ChatFormatting
import net.minecraft.nbt.*
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.util.Mth
import net.minecraft.world.item.Items
import net.minecraftforge.common.MinecraftForge
import net.minecraftforge.registries.ForgeRegistries
// CoreMods.getAdapterForNode never returns null (it falls back to the default adapter).
object CoreModelNodeLogic {
    fun isSteam(node: CoreModelNode) = node.steamMode.isSteam
    fun syncCompoundGroup(node: CoreModelNode) { if (node.isCompoundNode) node.parentGraph?.syncCompoundParameters(node) }

    /** Installing and removing machine addons, and their combined multipliers. */
    object Addons {
        /** The adapter adds the addon itself. */
        fun addAddon(node: CoreModelNode, addon: CoreCatalogAddon) {
            val adapter = CoreMods.getAdapterForNode(node)
            if (!adapter.canInstallAddon(node, addon)) return
            adapter.onAddonInstalled(node, addon)
            syncCompoundGroup(node)
        }

        fun removeSingleAddon(node: CoreModelNode, addons: MutableList<CoreCatalogAddon>, addonId: String) {
            val i = indexOf(addons, addonId)
            if (i < 0) return
            CoreMods.getAdapterForNode(node).onAddonRemoved(node, addons.removeAt(i))
            syncCompoundGroup(node)
        }

        fun removeOneAddon(addons: MutableList<CoreCatalogAddon>, addonId: String): Boolean {
            val i = indexOf(addons, addonId)
            if (i >= 0) addons.removeAt(i)
            return i >= 0
        }

        fun indexOf(addons: List<CoreCatalogAddon>, addonId: String) = addons.indexOfFirst { it.id == addonId }
        /** The addons that count: a multiblock trait listed twice counts once. */
        fun counted(addons: List<CoreCatalogAddon>) = addons.filterIndexed { i, _ -> !isDuplicateTrait(addons, i) }

        fun isDuplicateTrait(addons: List<CoreCatalogAddon>, index: Int): Boolean {
            val addon = addons[index]
            if (addon.category != CoreCatalogAddon.Category.MULTIBLOCK_TRAIT) return false
            return addons.subList(0, index).any { addon.id == it.id }
        }

        fun getCombinedDurationMultiplier(addons: List<CoreCatalogAddon>) = counted(addons).fold(1.0) { a, b -> a * b.durationMultiplier }
        fun getCombinedEutMultiplier(addons: List<CoreCatalogAddon>) = counted(addons).fold(1.0) { a, b -> a * b.eutMultiplier }
        fun getCombinedParallelMultiplier(addons: List<CoreCatalogAddon>) = counted(addons).fold(1) { a, b -> a * b.parallelMultiplier }
        @JvmStatic fun getPowerConsumingParallelMultiplier(addons: List<CoreCatalogAddon>) = counted(addons).filter { it.powerConstant == Toggle.OFF }.fold(1) { a, b -> a * b.parallelMultiplier }
        @JvmStatic fun getPowerConstantParallelMultiplier(addons: List<CoreCatalogAddon>) = counted(addons).filter { it.powerConstant == Toggle.ON && it.parallelMultiplier > 1 }.fold(1) { a, b -> a * b.parallelMultiplier }
        fun hasPowerConstantAddon(addons: List<CoreCatalogAddon>) = addons.any { it.powerConstant == Toggle.ON }
    }

    /** Typed access to rotor, boiler, fusion and kinetic settings. */
    object HardwareProps {
        fun getRpm(properties: CoreModelProps.Store): Int {
            val cur = properties.getById("kinetic_rpm", 32)
            return if (cur > 0) cur else 32
        }

        fun setRpm(node: CoreModelNode, properties: CoreModelProps.Store, rpm: Int) {
            val v = Mth.clamp(rpm, 1, 256)
            if (properties.getById("kinetic_rpm", 32) != v) {
                properties.setById("kinetic_rpm", v)
                node.markOverclockDirty()
            }
        }

        fun getRotorEfficiency(properties: CoreModelProps.Store) = properties.getById("rotor_efficiency", 100)
        fun setRotorEfficiency(properties: CoreModelProps.Store, rotorEfficiency: Int) { properties.setById("rotor_efficiency", Mth.clamp(rotorEfficiency, 1, 100000)) }
        fun getRotorPower(properties: CoreModelProps.Store) = properties.getById("rotor_power", 100)
        fun setRotorPower(properties: CoreModelProps.Store, rotorPower: Int) { properties.setById("rotor_power", Mth.clamp(rotorPower, 1, 1000000)) }
        fun getRotorName(properties: CoreModelProps.Store) = properties.getById("rotor_name", "Standard (100%)")
        fun setRotorName(properties: CoreModelProps.Store, rotorName: String?) { properties.setById("rotor_name", rotorName ?: "Standard (100%)") }
        fun getRecipeTemperature(properties: CoreModelProps.Store) = properties.getById("ebf_temperature", 0)
        fun setRecipeTemperature(properties: CoreModelProps.Store, recipeTemperature: Int) { properties.setById("ebf_temperature", max(0, recipeTemperature)) }
        fun getBoilerThrottle(properties: CoreModelProps.Store) = Mth.clamp(properties.getById("boiler_throttle", 100), 25, 100)
        fun setBoilerThrottle(properties: CoreModelProps.Store, throttle: Int) { properties.setById("boiler_throttle", Mth.clamp(throttle, 25, 100)) }
        fun getEuToStart(properties: CoreModelProps.Store) = properties.getById("fusion_start_eu", 0L)

        fun setEuToStart(node: CoreModelNode, properties: CoreModelProps.Store, euToStart: Long) {
            properties.setById("fusion_start_eu", max(0L, euToStart))
            node.targetTier = CoreMods.getAdapterForNode(node).sanitizeTargetTier(node, node.targetTier)
        }
    }

    /** Brings addons, voltage tier and parallels back in line after the machine or recipe changes. */
    object HardwareSync {
        fun reconcileForRecipe(node: CoreModelNode, template: CoreModelNode) {
            val oldIcon = node.machineIcon
            val oldAdapter = CoreMods.getAdapterForNode(node)
            if (!isWorkstationCompatible(node, template)) {
                node.machineIcon = template.machineIcon
                node.setMultiblock(if (template.isMultiblock) Build.MULTIBLOCK else Build.SINGLEBLOCK)
            }
            updateWorkstations(node, template)
            clampVoltageTier(node)
            finishTransition(node, oldAdapter, oldIcon)
        }

        @JvmStatic fun reconcileForMachine(node: CoreModelNode, newWs: ResourceLocation?) {
            val oldIcon = node.machineIcon
            val oldAdapter = CoreMods.getAdapterForNode(node)
            node.machineIcon = newWs
            node.setMultiblock(if (CoreCatalogMultiblocks.isMultiblock(newWs)) Build.MULTIBLOCK else Build.SINGLEBLOCK)
            finishTransition(node, oldAdapter, oldIcon)
        }

        fun finishTransition(node: CoreModelNode, oldAdapter: CoreMods.Adapter, oldIcon: ResourceLocation?) {
            val newAdapter = CoreMods.getAdapterForNode(node)
            if (oldAdapter !== newAdapter) {
                oldAdapter.onDetach(node)
                newAdapter.onAttach(node)
            }
            newAdapter.onMachineIconChanged(node, oldIcon, node.machineIcon)
            purgeIncompatibleAddons(node)
            clampParallel(node)
            node.markOverclockDirty()
            syncCompoundGroup(node)
        }

        fun isWorkstationCompatible(node: CoreModelNode, template: CoreModelNode): Boolean {
            val current = node.machineIcon ?: return false
            return template.availableWorkstations.contains(current) || current == template.machineIcon
        }

        fun updateWorkstations(node: CoreModelNode, template: CoreModelNode) {
            val newWs = ArrayList(template.availableWorkstations)
            if (newWs.isEmpty()) template.machineIcon?.let { newWs.add(it) }
            node.machineIcon?.let { if (!newWs.contains(it)) newWs.add(it) }
            node.availableWorkstations = newWs
        }

        fun clampVoltageTier(node: CoreModelNode) {
            val recipeTier = node.recipeTier
            val targetTier = node.targetTier
            if (targetTier == null || targetTier.ordinal < recipeTier.ordinal) node.targetTier = recipeTier
            if (!node.isMultiblock) Workstations.getWorkstationForTier(node, node.targetTier)?.let { node.machineIcon = it }
        }

        @JvmStatic fun purgeIncompatibleAddons(node: CoreModelNode) {
            if (node.addons.isEmpty()) return
            val adapter = CoreMods.getAdapterForNode(node)
            for (addon in ArrayList(node.addons)) {
                if (isAddonCompatible(node, addon, adapter)) continue
                node.addons.remove(addon)
                adapter.onAddonRemoved(node, addon)
                if (addon.category == CoreCatalogAddon.Category.ROTOR) {
                    node.rotorEfficiency = 100
                    node.rotorPower = 100
                    HardwareProps.setRotorName(node.properties, null)
                }
            }
        }

        fun isAddonCompatible(node: CoreModelNode, addon: CoreCatalogAddon, adapter: CoreMods.Adapter): Boolean {
            if (addon.category == CoreCatalogAddon.Category.CUSTOM) return true
            if (addon.category == CoreCatalogAddon.Category.COIL && (!node.isMultiblock || !isCoilAddonValid(node))) return false
            return adapter.isAddonCompatible(node, addon) && adapter.canInstallAddon(node, addon)
        }

        fun isCoilAddonValid(node: CoreModelNode): Boolean {
            if (!node.canUseCoils()) return false
            val mbId = node.machineIcon ?: node.multiblockWorkstation ?: return true
            val def = CoreCatalogParts.Structures.getStructure(mbId)
            return def == null || def.coilSlotCount != 0 || CoreCatalogMultiblocks.isCoilMultiblock(mbId)
        }

        @JvmStatic fun clampParallel(node: CoreModelNode) {
            if (!node.isMultiblock || CoreMods.getAdapterForNode(node).isCombustionMachine(node)) {
                node.parallel = 1
                node.customParallel = 0
                return
            }
            if (node.isTurbine) {
                node.autoCalculateTurbineParallel()
                return
            }
            if (Addons.getCombinedParallelMultiplier(node.addons) > 1 && node.customParallel <= 1) { node.customParallel = 0 }
            node.parallel = max(1, if (node.customParallel > 0) node.customParallel else CoreMods.getAdapterForNode(node).getDefaultParallel(node))
        }
    }

    /** Junction binding and buffer charging. */
    object Junction {
        fun bindJunctionIngredient(node: CoreModelNode, stack: CoreModelRecipe.Stack?) {
            if (stack == null) return
            node.inputs.clear()
            node.outputs.clear()
            node.inputs.add(stack.copy())
            node.outputs.add(stack.copy())
            if (node.naming == Naming.AUTO) node.setName(stack.getDisplayName())
            if (stack.amount > 0.0) node.targetBatchAmount = stack.amount
            // Spec copies the stacks itself.
            node.setBaseSpecOnly(CoreModelRecipe.Spec(node.id, node.recipeCategoryId, 0.0, 0.0, listOf(stack), listOf(stack)))
        }

        fun unbindJunctionIngredient(node: CoreModelNode) {
            node.inputs.clear()
            node.outputs.clear()
            if (node.naming == Naming.AUTO) node.setName("Reroute")
            node.setBaseSpecOnly(null)
        }

        fun getJunctionChargeDuration(node: CoreModelNode, graph: CoreModelGraph?): Double {
            if (!node.isJunctionBuffer || graph == null) return 0.0
            val bufferSize = node.junctionBufferSize
            if (bufferSize <= EPS) return 0.0
            val stats = graph.getInputPortStats(node, 0)
            var inRate = if (stats.wiring == Wiring.WIRED) stats.connectedRate else 0.0
            if (inRate <= EPS && node.isExternalSupply) inRate = node.externalSupplyRate
            return if (inRate > EPS) bufferSize / inRate else 0.0
        }
    }

    /** Switching between single block and multiblock, and the node's warnings. */
    object Multiblock {
        val MULTIBLOCK_ONLY_ADDONS = setOf(CoreCatalogAddon.Category.COIL, CoreCatalogAddon.Category.MULTIBLOCK_TRAIT, CoreCatalogAddon.Category.THREADING, CoreCatalogAddon.Category.PARALLEL)

        fun configureMultiblock(node: CoreModelNode, build: Build) {
            val icon = node.machineIcon
            if (build == Build.MULTIBLOCK) {
                node.customParallel = 0
                if (!CoreCatalogMultiblocks.isMultiblock(icon)) {
                    val mbWs = node.multiblockWorkstation
                    if (mbWs != null && mbWs != icon) node.machineIcon = mbWs
                }
                val defPar = if (CoreCatalogMultiblocks.isSteamMultiblock(node)) {
                    if (!isSteam(node)) node.steamMode = CoreModelTypes.SteamMode.HIGH_PRESSURE
                    CoreCatalogMultiblocks.getDefaultParallel(node)
                } else {
                    if (isSteam(node)) node.steamMode = CoreModelTypes.SteamMode.NONE
                    if (node.parallel <= 1) CoreMods.getAdapterForNode(node).getDefaultParallel(node) else 0
                }
                if (defPar > 1) node.parallel = defPar
            } else {
                if (CoreCatalogMultiblocks.isMultiblock(icon)) {
                    val sbWs = node.getWorkstationForTier(node.targetTier) ?: node.singleblockWorkstation
                    if (sbWs != null && sbWs != icon) node.machineIcon = sbWs
                }
                if (isSteam(node) && node.targetTier != null) node.steamMode = CoreModelTypes.SteamMode.NONE
                node.parallel = 1
                node.customParallel = 0
                node.addons.removeIf { it.category in MULTIBLOCK_ONLY_ADDONS }
            }
        }

        fun getOperationalWarnings(node: CoreModelNode, graph: CoreModelGraph?): List<Component> {
            val warnings = ArrayList<Component>()
            CoreMods.getAdapterForNode(node).validateNode(node, graph, warnings)
            if (!node.hasValidReflector() && warnings.isEmpty()) {
                val inst = node.installedReflectorTier
                warnings.add(Component.translatable("gui.gtcalcboard.node_warning.reflector_detail", node.requiredReflectorTier.toString(), if (inst > 0) "Tier $inst" else text("gui.gtcalcboard.none_plain")))
            }
            return warnings
        }
    }

    /** Overclock, parallels, power and cycle speed. */
    object Performance {
        fun computeOverclockResult(node: CoreModelNode): CoreModelTypes.Overclock.OverclockResult {
            try { MinecraftForge.EVENT_BUS.post(CoreModelTypes.Events.Node.PreCalculation(node)) } catch (ignored: Throwable) {}
            return CoreMods.getAdapterForNode(node).computeOverclock(node, node.targetTier, if (node.isGenerator) PowerFlow.GENERATOR else PowerFlow.CONSUMER)
        }

        fun computeTotalParallel(node: CoreModelNode): Int {
            if (node.isMultiblock && (node.customParallel <= 1 || Addons.getCombinedParallelMultiplier(node.addons) > 1)) { node.customParallel = 0 }
            if (node.customParallel > 0) return node.customParallel
            return CoreMods.getAdapterForNode(node).computeEffectiveParallel(node)
        }

        fun computeSingleMachinePower(node: CoreModelNode) = CoreMods.getAdapterForNode(node).computeSingleMachinePower(node)

        fun computeTotalEUt(node: CoreModelNode): Double {
            if (!node.role.isOperational(null) || isSteam(node)) return 0.0
            return node.role.singleMachinePower * node.machineCount
        }

        @JvmStatic fun computeCompoundCycleDurationTicks(node: CoreModelNode): Double {
            val stepTicks = node.overclockResult.durationTicks
            if (!node.isCompoundNode) return stepTicks
            val graph = node.parentGraph
            if (graph != null) {
                val siblings = graph.findCompoundSiblingNodes(node.compoundGroupId)
                if (siblings.size > 1) {
                    var totalTicks = 0.0
                    for (sibling in siblings) totalTicks += sibling.overclockResult.durationTicks
                    if (totalTicks > 0.0) return totalTicks
                }
            }
            return stepTicks * max(1, node.compoundTotalLayers)
        }

        fun computeSingleMachineCyclesPerSecond(node: CoreModelNode): Double {
            if (!node.isCompoundNode) return node.overclockResult.cyclesPerSecond
            val cycleTicks = computeCompoundCycleDurationTicks(node)
            return if (cycleTicks > 0.0) (20.0 / cycleTicks) * node.overclockResult.batchesPerTick else 0.0
        }

        fun computeNominalCps(node: CoreModelNode) = computeSingleMachineCyclesPerSecond(node) * node.machineCount * node.totalParallel
    }

    /** Which inner slots each Slot of a module (sub-page) stands for. */
    class PortOrigins {
        @JvmField val inputOrigins: MutableList<List<PortOrigin>> = ArrayList()
        @JvmField val outputOrigins: MutableList<List<PortOrigin>> = ArrayList()

        fun clear() {
            inputOrigins.clear()
            outputOrigins.clear()
        }

        fun copyFrom(other: PortOrigins) {
            clear()
            copyOriginList(other.inputOrigins, inputOrigins)
            copyOriginList(other.outputOrigins, outputOrigins)
        }

        fun serialize(tag: CompoundTag) {
            if (inputOrigins.isNotEmpty()) tag.put("moduleInputOrigins", serializeOriginList(inputOrigins))
            if (outputOrigins.isNotEmpty()) tag.put("moduleOutputOrigins", serializeOriginList(outputOrigins))
        }

        fun deserialize(tag: CompoundTag) {
            clear()
            deserializeOriginList(tag.getList("moduleInputOrigins", Tag.TAG_LIST.toInt()), inputOrigins)
            deserializeOriginList(tag.getList("moduleOutputOrigins", Tag.TAG_LIST.toInt()), outputOrigins)
        }

        companion object {
            fun copyOriginList(src: List<List<PortOrigin>>, dest: MutableList<List<PortOrigin>>) { for (group in src) dest.add(ArrayList(group)) }

            fun serializeOriginList(list: List<List<PortOrigin>>): ListTag {
                val rootList = ListTag()
                for (group in list) {
                    val groupList = ListTag()
                    for (origin in group) groupList.add(origin.serializeNBT())
                    rootList.add(groupList)
                }
                return rootList
            }

            fun deserializeOriginList(rootList: ListTag, target: MutableList<List<PortOrigin>>) {
                for (i in 0 until rootList.size) {
                    val groupList = rootList.getList(i)
                    val group = ArrayList<PortOrigin>()
                    for (j in 0 until groupList.size) group.add(PortOrigin.deserializeNBT(groupList.getCompound(j)))
                    target.add(group)
                }
            }
        }
    }

    /** Hidden slots and voided outputs of a node. */
    class PortVisibility {
        @JvmField val hiddenInputIndices: MutableSet<Int> = LinkedHashSet()
        @JvmField val hiddenOutputIndices: MutableSet<Int> = LinkedHashSet()
        @JvmField val voidedOutputIndices: MutableSet<Int> = LinkedHashSet()
        fun isInputPortHidden(index: Int) = hiddenInputIndices.contains(index)
        fun isOutputPortHidden(index: Int) = hiddenOutputIndices.contains(index)
        fun hideInputPort(index: Int, maxInputs: Int) { if (index >= 0 && index < maxInputs) hiddenInputIndices.add(index) }
        fun unhideInputPort(index: Int) { hiddenInputIndices.remove(index) }
        fun hideOutputPort(index: Int, maxOutputs: Int) { if (index >= 0 && index < maxOutputs) hiddenOutputIndices.add(index) }
        fun unhideOutputPort(index: Int) { hiddenOutputIndices.remove(index) }

        fun unhideAllPorts() {
            hiddenInputIndices.clear()
            hiddenOutputIndices.clear()
        }

        fun copyFrom(other: PortVisibility) {
            unhideAllPorts()
            voidedOutputIndices.clear()
            hiddenInputIndices.addAll(other.hiddenInputIndices)
            hiddenOutputIndices.addAll(other.hiddenOutputIndices)
            voidedOutputIndices.addAll(other.voidedOutputIndices)
        }

        fun isOutputPortVoided(index: Int) = voidedOutputIndices.contains(index)

        fun setOutputPortVoided(index: Int, voided: Toggle, maxOutputs: Int) {
            if (index < 0 || index >= maxOutputs) return
            if (voided == Toggle.ON) voidedOutputIndices.add(index)
            else voidedOutputIndices.remove(index)
        }

        fun clearVoidedOutputPorts() { voidedOutputIndices.clear() }
        fun getVoidedOutputIndices(): Set<Int> = Collections.unmodifiableSet(voidedOutputIndices)
        fun getHiddenInputIndices(): Set<Int> = Collections.unmodifiableSet(hiddenInputIndices)
        fun getHiddenOutputIndices(): Set<Int> = Collections.unmodifiableSet(hiddenOutputIndices)
        val totalHiddenCount: Int get() = hiddenInputIndices.size + hiddenOutputIndices.size
        fun getVisibleInputIndices(totalInputs: Int) = visible(hiddenInputIndices, totalInputs)
        fun getVisibleOutputIndices(totalOutputs: Int) = visible(hiddenOutputIndices, totalOutputs)
        companion object { fun visible(hidden: Set<Int>, total: Int): MutableList<Int> = (0 until total).filterTo(ArrayList()) { !hidden.contains(it) } }
    }

    /** Flow rates of a node's inputs and outputs. */
    object Rates {
        fun slots(node: CoreModelNode, side: Side) = if (side == Side.INPUT) node.inputs else node.outputs
        fun chance(node: CoreModelNode, index: Int, side: Side) = if (side == Side.INPUT) getEffectiveInputChance(node, index) else getEffectiveOutputChance(node, index)

        /** Rate of one slot at the given cycles per second, after the mod adapter's adjustments. */
        fun slotRate(node: CoreModelNode, index: Int, side: Side, cps: Double, basis: RateBasis, nominal: Toggle): Double {
            val s = slots(node, side)[index]
            val r = if (s.isStressUnit) computeStressRate(node, s, basis, nominal) else s.amount * chance(node, index, side) * cps
            return CoreMods.getAdapterForNode(node).computeEffectiveIngredientRate(node, s, side, r)
        }

        /** All slots summed per ingredient. Junctions report their external drain or supply instead. */
        fun sumRates(node: CoreModelNode, side: Side, basis: RateBasis, notify: Notify): MutableMap<CoreModelRecipe.Stack, Double> {
            val rates = LinkedHashMap<CoreModelRecipe.Stack, Double>()
            if (node.isJunction && (basis == RateBasis.EFFECTIVE || side == Side.OUTPUT)) {
                val rate = if (side == Side.INPUT) (if (node.isFixedDrain) node.externalDrainRate else 0.0) else (if (node.isExternalSupply) node.externalSupplyRate else 0.0)
                if (rate > 0.0) node.junctionIngredient?.let { rates[it] = rate }
                return rates
            }
            val cps = if (basis == RateBasis.EFFECTIVE) node.effectiveCyclesPerSecond else node.role.cyclesPerSecond
            val slots = slots(node, side)
            for (i in slots.indices) { rates.merge(slots[i], slotRate(node, i, side, cps, basis, Toggle.OFF)) { a, b -> a + b } }
            if (notify == Notify.POST) {
                try { MinecraftForge.EVENT_BUS.post(CoreModelTypes.Events.Node.PostCalculation(node, if (side == Side.INPUT) rates else Collections.emptyMap(), if (side == Side.INPUT) Collections.emptyMap() else rates)) } catch (ignored: Throwable) {}
            }
            return rates
        }

        fun calculateInputRates(node: CoreModelNode) = sumRates(node, Side.INPUT, RateBasis.NOMINAL, Notify.POST)
        fun calculateOutputRates(node: CoreModelNode) = sumRates(node, Side.OUTPUT, RateBasis.NOMINAL, Notify.POST)
        fun calculateEffectiveInputRates(node: CoreModelNode, notify: Notify) = sumRates(node, Side.INPUT, RateBasis.EFFECTIVE, notify)
        fun calculateEffectiveOutputRates(node: CoreModelNode, notify: Notify) = sumRates(node, Side.OUTPUT, RateBasis.EFFECTIVE, notify)

        @JvmStatic fun getInputSlotRate(node: CoreModelNode, index: Int, basis: RateBasis): Double {
            if (index < 0 || index >= node.inputs.size) return 0.0
            if (node.isJunction) return if (node.isFixedDrain) node.externalDrainRate else 0.0
            val cps = if (basis == RateBasis.EFFECTIVE) node.effectiveCyclesPerSecond else node.nominalCyclesPerSecond
            return slotRate(node, index, Side.INPUT, cps, basis, if (basis == RateBasis.NOMINAL) Toggle.ON else Toggle.OFF)
        }

        @JvmStatic fun getOutputSlotRate(node: CoreModelNode, index: Int, basis: RateBasis): Double {
            if (index < 0 || index >= node.outputs.size) return 0.0
            if (node.isJunction) return if (node.isExternalSupply) node.externalSupplyRate else 0.0
            val cps = if (basis == RateBasis.EFFECTIVE) node.effectiveCyclesPerSecond else node.role.cyclesPerSecond
            return slotRate(node, index, Side.OUTPUT, cps, basis, Toggle.OFF)
        }

        fun getEffectiveInputChance(node: CoreModelNode, inputIndex: Int): Double {
            if (inputIndex < 0 || inputIndex >= node.inputs.size) return 0.0
            val input = node.inputs[inputIndex]
            if (input.chance >= 1.0 && input.tierChanceBoost >= 0.0) return 1.0
            return CoreMods.getAdapterForNode(node).computeEffectiveInputChance(node, inputIndex, input.getEffectiveChance(node.tierDelta))
        }

        fun getEffectiveOutputChance(node: CoreModelNode, outputIndex: Int): Double {
            if (outputIndex < 0 || outputIndex >= node.outputs.size) return 0.0
            val out = node.outputs[outputIndex]
            if (outputIndex == 0 && out.chance >= 1.0) return 1.0
            return CoreMods.getAdapterForNode(node).computeEffectiveOutputChance(node, outputIndex, out.getEffectiveChance(node.tierDelta))
        }

        fun calculateSingleMachineOutputRate(node: CoreModelNode, out: CoreModelRecipe.Stack?): Double {
            if (out == null || !node.role.isOperational(null)) return 0.0
            return singleMachineRate(node, out, Side.OUTPUT)
        }

        fun calculateSingleMachineInputRate(node: CoreModelNode, input: CoreModelRecipe.Stack?): Double {
            if (input == null) return 0.0
            return singleMachineRate(node, input, Side.INPUT)
        }

        fun singleMachineRate(node: CoreModelNode, s: CoreModelRecipe.Stack, side: Side): Double {
            val baseRate = if (s.isStressUnit) { if (node.energyType == CoreModelTypes.Energy.KINETIC_SU) node.role.singleMachinePower else s.amount * node.totalParallel }
            else {
                val singleCps = Performance.computeSingleMachineCyclesPerSecond(node) * node.totalParallel
                val idx = findSlot(slots(node, side), s)
                s.amount * (if (idx >= 0) chance(node, idx, side) else s.getEffectiveChance(node.tierDelta)) * singleCps
            }
            return CoreMods.getAdapterForNode(node).computeSingleMachineIngredientRate(node, s, side, baseRate)
        }

        /** The slot holding this exact stack, else the first equal one. */
        fun findSlot(slots: List<CoreModelRecipe.Stack>, target: CoreModelRecipe.Stack): Int {
            for (i in slots.indices) { if (slots[i] === target) return i }
            return slots.indexOf(target)
        }

        fun computeStressRate(node: CoreModelNode, stack: CoreModelRecipe.Stack, basis: RateBasis, nominal: Toggle): Double {
            if (nominal == Toggle.OFF && !node.role.isOperational(null)) return 0.0
            val eff = if (basis == RateBasis.EFFECTIVE) node.efficiency else 1.0
            if (node.energyType == CoreModelTypes.Energy.KINETIC_SU) return (if (nominal == Toggle.ON) (node.role.singleMachinePower * node.machineCount) else node.role.totalPower) * eff
            return stack.amount * node.machineCount * node.totalParallel * eff
        }
    }

    /** Steam mode changes, handed to the mod adapter that supports steam. */
    object Steam {
        fun setSteamMode(node: CoreModelNode, steamMode: CoreModelTypes.SteamMode?) {
            val oldMode = node.steamMode
            val newMode = steamMode ?: CoreModelTypes.SteamMode.NONE
            node.properties.set(CoreModelProps.STEAM_MODE, newMode)
            steamAdapter(node)?.onSteamModeChanged(node, oldMode, newMode)
            node.markOverclockDirty()
        }

        /** The node's own adapter, or else the first loaded mod adapter that supports steam for it; null if none. */
        fun steamAdapter(node: CoreModelNode): CoreMods.Adapter? {
            val adapter = CoreMods.getAdapterForNode(node)
            if (!adapter.isGenericFallback) return adapter
            return CoreMods.getAllLoadedAdapters().firstOrNull { !it.isGenericFallback && it.supportsSteamMode(node) }
        }

        fun supportsSteamMode(node: CoreModelNode) = steamAdapter(node)?.supportsSteamMode(node) == true
    }

    /** Picks single block and multiblock machines for a node across tiers, coils and traits. */
    object Workstations {
        fun isSingleblock(ws: ResourceLocation?) = ws != null && !CoreCatalogMultiblocks.isMultiblock(ws)

        @JvmStatic fun isMultiblockOnly(node: CoreModelNode): Boolean {
            if (node.isModule) return false
            val cap = CoreCatalogCapabilities.INSTANCE.getCapability(node.recipeCategoryId)
            return cap.hasMultiblockOption == Toggle.ON && cap.hasSingleblockOption == Toggle.OFF
        }

        @JvmStatic fun getWorkstationForTier(node: CoreModelNode, tier: CoreModelTypes.Voltage?): ResourceLocation? {
            if (tier == null || isMultiblockOnly(node)) return null
            return CoreMods.getAdapterForNode(node).getWorkstationForTier(node, tier) ?: getWorkstationForTierFromList(node, tier)
        }

        fun getWorkstationForTierFromList(node: CoreModelNode, tier: CoreModelTypes.Voltage?): ResourceLocation? {
            if (tier == null || isMultiblockOnly(node)) return null
            val prefix = tier.name.lowercase() + "_"
            val catName = node.recipeCategoryId?.path?.lowercase()
            var bestMatch: ResourceLocation? = null
            for (ws in node.availableWorkstations) {
                if (!isSingleblock(ws)) continue
                val path = ws.path.lowercase()
                if (!path.startsWith(prefix) && !path.contains("_$prefix")) continue
                if (catName != null && path.endsWith(catName)) return ws
                if (bestMatch == null) bestMatch = ws
            }
            return bestMatch
        }

        fun hasMultiblockOption(node: CoreModelNode): Boolean {
            if (node.isModule) return false
            if (node.isMultiblock || canUseCoils(node)) return true
            if (CoreCatalogCapabilities.INSTANCE.getCapability(node.recipeCategoryId).hasMultiblockOption == Toggle.ON) return true
            return node.availableWorkstations.any { CoreCatalogMultiblocks.isMultiblock(it) }
        }

        @JvmStatic fun getMultiblockWorkstations(node: CoreModelNode): List<ResourceLocation> {
            val adapterList = CoreMods.getAdapterForNode(node).getMultiblockWorkstations(node)
            if (adapterList.isNotEmpty()) return adapterList
            return node.availableWorkstations.filter { CoreCatalogMultiblocks.isMultiblock(it) }.distinct().toCollection(ArrayList())
        }

        fun getMultiblockWorkstation(node: CoreModelNode): ResourceLocation? {
            val mbList = getMultiblockWorkstations(node)
            return CoreMods.getAdapterForNode(node).getPreferredMultiblockWorkstation(node, if (mbList.isEmpty()) node.availableWorkstations else mbList) ?: mbList.firstOrNull()
        }

        fun getSingleblockWorkstation(node: CoreModelNode): ResourceLocation? {
            val catId = node.recipeCategoryId
            val catName = catId?.path?.lowercase()
            var bestMatch: ResourceLocation? = null
            for (ws in node.availableWorkstations) {
                if (!isSingleblock(ws)) continue
                if (catName != null && (ws.path.equals(catName, ignoreCase = true) || ws.path.endsWith("_$catName"))) return ws
                if (bestMatch == null) bestMatch = ws
            }
            if (bestMatch != null) return bestMatch
            if (catId != null) {
                if (!CoreCatalogMultiblocks.isMultiblock(catId)) return catId
                val defaultWs = CoreCatalogCapabilities.INSTANCE.getCapability(catId).defaultWorkstation
                if (isSingleblock(defaultWs)) return defaultWs
            }
            return if (isSingleblock(node.machineIcon)) node.machineIcon else null
        }

        fun canUseCoils(node: CoreModelNode): Boolean {
            if (!CoreMods.getAdapterForNode(node).canUseCoils(node)) return false
            if (node.recipeTemperature > 0) return true
            val catId = node.recipeCategoryId
            if (CoreCatalogCapabilities.INSTANCE.getCapability(catId).canUseCoils == Toggle.ON) return true
            if (CoreCatalogMultiblocks.isCoilMultiblock(node.machineIcon) || CoreCatalogMultiblocks.isCoilRecipeCategory(catId)) return true
            return node.availableWorkstations.any { CoreCatalogMultiblocks.isCoilMultiblock(it) }
        }

        fun resolveLocationFromName(name: String?): ResourceLocation? {
            if (name.isNullOrEmpty()) return null
            if (name.contains(":")) return id(name.trim())
            return id("gtceu:" + name.substringBefore(" (").lowercase().trim().replace(" ", "_"))
        }

        @JvmStatic fun formatId(id: ResourceLocation) = id.path.split("_").filter { it.isNotEmpty() }.joinToString(" ") { part -> part.replaceFirstChar { it.uppercaseChar() } }

        @JvmStatic fun getWorkstationDisplayName(id: ResourceLocation): String {
            try {
                if (!ForgeRegistries.ITEMS.isEmpty()) {
                    val item = item(id)
                    val name = if (item == null || item === Items.AIR) null else usableName(item.description)
                    if (name != null) return name
                }
                if (!ForgeRegistries.BLOCKS.isEmpty()) {
                    val block = block(id)
                    val name = if (block == null || block.asItem() === Items.AIR) null else usableName(block.name)
                    if (name != null) return name
                }
            } catch (ignored: Throwable) {}
            return formatId(id)
        }

        /** The text, or null when it is empty or an untranslated key. */
        fun usableName(component: Component?): String? {
            if (component == null) return null
            val str = ChatFormatting.stripFormatting(component.string)?.trim() ?: return null
            return if (str.isEmpty() || str.startsWith("item.") || str.startsWith("block.")) null else str
        }
    }

    /** Compound (multi-layer) recipe data in a node's properties. */
    object Compound {
        fun isCompoundNode(properties: CoreModelProps.Store) = properties.get(CoreModelProps.COMPOUND_GROUP_ID).isNotEmpty()
        fun isCompoundMaster(properties: CoreModelProps.Store) = isCompoundNode(properties) && getCompoundLayerIndex(properties) == 0
        fun getCompoundGroupId(properties: CoreModelProps.Store): String = properties.get(CoreModelProps.COMPOUND_GROUP_ID)
        fun getCompoundLayerIndex(properties: CoreModelProps.Store): Int = properties.get(CoreModelProps.COMPOUND_LAYER_INDEX)
        fun getCompoundTotalLayers(properties: CoreModelProps.Store): Int = properties.get(CoreModelProps.COMPOUND_TOTAL_LAYERS)
        fun getCompoundMasterNodeId(properties: CoreModelProps.Store): String = properties.get(CoreModelProps.COMPOUND_MASTER_NODE_ID)

        fun setCompoundMetadata(properties: CoreModelProps.Store, groupId: String?, layerIndex: Int, totalLayers: Int, masterId: String?) {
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
    }

    /** Neutron reflector tier needed and installed. */
    object Reflector {
        const val REQUIRED_REFLECTOR_TIER_KEY = "required_reflector_tier"
        fun getRequiredReflectorTier(properties: CoreModelProps.Store) = properties.getById(REQUIRED_REFLECTOR_TIER_KEY, 0)
        fun setRequiredReflectorTier(properties: CoreModelProps.Store, tier: Int) { properties.setById(REQUIRED_REFLECTOR_TIER_KEY, max(0, tier)) }
        fun getInstalledReflectorTier(addons: List<CoreCatalogAddon>) = addons.firstOrNull { it.category == CoreCatalogAddon.Category.REFLECTOR }?.reflectorTier ?: 0

        fun hasValidReflector(properties: CoreModelProps.Store, addons: List<CoreCatalogAddon>): Boolean {
            val required = getRequiredReflectorTier(properties)
            return required <= 0 || getInstalledReflectorTier(addons) >= required
        }
    }
}
